package com.aexm.colonynations.war;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Fates;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Government Phase 5 part 2 (design section 20): spec 01 section 3.4 "Sieges of objectives: contested outposts, border
 * settlements, or joint projects" and "capturing a settlement means holding its Town Hall area against defenders for a
 * set time". Outposts (module 05) and border settlements (module 03) do not exist yet, so the objectives are joint
 * projects. Pure rules with no Minecraft classes, unit tested ({@code SiegesTest}).
 * <pre>
 *   objective   a built joint project (COMPLETE or DECAYING) between the two sides of a running war; at first nobody
 *               holds it. While contested its benefits serve only the side that holds it, and those between the two
 *               sides (caravan route, market fair, opinion) pause (Projects.serves).
 *   siege       in a war between an AI faction and a player's, an engagement that is not a raid: the side ahead
 *               (P = S_a / (S_a + S_d); the attacker when P &gt;= 0.5) besieges an objective it does not hold, one
 *               that nobody holds first; with none left it is a field battle.
 *                 P_siege = S_besieger / (S_besieger + held)
 *                 held    = 1.25 x local + 0.5 x max(0, S_other - local)
 *                 local   = power x factor of the holder's settlement nearest the site (0 when nobody holds it)
 *               won: the besieger holds it, +15 war score for its side; lost: -8 for its side (as a settlement siege,
 *               design 18.5); the loser's nearest simulated town loses 5 % of its people (a real colony never does).
 *   holding     +0.5 war score a day for each objective a side holds (as an occupied settlement).
 *   capture     a member of a player's faction at war with an AI faction holds the Town Hall area of one of its real
 *               towns. The clock runs while an attacker and no defender (a guard of that colony) is in the area, stands
 *               still while a defender is in it, and the attempt fails once no attacker is in it. After captureSeconds
 *               the town is occupied by the player's side: +15 war score (+25 for the capital). Nothing in the world
 *               changes hands; the AI wins it back by winning a field battle (liberation) or at peace.
 * </pre>
 */
public final class Sieges
{
    /** Refusal reasons of {@link #capturable} (for logs and tests; players only ever see a capture start). */
    public static final String PLAYERS_OFF = "players_off";
    public static final String NOT_AT_WAR = "not_at_war";
    public static final String NOT_REAL = "not_real";
    public static final String OCCUPIED = "occupied";
    public static final String INVALID = "invalid";

    private Sieges()
    {
    }

    // ------------------------------------------------------------------------------------------------ objectives (20.1)

    /** A joint project that can be fought over: it is built (complete, or decaying for want of upkeep). */
    public static boolean objective(final JointProject p)
    {
        return p.stage == JointProject.Stage.COMPLETE || p.stage == JointProject.Stage.DECAYING;
    }

    /** A built joint project whose two nations are at war with each other. */
    public static boolean contested(final WorldState state, final JointProject p)
    {
        return objective(p) && Wars.atWar(state, p.a, p.b);
    }

    /** The objectives of {@code w}: built joint projects between its two sides, by id. */
    public static List<JointProject> objectives(final WorldState state, final War w)
    {
        final List<JointProject> out = new ArrayList<>();
        for (final JointProject p : Projects.between(state, w.attacker, w.defender))
        {
            if (objective(p))
            {
                out.add(p);
            }
        }
        out.sort(Comparator.comparing(p -> p.id));
        return out;
    }

    /** Objectives of {@code w} that {@code nation} holds. */
    public static int held(final WorldState state, final War w, final String nation)
    {
        int n = 0;
        for (final JointProject p : objectives(state, w))
        {
            if (nation.equals(p.heldBy))
            {
                n++;
            }
        }
        return n;
    }

    /** The objective {@code besieger} goes for: one nobody holds first, then one the enemy holds; lowest id first. */
    static JointProject target(final WorldState state, final War w, final String besieger)
    {
        return objectives(state, w).stream().filter(p -> !besieger.equals(p.heldBy))
            .min(Comparator.comparing((JointProject p) -> p.heldBy != null).thenComparing(p -> p.id)).orElse(null);
    }

    /** Where an objective stands: its site, or else the AI town it was built with. */
    static int[] site(final WorldState state, final JointProject p)
    {
        if (p.siteDimension != null)
        {
            return new int[] {p.siteX, p.siteZ};
        }
        final Settlement t = p.town == null ? null : state.settlement(p.town);
        return t == null ? null : new int[] {t.x, t.z};
    }

    static String siteDimension(final WorldState state, final JointProject p)
    {
        if (p.siteDimension != null)
        {
            return p.siteDimension;
        }
        final Settlement t = p.town == null ? null : state.settlement(p.town);
        return t == null ? null : t.dimension;
    }

    /** {@code n}'s settlement nearest the objective (same dimension), or null. */
    static Settlement nearest(final WorldState state, final Nation n, final JointProject p)
    {
        final int[] at = site(state, p);
        final String dim = siteDimension(state, p);
        if (at == null)
        {
            return null;
        }
        return Factions.holdings(state, n).stream().filter(s -> Objects.equals(dim, s.dimension))
            .min(Comparator.comparingDouble((Settlement s) -> Math.hypot(s.x - at[0], s.z - at[1])).thenComparing(s -> s.id)).orElse(null);
    }

    /** Strength the holder has at the objective: power x factor of its nearest settlement; 0 when nobody holds it. */
    public static double local(final WorldState state, final Content content, final JointProject p)
    {
        final Nation holder = p.heldBy == null ? null : state.nation(p.heldBy);
        final Settlement s = holder == null ? null : nearest(state, holder, p);
        return s == null ? 0 : Wars.power(s) * Wars.factor(content, holder);
    }

    /**
     * A siege of objective {@code p} by {@code besieger} (design 20.2); {@code sb} and {@code so} are the strengths of
     * the besieger's and the other side, {@code u} the roll.
     */
    static Wars.News besiege(final WorldState state, final Content content, final War w, final Nation besieger, final Nation other,
                             final JointProject p, final double sb, final double so, final double u, final long day)
    {
        w.sieges++;
        final double local = local(state, content, p);
        final double held = Wars.SIEGE_DEFENCE * local + Wars.REINFORCE_SHARE * Math.max(0, so - local);
        final double ps = Wars.chance(sb, held);
        final int sign = besieger.id.equals(w.attacker) ? 1 : -1;
        if (u < ps)
        {
            p.heldBy = besieger.id;
            w.score = Wars.clampScore(w.score + sign * Wars.SIEGE_WON);
            final int lost = Wars.casualties(state, other, nearest(state, other, p), Wars.LOSER_CASUALTIES);
            if (sign > 0)
            {
                w.casualtiesDefender += lost;
            }
            else
            {
                w.casualtiesAttacker += lost;
            }
            Captives.take(state, content, w, besieger, other, lost, day);
            Wars.log(w, day, "objective_taken", p.id, sign * Wars.SIEGE_WON);
            return new Wars.News(Wars.Kind.OBJECTIVE_TAKEN, w, besieger.id, other.id, p.id, sign * Wars.SIEGE_WON);
        }
        w.score = Wars.clampScore(w.score + sign * Wars.SIEGE_LOST);
        final int lost = Wars.casualties(state, besieger, Wars.largest(state, besieger), Wars.LOSER_CASUALTIES);
        if (sign > 0)
        {
            w.casualtiesAttacker += lost;
        }
        else
        {
            w.casualtiesDefender += lost;
        }
        Captives.take(state, content, w, other, besieger, lost, day);
        Wars.log(w, day, "objective_held", p.id, sign * Wars.SIEGE_LOST);
        return new Wars.News(Wars.Kind.OBJECTIVE_HELD, w, besieger.id, other.id, p.id, sign * Wars.SIEGE_LOST);
    }

    // ------------------------------------------------------------------------------------------------ outposts (Outposts 5a part 2)

    /**
     * Outposts Phase 5a part 2 (docs/outposts/design.md 9.1, "AI against a player's outpost"): the outpost of
     * {@code player} that the AI faction {@code besieger} goes for once no joint project is left to besiege: a standing
     * outpost the AI may take ({@code Fates.mayTake}: a real colony, {@code aiCapturesPlayerOutposts} on), nearest (straight
     * distance, same dimension) any standing settlement of the AI, ties by id; never the player's last settlement. Null
     * when there is none.
     */
    public static Settlement outpostTarget(final WorldState state, final Nation besieger, final Nation player)
    {
        if (besieger == null || player == null || !besieger.isAi() || player.isAi() || Factions.holdings(state, player).size() <= 1)
        {
            return null;
        }
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final Settlement o : Outposts.outposts(state, player))
        {
            if (!Fates.mayTake(o, besieger))
            {
                continue;
            }
            for (final Settlement s : Factions.holdings(state, besieger))
            {
                if (s.dimension == null || !s.dimension.equals(o.dimension))
                {
                    continue;
                }
                final double d = Outposts.chunkDistance(o.x, o.z, s.x, s.z);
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
     * A siege of the player's outpost {@code o} by the AI faction {@code besieger}, as a settlement siege (design 18.5):
     * held = 1.25 x local + 0.5 x max(0, S_other - local), local = power(o) x factor(player); P = S_besieger / (S_besieger +
     * held). Won: the outpost changes hands ({@code Fates.transfer}, how "captured"; the faction changes wait in
     * {@code Fates.drainFactions()}), +15 war score for the AI's side (+25 for the capital), no occupation. Lost: -8 for
     * the AI's side. A real colony loses no people.
     */
    public static Wars.News besiegeOutpost(final WorldState state, final Content content, final War w, final Nation besieger, final Nation player,
                                           final Settlement o, final double sb, final double so, final double u, final long day)
    {
        w.sieges++;
        final double local = Wars.power(o) * Wars.factor(content, player);
        final double held = Wars.SIEGE_DEFENCE * local + Wars.REINFORCE_SHARE * Math.max(0, so - local);
        final double ps = Wars.chance(sb, held);
        final int sign = besieger.id.equals(w.attacker) ? 1 : -1;
        if (u < ps)
        {
            final double delta = sign * (o.id.equals(player.capital) ? Wars.CAPITAL_WON : Wars.SIEGE_WON);
            w.score = Wars.clampScore(w.score + delta);
            Fates.transfer(state, content, o, player, besieger, "captured", day);
            Wars.log(w, day, "outpost_taken", o.id, delta);
            return new Wars.News(Wars.Kind.SIEGE_WON, w, besieger.id, player.id, o.id, delta);
        }
        final double delta = sign * Wars.SIEGE_LOST;
        w.score = Wars.clampScore(w.score + delta);
        final int lost = Wars.casualties(state, besieger, Wars.largest(state, besieger), Wars.LOSER_CASUALTIES);
        if (sign > 0)
        {
            w.casualtiesAttacker += lost;
        }
        else
        {
            w.casualtiesDefender += lost;
        }
        Captives.take(state, content, w, player, besieger, lost, day);
        Wars.log(w, day, "outpost_held", o.id, delta);
        return new Wars.News(Wars.Kind.SIEGE_LOST, w, besieger.id, player.id, o.id, delta);
    }

    /** At peace the objectives of {@code w} go back to joint use. */
    static void release(final WorldState state, final War w)
    {
        for (final JointProject p : Projects.between(state, w.attacker, w.defender))
        {
            p.heldBy = null;
        }
    }

    // ------------------------------------------------------------------------------------------------ capture (20.3)

    public enum Status
    {
        /** An attacker holds the area alone: the clock runs. */
        RUNNING,
        /** A defender is in the area too: the clock stands still. */
        CONTESTED,
        /** No attacker is in the area: the attempt is over. */
        FAILED,
        /** The area was held for the whole time. */
        CAPTURED
    }

    public record Clock(double seconds, Status status)
    {
    }

    /**
     * One step of a capture: {@code held} seconds so far, {@code attackers} and {@code defenders} in the Town Hall area
     * now, {@code dt} seconds since the last step, {@code need} seconds to hold.
     */
    public static Clock step(final double held, final int attackers, final int defenders, final double dt, final double need)
    {
        if (attackers <= 0)
        {
            return new Clock(0, Status.FAILED);
        }
        if (defenders > 0)
        {
            return new Clock(held, Status.CONTESTED);
        }
        final double t = held + Math.max(0, dt);
        return t + 1e-9 >= need ? new Clock(need, Status.CAPTURED) : new Clock(t, Status.RUNNING);
    }

    /**
     * Why {@code player}'s faction cannot take {@code s} now, or null when it can: wars with players must be on, the town
     * must be a real town of an AI faction at war with the player's faction, and not occupied already.
     */
    public static String capturable(final WorldState state, final Nation player, final Settlement s, final Wars.Settings set)
    {
        if (!set.enabled() || !set.againstPlayers())
        {
            return PLAYERS_OFF;
        }
        final Nation ai = s == null || s.nation == null ? null : state.nation(s.nation);
        if (player == null || player.isAi() || player.ended() || ai == null || !ai.isAi() || ai.ended() || s.playerOwned)
        {
            return INVALID;
        }
        if (Wars.war(state, player.id, ai.id) == null)
        {
            return NOT_AT_WAR;
        }
        if (s.state != SettlementState.REAL)
        {
            return NOT_REAL;
        }
        return Wars.occupied(state, s.id) ? OCCUPIED : null;
    }

    /** {@code player}'s faction held the Town Hall area of {@code s}: the town is occupied by its side (design 20.3). */
    public static Wars.News captured(final WorldState state, final War w, final Nation player, final Nation ai, final Settlement s, final long day)
    {
        w.heldBy(player.id).add(s.id);
        w.sieges++;
        final double delta = s.id.equals(ai.capital) ? Wars.CAPITAL_WON : Wars.SIEGE_WON;
        final double signed = player.id.equals(w.attacker) ? delta : -delta;
        w.score = Wars.clampScore(w.score + signed);
        Wars.log(w, day, "captured", s.id, signed);
        return new Wars.News(Wars.Kind.CAPTURED, w, player.id, ai.id, s.id, MathUtil.round2(signed));
    }
}
