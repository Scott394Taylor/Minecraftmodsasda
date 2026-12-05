package com.aexm.colonyfreight.config;

import com.aexm.colonyfreight.dispatch.AgingModel;
import net.neoforged.neoforge.common.ModConfigSpec;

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
    public static final ModConfigSpec.IntValue DISPATCH_OFFICE_MIN_WAREHOUSE_LEVEL;
    public static final ModConfigSpec.IntValue AGING_STEP_TICKS;
    public static final ModConfigSpec.IntValue AGING_PER_STEP;
    public static final ModConfigSpec.IntValue AGING_CAP;
    public static final ModConfigSpec.BooleanValue BOOST_CRITICAL;
    public static final ModConfigSpec.DoubleValue STARVING_SATURATION;
    public static final ModConfigSpec.IntValue KPI_SAMPLES;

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
        DISPATCH_OFFICE_MIN_WAREHOUSE_LEVEL = b.comment("Warehouse level that counts as having a Dispatch Office (spec: level 2+).")
            .defineInRange("dispatchOfficeMinWarehouseLevel", 2, 1, 5);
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

    public static AgingModel aging()
    {
        return new AgingModel(AGING_STEP_TICKS.get(), AGING_PER_STEP.get(), AGING_CAP.get());
    }
}
