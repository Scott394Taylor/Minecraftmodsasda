package com.aexm.colonynations.project;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.ProjectDef;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Worked example of docs/04 ("Funding"). */
class FundingTest
{
    @Test
    void tradeRoadFunding()
    {
        final ProjectDef road = TestContent.get().projects.get("trade_road");
        final JointProject p = new JointProject();
        p.a = "a";
        p.b = "b";
        p.shareA = 0.6;
        p.paid.put("a", new HashMap<>(Map.of("stone", 72.0, "wood", 12.0)));
        assertEquals(0.75, Funding.funded(road, p, "a", false), 1e-9);
        assertEquals(0.8125, Funding.funded(road, p, "a", true), 1e-9);
        assertEquals(0.0, Funding.funded(road, p, "b", false), 1e-9);
        assertFalse(Funding.fullyFunded(road, p, false));

        p.fundingDeadlineDay = 10;
        assertNull(Funding.reneged(road, p, 9, false));
        assertEquals("a", Funding.reneged(road, p, 10, false));
        p.paid.get("a").put("wood", 24.0);
        assertEquals("b", Funding.reneged(road, p, 10, false));
        p.paid.put("b", new HashMap<>(Map.of("stone", 48.0, "wood", 16.0)));
        assertTrue(Funding.fullyFunded(road, p, false));
        assertNull(Funding.reneged(road, p, 10, false));
    }
}
