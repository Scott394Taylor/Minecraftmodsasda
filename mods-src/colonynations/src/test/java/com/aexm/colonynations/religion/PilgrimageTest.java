package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 5a part 3 (docs/religion/design.md sections 5.3 and 22): pilgrimage centres, the providers' registry,
 * the four pilgrimages and their calendar, who goes where, and the save.
 */
class PilgrimageTest
{
    private static final Content C = TestContent.get();
    private static final int YEAR = Religion.Settings.DEFAULT_YEAR_DAYS;
    private static final Religion.Settings ON = Religion.Settings.defaults();
    private static final String LATIN = "latin_christianity";
    private static final String ISLAM = "islam";
    private static final String GREAT = "test:great_temple";

    @AfterEach
    void reset()
    {
        Pilgrimages.registerDestinations(GREAT, null);
        Religion.reset();
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int x, final int temple)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = 20;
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

    private static Nation faction(final WorldState state, final String id, final String government, final int x, final int temple)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.policies.clear();
        n.treasury.put(Treasury.CURRENCY, 100.0);
        state.nations.put(id, n);
        town(state, n, id + "0", x, temple);
        return n;
    }

    private static Set<Long> activeDays(final String custom)
    {
        final Set<Long> out = new HashSet<>();
        for (long d = 0; d < YEAR; d++)
        {
            if (Customs.active(C.customs.get(custom), d, YEAR))
            {
                out.add(d);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ data, calendar

    @Test
    void theFourPilgrimagesAndTheirDays()
    {
        assertEquals(Set.of(39L), activeDays("pilgrimage"), "Latin: once a year, between the holy days 30 and 60");
        assertEquals(Set.of(59L), activeDays("ise_pilgrimage"));
        assertEquals(Set.of(30L), activeDays("eleusis"), "between the festivals 0 and 60");
        assertEquals(Set.of(29L, 30L), activeDays("hajj"), "5 real days = 2 game days, after Ramadan (0-9)");
        for (final String id : List.of("pilgrimage", "ise_pilgrimage", "eleusis", "hajj"))
        {
            final CustomDef c = C.customs.get(id);
            assertEquals(Pilgrimages.KIND, c.kind);
            assertEquals(0.02, c.costs.get("pause"), 1e-12, id + ": 1 adherent in 50");
            assertEquals(10, c.hours, 1e-12, id + ": the working day");
            assertTrue(c.benefits.get("devotion") > 0, id);
        }
        assertEquals(1, C.customs.get("hajj").benefits.get("legitimacy"), 1e-12);
        assertEquals(-5, C.customs.get("hajj").costs.get("treasury"), 1e-12);
        // No pilgrimage day falls on another custom with a pause of its tradition.
        for (final String id : List.of("pilgrimage", "ise_pilgrimage", "eleusis", "hajj"))
        {
            final CustomDef p = C.customs.get(id);
            for (final CustomDef c : C.customs.values())
            {
                if (c != p && p.tradition.equals(c.tradition) && c.effect("pause") > 0 && c.hours > 0 && c.schedule.times > 0)
                {
                    final Set<Long> both = new HashSet<>(activeDays(id));
                    both.retainAll(activeDays(c.id));
                    assertTrue(both.isEmpty(), id + " and " + c.id + " on " + both);
                }
            }
        }
    }

    @Test
    void aPilgrimageIsKeptOnlyWhileItsTraditionHasACentre()
    {
        assertFalse(Customs.kept(C, LATIN).stream().anyMatch(c -> c.id.equals("pilgrimage")), "no centre published");
        assertFalse(Customs.activeIds(C, LATIN, 39, YEAR).contains("pilgrimage"));
        Pilgrimages.publish(Set.of(LATIN));
        assertTrue(Customs.kept(C, LATIN).stream().anyMatch(c -> c.id.equals("pilgrimage")));
        assertTrue(Customs.activeIds(C, LATIN, 39, YEAR).contains("pilgrimage"));
        assertFalse(Customs.kept(C, ISLAM).stream().anyMatch(c -> c.id.equals("hajj")), "Islam has none");
        // The Mixin's service day follows the same list.
        assertEquals(12, Customs.kept(C, LATIN).size() + Customs.kept(C, ISLAM).size(), "Latin 6 + the pilgrimage, Islam 5 without the Hajj");
    }

    // ------------------------------------------------------------------------------------------------ centres

    @Test
    void aCapitalWithALevelThreeTempleIsACentre()
    {
        final WorldState state = new WorldState();
        final Nation mon = faction(state, "mon", "monarchy", 0, 3);
        faction(state, "rep", "merchant_republic", 3000, 2);
        faction(state, "sul", "sultanate", 6000, 5);
        town(state, mon, "mon1", 500, 5);
        ReligionDay.run(state, C, ON, Map.of(), 300);
        assertEquals(3, state.religion.towns.get("mon0").temple);
        assertEquals(5, state.religion.towns.get("mon1").temple);
        final List<Pilgrimages.Destination> latin = Pilgrimages.destinations(state, LATIN);
        assertEquals(List.of(new Pilgrimages.Destination("mon0", "mon", 1)), latin,
            "the capital only (not mon1, level 5), and not the republic's level 2");
        assertEquals(List.of(new Pilgrimages.Destination("sul0", "sul", 1)), Pilgrimages.destinations(state, ISLAM));
        assertTrue(Pilgrimages.destinations(state, "norse").isEmpty());
        // Published at the next day, from today's temples.
        ReligionDay.run(state, C, ON, Map.of(), 301);
        assertTrue(Pilgrimages.reachable(LATIN) && Pilgrimages.reachable(ISLAM));
        assertFalse(Pilgrimages.reachable("shinbutsu"));
        assertEquals("mon0", state.religion.state("rep").pilgrimageTo);
        assertEquals("mon0", state.religion.state("mon").pilgrimageTo);
        assertEquals("sul0", state.religion.state("sul").pilgrimageTo);
        assertEquals(List.of("mon", "rep"), Pilgrimages.visitors(state, "mon0"));
    }

    @Test
    void aRegisteredProviderOutweighsTheCapitalTemplesAndBadEntriesAreDropped()
    {
        final WorldState state = new WorldState();
        faction(state, "mon", "monarchy", 0, 3);
        faction(state, "rep", "merchant_republic", 10000, 1);
        faction(state, "sul", "sultanate", 2000, 3);
        ReligionDay.run(state, C, ON, Map.of(), 300);
        Pilgrimages.registerDestinations(GREAT, (s, t) -> LATIN.equals(t)
            ? List.of(new Pilgrimages.Destination("rep0", "rep", 2), new Pilgrimages.Destination("sul0", "sul", 5),
                new Pilgrimages.Destination("rep0", "mon", 3), new Pilgrimages.Destination("nowhere", "rep", 9),
                new Pilgrimages.Destination("mon0", "mon", 0))
            : List.of());
        assertTrue(Pilgrimages.providers().contains(GREAT) && Pilgrimages.providers().contains(Pilgrimages.CAPITAL_TEMPLE));
        // sul0 is not Latin, rep0 is not held by mon, "nowhere" does not exist, weight 0 does not count.
        assertEquals(List.of(new Pilgrimages.Destination("mon0", "mon", 1), new Pilgrimages.Destination("rep0", "rep", 2)),
            Pilgrimages.destinations(state, LATIN));
        ReligionDay.run(state, C, ON, Map.of(), 301);
        assertEquals("rep0", state.religion.state("mon").pilgrimageTo, "weight 2 before the nearer weight 1");
        // A provider that throws is skipped.
        Pilgrimages.registerDestinations(GREAT, (s, t) -> {
            throw new IllegalStateException("broken");
        });
        assertEquals(List.of(new Pilgrimages.Destination("mon0", "mon", 1)), Pilgrimages.destinations(state, LATIN));
        Pilgrimages.registerDestinations(GREAT, null);
        assertFalse(Pilgrimages.providers().contains(GREAT));
    }

    @Test
    void pilgrimsGoToTheNearestOfEqualWeightAndNotToARuin()
    {
        final WorldState state = new WorldState();
        final Nation a = faction(state, "a", "monarchy", 0, 3);
        faction(state, "b", "monarchy", 1000, 3);
        faction(state, "c", "monarchy", 5000, 3);
        final List<Pilgrimages.Destination> all = List.of(new Pilgrimages.Destination("c0", "c", 1), new Pilgrimages.Destination("b0", "b", 1));
        assertEquals("b0", Pilgrimages.choose(state, all, a).settlementId());
        assertEquals("c0", Pilgrimages.choose(state, all, state.nation("c")).settlementId());
        ReligionDay.run(state, C, ON, Map.of(), 300);
        state.settlement("b0").state = SettlementState.RUIN;
        assertEquals(List.of("a0", "c0"), Pilgrimages.destinations(state, LATIN).stream().map(Pilgrimages.Destination::settlementId).toList());
    }

    // ------------------------------------------------------------------------------------------------ the day

    @Test
    void theHajjSetsOutOnItsFirstDayAndBringsItsEffects()
    {
        final WorldState state = new WorldState();
        faction(state, "sul", "sultanate", 0, 3);
        faction(state, "far", "sultanate", 4000, 0);
        ReligionDay.run(state, C, ON, Map.of(), 27);
        final ReligionDay.Result before = ReligionDay.run(state, C, ON, Map.of(), 28);
        assertTrue(before.departures().isEmpty());
        final ReligionRecord.State sul = state.religion.state("sul");
        final ReligionRecord.State far = state.religion.state("far");
        final double m = Customs.multiplier(far.devotion);
        assertEquals(1 * m, far.customs.getOrDefault("legitimacy", 0.0), 0.02, "Hajj legitimacy +1 stands while it is kept");
        final ReligionDay.Result day29 = ReligionDay.run(state, C, ON, Map.of(), 29);
        assertEquals(List.of(new Pilgrimages.Departure("far", "sul0", "sul", "hajj"), new Pilgrimages.Departure("sul", "sul0", "sul", "hajj")),
            day29.departures());
        assertTrue(far.today.contains("hajj"));
        assertTrue(far.customs.getOrDefault("devotion", 0.0) > 0);
        assertTrue(far.customs.getOrDefault(Customs.WORK_LOST, 0.0) > 0, "2% of adherents away for the working day");
        assertTrue(ReligionDay.run(state, C, ON, Map.of(), 30).departures().isEmpty(), "second day: already on the road");
        assertEquals("sul0", sul.pilgrimageTo);
        // The centre falls: no centre, no Hajj, no standing Legitimacy.
        state.settlement("sul0").buildings.removeIf(b -> Temples.TYPE.equals(b.type));
        ReligionDay.run(state, C, ON, Map.of(), 31);
        ReligionDay.run(state, C, ON, Map.of(), 32);
        assertFalse(Pilgrimages.reachable(ISLAM));
        assertNull(far.pilgrimageTo);
        assertEquals(0, far.customs.getOrDefault("legitimacy", 0.0), 1e-9);
    }

    @Test
    void offMeansNoCentre()
    {
        final WorldState state = new WorldState();
        faction(state, "mon", "monarchy", 0, 3);
        ReligionDay.run(state, C, ON, Map.of(), 300);
        ReligionDay.run(state, C, ON, Map.of(), 301);
        assertTrue(Pilgrimages.reachable(LATIN));
        Pilgrimages.settings = new Pilgrimages.Settings(false);
        ReligionDay.run(state, C, ON, Map.of(), 302);
        assertFalse(Pilgrimages.reachable(LATIN));
        assertNull(state.religion.state("mon").pilgrimageTo);
        Pilgrimages.settings = Pilgrimages.Settings.defaults();
        ReligionDay.run(state, C, ON, Map.of(), 303);
        assertTrue(Pilgrimages.reachable(LATIN));
        ReligionDay.run(state, C, ON.withCustoms(false), Map.of(), 304);
        assertFalse(Pilgrimages.reachable(LATIN), "customs off");
        ReligionDay.run(state, C, ON, Map.of(), 305);
        assertTrue(Pilgrimages.reachable(LATIN));
        ReligionDay.run(state, C, ON.withEnabled(false), Map.of(), 306);
        assertFalse(Pilgrimages.reachable(LATIN), "Religion off");
    }

    @Test
    void sixtyFactionsCostLittle()
    {
        final WorldState state = new WorldState();
        final String[] govs = {"monarchy", "sultanate", "shogunate", "polis"};
        for (int i = 0; i < 60; i++)
        {
            faction(state, String.format(java.util.Locale.ROOT, "f%02d", i), govs[i % 4], i * 700, 3 + i % 3);
        }
        ReligionDay.run(state, C, ON, Map.of(), 300);
        for (int d = 0; d < 20; d++)
        {
            Pilgrimages.day(state, C, ON, 301 + d, true);
        }
        final int runs = 50;
        final long t0 = System.nanoTime();
        for (int d = 0; d < runs; d++)
        {
            Pilgrimages.day(state, C, ON, 321 + d, true);
        }
        final double ms = (System.nanoTime() - t0) / 1e6 / runs;
        System.out.printf(java.util.Locale.ROOT, "[cost] Pilgrimages.day, 60 factions, 60 centres: %.3f ms%n", ms);
        assertEquals(List.of("f00"), Pilgrimages.visitors(state, "f000"), "each faction's own capital is its nearest centre of weight 1");
        assertTrue(ms < 10, "hard limit 10 ms (budget 1 ms): " + ms);
    }

    @Test
    void theCentreAndTheTemplesSurviveASave()
    {
        final WorldState state = new WorldState();
        faction(state, "mon", "monarchy", 0, 4);
        ReligionDay.run(state, C, ON, Map.of(), 300);
        ReligionDay.run(state, C, ON, Map.of(), 301);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(4, back.religion.towns.get("mon0").temple);
        assertEquals("mon0", back.religion.state("mon").pilgrimageTo);
    }
}
