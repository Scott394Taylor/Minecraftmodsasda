package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Where a new settlement may stand while regions are on (design 1.2 and 1.6, D-V17, D-V24): one settlement per region,
 * a faction's next settlement only in a neutral region next to one it holds or holding its outpost, the first anywhere,
 * and the old rule where the spot has no region.
 */
class RegionRulesTest
{
    private static final String DIM = "minecraft:overworld";

    /**
     * Parcels of 2 chunks, cells of 16 (8 x 8 parcels), a strip of three cells along x: chunks 0..7 region A, 8..15 B,
     * 16..31 C, 32..39 D, 40..47 no region (open sea). So A borders B, B borders C, C borders D. Chunks 48 and beyond
     * are not generated.
     */
    static RegionStore store()
    {
        final RegionStore s = new RegionStore(2, 16);
        final int[] ab = new int[64];
        final int[] c = new int[64];
        final int[] d = new int[64];
        for (int i = 0; i < 64; i++)
        {
            ab[i] = (i % 8) < 4 ? 0 : 1;
            d[i] = (i % 8) < 4 ? 0 : -1;
        }
        s.apply(new CellResult(0, 0, ab, List.of(part("rA", 3), part("rB", 12)), List.of()), i -> "temperate");
        s.apply(new CellResult(1, 0, c, List.of(part("rC", 24)), List.of()), i -> "temperate");
        s.apply(new CellResult(2, 0, d, List.of(part("rD", 35)), List.of()), i -> "temperate");
        return s;
    }

    private static CellResult.RegionPart part(final String id, final int siteX)
    {
        return new CellResult.RegionPart(id, id, "p1", false, siteX, 4, 0.7, 1L, 0, 32, new double[6]);
    }

    /** Block x at the middle of a chunk. */
    private static int bx(final int chunkX)
    {
        return chunkX * 16 + 8;
    }

    private static Settlement town(final WorldState state, final String id, final String faction, final int chunkX, final long day)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = faction;
        s.dimension = DIM;
        s.x = bx(chunkX);
        s.z = 72;
        s.foundedDay = day;
        state.settlements.put(id, s);
        return s;
    }

    @AfterEach
    void reset()
    {
        RegionRules.stores = null;
    }

    @Test
    void neighboursAreTheRegionsThatShareABoundary()
    {
        final RegionStore s = store();
        assertEquals(Set.of("rB"), s.neighbours("rA"));
        assertEquals(Set.of("rA", "rC"), s.neighbours("rB"));
        assertEquals(Set.of("rB", "rD"), s.neighbours("rC"));
        assertEquals(Set.of("rC"), s.neighbours("rD"));
        assertEquals(Set.of(), s.neighbours("nope"));
    }

    @Test
    void neighboursGrowWhenANewCellIsStored()
    {
        final RegionStore s = new RegionStore(2, 16);
        s.apply(new CellResult(0, 0, new int[64], List.of(part("rA", 3)), List.of()), i -> "temperate");
        assertEquals(Set.of(), s.neighbours("rA"));
        s.apply(new CellResult(1, 0, new int[64], List.of(part("rC", 24)), List.of()), i -> "temperate");
        assertEquals(Set.of("rC"), s.neighbours("rA"));
    }

    @Test
    void aRegionHoldsOneSettlementButOutpostsAndRuinsDoNotCount()
    {
        final RegionStore s = store();
        final WorldState state = new WorldState();
        final Settlement a = town(state, "t_a", "f1", 2, 1);
        RegionRules.Verdict v = RegionRules.check(s, state, null, DIM, 5, 4, null);
        assertEquals(RegionRules.Reason.SETTLED, v.reason());
        assertEquals("t_a", v.holder().id);
        assertFalse(v.allowed());
        // the settlement being placed or moved is left out
        assertEquals(RegionRules.Reason.FIRST, RegionRules.check(s, state, null, DIM, 5, 4, "t_a").reason());
        a.state = SettlementState.RUIN;
        assertEquals(RegionRules.Reason.FIRST, RegionRules.check(s, state, null, DIM, 5, 4, null).reason());
        a.state = SettlementState.ABSTRACT;
        a.kind = Outposts.KIND;
        assertEquals(RegionRules.Reason.FIRST, RegionRules.check(s, state, null, DIM, 5, 4, null).reason());
        // another dimension does not count either
        a.kind = null;
        a.dimension = "minecraft:the_nether";
        assertEquals(RegionRules.Reason.FIRST, RegionRules.check(s, state, null, DIM, 5, 4, null).reason());
    }

    @Test
    void theEarliestSettlementHoldsARegionThatHasTwo()
    {
        final RegionStore s = store();
        final WorldState state = new WorldState();
        town(state, "t_late", "f1", 18, 9);
        town(state, "t_early", "f2", 28, 3);
        assertEquals("t_early", RegionRules.check(s, state, null, DIM, 20, 0, null).holder().id);
    }

    @Test
    void aFactionFoundsNextToItsRegionsOrWhereItsOutpostStands()
    {
        final RegionStore s = store();
        final WorldState state = new WorldState();
        town(state, "t_a", "f1", 2, 1);
        assertEquals(RegionRules.Reason.ADJACENT, RegionRules.check(s, state, "f1", DIM, 10, 0, null).reason());
        final RegionRules.Verdict far = RegionRules.check(s, state, "f1", DIM, 20, 0, null);
        assertEquals(RegionRules.Reason.NOT_ADJACENT, far.reason());
        assertEquals("rC", far.region().id);
        assertFalse(far.allowed());
        // an outpost in region C opens it (but not D beyond it)
        final Settlement post = town(state, "t_post", "f1", 30, 2);
        post.kind = Outposts.KIND;
        assertEquals(RegionRules.Reason.OUTPOST, RegionRules.check(s, state, "f1", DIM, 20, 0, null).reason());
        assertEquals(RegionRules.Reason.NOT_ADJACENT, RegionRules.check(s, state, "f1", DIM, 33, 0, null).reason());
        // another faction's first settlement may stand anywhere neutral
        assertEquals(RegionRules.Reason.FIRST, RegionRules.check(s, state, "f2", DIM, 33, 0, null).reason());
    }

    @Test
    void noRegionOrNoCellLeavesTheOldRule()
    {
        final RegionStore s = store();
        final WorldState state = new WorldState();
        town(state, "t_a", "f1", 2, 1);
        final RegionRules.Verdict sea = RegionRules.check(s, state, "f1", DIM, 44, 0, null);
        assertEquals(RegionRules.Reason.NO_REGION, sea.reason());
        assertFalse(sea.decides());
        assertTrue(sea.allowed());
        final RegionRules.Verdict later = RegionRules.check(s, state, "f1", DIM, 60, 0, null);
        assertEquals(RegionRules.Reason.UNKNOWN, later.reason());
        assertFalse(later.decides());
        assertEquals(RegionRules.Reason.UNKNOWN, RegionRules.check(null, state, "f1", DIM, 2, 0, null).reason());
    }

    @Test
    void theRulesAreOffUntilTheServerSetsTheStores()
    {
        final WorldState state = new WorldState();
        assertFalse(RegionRules.active());
        assertNull(RegionRules.settlement(state, "f1", DIM, bx(2), 72, null));
        assertFalse(RegionRules.replacesBorder(DIM, bx(2), 72));
        final RegionStore s = store();
        RegionRules.stores = dim -> DIM.equals(dim) ? s : null;
        assertTrue(RegionRules.active());
        assertTrue(RegionRules.replacesBorder(DIM, bx(2), 72));
        assertFalse(RegionRules.replacesBorder(DIM, bx(44), 72), "no region: the expansion border still applies to outposts");
        assertFalse(RegionRules.replacesBorder("minecraft:the_nether", bx(2), 72));
        assertEquals(RegionRules.Reason.FIRST, RegionRules.settlement(state, "f1", DIM, bx(2), 72, null).reason());
        // block coordinates turn into chunks (negative blocks too)
        assertEquals(RegionRules.Reason.UNKNOWN, RegionRules.settlement(state, "f1", DIM, -1, 72, null).reason());
    }
}
