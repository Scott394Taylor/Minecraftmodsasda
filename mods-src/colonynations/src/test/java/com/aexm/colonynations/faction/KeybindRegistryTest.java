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
        assertNotEquals("key.keyboard.j", KeybindRegistry.entry("key.colonyrelations.journal").defaultKey(), "spec 00: the Journal's J must change");
    }
}
