package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 3 worked examples (docs/12-phase-3.md): blended opinion, proposals, treaty lifecycle, envoys, gifts. */
class DiplomacyCoreTest
{
    private static final int CAP = 200;

    private Content content;
    private WorldState state;
    private Nation player;
    private Nation ai;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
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
        ai.government = "council";
        state.nations.put(player.id, player);
        state.nations.put(ai.id, ai);
        state.nextId = 10;
    }

    private Reputation rep(final String settlement, final double base, final double trust)
    {
        final Reputation r = new Reputation();
        r.settlement = settlement;
        r.nation = ai.id;
        r.player = "u1";
        r.base = base;
        r.trust = trust;
        state.reputations.put(Reputations.key(settlement, "u1"), r);
        return r;
    }

    private TreatyDef def(final String id)
    {
        return content.treaties.get(id);
    }

    @Test
    void opinionBlendsWhatTheTownsThink()
    {
        Diplomacy.meet(state, content, player, ai, 0);
        Treaties.sign(state, content, def("open_borders"), player.id, ai.id, 0, CAP);
        rep("s5", 30, 60);
        rep("s6", 10, 55);
        final Diplomacy.View v = Diplomacy.view(state, player, ai, 1);
        assertEquals(0, v.base(), 1e-9, "a player nation has no culture, government or personalities");
        assertEquals(8, v.modifiers(), 1e-9, "open borders +8 while it runs");
        assertEquals(10, v.towns(), 1e-9, "0.5 x mean(30, 10)");
        assertEquals(2, v.townCount());
        assertEquals(18, v.opinion(), 1e-9);
        assertEquals(53.75, v.trust(), 1e-9, "50 + 0.5 x (57.5 - 50)");
        assertEquals(Standing.CORDIAL, v.standing());
    }

    @Test
    void proposalAnswerMatchesTheFormula()
    {
        final Relation r = Diplomacy.meet(state, content, player, ai, 0);
        r.base = 20;
        // open borders: terms 3 + 2 - 3 = 2 (no personality weights), relation 0.25 x 20 = 5, needs 0, risk 3 x 0.5 = 1.5,
        // threshold council 8 -> U = 2 + 5 - 1.5 - 8 = -2.5, refused; the weakest part is the terms, and the treaty has a
        // trade factor, so the reason is "want better terms".
        final Diplomacy.Answer no = Diplomacy.propose(state, content, player, ai, def("open_borders"), 0, 1.0, m -> false, CAP);
        assertFalse(no.accepted());
        assertEquals(-2.5, no.result().utility(), 1e-9);
        assertEquals(ProposalEvaluator.Reason.WANT_BETTER_TERMS, no.result().reason());
        assertTrue(Treaties.onCooldown(r, "open_borders", 2));
        assertFalse(Treaties.onCooldown(r, "open_borders", 3));
        assertEquals("colonynations.ledger.refused", Ledger.read(state, player.id, null, 1).get(0).key);

        r.base = 40; // relation 10 -> U = 2 + 10 - 1.5 - 8 = 2.5
        final Diplomacy.Answer yes = Diplomacy.propose(state, content, player, ai, def("open_borders"), 3, 1.0, m -> false, CAP);
        assertTrue(yes.accepted());
        assertEquals(2.5, yes.result().utility(), 1e-9);
        assertEquals(63, yes.treaty().expiresDay);
        assertEquals(48, Relations.opinion(r, 4), 1e-9, "40 + 8 while the treaty runs");
        assertTrue(r.proposals.isEmpty(), "signing clears the cooldown");

        // Hard refusals come first.
        assertEquals(ProposalEvaluator.Reason.ALREADY_ACTIVE,
            Diplomacy.evaluate(state, content, player, ai, def("open_borders"), 4, 1.0, m -> false, null).reason());
        assertEquals(ProposalEvaluator.Reason.MOD_MISSING,
            Diplomacy.evaluate(state, content, player, ai, def("marriage_alliance"), 4, 1.0, m -> false, null).reason());
        assertEquals(ProposalEvaluator.Reason.MISSING_PREREQUISITE,
            Diplomacy.evaluate(state, content, player, ai, def("defensive_pact"), 4, 1.0, m -> false, null).reason());
    }

    @Test
    void breakingPunishesAndDependentsLapse()
    {
        final Relation r = Diplomacy.meet(state, content, player, ai, 0);
        final Treaty nap = Treaties.sign(state, content, def("non_aggression"), player.id, ai.id, 0, CAP);
        Treaties.sign(state, content, def("defensive_pact"), player.id, ai.id, 0, CAP);
        assertEquals(25, Relations.opinion(r, 1), 1e-9, "+10 and +15 while they run");

        final List<Treaties.Change> changes = Treaties.breakTreaty(state, content, nap, player.id, 10, CAP);
        assertEquals(List.of(Treaties.Kind.BROKEN, Treaties.Kind.LAPSED), changes.stream().map(Treaties.Change::kind).toList());
        assertTrue(Treaties.between(state, player.id, ai.id, 10).isEmpty(), "the defensive pact needs non-aggression");
        assertEquals(15, r.trust, 1e-9, "50 - 35");
        assertEquals(-40, Relations.opinion(r, 10), 1e-9);
        assertEquals(-20, Relations.opinion(r, 40), 1e-9, "decays to 0 over 60 days");
        assertEquals(1, player.treatiesBroken);
        assertEquals(0, ai.treatiesBroken);
    }

    @Test
    void allianceIncludesItsPrerequisite()
    {
        Diplomacy.meet(state, content, player, ai, 0);
        final Treaty nap = Treaties.sign(state, content, def("non_aggression"), player.id, ai.id, 0, CAP);
        Treaties.sign(state, content, def("alliance"), player.id, ai.id, 0, CAP);
        assertTrue(Treaties.covers(state, content, player.id, ai.id, "open_borders", 1));
        assertTrue(Treaties.covers(state, content, player.id, ai.id, "defensive_pact", 1));
        Treaties.breakTreaty(state, content, nap, player.id, 5, CAP);
        assertEquals(List.of("alliance"), Treaties.between(state, player.id, ai.id, 5).stream().map(t -> t.type).toList(),
            "the alliance includes non-aggression, so it does not lapse");
    }

    @Test
    void expiryIsAKeptAgreementAndRenewalExtends()
    {
        final Relation r = Diplomacy.meet(state, content, player, ai, 0);
        final Treaty t = Treaties.sign(state, content, def("open_borders"), player.id, ai.id, 0, CAP);
        assertFalse(Treaties.canRenew(def("open_borders"), t, 49));
        assertTrue(Treaties.canRenew(def("open_borders"), t, 50));

        r.base = 40;
        final Diplomacy.Answer renewed = Diplomacy.renew(state, content, player, ai, t, 55, 1.0, m -> false, CAP);
        assertTrue(renewed.accepted(), "renewing ignores the treaty itself when checking 'already active'");
        assertEquals(120, t.expiresDay);
        assertEquals(52.5, r.trust, 1e-9, "a renewal counts as a kept agreement");

        assertTrue(Treaties.expire(state, content, 119, CAP).isEmpty());
        final List<Treaties.Change> ended = Treaties.expire(state, content, 120, CAP);
        assertEquals(Treaties.Kind.EXPIRED, ended.get(0).kind());
        assertEquals(54.88, MathRound.r2(r.trust), 1e-9, "52.5 + 5 x (1 - 0.525)");
        assertEquals(2, player.treatiesKept);
        assertEquals(2, ai.treatiesKept);
        assertEquals(40, Relations.opinion(r, 120), 1e-9, "the treaty bonus is gone");
    }

    @Test
    void souredRelationsWithdrawTreatiesAndHostilityEmbargoes()
    {
        final Relation r = Diplomacy.meet(state, content, player, ai, 0);
        Treaties.sign(state, content, def("open_borders"), player.id, ai.id, 0, CAP);
        r.base = -60; // -60 + 8 = -52: Unfriendly, two tiers below Neutral
        final List<Treaties.Change> changes = Diplomacy.daily(state, content, 1, (k, a, b) -> true, CAP);
        assertEquals(Treaties.Kind.WITHDRAWN, changes.get(0).kind());
        assertEquals(ai.id, changes.get(0).by());
        assertEquals(50, r.trust, 1e-9, "no penalty for either side");
        assertFalse(r.embargo, "Unfriendly is not Hostile");

        Diplomacy.daily(state, content, 2, (k, a, b) -> false, CAP);
        assertFalse(r.embargo, "a war addon cancelled the embargo");
        Diplomacy.daily(state, content, 3, (k, a, b) -> true, CAP);
        assertTrue(r.embargo);
        assertEquals(ProposalEvaluator.Reason.EMBARGO,
            Diplomacy.evaluate(state, content, player, ai, def("open_borders"), 3, 1.0, m -> false, null).reason());
        r.base = -20; // Cold
        Diplomacy.daily(state, content, 4, (k, a, b) -> true, CAP);
        assertFalse(r.embargo, "lifted at Cold");
    }

    @Test
    void envoysTravelAnswerAndGetLost()
    {
        final var council = content.governments.get("council");
        final Envoy e = Envoys.send(state, Envoy.Kind.PROPOSE, player.id, ai.id, "u1", "Scott", 2600, 1000, 0.02, false, council, 0.5, 10, CAP);
        assertEquals(13, e.arriveDay, "ceil(2.6) = 3 days");
        assertEquals(15, e.answerDay, "council deliberates 5 / 2 = 2 days");
        assertFalse(e.lost);
        assertEquals(0.05, Envoys.risk(2600, 0.02, false), 1e-9);
        assertSame(e, Envoys.onTheRoad(state, ai.id, player.id));
        assertTrue(Envoys.due(state, 14).isEmpty());
        assertEquals(List.of(e), Envoys.due(state, 15));
        assertTrue(state.envoys.isEmpty());

        final Envoy lost = Envoys.send(state, Envoy.Kind.GIFT, player.id, ai.id, "u1", "Scott", 2600, 1000, 0.02, false, council, 0.04, 20, CAP);
        assertTrue(lost.lost, "roll 0.04 < risk 0.05");
        assertEquals(List.of(lost), Envoys.due(state, 23), "a lost envoy is reported on its arrival day");
        assertEquals(1, Envoys.travelDays(10, 1000), "at least one day");
    }

    @Test
    void giftsRefreshInsteadOfStacking()
    {
        assertEquals(5.49, Diplomacy.giftOpinion(8), 1e-9);
        assertEquals(9.73, Diplomacy.giftOpinion(24), 1e-9);
        assertEquals(14.17, Diplomacy.giftOpinion(64), 1e-9);
        assertEquals(20, Diplomacy.giftOpinion(100000), 1e-9);
        Diplomacy.gift(state, player, ai, 64, 0, CAP);
        Diplomacy.gift(state, player, ai, 8, 1, CAP);
        final Relation r = state.relation(player.id, ai.id);
        assertEquals(1, r.modifiers.size());
        assertEquals(13.7, MathRound.r2(r.modifiers.get(0).valueAt(1)), 1e-9, "the bigger gift's remaining value is kept");
        assertEquals(0, Relations.opinion(r, 31), 1e-9);
    }

    @Test
    void discoveryAndHearsay()
    {
        assertEquals(-1, Diplomacy.insight(ai, "u1"));
        assertTrue(Diplomacy.learn(ai, "u1", Diplomacy.MET));
        assertFalse(Diplomacy.learn(ai, "u1", Diplomacy.HEARD), "insight never goes down");
        assertEquals(Diplomacy.MET, Diplomacy.insight(ai, "u1"));

        final Nation far = new Nation();
        far.id = "n3";
        far.name = "Darara";
        state.nations.put(far.id, far);
        ai.knownBy.add(far.id);
        ai.knownBy.add(player.id);
        final List<Nation> heard = Diplomacy.hearFrom(state, ai, "u1");
        assertEquals(List.of(far), heard, "player nations and nations already known are not news");
        assertEquals(Diplomacy.HEARD, Diplomacy.insight(far, "u1"));
        assertEquals(List.of(player), Diplomacy.nationsOf(state, "u1"));
    }

    @Test
    void envoysAndCooldownsAreSaved()
    {
        final Relation r = Diplomacy.meet(state, content, player, ai, 0);
        Treaties.refused(r, "trade_agreement", 7);
        Envoys.send(state, Envoy.Kind.RENEW, player.id, ai.id, "u1", "Scott", 500, 1000, 0.02, false, null, 0.9, 7, CAP).treatyId = "t3";
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> fail(w));
        assertEquals(7L, back.relation(player.id, ai.id).proposals.get("trade_agreement"));
        assertEquals(1, back.envoys.size());
        assertEquals(Envoy.Kind.RENEW, back.envoys.get(0).kind);
        assertEquals("t3", back.envoys.get(0).treatyId);
        assertEquals(9, back.envoys.get(0).answerDay, "no government: 1 day to decide");

        final WorldState old = WorldStateJson.read("{\"schema\":1,\"day\":3}", w -> { });
        assertNotNull(old.envoys, "worlds saved before Phase 3 load with no envoys");
        assertEquals(new ArrayList<>(), old.envoys);
    }

    /** Small rounding helper for readable expected values. */
    static final class MathRound
    {
        static double r2(final double v)
        {
            return Math.round(v * 100) / 100.0;
        }
    }
}
