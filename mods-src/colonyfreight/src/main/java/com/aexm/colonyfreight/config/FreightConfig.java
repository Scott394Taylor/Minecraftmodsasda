package com.aexm.colonyfreight.config;

import com.aexm.colonyfreight.dispatch.AgingModel;
import com.aexm.colonyfreight.dispatch.AssignmentScorer;
import com.aexm.colonyfreight.dispatch.Batcher;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Server (per-world) settings: saves/&lt;world&gt;/serverconfig/colonyfreight-server.toml.
 * Per-colony settings (on/off, Dispatcher, priority rules) live in the save file instead.
 */
public final class FreightConfig
{
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.IntValue TICK_BUDGET_MICROS;
    public static final ModConfigSpec.IntValue SCAN_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue DISPATCH_MIN_WAREHOUSE_LEVEL;
    public static final ModConfigSpec.IntValue AGING_STEP_TICKS;
    public static final ModConfigSpec.IntValue AGING_PER_STEP;
    public static final ModConfigSpec.IntValue AGING_CAP;
    public static final ModConfigSpec.BooleanValue BOOST_CRITICAL;
    public static final ModConfigSpec.DoubleValue STARVING_SATURATION;
    public static final ModConfigSpec.IntValue KPI_SAMPLES;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> ON_TIME_TARGETS;
    public static final ModConfigSpec.DoubleValue COURIER_MAX_SPEED;
    public static final ModConfigSpec.IntValue PIN_BONUS;
    public static final ModConfigSpec.IntValue MAP_LINES;

    // Phase 2: assignment
    public static final ModConfigSpec.BooleanValue ASSIGN_COURIERS;
    public static final ModConfigSpec.BooleanValue PULL_BACK_RESTING;
    public static final ModConfigSpec.BooleanValue FILL_AHEAD;
    public static final ModConfigSpec.IntValue WAVE_STACKS;
    public static final ModConfigSpec.IntValue BACKHAUL_MAX;
    public static final ModConfigSpec.IntValue BACKHAUL_RADIUS;
    public static final ModConfigSpec.IntValue LOOP_MAX;
    public static final ModConfigSpec.IntValue LOOP_RADIUS;
    public static final ModConfigSpec.IntValue SWAP_PASSES;
    public static final ModConfigSpec.ConfigValue<List<? extends Double>> SCORE_WEIGHTS;

    // Phase 3: storage
    public static final ModConfigSpec.BooleanValue RESERVE_STOCK;
    public static final ModConfigSpec.IntValue SHORT_HOLD_TICKS;
    public static final ModConfigSpec.IntValue STOCK_SCAN_TICKS;
    public static final ModConfigSpec.BooleanValue DAILY_COUNT;
    public static final ModConfigSpec.IntValue LEDGER_MAX_ENTRIES;
    public static final ModConfigSpec.IntValue LEDGER_MAX_DAYS;
    public static final ModConfigSpec.IntValue ABC_WINDOW_DAYS;
    public static final ModConfigSpec.IntValue DEAD_STOCK_DAYS;
    public static final ModConfigSpec.DoubleValue OVERFLOW_FILL;

    public static final ModConfigSpec.IntValue HUTS_PER_DISTRICT;
    public static final ModConfigSpec.IntValue KMEANS_ITERATIONS;
    public static final ModConfigSpec.DoubleValue DISTRICT_MATCH_RADIUS;
    public static final ModConfigSpec.IntValue DISTRICT_RECOMPUTE_TICKS;
    public static final ModConfigSpec.BooleanValue DEPOTS_SERVE;
    public static final ModConfigSpec.BooleanValue DEPOTS_RESTOCK;
    public static final ModConfigSpec.IntValue DEPOT_TICKS;
    public static final ModConfigSpec.IntValue DEMAND_DAYS;
    public static final ModConfigSpec.DoubleValue DEPOT_COVER_DAYS;
    public static final ModConfigSpec.DoubleValue DEPOT_MIN_DAILY;
    public static final ModConfigSpec.IntValue DEPOT_MAX_AUTO_ITEMS;
    public static final ModConfigSpec.DoubleValue DEPOT_FILL_LIMIT;
    public static final ModConfigSpec.DoubleValue DEPOT_SAFETY_Z;
    public static final ModConfigSpec.BooleanValue DEPOT_ROUND_UP;
    public static final ModConfigSpec.DoubleValue DEPOT_DEFAULT_LEAD_DAYS;
    // Phase 5: Freight Dock.
    public static final ModConfigSpec.BooleanValue DOCKS_RECEIVE;
    public static final ModConfigSpec.BooleanValue DOCKS_PUT_AWAY;
    public static final ModConfigSpec.BooleanValue DOCK_FORCE_PICKUP;
    public static final ModConfigSpec.IntValue DOCK_TICKS;
    public static final ModConfigSpec.DoubleValue DOCK_URGENT_FILL;
    // Phase 5: companion mods.
    public static final ModConfigSpec.BooleanValue COMPANION_ROUTE_COSTS;
    public static final ModConfigSpec.DoubleValue ROUTE_COST_MAX_FACTOR;
    public static final ModConfigSpec.BooleanValue COMPANION_CREW_AFFINITY;
    public static final ModConfigSpec.DoubleValue NATIVE_PARTNER_AFFINITY;
    public static final ModConfigSpec.DoubleValue WEIGHT_PAIR;
    public static final ModConfigSpec.BooleanValue COMPANION_PLANNED_DEMAND;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("general");
        ENABLED = b.comment("Master switch. False = every colony runs native MineColonies courier behaviour; saved data is kept.")
            .define("enabled", true);
        TICK_BUDGET_MICROS = b.comment("Hard budget for Colony Freight per server tick, in microseconds (1000 = 1 ms).",
                "Work that does not fit waits for the next tick.")
            .defineInRange("tickBudgetMicros", 1000, 100, 20000);
        SCAN_INTERVAL_TICKS = b.comment("How often the task board of a colony WITHOUT a Dispatcher is refreshed (KPIs only, no reordering).")
            .defineInRange("scanIntervalTicks", 100, 20, 1200);
        DISPATCH_MIN_WAREHOUSE_LEVEL = b.comment("Warehouse level from which the Dispatcher works (the Dispatch tab lives in the Warehouse window; spec: level 2+).")
            .defineInRange("dispatchMinWarehouseLevel", 2, 1, 5);
        b.pop();

        b.push("priority");
        AGING_STEP_TICKS = b.comment("Aging: ticks per step (600 = 30 s).")
            .defineInRange("agingStepTicks", AgingModel.DEFAULT.stepTicks(), 20, 72000);
        AGING_PER_STEP = b.comment("Aging: effective priority added per step.")
            .defineInRange("agingPerStep", AgingModel.DEFAULT.perStep(), 0, 1000);
        AGING_CAP = b.comment("Aging: maximum bonus. Keep below 2000 so aged Normal work never passes Critical work.")
            .defineInRange("agingCap", AgingModel.DEFAULT.cap(), 0, 10000);
        BOOST_CRITICAL = b.comment("Raise MineColonies' own priority of Critical requests to its aging maximum (14),",
                "using the same public method MineColonies' aging uses. Makes Critical work win even against nearby tasks.")
            .define("boostCritical", true);
        STARVING_SATURATION = b.comment("A citizen at or below this saturation counts as starving (food deliveries become Critical).")
            .defineInRange("starvingSaturation", 2.0, 0.0, 20.0);
        b.pop();

        b.push("assignment");
        ASSIGN_COURIERS = b.comment("Phase 2: the Dispatcher puts batches straight into couriers' own queues (true),",
                "or only reorders the Warehouse queue as in Phase 1 (false).")
            .define("assignCouriers", true);
        PULL_BACK_RESTING = b.comment("Move not-yet-started tasks of a sleeping or resting courier back to the Warehouse queue,",
                "so another courier takes them (MineColonies fails a resting courier's queued tasks after a while).")
            .define("pullBackResting", true);
        FILL_AHEAD = b.comment("Give a courier its next trip while tasks are still waiting in its queue (Phase 2 behaviour).",
                "False (default since the Phase 6 benchmark): a courier gets a trip only when nothing is waiting in its own",
                "queue, so work stays in the shared Warehouse queue where any free courier can take it. Critical work is",
                "still slotted in after a busy courier's current task when no courier is free.")
            .define("fillAhead", false);
        WAVE_STACKS = b.comment("Large orders: at most this many deliveries per destination in couriers' queues at once.",
                "16 since the Phase 6 benchmark: 8 kept builder orders waiting twice as long as plain MineColonies.")
            .defineInRange("waveStacks", 16, 1, 256);
        BACKHAUL_MAX = b.comment("Pickups a delivery trip may collect on the way back.")
            .defineInRange("backhaulMax", 2, 0, 8);
        BACKHAUL_RADIUS = b.comment("Blocks from the delivery destination a backhaul pickup may be.")
            .defineInRange("backhaulRadius", 16, 0, 128);
        LOOP_MAX = b.comment("Stops in one pickup loop.")
            .defineInRange("loopMax", 3, 1, 8);
        LOOP_RADIUS = b.comment("Max blocks between two stops of a pickup loop.")
            .defineInRange("loopRadius", 24, 1, 256);
        SWAP_PASSES = b.comment("Local improvement passes after greedy assignment.")
            .defineInRange("swapPasses", 2, 0, 5);
        SCORE_WEIGHTS = b.comment("Assignment score weights: priority, travel, fit, specialization, load, fatigue, skill (docs/03 section 4).")
            .defineList("scoreWeights", List.of(1.0, 1.0, 0.5, 0.5, 0.2, 0.3, 0.3), o -> o instanceof Double d && d >= 0 && d <= 100);
        b.pop();

        b.push("storage");
        RESERVE_STOCK = b.comment("Phase 3: the Dispatcher only gives a courier a delivery out of a Warehouse rack when that rack still holds",
                "enough after every delivery already queued from it (no two couriers sent for the same stack).")
            .define("reserveStock", true);
        SHORT_HOLD_TICKS = b.comment("A delivery whose rack is short is held back this long (it may refill). After that it is",
                "left to MineColonies, which fails it at the rack and asks the Warehouse again.")
            .defineInRange("shortHoldTicks", 1200, 0, 72000);
        STOCK_SCAN_TICKS = b.comment("How often Warehouse racks are read for the Stock page (fill, ABC classes, advice).")
            .defineInRange("stockScanTicks", 1200, 200, 72000);
        DAILY_COUNT = b.comment("Count every Warehouse once per day (days follow the sun: a slept night counts) and report items that left without a courier task.")
            .define("dailyCount", true);
        LEDGER_MAX_ENTRIES = b.comment("Movement ledger entries kept per colony.")
            .defineInRange("ledgerMaxEntries", 5000, 100, 100000);
        LEDGER_MAX_DAYS = b.comment("Ledger entries older than this many in-game days are dropped.")
            .defineInRange("ledgerMaxDays", 7, 1, 60);
        ABC_WINDOW_DAYS = b.comment("Velocity classes (A/B/C) use picks from this many in-game days.")
            .defineInRange("abcWindowDays", 3, 1, 30);
        DEAD_STOCK_DAYS = b.comment("Items in stock but not picked for this many in-game days are reported as dead stock.")
            .defineInRange("deadStockDays", 7, 1, 60);
        OVERFLOW_FILL = b.comment("Warn when this share of Warehouse rack slots is used.")
            .defineInRange("overflowFill", 0.85, 0.1, 1.0);
        b.pop();

        b.push("network");
        HUTS_PER_DISTRICT = b.comment("Phase 4 districts: automatic districts get about this many buildings each (k = ceil(buildings / this)).")
            .defineInRange("hutsPerDistrict", 12, 1, 256);
        KMEANS_ITERATIONS = b.comment("Rounds of k-means when districts are rebuilt.")
            .defineInRange("kMeansIterations", 8, 1, 50);
        DISTRICT_MATCH_RADIUS = b.comment("An automatic district keeps its name when its centre moved less than this many blocks.")
            .defineInRange("districtMatchRadius", 64.0, 0.0, 1024.0);
        DISTRICT_RECOMPUTE_TICKS = b.comment("How often districts are rebuilt from the colony's buildings (player changes apply at once).")
            .defineInRange("districtRecomputeTicks", 6000, 200, 240000);
        DEPOTS_SERVE = b.comment("Depots serve item requests of buildings in their district from their racks before the Warehouse does.")
            .define("depotsServe", true);
        DEPOTS_RESTOCK = b.comment("Depots order forward stock from the Warehouses.")
            .define("depotsRestock", true);
        DEPOT_TICKS = b.comment("How often a Depot checks its forward stock.")
            .defineInRange("depotTicks", 200, 20, 24000);
        DEMAND_DAYS = b.comment("District demand (daily items per item) is averaged over this many in-game days of the ledger.")
            .defineInRange("demandDays", 3, 1, 30);
        DEPOT_COVER_DAYS = b.comment("Automatic forward stock: max = demand over this many days (rounded up to stacks), min = half of it.")
            .defineInRange("depotCoverDays", 0.5, 0.05, 10.0);
        DEPOT_MIN_DAILY = b.comment("Automatic forward stock only for items the district receives at least this many of per day.")
            .defineInRange("depotMinDaily", 16.0, 0.0, 100000.0);
        DEPOT_MAX_AUTO_ITEMS = b.comment("At most this many automatic forward-stock items per Depot.")
            .defineInRange("depotMaxAutoItems", 12, 0, 200);
        DEPOT_FILL_LIMIT = b.comment("Forward stock may plan up to this share of a Depot's slots.")
            .defineInRange("depotFillLimit", 0.75, 0.1, 1.0);
        DEPOT_SAFETY_Z = b.comment("Safety factor z in reorderPoint = d * L + z * sqrt(L) * sigma.")
            .defineInRange("depotSafetyZ", 1.0, 0.0, 5.0);
        DEPOT_ROUND_UP = b.comment("Round replenishment orders up to whole stacks (false: down).")
            .define("depotRoundUp", true);
        DEPOT_DEFAULT_LEAD_DAYS = b.comment("Lead time L (days) a Depot assumes until it has measured one order.")
            .defineInRange("depotDefaultLeadDays", 0.25, 0.0, 10.0);
        b.pop();

        b.push("dock");
        DOCKS_RECEIVE = b.comment("Phase 5: Freight Docks accept inbound freight from caravans, other mods and /colonyfreight dock receive.",
                "Off: everything is handed back and the sender keeps its own behaviour.")
            .define("docksReceive", true);
        DOCKS_PUT_AWAY = b.comment("A Freight Dock holding items asks MineColonies for a pickup, so couriers carry them to the Warehouse.")
            .define("docksPutAway", true);
        DOCK_FORCE_PICKUP = b.comment("Dock pickups use MineColonies' highest building priority (like the Stash).")
            .define("dockForcePickup", true);
        DOCK_TICKS = b.comment("How often a Freight Dock re-reads its racks and checks its pickup.")
            .defineInRange("dockTicks", 100, 20, 24000);
        DOCK_URGENT_FILL = b.comment("Share of a Dock's slots in use at which its put-away becomes High priority.")
            .defineInRange("dockUrgentFill", 0.75, 0.1, 1.0);
        b.pop();

        b.push("companions");
        COMPANION_ROUTE_COSTS = b.comment("Use route costs a companion mod (for example Colony Minds) sends over IMC in the assignment score.")
            .define("routeCosts", true);
        ROUTE_COST_MAX_FACTOR = b.comment("A companion's route cost is kept between the straight line and this many times it.")
            .defineInRange("routeCostMaxFactor", 4.0, 1.0, 20.0);
        COMPANION_CREW_AFFINITY = b.comment("Pair couriers by crew affinity (friends and spouses together, rivals never on the same destination).")
            .define("crewAffinity", true);
        NATIVE_PARTNER_AFFINITY = b.comment("Affinity for MineColonies partners when no companion mod sends crew affinity (0 = ignore).")
            .defineInRange("nativePartnerAffinity", 0.5, 0.0, 1.0);
        WEIGHT_PAIR = b.comment("Weight of the crew pairing term in the assignment score.")
            .defineInRange("weightPair", 0.3, 0.0, 100.0);
        COMPANION_PLANNED_DEMAND = b.comment("Count planned demand a companion mod sends (trade contracts) in the Warehouse stock advice.")
            .define("plannedDemand", true);
        b.pop();

        b.push("kpi");
        KPI_SAMPLES = b.comment("Finished tasks kept per colony for lead-time KPIs and ETAs. Phase 6: 8192 covers 7 days at about 1100 tasks a day.")
            .defineInRange("samples", 8192, 64, 65536);
        ON_TIME_TARGETS = b.comment("On-time targets in seconds for Critical, High, Normal, Low (KPI panel on-time rate).")
            .defineList("onTimeTargetSeconds", List.of(30, 120, 300, 1200), o -> o instanceof Integer i && i > 0 && i <= 86400);
        COURIER_MAX_SPEED = b.comment("Distance KPI: a courier moving more than this many blocks per tick between samples teleported; that jump is not counted.")
            .defineInRange("courierMaxBlocksPerTick", 0.6, 0.1, 10.0);
        PIN_BONUS = b.comment("Effective priority a pinned task gets on top of its class and aging (Dispatch tab pin button).")
            .defineInRange("pinBonus", 500, 0, 5000);
        MAP_LINES = b.comment("Network Map: how many of the busiest delivery routes of the last 7 days are drawn.")
            .defineInRange("mapLines", 40, 0, 200);
        b.pop();
        SPEC = b.build();
    }

    private FreightConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    /** On-time targets in ticks per class (Critical, High, Normal, Low); defaults when the list is malformed. */
    public static Map<PriorityClass, Long> onTimeTargets()
    {
        final List<? extends Integer> t = ON_TIME_TARGETS.get();
        final List<Integer> secs = t.size() == 4 ? List.copyOf(t) : List.of(30, 120, 300, 1200);
        final Map<PriorityClass, Long> out = new EnumMap<>(PriorityClass.class);
        out.put(PriorityClass.CRITICAL, secs.get(0) * 20L);
        out.put(PriorityClass.HIGH, secs.get(1) * 20L);
        out.put(PriorityClass.NORMAL, secs.get(2) * 20L);
        out.put(PriorityClass.LOW, secs.get(3) * 20L);
        return out;
    }

    public static AssignmentScorer.Weights weights()
    {
        final List<? extends Double> w = SCORE_WEIGHTS.get();
        if (w.size() != 7)
        {
            return AssignmentScorer.Weights.DEFAULT;
        }
        return new AssignmentScorer.Weights(w.get(0), w.get(1), w.get(2), w.get(3), w.get(4), w.get(5), w.get(6), WEIGHT_PAIR.get());
    }

    public static Batcher.Settings batching(final int batchCap)
    {
        return new Batcher.Settings(batchCap, WAVE_STACKS.get(), BACKHAUL_MAX.get(), BACKHAUL_RADIUS.get(), LOOP_MAX.get(), LOOP_RADIUS.get());
    }

    public static AgingModel aging()
    {
        return new AgingModel(AGING_STEP_TICKS.get(), AGING_PER_STEP.get(), AGING_CAP.get());
    }
}
