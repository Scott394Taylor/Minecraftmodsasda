package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 1 (docs/overhaul/design.md 8.3 to 8.5 and 8.8): the worked examples of Reliability and
 * grievances, declared friendship and denouncement, the hooks into 01's treaties and wars, and that nothing changes
 * while the rules are off.
 */
class OverhaulDiplomacyTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 100;

    @BeforeEach
    void on()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.defaults();
    }

    @AfterEach
    void off()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    private static Nation faction(final WorldState state, final String id)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = "valeborn";
        n.government = "monarchy";
        state.nations.put(id, n);
        return n;
    }

    private static Relation meet(final WorldState state, final String x, final String y, final double opinion, final double trust)
    {
        final Relation r = state.relationOrCreate(x, y);
        r.base = opinion;
        r.trust = trust;
        return r;
    }

    private static Treaty find(final WorldState state, final String x, final String y, final String type)
    {
        for (final Treaty t : Treaties.between(state, x, y, state.day))
        {
            if (t.type.equals(type))
            {
                return t;
            }
        }
        return null;
    }

    @Test
    void reliabilityWorkedExample()
    {
        // Design 8.3: B at 60 breaks a non-aggression pact on its 12th day: 60 - 25 = 35 (Doubtful).
        final WorldState state = world();
        faction(state, "a");
        faction(state, "b");
        meet(state, "a", "b", 0, 50);
        final Treaty nap = Treaties.sign(state, C, C.treaties.get("non_aggression"), "a", "b", DAY, 50);
        state.day = DAY + 12;
        Treaties.breakTreaty(state, C, nap, "b", state.day, 50);
        assertEquals(35.0, Reliability.of(state, "b"), 1e-9, "early break: -25 from the migrated 60, the counter read before it moved");
        assertEquals(Reliability.Level.DOUBTFUL, Reliability.level(Reliability.of(state, "b")));
        assertEquals(60.0, Reliability.of(state, "a"), 1e-9, "the victim keeps its Reliability");
        assertEquals(45.0, Grievances.value(state, "a", "b"), 1e-9, "the victim's grievance: 30 x 1.5 early");
        // A peace 10 days before a new declaration (with a casus belli, so not a surprise): 35 - 20 = 15 (Oath-breaker).
        final War w = new War();
        w.id = "w1";
        w.attacker = "a";
        w.defender = "b";
        w.startDay = DAY + 13;
        w.endDay = DAY + 20;
        state.wars.add(w);
        DiplomacyRules.warDeclared(state, C, "b", "a", "border_dispute", DAY + 30);
        assertEquals(15.0, Reliability.of(state, "b"), 1e-9);
        assertEquals(Reliability.Level.OATH_BREAKER, Reliability.level(15));
        assertEquals(-10.5, Reliability.value(15), 1e-9, "V_rel = 0.3 x (15 - 50)");
        // (20 - 15) / 0.15 = 34 days back to Doubtful.
        double r = 15;
        for (int i = 0; i < 33; i++)
        {
            r = Reliability.recover(r);
        }
        assertEquals(Reliability.Level.OATH_BREAKER, Reliability.level(r), "33 days: " + r);
        r = Reliability.recover(r);
        assertEquals(Reliability.Level.DOUBTFUL, Reliability.level(r), "34 days: " + r);
        for (int i = 0; i < 1000; i++)
        {
            r = Reliability.recover(r);
        }
        assertEquals(60.0, r, 1e-9, "time recovers it to 60, no further");
    }

    @Test
    void surpriseWarAndThreatsCostReliabilityAndAVictimPaysNothing()
    {
        final WorldState state = world();
        faction(state, "a");
        faction(state, "b");
        meet(state, "a", "b", 0, 50);
        DiplomacyRules.warDeclared(state, C, "a", "b", null, DAY);
        assertEquals(35.0, Reliability.of(state, "a"), 1e-9, "a surprise war: -25");
        assertEquals(60.0, Grievances.value(state, "b", "a"), 1e-9, "the victim's grievance for a surprise war");
        DiplomacyRules.threat(state, "a");
        assertEquals(30.0, Reliability.of(state, "a"), 1e-9, "a threat: -5");
        // b holds G 60 against a: its own surprise war on a costs it nothing.
        DiplomacyRules.warDeclared(state, C, "b", "a", null, DAY + 1);
        assertEquals(60.0, Reliability.of(state, "b"), 1e-9, "the victim's declaration is free (design 8.4)");
        // A denouncement of 10 days is notice: no surprise.
        faction(state, "c");
        meet(state, "a", "c", 0, 50);
        assertEquals(Denouncements.Verdict.OK, Denouncements.denounce(state, C, "c", "a", DAY, 50));
        assertTrue(DiplomacyRules.surprise(state, "c", "a", null, DAY + 9));
        assertFalse(DiplomacyRules.surprise(state, "c", "a", null, DAY + 10));
    }

    @Test
    void grievanceWorkedExampleWithThirdPartyAndDecay()
    {
        // Design 8.4: B denounces A (20), 5 days later breaks their 8-day-old pact (45): G = 20 x 0.98^5 + 45 = 63.08.
        final WorldState state = world();
        faction(state, "a");
        faction(state, "b");
        faction(state, "c");
        meet(state, "a", "b", 0, 50);
        meet(state, "c", "a", 60, 60);
        meet(state, "c", "b", 0, 50);
        final Treaty nap = Treaties.sign(state, C, C.treaties.get("non_aggression"), "a", "b", DAY - 3, 50);
        assertEquals(Denouncements.Verdict.OK, Denouncements.denounce(state, C, "b", "a", DAY, 50));
        assertEquals(20.0, Grievances.value(state, "a", "b"), 1e-9);
        for (int d = 1; d <= 5; d++)
        {
            state.day = DAY + d;
            DiplomacyDay.run(state, C, d, state.day, 50);
        }
        state.day = DAY + 5;
        Treaties.breakTreaty(state, C, nap, "b", state.day, 50);
        final double g = Grievances.value(state, "a", "b");
        assertEquals(63.08, g, 0.005);
        assertTrue(Grievances.claimHeld(state, "a", "b", state.day) || g >= Grievances.CASUS_BELLI_AT);
        // C, Friendly with A, holds -0.2 x 63.08 = -12.6 toward B (from the next daily run).
        state.day = DAY + 6;
        DiplomacyDay.run(state, C, 6, state.day, 50);
        final double after = Grievances.value(state, "a", "b");
        final double third = state.relation("c", "b").modifiers.stream().filter(m -> Grievances.MODIFIER.equals(m.reason))
            .mapToDouble(m -> m.amount).sum();
        assertEquals(-0.2 * after, third, 0.01, "C's term toward B");
        assertTrue(Grievances.claimHeld(state, "a", "b", state.day), "the victim holds casus belli grievances at G >= 60");
        assertNotNull(C.casusBelli.get(Grievances.CASUS_BELLI));
        // 20 quiet days from 63.08: 63.08 x 0.98^20 = 42.11 (the design's first text said 42.15, an arithmetic slip).
        final WorldState quiet = world();
        faction(quiet, "a");
        faction(quiet, "b");
        Grievances.addAmount(quiet, "a", "b", Grievances.TREATY_BREAK, 63.08, DAY);
        for (int d = 1; d <= 20; d++)
        {
            DiplomacyDay.run(quiet, C, d, DAY + d, 50);
        }
        assertEquals(42.11, Grievances.value(quiet, "a", "b"), 0.005);
    }

    @Test
    void denouncementRunsTenDaysToFormalWarAndEndsOpenBorders()
    {
        final WorldState state = world();
        faction(state, "a");
        faction(state, "b");
        meet(state, "a", "b", 20, 50);
        Treaties.sign(state, C, C.treaties.get("open_borders"), "a", "b", DAY, 50);
        faction(state, "z");
        assertEquals(Denouncements.Verdict.UNMET, Denouncements.check(state, C, "a", "z", DAY));
        assertEquals(Denouncements.Verdict.INVALID, Denouncements.check(state, C, "a", "nobody", DAY));
        assertEquals(Denouncements.Verdict.OK, Denouncements.denounce(state, C, "a", "b", DAY, 50));
        assertNull(find(state, "a", "b", "open_borders"), "open borders end at a denouncement");
        assertEquals(Denouncements.Verdict.ALREADY, Denouncements.check(state, C, "a", "b", DAY));
        assertEquals(ProposalEvaluator.Reason.DENOUNCED, DiplomacyRules.refusal(state, C, state.nation("b"), state.nation("a"),
            C.treaties.get("open_borders"), DAY + 1, false));
        for (long d = DAY + 1; d <= DAY + 9; d++)
        {
            Denouncements.day(state, C, d, 50);
        }
        assertTrue(Wars.grievances(state, "a", "b", DAY + 9).stream().noneMatch(g -> Denouncements.FORMAL_WAR.equals(g.casusBelli)));
        Denouncements.day(state, C, DAY + 10, 50);
        assertTrue(Wars.grievances(state, "a", "b", DAY + 10).stream().anyMatch(g -> Denouncements.FORMAL_WAR.equals(g.casusBelli)),
            "after 10 days the denouncer holds formal war");
        assertTrue(state.relation("a", "b").modifiers.stream().anyMatch(m -> Denouncements.MODIFIER.equals(m.reason)));
        Denouncements.day(state, C, DAY + 30, 50);
        assertNull(Denouncements.running(state, "a", "b", DAY + 30), "it ends after 30 days");
        assertTrue(state.overhaul.diplomacy.drainNews().size() >= 3, "made, formal war, ended");
    }

    @Test
    void friendsCannotDenounceOrFightAndAnAllianceNeedsAFriendship()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a");
        final Nation b = faction(state, "b");
        meet(state, "a", "b", 60, 60);
        assertEquals(ProposalEvaluator.Reason.NEEDS_FRIENDSHIP,
            DiplomacyRules.refusal(state, C, a, b, C.treaties.get("alliance"), DAY, false));
        assertNull(DiplomacyRules.refusal(state, C, a, b, C.treaties.get("alliance"), DAY, true), "a renewal is never refused by these rules");
        assertTrue(Treaties.offered(C.treaties.get(DiplomacyRules.FRIENDSHIP)));
        Treaties.sign(state, C, C.treaties.get(DiplomacyRules.FRIENDSHIP), "a", "b", DAY, 50);
        assertTrue(DiplomacyRules.friends(state, C, "a", "b", DAY));
        assertEquals(Denouncements.Verdict.FRIENDS, Denouncements.check(state, C, "a", "b", DAY));
        assertEquals("friends", Wars.check(state, C, a, b, "border_dispute", "tribute", DAY, Wars.Settings.defaults(), null));
        assertNull(DiplomacyRules.refusal(state, C, a, b, C.treaties.get("alliance"), DAY, false));
        // A friendship held in the last 30 days still allows it.
        state.overhaul.diplomacy.friendships.put(Relation.key("a", "b"), DAY + 29);
        assertTrue(DiplomacyRules.friendshipHeld(state, C, "a", "b", DAY + 59));
        assertFalse(DiplomacyRules.friendshipHeld(state, C, "a", "b", DAY + 60));
        // An Oath-breaker gets no alliance or defensive pact.
        state.overhaul.diplomacy.reliability.put("b", 10.0);
        assertEquals(ProposalEvaluator.Reason.UNRELIABLE,
            DiplomacyRules.refusal(state, C, a, b, C.treaties.get("defensive_pact"), DAY, false));
    }

    @Test
    void anAiHoldsBackASurpriseWarAndDenouncesFirst()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a");
        final Nation b = faction(state, "b");
        meet(state, "a", "b", -40, 30);
        assertTrue(DiplomacyRules.aiHoldsBack(state, C, a, b, null, DAY, 50), "it denounces instead of declaring");
        assertNotNull(Denouncements.running(state, "a", "b", DAY));
        assertTrue(DiplomacyRules.aiHoldsBack(state, C, a, b, null, DAY + 9, 50), "still waiting");
        assertFalse(DiplomacyRules.aiHoldsBack(state, C, a, b, null, DAY + 10, 50), "after 10 days it may declare");
        assertFalse(DiplomacyRules.aiHoldsBack(state, C, a, b, "border_dispute", DAY, 50), "a casus belli needs no notice");
    }

    @Test
    void keptTreatyRaisesReliabilityAndRatingsSurviveASave()
    {
        final WorldState state = world();
        faction(state, "a");
        faction(state, "b");
        meet(state, "a", "b", 0, 50);
        final Treaty t = Treaties.sign(state, C, C.treaties.get("trade_agreement"), "a", "b", DAY, 50);
        DiplomacyRules.treatyKept(state, t);
        assertEquals(62.0, Reliability.of(state, "a"), 1e-9);
        Grievances.add(state, C, "a", "b", Grievances.RAZE, false, DAY);
        Denouncements.denounce(state, C, "a", "b", DAY, 50);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(62.0, back.overhaul.diplomacy.reliability.get("a"), 1e-9);
        assertEquals(Grievances.value(state, "a", "b"), Grievances.value(back, "a", "b"), 1e-9);
        assertEquals("raze", back.overhaul.diplomacy.grievances.get(Grievances.key("a", "b")).lastRule);
        assertNotNull(Denouncements.running(back, "a", "b", DAY + 1));
    }

    @Test
    void offChangesNothing()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        final WorldState state = world();
        final Nation a = faction(state, "a");
        final Nation b = faction(state, "b");
        meet(state, "a", "b", 60, 60);
        final Treaty nap = Treaties.sign(state, C, C.treaties.get("non_aggression"), "a", "b", DAY, 50);
        Treaties.breakTreaty(state, C, nap, "b", DAY + 1, 50);
        DiplomacyRules.warDeclared(state, C, "a", "b", null, DAY + 2);
        DiplomacyRules.threat(state, "a");
        assertTrue(state.overhaul.diplomacy.reliability.isEmpty());
        assertTrue(state.overhaul.diplomacy.grievances.isEmpty());
        assertFalse(Treaties.offered(C.treaties.get(DiplomacyRules.FRIENDSHIP)), "declared friendship is not offered while off");
        assertNull(DiplomacyRules.refusal(state, C, a, b, C.treaties.get("alliance"), DAY, false));
        assertEquals(0.0, DiplomacyRules.treatyValue(state, a, b), 1e-9);
        assertFalse(DiplomacyRules.aiHoldsBack(state, C, a, b, null, DAY, 50));
        assertEquals(0, DiplomacyDay.run(state, C, 1, DAY, 50).steps());
    }
}
