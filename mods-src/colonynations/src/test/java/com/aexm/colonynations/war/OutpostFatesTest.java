package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Fates;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.aexm.colonynations.war.WarsTest.DAY;
import static com.aexm.colonynations.war.WarsTest.faction;
import static com.aexm.colonynations.war.WarsTest.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Outposts Phase 5a part 1 (docs/outposts/design.md section 9 and 10.4): capture by siege, the war goal
 * {@code border_settlement}, surrender, abandonment and the charter, for outposts without a real colony.
 */
class OutpostFatesTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults();

    private final Cession.Listener listener = Fates.listener(() -> C);

    @BeforeEach
    void hooks()
    {
        Cession.outpostRule = Fates.RULE;
        Cession.LISTENERS.add(listener);
        Fates.drain();
    }

    @AfterEach
    void reset()
    {
        Cession.LISTENERS.remove(listener);
        Cession.reset();
        Capitals.reset();
        Fates.settings = Fates.Settings.defaults();
        Fates.drain();
    }

    /** A simulated outpost of {@code n} at block x (z 0), parent {@code parent}, held since {@code heldSince}. */
    private static Settlement outpost(final WorldState state, final Nation n, final String id, final int x, final String parent, final long heldSince)
    {
        final Settlement s = WarsTest.hamlet(id, n.id, x);
        s.kind = Outposts.KIND;
        s.role = Outposts.ROLE;
        s.population = 4;
        s.setStock(Resource.FOOD, 12);
        s.setStock(Resource.WOOD, 7);
        state.settlements.put(id, s);
        n.settlements.add(id);
        final OutpostRecord r = new OutpostRecord();
        r.parent = parent;
        r.foundedDay = heldSince;
        r.heldSince = heldSince;
        r.purpose = "resource";
        state.outposts.put(id, r);
        return s;
    }

    @Test
    void borderSettlementCedesTheOutpostNearestTheWinner()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 3, 2000);
        outpost(state, d, "near", 600, "d0", DAY - 50);
        outpost(state, d, "far", 3000, "d2", DAY - 50);
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        final War w = Wars.declare(state, C, a, d, "claim", Cession.BORDER_SETTLEMENT, DAY, S, (k, x, y) -> true).war();
        assertNotNull(w, "a claim justifies border_settlement while an outpost could change hands");
        w.score = 70;
        assertEquals(Cession.TERM, Wars.feasible(state, C, w, a, d));
        final Wars.News peace = Wars.talks(state, C, w, a, d, DAY + 7, S);
        assertNotNull(peace);
        assertEquals(Cession.TERM, peace.detail());
        final Settlement near = state.settlement("near");
        assertEquals("a", near.nation, "the outpost nearest the winner changes hands");
        assertEquals("d", state.settlement("far").nation);
        assertTrue(Outposts.isOutpost(near), "it stays an outpost (R-O34)");
        final OutpostRecord r = Outposts.record(state, near);
        assertEquals("d", r.capturedFrom);
        assertEquals(DAY + 7, r.heldSince);
        assertEquals("a1", r.parent, "the winner's nearest standing settlement (x 100 against 600)");
        assertTrue(Wars.hasCasusBelli(state, "d", "a", "claim", DAY + 7), "settlement_lost gives the loser a claim (10.4)");
        final List<Fates.Change> changes = Fates.drain();
        assertEquals(List.of(new Fates.Change("ceded", "near", "d", "a", null, 0, DAY + 7)), changes);
    }

    @Test
    void withoutAnOutpostOrWithTheRuleOffBorderSettlementIsNotOffered()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 3, 2000);
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        assertNull(Wars.declare(state, C, a, d, "claim", Cession.BORDER_SETTLEMENT, DAY, S, (k, x, y) -> true).war(), "no outpost");
        outpost(state, d, "near", 600, "d0", DAY - 50);
        Cession.outpostRule = Cession.NO_OUTPOSTS;
        assertNull(Wars.declare(state, C, a, d, "claim", Cession.BORDER_SETTLEMENT, DAY, S, (k, x, y) -> true).war(), "rule off");
        Cession.outpostRule = Fates.RULE;
        Fates.settings = new Fates.Settings(false, true, 10, 100, true, false, false);
        assertNull(Cession.target(state, Cession.BORDER_SETTLEMENT, DAY, a, d), "capture switched off");
        Fates.settings = Fates.Settings.defaults();
        state.settlement("near").state = SettlementState.REAL;
        assertNull(Cession.target(state, Cession.BORDER_SETTLEMENT, DAY, a, d), "a real colony needs a server that hands it over");
    }

    @Test
    void aSiegeTakesAnOutpostInsteadOfOccupyingIt()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement o = outpost(state, d, "o", 1500, "d0", DAY - 3);
        Outposts.record(state, o).unpaidDays = 4;
        assertFalse(Cession.capture(state, a, d, state.settlement("d0"), DAY), "a full settlement is occupied, not taken");
        assertTrue(Cession.capture(state, a, d, o, DAY));
        assertEquals("a", o.nation);
        assertTrue(a.settlements.contains("o"));
        assertFalse(d.settlements.contains("o"));
        final OutpostRecord r = Outposts.record(state, o);
        assertEquals(0, r.unpaidDays, "arrears start again under the new owner");
        assertEquals("captured", Fates.drain().get(0).kind());
        assertTrue(Cession.drain().stream().anyMatch(c -> c.type() == Factions.Type.SETTLEMENT_JOINED && c.faction().equals("a")));
        assertTrue(Wars.hasCasusBelli(state, "d", "a", "claim", DAY));
    }

    @Test
    void aStarvingGarrisonSurrendersToAnEnemyNearbyElseAbandonsTheOutpost()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 3, 2000);
        final Nation x = faction(state, "x", 1, 9000);
        final Settlement o = outpost(state, d, "o", 700, "d0", DAY - 40);
        final OutpostRecord r = Outposts.record(state, o);
        r.lowMoraleDays = 2;
        assertFalse(Fates.givesUp(C.outpostRules(), d, r));
        r.lowMoraleDays = 3;
        assertTrue(Fates.givesUp(C.outpostRules(), d, r), "3 days below morale 20 (9.2)");
        // Nobody at war with d: no captor, whoever is near.
        assertNull(Fates.surrenderTo(state, o, d, Map.of("a", 40, "x", 90)));
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        assertNotNull(Wars.declare(state, C, a, d, "claim", Cession.BORDER_SETTLEMENT, DAY, S, (k, y, z) -> true).war());
        assertEquals("a", Fates.surrenderTo(state, o, d, Map.of("a", 40, "x", 90)).id, "the faction at war with the owner, not the larger neighbour");
        assertNull(Fates.surrenderTo(state, o, d, Map.of("x", 90)), "the enemy owns nothing within 16 chunks");

        final List<Factions.Change> changes = new ArrayList<>();
        Fates.surrender(state, C, o, d, a, DAY, changes);
        assertEquals("a", o.nation);
        assertEquals("d", r.capturedFrom);
        assertEquals(0, r.lowMoraleDays);
        assertTrue(Wars.hasCasusBelli(state, "d", "a", "claim", DAY));
        assertEquals("surrendered", Fates.drain().get(0).kind());
        assertEquals(2, changes.size());

        // Abandonment: people and stores go home to the parent, the outpost becomes a ruin and leaves the count.
        final Settlement o2 = outpost(state, d, "o2", 2500, "d1", DAY - 40);
        final Settlement d1 = state.settlement("d1");
        final int people = d1.population;
        final double food = d1.stock(Resource.FOOD);
        final int held = Outposts.outposts(state, d).size();
        assertTrue(Fates.abandon(state, o2, "surrendered", DAY));
        assertEquals(SettlementState.RUIN, o2.state);
        assertEquals(people + 4, d1.population);
        assertEquals(food + 12, d1.stock(Resource.FOOD), 1e-9);
        assertEquals(0, o2.population);
        assertEquals(0, o2.stock(Resource.WOOD), 1e-9);
        assertEquals(held - 1, Outposts.outposts(state, d).size());
        assertEquals(FactionEvent.OUTPOST_ABANDONED, d.history.get(d.history.size() - 1).type);
        assertEquals(List.of(new Fates.Change("abandoned", "o2", "d", null, "surrendered", 0, DAY)), Fates.drain());
        assertFalse(Fates.abandon(state, o2, "unpaid", DAY), "a ruin is not abandoned twice");
    }

    @Test
    void anAiOutpostUnpaidForThirtyDaysIsAbandoned()
    {
        final WorldState state = world();
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement o = outpost(state, d, "o", 2500, "d0", DAY - 40);
        final OutpostRecord r = Outposts.record(state, o);
        r.unpaidDays = 29;
        assertFalse(Fates.unpaid(C.outpostRules(), d, r));
        r.unpaidDays = 30;
        assertTrue(Fates.unpaid(C.outpostRules(), d, r));
        d.kind = NationKind.PLAYER;
        assertFalse(Fates.unpaid(C.outpostRules(), d, r), "player factions pay no abstract upkeep");
        assertFalse(Fates.givesUp(C.outpostRules(), d, r), "player garrisons never give up (D-O68)");
        o.state = SettlementState.MATERIALIZING;
        assertFalse(Fates.abandon(state, o, "abandoned", DAY), "never while its colony is being pasted (part 2: a real one is)");
    }

    /** Phase 5b part 3 (D-O109): an outpost left with one person is abandoned at dawn with a fate, not ruined silently. */
    @Test
    void aDepopulatedOutpostIsAbandonedAtDawnWithItsPeopleSentHome()
    {
        final WorldState state = world();
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement o = outpost(state, d, "o", 2500, "d0", DAY - 40);
        final Settlement o2 = outpost(state, d, "o2", 2900, "d0", DAY - 40);
        o.population = 1;
        o2.population = 2;
        assertTrue(Fates.depopulated(o));
        assertFalse(Fates.depopulated(o2), "two people still hold it (EconomyRules.ABANDON_POPULATION)");
        final Settlement home = Fates.home(state, o);
        final int people = home.population;
        final List<Factions.Change> posted = new ArrayList<>();
        assertTrue(Fates.dawn(state, C, (s, radius) -> Map.of(), DAY, posted::addAll), "a ruin was made");
        assertEquals(SettlementState.RUIN, o.state);
        assertEquals(people + 1, home.population, "the last one goes home");
        assertTrue(Outposts.isOutpost(o2) && o2.state != SettlementState.RUIN);
        assertEquals(List.of(new Fates.Change("abandoned", "o", "d", null, "depopulated", 0, DAY)), Fates.drain());
        assertEquals(FactionEvent.OUTPOST_ABANDONED, d.history.get(d.history.size() - 1).type);
        assertFalse(Fates.depopulated(o), "a ruin is not abandoned again");
    }

    @Test
    void anAiFactionChartersAnOutpostWithARoadAfterTenDaysWithTwiceTheCost()
    {
        final WorldState state = world();
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement o = outpost(state, d, "o", 2500, "d0", DAY - 9);
        final Settlement o2 = outpost(state, d, "o2", 2900, "d0", DAY - 30);
        Treasury.income(state, d, 250, DAY, Category.ADMIN);
        assertEquals("road", Fates.charterBlock(state, d, o, DAY));
        // Roads: d1 - o (open), o - o2 (open); o2 reaches d1 over the outpost o.
        d.roads.add(new FactionRoad("d1", "o", DAY - 20, DAY - 5));
        d.roads.add(new FactionRoad("o", "o2", DAY - 20, DAY + 3));
        assertEquals("days", Fates.charterBlock(state, d, o, DAY), "held 9 of 10 days");
        assertEquals("road", Fates.charterBlock(state, d, o2, DAY), "its road is still being built");
        assertEquals(null, Fates.charterBlock(state, d, o, DAY + 1));
        Fates.settings = new Fates.Settings(true, false, 10, 100, true, false, false);
        assertEquals("off", Fates.charterBlock(state, d, o, DAY + 1));
        Fates.settings = Fates.Settings.defaults();

        // 11.4: 2 x 100 needed; 250 is enough, 100 is paid.
        final double before = Treasury.funds(state, d, DAY + 1);
        final Settlement chartered = Fates.aiCharter(state, C.outpostRules(), d, DAY + 1);
        assertNotNull(chartered);
        assertEquals("o", chartered.id, "the first outpost whose conditions hold");
        assertFalse(Outposts.isOutpost(o));
        assertNull(o.role);
        assertNull(Outposts.record(state, o), "no longer an outpost's record");
        assertEquals(DAY + 1, Outposts.chartered(state, o).charteredDay, "the record is kept with the charter day (9.4)");
        assertEquals(before - 100, Treasury.funds(state, d, DAY + 1), 1e-6);
        assertEquals(FactionEvent.OUTPOST_CHARTERED, d.history.get(d.history.size() - 1).type);
        assertEquals("chartered", Fates.drain().get(0).kind());
        // o2's road now runs to a full settlement (o), but 150 is less than 2 x 100.
        d.roads.get(1).doneDay = DAY;
        assertNull(Fates.charterBlock(state, d, o2, DAY + 1));
        assertNull(Fates.aiCharter(state, C.outpostRules(), d, DAY + 1), "150 is below 2 x the cost");
        assertTrue(Outposts.isOutpost(o2));
    }
}
