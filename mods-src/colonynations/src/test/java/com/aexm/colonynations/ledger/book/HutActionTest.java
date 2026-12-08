package com.aexm.colonynations.ledger.book;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HutActionTest
{
    @Test
    void encodesAndParsesBackIncludingADimensionWithAColon()
    {
        final HutAction h = new HutAction(7, -120, 64, 3305, "minecraft:the_nether");
        assertEquals("client:hut:7,-120,64,3305,minecraft:the_nether", h.encode());
        assertEquals(h, HutAction.parse(h.encode()));
    }

    @Test
    void refusesMalformedActions()
    {
        assertNull(HutAction.parse(null));
        assertNull(HutAction.parse("client:territory_map"));
        assertNull(HutAction.parse("client:hut:7,1,2,minecraft:overworld"));
        assertNull(HutAction.parse("client:hut:x,1,2,3,minecraft:overworld"));
        assertNull(HutAction.parse("client:hut:7,1,2,3,"));
        assertNull(HutAction.parse("client:hut:7,1,2,3,a,b"));
    }

    @Test
    void inRangeOnlyWithinFifteenBlocksInTheSameDimension()
    {
        final HutAction h = new HutAction(1, 0, 64, 0, "minecraft:overworld");
        assertTrue(h.inRange("minecraft:overworld", 0.5, 64.5, 15.4));
        assertFalse(h.inRange("minecraft:overworld", 0.5, 64.5, 15.6));
        assertFalse(h.inRange("minecraft:the_nether", 0.5, 64.5, 0.5));
        assertFalse(h.inRange("minecraft:overworld", 11.5, 75.5, 0.5));
    }

    @Test
    void directionAndDistanceFollowMinecraftsCompass()
    {
        final HutAction h = new HutAction(1, 0, 64, 0, "minecraft:overworld");
        assertEquals("n", h.direction(0.5, 100.5));
        assertEquals("s", h.direction(0.5, -100.5));
        assertEquals("e", h.direction(-100.5, 0.5));
        assertEquals("w", h.direction(100.5, 0.5));
        assertEquals("ne", h.direction(-50.5, 51.5));
        assertEquals("here", h.direction(0.5, 0.5));
        assertEquals(100, h.distance(0.5, 100.5));
    }
}
