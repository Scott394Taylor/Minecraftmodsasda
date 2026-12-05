package com.aexm.colonyfreight.config;

import com.aexm.colonyfreight.dispatch.AgingModel;
import com.aexm.colonyfreight.dispatch.AssignmentScorer;
import com.aexm.colonyfreight.dispatch.Batcher;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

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

    // Phase 2: assignment
    public static final ModConfigSpec.BooleanValue ASSIGN_COURIERS;
    public static final ModConfigSpec.BooleanValue PULL_BACK_RESTING;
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
        WAVE_STACKS = b.comment("Large orders: at most this many deliveries per destination in couriers' queues at once.")
            .defineInRange("waveStacks", 8, 1, 256);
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
        DAILY_COUNT = b.comment("Count every Warehouse once per colony day and report items that left without a courier task.")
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

        b.push("kpi");
        KPI_SAMPLES = b.comment("Finished tasks kept per colony for lead-time KPIs.")
            .defineInRange("samples", 2048, 64, 65536);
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

    public static AssignmentScorer.Weights weights()
    {
        final List<? extends Double> w = SCORE_WEIGHTS.get();
        if (w.size() != 7)
        {
            return AssignmentScorer.Weights.DEFAULT;
        }
        return new AssignmentScorer.Weights(w.get(0), w.get(1), w.get(2), w.get(3), w.get(4), w.get(5), w.get(6));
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
