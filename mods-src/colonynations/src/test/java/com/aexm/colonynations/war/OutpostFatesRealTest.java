package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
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

import static com.aexm.colonynations.war.WarsTest.DAY;
import static com.aexm.colonynations.war.WarsTest.faction;
import static com.aexm.colonynations.war.WarsTest.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Outposts Phase 5a part 2 (docs/outposts/design.md 9.1 to 9.3) and part 3 (9.4, D-O99): the faction-record side for
 * outposts with a real colony. The colony side (owner, ranks, citizens) runs on the server ({@code core/OutpostFates}) and is covered by
 * GameTests.
 */
class OutpostFatesRealTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings PS = Wars.Settings.defaults().withPlayers(true, false, false);
    private static final Diplomacy.Hostility ALLOW = (k, x, y) -> true;
    private static final Fates.Settings REAL = Fates.Settings.defaults().withRealColonies(true);

    private final Cession.Listener listener = Fates.listener(() -> C);

    @BeforeEach
    void hooks()
    {
        Cession.outpostRule = Fates.RULE;
        Cession.LISTENERS.add(listener);
        Fates.drain();
        Fates.drainFactions();
    }

    @AfterEach
    void reset()
    {
        Cession.LISTENERS.remove(listener);
        Cession.reset();
        Capitals.reset();
        Fates.settings = Fates.Settings.defaults();
        Fates.drain();
        Fates.drainFactions();
    }

    /** A real outpost colony of {@code n} at block x (z 0). */
    private static Settlement realOutpost(final WorldState state, final Nation n, final String id, final int x, final String parent, final int colony)
    {
        final Settlement s = WarsTest.hamlet(id, n.id, x);
        s.kind = Outposts.KIND;
        s.role = Outposts.ROLE;
        s.state = SettlementState.REAL;
        s.colonyId = colony;
        s.population = 5;
        s.playerOwned = !n.isAi();
        s.ownerUuid = n.isAi() ? null : n.ownerUuid;
        state.settlements.put(id, s);
        n.settlements.add(id);
        final OutpostRecord r = new OutpostRecord();
        r.parent = parent;
        r.foundedDay = DAY - 20;
        r.heldSince = DAY - 20;
        r.purpose = n.isAi() ? "resource" : "player";
        state.outposts.put(id, r);
        return s;
    }

    @Test
    void aRealOutpostChangesHandsBetweenAiFactionsOnlyWhereTheServerHandsItOver()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement o = realOutpost(state, d, "o", 1500, "d0", 7);
        assertFalse(Cession.capture(state, a, d, o, DAY), "without a server that hands colonies over, a real one stays");
        Fates.settings = REAL;
        o.state = SettlementState.MATERIALIZING;
        assertFalse(Cession.capture(state, a, d, o, DAY), "never while it is being pasted");
        o.state = SettlementState.REAL;
        assertTrue(Cession.capture(state, a, d, o, DAY));
        assertEquals("a", o.nation);
        assertFalse(o.playerOwned);
        assertEquals("d", Outposts.record(state, o).capturedFrom);
        assertEquals(List.of(new Fates.Change("captured", "o", "d", "a", null, 0, DAY)), Fates.drain());
        // A full real settlement still never changes hands (R-C42 is unchanged for anything but an outpost).
        final Settlement full = state.settlement("d1");
        full.state = SettlementState.REAL;
        assertFalse(Cession.capture(state, a, d, full, DAY));
    }

    @Test
    void aPlayersFactionTakesTheAiOutpostWhoseTownHallItHeld()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 3000);
        final Nation p = PlayerWarsTest.player(state, "p", 0, 1);
        final Settlement o = realOutpost(state, a, "o", 2000, "a0", 9);
        final Settlement simulated = realOutpost(state, a, "s", 2500, "a0", -1);
        simulated.state = SettlementState.ABSTRACT;
        final War w = Wars.declare(state, C, a, p, null, "tribute", DAY, PS, ALLOW).war();
        assertNotNull(w);
        Fates.settings = REAL;
        final double before = w.score;
        Sieges.captured(state, w, p, a, o, DAY);
        assertTrue(Fates.capturedInWar(state, C, w, p, a, o, DAY));
        assertEquals("p", o.nation);
        assertTrue(o.playerOwned);
        assertEquals(p.ownerUuid, o.ownerUuid, "held through the Sovereign");
        assertTrue(p.settlements.contains("o"));
        assertFalse(a.settlements.contains("o"));
        assertFalse(Wars.occupied(state, "o"), "taken, not occupied");
        assertEquals(before - Wars.SIEGE_WON, w.score, 1e-9, "the capture still counts +15 for the player's side (the defender here)");
        assertTrue(Wars.hasCasusBelli(state, "a", "p", "claim", DAY), "settlement_lost gives the AI a claim");
        assertFalse(Fates.drainFactions().isEmpty(), "the faction changes wait for the server");
        assertEquals(List.of(new Fates.Change("captured", "o", "a", "p", null, 0, DAY)), Fates.drain());
        // A simulated outpost (no colony to hand over) stays occupied: a player's faction holds only real colonies.
        Sieges.captured(state, w, p, a, simulated, DAY);
        assertFalse(Fates.capturedInWar(state, C, w, p, a, simulated, DAY));
        assertTrue(w.heldBy("p").contains("s"));
        assertEquals("a", simulated.nation);
    }

    @Test
    void anAiBesiegesAPlayersOutpostAndTakesIt()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 3000);
        final Nation p = PlayerWarsTest.player(state, "p", 0, 1);
        final Settlement o = realOutpost(state, p, "o", 1000, "p0", 11);
        final War w = Wars.declare(state, C, a, p, null, "tribute", DAY, PS, ALLOW).war();
        assertNotNull(w);
        assertNull(Sieges.outpostTarget(state, a, p), "no server to hand the colony over");
        Fates.settings = REAL;
        assertSame(o, Sieges.outpostTarget(state, a, p));
        Fates.settings = new Fates.Settings(true, true, 10, 100, false, false, true);
        assertNull(Sieges.outpostTarget(state, a, p), "aiCapturesPlayerOutposts off");
        Fates.settings = REAL;
        assertNull(Sieges.outpostTarget(state, p, a), "only an AI besieges a player's outpost this way");

        final double start = w.score;
        final Wars.News held = Sieges.besiegeOutpost(state, C, w, a, p, o, 10, 10, 0.999, DAY);
        assertEquals(Wars.Kind.SIEGE_LOST, held.kind());
        assertEquals("p", o.nation);
        assertEquals(start + Wars.SIEGE_LOST, w.score, 1e-9);
        final Wars.News taken = Sieges.besiegeOutpost(state, C, w, a, p, o, 10, 10, 0.0, DAY);
        assertEquals(Wars.Kind.SIEGE_WON, taken.kind());
        assertEquals("o", taken.detail());
        assertEquals("a", o.nation);
        assertFalse(o.playerOwned);
        assertNull(o.ownerUuid);
        assertEquals(start + Wars.SIEGE_LOST + Wars.SIEGE_WON, w.score, 1e-9);
        assertFalse(Wars.occupied(state, "o"));
        assertEquals(2, w.sieges);
        assertEquals(List.of(new Fates.Change("captured", "o", "p", "a", null, 0, DAY)), Fates.drain());
        assertNull(Sieges.outpostTarget(state, a, p), "the player keeps its last settlement");
    }

    @Test
    void anOutpostThatWasItsFactionsCapitalPassesTheCapitalOn()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 1, 0);
        final Nation d = faction(state, "d", 1, 2000);
        realOutpost(state, d, "o", 1500, "d0", 5);
        d.capital = "o";
        Fates.settings = REAL;
        final List<Factions.Change> changes = new ArrayList<>();
        Fates.transfer(state, C, state.settlement("o"), d, a, "surrendered", DAY, changes);
        assertEquals("d0", d.capital, "the capital passes to the faction's standing settlement (spec 08 section 1.3)");
        assertEquals("a", state.settlement("o").nation);
        assertTrue(changes.size() > 2, "the cession's changes and the capital's");
    }

    @Test
    void aRealOutpostIsAbandonedAsARuinAndItsPeopleAreLeftToTheServer()
    {
        final WorldState state = world();
        final Nation d = faction(state, "d", 1, 2000);
        final Settlement o = realOutpost(state, d, "o", 1500, "d0", 5);
        o.setStock(Resource.FOOD, 12);
        o.state = SettlementState.MATERIALIZING;
        assertFalse(Fates.abandon(state, o, "abandoned", DAY), "not while it is being pasted");
        o.state = SettlementState.REAL;
        final int parentPeople = state.settlement("d0").population;
        assertTrue(Fates.abandon(state, o, "abandoned", DAY));
        assertEquals(SettlementState.RUIN, o.state);
        assertEquals(parentPeople, state.settlement("d0").population, "citizens are moved by the server, not counted here");
        assertEquals(12, o.stock(Resource.FOOD), 1e-9, "a real colony's stores are its own blocks and containers");
        assertSame(state.settlement("d0"), Fates.home(state, o));
        assertEquals(List.of(new Fates.Change("abandoned", "o", "d", null, "abandoned", 0, DAY)), Fates.drain());
        assertFalse(Fates.abandon(state, o, "abandoned", DAY), "a ruin is not abandoned twice");
    }

    @Test
    void aPlayersOutpostGivesUpOnlyWithPlayerSurrender()
    {
        final WorldState state = world();
        final Nation p = PlayerWarsTest.player(state, "p", 0, 1);
        final Nation a = faction(state, "a", 1, 3000);
        final OutpostRecord r = new OutpostRecord();
        r.lowMoraleDays = 5;
        assertFalse(Fates.givesUp(C.outpostRules(), p, r), "playerSurrender is off by default (D-O16)");
        assertTrue(Fates.givesUp(C.outpostRules(), a, r));
        Fates.settings = new Fates.Settings(true, true, 10, 100, true, true, true);
        assertTrue(Fates.givesUp(C.outpostRules(), p, r));
    }

    @Test
    void aRealOutpostIsCharteredOnlyWhereTheServerLiftsItsCap()
    {
        final WorldState state = world();
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement o = realOutpost(state, d, "o", 2500, "d1", 11);
        d.roads.add(new FactionRoad("d1", "o", DAY - 30, DAY - 15));
        Treasury.income(state, d, 250, DAY, Category.ADMIN);
        assertEquals("real", Fates.charterBlock(state, d, o, DAY), "without a server that lifts the cap, a real one stays an outpost");
        Fates.settings = REAL;
        o.state = SettlementState.MATERIALIZING;
        assertEquals("materializing", Fates.charterBlock(state, d, o, DAY));
        o.state = SettlementState.REAL;
        assertNull(Fates.charterBlock(state, d, o, DAY));
        assertSame(o, Fates.aiCharter(state, C.outpostRules(), d, DAY), "11.4: 250 is at least 2 x 100");
        assertFalse(Outposts.isOutpost(o));
        assertEquals(11, o.colonyId, "the colony stays; the server lifts its cap");
        assertEquals(DAY, Outposts.chartered(state, o).charteredDay);
        assertEquals(List.of(new Fates.Change("chartered", "o", "d", "d", null, 100, DAY)), Fates.drain());
    }

    @Test
    void aSovereignChartersAPlayersOutpostWithEmeraldItems()
    {
        final WorldState state = world();
        final Nation p = PlayerWarsTest.player(state, "p", 0, 1);
        final Nation a = faction(state, "a", 1, 3000);
        final Settlement o = realOutpost(state, p, "o", 600, "p0", 2);
        final String sovereign = p.ownerUuid;
        Fates.settings = REAL;
        assertEquals(100, Fates.charterItems());
        assertEquals("off", Fates.playerCharterBlock(state, a, sovereign, o, DAY, 500), "an AI faction charters on its council day");
        assertEquals("off", Fates.playerCharterBlock(state, p, sovereign, state.settlement("a0"), DAY, 500), "not the faction's outpost");
        assertEquals("rank", Fates.playerCharterBlock(state, p, "00000000-0000-0000-0000-000000000099", o, DAY, 500));
        o.cutOff = true;
        assertEquals("road", Fates.playerCharterBlock(state, p, sovereign, o, DAY, 500), "a player's faction needs only not to be cut off");
        o.cutOff = false;
        Outposts.record(state, o).heldSince = DAY - 9;
        assertEquals("days", Fates.playerCharterBlock(state, p, sovereign, o, DAY, 500), "held 9 of 10 days");
        Outposts.record(state, o).heldSince = DAY - 10;
        assertEquals("emeralds", Fates.playerCharterBlock(state, p, sovereign, o, DAY, 99));
        assertNull(Fates.playerCharterBlock(state, p, sovereign, o, DAY, 100));
        final double funds = Treasury.funds(state, p, DAY);
        assertTrue(Fates.completeCharter(state, p, o, DAY, 100));
        assertEquals(funds, Treasury.funds(state, p, DAY), 1e-9, "the player pays in emerald items, not from an abstract treasury");
        assertFalse(Outposts.isOutpost(o));
        assertTrue(o.playerOwned);
        assertEquals(FactionEvent.OUTPOST_CHARTERED, p.history.get(p.history.size() - 1).type);
        assertEquals(List.of(new Fates.Change("chartered", "o", "p", "p", null, 100, DAY)), Fates.drain());
        assertFalse(Fates.completeCharter(state, p, o, DAY, 100), "a settlement is not chartered twice");
        assertEquals("off", Fates.playerCharterBlock(state, p, sovereign, o, DAY, 500));
    }

    @Test
    void aSovereignAbandonsAPlayersOutpostOnlyWhereItsPeopleHaveAHome()
    {
        final WorldState state = world();
        final Nation p = PlayerWarsTest.player(state, "p", 0, 1);
        final Settlement o = realOutpost(state, p, "o", 600, "p0", 2);
        final String sovereign = p.ownerUuid;
        Fates.settings = REAL;
        assertEquals("rank", Fates.playerAbandonBlock(state, p, "00000000-0000-0000-0000-000000000099", o));
        o.state = SettlementState.MATERIALIZING;
        assertEquals("materializing", Fates.playerAbandonBlock(state, p, sovereign, o));
        o.state = SettlementState.REAL;
        assertNull(Fates.playerAbandonBlock(state, p, sovereign, o));
        assertSame(state.settlement("p0"), Fates.home(state, o));
        // With its home colony gone, nobody would take the people in: the button refuses rather than leave them behind.
        state.settlement("p0").state = SettlementState.RUIN;
        assertNull(Fates.home(state, o));
        assertEquals("no_home", Fates.playerAbandonBlock(state, p, sovereign, o));
        state.settlement("p0").state = SettlementState.REAL;
        assertTrue(Fates.abandon(state, o, "abandoned", DAY));
        assertEquals("ruin", Fates.playerAbandonBlock(state, p, sovereign, o));
        assertEquals(List.of(new Fates.Change("abandoned", "o", "p", null, "abandoned", 0, DAY)), Fates.drain());
    }
}
