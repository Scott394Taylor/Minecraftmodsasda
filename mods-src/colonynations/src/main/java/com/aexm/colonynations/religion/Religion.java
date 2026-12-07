package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.util.MathUtil;

import java.util.Map;
import java.util.TreeMap;

/**
 * Religion (spec 07) rules that do not belong to one day's run: settings, the state religion of a government, the
 * policies' Stability factor and the Sultanate hook. Pure Java (unit-tested).
 * <p>
 * Static state: {@link #settings} is set each server tick from config section {@code religion}; {@link #minority} is the
 * last daily run's count of people outside the state religion per settlement. {@code NationsService.clear()} calls
 * {@link #reset()}, so the next world starts clean.
 */
public final class Religion
{
    /** People of a religion the game does not model (the Sultanate's Christian and Jewish subjects, design 3.4). */
    public static final String OTHER = "other";

    public static final String PROTECTED_MINORITY_TAX = "protected_minority_tax";
    public static final String TOLERATION = "toleration";
    public static final String CONVERSION_PRESSURE = "conversion_pressure";
    public static final String CONQUEST_CONVERSION = "conquest_conversion";
    public static final String REGISTRATION_BAN = "registration_ban";
    public static final String INCORPORATION = "incorporation";

    /**
     * Config section {@code religion} (design 9.5). {@code customs}: Phase 2b customs on (design section 15); {@code yearDays}: length of the game year in days, onto which
     * yearly festivals and fasts are spread (design 5.4; 120 by default, a labeled compression).
     */
    public record Settings(boolean enabled, boolean stability, double devotionRate, double startUtraquistShare, String playerDefault,
                           boolean genericLabels, boolean customs, int yearDays)
    {
        public static final int DEFAULT_YEAR_DAYS = 120;

        public Settings(final boolean enabled, final boolean stability, final double devotionRate, final double startUtraquistShare,
                        final String playerDefault, final boolean genericLabels)
        {
            this(enabled, stability, devotionRate, startUtraquistShare, playerDefault, genericLabels, true, DEFAULT_YEAR_DAYS);
        }

        public static Settings defaults()
        {
            return new Settings(true, true, 0.05, 0.3, "latin_christianity", false, true, DEFAULT_YEAR_DAYS);
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, stability, devotionRate, startUtraquistShare, playerDefault, genericLabels, customs, yearDays);
        }

        public Settings withCustoms(final boolean on)
        {
            return new Settings(enabled, stability, devotionRate, startUtraquistShare, playerDefault, genericLabels, on, yearDays);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    private static volatile Map<String, Integer> minorities = Map.of();

    private Religion()
    {
    }

    public static void reset()
    {
        settings = Settings.defaults();
        minorities = Map.of();
        Spread.reset();
        Missions.reset();
        Conquests.reset();
        FaithRelations.reset();
        HolyWars.reset();
        StateReligions.reset();
        Pilgrimages.reset();
        Rites.settings = Rites.Settings.defaults();
    }

    /**
     * People of the settlement outside its holder's state religion at the last daily run, or -1 when Religion is off or has
     * not counted the settlement (callers then keep their stand-in, e.g. {@code Sultanate.protectedShare}).
     */
    public static int minority(final String settlementId)
    {
        if (!settings.enabled() || settlementId == null)
        {
            return -1;
        }
        final Integer m = minorities.get(settlementId);
        return m == null ? -1 : m;
    }

    static void publishMinorities(final Map<String, Integer> m)
    {
        minorities = Map.copyOf(m);
    }

    /**
     * The tradition whose {@code governments} lists the government (design 2.2), or null. {@code Content} drops a second
     * claim on one government, so at most one tradition lists it.
     */
    public static String stateReligionFor(final Content content, final String government)
    {
        if (content == null || government == null)
        {
            return null;
        }
        for (final TraditionDef t : new TreeMap<>(content.traditions).values())
        {
            if (t.governments.containsKey(government))
            {
                return t.id;
            }
        }
        return null;
    }

    /**
     * Policy a government starts with (design 6.3). The documented practice where the table has one; {@code toleration}
     * as a game default for governments with no sourced policy (clan_chiefdom, pharaonic_throne, holy_lordship; D-R15).
     * Monarchy and the Ecclesiastical Principality may hold two policies; they start with the first in the table's order
     * (toleration and conversion_pressure; D-R23).
     */
    public static String defaultPolicy(final String government)
    {
        if (government == null)
        {
            return TOLERATION;
        }
        return switch (government)
        {
            case "sultanate" -> PROTECTED_MINORITY_TAX;
            case "ecclesiastical_principality" -> CONVERSION_PRESSURE;
            case "military_order_state" -> CONQUEST_CONVERSION;
            case "shogunate" -> REGISTRATION_BAN;
            case "sapa_empire" -> INCORPORATION;
            default -> TOLERATION;
        };
    }

    /** k of design 3.3: how hard a minority weighs on Stability under the policy. */
    public static double k(final String policy)
    {
        if (policy == null)
        {
            return 1.0;
        }
        return switch (policy)
        {
            case PROTECTED_MINORITY_TAX -> 0.5;
            case TOLERATION, INCORPORATION -> 0.75;
            case REGISTRATION_BAN -> 1.25;
            case CONQUEST_CONVERSION -> 1.5;
            default -> 1.0;
        };
    }

    /** Design 3.3: Delta S = clamp(25 (sigma - 0.8), -10, +5), a negative value times k. */
    public static double stabilityTerm(final double share, final String policy)
    {
        final double d = MathUtil.clamp(25 * (share - 0.8), -10, 5);
        return d < 0 ? d * k(policy) : d;
    }

    /**
     * A stable number in [0, 1) from a citizen's UUID, so a first-run split never changes between runs or loads. Public
     * so the conversion GameTest can repeat a real citizen's daily draw.
     */
    public static double unit(final String uuid)
    {
        int h = uuid == null ? 0 : uuid.hashCode();
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return (h & 0x7fffffff) / (double) 0x80000000L;
    }
}
