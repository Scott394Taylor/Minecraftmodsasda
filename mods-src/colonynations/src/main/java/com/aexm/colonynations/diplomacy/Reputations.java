package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

/**
 * Rules for settlement-to-player reputation.
 * <pre>
 *   own(s, p)     = base + sum of modifiers at s
 *   opinion(s, p) = clamp(own(s, p) + 0.25 x sum of modifiers at the nation's other settlements, -100, 100)
 *   standing      = Standing.of(opinion, trust)          (7 tiers, trust gates Friendly and Allied)
 * </pre>
 * Word travels: a quarter of what you did at one town of a nation counts at its other towns (base values do not
 * spread). The base is the lasting part: it starts at half the nation's opinion of the player's own colony (if
 * there is a relation), moves +2 per finished quest (up to 40), +1 per tribute (up to 0), -2 per failed quest and
 * -5 per killed townsperson (down to -40). Hurting a townsperson: -5 for 20 days; killing one: -25 for 60 days and
 * trust -10. Trust: kept promise (quest done) +5 x (1 - trust/100); broken (quest failed) -5; drifts back toward 50.
 * Worked example (ReputationTest): a quest at Aldford (+10) and a good answer there (+6) give Aldford opinion 16
 * (Cordial) and its sister town Bramford 4 (Neutral).
 */
public final class Reputations
{
    public static final double SPILL = 0.25;
    public static final int MAX_STACK = 3;
    /** The lasting part of a reputation (base) stays within -40..40; the rest comes from decaying modifiers. */
    public static final double BASE_CAP = 40;
    public static final double SEED = 0.5;
    public static final double ATTACK_OPINION = -5;
    public static final int ATTACK_DAYS = 20;
    public static final double KILL_OPINION = -25;
    public static final int KILL_DAYS = 60;
    public static final double KILL_BASE = -5;
    public static final double KILL_TRUST = 10;
    public static final String REASON_ATTACKED = "colonynations.modifier.attacked";
    public static final String REASON_KILLED = "colonynations.modifier.killed";

    private Reputations()
    {
    }

    public static String key(final String settlementId, final String player)
    {
        return settlementId + "|" + player;
    }

    public static Reputation get(final WorldState state, final Settlement s, final String player, final String playerName, final long day)
    {
        Reputation r = state.reputations.get(key(s.id, player));
        if (r == null)
        {
            r = new Reputation();
            r.settlement = s.id;
            r.nation = s.nation;
            r.player = player;
            r.base = seedBase(state, s.nation, player, day);
            state.reputations.put(key(s.id, player), r);
        }
        if (playerName != null)
        {
            r.playerName = playerName;
        }
        return r;
    }

    /**
     * First impression: half of the best opinion this nation has of a nation the player leads (their colony, see
     * nation/PlayerNations), so a player whose colony is already on good or bad terms starts there. 0 otherwise.
     */
    static double seedBase(final WorldState state, final String nationId, final String player, final long day)
    {
        double best = 0;
        boolean any = false;
        for (final Nation n : state.nations.values())
        {
            if (!player.equals(n.ownerUuid) || n.id.equals(nationId))
            {
                continue;
            }
            final Relation rel = state.relation(n.id, nationId);
            if (rel != null)
            {
                final double o = Relations.opinion(rel, day);
                best = any ? Math.max(best, o) : o;
                any = true;
            }
        }
        return any ? MathUtil.round2(MathUtil.clamp(SEED * best, -BASE_CAP, BASE_CAP)) : 0;
    }

    /** Moves the lasting part of the reputation (quests done or failed, killings), kept within +-{@link #BASE_CAP}. */
    public static void shiftBase(final Reputation r, final double amount, final double cap)
    {
        final double limit = Math.min(BASE_CAP, Math.abs(cap));
        if (amount > 0 && r.base < limit)
        {
            r.base = Math.min(limit, r.base + amount);
        }
        else if (amount < 0 && r.base > -BASE_CAP)
        {
            r.base = Math.max(-BASE_CAP, r.base + amount);
        }
    }

    /** A player hurt one of the town's people (rate-limited by the caller). */
    public static void attacked(final Reputation r, final long day)
    {
        add(r, REASON_ATTACKED, ATTACK_OPINION, ATTACK_DAYS, day);
    }

    /** A player killed one of the town's people. */
    public static void killed(final Reputation r, final long day)
    {
        add(r, REASON_KILLED, KILL_OPINION, KILL_DAYS, day);
        shiftBase(r, KILL_BASE, BASE_CAP);
        broken(r, KILL_TRUST);
    }

    public static Reputation find(final WorldState state, final String settlementId, final String player)
    {
        return state.reputations.get(key(settlementId, player));
    }

    static double mods(final Reputation r, final long day)
    {
        double sum = 0;
        for (final OpinionModifier m : r.modifiers)
        {
            sum += m.valueAt(day);
        }
        return sum;
    }

    public static double own(final Reputation r, final long day)
    {
        return r.base + mods(r, day);
    }

    public static double opinion(final WorldState state, final Reputation r, final long day)
    {
        double spill = 0;
        for (final Reputation other : state.reputations.values())
        {
            if (other != r && other.player.equals(r.player) && other.nation != null && other.nation.equals(r.nation))
            {
                spill += mods(other, day);
            }
        }
        return MathUtil.round2(MathUtil.clamp(own(r, day) + SPILL * spill, -100, 100));
    }

    public static Standing standing(final WorldState state, final Reputation r, final long day)
    {
        return Standing.of(opinion(state, r, day), r.trust);
    }

    /** Adds a decaying modifier (stacks up to {@link #MAX_STACK} of the same reason). */
    public static void add(final Reputation r, final String reason, final double amount, final int days, final long day)
    {
        final OpinionModifier m = new OpinionModifier(reason, amount, day, day + days, OpinionModifier.Mode.DECAY);
        final long same = r.modifiers.stream().filter(o -> o.reason.equals(reason)).count();
        if (same >= MAX_STACK)
        {
            r.modifiers.stream().filter(o -> o.reason.equals(reason)).findFirst().ifPresent(r.modifiers::remove);
        }
        r.modifiers.add(m);
    }

    public static void kept(final Reputation r)
    {
        r.trust = MathUtil.clamp(r.trust + Relations.TRUST_KEPT * (1 - r.trust / 100.0), 0, 100);
    }

    public static void broken(final Reputation r, final double penalty)
    {
        r.trust = MathUtil.clamp(r.trust - Math.abs(penalty), 0, 100);
    }

    public static void daily(final Reputation r, final long day)
    {
        r.modifiers.removeIf(m -> m.expired(day));
        if (r.trust < 50)
        {
            r.trust = Math.min(50, r.trust + Relations.TRUST_DRIFT);
        }
    }

    /** Admin/test helper: makes {@code opinion} come out at {@code target} today by moving the base. */
    public static void setOpinion(final WorldState state, final Reputation r, final double target, final long day)
    {
        r.base += target - opinion(state, r, day);
    }
}
