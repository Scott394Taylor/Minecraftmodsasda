package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 3b2 (docs/overhaul/design.md 8.13): a client takes half its master's opinion of third
 * factions; recurring payments are worth 0.8 of their sum, start at signing and are paid every 10 days until done or
 * until the treaty ends; a help request is answered by AI allies, boosts one engagement and names the siege target, and
 * blocks a new one for 10 days; a save round trip; everything neutral while off.
 */
class OverhaulPactsTest
{
    private static final Content C = TestContent.get();
    private static final double EPS = 1e-9;

    private WorldState state;
    private Nation a;
    private Nation b;
    private Nation c;

    @BeforeEach
    void setUp()
    {
        Pacts.settings = Pacts.Settings.defaults();
        Deals.settings = Deals.Settings.defaults();
        state = new WorldState();
        a = nation("n1");
        b = nation("n2");
        c = nation("n3");
        state.nextId = 10;
    }

    @AfterEach
    void tearDown()
    {
        Pacts.settings = Pacts.Settings.off();
        Deals.settings = Deals.Settings.off();
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        Alliances.settings = Alliances.Settings.off();
    }

    private Nation nation(final String id)
    {
        final Nation n = new Nation();
        n.id = id;
        n.kind = NationKind.AI;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        state.nations.put(id, n);
        return n;
    }

    private Treaty treaty(final String type, final String x, final String y, final long signed)
    {
        final Treaty t = new Treaty();
        t.id = "t" + state.treaties.size();
        t.type = type;
        t.a = x;
        t.b = y;
        t.signedDay = signed;
        state.treaties.add(t);
        return t;
    }

    private Relation relation(final Nation x, final Nation y, final double base)
    {
        final Relation r = state.relationOrCreate(x.id, y.id);
        r.base = base;
        return r;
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

    private War war(final Nation attacker, final Nation defender)
    {
        final War w = new War();
        w.id = "w" + state.wars.size();
        w.attacker = attacker.id;
        w.defender = defender.id;
        w.startDay = 0;
        state.wars.add(w);
        return w;
    }

    @Test
    void clientTakesHalfItsMastersOpinion()
    {
        final Treaty v = treaty("vassal_treaty", "n1", "n2", 0);
        v.lord = "n1";
        relation(a, c, -40);
        final Relation bc = relation(b, c, 10);
        assertEquals(1, Pacts.clients(state, 0));
        final var m = Pacts.modifier(bc);
        assertNotNull(m);
        assertEquals(-20, m.amount, EPS);
        assertEquals(-10, com.aexm.colonynations.diplomacy.Relations.opinion(bc, 0), EPS);
        // the next day the same modifier is updated, not added again
        assertEquals(1, Pacts.clients(state, 1));
        assertEquals(1, bc.modifiers.size());
        // without the treaty the modifier goes
        state.treaties.clear();
        assertEquals(0, Pacts.clients(state, 2));
        assertNull(Pacts.modifier(bc));
    }

    @Test
    void clientNeedsToHaveMetTheThirdFaction()
    {
        final Treaty v = treaty("vassal_treaty", "n1", "n2", 0);
        v.lord = "n1";
        relation(a, c, 50);
        assertEquals(0, Pacts.clients(state, 0));
        assertNull(state.relation("n2", "n3"));
    }

    @Test
    void recurringWorthAndInstallments()
    {
        assertEquals(40, Pacts.worth(10, 5), EPS);
        assertEquals(40, Pacts.equivalent(10, 5));
        assertEquals(5, Deals.installments(10, Pacts.INSTALLMENTS));
        assertEquals(5, Deals.installments(20, Pacts.INSTALLMENTS));
        assertEquals(1, Deals.installments(25, Pacts.INSTALLMENTS), "125 is over the cap of 100");
        assertEquals(1, Deals.installments(10, 1));
        Pacts.settings = new Pacts.Settings(true, true, false);
        assertEquals(1, Deals.installments(10, Pacts.INSTALLMENTS));
    }

    @Test
    void planPaysEveryTenDaysUntilDone()
    {
        treaty("trade_agreement", "n1", "n2", 0);
        a.treasury.put(Treasury.CURRENCY, 100.0);
        Pacts.start(state, a, b, "trade_agreement", 10, 0);
        assertEquals(1, Pacts.payDue(state, 0, 100));
        assertEquals(90, Treasury.funds(state, a, 0), EPS);
        assertEquals(10, Treasury.funds(state, b, 0), EPS);
        assertEquals(0, Pacts.payDue(state, 9, 100));
        for (long day = 10; day <= 40; day += 10)
        {
            assertEquals(1, Pacts.payDue(state, day, 100));
        }
        assertEquals(50, Treasury.funds(state, a, 40), EPS);
        assertTrue(Pacts.plans(state, "n1").isEmpty(), "the plan ends after five payments");
    }

    @Test
    void planEndsWithItsTreaty()
    {
        final Treaty t = treaty("trade_agreement", "n1", "n2", 0);
        a.treasury.put(Treasury.CURRENCY, 100.0);
        Pacts.start(state, a, b, "trade_agreement", 10, 0);
        assertEquals(1, Pacts.payDue(state, 0, 100));
        t.expiresDay = 5;
        assertEquals(0, Pacts.payDue(state, 10, 100));
        assertTrue(Pacts.plans(state, "n1").isEmpty());
        assertEquals(90, Treasury.funds(state, a, 10), EPS);
    }

    @Test
    void playerPlanBecomesDues()
    {
        a.kind = NationKind.PLAYER;
        a.ownerUuid = "u1";
        treaty("trade_agreement", "n1", "n2", 0);
        Pacts.start(state, a, b, "trade_agreement", 5, 0);
        assertEquals(1, Pacts.payDue(state, 0, 100));
        assertEquals(1, com.aexm.colonynations.economy.treasury.Dues.of(state, "n1").size());
        assertEquals(0, Treasury.funds(state, b, 0), EPS, "a player's payment is owed, paid by action");
    }

    @Test
    void helpRequestBoostsOneEngagementAndNamesTheTarget()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        final War w = war(a, b);
        w.attackerAllies.add("n3");
        town("s_a", a, 20);
        town("s_c", c, 40);
        final Settlement big = town("s_b1", b, 50);
        final Settlement small = town("s_b2", b, 5);
        b.capital = big.id;
        relation(c, a, 10);
        assertSame(small, Pacts.weakest(state, w, b));
        assertNull(Pacts.ask(state, w, "n1", small.id, 0, 100));
        final Pacts.Request r = Pacts.request(state, w, "n1");
        assertEquals(List.of("n3"), r.accepted);
        assertEquals("colonynations.overhaul.pact.request.open", Pacts.ask(state, w, "n1", small.id, 0, 100));
        final Pacts.Boost boost = Pacts.engagement(state, C, w, a, b, 1);
        assertEquals((1 - Wars.ALLY_SHARE) * Wars.strength(state, C, c), boost.attacker(), 0.01);
        assertEquals(0, boost.defender(), EPS);
        assertEquals(small.id, boost.target());
        assertSame(small, Pacts.target(state, w, b, boost, big));
        // used: the next engagement has no boost, and no new request until ten days pass
        assertEquals(0, Pacts.engagement(state, C, w, a, b, 2).attacker(), EPS);
        assertEquals("colonynations.overhaul.pact.request.open", Pacts.ask(state, w, "n1", small.id, 3, 100));
        // after ten days the spent request goes; n1 (AI) is still the weaker side, so it asks again at once
        assertEquals(1, Pacts.day(state, C, 11, 100));
        final Pacts.Request again = Pacts.request(state, w, "n1");
        assertEquals(11, again.day);
        assertFalse(again.used);
    }

    @Test
    void alliesWhoDislikeTheAskerRefuse()
    {
        final War w = war(a, b);
        w.attackerAllies.add("n3");
        final Settlement t = town("s_b", b, 10);
        relation(c, a, -5);
        assertNull(Pacts.ask(state, w, "n1", t.id, 0, 100));
        final Pacts.Request r = Pacts.request(state, w, "n1");
        assertTrue(r.accepted.isEmpty());
        assertEquals(List.of("n3"), r.refused);
        assertEquals(0, Pacts.engagement(state, C, w, a, b, 1).attacker(), EPS);
    }

    @Test
    void requestChecks()
    {
        final War w = war(a, b);
        final Settlement t = town("s_b", b, 10);
        final Settlement own = town("s_a", a, 10);
        assertEquals("colonynations.overhaul.pact.request.no_allies", Pacts.ask(state, w, "n1", t.id, 0, 100));
        w.attackerAllies.add("n3");
        assertEquals("colonynations.overhaul.pact.request.target", Pacts.ask(state, w, "n1", own.id, 0, 100));
        assertEquals("colonynations.overhaul.pact.request.no_war", Pacts.ask(state, w, "n2x", t.id, 0, 100));
        w.endDay = 1;
        assertEquals("colonynations.overhaul.pact.request.no_war", Pacts.ask(state, w, "n1", t.id, 2, 100));
    }

    @Test
    void losingAiAsksByItself()
    {
        final War w = war(a, b);
        w.defenderAllies.add("n3");
        town("s_a", a, 100);
        town("s_b", b, 5);
        town("s_c", c, 5);
        relation(c, b, 10);
        assertEquals(1, Pacts.day(state, C, 0, 100));
        final Pacts.Request r = Pacts.request(state, w, "n2");
        assertNotNull(r);
        assertEquals("s_a", r.target);
        assertEquals(0, Pacts.day(state, C, 1, 100), "one request at a time");
        assertNull(Pacts.request(state, w, "n1"), "the winning side does not ask");
    }

    @Test
    void saveRoundTrip()
    {
        treaty("trade_agreement", "n1", "n2", 0);
        Pacts.start(state, a, b, "trade_agreement", 10, 3);
        final War w = war(a, b);
        w.attackerAllies.add("n3");
        final Settlement t = town("s_b", b, 10);
        relation(c, a, 10);
        Pacts.ask(state, w, "n1", t.id, 0, 100);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), warn -> { });
        assertEquals(1, back.overhaul.diplomacy.plans.size());
        final Pacts.Plan p = back.overhaul.diplomacy.plans.get(0);
        assertEquals(10, p.amount);
        assertEquals(Pacts.INSTALLMENTS, p.left);
        assertEquals(3, p.next);
        assertEquals(1, back.overhaul.diplomacy.help.size());
        assertEquals(List.of("n3"), back.overhaul.diplomacy.help.get(0).accepted);
    }

    @Test
    void offIsNeutral()
    {
        Pacts.settings = Pacts.Settings.off();
        final Treaty v = treaty("vassal_treaty", "n1", "n2", 0);
        v.lord = "n1";
        relation(a, c, -40);
        relation(b, c, 10);
        assertEquals(0, Pacts.clients(state, 0));
        assertFalse(Pacts.recurring());
        assertEquals(0, Pacts.payDue(state, 0, 100));
        final War w = war(a, b);
        w.attackerAllies.add("n3");
        final Settlement t = town("s_b", b, 10);
        assertEquals("colonynations.overhaul.pact.request.off", Pacts.ask(state, w, "n1", t.id, 0, 100));
        assertSame(Pacts.Boost.NONE, Pacts.engagement(state, C, w, a, b, 0));
        assertEquals(0, Pacts.day(state, C, 0, 100));
    }
}
