package com.aexm.colonynations.nation;

import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerNationsTest
{
    private static final String DIM = "minecraft:overworld";

    @Test
    void oneNationPerColonyByDefault()
    {
        final WorldState st = new WorldState();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "owner-1", false);
        final Settlement b = PlayerNations.register(st, DIM, 2, "Pinecrest", 900, 70, 0, "owner-1", false);
        assertNotEquals(a.nation, b.nation);
        assertEquals(2, st.nations.size());
        assertTrue(a.playerOwned);
        assertEquals(SettlementState.REAL, a.state);
        assertFalse(st.nation(a.nation).isAi());
        // Idempotent.
        assertSame(a, PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "owner-1", false));
        assertEquals(2, st.settlements.size());
    }

    @Test
    void groupedByOwnerWhenConfigured()
    {
        final WorldState st = new WorldState();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "owner-1", true);
        final Settlement b = PlayerNations.register(st, DIM, 2, "Pinecrest", 900, 70, 0, "owner-1", true);
        final Settlement c = PlayerNations.register(st, DIM, 3, "Elsewhere", 0, 70, 900, "owner-2", true);
        assertEquals(a.nation, b.nation);
        assertNotEquals(a.nation, c.nation);
        assertEquals(2, st.nation(a.nation).settlements.size());
    }

    @Test
    void deletionKeepsNationAndRuinsAi()
    {
        final WorldState st = new WorldState();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "owner-1", false);
        PlayerNations.colonyDeleted(st, DIM, 1);
        assertNull(st.settlement(a.id));
        assertNotNull(st.nation(a.nation));
        assertTrue(st.nation(a.nation).settlements.isEmpty());

        final Settlement ai = new Settlement();
        ai.id = "s99";
        ai.dimension = DIM;
        ai.colonyId = 7;
        ai.state = SettlementState.REAL;
        st.settlements.put(ai.id, ai);
        PlayerNations.colonyDeleted(st, DIM, 7);
        assertEquals(SettlementState.RUIN, ai.state);
        assertEquals(-1, ai.colonyId);
    }
}
