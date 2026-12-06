package com.aexm.colonynations.government;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Government Phase 7 part 3 (design section 25.6) and spec 01 deliverable 9's validator rule "Franchise defaults to all
 * adult citizens".
 */
class FranchiseTest
{
    private static final String[] GOVERNMENTS = {"monarchy", "jarldom", "polis", "sultanate", "merchant_republic"};

    @Test
    void theDefaultIsAllAdultCitizens()
    {
        assertEquals(Franchise.Rule.ALL_ADULTS, Franchise.DEFAULT);
        assertEquals(Franchise.DEFAULT, Franchise.rule, "the server's value before any config is read");
        for (final String g : GOVERNMENTS)
        {
            for (final boolean female : new boolean[] {false, true})
            {
                assertTrue(Franchise.counts(Franchise.DEFAULT, g, false, female, false), g + ": every adult citizen counts");
                assertFalse(Franchise.counts(Franchise.DEFAULT, g, true, female, false), g + ": never a child");
                assertFalse(Franchise.counts(Franchise.DEFAULT, g, false, female, true), g + ": never a captive");
            }
        }
    }

    @Test
    void theHistoricalPolisCountsAdultMenOnly()
    {
        assertTrue(Franchise.counts(Franchise.Rule.HISTORICAL, "polis", false, false, false));
        assertFalse(Franchise.counts(Franchise.Rule.HISTORICAL, "polis", false, true, false), "Historical Basis section 6, S8");
        assertFalse(Franchise.counts(Franchise.Rule.HISTORICAL, "polis", false, false, true));
        assertFalse(Franchise.counts(Franchise.Rule.HISTORICAL, "polis", true, false, false));
        assertTrue(Franchise.counts(Franchise.Rule.HISTORICAL, "monarchy", false, true, false), "no documented franchise: unchanged");
    }
}
