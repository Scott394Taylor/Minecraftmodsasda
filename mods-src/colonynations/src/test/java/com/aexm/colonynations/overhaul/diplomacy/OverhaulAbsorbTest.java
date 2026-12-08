package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 3d (docs/overhaul/design.md 8.15, Scott's answer to Q-V8): a player's faction absorbs a smaller
 * allied AI faction. The player rules and their refusals; the player's colonies counted live; the merger making real
 * towns the player's at once and towns without a colony once they materialize; the AI never absorbs a player.
 */
class OverhaulAbsorbTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 120;

    private WorldState state;
    private Nation player;
    private Nation ai;

    @BeforeEach
    void setUp()
    {
        Confederation.settings = Confederation.Settings.defaults();
        Confederation.drain();
        Confederation.livePeople = null;
        state = new WorldState();
        state.nextId = 10;
        player = new Nation();
        player.id = "p1";
        player.kind = NationKind.PLAYER;
        player.name = "Player";
        player.ownerUuid = "u1";
        state.nations.put(player.id, player);
        ai = new Nation();
        ai.id = "n2";
        ai.kind = NationKind.AI;
        ai.name = "Vale";
        ai.culture = "valeborn";
        ai.government = "monarchy";
        state.nations.put(ai.id, ai);
        final Settlement home = town("sp", player, 100, 5);
        home.playerOwned = true;
        home.ownerUuid = "u1";
        player.capital = home.id;
        ai.capital = town("s2", ai, 20, 7).id;
        final Settlement planned = town("s2b", ai, 10, -1);
        planned.state = SettlementState.ABSTRACT;
        final Treaty t = new Treaty();
        t.id = "t0";
        t.type = "alliance";
        t.a = "p1";
        t.b = "n2";
        t.signedDay = 0;
        state.treaties.add(t);
        final Relation r = state.relationOrCreate("n2", "p1");
        r.base = 50;
        r.trust = 60;
    }

    @AfterEach
    void tearDown()
    {
        Confederation.settings = Confederation.Settings.off();
        Confederation.livePeople = null;
        Confederation.drain();
    }

    private Settlement town(final String id, final Nation n, final int population, final int colony)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.state = SettlementState.REAL;
        s.population = population;
        s.colonyId = colony;
        state.settlements.put(id, s);
        n.settlements.add(id);
        return s;
    }

    @Test
    void playerMayAbsorbWithoutTheKinRule()
    {
        assertNull(Confederation.check(state, C, player, ai, DAY), "a player's faction has no culture; the kin rule does not apply");
        assertEquals(Confederation.KEY + "refuse.player", Confederation.check(state, C, ai, player, DAY), "the AI never absorbs a player");
    }

    @Test
    void refusals()
    {
        assertEquals(Confederation.KEY + "refuse.bond", Confederation.check(state, C, player, ai, 89));

        Confederation.settings = new Confederation.Settings(true, Confederation.Rule.CULTURE, 0.25, false);
        assertEquals(Confederation.KEY + "refuse.player_off", Confederation.check(state, C, player, ai, DAY));
        Confederation.settings = Confederation.Settings.defaults();

        state.relation("n2", "p1").base = 0;
        assertEquals(Confederation.KEY + "refuse.player_standing", Confederation.check(state, C, player, ai, DAY));
        state.relation("n2", "p1").base = 50;

        state.settlement("s2").population = 45;
        assertEquals(Confederation.KEY + "refuse.size", Confederation.check(state, C, player, ai, DAY), "55 is more than half of 100");
        state.settlement("s2").population = 20;

        final War w = new War();
        w.id = "w1";
        w.attacker = "p1";
        w.defender = "n9";
        state.wars.add(w);
        assertEquals(Confederation.KEY + "refuse.war", Confederation.check(state, C, player, ai, DAY));
        state.wars.clear();

        ai.minor = true;
        assertEquals(Confederation.KEY + "refuse.minor", Confederation.check(state, C, player, ai, DAY));
    }

    @Test
    void playerColoniesCountLive()
    {
        state.settlement("sp").population = 0;
        assertEquals(Confederation.KEY + "refuse.size", Confederation.check(state, C, player, ai, DAY), "the record alone shows no people");
        Confederation.livePeople = s -> "sp".equals(s.id) ? 100 : -1;
        assertEquals(100, Confederation.people(state, player));
        assertEquals(30, Confederation.people(state, ai), "AI towns keep their record's number");
        assertNull(Confederation.check(state, C, player, ai, DAY));
    }

    @Test
    void mergeMakesTheTownsThePlayers()
    {
        ai.treasury.put(Treasury.CURRENCY, 30.0);
        assertEquals(2, Confederation.merge(state, player, ai, DAY, 100));
        assertTrue(ai.ended());
        assertEquals(List.of("sp", "s2", "s2b"), player.settlements);

        final Settlement real = state.settlement("s2");
        assertTrue(real.playerOwned, "a real colony is the player's at once");
        assertEquals("u1", real.ownerUuid);
        final Settlement planned = state.settlement("s2b");
        assertFalse(planned.playerOwned, "a town without a colony stays AI-run so it can still materialize");
        assertEquals(List.of("s2b"), state.overhaul.diplomacy.absorbed);
        assertTrue(Confederation.settle(state).isEmpty());

        planned.state = SettlementState.REAL;
        planned.colonyId = 9;
        assertEquals(List.of(planned), Confederation.settle(state));
        assertTrue(planned.playerOwned);
        assertEquals("u1", planned.ownerUuid);
        assertTrue(state.overhaul.diplomacy.absorbed.isEmpty());

        assertEquals(30.0, MoneyLedger.record(state).payouts.getOrDefault("p1", 0.0), 1e-9, "the treasury reaches the player as emeralds");
    }

    @Test
    void settleDropsTownsThatAreGoneOrLeft()
    {
        Confederation.merge(state, player, ai, DAY, 100);
        state.settlement("s2b").state = SettlementState.RUIN;
        assertTrue(Confederation.settle(state).isEmpty());
        assertTrue(state.overhaul.diplomacy.absorbed.isEmpty());

        state.overhaul.diplomacy.absorbed.add("gone");
        assertTrue(Confederation.settle(state).isEmpty());
        assertTrue(state.overhaul.diplomacy.absorbed.isEmpty());
    }

    @Test
    void aiNeverAbsorbsAPlayer()
    {
        Confederation.settings = new Confederation.Settings(true, Confederation.Rule.CULTURE, 1.0);
        assertEquals(0, Confederation.day(state, C, 120, 100));
        assertFalse(ai.ended());
        assertEquals(List.of("sp"), player.settlements);
    }
}
