package com.aexm.colonynations.war;

import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The shared peace term {@code cede_settlement} (spec 08 Capitals Phase 2 with spec 05 Outposts, docs/capitals/design.md
 * 4.2 and section 15.3, D-C19): a settlement's faction record moves from the loser to the winner. Built by Capitals
 * first, as agreed with the Outposts thread on 2026-12-07:
 * <ul>
 *   <li>war goal {@code capture_capital}: the loser's capital (the one the winner captured in this war, else the current
 *       one); war goal {@code border_settlement} (Outposts Phase 5a, docs/outposts/design.md 10.4): the loser's outpost
 *       nearest the winner's settlements;</li>
 *   <li>only a settlement record moves; nothing in the world changes hands. A player colony is never ceded and a player
 *       faction never gains one (D-C6; player cession is a later decision), and a materialized AI colony stays where it is
 *       (its MineColonies owner is the old faction's FakePlayer, R-C42), except an outpost's: the Outposts module hands its
 *       colony over (Outposts 5a part 2, {@link #outpostRule} decides);</li>
 *   <li>an outpost is ceded only if {@link #outpostRule} allows it (refuses until Outposts Phase 5a fills it in); a moved
 *       outpost keeps its role, only {@code Settlement.nation} changes (R-O34);</li>
 *   <li>the loser keeps at least one settlement: a peace never ends a faction;</li>
 *   <li>{@link #LISTENERS} hear every cession (Outposts 5a records the {@code claim} grievance there);</li>
 *   <li>Outposts 5a: an outpost won in a siege between AI factions changes hands at once ({@link #capture}) instead of
 *       being occupied.</li>
 * </ul>
 * Pure: the faction changes wait in {@link #drain()} for the server to post (events, capitals).
 */
public final class Cession
{
    public static final String TERM = "cede_settlement";
    public static final String CAPTURE_CAPITAL = "capture_capital";
    /** Outposts Phase 5a (docs/outposts/design.md 10.4): the loser's outpost nearest the winner changes hands. */
    public static final String BORDER_SETTLEMENT = "border_settlement";
    /** {@link Result#goal} of an outpost taken in a siege ({@link #capture}). */
    public static final String SIEGE = "siege";

    private Cession()
    {
    }

    /** What changed hands. */
    public record Result(String settlement, String from, String to, String goal, long day)
    {
    }

    /** Whether an outpost may be ceded from {@code loser} to {@code winner} (Outposts Phase 5a). */
    public interface OutpostRule
    {
        boolean allows(WorldState state, Settlement outpost, Nation winner, Nation loser);
    }

    /** Default: outposts are never ceded (Outposts fills this in during its Phase 5a). */
    public static final OutpostRule NO_OUTPOSTS = (state, outpost, winner, loser) -> false;

    public static volatile OutpostRule outpostRule = NO_OUTPOSTS;

    /** Hears a cession after the record moved (for example the {@code claim} grievance of Outposts Phase 5a). */
    public interface Listener
    {
        void ceded(WorldState state, Result result);
    }

    public static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static final List<Factions.Change> PENDING = new ArrayList<>();

    /** True for the war goals whose peace term cedes a settlement ({@link #target} decides which one). */
    public static boolean cedes(final String goal)
    {
        return CAPTURE_CAPITAL.equals(goal) || BORDER_SETTLEMENT.equals(goal);
    }

    /** The settlement {@code w}'s goal makes {@code loser} cede to {@code winner}, or null when none may change hands. */
    public static Settlement target(final WorldState state, final War w, final Nation winner, final Nation loser)
    {
        return w == null ? null : target(state, w.goal, w.startDay, winner, loser);
    }

    /**
     * The settlement a war or ultimatum with {@code goal} makes {@code loser} cede: for {@code capture_capital} the last
     * capital of {@code loser} that {@code winner} captured since {@code sinceDay} (design 4.2: the captured city stays
     * captured), else {@code loser}'s capital. Null when none may change hands.
     */
    public static Settlement target(final WorldState state, final String goal, final long sinceDay, final Nation winner, final Nation loser)
    {
        if (winner == null || loser == null || !cedes(goal) || !winner.isAi() || !loser.isAi() || winner.ended() || loser.ended())
        {
            return null;
        }
        if (BORDER_SETTLEMENT.equals(goal))
        {
            return nearestOutpost(state, winner, loser);
        }
        Settlement s = capturedCapital(state, sinceDay, winner, loser);
        if (s == null)
        {
            s = state.settlement(loser.capital);
        }
        return allowed(state, s, winner, loser) ? s : null;
    }

    /**
     * {@code border_settlement} (Outposts Phase 5a): of the outposts of {@code loser} that may change hands, the one nearest
     * (straight distance, same dimension) any standing settlement of {@code winner}; ties by id. Null when there is none:
     * then the goal is not offered.
     */
    static Settlement nearestOutpost(final WorldState state, final Nation winner, final Nation loser)
    {
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final Settlement o : Outposts.outposts(state, loser))
        {
            if (!allowed(state, o, winner, loser))
            {
                continue;
            }
            for (final Settlement w : Factions.holdings(state, winner))
            {
                if (w.dimension == null || !w.dimension.equals(o.dimension))
                {
                    continue;
                }
                final double d = Outposts.chunkDistance(o.x, o.z, w.x, w.z);
                if (d < bestD || (d == bestD && best != null && o.id.compareTo(best.id) < 0))
                {
                    best = o;
                    bestD = d;
                }
            }
        }
        return best;
    }

    /**
     * Outposts Phase 5a (docs/outposts/design.md 9.1, AI against AI): {@code winner} took {@code s} in a siege. An outpost
     * that may change hands ({@link #allowed}, so {@link #outpostRule}) moves to {@code winner} at once, with goal
     * {@link #SIEGE} for the listeners. False for anything else: the caller occupies it as before.
     */
    public static boolean capture(final WorldState state, final Nation winner, final Nation loser, final Settlement s, final long day)
    {
        if (winner == null || loser == null || !winner.isAi() || !loser.isAi() || !Outposts.isOutpost(s) || !allowed(state, s, winner, loser))
        {
            return false;
        }
        return cede(state, s, SIEGE, winner, loser, day) != null;
    }

    /** The last capital of {@code loser} that {@code winner} captured since {@code sinceDay} and {@code loser} still holds. */
    static Settlement capturedCapital(final WorldState state, final long sinceDay, final Nation winner, final Nation loser)
    {
        final CapitalRecord r = state.capitals.get(loser.id);
        if (r == null)
        {
            return null;
        }
        for (int i = r.history.size() - 1; i >= 0; i--)
        {
            final CapitalRecord.Entry e = r.history.get(i);
            if (e.day < sinceDay)
            {
                break;
            }
            if (Capitals.CAPTURED.equals(e.cause) && winner.id.equals(e.by))
            {
                final Settlement s = state.settlement(e.settlement);
                if (s != null && loser.id.equals(s.nation))
                {
                    return s;
                }
            }
        }
        return null;
    }

    /**
     * The checks every cession passes (see the class comment). Outposts Phase 5a part 2 (agreed with the Capitals thread
     * 2026-12-07): for an outpost the REAL and MATERIALIZING refusals are left to {@link #outpostRule}, because the
     * Outposts module hands a real outpost colony over itself (owner and ranks; R-C42 does not apply to outposts).
     */
    static boolean allowed(final WorldState state, final Settlement s, final Nation winner, final Nation loser)
    {
        if (s == null || !loser.id.equals(s.nation) || !loser.settlements.contains(s.id) || s.playerOwned || s.state == SettlementState.RUIN)
        {
            return false;
        }
        final boolean outpost = Outposts.isOutpost(s);
        if (!outpost && (s.state == SettlementState.REAL || s.state == SettlementState.MATERIALIZING))
        {
            return false;
        }
        if (Factions.holdings(state, loser).size() <= 1)
        {
            return false;
        }
        return !outpost || outpostRule.allows(state, s, winner, loser);
    }

    /**
     * Peace with {@link #TERM}: moves the target's faction record from {@code loser} to {@code winner} and leaves the
     * faction changes for {@link #drain()}. Null when nothing may change hands.
     */
    public static Result atPeace(final WorldState state, final War w, final Nation winner, final Nation loser, final long day)
    {
        if (w == null)
        {
            return null;
        }
        final Result r = cede(state, target(state, w, winner, loser), w.goal, winner, loser, day);
        if (r != null)
        {
            w.occupied.remove(r.settlement());
            w.occupiedByDefender.remove(r.settlement());
        }
        return r;
    }

    /** An ultimatum with {@code goal} met before any war: as {@link #atPeace}, with the loser's current capital. */
    public static Result atUltimatum(final WorldState state, final String goal, final Nation winner, final Nation loser, final long day)
    {
        return cede(state, target(state, goal, day, winner, loser), goal, winner, loser, day);
    }

    private static Result cede(final WorldState state, final Settlement s, final String goal, final Nation winner, final Nation loser, final long day)
    {
        if (s == null)
        {
            return null;
        }
        final List<Factions.Change> changes = new ArrayList<>();
        Factions.moveSettlement(state, loser, winner, s.id, day, changes);
        changes.addAll(Factions.checkCapitals(state, day));
        synchronized (PENDING)
        {
            PENDING.addAll(changes);
        }
        final Result r = new Result(s.id, loser.id, winner.id, goal, day);
        for (final Listener l : LISTENERS)
        {
            l.ceded(state, r);
        }
        return r;
    }

    /** The faction changes of the cessions since the last call (the server posts them: events, capital records). */
    public static List<Factions.Change> drain()
    {
        synchronized (PENDING)
        {
            final List<Factions.Change> out = new ArrayList<>(PENDING);
            PENDING.clear();
            return out;
        }
    }

    /** Server stop: hooks back to their defaults, nothing pending. */
    public static void reset()
    {
        outpostRule = NO_OUTPOSTS;
        drain();
    }
}
