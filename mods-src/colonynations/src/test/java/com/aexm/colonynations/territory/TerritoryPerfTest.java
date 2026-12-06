package com.aexm.colonynations.territory;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Factions module 03 Phase 5, spec 03 deliverable 7 and hard constraint "under 1 ms per tick average with 20 factions
 * and 60 settlements" (docs/territory/design.md section 11.3). A pure benchmark: 20 factions of 3 settlements each
 * (one per government, cycling) on a synthetic world with hills, mountains, forests, a river and a sea, run the way the
 * server runs it (one slice of the configured 500 microseconds per tick), from nothing to settled, then 30 days in
 * which every settlement grows each day (so every faction's field is recomputed every day, the worst case), a new
 * hamlet joins a faction every third day and Stability moves every week. Adjacency upkeep, the daily capital searches
 * and the sync of a player who has met every faction are measured too. Sampling here is synthetic (well under a
 * microsecond a chunk); the real generator's cost is measured on a server by the GameTest (design 11.3).
 */
class TerritoryPerfTest
{
    private static final Content C = TestContent.get();
    private static final TerrainRules RULES = new TerrainRules(C.terrainCosts.values());
    private static final Influence.Params P = Influence.Params.defaults();
    private static final TerritoryInputs.DriveParams D = TerritoryInputs.DriveParams.defaults();
    private static final String DIM = "minecraft:overworld";
    private static final long BUDGET = 500_000L;
    private static final int TICKS_PER_DAY = 24_000;
    private static final List<String> GOVERNMENTS = List.of("monarchy", "jarldom", "holy_lordship", "military_order_state", "sapa_empire",
        "sultanate", "merchant_republic", "polis", "shogunate", "clan_chiefdom", "ecclesiastical_principality", "pharaonic_throne",
        "mining_free_town");

    /** Hills and mountains from overlapping waves, a sea in the east, a river running north-east, forest patches. */
    static final class Terrain implements TerritoryEngine.Sampler
    {
        long samples;

        static int height(final int x, final int z)
        {
            if (x > 230)
            {
                return 40; // the sea
            }
            final double h = 70 + 22 * Math.sin(x / 23.0) * Math.cos(z / 19.0) + 9 * Math.sin((x + 2 * z) / 11.0) + 4 * Math.cos((x - z) / 5.0);
            return (int) Math.round(h);
        }

        static Set<String> tags(final int x, final int z, final int h)
        {
            if (x > 230)
            {
                return Set.of("c:is_ocean");
            }
            if (Math.abs(z - (x * 0.6 - 20)) < 1.0)
            {
                return Set.of("c:is_river");
            }
            if (h > 95)
            {
                return Set.of("c:is_mountain");
            }
            return Math.sin(x / 7.0) * Math.cos(z / 9.0) > 0.4 ? Set.of("c:is_forest") : Set.of("c:is_plains");
        }

        @Override
        public boolean sample(final int x, final int z, final TerrainCache cache)
        {
            samples++;
            final int h = height(x, z);
            final boolean river = Math.abs(z - (x * 0.6 - 20)) < 1.0 && x <= 230;
            cache.put(x, z, RULES.classify(tags(x, z, h), river ? 62 : h, river ? 59 : h), river ? 62 : h, false);
            return true;
        }
    }

    private static Settlement town(final WorldState w, final Nation n, final String id, final int cx, final int cz, final SettlementTier tier, final int pop)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.dimension = DIM;
        s.x = cx * 16 + 8;
        s.z = cz * 16 + 8;
        s.tier = tier;
        s.population = pop;
        n.settlements.add(id);
        w.settlements.put(id, s);
        return s;
    }

    /** 20 factions on a 5 x 4 grid 48 chunks apart (so neighbours' fields meet), each a capital town and two smaller places within 20 chunks. */
    static WorldState world(final SplittableRandom rng)
    {
        final WorldState w = new WorldState();
        for (int i = 0; i < 20; i++)
        {
            final Nation n = new Nation();
            n.id = "f" + i;
            n.name = n.id;
            n.government = GOVERNMENTS.get(i % GOVERNMENTS.size());
            n.gov = new GovState();
            n.gov.stability = 40 + rng.nextInt(40);
            w.nations.put(n.id, n);
            final int cx = (i % 5) * 48 + rng.nextInt(-6, 7);
            final int cz = (i / 5) * 48 + rng.nextInt(-6, 7);
            final Settlement cap = town(w, n, n.id + "_cap", cx, cz, SettlementTier.TOWN, 30 + rng.nextInt(20));
            n.capital = cap.id;
            town(w, n, n.id + "_v", cx + rng.nextInt(-20, 21), cz + rng.nextInt(-20, 21), SettlementTier.VILLAGE, 12 + rng.nextInt(10));
            town(w, n, n.id + "_h", cx + rng.nextInt(-20, 21), cz + rng.nextInt(-20, 21), SettlementTier.HAMLET, 4 + rng.nextInt(5));
        }
        return w;
    }

    /** Bytes this thread allocated so far (HotSpot's per-thread counter; -1 if the JVM has none). */
    private static long allocated()
    {
        return java.lang.management.ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t
            ? t.getCurrentThreadAllocatedBytes() : -1;
    }

    /** Bytes the engine allocated in {@link #settle}. */
    private static long engineAlloc;

    /** Runs the engine one slice per tick until it is idle; returns the slice times. */
    private static List<Long> settle(final TerritoryEngine e, final Terrain t)
    {
        final long a0 = allocated();
        final List<Long> slices = new ArrayList<>();
        while (!e.idle() && slices.size() < 200_000)
        {
            final long t0 = System.nanoTime();
            e.step(BUDGET, t);
            slices.add(System.nanoTime() - t0);
        }
        engineAlloc += allocated() - a0;
        return slices;
    }

    private static long sum(final List<Long> xs)
    {
        long s = 0;
        for (final long x : xs)
        {
            s += x;
        }
        return s;
    }

    private static long pct(final List<Long> xs, final double q)
    {
        final List<Long> sorted = new ArrayList<>(xs);
        Collections.sort(sorted);
        return sorted.isEmpty() ? 0 : sorted.get(Math.min(sorted.size() - 1, (int) Math.floor(sorted.size() * q)));
    }

    @Test
    void twentyFactionsAndSixtySettlementsStayUnderOneMillisecondPerTick()
    {
        final SplittableRandom rng = new SplittableRandom(3);
        final WorldState w = world(rng);
        final Terrain terrain = new Terrain();
        engineAlloc = 0;
        final TerritoryEngine e = new TerritoryEngine(RULES, P);
        final Adjacency adj = new Adjacency();

        // cold start: a world loaded with no territory saved yet
        e.setInputs(TerritoryInputs.build(w, C, P, D, DIM, 0));
        e.requestEvaluation();
        final List<Long> cold = settle(e, terrain);
        final long coldAlloc = engineAlloc;
        engineAlloc = 0;
        long t0 = System.nanoTime();
        adj.update(e.map, e.drainAdjacencyRegions());
        final long coldAdj = System.nanoTime() - t0;
        final List<Long> coldChanged = regionsOf(e.drainChanges());
        e.drainContested();
        final int pairs = adj.pairs(e.map).size();

        // the sync of one player at the middle of the map who has met every faction (8 KB/s, 64 KB burst, radius 16)
        final List<String> all = new ArrayList<>(w.nations.keySet());
        final SyncPlanner sync = new SyncPlanner(8192, 65536);
        final int crx = Grid.regionOf(96);
        final int crz = Grid.regionOf(72);
        int syncTicks = 0;
        int quiet = 0;
        while (quiet < 200 && syncTicks < 100_000)
        {
            final boolean busy = !sync.tick(e.map, DIM, all, 1, crx, crz, 16, 8, 100, syncTicks == 1 ? coldChanged : List.of()).isEmpty();
            quiet = busy ? 0 : quiet + 1;
            syncTicks++;
        }
        final long syncInitial = sync.sentBytes();
        final int syncBusyTicks = syncTicks - quiet;

        // 30 days
        final List<Long> busy = new ArrayList<>(cold);
        long worstDay = 0;
        long daysWork = 0;
        long adjWork = 0;
        long pathWork = 0;
        long pathAlloc = 0;
        int paths = 0;
        long syncDaily = 0;
        int founded = 0;
        for (int day = 1; day <= 30; day++)
        {
            for (final Settlement s : w.settlements.values())
            {
                s.population++;
            }
            if (day % 3 == 0)
            {
                final Nation n = w.nations.get("f" + (day % 20));
                final Settlement cap = w.settlement(n.capital);
                town(w, n, n.id + "_new" + day, (cap.x >> 4) + rng.nextInt(-24, 25), (cap.z >> 4) + rng.nextInt(-24, 25), SettlementTier.HAMLET, 4);
                founded++;
            }
            if (day % 7 == 0)
            {
                for (final Nation n : w.nations.values())
                {
                    n.gov.stability = Math.max(0, Math.min(100, n.gov.stability + rng.nextInt(-10, 11)));
                }
            }
            e.setInputs(TerritoryInputs.build(w, C, P, D, DIM, day));
            e.requestEvaluation();
            final List<Long> slices = settle(e, terrain);
            busy.addAll(slices);
            long work = sum(slices);
            t0 = System.nanoTime();
            adj.update(e.map, e.drainAdjacencyRegions());
            final long a = System.nanoTime() - t0;
            adjWork += a;
            work += a;
            // the daily capital searches: every pair of capitals within 80 chunks
            final long pa0 = allocated();
            t0 = System.nanoTime();
            final List<Nation> ns = new ArrayList<>(w.nations.values());
            for (int i = 0; i < ns.size(); i++)
            {
                for (int j = i + 1; j < ns.size(); j++)
                {
                    final Settlement ca = w.settlement(ns.get(i).capital);
                    final Settlement cb = w.settlement(ns.get(j).capital);
                    final int ax = ca.x >> 4, az = ca.z >> 4, bx = cb.x >> 4, bz = cb.z >> 4;
                    if (Math.max(Math.abs(ax - bx), Math.abs(az - bz)) > 80)
                    {
                        continue;
                    }
                    final String fa = ns.get(i).id;
                    final String fb = ns.get(j).id;
                    final CapitalPath p = new CapitalPath(ax, az, bx, bz, (x, z) -> {
                        final double c1 = e.cost(x, z, fa);
                        final double c2 = e.cost(x, z, fb);
                        return c1 < 0 || c2 < 0 ? -1 : (c1 + c2) / 2;
                    }, RULES.minCost(false), 20000);
                    p.run(Long.MAX_VALUE);
                    paths++;
                }
            }
            final long pw = System.nanoTime() - t0;
            pathAlloc += allocated() - pa0;
            pathWork += pw;
            work += pw;
            daysWork += work;
            worstDay = Math.max(worstDay, work);
            // sync of the day's changes (the player stays put)
            final long before = sync.sentBytes();
            final List<Long> changed = regionsOf(e.drainChanges());
            e.drainContested();
            for (int tick = 0; tick < 400; tick++)
            {
                sync.tick(e.map, DIM, all, 1, crx, crz, 16, 8, 100, tick == 0 ? changed : List.of());
            }
            syncDaily += sync.sentBytes() - before;
        }

        final long coldWork = sum(cold) + coldAdj;
        final double coldPerTickUs = coldWork / 1000.0 / TICKS_PER_DAY;
        final double dayPerTickUs = daysWork / 30.0 / 1000.0 / TICKS_PER_DAY;
        final double worstPerTickUs = worstDay / 1000.0 / TICKS_PER_DAY;
        final double meanBusyUs = sum(busy) / 1000.0 / Math.max(1, busy.size());
        System.out.println(String.format(Locale.ROOT,
            "[perf] territory: 20 factions, %d settlements after %d new hamlets; %d chunks sampled; %d touching pairs; %d regions",
            w.settlements.size(), founded, terrain.samples, pairs, e.map.regionKeys().size()));
        System.out.println(String.format(Locale.ROOT,
            "[perf] cold start: %d slices (ticks) to settle, %.1f ms of work (adjacency %.2f ms) = %.2f us per tick over its first day, "
                + "%.1f MB allocated; all %d busy slices: mean %.0f us, p95 %.0f us, p99 %.0f us, %d over 2 ms, max %.0f us (budget %d us)",
            cold.size(), coldWork / 1e6, coldAdj / 1e6, coldPerTickUs, coldAlloc / 1e6, busy.size(), meanBusyUs, pct(busy, 0.95) / 1000.0,
            pct(busy, 0.99) / 1000.0, busy.stream().filter(v -> v > 2_000_000L).count(), pct(busy, 1.0) / 1000.0, BUDGET / 1000));
        System.out.println(String.format(Locale.ROOT,
            "[perf] 30 days, every faction recomputed daily: mean %.1f ms of work a day = %.2f us per tick; worst day %.1f ms = %.2f us per tick; "
                + "adjacency upkeep %.2f ms a day; capital searches %d a day, %.1f ms a day; allocated %.1f MB a day by the engine, %.1f MB by the searches",
            daysWork / 30.0 / 1e6, dayPerTickUs, worstDay / 1e6, worstPerTickUs, adjWork / 30.0 / 1e6, paths / 30, pathWork / 30.0 / 1e6,
            engineAlloc / 30e6, pathAlloc / 30e6));
        System.out.println(String.format(Locale.ROOT,
            "[perf] sync, one player who met all 20 factions: %d bytes to fill a 33 x 33-region view in %d ticks (budget 8 KB/s + 64 KB burst), "
                + "then %.0f bytes a day for the day's changes (%.2f B/s)",
            syncInitial, syncBusyTicks, syncDaily / 30.0, syncDaily / 30.0 / 1200.0));

        assertTrue(coldPerTickUs < 1000, "cold start average " + coldPerTickUs + " us per tick");
        assertTrue(worstPerTickUs < 1000, "worst day average " + worstPerTickUs + " us per tick");
        assertTrue(pct(busy, 0.95) < 2_000_000L, "95th percentile slice " + pct(busy, 0.95) + " ns");
    }

    /**
     * The borders must not depend on how the work is sliced: the same world settled in one go, in 500-microsecond slices
     * and in 20-microsecond slices over four days (populations growing) gives the same owner and contested flag on
     * every chunk, and samples the same chunks.
     */
    @Test
    void theBordersDoNotDependOnTheSliceSize()
    {
        String first = null;
        long firstSamples = -1;
        for (final long budget : new long[] {Long.MAX_VALUE / 4, BUDGET, 20_000L})
        {
            final WorldState w = world(new SplittableRandom(3));
            final Terrain t = new Terrain();
            final TerritoryEngine e = new TerritoryEngine(RULES, P);
            for (int day = 0; day < 4; day++)
            {
                e.setInputs(TerritoryInputs.build(w, C, P, D, DIM, day));
                e.requestEvaluation();
                int guard = 0;
                while (!e.idle() && guard++ < 5_000_000)
                {
                    e.step(budget, t);
                }
                for (final Settlement s : w.settlements.values())
                {
                    s.population += 2;
                }
            }
            final StringBuilder sb = new StringBuilder();
            for (final long rk : e.map.regionKeys())
            {
                for (int i = 0; i < Grid.CELLS; i++)
                {
                    final int x = Grid.cellX(Grid.x(rk), i);
                    final int z = Grid.cellZ(Grid.z(rk), i);
                    final String o = e.map.ownerAt(x, z);
                    if (o != null)
                    {
                        sb.append(x).append(',').append(z).append('=').append(o).append(e.map.contested(x, z) ? "*" : "").append(';');
                    }
                }
            }
            if (first == null)
            {
                first = sb.toString();
                firstSamples = t.samples;
                assertTrue(first.length() > 10_000, "the world has territory");
            }
            else
            {
                org.junit.jupiter.api.Assertions.assertEquals(firstSamples, t.samples, "chunks sampled with a budget of " + budget + " ns");
                org.junit.jupiter.api.Assertions.assertEquals(first, sb.toString(), "borders with a budget of " + budget + " ns");
            }
        }
    }

    private static List<Long> regionsOf(final List<OwnershipJob.Change> changes)
    {
        final Set<Long> out = new LinkedHashSet<>();
        for (final OwnershipJob.Change c : changes)
        {
            out.add(Grid.regionKey(Grid.x(c.chunk()), Grid.z(c.chunk())));
        }
        return new ArrayList<>(out);
    }
}
