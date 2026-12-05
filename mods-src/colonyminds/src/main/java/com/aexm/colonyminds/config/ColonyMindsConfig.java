package com.aexm.colonyminds.config;

import com.aexm.colonyminds.pathing.HazardCostModel;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Server (per-world) settings: saves/&lt;world&gt;/serverconfig/colonyminds-server.toml.
 * Per-colony settings (autonomy level, budget, text display) live in the save file instead.
 */
public final class ColonyMindsConfig
{
    public static final ModConfigSpec SPEC;

    // scheduler
    public static final ModConfigSpec.IntValue CITIZEN_BUDGET_PER_TICK;
    public static final ModConfigSpec.IntValue MIN_TURN_INTERVAL_TICKS;

    // pathing (workstream A)
    public static final ModConfigSpec.BooleanValue PATHING_ENABLED;
    public static final ModConfigSpec.EnumValue<NavigatorMode> NAVIGATOR_MODE;
    public static final ModConfigSpec.BooleanValue PATH_COSTS;
    public static final ModConfigSpec.BooleanValue DARK_PENALTY;
    public static final ModConfigSpec.BooleanValue ALLOW_TELEPORT;
    public static final ModConfigSpec.BooleanValue REACTIONS;
    public static final ModConfigSpec.BooleanValue HAZARD_REPORTS;
    public static final ModConfigSpec.IntValue HAZARD_HALF_LIFE_TICKS;
    public static final ModConfigSpec.ConfigValue<List<? extends Double>> COST_WEIGHTS;

    // autonomy (workstream B)
    public static final ModConfigSpec.BooleanValue AUTONOMY_ENABLED;
    public static final ModConfigSpec.BooleanValue LEISURE_LAYER;
    public static final ModConfigSpec.BooleanValue CAREER_REQUESTS;
    public static final ModConfigSpec.DoubleValue SOFTMAX_TEMPERATURE;

    // relationships + text (workstream C)
    public static final ModConfigSpec.BooleanValue RELATIONSHIPS_ENABLED;
    public static final ModConfigSpec.BooleanValue WRITE_PARTNER_TO_MINECOLONIES;
    public static final ModConfigSpec.BooleanValue TEXT_EVENTS_ENABLED;
    public static final ModConfigSpec.DoubleValue TEXT_CHANCE_PER_TURN;
    public static final ModConfigSpec.IntValue TEXT_COLONY_MIN_GAP_TICKS;
    public static final ModConfigSpec.IntValue TEXT_NO_REPEAT_MEMORY;
    public static final ModConfigSpec.BooleanValue TEXT_GENDERED_VARIANTS;

    public enum NavigatorMode
    {
        /** DEFER if Pathfinding Edition is installed, else LAYER. */
        AUTO,
        /** Register Colony Minds' navigator. */
        LAYER,
        /** Do not register the navigator or stuck handler; keep memory, reactions and reports. */
        DEFER
    }

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("scheduler");
        CITIZEN_BUDGET_PER_TICK = b.comment("Citizen evaluations per server tick across all colonies.")
            .defineInRange("citizenBudgetPerTick", 4, 1, 64);
        MIN_TURN_INTERVAL_TICKS = b.comment("Minimum ticks between two turns of the same citizen.")
            .defineInRange("minTurnIntervalTicks", 200, 20, 24000);
        b.pop();

        b.push("pathing");
        PATHING_ENABLED = b.comment("Master switch for workstream A.").define("enabled", true);
        NAVIGATOR_MODE = b.comment("AUTO, LAYER or DEFER. AUTO defers to Pathfinding Edition when it is installed.")
            .defineEnum("navigatorMode", NavigatorMode.AUTO);
        PATH_COSTS = b.comment("Add hazard costs to citizens' walk-to paths.").define("pathCosts", true);
        DARK_PENALTY = b.comment("Penalise unlit nodes at night. Off: reading light from the pathfinding thread is untested.")
            .define("darkPenalty", false);
        ALLOW_TELEPORT = b.comment("Keep MineColonies' last-resort teleport when a citizen is fully stuck.")
            .define("allowLastResortTeleport", true);
        REACTIONS = b.comment("Emergency reactions: escape fire, surface, retreat, shelter from storms.").define("reactions", true);
        HAZARD_REPORTS = b.comment("Citizens report recurring hazards through MineColonies' chat.").define("hazardReports", true);
        HAZARD_HALF_LIFE_TICKS = b.comment("Hazard memory half-life in ticks (72000 = 3 Minecraft days).")
            .defineInRange("hazardHalfLifeTicks", 72000, 1200, 2_400_000);
        COST_WEIGHTS = b.comment("Cost weights in this order: adjacentDanger, lavaNear, deepWater, flowingWater, fall, suffocation, crops, dark, storm, threat, memory, maxExtra.")
            .defineList("costWeights", List.of(2.0, 6.0, 3.0, 2.0, 1.5, 2.0, 4.0, 1.0, 1.0, 8.0, 10.0, 20.0), o -> o instanceof Double d && d >= 0);
        b.pop();

        b.push("autonomy");
        AUTONOMY_ENABLED = b.comment("Master switch for workstream B.").define("enabled", true);
        LEISURE_LAYER = b.comment("Let citizens choose leisure activities when MineColonies has them idle.").define("leisureLayer", true);
        CAREER_REQUESTS = b.comment("Citizens may ask for job changes and volunteer for open jobs.").define("careerRequests", true);
        SOFTMAX_TEMPERATURE = b.comment("Randomness of activity choice. Lower = more predictable.")
            .defineInRange("softmaxTemperature", 0.15, 0.01, 5.0);
        b.pop();

        b.push("relationships");
        RELATIONSHIPS_ENABLED = b.comment("Master switch for workstream C.").define("enabled", true);
        WRITE_PARTNER_TO_MINECOLONIES = b.comment("Copy Colony Minds partners into MineColonies' partner field. Off: MineColonies' field is only read.")
            .define("writePartnerToMineColonies", false);
        b.pop();

        b.push("text");
        TEXT_EVENTS_ENABLED = b.comment("Data-driven text events.").define("enabled", true);
        TEXT_CHANCE_PER_TURN = b.comment("Chance that a citizen's turn rolls a random text event.")
            .defineInRange("chancePerTurn", 0.08, 0.0, 1.0);
        TEXT_COLONY_MIN_GAP_TICKS = b.comment("Minimum ticks between any two text events in one colony.")
            .defineInRange("colonyMinGapTicks", 200, 0, 24000);
        TEXT_NO_REPEAT_MEMORY = b.comment("How many recent lines per citizen are never repeated.")
            .defineInRange("noRepeatMemory", 8, 0, 64);
        TEXT_GENDERED_VARIANTS = b.comment("Use male/female variants where they exist; off = always the neutral variant.")
            .define("genderedVariants", true);
        b.pop();

        SPEC = b.build();
    }

    private ColonyMindsConfig()
    {
    }

    /** Server configs load with the world; anything that can run earlier (or on a client) checks this first. */
    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    /** Cost weights from config, falling back to defaults if the list is short. */
    public static HazardCostModel.Weights weights()
    {
        final List<? extends Double> w = COST_WEIGHTS.get();
        final HazardCostModel.Weights d = HazardCostModel.Weights.DEFAULT;
        if (w.size() < 12)
        {
            return d;
        }
        return new HazardCostModel.Weights(w.get(0), w.get(1), w.get(2), w.get(3), w.get(4), w.get(5), w.get(6), w.get(7), w.get(8), w.get(9), w.get(10), w.get(11));
    }
}
