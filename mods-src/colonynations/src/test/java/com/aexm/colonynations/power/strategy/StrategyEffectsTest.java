package com.aexm.colonynations.power.strategy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Estimate;
import com.aexm.colonynations.power.threat.Threat;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Balance of Power Phase 3b: what strategies do and cost (spec 04 section 4 and Rule 9; docs/power/design.md section 13). */
class StrategyEffectsTest
{
    private static final Content C = TestContent.get();
    private static final ThreatDef.Effects E = C.threat().effects;
    private static final long DAY = 100;

    @AfterEach
    void switchBackOn()
    {
        StrategyEffects.enabled = true;
        com.aexm.colonynations.diplomacy.Subordination.enabled = true;
    }

    /** The war tests' hamlet: population 3, six level-1 buildings, defence 1; purse 22 of 44 at the start. */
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

    /** An AI monarchy with {@code towns} hamlets, Stability 50, War Support 60, no traits, a Balance of Power record. */
    private static Nation faction(final WorldState state, final String id, final int towns, final int x, final double bop)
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
        n.gov.warWeariness = 0;
        for (int i = 0; i < towns; i++)
        {
            final Settlement s = hamlet(id + i, id, x + i * 100);
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
        }
        n.capital = n.settlements.isEmpty() ? null : n.settlements.get(0);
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

    private static StrategyRecord strategy(final WorldState state, final String observer, final String target, final Strategy k, final double threat,
                                           final double score)
    {
        final StrategyRecord r = new StrategyRecord();
        r.observer = observer;
        r.target = target;
        r.strategy = k.id();
        r.threat = threat;
        r.score = score;
        r.sinceDay = DAY;
        r.day = DAY;
        state.strategies.put(StrategyRecord.key(observer, target), r);
        return r;
    }

    private static ThreatRecord threat(final WorldState state, final String observer, final String source, final double threat, final int level)
    {
        final ThreatRecord r = new ThreatRecord();
        r.observer = observer;
        r.source = source;
        r.threat = threat;
        r.level = level;
        r.intel = "envoys";
        r.day = DAY;
        state.threats.put(ThreatRecord.key(observer, source), r);
        return r;
    }

    private static Treaty treaty(final WorldState state, final String type, final String a, final String b)
    {
        final Treaty t = new Treaty();
        t.id = type + a + b;
        t.type = type;
        t.a = a;
        t.b = b;
        state.treaties.add(t);
        return t;
    }

    /** Design 13.4: armament from Balance and Seclusion, the war strength and defence need it raises, and its upkeep (Rule 9). */
    @Test
    void balancingArmsUpAndCostsUpkeep()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 2, 0, 30);
        faction(s, "b", 2, 3000, 60);
        assertEquals(6.0, Wars.strength(s, C, a), 1e-9, "two hamlets of power 4 x factor 0.75");
        strategy(s, "a", "b", Strategy.BALANCE, 0.7, 0.5);
        final double before = Treasury.funds(s, a, DAY);
        final StrategyEffects.Day d = StrategyEffects.day(s, C, DAY);
        assertEquals(0.7, a.gov.stance.get(StrategyEffects.ARMAMENT), 1e-9);
        // upkeep 0.2 emeralds x armament 0.7 x 2 settlements = 0.28 a day, paid from the capital's purse
        assertEquals(1, d.upkeep().size());
        assertEquals(0.28, d.upkeep().get(0).due(), 1e-9);
        assertEquals(0.28, d.upkeep().get(0).paid(), 1e-9);
        assertEquals(before - 0.28, Treasury.funds(s, a, DAY), 1e-9);
        assertFalse(a.gov.stance.containsKey(StrategyEffects.STABILITY));
        // a second run on the same day (the command "power now") charges nothing more
        final StrategyEffects.Day again = StrategyEffects.day(s, C, DAY);
        assertTrue(again.upkeep().isEmpty());
        assertEquals(before - 0.28, Treasury.funds(s, a, DAY), 1e-9);
        assertEquals(0.7, a.gov.stance.get(StrategyEffects.ARMAMENT), 1e-9);
        // strength x (1 + 0.10 x 0.7); defence need weight x (1 + 1.0 x 0.7)
        assertEquals(1.07, StrategyEffects.strengthFactor(C, a), 1e-9);
        assertEquals(6.0 * 1.07, Wars.strength(s, C, a), 1e-9);
        assertEquals(1.7, StrategyEffects.needFactor(C, a), 1e-9);
        // a faction seeking a protector or secluding itself arms half as much
        s.strategies.get(StrategyRecord.key("a", "b")).protector = true;
        assertEquals(0.35, StrategyEffects.armament(E, List.copyOf(s.strategies.values())), 1e-9);
        strategy(s, "a", "b", Strategy.SECLUSION, 0.7, 0.5);
        assertEquals(0.35, StrategyEffects.armament(E, List.copyOf(s.strategies.values())), 1e-9);
        strategy(s, "a", "b", Strategy.BANDWAGON, 0.7, 0.5);
        assertEquals(0, StrategyEffects.armament(E, List.copyOf(s.strategies.values())), 1e-9);
        // a faction that cannot pay: Stability target -3 x armament
        final Nation poor = faction(s, "poor", 0, 9000, 10);
        strategy(s, "poor", "b", Strategy.BALANCE, 1.0, 0.5);
        StrategyEffects.day(s, C, DAY + 1);
        assertEquals(-3.0, poor.gov.stance.get(StrategyEffects.STABILITY), 1e-9);
        StrategyEffects.day(s, C, DAY + 1);
        assertEquals(-3.0, poor.gov.stance.get(StrategyEffects.STABILITY), 1e-9, "the same day again: the penalty stands");
        final double support = 50;
        final double with = GovStats.target(C, poor, "stability", support);
        poor.gov.stance.clear();
        assertEquals(with + 3.0, GovStats.target(C, poor, "stability", support), 1e-9);
        // a player's faction has no stance
        a.kind = NationKind.PLAYER;
        StrategyEffects.day(s, C, DAY + 2);
        assertTrue(a.gov.stance.isEmpty());
        assertEquals(1.0, StrategyEffects.strengthFactor(C, a), 1e-9);
    }

    /** Rule 9: "Bandwagoning costs tribute and Legitimacy" (design 13.5). */
    @Test
    void bandwagoningCostsTributeAndLegitimacy()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 1, 0, 15);
        final Nation b = faction(s, "b", 2, 300, 70);
        a.treasury.put(Treasury.CURRENCY, 100.0);
        strategy(s, "a", "b", Strategy.BANDWAGON, 0.73, 0.46);
        final double legitimacy = GovStats.target(C, a, "legitimacy", 50);
        final double funds = Treasury.funds(s, a, DAY);
        assertEquals(122.0, funds, 1e-9, "100 in the treasury and the capital's purse of 22");
        final StrategyEffects.Day d = StrategyEffects.day(s, C, DAY);
        assertEquals(-5.0, a.gov.stance.get(StrategyEffects.LEGITIMACY), 1e-9);
        assertEquals(legitimacy - 5, GovStats.target(C, a, "legitimacy", 50), 1e-9);
        // tribute: 5% of 122 = 6.1 emeralds (at most 20), every 30 days
        assertEquals(List.of(new StrategyEffects.Tribute("a", "b", 6.1)), d.tributes());
        assertEquals(6.1, b.treasury.get(Treasury.CURRENCY), 1e-9);
        assertEquals(93.9, a.treasury.get(Treasury.CURRENCY), 1e-9);
        assertTrue(StrategyEffects.day(s, C, DAY + 29).tributes().isEmpty());
        assertEquals(1, StrategyEffects.day(s, C, DAY + 30).tributes().size());
        // a player's faction receives none yet (R-P15): the Legitimacy cost stays
        b.kind = NationKind.PLAYER;
        assertTrue(StrategyEffects.day(s, C, DAY + 60).tributes().isEmpty());
        assertEquals(-5.0, a.gov.stance.get(StrategyEffects.LEGITIMACY), 1e-9);
        // the strategy ends: the cost ends
        s.strategies.clear();
        StrategyEffects.day(s, C, DAY + 61);
        assertTrue(a.gov.stance.isEmpty());
    }

    /** Design 13.2: the strategy term of the war declaration value D. */
    @Test
    void strategiesMoveTheWarDeclarationValue()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 2, 0, 50);
        final Nation d = faction(s, "d", 1, 2000, 30);
        Wars.addGrievance(s, C, a.id, d.id, "broken_treaty", DAY);
        final double base = Wars.plan(s, C, a, d, "broken_treaty", "tribute", DAY).score();
        assertEquals(0, Wars.plan(s, C, a, d, "broken_treaty", "tribute", DAY).strategy(), 1e-9);
        // Opportunist: +10 x score 0.6; Hegemonic: +8 x min(1, 1.2); aligned strategies hold a faction back
        strategy(s, "a", "d", Strategy.OPPORTUNIST, 0.2, 0.6);
        assertEquals(6.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        assertEquals(base + 6.0, Wars.plan(s, C, a, d, "broken_treaty", "tribute", DAY).score(), 1e-9);
        strategy(s, "a", "d", Strategy.HEGEMONIC, 0.2, 1.2);
        assertEquals(8.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        strategy(s, "a", "d", Strategy.BANDWAGON, 0.7, 0.5);
        assertEquals(-15.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        strategy(s, "a", "d", Strategy.ACCOMMODATE, 0.5, 0.4);
        assertEquals(-15.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        strategy(s, "a", "d", Strategy.SECLUSION, 0.5, 0.4);
        assertEquals(-5.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        strategy(s, "a", "d", Strategy.BUCK_PASS, 0.5, 0.4);
        assertEquals(-5.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        strategy(s, "a", "d", Strategy.BALANCE, 0.7, 0.5);
        assertEquals(0, StrategyEffects.warTerm(s, C, a, d), 1e-9, "balancing is defensive");
        assertEquals(0, StrategyEffects.warTerm(s, C, d, a), 1e-9, "the term follows the attacker's own strategy");
        // switched off: no term
        strategy(s, "a", "d", Strategy.OPPORTUNIST, 0.2, 0.6);
        StrategyEffects.enabled = false;
        assertEquals(base, Wars.plan(s, C, a, d, "broken_treaty", "tribute", DAY).score(), 1e-9);
    }

    /**
     * Spec 04 section 3: an Opportunist "attacks or pressures a weakening or distracted neighbor", a Hegemon uses
     * "superiority to demand vassalage or tribute from weaker neighbors": the war review weighs such a target up to Neutral
     * standing, where it otherwise looks only at Unfriendly and Hostile rivals (design 13.2).
     */
    @Test
    void aHegemonPressesANeutralNeighbourIntoSubmission()
    {
        final Wars.Settings set = Wars.Settings.defaults();
        final WorldState s = world();
        final Nation a = faction(s, "a", 5, 0, 80);
        final Nation d = faction(s, "d", 1, 2000, 20);
        d.treasury.put(Treasury.CURRENCY, 50.0);
        final Relation r = s.relationOrCreate(a.id, d.id);
        r.base = 0;
        Wars.addGrievance(s, C, a.id, d.id, "broken_treaty", DAY);
        assertEquals(Standing.NEUTRAL, Relations.standing(r, DAY));
        assertNull(Wars.review(s, C, a, DAY, set, (k, x, y) -> true), "a Neutral neighbour is left alone without a strategy");
        strategy(s, "a", "d", Strategy.BALANCE, 0.5, 0.5);
        assertNull(Wars.review(s, C, a, DAY, set, (k, x, y) -> true), "balancing is no reason to attack");
        strategy(s, "a", "d", Strategy.HEGEMONIC, 0.1, 0.9);
        assertTrue(StrategyEffects.preysOn(s, C, "a", "d", Standing.NEUTRAL));
        assertTrue(StrategyEffects.preysOn(s, C, "a", "d", Standing.COLD));
        assertFalse(StrategyEffects.preysOn(s, C, "a", "d", Standing.CORDIAL), "never a faction it is on good terms with");
        assertFalse(StrategyEffects.preysOn(s, C, "d", "a", Standing.NEUTRAL));
        // the target's own chance is below 0.3: it gives in to the ultimatum; no war is fought. Since Phase 3c the Hegemon
        // demands vassalage (value 90 against tribute's 40; design 14.4): d becomes a's vassal
        final Wars.News n = Wars.review(s, C, a, DAY, set, (k, x, y) -> true);
        assertNotNull(n);
        assertEquals(Wars.Kind.ULTIMATUM_ACCEPTED, n.kind());
        assertEquals("vassal_treaty", n.detail());
        assertTrue(s.wars.isEmpty());
        assertEquals("a", com.aexm.colonynations.diplomacy.Subordination.lordOf(s, "d", DAY));
        assertEquals("vassal", Wars.check(s, C, a, d, null, "tribute", DAY + 100, set, null), "a lord does not attack its own vassal");
        assertEquals("vassal", Wars.check(s, C, d, a, null, "tribute", DAY + 100, set, null), "a vassal must break the treaty first");
        // with treaties of submission switched off it presses for tribute instead (Phase 3b's behaviour)
        final WorldState s1 = world();
        final Nation a1 = faction(s1, "a", 5, 0, 80);
        final Nation d1 = faction(s1, "d", 1, 2000, 20);
        d1.treasury.put(Treasury.CURRENCY, 50.0);
        s1.relationOrCreate(a1.id, d1.id).base = 0;
        Wars.addGrievance(s1, C, a1.id, d1.id, "broken_treaty", DAY);
        strategy(s1, "a", "d", Strategy.HEGEMONIC, 0.1, 0.9);
        com.aexm.colonynations.diplomacy.Subordination.enabled = false;
        final double fifth = Math.round(Treasury.funds(s1, d1, DAY) * 0.2 * 100) / 100.0;
        final Wars.News n1 = Wars.review(s1, C, a1, DAY, set, (k, x, y) -> true);
        assertNotNull(n1);
        assertEquals("tribute", n1.detail());
        assertEquals(50 - fifth, d1.treasury.get(Treasury.CURRENCY), 1e-9, "a fifth of the funds paid (Emerald Economy design 3.3)");
        com.aexm.colonynations.diplomacy.Subordination.enabled = true;
        // switched off: left alone again
        final WorldState s2 = world();
        final Nation a2 = faction(s2, "a", 5, 0, 80);
        final Nation d2 = faction(s2, "d", 1, 2000, 20);
        s2.relationOrCreate(a2.id, d2.id).base = 0;
        Wars.addGrievance(s2, C, a2.id, d2.id, "broken_treaty", DAY);
        strategy(s2, "a", "d", Strategy.HEGEMONIC, 0.1, 0.9);
        StrategyEffects.enabled = false;
        assertNull(Wars.review(s2, C, a2, DAY, set, (k, x, y) -> true));
    }

    /** Spec 04 section 4: "A declining former leader: higher war risk when a challenger approaches parity" (design 13.2). */
    @Test
    void powerTransitionRaisesTheWarValueNearParity()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 1, 0, 45);
        final Nation d = faction(s, "d", 1, 2000, 50);
        // a rose from 38 to 45 and d fell from 58 to 50 within 30 days (threshold 5)
        s.power.get("a").points.add(new PowerRecord.Point(DAY - 20, 38, 0));
        s.power.get("d").points.add(new PowerRecord.Point(DAY - 20, 58, 0));
        final ThreatRecord t = threat(s, "a", "d", 0.5, 1);
        t.perceivedBop = 50;
        t.intel = "envoys";
        assertFalse(StrategyEffects.transition(s, C, a, d), "a does not know d's trend without a trade agreement");
        t.intel = "trade";
        assertTrue(StrategyEffects.transition(s, C, a, d), "45 / 50 = 0.9, the challenger rises and the leader falls");
        assertEquals(5.0, StrategyEffects.warTerm(s, C, a, d), 1e-9);
        // the declining leader sees it too (a preventive war)
        final ThreatRecord back = threat(s, "d", "a", 0.5, 1);
        back.perceivedBop = 45;
        back.intel = "trade";
        assertTrue(StrategyEffects.transition(s, C, d, a));
        // far from parity: 45 / 70 = 0.64
        t.perceivedBop = 70;
        assertFalse(StrategyEffects.transition(s, C, a, d));
        // the one ahead is the one rising: no transition
        t.perceivedBop = 40;
        assertFalse(StrategyEffects.transition(s, C, a, d));
        // nobody moves
        t.perceivedBop = 50;
        s.power.get("d").points.clear();
        assertFalse(StrategyEffects.transition(s, C, a, d));
    }

    /** Spec 04 section 4: "A shared threat: former rivals become friendlier: Opinion drift up, treaty value up" (design 13.3). */
    @Test
    void aSharedThreatRaisesTreatyValueAndOpinion()
    {
        final WorldState s = world();
        final Nation a = faction(s, "a", 1, 0, 30);
        final Nation b = faction(s, "b", 1, 400, 40);
        faction(s, "c", 3, 800, 90);
        final Relation r = s.relationOrCreate("a", "b");
        threat(s, "a", "c", 0.7, 2);
        threat(s, "b", "c", 0.5, 1);
        threat(s, "a", "b", 0.9, 0); // not significant: does not count
        assertEquals(0.5, StrategyEffects.sharedThreat(s, "a", "b"), 1e-9, "the smaller of the two threats");
        assertEquals(0.5, StrategyEffects.sharedThreat(s, "b", "a"), 1e-9);
        assertEquals(0, StrategyEffects.sharedThreat(s, "a", "c"), 1e-9, "c is not a threat to itself");
        assertEquals(Map.of(Relation.key("a", "b"), 0.5), StrategyEffects.sharedThreats(s));
        // treaty value: security factor x shared x 1.0 (alliance and defensive pact 8, non-aggression 3, trade agreement none)
        assertEquals(4.0, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("alliance")), 1e-9);
        assertEquals(4.0, StrategyEffects.treatyValue(s, C, b, a, C.treaties.get("defensive_pact")), 1e-9);
        assertEquals(1.5, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("non_aggression")), 1e-9);
        assertEquals(0, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("trade_agreement")), 1e-9);
        // the AI's treaty evaluation carries it
        final AiDiplomacy.Settings set = new AiDiplomacy.Settings(1.0, 1, false, 100, m -> false);
        // (a non-aggression pact: it needs neutral standing only, so the evaluation reaches the terms)
        final double with = AiDiplomacy.value(s, C, a, b, C.treaties.get("non_aggression"), null, DAY, set).terms();
        StrategyEffects.enabled = false;
        final double without = AiDiplomacy.value(s, C, a, b, C.treaties.get("non_aggression"), null, DAY, set).terms();
        StrategyEffects.enabled = true;
        assertEquals(1.5, with - without, 1e-9);
        // a seeks a protector against c: a security treaty with a stronger faction is worth security x threat x 0.5 more
        strategy(s, "a", "c", Strategy.BALANCE, 0.7, 0.4).protector = true;
        assertEquals(4.0 + 8 * 0.7 * 0.5, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("defensive_pact")), 1e-9);
        assertEquals(4.0, StrategyEffects.treatyValue(s, C, b, a, C.treaties.get("defensive_pact")), 1e-9, "b seeks no protector");
        s.power.get("b").bop = 20;
        assertEquals(4.0, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("defensive_pact")), 1e-9, "a weaker faction is no protector");
        // toward the faction it bandwagons with: (peace + trade) x 0.5; toward one it balances against: -security
        s.strategies.clear();
        s.threats.clear();
        strategy(s, "a", "b", Strategy.BANDWAGON, 0.7, 0.5);
        assertEquals((6 + 0) * 0.5, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("non_aggression")), 1e-9);
        assertEquals((1 + 8) * 0.5, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("trade_agreement")), 1e-9);
        strategy(s, "a", "b", Strategy.BALANCE, 0.7, 0.5);
        assertEquals(-8.0, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("defensive_pact")), 1e-9);
        assertEquals(0, StrategyEffects.treatyValue(s, C, a, b, C.treaties.get("trade_agreement")), 1e-9, "trade with a rival is not held back");
        // opinion: the "Common enemy" modifier heads for 20 x shared by 0.5 a day and fades when the threat is gone
        s.strategies.clear();
        threat(s, "a", "c", 0.7, 2);
        threat(s, "b", "c", 0.5, 1);
        final double opinion = Relations.opinion(r, DAY);
        StrategyEffects.day(s, C, DAY);
        StrategyEffects.day(s, C, DAY); // the same day again: no second step
        assertEquals(0.5, StrategyEffects.commonEnemy(r), 1e-9);
        assertEquals(opinion + 0.5, Relations.opinion(r, DAY), 1e-9);
        for (int i = 1; i < 30; i++)
        {
            StrategyEffects.day(s, C, DAY + i);
        }
        assertEquals(10.0, StrategyEffects.commonEnemy(r), 1e-9, "20 x 0.5");
        // the modifier survives a save
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        assertEquals(10.0, StrategyEffects.commonEnemy(back.relation("a", "b")), 1e-9);
        s.threats.clear();
        StrategyEffects.day(s, C, DAY + 30);
        assertEquals(9.5, StrategyEffects.commonEnemy(r), 1e-9);
        for (int i = 31; i < 60; i++)
        {
            StrategyEffects.day(s, C, DAY + i);
        }
        assertEquals(0, StrategyEffects.commonEnemy(r), 1e-9);
        assertTrue(r.modifiers.stream().noneMatch(m -> StrategyEffects.COMMON_ENEMY_REASON.equals(m.reason)));
    }

    /** Design 13.6: the territory drive hook. */
    @Test
    void strategiesMoveTheTerritoryDrive()
    {
        final WorldState s = world();
        faction(s, "a", 1, 0, 60);
        faction(s, "b", 1, 400, 20);
        faction(s, "c", 1, 800, 90);
        assertTrue(StrategyEffects.drives(s, C).isEmpty());
        strategy(s, "a", "b", Strategy.OPPORTUNIST, 0.2, 0.8);
        assertEquals(1.12, StrategyEffects.drives(s, C).get("a"), 1e-9, "1 + 0.15 x 0.8");
        strategy(s, "a", "b", Strategy.HEGEMONIC, 0.2, 2.4);
        assertEquals(1.15, StrategyEffects.drives(s, C).get("a"), 1e-9, "the score counts up to 1");
        strategy(s, "a", "c", Strategy.SECLUSION, 0.6, 0.5);
        assertEquals(1.0, StrategyEffects.drive(E, List.copyOf(s.strategies.values())), 1e-9, "1 + 0.15 - 0.15");
        assertNull(StrategyEffects.drives(s, C).get("a"), "a drive of 1 is left out");
        s.strategies.clear();
        strategy(s, "b", "c", Strategy.SECLUSION, 0.6, 0.5);
        strategy(s, "b", "a", Strategy.BANDWAGON, 0.6, 0.5);
        assertEquals(0.8, StrategyEffects.drives(s, C).get("b"), 1e-9, "1 - 0.15 - 0.05");
        // the hook's default answers 1
        assertEquals(1.0, TerritoryInputs.balanceOfPower.applyAsDouble("a"), 1e-9);
        StrategyEffects.enabled = false;
        assertTrue(StrategyEffects.drives(s, C).isEmpty());
    }

    /** Rule 9: "Opportunism risks coalitions against you": a predatory faction looks more hostile (design 13.7). */
    @Test
    void predatoryFactionsLookMoreHostile()
    {
        final ThreatDef def = C.threat();
        final Threat.Intent i = Threat.intent(def, new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, false, 0, true, 3));
        assertEquals(0.3 + 0.2, i.value(), 1e-9, "designs on you 0.3; preys on 3 others: 0.3, capped at 0.2");
        assertEquals(List.of("predatory", "predatory_others"), i.reasons());
        assertEquals(0.1, Threat.intent(def, new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, false, 0, false, 1)).value(), 1e-9);
        // through the daily run: b is Opportunist toward a and toward x
        final WorldState s = world();
        final Nation a = faction(s, "a", 1, 0, 30);
        final Nation b = faction(s, "b", 1, 400, 40);
        final Nation c = faction(s, "c", 1, 800, 40);
        faction(s, "x", 1, 1200, 40);
        s.relationOrCreate("a", "b");
        s.relationOrCreate("c", "b");
        strategy(s, "b", "a", Strategy.OPPORTUNIST, 0.2, 0.6);
        strategy(s, "b", "x", Strategy.HEGEMONIC, 0.2, 0.6);
        ThreatRecord ab = ThreatDay.pair(new ThreatDay.World(s, C, DAY), null, ThreatDay.Spies.NONE, a, b);
        assertEquals(0.3 + 0.1, ab.intent, 1e-9);
        assertEquals(List.of("predatory", "predatory_others"), ab.reasons);
        final ThreatRecord cb = ThreatDay.pair(new ThreatDay.World(s, C, DAY), null, ThreatDay.Spies.NONE, c, b);
        assertEquals(0.2, cb.intent, 1e-9, "two victims that are not c");
        // a player's faction learns of designs on it only from trade-agreement intelligence up (D-P22)
        a.kind = NationKind.PLAYER;
        ab = ThreatDay.pair(new ThreatDay.World(s, C, DAY), null, ThreatDay.Spies.NONE, a, b);
        assertEquals(0.1, ab.intent, 1e-9);
        treaty(s, "trade_agreement", "a", "b");
        ab = ThreatDay.pair(new ThreatDay.World(s, C, DAY), null, ThreatDay.Spies.NONE, a, b);
        assertEquals(0.4, ab.intent, 1e-9);
        final Estimate est = ThreatDay.perceive(new ThreatDay.World(s, C, DAY), ThreatDay.Spies.NONE, a, "b");
        assertEquals("trade", est.intel().id());
        // switched off: nothing
        StrategyEffects.enabled = false;
        assertEquals(0, ThreatDay.pair(new ThreatDay.World(s, C, DAY), null, ThreatDay.Spies.NONE, a, b).intent, 1e-9);
    }

    /** Spec 04 section 3 "typical drivers": the Raiding goal drives Opportunist, the Hegemony goal Hegemonic (design 12.3). */
    @Test
    void goalsShiftStrategyWeights()
    {
        final ThreatDef.StrategySettings set = C.threat().strategy;
        final WorldState s = world();
        final Nation n = faction(s, "a", 1, 0, 30);
        assertEquals(1.0, Strategies.multiplier(C, set, n, Strategy.OPPORTUNIST), 1e-9);
        n.goal = "raiding_and_tribute";
        assertEquals(1.3, Strategies.multiplier(C, set, n, Strategy.OPPORTUNIST), 1e-9);
        assertEquals(1.0, Strategies.multiplier(C, set, n, Strategy.HEGEMONIC), 1e-9);
        n.goal2 = "hegemony";
        assertEquals(1.15, Strategies.multiplier(C, set, n, Strategy.HEGEMONIC), 1e-9, "a secondary goal counts half");
        n.goal = "hegemony";
        n.goal2 = null;
        assertEquals(1.3, Strategies.multiplier(C, set, n, Strategy.HEGEMONIC), 1e-9);
        n.goal = "maritime_commerce";
        assertEquals(1.0, Strategies.multiplier(C, set, n, Strategy.HEGEMONIC), 1e-9);
    }

    /** Spec 04 section 4: "Balancing coalition forms against it"; event "Coalition formed" (design 13.9). */
    @Test
    void factionsBalancingTheSameTargetAndBoundByTreatiesFormACoalition()
    {
        final WorldState s = world();
        for (final String id : List.of("a", "b", "c", "d", "t"))
        {
            faction(s, id, 1, 0, 40);
        }
        for (final String id : List.of("a", "b", "c", "d"))
        {
            strategy(s, id, "t", Strategy.BALANCE, 0.6, 0.5);
        }
        final Treaty ab = treaty(s, "alliance", "a", "b");
        treaty(s, "defensive_pact", "b", "c");
        treaty(s, "trade_agreement", "c", "d"); // trade does not bind
        assertTrue(Coalitions.run(s, C, DAY).isEmpty(), "no events on the very first run");
        assertEquals(1, s.coalitions.size());
        final Coalition first = s.coalitions.get(0);
        assertEquals("t", first.target);
        assertEquals(List.of("a", "b", "c"), first.members);
        assertEquals(List.of(first), Coalitions.against(s, "t"));
        assertEquals(List.of(first), Coalitions.of(s, "b"));
        assertTrue(Coalitions.of(s, "d").isEmpty(), "d balances alone");
        // d joins by a defensive pact: the coalition changes and keeps its id
        final Treaty cd = treaty(s, "defensive_pact", "c", "d");
        List<Coalitions.Change> ch = Coalitions.run(s, C, DAY + 1);
        assertEquals(1, ch.size());
        assertEquals(Coalitions.Kind.CHANGED, ch.get(0).kind());
        assertEquals(first.id, s.coalitions.get(0).id);
        assertEquals(List.of("a", "b", "c", "d"), s.coalitions.get(0).members);
        assertEquals(DAY, s.coalitions.get(0).formedDay);
        // the save keeps it
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        assertEquals(List.of("a", "b", "c", "d"), back.coalitions.get(0).members);
        assertEquals(DAY + 1, back.coalitionsDay);
        // the alliance ends: a drops out; b stops balancing: c and d remain
        s.treaties.remove(ab);
        s.strategies.remove(StrategyRecord.key("b", "t"));
        ch = Coalitions.run(s, C, DAY + 2);
        assertEquals(1, ch.size());
        assertEquals(List.of("c", "d"), s.coalitions.get(0).members);
        // the last pact ends: dissolved
        s.treaties.remove(cd);
        ch = Coalitions.run(s, C, DAY + 3);
        assertEquals(1, ch.size());
        assertEquals(Coalitions.Kind.DISSOLVED, ch.get(0).kind());
        assertTrue(s.coalitions.isEmpty());
        // a new one forms and is announced with a new id
        treaty(s, "alliance", "a", "c");
        ch = Coalitions.run(s, C, DAY + 4);
        assertEquals(1, ch.size());
        assertEquals(Coalitions.Kind.FORMED, ch.get(0).kind());
        assertEquals(List.of("a", "c"), ch.get(0).coalition().members);
        assertNotEquals(first.id, ch.get(0).coalition().id);
        assertEquals(DAY + 4, ch.get(0).coalition().formedDay);
        // switched off: none
        StrategyEffects.enabled = false;
        Coalitions.run(s, C, DAY + 5);
        assertTrue(s.coalitions.isEmpty());
    }
}
