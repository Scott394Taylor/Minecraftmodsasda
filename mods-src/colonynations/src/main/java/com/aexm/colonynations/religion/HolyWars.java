package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.CasusBelliDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Religion Phase 5a part 2 (spec 07 sections 4.4 and 5; docs/religion/design.md sections 8.3 and 21.1): the casus belli
 * {@code holy_war}. Pure Java (unit-tested in {@code HolyWarTest}).
 * <p>
 * A faction holds it against another only when all of these hold (never by religion alone, spec section 5):
 * <ol>
 *   <li>its state religion and government have a {@code holyWar} row in the tradition data (documented in the period:
 *       Latin Christian monarchy, merchant republic, ecclesiastical principality and military order state; the Sultanate
 *       of Islam; each row cites its basis);</li>
 *   <li>the two have a relation and the target's state religion is known and differs (D-R41: one rule for every row; the
 *       game has one Islam tradition, so the Sultanate's wars on a Shi'a rival, F242, cannot be shown);</li>
 *   <li>a row that needs {@code spiritual_seat} (the Sultanate: a chief mufti's ruling, F237, F242, F243) has the
 *       Spiritual council seat filled;</li>
 *   <li>a religious incident between the two in the last {@link FaithRelations#INCIDENT_MEMORY} days, or co-religionists
 *       (at least {@link #CO_RELIGIONISTS} of a settlement's people) in a settlement the target holds.</li>
 * </ol>
 * The grievance lasts while the grounds hold (renewed each day as {@link Wars#addGrievance} renews one) and is removed the day
 * they lapse, and from every faction while the switch or the module is off. It raises war desire only like any other
 * casus belli in {@code Wars.plan}; AI war on players stays behind {@code government.war.againstPlayers}.
 */
public final class HolyWars
{
    public static final String CB = "holy_war";
    /** Design 8.3: co-religionists under the target's rule count from this share of one settlement's people. */
    public static final double CO_RELIGIONISTS = 0.30;
    /** {@code holyWar} row need: the Spiritual council seat filled (a ruling). */
    public static final String SPIRITUAL_SEAT = "spiritual_seat";

    public enum Grounds
    {
        INCIDENT,
        CO_RELIGIONISTS;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A holy war granted today that the holder did not hold yesterday. */
    public record Grant(String holder, String target, Grounds grounds)
    {
    }

    public record Settings(boolean enabled)
    {
        public static Settings defaults()
        {
            return new Settings(true);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    private HolyWars()
    {
    }

    public static void reset()
    {
        settings = Settings.defaults();
    }

    /** The {@code holyWar} row for {@code n}'s state religion and government, or null. */
    public static TraditionDef.HolyWarRow row(final Content content, final Nation n, final ReligionRecord.State st)
    {
        if (n == null || st == null || st.religion == null || n.government == null)
        {
            return null;
        }
        final TraditionDef t = content.traditions.get(st.religion);
        return t == null ? null : t.holyWar.get(n.government);
    }

    /**
     * An AI faction's Spiritual seat is filled when a councillor is named for it (design 21.1). AI councils name one for
     * every ministry ({@code Governments.setUp}) and do not wait for the Town Hall level that opens a player's seat (an AI
     * capital counts at most level 4, the seat opens at 5), so for AI factions this holds unless the name list is empty.
     */
    public static boolean aiSeat(final Nation n)
    {
        return n != null && n.gov != null && n.gov.council.get(Council.SPIRITUAL) != null;
    }

    /** Whether {@code holder} may hold {@code holy_war} against {@code target} today, and on which grounds (null: may not). */
    public static Grounds grounds(final WorldState state, final Content content, final Nation holder, final Nation target,
                                  final Predicate<Nation> seatFilled, final long day)
    {
        return holder == null || target == null ? null
            : grounds(state, content, holder, target, seatFilled, FaithRelations.recentIncident(state, holder.id, target.id, day));
    }

    private static Grounds grounds(final WorldState state, final Content content, final Nation holder, final Nation target,
                                   final Predicate<Nation> seatFilled, final boolean incident)
    {
        if (holder == null || target == null || holder == target || holder.ended() || target.ended() || holder.id.equals(target.id))
        {
            return null;
        }
        final ReligionRecord.State sh = state.religion.state(holder.id);
        final ReligionRecord.State sx = state.religion.state(target.id);
        final TraditionDef.HolyWarRow row = row(content, holder, sh);
        if (row == null || sx == null || sx.religion == null || sx.religion.equals(sh.religion) || state.relation(holder.id, target.id) == null)
        {
            return null;
        }
        if (SPIRITUAL_SEAT.equals(row.needs) && (seatFilled == null || !seatFilled.test(holder)))
        {
            return null;
        }
        if (incident)
        {
            return Grounds.INCIDENT;
        }
        return coReligionists(state, sh.religion, target) ? Grounds.CO_RELIGIONISTS : null;
    }

    /** Whether a settlement {@code target} holds has at least {@link #CO_RELIGIONISTS} of its people in {@code religion}. */
    public static boolean coReligionists(final WorldState state, final String religion, final Nation target)
    {
        return strongFaiths(state, target).contains(religion);
    }

    /** The traditions followed by at least {@link #CO_RELIGIONISTS} of the people of a settlement {@code target} holds. */
    static Set<String> strongFaiths(final WorldState state, final Nation target)
    {
        final Set<String> out = new HashSet<>();
        if (target == null)
        {
            return out;
        }
        for (final Settlement s : Factions.holdings(state, target))
        {
            final ReligionRecord.Town town = state.religion.towns.get(s.id);
            if (town == null || town.people <= 0)
            {
                continue;
            }
            for (final Map.Entry<String, Integer> e : town.counts.entrySet())
            {
                if ((double) e.getValue() / town.people >= CO_RELIGIONISTS - 1e-9)
                {
                    out.add(e.getKey());
                }
            }
        }
        return out;
    }

    /**
     * One day, after the incidents are rolled: grants or renews {@code holy_war} where the grounds hold and removes it
     * where they do not. {@code on}: whether the Religion module runs today (off, or this switch off: every holy war is
     * removed). Returns the grants new today.
     */
    public static List<Grant> day(final WorldState state, final Content content, final Predicate<Nation> seatFilled, final long day,
                                  final boolean on)
    {
        final CasusBelliDef def = content.casusBelli.get(CB);
        if (!on || !settings.enabled() || def == null)
        {
            state.grievances.removeIf(g -> CB.equals(g.casusBelli));
            return List.of();
        }
        // Once a day: who may hold one (a row, and the seat where the row needs it; a player's seat is read from the council
        // building by the server), each standing faction's state religion, the holy wars held, and the related pairs with
        // a recent incident (by relation key: an incident counts both ways).
        final Map<String, String> faith = new HashMap<>();
        final Set<String> holders = new HashSet<>();
        for (final Nation n : state.nations.values())
        {
            final ReligionRecord.State st = n.ended() ? null : state.religion.state(n.id);
            if (st == null || st.religion == null)
            {
                continue;
            }
            faith.put(n.id, st.religion);
            final TraditionDef.HolyWarRow row = row(content, n, st);
            if (row != null && (!SPIRITUAL_SEAT.equals(row.needs) || seatFilled != null && seatFilled.test(n)))
            {
                holders.add(n.id);
            }
        }
        final Map<String, Map<String, Grievance>> held = new HashMap<>();
        for (final Grievance g : state.grievances)
        {
            if (CB.equals(g.casusBelli))
            {
                held.computeIfAbsent(g.holder, k -> new HashMap<>()).put(g.target, g);
            }
        }
        final Set<String> incidents = new HashSet<>();
        for (final ReligionRecord.Incident i : state.religion.incidents)
        {
            if (day - i.day < FaithRelations.INCIDENT_MEMORY)
            {
                incidents.add(Relation.key(i.a, i.b));
            }
        }
        final Day d = new Day(state, def, day, faith, holders, held);
        for (final Relation r : new ArrayList<>(state.relations.values()))
        {
            final String ra = faith.get(r.a);
            final String rb = faith.get(r.b);
            if (ra == null || rb == null || ra.equals(rb))
            {
                continue;
            }
            final boolean incident = incidents.contains(r.key());
            d.pair(r.a, r.b, ra, incident);
            d.pair(r.b, r.a, rb, incident);
        }
        state.grievances.removeIf(g -> CB.equals(g.casusBelli) && !d.valid.contains(g));
        return d.out;
    }

    /** One day's pass over the related pairs. */
    private static final class Day
    {
        final WorldState state;
        final CasusBelliDef def;
        final long day;
        final Map<String, String> faith;
        final Set<String> holders;
        final Map<String, Map<String, Grievance>> held;
        final Map<String, Set<String>> strong = new HashMap<>();
        final Set<Grievance> valid = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<Grant> out = new ArrayList<>();

        Day(final WorldState state, final CasusBelliDef def, final long day, final Map<String, String> faith, final Set<String> holders,
            final Map<String, Map<String, Grievance>> held)
        {
            this.state = state;
            this.def = def;
            this.day = day;
            this.faith = faith;
            this.holders = holders;
            this.held = held;
        }

        void pair(final String h, final String t, final String religion, final boolean incident)
        {
            if (!holders.contains(h))
            {
                return;
            }
            final Grounds g = incident ? Grounds.INCIDENT
                : strong.computeIfAbsent(t, k -> strongFaiths(state, state.nation(k))).contains(religion) ? Grounds.CO_RELIGIONISTS : null;
            if (g == null)
            {
                return;
            }
            final Map<String, Grievance> mine = held.get(h);
            Grievance x = mine == null ? null : mine.get(t);
            if (x == null)
            {
                // As Wars.addGrievance, which searches every grievance first; none is held for this pair.
                x = new Grievance(h, t, CB, day, day + def.days);
                state.grievances.add(x);
                out.add(new Grant(h, t, g));
            }
            else
            {
                // Renewed as Wars.addGrievance would.
                if (x.until < day)
                {
                    out.add(new Grant(h, t, g));
                }
                x.day = day;
                x.until = Math.max(x.until, day + def.days);
            }
            valid.add(x);
        }
    }

    /** The holy wars {@code faction} holds or faces today (for the command). */
    public static List<Grievance> of(final WorldState state, final String faction, final long day)
    {
        final List<Grievance> out = new ArrayList<>();
        for (final Grievance g : state.grievances)
        {
            if (CB.equals(g.casusBelli) && g.until >= day && (faction == null || faction.equals(g.holder) || faction.equals(g.target)))
            {
                out.add(g);
            }
        }
        return out;
    }
}
