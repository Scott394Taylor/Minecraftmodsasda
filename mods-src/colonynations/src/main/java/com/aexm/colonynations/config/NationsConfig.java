package com.aexm.colonynations.config;

import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.faction.Network;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.worldgen.SitePlanner;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Server config, {@code saves/<world>/serverconfig/colonynations-server.toml}. Every system can be switched off
 * (spec hard constraint). Keys for later phases are already here so the file never has to be reshaped; each says
 * which phase uses it.
 */
public final class NationsConfig
{
    public enum ExistingWorldMode
    {
        /** Scott's choice (2026-12-05): settlements only appear on land nobody has spent time in. */
        UNEXPLORED_ONLY,
        ANYWHERE,
        NEW_WORLDS_ONLY
    }

    public enum Removal
    {
        RUINS,
        REMOVE
    }

    public enum Preview
    {
        FULL,
        HINTS,
        HIDDEN
    }

    public static final ModConfigSpec SPEC;
    /** Factions module 03 Phase 1 (docs/territory/design.md): section {@code territory}. */
    public static final ModConfigSpec.BooleanValue TERRITORY;
    /** Factions module 04 (Balance of Power, docs/power/design.md): section {@code power}. */
    public static final ModConfigSpec.BooleanValue POWER;
    public static final ModConfigSpec.BooleanValue POWER_ALLIES_EXACT;
    public static final ModConfigSpec.BooleanValue POWER_THREAT;
    public static final ModConfigSpec.BooleanValue POWER_STRATEGIES;
    public static final ModConfigSpec.BooleanValue POWER_STRATEGY_EFFECTS;
    public static final ModConfigSpec.BooleanValue POWER_VASSALS;
    public static final ModConfigSpec.BooleanValue OUTPOSTS;
    public static final ModConfigSpec.IntValue OUTPOST_BUILDING_CAP;
    public static final ModConfigSpec.IntValue OUTPOST_POPULATION_CAP;
    public static final ModConfigSpec.IntValue OUTPOST_FOOTPRINT;
    public static final ModConfigSpec.IntValue OUTPOST_HUB_MAX_LEVEL;
    public static final ModConfigSpec.DoubleValue OUTPOST_MAX_DISTANCE;
    public static final ModConfigSpec.DoubleValue OUTPOST_MIN_FOREIGN;
    public static final ModConfigSpec.IntValue OUTPOST_PER_SETTLEMENT;
    public static final ModConfigSpec.IntValue OUTPOST_EXTRA;
    public static final ModConfigSpec.BooleanValue OUTPOST_CAP_ENFORCEMENT;
    public static final ModConfigSpec.BooleanValue OUTPOST_UNDO_EXTRA_HUTS;
    public static final ModConfigSpec.BooleanValue OUTPOST_WALL_PLANNING;
    public static final ModConfigSpec.IntValue OUTPOST_WALL_MICROS;
    public static final ModConfigSpec.BooleanValue OUTPOST_SUPPLY;
    public static final ModConfigSpec.IntValue OUTPOST_PRESSURE_CHUNKS;
    public static final ModConfigSpec.BooleanValue OUTPOST_AI_FOUNDING;
    public static final ModConfigSpec.IntValue OUTPOST_SITE_MICROS;
    // Outposts Phase 5a (docs/outposts/design.md section 9 and 16)
    public static final ModConfigSpec.BooleanValue OUTPOST_CAPTURE;
    public static final ModConfigSpec.BooleanValue OUTPOST_CHARTER;
    public static final ModConfigSpec.IntValue OUTPOST_CHARTER_DAYS;
    public static final ModConfigSpec.DoubleValue OUTPOST_CHARTER_EMERALDS;
    // Outposts Phase 5a part 2 (real colonies; design 9.1 to 9.3 and 16)
    public static final ModConfigSpec.EnumValue<Removal> OUTPOST_ABANDON_MODE;
    public static final ModConfigSpec.BooleanValue OUTPOST_PLAYER_SURRENDER;
    public static final ModConfigSpec.BooleanValue OUTPOST_AI_CAPTURES_PLAYERS;
    // Emerald Economy (Factions module 06; docs/economy/design.md section 17)
    public static final ModConfigSpec.BooleanValue ECONOMY;
    public static final ModConfigSpec.IntValue ECONOMY_LOG_SIZE;
    public static final ModConfigSpec.IntValue ECONOMY_SOLVENT_DAYS;
    public static final ModConfigSpec.IntValue ECONOMY_WRITE_OFF_DAYS;
    public static final ModConfigSpec.DoubleValue ECONOMY_BANKRUPT_STABILITY;
    public static final ModConfigSpec.DoubleValue ECONOMY_WRITE_OFF_LEGITIMACY;
    public static final ModConfigSpec.BooleanValue ECONOMY_LEDGER_INCOME;
    public static final ModConfigSpec.IntValue ECONOMY_REFORM_DAYS;
    public static final ModConfigSpec.DoubleValue ECONOMY_REFORM_STABILITY;
    // Emerald Economy Phase 4b part 1 (design 5.1, 5.2, 20.11): emerald country and mining
    public static final ModConfigSpec.BooleanValue ECONOMY_MINING;
    public static final ModConfigSpec.BooleanValue ECONOMY_POLITICS;
    public static final ModConfigSpec.DoubleValue ECONOMY_BORDER_WEIGHT;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ECONOMY_EXTRA_BIOMES;
    // Emerald Economy Phase 4b part 2 (design 4.1, 4.3, 20.12): the purse refill switch and attrition
    public static final ModConfigSpec.BooleanValue ECONOMY_LEGACY_PURSE_INCOME;
    public static final ModConfigSpec.DoubleValue ECONOMY_ATTRITION;
    // Emerald Economy Phase 4b part 5 (design 11.1, 12, 20.15): taxes in kind and labour, the storehouse, rations
    public static final ModConfigSpec.BooleanValue ECONOMY_STOREHOUSE;
    /** Factions module 07 (Religion, docs/religion/design.md section 9.5): section {@code religion}. */
    public static final ModConfigSpec.BooleanValue RELIGION;
    public static final ModConfigSpec.BooleanValue RELIGION_GENERIC_LABELS;
    public static final ModConfigSpec.BooleanValue RELIGION_STABILITY;
    public static final ModConfigSpec.DoubleValue RELIGION_DEVOTION_RATE;
    public static final ModConfigSpec.DoubleValue RELIGION_UTRAQUIST_SHARE;
    public static final ModConfigSpec.ConfigValue<String> RELIGION_PLAYER_DEFAULT;
    public static final ModConfigSpec.BooleanValue RELIGION_CUSTOMS;
    public static final ModConfigSpec.IntValue RELIGION_YEAR_DAYS;
    public static final ModConfigSpec.BooleanValue RELIGION_CONVERSION;
    public static final ModConfigSpec.DoubleValue RELIGION_CONVERSION_BASE;
    public static final ModConfigSpec.DoubleValue RELIGION_BORDER_RADIUS;
    public static final ModConfigSpec.DoubleValue RELIGION_BORDER_DECAY;
    public static final ModConfigSpec.BooleanValue RELIGION_MISSIONS;
    public static final ModConfigSpec.IntValue RELIGION_MISSION_DAYS;
    public static final ModConfigSpec.DoubleValue RELIGION_MISSION_INFLUENCE;
    public static final ModConfigSpec.BooleanValue RELIGION_CONGREGATIONS;
    public static final ModConfigSpec.DoubleValue RELIGION_CONGREGATION_INFLUENCE;
    public static final ModConfigSpec.DoubleValue RELIGION_CONGREGATION_EMERALDS;
    public static final ModConfigSpec.IntValue RELIGION_MISSION_REVIEW_DAYS;
    public static final ModConfigSpec.DoubleValue RELIGION_MISSION_RADIUS;
    public static final ModConfigSpec.BooleanValue RELIGION_CONQUEST;
    public static final ModConfigSpec.IntValue RELIGION_CONQUEST_DAYS;
    public static final ModConfigSpec.DoubleValue RELIGION_POLICY_INFLUENCE;
    public static final ModConfigSpec.BooleanValue RELIGION_RELATIONS;
    public static final ModConfigSpec.BooleanValue RELIGION_HOLY_WAR;
    public static final ModConfigSpec.BooleanValue RELIGION_REFORM;
    public static final ModConfigSpec.BooleanValue RELIGION_JARLDOM_CONVERSION;
    public static final ModConfigSpec.DoubleValue RELIGION_REFORM_INFLUENCE;
    public static final ModConfigSpec.BooleanValue RELIGION_PILGRIMAGES;
    public static final ModConfigSpec.BooleanValue RELIGION_RELATIONS_LINK;
    public static final ModConfigSpec.BooleanValue CAPITALS;
    public static final ModConfigSpec.IntValue CAPITAL_SELECTION_DAYS;
    public static final ModConfigSpec.DoubleValue CAPITAL_LOSS_LEGITIMACY;
    public static final ModConfigSpec.DoubleValue CAPITAL_LOSS_STABILITY;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> CAPITAL_SHOCK_BANDS;
    public static final ModConfigSpec.DoubleValue CAPITAL_REBUILD_DISCOUNT;
    public static final ModConfigSpec.IntValue CAPITAL_REBUILD_DISCOUNT_DAYS;
    public static final ModConfigSpec.IntValue CAPITAL_REBUILD_DISCOUNT_COUNT;
    public static final ModConfigSpec.DoubleValue CAPITAL_GROWTH_BONUS;
    public static final ModConfigSpec.BooleanValue CAPITAL_SYNC_PLAYERS;
    public static final ModConfigSpec.BooleanValue CAPITAL_LIBERATION_RETURNS;
    public static final ModConfigSpec.BooleanValue CAPITAL_MITMA;
    public static final ModConfigSpec.DoubleValue CAPITAL_MITMA_SHARE;
    public static final ModConfigSpec.BooleanValue CAPITAL_HUTS;
    public static final ModConfigSpec.BooleanValue CAPITAL_AI_KIT;
    public static final ModConfigSpec.BooleanValue CAPITAL_AI_LEADER;
    public static final ModConfigSpec.BooleanValue CAPITAL_AI_LEADER_LOOK;
    public static final ModConfigSpec.IntValue CAPITAL_HUT_GRACE;
    public static final ModConfigSpec.BooleanValue CAPITAL_CORE;
    public static final ModConfigSpec.IntValue CAPITAL_SLOTS;
    public static final ModConfigSpec.IntValue CAPITAL_CITY_SLOTS;
    public static final ModConfigSpec.DoubleValue CAPITAL_REPLACE_COST;
    public static final ModConfigSpec.IntValue CAPITAL_REPLACE_COOLDOWN;
    public static final ModConfigSpec.IntValue CAPITAL_CORE_REVIEW;
    public static final ModConfigSpec.BooleanValue CAPITAL_GEN_RUNTIME;
    public static final ModConfigSpec.IntValue CAPITAL_GEN_ATTEMPTS;
    public static final ModConfigSpec.IntValue TERRITORY_BUDGET_MICROS;
    public static final ModConfigSpec.DoubleValue TERRITORY_LAMBDA;
    public static final ModConfigSpec.DoubleValue TERRITORY_MIN_INFLUENCE;
    public static final ModConfigSpec.DoubleValue TERRITORY_CONTESTED_MARGIN;
    public static final ModConfigSpec.DoubleValue TERRITORY_HYSTERESIS_MARGIN;
    public static final ModConfigSpec.IntValue TERRITORY_HYSTERESIS_EVALUATIONS;
    public static final ModConfigSpec.DoubleValue TERRITORY_SNAP_SHARE;
    public static final ModConfigSpec.IntValue TERRITORY_MAX_RADIUS;
    public static final ModConfigSpec.DoubleValue TERRITORY_POPULATION_WEIGHT;
    public static final ModConfigSpec.IntValue TERRITORY_POPULATION_FULL;
    public static final ModConfigSpec.DoubleValue TERRITORY_CAPITAL_BONUS;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> TERRITORY_TIER_BASE;
    public static final ModConfigSpec.DoubleValue TERRITORY_BARRIER_COST;
    public static final ModConfigSpec.IntValue TERRITORY_SMOOTHING_MAJORITY;
    public static final ModConfigSpec.BooleanValue TERRITORY_REFINE;
    /** Territory 5.1 (docs/territory/design.md section 11.8): estimate unloaded chunks on a background thread. */
    public static final ModConfigSpec.BooleanValue TERRITORY_ESTIMATE_THREAD;
    /** Factions module 03 Phase 2 (docs/territory/design.md section 8): section {@code territory.sync}. */
    public static final ModConfigSpec.BooleanValue TERRITORY_SYNC;
    public static final ModConfigSpec.ConfigValue<String> TERRITORY_VISIBILITY;
    public static final ModConfigSpec.IntValue TERRITORY_SYNC_RADIUS;
    public static final ModConfigSpec.IntValue TERRITORY_SYNC_BYTES_PER_SECOND;
    public static final ModConfigSpec.IntValue TERRITORY_SYNC_BURST;
    public static final ModConfigSpec.IntValue TERRITORY_SYNC_CHECKS;
    public static final ModConfigSpec.IntValue TERRITORY_EXPLORE_RADIUS;
    public static final ModConfigSpec.BooleanValue ADJACENCY;
    public static final ModConfigSpec.DoubleValue DRIVE_GOAL_WEIGHT;
    public static final ModConfigSpec.DoubleValue DRIVE_MIN;
    public static final ModConfigSpec.DoubleValue DRIVE_MAX;
    public static final ModConfigSpec.BooleanValue DRIVE_HARBOUR_NAVAL;
    public static final ModConfigSpec.BooleanValue DRIVE_TIER_FOUNDING;
    public static final ModConfigSpec.IntValue ADJ_BORDER_FULL;
    public static final ModConfigSpec.IntValue ADJ_CONTESTED_FULL;
    public static final ModConfigSpec.DoubleValue ADJ_DRIFT_RATE;
    public static final ModConfigSpec.DoubleValue ADJ_DRIFT_CAP;
    public static final ModConfigSpec.DoubleValue ADJ_DISPUTE_PER_CHUNK;
    public static final ModConfigSpec.DoubleValue ADJ_DISPUTE_MAX;
    public static final ModConfigSpec.DoubleValue ADJ_W_BORDER;
    public static final ModConfigSpec.DoubleValue ADJ_W_CONTESTED;
    public static final ModConfigSpec.DoubleValue ADJ_W_CAPITAL;
    public static final ModConfigSpec.DoubleValue ADJ_W_OUTPOSTS;
    public static final ModConfigSpec.DoubleValue ADJ_CAPITAL_SCALE;
    public static final ModConfigSpec.IntValue ADJ_OUTPOSTS_FULL;
    public static final ModConfigSpec.DoubleValue ADJ_TRADE_RISK_CUT;
    public static final ModConfigSpec.DoubleValue ADJ_PROJECT_VALUE;
    public static final ModConfigSpec.IntValue ADJ_CLOSE_CHUNKS;
    public static final ModConfigSpec.IntValue ADJ_PATH_MICROS;
    public static final ModConfigSpec.IntValue ADJ_PATH_MAX_NODES;

    public static final ModConfigSpec.BooleanValue ENABLED;
    // Spawning
    public static final ModConfigSpec.BooleanValue SPAWNING;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DIMENSIONS;
    public static final ModConfigSpec.IntValue REGION_SIZE;
    public static final ModConfigSpec.DoubleValue DENSITY;
    public static final ModConfigSpec.IntValue MIN_SPAWN_DISTANCE;
    public static final ModConfigSpec.IntValue MIN_SETTLEMENT_DISTANCE;
    public static final ModConfigSpec.IntValue MIN_COLONY_DISTANCE;
    public static final ModConfigSpec.EnumValue<ExistingWorldMode> EXISTING_WORLD;
    public static final ModConfigSpec.IntValue EXPLORED_TICKS;
    public static final ModConfigSpec.IntValue PLAN_RADIUS_REGIONS;
    public static final ModConfigSpec.IntValue FOUND_RADIUS;
    public static final ModConfigSpec.DoubleValue MAX_ROUGHNESS;
    public static final ModConfigSpec.DoubleValue MAX_WATER;
    /** Founding sites (docs/17-founding-sites.md): generator screen at planning, moves after a refusal, levelling. */
    public static final ModConfigSpec.BooleanValue SCREEN_SITES;
    public static final ModConfigSpec.IntValue SCREEN_SHIFT;
    public static final ModConfigSpec.IntValue RELOCATE_SHIFT;
    public static final ModConfigSpec.BooleanValue LEVEL_GROUND;
    public static final ModConfigSpec.DoubleValue LEVELLED_ROUGHNESS;
    public static final ModConfigSpec.IntValue BLEND_APRON;
    public static final ModConfigSpec.BooleanValue NEAR_SPAWN_TOWN;
    public static final ModConfigSpec.IntValue NEAR_SPAWN_MIN;
    public static final ModConfigSpec.IntValue NEAR_SPAWN_MAX;
    public static final ModConfigSpec.DoubleValue JOIN_CHANCE;
    public static final ModConfigSpec.IntValue MAX_SETTLEMENTS_PER_NATION;
    public static final ModConfigSpec.DoubleValue VILLAGE_CHANCE;
    public static final ModConfigSpec.DoubleValue TOWN_CHANCE;
    public static final ModConfigSpec.BooleanValue NEW_SETTLERS;
    public static final ModConfigSpec.BooleanValue CONVERT_VILLAGES;
    // Simulation
    public static final ModConfigSpec.BooleanValue SIMULATION;
    public static final ModConfigSpec.BooleanValue SPREAD_NEW_DAY;
    public static final ModConfigSpec.IntValue SETTLEMENTS_PER_TICK;
    public static final ModConfigSpec.IntValue MAX_CATCH_UP_DAYS;
    public static final ModConfigSpec.IntValue WAKE_RADIUS;
    // Diplomacy (Phase 3+)
    public static final ModConfigSpec.BooleanValue DIPLOMACY;
    public static final ModConfigSpec.DoubleValue AGGRESSIVENESS;
    public static final ModConfigSpec.EnumValue<Preview> PROPOSAL_PREVIEW;
    public static final ModConfigSpec.BooleanValue GROUP_PLAYER_COLONIES;
    public static final ModConfigSpec.BooleanValue MAP_HOSTILE_RANK;
    public static final ModConfigSpec.BooleanValue MIRROR_NATIVE_ALLIANCE;
    public static final ModConfigSpec.IntValue LEDGER_SIZE;
    public static final ModConfigSpec.BooleanValue AI_DIPLOMACY;
    public static final ModConfigSpec.IntValue AI_DECISION_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue AI_INCIDENTS;
    public static final ModConfigSpec.BooleanValue LEADER_CHANGES;
    // Trade (Phase 4+)
    public static final ModConfigSpec.BooleanValue TRADE;
    public static final ModConfigSpec.ConfigValue<String> CURRENCY;
    public static final ModConfigSpec.BooleanValue USE_TRADE_POST_COINS;
    public static final ModConfigSpec.ConfigValue<String> TRADE_POST_COIN;
    public static final ModConfigSpec.IntValue CARAVAN_BLOCKS_PER_DAY;
    public static final ModConfigSpec.DoubleValue CARAVAN_RISK_PER_1000;
    // Projects and events (Phase 5-6)
    public static final ModConfigSpec.BooleanValue PROJECTS;
    public static final ModConfigSpec.BooleanValue EVENTS;
    public static final ModConfigSpec.DoubleValue EVENT_FREQUENCY;
    public static final ModConfigSpec.IntValue MAX_OPEN_EVENTS;
    public static final ModConfigSpec.BooleanValue EVENT_COLONY_HAPPINESS;
    public static final ModConfigSpec.BooleanValue EVENT_REFUGEES;
    public static final ModConfigSpec.BooleanValue MARRIAGE_ALLIANCES;
    // Removal
    public static final ModConfigSpec.EnumValue<Removal> ON_REMOVAL;
    // Government (Factions module 01)
    public static final ModConfigSpec.BooleanValue GOVERNMENT;
    public static final ModConfigSpec.BooleanValue COUNCIL_JOBS;
    public static final ModConfigSpec.BooleanValue COUNCIL_AUTO_FILL;
    public static final ModConfigSpec.BooleanValue PLAYER_ANY_GOVERNMENT;
    public static final ModConfigSpec.BooleanValue GOV_POLICIES;
    public static final ModConfigSpec.BooleanValue GOV_STAT_CHANGE;
    public static final ModConfigSpec.IntValue GOV_ELECTION_DAYS;
    /** Government Phase 7 part 3 (design section 25.6): who counts for Popular Support. */
    public static final ModConfigSpec.EnumValue<com.aexm.colonynations.government.Franchise.Rule> POLIS_FRANCHISE;
    public static final ModConfigSpec.BooleanValue GOV_MINISTRIES;
    // Government Phase 6: reforms and revolutions (design section 21)
    public static final ModConfigSpec.BooleanValue GOV_REFORMS;
    public static final ModConfigSpec.BooleanValue GOV_REVOLUTIONS;
    public static final ModConfigSpec.DoubleValue GOV_REFORM_COST;
    // Government Phase 6 part 2: government events (design section 22)
    public static final ModConfigSpec.BooleanValue GOV_EVENTS;
    public static final ModConfigSpec.DoubleValue GOV_EVENT_CHANCE;
    /** Government Phase 7 (design section 23): section {@code government.captives}. */
    public static final ModConfigSpec.BooleanValue CAPTIVES;
    public static final ModConfigSpec.BooleanValue CAPTIVE_LABOUR;
    public static final ModConfigSpec.BooleanValue CAPTIVE_CITIZENS;
    /** Government Phase 7 part 2 (design section 24): section {@code government.sultanate}. */
    public static final ModConfigSpec.BooleanValue SULTANATE;
    public static final ModConfigSpec.DoubleValue PROTECTED_SHARE;
    /** Government Phase 7 part 3c (design section 27): section {@code government.institutions}. */
    public static final ModConfigSpec.BooleanValue INSTITUTIONS;
    // Government Phase 4: war (design section 18)
    public static final ModConfigSpec.BooleanValue WAR;
    public static final ModConfigSpec.IntValue WAR_TRUCE_DAYS;
    public static final ModConfigSpec.DoubleValue WAR_DECLARE_THRESHOLD;
    public static final ModConfigSpec.IntValue WAR_MAX_DAYS;
    public static final ModConfigSpec.IntValue WAR_MAX_ACTIVE;
    public static final ModConfigSpec.IntValue WAR_DISTANCE;
    public static final ModConfigSpec.IntValue WAR_BATTLE_INTERVAL;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> WAR_ADDON_IDS;
    // Government Phase 5: wars that involve a player's faction (design section 19)
    public static final ModConfigSpec.BooleanValue WAR_AGAINST_PLAYERS;
    public static final ModConfigSpec.BooleanValue WAR_PLAYER_VS_PLAYER;
    public static final ModConfigSpec.BooleanValue WAR_RAIDS_MAY_BREAK_BLOCKS;
    public static final ModConfigSpec.IntValue WAR_INTERDICT_RADIUS;
    public static final ModConfigSpec.IntValue WAR_ULTIMATUM_DAYS;
    public static final ModConfigSpec.IntValue WAR_CAPTURE_RADIUS;
    public static final ModConfigSpec.IntValue WAR_CAPTURE_SECONDS;
    public static final ModConfigSpec.BooleanValue WAR_HOSTILE_GUARDS;
    // Player relations and town life
    public static final ModConfigSpec.BooleanValue PLAYER_RELATIONS;
    public static final ModConfigSpec.BooleanValue TOWN_LIFE;
    public static final ModConfigSpec.IntValue TOWN_LIFE_INTERVAL;
    public static final ModConfigSpec.IntValue NEW_CITIZENS_PER_RUN;
    public static final ModConfigSpec.BooleanValue TRAIN_CITIZENS;
    public static final ModConfigSpec.BooleanValue APPLY_GROWTH;
    public static final ModConfigSpec.IntValue BUILD_STEPS_PER_BATCH;
    // Provisioning (tools and planting in AI towns)
    public static final ModConfigSpec.BooleanValue PROVIDE_TOOLS;
    public static final ModConfigSpec.IntValue TOOL_MAX_LEVEL;
    public static final ModConfigSpec.BooleanValue AI_PLANTING;
    public static final ModConfigSpec.BooleanValue CURE_SICK;
    public static final ModConfigSpec.BooleanValue FACTIONS;
    public static final ModConfigSpec.BooleanValue PLAYER_ONE_FACTION;
    public static final ModConfigSpec.BooleanValue FACTION_PANEL;
    public static final ModConfigSpec.BooleanValue MULTIPLAYER;
    public static final ModConfigSpec.BooleanValue EXPANSION_BORDER;
    public static final ModConfigSpec.DoubleValue EXPANSION_BORDER_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue OUTPOST_BORDER_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue EXPANSION_BORDER_MAX_CHUNKS;
    public static final ModConfigSpec.BooleanValue OUTPOST_BORDER_REPLACES_DISTANCE;
    public static final ModConfigSpec.BooleanValue SYNC_COLONY_RANKS;
    public static final ModConfigSpec.IntValue LEAVE_COOLDOWN_DAYS;
    public static final ModConfigSpec.DoubleValue LEAVE_STABILITY_PENALTY;
    public static final ModConfigSpec.IntValue INVITE_DAYS;
    // Faction network (spec 02 Phase 3)
    public static final ModConfigSpec.BooleanValue NETWORK;
    public static final ModConfigSpec.DoubleValue NET_HALF_DISTANCE;
    public static final ModConfigSpec.DoubleValue NET_ROAD_FACTOR;
    public static final ModConfigSpec.DoubleValue NET_DANGER_FACTOR;
    public static final ModConfigSpec.DoubleValue NET_FOREIGN_FACTOR;
    public static final ModConfigSpec.IntValue NET_ZONE_BLOCKS;
    public static final ModConfigSpec.DoubleValue NET_FREIGHT_SHARE;
    public static final ModConfigSpec.DoubleValue NET_MIGRATION_CHANCE;
    public static final ModConfigSpec.DoubleValue NET_KNOWLEDGE_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue NET_KNOWLEDGE_MAX;
    public static final ModConfigSpec.DoubleValue NET_REINFORCEMENT_SHARE;
    public static final ModConfigSpec.DoubleValue NET_CUT_OFF_MORALE;
    public static final ModConfigSpec.DoubleValue NET_CUT_OFF_STABILITY;
    public static final ModConfigSpec.BooleanValue NET_AI_ROADS;
    // Faction goals (spec 02 Phase 4)
    public static final ModConfigSpec.BooleanValue GOALS;
    public static final ModConfigSpec.IntValue GOAL_REVIEW_DAYS;
    public static final ModConfigSpec.DoubleValue GOAL_HYSTERESIS;
    public static final ModConfigSpec.DoubleValue GOAL_OPINION_CAP;
    public static final ModConfigSpec.DoubleValue GOAL_OPINION_FADE;
    public static final ModConfigSpec.DoubleValue NET_ROAD_STONE;
    public static final ModConfigSpec.DoubleValue NET_ROAD_WOOD;
    public static final ModConfigSpec.IntValue NET_ROAD_BLOCKS_PER_DAY;
    public static final ModConfigSpec.IntValue NET_MAX_ROAD_BLOCKS;
    public static final ModConfigSpec.IntValue FIELDS_PER_FARMER;
    public static final ModConfigSpec.IntValue PROVISION_INTERVAL;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ENABLED = b.comment("Master switch. Off: nothing is planned, simulated or founded; saved data is kept.").define("enabled", true);

        b.push("spawning");
        SPAWNING = b.comment("Plan and found AI settlements.").define("enableSpawning", true);
        DIMENSIONS = b.comment("Dimensions that get AI settlements.")
            .defineListAllowEmpty("dimensions", List.of("minecraft:overworld"), () -> "minecraft:overworld", o -> o instanceof String);
        final SitePlanner.Settings site = SitePlanner.Settings.defaults();
        REGION_SIZE = b.comment("Side of one planning region in blocks. At most one settlement per region (spec default ~1 per 1500x1500).")
            .defineInRange("regionSize", site.regionSize(), 256, 16384);
        DENSITY = b.comment("Chance that a region holds a settlement (0..1).").defineInRange("density", site.density(), 0.0, 1.0);
        MIN_SPAWN_DISTANCE = b.comment("No settlement within this many blocks of world spawn (300 since 0.100.0, Scott 2026-12-08: towns 300 to",
                "1,200 blocks from spawn; was 1000).").defineInRange("minSpawnDistance", 300, 0, 100000);
        MIN_SETTLEMENT_DISTANCE = b.comment("Minimum distance between two AI settlements.").defineInRange("minSettlementDistance", site.minSettlementDistance(), 64, 10000);
        MIN_COLONY_DISTANCE = b.comment("No AI settlement within this many blocks of any existing MineColonies colony (player or not).")
            .defineInRange("minColonyDistance", 500, 64, 10000);
        EXISTING_WORLD = b.comment("Where settlements may appear in a world that already existed: UNEXPLORED_ONLY (land players have spent",
                "almost no time in, read from each chunk's inhabited time), ANYWHERE, or NEW_WORLDS_ONLY.")
            .defineEnum("existingWorldMode", ExistingWorldMode.UNEXPLORED_ONLY);
        EXPLORED_TICKS = b.comment("A site counts as explored when its centre chunks together have more inhabited time than this (ticks; 1200 = 1 minute).")
            .defineInRange("exploredTicks", 1200, 0, 1_000_000);
        PLAN_RADIUS_REGIONS = b.comment("Regions around each player that are planned (abstract settlements created, no chunks loaded).")
            .defineInRange("planRadiusRegions", 3, 1, 16);
        FOUND_RADIUS = b.comment("A planned settlement is founded (real colony and buildings placed) once a player is within this many blocks",
                "and its chunks are loaded. Chunks are never force-loaded.")
            .defineInRange("foundRadius", 176, 64, 512);
        MAX_ROUGHNESS = b.comment("Largest standard deviation of ground height (blocks) on a founding site.").defineInRange("maxRoughness", 3.5, 0.5, 20.0);
        MAX_WATER = b.comment("Largest share of water surface on a founding site.").defineInRange("maxWater", 0.15, 0.0, 1.0);
        SCREEN_SITES = b.comment("Judge a planned site's land from the world generator before planning it (no chunk is loaded): too much",
                "water or too rough ground moves the site to the nearest land that fits, within screenShift blocks, or leaves the region",
                "empty, so borders are only drawn where a town can be founded. Runs on a background thread.")
            .define("screenSites", true);
        SCREEN_SHIFT = b.comment("Farthest a planned site may move to land that fits (blocks; 0 = only the planned spot is judged).")
            .defineInRange("screenShift", 240, 0, 600);
        RELOCATE_SHIFT = b.comment("When founding refuses a planned settlement's ground (water or terrain), the generator is asked for the",
                "nearest land that fits within this many blocks and the settlement (and its borders) moves there; at most twice per",
                "settlement. 0 = never move.")
            .defineInRange("relocateShift", 320, 0, 800);
        LEVEL_GROUND = b.comment("Level the ground under each building when a settlement is founded: cut natural blocks up to 10 above",
                "the building's floor and fill up to 8 below it, blend the land around it (blendApron) and keep water and lava out, so",
                "sites up to levelledRoughness are founded instead of refused.")
            .define("levelGround", true);
        LEVELLED_ROUGHNESS = b.comment("Largest standard deviation of ground height (blocks) on a founding site while levelGround is on.")
            .defineInRange("levelledRoughness", 7.0, 0.5, 20.0);
        BLEND_APRON = b.comment("While levelGround is on: how far (blocks) around each building's one-block walkway the ground is cut or",
                "filled to a slope of one block up or down per block, so it meets the land around without a cliff or a pit. Water and",
                "lava beside the worked ground are banked off with a block of the ground there (stone for lava). 0 = footprint and",
                "walkway only.")
            .defineInRange("blendApron", 8, 0, 16);
        NEAR_SPAWN_TOWN = b.comment("Plan one AI settlement near world spawn, due north, east, south or west of it (the first direction",
                "with land that fits, picked from the world seed), between nearSpawnMin and nearSpawnMax blocks from spawn, as soon as a",
                "player is online in the overworld. Once per world (Scott, 2026-12-08).")
            .define("nearSpawnTown", true);
        NEAR_SPAWN_MIN = b.comment("Nearest the near-spawn settlement may be to world spawn (blocks).").defineInRange("nearSpawnMin", 300, 0, 10000);
        NEAR_SPAWN_MAX = b.comment("Farthest the near-spawn settlement may be from world spawn (blocks).").defineInRange("nearSpawnMax", 1200, 64, 20000);
        final Founding.Settings f = Founding.Settings.defaults();
        JOIN_CHANCE = b.comment("Chance a new settlement joins a nearby nation of its culture instead of founding its own.")
            .defineInRange("joinChance", f.joinChance(), 0.0, 1.0);
        MAX_SETTLEMENTS_PER_NATION = b.comment("Most settlements an AI nation starts with.").defineInRange("maxSettlementsPerNation", f.maxSettlements(), 1, 16);
        VILLAGE_CHANCE = b.comment("Share of new settlements that start as villages.").defineInRange("villageChance", f.villageChance(), 0.0, 1.0);
        TOWN_CHANCE = b.comment("Share of new settlements that start as towns.").defineInRange("townChance", f.townChance(), 0.0, 1.0);
        NEW_SETTLERS = b.comment("Phase 6. New settlers arrive over time in unexplored regions.").define("newSettlers", false);
        CONVERT_VILLAGES = b.comment("Phase 6. Turn vanilla villages into nation settlements (spec default off).").define("convertVanillaVillages", false);
        b.pop();

        b.push("simulation");
        SIMULATION = b.comment("Run the abstract economy (growth, decline).").define("enableSimulation", true);
        SETTLEMENTS_PER_TICK = b.comment("Settlement-days simulated per server tick (time slicing).").defineInRange("settlementsPerTick", 2, 1, 64);
        SPREAD_NEW_DAY = b.comment("Run a new day's steps over seven server ticks instead of one (single-player audit SP-7: the game and",
                "its server share one PC, so one long tick is a visible stutter). Off: the whole day in one tick, as before.")
            .define("spreadNewDay", true);
        MAX_CATCH_UP_DAYS = b.comment("Most missed days simulated at once for one settlement (after downtime).").defineInRange("maxCatchUpDays", 30, 1, 365);
        WAKE_RADIUS = b.comment("Phase 2. Within this many blocks of a player, a real settlement is 'awake' and MineColonies is its truth.")
            .defineInRange("wakeRadius", 160, 32, 1024);
        b.pop();

        b.push("diplomacy");
        DIPLOMACY = b.comment("Phase 3. Diplomacy tab, envoys, treaties.").define("enableDiplomacy", true);
        AGGRESSIVENESS = b.comment("Scales AI proposal thresholds: below 1 AI nations accept more, above 1 they are harder to convince.")
            .defineInRange("aggressiveness", 1.0, 0.25, 4.0);
        PROPOSAL_PREVIEW = b.comment("How much the proposal composer reveals about the AI's likely answer: FULL, HINTS or HIDDEN.")
            .defineEnum("proposalPreview", Preview.HINTS);
        GROUP_PLAYER_COLONIES = b.comment("Replaced by factions.playerColoniesFormOneFaction (spec 02) and no longer read.").define("groupPlayerColonies", false);
        MAP_HOSTILE_RANK = b.comment("Give players with Hostile standing MineColonies' Hostile rank in AI colonies. Off by default:",
                "that rank makes guards attack, which is war (out of scope); Hostile standing then means Neutral rank + closed borders.")
            .define("mapHostileRank", false);
        MIRROR_NATIVE_ALLIANCE = b.comment("Mirror an Alliance treaty into MineColonies' own colony diplomacy (gate-house connections) where the two",
                "colonies are connected.").define("mirrorNativeAlliance", true);
        LEDGER_SIZE = b.comment("Entries kept in each nation's Diplomatic Ledger.").defineInRange("ledgerSize", 200, 20, 5000);
        AI_DIPLOMACY = b.comment("Phase 6. AI nations deal with each other: treaties, renewals, embargoes, incidents, trade between capitals.")
            .define("enableAiDiplomacy", true);
        AI_DECISION_MULTIPLIER = b.comment("AI nations decide about each other every (their government's decision interval x this) days;",
                "with players they decide at the normal interval. Spec: 'at a lower frequency'.").defineInRange("aiDecisionMultiplier", 5, 1, 20);
        AI_INCIDENTS = b.comment("Random incidents between neighbouring AI nations (border skirmishes, royal visits...) that move their opinion,",
                "so the political map changes over time.").define("enableAiIncidents", true);
        LEADER_CHANGES = b.comment("AI rulers change now and then (government successionChance): new traits, treaties reviewed.").define("enableLeaderChanges", true);
        b.pop();

        b.push("trade");
        TRADE = b.comment("Phase 4. Markets, contracts, caravans.").define("enableTrade", true);
        CURRENCY = b.comment("Currency item.").define("currencyItem", "minecraft:emerald");
        USE_TRADE_POST_COINS = b.comment("Use Trade Post's Trade Coins as currency when that mod is installed (see tradePostCoinItem).").define("useTradePostCoins", true);
        TRADE_POST_COIN = b.comment("Item id of Trade Post's Trade Coin (shown with F3+H on the coin's tooltip). Used instead of currencyItem when",
            "useTradePostCoins is on and this item exists. Empty = not set (Trade Post is not in the pack; its coin id is not confirmed).")
            .define("tradePostCoinItem", "");
        CARAVAN_BLOCKS_PER_DAY = b.comment("Caravan speed (blocks per in-game day), same default as Colony Trade.").defineInRange("caravanBlocksPerDay", 1000, 100, 100000);
        CARAVAN_RISK_PER_1000 = b.comment("Chance per 1000 blocks that an unprotected caravan is lost.").defineInRange("caravanRiskPer1000", 0.02, 0.0, 0.5);
        b.pop();

        b.push("projects_events");
        PROJECTS = b.comment("Phase 5. Joint projects.").define("enableProjects", true);
        EVENTS = b.comment("Phase 6. Diplomatic events.").define("enableEvents", true);
        EVENT_FREQUENCY = b.comment("Diplomatic events per week for each player nation, on average (chance per day = this / 7, at most 0.9).",
                "Events come while the nation's owner is in the world (with factions.multiplayer off: while anyone plays it).").defineInRange("eventFrequency", 1.0, 0.0, 10.0);
        MAX_OPEN_EVENTS = b.comment("Most unanswered events a player nation has at once; no new one comes while it is at this number.")
            .defineInRange("maxOpenEvents", 2, 1, 10);
        EVENT_COLONY_HAPPINESS = b.comment("Event choices that change 'our morale' change the colony's MineColonies happiness for some days.")
            .define("eventColonyHappiness", true);
        EVENT_REFUGEES = b.comment("Refugees an event lets in become citizens of your colony (up to its free beds).").define("eventRefugees", true);
        MARRIAGE_ALLIANCES = b.comment("Marriage alliances when Colony Relations is installed (soft dependency).").define("marriageAlliances", true);
        b.pop();

        b.push("player_relations");
        PLAYER_RELATIONS = b.comment("Each AI town keeps a standing with each player (Hostile, Unfriendly, Cold, Neutral, Cordial, Friendly, Allied).",
                "Right-click a townsperson to talk, take quests and hand over goods. Hurting or killing townsfolk lowers it.")
            .define("enablePlayerRelations", true);
        b.pop();

        b.push("town_life");
        TOWN_LIFE = b.comment("While a player is near, AI towns are kept alive: citizens move in up to the town's population (as far as",
                "its houses allow), hungry citizens get food from the town's stock, and skills are raised to the town's strength.")
            .define("enableTownLife", true);
        TOWN_LIFE_INTERVAL = b.comment("Ticks between town-life updates of an awake AI town (1200 = one minute).")
            .defineInRange("townLifeIntervalTicks", 1200, 200, 24000);
        NEW_CITIZENS_PER_RUN = b.comment("At most this many citizens move into one town per update.").defineInRange("newCitizensPerRun", 2, 0, 10);
        TRAIN_CITIZENS = b.comment("Raise citizens' skills to the level the town's strength gives (never lowers a skill).").define("trainCitizens", true);
        APPLY_GROWTH = b.comment("Phase 2 hand-off: when a player comes near, an AI town builds what it grew while nobody was there",
                "(new buildings in free space inside its claim, upgrades pasted over the old level).").define("applyGrowth", true);
        BUILD_STEPS_PER_BATCH = b.comment("Buildings placed or upgraded per batch; a town with more to do continues with the next batch.")
            .defineInRange("buildStepsPerBatch", 4, 1, 16);
        b.pop();

        b.push("provisioning");
        PROVIDE_TOOLS = b.comment("Workers in AI towns always carry the vanilla tools their job needs (a forester an axe, a miner a pickaxe",
                "and shovel, ...), and any tool a worker asks for is handed to it. Tools are made from nothing; player colonies are never touched.")
            .define("provideTools", true);
        TOOL_MAX_LEVEL = b.comment("Best tool tier handed out unasked: 0 wood, 1 stone, 2 iron, 3 diamond, 4 netherite. The hut's own limit",
                "still applies (a level-1 hut uses stone at most). A worker whose task needs a better tool still gets one, up to its hut's limit.",
                "Citizens may drop their tools when they die, so a high value makes AI towns a source of free tools.")
            .defineInRange("providedToolMaxLevel", 2, 0, 4);
        AI_PLANTING = b.comment("AI towns can grow what they need, given the building for it: farm fields in farmer huts are registered and",
                "given a seed, farmers without a field get one laid out next to them, and farmers, foresters, planters and florists",
                "are handed the seeds, saplings, plants, bone meal or compost they ask for.").define("aiTownsPlant", true);
        CURE_SICK = b.comment("A sick citizen of an AI town is handed the cure items of its disease, and then cures itself the way",
                "MineColonies citizens do when they carry their cure. Without this a sick citizen in a town with no hospital stays sick",
                "and never works again.").define("cureSickCitizens", true);
        FIELDS_PER_FARMER = b.comment("Farm fields an AI town lays out for each farmer that has fewer (fields built into the farmer's hut count;",
                "MineColonies lets a farmer work as many fields as its hut level). 0 = never lay out fields.")
            .defineInRange("aiFieldsPerFarmer", 1, 0, 5);
        PROVISION_INTERVAL = b.comment("Ticks between tool and seed checks of an awake AI town (200 = 10 seconds).")
            .defineInRange("provisionIntervalTicks", 200, 20, 6000);
        b.pop();

        b.push("removal");
        ON_REMOVAL = b.comment("Phase 2. When an AI settlement is dissolved (or with /colonynations dissolve): RUINS keeps the buildings as a protected,",
                "inert colony; REMOVE deletes the colony (buildings stay as plain blocks).").defineEnum("onRemoval", Removal.RUINS);
        b.pop();

        b.push("government");
        GOVERNMENT = b.comment("Factions module 01 (Government). Off: the Government tab says so, player colonies cannot choose a government and",
                "nobody can be appointed to the council. AI nations keep their government type, because diplomacy has always used it.")
            .define("enabled", true);
        COUNCIL_JOBS = b.comment("Council seats are jobs in the Town Hall, filled with the colony's citizens from the Government tab. Off: nobody",
                "new can be appointed (citizens already on the council keep their seat until dismissed).").define("councilJobs", true);
        COUNCIL_AUTO_FILL = b.comment("Let MineColonies hire jobless citizens into free council seats by itself, like any other job (only when the",
                "colony hires automatically). Off: seats are filled only when you appoint someone, so a young colony keeps its workers.")
            .define("councilAutoFill", false);
        PLAYER_ANY_GOVERNMENT = b.comment("Player colonies may choose any government type, not only the ones that suit their building style and climate.")
            .define("playerAnyGovernment", false);
        GOV_POLICIES = b.comment("Phase 2: policies (slots by Town Hall level, adopted with Influence, voted on by the council when Authority is",
                "below 60). Off: no policy can be adopted, AI factions and ministries stop reviewing, and policies in force have no",
                "effect (they work again when switched back on).").define("policies", true);
        GOV_STAT_CHANGE = b.comment("Phase 2: Stability, Legitimacy, Authority and War Support drift each day towards their target, and",
                "Influence is earned. Off: the stats stay where they are.").define("statChange", true);
        GOV_ELECTION_DAYS = b.comment("Phase 2: days between a Polis's elections of generals (the historical term was one year; game time is",
                "compressed).").defineInRange("electionDays", 120, 10, 3650);
        POLIS_FRANCHISE = b.comment("Phase 7 part 3 (design section 25.6): who counts for a player faction's Popular Support. Children and captives",
                "never do. ALL_ADULTS (spec default): every other adult citizen. HISTORICAL: a Polis counts adult men only, as the",
                "Athenian Assembly did (Historical Basis section 6); other governments are unchanged.")
            .defineEnum("polisFranchise", com.aexm.colonynations.government.Franchise.DEFAULT);
        GOV_MINISTRIES = b.comment("Phase 3: council seat effectiveness changes outcomes, and AI councils choose a focus every 10 days. Off: no",
                "ministry effect (seats can still be staffed).").define("ministries", true);
        GOV_REFORMS = b.comment("Phase 6: unrest (Stability below 35 for 20 days), reforms of the government (AI crises and the player's Reform",
                "page) and risings. Off: nothing is counted and a reform or rising under way waits until this is on again.").define("reforms", true);
        GOV_REVOLUTIONS = b.comment("Phase 6: an AI faction in unrest whose Legitimacy is below 40 may rise in revolution (new government or a",
                "coup, a new ruler, 30 days of lower output). Player factions are never overthrown. Off: no new risings.").define("revolutions", true);
        GOV_REFORM_COST = b.comment("Phase 6: Influence a player's reform costs (half comes back if the council rejects it).")
            .defineInRange("reformCost", 40.0, 0.0, 100.0);
        GOV_EVENTS = b.comment("Phase 6: government events (succession crises, a poor flood year, an ostracism vote...). AI rulers answer at",
                "once; a player's faction answers on the Government tab within 5 days, else the first answer applies. Off: no new events",
                "(a pending one waits).").define("events", true);
        GOV_EVENT_CHANCE = b.comment("Phase 6: chance of an event on a faction's review day (every 10 days), at least 30 days after its last.")
            .defineInRange("eventChance", com.aexm.colonynations.government.GovEvents.DEFAULT_CHANCE, 0.0, 1.0);
        b.push("war");
        WAR = b.comment("Phase 4: AI factions declare war on each other, fight abstract campaigns and make peace (design section 18).",
                "Wars that involve a player's faction also need againstPlayers. Off: no new wars; running wars go on until peace.")
            .define("enabled", true);
        WAR_TRUCE_DAYS = b.comment("Days after a peace (or an ultimatum that was met) before the two may go to war again.")
            .defineInRange("truceDays", 60, 0, 3650);
        WAR_DECLARE_THRESHOLD = b.comment("An AI faction declares war when the war's value D reaches this (design 18.4). Higher: fewer wars.")
            .defineInRange("declareThreshold", 8.0, 0.0, 1000.0);
        WAR_MAX_DAYS = b.comment("A war still running after this many days ends in a white peace (both sides exhausted).")
            .defineInRange("maxWarDays", 120, 10, 3650);
        WAR_MAX_ACTIVE = b.comment("At most this many wars at once in the world.").defineInRange("maxActiveWars", 4, 0, 100);
        WAR_DISTANCE = b.comment("Factions only go to war with rivals whose capital is at most this many blocks from theirs.")
            .defineInRange("warDistance", 4000, 100, 100000);
        WAR_BATTLE_INTERVAL = b.comment("Days between two engagements of a war; peace talks fall half-way between them.")
            .defineInRange("battleIntervalDays", 5, 2, 60);
        WAR_ADDON_IDS = b.comment("Mod ids of war addons besides War 'N Taxes (detected by its own id). When one is loaded, Colony Nations",
                "leaves player-vs-player war to it. Fyrd 'N Fealty's id could not be confirmed, so it is not listed by default.")
            .defineListAllowEmpty("addonModIds", java.util.List.of(), () -> "", o -> o instanceof String);
        WAR_AGAINST_PLAYERS = b.comment("Phase 5 (design section 19): AI factions may go to war with a player's faction (always after an ultimatum",
                "the player can meet), and a player's Sovereign may declare war on an AI faction. Off by default, as spec 01 asks.",
                "Turning it off ends every war that involves a player's faction in a white peace.").define("againstPlayers", false);
        WAR_PLAYER_VS_PLAYER = b.comment("Two players' factions may go to war with each other (needs againstPlayers and factions.multiplayer).",
                "Ignored while a war addon is loaded: player-vs-player war is then left to it.").define("playerVsPlayer", false);
        WAR_RAIDS_MAY_BREAK_BLOCKS = b.comment("A war raid is run by MineColonies' own raid system only while its raiders cannot break blocks or",
                "doors (MineColonies server config raidersbreakblocks = false and raidersbreakdoors = false; both default to true).",
                "Otherwise the raid is settled without raiders and the colony is not touched. true: run MineColonies raids anyway.")
            .define("raidsMayBreakBlocks", false);
        WAR_INTERDICT_RADIUS = b.comment("A caravan of a player's faction at war is at risk when its road passes this close (blocks) to an enemy",
                "settlement; one sent to the enemy is always seized.").defineInRange("interdictRadius", 600, 0, 10000);
        WAR_ULTIMATUM_DAYS = b.comment("Days a player's faction has to answer an AI faction's ultimatum before it declares war.")
            .defineInRange("ultimatumDays", 3, 1, 30);
        WAR_CAPTURE_RADIUS = b.comment("Phase 5 part 2 (design section 20.3): a member of a player's faction at war takes an AI town by holding the",
                "area this many blocks around its Town Hall (across and up or down).").defineInRange("captureRadius", 16, 4, 64);
        WAR_CAPTURE_SECONDS = b.comment("Seconds the Town Hall area must be held, with no guard of the town in it, to take the town.")
            .defineInRange("captureSeconds", 300, 10, 3600);
        WAR_HOSTILE_GUARDS = b.comment("While their factions are at war, members of a player's faction get MineColonies' Hostile rank in the enemy's",
                "real towns, so the towns' guards attack them and defend the Town Hall. Only ranks Colony Nations gave are taken back at peace.")
            .define("hostileGuards", true);
        b.pop();
        b.push("captives");
        CAPTIVES = b.comment("Phase 7 (design section 23): the winner of a battle, siege or raid takes part of the loser's casualties captive",
                "(only from towns Colony Nations simulates: a player's colony never loses a citizen). Captives are ransomed, exchanged at",
                "peace, freed or released. Off: none are taken and everyone held goes home.").define("enabled", true);
        CAPTIVE_LABOUR = b.comment("Spec 01 section 1.5: captives work only where the government's model documents it (Jarldom farms, Polis",
                "state mines, Pharaonic Throne crown estates), in simulated towns. On by default because historical accuracy is mandatory;",
                "off: captives are held, ransomed or exchanged but never work.").define("enableCaptiveLabor", true);
        CAPTIVE_CITIZENS = b.comment("Phase 7 part 3 (design section 25): while a faction's capital is a loaded colony, its captives live there as",
                "real citizens with captive status (adults only; never guards; only the documented work; no courtship, romance or",
                "marriage). An AI capital gives them up to a quarter of its beds, a player's colony only its free beds. Off: captives",
                "stay a count, and captive citizens already in a colony leave it.").define("realCitizens", true);
        b.pop();
        b.push("sultanate");
        SULTANATE = b.comment("Phase 7 part 2 (design section 24): an AI Sultanate collects the jizya, makes the devshirme levy and pays its",
                "Janissary corps, and a fifth of its captives joins the corps (spec 01 section 1.2, Historical Basis section 13). Only in",
                "towns Colony Nations simulates. Off: none of it happens.").define("enabled", true);
        PROTECTED_SHARE = b.comment("Share of each simulated Sultanate town's people who follow a protected religion (they pay the jizya and",
                "are levied). A stand-in until the Religion module (07) gives settlements faiths: a game number, not a historical figure.")
            .defineInRange("protectedShare", 0.3, 0.0, 1.0);
        b.pop();
        b.push("institutions");
        INSTITUTIONS = b.comment("Phase 7 part 3c (design section 27): the 33 institutions that have no other rule act (royal progress,",
                "baronial council, retinue, ship levy, skald, closed ports, flood measure, storehouses, relay runners, assembly,",
                "sortition, Great Council, Council of Ten, hired companies, brehon judges, cattle raids, commanderies, timar and the",
                "rest; spec 01 section 1.5). Their numbers are game balance. Off: those institutions are in name only.").define("enabled", true);
        b.pop();
        b.pop();

        b.push("factions");
        FACTIONS = b.comment("Factions module 02 (factions, members and ranks). Off: no invitations, no colony ranks written for members, no",
                "capital transfer and no grouping; the faction records stay as they are.").define("enabled", true);
        PLAYER_ONE_FACTION = b.comment("All colonies of a player form one faction (spec 02). Off: one faction per colony, as before 0.8.0.")
            .define("playerColoniesFormOneFaction", true);
        SYNC_COLONY_RANKS = b.comment("Give faction members a MineColonies rank in every faction colony they do not own: Sovereign and Lords",
                "become Officer, Members become Friend. Only ranks written by Colony Nations are ever changed or removed again.")
            .define("syncColonyRanks", true);
        LEAVE_COOLDOWN_DAYS = b.comment("Days between asking to leave a faction and leaving with your settlements.")
            .defineInRange("leaveCooldownDays", 3, 0, 60);
        LEAVE_STABILITY_PENALTY = b.comment("Stability the faction loses when a member leaves (0-100 scale, spec 01).")
            .defineInRange("leaveStabilityPenalty", 5.0, 0.0, 50.0);
        INVITE_DAYS = b.comment("Days an invitation to join a faction stays valid.").defineInRange("inviteDays", 7, 1, 60);
        FACTION_PANEL = b.comment("The Faction panel (spec 02 Phase 2): a key (default comma, change it in Controls) opens a list of the",
                "factions you have met and their details. Off: the key does nothing and the server answers no panel requests.")
            .define("panel", true);
        MULTIPLAYER = b.comment("Features for several real players in one world (single-player audit SP-1, docs/ledger/single-player-audit.md):",
                "faction invitations, joining and leaving, the Members tab, colony ranks for members other than the owner, and",
                "player-vs-player war. Off (the default; the pack is played single-player): a faction has one owner, and those",
                "commands and pages are not offered. The owner still gets a rank in the faction's own colonies that a",
                "Colony Nations FakePlayer owns (outposts, captured towns).").define("multiplayer", false);
        EXPANSION_BORDER = b.comment("The expansion border (docs/territory/expansion-border.md): a faction may settle a new settlement only within",
                "expansionBorderMultiplier x the border radius of one of its settlements or outposts in that dimension, and found an",
                "outpost only within outpostBorderMultiplier times that. The first settlement is free. Applies to AI factions (joining",
                "a new town) and players (placing a Town Hall, founding an outpost). Off: no such limit.").define("expansionBorder", true);
        EXPANSION_BORDER_MULTIPLIER = b.comment("A new settlement must lie within this many times a holding's border radius (territory radius),",
                "at most expansionBorderMaxChunks.")
            .defineInRange("expansionBorderMultiplier", 5.0, 1.0, 100.0);
        EXPANSION_BORDER_MAX_CHUNKS = b.comment("Largest expansion border around one holding, in chunks (Scott: settlements within 15 chunks, so",
                "outposts, at twice that, reach further). 0 = no cap: only the multiplier counts.")
            .defineInRange("expansionBorderMaxChunks", 15.0, 0.0, 256.0);
        OUTPOST_BORDER_MULTIPLIER = b.comment("A new outpost may lie this many times further out than a new settlement (2 = twice the expansion border).")
            .defineInRange("outpostBorderMultiplier", 2.0, 1.0, 20.0);
        OUTPOST_BORDER_REPLACES_DISTANCE = b.comment("While the expansion border is on, the outpost border replaces outposts.maxDistanceChunks as the outpost's",
                "distance limit. Off (Scott's choice, the default): an outpost must meet both (maxDistanceChunks from a settlement and",
                "inside the outpost border).")
            .define("outpostBorderReplacesMaxDistance", false);

        b.push("network");
        NETWORK = b.comment("The faction network (spec 02 Phase 3, docs/factions/design.md section 12): connectivity of each settlement to",
                "its capital, faction roads, freight, migration, shared knowledge and settlement roles. Off: connectivity is not",
                "computed, no settlement is cut off and the network bonuses stop.").define("enabled", true);
        NET_HALF_DISTANCE = b.comment("Blocks at which a link without a road has quality 0.5: q = H / (H + effective distance).")
            .defineInRange("halfDistance", 1000.0, 50.0, 100000.0);
        NET_ROAD_FACTOR = b.comment("An open faction road makes a link count as this share of its length.")
            .defineInRange("roadFactor", 0.5, 0.05, 1.0);
        NET_DANGER_FACTOR = b.comment("Link quality multiplier when the route passes an Unfriendly faction's settlement.")
            .defineInRange("unfriendlyFactor", 0.5, 0.0, 1.0);
        NET_FOREIGN_FACTOR = b.comment("Link quality multiplier when the route passes any other (not Hostile, not Unfriendly) faction's settlement.")
            .defineInRange("foreignFactor", 0.8, 0.0, 1.0);
        NET_ZONE_BLOCKS = b.comment("A route passes a settlement when it comes within the settlement's radius plus this many blocks.",
                "A route passing a Hostile faction's settlement is blocked.").defineInRange("zoneBlocks", 200, 0, 5000);
        NET_FREIGHT_SHARE = b.comment("Share of a settlement's surplus offered to faction settlements short of a 7-day buffer, each day.")
            .defineInRange("freightShare", 0.25, 0.0, 1.0);
        NET_MIGRATION_CHANCE = b.comment("Daily chance (times both connectivities) that one citizen moves from an unhappy or crowded",
                "settlement to one with room.").defineInRange("migrationChance", 0.25, 0.0, 1.0);
        NET_KNOWLEDGE_PER_LEVEL = b.comment("Faster building per level of library + school + university in the best connected settlement.")
            .defineInRange("knowledgePerLevel", 0.02, 0.0, 1.0);
        NET_KNOWLEDGE_MAX = b.comment("Largest building speed bonus from shared knowledge.").defineInRange("knowledgeMax", 0.2, 0.0, 2.0);
        NET_REINFORCEMENT_SHARE = b.comment("Share of a connected settlement's defence counted as reinforcement for another (shown only).")
            .defineInRange("reinforcementShare", 0.25, 0.0, 1.0);
        NET_CUT_OFF_MORALE = b.comment("Morale a cut-off simulated settlement loses each day.").defineInRange("cutOffMorale", 1.0, 0.0, 20.0);
        NET_CUT_OFF_STABILITY = b.comment("Stability the faction loses each day for each cut-off settlement (0-100 scale).")
            .defineInRange("cutOffStability", 0.25, 0.0, 10.0);
        NET_AI_ROADS = b.comment("AI factions build roads between their settlements, one at a time, paid in stone and wood by the capital.")
            .define("aiRoads", true);
        NET_ROAD_STONE = b.comment("Stone a faction road costs per 100 blocks.").defineInRange("roadStonePer100", 5.0, 0.0, 1000.0);
        NET_ROAD_WOOD = b.comment("Wood a faction road costs per 100 blocks.").defineInRange("roadWoodPer100", 2.0, 0.0, 1000.0);
        NET_ROAD_BLOCKS_PER_DAY = b.comment("Blocks of faction road built per day.").defineInRange("roadBlocksPerDay", 200, 1, 100000);
        NET_MAX_ROAD_BLOCKS = b.comment("AI factions do not build a road longer than this.").defineInRange("maxRoadBlocks", 2000, 1, 100000);
        b.pop();

        b.push("goals");
        GOALS = b.comment("Faction goals (spec 02 Phase 4, docs/factions/design.md section 13): each AI faction chooses a primary and a",
                "secondary goal from its government, climate, capital terrain, culture and traits; goals weigh its treaties, builds,",
                "expansion, roads and incidents, and goal pairs drift Opinion between factions. Off: goals are cleared at the next dawn",
                "and every goal effect stops.").define("enabled", true);
        GOAL_REVIEW_DAYS = b.comment("Days between reviews of a faction's goals (a new leader, government or capital always forces one).")
            .defineInRange("reviewDays", 30, 1, 3650);
        GOAL_HYSTERESIS = b.comment("At a review, a new goal must score this much more than the current one to replace it (0.15 = 15%).")
            .defineInRange("hysteresis", 0.15, 0.0, 2.0);
        GOAL_OPINION_CAP = b.comment("Largest Opinion (either way) that goal interactions can build up between two factions.")
            .defineInRange("opinionCap", 25.0, 0.0, 100.0);
        GOAL_OPINION_FADE = b.comment("Opinion from goals fades by this much a day once the goals no longer interact.")
            .defineInRange("opinionFade", 0.5, 0.0, 100.0);
        b.pop();
        b.pop();

        b.push("territory");
        TERRITORY = b.comment("Factions module 03 (Territory and Borders, docs/territory/design.md): political borders per chunk, computed",
                "from every faction's settlements and the terrain (mountains, rivers and seas bend them) without loading or generating",
                "chunks. Borders restrict nothing physically and never change MineColonies claims. Off: no territory is computed",
                "and the saved territory is left as it is.").define("enabled", true);
        TERRITORY_BUDGET_MICROS = b.comment("Most time territory work may take in one server tick, in microseconds (sampling terrain,",
                "propagating influence and settling owners are spread over ticks).").defineInRange("budgetMicros", 500, 50, 20000);
        TERRITORY_LAMBDA = b.comment("Reach scale lambda in I = S x exp(-D / lambda): the cost distance (1 = one chunk of open land) over",
                "which influence falls to 1/e. Multiplied by the government's expansion drive reach.").defineInRange("lambda", 8.0, 1.0, 64.0);
        TERRITORY_MIN_INFLUENCE = b.comment("Least influence that can own a chunk.").defineInRange("minInfluence", 0.25, 0.01, 10.0);
        TERRITORY_CONTESTED_MARGIN = b.comment("A chunk is contested when the runner-up has at least (1 - this) of the owner's influence.")
            .defineInRange("contestedMargin", 0.15, 0.0, 1.0);
        TERRITORY_HYSTERESIS_MARGIN = b.comment("A challenger must lead the holder by this share (0.10 = 10%) to start taking a chunk.")
            .defineInRange("hysteresisMargin", 0.10, 0.0, 2.0);
        TERRITORY_HYSTERESIS_EVALUATIONS = b.comment("Evaluations in a row (one a day, plus one after each recompute) a challenger must lead",
                "by the margin before the chunk changes hands.").defineInRange("hysteresisEvaluations", 3, 1, 30);
        TERRITORY_SNAP_SHARE = b.comment("Snap to water: the runner-up keeps its own bank of a river or coast if it has at least this share of",
                "the influence of a winner whose path crossed the water.").defineInRange("snapShare", 0.5, 0.0, 1.0);
        TERRITORY_MAX_RADIUS = b.comment("Largest distance in chunks a settlement's influence is searched (bounds the work).")
            .defineInRange("maxRadius", 40, 4, 128);
        TERRITORY_POPULATION_WEIGHT = b.comment("Strength bonus of a full population: S x (1 + this x min(1, population / populationFull)).")
            .defineInRange("populationWeight", 0.5, 0.0, 5.0);
        TERRITORY_POPULATION_FULL = b.comment("Population that gives the full population bonus.").defineInRange("populationFull", 100, 1, 10000);
        TERRITORY_CAPITAL_BONUS = b.comment("Strength multiplier of a faction's capital.").defineInRange("capitalBonus", 1.5, 1.0, 10.0);
        TERRITORY_TIER_BASE = b.comment("Base strength by settlement tier: hamlet, village, town, city.")
            .defineList("tierBase", java.util.List.of(1.0, 1.5, 2.0, 3.0), o -> o instanceof Double d && d > 0 && d < 100);
        TERRITORY_BARRIER_COST = b.comment("Land costing at least this much (and all water) is a natural barrier: never smoothed across.")
            .defineInRange("barrierCost", 3.0, 1.0, 100.0);
        TERRITORY_SMOOTHING_MAJORITY = b.comment("A chunk takes the owner of at least this many of its 8 neighbours (majority filter).")
            .defineInRange("smoothingMajority", 6, 5, 8);
        TERRITORY_REFINE = b.comment("Replace the generator's terrain estimate with the real heightmap when a chunk loads.")
            .define("refineOnLoad", true);
        TERRITORY_ESTIMATE_THREAD = b.comment("Estimate the terrain of unloaded chunks on one background thread, so the server tick never waits for",
                "the world generator (one estimate of a real, non-flat world took about 6 ms on the test server, more than the tick",
                "budget). Off: estimates run inside the territory slice, one at a time. It turns itself off for the session if the",
                "generator fails on that thread.").define("estimateThread", true);
        b.push("sync");
        TERRITORY_SYNC = b.comment("Send the territory layer to players' clients, for Xaero's World Map and the schematic map (spec 03 section 3.4).")
            .define("enabled", true);
        TERRITORY_VISIBILITY = b.comment("Whose territory a player is sent (spec 03 section 3.3): \"known\" = their own faction and factions they",
                "have met (default; an unmet faction's land never reaches the client), \"explored\" = every faction, but only in chunks the",
                "player has been near (see exploreRadius), \"everything\" = every faction everywhere (admins, creative play).",
                "Xaero's maps draw territory only over chunks the player has mapped, in every mode.")
            // Arrays.asList, not List.of: NeoForge tests a missing value (null) with contains(), which List.of refuses.
            .defineInList("visibility", "known", java.util.Arrays.asList("known", "explored", "everything"));
        TERRITORY_SYNC_RADIUS = b.comment("Regions of 32 x 32 chunks around the player that are sent, in each direction (16 = 8192 blocks).")
            .defineInRange("radiusRegions", 16, 1, 128);
        TERRITORY_SYNC_BYTES_PER_SECOND = b.comment("Bandwidth budget per player in steady state, in bytes per second (spec 03 section 3.4).")
            .defineInRange("bytesPerSecond", 8192, 512, 1048576);
        TERRITORY_SYNC_BURST = b.comment("Bytes a player may receive at once when joining or after meeting a faction, above the steady rate.")
            .defineInRange("burstBytes", 65536, 1024, 4194304);
        TERRITORY_SYNC_CHECKS = b.comment("Most regions checked for changes per player per tick.").defineInRange("checksPerTick", 8, 1, 256);
        TERRITORY_EXPLORE_RADIUS = b.comment("Visibility \"explored\": chunks within this many chunks of a player (a square) count as explored by",
                "them, kept per player and dimension in the world save (8 chunks = 128 blocks).")
            .defineInRange("exploreRadius", 8, 1, 32);
        b.pop();
        b.push("adjacency");
        ADJACENCY = b.comment("Border adjacency and its effects (spec 03 section 4; docs/territory/design.md section 10): opinion drift between",
            "neighbours, Border Dispute events, safer caravans and more valuable border projects between neighbours, and the proximity",
            "figure Balance of Power will read. Every number below is game balance.").define("enabled", true);
        ADJ_BORDER_FULL = b.comment("Shared border, in chunk edges (16 blocks each), that counts as a full border (a = 1).")
            .defineInRange("borderFull", 64, 1, 100000);
        ADJ_CONTESTED_FULL = b.comment("Contested chunks between two factions that count as fully contested (c = 1).")
            .defineInRange("contestedFull", 16, 1, 100000);
        ADJ_DRIFT_RATE = b.comment("Opinion drift per day at full border pressure (x pressure below it): negative, or positive under Open",
            "Borders or an Alliance. Also how fast the border modifier fades when the border shrinks or goes.")
            .defineInRange("driftPerDay", 0.5, 0.0, 10.0);
        ADJ_DRIFT_CAP = b.comment("Size of the border opinion modifier at full border pressure (it settles at this x pressure).")
            .defineInRange("driftCap", 20.0, 0.0, 100.0);
        ADJ_DISPUTE_PER_CHUNK = b.comment("Daily chance of a Border Dispute per contested chunk between two AI factions that have met.")
            .defineInRange("disputeChancePerChunk", 0.002, 0.0, 1.0);
        ADJ_DISPUTE_MAX = b.comment("Most daily chance of a Border Dispute between one pair (default = the chance of any AI incident, 1/40).")
            .defineInRange("disputeChanceMax", 0.025, 0.0, 1.0);
        ADJ_W_BORDER = b.comment("Proximity weights (spec 04 threat input; normalised by their sum): shared border ...")
            .defineInRange("proximityBorderWeight", 0.35, 0.0, 10.0);
        ADJ_W_CONTESTED = b.comment("... contested chunks ...").defineInRange("proximityContestedWeight", 0.25, 0.0, 10.0);
        ADJ_W_CAPITAL = b.comment("... capital cost distance ...").defineInRange("proximityCapitalWeight", 0.30, 0.0, 10.0);
        ADJ_W_OUTPOSTS = b.comment("... outposts near the border (module 05; 0 until it exists).").defineInRange("proximityOutpostWeight", 0.10, 0.0, 10.0);
        ADJ_CAPITAL_SCALE = b.comment("Capital distance scale: the capital term is exp(-distance / this), distance in open-land chunks.")
            .defineInRange("capitalScale", 40.0, 1.0, 10000.0);
        ADJ_OUTPOSTS_FULL = b.comment("Outposts near the border that count as full pressure (module 05).").defineInRange("outpostsFull", 4, 1, 1000);
        ADJ_TRADE_RISK_CUT = b.comment("Caravan risk between neighbours x (1 - this x a).").defineInRange("tradeRiskCut", 0.25, 0.0, 1.0);
        ADJ_PROJECT_VALUE = b.comment("Extra value an AI faction sees in a border project (trade road, bridge or harbour, market fair) with a",
            "neighbour, x a, in the same points as a project's terms.").defineInRange("borderProjectValue", 4.0, 0.0, 100.0);
        ADJ_CLOSE_CHUNKS = b.comment("Capitals at most this many chunks apart (either axis) get a capital cost distance.")
            .defineInRange("capitalPairChunks", 80, 1, 1000);
        ADJ_PATH_MICROS = b.comment("Time per server tick for capital-to-capital paths, in microseconds (they run once a day).")
            .defineInRange("pathMicrosPerTick", 100, 10, 10000);
        ADJ_PATH_MAX_NODES = b.comment("Most chunks one capital-to-capital search expands before it gives up (no distance).")
            .defineInRange("pathMaxNodes", 20000, 100, 1000000);
        b.pop();
        b.push("drive");
        DRIVE_GOAL_WEIGHT = b.comment("Expansion drive modifiers (spec 03 section 2.5; docs/territory/design.md section 11). How far a faction's",
            "goals move its drive: modifier = 1 + this x (the goals' expansion factor - 1); 0 = goals do not matter.")
            .defineInRange("goalWeight", 0.3, 0.0, 2.0);
        DRIVE_MIN = b.comment("Lowest drive modifier (goal x leader traits x Balance of Power).").defineInRange("modifierMin", 0.7, 0.1, 1.0);
        DRIVE_MAX = b.comment("Highest drive modifier.").defineInRange("modifierMax", 1.4, 1.0, 4.0);
        DRIVE_HARBOUR_NAVAL = b.comment("A finished Bridge or Harbor joint project gives both partners naval capacity (spec 03 section 2.1).")
            .define("harbourGivesNaval", true);
        DRIVE_TIER_FOUNDING = b.comment("The government's expansion drive tier scales how far, and how many, new settlements join a faction",
            "(high 1.25, moderate 1, low trade 0.8, low consolidating 0.75; expansion_drive data, field founding).")
            .define("tierFounding", true);
        b.pop();
        b.pop();

        b.push("power");
        POWER = b.comment("Factions module 04 (Balance of Power, docs/power/design.md): each dawn every faction's military, diplomacy and",
                "economics are compared with every other faction's and combined into a score of 0 to 100 and a world rank (weights in the",
                "bop_weights datapack folder). Off: nothing is computed and the saved scores are left as they are.").define("enabled", true);
        POWER_ALLIES_EXACT = b.comment("Players see the exact Balance of Power of factions they have an Alliance treaty with, as well as their own",
                "(spec 04 open decision, default yes). Off: only their own faction's.").define("alliesSeeExact", true);
        POWER_THREAT = b.comment("Balance of Power Phase 2 (docs/power/design.md sections 10 and 11): each dawn every faction estimates the others'",
                "power through its intelligence and works out the threat each one poses (power, proximity, offense, intent; coefficients in",
                "the threat_coefficients datapack folder). Players see estimates and their faction's threat list in the Faction panel.",
                "Off: no threats are worked out and the panel shows other factions' power as unknown.").define("threat", true);
        POWER_STRATEGIES = b.comment("Balance of Power Phase 3 (docs/power/design.md section 12): each dawn every AI faction picks a response",
                "strategy toward each significant threat (Balance, Bandwagon, Buck-pass, Opportunist, Hegemonic, Seclusion, Accommodate),",
                "weighted by its government (strategy_weights datapack folder, cited in the Historical Basis) and traits. Needs 'threat'.",
                "Off: no strategies are chosen and the saved ones are left as they are.").define("strategies", true);
        POWER_STRATEGY_EFFECTS = b.comment("Balance of Power Phase 3b (docs/power/design.md section 13): what the strategies do and cost. War desire",
                "(Opportunist, Hegemonic up; Bandwagon, Accommodate, Seclusion, Buck-pass down; power transition), treaty value against a shared",
                "threat, 'Common enemy' opinion drift, armament (war strength, defence building) and its upkeep, bandwagon tribute and",
                "Legitimacy, the territory drive, threat from predatory factions, and balancing coalitions. Numbers in threat_coefficients",
                "'effects'. Needs 'strategies'. Off: strategies are still chosen and shown but change nothing.").define("strategyEffects", true);
        POWER_VASSALS = b.comment("Balance of Power Phase 3c (docs/power/design.md section 14): treaties of submission. The tribute treaty (the",
                "weaker side pays the stronger every 30 days; AI factions that bandwagon offer it, players may demand it) and the vassal treaty",
                "(only from a war or an ultimatum: war goals 'vassalization' and 'release_vassal'; binds both sides like an alliance; an AI",
                "vassal that grows strong enough revolts unless it keeps its word). An AI faction never makes a player's faction its vassal.",
                "Numbers in the treaties datapack folder. Needs 'enabled'. Off: no new ones are made, running ones end without penalty at",
                "the next dawn, and the two war goals are refused.").define("vassals", true);
        b.pop();

        b.push("outposts");
        OUTPOSTS = b.comment("Factions module 05 (Outposts, docs/outposts/design.md): small forward holdings with at most a few huts, founded",
                "near a faction's own settlement. AI factions found them (admin command '/colonynations outpost found'); near a player they",
                "become real colonies like any AI town. A player faction's Sovereign or a Lord founds one with the Outposts page of the",
                "Government bookmark (a real colony at once). Off: no new outposts; existing ones are left as they are (they keep their caps).")
            .define("enabled", true);
        OUTPOST_BUILDING_CAP = b.comment("Huts an outpost may hold, not counting the Town Hall (its hub), the wall, child buildings, the post box",
                "and the stash (spec 05 section 2: three).").defineInRange("buildingCap", 3, 0, 16);
        OUTPOST_POPULATION_CAP = b.comment("People an outpost keeps (spec 05 section 1, default 8).").defineInRange("populationCap", 8, 1, 64);
        OUTPOST_FOOTPRINT = b.comment("Colony Nations' own footprint radius in chunks: the wall area, the founding territory check and the",
                "influence centre (spec 05 section 1: 2). MineColonies' own claim stays its normal size (Scott's decision D-O1).")
            .defineInRange("footprintChunks", 2, 0, 8);
        OUTPOST_HUB_MAX_LEVEL = b.comment("Highest Town Hall level of an outpost's hub (design 5.5).").defineInRange("hubMaxLevel", 3, 1, 5);
        OUTPOST_MAX_DISTANCE = b.comment("Founding: largest cost distance, in chunks of plains, from the faction's own nearest settlement (its",
                "parent; spec 05 section 4.1: 30). Where the terrain on the way was never sampled, the straight distance is used.")
            .defineInRange("maxDistanceChunks", 30.0, 1.0, 256.0);
        OUTPOST_MIN_FOREIGN = b.comment("Founding: smallest straight distance in chunks from any other faction's settlement or outpost (spec 05",
                "section 4.1: 12).").defineInRange("minForeignChunks", 12.0, 0.0, 256.0);
        OUTPOST_PER_SETTLEMENT = b.comment("Most outposts a faction may hold = perSettlement x its settlements that are not outposts + extra (spec",
                "05 section 4.1: one per settlement plus one).").defineInRange("perSettlement", 1, 0, 16);
        OUTPOST_EXTRA = b.comment("See perSettlement.").defineInRange("extra", 1, 0, 64);
        OUTPOST_CAP_ENFORCEMENT = b.comment("Real outpost colonies (Phase 1b, design 5.2 and 6): at buildingCap counted huts every rank of the colony",
                "loses MineColonies' 'place huts' permission (a fourth hut is refused before it is placed), below it the ranks get it back;",
                "people above populationCap go back to the parent. Off: Colony Nations gives back every 'place huts' permission it took",
                "and changes nothing more. To remove the addon, switch this off and load the world once first (uninstall note).")
            .define("capEnforcement", true);
        OUTPOST_UNDO_EXTRA_HUTS = b.comment("Safety net (design 5.3): a hut that still gets into a full outpost (an op in creative mode, a",
                "reactivated old hut block, another mod), or one not on the government's outpost list, is taken down one tick later and",
                "its hut item given to the nearest member (or dropped at the hut). Needs capEnforcement.")
            .define("undoExtraHuts", true);
        OUTPOST_WALL_PLANNING = b.comment("Phase 2a (design 7.1 to 7.4): plan each outpost's wall loop, gates and tower slots inside its footprint,",
                "on real heightmaps while the footprint's chunks are loaded (never loading one), else on the territory's height estimates.",
                "Planning places no block; building the wall comes in Phase 2b.").define("wallPlanning", true);
        OUTPOST_WALL_MICROS = b.comment("Server time the wall planner may use per tick, in microseconds (reading one chunk of terrain also",
                "counts once per tick).").defineInRange("wallPlannerMicros", 300, 50, 5000);
        OUTPOST_SUPPLY = b.comment("Phase 3a (design 8): supply and isolation (stores, garrison morale and readiness, cut-off events) and AI",
                "outposts' upkeep. Off: no outpost's supply, morale or readiness changes.").define("supply", true);
        OUTPOST_PRESSURE_CHUNKS = b.comment("Phase 3b (design 10.2): an outpost within this many chunks of a chunk another faction owns counts",
                "toward that faction's threat and border proximity from the outpost's owner.").defineInRange("pressureChunks", 16, 1, 64);
        OUTPOST_AI_FOUNDING = b.comment("Phase 4 (design 11): AI factions look for outpost sites on their council day (every 10 days) and found",
                "one when a site scores at least 0.40 and the day's roll (0.3 x founding reach) succeeds. Reads only sampled terrain of",
                "the territory module (needs territory.enabled); never loads a chunk. Off: AI factions found no outposts by themselves.")
            .define("aiFounding", true);
        OUTPOST_SITE_MICROS = b.comment("Server time the AI site search may use per tick, in microseconds (design 11.6).")
            .defineInRange("siteSearchMicros", 200, 50, 5000);
        OUTPOST_CAPTURE = b.comment("Phase 5a (design 9.1, 9.2): an outpost won in a siege or by surrender, or ceded at peace (war goal",
                "border_settlement), changes hands; off: a siege only occupies it, a starving garrison abandons it.").define("capture", true);
        OUTPOST_CHARTER = b.comment("Phase 5a (design 9.4): an outpost held charterDays days with a road to its faction's settlements may be",
                "chartered into a full settlement for charterEmeralds (AI factions on their council day with twice the cost).")
            .define("charter", true);
        OUTPOST_CHARTER_DAYS = b.comment("Days an outpost must be held before a charter (spec 05: 10).").defineInRange("charterDays", 10, 0, 365);
        OUTPOST_CHARTER_EMERALDS = b.comment("Emeralds a charter costs (game balance; the spec gives no number).")
            .defineInRange("charterEmeralds", 100.0, 0.0, 100000.0);
        OUTPOST_ABANDON_MODE = b.comment("Phase 5a part 2 (design 9.3): what an abandoned outpost with a real colony becomes. RUINS keeps the colony,",
                "its buildings and containers in place and protected (members keep their ranks to empty it); REMOVE deletes the colony",
                "(buildings stay as plain blocks, hut inventories drop as items). Citizens go home to the parent first either way.")
            .defineEnum("abandonMode", Removal.RUINS);
        OUTPOST_PLAYER_SURRENDER = b.comment("Phase 5a part 2 (design 8.2, 9.2): whether a player faction's real outpost can surrender or be abandoned",
                "by the supply rule (3 days of garrison morale below 20). Off: only its defense rating falls.").define("playerSurrender", false);
        OUTPOST_AI_CAPTURES_PLAYERS = b.comment("Phase 5a part 2 (design 9.1): an AI faction's won siege of a player faction's outpost transfers it",
                "(AI wars against players are off unless government.war.againstPlayers is on).").define("aiCapturesPlayerOutposts", true);
        b.pop();

        b.push("economy");
        ECONOMY = b.comment("Factions module 06 (Emerald Economy, docs/economy/design.md): every emerald a faction or town gains or spends",
                "is a logged transfer. Off: bankruptcy has no effects and Balance of Power reads income as before; the log still runs.")
            .define("enabled", true);
        ECONOMY_LOG_SIZE = b.comment("Transfers kept in the overall log (/colonynations economy log).").defineInRange("logSize", 2000, 50, 100000);
        ECONOMY_SOLVENT_DAYS = b.comment("Bankruptcy (design 2.7): days without being bankrupt before a new bankruptcy posts its event again.")
            .defineInRange("solventDays", 10, 0, 3650);
        ECONOMY_WRITE_OFF_DAYS = b.comment("Unpaid upkeep (arrears) older than this many days is written off, costing Legitimacy.")
            .defineInRange("writeOffDays", 60, 1, 3650);
        ECONOMY_BANKRUPT_STABILITY = b.comment("Stability target lost while a faction is bankrupt.").defineInRange("bankruptStability", 5.0, 0.0, 100.0);
        ECONOMY_WRITE_OFF_LEGITIMACY = b.comment("Legitimacy lost when arrears are written off.").defineInRange("writeOffLegitimacy", 5.0, 0.0, 100.0);
        ECONOMY_LEDGER_INCOME = b.comment("Balance of Power's income input reads the ledger (design 2.8). Off: the change in funds (D-P9).")
            .define("ledgerIncome", true);
        ECONOMY_REFORM_DAYS = b.comment("Phase 2a (design 7.4): days a reform's change of exchange mode takes; the coin share moves linearly.")
            .defineInRange("reformTransitionDays", 30, 1, 3650);
        ECONOMY_REFORM_STABILITY = b.comment("Stability target lost while a faction's exchange mode changes after a reform.")
            .defineInRange("reformStability", 5.0, 0.0, 100.0);
        b.push("money");
        ECONOMY_LEGACY_PURSE_INCOME = b.comment("Phase 4b (design 4.3): AI town purses refill by themselves each day (1 + 0.25 x people, up to 32 + 4 x people),",
                "as before the Emerald Economy. Off: a town's emeralds come only from wages, mining, the Mint and trade.")
            .define("legacyPurseIncome", com.aexm.colonynations.economy.EconomySettings.LEGACY_PURSE_INCOME);
        ECONOMY_ATTRITION = b.comment("Phase 4b (design 4.1): share of every AI town purse and citizen purse lost each day (coin worn, buried or",
                "hoarded); the sink that keeps the money supply bounded. Game balance, not history.")
            .defineInRange("attrition", com.aexm.colonynations.economy.EconomySettings.ATTRITION, 0.0, 0.1);
        b.pop();
        ECONOMY_STOREHOUSE = b.comment("Phase 4b (design 11.1, 12): AI towns pay taxes in kind and labour (goods from their stock to the capital's,",
                "the faction storehouse) where their government's exchange mode has them, and the storehouse of a rations or",
                "redistribution government (Pharaonic Throne, Sapa Empire) issues food, goods and luxury to its towns, whose morale",
                "then follows how well they are supplied (adequacy). Off: none of these.").define("storehouse", true);
        b.push("geography");
        ECONOMY_MINING = b.comment("Phase 4b (design 5.2): simulated AI towns mine emeralds each dawn, price_rules emeraldsPerMineLevel x richness",
                "x their miner levels. Richness is the share of the 9 x 9 chunks around a town whose biome is emerald country.").define("mining", true);
        ECONOMY_EXTRA_BIOMES = b.comment("Biome ids added to emerald country (design 5.1), on top of the biome tag colonynations:emerald_biomes and the",
                "biomes whose generation places an ore of #c:ores/emerald (read at server start).")
            .defineListAllowEmpty("extraBiomes", List.of(), () -> "", o -> o instanceof String);
        ECONOMY_POLITICS = b.comment("Phase 4b (design 5.3): emeralds in AI choices. Emerald country near a faction raises its Mineral Wealth goal",
                "(x 1 + 0.5 x the share nearby), conquering a rival's emerald country when it holds none adds 2 to a war plan, and a",
                "faction whose income is below its upkeep over 30 days trades (x1.25), raids (x1.15) and conquers (x1.15) more and asks",
                "weaker factions for tribute. Off: none of these.").define("politics", true);
        ECONOMY_BORDER_WEIGHT = b.comment("Phase 4b part 4 (design 5.3, contested ground): with politics on and the Territory module, a shared border's",
                "pressure (territory.adjacency) gains this x the share of its border chunks that are emerald country, capped at 1. 0: none.")
            .defineInRange("borderWeight", 0.25, 0.0, 1.0);
        b.pop();
        b.pop();

        b.push("religion");
        RELIGION = b.comment("Factions module 07 (Religion, docs/religion/design.md): each faction has a state religion that follows its government,",
                "every settlement a religious make-up and every person a devotion; a faction whose people do not share its state religion",
                "loses Stability. Off: no daily run, the Stability term goes away at the next dawn, the Sultanate's jizya and levy go back",
                "to government.sultanate.protectedShare, and the saved record is kept.")
            .define("enabled", true);
        RELIGION_GENERIC_LABELS = b.comment("Show invented generic names ('the Western Church') instead of the traditions' historical names.")
            .define("genericLabels", false);
        RELIGION_STABILITY = b.comment("Stability target term from the state religion's share (design 3.3: 25 x (share - 0.8), between -10 and +5,",
                "a loss scaled by the policy toward other religions).").define("stabilityEnabled", true);
        RELIGION_DEVOTION_RATE = b.comment("Share of the gap to its target that devotion closes a day (design 3.2; at most 2 points a day).")
            .defineInRange("devotionRate", 0.05, 0.0, 1.0);
        RELIGION_UTRAQUIST_SHARE = b.comment("Share of Utraquists in a new Mining Free Town (design 3.4, D-R11: a game number; the source documents",
                "two confessions in Kutna Hora, not their sizes).").defineInRange("startUtraquistShare", 0.3, 0.0, 1.0);
        RELIGION_PLAYER_DEFAULT = b.comment("State religion of a player's faction without a government (design 3.4, a game default).")
            .define("playerDefault", "latin_christianity");
        RELIGION_CUSTOMS = b.comment("Phase 2b customs (design section 15): observances, festivals, fasts, alms, temple economy and memorials of",
                "each state religion, every one with a benefit and a cost. Off: none of their effects apply.").define("customs", true);
        RELIGION_YEAR_DAYS = b.comment("Days in the game year onto which yearly festivals and fasts are spread (design 5.4: a labeled compression;",
                "a 40-day Lent lasts 40 x yearDays / 365 days). Weekly observances stay every 7 days.").defineInRange("yearDays", 120, 28, 365);
        RELIGION_CONVERSION = b.comment("Phase 3 spread (design 7 and 17): people convert through contact inside their settlement and across",
                "borders, and migrants carry their religion. Off: nobody converts and migrants join the destination's make-up.")
            .define("conversion", true);
        RELIGION_CONVERSION_BASE = b.comment("Base chance a day of the conversion formula (design 7.1 beta: p = base x channel x (1 - devotion/100)",
                "x compatibility x home x policy; a game number).").defineInRange("conversionBase", 0.01, 0.0, 1.0);
        RELIGION_BORDER_RADIUS = b.comment("A foreign faction that does not share a border pulls across it only from a settlement within this many",
                "blocks (design 7.1).").defineInRange("conversionBorderRadius", 600.0, 0.0, 10000.0);
        RELIGION_BORDER_DECAY = b.comment("Blocks over which the pull across a border falls to 1/e (design 7.1: e^(-distance / 300)).")
            .defineInRange("conversionBorderDecay", 300.0, 10.0, 10000.0);
        RELIGION_MISSIONS = b.comment("Phase 4a missions (design 6.2 and 18): a faction whose state religion and government have a missionary",
                "sends one from a temple's missionary slot to another faction's settlement; the target gets channel strength",
                "1 - 0.5^n for n missions there. Off: no mission is sent and none counts.").define("missions", true);
        RELIGION_MISSION_DAYS = b.comment("Days a mission lasts (design 6.2).").defineInRange("missionDays", 30, 1, 3650);
        RELIGION_MISSION_INFLUENCE = b.comment("Influence a mission costs the sender (design 6.2).")
            .defineInRange("missionInfluence", 5.0, 0.0, 1000.0);
        RELIGION_CONGREGATIONS = b.comment("Phase 4a congregations (design 6.2 and 18): an apostle (a universalizing tradition's, with a level 4 or",
                "5 temple) founds a lasting congregation where the tradition already has 10%; channel strength 0.5 while it",
                "stands. Off: none is founded and none counts.").define("congregations", true);
        RELIGION_CONGREGATION_INFLUENCE = b.comment("Influence a congregation costs (design 6.2).")
            .defineInRange("congregationInfluence", 20.0, 0.0, 1000.0);
        RELIGION_CONGREGATION_EMERALDS = b.comment("Emeralds a congregation costs, from the treasury (design 6.2).")
            .defineInRange("congregationEmeralds", 10.0, 0.0, 100000.0);
        RELIGION_MISSION_REVIEW_DAYS = b.comment("An AI faction considers a mission or a congregation every this many days (design 6.2).")
            .defineInRange("missionReviewDays", 10, 1, 365);
        RELIGION_MISSION_RADIUS = b.comment("An AI faction sends missionaries only to settlements within this many blocks of one of its own",
                "(design 6.2).").defineInRange("missionRadius", 600.0, 0.0, 100000.0);
        RELIGION_CONQUEST = b.comment("Phase 4b conquest (design 6.4 and 19): a settlement occupied in a war or ceded by a peace term counts as",
                "taken by its new holder, whose policy applies there: conquest_conversion pulls 4x to its religion for the first",
                "conquestDays (then 2x) and rolls a rising (0.002 x minority share a day, Stability -5) until the minority falls",
                "below 20%; incorporation pulls 1.5x. Off: nothing counts as taken and no rising is rolled.").define("conquest", true);
        RELIGION_CONQUEST_DAYS = b.comment("Days after a taking during which conquest_conversion pulls 4x and risings are rolled (design 6.3, 6.4).")
            .defineInRange("conquestDays", 100, 1, 3650);
        RELIGION_POLICY_INFLUENCE = b.comment("Influence a change of the policy toward other religions costs; the leader or council must agree",
                "(design 6.3 and 19.4).").defineInRange("policyChangeInfluence", 25.0, 0.0, 1000.0);
        RELIGION_RELATIONS = b.comment("Phase 5a religion in relations (design 8 and 20): shared faith drifts opinion up to +10, friction between",
                "faiths drifts it down (-8 x friction) and raises threat, religious incidents (-10, fade 60 days) and a religious bloc",
                "diplomacy input. Off: religion leaves opinion, threat, treaties, goals and power alone.").define("relations", true);
        RELIGION_HOLY_WAR = b.comment("Phase 5a casus belli holy_war (design 8.3 and 21.1), only where the tradition data documents it for the",
                "government (Latin monarchy, merchant republic, ecclesiastical principality, military order state; the Sultanate with its",
                "Spiritual seat filled), against a faction of another state religion, and never by religion alone: it also needs a",
                "religious incident between them in the last 120 days or co-religionists (30% of a settlement) under the target. Off: no",
                "faction holds it and any held is removed.").define("holyWar", true);
        RELIGION_REFORM = b.comment("Phase 5a player state-religion reform (design 9.4 and 21.2): the leader or council must agree; then a 20-day",
                "transition (Stability target -20), Legitimacy -10 at the end and the policy reset. Off: no reform is heard and a running",
                "one is dropped.").define("reform", true);
        RELIGION_REFORM_INFLUENCE = b.comment("Influence a state-religion reform costs; half comes back when it is turned down (design 21.2).")
            .defineInRange("reformInfluence", 60.0, 0.0, 1000.0);
        RELIGION_JARLDOM_CONVERSION = b.comment("Phase 5a: an AI Jarldom in contact with a Latin Christian faction may convert on its review day (chance",
                "0.02, x2 with that faction's mission or congregation in its towns; design 9.4 and 21.2). Off: AI factions keep their",
                "government's religion.").define("jarldomConversion", true);
        RELIGION_PILGRIMAGES = b.comment("Phase 5a pilgrimages (design 22): a tradition with a pilgrimage centre (a capital with a level 3 temple of",
                "its faith, or a Great Temple) keeps its pilgrimage custom (Latin pilgrimage, Ise, Eleusis, Hajj): devotion up, 2% of",
                "adherents away for the days, the Hajj costs 5 emeralds. Off: no tradition has a centre and no pilgrimage is kept.")
            .define("pilgrimages", true);
        RELIGION_RELATIONS_LINK = b.comment("Phase 5a part 4 (design 23): tell Colony Relations each citizen's faith (a mild compatibility factor,",
                "weighted by its own faithAffinity setting) and which clergy officiate weddings and funerals where the tradition's",
                "sources say they did. Off: Colony Relations sees no faith and no officiant. Needs Colony Relations 0.6.0 or later.")
            .define("relationsLink", true);
        b.pop();

        b.push("capitals");
        CAPITALS = b.comment("Factions module 08 (Capital Settlements, docs/capitals/design.md): a faction's capital is fixed until lost; on a loss",
                "status moves by tier, population, connectivity and cost distance (outposts last), the faction's Legitimacy and Stability",
                "drop by its government's band, and a joining settlement never starts above its capital. Off: the capital still moves to",
                "the next settlement, with no shock, no selection window, no growth bonus and no joiner limit; the saved records are kept.")
            .define("enabled", true);
        CAPITAL_SELECTION_DAYS = b.comment("Days a player faction's Sovereign has to choose another of their own settlements as capital, once (design 3.2).")
            .defineInRange("selectionDays", 30, 0, 3650);
        CAPITAL_LOSS_LEGITIMACY = b.comment("Legitimacy lost with the capital, times the government's band (design 4.4; game balance).")
            .defineInRange("lossLegitimacy", 15.0, 0.0, 100.0);
        CAPITAL_LOSS_STABILITY = b.comment("Stability lost with the capital, times the government's band (design 4.4; game balance).")
            .defineInRange("lossStability", 10.0, 0.0, 100.0);
        CAPITAL_SHOCK_BANDS = b.comment("Multipliers of the bands low, normal, high, severe (each government's band: Historical Basis 21.14).")
            .defineList("shockBands", java.util.Arrays.asList(0.5, 1.0, 1.5, 2.0), o -> o instanceof Double d && d >= 0 && d <= 10);
        CAPITAL_REBUILD_DISCOUNT = b.comment("Share taken off the emerald fee of the new capital's first core buildings after a transfer (design 4.5;",
                "core buildings come in a later phase).").defineInRange("rebuildDiscount", 0.5, 0.0, 1.0);
        CAPITAL_REBUILD_DISCOUNT_DAYS = b.comment("Days after a transfer that the rebuild discount lasts.").defineInRange("rebuildDiscountDays", 120, 0, 3650);
        CAPITAL_REBUILD_DISCOUNT_COUNT = b.comment("Core buildings the rebuild discount covers.").defineInRange("rebuildDiscountCount", 3, 0, 3);
        CAPITAL_GROWTH_BONUS = b.comment("Daily growth of a simulated capital, times this (design 5.1: the capital grows fastest; game balance).")
            .defineInRange("capitalGrowthBonus", 1.25, 0.0, 10.0);
        CAPITAL_SYNC_PLAYERS = b.comment("Each dawn, player settlements' tier, population and buildings are read from their colony (read only), so the",
                "transfer order and other modules see what the colony has (design 4.3). Off: player settlements keep the last values read.")
            .define("syncPlayerSettlements", true);
        CAPITAL_LIBERATION_RETURNS = b.comment("A capital an enemy took in a war is the capital again when it is freed in that same war (design 4.2;",
                "Scott's answer to Q-C6, 2026-12-08). Off: capital status stays where it moved.").define("liberationReturns", true);
        CAPITAL_MITMA = b.comment("Phase 2 part 2 (design 15.4): an AI faction whose government has the mitma institution (Sapa Empire) resettles",
                "part of a town it gains by treaty into its towns of the same climate and moves as many settlers in from its most populous",
                "towns (simulated towns only; Historical Basis section 5, S4).").define("mitma", true);
        CAPITAL_MITMA_SHARE = b.comment("Share of the gained town's people that mitma moves out (and replaces); game balance (S4: a quarter to a",
                "third of the Andean population was resettled, numbers debated).").defineInRange("mitmaShare", 0.25, 0.0, 1.0);
        CAPITAL_HUTS = b.comment("Phase 4 (design 6.3): the six capital-only huts (Palace, Envoy Hall, Treasury, Exchange, Luxury Workshop,",
                "Feast Hall) may be placed and upgraded only in your faction's capital, one of each; a creative placement elsewhere is",
                "taken down. Off: no new capital hut is placed or upgraded; huts already standing stay and nothing is taken down.")
            .define("capitalHuts", true);
        CAPITAL_AI_KIT = b.comment("Design 15.25 (Scott 2026-12-08): an AI faction's capital is built in the world with the six capital huts at",
                "level 1 and at least three level-3 residences. Off: AI capitals are built from their settlement template only.")
            .define("aiCapitalKit", true);
        CAPITAL_AI_LEADER = b.comment("Design 15.26 (Scott 2026-12-08): while the AI capital kit is on, one citizen of an AI faction's capital carries the",
                "faction leader's name, lives in the Palace and holds the council's leader seat in the Town Hall. Off: AI capitals have no",
                "leader citizen (a citizen already named stays as it is).").define("aiLeaderCitizen", true);
        CAPITAL_AI_LEADER_LOOK = b.comment("Design 15.27 (Scott 2026-12-08): the AI faction leader citizen wears its own skin for its culture and",
                "government (original art; dress from the government's historical society, design 15.27). Off: the leader seat's",
                "stock MineColonies aristocrat look.").define("aiLeaderLook", true);
        CAPITAL_HUT_GRACE = b.comment("Phase 4 part 3 (design 15.12): with the Emerald Economy on, a player faction's capital huts charge their upkeep",
                "as a due on the Treasury page; once the faction's upkeep due has been owed for more than this many days, its capital huts",
                "work at a staffed share of 0 until it is paid (game balance).")
            .defineInRange("hutUpkeepGraceDays", 7, 0, 365);
        CAPITAL_CORE = b.comment("Phase 5 (design 7): core buildings (the 15 of spec 08 section 3) in faction capitals: AI factions choose, build,",
                "raise and replace them; their effects, upkeep and Balance of Power inputs apply. Off: nothing is built and none acts;",
                "records stay.").define("coreBuildings", true);
        CAPITAL_SLOTS = b.comment("Core building slots of a capital (spec 08 section 3: three); one of each type, the next one refused.")
            .defineInRange("slots", 3, 0, 15);
        CAPITAL_CITY_SLOTS = b.comment("Core building slots of a City-tier settlement that is not the capital (D-C1: 0; the spec's alternative is 1, Q-C1).",
                "Not used yet: no city builds core buildings in Phase 5.").defineInRange("citySlots", 0, 0, 3);
        CAPITAL_REPLACE_COST = b.comment("Emeralds to demolish a core building and free its slot (design 7.5, game balance).")
            .defineInRange("replaceCost", 30.0, 0.0, 10000.0);
        CAPITAL_REPLACE_COOLDOWN = b.comment("Days a freed slot stays shut after a demolition (design 7.5, game balance).")
            .defineInRange("replaceCooldownDays", 20, 0, 3650);
        CAPITAL_CORE_REVIEW = b.comment("Days between an AI faction's core building reviews (design 7.4: the council review day, 10).")
            .defineInRange("coreReviewDays", 10, 1, 365);
        b.push("gen");
        CAPITAL_GEN_RUNTIME = b.comment("Phase 7 (design 8.6, 15.22): when a player faction's capital colony uses a style pack with no shipped capital",
                "theme (the shipped ones: Medieval Oak, Nordic Spruce, Minecolonies Original), a pack \"Colony Nations Capitals: <style pack>\"",
                "is generated from that pack's materials on a background thread and written to <game folder>/blueprints/; it is reused",
                "until the style pack or the generator changes. Off: nothing is generated; packs already written stay.")
            .define("runtime", true);
        CAPITAL_GEN_ATTEMPTS = b.comment("Attempts per building and form before the shipped Minecolonies Original blueprints are used instead",
                "(one log line each; design 8.4, 8.6).").defineInRange("maxAttempts", 5, 1, 20);
        b.pop();
        b.pop();

        SPEC = b.build();
    }

    private NationsConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    /** Factions module (spec 02) on (also false while the config is not loaded yet). */
    public static boolean factions()
    {
        return SPEC.isLoaded() && ENABLED.get() && FACTIONS.get();
    }

    /**
     * Multi-human features on (single-player audit SP-1): invitations, joining and leaving, the Members tab, colony ranks
     * for members other than the owner, player-vs-player war. False while the config is not loaded.
     */
    public static boolean multiplayer()
    {
        return SPEC.isLoaded() && MULTIPLAYER.get();
    }

    /** Faction network (spec 02 Phase 3) on: the factions module and its network switch. */
    public static boolean network()
    {
        return factions() && NETWORK.get();
    }

    public static Network.Settings networkSettings()
    {
        return new Network.Settings(NET_HALF_DISTANCE.get(), NET_ROAD_FACTOR.get(), NET_DANGER_FACTOR.get(), NET_FOREIGN_FACTOR.get(),
            NET_ZONE_BLOCKS.get(), NET_FREIGHT_SHARE.get(), NET_MIGRATION_CHANCE.get(), NET_KNOWLEDGE_PER_LEVEL.get(), NET_KNOWLEDGE_MAX.get(),
            NET_REINFORCEMENT_SHARE.get(), NET_CUT_OFF_MORALE.get(), NET_CUT_OFF_STABILITY.get(), NET_AI_ROADS.get(), NET_ROAD_STONE.get(),
            NET_ROAD_WOOD.get(), NET_ROAD_BLOCKS_PER_DAY.get(), NET_MAX_ROAD_BLOCKS.get());
    }

    /** Faction goals (spec 02 Phase 4) on: the factions module and its goals switch. */
    public static boolean goals()
    {
        return factions() && GOALS.get();
    }

    public static Goals.Settings goalSettings()
    {
        return new Goals.Settings(GOAL_REVIEW_DAYS.get(), GOAL_HYSTERESIS.get(), GOAL_OPINION_CAP.get(), GOAL_OPINION_FADE.get());
    }

    public static com.aexm.colonynations.government.GovernmentDay.Settings governmentDay()
    {
        return new com.aexm.colonynations.government.GovernmentDay.Settings(government() && GOV_POLICIES.get(), government() && GOV_STAT_CHANGE.get(),
            GOV_ELECTION_DAYS.get(), government() && GOV_MINISTRIES.get());
    }

    /** Government Phase 6: reform settings (on only with the government module); {@code ai} for a revolution's new ruler. */
    public static com.aexm.colonynations.government.Reforms.Settings reforms(final com.aexm.colonynations.diplomacy.AiDiplomacy.Settings ai)
    {
        return new com.aexm.colonynations.government.Reforms.Settings(government() && GOV_REFORMS.get(), government() && GOV_REVOLUTIONS.get(), ai);
    }

    /** Government Phase 6 part 2: event settings (on only with the government module); {@code ai} for a new ruler. */
    public static com.aexm.colonynations.government.GovEvents.Settings events(final com.aexm.colonynations.diplomacy.AiDiplomacy.Settings ai)
    {
        return new com.aexm.colonynations.government.GovEvents.Settings(government() && GOV_EVENTS.get(), GOV_EVENT_CHANCE.get(), ai);
    }

    /** Government Phase 4: war settings (enabled only with the government module); no war addon loaded. */
    public static com.aexm.colonynations.war.Wars.Settings warSettings()
    {
        return warSettings(false);
    }

    /** War settings; {@code addonLoaded}: a war addon is loaded (player-vs-player war is left to it). */
    public static com.aexm.colonynations.war.Wars.Settings warSettings(final boolean addonLoaded)
    {
        return new com.aexm.colonynations.war.Wars.Settings(government() && WAR.get(), WAR_TRUCE_DAYS.get(), WAR_DECLARE_THRESHOLD.get(),
            WAR_MAX_DAYS.get(), WAR_MAX_ACTIVE.get(), WAR_DISTANCE.get(), WAR_BATTLE_INTERVAL.get(), LEDGER_SIZE.get(), WAR_AGAINST_PLAYERS.get(),
            WAR_PLAYER_VS_PLAYER.get() && MULTIPLAYER.get(), WAR_RAIDS_MAY_BREAK_BLOCKS.get(), addonLoaded, WAR_INTERDICT_RADIUS.get(), WAR_ULTIMATUM_DAYS.get());
    }

    /** Government module on (also false while the config is not loaded yet). */
    public static boolean government()
    {
        return SPEC.isLoaded() && ENABLED.get() && GOVERNMENT.get();
    }

    /** Religion module (spec 07) on (also false while the config is not loaded yet); the client reads it for the bookmark. */
    public static boolean religion()
    {
        return SPEC.isLoaded() && ENABLED.get() && RELIGION.get();
    }

    /** Government Phase 7: war captives are taken and held ({@code government.captives.enabled}). */
    public static boolean captives()
    {
        return !SPEC.isLoaded() || CAPTIVES.get();
    }

    /** Government Phase 7: captives work where the model documents it ({@code government.captives.enableCaptiveLabor}). */
    public static boolean captiveLabour()
    {
        return !SPEC.isLoaded() || CAPTIVE_LABOUR.get();
    }

    /** Government Phase 7 part 3: captives live as real citizens in a loaded capital ({@code government.captives.realCitizens}). */
    public static boolean captiveCitizens()
    {
        return !SPEC.isLoaded() || CAPTIVE_CITIZENS.get();
    }

    /** Government Phase 7 part 3: who counts for Popular Support ({@code government.polisFranchise}). */
    public static com.aexm.colonynations.government.Franchise.Rule polisFranchise()
    {
        return SPEC.isLoaded() ? POLIS_FRANCHISE.get() : com.aexm.colonynations.government.Franchise.DEFAULT;
    }

    /** Government Phase 7 part 2: the Sultanate's institutions run ({@code government.sultanate.enabled}). */
    public static boolean sultanate()
    {
        return !SPEC.isLoaded() || SULTANATE.get();
    }

    /** Government Phase 7 part 3c: the other institutions' rules run ({@code government.institutions.enabled}). */
    public static boolean institutions()
    {
        return !SPEC.isLoaded() || INSTITUTIONS.get();
    }

    /** Government Phase 7 part 2: stand-in share of protected-religion people ({@code government.sultanate.protectedShare}). */
    public static double protectedShare()
    {
        return SPEC.isLoaded() ? PROTECTED_SHARE.get() : com.aexm.colonynations.government.Sultanate.DEFAULT_PROTECTED_SHARE;
    }

    /** Roughness a founding site may have: maxRoughness, or levelledRoughness while levelGround is on (docs/17-founding-sites.md). */
    public static double foundingRoughness()
    {
        return LEVEL_GROUND.get() ? Math.max(MAX_ROUGHNESS.get(), LEVELLED_ROUGHNESS.get()) : MAX_ROUGHNESS.get();
    }

    public static SitePlanner.Settings siteSettings()
    {
        return new SitePlanner.Settings(REGION_SIZE.get(), DENSITY.get(), MIN_SPAWN_DISTANCE.get(),
            Math.min(150, REGION_SIZE.get() / 10), MIN_SETTLEMENT_DISTANCE.get());
    }

    public static Founding.Settings foundingSettings()
    {
        return new Founding.Settings(JOIN_CHANCE.get(), REGION_SIZE.get() * 2, MAX_SETTLEMENTS_PER_NATION.get(), VILLAGE_CHANCE.get(),
            TOWN_CHANCE.get(), (int) Math.round(REGION_SIZE.get() * 2.33), DRIVE_TIER_FOUNDING.get());
    }

    /** The expansion border ({@code factions.expansionBorder*}) with the territory numbers; the defaults while not loaded. */
    public static com.aexm.colonynations.territory.ExpansionBorder.Settings expansionBorderSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults();
        }
        return new com.aexm.colonynations.territory.ExpansionBorder.Settings(factions() && EXPANSION_BORDER.get(), EXPANSION_BORDER_MULTIPLIER.get(),
            OUTPOST_BORDER_MULTIPLIER.get(), EXPANSION_BORDER_MAX_CHUNKS.get(), OUTPOST_BORDER_REPLACES_DISTANCE.get(), territoryParams(), driveParams());
    }

    /** Territory Phase 5 drive modifiers ({@code territory.drive}); the defaults while the config is not loaded. */
    public static com.aexm.colonynations.territory.TerritoryInputs.DriveParams driveParams()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.territory.TerritoryInputs.DriveParams.defaults();
        }
        return new com.aexm.colonynations.territory.TerritoryInputs.DriveParams(DRIVE_GOAL_WEIGHT.get(), DRIVE_MIN.get(), DRIVE_MAX.get(),
            DRIVE_HARBOUR_NAVAL.get());
    }

    /** Factions module 03: territory is computed ({@code territory.enabled}). */
    public static boolean territory()
    {
        return !SPEC.isLoaded() || TERRITORY.get();
    }

    /** Factions module 03: the tunable numbers of the border algorithm ({@code territory.*}). */
    /** Border adjacency settings (territory Phase 4); the defaults while the config is not loaded. */
    /** Emerald Economy (spec 06) settings; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.economy.EconomySettings economySettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.economy.EconomySettings.DEFAULT;
        }
        return new com.aexm.colonynations.economy.EconomySettings(ENABLED.get() && ECONOMY.get(), ECONOMY_LOG_SIZE.get(), ECONOMY_SOLVENT_DAYS.get(),
            ECONOMY_WRITE_OFF_DAYS.get(), ECONOMY_BANKRUPT_STABILITY.get(), ECONOMY_WRITE_OFF_LEGITIMACY.get(), ECONOMY_LEDGER_INCOME.get(),
            ECONOMY_REFORM_DAYS.get(), ECONOMY_REFORM_STABILITY.get(), ECONOMY_LEGACY_PURSE_INCOME.get(), ECONOMY_ATTRITION.get());
    }

    /** Outposts (spec 05) settings; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.religion.Religion.Settings religionSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.religion.Religion.Settings.defaults();
        }
        return new com.aexm.colonynations.religion.Religion.Settings(ENABLED.get() && RELIGION.get(), RELIGION_STABILITY.get(),
            RELIGION_DEVOTION_RATE.get(), RELIGION_UTRAQUIST_SHARE.get(), RELIGION_PLAYER_DEFAULT.get(), RELIGION_GENERIC_LABELS.get(),
            RELIGION_CUSTOMS.get(), RELIGION_YEAR_DAYS.get());
    }

    /** Religion Phase 3 spread settings; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.religion.Spread.Settings spreadSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.religion.Spread.Settings.defaults();
        }
        return new com.aexm.colonynations.religion.Spread.Settings(RELIGION_CONVERSION.get(), RELIGION_CONVERSION_BASE.get(),
            RELIGION_BORDER_RADIUS.get(), RELIGION_BORDER_DECAY.get());
    }

    /** Religion Phase 4a missions and congregations; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.religion.Missions.Settings missionSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.religion.Missions.Settings.defaults();
        }
        return new com.aexm.colonynations.religion.Missions.Settings(RELIGION_MISSIONS.get(), RELIGION_CONGREGATIONS.get(),
            RELIGION_MISSION_DAYS.get(), RELIGION_MISSION_INFLUENCE.get(), RELIGION_CONGREGATION_INFLUENCE.get(),
            RELIGION_CONGREGATION_EMERALDS.get(), RELIGION_MISSION_REVIEW_DAYS.get(), RELIGION_MISSION_RADIUS.get());
    }

    /** Religion Phase 4b conquest and policy changes; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.religion.Conquests.Settings conquestSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.religion.Conquests.Settings.defaults();
        }
        return new com.aexm.colonynations.religion.Conquests.Settings(RELIGION_CONQUEST.get(), RELIGION_CONQUEST_DAYS.get(),
            RELIGION_POLICY_INFLUENCE.get());
    }

    /** Religion Phase 5a religion in relations; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.religion.FaithRelations.Settings faithRelationSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.religion.FaithRelations.Settings.defaults();
        }
        return new com.aexm.colonynations.religion.FaithRelations.Settings(RELIGION_RELATIONS.get());
    }

    public static com.aexm.colonynations.religion.HolyWars.Settings holyWarSettings()
    {
        return loaded() ? new com.aexm.colonynations.religion.HolyWars.Settings(RELIGION_HOLY_WAR.get())
            : com.aexm.colonynations.religion.HolyWars.Settings.defaults();
    }

    public static com.aexm.colonynations.religion.Rites.Settings riteSettings()
    {
        return loaded() ? new com.aexm.colonynations.religion.Rites.Settings(RELIGION_RELATIONS_LINK.get())
            : com.aexm.colonynations.religion.Rites.Settings.defaults();
    }

    public static com.aexm.colonynations.religion.Pilgrimages.Settings pilgrimageSettings()
    {
        return loaded() ? new com.aexm.colonynations.religion.Pilgrimages.Settings(RELIGION_PILGRIMAGES.get())
            : com.aexm.colonynations.religion.Pilgrimages.Settings.defaults();
    }

    public static com.aexm.colonynations.religion.StateReligions.Settings stateReligionSettings()
    {
        return loaded() ? new com.aexm.colonynations.religion.StateReligions.Settings(RELIGION_REFORM.get(), RELIGION_JARLDOM_CONVERSION.get(),
            RELIGION_REFORM_INFLUENCE.get()) : com.aexm.colonynations.religion.StateReligions.Settings.defaults();
    }

    /** Capitals (spec 08) settings; the defaults while the config is not loaded. */
    public static com.aexm.colonynations.capital.Mitma.Settings mitmaSettings()
    {
        return loaded() ? new com.aexm.colonynations.capital.Mitma.Settings(CAPITAL_MITMA.get(), CAPITAL_MITMA_SHARE.get())
            : com.aexm.colonynations.capital.Mitma.Settings.defaults();
    }

    /** Capitals Phase 7 (design 15.22): runtime capital packs; defaults while the config is not loaded. */
    public static com.aexm.colonynations.core.CapitalGenService.Settings capitalGenSettings()
    {
        if (!SPEC.isLoaded())
        {
            return com.aexm.colonynations.core.CapitalGenService.Settings.defaults();
        }
        return new com.aexm.colonynations.core.CapitalGenService.Settings(CAPITAL_GEN_RUNTIME.get(), CAPITAL_GEN_ATTEMPTS.get());
    }

    public static com.aexm.colonynations.capital.Capitals.Settings capitalSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.capital.Capitals.Settings.defaults();
        }
        final com.aexm.colonynations.capital.Capitals.Settings d = com.aexm.colonynations.capital.Capitals.Settings.defaults();
        final java.util.List<? extends Double> bands = CAPITAL_SHOCK_BANDS.get();
        final double[] b = {d.bandLow(), d.bandNormal(), d.bandHigh(), d.bandSevere()};
        for (int i = 0; i < 4 && i < bands.size(); i++)
        {
            b[i] = bands.get(i);
        }
        return new com.aexm.colonynations.capital.Capitals.Settings(ENABLED.get() && FACTIONS.get() && CAPITALS.get(), CAPITAL_SELECTION_DAYS.get(),
            CAPITAL_LOSS_LEGITIMACY.get(), CAPITAL_LOSS_STABILITY.get(), b[0], b[1], b[2], b[3], CAPITAL_REBUILD_DISCOUNT.get(),
            CAPITAL_REBUILD_DISCOUNT_DAYS.get(), CAPITAL_REBUILD_DISCOUNT_COUNT.get(), CAPITAL_GROWTH_BONUS.get(), CAPITAL_SYNC_PLAYERS.get(),
            CAPITAL_LIBERATION_RETURNS.get());
    }

    public static com.aexm.colonynations.outpost.Outposts.Settings outpostSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.outpost.Outposts.Settings.defaults();
        }
        return new com.aexm.colonynations.outpost.Outposts.Settings(ENABLED.get() && OUTPOSTS.get(), OUTPOST_BUILDING_CAP.get(),
            OUTPOST_POPULATION_CAP.get(), OUTPOST_FOOTPRINT.get(), OUTPOST_HUB_MAX_LEVEL.get(), OUTPOST_MAX_DISTANCE.get(), OUTPOST_MIN_FOREIGN.get(),
            OUTPOST_PER_SETTLEMENT.get(), OUTPOST_EXTRA.get(), OUTPOST_SUPPLY.get(), OUTPOST_PRESSURE_CHUNKS.get());
    }

    /** Outposts Phase 5a: capture and charter switches, charter days and cost (design 16). */
    public static com.aexm.colonynations.outpost.Fates.Settings fateSettings()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.outpost.Fates.Settings.defaults();
        }
        return new com.aexm.colonynations.outpost.Fates.Settings(OUTPOST_CAPTURE.get(), OUTPOST_CHARTER.get(), OUTPOST_CHARTER_DAYS.get(),
            OUTPOST_CHARTER_EMERALDS.get(), OUTPOST_AI_CAPTURES_PLAYERS.get(), OUTPOST_PLAYER_SURRENDER.get(), false);
    }

    public static com.aexm.colonynations.territory.BorderEffects.Params adjacencyParams()
    {
        if (!loaded())
        {
            return com.aexm.colonynations.territory.BorderEffects.Params.defaults();
        }
        return new com.aexm.colonynations.territory.BorderEffects.Params(ADJ_BORDER_FULL.get(), ADJ_CONTESTED_FULL.get(), ADJ_DRIFT_RATE.get(),
            ADJ_DRIFT_CAP.get(), ADJ_DISPUTE_PER_CHUNK.get(), ADJ_DISPUTE_MAX.get(), ADJ_W_BORDER.get(), ADJ_W_CONTESTED.get(), ADJ_W_CAPITAL.get(),
            ADJ_W_OUTPOSTS.get(), ADJ_CAPITAL_SCALE.get(), ADJ_OUTPOSTS_FULL.get(), ADJ_TRADE_RISK_CUT.get(), ADJ_PROJECT_VALUE.get());
    }

    public static com.aexm.colonynations.territory.Influence.Params territoryParams()
    {
        if (!SPEC.isLoaded())
        {
            return com.aexm.colonynations.territory.Influence.Params.defaults();
        }
        final java.util.List<? extends Double> tiers = TERRITORY_TIER_BASE.get();
        final double[] base = new double[4];
        for (int i = 0; i < 4; i++)
        {
            base[i] = i < tiers.size() ? tiers.get(i) : com.aexm.colonynations.territory.Influence.Params.defaults().tierBase()[i];
        }
        return new com.aexm.colonynations.territory.Influence.Params(TERRITORY_LAMBDA.get(), TERRITORY_MIN_INFLUENCE.get(),
            TERRITORY_CONTESTED_MARGIN.get(), TERRITORY_HYSTERESIS_MARGIN.get(), TERRITORY_HYSTERESIS_EVALUATIONS.get(), TERRITORY_SNAP_SHARE.get(),
            TERRITORY_MAX_RADIUS.get(), TERRITORY_POPULATION_WEIGHT.get(), TERRITORY_POPULATION_FULL.get(), TERRITORY_CAPITAL_BONUS.get(), base,
            TERRITORY_BARRIER_COST.get(), TERRITORY_SMOOTHING_MAJORITY.get());
    }
}
