package com.aexm.colonynations.power.threat;

import com.aexm.colonynations.data.ThreatDef;

import java.util.ArrayList;
import java.util.List;

/**
 * The threat score of spec 04 section 2.2 (Walt's four sources of threat: aggregate power, geographic proximity,
 * offensive capability, hostile intention; docs/power/ground-truth.md section 3; docs/power/design.md section 11).
 * <pre>
 *   Threat(A from B) = (c1 PowerRatio + c2 Proximity + c3 Offense + c4 Intent) / (c1 + c2 + c3 + c4)     every term 0..1
 *   PowerRatio = P / (P + own)          P = B's BoP as A estimates it, own = A's BoP (0.5 at parity, 0.5 if both 0)
 *   Proximity  = the territory module's proximity (border, contested land, capital cost distance, outposts)
 *   Offense    = min(1, 0.9 x B's estimated mobilized military / 100 + 0.1 x min(1, outposts / 4))
 *   Intent     = 1 at war with A, else min(1, goals + past aggression + grievances + distrust + hostility + ultimatum + religion)
 * </pre>
 * Pure: the facts come from {@link ThreatDay}.
 */
public final class Threat
{
    private Threat()
    {
    }

    /** The four terms, each 0..1. */
    public record Terms(double power, double proximity, double offense, double intent)
    {
    }

    /** One of B's goals: its id, weight (primary 1, secondary 0.5) and whether A is the weaker side for that goal. */
    public record Goal(String id, double weight, boolean observerWeaker)
    {
    }

    /**
     * What A knows of B's intentions (spec 04 2.2 "Hostile intention"): at war with A, B's goals (only those A knows),
     * wars B started against A and against others in the aggression window, A's grievances (casus belli) against B,
     * the pair's trust and opinion, an open ultimatum from B to A, religious friction 0..1 (module 07; 0 until then).
     */
    public record Facts(boolean atWar, List<Goal> goals, int warsOnYou, int warsOnOthers, int grievances, double trust, double opinion,
                        boolean ultimatum, double religion, boolean predatory, int predatoryOthers)
    {
        /** Without Phase 3b's strategy facts. */
        public Facts(final boolean atWar, final List<Goal> goals, final int warsOnYou, final int warsOnOthers, final int grievances, final double trust,
                     final double opinion, final boolean ultimatum, final double religion)
        {
            this(atWar, goals, warsOnYou, warsOnOthers, grievances, trust, opinion, ultimatum, religion, false, 0);
        }

        public static Facts none()
        {
            return new Facts(false, List.of(), 0, 0, 0, 50, 0, false, 0);
        }
    }

    /** Intent 0..1 and the reasons behind it (reason ids; a goal as "goal:<id>"). */
    public record Intent(double value, List<String> reasons)
    {
    }

    public static double score(final ThreatDef def, final Terms t)
    {
        final double c1 = Math.max(0, def.coefficient("power"));
        final double c2 = Math.max(0, def.coefficient("proximity"));
        final double c3 = Math.max(0, def.coefficient("offense"));
        final double c4 = Math.max(0, def.coefficient("intent"));
        final double sum = c1 + c2 + c3 + c4;
        if (sum <= 0)
        {
            return 0;
        }
        return clamp01((c1 * t.power() + c2 * t.proximity() + c3 * t.offense() + c4 * t.intent()) / sum);
    }

    /** P / (P + own): 0.5 at parity, toward 1 when B dwarfs A. Both 0: 0.5. */
    public static double powerRatio(final double own, final double perceived)
    {
        final double a = Math.max(0, own);
        final double p = Math.max(0, perceived);
        return a + p <= 0 ? 0.5 : p / (a + p);
    }

    /** Offensive capability from B's estimated mobilized military (0..100, NaN = none) and outposts near A (spec 05). */
    public static double offense(final ThreatDef def, final double mobilized, final int outposts)
    {
        final double m = Double.isFinite(mobilized) ? Math.max(0, Math.min(100, mobilized)) / 100.0 : 0;
        final double o = Math.min(1.0, Math.max(0, outposts) / (double) Math.max(1, def.offense.outpostsFull));
        return clamp01(def.offense.mobilized * m + def.offense.outposts * o);
    }

    public static Intent intent(final ThreatDef def, final Facts f)
    {
        final ThreatDef.Intent d = def.intent;
        final List<String> reasons = new ArrayList<>();
        if (f.atWar())
        {
            reasons.add("at_war");
            return new Intent(clamp01(d.atWar), reasons);
        }
        double sum = 0;
        for (final Goal g : f.goals())
        {
            final Double weaker = d.goalsAgainstWeaker.get(g.id());
            final double v = g.observerWeaker() && weaker != null ? weaker : d.goals.getOrDefault(g.id(), 0.0);
            if (v > 0)
            {
                sum += v * g.weight();
                reasons.add("goal:" + g.id());
            }
        }
        if (f.warsOnYou() > 0)
        {
            sum += Math.min(d.warsOnYouMax, d.warsOnYou * f.warsOnYou());
            reasons.add("wars_on_you");
        }
        if (f.warsOnOthers() > 0)
        {
            sum += Math.min(d.warsOnOthersMax, d.warsOnOthers * f.warsOnOthers());
            reasons.add("wars_on_others");
        }
        if (f.grievances() > 0)
        {
            sum += Math.min(d.grievanceMax, d.grievance * f.grievances());
            reasons.add("grievance");
        }
        if (f.trust() < 50)
        {
            sum += d.distrust * (50 - Math.max(0, f.trust())) / 50.0;
            reasons.add("distrust");
        }
        if (f.opinion() < 0)
        {
            sum += d.hostileOpinion * Math.min(100, -f.opinion()) / 100.0;
            if (f.opinion() <= -26)
            {
                reasons.add("hostile_opinion");
            }
        }
        if (f.ultimatum())
        {
            sum += d.ultimatum;
            reasons.add("ultimatum");
        }
        if (f.religion() > 0 && d.religion > 0)
        {
            sum += d.religion * Math.min(1, f.religion());
            reasons.add("religion");
        }
        // Balance of Power Phase 3b (design 13.7, Rule 9 "Opportunism risks coalitions against you")
        if (f.predatory() && d.predatory > 0)
        {
            sum += d.predatory;
            reasons.add("predatory");
        }
        if (f.predatoryOthers() > 0 && d.predatoryOthers > 0)
        {
            sum += Math.min(d.predatoryOthersMax, d.predatoryOthers * f.predatoryOthers());
            reasons.add("predatory_others");
        }
        return new Intent(clamp01(sum), reasons);
    }

    /**
     * Level with hysteresis: 2 severe at {@code severe} or more, 1 significant at {@code significant} or more; a level
     * already reached is kept until the threat falls below its threshold minus {@code hysteresis}.
     */
    public static int level(final ThreatDef def, final int old, final double threat)
    {
        final ThreatDef.Levels l = def.levels;
        int up = threat >= l.severe ? 2 : threat >= l.significant ? 1 : 0;
        if (up >= old)
        {
            return up;
        }
        // falling: stay while within the hysteresis of the old level's threshold
        int level = old;
        while (level > up && threat < threshold(l, level) - l.hysteresis)
        {
            level--;
        }
        return level;
    }

    private static double threshold(final ThreatDef.Levels l, final int level)
    {
        return level >= 2 ? l.severe : level == 1 ? l.significant : 0;
    }

    static double clamp01(final double v)
    {
        return Double.isFinite(v) ? Math.max(0, Math.min(1, v)) : 0;
    }
}
