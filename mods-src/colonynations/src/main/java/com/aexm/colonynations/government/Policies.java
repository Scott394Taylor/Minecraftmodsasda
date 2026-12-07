package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PolicyDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Policies (spec 01 section 2.1; docs/government/design.md section 11). Pure logic, no Minecraft classes.
 * <pre>
 *   slots          = 1, 1, 2, 2, 3, 4 for Town Hall level 0..5 (an AI faction uses its capital's tier)
 *   adopt          : costs the policy's Influence; with Authority >= 60 the leader decrees it at once,
 *                    otherwise the council votes: p = clamp(0.5 + (Legitimacy - 50) / 100 + (Stability - 50) / 200, 0.2, 0.95);
 *                    a rejected policy refunds half its cost and cannot be put again for 10 days
 *   repeal         : free
 *   effect(key)    = sum of the adopted policies' effects[key]
 * </pre>
 */
public final class Policies
{
    public static final int[] SLOTS = {1, 1, 2, 2, 3, 4};
    public static final double DECREE_AUTHORITY = 60;
    public static final double MIN_APPROVAL = 0.2;
    public static final double MAX_APPROVAL = 0.95;
    public static final int REJECT_COOLDOWN = 10;
    /**
     * Server config {@code government.policies} (set by the server each tick): when false, policies in force have no
     * effect; they keep their place and work again once switched back on.
     */
    public static volatile boolean active = true;

    public enum Result
    {
        ADOPTED, DECREED, REJECTED, UNKNOWN, NOT_ALLOWED, ALREADY, NO_SLOT, NO_INFLUENCE, COOLDOWN, NO_GOVERNMENT
    }

    private Policies()
    {
    }

    public static int slots(final int townHallLevel)
    {
        return SLOTS[Math.max(0, Math.min(SLOTS.length - 1, townHallLevel))];
    }

    /** Same, plus the slots the faction's capital huts give (Capitals design 6.1: a level-5 Palace gives one). */
    public static int slots(final Nation n, final int townHallLevel)
    {
        final GovState st = n == null ? null : n.gov;
        final double extra = st == null || st.capital == null ? 0 : st.capital.getOrDefault("policySlots", 0.0);
        return slots(townHallLevel) + (int) Math.max(0, Math.round(extra));
    }

    /** Policies this government may adopt: the shared pool and its own unique ones, in data order. */
    public static List<PolicyDef> available(final Content content, final String government)
    {
        final List<PolicyDef> out = new ArrayList<>();
        for (final PolicyDef p : content.policies.values())
        {
            if (!p.unique() || p.government.equals(government))
            {
                out.add(p);
            }
        }
        return out;
    }

    public static double effect(final Content content, final GovState st, final String key)
    {
        if (st == null || !active)
        {
            return 0;
        }
        double v = 0;
        for (final String id : st.policies)
        {
            final PolicyDef p = content.policies.get(id);
            v += p == null ? 0 : p.effect(key);
        }
        return v;
    }

    /** Chance the council approves a policy; 1 when Authority lets the leader decree it. */
    public static double approval(final GovState st)
    {
        if (st.authority >= DECREE_AUTHORITY)
        {
            return 1;
        }
        return vote(st);
    }

    /**
     * Same for {@code policy} in faction {@code n} (null = a reform). Phase 7 part 3c (design section 27): a Great
     * Council never lets the leader decree, and a baronial council always votes on heavy taxes and conscription.
     */
    public static double approval(final Content content, final Nation n, final String policy)
    {
        final GovState st = n.gov;
        if (st.authority >= DECREE_AUTHORITY && Institutions.decreeAllowed(content, n, policy))
        {
            return 1;
        }
        return vote(st);
    }

    /** The council's chance to vote yes: 0.5 + (Legitimacy - 50) / 100 + (Stability - 50) / 200, within 0.2..0.95. */
    private static double vote(final GovState st)
    {
        return MathUtil.clamp(0.5 + (st.legitimacy - 50) / 100.0 + (st.stability - 50) / 200.0, MIN_APPROVAL, MAX_APPROVAL);
    }

    /** What adopting {@code id} would do now, without doing it (UNKNOWN .. COOLDOWN), or null when it may be put. */
    public static Result check(final Content content, final Nation n, final String id, final int townHallLevel, final long day)
    {
        final GovState st = n.gov;
        if (st == null || n.government == null)
        {
            return Result.NO_GOVERNMENT;
        }
        final PolicyDef p = content.policies.get(id);
        if (p == null)
        {
            return Result.UNKNOWN;
        }
        if (p.unique() && !p.government.equals(n.government))
        {
            return Result.NOT_ALLOWED;
        }
        if (st.policies.contains(id))
        {
            return Result.ALREADY;
        }
        if (st.rejectedUntil.getOrDefault(id, -1L) > day)
        {
            return Result.COOLDOWN;
        }
        if (st.influence < p.cost)
        {
            return Result.NO_INFLUENCE;
        }
        // A policy of the same group replaces the old one, so it needs no free slot.
        if (sameGroup(content, st, p) == null && st.policies.size() >= slots(n, townHallLevel))
        {
            return Result.NO_SLOT;
        }
        return null;
    }

    private static String sameGroup(final Content content, final GovState st, final PolicyDef p)
    {
        if (p.group == null || p.group.isEmpty())
        {
            return null;
        }
        for (final String id : st.policies)
        {
            final PolicyDef q = content.policies.get(id);
            if (q != null && p.group.equals(q.group))
            {
                return id;
            }
        }
        return null;
    }

    /** Puts {@code id} to the leader or council. Pays, rolls the vote, records the outcome in the faction history. */
    public static Result adopt(final Content content, final Nation n, final String id, final int townHallLevel, final long day, final SplittableRandom rng)
    {
        final Result blocked = check(content, n, id, townHallLevel, day);
        if (blocked != null)
        {
            return blocked;
        }
        final GovState st = n.gov;
        final PolicyDef p = content.policies.get(id);
        final double approval = approval(content, n, id);
        st.influence -= p.cost;
        if (approval < 1 && rng.nextDouble() >= approval)
        {
            st.influence += p.cost / 2;
            st.rejectedUntil.put(id, day + REJECT_COOLDOWN);
            Factions.record(n, day, FactionEvent.POLICY, id, "rejected");
            return Result.REJECTED;
        }
        final String replaced = sameGroup(content, st, p);
        if (replaced != null)
        {
            st.policies.remove(replaced);
        }
        st.policies.add(id);
        st.rejectedUntil.remove(id);
        Factions.record(n, day, FactionEvent.POLICY, id, "adopted");
        return approval < 1 ? Result.ADOPTED : Result.DECREED;
    }

    public static boolean repeal(final Nation n, final String id, final long day)
    {
        if (n.gov == null || !n.gov.policies.remove(id))
        {
            return false;
        }
        Factions.record(n, day, FactionEvent.POLICY, id, "repealed");
        return true;
    }

    /** Drops adopted policies the government may no longer hold (new government, fewer slots, removed data). */
    public static void prune(final Content content, final Nation n, final int townHallLevel)
    {
        final GovState st = n.gov;
        if (st == null)
        {
            return;
        }
        st.policies.removeIf(id -> {
            final PolicyDef p = content.policies.get(id);
            return p == null || (p.unique() && !p.government.equals(n.government));
        });
        while (st.policies.size() > slots(n, townHallLevel))
        {
            st.policies.remove(st.policies.size() - 1);
        }
    }

    // ------------------------------------------------------------------------------------------------ AI

    /**
     * How much an AI faction wants a policy:
     * <pre>
     *   score = 1 + goals[primary] + 0.5 x goals[secondary] + 2 (its own government's unique policy)
     *           + 1 if Stability is below 40 and the policy raises it, - 1 if it lowers it
     *           + 2 for rationing-type policies (consumption below 0) while a settlement starves
     * </pre>
     */
    public static double aiScore(final PolicyDef p, final Nation n, final boolean famine)
    {
        double s = 1;
        if (n.goal != null)
        {
            s += p.goals.getOrDefault(n.goal, 0.0);
        }
        if (n.goal2 != null)
        {
            s += 0.5 * p.goals.getOrDefault(n.goal2, 0.0);
        }
        if (p.unique())
        {
            s += 2;
        }
        if (n.gov != null && n.gov.stability < 40)
        {
            s += Math.signum(p.effect("stability"));
        }
        if (famine && p.effect("consumption") < 0)
        {
            s += 2;
        }
        return s;
    }

    /**
     * An AI faction's policy review: if it holds a policy that scores below two thirds of the best one it lacks, it
     * repeals it; then it puts the best affordable policy it lacks into a free slot (or in place of one of its group).
     * Returns the outcome of the attempt, or null when it tried nothing.
     */
    public static Result aiReview(final Content content, final Nation n, final int townHallLevel, final long day, final boolean famine,
                                  final SplittableRandom rng)
    {
        final GovState st = n.gov;
        if (st == null || n.government == null)
        {
            return null;
        }
        prune(content, n, townHallLevel);
        PolicyDef best = null;
        double bestScore = 0;
        for (final PolicyDef p : available(content, n.government))
        {
            if (st.policies.contains(p.id) || st.rejectedUntil.getOrDefault(p.id, -1L) > day)
            {
                continue;
            }
            final double sc = aiScore(p, n, famine);
            if (best == null || sc > bestScore)
            {
                best = p;
                bestScore = sc;
            }
        }
        if (best == null)
        {
            return null;
        }
        if (st.policies.size() >= slots(n, townHallLevel) && sameGroup(content, st, best) == null)
        {
            String worst = null;
            double worstScore = Double.MAX_VALUE;
            for (final String id : st.policies)
            {
                final PolicyDef q = content.policies.get(id);
                final double sc = q == null ? 0 : aiScore(q, n, famine);
                if (sc < worstScore)
                {
                    worst = id;
                    worstScore = sc;
                }
            }
            if (worst == null || worstScore >= bestScore * 2 / 3 || st.influence < best.cost)
            {
                return null;
            }
            repeal(n, worst, day);
        }
        if (st.influence < best.cost)
        {
            return null;
        }
        return adopt(content, n, best.id, townHallLevel, day, rng);
    }
}
