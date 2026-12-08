package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 3a (docs/overhaul/design.md 8.7 and 8.11): the deal screen's rules. Willingness and the
 * counter-offer follow the formula; a counter-offer is saved without a cooldown, and accepting it signs with the payment
 * owed; the cap, the proposer's means and the Emerald Economy limit payments; hard refusals stay hard; an AI proposer
 * pays within half its gain and a quarter of its funds; counter-offers lapse; a save round trip; off changes nothing.
 * The numbers start from 01's worked example (DiplomacyCoreTest: open borders between a player and an AI Polis at
 * opinion 20 is U = -2.5).
 */
class OverhaulDealsTest
{
    private static final int CAP = 200;
    private static final Content C = TestContent.get();

    private WorldState state;
    private Nation player;
    private Nation ai;

    @BeforeEach
    void setUp()
    {
        Deals.settings = Deals.Settings.defaults();
        EconomySettings.set(null);
        state = new WorldState();
        player = new Nation();
        player.id = "n1";
        player.kind = NationKind.PLAYER;
        player.name = "Hearthold";
        player.ownerUuid = "u1";
        ai = new Nation();
        ai.id = "n2";
        ai.name = "Aldford";
        ai.culture = "valeborn";
        ai.government = "polis";
        state.nations.put(player.id, player);
        state.nations.put(ai.id, ai);
        state.nextId = 10;
    }

    @AfterEach
    void tearDown()
    {
        Deals.settings = Deals.Settings.off();
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        EconomySettings.set(null);
    }

    private static TreatyDef def(final String id)
    {
        return C.treaties.get(id);
    }

    private Relation opinion20()
    {
        final Relation r = Diplomacy.meet(state, C, player, ai, 0);
        r.base = 20;
        return r;
    }

    private Nation aiProposer(final String id, final double funds)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.treasury.put(Treasury.CURRENCY, funds);
        state.nations.put(id, n);
        return n;
    }

    private static ProposalEvaluator.Result soft(final double u)
    {
        return new ProposalEvaluator.Result(false, u, 2, 5, 0, 1.5, 8 + u + 2.5, ProposalEvaluator.Reason.LOW_VALUE);
    }

    @Test
    void theWillingnessBarAndTheCounterOfferFollowTheFormula()
    {
        // design 8.7's worked example: U' = -9.5 -> W = 50 + 2.5 x (-9.5) = 26.25; with v = 0.25 the AI asks ceil(9.5 / 0.25) = 38
        assertEquals(26, Deals.willingness(-9.5));
        assertEquals(100, Deals.willingness(25));
        assertEquals(0, Deals.willingness(-30));
        assertEquals("███░░░░░░░", Deals.bar(26));
        final Nation rich = aiProposer("n3", 100);
        assertEquals(38, Deals.judge(state, C, ai, rich, soft(-9.5), 0, 0).ask());

        opinion20();
        final ProposalEvaluator.Result res = Diplomacy.evaluate(state, C, player, ai, def("open_borders"), 0, 1.0, m -> false, null);
        assertEquals(-2.5, res.utility(), 1e-9);
        final Deals.Deal none = Deals.judge(state, C, ai, player, res, 0, 0);
        assertEquals(Deals.Verdict.COUNTER, none.verdict());
        assertEquals(44, none.willingness(), "50 + 2.5 x (-2.5) = 43.75");
        assertEquals(10, none.ask(), "ceil(2.5 / 0.25)");
        assertEquals(ProposalEvaluator.Reason.WANT_BETTER_TERMS, none.reason());
        double sum = 0;
        for (final Deals.Part p : none.parts())
        {
            sum += p.value();
        }
        assertEquals(-2.5, sum, 0.02, "the terms add up to U'");
        assertEquals(Deals.Term.BAR, none.worst(), "the Polis' threshold weighs most against it");
        assertEquals(Deals.Term.BAR, none.top(1).get(0).term());

        final Deals.Deal five = Deals.judge(state, C, ai, player, res, 5, 0);
        assertEquals(Deals.Verdict.COUNTER, five.verdict());
        assertEquals(10, five.ask(), "5 offered + ceil(1.25 / 0.25)");
        assertEquals(47, five.willingness());
        final Deals.Deal ten = Deals.judge(state, C, ai, player, res, 10, 0);
        assertEquals(Deals.Verdict.ACCEPT, ten.verdict());
        assertEquals(50, ten.willingness());
        assertEquals(10, ten.ask());
    }

    @Test
    void reliabilityAndGrievancesAreTheirOwnTerms()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.defaults();
        opinion20();
        state.overhaul.diplomacy.reliability.put(player.id, 15.0);
        final ProposalEvaluator.Result res = Diplomacy.evaluate(state, C, player, ai, def("open_borders"), 0, 1.0, m -> false, null);
        final Deals.Deal d = Deals.judge(state, C, ai, player, res, 0, 0);
        final double rel = d.parts().stream().filter(p -> p.term() == Deals.Term.RELIABILITY).findFirst().orElseThrow().value();
        assertEquals(-10.5, rel, 1e-9, "0.3 x (15 - 50)");
        final double terms = d.parts().stream().filter(p -> p.term() == Deals.Term.TERMS).findFirst().orElseThrow().value();
        assertEquals(2, terms, 1e-9, "the treaty itself, without part 1's terms");
        assertEquals(Deals.Term.RELIABILITY, d.worst());
        assertEquals(-13.0, d.utility(), 1e-9);
        assertEquals(Deals.Verdict.COUNTER, d.verdict());
        assertEquals(52, d.ask(), "ceil(13 / 0.25)");
    }

    @Test
    void aCounterOfferIsSavedWithoutCooldownAndAcceptingItSignsWithThePaymentOwed()
    {
        final Relation r = opinion20();
        final Diplomacy.Answer no = Diplomacy.propose(state, C, player, ai, def("open_borders"), 0, 1.0, m -> false, CAP);
        assertFalse(no.accepted());
        assertFalse(Treaties.onCooldown(r, "open_borders", 1), "a counter-offer is no refusal");
        final Deals.Counter k = Deals.counterOf(state, player.id, ai.id, "open_borders", 0);
        assertNotNull(k);
        assertEquals(10, k.ask);
        assertEquals(Deals.LOG_COUNTER, Ledger.read(state, player.id, null, 1).get(0).key);

        // accepting = proposing again with the asked payment (core DiplomacyService.acceptCounter)
        final Diplomacy.Answer yes = Diplomacy.propose(state, C, player, ai, def("open_borders"), 1, 1.0, m -> false, CAP, k.ask);
        assertTrue(yes.accepted());
        assertNull(Deals.counterOf(state, player.id, ai.id, "open_borders", 1), "signing ends the counter-offer");
        final List<Due> dues = Dues.of(state, player.id);
        assertEquals(1, dues.size(), "a player's faction owes the payment (Emerald Economy design 2.5)");
        assertEquals(10, dues.get(0).amount, 1e-9);
        assertEquals(Account.faction(ai.id).key(), dues.get(0).creditor);
        assertEquals("gift", dues.get(0).category);
        assertEquals(Deals.LOG_PAID, Ledger.read(state, player.id, null, 1).get(0).key);

        final ProposalEvaluator.Result active = Diplomacy.evaluate(state, C, player, ai, def("open_borders"), 2, 1.0, m -> false, null);
        final Deals.Deal hard = Deals.judge(state, C, ai, player, active, 50, 2);
        assertEquals(Deals.Verdict.REFUSE, hard.verdict(), "a hard refusal stays hard whatever is paid");
        assertEquals(0, hard.willingness());
        assertEquals(ProposalEvaluator.Reason.ALREADY_ACTIVE, hard.reason());
    }

    @Test
    void theCapTheMeansAndTheEconomyLimitPayments()
    {
        final Relation r = opinion20();
        Deals.settings = new Deals.Settings(true, 0.25, 5, true, 10);
        final Diplomacy.Answer no = Diplomacy.propose(state, C, player, ai, def("open_borders"), 0, 1.0, m -> false, CAP);
        assertFalse(no.accepted());
        assertNull(Deals.counterOf(state, player.id, ai.id, "open_borders", 0), "10 is over the cap of 5");
        assertTrue(Treaties.onCooldown(r, "open_borders", 1), "a refusal keeps 01's cooldown");

        Deals.settings = Deals.Settings.defaults();
        assertEquals(Deals.Verdict.REFUSE, Deals.judge(state, C, ai, aiProposer("n3", 5), soft(-2.5), 0, 0).verdict(), "5 emeralds of funds");
        assertEquals(Deals.Verdict.COUNTER, Deals.judge(state, C, ai, aiProposer("n4", 100), soft(-2.5), 0, 0).verdict());

        EconomySettings.set(new EconomySettings(false, 2000, 10, 60, 5, 5, true));
        final Deals.Deal off = Deals.judge(state, C, ai, player, soft(-2.5), 10, 0);
        assertEquals(Deals.Verdict.REFUSE, off.verdict(), "without the Emerald Economy a player's faction cannot pay");
        assertEquals(0, off.parts().stream().filter(p -> p.term() == Deals.Term.PAYMENT).findFirst().orElseThrow().value(), 1e-9);
    }

    @Test
    void anAiProposerPaysWithinHalfItsGainAndAQuarterOfItsFunds()
    {
        final Nation n3 = aiProposer("n3", 100);
        assertEquals(10, Deals.aiOffer(state, n3, soft(-2.5), 8, 0), "2.5 <= 4 and 10 <= 25");
        assertEquals(0, Deals.aiOffer(state, n3, soft(-2.5), 4, 0), "2.5 > half of 4");
        assertEquals(0, Deals.aiOffer(state, aiProposer("n4", 30), soft(-2.5), 8, 0), "10 > a quarter of 30");
        assertEquals(0, Deals.aiOffer(state, player, soft(-2.5), 8, 0), "players never pay by themselves");
        Deals.settings = new Deals.Settings(true, 0.25, 100, false, 10);
        assertEquals(0, Deals.aiOffer(state, n3, soft(-2.5), 8, 0), "aiPayments off");

        Deals.settings = Deals.Settings.defaults();
        ai.treasury.put(Treasury.CURRENCY, 0.0);
        assertEquals(10, Deals.signed(state, n3, ai, "open_borders", 10, 0, CAP), 1e-9);
        assertEquals(90, Treasury.funds(state, n3, 0), 1e-9);
        assertEquals(10, Treasury.funds(state, ai, 0), 1e-9, "the emeralds reach the other treasury");
    }

    @Test
    void counterOffersLapseAndSurviveASave()
    {
        Deals.counter(state, player.id, ai.id, "open_borders", 10, 0, CAP);
        assertNotNull(Deals.counterOf(state, player.id, ai.id, "open_borders", 10), "10 days");
        assertNull(Deals.counterOf(state, player.id, ai.id, "open_borders", 11));
        assertEquals(1, Deals.counters(state, player.id, ai.id, 3).size());

        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        final Deals.Counter k = Deals.counterOf(back, player.id, ai.id, "open_borders", 3);
        assertNotNull(k);
        assertEquals(10, k.ask);
        assertEquals(0, k.day);

        assertEquals(0, Deals.prune(state, 10));
        assertEquals(1, Deals.prune(state, 11));
        assertTrue(state.overhaul.diplomacy.counters.isEmpty());
    }

    @Test
    void offChangesNothing()
    {
        Deals.settings = Deals.Settings.off();
        final Relation r = opinion20();
        assertNull(Deals.judge(state, C, ai, player, soft(-2.5), 10, 0));
        final Diplomacy.Answer no = Diplomacy.propose(state, C, player, ai, def("open_borders"), 0, 1.0, m -> false, CAP, 50);
        assertFalse(no.accepted(), "the payment is ignored");
        assertTrue(Treaties.onCooldown(r, "open_borders", 1));
        assertTrue(state.overhaul.diplomacy.counters.isEmpty());
        assertTrue(Dues.of(state, player.id).isEmpty());
        assertEquals(0, Deals.aiOffer(state, aiProposer("n3", 100), soft(-2.5), 8, 0));
    }
}
