package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 5b part 3 (roadmap row 5b; docs/religion/soak-report.md): 200 days of the whole daily run (state
 * religions, customs, spread across borders, missions and congregations, pilgrimages, relations and incidents, the
 * Jarldom's conversion) for 10 factions of 9 governments with 3 towns each, all modules at their defaults. Prints the
 * report's numbers (composition changes, missions, congregations, incidents, pilgrimages, state-religion changes, cost a
 * day) and checks what must hold whatever the dice: people are conserved, devotion and shares stay in range, ethnic
 * traditions never send anyone, and the day stays cheap.
 */
class ReligionSoakTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 1000;
    private static final int DAYS = 200;
    /** West to east, so Latin, Norse, Islamic and the ethnic traditions border each other (design 7.1 contact). */
    private static final String[] GOVERNMENTS = {"jarldom", "monarchy", "military_order_state", "sultanate", "polis", "mining_free_town",
        "pharaonic_throne", "shogunate", "sapa_empire", "holy_lordship"};

    @AfterEach
    void reset()
    {
        Religion.reset();
    }

    private static Nation faction(final WorldState state, final String id, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), id.hashCode(), 0, true);
        n.gov.influence = 200;
        n.treasury.put(Treasury.CURRENCY, 500.0);
        state.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population, final int x, final int temple)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.dimension = "minecraft:overworld";
        s.x = x;
        s.z = 0;
        s.buildings.add(new BuildingRecord("townhall", 1));
        if (temple > 0)
        {
            s.buildings.add(new BuildingRecord(Temples.TYPE, temple));
        }
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        if (n.capital == null)
        {
            n.capital = s.id;
        }
        return s;
    }

    @Test
    void twoHundredDaysWithTenFactions()
    {
        final Map<String, Double> on = soak("all on");
        // The same world with missions off (Missions.settings), to measure what missionaries away cost their senders.
        Missions.settings = Missions.Settings.defaults().withMissions(false);
        final Map<String, Double> off = soak("missions off");
        // Design 18: missionaries away lower their temple's coverage, so the factions that sent missions keep less devotion.
        for (final String sender : List.of("f1", "f3"))
        {
            assertTrue(on.get(sender) < off.get(sender), sender + " devotion with missions " + on.get(sender) + ", without " + off.get(sender));
        }
    }

    /** One 200-day soak; prints its report line and returns each faction's devotion on the last day. */
    private static Map<String, Double> soak(final String label)
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        final List<Nation> factions = new ArrayList<>();
        for (int i = 0; i < GOVERNMENTS.length; i++)
        {
            final Nation n = faction(state, "f" + i, GOVERNMENTS[i]);
            factions.add(n);
            // Capital with a level 4 temple (2 missionary and 1 apostle places), two towns with level 2 temples.
            for (int k = 0; k < 3; k++)
            {
                town(state, n, "f" + i + "_" + k, 40 + 10 * k, i * 360 + k * 110, k == 0 ? 4 : 2);
            }
        }
        // Every faction knows every other (the relations exist), so shared faith, friction and incidents can run.
        for (int i = 0; i < factions.size(); i++)
        {
            for (int j = i + 1; j < factions.size(); j++)
            {
                state.relationOrCreate(factions.get(i).id, factions.get(j).id);
            }
        }
        // Neighbours along the line share a border.
        final java.util.function.BiPredicate<String, String> borders = (a, b) -> Math.abs(index(a) - index(b)) == 1;
        final Religion.Settings set = Religion.Settings.defaults();

        final Map<String, Double> shareStart = new LinkedHashMap<>();
        final Map<String, String> religionStart = new LinkedHashMap<>();
        final Set<String> missions = new HashSet<>();
        final Set<String> congregations = new HashSet<>();
        final Map<String, Integer> incidents = new TreeMap<>();
        final Map<String, Integer> sentBy = new TreeMap<>();
        int converts = 0;
        int departures = 0;
        int changes = 0;
        long total = 0;
        long worst = 0;
        for (int d = 0; d < DAYS; d++)
        {
            final long day = DAY + d;
            state.day = day;
            final long t0 = System.nanoTime();
            final ReligionDay.Result r = ReligionDay.run(state, C, set, Map.of(), null, borders, day);
            final long t = System.nanoTime() - t0;
            if (d >= 10)
            {
                // The first days warm the JIT up; they are not part of the cost.
                total += t;
                worst = Math.max(worst, t);
            }
            assertTrue(r.ran(), "the run did not run on day " + day);
            converts += r.converts();
            departures += r.departures().size();
            changes += r.changes().size();
            for (final ReligionRecord.Incident x : r.incidents())
            {
                incidents.merge(x.kind, 1, Integer::sum);
            }
            for (final ReligionRecord.Mission m : state.religion.missions)
            {
                if (missions.add(m.id))
                {
                    sentBy.merge(m.tradition, 1, Integer::sum);
                }
            }
            state.religion.congregations.forEach(g -> congregations.add(g.id));
            if (d == 0)
            {
                for (final Nation n : factions)
                {
                    final ReligionRecord.State st = state.religion.state(n.id);
                    shareStart.put(n.id, st.share);
                    religionStart.put(n.id, st.religion);
                }
            }
            invariants(state, day);
        }

        final StringBuilder comp = new StringBuilder();
        for (final Nation n : factions)
        {
            final ReligionRecord.State st = state.religion.state(n.id);
            comp.append(String.format(Locale.ROOT, "%n  %s %s: %s %.3f -> %s %.3f, devotion %.1f", n.id, n.government, religionStart.get(n.id),
                shareStart.get(n.id), st.religion, st.share, st.devotion));
            if (st.religion != null && C.traditions.get(st.religion).ethnic())
            {
                assertTrue(!sentBy.containsKey(st.religion), st.religion + " is ethnic but sent missionaries");
            }
        }
        // Opinion terms at the end (design 8.2): a shared-faith pair, a Latin-Islam border, a Latin-Norse border.
        final String relations = String.format(Locale.ROOT, "shared faith f1-f2 %+.1f; friction f2-f3 (Latin, Islam, border) %+.1f; friction f0-f1 (Norse, Latin, border) %+.1f",
            FaithRelations.modifier(state.relation("f1", "f2"), FaithRelations.SHARED_FAITH),
            FaithRelations.modifier(state.relation("f2", "f3"), FaithRelations.FRICTION),
            FaithRelations.modifier(state.relation("f0", "f1"), FaithRelations.FRICTION));
        final double mean = total / 1e6 / (DAYS - 10);
        System.out.println(String.format(Locale.ROOT,
            "[soak] religion 200 days, 10 factions, 30 towns, " + label + ": %.3f ms a day, worst %.3f ms; %d converts; %d missions %s; %d congregations;"
                + " incidents %s; %d pilgrim departures; %d state-religion changes; %s; composition (state religion share, day 1 -> day 200):%s",
            mean, worst / 1e6, converts, missions.size(), sentBy, congregations.size(), incidents, departures, changes, relations, comp));
        // Design budget 2 ms a day for 60 factions (design 17); CI runners vary up to about 2.5x, so the hard limit is 10 ms.
        assertTrue(mean < 10.0, "a religion day costs " + mean + " ms for 10 factions");
        final Map<String, Double> devotion = new LinkedHashMap<>();
        factions.forEach(n -> devotion.put(n.id, state.religion.state(n.id).devotion));
        return devotion;
    }

    /** What must hold every day: people conserved, devotion 0..100, shares 0..1. */
    private static void invariants(final WorldState state, final long day)
    {
        for (final Settlement s : state.settlements.values())
        {
            final ReligionRecord.Town town = state.religion.town(s.id);
            assertEquals(s.population, Composition.total(town.counts), "day " + day + ", " + s.id + ": counts " + town.counts);
            for (final Map.Entry<String, Double> e : town.devotion.entrySet())
            {
                assertTrue(e.getValue() >= 0 && e.getValue() <= 100 && !e.getValue().isNaN(), "day " + day + ", " + s.id + " devotion " + e);
            }
        }
        for (final Map.Entry<String, ReligionRecord.State> e : state.religion.states.entrySet())
        {
            final double share = e.getValue().share;
            assertTrue(share >= 0 && share <= 1 && !Double.isNaN(share), "day " + day + ", " + e.getKey() + " share " + share);
        }
    }

    private static int index(final String faction)
    {
        return Integer.parseInt(faction.substring(1));
    }
}
