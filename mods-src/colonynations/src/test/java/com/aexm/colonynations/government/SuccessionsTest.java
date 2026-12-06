package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 13 (succession per government type). */
class SuccessionsTest
{
    private static final Content C = TestContent.get();
    private static final AiDiplomacy.Settings S = new AiDiplomacy.Settings(1.0, 3, false, 200, m -> false);

    private static Set<String> outcomes()
    {
        final Set<String> out = new HashSet<>(List.of("no_heir", "contested", "princes", "reelected"));
        for (final Successions.Rule r : Successions.RULES.values())
        {
            out.add(r.orderly());
        }
        return out;
    }

    @Test
    void everyGovernmentsRuleIsInTheTableAndEveryOutcomeHasAText() throws Exception
    {
        final JsonObject lang;
        try (Reader r = Files.newBufferedReader(Path.of("src/main/resources/assets/colonynations/lang/en_us.json")))
        {
            lang = new Gson().fromJson(r, JsonObject.class);
        }
        for (final GovernmentDef g : C.governments.values())
        {
            assertTrue("dual_mode".equals(g.succession) || Successions.RULES.containsKey(g.succession), g.id + ": " + g.succession);
        }
        for (final String o : outcomes())
        {
            assertTrue(lang.has("colonynations.succession_outcome." + o), "text for outcome " + o);
        }
    }

    @Test
    void aSuccessionGivesAValidLeaderForAllThirteenTypes()
    {
        assertEquals(13, C.governments.size());
        for (final String id : C.governments.keySet())
        {
            for (long seed = 0; seed < 20; seed++)
            {
                final WorldState state = new WorldState();
                final Nation n = GovTestNations.ai(C, id);
                state.nations.put(n.id, n);
                Successions.designateHeir(C, n, 10, new SplittableRandom(seed));
                final String heir = n.gov.heir;
                assertEquals(Successions.rule(C, n).heir(), heir != null, id + ": an heir only under heir-based rules");
                final Succession.Change c = Succession.succeed(state, C, n, 50, new SplittableRandom(seed), S);
                assertNotNull(n.leaderName, id);
                assertFalse(n.leaderName.isBlank(), id);
                assertTrue(outcomes().contains(c.outcome()), id + ": " + c.outcome());
                assertEquals(c.outcome(), n.gov.lastSuccession);
                assertNull(n.gov.heir, "the new ruler has not named an heir yet");
                if (heir != null && Successions.rule(C, n).orderly().equals(c.outcome()))
                {
                    assertEquals(heir, n.leaderName, id + ": orderly: the heir rules");
                }
                for (final String stat : GovStats.DRIFTING)
                {
                    final double v = GovStats.get(n.gov, stat);
                    assertTrue(v >= 0 && v <= 100, id + " " + stat + " " + v);
                }
                final FactionEvent last = n.history.get(n.history.size() - 1);
                assertEquals(FactionEvent.SUCCESSION, last.type);
                assertEquals(n.leaderName, last.a);
            }
        }
    }

    @Test
    void anHeirIsNamedTenDaysIntoAReign()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        n.leaderSince = 100;
        assertFalse(Successions.designateHeir(C, n, 109, new SplittableRandom(1)));
        assertTrue(Successions.designateHeir(C, n, 110, new SplittableRandom(1)));
        assertNotNull(n.gov.heir);
        assertNotEquals(n.leaderName, n.gov.heir);
        assertEquals(FactionEvent.HEIR, n.history.get(n.history.size() - 1).type);
        assertFalse(Successions.designateHeir(C, n, 111, new SplittableRandom(1)), "one heir at a time");
        final Nation polis = GovTestNations.ai(C, "polis");
        assertFalse(Successions.designateHeir(C, polis, 500, new SplittableRandom(1)), "an elected government names no heir");
    }

    @Test
    void hereditaryOutcomesAndTheirShares()
    {
        // No heir: a crisis, Stability -15 and Legitimacy -15.
        final Nation n = GovTestNations.ai(C, "monarchy");
        final Successions.Outcome crisis = Successions.decide(C, n, 0, new SplittableRandom(1));
        assertEquals(new Successions.Outcome("no_heir", null, -15, -15), crisis);
        // With an heir: contested about 10% of the time; the heir wins half the contests.
        n.gov.heir = "Heir";
        int contested = 0;
        int heirWon = 0;
        final int runs = 20000;
        for (int i = 0; i < runs; i++)
        {
            final Successions.Outcome o = Successions.decide(C, n, 0, new SplittableRandom(i));
            if ("contested".equals(o.id()))
            {
                contested++;
                heirWon += "Heir".equals(o.heirName()) ? 1 : 0;
                assertEquals(-10, o.stability());
            }
            else
            {
                assertEquals(new Successions.Outcome("heir", "Heir", -2, 0), o);
            }
        }
        assertEquals(0.10, contested / (double) runs, 0.01);
        assertEquals(0.5, heirWon / (double) contested, 0.05);
    }

    @Test
    void theSultanatesOpenSuccessionIsAlwaysContestedAndTheShogunsIsConfirmed()
    {
        final Nation sultanate = GovTestNations.ai(C, "sultanate");
        for (int i = 0; i < 50; i++)
        {
            assertEquals("princes", Successions.decide(C, sultanate, 0, new SplittableRandom(i)).id());
        }
        final Nation shogunate = GovTestNations.ai(C, "shogunate");
        shogunate.gov.heir = "Heir";
        int confirmed = 0;
        for (int i = 0; i < 2000; i++)
        {
            confirmed += "heir_confirmed".equals(Successions.decide(C, shogunate, 0, new SplittableRandom(i)).id()) ? 1 : 0;
        }
        assertEquals(0.95, confirmed / 2000.0, 0.02, "contested 5%");
    }

    @Test
    void aHolyLordshipInCrisisTurnsToCouncilRule()
    {
        final Nation n = GovTestNations.ai(C, "holy_lordship");
        assertEquals(Successions.DIVINE, Successions.ruleId(C, n));
        n.gov.stability = 30;
        Successions.decide(C, n, 0, new SplittableRandom(1));
        assertNull(n.gov.mode, "Stability 30: still Divine Kingship");
        n.gov.stability = 20;
        final Successions.Outcome o = Successions.decide(C, n, 0, new SplittableRandom(1));
        assertEquals(Successions.COUNCIL, n.gov.mode);
        assertEquals(new Successions.Outcome("council_choice", null, 0, -3), o);
        n.leaderSince = 0;
        assertFalse(Successions.designateHeir(C, n, 50, new SplittableRandom(1)), "a council names no heir");
    }

    @Test
    void thePolisElectsItsGeneralsEveryElectionPeriod()
    {
        final Nation n = GovTestNations.ai(C, "polis");
        n.leaderSince = 0;
        assertFalse(Successions.electionDue(C, n, 119, 120));
        assertTrue(Successions.electionDue(C, n, 120, 120));
        n.gov.support = 60;
        n.gov.legitimacy = 50;
        // 0.25 + 60 / 200 + (50 - 50) / 200 = 0.55
        assertEquals(0.55, Successions.reelection(n.gov), 1e-9);
        n.gov.support = 100;
        n.gov.legitimacy = 100;
        assertEquals(0.9, Successions.reelection(n.gov), 1e-9, "1.0 capped at 0.9");
        n.gov.legitimacy = 50;
        Successions.reelected(n, 120);
        assertEquals(53, n.gov.legitimacy, 1e-9);
        assertEquals("reelected", n.gov.lastSuccession);
        assertFalse(Successions.electionDue(C, n, 239, 120));
        assertTrue(Successions.electionDue(C, n, 240, 120));
        assertFalse(Successions.electionDue(C, GovTestNations.ai(C, "monarchy"), 1000, 120), "only the Polis holds elections");
    }

    @Test
    void popularSupportOfAnAiFactionIsItsPopulationWeightedMorale()
    {
        final WorldState state = new WorldState();
        final Nation n = GovTestNations.ai(C, "monarchy");
        n.settlements.clear();
        for (final double[] pm : new double[][] {{30, 60}, {10, 20}})
        {
            final com.aexm.colonynations.settlement.Settlement s = new com.aexm.colonynations.settlement.Settlement();
            s.id = "s" + pm[0];
            s.population = (int) pm[0];
            s.morale = pm[1];
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
        }
        // (30 x 60 + 10 x 20) / 40 = 50
        assertEquals(50, Successions.aiSupport(state, n), 1e-9);
    }
}
