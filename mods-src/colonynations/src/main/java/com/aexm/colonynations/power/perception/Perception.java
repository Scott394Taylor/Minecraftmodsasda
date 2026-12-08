package com.aexm.colonynations.power.perception;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.data.TraitModifierDef;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;

import java.util.List;

/**
 * Perceived power (spec 04 section 2.1 "fog of war"; docs/power/design.md section 10). A faction sees another's Balance
 * of Power only as an estimate whose error band its intelligence sets, coloured by its leader's temperament.
 * <pre>
 *   u        = stable noise in [-1, 1] per observer, target, value and report period (revisionDays, 10)
 *   mid      = clamp(true x (1 + bias) x (1 + band x u), 0, 100)
 *   range    = [mid / (1 + band), mid / (1 - band)], clamped to 0..100
 * </pre>
 * Without bias the true value always lies in the range: mid / (1 + band) &lt;= true because (1 + band u) &lt;= (1 + band),
 * and mid / (1 - band) &gt;= true because (1 + band u) &gt;= (1 - band). The noise only changes when a new report comes
 * (every {@code revisionDays}), so the middle cannot be averaged out from one day to the next.
 */
public final class Perception
{
    /** Treaties whose partner a biased leader judges fairly (not a rival); the vassal treaty (Phase 3c) includes an alliance. */
    public static final List<String> ALLIED = List.of("alliance", "defensive_pact", "vassal_treaty");
    /** A leader's total bias is kept within this (several traits can add up). */
    public static final double MAX_BIAS = 0.5;

    private Perception()
    {
    }

    /** The observer's intelligence about the target; {@code spy}: another mod reports a spy (alliance level). */
    public static Intel level(final WorldState state, final ThreatDef def, final String observer, final String target, final long day,
                              final boolean spy)
    {
        if (observer == null || target == null || observer.equals(target))
        {
            return Intel.NONE;
        }
        return level(def, state.relation(observer, target) != null, Treaties.between(state, observer, target, day), spy);
    }

    /** The same from the pair's facts: {@code met} = they have a relation; {@code treaties} = those in force between them. */
    public static Intel level(final ThreatDef def, final boolean met, final List<Treaty> treaties, final boolean spy)
    {
        return level(def, met ? Intel.ENVOYS : Intel.NONE, treaties, spy);
    }

    /**
     * The same from a base level (spec 10's visibility, {@code overhaul/diplomacy/Visibility}, replaces "met = envoys"
     * with its own level while it runs): the treaties in force and a spy can only raise it.
     */
    public static Intel level(final ThreatDef def, final Intel base, final List<Treaty> treaties, final boolean spy)
    {
        Intel best = base == null ? Intel.NONE : base;
        for (final Treaty t : treaties)
        {
            final String lv = def.treatyIntelligence.get(t.type);
            if (lv != null)
            {
                best = Intel.best(best, Intel.byId(lv));
            }
        }
        return spy ? Intel.ALLIANCE : best;
    }

    /** True when an alliance or defensive pact is in force between the two. */
    public static boolean allied(final WorldState state, final String a, final String b, final long day)
    {
        if (a == null || b == null)
        {
            return false;
        }
        return allied(Treaties.between(state, a, b, day));
    }

    public static boolean allied(final List<Treaty> treaties)
    {
        for (final Treaty t : treaties)
        {
            if (ALLIED.contains(t.type))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * The observer's bias toward a target: the sum of {@code perception} over its ruler's leader traits and its
     * government traits ({@code trait_modifiers/}), clamped to +-{@link #MAX_BIAS}. Only AI factions have it (a player
     * judges for themselves), and never toward allies (spec 04 2.1: biased leaders misjudge "rivals").
     */
    public static double bias(final Content content, final Nation observer, final boolean allied)
    {
        if (observer == null || !observer.isAi() || allied || observer.gov == null)
        {
            return 0;
        }
        double b = 0;
        for (final String t : observer.gov.leaderTraits)
        {
            b += perception(content, t, "leader");
        }
        for (final String t : observer.gov.traits)
        {
            b += perception(content, t, "government");
        }
        return Math.max(-MAX_BIAS, Math.min(MAX_BIAS, b));
    }

    private static double perception(final Content content, final String trait, final String kind)
    {
        final TraitModifierDef d = content.traitModifiers.get(trait);
        return d == null || !kind.equals(d.kind) ? 0 : d.perception;
    }

    /** The observer's own faction: exact, band 0. */
    public static Estimate exact(final PowerRecord r, final String observer, final String target)
    {
        return new Estimate(observer, target, Intel.ALLIANCE, true, 0, 0, r.day, point(r.bop), point(r.military), point(r.diplomacy),
            point(r.economics), r.militaryMobilized);
    }

    private static Estimate.Range point(final double v)
    {
        return new Estimate.Range(v, v, v);
    }

    /** An estimate of {@code r} (the target's record) as {@code observer} sees it on {@code day}. */
    public static Estimate estimate(final ThreatDef def, final PowerRecord r, final String observer, final String target, final Intel intel,
                                    final double bias, final long day)
    {
        final double band = Math.max(0, Math.min(0.95, def.band(intel.id())));
        final long period = Math.floorDiv(day, Math.max(1, def.revisionDays));
        final String who = observer == null ? "" : observer;
        final Estimate.Range mob = range(r.militaryMobilized, band, bias, noise(who, target, "mobilized", period));
        return new Estimate(observer, target, intel, false, band, bias, r.day,
            range(r.bop, band, bias, noise(who, target, "bop", period)),
            range(r.military, band, bias, noise(who, target, "military", period)),
            range(r.diplomacy, band, bias, noise(who, target, "diplomacy", period)),
            range(r.economics, band, bias, noise(who, target, "economics", period)),
            mob.mid());
    }

    /** One value's estimate (NaN, an empty pillar half, stays NaN). */
    static Estimate.Range range(final double truth, final double band, final double bias, final double u)
    {
        if (!Double.isFinite(truth))
        {
            return new Estimate.Range(truth, truth, truth);
        }
        final double mid = clamp(truth * (1 + bias) * (1 + band * u));
        // low rounded down and high up, so rounding never pushes the true value out of the range
        return new Estimate.Range(round(mid), Math.floor(clamp(mid / (1 + band)) * 100.0) / 100.0, Math.ceil(clamp(mid / (1 - band)) * 100.0) / 100.0);
    }

    /**
     * Stable noise in [-1, 1]: FNV-1a over the strings, mixed with the period (splitmix64 finalizer). The same
     * observer, target, value and period always give the same number.
     */
    public static double noise(final String observer, final String target, final String field, final long period)
    {
        long h = 0xcbf29ce484222325L;
        h = fnv(h, observer);
        h = fnv(h ^ '|', target);
        h = fnv(h ^ '#', field);
        h ^= period * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    private static long fnv(long h, final String s)
    {
        final String v = s == null ? "" : s;
        for (int i = 0; i < v.length(); i++)
        {
            h ^= v.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    private static double clamp(final double v)
    {
        return Math.max(0, Math.min(100, v));
    }

    private static double round(final double v)
    {
        return Math.round(v * 100.0) / 100.0;
    }
}
