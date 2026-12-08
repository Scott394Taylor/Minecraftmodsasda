package com.aexm.colonynations.persist;

import com.aexm.colonynations.quest.Quest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Single-player audit SP-4: captures, conversations and a pending "Abandon" survive a save and reload. */
class PendingRecordTest
{
    @Test
    void pendingActionsSurviveASaveRoundTrip()
    {
        final WorldState state = new WorldState();
        final PendingRecord.Capture c = new PendingRecord.Capture("s7", "w3", "n2");
        c.held = 123.5;
        state.pending.captures.put("s7", c);
        final PendingRecord.Talk t = new PendingRecord.Talk(42, "s9", 10, 64, -20, 6000);
        t.encounter = "trader";
        t.offer = new Quest();
        t.offer.item = "minecraft:bread";
        t.offer.amount = 12;
        state.pending.talks.put("00000000-0000-0000-0000-000000000001", t);
        state.pending.abandons.put("00000000-0000-0000-0000-000000000001", new PendingRecord.Abandon("s5", 900));

        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        final PendingRecord.Capture c2 = back.pending.captures.get("s7");
        assertNotNull(c2);
        assertEquals("w3", c2.war);
        assertEquals("n2", c2.faction);
        assertEquals(123.5, c2.held, 1e-9);
        final PendingRecord.Talk t2 = back.pending.talks.get("00000000-0000-0000-0000-000000000001");
        assertEquals(42, t2.token);
        assertEquals("s9", t2.settlement);
        assertEquals(-20, t2.z);
        assertEquals(6000, t2.expires);
        assertEquals("trader", t2.encounter);
        assertEquals(12, t2.offer.amount);
        final PendingRecord.Abandon a2 = back.pending.abandons.get("00000000-0000-0000-0000-000000000001");
        assertEquals("s5", a2.outpost);
        assertEquals(900, a2.until);
    }

    @Test
    void anOlderSaveGetsAnEmptyRecord()
    {
        final WorldState state = new WorldState();
        final String json = WorldStateJson.write(state).replace("\"pending\"", "\"ignored\"");
        final WorldState back = WorldStateJson.read(json, m -> { });
        assertNotNull(back.pending);
        assertTrue(back.pending.captures.isEmpty() && back.pending.talks.isEmpty() && back.pending.abandons.isEmpty());
    }

    @Test
    void brokenEntriesAreDropped()
    {
        final WorldState state = new WorldState();
        state.pending.captures.put("x", new PendingRecord.Capture());
        state.pending.abandons.put("y", new PendingRecord.Abandon());
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        assertTrue(back.pending.captures.isEmpty());
        assertTrue(back.pending.abandons.isEmpty());
    }
}
