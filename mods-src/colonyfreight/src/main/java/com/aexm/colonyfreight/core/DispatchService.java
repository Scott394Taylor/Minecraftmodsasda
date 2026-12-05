package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.api.FreightTaskView;
import com.aexm.colonyfreight.api.event.FreightTaskEvent;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.data.PriorityRulesLoader;
import com.aexm.colonyfreight.dispatch.AgingModel;
import com.aexm.colonyfreight.dispatch.Classification;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.PriorityRules;
import com.aexm.colonyfreight.dispatch.QueuePlanner;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.dispatch.TaskFacts;
import com.aexm.colonyfreight.dispatch.TaskKind;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.AbstractDeliverymanRequestable;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Delivery;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Pickup;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.core.colony.buildings.modules.CourierAssignmentModule;
import com.minecolonies.core.colony.buildings.modules.WarehouseRequestQueueModule;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phase 1 dispatcher (docs/03-workstream-b-dispatch.md). Server thread only.
 * <p>
 * One {@link #scan} per colony: read every Warehouse queue and every courier's own queue, classify each task,
 * update the board and, if a Dispatcher is seated and the colony is not toggled to vanilla, reorder the head of
 * each Warehouse queue. MineColonies calls used here are listed in docs/00-ground-truth.md section 10; none
 * are Mixins or reflection.
 */
public final class DispatchService
{
    /** Tokens of tasks seen in the previous scan, per colony, so disappeared ones can be checked for failure. */
    /** Below any real effective priority, so dead tokens never move into the planned head. */
    private static final int DEAD_TOKEN_PRIORITY = -1_000_000;

    private static final Map<String, Map<String, IToken<?>>> LAST_TOKENS = new HashMap<>();

    private DispatchService()
    {
    }

    public static void clear()
    {
        LAST_TOKENS.clear();
    }

    /** The Dispatcher citizen, or null when the seat is empty or the citizen no longer exists. */
    @Nullable
    public static ICitizenData dispatcher(final IColony colony, final ColonyFreightData data)
    {
        if (data.dispatcherId < 0)
        {
            return null;
        }
        return colony.getCitizenManager().getCivilian(data.dispatcherId);
    }

    @Nullable
    public static DispatcherProfile profile(final IColony colony, final ColonyFreightData data)
    {
        final ICitizenData d = dispatcher(colony, data);
        if (d == null)
        {
            return null;
        }
        return DispatcherProfile.fromSkills(
            d.getCitizenSkillHandler().getLevel(Skill.Intelligence),
            d.getCitizenSkillHandler().getLevel(Skill.Adaptability));
    }

    /** A Warehouse counts as having a Dispatch Office from the configured level (default 2). */
    public static boolean hasDispatchOffice(final IWareHouse wareHouse)
    {
        return wareHouse.getBuildingLevel() >= FreightConfig.DISPATCH_OFFICE_MIN_WAREHOUSE_LEVEL.get();
    }

    public static boolean dispatchActive(final IColony colony, final ColonyFreightData data)
    {
        if (!FreightConfig.ENABLED.get() || !data.enabled || dispatcher(colony, data) == null)
        {
            return false;
        }
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            if (hasDispatchOffice(wh))
            {
                return true;
            }
        }
        return false;
    }

    public static PriorityRules rules(final ColonyFreightData data)
    {
        final PriorityRules.Builder b = new PriorityRules.Builder();
        b.hutRules.putAll(data.rules.hutRules);
        b.itemRules.putAll(data.rules.itemRules);
        b.buildingRules.putAll(data.rules.buildingRules);
        b.external = ColonyFreight.externalRules();
        b.datapackBuildingDefaults = PriorityRulesLoader.buildingDefaults();
        b.guardTypes = new HashSet<>(PriorityRulesLoader.guardTypes());
        return b.build();
    }

    /**
     * @param plan true when this scan may reorder queues (Dispatcher interval reached)
     * @return number of Warehouse queues reordered
     */
    public static int scan(final IColony colony, final ColonyFreightData data, final long now, final boolean plan)
    {
        final IRequestManager rm = colony.getRequestManager();
        final PriorityRules rules = rules(data);
        final AgingModel aging = FreightConfig.aging();
        final boolean raid = colony.getRaiderManager().isRaided();
        final int starving = countStarving(colony);
        final DispatcherProfile profile = plan ? profile(colony, data) : null;
        final boolean mayReorder = plan && profile != null && data.enabled && FreightConfig.ENABLED.get();

        final List<TaskBoard.Observed> observed = new ArrayList<>();
        final Map<String, IToken<?>> tokens = new HashMap<>();
        int reordered = 0;

        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final WarehouseRequestQueueModule queueModule = wh.getModule(WarehouseRequestQueueModule.class);
            if (queueModule == null)
            {
                continue;
            }
            final List<IToken<?>> queue = queueModule.getMutableRequestList();
            final List<QueuePlanner.Item> items = new ArrayList<>(queue.size());
            final Map<String, IToken<?>> byId = new HashMap<>();
            for (int idx = 0; idx < queue.size(); idx++)
            {
                final IToken<?> token = queue.get(idx);
                final IRequest<?> req = rm.getRequestForToken(token);
                final String id = token.toString();
                byId.put(id, token);
                if (req == null)
                {
                    // MineColonies removes dead tokens itself on the next courier pick; keep its position.
                    items.add(new QueuePlanner.Item(id, idx, DEAD_TOKEN_PRIORITY, now, PriorityClass.LOW));
                    continue;
                }
                final TaskFacts facts = facts(colony, wh, req, raid, starving);
                final Classification c = rules.classify(facts);
                final TaskBoard.Record existing = data.board.get(id);
                final long firstSeen = existing == null ? now : existing.firstSeen;
                items.add(new QueuePlanner.Item(id, idx, aging.effective(c.priorityClass(), now - firstSeen), firstSeen, c.priorityClass()));
                observed.add(observe(id, facts, c, TaskBoard.Status.QUEUED, -1, req));
                tokens.put(id, token);
            }

            final CourierAssignmentModule couriers = wh.getModule(CourierAssignmentModule.class);
            if (couriers != null)
            {
                for (final ICitizenData courier : couriers.getAssignedCitizen())
                {
                    if (!(courier.getJob() instanceof JobDeliveryman job))
                    {
                        continue;
                    }
                    for (final IToken<?> token : job.getTaskQueue())
                    {
                        final IRequest<?> req = rm.getRequestForToken(token);
                        if (req == null)
                        {
                            continue;
                        }
                        final String id = token.toString();
                        final TaskFacts facts = facts(colony, wh, req, raid, starving);
                        observed.add(observe(id, facts, rules.classify(facts), TaskBoard.Status.ASSIGNED, courier.getId(), req));
                        tokens.put(id, token);
                    }
                }
            }

            if (mayReorder && hasDispatchOffice(wh) && items.size() > 1)
            {
                final QueuePlanner.Plan p = QueuePlanner.plan(items, profile.lookahead());
                if (p.changed() && queue.size() == items.size())
                {
                    final List<IToken<?>> newOrder = new ArrayList<>(queue.size());
                    for (final String id : p.order())
                    {
                        newOrder.add(byId.get(id));
                    }
                    queue.clear();
                    queue.addAll(newOrder);
                    queueModule.markDirty();
                    reordered++;
                }
                if (FreightConfig.BOOST_CRITICAL.get())
                {
                    boost(rm, byId, p.boost());
                }
            }
        }

        // Tasks that vanished: failed if MineColonies still knows them in a failed/cancelled state.
        final Set<String> failed = new HashSet<>();
        final String key = FreightState.key(colony);
        final Map<String, IToken<?>> previous = LAST_TOKENS.getOrDefault(key, Map.of());
        for (final Map.Entry<String, IToken<?>> e : previous.entrySet())
        {
            if (tokens.containsKey(e.getKey()))
            {
                continue;
            }
            final IRequest<?> req = rm.getRequestForToken(e.getValue());
            if (req != null && (req.getState() == RequestState.FAILED || req.getState() == RequestState.CANCELLED))
            {
                failed.add(e.getKey());
            }
        }
        LAST_TOKENS.put(key, tokens);

        final List<TaskBoard.Event> events = data.board.update(observed, failed, now);
        for (final TaskBoard.Record r : data.board.records())
        {
            r.effective = aging.effective(r.classification.priorityClass(), now - r.firstSeen);
        }
        post(colony, events);
        if (!events.isEmpty() || reordered > 0)
        {
            FreightState.markDirty();
        }
        return reordered;
    }

    /** Raises a Critical request's native priority to MineColonies' aging maximum with its own public aging call. */
    private static void boost(final IRequestManager rm, final Map<String, IToken<?>> byId, final List<String> ids)
    {
        final int max = AbstractDeliverymanRequestable.getMaxAgingPriority(true);
        for (final String id : ids)
        {
            final IToken<?> token = byId.get(id);
            final IRequest<?> req = token == null ? null : rm.getRequestForToken(token);
            if (req != null && req.getRequest() instanceof AbstractDeliverymanRequestable r)
            {
                int guard = 0;
                while (r.getPriority() < max && guard++ < 32)
                {
                    r.incrementPriorityDueToAging();
                }
            }
        }
    }

    private static TaskFacts facts(final IColony colony, final IWareHouse wh, final IRequest<?> req, final boolean raid, final int starving)
    {
        TaskKind kind = TaskKind.DELIVERY;
        BlockPos hut = null;
        String itemId = null;
        boolean food = false;
        int nativePriority = 0;
        if (req.getRequest() instanceof Delivery d)
        {
            hut = d.getTarget().getInDimensionLocation();
            final ItemStack stack = d.getStack();
            itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            food = ItemStackUtils.IS_ANY_FOOD.test(stack);
            nativePriority = d.getPriority();
        }
        else if (req.getRequest() instanceof Pickup p)
        {
            kind = TaskKind.PICKUP;
            hut = req.getRequester().getLocation().getInDimensionLocation();
            nativePriority = p.getPriority();
        }
        String buildingType = null;
        if (hut != null)
        {
            final IBuilding b = colony.getServerBuildingManager().getBuilding(hut);
            if (b != null)
            {
                buildingType = b.getBuildingType().getRegistryName().toString();
                if (kind == TaskKind.DELIVERY && "minecolonies:postbox".equals(buildingType))
                {
                    kind = TaskKind.PLAYER_ORDER;
                }
            }
        }
        return new TaskFacts(kind, buildingType, hut == null ? 0 : hut.asLong(), itemId, food, nativePriority, raid, starving);
    }

    private static TaskBoard.Observed observe(final String id, final TaskFacts f, final Classification c, final TaskBoard.Status status,
                                              final int courierId, final IRequest<?> req)
    {
        int count = 0;
        if (req.getRequest() instanceof Delivery d)
        {
            count = d.getStack().getCount();
        }
        return new TaskBoard.Observed(id, f.kind(), c, status, courierId, f.hutPos(), f.itemId() == null ? "" : f.itemId(), count);
    }

    private static int countStarving(final IColony colony)
    {
        final double threshold = FreightConfig.STARVING_SATURATION.get();
        int n = 0;
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (c.getSaturation() <= threshold)
            {
                n++;
            }
        }
        return n;
    }

    public static FreightTaskView view(final TaskBoard.Record r)
    {
        return new FreightTaskView(r.id, r.kind, r.classification.priorityClass(), r.classification.reason(), r.effective,
            r.courierId, r.hutPos, r.item == null ? "" : r.item, r.count, r.firstSeen);
    }

    private static void post(final IColony colony, final List<TaskBoard.Event> events)
    {
        for (final TaskBoard.Event e : events)
        {
            final FreightTaskView v = view(e.record());
            try
            {
                switch (e.type())
                {
                    case CREATED -> NeoForge.EVENT_BUS.post(new FreightTaskEvent.Created(colony, v));
                    case ASSIGNED -> NeoForge.EVENT_BUS.post(new FreightTaskEvent.Assigned(colony, v));
                    case COMPLETED -> NeoForge.EVENT_BUS.post(new FreightTaskEvent.Completed(colony, v, e.leadTicks()));
                    case FAILED -> NeoForge.EVENT_BUS.post(new FreightTaskEvent.Failed(colony, v));
                }
            }
            catch (final RuntimeException ex)
            {
                ColonyFreight.LOGGER.error("[colonyfreight] a listener failed on {} for task {}", e.type(), v.id(), ex);
            }
        }
    }
}
