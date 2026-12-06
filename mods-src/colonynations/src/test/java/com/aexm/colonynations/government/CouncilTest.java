package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Council seats and climates (spec 01 sections 1.1 and 1.4). */
class CouncilTest
{
    @Test
    void seatsOpenWithTheTownHallLevel()
    {
        final int[] expected = {0, 0, 1, 2, 3, 5};
        for (int level = 0; level <= 5; level++)
        {
            assertEquals(expected[level], Council.ministrySeats(level), "level " + level);
        }
        assertFalse(Council.open(Council.LEADER, 0));
        assertTrue(Council.open(Council.LEADER, 1));
        assertFalse(Council.open(Council.STEWARD, 1));
        assertTrue(Council.open(Council.STEWARD, 2));
        assertTrue(Council.open(Council.SPIRITUAL, 5));
        assertFalse(Council.open("nonsense", 5));
        assertEquals(6, Council.SEATS.size());
    }

    @Test
    void effectivenessWorkedExamples()
    {
        assertEquals(0.5, Council.effectiveness(0, 0), 1e-9);
        assertEquals(1.5, Council.effectiveness(99, 99), 1e-9);
        // Primary 30, secondary 15: 0.5 + (60 + 15) / 297 = 0.7525...
        assertEquals(0.5 + 75.0 / 297.0, Council.effectiveness(30, 15), 1e-9);
        assertEquals(1.5, Council.effectiveness(500, 500), 1e-9, "clamped");
    }

    @Test
    void climatesFollowPriority()
    {
        final Content c = TestContent.get();
        assertEquals("temperate", Climates.classify(c, Set.of("c:is_plains", "minecraft:is_overworld")));
        assertEquals("temperate", Climates.classify(c, Set.of()));
        assertEquals("arid", Climates.classify(c, Set.of("c:is_desert", "c:is_hot/overworld")));
        assertEquals("frozen", Climates.classify(c, Set.of("c:is_icy", "c:is_snowy", "c:is_cold/overworld")), "icy before cold");
        assertEquals("cold", Climates.classify(c, Set.of("c:is_taiga", "c:is_cold/overworld")));
        assertEquals("highland", Climates.classify(c, Set.of("c:is_mountain", "c:is_cold/overworld")), "highland before cold");
        assertEquals("tropical", Climates.classify(c, Set.of("c:is_jungle")));
        assertEquals("maritime", Climates.classify(c, Set.of("c:is_beach")));
        assertEquals("subterranean", Climates.classify(c, Set.of("c:is_cave", "c:is_mountain")), "caves first");
        assertEquals(9, c.climates.size());
    }
}
