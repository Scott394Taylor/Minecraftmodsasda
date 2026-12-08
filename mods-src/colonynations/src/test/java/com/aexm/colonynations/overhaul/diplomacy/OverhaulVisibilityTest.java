package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.AgendaDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 2 (docs/overhaul/design.md 8.1, 8.2 and 8.9): visibility levels and their exchanges, 04's
 * intelligence bands, expulsions, leader agendas (public by goal, hidden by traits), their opinion drift and gossip, a
 * save round trip, and that nothing changes while the rules are off.
 */
class OverhaulVisibilityTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 100;

    @BeforeEach
    void on()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.defaults();
        Visibility.settings = Visibility.Settings.defaults();
    }

    @AfterEach
    void off()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        Visibility.settings = Visibility.Settings.off();
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    private static Nation faction(final WorldState state, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    private static Relation meet(final WorldState state, final String x, final String y, final double opinion)
    {
        final Relation r = state.relationOrCreate(x, y);
        r.base = opinion;
        r.trust = 50;
        return r;
    }

    @Test
    void levelsRiseWithExchangesAndSetTheIntelligenceBand()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        faction(state, "b", NationKind.AI);
        a.treasury.put(Treasury.CURRENCY, 100.0);
        assertEquals(Visibility.NONE, Visibility.level(state, "a", "b", DAY), "never met");
        meet(state, "a", "b", 0);
        assertEquals(Visibility.CONTACT, Visibility.level(state, "a", "b", DAY));
        assertEquals(Intel.NONE, intel(state, "a", "b"), "contact: 40% band in place of 04's met = envoys");
        Visibility.settings = Visibility.Settings.off();
        assertEquals(Intel.ENVOYS, intel(state, "a", "b"), "off: 04's own rule");
        Visibility.settings = Visibility.Settings.defaults();

        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "a", "b", DAY, 50));
        assertEquals(95.0, Treasury.funds(state, a, DAY), 1e-9, "the asker paid 5");
        assertEquals(Visibility.DELEGATION, Visibility.level(state, "b", "a", DAY), "the same both ways");
        assertEquals(Intel.ENVOYS, intel(state, "a", "b"));
        assertEquals(Visibility.Verdict.ALREADY, Visibility.check(state, Visibility.Kind.DELEGATION, "b", "a", DAY));

        assertEquals(Visibility.Verdict.NO_HALL, Visibility.check(state, Visibility.Kind.EMBASSY, "a", "b", DAY));
        state.overhaul.diplomacy.envoyHalls = new ArrayList<>(List.of("a", "b"));
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.EMBASSY, "a", "b", DAY, 50));
        assertEquals(80.0, Treasury.funds(state, a, DAY), 1e-9, "the embassy cost 15");
        assertEquals(Visibility.EMBASSY, Visibility.level(state, "a", "b", DAY));
        assertEquals(Intel.TRADE, intel(state, "a", "b"));
        assertTrue(Agendas.knows(state, "a", "b", DAY), "an embassy reveals the hidden agenda");

        Treaties.sign(state, C, C.treaties.get("alliance"), "a", "b", DAY, 50);
        assertEquals(Visibility.SHARED, Visibility.level(state, "a", "b", DAY));
        assertEquals(Intel.ALLIANCE, intel(state, "a", "b"));

        // a trade agreement at contact still gives 04's trade band
        faction(state, "c", NationKind.AI);
        meet(state, "a", "c", 0);
        Treaties.sign(state, C, C.treaties.get("trade_agreement"), "a", "c", DAY, 50);
        assertEquals(Visibility.CONTACT, Visibility.level(state, "a", "c", DAY));
        assertEquals(Intel.TRADE, intel(state, "a", "c"), "04's treaties still raise the band");
    }

    private static Intel intel(final WorldState state, final String a, final String b)
    {
        return Visibility.intelFor(state, C.threat(), a, b, DAY, Treaties.between(state, a, b, DAY), false);
    }

    @Test
    void anAiAnswersByOpinionAndAPlayerPaysByDue()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        faction(state, "p", NationKind.PLAYER);
        meet(state, "a", "p", -30);
        assertEquals(Visibility.Verdict.REFUSED, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "p", "a", DAY, 50),
            "an AI accepts a delegation only at opinion -20 or more");
        state.relation("a", "p").base = -20;
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "p", "a", DAY, 50));
        final List<Due> dues = Dues.of(state, "p");
        assertEquals(1, dues.size(), "the player's faction owes the delegation's cost on its Treasury page");
        assertEquals(5.0, dues.get(0).amount, 1e-9);
        assertEquals(Category.GIFT.id(), dues.get(0).category);
        // an AI asker without the money is refused and pays nothing
        faction(state, "b", NationKind.AI);
        meet(state, "a", "b", 50);
        assertEquals(Visibility.Verdict.POOR, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "a", "b", DAY, 50));
        assertEquals(Visibility.CONTACT, Visibility.level(state, "a", "b", DAY));
        a.treasury.put(Treasury.CURRENCY, 5.0);
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "a", "b", DAY, 50));
        assertEquals(0.0, Treasury.funds(state, a, DAY), 1e-9);
    }

    @Test
    void denouncementWarAndALostEnvoyHallSendThemHome()
    {
        final WorldState state = world();
        for (final String id : List.of("a", "b", "c"))
        {
            faction(state, id, NationKind.AI).treasury.put(Treasury.CURRENCY, 100.0);
        }
        meet(state, "a", "b", 0);
        meet(state, "a", "c", 0);
        meet(state, "b", "c", 20);
        state.overhaul.diplomacy.envoyHalls = new ArrayList<>(List.of("a", "b", "c"));
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "a", "b", DAY, 50));
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "a", "c", DAY, 50));
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "b", "c", DAY, 50));
        assertEquals(Visibility.Verdict.OK, Visibility.exchange(state, C, Visibility.Kind.EMBASSY, "b", "c", DAY, 50));

        assertEquals(Denouncements.Verdict.OK, Denouncements.denounce(state, C, "a", "b", DAY, 50));
        assertEquals(Visibility.CONTACT, Visibility.level(state, "a", "b", DAY), "a denouncement sends delegations home both ways");
        assertEquals(Visibility.Verdict.DENOUNCED, Visibility.check(state, Visibility.Kind.DELEGATION, "b", "a", DAY));

        final War w = new War();
        w.id = "w1";
        w.attacker = "a";
        w.defender = "c";
        w.startDay = DAY;
        state.wars.add(w);
        assertEquals(Visibility.Verdict.AT_WAR, Visibility.check(state, Visibility.Kind.DELEGATION, "c", "a", DAY));
        state.overhaul.diplomacy.envoyHalls = new ArrayList<>(List.of("a", "b"));
        final Visibility.Day d = Visibility.day(state, C, 1, DAY, 50);
        assertEquals(1, d.expelled(), "the delegation between factions at war");
        assertEquals(1, d.closed(), "c lost its Envoy Hall: the embassy closes");
        assertEquals(Visibility.CONTACT, Visibility.level(state, "a", "c", DAY));
        assertEquals(Visibility.DELEGATION, Visibility.level(state, "b", "c", DAY), "the delegation stays");
    }

    @Test
    void publicAgendaFollowsTheGoalAndHiddenOneTheTraits()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        a.goal = "maritime_commerce";
        final AgendaDef pub = Agendas.publicOf(C, a);
        assertNotNull(pub);
        assertEquals("maritime_commerce", pub.id, "the doge of the spec's example likes trade agreements, dislikes embargoes");
        assertTrue(pub.likes.contains("treaty:trade_agreement") && pub.dislikes.contains("embargo"));
        final Nation p = faction(state, "p", NationKind.PLAYER);
        p.goal = "maritime_commerce";
        assertTrue(Agendas.of(C, p).isEmpty(), "a player judges for themselves");

        int greedy = 0;
        int plain = 0;
        final int seeds = 2000;
        for (long seed = 0; seed < seeds; seed++)
        {
            a.leaderSeed = seed;
            a.gov.leaderTraits = List.of("greedy");
            greedy += "hoarder".equals(Agendas.hiddenOf(C, a).id) ? 1 : 0;
            a.gov.leaderTraits = List.of();
            plain += "hoarder".equals(Agendas.hiddenOf(C, a).id) ? 1 : 0;
        }
        // weights: hoarder 1 + 3 = 4 of 13 for a greedy leader, 1 of 10 for one without traits
        assertTrue(Math.abs(greedy / (double) seeds - 4 / 13.0) < 0.04, "greedy leaders draw hoarder " + greedy + " of " + seeds);
        assertTrue(Math.abs(plain / (double) seeds - 0.1) < 0.03, "plain leaders draw hoarder " + plain + " of " + seeds);
        a.leaderSeed = 7;
        assertEquals(Agendas.hiddenOf(C, a).id, Agendas.hiddenOf(C, a).id, "the same leader always has the same hidden agenda");
    }

    @Test
    void agendaOpinionDriftsHalfAPointADayToFifteenAndFades()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        a.goal = "maritime_commerce";
        faction(state, "p", NationKind.PLAYER);
        final Relation r = meet(state, "a", "p", 0);
        Treaties.sign(state, C, C.treaties.get("trade_agreement"), "a", "p", DAY, 50);
        Agendas.day(state, C, DAY, 1);
        assertEquals(0.5, Agendas.value(r, "maritime_commerce", "a"), 1e-9, "likes the trade agreement: +0.5 a day");
        Agendas.day(state, C, DAY, 40);
        assertEquals(15.0, Agendas.value(r, "maritime_commerce", "a"), 1e-9, "at most 15");
        final OpinionModifier m = r.modifiers.stream().filter(o -> o.reason.equals(Agendas.reason("maritime_commerce", "a"))).findFirst().orElseThrow();
        assertEquals("colonynations.overhaul.agenda.modifier.maritime_commerce|a", m.reason, "the reason the opinion list shows");

        for (final Treaty t : List.copyOf(state.treaties))
        {
            state.treaties.remove(t);
        }
        r.embargo = true;
        Agendas.day(state, C, DAY, 4);
        assertEquals(13.0, Agendas.value(r, "maritime_commerce", "a"), 1e-9, "an embargo: -0.5 a day");
        r.embargo = false;
        Agendas.day(state, C, DAY, 26);
        assertEquals(0.0, Agendas.value(r, "maritime_commerce", "a"), 1e-9, "nothing holds: fades 0.5 a day to 0 and is removed");
        assertTrue(r.modifiers.stream().noneMatch(o -> o.reason.equals(Agendas.reason("maritime_commerce", "a"))));
    }

    @Test
    void aNewLeaderDropsTheOldHiddenAgendaModifierAndItsSecret()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        final Nation b = faction(state, "b", NationKind.AI);
        final Relation r = meet(state, "a", "b", 0);
        // a leader whose hidden agenda likes something b does: put every condition's modifier there by hand
        final String old = Agendas.hiddenOf(C, a).id;
        r.modifiers.add(new OpinionModifier(Agendas.reason(old, "a"), 5, DAY, -1, OpinionModifier.Mode.FIXED));
        state.overhaul.diplomacy.revealed.put("b>a", a.leaderSeed);
        assertTrue(Agendas.knows(state, "b", "a", DAY));
        long seed = a.leaderSeed;
        while (Agendas.hiddenOf(C, a).id.equals(old))
        {
            a.leaderSeed = ++seed;
        }
        assertFalse(Agendas.knows(state, "b", "a", DAY), "the new leader's secret is not known");
        Agendas.day(state, C, DAY, 1);
        assertTrue(r.modifiers.stream().noneMatch(o -> o.reason.equals(Agendas.reason(old, "a"))), "the old leader's agenda is gone");
        Agendas.gossip(state, C, 1, DAY, 0.0);
        assertFalse(state.overhaul.diplomacy.revealed.containsKey("b>a"), "a stale memory is forgotten");
        assertNotEquals(old, Agendas.hiddenOf(C, a).id);
        assertNotNull(b);
    }

    @Test
    void alliesGossipAHiddenAgenda()
    {
        final WorldState state = world();
        for (final String id : List.of("a", "b", "t"))
        {
            faction(state, id, NationKind.AI);
        }
        meet(state, "a", "t", 0);
        meet(state, "a", "b", 50);
        meet(state, "b", "t", 0);
        state.overhaul.diplomacy.embassies.put(Relation.key("a", "t"), DAY);
        assertTrue(Agendas.knows(state, "a", "t", DAY));
        assertFalse(Agendas.knows(state, "b", "t", DAY));
        assertEquals(0, Agendas.gossip(state, C, 1, DAY, 1.0), "no alliance between a and b: nobody to tell");
        assertTrue(state.overhaul.diplomacy.revealed.containsKey("a>t"), "the embassy's knowledge is remembered");
        Treaties.sign(state, C, C.treaties.get("alliance"), "a", "b", DAY, 50);
        assertEquals(0, Agendas.gossip(state, C, 2, DAY, 0.0), "chance 0: never");
        assertTrue(Agendas.gossip(state, C, 3, DAY, 1.0) >= 1, "chance 1: told");
        assertTrue(Agendas.knows(state, "b", "t", DAY), "b learned t's hidden agenda from its ally");
        // the embassy closes: a still remembers while the same leader rules
        state.overhaul.diplomacy.embassies.clear();
        assertTrue(Agendas.knows(state, "a", "t", DAY));
    }

    @Test
    void aiFactionsExchangeOnTheirReviewDayButNeverAskAPlayer()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        a.treasury.put(Treasury.CURRENCY, 100.0);
        faction(state, "b", NationKind.AI);
        faction(state, "p", NationKind.PLAYER);
        meet(state, "a", "b", 5);
        meet(state, "a", "p", 90);
        assertEquals("a>b:delegation", Visibility.aiExchange(state, C, a, DAY, 50), "the player's faction thinks better of a but is not asked");
        state.overhaul.diplomacy.envoyHalls = new ArrayList<>(List.of("a", "b"));
        assertNotNull(state.overhaul.diplomacy.delegations.get(Relation.key("a", "b")));
        assertEquals(null, Visibility.aiExchange(state, C, a, DAY, 50), "an embassy needs opinion 10");
        state.relation("a", "b").base = 10;
        assertEquals("a>b:embassy", Visibility.aiExchange(state, C, a, DAY, 50));
        assertTrue(state.overhaul.diplomacy.revealed.containsKey("a>b") && state.overhaul.diplomacy.revealed.containsKey("b>a"),
            "an embassy tells both sides the other's hidden agenda at once");
        state.overhaul.diplomacy.envoyHalls = new ArrayList<>();
        Visibility.day(state, C, 1, DAY, 50);
        assertEquals(Visibility.DELEGATION, Visibility.level(state, "a", "b", DAY), "no Envoy Hall: the embassy closes");
        assertTrue(Agendas.knows(state, "a", "b", DAY), "and the secret is kept while the same leader rules");
        assertEquals(Visibility.CONTACT, Visibility.level(state, "a", "p", DAY));
    }

    @Test
    void exchangesAndSecretsSurviveASave()
    {
        final WorldState state = world();
        faction(state, "a", NationKind.AI);
        faction(state, "b", NationKind.AI);
        meet(state, "a", "b", 0);
        state.overhaul.diplomacy.delegations.put(Relation.key("a", "b"), DAY);
        state.overhaul.diplomacy.embassies.put(Relation.key("a", "b"), DAY + 1);
        state.overhaul.diplomacy.envoyHalls = new ArrayList<>(List.of("a", "b"));
        state.overhaul.diplomacy.revealed.put("a>b", 42L);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(DAY, back.overhaul.diplomacy.delegations.get(Relation.key("a", "b")));
        assertEquals(DAY + 1, back.overhaul.diplomacy.embassies.get(Relation.key("a", "b")));
        assertEquals(List.of("a", "b"), back.overhaul.diplomacy.envoyHalls);
        assertEquals(42L, back.overhaul.diplomacy.revealed.get("a>b"));
        assertEquals(Visibility.EMBASSY, Visibility.level(back, "a", "b", DAY));
    }

    @Test
    void offChangesNothingAndTakesAgendaModifiersAway()
    {
        Visibility.settings = Visibility.Settings.off();
        final WorldState state = world();
        final Nation a = faction(state, "a", NationKind.AI);
        a.goal = "maritime_commerce";
        a.treasury.put(Treasury.CURRENCY, 100.0);
        faction(state, "b", NationKind.AI);
        final Relation r = meet(state, "a", "b", 50);
        Treaties.sign(state, C, C.treaties.get("trade_agreement"), "a", "b", DAY, 50);
        assertEquals(Visibility.Verdict.OFF, Visibility.exchange(state, C, Visibility.Kind.DELEGATION, "a", "b", DAY, 50));
        assertEquals(100.0, Treasury.funds(state, a, DAY), 1e-9);
        assertTrue(Visibility.shows(state, "a", "b", DAY, Visibility.EMBASSY), "off: everything shows");
        assertEquals(0, Visibility.day(state, C, 1, DAY, 50).exchanged().size());
        r.modifiers.add(new OpinionModifier(Agendas.reason("maritime_commerce", "a"), 7, DAY, -1, OpinionModifier.Mode.FIXED));
        assertEquals(0, Agendas.day(state, C, DAY, 1));
        assertTrue(r.modifiers.stream().noneMatch(o -> o.reason.startsWith(Agendas.MODIFIER)), "agendas off: their modifiers are taken away");
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        final DiplomacyDay.Result res = DiplomacyDay.run(state, C, 5, DAY, 50);
        assertEquals(0, res.steps(), "everything off: the daily run does nothing");
    }
}
