package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;

/**
 * Outposts Phase 3b (docs/outposts/design.md 10.3): outposts as staging points for war.
 * <ul>
 *   <li>The war review's reach ({@code warDistance}, 4,000 blocks between capitals) is measured from the nearest of the
 *       attacker's capital and its standing outposts.</li>
 *   <li>A war in which the attacker holds an outpost within {@code effects.stagingChunks} (30) chunks of the defender's
 *       nearest settlement has its engagement interval multiplied by {@code effects.stagingFactor} (0.75): round(5 x
 *       0.75) = 4 days. Game balance; the spec's "shortens war campaigns and raids launched from the outpost".</li>
 * </ul>
 * Both are inert while the Outposts module is off. Pure. Spec 10's Military Access adds a partner's towns to the reach
 * ({@code Alliances.accessReach}, overhaul design 8.12), inert while that rule is off.
 */
public final class Staging
{
    private Staging()
    {
    }

    /** Blocks from the nearest of {@code home} (the attacker's capital) and {@code attacker}'s outposts to {@code there}. */
    public static double reach(final WorldState state, final Nation attacker, final Settlement home, final Settlement there)
    {
        double best = Math.hypot(home.x - there.x, home.z - there.z);
        // Spec 10 Phase 5 part 3b (overhaul design 8.12): towns of factions that grant the attacker Military Access are
        // staging points too, whether or not the Outposts module runs (the war target's own towns never count).
        best = Math.min(best, com.aexm.colonynations.overhaul.diplomacy.Alliances.accessReach(state, attacker, there));
        if (!Outposts.settings.enabled() || attacker == null)
        {
            return best;
        }
        for (final Settlement o : Outposts.outposts(state, attacker))
        {
            if (o.state != SettlementState.RUIN && o.dimension != null && o.dimension.equals(there.dimension))
            {
                best = Math.min(best, Math.hypot(o.x - there.x, o.z - there.z));
            }
        }
        return best;
    }

    /** True when the attacker holds a standing outpost within the staging distance of one of the defender's settlements. */
    public static boolean staged(final WorldState state, final Content content, final War w)
    {
        if (!Outposts.settings.enabled() || w == null || content == null)
        {
            return false;
        }
        final Nation a = state.nation(w.attacker);
        final Nation d = state.nation(w.defender);
        if (a == null || d == null)
        {
            return false;
        }
        // Phase 5b (design 12.1): the attacker's outpost form may stretch the distance (the Jarldom's longphort x 1.5, game
        // balance).
        final double blocks = stagingChunks(content, a) * 16;
        for (final Settlement o : Outposts.outposts(state, a))
        {
            if (o.state == SettlementState.RUIN || o.dimension == null)
            {
                continue;
            }
            for (final String sid : d.settlements)
            {
                final Settlement s = state.settlement(sid);
                if (s != null && s.state != SettlementState.RUIN && o.dimension.equals(s.dimension)
                    && Math.hypot(o.x - s.x, o.z - s.z) <= blocks)
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** The staging distance in chunks for an attacker: {@code effects.stagingChunks} x its outpost form's staging factor. */
    public static double stagingChunks(final Content content, final Nation attacker)
    {
        return content.outpostRules().effects.stagingChunks * content.outpostForm(attacker == null ? null : attacker.government).bonus.staging;
    }

    /** The engagement interval of a war: {@code base}, or round(base x stagingFactor) (at least 1) when staged. */
    public static int interval(final WorldState state, final Content content, final War w, final int base)
    {
        if (!staged(state, content, w))
        {
            return base;
        }
        return Math.max(1, (int) Math.round(base * content.outpostRules().effects.stagingFactor));
    }
}
