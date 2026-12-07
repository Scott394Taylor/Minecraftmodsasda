package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.Cession;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What happens to an outpost after its founding (spec 05 section 4.4; docs/outposts/design.md section 9, Phase 5a part
 * 1): capture (9.1), surrender (9.2), abandonment (9.3) and the charter into a full settlement (9.4). Pure: the server
 * ({@code core/OutpostService}) and the war code call it and post the events it leaves in {@link #drain()}.
 * <p>
 * Part 1 covers outposts without a real colony (simulated, never materialized). An outpost with a real MineColonies colony
 * (state REAL or MATERIALIZING) needs its colony's owner, ranks and citizens changed and waits for part 2: the checks
 * here refuse it ({@code real}).
 */
public final class Fates
{
    private Fates()
    {
    }

    /** Server config section {@code outposts} (design 16): {@code capture}, {@code charter}, {@code charterDays}, {@code charterEmeralds}. */
    public record Settings(boolean capture, boolean charter, int charterDays, double charterEmeralds)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 10, 100);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** One change of fate, for the server's events and logs. {@code kind}: captured, ceded, surrendered, abandoned, chartered. */
    public record Change(String kind, String settlement, String from, String to, String reason, double paid, long day)
    {
    }

    private static final List<Change> PENDING = new ArrayList<>();

    /** The changes since the last call. */
    public static List<Change> drain()
    {
        synchronized (PENDING)
        {
            final List<Change> out = new ArrayList<>(PENDING);
            PENDING.clear();
            return out;
        }
    }

    private static void post(final Change c)
    {
        synchronized (PENDING)
        {
            PENDING.add(c);
        }
    }

    /** True when the outpost has a real colony (part 2 handles those). */
    public static boolean real(final Settlement s)
    {
        return s != null && (s.state == SettlementState.REAL || s.state == SettlementState.MATERIALIZING || s.colonyId >= 0);
    }

    // ------------------------------------------------------------------------------------------------ 9.1 capture

    /**
     * "If the captor's government allows outposts" (9.1): every government may hold outposts until the forms of Phase 5b
     * give a datapack {@code allowsOutposts: false} (D-O22), so this is the module and the {@code capture} switch, a
     * standing captor, and part 1's limit to outposts without a real colony.
     */
    public static boolean mayTake(final Settlement outpost, final Nation captor)
    {
        return Outposts.settings.enabled() && settings.capture() && captor != null && !captor.ended() && Outposts.isOutpost(outpost)
            && outpost.state != SettlementState.RUIN && !real(outpost);
    }

    /**
     * After the outpost's faction record moved from {@code from} to its new owner (9.1 "Transfer"): the record gets
     * {@code capturedFrom}, {@code heldSince} and the new owner's nearest standing non-outpost settlement as its parent
     * (section 8 then decides whether it is cut off); charter progress, arrears and low-morale days start again. The wall
     * stays as built.
     */
    public static void taken(final WorldState state, final Settlement outpost, final String from, final String how, final long day)
    {
        final OutpostRecord r = Outposts.record(state, outpost);
        if (r == null)
        {
            return;
        }
        r.capturedFrom = from;
        r.heldSince = day;
        final Settlement p = Outposts.nearestParent(state, outpost);
        r.parent = p == null ? null : p.id;
        r.charterRoadDay = -1;
        r.charterDays = 0;
        r.charterPaid = 0;
        r.unpaidDays = 0;
        r.lowMoraleDays = 0;
        r.wallTarget = Math.min(r.wallTarget, r.wallLevel);
        r.wallStop = null;
        Pressure.invalidate();
        post(new Change(how, outpost.id, from, outpost.nation, null, 0, day));
    }

    /** {@code Cession.outpostRule} while the module runs: the captor may take the outpost ({@link #mayTake}). */
    public static final Cession.OutpostRule RULE = (state, outpost, winner, loser) -> mayTake(outpost, winner);

    /**
     * The {@code Cession} listener (10.4): after an outpost's record moved by a peace, an ultimatum or a siege, the loser
     * holds {@code settlement_lost} against the winner and the record is {@link #taken}.
     */
    public static Cession.Listener listener(final java.util.function.Supplier<Content> content)
    {
        return (state, r) -> {
            final Settlement s = state.settlement(r.settlement());
            if (!Outposts.isOutpost(s))
            {
                return;
            }
            final Content c = content.get();
            if (c != null)
            {
                lost(state, c, r.from(), r.to(), r.day());
            }
            taken(state, s, r.from(), Cession.SIEGE.equals(r.goal()) ? "captured" : "ceded", r.day());
        };
    }

    // ------------------------------------------------------------------------------------------------ 9.2 surrender

    /** 9.2: an AI outpost whose garrison morale was below the supply rule's {@code lowMorale} on {@code surrenderDays} days in a row. */
    public static boolean givesUp(final OutpostRulesDef rules, final Nation owner, final OutpostRecord r)
    {
        return owner != null && owner.isAi() && r != null && r.lowMoraleDays >= Math.max(1, rules.fate.surrenderDays);
    }

    /**
     * 9.2: the faction an outpost surrenders to: of the factions at war with {@code owner} that own chunks within
     * {@code surrenderChunks} ({@code nearChunks}: faction id to its chunks there), the one with the most chunks, then the
     * smaller id; it must be able to take the outpost ({@link #mayTake}). Null: nobody, the garrison abandons it.
     */
    public static Nation surrenderTo(final WorldState state, final Settlement outpost, final Nation owner, final Map<String, Integer> nearChunks)
    {
        Nation best = null;
        int bestChunks = 0;
        for (final Map.Entry<String, Integer> e : nearChunks.entrySet())
        {
            final Nation x = state.nation(e.getKey());
            final int c = e.getValue() == null ? 0 : e.getValue();
            if (x == null || c <= 0 || x.id.equals(owner.id) || !Wars.atWar(state, owner.id, x.id) || !mayTake(outpost, x))
            {
                continue;
            }
            if (best == null || c > bestChunks || (c == bestChunks && x.id.compareTo(best.id) < 0))
            {
                best = x;
                bestChunks = c;
            }
        }
        return best;
    }

    /**
     * 9.2 surrender to {@code captor}: the faction record moves (the loser keeps the outpost's ruin of nothing: the
     * settlement itself changes hands), {@link #taken}, and the loser gets the {@code settlement_lost} casus belli.
     */
    public static void surrender(final WorldState state, final Content content, final Settlement outpost, final Nation owner, final Nation captor,
                                 final long day, final List<Factions.Change> changes)
    {
        Factions.moveSettlement(state, owner, captor, outpost.id, day, changes);
        lost(state, content, owner.id, captor.id, day);
        taken(state, outpost, owner.id, "surrendered", day);
    }

    /** Casus belli {@code claim} gets its source (10.4): the faction that lost an outpost holds {@code settlement_lost} against the holder. */
    public static void lost(final WorldState state, final Content content, final String loser, final String holder, final long day)
    {
        Wars.fromSource(state, content, "settlement_lost", loser, holder, day);
    }

    // ------------------------------------------------------------------------------------------------ 9.3 abandonment

    /** 9.3: an AI outpost its faction could not pay for on {@code abandonUnpaidDays} days in a row. */
    public static boolean unpaid(final OutpostRulesDef rules, final Nation owner, final OutpostRecord r)
    {
        return owner != null && owner.isAi() && r != null && r.unpaidDays >= Math.max(1, rules.fate.abandonUnpaidDays);
    }

    /**
     * 9.3 for an outpost without a real colony: its people and stores go home to the parent (the owner's nearest standing
     * non-outpost settlement when the parent is gone; with none they stay in the ruin), the settlement becomes a RUIN and
     * leaves the per-faction count; the record stays (state RUIN). {@code reason}: abandoned, surrendered (nobody to take
     * it), unpaid. Returns false when the outpost has a real colony (part 2) or is already a ruin.
     */
    public static boolean abandon(final WorldState state, final Settlement outpost, final String reason, final long day)
    {
        if (!Outposts.isOutpost(outpost) || outpost.state == SettlementState.RUIN || real(outpost))
        {
            return false;
        }
        final OutpostRecord r = Outposts.record(state, outpost);
        Settlement home = r == null || r.parent == null ? null : state.settlement(r.parent);
        if (home == null || home.state == SettlementState.RUIN || Outposts.isOutpost(home) || outpost.nation == null || !outpost.nation.equals(home.nation))
        {
            home = Outposts.nearestParent(state, outpost);
        }
        if (home != null)
        {
            home.population += Math.max(0, outpost.population);
            outpost.population = 0;
            for (final Resource res : Resource.values())
            {
                final double v = outpost.stock(res);
                if (v > 0)
                {
                    home.setStock(res, MathUtil.round2(home.stock(res) + v));
                    outpost.setStock(res, 0);
                }
            }
        }
        outpost.state = SettlementState.RUIN;
        Pressure.invalidate();
        if (r != null)
        {
            r.wallTarget = r.wallLevel;
        }
        final Nation n = state.nation(outpost.nation);
        if (n != null)
        {
            Factions.record(n, day, FactionEvent.OUTPOST_ABANDONED, outpost.name, reason);
        }
        post(new Change("abandoned", outpost.id, outpost.nation, null, reason, 0, day));
        return true;
    }

    // ------------------------------------------------------------------------------------------------ 9.4 charter

    /**
     * 9.4 "a connected road": for an AI faction a finished faction road from the outpost, over the faction's finished
     * roads, to one of its standing non-outpost settlements; for a player faction not cut off (player factions build no
     * roads yet, Q-F13).
     */
    public static boolean connected(final WorldState state, final Nation n, final Settlement outpost, final long day)
    {
        if (!n.isAi())
        {
            return !outpost.cutOff;
        }
        final Set<String> seen = new HashSet<>();
        final ArrayDeque<String> todo = new ArrayDeque<>();
        seen.add(outpost.id);
        todo.add(outpost.id);
        while (!todo.isEmpty())
        {
            final String at = todo.poll();
            for (final FactionRoad road : n.roads)
            {
                if (!road.open(day) || !(at.equals(road.a) || at.equals(road.b)))
                {
                    continue;
                }
                final String next = at.equals(road.a) ? road.b : road.a;
                if (!seen.add(next))
                {
                    continue;
                }
                final Settlement s = state.settlement(next);
                if (s == null || s.state == SettlementState.RUIN || !n.id.equals(s.nation))
                {
                    continue;
                }
                if (!Outposts.isOutpost(s))
                {
                    return true;
                }
                todo.add(next);
            }
        }
        return false;
    }

    /**
     * Why the outpost cannot be chartered today, or null when it can (the funds are checked by the caller: an AI wants
     * {@code charterFunds} x the cost, 11.4): off, ruin, real (part 2), road, days.
     */
    public static String charterBlock(final WorldState state, final Nation n, final Settlement outpost, final long day)
    {
        final OutpostRecord r = Outposts.record(state, outpost);
        if (!Outposts.settings.enabled() || !settings.charter() || n == null || n.ended() || r == null || !n.id.equals(outpost.nation))
        {
            return "off";
        }
        if (outpost.state == SettlementState.RUIN)
        {
            return "ruin";
        }
        if (real(outpost))
        {
            return "real";
        }
        if (!connected(state, n, outpost, day))
        {
            return "road";
        }
        return day - r.heldSince >= Math.max(0, settings.charterDays()) ? null : "days";
    }

    /** 9.4 cost: {@code charterEmeralds}. */
    public static double charterCost()
    {
        return Math.max(0, settings.charterEmeralds());
    }

    /**
     * 9.4 for an outpost without a real colony: pays the cost from the faction's treasury (Category.OUTPOST) and makes it
     * a settlement: kind and role cleared (the ministries give it a role), tier Hamlet; the record is kept with the
     * charter day ({@link Outposts#chartered}) and the day is in the faction's history. Returns false (nothing paid) when {@link #charterBlock} refuses or the treasury
     * holds less than the cost.
     */
    public static boolean charter(final WorldState state, final Nation n, final Settlement outpost, final long day)
    {
        if (charterBlock(state, n, outpost, day) != null)
        {
            return false;
        }
        final double cost = charterCost();
        if (Treasury.funds(state, n, day) + 1e-9 < cost)
        {
            return false;
        }
        final double paid = cost > 0 ? Treasury.spend(state, n, cost, day, Category.OUTPOST) : 0;
        // The record stays for history and the wall (9.4): the wall keeps its level and its term in the settlement's
        // defense, rated from now on with the settlement's own morale, readiness 1 and the guards of its buildings; a
        // level being raised is dropped.
        final OutpostRecord r = Outposts.record(state, outpost);
        r.charteredDay = day;
        r.wallTarget = Math.min(r.wallTarget, r.wallLevel);
        r.wallStop = null;
        r.morale = -1;
        r.readiness = -1;
        r.guards = -1;
        r.realHuts = -1;
        outpost.kind = null;
        outpost.role = null;
        Pressure.invalidate();
        Factions.record(n, day, FactionEvent.OUTPOST_CHARTERED, outpost.name, null);
        post(new Change("chartered", outpost.id, n.id, n.id, null, MathUtil.round2(paid), day));
        return true;
    }

    /**
     * 11.4 last line: on an AI faction's council day, the first of its outposts (by id) whose charter conditions hold is
     * chartered when the faction has {@code charterFunds} x the cost. Returns the chartered outpost, or null.
     */
    public static Settlement aiCharter(final WorldState state, final OutpostRulesDef rules, final Nation n, final long day)
    {
        if (n == null || !n.isAi() || n.ended() || Treasury.funds(state, n, day) + 1e-9 < Math.max(1, rules.fate.charterFunds) * charterCost())
        {
            return null;
        }
        final List<Settlement> mine = new ArrayList<>(Outposts.outposts(state, n));
        mine.sort(java.util.Comparator.comparing(s -> s.id));
        for (final Settlement s : mine)
        {
            if (charter(state, n, s, day))
            {
                return s;
            }
        }
        return null;
    }
}
