package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.nation.Names;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Predicate;

/**
 * Free Cities (spec 10 section 4.2; docs/overhaul/design.md 4.2 and 4.3): a settlement whose Allegiance reaches 0 leaves
 * its faction as a minor faction, and later joins the faction pressing hardest on it. Pure: the server hands a REAL
 * colony to the new owner's FakePlayer and posts the faction changes.
 */
public final class FreeCities
{
    /**
     * Governments a Free City may take when no {@code minor_factions/} templates are loaded (design 9.1): the ones that
     * fit a single independent polity. With templates (Phase 6) {@link MinorFactions#governments} decides.
     */
    public static final List<String> GOVERNMENTS = List.of("mining_free_town", "clan_chiefdom", "holy_lordship");
    /** The join rule (design 4.2): the top pressure must be at least 1.5 x the next and above 10. */
    public static final double JOIN_RATIO = 1.5;
    public static final double JOIN_MIN = 10;
    private static final long SALT = 0x46524545_43495459L;
    /**
     * Whether a player's faction's settlement is held by the faction's FakePlayer, not by the player's own account (design
     * 4.2, Q-V4): only those may become Free Cities with {@code playerFreeCities}. The server reads the colony's owner
     * ({@code OrderService}); without it a simulated town counts (it has no MineColonies owner) and a REAL one does not.
     */
    public static volatile Predicate<Settlement> factionHeld = FreeCities::simulated;

    private FreeCities()
    {
    }

    /**
     * May {@code s} become a Free City at Allegiance 0? An AI faction's settlement that is not its capital (the capital
     * is floored at 30 anyway) and not an outpost; a player's faction's settlement only with {@code playerFreeCities} and
     * only when it is not one of the player's own colonies ({@link #factionHeld}; Q-V4); never a minor
     * faction's own town; only ABSTRACT or REAL (not while its colony is being pasted).
     */
    public static boolean mayBreakAway(final WorldState state, final Settlement s, final Allegiance.Settings set)
    {
        final Nation n = s == null || s.nation == null ? null : state.nation(s.nation);
        if (n == null || n.ended() || n.minor || s.id.equals(n.capital) || com.aexm.colonynations.outpost.Outposts.isOutpost(s))
        {
            return false;
        }
        if (s.state != SettlementState.ABSTRACT && s.state != SettlementState.REAL)
        {
            return false;
        }
        return n.isAi() || set.playerFreeCities() && factionHeld.test(s);
    }

    /** The default {@link #factionHeld}: a simulated town has no MineColonies owner. */
    public static boolean simulated(final Settlement s)
    {
        return s.state == SettlementState.ABSTRACT;
    }

    /**
     * {@code s} leaves its faction as a Free City: a new minor AI faction (culture of its old faction, government from
     * {@link #GOVERNMENTS}, its leader, met by everyone who knew the old faction), the settlement moved into it with its
     * people, buildings and stock, Allegiance 60, a {@link MinorRecord}. History {@code free_city} for the old faction.
     * Returns the new faction.
     */
    public static Nation form(final WorldState state, final Content content, final Settlement s, final long day, final long overhaulDay,
                              final List<Factions.Change> changes)
    {
        final Nation from = state.nation(s.nation);
        final SplittableRandom rng = new SplittableRandom(Rng.mix(SALT ^ s.id.hashCode() * 31L ^ overhaulDay));
        final Nation n = new Nation();
        n.id = state.newId("n");
        n.kind = NationKind.AI;
        n.minor = true;
        n.culture = from.culture;
        n.name = s.name;
        final CultureDef culture = from.culture == null ? null : content.cultures.get(from.culture);
        final NameList names = culture == null || culture.names == null ? null : content.nameLists.get(culture.names);
        n.personalities = culture != null ? Founding.twoPersonalities(content, culture, rng) : new ArrayList<>(from.personalities);
        n.capital = s.id;
        n.leaderName = s.leaderName != null ? s.leaderName : names == null ? null : Names.leader(names, rng);
        n.leaderSeed = rng.nextLong();
        n.foundedDay = day;
        n.lastDecisionDay = day;
        final long govSeed = rng.nextLong();
        n.government = government(content, rng, from.government);
        final GovernmentDef def = n.government == null ? null : content.governments.get(n.government);
        final String form = Governments.nameForm(def, govSeed);
        if (form != null)
        {
            n.nameForm = form;
        }
        if (n.government != null)
        {
            Governments.setUp(n, content, culture, s.climate, names, govSeed, day, true);
        }
        state.nations.put(n.id, n);
        Factions.record(n, day, FactionEvent.FOUNDED, n.name, null);
        changes.add(new Factions.Change(Factions.Type.FOUNDED, n.id, null, null));
        Factions.moveSettlement(state, from, n, s.id, day, changes);
        Factions.record(from, day, FactionEvent.FREE_CITY, s.name, n.name);
        Factions.refreshLords(state, from);
        s.playerOwned = false;
        s.ownerUuid = null;
        n.color = Factions.colorAvoiding(state, n);
        // Whoever knew the old faction hears of the new one, and it knows them (design 4.3).
        final Set<String> known = new LinkedHashSet<>(from.knownBy);
        known.add(from.id);
        for (final String id : known)
        {
            final Nation other = state.nation(id);
            if (other == null || other == n || other.ended())
            {
                continue;
            }
            com.aexm.colonynations.diplomacy.Diplomacy.meet(state, content, n, other, day);
        }
        // Players who had heard of the old faction hear of the Free City (as heard of, not met).
        for (final String who : List.copyOf(from.insight.keySet()))
        {
            if (com.aexm.colonynations.diplomacy.Diplomacy.knows(from, who))
            {
                com.aexm.colonynations.diplomacy.Diplomacy.learn(n, who, com.aexm.colonynations.diplomacy.Diplomacy.HEARD);
            }
        }
        state.overhaul.minors.put(n.id, new MinorRecord(n.id, s.id, from.id, overhaulDay));
        final OrderRecord rec = state.overhaul.orders.computeIfAbsent(s.id, k -> new OrderRecord());
        rec.allegiance = Allegiance.START_FREE_CITY;
        // Public Order (design 5.3, D-V44): the new authority starts at order 0.
        rec.order = 0;
        rec.po = 0;
        rec.captured = -1;
        rec.target = -1;
        return n;
    }

    /**
     * One of the minor faction governments the content has ({@link MinorFactions#governments}: the {@code minor_factions/}
     * templates since Phase 6, so Polis and Merchant Republic too; {@link #GOVERNMENTS} without templates), else the old
     * faction's.
     */
    static String government(final Content content, final SplittableRandom rng, final String fallback)
    {
        final List<String> have = new ArrayList<>();
        for (final String g : MinorFactions.governments(content))
        {
            if (content.governments.containsKey(g))
            {
                have.add(g);
            }
        }
        return have.isEmpty() ? fallback : have.get(rng.nextInt(have.size()));
    }

    /** What the join rule did today. */
    public enum Join
    {
        /** The record no longer describes a standing Free City (dropped). */
        GONE,
        WAITING,
        JOINED
    }

    /**
     * The join rule for one Free City (design 4.2): the faction pressing hardest ({@link Allegiance#pressureByFaction})
     * is the candidate when its pressure is above 10 and at least 1.5 x the next faction's; after {@code joinDays} days
     * in a row the city joins it, if it is an AI faction (a player's faction never gains a town this way, D-V41). The
     * minor faction then ends ({@code Factions.checkCapitals}). Each overhaul day counts once ({@code MinorRecord.countedDay}),
     * so running a day again changes nothing.
     */
    public static Join joinDay(final WorldState state, final MinorRecord rec, final Allegiance.Settings set, final long day,
                               final long overhaulDay, final List<Factions.Change> changes)
    {
        final Nation m = state.nation(rec.nation);
        final Settlement s = state.settlement(rec.settlement);
        if (m == null || m.ended() || s == null || s.state == SettlementState.RUIN || !m.id.equals(s.nation))
        {
            return Join.GONE;
        }
        if (rec.countedDay == overhaulDay || MinorRecord.WORLD.equals(rec.origin))
        {
            // A minor faction placed at world generation keeps its independence; only conquest takes its town (design 9.5).
            return Join.WAITING;
        }
        rec.countedDay = overhaulDay;
        final String cand = candidate(state, s);
        if (cand == null || !cand.equals(rec.joinCandidate))
        {
            rec.joinCandidate = cand;
            rec.joinDays = cand == null ? 0 : 1;
        }
        else
        {
            rec.joinDays++;
        }
        final Nation to = cand == null ? null : state.nation(cand);
        if (to == null || !to.isAi() || rec.joinDays < set.joinDays()
            || s.state != SettlementState.ABSTRACT && s.state != SettlementState.REAL)
        {
            return Join.WAITING;
        }
        Factions.moveSettlement(state, m, to, s.id, day, changes);
        changes.addAll(Factions.checkCapitals(state, day));
        final OrderRecord o = state.overhaul.orders.computeIfAbsent(s.id, k -> new OrderRecord());
        o.allegiance = Allegiance.START;
        o.target = -1;
        return Join.JOINED;
    }

    /** The join candidate of {@code s} today, or null. Only living factions that are not minor count. */
    public static String candidate(final WorldState state, final Settlement s)
    {
        String best = null;
        double top = 0;
        double next = 0;
        for (final Map.Entry<String, Double> e : Allegiance.pressureByFaction(state, s).entrySet())
        {
            final Nation f = state.nation(e.getKey());
            if (f == null || f.ended() || f.minor)
            {
                continue;
            }
            final double v = e.getValue();
            if (v > top)
            {
                next = top;
                top = v;
                best = f.id;
            }
            else if (v > next)
            {
                next = v;
            }
        }
        return best != null && top > JOIN_MIN && top >= JOIN_RATIO * next ? best : null;
    }
}
