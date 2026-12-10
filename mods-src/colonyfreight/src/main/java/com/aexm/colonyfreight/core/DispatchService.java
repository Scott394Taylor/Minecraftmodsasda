package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.building.BuildingFreightDock;
import com.aexm.colonyfreight.building.DockModule;
import com.aexm.colonyfreight.integration.Companions;
import com.aexm.colonyfreight.building.DepotModule;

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
import com.aexm.colonyfreight.dispatch.BoardFilter;
import com.aexm.colonyfreight.dispatch.CourierState;
import com.aexm.colonyfreight.dispatch.PlanTask;
import com.aexm.colonyfreight.dispatch.Pos;
import com.aexm.colonyfreight.dispatch.Solver;
import com.aexm.colonyfreight.dispatch.Classification;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.aexm.colonyfreight.dispatch.KpiDays;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.PriorityRules;
import com.aexm.colonyfreight.dispatch.QueuePlanner;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.dispatch.TaskFacts;
import com.aexm.colonyfreight.dispatch.TaskKind;
import com.aexm.colonyfreight.storage.Ledger;
import com.aexm.colonyfreight.storage.ReservationBook;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import net.minecraft.world.level.block.entity.BlockEntity;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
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

    /** The Dispatcher works from a Warehouse at or above the configured level (default 2). */
    public static boolean canDispatch(final IWareHouse wareHouse)
    {
        return wareHouse.getBuildingLevel() >= FreightConfig.DISPATCH_MIN_WAREHOUSE_LEVEL.get();
    }

    public static boolean dispatchActive(final IColony colony, final ColonyFreightData data)
    {
        if (!FreightConfig.ENABLED.get() || !data.enabled || dispatcher(colony, data) == null)
        {
            return false;
        }
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            if (canDispatch(wh))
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

    /** Start-to-finish age after which an unfinished pass is dropped and a fresh one starts (colony unloaded mid-pass). */
    static final long MAX_PASS_AGE_TICKS = 200;

    /** Kinds of pass step, for {@link #STEP_CLOCK}. */
    private enum StepKind
    {
        SETUP, COURIERS, CLASSIFY, SHORT_STOCK, PLAN, APPLY, REORDER, OBSERVE, BOARD, KPIS, POST
    }

    /** Recent cost per step kind, shared by all colonies: a tick starts a step only if it is expected to fit. */
    private static final StepClock STEP_CLOCK = new StepClock(StepKind.values().length);

    private record Step(StepKind kind, Runnable body)
    {
    }

    /**
     * Starts one Dispatcher scan of a colony. Nothing runs until {@link Pass#run}; the scheduler runs its steps within
     * the per-tick budget and resumes it on the next tick (spec: hard per-tick time budget; docs/06 R4).
     *
     * @param plan true when the Dispatcher's interval is reached (a Dispatcher is seated, the office exists and the
     *             colony is not in vanilla mode)
     */
    public static Pass start(final IColony colony, final ColonyFreightData data, final long now, final boolean plan)
    {
        return new Pass(colony, data, now, plan);
    }

    /**
     * One scan, cut into steps: setup, then per Warehouse couriers, classify, stock check, plan, apply, reorder and
     * observe, then board, KPIs and events. Steps run in the same tick behave exactly like one scan. When a pass
     * spans ticks, the world can change between steps, so apply skips a courier that took work by itself since the
     * plan and tokens that left the Warehouse queue, and reorder classifies tokens that arrived after classify.
     */
    public static final class Pass
    {
        private final IColony colony;
        private final ColonyFreightData data;
        private final long now;
        private final boolean plan;
        private final Deque<Step> steps = new ArrayDeque<>();

        private IRequestManager rm;
        private PriorityRules rules;
        private AgingModel aging;
        private boolean raid;
        private int starving;
        private DispatcherProfile profile;
        private boolean mayReorder;
        private boolean assign;
        private boolean release;
        private int colonyDay;
        private boolean reserve;
        private Set<BlockPos> containers;
        private Set<BlockPos> stockContainers;
        private final Map<RackKey, Integer> rackCounts = new HashMap<>();
        private ReservationBook<RackKey> book;
        private long shortHold;

        private final List<TaskBoard.Observed> observed = new ArrayList<>();
        private final Map<String, IToken<?>> tokens = new HashMap<>();
        private final Map<String, Classification> classified = new HashMap<>();
        private int reordered;
        private int assignedNow;
        private boolean requestSystemChanged;
        private long workNanos;
        private int ticks;
        /** Value of {@link #ticks} when setup ran: a later step with another value runs in a later tick. */
        private int setupTick;

        private Pass(final IColony colony, final ColonyFreightData data, final long now, final boolean plan)
        {
            this.colony = colony;
            this.data = data;
            this.now = now;
            this.plan = plan;
            steps.add(new Step(StepKind.SETUP, this::setup));
        }

        /**
         * Runs the next step, then more while each is expected to end by {@code deadline} ({@link System#nanoTime}),
         * going by the recent cost of its kind.
         *
         * @return true when the pass is finished
         */
        public boolean run(final long deadline)
        {
            if (steps.isEmpty())
            {
                return true;
            }
            final long t0 = System.nanoTime();
            try
            {
                long t = t0;
                do
                {
                    final Step step = steps.pollFirst();
                    step.body().run();
                    final long end = System.nanoTime();
                    STEP_CLOCK.record(step.kind().ordinal(), end - t);
                    t = end;
                }
                while (!steps.isEmpty() && STEP_CLOCK.fits(steps.peekFirst().kind().ordinal(), t, deadline));
            }
            finally
            {
                workNanos += System.nanoTime() - t0;
                ticks++;
            }
            return steps.isEmpty();
        }

        /** Game tick the pass started. */
        public long startTick()
        {
            return now;
        }

        /** Warehouse queues reordered (valid once finished). */
        public int reordered()
        {
            return reordered;
        }

        /** Time spent in the pass so far, over all ticks. */
        public long workNanos()
        {
            return workNanos;
        }

        /** Ticks the pass has run in. */
        public int ticks()
        {
            return ticks;
        }

        private void setup()
        {
            rm = colony.getRequestManager();
            rules = rules(data);
            aging = FreightConfig.aging();
            raid = colony.getRaiderManager().isRaided();
            starving = countStarving(colony);
            profile = plan ? profile(colony, data) : null;
            mayReorder = plan && profile != null && data.enabled && FreightConfig.ENABLED.get();
            assign = mayReorder && FreightConfig.ASSIGN_COURIERS.get();
            // Vanilla mode, no Dispatcher or assignment switched off: hand back what we queued and did not start.
            release = !assign && !data.assignedTokens.isEmpty();
            colonyDay = colony.getDay();
            // Phase 3: reservations against Warehouse rack stock.
            reserve = assign && FreightConfig.RESERVE_STOCK.get();
            containers = StockService.warehouseContainers(colony);
            // Phase 4: Depot racks are reserved the same way (deliveries out of a Depot start at its rack).
            stockContainers = new HashSet<>(containers);
            stockContainers.addAll(DepotService.containers(colony));
            shortHold = FreightConfig.SHORT_HOLD_TICKS.get();
            setupTick = ticks;
            PassProfile.mark(PassProfile.Section.SETUP);
            book = reserve ? reservations(colony, data, rm, stockContainers, rackCounts, now) : null;
            PassProfile.mark(PassProfile.Section.RESERVATIONS);

            for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
            {
                final WarehouseRequestQueueModule queueModule = wh.getModule(WarehouseRequestQueueModule.class);
                if (queueModule == null)
                {
                    continue;
                }
                final Wh w = new Wh(wh, queueModule);
                steps.add(new Step(StepKind.COURIERS, () -> w.step(w::couriers)));
                steps.add(new Step(StepKind.CLASSIFY, () -> w.step(w::classify)));
                steps.add(new Step(StepKind.SHORT_STOCK, () -> w.step(w::shortStock)));
                steps.add(new Step(StepKind.PLAN, () -> w.step(w::plan)));
                steps.add(new Step(StepKind.APPLY, () -> w.step(w::apply)));
                steps.add(new Step(StepKind.REORDER, () -> w.step(w::reorder)));
                steps.add(new Step(StepKind.OBSERVE, () -> w.step(w::observe)));
            }
            steps.add(new Step(StepKind.BOARD, this::board));
            steps.add(new Step(StepKind.KPIS, this::kpis));
            steps.add(new Step(StepKind.POST, this::post));
        }

        /** Effective priority of a Warehouse queue task (dead tokens sort last). */
        private int effectiveOf(final String id, final Classification c)
        {
            final TaskBoard.Record existing = data.board.get(id);
            final long firstSeen = existing == null ? now : existing.firstSeen;
            return aging.effective(c.priorityClass(), now - firstSeen) + (data.pinned.contains(id) ? FreightConfig.PIN_BONUS.get() : 0);
        }

        /** The state of one Warehouse across its steps. */
        private final class Wh
        {
            private final IWareHouse wh;
            private final WarehouseRequestQueueModule queueModule;
            private final List<IToken<?>> queue;
            private final boolean office;
            private final Pos whPos;
            private boolean queueChanged;
            private boolean gone;

            private final List<CourierState> states = new ArrayList<>();
            private final Map<Integer, IRequestSystemDeliveryManJobDataStore> stores = new HashMap<>();
            private final Map<Integer, ICitizenData> citizens = new HashMap<>();
            /** Tasks waiting (not being gathered) in each planned courier's queue when the plan was made. */
            private final Map<Integer, Integer> waitingAtPlan = new HashMap<>();
            private final Map<Pos, Integer> inFlight = new HashMap<>();
            private int batchCap = 1;
            @Nullable
            private CourierAssignmentModule couriers;

            private final Map<String, IToken<?>> byId = new HashMap<>();
            private final Map<String, Integer> effective = new HashMap<>();
            private final List<PlanTask> planTasks = new ArrayList<>();
            private final Map<String, Need> needs = new HashMap<>();
            @Nullable
            private Solver.Result result;

            private Wh(final IWareHouse wh, final WarehouseRequestQueueModule queueModule)
            {
                this.wh = wh;
                this.queueModule = queueModule;
                this.queue = queueModule.getMutableRequestList();
                this.office = canDispatch(wh);
                this.whPos = pos(wh.getPosition());
            }

            /** Runs a step unless the Warehouse was removed since the pass started. */
            private void step(final Runnable body)
            {
                if (!gone && colony.getServerBuildingManager().getBuilding(wh.getPosition()) != wh)
                {
                    gone = true;
                }
                if (!gone)
                {
                    body.run();
                }
            }

            // 1. Couriers: clean dead tokens, hand back work of resting couriers, collect planner state.
            private void couriers()
            {
                couriers = wh.getModule(CourierAssignmentModule.class);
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
                        citizens.put(c.getId(), c);
                        final Set<Pos> serving = new HashSet<>();
                        for (final IToken<?> t : cq)
                        {
                            final IRequest<?> r = rm.getRequestForToken(t);
                            if (r != null && r.getRequest() instanceof Delivery d)
                            {
                                final Pos to = pos(d.getTarget().getInDimensionLocation());
                                inFlight.merge(to, 1, Integer::sum);
                                serving.add(to);
                            }
                        }
                        if (!resting)
                        {
                            final int maxParallel = job.getMaxParallelDeliveries();
                            batchCap = Math.max(batchCap, maxParallel);
                            // Phase 6 benchmark: filling queues ahead left tasks waiting behind one busy courier while
                            // others stood idle (+75% mean lead time). Without fillAhead a courier with tasks still
                            // waiting (not in hand yet) shows a full queue, so it gets no new batch; Critical
                            // preemption ignores this.
                            final int waiting = waiting(cq, store.getOngoingDeliveries());
                            waitingAtPlan.put(c.getId(), waiting);
                            int queued = cq.size();
                            if (!FreightConfig.FILL_AHEAD.get() && waiting > 0)
                            {
                                queued = Math.max(queued, CourierState.fullDepth(maxParallel, FreightConfig.BACKHAUL_MAX.get()));
                            }
                            states.add(new CourierState(c.getId(), data.specializations.getOrDefault(c.getId(), Specialization.GENERALIST),
                                c.getEntity().map(e -> pos(e.blockPosition())).orElse(whPos), queued, maxParallel, c.getSaturation(),
                                c.getCitizenSkillHandler().getLevel(Skill.Agility), c.getCitizenSkillHandler().getLevel(Skill.Adaptability),
                                c.getCitizenSkillHandler().getLevel(Skill.Strength), serving));
                        }
                    }
                }
                PassProfile.mark(PassProfile.Section.COURIERS);
            }

            // 2. Classify the Warehouse queue.
            private void classify()
            {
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
                    final int eff = effectiveOf(id, c);
                    effective.put(id, eff);
                    if (assign && office && facts.hutPos() != 0)
                    {
                        final BlockPos target = BlockPos.of(facts.hutPos());
                        if (WorldUtil.isBlockLoaded(colony.getWorld(), target))
                        {
                            final boolean due = !(req.getRequest() instanceof Pickup p) || p.getDay() <= colonyDay;
                            planTasks.add(new PlanTask(id, req.getRequest() instanceof Delivery, pos(target), eff, c.priorityClass(), due, idx));
                            if (reserve && req.getRequest() instanceof Delivery d && stockContainers.contains(d.getStart().getInDimensionLocation()))
                            {
                                needs.put(id, new Need(new RackKey(d.getStart().getInDimensionLocation().asLong(), new ItemStorage(d.getStack())),
                                    d.getStack().getCount()));
                            }
                        }
                    }
                }
                PassProfile.mark(PassProfile.Section.CLASSIFY);
            }

            // 3a. Phase 3: deliveries out of a rack are planned only while the rack still covers them after every
            //     earlier reservation (most urgent first). Short ones stay in the Warehouse queue.
            private void shortStock()
            {
                if (reserve && office && !states.isEmpty() && !needs.isEmpty())
                {
                    final List<PlanTask> urgent = new ArrayList<>(planTasks);
                    urgent.sort(Comparator.comparingInt((PlanTask t) -> -t.effective()).thenComparingInt(PlanTask::queueIndex));
                    final Set<String> shortIds = new HashSet<>();
                    for (final PlanTask t : urgent)
                    {
                        final Need need = needs.get(t.id());
                        if (need == null)
                        {
                            continue;
                        }
                        final int onHand = rackCount(colony, need.key(), rackCounts);
                        if (onHand < 0 || book.tryReserve(need.key(), need.qty(), onHand))
                        {
                            data.shortSince.remove(t.id());
                        }
                        else
                        {
                            shortIds.add(t.id());
                            data.shortSince.putIfAbsent(t.id(), now);
                        }
                    }
                    planTasks.removeIf(t -> shortIds.contains(t.id()));
                }
                PassProfile.mark(PassProfile.Section.SHORT_STOCK);
            }

            // 3. Phase 2: batch and assign (pure computation on what steps 1-3a collected).
            private void plan()
            {
                if (assign && office && !states.isEmpty() && !planTasks.isEmpty())
                {
                    final Batcher.Result batches = Batcher.build(planTasks, inFlight, FreightConfig.batching(batchCap));
                    PassProfile.mark(PassProfile.Section.BATCH);
                    // Phase 5: companion route costs and crew affinity (straight lines / MineColonies partners without companions).
                    final AssignmentScorer scorer = new AssignmentScorer(FreightConfig.weights(), FreightConfig.BACKHAUL_MAX.get(),
                        Companions.routeMetric(colony), Companions.crew(colony));
                    result = Solver.solve(states, batches.batches(), whPos, scorer, profile.managedCouriers(), FreightConfig.SWAP_PASSES.get());
                    PassProfile.mark(PassProfile.Section.SOLVE);
                }
            }

            /** The courier's store if it may still take the planned work now, else null. */
            @Nullable
            private IRequestSystemDeliveryManJobDataStore ready(final int courierId, final boolean preempt)
            {
                final ICitizenData c = citizens.get(courierId);
                final IRequestSystemDeliveryManJobDataStore store = stores.get(courierId);
                if (c == null || store == null || !(c.getJob() instanceof JobDeliveryman) || !c.isWorking() || c.isAsleep())
                {
                    return null;
                }
                // Took work from the Warehouse queue by itself since the plan (only possible across ticks).
                if (!preempt && waiting(store.getQueue(), store.getOngoingDeliveries()) > waitingAtPlan.getOrDefault(courierId, 0))
                {
                    return null;
                }
                return store;
            }

            /** True unless {@code live} is set and the task's rack no longer covers it after what is already reserved. */
            private boolean covered(@Nullable final ReservationBook<RackKey> live, final Map<RackKey, Integer> counts, final String id)
            {
                final Need need = needs.get(id);
                if (live == null || need == null)
                {
                    return true;
                }
                final int onHand = rackCount(colony, need.key(), counts);
                if (onHand < 0 || live.tryReserve(need.key(), need.qty(), onHand))
                {
                    return true;
                }
                data.shortSince.putIfAbsent(id, now);
                return false;
            }

            // 3. Phase 2: move the planned tokens into couriers' queues.
            private void apply()
            {
                if (result == null)
                {
                    PassProfile.mark(PassProfile.Section.MOVE);
                    return;
                }
                final Map<Integer, IRequestSystemDeliveryManJobDataStore> ready = new HashMap<>();
                for (final Solver.Assignment a : result.assignments())
                {
                    ready.computeIfAbsent(a.courier().id(), id -> ready(id, false));
                }
                // Phase 3 across ticks: couriers may have taken rack stock by themselves since the stock check, so
                // check every rack delivery again against what the racks hold and what couriers are sent for now.
                final Map<RackKey, Integer> liveCounts = new HashMap<>();
                final ReservationBook<RackKey> live = reserve && ticks != setupTick && !needs.isEmpty()
                    ? reservations(colony, data, rm, stockContainers, liveCounts, now) : null;
                boolean moved = false;
                for (final Solver.Assignment a : result.assignments())
                {
                    final IRequestSystemDeliveryManJobDataStore store = ready.get(a.courier().id());
                    if (store == null)
                    {
                        continue;
                    }
                    final LinkedList<IToken<?>> cq = store.getQueue();
                    final int stops = a.scored().taken().size();
                    for (final PlanTask t : a.scored().taken())
                    {
                        final IToken<?> token = byId.get(t.id());
                        if (token != null && covered(live, liveCounts, t.id()) && queue.remove(token))
                        {
                            cq.addLast(token);
                            data.assignedTokens.add(t.id());
                            data.assignNotes.put(t.id(), note(a.courier().spec(), stops, a.scored().route(), false));
                            assignedNow++;
                            moved = true;
                        }
                    }
                }
                for (final Solver.Preemption p : result.preemptions())
                {
                    final IRequestSystemDeliveryManJobDataStore store = ready(p.courier().id(), true);
                    final IToken<?> token = byId.get(p.task().id());
                    if (store != null && token != null && covered(live, liveCounts, p.task().id()) && queue.remove(token))
                    {
                        final LinkedList<IToken<?>> cq = store.getQueue();
                        // Never in front of the task the courier is doing now.
                        cq.add(Math.min(1, cq.size()), token);
                        data.assignedTokens.add(p.task().id());
                        data.assignNotes.put(p.task().id(), note(p.courier().spec(), 1, p.route(), true));
                        assignedNow++;
                        moved = true;
                    }
                }
                if (moved)
                {
                    queueChanged = true;
                    requestSystemChanged = true;
                }
                PassProfile.mark(PassProfile.Section.MOVE);
            }

            // 4. Phase 1 ordering for whatever is still waiting (couriers that empty their queue between passes).
            private void reorder()
            {
                if (mayReorder && office && queue.size() > 1)
                {
                    final List<QueuePlanner.Item> items = new ArrayList<>(queue.size());
                    for (int idx = 0; idx < queue.size(); idx++)
                    {
                        final IToken<?> token = queue.get(idx);
                        final String id = token.toString();
                        if (!effective.containsKey(id))
                        {
                            // Arrived after classify (the pass spans ticks): classify it now so it keeps its place.
                            byId.put(id, token);
                            final IRequest<?> req = rm.getRequestForToken(token);
                            if (req == null)
                            {
                                effective.put(id, DEAD_TOKEN_PRIORITY);
                            }
                            else
                            {
                                final Classification c = rules.classify(facts(colony, req, raid, starving));
                                classified.put(id, c);
                                effective.put(id, effectiveOf(id, c));
                            }
                        }
                        final Classification c = classified.get(id);
                        final TaskBoard.Record existing = data.board.get(id);
                        final Long shortAt = data.shortSince.get(id);
                        // A short delivery waits behind the rest for a while (its rack may refill), then is left to MineColonies.
                        final int demote = shortAt != null && now - shortAt < shortHold ? SHORT_DEMOTION : 0;
                        items.add(new QueuePlanner.Item(id, idx, effective.get(id) - demote,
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
                PassProfile.mark(PassProfile.Section.REORDER);
            }

            // 5. Observe both queues for the board.
            private void observe()
            {
                for (final IToken<?> token : queue)
                {
                    final IRequest<?> req = rm.getRequestForToken(token);
                    if (req == null)
                    {
                        continue;
                    }
                    final String id = token.toString();
                    final TaskFacts facts = facts(colony, req, raid, starving);
                    observed.add(DispatchService.observe(id, facts, classified.computeIfAbsent(id, k -> rules.classify(facts)), TaskBoard.Status.QUEUED, -1, req));
                    tokens.put(id, token);
                    rememberMove(data, id, req, containers);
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
                            observed.add(DispatchService.observe(id, facts, rules.classify(facts), TaskBoard.Status.ASSIGNED, courier.getId(), req));
                            tokens.put(id, token);
                            rememberMove(data, id, req, containers);
                        }
                    }
                }
                PassProfile.mark(PassProfile.Section.OBSERVE);
            }
        }

        private List<TaskBoard.Event> events = List.of();

        private void board()
        {
            if (release)
            {
                data.assignedTokens.clear();
            }
            data.assignedTokens.retainAll(tokens.keySet());
            data.assignNotes.keySet().retainAll(tokens.keySet());
            if (data.pinned.retainAll(tokens.keySet()))
            {
                FreightState.markDirty();
            }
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

            events = data.board.update(observed, failed, now);
            logFinishedMoves(data, events, now);
            data.moves.keySet().retainAll(tokens.keySet());
            data.shortSince.keySet().retainAll(tokens.keySet());
            final int pinBonus = FreightConfig.PIN_BONUS.get();
            for (final TaskBoard.Record r : data.board.records())
            {
                r.effective = aging.effective(r.classification.priorityClass(), now - r.firstSeen) + (data.pinned.contains(r.id) ? pinBonus : 0);
            }
            PassProfile.mark(PassProfile.Section.BOARD);
        }

        private void kpis()
        {
            sampleKpis(colony, data, rm, now);
            PassProfile.mark(PassProfile.Section.KPIS);
        }

        private void post()
        {
            DispatchService.post(colony, events);
            if (!events.isEmpty() || reordered > 0 || assignedNow > 0)
            {
                FreightState.markDirty();
            }
            PassProfile.mark(PassProfile.Section.POST);
        }
    }

    /** A (rack position, item) pair; ItemStorage matches items the way the courier AI checks the rack. */
    private record RackKey(long rack, ItemStorage storage)
    {
    }

    private record Need(RackKey key, int qty)
    {
    }

    /** Effective priority taken off a short delivery while it is held, so it sorts behind work that can be done. */
    private static final int SHORT_DEMOTION = 100_000;

    /**
     * Phase 3: every delivery out of a Warehouse rack already in a courier's queue and not being gathered yet
     * holds a reservation. Racks where couriers were already sent for more than they hold are reported.
     */
    private static ReservationBook<RackKey> reservations(final IColony colony, final ColonyFreightData data, final IRequestManager rm,
                                                        final Set<BlockPos> containers, final Map<RackKey, Integer> rackCounts, final long now)
    {
        final ReservationBook<RackKey> book = new ReservationBook<>();
        final Map<RackKey, String> names = new HashMap<>();
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final CourierAssignmentModule couriers = wh.getModule(CourierAssignmentModule.class);
            if (couriers == null)
            {
                continue;
            }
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
                final Set<IToken<?>> ongoing = store.getOngoingDeliveries();
                for (final IToken<?> t : store.getQueue())
                {
                    if (ongoing.contains(t))
                    {
                        continue;
                    }
                    final IRequest<?> r = rm.getRequestForToken(t);
                    if (r != null && r.getRequest() instanceof Delivery d && containers.contains(d.getStart().getInDimensionLocation()))
                    {
                        final RackKey key = new RackKey(d.getStart().getInDimensionLocation().asLong(), new ItemStorage(d.getStack()));
                        book.reserve(key, d.getStack().getCount());
                        names.putIfAbsent(key, StockService.itemId(d.getStack()));
                    }
                }
            }
        }
        final Map<RackKey, Integer> over = book.overReserved(k -> {
            final int count = rackCount(colony, k, rackCounts);
            return count < 0 ? Integer.MAX_VALUE : count;
        });
        for (final Map.Entry<RackKey, Integer> e : over.entrySet())
        {
            final String item = names.getOrDefault(e.getKey(), "?");
            final boolean known = data.reservationIssues.stream()
                .anyMatch(i -> i.rack() == e.getKey().rack() && i.item().equals(item) && now - i.tick() < 1200);
            if (!known)
            {
                data.addReservationIssue(new ColonyFreightData.ReservationIssue(now, e.getKey().rack(), item, e.getValue()));
            }
        }
        return book;
    }

    /** What the rack at {@code key.rack} holds of the item, or -1 when it is not loaded or not a rack. */
    private static int rackCount(final IColony colony, final RackKey key, final Map<RackKey, Integer> cache)
    {
        return cache.computeIfAbsent(key, k -> {
            final BlockPos pos = BlockPos.of(k.rack());
            if (!WorldUtil.isBlockLoaded(colony.getWorld(), pos))
            {
                return -1;
            }
            final BlockEntity be = colony.getWorld().getBlockEntity(pos);
            return be instanceof AbstractTileEntityRack rack ? rack.getCount(k.storage()) : -1;
        });
    }

    private static void rememberMove(final ColonyFreightData data, final String id, final IRequest<?> req, final Set<BlockPos> containers)
    {
        if (req.getRequest() instanceof Delivery d)
        {
            final BlockPos from = d.getStart().getInDimensionLocation();
            data.moves.put(id, new ColonyFreightData.Move(from.asLong(), d.getTarget().getInDimensionLocation().asLong(),
                StockService.itemId(d.getStack()), d.getStack().getCount(), containers.contains(from)));
        }
    }

    /** Ledger: one entry per delivery that finished (not failed) since the last scan. */
    private static void logFinishedMoves(final ColonyFreightData data, final List<TaskBoard.Event> events, final long now)
    {
        for (final TaskBoard.Event e : events)
        {
            if (e.type() != TaskBoard.EventType.COMPLETED)
            {
                continue;
            }
            final ColonyFreightData.Move m = data.moves.get(e.record().id);
            if (m != null)
            {
                data.ledger.add(new Ledger.Entry(now, m.fromWarehouse() ? Ledger.Kind.OUT : Ledger.Kind.MOVE, m.item(), m.qty(), m.from(), m.to(),
                    e.record().id, e.record().courierId));
                if (data.ledgerStartTick < 0)
                {
                    data.ledgerStartTick = now;
                }
            }
            if (e.record().kind != TaskKind.PICKUP && e.record().kind != TaskKind.PUT_AWAY)
            {
                // Phase 6 KPI: one finished delivery = one delivered stack (MineColonies deliveries carry one stack).
                data.kpiDays.addStacks(now, 1);
            }
        }
    }

    // ---------------------------------------------------------------- Phase 6: KPIs and manual task actions

    /** Longest gap between two KPI samples that still counts in full (a colony that was unloaded does not). */
    private static final long MAX_KPI_GAP = 1200;

    /**
     * Phase 6 KPI sampling, once per scan (both modes, so vanilla and dispatch can be compared): courier utilization
     * and distance, backlog by class, and new stockouts (requests MineColonies handed to the player).
     */
    private static void sampleKpis(final IColony colony, final ColonyFreightData data, final IRequestManager rm, final long now)
    {
        final long dt = data.lastKpiTick < 0 ? 0 : Math.min(MAX_KPI_GAP, Math.max(0, now - data.lastKpiTick));
        data.lastKpiTick = now;
        final double maxSpeed = FreightConfig.COURIER_MAX_SPEED.get();
        final Set<Integer> seenCouriers = new HashSet<>();
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final CourierAssignmentModule couriers = wh.getModule(CourierAssignmentModule.class);
            if (couriers == null)
            {
                continue;
            }
            for (final ICitizenData c : couriers.getAssignedCitizen())
            {
                if (!(c.getJob() instanceof JobDeliveryman job) || !seenCouriers.add(c.getId()))
                {
                    continue;
                }
                final Pos here = c.getEntity().map(e -> pos(e.blockPosition())).orElse(null);
                final Pos before = here == null ? null : data.lastCourierPos.put(c.getId(), here);
                final double moved = here == null || before == null ? -1 : here.dist(before);
                final boolean awake = !c.isAsleep() && here != null;
                final boolean busy = !job.getTaskQueue().isEmpty();
                data.kpiDays.sampleCourier(now, dt, awake, busy, moved, maxSpeed);
                final double[] mine = data.courierToday.computeIfAbsent(c.getId(), k -> new double[4]);
                final long today = KpiDays.dayOf(now);
                if (mine[0] != today)
                {
                    Arrays.fill(mine, 0);
                    mine[0] = today;
                }
                if (awake && dt > 0)
                {
                    mine[1] += dt;
                    mine[2] += busy ? dt : 0;
                }
                if (moved > 0 && moved <= maxSpeed * dt + 2.0)
                {
                    mine[3] += moved;
                }
            }
        }
        data.lastCourierPos.keySet().retainAll(seenCouriers);
        data.courierToday.keySet().retainAll(seenCouriers);

        final int[] backlog = new int[PriorityClass.values().length];
        for (final TaskBoard.Record r : data.board.records())
        {
            backlog[r.classification.priorityClass().ordinal()]++;
        }
        data.kpiDays.setBacklog(now, backlog);

        final Set<String> atPlayer = new HashSet<>();
        try
        {
            for (final IToken<?> t : rm.getPlayerResolver().getAllAssignedRequests())
            {
                atPlayer.add(t.toString());
            }
        }
        catch (final RuntimeException e)
        {
            return;
        }
        int fresh = 0;
        for (final String id : atPlayer)
        {
            if (data.stockoutSeen.add(id))
            {
                fresh++;
            }
        }
        data.stockoutSeen.retainAll(atPlayer);
        if (fresh > 0)
        {
            data.kpiDays.addStockouts(now, fresh);
        }
    }

    /** Results of a manual action from the Dispatch tab. */
    public enum ManualResult
    {
        OK,
        GONE,
        STARTED,
        NO_COURIER,
        NOT_ACTIVE
    }

    /** The live MineColonies token of a board task, from the last scan; null when the task is gone. */
    @Nullable
    public static IToken<?> token(final IColony colony, final String taskId)
    {
        return LAST_TOKENS.getOrDefault(FreightState.key(colony), Map.of()).get(taskId);
    }

    /** Pins or unpins a task: +pinBonus effective priority until it leaves the board. */
    public static ManualResult pin(final IColony colony, final ColonyFreightData data, final String taskId)
    {
        if (token(colony, taskId) == null)
        {
            return ManualResult.GONE;
        }
        if (!data.pinned.remove(taskId))
        {
            data.pinned.add(taskId);
        }
        data.nextScanTick = 0;
        FreightState.markDirty();
        return ManualResult.OK;
    }

    /**
     * Cancels the request a task belongs to, the same way MineColonies' own clipboard and request windows do: only a
     * top-level request can be cancelled there, so this walks up from the courier task (a delivery is a child of the
     * hut's request) to the request the hut made and cancels that.
     */
    public static ManualResult cancel(final IColony colony, final String taskId)
    {
        final IToken<?> token = token(colony, taskId);
        final IRequestManager rm = colony.getRequestManager();
        IRequest<?> req = token == null ? null : rm.getRequestForToken(token);
        if (req == null)
        {
            return ManualResult.GONE;
        }
        for (int guard = 0; guard < 16 && req.hasParent(); guard++)
        {
            final IRequest<?> parent;
            try
            {
                parent = rm.getRequestForToken(req.getParent());
            }
            catch (final IllegalArgumentException e)
            {
                break;
            }
            if (parent == null)
            {
                break;
            }
            req = parent;
        }
        try
        {
            rm.updateRequestState(req.getId(), RequestState.CANCELLED);
        }
        catch (final IllegalArgumentException e)
        {
            return ManualResult.GONE;
        }
        return ManualResult.OK;
    }

    /**
     * Moves a task that no courier has started to the next courier of the same Warehouse (ascending citizen id,
     * wrapping), right behind that courier's current task. Only in dispatch mode, where the Dispatcher owns couriers'
     * queues; in vanilla mode MineColonies does.
     */
    public static ManualResult reassign(final IColony colony, final ColonyFreightData data, final String taskId)
    {
        if (!dispatchActive(colony, data) || !FreightConfig.ASSIGN_COURIERS.get())
        {
            return ManualResult.NOT_ACTIVE;
        }
        final IToken<?> token = token(colony, taskId);
        if (token == null || colony.getRequestManager().getRequestForToken(token) == null)
        {
            return ManualResult.GONE;
        }
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final WarehouseRequestQueueModule queueModule = wh.getModule(WarehouseRequestQueueModule.class);
            final CourierAssignmentModule couriers = wh.getModule(CourierAssignmentModule.class);
            if (queueModule == null || couriers == null)
            {
                continue;
            }
            final List<IToken<?>> queue = queueModule.getMutableRequestList();
            final Map<Integer, IRequestSystemDeliveryManJobDataStore> stores = new HashMap<>();
            int holder = -1;
            for (final ICitizenData c : couriers.getAssignedCitizen())
            {
                if (!(c.getJob() instanceof JobDeliveryman job) || !c.isWorking() || c.isAsleep())
                {
                    continue;
                }
                final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(colony, c.getId(), job);
                if (store == null)
                {
                    continue;
                }
                stores.put(c.getId(), store);
                final LinkedList<IToken<?>> cq = store.getQueue();
                final int at = cq.indexOf(token);
                if (at >= 0)
                {
                    if (at == 0 || store.getOngoingDeliveries().contains(token))
                    {
                        return ManualResult.STARTED;
                    }
                    holder = c.getId();
                }
            }
            final boolean inQueue = queue.contains(token);
            if (holder < 0 && !inQueue)
            {
                continue;
            }
            final int next = BoardFilter.nextCourier(new ArrayList<>(stores.keySet()), holder);
            if (next < 0)
            {
                return ManualResult.NO_COURIER;
            }
            if (holder >= 0)
            {
                stores.get(holder).getQueue().remove(token);
            }
            else
            {
                queue.remove(token);
                queueModule.markDirty();
            }
            final LinkedList<IToken<?>> target = stores.get(next).getQueue();
            target.add(Math.min(1, target.size()), token);
            data.assignedTokens.add(taskId);
            data.assignNotes.put(taskId, "manual|1|0|false");
            colony.getRequestManager().markDirty();
            data.nextScanTick = 0;
            return ManualResult.OK;
        }
        return ManualResult.GONE;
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

    /** Tasks in a courier's queue that are not in its hands yet. */
    private static int waiting(final LinkedList<IToken<?>> cq, final Set<IToken<?>> ongoing)
    {
        int n = 0;
        for (final IToken<?> t : cq)
        {
            if (!ongoing.contains(t))
            {
                n++;
            }
        }
        return n;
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
        boolean urgentRestock = false;
        boolean dockFull = false;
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
                else if (kind == TaskKind.DELIVERY && b instanceof BuildingDepot depot)
                {
                    // Phase 4: Warehouse to Depot is replenishment (Low, Normal when the Depot runs low).
                    kind = TaskKind.REPLENISHMENT;
                    final DepotModule module = depot.depotModule();
                    urgentRestock = module != null && itemId != null && module.isUrgent(itemId);
                }
                else if (kind == TaskKind.PICKUP && b instanceof BuildingFreightDock dock)
                {
                    // Phase 5: a pickup from a Freight Dock carries received freight to the Warehouse.
                    kind = TaskKind.PUT_AWAY;
                    final DockModule module = dock.dockModule();
                    dockFull = module != null && module.isFull();
                }
            }
        }
        return new TaskFacts(kind, buildingType, hut == null ? 0 : hut.asLong(), itemId, food, nativePriority, raid, starving, urgentRestock,
            dockFull);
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
