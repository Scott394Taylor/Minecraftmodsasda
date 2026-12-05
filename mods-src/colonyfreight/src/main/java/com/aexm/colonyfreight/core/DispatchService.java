package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.api.FreightTaskView;
import com.aexm.colonyfreight.api.event.FreightTaskEvent;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.data.PriorityRulesLoader;
import com.aexm.colonyfreight.courier.CourierQueues;
import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.dispatch.AgingModel;
import com.aexm.colonyfreight.dispatch.AssignmentScorer;
import com.aexm.colonyfreight.dispatch.Batcher;
import com.aexm.colonyfreight.dispatch.CourierState;
import com.aexm.colonyfreight.dispatch.PlanTask;
import com.aexm.colonyfreight.dispatch.Pos;
import com.aexm.colonyfreight.dispatch.Solver;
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
import com.minecolonies.api.colony.requestsystem.data.IRequestSystemDeliveryManJobDataStore;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.AbstractDeliverymanRequestable;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Delivery;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Pickup;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.WorldUtil;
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
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The dispatcher (docs/03-workstream-b-dispatch.md). Server thread only.
 * <p>
 * One {@link #scan} per colony: read every Warehouse queue and every courier's own queue, classify each task and
 * update the board. When a Dispatcher is seated and the colony is not in vanilla mode: Phase 2 builds batches and
 * puts them straight into couriers' own queues (greedy + swap solver), then Phase 1 reorders whatever still
 * waits in the Warehouse queue. MineColonies calls used here are listed in docs/00-ground-truth.md section 10; none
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
     * @param plan true when the Dispatcher's interval is reached (a Dispatcher is seated, the office exists and the
     *             colony is not in vanilla mode)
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
        final boolean assign = mayReorder && FreightConfig.ASSIGN_COURIERS.get();
        // Vanilla mode, no Dispatcher or assignment switched off: hand back what we queued and did not start.
        final boolean release = !assign && !data.assignedTokens.isEmpty();
        final int colonyDay = colony.getDay();

        final List<TaskBoard.Observed> observed = new ArrayList<>();
        final Map<String, IToken<?>> tokens = new HashMap<>();
        final Map<String, Classification> classified = new HashMap<>();
        int reordered = 0;
        int assignedNow = 0;
        boolean requestSystemChanged = false;

        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final WarehouseRequestQueueModule queueModule = wh.getModule(WarehouseRequestQueueModule.class);
            if (queueModule == null)
            {
                continue;
            }
            final List<IToken<?>> queue = queueModule.getMutableRequestList();
            final boolean office = hasDispatchOffice(wh);
            final Pos whPos = pos(wh.getPosition());
            boolean queueChanged = false;

            // 1. Couriers: clean dead tokens, hand back work of resting couriers, collect planner state.
            final List<CourierState> states = new ArrayList<>();
            final Map<Integer, IRequestSystemDeliveryManJobDataStore> stores = new HashMap<>();
            final Map<Pos, Integer> inFlight = new HashMap<>();
            int batchCap = 1;
            final CourierAssignmentModule couriers = wh.getModule(CourierAssignmentModule.class);
            if (couriers != null && (assign || release))
            {
                for (final ICitizenData c : couriers.getAssignedCitizen())
                {
                    if (!(c.getJob() instanceof JobDeliveryman job))
                    {
                        continue;
                    }
                    final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(colony, c.getId(), job);
                    if (store == null)
                    {
                        continue;
                    }
                    final LinkedList<IToken<?>> cq = store.getQueue();
                    if (cq.removeIf(t -> rm.getRequestForToken(t) == null))
                    {
                        requestSystemChanged = true;
                    }
                    final boolean resting = !c.isWorking() || c.isAsleep();
                    if (release || (resting && FreightConfig.PULL_BACK_RESTING.get()))
                    {
                        if (handBack(cq, store.getOngoingDeliveries(), queue, release ? data.assignedTokens : null, data) > 0)
                        {
                            queueChanged = true;
                            requestSystemChanged = true;
                        }
                    }
                    if (!assign)
                    {
                        continue;
                    }
                    stores.put(c.getId(), store);
                    for (final IToken<?> t : cq)
                    {
                        final IRequest<?> r = rm.getRequestForToken(t);
                        if (r != null && r.getRequest() instanceof Delivery d)
                        {
                            inFlight.merge(pos(d.getTarget().getInDimensionLocation()), 1, Integer::sum);
                        }
                    }
                    if (!resting)
                    {
                        final int maxParallel = job.getMaxParallelDeliveries();
                        batchCap = Math.max(batchCap, maxParallel);
                        states.add(new CourierState(c.getId(), data.specializations.getOrDefault(c.getId(), Specialization.GENERALIST),
                            c.getEntity().map(e -> pos(e.blockPosition())).orElse(whPos), cq.size(), maxParallel, c.getSaturation(),
                            c.getCitizenSkillHandler().getLevel(Skill.Agility), c.getCitizenSkillHandler().getLevel(Skill.Adaptability),
                            c.getCitizenSkillHandler().getLevel(Skill.Strength)));
                    }
                }
            }

            // 2. Classify the Warehouse queue.
            final Map<String, IToken<?>> byId = new HashMap<>();
            final Map<String, Integer> effective = new HashMap<>();
            final List<PlanTask> planTasks = new ArrayList<>();
            for (int idx = 0; idx < queue.size(); idx++)
            {
                final IToken<?> token = queue.get(idx);
                final String id = token.toString();
                byId.put(id, token);
                final IRequest<?> req = rm.getRequestForToken(token);
                if (req == null)
                {
                    effective.put(id, DEAD_TOKEN_PRIORITY);
                    continue;
                }
                final TaskFacts facts = facts(colony, req, raid, starving);
                final Classification c = rules.classify(facts);
                classified.put(id, c);
                final TaskBoard.Record existing = data.board.get(id);
                final long firstSeen = existing == null ? now : existing.firstSeen;
                final int eff = aging.effective(c.priorityClass(), now - firstSeen);
                effective.put(id, eff);
                if (assign && office && facts.hutPos() != 0)
                {
                    final BlockPos target = BlockPos.of(facts.hutPos());
                    if (WorldUtil.isBlockLoaded(colony.getWorld(), target))
                    {
                        final boolean due = !(req.getRequest() instanceof Pickup p) || p.getDay() <= colonyDay;
                        planTasks.add(new PlanTask(id, facts.kind() != TaskKind.PICKUP, pos(target), eff, c.priorityClass(), due, idx));
                    }
                }
            }

            // 3. Phase 2: put batches straight into couriers' queues.
            if (assign && office && !states.isEmpty() && !planTasks.isEmpty())
            {
                final Batcher.Result batches = Batcher.build(planTasks, inFlight, FreightConfig.batching(batchCap));
                final AssignmentScorer scorer = new AssignmentScorer(FreightConfig.weights(), FreightConfig.BACKHAUL_MAX.get());
                final Solver.Result result = Solver.solve(states, batches.batches(), whPos, scorer, profile.managedCouriers(), FreightConfig.SWAP_PASSES.get());
                for (final Solver.Assignment a : result.assignments())
                {
                    final LinkedList<IToken<?>> cq = stores.get(a.courier().id()).getQueue();
                    final int stops = a.scored().taken().size();
                    for (final PlanTask t : a.scored().taken())
                    {
                        final IToken<?> token = byId.get(t.id());
                        if (token != null && queue.remove(token))
                        {
                            cq.addLast(token);
                            data.assignedTokens.add(t.id());
                            data.assignNotes.put(t.id(), note(a.courier().spec(), stops, a.scored().route(), false));
                            assignedNow++;
                        }
                    }
                }
                for (final Solver.Preemption p : result.preemptions())
                {
                    final IToken<?> token = byId.get(p.task().id());
                    if (token != null && queue.remove(token))
                    {
                        final LinkedList<IToken<?>> cq = stores.get(p.courier().id()).getQueue();
                        // Never in front of the task the courier is doing now.
                        cq.add(Math.min(1, cq.size()), token);
                        data.assignedTokens.add(p.task().id());
                        data.assignNotes.put(p.task().id(), note(p.courier().spec(), 1, p.route(), true));
                        assignedNow++;
                    }
                }
                if (!result.assignments().isEmpty() || !result.preemptions().isEmpty())
                {
                    queueChanged = true;
                    requestSystemChanged = true;
                }
            }

            // 4. Phase 1 ordering for whatever is still waiting (couriers that empty their queue between passes).
            if (mayReorder && office && queue.size() > 1)
            {
                final List<QueuePlanner.Item> items = new ArrayList<>(queue.size());
                for (int idx = 0; idx < queue.size(); idx++)
                {
                    final String id = queue.get(idx).toString();
                    final Classification c = classified.get(id);
                    final TaskBoard.Record existing = data.board.get(id);
                    items.add(new QueuePlanner.Item(id, idx, effective.getOrDefault(id, DEAD_TOKEN_PRIORITY),
                        existing == null ? now : existing.firstSeen, c == null ? PriorityClass.LOW : c.priorityClass()));
                }
                final QueuePlanner.Plan p = QueuePlanner.plan(items, profile.lookahead());
                if (p.changed())
                {
                    final List<IToken<?>> newOrder = new ArrayList<>(queue.size());
                    for (final String id : p.order())
                    {
                        newOrder.add(byId.get(id));
                    }
                    queue.clear();
                    queue.addAll(newOrder);
                    queueChanged = true;
                    reordered++;
                }
                if (FreightConfig.BOOST_CRITICAL.get())
                {
                    boost(rm, byId, p.boost());
                }
            }
            if (queueChanged)
            {
                queueModule.markDirty();
            }

            // 5. Observe both queues for the board.
            for (final IToken<?> token : queue)
            {
                final IRequest<?> req = rm.getRequestForToken(token);
                if (req == null)
                {
                    continue;
                }
                final String id = token.toString();
                final TaskFacts facts = facts(colony, req, raid, starving);
                observed.add(observe(id, facts, classified.computeIfAbsent(id, k -> rules.classify(facts)), TaskBoard.Status.QUEUED, -1, req));
                tokens.put(id, token);
            }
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
                        final TaskFacts facts = facts(colony, req, raid, starving);
                        observed.add(observe(id, facts, rules.classify(facts), TaskBoard.Status.ASSIGNED, courier.getId(), req));
                        tokens.put(id, token);
                    }
                }
            }
        }

        if (release)
        {
            data.assignedTokens.clear();
        }
        data.assignedTokens.retainAll(tokens.keySet());
        data.assignNotes.keySet().retainAll(tokens.keySet());
        data.lastAssignments = assignedNow;
        if (requestSystemChanged)
        {
            rm.markDirty();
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
        if (!events.isEmpty() || reordered > 0 || assignedNow > 0)
        {
            FreightState.markDirty();
        }
        return reordered;
    }

    /**
     * Moves the not-yet-started tasks of a courier (everything after the first, and not being gathered right now)
     * back to the front of the Warehouse queue, keeping their order.
     *
     * @param only when not null, only these task ids (the ones this mod assigned)
     */
    private static int handBack(final LinkedList<IToken<?>> cq, final Set<IToken<?>> ongoing, final List<IToken<?>> warehouseQueue,
                                @Nullable final Set<String> only, final ColonyFreightData data)
    {
        final List<IToken<?>> back = new ArrayList<>();
        for (int i = 1; i < cq.size(); i++)
        {
            final IToken<?> t = cq.get(i);
            if (ongoing.contains(t) || (only != null && !only.contains(t.toString())))
            {
                continue;
            }
            back.add(t);
        }
        if (back.isEmpty())
        {
            return 0;
        }
        cq.removeAll(back);
        warehouseQueue.addAll(0, back);
        for (final IToken<?> t : back)
        {
            data.assignedTokens.remove(t.toString());
            data.assignNotes.remove(t.toString());
        }
        return back.size();
    }

    private static String note(final Specialization spec, final int stops, final double route, final boolean preempt)
    {
        return spec.key() + "|" + stops + "|" + Math.round(route) + "|" + preempt;
    }

    private static Pos pos(final BlockPos p)
    {
        return new Pos(p.getX(), p.getY(), p.getZ());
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

    private static TaskFacts facts(final IColony colony, final IRequest<?> req, final boolean raid, final int starving)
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
