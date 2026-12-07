package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.strategy.Strategy;
import com.aexm.colonynations.power.strategy.StrategyEffects;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Balance of Power Phase 3c: treaties of submission (spec 04 section 3, Bandwagon "tribute, vassal treaty", Hegemonic
 * "demand vassalage or tribute"; docs/power/design.md section 14).
 */
class SubordinationTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 100;
    private static final int CAP = 200;
    private static final AiDiplomacy.Settings AI = new AiDiplomacy.Settings(1.0, 3, false, CAP, m -> false);
    private static final TreatyDef TRIBUTE = C.treaties.get(Subordination.TRIBUTE);
    private static final TreatyDef VASSAL = C.treaties.get(Subordination.VASSAL);

    @AfterEach
    void switchBackOn()
    {
        Subordination.enabled = true;
        StrategyEffects.enabled = true;
    }

    private static Settlement hamlet(final String id, final String nation, final int x)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = nation;
        s.name = id;
        s.population = 3;
        s.defense = 1;
        s.x = x;
        for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
        {
            s.buildings.add(new BuildingRecord(b, 1));
        }
        return s;
    }

    /** An AI monarchy with {@code towns} hamlets, no traits, a Balance of Power record and {@code money} in its treasury. */
    private static Nation faction(final WorldState state, final String id, final int towns, final int x, final double bop, final double money)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.stability = 50;
        n.gov.warSupport = 60;
        for (int i = 0; i < towns; i++)
        {
            final Settlement s = hamlet(id + i, id, x + i * 100);
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
        }
        n.capital = n.settlements.isEmpty() ? null : n.settlements.get(0);
        n.treasury.put(Treasury.CURRENCY, money);
        state.nations.put(id, n);
        final PowerRecord p = new PowerRecord();
        p.day = DAY;
        p.bop = bop;
        state.power.put(id, p);
        return n;
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    private static void strategy(final WorldState state, final String observer, final String target, final Strategy k)
    {
        final StrategyRecord r = new StrategyRecord();
        r.observer = observer;
        r.target = target;
        r.strategy = k.id();
        r.threat = 0.7;
        r.score = 0.8;
        r.sinceDay = DAY;
        r.day = DAY;
        state.strategies.put(StrategyRecord.key(observer, target), r);
    }

    private static double money(final Nation n)
    {
        return n.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
    }

    @Test
    void theDataDescribesBothTreaties()
    {
        assertTrue(TRIBUTE.subordinate && TRIBUTE.proposable && !TRIBUTE.permanent);
        assertEquals(0.05, TRIBUTE.tributeShare, 1e-12);
        assertEquals(20, TRIBUTE.tributeMax, 1e-12);
        assertEquals(30, TRIBUTE.tributeDays);
        assertTrue(VASSAL.subordinate && !VASSAL.proposable && VASSAL.permanent);
        assertTrue(VASSAL.includes.containsAll(List.of("alliance", "defensive_pact", "non_aggression", "tribute_treaty")));
        assertEquals(0.9, VASSAL.revoltRatio, 1e-12);
        assertEquals(4, VASSAL.maxPerLord);
        assertTrue(C.warGoals.get(Wars.VASSALIZATION).available && C.warGoals.get(Wars.RELEASE_VASSAL).available);
        assertTrue(C.peaceTerms.get(Subordination.VASSAL).available && C.peaceTerms.get(Wars.RELEASE_VASSAL).available);
        assertEquals(1.0, C.bopWeights().treatyWeights.get(Subordination.VASSAL), 1e-12, "a vassal counts like an ally (design 14.5)");
    }

    /** Spec 04: Bandwagon "aligns with the threat: tribute". The weaker side pays; a bandwagoner wants to (design 14.1, 14.2). */
    @Test
    void theStrongerSideIsLordAndABandwagonerOffersTribute()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 5, 0, 80, 0);
        final Nation d = faction(s, "d", 1, 600, 20, 0);
        s.relationOrCreate(a.id, d.id).base = 0;
        assertEquals("a", Subordination.stronger(s, C, "a", "d"));
        assertEquals("a", Subordination.stronger(s, C, "d", "a"));
        s.power.get("d").bop = 80;
        assertEquals("a", Subordination.stronger(s, C, "d", "a"), "a tie goes to the lower id");
        s.power.get("d").bop = 20;
        // values: lord +10, payer -8, +24 while it bandwagons with the lord
        assertEquals(10, Subordination.value(s, C, a, d, TRIBUTE), 1e-12);
        assertEquals(-8, Subordination.value(s, C, d, a, TRIBUTE), 1e-12);
        assertEquals(0, Subordination.value(s, C, d, a, C.treaties.get("trade_agreement")), 1e-12);
        final ProposalEvaluator.Result unwilling = AiDiplomacy.value(s, C, d, a, TRIBUTE, null, DAY, AI);
        assertFalse(unwilling.accepted(), "nobody pays tribute without a reason: " + unwilling);
        assertFalse(AiDiplomacy.tributeFits(s, C, "a", "d"), "the stronger side does not ask a faction that does not bandwagon (D-P39)");
        strategy(s, "d", "a", Strategy.BANDWAGON);
        assertTrue(AiDiplomacy.tributeFits(s, C, "a", "d") && AiDiplomacy.tributeFits(s, C, "d", "a"), "either side may put it forward");
        assertEquals(16, Subordination.value(s, C, d, a, TRIBUTE), 1e-12);
        final ProposalEvaluator.Result payer = AiDiplomacy.value(s, C, d, a, TRIBUTE, null, DAY, AI);
        assertTrue(payer.accepted() && payer.utility() >= AiDiplomacy.PROPOSE_MARGIN, "the bandwagoner proposes it: " + payer);
        assertTrue(AiDiplomacy.value(s, C, a, d, TRIBUTE, null, DAY, AI).accepted(), "the lord accepts");
        // an embargo stops trade, not tribute; no government's treaty list forbids it; the vassal treaty is never offered
        s.relationOrCreate(a.id, d.id).embargo = true;
        assertTrue(AiDiplomacy.value(s, C, d, a, TRIBUTE, null, DAY, AI).accepted());
        assertEquals(ProposalEvaluator.Reason.EMBARGO, AiDiplomacy.value(s, C, d, a, C.treaties.get("trade_agreement"), null, DAY, AI).reason());
        s.relationOrCreate(a.id, d.id).embargo = false;
        d.government = "shogunate";
        assertFalse(C.governments.get("shogunate").allowedTreaties.isEmpty());
        assertFalse(C.governments.get("shogunate").allowedTreaties.contains(Subordination.TRIBUTE));
        assertTrue(AiDiplomacy.value(s, C, d, a, TRIBUTE, null, DAY, AI).accepted(), "submission is not on a government's list (D-P35)");
        d.government = "monarchy";
        assertEquals(ProposalEvaluator.Reason.NOT_OFFERED, AiDiplomacy.value(s, C, d, a, VASSAL, null, DAY, AI).reason());
        // signed by the payer: the lord is still the stronger side
        final Treaty t = Treaties.sign(s, C, TRIBUTE, "d", "a", DAY, CAP);
        assertEquals("a", t.lord);
        assertEquals(DAY + 120, t.expiresDay);
        assertTrue(Subordination.pays(s, C, "d", "a", DAY));
        assertFalse(Subordination.pays(s, C, "a", "d", DAY));
    }

    /** Design 14.3: every 30 days min(20, 5% of funds); the standing tribute of Phase 3b stops toward that lord. */
    @Test
    void tributeIsPaidEveryThirtyDaysInsteadOfTheStandingTribute()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 5, 0, 80, 0);
        final Nation d = faction(s, "d", 1, 600, 20, 1000);
        final Treaty t = Treaties.sign(s, C, TRIBUTE, "d", "a", DAY, CAP);
        assertTrue(Subordination.day(s, C, DAY + 29, CAP).payments().isEmpty());
        final Subordination.Day due = Subordination.day(s, C, DAY + 30, CAP);
        assertEquals(1, due.payments().size());
        assertEquals(20, due.payments().get(0).paid(), 1e-9, "5% of more than 1000 is capped at 20");
        assertEquals(20, money(a), 1e-9);
        assertEquals(980, money(d), 1e-9);
        assertEquals(DAY + 30, t.paidDay);
        assertTrue(Subordination.day(s, C, DAY + 59, CAP).payments().isEmpty());
        assertEquals(1, Subordination.day(s, C, DAY + 60, CAP).payments().size());
        assertEquals(40, money(a), 1e-9);
        // d also bandwagons with a: Legitimacy still pays, but no second tribute (Phase 3b's goes only where no treaty runs)
        strategy(s, "d", "a", Strategy.BANDWAGON);
        StrategyEffects.day(s, C, DAY + 61);
        assertEquals(40, money(a), 1e-9);
        assertEquals(C.threat().effects.bandwagon.legitimacy, d.gov.stance.get("legitimacy"), 1e-9);
        // a player's faction as lord: delivered as emerald items to its capital (Emerald Economy design 2.5), with or without a government
        final Nation p = faction(s, "p", 1, 1200, 90, 0);
        p.kind = NationKind.PLAYER;
        final Nation e = faction(s, "e", 1, 1800, 10, 1000);
        Treaties.sign(s, C, TRIBUTE, "e", "p", DAY + 61, CAP);
        Subordination.day(s, C, DAY + 91, CAP);
        assertEquals(20, s.economy.payouts.get(p.id), 1e-9);
        assertEquals(0, money(p), 1e-9);
        p.gov = null;
        Subordination.day(s, C, DAY + 121, CAP);
        assertEquals(40, s.economy.payouts.get(p.id), 1e-9, "without a government it is delivered the same way");
        assertEquals(0, money(p), 1e-9);
        // the save keeps lord, paid day and what a player is owed
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        final Treaty bt = Treaties.find(back, t.id);
        assertEquals("a", bt.lord);
        assertEquals(t.paidDay, bt.paidDay);
        assertNotNull(e);
    }

    /** Spec 04: a Hegemon "uses superiority to demand vassalage"; the vassal serves like an ally (design 14.4). */
    @Test
    void aHegemonMayDemandVassalageAndTheVassalServesItsLord()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 5, 0, 80, 0);
        final Nation d = faction(s, "d", 1, 600, 20, 0);
        final Nation e = faction(s, "e", 1, 1200, 15, 0);
        final Nation p = faction(s, "p", 1, 1800, 10, 0);
        p.kind = NationKind.PLAYER;
        assertEquals("vassal_goal", Wars.submissionRefused(s, C, a, d, Wars.VASSALIZATION, DAY), "an AI faction needs to follow Hegemonic");
        strategy(s, "a", "d", Strategy.HEGEMONIC);
        assertNull(Wars.submissionRefused(s, C, a, d, Wars.VASSALIZATION, DAY));
        StrategyEffects.enabled = false;
        assertEquals("vassal_goal", Wars.submissionRefused(s, C, a, d, Wars.VASSALIZATION, DAY), "strategies change nothing while their effects are off");
        StrategyEffects.enabled = true;
        strategy(s, "a", "p", Strategy.HEGEMONIC);
        assertEquals("vassal_player", Wars.submissionRefused(s, C, a, p, Wars.VASSALIZATION, DAY), "never a player's faction by force (spec 02)");
        assertNull(Wars.submissionRefused(s, C, p, d, Wars.VASSALIZATION, DAY), "a player may fight for it");
        assertEquals("vassal_goal", Wars.submissionRefused(s, C, a, d, Wars.RELEASE_VASSAL, DAY), "d holds no vassal");
        // the term: d becomes a's vassal; its own vassal e goes free
        Subordination.submit(s, C, VASSAL, d, e, DAY, CAP);
        assertEquals(List.of("e"), Subordination.vassals(s, "d", DAY));
        Wars.applyTerm(s, C, Subordination.VASSAL, a, d, DAY, CAP);
        assertEquals("a", Subordination.lordOf(s, "d", DAY));
        assertNull(Subordination.lordOf(s, "e", DAY), "a vassal holds no vassals: becoming one frees its own");
        assertTrue(Subordination.vassals(s, "d", DAY).isEmpty());
        // it binds like an alliance: d fights at a's side, sees a as allies see each other, and no war between them
        assertTrue(Treaties.covers(s, C, "a", "d", "alliance", DAY));
        assertTrue(Wars.allies(s, C, a, e, false, DAY).contains("d"));
        assertEquals("vassal", Wars.check(s, C, a, d, null, "tribute", DAY + 100, Wars.Settings.defaults(), null));
        // a vassal takes no vassals; a lord holds at most four
        strategy(s, "d", "e", Strategy.HEGEMONIC);
        assertEquals("vassal_goal", Wars.submissionRefused(s, C, d, e, Wars.VASSALIZATION, DAY));
        for (final String id : List.of("v1", "v2", "v3"))
        {
            Subordination.submit(s, C, VASSAL, a, faction(s, id, 1, 3000, 5, 0), DAY, CAP);
        }
        strategy(s, "a", "e", Strategy.HEGEMONIC);
        assertEquals("vassal_goal", Wars.submissionRefused(s, C, a, e, Wars.VASSALIZATION, DAY), "four vassals already");
        // release: e defeats a and frees the vassal nearest to it (d at x 600 is nearer to e at 1200 than v1..v3 at 3000)
        assertNull(Wars.submissionRefused(s, C, e, a, Wars.RELEASE_VASSAL, DAY));
        Wars.applyTerm(s, C, Wars.RELEASE_VASSAL, e, a, DAY, CAP);
        assertNull(Subordination.lordOf(s, "d", DAY));
        assertEquals(3, Subordination.vassals(s, "a", DAY).size());
        // the tribute of a vassal: 10% of funds, at most 40
        final Nation v1 = s.nation("v1");
        v1.treasury.put(Treasury.CURRENCY, 1000.0);
        Subordination.day(s, C, DAY + 30, CAP);
        assertEquals(960, money(v1), 1e-9);
    }

    /** Spec 01: vassals "can rebel"; spec 04: an Honor-bound faction never breaks a treaty to change its course (design 14.3). */
    @Test
    void aStrongVassalRevoltsUnlessItKeepsItsWord()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 5, 0, 80, 0);
        final Nation d = faction(s, "d", 1, 600, 70, 0);
        Subordination.submit(s, C, VASSAL, a, d, DAY, CAP);
        assertTrue(Subordination.day(s, C, DAY + 1, CAP).revolts().isEmpty(), "70 is below 0.9 x 80 = 72");
        s.power.get("d").bop = 72;
        d.gov.traits.add("honor_bound");
        assertTrue(Subordination.day(s, C, DAY + 2, CAP).revolts().isEmpty(), "an Honor-bound vassal keeps its oath");
        d.gov.traits.clear();
        d.gov.leaderTraits.add("honorable");
        assertTrue(Subordination.day(s, C, DAY + 3, CAP).revolts().isEmpty(), "so does an honourable ruler");
        assertEquals("a", Subordination.lordOf(s, "d", DAY + 3));
        d.gov.leaderTraits.clear();
        final Subordination.Day day = Subordination.day(s, C, DAY + 4, CAP);
        assertEquals(List.of("d"), day.revolts());
        assertNull(Subordination.lordOf(s, "d", DAY + 4));
        assertEquals(Treaties.Kind.BROKEN, day.changes().get(0).kind());
        assertTrue(Wars.hasCasusBelli(s, "a", "d", "broken_treaty", DAY + 4), "the lord may punish the revolt");
        assertEquals(1, d.treatiesBroken);
    }

    /** Spec 04 test "Honor-bound factions never break treaties to change strategy", in AI diplomacy (design 14.6). */
    @Test
    void anHonourBoundFactionNeverBreaksATreatyItNoLongerWants()
    {
        for (final boolean honour : new boolean[] {false, true})
        {
            final WorldState s = world();
            final Nation a = faction(s, "a", 5, 0, 80, 0);
            final Nation d = faction(s, "d", 1, 600, 20, 0);
            d.personalities = new ArrayList<>(List.of("opportunistic"));
            final Relation r = s.relationOrCreate(a.id, d.id);
            r.base = -60;
            final Treaty t = Treaties.sign(s, C, TRIBUTE, "d", "a", DAY, CAP);
            assertTrue(AiDiplomacy.value(s, C, d, a, TRIBUTE, t, DAY + 1, AI).utility() < AiDiplomacy.BREAK_UTILITY,
                "d no longer bandwagons: the treaty is worth far less than nothing to it");
            if (honour)
            {
                d.gov.traits.add("honor_bound");
            }
            AiDiplomacy.decideNow(s, C, d, DAY + 1, AI, new SplittableRandom(1));
            assertEquals(honour, s.treaties.contains(t), honour ? "an Honor-bound faction keeps it" : "an opportunist breaks it");
        }
    }

    /** Config power.vassals off: nothing new, running ones end without penalty, the goals are refused (design 14.7). */
    @Test
    void switchedOffTreatiesOfSubmissionEndWithoutPenalty()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 5, 0, 80, 0);
        final Nation d = faction(s, "d", 1, 600, 20, 0);
        Subordination.submit(s, C, VASSAL, a, d, DAY, CAP);
        Subordination.enabled = false;
        assertEquals(ProposalEvaluator.Reason.NOT_OFFERED, AiDiplomacy.value(s, C, d, a, TRIBUTE, null, DAY, AI).reason());
        assertEquals("goal", Wars.submissionRefused(s, C, a, d, Wars.VASSALIZATION, DAY));
        final Subordination.Day day = Subordination.day(s, C, DAY + 1, CAP);
        assertEquals(Treaties.Kind.WITHDRAWN, day.changes().get(0).kind());
        assertNull(Subordination.lordOf(s, "d", DAY + 1));
        assertEquals(0, d.treatiesBroken);
        assertFalse(Wars.hasCasusBelli(s, "a", "d", "broken_treaty", DAY + 1));
    }
}
