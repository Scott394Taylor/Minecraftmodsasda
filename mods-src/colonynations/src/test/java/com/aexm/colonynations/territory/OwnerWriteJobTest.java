package com.aexm.colonynations.territory;

import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 10 (docs/overhaul/design.md section 2): an outside owner source replaces 03's evaluation and back. */
class OwnerWriteJobTest
{
    /** Owners by chunk, as spec 10's border map gives them. */
    static final class Fixed implements TerritoryEngine.OwnerSource
    {
        final Map<Long, String> owners = new HashMap<>();

        @Override
        public Collection<Long> regionKeys()
        {
            final TreeSet<Long> out = new TreeSet<>();
            owners.keySet().forEach(k -> out.add(Grid.regionKey(Grid.x(k), Grid.z(k))));
            return out;
        }

        @Override
        public String ownerAt(final int x, final int z)
        {
            return owners.get(Grid.key(x, z));
        }
    }

    @Test
    void theWriterCopiesTheSourceAndClearsContestedAndPendingState()
    {
        final TerritoryMap map = new TerritoryMap();
        final int a = map.index("a");
        final int b = map.index("b");
        map.owner.set(0, 0, (short) a);
        map.owner.set(1, 0, (short) a);
        map.owner.set(100, 100, (short) b); // another 32 x 32 region the source no longer holds
        map.flags.set(1, 0, TerritoryMap.CONTESTED);
        map.runnerUp.set(1, 0, (short) b);
        map.pending.set(1, 0, (short) b);
        map.pendingCount.set(1, 0, (byte) 2);
        map.top.set(1, 0, 3f);
        final Fixed src = new Fixed();
        src.owners.put(Grid.key(0, 0), "a");
        src.owners.put(Grid.key(1, 0), "b");
        src.owners.put(Grid.key(-40, 5), "c");
        final OwnerWriteJob job = new OwnerWriteJob(map, src);
        assertTrue(job.run(Long.MAX_VALUE));
        assertEquals("a", map.ownerAt(0, 0));
        assertEquals("b", map.ownerAt(1, 0));
        assertEquals("c", map.ownerAt(-40, 5));
        assertNull(map.ownerAt(100, 100));
        assertFalse(map.contested(1, 0));
        assertNull(map.runnerUpAt(1, 0));
        assertEquals(0, map.pendingCount(1, 0));
        assertEquals(0f, map.topInfluence(1, 0));
        assertEquals(3, job.changes().size(), "(1,0) a->b, (-40,5) new, (100,100) released");
        assertTrue(job.adjacencyRegions().contains(Grid.regionKey(1, 0)));
        assertTrue(job.adjacencyRegions().contains(Grid.regionKey(100, 100)));
    }

    @Test
    void theEngineUsesTheSourceWhileSetAndItsOwnModelAfter()
    {
        final TerritoryEngine e = new TerritoryEngine(TerritoryTest.RULES, TerritoryTest.P);
        e.setInputs(List.of(TerritoryTest.faction("a", 20, false, 0, 0)));
        TerritoryTest.runToIdle(e, TerritoryTest.flat());
        assertEquals("a", e.map.ownerAt(2, 2), "03's influence model owns land around the source");
        final Fixed src = new Fixed();
        src.owners.put(Grid.key(0, 0), "a");
        src.owners.put(Grid.key(50, 50), "z");
        e.setOwnerSource(src);
        assertSame(src, e.ownerSource());
        TerritoryTest.runToIdle(e, TerritoryTest.flat());
        e.drainChanges();
        assertEquals("a", e.map.ownerAt(0, 0));
        assertNull(e.map.ownerAt(2, 2), "the source holds only what it says");
        assertEquals("z", e.map.ownerAt(50, 50));
        // a new evaluation (03's daily one) writes the source again, with no change
        e.requestEvaluation();
        TerritoryTest.runToIdle(e, TerritoryTest.flat());
        assertTrue(e.drainChanges().isEmpty());
        // borders off: 03's model decides again
        e.setOwnerSource(null);
        TerritoryTest.runToIdle(e, TerritoryTest.flat());
        assertEquals("a", e.map.ownerAt(2, 2));
        assertNull(e.map.ownerAt(50, 50));
    }
}
