package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.CaptureOptionDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.overhaul.diplomacy.Crises;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 10 Phase 7 part 2 (docs/overhaul/design.md 12 and 12.1): capture choices after a won siege between AI factions. */
class OverhaulCaptureTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults();
    private static final long DAY = WarsTest.DAY;

    @AfterEach
    void reset()
    {
        Captures.settings = Captures.Settings.off();
        Crises.settings = Crises.Settings.off();
    }

    private static CaptureOptionDef opt(final String id)
    {
        return C.captureOptions.get(id);
    }

    @Test
    void refugeeWorkedExample()
    {
        // Design 12: 40 people; A (60 people, 10 chunks) weight 0.615, B (20, 40 chunks) 0.286: uncapped 27.3 and 12.7,
        // caps 15 and 5, the 20 left over to the nearest: A 35, B 5.
        final Map<String, Integer> out = Captures.share(40, List.of(new Captures.Receiver("a", 60, 10), new Captures.Receiver("b", 20, 40)));
        assertEquals(Map.of("a", 35, "b", 5), out);
        assertTrue(Captures.share(40, List.of()).isEmpty(), "nobody to flee to");
        // Uncapped shares are rounded down and the rest goes to the nearest: 10 into 6.15 / 3.85 -> 6 + 3, 1 more to A.
        assertEquals(Map.of("a", 7, "b", 3), Captures.share(10, List.of(new Captures.Receiver("a", 100, 10), new Captures.Receiver("b", 100, 40))));
    }

    @Test
    void whatIsOffered()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final Settlement town = state.settlement(d.settlements.get(1));
        assertEquals(List.of("occupy", "loot", "sack", "raze", "liberate", "subjugate"), Captures.options(C).stream().map(o -> o.id).toList());
        assertNull(Captures.refusal(state, C, a, d, town, opt("occupy")));
        assertNull(Captures.refusal(state, C, a, d, town, opt("loot")));
        assertNull(Captures.refusal(state, C, a, d, town, opt("raze")));
        assertEquals("sack", Captures.refusal(state, C, a, d, town, opt("sack")), "no Raiding and Tribute goal, a monarchy");
        a.goal = "raiding_and_tribute";
        assertNull(Captures.refusal(state, C, a, d, town, opt("sack")));
        a.goal = null;
        a.government = "jarldom";
        assertNull(Captures.refusal(state, C, a, d, town, opt("sack")), "a government flagged canSack");
        // A real colony: no raze or sack until part 2b. A player's colony is never razed by default.
        town.state = SettlementState.REAL;
        assertEquals("real", Captures.refusal(state, C, a, d, town, opt("raze")));
        assertEquals("real", Captures.refusal(state, C, a, d, town, opt("sack")));
        assertNull(Captures.refusal(state, C, a, d, town, opt("loot")));
        // Part 2c: with the server's hands, Sack and Raze open for a real colony; never while it is being built.
        Captures.realHands = true;
        try
        {
            assertNull(Captures.refusal(state, C, a, d, town, opt("raze")));
            a.goal = "raiding_and_tribute";
            assertNull(Captures.refusal(state, C, a, d, town, opt("sack")));
            a.goal = null;
            town.state = SettlementState.MATERIALIZING;
            assertEquals("real", Captures.refusal(state, C, a, d, town, opt("raze")));
            assertNull(Captures.refusal(state, C, a, d, town, opt("loot")));
        }
        finally
        {
            Captures.realHands = false;
        }
        town.state = SettlementState.ABSTRACT;
        town.playerOwned = true;
        assertEquals("player", Captures.refusal(state, C, a, d, town, opt("raze")));
        Captures.settings = new Captures.Settings(true, Captures.RazeOutcome.CASUALTIES, true);
        assertNull(Captures.refusal(state, C, a, d, town, opt("raze")), "razePlayerColonies on");
    }

    @Test
    void aRealColonyLeavesJobsForTheServer()
    {
        Captures.settings = new Captures.Settings(true, Captures.RazeOutcome.REFUGEES, false);
        Captures.realHands = true;
        try
        {
            final WorldState state = WarsTest.world();
            final Nation a = WarsTest.faction(state, "a", 1, 0);
            final Nation d = WarsTest.faction(state, "d", 3, 2000);
            final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, kx, ky) -> true).war();
            final Settlement sacked = state.settlement(d.settlements.get(1));
            sacked.state = SettlementState.REAL;
            sacked.population = 10;
            Captures.drainReal();
            Captures.Result r = Captures.apply(state, C, w, a, d, sacked, opt("sack"), DAY + 5);
            assertEquals(3, r.killed());
            assertEquals(List.of(new Captures.RealJob(sacked.id, "kill", 3, Map.of())), Captures.drainReal());
            final Settlement razed = state.settlement(d.settlements.get(2));
            razed.state = SettlementState.REAL;
            razed.population = 8;
            r = Captures.apply(state, C, w, a, d, razed, opt("raze"), DAY + 5);
            assertEquals(SettlementState.RUIN, razed.state);
            final List<Captures.RealJob> jobs = Captures.drainReal();
            assertEquals(1, jobs.size());
            assertEquals("raze", jobs.get(0).kind());
            assertEquals(r.refugees(), jobs.get(0).refugees());
            assertTrue(Captures.drainReal().isEmpty());
        }
        finally
        {
            Captures.realHands = false;
            Captures.drainReal();
        }
    }

    @Test
    void liberateRestoresTheFallenFounderAndFreesItsPeople()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 1, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final Nation x = WarsTest.faction(state, "x", 1, 4000);
        final Settlement town = state.settlement(x.capital);
        Captures.noteOrigins(state);
        assertEquals(x.id, Captures.origin(state, town.id));
        // x lost its only town to d earlier and ended.
        final List<com.aexm.colonynations.faction.Factions.Change> ch = new java.util.ArrayList<>();
        com.aexm.colonynations.faction.Factions.moveSettlement(state, x, d, town.id, DAY - 30, ch);
        x.endedDay = DAY - 30;
        Captures.noteOrigins(state);
        assertEquals(x.id, Captures.origin(state, town.id), "the first owner is kept");
        Captives.add(state, d.id, x.id, "old", 4, DAY - 30);
        Captives.add(state, a.id, x.id, "old", 2, DAY - 30);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, kx, ky) -> true).war();
        assertNull(Captures.refusal(state, C, a, d, town, opt("liberate")));
        assertEquals("liberate", Captures.refusal(state, C, a, d, state.settlement(d.capital), opt("liberate")), "d founded its capital");
        w.occupied.add(town.id);
        final Captures.Result r = Captures.apply(state, C, w, a, d, town, opt("liberate"), DAY + 5);
        assertEquals(x.id, r.restored());
        assertFalse(x.ended(), "restored");
        assertEquals(x.id, town.nation);
        assertEquals(town.id, x.capital);
        assertTrue(x.settlements.contains(town.id));
        assertFalse(d.settlements.contains(town.id));
        assertFalse(w.occupied.contains(town.id));
        assertEquals(6, r.captivesFreed());
        assertEquals(0, Captives.held(state, d.id, x.id));
        assertEquals(0, Captives.held(state, a.id, x.id));
        // 08 (capitals design 15.29): the capital record reads the restoration, by the liberator
        assertEquals(com.aexm.colonynations.capital.Capitals.RESTORED, state.capitals.get(x.id).last().cause);
        assertEquals(a.id, state.capitals.get(x.id).last().by);
        assertEquals(40.0, state.relation(x.id, a.id).modifiers.stream().filter(m -> m.reason.endsWith("liberate")).mapToDouble(m -> m.valueAt(DAY + 5)).sum(), 1e-9);
        assertTrue(Captures.drain().stream().anyMatch(c -> c.faction().equals(x.id)
            && c.type() == com.aexm.colonynations.faction.Factions.Type.FOUNDED), "the server posts the restored faction");
        assertTrue(Captures.drain().isEmpty());
        assertEquals("liberate", Captures.refusal(state, C, a, d, town, opt("liberate")), "x stands again");
    }

    @Test
    void subjugateEndsTheWarWithAVassalTreaty()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        a.goal = null;
        a.goal2 = null;
        final Settlement capital = state.settlement(d.capital);
        assertEquals("subjugate", Captures.refusal(state, C, a, d, capital, opt("subjugate")), "not d's last town");
        d.settlements.remove(d.settlements.get(1));
        assertNull(Captures.refusal(state, C, a, d, capital, opt("subjugate")));
        assertEquals("subjugate", Captures.choose(state, C, a, d, capital).id, "1.6 beats occupy at a capital, 1.5");
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, kx, ky) -> true).war();
        final int before = Captives.held(state, a.id);
        capital.population = 30;
        Wars.siegeWon(state, C, w, a, d, capital, DAY + 5, "siege_won");
        assertTrue(w.log.stream().anyMatch(l -> l.contains("capture_subjugate " + capital.id)), w.log.toString());
        assertTrue(Captives.held(state, a.id) > before, "Subjugate takes captives");
        assertFalse(w.occupied.contains(capital.id), "the town stays with its owner");
        assertEquals(d.id, capital.nation);
        assertTrue(w.running(), "the peace comes in Wars.day");
        Wars.day(state, C, DAY + 6, S, new java.util.SplittableRandom(1), (k, kx, ky) -> true);
        assertFalse(w.running());
        assertEquals(com.aexm.colonynations.diplomacy.Subordination.VASSAL, w.term);
        assertEquals(a.id, com.aexm.colonynations.diplomacy.Subordination.lordOf(state, d.id, DAY + 6));
        assertFalse(state.overhaul.subjugations.containsKey(w.id));
        // A vassal takes no vassals.
        final Nation e = WarsTest.faction(state, "e", 1, 8000);
        assertEquals("vassal", Captures.refusal(state, C, d, e, state.settlement(e.capital), opt("subjugate")));
    }

    @Test
    void theAiChoosesByItsGoalsAndGrievances()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 2, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final Settlement capital = state.settlement(d.capital);
        final Settlement town = state.settlement(d.settlements.get(1));
        a.goal = null;
        a.goal2 = null;
        // Occupy 1.0 (+0.5 at a capital), loot 0.6, raze 0.05.
        assertEquals("occupy", Captures.choose(state, C, a, d, town).id);
        assertEquals(1.5, Captures.weight(state, a, d, capital, opt("occupy")), 1e-9);
        // Raiding and Tribute: sack 1.5, loot 1.4, occupy 1.0; at a capital occupy 1.5 ties sack and comes first.
        a.goal = "raiding_and_tribute";
        assertEquals(1.4, Captures.weight(state, a, d, town, opt("loot")), 1e-9);
        assertEquals(1.5, Captures.weight(state, a, d, town, opt("sack")), 1e-9);
        assertEquals("sack", Captures.choose(state, C, a, d, town).id);
        assertEquals("occupy", Captures.choose(state, C, a, d, capital).id);
        // A real colony is never sacked: loot.
        town.state = SettlementState.REAL;
        assertEquals("loot", Captures.choose(state, C, a, d, town).id);
        town.state = SettlementState.ABSTRACT;
        // A grievance of 100 against the owner: raze 0.05 + 1.2 = 1.25, more than occupy 1.0.
        a.goal = null;
        state.overhaul.diplomacy.grievances.put(Grievances.key(a.id, d.id), grievance(a.id, d.id, 100));
        assertEquals(1.25, Captures.weight(state, a, d, town, opt("raze")), 1e-9);
        assertEquals("raze", Captures.choose(state, C, a, d, town).id);
        Captures.settings = Captures.Settings.off();
        assertNull(Captures.choose(state, C, a, d, town), "off: occupied as before");
    }

    private static com.aexm.colonynations.overhaul.diplomacy.GrievanceScore grievance(final String holder, final String target, final double v)
    {
        final com.aexm.colonynations.overhaul.diplomacy.GrievanceScore g = new com.aexm.colonynations.overhaul.diplomacy.GrievanceScore(holder, target);
        g.value = v;
        return g;
    }

    @Test
    void lootTakesGoodsLevelsAndOrder()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 1, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        a.goal = "mineral_wealth";
        a.goal2 = "raiding_and_tribute"; // loot 1.3, occupy 1.0, sack 0.9
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Settlement town = state.settlement(d.settlements.get(1));
        town.population = 10;
        town.setStock(Resource.FOOD, 100);
        town.setStock(Resource.WOOD, 50);
        town.buildings.add(new BuildingRecord("barracks", 3));
        final Settlement home = state.settlement(a.capital);
        final double food = home.stock(Resource.FOOD);
        final Wars.News n = Wars.siegeWon(state, C, w, a, d, town, DAY + 5, "siege_won");
        assertEquals(Wars.Kind.SIEGE_WON, n.kind());
        assertTrue(w.occupied.contains(town.id), "Loot and Occupy holds the town");
        assertTrue(w.log.stream().anyMatch(l -> l.contains("capture_loot " + town.id)), w.log.toString());
        assertEquals(70.0, town.stock(Resource.FOOD), 1e-9);
        assertEquals(35.0, town.stock(Resource.WOOD), 1e-9);
        assertEquals(food + 30, home.stock(Resource.FOOD), 1e-9, "the goods go to the captor's capital");
        assertTrue(town.buildings.stream().allMatch(b -> b.level >= 1));
        assertEquals(2, town.buildings.stream().filter(b -> "barracks".equals(b.type)).findFirst().orElseThrow().level);
        assertEquals(-20.0, state.overhaul.orders.get(town.id).harm, 1e-9);
        assertEquals(25.0, Grievances.value(state, d.id, a.id), 1e-9, "the owner's grievance: loot 25");
        assertTrue(state.relation(d.id, a.id).modifiers.stream().anyMatch(m -> (Captures.MODIFIER + "loot").equals(m.reason) && m.amount == -20));
    }

    @Test
    void sackKillsAndLeaves()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 1, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Settlement town = state.settlement(d.settlements.get(1));
        town.population = 20;
        w.occupied.add(town.id);
        final Captures.Result r = Captures.apply(state, C, w, a, d, town, opt("sack"), DAY + 5);
        assertEquals(6, r.killed(), "3 in 10 of 20");
        assertEquals(14, town.population);
        assertTrue(r.left());
        assertFalse(w.occupied.contains(town.id), "the town stays with its owner");
        assertEquals(d.id, town.nation);
        assertEquals(-40.0, state.overhaul.orders.get(town.id).harm, 1e-9);
        assertEquals(30.0, Grievances.value(state, d.id, a.id), 1e-9);
    }

    @Test
    void eachAppliedChoiceWaitsForItsApiEvent()
    {
        Captures.settings = Captures.Settings.defaults();
        Captures.drainCaptured();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 1, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Settlement town = state.settlement(d.settlements.get(1));
        town.population = 20;
        w.occupied.add(town.id);
        Captures.apply(state, C, w, a, d, town, opt("sack"), DAY + 5);
        final java.util.List<Captures.Captured> got = Captures.drainCaptured();
        assertEquals(java.util.List.of(new Captures.Captured(town.id, a.id, d.id, "sack")), got);
        assertTrue(Captures.drainCaptured().isEmpty(), "drained once");
        // A world nobody drains (a pure soak) keeps only the newest CAPTURED_MAX.
        for (int i = 0; i < Captures.CAPTURED_MAX + 10; i++)
        {
            town.population = 20;
            w.occupied.add(town.id);
            Captures.apply(state, C, w, a, d, town, opt("loot"), DAY + 6);
        }
        assertEquals(Captures.CAPTURED_MAX, Captures.drainCaptured().size());
    }

    @Test
    void razeFollowsRazeOutcome()
    {
        // Casualties (the default): the people die, the town is a ruin, captives the owner held there die, a crisis starts.
        Captures.settings = Captures.Settings.defaults();
        Crises.settings = Crises.Settings.defaults();
        WorldState state = WarsTest.world();
        Nation a = WarsTest.faction(state, "a", 1, 0);
        Nation d = WarsTest.faction(state, "d", 2, 2000);
        War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Settlement capital = state.settlement(d.capital);
        capital.population = 30;
        Captives.add(state, d.id, a.id, w.id, 4, DAY);
        w.occupied.add(capital.id);
        Captures.Result r = Captures.apply(state, C, w, a, d, capital, opt("raze"), DAY + 5);
        assertTrue(r.ruined());
        assertEquals(30, r.killed());
        assertEquals(SettlementState.RUIN, capital.state);
        assertEquals(0, capital.population);
        assertFalse(w.occupied.contains(capital.id));
        assertEquals(a.id, Captures.razedBy(state, capital.id), "08 reads who razed it");
        assertEquals(4, r.captivesKilled());
        assertEquals(0, Captives.held(state, d.id));
        assertEquals(50.0, Grievances.value(state, d.id, a.id), 1e-9);
        final String razer = a.id;
        assertTrue(state.overhaul.diplomacy.crises.stream().anyMatch(c -> razer.equals(c.target)), "a Coalition Crisis against the razer: "
            + state.overhaul.diplomacy.crises.stream().map(c -> c.type + "/" + c.target).toList());
        // Refugees: the people flee to the owner's other town and a neutral town nearby, not to the razer.
        Captures.settings = new Captures.Settings(true, Captures.RazeOutcome.REFUGEES, false);
        state = WarsTest.world();
        a = WarsTest.faction(state, "a", 1, 0);
        d = WarsTest.faction(state, "d", 2, 2000);
        final Nation n = WarsTest.faction(state, "n", 1, 2000);
        w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Settlement town = state.settlement(d.settlements.get(0));
        final Settlement other = state.settlement(d.settlements.get(1));
        final Settlement neutral = state.settlement(n.capital);
        town.population = 40;
        other.population = 60;
        other.x = town.x + 160;
        neutral.population = 20;
        neutral.x = town.x + 640;
        r = Captures.apply(state, C, w, a, d, town, opt("raze"), DAY + 5);
        assertEquals(Map.of(other.id, 35, neutral.id, 5), r.refugees(), "design 12's worked example");
        assertEquals(0, r.killed());
        assertEquals(95, other.population);
        assertEquals(25, neutral.population);
        assertEquals(-10.0, state.overhaul.orders.get(other.id).harm, 1e-9);
        assertEquals(SettlementState.RUIN, town.state);
    }

    @Test
    void occupyTakesNoCaptivesAndFreesThoseHeldThere()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 1, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        a.goal = null;
        a.goal2 = null;
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Nation third = WarsTest.faction(state, "t", 1, 6000);
        Captives.add(state, d.id, third.id, "old", 3, DAY - 10);
        final Settlement capital = state.settlement(d.capital);
        capital.population = 20;
        final int before = Captives.held(state, a.id);
        Wars.siegeWon(state, C, w, a, d, capital, DAY + 5, "siege_won");
        assertTrue(w.log.stream().anyMatch(l -> l.contains("capture_occupy " + capital.id)), w.log.toString());
        assertEquals(before, Captives.held(state, a.id), "Occupy takes no captives");
        assertEquals(0, Captives.held(state, d.id, third.id), "captives held in the capital go free");
        assertTrue(w.occupied.contains(capital.id));
    }

    @Test
    void offKeepsTheOldRule()
    {
        final WorldState state = WarsTest.world();
        final Nation a = WarsTest.faction(state, "a", 1, 0);
        final Nation d = WarsTest.faction(state, "d", 2, 2000);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final Settlement town = state.settlement(d.settlements.get(1));
        town.population = 20;
        town.setStock(Resource.FOOD, 100);
        Wars.siegeWon(state, C, w, a, d, town, DAY + 5, "siege_won");
        assertTrue(w.occupied.contains(town.id));
        assertTrue(w.log.stream().noneMatch(l -> l.contains("capture_")));
        assertEquals(100.0, town.stock(Resource.FOOD), 1e-9);
        assertNotNull(state.settlement(town.id));
    }
}
