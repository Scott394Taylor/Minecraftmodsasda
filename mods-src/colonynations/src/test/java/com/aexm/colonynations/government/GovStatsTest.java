package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 12 (how the stats change). */
class GovStatsTest
{
    private static final Content C = TestContent.get();

    @Test
    void aStatMovesFivePercentOfTheGapADayAtMostOnePoint()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        final double t = GovStats.target(C, n, "legitimacy", 50);
        n.gov.legitimacy = t - 10;
        GovStats.day(C, n, 50);
        assertEquals(t - 9.5, n.gov.legitimacy, 0.006, "gap 10: +0.5 (stored to two decimals)");
        n.gov.legitimacy = t - 40;
        GovStats.day(C, n, 50);
        assertEquals(t - 39, n.gov.legitimacy, 0.006, "gap 40: 2.0 capped at +1");
        n.gov.legitimacy = Math.min(100, t + 6);
        final double before = n.gov.legitimacy;
        GovStats.day(C, n, 50);
        assertEquals(before - (before - t) * 0.05, n.gov.legitimacy, 0.006, "above the target it falls the same way");
    }

    @Test
    void popularSupportShiftsTheStabilityTarget()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        final double at50 = GovStats.target(C, n, "stability", 50);
        // (80 - 50) x 0.2 = +6; (20 - 50) x 0.2 = -6
        assertEquals(Math.min(100, at50 + 6), GovStats.target(C, n, "stability", 80), 1e-9);
        assertEquals(Math.max(0, at50 - 6), GovStats.target(C, n, "stability", 20), 1e-9);
        assertEquals(GovStats.target(C, n, "legitimacy", 50), GovStats.target(C, n, "legitimacy", 90), 1e-9, "only Stability follows support");
    }

    @Test
    void policiesShiftTargetsAndInfluenceIncome()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        final double before = GovStats.target(C, n, "authority", 50);
        n.gov.policies.add("royal_decrees");
        assertEquals(Math.min(100, before + 8), GovStats.target(C, n, "authority", 50), 1e-9, "Royal Decrees: Authority +8");
        n.gov.policies.clear();
        n.gov.legitimacy = 60;
        // 0.5 + 60 / 100 = 1.1 a day; with Light Taxes (-0.3) 0.8
        assertEquals(1.1, GovStats.influencePerDay(C, n.gov), 1e-9);
        n.gov.policies.add("light_taxes");
        assertEquals(0.8, GovStats.influencePerDay(C, n.gov), 1e-9);
        n.gov.influence = 99.5;
        GovStats.day(C, n, 50);
        assertEquals(100, n.gov.influence, 1e-9, "capped at 100");
    }

    @Test
    void aShockFadesWithAHalfLifeOfAboutFourteenDays()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        for (int d = 0; d < 400; d++)
        {
            GovStats.day(C, n, 50);
        }
        final double rest = n.gov.legitimacy;
        assertEquals(GovStats.target(C, n, "legitimacy", 50), rest, 0.2, "settled at its target");
        GovStats.shock(n.gov, "legitimacy", -20);
        for (int d = 0; d < 14; d++)
        {
            GovStats.day(C, n, 50);
        }
        // 20 x 0.95^14 = 9.76 left of the gap (ln 2 / 0.05 = 13.9 days)
        assertEquals(20 * Math.pow(0.95, 14), rest - n.gov.legitimacy, 0.3);
    }

    @Test
    void statsStayWithinZeroAndOneHundred()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        GovStats.shock(n.gov, "stability", -500);
        assertEquals(0, n.gov.stability, 1e-9);
        GovStats.shock(n.gov, "warSupport", 500);
        assertEquals(100, n.gov.warSupport, 1e-9);
    }
}
