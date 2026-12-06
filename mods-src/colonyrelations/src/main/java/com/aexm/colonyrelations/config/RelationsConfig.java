package com.aexm.colonyrelations.config;

import com.aexm.colonyrelations.core.RomanceGate;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config, {@code saves/<world>/serverconfig/colonyrelations-server.toml}. Keys and defaults from spec
 * section 12. Keys that only matter for later phases are already here so the file never has to be reshaped;
 * each says which phase uses it. The adults-only romance rule is deliberately NOT a setting.
 */
public final class RelationsConfig
{
    public enum Preview
    {
        FULL,
        HINTS,
        HIDDEN
    }

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLE_ROMANCE;
    public static final ModConfigSpec.BooleanValue ENABLE_PLAYER_ROMANCE;
    public static final ModConfigSpec.EnumValue<RomanceGate.Pool> PLAYER_ROMANCE_POOL;
    public static final ModConfigSpec.BooleanValue ENABLE_MARRIAGE;
    public static final ModConfigSpec.BooleanValue ENABLE_BREAKUPS;
    public static final ModConfigSpec.BooleanValue LEADER_HOUSEHOLD_CHILDREN;
    public static final ModConfigSpec.BooleanValue PREFER_MARRIED_PARENTS;
    public static final ModConfigSpec.BooleanValue OFFICERS_CAN_LEAD;
    public static final ModConfigSpec.BooleanValue IGNORE_WHEN_OFFLINE;
    public static final ModConfigSpec.EnumValue<Preview> EVENT_PREVIEW;
    public static final ModConfigSpec.IntValue DAILY_SOCIAL_ACTIONS;
    public static final ModConfigSpec.DoubleValue EVENT_FREQUENCY;
    public static final ModConfigSpec.IntValue MAX_RECORDS_PER_CITIZEN;
    public static final ModConfigSpec.IntValue GRIEF_DAYS;
    public static final ModConfigSpec.IntValue NEGLECT_DAYS;

    public static final ModConfigSpec.IntValue INTERACT_RANGE;
    public static final ModConfigSpec.IntValue PROXIMITY_RANGE;
    public static final ModConfigSpec.BooleanValue LOG_COLONY_EVENTS;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("romance");
        ENABLE_ROMANCE = b.comment("Citizens can fall for each other (adults only, always).").define("enableRomance", true);
        ENABLE_PLAYER_ROMANCE = b.comment("Players can romance citizens (adults only, always).").define("enablePlayerRomance", true);
        PLAYER_ROMANCE_POOL = b.comment("Which adult citizens players can romance: ADULT_FEMALE, ADULT_MALE or ADULT_ANY.")
            .defineEnum("playerRomancePool", RomanceGate.Pool.ADULT_FEMALE);
        ENABLE_MARRIAGE = b.comment("Phase 2+. Engagements and weddings.").define("enableMarriage", true);
        ENABLE_BREAKUPS = b.comment("Phase 2+. Breakups, separation and divorce.").define("enableBreakups", true);
        LEADER_HOUSEHOLD_CHILDREN = b.comment("Phase 4. 'New Arrival' event for a married leader's household.").define("leaderHouseholdChildren", true);
        PREFER_MARRIED_PARENTS = b.comment("Phase 2. Married couples become MineColonies partners, so native births favour them.")
            .define("preferMarriedParents", true);
        b.pop();

        b.push("leadership");
        OFFICERS_CAN_LEAD = b.comment("Phase 2+. Officers may resolve colony events, not only the owner.").define("officersCanLead", false);
        IGNORE_WHEN_OFFLINE = b.comment("Phase 2+. Off: event windows pause while no permitted player is online.").define("ignoreWhenOffline", false);
        EVENT_PREVIEW = b.comment("Phase 2+. Choice previews in event windows: FULL, HINTS or HIDDEN.").defineEnum("eventPreview", Preview.HINTS);
        EVENT_FREQUENCY = b.comment("Phase 2+. Multiplier on how often colony events fire.").defineInRange("eventFrequency", 1.0, 0.0, 10.0);
        GRIEF_DAYS = b.comment("Phase 2. Days of mourning after a spouse dies.").defineInRange("griefDays", 10, 1, 60);
        NEGLECT_DAYS = b.comment("Phase 3. Days without attention before a player's spouse feels neglected.").defineInRange("neglectDays", 5, 1, 60);
        b.pop();

        b.push("social");
        DAILY_SOCIAL_ACTIONS = b.comment("Social actions each player may spend on each citizen per in-game day.")
            .defineInRange("dailySocialActions", 3, 1, 20);
        MAX_RECORDS_PER_CITIZEN = b.comment("Citizen-to-citizen records kept per citizen; the weakest non-family record is dropped.")
            .defineInRange("maxRecordsPerCitizen", 24, 4, 200);
        INTERACT_RANGE = b.comment("Max distance in blocks between a player and a citizen for social actions.")
            .defineInRange("interactRange", 16, 2, 64);
        PROXIMITY_RANGE = b.comment("Citizens this close to each other slowly get to know each other.")
            .defineInRange("proximityRange", 6, 1, 32);
        b.pop();

        b.push("debug");
        LOG_COLONY_EVENTS = b.comment("Log every MineColonies event Colony Relations receives (Phase 0 hook check).")
            .define("logColonyEvents", false);
        b.pop();

        SPEC = b.build();
    }

    private RelationsConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    public static RomanceGate.Settings gateSettings()
    {
        if (!loaded())
        {
            return RomanceGate.Settings.DEFAULT;
        }
        return new RomanceGate.Settings(ENABLE_ROMANCE.get(), ENABLE_PLAYER_ROMANCE.get(), PLAYER_ROMANCE_POOL.get());
    }
}
