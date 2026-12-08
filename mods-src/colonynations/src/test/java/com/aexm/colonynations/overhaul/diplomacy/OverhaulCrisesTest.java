package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 6 part 4 (docs/overhaul/design.md 10.1 and 10.3): Coalition Crises. Design 10.1's worked example; a
 * captured capital starts a crisis that the victim, a threatened AI faction and (on the other side) the target's ally
 * join, with both joining the running war; freeing the capital wins it for the coalition with its rewards and the
 * target's grievance; time running out wins it for the target; a holy city and a runaway power start crises; a
 * player's choice; the limits; a save round trip; nothing while switched off.
 */
class OverhaulCrisesTest
{
    private static final Content C = TestContent.get();
    private static final double EPS = 1e-9;

    private WorldState state;
    private Nation target;
    private Nation victim;
    private Nation rival;
    private Nation friend;
    private Settlement victimCapital;
    private War war;

    @BeforeEach
    void setUp()
    {
        Crises.settings = Crises.Settings.defaults();
        state = new WorldState();
        state.day = 10;
        target = faction("t", 0);
        victim = faction("v", 2000);
        rival = faction("f", 4000);
        friend = faction("s", 6000);
        victimCapital = state.settlement(victim.capital);
        relation("f", "t", -20);
        relation("s", "t", 50);
        relation("v", "t", -30);
        relation("f", "v", 0);
        relation("s", "f", 0);
        threat("f", "t", 0.6);
        final Treaty t = new Treaty();
        t.id = "al";
        t.type = Alliances.ALLIANCE;
        t.a = "s";
        t.b = "t";
        t.signedDay = 1;
        state.treaties.add(t);
        state.nextId = 100;
    }

    @AfterEach
    void tearDown()
    {
        Crises.settings = Crises.Settings.off();
    }

    private Nation faction(final String id, final int x)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = "northfolk";
        n.government = "monarchy";
        final CultureDef cd = C.cultures.get(n.culture);
        Governments.setUp(n, C, cd, "temperate", C.nameLists.get(cd.names), 5L, state.day, true);
        n.gov.influence = 40;
        final Settlement s = new Settlement();
        s.id = id + "_cap";
        s.name = id + "_cap";
        s.nation = id;
        s.dimension = "minecraft:overworld";
        s.x = x;
        s.population = 20;
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 2));
        n.settlements.add(s.id);
        n.capital = s.id;
        state.settlements.put(s.id, s);
        state.nations.put(id, n);
        return n;
    }

    private void relation(final String a, final String b, final double base)
    {
        state.relationOrCreate(a, b).base = base;
    }

    private void threat(final String observer, final String source, final double value)
    {
        final ThreatRecord r = new ThreatRecord();
        r.observer = observer;
        r.source = source;
        r.threat = value;
        state.threats.put(ThreatRecord.key(observer, source), r);
    }

    /** T at war with V, holding V's capital (08's taken capital). */
    private void takeCapital()
    {
        war = new War();
        war.id = "w1";
        war.attacker = "t";
        war.defender = "v";
        war.startDay = 5;
        war.occupied.add(victimCapital.id);
        state.wars.add(war);
        final CapitalRecord r = new CapitalRecord();
        r.takenCapital = victimCapital.id;
        r.takenWar = war.id;
        state.capitals.put("v", r);
    }

    @Test
    void workedExample()
    {
        // design 10.1: threat 0.6, G 40, opinion -20, no agenda, not allied: J = 0.30 + 0.12 + 0.06 = 0.48, joins
        assertEquals(0.48, Crises.score(0.6, 40, -20, 0, false), EPS);
        assertTrue(Crises.score(0.6, 40, -20, 0, false) >= Crises.JOIN_AT);
        // the same faction allied with the target: 0.08, stays out
        assertEquals(0.08, Crises.score(0.6, 40, -20, 0, true), EPS);
        // a warm ally: -0.15 - 0.4 = -0.55, takes the target's side
        assertEquals(-0.55, Crises.score(0, 0, 50, 0, true), EPS);
    }

    @Test
    void capitalTakenStartsCrisisAndSidesJoinTheWar()
    {
        takeCapital();
        final Crises.Day d = Crises.day(state, C, 10);
        assertEquals(1, d.started().size());
        final Crisis c = Crises.get(state, d.started().get(0));
        assertNotNull(c);
        assertEquals("capital_taken", c.type);
        assertEquals("t", c.target);
        assertEquals("v", c.victim);
        assertEquals(victimCapital.id, c.settlement);
        assertEquals(10 + C.crises.get("capital_taken").days, c.endDay);
        assertEquals("v", c.coalition.get(0));
        assertTrue(c.coalition.contains("f"));
        assertFalse(c.coalition.contains("s"));
        assertTrue(c.supporters.contains("s"));
        // the coalition joins V's war as V's allies, the target's ally on T's side
        assertTrue(war.defenderAllies.contains("f"));
        assertTrue(war.attackerAllies.contains("s"));
        assertEquals(1, state.overhaul.diplomacy.drainCrisisNews().size());
        // the same condition the next day starts nothing new
        assertTrue(Crises.day(state, C, 11).started().isEmpty());
        assertEquals(1, Crises.running(state).size());
    }

    @Test
    void freeingTheCapitalWinsForTheCoalition()
    {
        takeCapital();
        final Crisis c = Crises.get(state, Crises.day(state, C, 10).started().get(0));
        final double relF = Reliability.of(state, "f");
        // V retakes its capital
        war.occupied.clear();
        final Crises.Day d = Crises.day(state, C, 20);
        assertEquals(java.util.List.of(c.id), d.resolved());
        assertEquals(Crisis.COALITION, c.winner);
        assertEquals(20, c.resolvedDay);
        assertFalse(c.running());
        // winners +15 Influence, +5 Reliability, +10 opinion with each other; losers -20 Influence, -10 opinion with winners
        assertEquals(55, rival.gov.influence, EPS);
        assertEquals(55, victim.gov.influence, EPS);
        assertEquals(20, target.gov.influence, EPS);
        assertEquals(20, friend.gov.influence, EPS);
        assertEquals(Math.min(100, relF + 5), Reliability.of(state, "f"), EPS);
        assertEquals(10, modifier(state.relation("f", "v"), Crises.WON), EPS);
        assertEquals(-10, modifier(state.relation("s", "f"), Crises.LOST), EPS);
        // T holds a 20 grievance from each winner
        assertEquals(20, Grievances.value(state, "f", "t"), EPS);
        assertEquals(20, Grievances.value(state, "v", "t"), EPS);
        assertEquals(0, Grievances.value(state, "s", "t"), EPS);
        assertTrue(Crises.running(state).isEmpty());
    }

    @Test
    void timeRunsOutForTheTarget()
    {
        takeCapital();
        final Crisis c = Crises.get(state, Crises.day(state, C, 10).started().get(0));
        assertTrue(Crises.day(state, C, c.endDay - 1).resolved().isEmpty());
        Crises.day(state, C, c.endDay);
        assertEquals(Crisis.TARGET, c.winner);
        assertEquals(java.util.List.of("t", "s"), Crises.winners(c));
        assertEquals(55, target.gov.influence, EPS);
        assertEquals(20, rival.gov.influence, EPS);
        assertEquals(0, Grievances.value(state, "f", "t"), EPS);
    }

    @Test
    void holyCityAndRunawayStartCrises()
    {
        // V's Great Temple stands in a town T took in a running war
        final Settlement temple = victimCapital;
        final CapitalRecord r = new CapitalRecord();
        final CapitalRecord.Core core = new CapitalRecord.Core();
        core.type = CoreHuts.GREAT_TEMPLE;
        core.settlement = temple.id;
        core.level = 1;
        r.core.add(core);
        state.capitals.put("v", r);
        war = new War();
        war.id = "w2";
        war.attacker = "t";
        war.defender = "v";
        war.occupied.add(temple.id);
        state.wars.add(war);
        assertTrue(Crises.conditions(state, C, 10).contains("holy_city|" + temple.id + "|v|t"));
        // F alone of T's three AI observers (F, S, V) sees T as runaway: not enough; F and V (two of three) are
        state.wars.clear();
        final StrategyRecord sr = new StrategyRecord();
        sr.runaway = 0.6;
        state.strategies.put(StrategyRecord.key("f", "t"), sr);
        assertFalse(Crises.conditions(state, C, 10).contains("runaway|||t"));
        final StrategyRecord sv = new StrategyRecord();
        sv.runaway = 0.5;
        state.strategies.put(StrategyRecord.key("v", "t"), sv);
        assertTrue(Crises.conditions(state, C, 10).contains("runaway|||t"));
        final Crisis c = Crises.get(state, Crises.day(state, C, 10).started().get(0));
        assertEquals("runaway_power", c.type);
        assertEquals("take_or_peace", C.crises.get(c.type).goal);
        // a coalition member taking one of T's towns meets the goal
        state.settlement("t_cap").nation = "f";
        assertTrue(Crises.goalMet(state, C, c));
    }

    @Test
    void playerChoosesOnce()
    {
        final Nation p = faction("p", 8000);
        p.kind = NationKind.PLAYER;
        relation("p", "t", 0);
        takeCapital();
        final Crisis c = Crises.get(state, Crises.day(state, C, 10).started().get(0));
        assertFalse(c.coalition.contains("p"));
        assertEquals(Crises.Verdict.NOT_BOUND, Crises.choose(state, "p", c.id, Crisis.TARGET, 11));
        assertEquals(Crises.Verdict.INVOLVED, Crises.check(state, "t", c.id, Crisis.COALITION, 11));
        assertEquals(Crises.Verdict.INVOLVED, Crises.check(state, "v", c.id, Crisis.TARGET, 11));
        assertEquals(Crises.Verdict.UNKNOWN, Crises.choose(state, "p", "nope", Crisis.COALITION, 11));
        assertEquals(Crises.Verdict.OK, Crises.choose(state, "p", c.id, Crisis.COALITION, 11));
        assertTrue(c.coalition.contains("p"));
        assertEquals(Crisis.COALITION, c.side("p"));
        assertTrue(war.defenderAllies.contains("p"));
        assertEquals(Crises.Verdict.CHOSEN, Crises.choose(state, "p", c.id, Crisis.NONE, 12));
        Crises.settings = Crises.Settings.off();
        assertEquals(Crises.Verdict.OFF, Crises.check(state, "s", c.id, Crisis.COALITION, 12));
    }

    @Test
    void limitsAndSaveRoundTrip()
    {
        final Crisis a = Crises.start(state, C, "raze", "t", "v", victimCapital.id, 10);
        assertNotNull(a);
        assertEquals("settlement_razed", a.type);
        // one per target
        assertNull(Crises.start(state, C, "runaway", "t", null, null, 10));
        assertNull(Crises.start(state, C, "nope", "f", null, null, 10));
        assertNotNull(Crises.start(state, C, "runaway", "f", null, null, 10));
        // at most maxCrises (2)
        assertNull(Crises.start(state, C, "runaway", "s", null, null, 10));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(2, Crises.running(back).size());
        final Crisis b = Crises.get(back, a.id);
        assertEquals(a.coalition, b.coalition);
        assertEquals(a.endDay, b.endDay);
        assertEquals(state.overhaul.diplomacy.crisisSeq, back.overhaul.diplomacy.crisisSeq);
    }

    @Test
    void nothingWhileOff()
    {
        Crises.settings = Crises.Settings.off();
        takeCapital();
        assertEquals(Crises.Day.NONE, Crises.day(state, C, 10));
        assertNull(Crises.start(state, C, "raze", "t", "v", null, 10));
        assertNull(Crises.razed(state, C, "t", "v", null, 10));
        assertTrue(state.overhaul.diplomacy.crises.isEmpty());
    }

    private static double modifier(final Relation r, final String reason)
    {
        assertNotNull(r);
        for (final com.aexm.colonynations.diplomacy.OpinionModifier m : r.modifiers)
        {
            if (reason.equals(m.reason))
            {
                return m.amount;
            }
        }
        return 0;
    }
}
