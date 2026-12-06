package com.aexm.colonynations.territory;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 2 pieces that need no Minecraft: region code, viewer filter, client store, colours, byte budget. */
class TerritorySyncTest
{
    private static final TerritoryColors.Style STYLE = new TerritoryColors.Style(80, 255, true, Map.of());

    @Test
    void regionCodeRoundTripsAndStaysSmall()
    {
        final int[] empty = new int[Grid.CELLS];
        final byte[] e = RegionCodec.encode(empty);
        assertEquals(3, e.length, "an empty region is one run: value 0, run 1024 (two varint bytes)");
        assertArrayEquals(empty, RegionCodec.decode(e));

        final int[] half = new int[Grid.CELLS];
        for (int i = 0; i < Grid.CELLS; i++)
        {
            half[i] = (i & 31) < 16 ? RegionCodec.cell(1, 0) : RegionCodec.cell(2, (i & 1) == 0 ? 3 : 0);
        }
        assertArrayEquals(half, RegionCodec.decode(RegionCodec.encode(half)));

        final Random rnd = new Random(7);
        final int[] noise = new int[Grid.CELLS];
        for (int i = 0; i < Grid.CELLS; i++)
        {
            noise[i] = RegionCodec.cell(rnd.nextInt(RegionCodec.MAX_PALETTE + 1), rnd.nextInt(RegionCodec.MAX_PALETTE + 1));
        }
        assertArrayEquals(noise, RegionCodec.decode(RegionCodec.encode(noise)));

        final int c = RegionCodec.cell(4095, 17);
        assertEquals(4095, RegionCodec.owner(c));
        assertEquals(17, RegionCodec.challenger(c));
    }

    @Test
    void malformedRegionCodeIsRejected()
    {
        final byte[] good = RegionCodec.encode(new int[Grid.CELLS]);
        assertThrows(IllegalArgumentException.class, () -> RegionCodec.decode(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> RegionCodec.decode(new byte[]{1, 5}));
        final byte[] trailing = java.util.Arrays.copyOf(good, good.length + 1);
        assertThrows(IllegalArgumentException.class, () -> RegionCodec.decode(trailing));
        assertThrows(IllegalArgumentException.class, () -> RegionCodec.decode(new byte[]{0, (byte) 0x81, 0x10}), "run past 1024");
        assertThrows(IllegalArgumentException.class, () -> RegionCodec.decode(new byte[]{0, 0}), "run of 0");
        assertThrows(IllegalArgumentException.class, () -> RegionCodec.encode(new int[10]));
    }

    @Test
    void viewerSeesOnlyFactionsInTheirPalette()
    {
        final TerritoryMap map = new TerritoryMap();
        final short a = (short) map.index("a");
        final short b = (short) map.index("b");
        final short hidden = (short) map.index("hidden");
        map.owner.set(0, 0, a);
        map.owner.set(1, 0, b);
        map.owner.set(2, 0, hidden);
        map.owner.set(3, 0, a);
        map.runnerUp.set(3, 0, b);
        map.flags.set(3, 0, TerritoryMap.CONTESTED);
        map.owner.set(4, 0, a);
        map.runnerUp.set(4, 0, hidden);
        map.flags.set(4, 0, TerritoryMap.CONTESTED);
        final long rk = Grid.regionKey(0, 0);

        final int[] both = TerritoryView.cells(map, rk, Map.of("a", 1, "b", 2));
        assertNotNull(both);
        assertEquals(RegionCodec.cell(1, 0), both[Grid.cell(0, 0)]);
        assertEquals(RegionCodec.cell(2, 0), both[Grid.cell(1, 0)]);
        assertEquals(0, both[Grid.cell(2, 0)], "a faction the viewer has not met is not drawn");
        assertEquals(RegionCodec.cell(1, 2), both[Grid.cell(3, 0)], "contested between two known factions");
        assertEquals(RegionCodec.cell(1, 0), both[Grid.cell(4, 0)], "an unmet challenger is not revealed");

        final int[] onlyB = TerritoryView.cells(map, rk, Map.of("b", 1));
        assertNotNull(onlyB);
        assertEquals(0, onlyB[Grid.cell(0, 0)]);
        assertEquals(RegionCodec.cell(1, 0), onlyB[Grid.cell(1, 0)]);
        assertEquals(0, onlyB[Grid.cell(3, 0)], "chunk of an unmet holder stays blank even if the viewer is the challenger");

        assertNull(TerritoryView.cells(map, rk, Map.of("nobody", 1)));
        assertNull(TerritoryView.cells(map, Grid.key(5, 5), Map.of("a", 1)), "no region, nothing to send");
    }

    @Test
    void clientStoreReadsCellsAndBumpsVersions()
    {
        final ClientTerritoryStore store = new ClientTerritoryStore();
        assertEquals(0, store.cell("overworld", 0, 0));
        assertNull(store.ownerAt("overworld", 0, 0));
        store.setPalette(List.of(new ClientTerritoryStore.Faction("a", 0xFF0000, "Alba", true),
                new ClientTerritoryStore.Faction("b", 0x0000FF, "Bran", false)));
        final int p1 = store.paletteVersion();
        assertEquals(2, store.paletteSize());

        final int[] cells = new int[Grid.CELLS];
        cells[Grid.cell(-1, -1)] = RegionCodec.cell(2, 0);
        store.putRegion("overworld", -1, -1, cells);
        cells[Grid.cell(-1, -1)] = 0;
        assertEquals("b", store.ownerAt("overworld", -1, -1).id(), "the store keeps its own copy");
        assertNull(store.ownerAt("overworld", -2, -1));
        assertNull(store.ownerAt("the_nether", -1, -1));
        assertTrue(store.hasRegion("overworld", -1, -1));
        final int v1 = store.regionVersion("overworld", -1, -1);
        assertTrue(v1 > 0);

        store.putRegion("overworld", -1, -1, cells);
        assertTrue(store.regionVersion("overworld", -1, -1) > v1);
        store.putRegion("overworld", -1, -1, null);
        assertFalse(store.hasRegion("overworld", -1, -1));
        assertEquals(0, store.regionVersion("overworld", -1, -1));

        store.clear();
        assertEquals(0, store.paletteSize());
        assertTrue(store.paletteVersion() > p1);
        assertNull(store.faction(1));
    }

    @Test
    void colorsDrawFillOutlineAndStripes()
    {
        final ClientTerritoryStore store = new ClientTerritoryStore();
        store.setPalette(List.of(new ClientTerritoryStore.Faction("a", 0x112233, "A", true),
                new ClientTerritoryStore.Faction("b", 0x445566, "B", false)));
        final int[] cells = new int[Grid.CELLS];
        // a 2 x 1 strip of A at (0,0) and (1,0); (1,0) is contested by B; B holds (0,1)
        cells[Grid.cell(0, 0)] = RegionCodec.cell(1, 0);
        cells[Grid.cell(1, 0)] = RegionCodec.cell(1, 2);
        cells[Grid.cell(0, 1)] = RegionCodec.cell(2, 0);
        store.putRegion("o", 0, 0, cells);

        final int[] out = new int[5];
        assertFalse(TerritoryColors.colors(store, "o", 5, 5, STYLE, out));
        assertTrue(TerritoryColors.colors(store, "o", 0, 0, STYLE, out));
        final int fill = TerritoryColors.argb(0x112233, 80);
        final int edge = TerritoryColors.argb(0x112233, 255);
        assertEquals(fill, out[0]);
        assertEquals(edge, out[1], "north (z - 1) is nobody's");
        assertEquals(fill, out[2], "east (x + 1) is A too, no inner line");
        assertEquals(edge, out[3], "south (z + 1) is B's");
        assertEquals(edge, out[4], "west (x - 1) is in another region, unknown, so an edge");

        assertTrue(TerritoryColors.colors(store, "o", 1, 0, STYLE, out));
        assertEquals(TerritoryColors.argb(0x445566, 80), out[0], "(1 + 0) is odd: challenger stripe");
        final TerritoryColors.Style noStripes = new TerritoryColors.Style(80, 255, false, Map.of());
        assertTrue(TerritoryColors.colors(store, "o", 1, 0, noStripes, out));
        assertEquals(TerritoryColors.argb(0x112233, 80), out[0]);

        final TerritoryColors.Style grey = new TerritoryColors.Style(80, 255, true, Map.of("a", 0x808080));
        assertTrue(TerritoryColors.colors(store, "o", 0, 0, grey, out));
        assertEquals(TerritoryColors.argb(0x808080, 80), out[0], "colour override applies");

        assertTrue(TerritoryColors.xaeroColors(store, "o", 0, 0, STYLE, out));
        assertEquals((0x33 << 24) | (0x22 << 16) | (0x11 << 8) | 80, out[0], "Xaero packs blue, green, red, alpha");
    }

    @Test
    void regionHashFollowsNeighboursPaletteAndStyle()
    {
        final ClientTerritoryStore store = new ClientTerritoryStore();
        store.setPalette(List.of(new ClientTerritoryStore.Faction("a", 1, "A", true)));
        final int[] cells = new int[Grid.CELLS];
        cells[0] = RegionCodec.cell(1, 0);
        store.putRegion("o", 0, 0, cells);
        final int h0 = TerritoryColors.regionHash(store, "o", 0, 0, STYLE);
        assertEquals(h0, TerritoryColors.regionHash(store, "o", 0, 0, STYLE));
        store.putRegion("o", 1, 0, cells);
        final int h1 = TerritoryColors.regionHash(store, "o", 0, 0, STYLE);
        assertNotEquals(h0, h1, "an east neighbour changes this region's edges");
        store.putRegion("o", 5, 5, cells);
        assertEquals(h1, TerritoryColors.regionHash(store, "o", 0, 0, STYLE), "a far region does not");
        store.setPalette(List.of(new ClientTerritoryStore.Faction("a", 2, "A", true)));
        final int h2 = TerritoryColors.regionHash(store, "o", 0, 0, STYLE);
        assertNotEquals(h1, h2);
        assertNotEquals(h2, TerritoryColors.regionHash(store, "o", 0, 0, new TerritoryColors.Style(81, 255, true, Map.of())));
    }

    @Test
    void byteBudgetHoldsTheAverageRate()
    {
        final ByteBudget budget = new ByteBudget(2000, 4000);
        long sent = 0;
        for (int tick = 0; tick < 20 * 60; tick++)
        {
            budget.tick(1);
            while (budget.canSend())
            {
                budget.spend(700);
                sent += 700;
            }
        }
        assertEquals(sent, budget.sent());
        // a minute at 2000 B/s plus the first burst and one message of overshoot
        assertTrue(sent <= 2000L * 60 + 4000 + 700, "sent " + sent);
        assertTrue(sent >= 2000L * 60 - 700, "sent " + sent);
        assertFalse(budget.canSend());
        budget.tick(1000);
        assertEquals(4000, budget.tokens(), 1e-9, "the bucket never holds more than the burst");
    }
    @Test
    void plannerSendsPaletteThenRegionsThenOnlyChanges()
    {
        final TerritoryMap map = new TerritoryMap();
        final short a = (short) map.index("a");
        final short hidden = (short) map.index("hidden");
        for (int x = 0; x < 64; x++)
        {
            map.owner.set(x, 0, a);
        }
        map.owner.set(200, 0, a);
        map.owner.set(0, 40, hidden);
        final SyncPlanner p = new SyncPlanner(1_000_000, 1_000_000);
        final List<String> ids = List.of("a");

        List<SyncPlanner.Msg> out = p.tick(map, "o", ids, 1, 0, 0, 2, 8, 20, List.of());
        assertEquals(1, out.size());
        assertEquals(new SyncPlanner.Palette("o", List.of("a")), out.get(0));

        out = p.tick(map, "o", ids, 1, 0, 0, 2, 8, 20, List.of());
        final java.util.Set<Long> regions = new java.util.HashSet<>();
        for (final SyncPlanner.Msg m : out)
        {
            final SyncPlanner.Region r = (SyncPlanner.Region) m;
            assertTrue(r.data().length > 0);
            regions.add(Grid.key(r.rx(), r.rz()));
            final int[] cells = RegionCodec.decode(r.data());
            assertEquals(1, RegionCodec.owner(cells[Grid.cell(r.rx() * 32, 0)]));
        }
        assertEquals(java.util.Set.of(Grid.key(0, 0), Grid.key(1, 0)), regions,
            "the region of the unmet faction is never sent; the one 6 regions away is outside the radius");
        assertEquals(2, p.regionsHeld());

        for (int t = 0; t < 40; t++)
        {
            assertTrue(p.tick(map, "o", ids, 1, 0, 0, 2, 8, 20, List.of()).isEmpty(), "nothing changed, nothing sent");
        }

        map.owner.set(5, 5, a);
        out = p.tick(map, "o", ids, 1, 0, 0, 2, 8, 20, List.of(Grid.key(0, 0)));
        assertEquals(1, out.size(), "a changed region goes out at once");
        assertEquals(1, RegionCodec.owner(RegionCodec.decode(((SyncPlanner.Region) out.get(0)).data())[Grid.cell(5, 5)]));

        for (int x = 32; x < 64; x++)
        {
            map.owner.set(x, 0, (short) 0);
        }
        out = p.tick(map, "o", ids, 1, 0, 0, 2, 8, 20, List.of(Grid.key(1, 0)));
        assertEquals(1, out.size());
        assertEquals(0, ((SyncPlanner.Region) out.get(0)).data().length, "an emptied region is forgotten");
        assertEquals(1, p.regionsHeld());

        out = p.tick(map, "o", List.of("a", "hidden"), 2, 0, 0, 2, 8, 20, List.of());
        assertEquals(new SyncPlanner.Palette("o", List.of("a", "hidden")), out.get(0), "meeting a faction resends the palette");
        out = p.tick(map, "o", List.of("a", "hidden"), 2, 0, 0, 2, 8, 20, List.of());
        assertEquals(2, out.size(), "and every region again, now with the newly met faction's land");
    }

    @Test
    void plannerForgetsRegionsLeftBehindAndKeepsToTheBudget()
    {
        final TerritoryMap map = new TerritoryMap();
        final short a = (short) map.index("a");
        for (int rx = 0; rx < 20; rx++)
        {
            for (int i = 0; i < Grid.CELLS; i += 3)
            {
                map.owner.set(rx * 32 + (i & 31), i >> 5, a);
            }
        }
        final SyncPlanner p = new SyncPlanner(2000, 4000);
        final List<String> ids = List.of("a");
        p.tick(map, "o", ids, 1, 0, 0, 30, 8, 20, List.of());
        int regions = 0;
        int ticks = 0;
        while (regions < 20 && ticks < 2000)
        {
            regions += p.tick(map, "o", ids, 1, 0, 0, 30, 8, 20, List.of()).size();
            ticks++;
        }
        assertEquals(20, regions);
        final double seconds = ticks / 20.0;
        assertTrue(p.sentBytes() <= 2000 * seconds + 4000 + 2 * (Grid.CELLS * 2 + SyncPlanner.REGION_OVERHEAD),
            p.sentBytes() + " bytes in " + seconds + " s");

        // the player walks far east: the old regions leave the radius and are forgotten
        final List<SyncPlanner.Msg> out = new java.util.ArrayList<>();
        for (int t = 0; t < 400; t++)
        {
            out.addAll(p.tick(map, "o", ids, 1, 100, 0, 30, 8, 20, List.of()));
        }
        long forgotten = out.stream().filter(m -> ((SyncPlanner.Region) m).data().length == 0).count();
        assertEquals(20, forgotten);
        assertEquals(0, p.regionsHeld());

        final List<SyncPlanner.Msg> other = p.tick(map, "nether", ids, 1, 100, 0, 30, 8, 20, List.of());
        assertInstanceOf(SyncPlanner.Palette.class, other.get(0), "a new dimension starts with a palette");
    }

    @Test
    void crossingsAreReportedAndTheToastWaitsOutRaggedBorders()
    {
        final EntryTracker t = new EntryTracker(200);
        assertNull(t.update("o", "a", 0), "joining inside a territory is not a crossing");
        assertNull(t.update("o", "a", 5));
        EntryTracker.Crossing c = t.update("o", null, 10);
        assertEquals(new EntryTracker.Crossing("a", null, false), c, "leaving into empty land: an event, no toast");
        c = t.update("o", "b", 20);
        assertEquals(new EntryTracker.Crossing(null, "b", true), c, "entering b: toast");
        c = t.update("o", "a", 30);
        assertEquals(new EntryTracker.Crossing("b", "a", false), c, "back into a 20 ticks after leaving it: event, no toast");
        c = t.update("o", "b", 40);
        assertFalse(c.announce(), "and back into b: still no toast");
        c = t.update("o", "a", 400);
        assertTrue(c.announce(), "a again long after leaving it: toast");
        assertNull(t.update("nether", "c", 401), "a new dimension starts over");
        assertTrue(t.update("nether", "d", 402).announce());
        assertEquals("d", t.current());
    }

    @Test
    void exploredChunksAreRememberedAndSaved() throws Exception
    {
        final ExploredSet e = new ExploredSet();
        final List<Long> changed = new java.util.ArrayList<>();
        assertEquals(25, e.markAround(-1, -1, 2, changed));
        assertEquals(java.util.Set.of(Grid.key(-1, -1), Grid.key(0, -1), Grid.key(-1, 0), Grid.key(0, 0)), new java.util.HashSet<>(changed),
            "the square crosses four regions");
        assertTrue(e.has(-3, -3) && e.has(1, 1) && !e.has(2, 1));
        changed.clear();
        assertEquals(5, e.markAround(0, -1, 2, changed), "only the new column counts");
        final ExploredSet back = ExploredSet.read(e.write());
        assertEquals(e.count(), back.count());
        assertTrue(back.has(2, 1) && !back.has(3, 1));
        assertThrows(java.io.IOException.class, () -> ExploredSet.read(new byte[] {0, 0, 0, 9}));
    }

    @Test
    void clientToastFromServerCrossingsSeedsWhereThePlayerWas()
    {
        // TerritoryClient.onCrossing: update(from) then update(to) for each server message
        final EntryTracker t = new EntryTracker(600);
        assertNull(t.update("o", null, 0), "first message: the player was in nobody's land");
        final EntryTracker.Crossing first = t.update("o", "a", 0);
        assertEquals(new EntryTracker.Crossing(null, "a", true), first, "the very first crossing after joining shows the toast");
        assertNull(t.update("o", "a", 10), "the next message starts where the last one ended: nothing new");
        assertFalse(t.update("o", null, 10).announce());
        assertNull(t.update("o", null, 15), "a missed message is taken from the next one's from");
        assertFalse(t.update("o", "a", 15).announce(), "back into a within the cooldown: no toast");
    }

    @Test
    void exploredModeHidesUnexploredChunksAndFindsFactionsOnExploredOnes()
    {
        final TerritoryMap map = new TerritoryMap();
        final short a = (short) map.index("a");
        final short b = (short) map.index("b");
        for (int x = 0; x < 32; x++)
        {
            map.owner.set(x, 0, x < 16 ? a : b);
        }
        map.runnerUp.set(5, 0, b);
        map.flags.set(5, 0, TerritoryMap.CONTESTED);
        final long rk = Grid.regionKey(0, 0);
        final ExploredSet explored = new ExploredSet();
        final java.util.Set<String> unseen = new java.util.LinkedHashSet<>();

        assertNull(TerritoryView.cells(map, rk, Map.of("a", 1), explored, unseen), "nothing explored: nothing shown");
        assertTrue(unseen.isEmpty(), "and nothing found");

        explored.mark(4, 0);
        explored.mark(5, 0);
        final int[] cells = TerritoryView.cells(map, rk, Map.of("a", 1), explored, unseen);
        assertNotNull(cells);
        assertEquals(RegionCodec.cell(1, 0), cells[Grid.cell(4, 0)]);
        assertEquals(RegionCodec.cell(1, 0), cells[Grid.cell(5, 0)], "challenger b not in the palette: not shown as contested");
        assertEquals(0, cells[Grid.cell(6, 0)], "an unexplored chunk of a known faction is hidden");
        assertEquals(java.util.Set.of("b"), unseen, "b contests an explored chunk: found");

        unseen.clear();
        explored.mark(20, 0);
        TerritoryView.cells(map, rk, Map.of("a", 1, "b", 2), explored, unseen);
        assertTrue(unseen.isEmpty(), "factions already in the palette are not reported");

        // the planner reports the found factions once, and only while it filters by explored chunks
        final SyncPlanner p = new SyncPlanner(100000, 100000);
        p.setExplored(explored);
        p.tick(map, "o", List.of("a"), 1, 0, 0, 2, 8, 20, List.of());
        final List<SyncPlanner.Msg> out = p.tick(map, "o", List.of("a"), 1, 0, 0, 2, 8, 20, List.of());
        assertEquals(1, out.size());
        final int[] sent = RegionCodec.decode(((SyncPlanner.Region) out.get(0)).data());
        assertEquals(RegionCodec.cell(1, 0), sent[Grid.cell(4, 0)]);
        assertEquals(0, sent[Grid.cell(20, 0)], "b's explored chunk stays empty until b is in the palette");
        assertEquals(java.util.Set.of("b"), p.drainUnseen());
        assertEquals(java.util.Set.of(), p.drainUnseen(), "emptied by the call");

        final SyncPlanner known = new SyncPlanner(100000, 100000);
        known.tick(map, "o", List.of("a"), 1, 0, 0, 2, 8, 20, List.of());
        final int[] all = RegionCodec.decode(((SyncPlanner.Region) known.tick(map, "o", List.of("a"), 1, 0, 0, 2, 8, 20, List.of()).get(0)).data());
        assertEquals(RegionCodec.cell(1, 0), all[Grid.cell(6, 0)], "mode known: every chunk of a known faction");
        assertEquals(java.util.Set.of(), known.drainUnseen(), "mode known never reports unmet factions");
    }
}
