package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.siege.SiegeCamps;
import com.aexm.colonynations.overhaul.siege.SiegeRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 10 Phase 7 part 1 (docs/overhaul/design.md 11.1 and 11.3): siege camps, the surrender timer and siege works. */
class OverhaulSiegesTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults();
    private static final long DAY = WarsTest.DAY;

    @AfterEach
    void reset()
    {
        SiegeCamps.settings = SiegeCamps.Settings.off();
        Governors.settings = Governors.Settings.defaults();
    }

    private static War war(final WorldState state, final Nation a, final Nation d)
    {
        return Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
    }

    @Test
    void workedExample()
    {
        // Design 11.1: 12 food days, 6 guards: T = 2 + 6 + 3 = 11; a harbour, not blockaded: 22; a Military governor
        // x1.2: 13.2 and 26.4 with the harbour; blockaded the harbour counts for nothing.
        assertEquals(11.0, SiegeCamps.timer(12, 6, false), 1e-9);
        assertEquals(22.0, SiegeCamps.timer(11, true, false), 1e-9);
        assertEquals(11.0, SiegeCamps.timer(11, true, true), 1e-9);
        assertEquals(13.2, SiegeCamps.timer(12, 6, true), 1e-9);
        assertEquals(26.4, SiegeCamps.timer(13.2, true, false), 1e-9);
        assertEquals(2.0, SiegeCamps.timer(0, 0, false), 1e-9, "at least 2 days");
        assertEquals(20.0, SiegeCamps.timer(100, 40, false), 1e-9, "at most 20 days before the governor");
        assertEquals(2.0, SiegeCamps.required(false), 1e-9);
        assertEquals(4.0, SiegeCamps.required(true), 1e-9);
    }

    @Test
    void townInputs()
    {
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final Settlement town = state.settlement(d.settlements.get(1));
        // 12 people eat 12 food a day; 144 in store is 12 food days. Two guard towers and a level 4 barracks: 6 guards.
        town.population = 12;
        town.setStock(Resource.FOOD, 144);
        town.buildings.add(new BuildingRecord("guardtower", 1));
        town.buildings.add(new BuildingRecord("guardtower", 1));
        town.buildings.add(new BuildingRecord("barracks", 4));
        assertEquals(12.0, SiegeCamps.foodDays(town), 1e-9);
        assertEquals(6, com.aexm.colonynations.outpost.WallDay.guards(town));
        assertFalse(SiegeCamps.walled(state, town), "neither capital nor walled");
        assertTrue(SiegeCamps.walled(state, state.settlement(d.capital)), "a faction capital is walled");
        // Harbour: role port, or coastal with a fisherman's hut (D-V142).
        assertFalse(SiegeCamps.harbour(town));
        town.terrain = List.of("coastal");
        assertFalse(SiegeCamps.harbour(town), "coastal without a port building");
        town.buildings.add(new BuildingRecord("fisherman", 1));
        assertTrue(SiegeCamps.harbour(town));
        // Blockade: naval capacity (Seafaring) and an own coastal town within 64 chunks.
        assertFalse(SiegeCamps.blockaded(state, C, a, town), "no naval capacity");
        a.gov.traits.add("seafaring");
        assertFalse(SiegeCamps.blockaded(state, C, a, town), "no coastal town of its own");
        final Settlement port = state.settlement(a.settlements.get(1));
        port.terrain = List.of("coastal");
        port.x = town.x + 64 * 16 + 1;
        assertFalse(SiegeCamps.blockaded(state, C, a, town), "just out of reach");
        port.x = town.x + 64 * 16;
        assertTrue(SiegeCamps.blockaded(state, C, a, town));
        // A Military governor (6) lengthens the base timer: 11 x 1.2 = 13.2.
        final War w = war(state, a, d);
        assertEquals(11.0, SiegeCamps.start(state, w, a, town, DAY).base, 1e-9);
        final GovernorRecord g = new GovernorRecord();
        g.faction = d.id;
        g.target = Governors.SETTLEMENT + town.id;
        g.seat = "military";
        g.spec = Governors.Spec.MILITARY.id();
        state.overhaul.governors.put(g.target, g);
        assertEquals(13.2, SiegeCamps.start(state, w, a, town, DAY).base, 1e-9);
    }

    @Test
    void worksComeBeforeTheAssault()
    {
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 1, 2000);
        final War w = war(state, a, d);
        // Food for long enough: T = 20 days, so the town does not surrender while the works go up.
        state.settlement(d.capital).setStock(Resource.FOOD, 1000);
        // The attacker is ahead (P = 6 / 9) and the defender's capital is free, but the camp has no works yet: a field battle.
        final Wars.News first = Wars.engage(state, C, w, a, d, DAY + 5, new SplittableRandom(4));
        assertEquals(Wars.Kind.BATTLE, first.kind());
        assertEquals(0, w.sieges);
        final SiegeRecord r = SiegeCamps.get(state, d.capital);
        assertNotNull(r, "the camp stands");
        assertEquals(a.id, r.besieger);
        // The capital is walled: 4 works, one a day.
        for (long day = DAY + 6; day <= DAY + 8; day++)
        {
            SiegeCamps.day(state, C, w, day, 5);
        }
        assertEquals(3.0, r.works, 1e-9);
        assertEquals(Wars.Kind.BATTLE, Wars.engage(state, C, w, a, d, DAY + 8, new SplittableRandom(4)).kind(), "3 works of 4");
        SiegeCamps.day(state, C, w, DAY + 9, 5);
        assertEquals(4.0, r.works, 1e-9);
        final Wars.News assault = Wars.engage(state, C, w, a, d, DAY + 10, new SplittableRandom(4));
        assertTrue(assault.kind() == Wars.Kind.SIEGE_WON || assault.kind() == Wars.Kind.SIEGE_LOST, assault.kind().name());
        assertEquals(1, w.sieges);
        if (assault.kind() == Wars.Kind.SIEGE_WON)
        {
            assertNull(SiegeCamps.get(state, d.capital), "a won assault ends the camp");
        }
        else
        {
            assertNotNull(SiegeCamps.get(state, d.capital), "a beaten assault keeps the camp");
        }
    }

    @Test
    void theTimerRunsOutAndTheTownSurrenders()
    {
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 1, 2000);
        final War w = war(state, a, d);
        final Settlement capital = state.settlement(d.capital);
        // No food, no guards: T = 2 days.
        final SiegeRecord r = SiegeCamps.start(state, w, a, capital, DAY + 1);
        assertEquals(2.0, r.base, 1e-9);
        final List<Wars.News> first = Wars.day(state, C, DAY + 2, S, new SplittableRandom(1), (k, x, y) -> true);
        assertTrue(first.stream().noneMatch(n -> n.kind() == Wars.Kind.SIEGE_WON));
        assertEquals(1, r.days);
        final List<Wars.News> second = Wars.day(state, C, DAY + 3, S, new SplittableRandom(1), (k, x, y) -> true);
        final Wars.News won = second.stream().filter(n -> n.kind() == Wars.Kind.SIEGE_WON).findFirst().orElse(null);
        assertNotNull(won, "the town surrendered on day 2");
        assertEquals(capital.id, won.detail());
        assertTrue(Wars.occupied(state, capital.id));
        assertNull(SiegeCamps.get(state, capital.id));
        assertTrue(w.log.stream().anyMatch(l -> l.contains("siege_surrendered " + capital.id)), w.log.toString());
        assertEquals(1, w.sieges);
    }

    @Test
    void anUnblockadedHarbourDoublesTheTimer()
    {
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 1, 2000);
        final War w = war(state, a, d);
        final Settlement capital = state.settlement(d.capital);
        capital.role = SiegeCamps.PORT_ROLE;
        final SiegeRecord r = SiegeCamps.start(state, w, a, capital, DAY + 1);
        assertEquals(4.0, SiegeCamps.timerToday(state, C, r), 1e-9);
        assertTrue(SiegeCamps.day(state, C, w, DAY + 3, 5).isEmpty(), "2 days of 4");
        // The besieger brings ships and a coastal town within reach: blockaded, the timer is 2 again and has run out.
        a.gov.traits.add("seafaring");
        final Settlement port = state.settlement(a.settlements.get(1));
        port.terrain = List.of("coastal");
        port.x = capital.x + 100;
        assertEquals(2.0, SiegeCamps.timerToday(state, C, r), 1e-9);
        assertEquals(List.of(capital.id), SiegeCamps.day(state, C, w, DAY + 4, 5));
    }

    @Test
    void campsAreLifted()
    {
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final War w = war(state, a, d);
        final Settlement one = state.settlement(d.settlements.get(0));
        final Settlement two = state.settlement(d.settlements.get(1));
        one.setStock(Resource.FOOD, 1000);
        two.setStock(Resource.FOOD, 1000);
        SiegeCamps.start(state, w, a, one, DAY + 1);
        SiegeCamps.start(state, w, a, two, DAY + 1);
        // Lapse (D-V141): no engagement for the interval (5) plus lapseDays (3): lifted after day 9.
        SiegeCamps.get(state, two.id).lastEngaged = DAY + 4;
        assertTrue(SiegeCamps.day(state, C, w, DAY + 10, 5).isEmpty());
        assertNull(SiegeCamps.get(state, one.id), "10 - 1 > 8: lifted");
        assertNotNull(SiegeCamps.get(state, two.id), "10 - 4 <= 8: kept");
        assertEquals(9, SiegeCamps.get(state, two.id).days);
        // The town changes hands: lifted.
        two.nation = a.id;
        SiegeCamps.day(state, C, w, DAY + 11, 5);
        assertNull(SiegeCamps.get(state, two.id));
        // The war ends: lifted (and pruned).
        two.nation = d.id;
        SiegeCamps.start(state, w, a, two, DAY + 11);
        Wars.makePeace(state, C, w, Wars.WHITE_PEACE, null, DAY + 12, S);
        SiegeCamps.prune(state);
        assertTrue(state.overhaul.sieges.isEmpty());
    }

    @Test
    void campsSurviveSaveAndReload()
    {
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 1, 2000);
        final War w = war(state, a, d);
        final Settlement capital = state.settlement(d.capital);
        capital.setStock(Resource.FOOD, 30);
        SiegeCamps.start(state, w, a, capital, DAY + 1);
        SiegeCamps.day(state, C, w, DAY + 2, 5);
        SiegeCamps.day(state, C, w, DAY + 3, 5);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        final SiegeRecord r = back.overhaul.sieges.get(capital.id);
        assertNotNull(r);
        assertEquals(w.id, r.war);
        assertEquals(a.id, r.besieger);
        assertEquals(d.id, r.defender);
        assertEquals(DAY + 1, r.startDay);
        assertEquals(DAY + 3, r.lastDay);
        assertEquals(2, r.days);
        assertEquals(2.0, r.works, 1e-9);
        assertEquals(SiegeCamps.get(state, capital.id).base, r.base, 1e-9);
        // The same day counted again changes nothing (a reload or a second call on one day).
        SiegeCamps.day(back, C, back.wars.get(0), DAY + 3, 5);
        assertEquals(2, r.days);
    }

    @Test
    void offAssaultsAtOnce()
    {
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 1, 2000);
        final War w = war(state, a, d);
        final Wars.News n = Wars.engage(state, C, w, a, d, DAY + 5, new SplittableRandom(4));
        assertTrue(n.kind() == Wars.Kind.SIEGE_WON || n.kind() == Wars.Kind.SIEGE_LOST, "as before Phase 7");
        assertTrue(state.overhaul.sieges.isEmpty());
        assertTrue(SiegeCamps.day(state, C, w, DAY + 6, 5).isEmpty());
    }
}
