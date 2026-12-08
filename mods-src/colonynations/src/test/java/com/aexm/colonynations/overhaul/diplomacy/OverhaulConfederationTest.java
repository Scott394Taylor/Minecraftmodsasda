package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.CaptiveGroup;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 3c (docs/overhaul/design.md 8.14): confederation. Who is larger; every refusal; the merger
 * moving settlements, treasury, captives and treaties and ending the smaller faction; the AI's check every 30 days;
 * off is neutral.
 */
class OverhaulConfederationTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 120;

    private WorldState state;
    private Nation big;
    private Nation small;
    private Nation third;

    @BeforeEach
    void setUp()
    {
        Confederation.settings = Confederation.Settings.defaults();
        Confederation.drain();
        state = new WorldState();
        state.nextId = 10;
        big = nation("n1", "valeborn", "monarchy");
        small = nation("n2", "valeborn", "polis");
        third = nation("n3", "northfolk", "jarldom");
        big.capital = town("s1", big, 100).id;
        town("s1b", big, 40);
        small.capital = town("s2", small, 50).id;
        third.capital = town("s3", third, 60).id;
        treaty("alliance", "n1", "n2", 0);
        friendly("n1", "n2");
    }

    @AfterEach
    void tearDown()
    {
        Confederation.settings = Confederation.Settings.off();
        Confederation.drain();
    }

    private Nation nation(final String id, final String culture, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.kind = NationKind.AI;
        n.name = id;
        n.culture = culture;
        n.government = government;
        state.nations.put(id, n);
        return n;
    }

    private Settlement town(final String id, final Nation n, final int population)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.state = SettlementState.REAL;
        s.population = population;
        state.settlements.put(id, s);
        n.settlements.add(id);
        return s;
    }

    private Treaty treaty(final String type, final String a, final String b, final long signed)
    {
        final Treaty t = new Treaty();
        t.id = "t" + state.treaties.size();
        t.type = type;
        t.a = a;
        t.b = b;
        t.signedDay = signed;
        state.treaties.add(t);
        return t;
    }

    private void friendly(final String a, final String b)
    {
        final Relation r = state.relationOrCreate(a, b);
        r.base = 50;
        r.trust = 60;
    }

    @Test
    void largerHasMorePeople()
    {
        assertSame(big, Confederation.larger(state, big, small));
        assertSame(big, Confederation.larger(state, small, big));
        assertEquals(140, Confederation.people(state, big));
    }

    @Test
    void mayConfederateAfterNinetyDaysOfAlliance()
    {
        assertNull(Confederation.check(state, C, big, small, DAY));
        assertEquals(Confederation.KEY + "refuse.bond", Confederation.check(state, C, big, small, 89));
    }

    @Test
    void refusals()
    {
        assertEquals(Confederation.KEY + "refuse.size", Confederation.check(state, C, small, big, DAY));
        state.settlement("s2").population = 80;
        assertEquals(Confederation.KEY + "refuse.size", Confederation.check(state, C, big, small, DAY), "80 is more than half of 140");
        state.settlement("s2").population = 50;

        small.culture = "northfolk";
        assertEquals(Confederation.KEY + "refuse.kin_culture", Confederation.check(state, C, big, small, DAY));
        Confederation.settings = new Confederation.Settings(true, Confederation.Rule.GOVERNMENT, 0.25);
        assertEquals(Confederation.KEY + "refuse.kin_government", Confederation.check(state, C, big, small, DAY));
        small.government = "monarchy";
        assertNull(Confederation.check(state, C, big, small, DAY), "same government under the alternative rule");
        Confederation.settings = Confederation.Settings.defaults();
        small.culture = "valeborn";

        state.relation("n1", "n2").base = 0;
        assertEquals(Confederation.KEY + "refuse.standing", Confederation.check(state, C, big, small, DAY));
        state.relation("n1", "n2").base = 50;

        final War w = new War();
        w.id = "w1";
        w.attacker = "n2";
        w.defender = "n3";
        state.wars.add(w);
        assertEquals(Confederation.KEY + "refuse.war", Confederation.check(state, C, big, small, DAY));
        state.wars.clear();

        final Treaty v = treaty("vassal_treaty", "n3", "n2", 0);
        v.lord = "n3";
        assertEquals(Confederation.KEY + "refuse.vassal", Confederation.check(state, C, big, small, DAY));
        state.treaties.remove(v);

        small.kind = NationKind.PLAYER;
        assertEquals(Confederation.KEY + "refuse.player", Confederation.check(state, C, big, small, DAY));
        small.kind = NationKind.AI;
        small.minor = true;
        assertEquals(Confederation.KEY + "refuse.minor", Confederation.check(state, C, big, small, DAY));
    }

    @Test
    void aLordMayAbsorbItsVassal()
    {
        state.treaties.clear();
        final Treaty v = treaty("vassal_treaty", "n1", "n2", 0);
        v.lord = "n1";
        assertNull(Confederation.check(state, C, big, small, DAY));
    }

    @Test
    void mergeMovesEverythingAndEndsTheSmaller()
    {
        small.treasury.put(Treasury.CURRENCY, 30.0);
        big.treasury.put(Treasury.CURRENCY, 10.0);
        final Treaty trade = treaty("trade_agreement", "n2", "n3", 50);
        final Treaty pact = treaty("non_aggression", "n3", "n2", 50);
        treaty("non_aggression", "n1", "n3", 50);
        final CaptiveGroup g = new CaptiveGroup();
        g.holder = "n2";
        g.home = "s3";
        g.count = 2;
        state.captives.add(g);

        assertEquals(1, Confederation.merge(state, big, small, DAY, 100));
        assertEquals(List.of("s1", "s1b", "s2"), big.settlements);
        assertEquals("n1", state.settlement("s2").nation);
        assertTrue(small.ended());
        assertEquals("n1", trade.a, "the trade agreement passes to the larger faction");
        assertEquals(DAY, pact.expiresDay, "a treaty the larger already has ends");
        assertEquals(DAY, state.treaties.get(0).expiresDay, "the alliance between the two ends");
        assertTrue(state.relation("n1", "n3") != null);
        assertEquals("n1", g.holder);
        assertEquals(40, MoneyLedger.balance(state, Account.faction("n1"), DAY), 1e-9);
        assertEquals(0, MoneyLedger.balance(state, Account.faction("n2"), DAY), 1e-9);
        final List<Factions.Change> changes = Confederation.drain();
        assertTrue(changes.stream().anyMatch(c -> c.type() == Factions.Type.ENDED && "n2".equals(c.faction())));
        assertTrue(Confederation.drain().isEmpty());
        final var log = state.ledgers.get("n1");
        assertEquals(Confederation.LOG, log.get(log.size() - 1).key);
    }

    @Test
    void aiChecksEveryThirtyDays()
    {
        Confederation.settings = new Confederation.Settings(true, Confederation.Rule.CULTURE, 1.0);
        assertEquals(0, Confederation.day(state, C, 121, 100));
        assertFalse(small.ended());
        assertEquals(1, Confederation.day(state, C, 120, 100));
        assertTrue(small.ended());
        assertEquals(0, Confederation.day(state, C, 150, 100), "nothing left to merge");
    }

    @Test
    void rollIsFixedByPairAndDay()
    {
        assertEquals(Confederation.roll("n1", "n2", 120), Confederation.roll("n1", "n2", 120));
        final double r = Confederation.roll("n1", "n2", 120);
        assertTrue(r >= 0 && r < 1);
    }

    @Test
    void offIsNeutral()
    {
        Confederation.settings = Confederation.Settings.off();
        assertEquals(Confederation.KEY + "refuse.off", Confederation.check(state, C, big, small, DAY));
        assertEquals(0, Confederation.day(state, C, 120, 100));
        assertFalse(small.ended());
    }
}
