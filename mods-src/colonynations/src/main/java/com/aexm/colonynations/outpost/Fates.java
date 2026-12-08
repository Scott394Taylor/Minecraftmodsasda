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
import com.aexm.colonynations.war.War;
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
 * Part 1 covers outposts without a real colony (simulated, never materialized). Part 2 adds outposts with a real
 * MineColonies colony (state REAL): the records move here, and the server ({@code core/OutpostFates}) hands the colony
 * over (owner, ranks) or empties it (citizens home, ruins or removal) when it drains the {@link Change}s. Real colonies
 * pass only while {@link Settings#realColonies} is on (the server turns it on); a colony being pasted (MATERIALIZING)
 * never changes hands. A player's faction takes only real outposts; an AI takes a player's outpost only with
 * {@link Settings#aiTakesPlayers} (D-O97). Part 3 (D-O99) charters real outposts too (the server lifts the colony's cap
 * when it drains the change) and gives a player's faction its own charter and abandon buttons
 * ({@link #playerCharterBlock}, {@link #completeCharter}, {@link #playerAbandonBlock}).
 */
public final class Fates
{
    private Fates()
    {
    }

    /**
     * Server config section {@code outposts} (design 16): {@code capture}, {@code charter}, {@code charterDays},
     * {@code charterEmeralds}, {@code aiCapturesPlayerOutposts} ({@code aiTakesPlayers}), {@code playerSurrender}; and
     * {@code realColonies}, true only where a server can hand a real colony over (not a config key).
     */
    public record Settings(boolean capture, boolean charter, int charterDays, double charterEmeralds, boolean aiTakesPlayers,
                           boolean playerSurrender, boolean realColonies)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 10, 100, true, false, false);
        }

        public Settings withRealColonies(final boolean on)
        {
            return new Settings(capture, charter, charterDays, charterEmeralds, aiTakesPlayers, playerSurrender, on);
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

    private static final List<Factions.Change> FACTION_PENDING = new ArrayList<>();

    /** Faction changes of transfers made inside the war rules (part 2), for the server to post (events, capitals). */
    public static List<Factions.Change> drainFactions()
    {
        synchronized (FACTION_PENDING)
        {
            final List<Factions.Change> out = new ArrayList<>(FACTION_PENDING);
            FACTION_PENDING.clear();
            return out;
        }
    }

    /** True when the outpost has a real colony (or one being pasted). */
    public static boolean real(final Settlement s)
    {
        return s != null && (s.state == SettlementState.REAL || s.state == SettlementState.MATERIALIZING || s.colonyId >= 0);
    }

    // ------------------------------------------------------------------------------------------------ 9.1 capture

    /**
     * Phase 5b (design 9.1, 12.1, D-O22): whether the captor's government form allows outposts ({@code allowsOutposts});
     * a capture by one that does not only occupies. {@code OutpostService.applySettings} sets it from the content each
     * tick; pure tests and soaks keep "every government" unless they set it. Reset by {@code NationsService.clear}.
     */
    public static volatile java.util.function.Predicate<Nation> formAllows = n -> true;

    /** The predicate for {@code content}: the captor's form ({@code Content.outpostForm}) allows outposts. */
    public static java.util.function.Predicate<Nation> formAllows(final com.aexm.colonynations.data.Content content)
    {
        return n -> content == null || content.outpostForm(n.government).allowsOutposts;
    }

    /**
     * "If the captor's government allows outposts" (9.1): the captor's outpost form allows them ({@link #formAllows},
     * Phase 5b; every shipped form does, D-O22), the module and the {@code capture} switch are on, a standing captor and a
     * standing outpost; a real colony only while {@code realColonies} is on and never while it is
     * being pasted; a player's faction only a real one (it holds no simulated settlements); an AI a player's outpost only
     * with {@code aiTakesPlayers} (D-O97).
     */
    public static boolean mayTake(final Settlement outpost, final Nation captor)
    {
        if (!Outposts.settings.enabled() || !settings.capture() || captor == null || captor.ended() || !Outposts.isOutpost(outpost)
            || outpost.state == SettlementState.RUIN || outpost.state == SettlementState.MATERIALIZING || !formAllows.test(captor))
        {
            return false;
        }
        final boolean real = real(outpost);
        if (real && !settings.realColonies() || !captor.isAi() && !real)
        {
            return false;
        }
        return !(outpost.playerOwned && captor.isAi() && !settings.aiTakesPlayers());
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

    /** {@link #transfer} whose faction changes wait in {@link #drainFactions()} (for callers inside the war rules). */
    public static void transfer(final WorldState state, final Content content, final Settlement outpost, final Nation from, final Nation to,
                                final String how, final long day)
    {
        final List<Factions.Change> changes = new ArrayList<>();
        transfer(state, content, outpost, from, to, how, day, changes);
        synchronized (FACTION_PENDING)
        {
            FACTION_PENDING.addAll(changes);
        }
    }

    /**
     * 9.1, a player's faction against an AI outpost: after {@code captor} held the Town Hall area of {@code s} and the war
     * counted the capture ({@code Sieges.captured}: +15 for its side), the outpost changes hands instead of staying
     * occupied. False (it stays occupied) when {@link #mayTake} refuses or it is the loser's last settlement.
     */
    public static boolean capturedInWar(final WorldState state, final Content content, final War w, final Nation captor, final Nation loser,
                                        final Settlement s, final long day)
    {
        if (w == null || !mayTake(s, captor) || loser == null || !loser.id.equals(s.nation) || Factions.holdings(state, loser).size() <= 1)
        {
            return false;
        }
        w.heldBy(captor.id).remove(s.id);
        transfer(state, content, s, loser, captor, "captured", day);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ 9.2 surrender

    /**
     * 9.2: an outpost whose garrison morale was below the supply rule's {@code lowMorale} on {@code surrenderDays} days in a
     * row; a player's faction's outpost only with {@code playerSurrender} (D-O16).
     */
    public static boolean givesUp(final OutpostRulesDef rules, final Nation owner, final OutpostRecord r)
    {
        return owner != null && (owner.isAi() || settings.playerSurrender()) && r != null && r.lowMoraleDays >= Math.max(1, rules.fate.surrenderDays);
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

    /** 9.2 surrender to {@code captor}: a {@link #transfer} with how "surrendered". */
    public static void surrender(final WorldState state, final Content content, final Settlement outpost, final Nation owner, final Nation captor,
                                 final long day, final List<Factions.Change> changes)
    {
        transfer(state, content, outpost, owner, captor, "surrendered", day, changes);
    }

    /**
     * 9.1 "Transfer" outside a peace (a surrender, a player's capture of an AI outpost, an AI's won siege of a player's
     * outpost): the faction record moves with {@code Factions.moveSettlement}, the loser gets the {@code settlement_lost}
     * casus belli, the settlement is a player's colony exactly when its new faction is a player's (owner: that faction's
     * Sovereign), and the record is
     * {@link #taken}. An outpost that was its faction's capital passes the capital on as a cession does
     * ({@code Factions.checkCapitals}, agreed with the Capitals thread). A real colony is handed over by the server when it
     * drains the change. The caller checks {@link #mayTake} and posts {@code changes}.
     */
    public static void transfer(final WorldState state, final Content content, final Settlement outpost, final Nation from, final Nation to,
                                final String how, final long day, final List<Factions.Change> changes)
    {
        Factions.moveSettlement(state, from, to, outpost.id, day, changes);
        changes.addAll(Factions.checkCapitals(state, day));
        lost(state, content, from.id, to.id, day);
        outpost.playerOwned = !to.isAi();
        // A player's faction holds it through its Sovereign (as Factions.ensureDefaults sets for its colonies).
        outpost.ownerUuid = to.isAi() ? null : to.ownerUuid;
        taken(state, outpost, from.id, how, day);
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
     * 9.3 (Phase 5b part 3, D-O109): an outpost without a real colony whose people fell below the simulation's
     * {@code ABANDON_POPULATION} (2), for example after a siege took one of its last two; the economy leaves it standing
     * while the module runs so that it is abandoned here, with its people and stores sent home.
     */
    public static boolean depopulated(final Settlement outpost)
    {
        return outpost != null && !real(outpost) && outpost.state != SettlementState.RUIN
            && outpost.population < com.aexm.colonynations.sim.EconomyRules.ABANDON_POPULATION;
    }

    /**
     * Where an abandoned outpost's people go (9.3): its parent while that is a standing non-outpost settlement of the same
     * faction, else the owner's nearest standing non-outpost settlement; null when there is none.
     */
    public static Settlement home(final WorldState state, final Settlement outpost)
    {
        final OutpostRecord r = Outposts.record(state, outpost);
        final Settlement home = r == null || r.parent == null ? null : state.settlement(r.parent);
        if (home == null || home.state == SettlementState.RUIN || Outposts.isOutpost(home) || outpost.nation == null || !outpost.nation.equals(home.nation))
        {
            return Outposts.nearestParent(state, outpost);
        }
        return home;
    }

    /**
     * 9.3: the settlement becomes a RUIN and leaves the per-faction count; the record stays (state RUIN) and a wall level
     * being raised is dropped. Without a real colony its people and stores go home ({@link #home}; with none they stay in
     * the ruin). A real colony's citizens are moved by the server when it drains the change ({@code abandonMode} RUINS or
     * REMOVE, part 2). {@code reason}: abandoned, surrendered (nobody to take it), unpaid, depopulated, promise (spec 10 Phase 5 part 2b). Returns false when it is no
     * outpost, already a ruin, or a colony being pasted.
     */
    public static boolean abandon(final WorldState state, final Settlement outpost, final String reason, final long day)
    {
        if (!Outposts.isOutpost(outpost) || outpost.state == SettlementState.RUIN || outpost.state == SettlementState.MATERIALIZING)
        {
            return false;
        }
        final OutpostRecord r = Outposts.record(state, outpost);
        final Settlement home = real(outpost) ? null : home(state, outpost);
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
     * {@code charterFunds} x the cost, 11.4; a player pays in emerald items, {@link #playerCharterBlock}): off, ruin,
     * materializing (its colony is being pasted), real (a real colony while {@code realColonies} is off: pure tests and
     * soaks), road, days.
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
        if (outpost.state == SettlementState.MATERIALIZING)
        {
            return "materializing";
        }
        if (real(outpost) && !settings.realColonies())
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

    /** 9.4 cost in emerald items for a player's faction (players hold no abstract emeralds; as the founding fee, D-O25). */
    public static int charterItems()
    {
        return Outposts.emeraldItems(charterCost());
    }

    /**
     * 9.4 for an AI faction (or a pure test): pays the cost from the faction's treasury (Category.OUTPOST) and makes the
     * outpost a settlement ({@link #completeCharter}). Returns false (nothing paid) when {@link #charterBlock} refuses or the
     * treasury holds less than the cost.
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
        return completeCharter(state, n, outpost, day, paid);
    }

    /**
     * Part 3 (D-O99): why this player cannot charter the outpost now, or null when they can: off (module or charter off,
     * an AI faction, not the faction's outpost), rank (only the Sovereign or a Lord, as for the founding, 3.5), then
     * {@link #charterBlock} (ruin, materializing, real, road, days), then emeralds (fewer than {@link #charterItems} in
     * {@code emeraldItems}, what the player carries).
     */
    public static String playerCharterBlock(final WorldState state, final Nation n, final String uuid, final Settlement outpost, final long day,
                                            final int emeraldItems)
    {
        if (n == null || n.isAi() || outpost == null || !n.id.equals(outpost.nation))
        {
            return "off";
        }
        if (!Outposts.mayCharter(n, uuid))
        {
            return "rank";
        }
        final String block = charterBlock(state, n, outpost, day);
        if (block != null)
        {
            return block;
        }
        return emeraldItems >= charterItems() ? null : "emeralds";
    }

    /**
     * 9.4 once the cost is paid ({@code paid}: abstract emeralds from an AI treasury, or a player's emerald items taken by
     * the server): kind and role cleared (the ministries give an AI settlement a role), tier Hamlet; the record is kept with
     * the charter day ({@link Outposts#chartered}) and the day is in the faction's history. A real colony's cap is lifted
     * by the server when it drains the change ({@code core/OutpostFates}). Returns false (nothing changed) when
     * {@link #charterBlock} refuses.
     */
    public static boolean completeCharter(final WorldState state, final Nation n, final Settlement outpost, final long day, final double paid)
    {
        if (charterBlock(state, n, outpost, day) != null)
        {
            return false;
        }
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
        post(new Change("chartered", outpost.id, n.id, n.id, null, MathUtil.round2(Math.max(0, paid)), day));
        return true;
    }

    /**
     * Part 3 (D-O99, 9.3 "the owner can abandon an outpost (Government page)"): why this player cannot abandon the outpost
     * now, or null when they can: off (module off, an AI faction, not the faction's outpost), rank (only the Sovereign or
     * a Lord), ruin, materializing (its colony is being pasted), no_home (no standing non-outpost settlement of the
     * faction to take its people in, {@link #home}; nobody is left behind).
     */
    public static String playerAbandonBlock(final WorldState state, final Nation n, final String uuid, final Settlement outpost)
    {
        if (!Outposts.settings.enabled() || n == null || n.isAi() || n.ended() || !Outposts.isOutpost(outpost) || !n.id.equals(outpost.nation))
        {
            return "off";
        }
        if (!Outposts.mayCharter(n, uuid))
        {
            return "rank";
        }
        if (outpost.state == SettlementState.RUIN)
        {
            return "ruin";
        }
        if (outpost.state == SettlementState.MATERIALIZING)
        {
            return "materializing";
        }
        return home(state, outpost) == null ? "no_home" : null;
    }

    // ------------------------------------------------------------------------------------------------ the dawn

    /** Factions owning chunks near an outpost, with their chunk counts (the server: {@code OutpostService.nearChunks}). */
    @FunctionalInterface
    public interface Near
    {
        Map<String, Integer> of(Settlement outpost, int radius);
    }

    /**
     * Design 9.2: factions owning territory within {@code radius} chunks of the outpost's chunk (Euclidean circle, centre
     * included), with their chunk counts; the outpost's own faction is left out.
     */
    public static Map<String, Integer> chunksNear(final Supply.Owners owners, final Settlement s, final int radius)
    {
        final Map<String, Integer> out = new java.util.TreeMap<>();
        final int cx = s.x >> 4;
        final int cz = s.z >> 4;
        for (int dx = -radius; dx <= radius; dx++)
        {
            for (int dz = -radius; dz <= radius; dz++)
            {
                if (dx * dx + dz * dz > radius * radius)
                {
                    continue;
                }
                final String owner = owners.at(cx + dx, cz + dz);
                if (owner != null && !owner.equals(s.nation))
                {
                    out.merge(owner, 1, Integer::sum);
                }
            }
        }
        return out;
    }

    /**
     * One dawn of fates (Phase 5a, design 9.2, 9.3, 11.4), after supply, as the server runs it ({@code OutpostService.fateDay})
     * and the soak does: a {@link #depopulated} outpost is abandoned ("depopulated", Phase 5b part 3); an AI outpost unpaid
     * for {@code abandonUnpaidDays} is abandoned ("unpaid"); a garrison that
     * {@link #givesUp} surrenders to {@link #surrenderTo} when its owner keeps another settlement, else the outpost is
     * abandoned ("surrendered"); when an outpost became a ruin, {@code Factions.checkCapitals}; then every AI faction on
     * its council day runs {@link #aiCharter}. {@code post} receives each surrender's faction changes and the capital
     * check's at once, in that order. Returns true when an outpost became a ruin.
     */
    public static boolean dawn(final WorldState state, final Content content, final Near near, final long day,
                               final java.util.function.Consumer<List<Factions.Change>> post)
    {
        final OutpostRulesDef rules = content.outpostRules();
        boolean ruined = false;
        for (final Settlement s : new ArrayList<>(state.settlements.values()))
        {
            if (!Outposts.isOutpost(s) || s.state == SettlementState.RUIN || s.state == SettlementState.MATERIALIZING)
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(state, s);
            final Nation n = state.nation(s.nation);
            // unpaid: AI factions only; givesUp: a player's faction only with playerSurrender.
            if (r == null || n == null || n.ended())
            {
                continue;
            }
            if (depopulated(s))
            {
                ruined |= abandon(state, s, "depopulated", day);
            }
            else if (unpaid(rules, n, r))
            {
                ruined |= abandon(state, s, "unpaid", day);
            }
            else if (givesUp(rules, n, r))
            {
                final Nation captor = surrenderTo(state, s, n, near.of(s, rules.fate.surrenderChunks));
                if (captor != null && Factions.holdings(state, n).size() > 1)
                {
                    final List<Factions.Change> changes = new ArrayList<>();
                    surrender(state, content, s, n, captor, day, changes);
                    post.accept(changes);
                }
                else
                {
                    ruined |= abandon(state, s, "surrendered", day);
                }
            }
        }
        if (ruined)
        {
            // An outpost that was its faction's capital (D-O19) passes the capital on (spec 08 section 1.3).
            post.accept(Factions.checkCapitals(state, day));
        }
        for (final Nation n : new ArrayList<>(state.nations.values()))
        {
            if (n.isAi() && !n.ended() && com.aexm.colonynations.government.Ministries.councilDay(n, day))
            {
                aiCharter(state, rules, n, day);
            }
        }
        return ruined;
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
