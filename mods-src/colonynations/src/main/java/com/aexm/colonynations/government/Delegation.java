package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PolicyDef;
import com.aexm.colonynations.nation.Nation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Player delegation (spec 01 section 4, Phase 2; docs/government/design.md section 14). Pure.
 * <p>
 * The player is the sovereign. Each staffed ministry looks after the shared policies of its subject (taxes and trade:
 * Steward; borders: Envoy; conscription: Marshal; public works: Works; festivals: Spiritual) and, every
 * {@link GovernmentDay#POLICY_REVIEW} days, picks the policy that best raises a stat that is below {@link #LOW}:
 * <pre>
 *   candidate     : a policy of the ministry, not in force, that raises at least one stat below 40 and lowers none
 *   score         = sum over stats below 40 of effect(stat) x (40 - stat)
 *   Advisory      : the ministry proposes it in the advisor feed; the player decides
 *   Delegated     : it puts the policy to the council (same vote and cost as the player's) while the player is online
 *                   (always, unless factions.multiplayer is on: single-player audit SP-2) or a Regent holds the
 *                   leader's seat, if Influence - cost stays at or above the player's reserve;
 *                   otherwise it proposes
 *   Autonomous    : it puts the policy to the council whenever it can pay
 * </pre>
 * Ministries never repeal and never touch a government's unique policy: those stay with the sovereign. A vacant seat
 * does nothing. This is the Phase 2 scope (policies are the only government action so far); ministries start to run
 * diplomacy, trade and war in Phases 3 to 5 under the same levels.
 */
public final class Delegation
{
    public static final String ADVISORY = "advisory";
    public static final String DELEGATED = "delegated";
    public static final String AUTONOMOUS = "autonomous";
    public static final List<String> LEVELS = List.of(ADVISORY, DELEGATED, AUTONOMOUS);
    public static final double LOW = 40;
    public static final double DEFAULT_RESERVE = 40;
    public static final double[] RESERVES = {0, 20, 40, 60, 80};
    public static final int ADVICE_KEEP = 8;
    /** A ministry does not repeat the same proposal within this many days. */
    public static final int REPEAT_DAYS = 30;

    /** One advisor-feed entry. kind: propose, adopt, rejected. stat/value: the reason (a stat below 40). */
    public static final class Advice
    {
        public long day;
        public String ministry;
        public String policy;
        public String kind;
        public String stat;
        public double value;

        public Advice()
        {
        }

        public Advice(final long day, final String ministry, final String policy, final String kind, final String stat, final double value)
        {
            this.day = day;
            this.ministry = ministry;
            this.policy = policy;
            this.kind = kind;
            this.stat = stat;
            this.value = value;
        }
    }

    /**
     * What the caller knows about the player faction's capital colony: Town Hall level (-1 when not loaded), staffed
     * seats (ministry ids and "leader"), whether its owner is online, and the seat holders' effectiveness E (Phase 3).
     */
    public record Context(int townHall, Set<String> staffed, boolean ownerOnline, Map<String, Double> effectiveness)
    {
        public static final Context UNKNOWN = new Context(-1, Set.of(), false);

        public Context(final int townHall, final Set<String> staffed, final boolean ownerOnline)
        {
            this(townHall, staffed, ownerOnline, Map.of());
        }

        public boolean regent()
        {
            return staffed.contains(Council.LEADER);
        }
    }

    private Delegation()
    {
    }

    public static String level(final GovState st, final String ministry)
    {
        final String l = st == null ? null : st.delegation.get(ministry);
        return l != null && LEVELS.contains(l) ? l : ADVISORY;
    }

    /** Advisory -> Delegated -> Autonomous -> Advisory. Returns the new level, or null for an unknown ministry. */
    public static String cycle(final GovState st, final String ministry)
    {
        if (st == null || !Council.MINISTRIES.contains(ministry))
        {
            return null;
        }
        final String next = LEVELS.get((LEVELS.indexOf(level(st, ministry)) + 1) % LEVELS.size());
        st.delegation.put(ministry, next);
        return next;
    }

    /** Steps the Influence reserve through 0, 20, 40, 60, 80. Returns the new reserve. */
    public static double cycleReserve(final GovState st)
    {
        int i = 0;
        while (i < RESERVES.length && RESERVES[i] <= st.reserve)
        {
            i++;
        }
        st.reserve = RESERVES[i % RESERVES.length];
        return st.reserve;
    }

    /** The lowest stat below {@link #LOW} that {@code p} raises, or null if it raises none or lowers any stat below 40. */
    public static String reason(final PolicyDef p, final GovState st)
    {
        String best = null;
        double bestValue = Double.MAX_VALUE;
        for (final String stat : GovStats.DRIFTING)
        {
            final double v = GovStats.get(st, stat);
            if (v >= LOW)
            {
                continue;
            }
            final double e = p.effect(stat);
            if (e < 0)
            {
                return null;
            }
            if (e > 0 && v < bestValue)
            {
                best = stat;
                bestValue = v;
            }
        }
        return best;
    }

    /** sum over stats below 40 of effect(stat) x (40 - stat); 0 when {@link #reason} is null. */
    public static double score(final PolicyDef p, final GovState st)
    {
        if (reason(p, st) == null)
        {
            return 0;
        }
        double s = 0;
        for (final String stat : GovStats.DRIFTING)
        {
            final double v = GovStats.get(st, stat);
            if (v < LOW)
            {
                s += p.effect(stat) * (LOW - v);
            }
        }
        return s;
    }

    /** The best candidate policy of a ministry (see the class comment), or null. */
    public static PolicyDef candidate(final Content content, final Nation n, final String ministry)
    {
        final GovState st = n.gov;
        PolicyDef best = null;
        double bestScore = 0;
        for (final PolicyDef p : Policies.available(content, n.government))
        {
            if (!ministry.equals(p.ministry) || st.policies.contains(p.id))
            {
                continue;
            }
            final double sc = score(p, st);
            if (sc > bestScore)
            {
                best = p;
                bestScore = sc;
            }
        }
        return best;
    }

    /** One review of every staffed ministry. Returns the advice it added (also kept in {@code st.advice}). */
    public static List<Advice> review(final Content content, final Nation n, final long day, final Context ctx, final SplittableRandom rng)
    {
        final List<Advice> out = new ArrayList<>();
        final GovState st = n.gov;
        if (st == null || n.government == null || ctx.townHall() < 0)
        {
            return out;
        }
        for (final String ministry : Council.MINISTRIES)
        {
            if (!Council.open(ministry, ctx.townHall()) || !ctx.staffed().contains(ministry))
            {
                continue;
            }
            final PolicyDef p = candidate(content, n, ministry);
            if (p == null)
            {
                continue;
            }
            final String stat = reason(p, st);
            final double value = GovStats.get(st, stat);
            final String level = level(st, ministry);
            final boolean acts = AUTONOMOUS.equals(level) || (DELEGATED.equals(level) && (ctx.ownerOnline() || ctx.regent()));
            final boolean affordable = AUTONOMOUS.equals(level) || st.influence - p.cost >= st.reserve;
            if (acts && affordable && Policies.check(content, n, p.id, ctx.townHall(), day) == null)
            {
                final Policies.Result r = Policies.adopt(content, n, p.id, ctx.townHall(), day, rng);
                out.add(add(st, new Advice(day, ministry, p.id, r == Policies.Result.REJECTED ? "rejected" : "adopt", stat, value)));
                continue;
            }
            if (!recentlyProposed(st, ministry, p.id, day))
            {
                out.add(add(st, new Advice(day, ministry, p.id, "propose", stat, value)));
            }
        }
        return out;
    }

    private static boolean recentlyProposed(final GovState st, final String ministry, final String policy, final long day)
    {
        for (final Advice a : st.advice)
        {
            if ("propose".equals(a.kind) && ministry.equals(a.ministry) && policy.equals(a.policy) && day - a.day < REPEAT_DAYS)
            {
                return true;
            }
        }
        return false;
    }

    private static Advice add(final GovState st, final Advice a)
    {
        st.advice.add(a);
        while (st.advice.size() > ADVICE_KEEP)
        {
            st.advice.remove(0);
        }
        return a;
    }
}
