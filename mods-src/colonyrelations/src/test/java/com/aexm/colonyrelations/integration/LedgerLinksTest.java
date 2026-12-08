package com.aexm.colonyrelations.integration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Realm Ledger links of the People pages: short, without '/' or '|', and read back exactly. */
class LedgerLinksTest
{
    @Test
    void vanillaDimensionsAreShort()
    {
        assertEquals("7@o", LedgerLinks.colony(7, "minecraft:overworld"));
        assertEquals("7@n", LedgerLinks.colony(7, "minecraft:the_nether"));
        assertEquals("7@e~c:12", LedgerLinks.person(7, "minecraft:the_end", "c:12"));
        assertEquals(new LedgerLinks.ColonyKey(7, "minecraft:overworld"), LedgerLinks.parseColony("7@o"));
    }

    @Test
    void moddedDimensionsWithAPathRoundTrip()
    {
        final String e = LedgerLinks.person(3, "somemod:deep/caves", "d:4:120");
        assertTrue(e.indexOf('/') < 0);
        final LedgerLinks.PersonKey k = LedgerLinks.parsePerson(e);
        assertEquals(new LedgerLinks.ColonyKey(3, "somemod:deep/caves"), k.colony());
        assertEquals("d:4:120", k.ref());
    }

    @Test
    void tooLongOrBrokenIsRefused()
    {
        assertNull(LedgerLinks.colony(1, "somemod:" + "x".repeat(70)));
        assertNull(LedgerLinks.person(1, "minecraft:overworld", ""));
        assertNull(LedgerLinks.parseColony("x@o"));
        assertNull(LedgerLinks.parseColony("0@o"));
        assertNull(LedgerLinks.parseColony("5@"));
        assertNull(LedgerLinks.parsePerson("5@o"));
        assertNull(LedgerLinks.parsePerson("5@o~"));
    }
}
