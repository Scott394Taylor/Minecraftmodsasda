package com.aexm.colonynations.faction;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The shared keybind registry (spec 00 "KEYBIND REGISTRY"; docs/factions/keybinds.md). */
class KeybindRegistryTest
{
    @Test
    void noInHouseKeyUsesAKeyListedAsTaken()
    {
        for (final KeybindRegistry.Entry e : KeybindRegistry.IN_HOUSE)
        {
            if (e.modifier().isEmpty())
            {
                assertNull(KeybindRegistry.takenBy(e.defaultKey()), e.id() + " defaults to a key another mod takes");
            }
        }
    }

    @Test
    void everyLedgerChapterHasAKeyThatIsUnboundByDefault()
    {
        for (final com.aexm.colonynations.ledger.book.Chapter c : com.aexm.colonynations.ledger.book.Chapter.values())
        {
            final KeybindRegistry.Entry e = KeybindRegistry.entry("key.colonynations.ledger." + c.id());
            assertNotNull(e, c.id());
            assertEquals(KeybindRegistry.UNBOUND, e.defaultKey(), "spec 09 section 7: chapter keys are unbound by default");
        }
    }

    @Test
    void inHouseKeysDoNotConflictWithEachOther()
    {
        assertTrue(KeybindRegistry.internalConflicts().isEmpty(), KeybindRegistry.internalConflicts().toString());
    }

    @Test
    void theSpecsKnownConflictsAreRecorded()
    {
        assertNotNull(KeybindRegistry.takenBy("key.keyboard.k"), "Xaero's World Map x MineColonies: claims");
        assertNotNull(KeybindRegistry.takenBy("key.keyboard.j"), "Xaero's World Map x MineColonies: building icons");
        assertEquals("key.keyboard.comma", KeybindRegistry.entry("key.colonynations.panel").defaultKey());
        assertNull(KeybindRegistry.entry("key.colonyrelations.journal"), "the Journal key was retired (Colony Relations 0.7.0, the People chapter)");
    }
}
