package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.data.GovTraitDef;
import com.aexm.colonynations.data.PolicyDef;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Religion Phase 2b (spec 07; docs/religion/design.md sections 5 and 15), pure: the calendar of a state religion's customs
 * and what they do on a day.
 * <pre>
 *   m = 0.5 + D/100                              (design 5.2: every benefit and cost scales with devotion)
 *   active: daily, every N days (day mod N = 0), or "times" a year, each "days" long scaled by yearDays/365 (min 1),
 *           the k-th starting on day floor(k * yearDays / times) + round(offset * yearDays / 365) of the game year
 *   effect(key) = sum over kept customs active today of size(key) * m
 *   stability, legitimacy: standing (every kept custom, active or not), * m
 *   work lost (pause) = pause * m * min(1, hours / 10)
 * </pre>
 * A custom whose money cost was not paid in full gives its benefits in proportion to what was paid ({@code paid}, design 15.2).
 * <p>
 * Simulated towns (design 15.3), {@code a} = the town's share of state-religion adherents:
 * <pre>
 *   morale      += a * 40 * (happiness - festival happiness) + max(0, a * 40 * festival happiness * (1 + festivalMorale) - festival policy)
 *                  + (famine or morale below 40) max(0, a * 2.5 * relief - almonry)
 *   production  += a * (output - work lost) + (capital) max(0, a * capital_output - church estates)
 *   consumption += a * food
 * </pre>
 * The conversions (40, 2.5) are game numbers (D-R31); where an existing policy or institution stands for the same practice
 * (festival_calendar, almonry, church_estates) only the larger applies (design 5.5, R-R9).
 */
public final class Customs
{
    public static final double WORK_HOURS = 10;
    /** Simulated morale points per unit of MineColonies-style happiness (D-R31, a game conversion). */
    public static final double MORALE_PER_HAPPINESS = 40;
    /** Simulated morale points per unit of relief (D-R31). */
    public static final double MORALE_PER_RELIEF = 2.5;
    /** Effects that are standing shifts of the faction's stat targets while the custom is kept (design 15.1). */
    public static final List<String> STANDING = List.of("stability", "legitimacy");
    /** Work time lost to attendance (derived from pause and hours). */
    public static final String WORK_LOST = "work_lost";
    /** The part of {@code happiness} that comes from festivals (the pious trait's {@code festivalMorale} multiplies it). */
    public static final String FESTIVAL_HAPPINESS = "festival_happiness";
    /** Effects paid in emeralds (design 15.2): a sink, per 50 adherents to their towns, a share of income to the temples' towns. */
    public static final List<String> MONEY = List.of("treasury", "treasury_per_50", "income_share");
    public static final String FESTIVAL = "festival";
    /** The government policy that stands for the festival calendar (design 5.5). */
    public static final String FESTIVAL_POLICY = "festival_calendar";

    private Customs()
    {
    }

    /** Devotion multiplier m (design 5.2). */
    public static double multiplier(final double devotion)
    {
        return 0.5 + MathUtil.clamp(devotion, 0, 100) / 100.0;
    }

    /** Length of one occurrence in game days: the real length scaled to the game year, at least 1. */
    public static int length(final CustomDef c, final int yearDays)
    {
        return Math.max(1, (int) Math.round(c.schedule.days * Math.max(1, yearDays) / 365.0));
    }

    /** True if the custom is kept on this day (design 5.4 calendar). */
    public static boolean active(final CustomDef c, final long day, final int yearDays)
    {
        final CustomDef.Schedule s = c.schedule;
        if (s.daily)
        {
            return true;
        }
        if (s.every > 0)
        {
            return Math.floorMod(day, (long) s.every) == 0;
        }
        if (s.times > 0)
        {
            final int year = Math.max(1, yearDays);
            final int len = Math.min(length(c, year), Math.max(1, year / s.times));
            final long shift = Math.round(s.offset * year / 365.0);
            for (int k = 0; k < s.times; k++)
            {
                final long start = (long) k * year / s.times + shift;
                if (Math.floorMod(day - start, (long) year) < len)
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** The customs a tradition keeps, by id (a pilgrimage only while its tradition has a centre, {@link Pilgrimages#reachable}). */
    public static List<CustomDef> kept(final Content content, final String tradition)
    {
        final List<CustomDef> out = new ArrayList<>();
        if (content == null || tradition == null)
        {
            return out;
        }
        for (final CustomDef c : new TreeMap<>(content.customs).values())
        {
            // Phase 5a part 3 (design 22): a pilgrimage is kept only while its tradition has a centre.
            if (tradition.equals(c.tradition) && !Pilgrimages.unreachable(c))
            {
                out.add(c);
            }
        }
        return out;
    }

    /** Ids of the tradition's customs kept today (for the town command and the log). */
    public static List<String> activeIds(final Content content, final String tradition, final long day, final int yearDays)
    {
        final List<String> out = new ArrayList<>();
        for (final CustomDef c : kept(content, tradition))
        {
            if (active(c, day, yearDays))
            {
                out.add(c.id);
            }
        }
        return out;
    }

    /**
     * Today's effects of a tradition's customs for adherents at devotion {@code devotion}: each effect summed over the customs
     * active today, times m; stability and legitimacy over every kept custom (standing); {@link #WORK_LOST} from pause and
     * hours; {@link #FESTIVAL_HAPPINESS} the festivals' part of happiness. Empty while customs are off.
     */
    public static Map<String, Double> today(final Content content, final String tradition, final double devotion, final long day,
                                            final Religion.Settings set)
    {
        return today(content, tradition, devotion, day, set, null);
    }

    /** Same, each custom's benefits times the share of its last money cost that was paid ({@code paid}: custom id -> 0..1). */
    public static Map<String, Double> today(final Content content, final String tradition, final double devotion, final long day,
                                            final Religion.Settings set, final Map<String, Double> paid)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        if (!on(set))
        {
            return out;
        }
        final double m = multiplier(devotion);
        for (final CustomDef c : kept(content, tradition))
        {
            final boolean active = active(c, day, set.yearDays());
            final double r = paid == null ? 1 : MathUtil.clamp(paid.getOrDefault(c.id, 1.0), 0, 1);
            for (final String key : keys(c))
            {
                if (active || STANDING.contains(key))
                {
                    out.merge(key, (c.benefits.getOrDefault(key, 0.0) * r + c.costs.getOrDefault(key, 0.0)) * m, Double::sum);
                }
            }
            if (active && FESTIVAL.equals(c.kind) && c.benefits.getOrDefault("happiness", 0.0) > 0)
            {
                out.merge(FESTIVAL_HAPPINESS, c.benefits.get("happiness") * r * m, Double::sum);
            }
            if (active && c.effect("pause") > 0 && c.hours > 0)
            {
                out.merge(WORK_LOST, c.effect("pause") * m * Math.min(1, c.hours / WORK_HOURS), Double::sum);
            }
        }
        out.replaceAll((k, v) -> Math.round(v * 10000) / 10000.0);
        return out;
    }

    /** Customs are kept: Religion and customs on. */
    public static boolean on(final Religion.Settings set)
    {
        return set != null && set.enabled() && set.customs();
    }

    private static List<String> keys(final CustomDef c)
    {
        final List<String> keys = new ArrayList<>(c.benefits.keySet());
        for (final String k : c.costs.keySet())
        {
            if (!keys.contains(k))
            {
                keys.add(k);
            }
        }
        return keys;
    }

    /**
     * What a simulated town already gets for the same practices (design 5.5, R-R9): {@code lowMorale} the town is in famine
     * or below the almonry threshold; {@code almonry} the almonry institution's morale there; {@code festivalPolicy} the
     * festival_calendar policy's morale; {@code estates} the church estates' capital output; {@code festivalBonus} the
     * government traits' {@code festivalMorale}.
     */
    public record Overlap(boolean lowMorale, double almonry, double festivalPolicy, double estates, double festivalBonus)
    {
        public static final Overlap NONE = new Overlap(false, 0, 0, 0, 0);
    }

    /** What customs add to a simulated town's day (design 15.3): morale points, production and consumption fractions. */
    public record TownMods(double morale, double production, double consumption)
    {
        public static final TownMods NONE = new TownMods(0, 0, 0);
    }

    /**
     * A simulated town's share of today's effects (design 15.3): {@code "morale"}, {@code "production"} or
     * {@code "consumption"}, for a town whose state-religion adherents are {@code share} of its people.
     */
    public static double town(final Map<String, Double> effects, final String key, final double share, final boolean capital)
    {
        return town(effects, key, share, capital, Overlap.NONE);
    }

    public static double town(final Map<String, Double> effects, final String key, final double share, final boolean capital,
                              final Overlap o)
    {
        if (effects == null || effects.isEmpty() || !(share > 0))
        {
            return 0;
        }
        final Overlap ov = o == null ? Overlap.NONE : o;
        final double a = Math.min(1, share);
        final double v = switch (key)
        {
            case "morale" -> {
                final double fest = effects.getOrDefault(FESTIVAL_HAPPINESS, 0.0);
                final double other = effects.getOrDefault("happiness", 0.0) - fest;
                final double festival = a * MORALE_PER_HAPPINESS * fest * (1 + ov.festivalBonus());
                double m = a * MORALE_PER_HAPPINESS * other + (festival > 0 ? Math.max(0, festival - ov.festivalPolicy()) : festival);
                if (ov.lowMorale())
                {
                    final double relief = a * MORALE_PER_RELIEF * effects.getOrDefault("relief", 0.0);
                    m += relief > 0 ? Math.max(0, relief - ov.almonry()) : relief;
                }
                yield m;
            }
            case "production" -> {
                double p = a * (effects.getOrDefault("output", 0.0) - effects.getOrDefault(WORK_LOST, 0.0));
                if (capital)
                {
                    final double extra = a * effects.getOrDefault("capital_output", 0.0);
                    p += extra > 0 ? Math.max(0, extra - ov.estates()) : extra;
                }
                yield p;
            }
            case "consumption" -> a * effects.getOrDefault("food", 0.0);
            default -> 0;
        };
        return Math.round(v * 10000) / 10000.0;
    }

    /**
     * What customs add to simulated town {@code s} of {@code n} today ({@code sim/WorldSim}): AI factions with a state
     * religion only (only they have simulated towns; real colonies feel customs through {@link Services}); the town's own
     * devotion and share of adherents from the last religion day.
     */
    public static TownMods townMods(final WorldState state, final Content content, final Nation n, final Settlement s, final long day)
    {
        final Religion.Settings set = Religion.settings;
        if (!on(set) || state == null || state.religion == null || n == null || !n.isAi() || n.gov == null || s == null)
        {
            return TownMods.NONE;
        }
        final ReligionRecord.State st = state.religion.state(n.id);
        final ReligionRecord.Town town = state.religion.town(s.id);
        if (st == null || st.religion == null || town == null || town.people <= 0)
        {
            return TownMods.NONE;
        }
        final double share = (double) town.counts.getOrDefault(st.religion, 0) / town.people;
        if (!(share > 0))
        {
            return TownMods.NONE;
        }
        final Map<String, Double> fx = today(content, st.religion, town.devotion.getOrDefault(st.religion, Devotion.START), day, set, st.paid);
        if (fx.isEmpty())
        {
            return TownMods.NONE;
        }
        final boolean capital = s.id != null && s.id.equals(n.capital);
        final Overlap o = overlap(content, n, s, capital);
        return new TownMods(town(fx, "morale", share, capital, o), town(fx, "production", share, capital, o),
            town(fx, "consumption", share, capital, o));
    }

    static Overlap overlap(final Content content, final Nation n, final Settlement s, final boolean capital)
    {
        final boolean low = s.famineDays > 0 || s.morale < Institutions.ALMS_BELOW;
        final double almonry = Institutions.has(content, n, Institutions.ALMONRY) ? Institutions.ALMS_MORALE : 0;
        final double estates = capital && Institutions.has(content, n, Institutions.CHURCH_ESTATES) ? Institutions.ESTATE_OUTPUT : 0;
        double policy = 0;
        if (Policies.active && n.gov.policies != null && n.gov.policies.contains(FESTIVAL_POLICY))
        {
            final PolicyDef p = content.policies.get(FESTIVAL_POLICY);
            policy = p == null ? 0 : Math.max(0, p.effect("morale"));
        }
        return new Overlap(low, almonry, policy, estates, festivalBonus(content, n));
    }

    /** The government traits' {@code festivalMorale} (pious): the share added to festival happiness. */
    public static double festivalBonus(final Content content, final Nation n)
    {
        double bonus = 0;
        if (n != null && n.gov != null && n.gov.traits != null)
        {
            for (final String t : n.gov.traits)
            {
                final GovTraitDef d = content.govTraits.get(t);
                bonus += d == null ? 0 : d.effect("festivalMorale");
            }
        }
        return bonus;
    }
}
