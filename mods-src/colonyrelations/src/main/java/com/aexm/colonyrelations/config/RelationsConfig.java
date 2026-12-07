package com.aexm.colonyrelations.config;

import com.aexm.colonyrelations.core.RomanceGate;
import com.aexm.colonyrelations.core.life.LifeTuning;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.HashSet;
import java.util.Set;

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

    public static final ModConfigSpec.EnumValue<LifeTuning.Pairing> CITIZEN_PAIRING;
    public static final ModConfigSpec.ConfigValue<String> LEISURE_HOURS;
    public static final ModConfigSpec.IntValue RING_WAIT_DAYS;
    public static final ModConfigSpec.BooleanValue RINGLESS_PROPOSALS;
    public static final ModConfigSpec.IntValue DATE_HOURS;
    public static final ModConfigSpec.IntValue JEALOUSY_RANGE;
    public static final ModConfigSpec.IntValue AWAY_DAYS;
    public static final ModConfigSpec.BooleanValue STEWARD_REPORTS;
    public static final ModConfigSpec.BooleanValue RING_REQUESTS;
    public static final ModConfigSpec.IntValue WEDDING_HOUR;
    public static final ModConfigSpec.BooleanValue AUTO_HOUSING;
    public static final ModConfigSpec.BooleanValue ANNOUNCE_LIFE;
    public static final ModConfigSpec.IntValue FAITH_AFFINITY;
    public static final ModConfigSpec.BooleanValue CLERGY_RITES;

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
        NEGLECT_DAYS = b.comment("Phase 3. Days without a social action before a spouse (a player's or a citizen's) loses 3 Romance a day.")
            .defineInRange("neglectDays", 5, 1, 60);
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

        b.push("life");
        CITIZEN_PAIRING = b.comment("Who citizens court on their own: OPPOSITE (a man and a woman) or ANY (any two adults). Adults only, always.")
            .defineEnum("citizenPairing", LifeTuning.Pairing.OPPOSITE);
        LEISURE_HOURS = b.comment("Clock hours (0-23) in which each adult citizen takes one social action. Fewer hours = slower romances.")
            .define("leisureHours", "6,7,12,13,17,18,19,20");
        RINGLESS_PROPOSALS = b.comment("Phase 3 shared rule: off means a citizen, like a player, only proposes with a real Wedding Ring.",
                "On: after ringWaitDays without a ring they propose anyway, at a lower chance (the Phase 2 behaviour).")
            .define("ringlessProposals", false);
        RING_WAIT_DAYS = b.comment("With ringlessProposals on: days a citizen waits for a Wedding Ring before proposing without one.")
            .defineInRange("ringWaitDays", 2, 0, 30);
        RING_REQUESTS = b.comment("File a normal colony request at the Town Hall when a citizen needs a Wedding Ring.")
            .define("ringRequests", true);
        WEDDING_HOUR = b.comment("Clock hour of wedding ceremonies.").defineInRange("weddingHour", 12, 0, 23);
        AUTO_HOUSING = b.comment("Married couples move into one home by themselves when a home has room.").define("autoHousing", true);
        ANNOUNCE_LIFE = b.comment("Tell the colony's players about courtships, engagements, weddings and separations in chat.")
            .define("announceLifeEvents", true);
        b.pop();

        b.push("faith");
        FAITH_AFFINITY = b.comment("Phase 5 (needs Colony Nations with Religion Phase 5a): how far a shared faith raises the affinity baseline",
                "between two citizens, and a different faith lowers it (scaled by how close the two traditions are). A mild factor only:",
                "it never forbids friendship, romance or marriage. 0 turns it off. The baseline itself runs from -50 to +50.")
            .defineInRange("faithAffinity", 5, 0, 15);
        CLERGY_RITES = b.comment("Phase 5: where Colony Nations says a colony's clergy officiate a rite (only traditions whose sources say so),",
                "weddings and funerals are led by them and the chat names the officiant. Off: ceremonies stay as before.")
            .define("clergyRites", true);
        b.pop();

        b.push("player_romance");
        DATE_HOURS = b.comment("Phase 3. How long a date lasts in colony hours, unless you end it sooner.").defineInRange("dateHours", 3, 1, 12);
        JEALOUSY_RANGE = b.comment("Phase 3. Flirting with someone else this close to your spouse can make them jealous.")
            .defineInRange("jealousyRange", 16, 0, 128);
        AWAY_DAYS = b.comment("Phase 3. Days away from the colony before your spouse starts to miss you (-1 happiness a day).")
            .defineInRange("awayDays", 7, 1, 60);
        STEWARD_REPORTS = b.comment("Phase 3. A spouse who is your Steward sends you a short report each morning.").define("stewardReports", true);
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

    /** The life-path numbers for this server: spec defaults plus the switches above. */
    public static LifeTuning lifeTuning()
    {
        final LifeTuning t = LifeTuning.defaults();
        if (!loaded())
        {
            return t;
        }
        t.enableRomance = ENABLE_ROMANCE.get();
        t.enableMarriage = ENABLE_MARRIAGE.get();
        t.enableBreakups = ENABLE_BREAKUPS.get();
        t.pairing = CITIZEN_PAIRING.get();
        t.griefDays = GRIEF_DAYS.get();
        t.actionsPerDay = DAILY_SOCIAL_ACTIONS.get();
        t.neglectDays = NEGLECT_DAYS.get();
        t.ringlessProposals = RINGLESS_PROPOSALS.get();
        t.eventFrequency = EVENT_FREQUENCY.get();
        final Set<Integer> hours = new HashSet<>();
        for (final String part : LEISURE_HOURS.get().split(","))
        {
            try
            {
                final int h = Integer.parseInt(part.trim());
                if (h >= 0 && h <= 23)
                {
                    hours.add(h);
                }
            }
            catch (final NumberFormatException ignored)
            {
                // A bad entry is skipped; the rest still apply.
            }
        }
        t.leisureHours = hours;
        return t;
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
