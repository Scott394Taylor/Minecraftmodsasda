package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.RegionClaimedEvent;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.RegionGenDef;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.map.RegionLayer;
import com.aexm.colonynations.overhaul.region.BiomeProfiles;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.overhaul.region.RegionParams;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.region.RegionStoreCodec;
import com.aexm.colonynations.overhaul.server.RegionSampling;
import com.aexm.colonynations.overhaul.server.RegionSavedData;
import com.aexm.colonynations.overhaul.server.RegionService;
import com.aexm.colonynations.overhaul.server.RegionWorker;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.ExploredSet;
import com.aexm.colonynations.territory.TerrainRules;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Spec 10 Phase 1 exit criteria (docs/overhaul/roadmap.md; design 1.1 and 13.3) on a real server:
 * <ul>
 *   <li><b>Region generation is deterministic and loads no chunks</b>: two generators make the same 2 x 2 block of cells
 *       in opposite orders, at the same time, on two region threads; every cell, region and province is the same, no
 *       parcel was estimated on the server thread, and no chunk the generators estimated has a chunk holder.</li>
 *   <li><b>Region generation runs off the main thread and gives identical results across reloads</b>: the server's own
 *       {@link RegionService} generates the cells a test asks for on its region thread (no parcel estimated on another
 *       thread), no tick of the module takes 5 ms or more (Phase 1 exit criterion, times the runner-speed factor), an
 *       abstract town claims its region and posts {@link RegionClaimedEvent}, the saved data read back equals the live
 *       store, a fresh generator with a fresh random state (a new session) makes the same cells, and the region is
 *       neutral again once the town is gone. Part 2 adds the map layer (design 1.5): the block the server would send for
 *       the claimed region puts every chunk in its stored region, hides the owner from a viewer who never met the
 *       faction, never sends the town's name, and names regions only where the viewer explored (all of them in
 *       visibility "everything").</li>
 * </ul>
 * The GameTest world is superflat, so both tests estimate from the vanilla overworld noise generator built from this
 * server's registries and seed (as TerritoryGameTests step 8 does), at a small geometry (parcels of 2 chunks, cells of
 * 16) so a block of cells costs seconds of generator time. Lines starting {@code [colonynations-test] regions} in the
 * log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegionGameTests
{
    private static final int X = 700_000;
    private static final int Z_A = -150_000;
    private static final int Z_B = -110_000;
    private static final String AI_NATION = "cnr_region_test";
    private static final String AI_TOWN = "cnr_region_test_town";
    /** The Phase 1 exit criterion: no tick over 5 ms from the module (stretched by the runner-speed factor). */
    private static final long TICK_LIMIT_NANOS = 5_000_000L;

    private static final List<RegionClaimedEvent> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private RegionGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (!listening)
        {
            listening = true;
            NeoForge.EVENT_BUS.addListener(RegionClaimedEvent.class, SEEN::add);
        }
    }

    /**
     * The GameTest server runs ticks back to back (6,000 ticks took under 2 s in CI run 48031073407), while these tests
     * wait for region threads that take seconds of wall time. As CapitalGenGameTests does, a test sleeps 25 ms a tick while
     * it waits, so its tick limits are wall-time limits: 12,000 ticks are about 5 minutes. The sleep is outside the
     * module's measured tick work.
     */
    static void pace()
    {
        try
        {
            Thread.sleep(25);
        }
        catch (final InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] regions: {}", line);
    }

    static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new IllegalStateException(what);
        }
    }

    /** Small geometry with the datapack's weights. */
    static RegionParams params(final Content content)
    {
        return RegionGenDef.weights(content.regionGen.values(), new RegionParams(2, 16, 3, 6, 12, 3, 8, 7.0, 8.0, 0.35, 0.25, 0.20, 0.20));
    }

    /** The vanilla overworld's noise generator and a new random state for this server's seed. */
    record Vanilla(NoiseBasedChunkGenerator generator, RandomState random)
    {
        static Vanilla of(final ServerLevel level)
        {
            final RegistryAccess reg = level.registryAccess();
            final Holder<NoiseGeneratorSettings> settings = reg.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
            final MultiNoiseBiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(
                reg.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
            // the same call vanilla's ChunkMap makes for a noise generator's random state
            return new Vanilla(new NoiseBasedChunkGenerator(biomes, settings),
                RandomState.create(settings.value(), reg.lookupOrThrow(Registries.NOISE), level.getSeed()));
        }

        RegionGenerator.Sampler sampler(final ServerLevel level, final Content content, final RegionParams p)
        {
            final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
            final BiomeProfiles profiles = RegionGenDef.profiles(content.regionGen.values());
            return RegionSampling.sampler(generator, random, level, p.parcelChunks(), rules, profiles, content, RegionSampling.climateIds(content),
                Set.of());
        }

        /**
         * A chunk near (x, z) on dry land: 3 x 3 probes 128 blocks apart, at least 6 above sea level with no water on top,
         * trying 24 places 4,096 blocks apart east; else the start.
         */
        int[] land(final ServerLevel level, final int x, final int z)
        {
            for (int i = 0; i < 24; i++)
            {
                final int bx = x + i * 4096;
                int dry = 0;
                for (int dx = -1; dx <= 1; dx++)
                {
                    for (int dz = -1; dz <= 1; dz++)
                    {
                        final int px = bx + dx * 128;
                        final int pz = z + dz * 128;
                        final int surface = generator.getBaseHeight(px, pz, Heightmap.Types.WORLD_SURFACE_WG, level, random);
                        final int floor = generator.getBaseHeight(px, pz, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                        if (surface > 63 && surface == floor)
                        {
                            dry++;
                        }
                    }
                }
                if (dry >= 6)
                {
                    return new int[] {bx >> 4, z >> 4};
                }
            }
            return new int[] {x >> 4, z >> 4};
        }
    }

    /** Two results of one cell are the same (everything generation decides). */
    static void same(final CellResult a, final CellResult b)
    {
        final String at = "cell " + a.cellX() + "," + a.cellZ();
        check(Arrays.equals(a.parcels(), b.parcels()), at + ": parcel map differs");
        check(a.parts().size() == b.parts().size(), at + ": " + a.parts().size() + " regions against " + b.parts().size());
        for (int i = 0; i < a.parts().size(); i++)
        {
            final CellResult.RegionPart x = a.parts().get(i);
            final CellResult.RegionPart y = b.parts().get(i);
            check(x.id().equals(y.id()) && x.name().equals(y.name()) && Objects.equals(x.province(), y.province()) && x.island() == y.island()
                    && x.siteX() == y.siteX() && x.siteZ() == y.siteZ() && x.suit() == y.suit() && x.hash() == y.hash() && x.climate() == y.climate()
                    && x.count() == y.count() && Arrays.equals(x.sums(), y.sums()),
                at + ": region " + x.id() + " differs from " + y.id());
        }
        check(a.provinces().size() == b.provinces().size(), at + ": " + a.provinces().size() + " provinces against " + b.provinces().size());
        for (int i = 0; i < a.provinces().size(); i++)
        {
            final CellResult.ProvincePart x = a.provinces().get(i);
            final CellResult.ProvincePart y = b.provinces().get(i);
            check(x.id().equals(y.id()) && x.name().equals(y.name()) && x.regions().equals(y.regions()) && Objects.equals(x.capital(), y.capital())
                && x.island() == y.island(), at + ": province " + x.id() + " differs from " + y.id());
        }
    }

    /** Two stores hold the same cells, regions and provinces; {@code owners} also compares settlements and names. */
    static void same(final RegionStore a, final RegionStore b, final boolean owners, final String what)
    {
        check(a.parcelChunks == b.parcelChunks && a.cellChunks == b.cellChunks, what + ": geometry differs");
        final Map<Long, int[]> ca = RegionStoreCodec.cells(a);
        final Map<Long, int[]> cb = RegionStoreCodec.cells(b);
        check(ca.keySet().equals(cb.keySet()), what + ": cells " + ca.size() + " against " + cb.size());
        final Map<String, RegionRecord> rb = new HashMap<>();
        b.regions().forEach(r -> rb.put(r.id, r));
        check(a.regions().size() == rb.size(), what + ": " + a.regions().size() + " regions against " + rb.size());
        for (final long key : ca.keySet())
        {
            final int[] x = ca.get(key);
            final int[] y = cb.get(key);
            check(x.length == y.length, what + ": cell sizes differ");
            for (int i = 0; i < x.length; i++)
            {
                final String ia = x[i] < 0 ? null : a.regions().get(x[i]).id;
                final String ib = y[i] < 0 ? null : b.regions().get(y[i]).id;
                check(Objects.equals(ia, ib), what + ": parcel " + i + " of cell " + (key >> 32) + "," + (int) key + " is " + ia + " against " + ib);
            }
        }
        for (final RegionRecord x : a.regions())
        {
            final RegionRecord y = rb.get(x.id);
            check(y != null, what + ": region " + x.id + " missing");
            check(x.neutralName.equals(y.neutralName) && Objects.equals(x.province, y.province) && x.island == y.island && x.genX == y.genX
                    && x.genZ == y.genZ && x.suit == y.suit && x.hash == y.hash && Objects.equals(x.climate, y.climate) && x.parcels == y.parcels
                    && close(x.sums, y.sums),
                what + ": region " + x.id + " differs");
            if (owners)
            {
                check(Objects.equals(x.settlement, y.settlement) && Objects.equals(x.name, y.name) && x.siteX == y.siteX && x.siteZ == y.siteZ,
                    what + ": owner of region " + x.id + " differs");
            }
        }
        check(a.provinces().size() == b.provinces().size(), what + ": " + a.provinces().size() + " provinces against " + b.provinces().size());
        for (final ProvinceRecord x : a.provinces())
        {
            final ProvinceRecord y = b.province(x.id);
            check(y != null && x.name.equals(y.name) && x.regions.equals(y.regions) && Objects.equals(x.genCapital, y.genCapital) && x.island == y.island
                && (!owners || Objects.equals(x.capital, y.capital)), what + ": province " + x.id + " differs");
        }
    }

    /** Resource sums agree to rounding (they are added cell by cell, so the order of cells could change the last bit). */
    static boolean close(final double[] a, final double[] b)
    {
        if (a.length != b.length)
        {
            return false;
        }
        for (int i = 0; i < a.length; i++)
        {
            if (Math.abs(a[i] - b[i]) > 1e-9 * Math.max(1, Math.abs(a[i])))
            {
                return false;
            }
        }
        return true;
    }

    private enum Stage
    {
        SETUP,
        RUN,
        WAIT_CLAIM,
        FRESH,
        WAIT_FREE,
        DONE,
        FAILED
    }

    private abstract static class Scenario implements Runnable
    {
        final ServerLevel level;
        final String dim;
        Stage stage = Stage.SETUP;
        String failure;
        int ticks;

        Scenario(final ServerLevel level)
        {
            this.level = level;
            this.dim = level.dimension().location().toString();
        }

        abstract void step(NationsService svc);

        void release()
        {
            NationsGameTests.undrive(this);
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            try
            {
                ticks++;
                step(NationsService.of(level.getServer()));
                if (stage != Stage.DONE && stage != Stage.FAILED)
                {
                    pace();
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] regions threw", e);
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
                note("FAILED " + failure);
                stage = Stage.FAILED;
                release();
            }
        }

        void succeed(final GameTestHelper helper)
        {
            helper.succeedWhen(() -> {
                if (stage == Stage.FAILED)
                {
                    throw new GameTestAssertException(failure);
                }
                if (stage != Stage.DONE)
                {
                    throw new GameTestAssertException("waiting: " + stage);
                }
            });
        }
    }

    // --------------------------------------------------------------------------------------- deterministic, no chunks

    private static final class Orders extends Scenario
    {
        final Map<Long, Long> memo = new ConcurrentHashMap<>();
        final AtomicLong onServer = new AtomicLong();
        final Map<Long, CellResult> forward = new HashMap<>();
        final Map<Long, CellResult> backward = new HashMap<>();
        final List<long[]> cells = new ArrayList<>();
        RegionWorker first;
        RegionWorker second;
        Thread server;
        long t0;

        Orders(final ServerLevel level)
        {
            super(level);
        }

        @Override
        void step(final NationsService svc)
        {
            switch (stage)
            {
                case SETUP -> setup(svc);
                case RUN -> drain();
                default -> {
                }
            }
        }

        private void setup(final NationsService svc)
        {
            final Content content = svc.content();
            check(!content.regionGen.isEmpty(), "no region_gen data loaded");
            server = Thread.currentThread();
            final RegionParams p = params(content);
            final Vanilla v = Vanilla.of(level);
            final int[] land = v.land(level, X, Z_A);
            final RegionGenerator.Sampler real = v.sampler(level, content, p);
            final RegionGenerator.Sampler shared = (px, pz) -> {
                if (Thread.currentThread() == server)
                {
                    onServer.incrementAndGet();
                }
                return memo.computeIfAbsent(((long) px << 32) | (pz & 0xFFFFFFFFL), k -> real.sample(px, pz));
            };
            final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
            final BiomeProfiles profiles = RegionGenDef.profiles(content.regionGen.values());
            final long seed = RegionService.seed(level.getSeed(), dim);
            final RegionGenerator a = new RegionGenerator(p, rules, profiles, RegionGenDef.names(content.regionGen.values()), seed, shared);
            final RegionGenerator b = new RegionGenerator(p, rules, profiles, RegionGenDef.names(content.regionGen.values()), seed, shared);
            final int cx0 = Math.floorDiv(land[0], p.cellChunks());
            final int cz0 = Math.floorDiv(land[1], p.cellChunks());
            for (int i = 0; i < 4; i++)
            {
                cells.add(new long[] {cx0 + i % 2, cz0 + i / 2});
            }
            first = new RegionWorker();
            second = new RegionWorker();
            for (int i = 0; i < 4; i++)
            {
                check(first.submit(dim, a, (int) cells.get(i)[0], (int) cells.get(i)[1]), "first region thread refused a cell");
                check(second.submit(dim, b, (int) cells.get(3 - i)[0], (int) cells.get(3 - i)[1]), "second region thread refused a cell");
            }
            t0 = System.nanoTime();
            note("deterministic: cells " + cx0 + ".." + (cx0 + 1) + " x " + cz0 + ".." + (cz0 + 1) + " (chunk " + land[0] + "," + land[1]
                + "), two generators in opposite orders on two threads");
            stage = Stage.RUN;
        }

        private void drain()
        {
            first.drain(4, x -> {
                check(!x.failed(), "cell " + x.cellX() + "," + x.cellZ() + " failed on the first thread");
                forward.put(RegionGenerator.cellKey(x.cellX(), x.cellZ()), x.result());
            });
            second.drain(4, x -> {
                check(!x.failed(), "cell " + x.cellX() + "," + x.cellZ() + " failed on the second thread");
                backward.put(RegionGenerator.cellKey(x.cellX(), x.cellZ()), x.result());
            });
            if (forward.size() < 4 || backward.size() < 4)
            {
                return;
            }
            int regions = 0;
            int provinces = 0;
            for (final long[] c : cells)
            {
                final long key = RegionGenerator.cellKey((int) c[0], (int) c[1]);
                same(forward.get(key), backward.get(key));
                regions += forward.get(key).parts().size();
                provinces += forward.get(key).provinces().size();
            }
            check(regions > 0, "no region in the four cells (all sea or rough land)");
            check(onServer.get() == 0, onServer.get() + " parcels were estimated on the server thread");
            int checked = 0;
            for (final long key : memo.keySet())
            {
                // a parcel of 2 chunks is estimated at its centre block, which lies in the parcel's second chunk
                final int chunkX = (int) (key >> 32) * 2 + 1;
                final int chunkZ = (int) key * 2 + 1;
                check(level.getChunk(chunkX, chunkZ, ChunkStatus.EMPTY, false) == null,
                    "chunk " + chunkX + "," + chunkZ + " has a chunk holder after region generation estimated it");
                checked++;
            }
            note(String.format(Locale.ROOT, "deterministic: 4 cells equal in both orders (%d region parts, %d province parts); %d parcels estimated, "
                    + "none on the server thread, %d chunks checked without a chunk holder; %.1f s of wall time, threads %.1f s and %.1f s",
                regions, provinces, memo.size(), checked, (System.nanoTime() - t0) / 1e9, first.nanos() / 1e9, second.nanos() / 1e9));
            first.close();
            second.close();
            stage = Stage.DONE;
            release();
            note("PASSED deterministic");
        }

        @Override
        void release()
        {
            if (first != null)
            {
                first.close();
            }
            if (second != null)
            {
                second.close();
            }
            super.release();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 12000, batch = "colonynations_regions")
    public static void regionGenerationIsDeterministicAndLoadsNoChunks(final GameTestHelper helper)
    {
        final Orders sc = new Orders(helper.getLevel());
        NationsGameTests.drive(sc);
        sc.succeed(helper);
    }

    // ------------------------------------------------------------------------------- server path, reload, ownership

    private static final class Server extends Scenario
    {
        final List<long[]> cells = new ArrayList<>();
        RegionParams params;
        RegionWorker fresh;
        final Map<Long, CellResult> again = new HashMap<>();
        RegionRecord claimed;
        double factor;
        long offThread0;
        Content content;

        Server(final ServerLevel level)
        {
            super(level);
        }

        @Override
        void step(final NationsService svc)
        {
            if (stage != Stage.SETUP)
            {
                final long worst = RegionService.perf().worstTickNanos();
                check(worst < TICK_LIMIT_NANOS * factor, String.format(Locale.ROOT, "an overhaul tick took %.3f ms, over %.3f ms",
                    worst / 1e6, TICK_LIMIT_NANOS * factor / 1e6));
            }
            switch (stage)
            {
                case SETUP -> setup(svc);
                case RUN -> waitCells(svc);
                case WAIT_CLAIM -> waitClaim(svc);
                case FRESH -> fresh();
                case WAIT_FREE -> waitFree(svc);
                default -> {
                }
            }
            check(ticks < 11800, "still at stage " + stage + " after " + ticks + " ticks");
        }

        private void setup(final NationsService svc)
        {
            check(OverhaulConfig.regions(), "the overhaul's regions are off (overhaul.enabled, overhaul.regions)");
            listen();
            SEEN.clear();
            content = svc.content();
            params = params(content);
            final double micros = RunnerSpeed.micros();
            factor = RunnerSpeed.factor(micros);
            note(RunnerSpeed.describe(micros));
            final Vanilla v = Vanilla.of(level);
            final int[] land = v.land(level, X, Z_B);
            RegionService.testSource = new RegionService.TestSource(dim, params, v.sampler(level, content, params), level.getSeed());
            RegionService.forget(dim);
            offThread0 = RegionService.testSamplesOffThread();
            RegionService.perf().reset();
            final int cx0 = Math.floorDiv(land[0], params.cellChunks());
            final int cz0 = Math.floorDiv(land[1], params.cellChunks());
            for (int i = 0; i < 4; i++)
            {
                cells.add(new long[] {cx0 + i % 2, cz0 + i / 2});
                check(RegionService.request(level, cx0 + i % 2, cz0 + i / 2), "the region service refused a cell");
            }
            note("server: asked for cells " + cx0 + ".." + (cx0 + 1) + " x " + cz0 + ".." + (cz0 + 1) + " (chunk " + land[0] + "," + land[1] + ")");
            stage = Stage.RUN;
        }

        private RegionStore store()
        {
            final RegionStore s = RegionService.store(dim);
            check(s != null, "no region store for " + dim);
            return s;
        }

        private void waitCells(final NationsService svc)
        {
            final RegionStore s = store();
            for (final long[] c : cells)
            {
                if (!s.hasCell((int) c[0], (int) c[1]))
                {
                    return;
                }
            }
            check(s.cellChunks == 16 && s.parcelChunks == 2, "store geometry " + s.parcelChunks + "/" + s.cellChunks + ", not the test's 2/16");
            check(RegionService.testSamplesOffThread() == offThread0,
                (RegionService.testSamplesOffThread() - offThread0) + " parcels were estimated off the region thread");
            // a region whose site lies in the test's cells
            for (final RegionRecord r : s.regions())
            {
                final int cx = s.cellOf(r.genX);
                final int cz = s.cellOf(r.genZ);
                if (claimed == null && !r.island && cells.stream().anyMatch(c -> c[0] == cx && c[1] == cz))
                {
                    claimed = r;
                }
            }
            check(claimed != null, "no region site in the four cells (all sea or rough land)");
            town(svc.state(), claimed);
            RegionService.markOwnershipDue(dim);
            note(String.format(Locale.ROOT, "server: 4 cells generated on the region thread (%d regions, %d provinces in the store); town placed in %s (%s)",
                s.regions().size(), s.provinces().size(), claimed.name, claimed.id));
            stage = Stage.WAIT_CLAIM;
        }

        private void town(final WorldState state, final RegionRecord r)
        {
            final Nation n = new Nation();
            n.id = AI_NATION;
            n.name = "Regionfold Test";
            n.leaderName = "Aldo";
            n.government = "monarchy";
            n.gov = new GovState();
            final Settlement t = new Settlement();
            t.id = AI_TOWN;
            t.nation = n.id;
            t.name = "Regionfold";
            t.dimension = dim;
            t.x = (r.genX << 4) + 8;
            t.z = (r.genZ << 4) + 8;
            t.population = 10;
            t.morale = 60;
            t.state = SettlementState.ABSTRACT;
            t.foundedDay = state.day;
            n.settlements.add(t.id);
            n.capital = t.id;
            state.nations.put(n.id, n);
            state.settlements.put(t.id, t);
        }

        private void waitClaim(final NationsService svc)
        {
            if (!AI_TOWN.equals(claimed.settlement))
            {
                return;
            }
            check(claimed.siteX == claimed.genX && claimed.siteZ == claimed.genZ, "the site moved although the town stands on it");
            check("Regionfold".equals(claimed.name), "the region is named " + claimed.name + ", not after its town");
            check(AI_NATION.equals(RegionService.owner(claimed)), "the region's owner is " + RegionService.owner(claimed));
            check(SEEN.stream().anyMatch(e -> claimed.id.equals(e.regionId()) && AI_TOWN.equals(e.settlementId()) && AI_NATION.equals(e.factionId())),
                "no RegionClaimedEvent for " + claimed.id);
            layer(svc);
            founding(svc);
            // save and read back
            final RegionStore live = store();
            final RegionSavedData saved = RegionSavedData.get(level);
            final CompoundTag tag = saved.save(new CompoundTag(), level.registryAccess());
            final RegionStore back = RegionSavedData.load(tag, level.registryAccess()).attach(1, 1, dim);
            same(live, back, true, "saved and read back");
            // a fresh session: a new generator over a new random state
            final Vanilla v = Vanilla.of(level);
            final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
            final RegionGenerator gen = new RegionGenerator(params, rules, RegionGenDef.profiles(content.regionGen.values()),
                RegionGenDef.names(content.regionGen.values()), RegionService.seed(level.getSeed(), dim), v.sampler(level, content, params));
            fresh = new RegionWorker();
            for (final long[] c : cells)
            {
                check(fresh.submit(dim, gen, (int) c[0], (int) c[1]), "the fresh region thread refused a cell");
            }
            note("server: region claimed by its town, event posted; the save reads back equal; generating again in a fresh session");
            stage = Stage.FRESH;
        }

        /**
         * Part 2 (design 1.3, 14.2): what the map layer would send for the claimed region's block to a viewer who met
         * nobody: every chunk in its region as in the store; the town's faction not named as owner; no settlement name;
         * names only for explored regions, and every unclaimed region named in visibility "everything".
         */
        private void layer(final NationsService svc)
        {
            final RegionStore live = store();
            final int bx = RegionLayer.blockOf(claimed.genX);
            final int bz = RegionLayer.blockOf(claimed.genZ);
            final String viewer = "00000000-0000-0000-0000-00000000c0de";
            final RegionLayer.Block hidden = RegionService.sync().preview(svc, viewer, dim, bx, bz, new ExploredSet());
            check(hidden != null, "no map layer block at the claimed region's block " + bx + "," + bz);
            for (int i = 0; i < RegionLayer.CELLS; i++)
            {
                final int cx = (bx << RegionLayer.SHIFT) + (i & (RegionLayer.SIDE - 1));
                final int cz = (bz << RegionLayer.SHIFT) + (i >> RegionLayer.SHIFT);
                final RegionRecord r = live.regionAt(cx, cz);
                final int v = hidden.cells()[i];
                check(r == null ? v == 0 : v > 0 && hidden.entries().get(v - 1).key() == live.indexOf(r.id),
                    "map layer chunk " + cx + "," + cz + " is not in region " + (r == null ? "none" : r.id));
            }
            final int key = live.indexOf(claimed.id);
            final RegionLayer.Entry e = hidden.entries().stream().filter(x -> x.key() == key).findFirst().orElse(null);
            check(e != null, "the claimed region is not in its own block");
            check(e.owner().isEmpty(), "a faction the viewer never met reached the client as owner");
            check(e.settled() && e.name().isEmpty(), "the settled region's name (its town's) was sent");
            check(hidden.entries().stream().allMatch(x -> x.name().isEmpty() && x.provinceName().isEmpty()), "names sent for unexplored regions");
            final ExploredSet near = new ExploredSet();
            near.mark(claimed.genX, claimed.genZ);
            final RegionLayer.Block seen = RegionService.sync().preview(svc, viewer, dim, bx, bz, near);
            final RegionLayer.Entry se = seen.entries().stream().filter(x -> x.key() == key).findFirst().orElseThrow();
            check(claimed.province == null || !se.provinceName().isEmpty(), "explored: the province's name was not sent");
            check(se.name().isEmpty(), "explored: the settled region's name was sent");
            final RegionLayer.Block all = RegionService.sync().preview(svc, viewer, dim, bx, bz, null);
            check(all.entries().stream().allMatch(x -> x.settled() || !x.name().isEmpty()), "visibility everything: an unclaimed region has no name");
            note(String.format(Locale.ROOT, "server: map layer block %d,%d: %d regions, %d bytes coded; owner hidden, names only where explored",
                bx, bz, all.entries().size(), RegionLayer.encode(all).length));
        }

        /**
         * Phase 2 part 1 (design 1.6, D-V17): the founding rules read the live store through the server's hook. The town's
         * region is settled; a region next to it is open to its faction; a region further off is not, but is open to a
         * faction with nothing here yet; the expansion border no longer limits outposts in the town's region.
         */
        private void founding(final NationsService svc)
        {
            final RegionStore live = store();
            final WorldState state = svc.state();
            check(RegionRules.active(), "the region service did not hand its stores to the founding rules");
            final Settlement t = state.settlement(AI_TOWN);
            final RegionRules.Verdict here = RegionRules.settlement(state, null, dim, t.x, t.z, null);
            check(here != null && here.reason() == RegionRules.Reason.SETTLED && AI_TOWN.equals(here.holder().id),
                "the town's own region is not settled for a newcomer: " + (here == null ? "null" : here.reason()));
            check(RegionRules.replacesBorder(dim, t.x, t.z), "the regions do not replace the expansion border in the town's region");
            // which regions border the town's depends on the world's seed; the pure RegionRulesTest checks the rule on fixed cells
            final Set<String> next = live.neighbours(claimed.id);
            int adjacent = 0;
            int far = 0;
            for (final RegionRecord r : live.regions())
            {
                final int[] at = chunkIn(live, r);
                if (at == null || r == claimed)
                {
                    continue;
                }
                final RegionRules.Verdict v = RegionRules.settlement(state, AI_NATION, dim, (at[0] << 4) + 8, (at[1] << 4) + 8, null);
                check(v != null && v.decides() && v.region() == r, "region " + r.id + " is not found at its own chunk");
                if (next.contains(r.id))
                {
                    check(v.reason() == RegionRules.Reason.ADJACENT, "neighbour " + r.id + " is " + v.reason() + ", not ADJACENT");
                    adjacent++;
                }
                else
                {
                    check(v.reason() == RegionRules.Reason.NOT_ADJACENT, "region " + r.id + " is " + v.reason() + ", not NOT_ADJACENT");
                    final RegionRules.Verdict other = RegionRules.settlement(state, "cnr_region_nobody", dim, (at[0] << 4) + 8, (at[1] << 4) + 8,
                        null);
                    check(other.reason() == RegionRules.Reason.FIRST, "a faction with nothing here is refused region " + r.id);
                    far++;
                }
            }
            check(adjacent == next.stream().filter(id -> chunkIn(live, live.region(id)) != null).count(), "a neighbour region was not checked");
            note(String.format(Locale.ROOT, "server: founding rules: town's region settled; %d neighbour regions open to its faction, %d others "
                + "closed to it and open to a newcomer", adjacent, far));
        }

        /** A chunk of the region in the generated cells, or null. */
        private int[] chunkIn(final RegionStore live, final RegionRecord r)
        {
            final int idx = live.indexOf(r.id);
            final int cp = live.cellParcels();
            for (final long[] c : cells)
            {
                final int[] parcels = live.cellParcels((int) c[0], (int) c[1]);
                for (int i = 0; parcels != null && i < parcels.length; i++)
                {
                    if (parcels[i] == idx)
                    {
                        return new int[] {((int) c[0] * cp + i % cp) * live.parcelChunks, ((int) c[1] * cp + i / cp) * live.parcelChunks};
                    }
                }
            }
            return null;
        }

        private void fresh()
        {
            fresh.drain(4, x -> {
                check(!x.failed(), "cell " + x.cellX() + "," + x.cellZ() + " failed in the fresh session");
                again.put(RegionGenerator.cellKey(x.cellX(), x.cellZ()), x.result());
            });
            if (again.size() < 4)
            {
                return;
            }
            final RegionStore live = store();
            final RegionStore other = new RegionStore(live.parcelChunks, live.cellChunks);
            final List<String> climates = RegionSampling.climateIds(content);
            // the same order as the live store got them does not matter: compare by id
            for (final long[] c : cells)
            {
                other.apply(again.get(RegionGenerator.cellKey((int) c[0], (int) c[1])), i -> i >= 0 && i < climates.size() ? climates.get(i) : "");
            }
            same(only(live, cells), other, false, "a fresh session");
            fresh.close();
            final WorldState state = NationsService.of(level.getServer()).state();
            state.settlements.remove(AI_TOWN);
            state.nations.remove(AI_NATION);
            RegionService.markOwnershipDue(dim);
            note("server: a fresh session made the same cells, regions and provinces; town removed");
            stage = Stage.WAIT_FREE;
        }

        /** The live store's view of just these cells (the live store may hold cells of nothing else in this test). */
        private RegionStore only(final RegionStore live, final List<long[]> want)
        {
            check(live.cellCount() == want.size(), "the live store holds " + live.cellCount() + " cells, not " + want.size());
            return live;
        }

        private void waitFree(final NationsService svc)
        {
            if (claimed.settlement != null)
            {
                return;
            }
            check(claimed.name.equals(claimed.neutralName), "the region kept the town's name " + claimed.name);
            check(SEEN.stream().anyMatch(e -> claimed.id.equals(e.regionId()) && e.settlementId() == null && AI_TOWN.equals(e.previousSettlementId())),
                "no RegionClaimedEvent for the town's loss");
            note(String.format(Locale.ROOT, "server: the region is neutral again; worst overhaul tick %.3f ms over %d ticks with work (limit %.3f ms)",
                RegionService.perf().worstTickNanos() / 1e6, RegionService.perf().ticks(), TICK_LIMIT_NANOS * factor / 1e6));
            stage = Stage.DONE;
            release();
            note("PASSED server");
        }

        @Override
        void release()
        {
            if (fresh != null)
            {
                fresh.close();
            }
            RegionService.testSource = null;
            RegionService.forget(dim);
            final WorldState state = NationsService.of(level.getServer()).state();
            state.settlements.remove(AI_TOWN);
            state.nations.remove(AI_NATION);
            super.release();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 12000, batch = "colonynations_regions_server")
    public static void regionGenerationRunsOffTheMainThreadAndIsIdenticalAcrossReloads(final GameTestHelper helper)
    {
        final Server sc = new Server(helper.getLevel());
        NationsGameTests.drive(sc);
        sc.succeed(helper);
    }
}
