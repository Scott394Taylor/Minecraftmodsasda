package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.MathUtil;

import java.util.List;

/**
 * How government stats change day by day (spec 01 section 2, Phase 2; docs/government/design.md section 12). Pure.
 * <pre>
 *   target(stat)   = resting(stat) + policies(stat) + ministries(stat) + events(stat)
 *                    + (stat = stability ? (support - 50) x 0.2 : 0)
 *   each day       : stat += clamp((target - stat) x 0.05, -1, +1), then clamp to 0..100
 *   influence      : += 0.5 + legitimacy / 100 + policies(influence), clamped to 0..100
 *   support        = Popular Support 0..100: mean morale of the faction's simulated towns, or for a player faction the
 *                    mean happiness x 10 of the citizens in its franchise (Phase 7 part 3, design 25.6; computed by
 *                    the caller)
 * </pre>
 * Shocks (a succession crisis, a leaving member, a cut-off settlement) move a stat at once; the drift then brings it
 * back towards its target, 5% of the gap a day, so a shock fades with a half-life of about 14 days (ln 2 / 0.05).
 */
public final class GovStats
{
    public static final List<String> DRIFTING = List.of("stability", "legitimacy", "authority", "warSupport");
    public static final double RATE = 0.05;
    public static final double MAX_STEP = 1.0;
    public static final double SUPPORT_WEIGHT = 0.2;
    public static final double INFLUENCE_BASE = 0.5;
    public static final double INFLUENCE_CAP = 100;
    /** War Support's target falls by this much per point of war weariness (Phase 4). */
    public static final double WEARINESS_WEIGHT = 0.5;

    private GovStats()
    {
    }

    public static double target(final Content content, final Nation n, final String stat, final double support)
    {
        final GovState st = n.gov;
        final GovernmentDef def = content.governments.get(n.government);
        // Phase 6 part 2: lasting event effects move the target for their days (design section 22).
        double t = Governments.resting(st, def, content, stat) + Policies.effect(content, st, stat) + Ministries.effect(st, stat)
            + GovEvents.effect(st, stat) + Institutions.stat(content, n, stat)
            // Balance of Power Phase 3b (docs/power/design.md section 13.5): bandwagoning and unpaid armament upkeep.
            + (st.stance == null ? 0 : st.stance.getOrDefault(stat, 0.0))
            // Religion (docs/religion/design.md section 3.3): the state religion's share.
            + (st.religion == null ? 0 : st.religion.getOrDefault(stat, 0.0))
            // Capitals (docs/capitals/design.md 6.1): the Palace's Authority and Legitimacy.
            + (st.capital == null ? 0 : st.capital.getOrDefault(stat, 0.0))
            // Spec 10 Phase 6 part 3 (docs/overhaul/design.md 9.7): envoys with minor factions.
            + (st.envoys == null ? 0 : st.envoys.getOrDefault(stat, 0.0));
        if ("stability".equals(stat))
        {
            t += (support - 50) * SUPPORT_WEIGHT;
            // Phase 7 (design section 23.2): held captives weigh on order, -40 x ratio (at most -15).
            t += com.aexm.colonynations.war.Captives.stability(st);
            // Emerald Economy (docs/economy/design.md 2.7): a bankrupt faction's order suffers.
            if (st.bankrupt)
            {
                t -= com.aexm.colonynations.economy.EconomySettings.get().stabilityCost();
            }
            // Emerald Economy Phase 2a (design 7.4): a reform that changes the exchange mode unsettles order for a while.
            if (st.modeTransition)
            {
                t -= com.aexm.colonynations.economy.EconomySettings.get().reformStabilityCost();
            }
        }
        else if ("warSupport".equals(stat))
        {
            // Government Phase 4 (design 18.5): war weariness pulls War Support down.
            t -= st.warWeariness * WEARINESS_WEIGHT;
        }
        return MathUtil.clamp(t, 0, 100);
    }

    public static double influencePerDay(final Content content, final GovState st)
    {
        return INFLUENCE_BASE + st.legitimacy / 100.0 + Policies.effect(content, st, "influence") + Ministries.effect(st, "influence");
    }

    /** Same, with what the faction's institutions add (Phase 7 part 3c: the skald's praise). */
    public static double influencePerDay(final Content content, final Nation n)
    {
        return influencePerDay(content, n.gov) + Institutions.influence(content, n)
            // Capitals (docs/capitals/design.md 6.1): the Envoy Hall.
            + (n.gov == null || n.gov.capital == null ? 0 : n.gov.capital.getOrDefault("influence", 0.0))
            // Spec 10 Phase 6 part 3 (docs/overhaul/design.md 9.7): envoys with minor factions.
            + (n.gov == null || n.gov.envoys == null ? 0 : n.gov.envoys.getOrDefault("influence", 0.0));
    }

    /** One day for one faction. {@code support} is its Popular Support (0..100). */
    public static void day(final Content content, final Nation n, final double support)
    {
        final GovState st = n.gov;
        if (st == null || n.government == null)
        {
            return;
        }
        st.support = MathUtil.round2(MathUtil.clamp(support, 0, 100));
        for (final String stat : DRIFTING)
        {
            final double v = get(st, stat);
            final double step = MathUtil.clamp((target(content, n, stat, st.support) - v) * RATE, -MAX_STEP, MAX_STEP);
            set(st, stat, v + step);
        }
        st.influence = MathUtil.round2(MathUtil.clamp(st.influence + influencePerDay(content, n), 0, INFLUENCE_CAP));
    }

    /** Moves a stat at once (a shock), clamped to 0..100. */
    public static void shock(final GovState st, final String stat, final double delta)
    {
        if (st != null && delta != 0)
        {
            set(st, stat, get(st, stat) + delta);
        }
    }

    public static double get(final GovState st, final String stat)
    {
        return switch (stat)
        {
            case "stability" -> st.stability;
            case "legitimacy" -> st.legitimacy;
            case "authority" -> st.authority;
            case "influence" -> st.influence;
            default -> st.warSupport;
        };
    }

    private static void set(final GovState st, final String stat, final double value)
    {
        final double v = MathUtil.round2(MathUtil.clamp(value, 0, 100));
        switch (stat)
        {
            case "stability" -> st.stability = v;
            case "legitimacy" -> st.legitimacy = v;
            case "authority" -> st.authority = v;
            case "influence" -> st.influence = v;
            default -> st.warSupport = v;
        }
    }
}
