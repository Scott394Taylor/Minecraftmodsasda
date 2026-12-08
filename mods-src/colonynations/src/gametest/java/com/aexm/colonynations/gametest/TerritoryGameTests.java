package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.INationsApi;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.ChunkOwnerChangedEvent;
import com.aexm.colonynations.api.event.TerritoryChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.TerrainWorker;
import com.aexm.colonynations.core.TerritoryService;
import com.aexm.colonynations.core.TerritorySync;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.territory.Adjacency;
import com.aexm.colonynations.territory.ExploredSet;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.RegionCodec;
import com.aexm.colonynations.territory.SyncPlanner;
import com.aexm.colonynations.territory.TerritoryCodec;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.aexm.colonynations.territory.TerrainCache;
import com.aexm.colonynations.territory.TerrainRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Factions module 03 (Territory and Borders), Phase 1 in-game test (docs/territory/roadmap.md, Phase 1 exit criteria;
 * spec 03 deliverable 6). Two real MineColonies colonies, owned by two {@link QuietPlayer}s and so in two factions,
 * stand 24 chunks apart, and an abstract AI town (no blocks, nothing loaded) stands 50 chunks east of the second. The
 * territory engine is run slice by slice with the configured tick budget until it is idle, then:
 * <ol>
 *   <li><b>Claims inside</b>: every chunk MineColonies says a colony claims (and that is loaded) is held by that
 *       colony's faction, and so is the town hall chunk.</li>
 *   <li><b>Borders</b>: the land near each colony is its own faction's; both factions hold land; the API answers.</li>
 *   <li><b>No chunk loaded or generated</b>: after every slice, no chunk the engine estimated from the generator
 *       (farther than {@value #FAR} chunks from a force-loaded one, which covers the whole footprint of the abstract
 *       town) has a chunk holder at any status. Force-loaded chunks give their neighbours chunk holders at lower
 *       statuses for some distance, which is why the colonies' own footprints are not checked.</li>
 *   <li><b>Events and save</b>: owner-change and territory-change events were posted for both factions, and the save
 *       format gives back the same owners.</li>
 *   <li><b>Tick cost</b>: slice times are logged (the 95th percentile must stay under 2 ms with the 500 us budget, on the
 *       reference runner; {@link RunnerSpeed} stretches the limit on a slower one).</li>
 *   <li><b>Sync</b> (Phases 2 and 3): what a viewer who met one faction is sent, in modes known and explored.</li>
 *   <li><b>Adjacency</b> (Phase 4): border and contested counts kept region by region equal a full count and a count
 *       by hand; API, capital cost distance, caravan risk and the player border event hook.</li>
 *   <li><b>Real generator</b> (Phase 5): the cost of one estimated sample ({@link TerritoryService#estimate}, the
 *       server's own path) against the vanilla overworld noise generator, since this world is superflat.</li>
 * </ol>
 * The mountain ridge, ocean strait, river snap and hysteresis cases need terrain the superflat GameTest world does not
 * have; they run as unit tests on synthetic worlds (TerritoryTest). Lines starting with
 * {@code [colonynations-test] territory} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerritoryGameTests
{
    private static final int X = 200_000;
    private static final int Z = 12_000;
    /** Blocks between the two colonies (24 chunks). */
    private static final int GAP = 384;
    /** Blocks from the second colony to the abstract AI town (50 chunks). */
    private static final int AI_GAP = 800;
    /**
     * Chunks from a force-loaded chunk within which chunk holders may exist because of the force ticket (vanilla gives
     * neighbours lower generation statuses out to roughly 11 to 13 chunks; 20 leaves room).
     */
    private static final int FAR = 20;
    private static final String AI_NATION = "cn_territory_test";
    private static final String AI_TOWN = "cn_territory_test_town";
    /** Wall time of slices per server tick while the test drives the engine. */
    private static final long TICK_WORK_NANOS = 40_000_000L;

    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private TerritoryGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(ChunkOwnerChangedEvent.class, e -> {
            if (e.chunkX() >= (X >> 4) - 40 && e.chunkX() <= ((X + GAP + AI_GAP) >> 4) + 40)
            {
                SEEN.add("owner:" + e.to());
            }
        });
        NeoForge.EVENT_BUS.addListener(TerritoryChangedEvent.class, e -> SEEN.add("region:" + e.regionX() + "," + e.regionZ()));
    }

    private enum Stage
    {
        SETUP,
        RUN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final String dim;
        final List<long[]> forced = new ArrayList<>();
        final List<IColony> made = new ArrayList<>();
        final List<Long> slices = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        IColony a;
        IColony b;
        String fa;
        String fb;
        WorldState state;
        int ticks;
        int estimatedChecked;

        Scenario(final ServerLevel level)
        {
            this.level = level;
            this.dim = level.dimension().location().toString();
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] territory: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        void fail(final String why)
        {
            failure = why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            release();
        }

        @Override
        public void run()
        {
            try
            {
                final NationsService svc = NationsService.of(level.getServer());
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case RUN -> drive(svc);
                    default -> {
                    }
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] territory threw", e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private IColony colony(final NationsService svc, final ServerPlayer owner, final int x, final String name)
        {
            forceLoad(x, Z, 2);
            final IColony c = IColonyManager.getInstance().createColony(level, new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z), owner, name,
                "Caledonia");
            check(c != null, "colony " + name + " was not created");
            made.add(c);
            c.getPackageManager().removeImportantColonyPlayer(owner);
            c.getPackageManager().removeCloseSubscriber(owner);
            MineColoniesHooks.registerPlayerColony(svc, c);
            return c;
        }

        private Settlement settlement(final WorldState state, final IColony c)
        {
            final Settlement s = PlayerNations.find(state, dim, c.getID());
            check(s != null, "no settlement for colony " + c.getName());
            return s;
        }

        /** An AI faction with one abstract town far from every loaded chunk (the FactionNetworkGameTests pattern). */
        private void abstractTown(final WorldState state)
        {
            final Nation n = new Nation();
            n.id = AI_NATION;
            n.name = "Farholt Test";
            n.leaderName = "Konrad";
            n.government = "monarchy";
            n.gov = new GovState();
            final Settlement s = new Settlement();
            s.id = AI_TOWN;
            s.nation = n.id;
            s.name = "Farholt";
            s.dimension = dim;
            s.x = X + GAP + AI_GAP;
            s.z = Z;
            s.population = 10;
            s.morale = 60;
            s.state = SettlementState.ABSTRACT;
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(n.id, n);
            state.settlements.put(s.id, s);
        }

        private void setup(final NationsService svc)
        {
            check(NationsConfig.territory(), "the Territory module (territory.enabled) is off");
            listen();
            SEEN.clear();
            state = svc.state();
            a = colony(svc, QuietPlayer.create(level, "CNMarchA"), X, "Westmarch");
            b = colony(svc, QuietPlayer.create(level, "CNMarchB"), X + GAP, "Eastmarch");
            fa = settlement(state, a).nation;
            fb = settlement(state, b).nation;
            check(fa != null && fb != null && !fa.equals(fb), "the two colonies are not in two factions: " + fa + ", " + fb);
            abstractTown(state);
            svc.territory().refreshNow();
            check(svc.territory().dim(dim) != null, "no territory engine for " + dim);
            note("colonies " + a.getName() + " (" + fa + ") and " + b.getName() + " (" + fb + ") stand " + (GAP >> 4) + " chunks apart");
            stage = Stage.RUN;
        }

        private void drive(final NationsService svc)
        {
            final TerritoryService ts = svc.territory();
            final TerritoryEngine engine = ts.dim(dim).engine;
            final long budget = NationsConfig.TERRITORY_BUDGET_MICROS.get() * 1000L;
            final long end = System.nanoTime() + TICK_WORK_NANOS;
            while (!engine.idle() && System.nanoTime() < end)
            {
                slices.add(ts.stepOnce(dim, budget));
            }
            ticks++;
            noChunkMade(engine);
            if (engine.idle())
            {
                verify(svc, engine);
                stage = Stage.DONE;
                release();
                note("PASSED");
            }
            else
            {
                check(ticks < 1500, "the engine was not idle after " + ticks + " ticks (" + engine.queued() + " fields queued)");
            }
        }

        /** No chunk the engine estimated, far from the force-loaded ones, has a chunk holder at any status. */
        private void noChunkMade(final TerritoryEngine engine)
        {
            final int ax = X >> 4;
            final int cx = (X + GAP + AI_GAP) >> 4;
            final int cz = Z >> 4;
            for (int x = ax - 30; x <= cx + 30; x++)
            {
                for (int z = cz - 30; z <= cz + 30; z++)
                {
                    if (!engine.terrain.sampled(x, z) || engine.terrain.real(x, z) || nearForced(x, z))
                    {
                        continue;
                    }
                    check(level.getChunk(x, z, ChunkStatus.EMPTY, false) == null,
                        "chunk " + x + "," + z + " has a chunk holder after the engine estimated it (slice " + slices.size() + ")");
                    estimatedChecked++;
                }
            }
        }

        private boolean nearForced(final int x, final int z)
        {
            for (final long[] f : forced)
            {
                if (Math.max(Math.abs(x - f[0]), Math.abs(z - f[1])) <= FAR)
                {
                    return true;
                }
            }
            return false;
        }

        private void verify(final NationsService svc, final TerritoryEngine engine)
        {
            final INationsApi api = NationsApi.get().orElseThrow();
            final int cz = Z >> 4;
            final int ax = X >> 4;
            final int bx = (X + GAP) >> 4;

            // 1. Claims inside.
            int claimsA = 0;
            int claimsB = 0;
            for (final long rk : engine.claims.regionKeys())
            {
                final int[] cells = engine.claims.region(rk);
                for (int i = 0; i < cells.length; i++)
                {
                    if (cells[i] != a.getID() && cells[i] != b.getID())
                    {
                        continue;
                    }
                    final int x = Grid.cellX(Grid.x(rk), i);
                    final int z = Grid.cellZ(Grid.z(rk), i);
                    final String want = cells[i] == a.getID() ? fa : fb;
                    check(want.equals(engine.map.ownerAt(x, z)), "claimed chunk " + x + "," + z + " of colony " + cells[i] + " is held by "
                        + engine.map.ownerAt(x, z) + ", not " + want);
                    if (cells[i] == a.getID())
                    {
                        claimsA++;
                    }
                    else
                    {
                        claimsB++;
                    }
                }
            }
            check(claimsA > 0 && claimsB > 0, "no claims recorded: " + claimsA + " / " + claimsB);
            check(fa.equals(api.territoryOwner(dim, ax, cz).orElse(null)) && fb.equals(api.territoryOwner(dim, bx, cz).orElse(null)),
                "town hall chunks are held by " + api.territoryOwner(dim, ax, cz) + " / " + api.territoryOwner(dim, bx, cz));
            note("claimed chunks inside their own territory: " + claimsA + " of " + a.getName() + ", " + claimsB + " of " + b.getName());

            // 2. Borders.
            check(fa.equals(engine.map.ownerAt(ax + 6, cz)) && fb.equals(engine.map.ownerAt(bx - 6, cz)),
                "near land: " + engine.map.ownerAt(ax + 6, cz) + " / " + engine.map.ownerAt(bx - 6, cz));
            final int sizeA = api.territorySize(fa, dim);
            final int sizeB = api.territorySize(fb, dim);
            check(sizeA > claimsA && sizeB > claimsB, "territory sizes " + sizeA + " / " + sizeB);
            int border = -1;
            for (int x = ax; x <= bx; x++)
            {
                if (!fa.equals(engine.map.ownerAt(x, cz)))
                {
                    border = x - ax;
                    break;
                }
            }
            note("territory " + sizeA + " and " + sizeB + " chunks; on the line between the town halls " + fa + " holds the first "
                + border + " chunks; " + engine.map.contestedCount() + " contested chunks in the dimension");

            // 3. No chunk loaded or generated (checked after every slice).
            final int tx = (X + GAP + AI_GAP) >> 4;
            check(AI_NATION.equals(engine.map.ownerAt(tx, cz)) && AI_NATION.equals(engine.map.ownerAt(tx - 6, cz)),
                "the abstract town's land is held by " + engine.map.ownerAt(tx, cz));
            final int aiSize = api.territorySize(AI_NATION, dim);
            check(estimatedChecked >= aiSize && aiSize > 100, "only " + estimatedChecked + " chunk checks for an abstract territory of " + aiSize);
            note("abstract town holds " + aiSize + " chunks; chunk holders checked after every slice: " + estimatedChecked
                + " checks, none found; " + engine.terrain.sampledCount()
                + " chunks sampled, " + engine.terrain.realCount() + " from loaded chunks");

            // 4. Events and save.
            check(SEEN.contains("owner:" + fa) && SEEN.contains("owner:" + fb) && SEEN.contains("owner:" + AI_NATION),
                "owner-change events: " + SEEN.size());
            check(SEEN.stream().anyMatch(s -> s.startsWith("region:")), "no TerritoryChangedEvent");
            try
            {
                final byte[] data = TerritoryCodec.write(engine);
                final TerritoryEngine copy = new TerritoryEngine(engine.rules(), engine.params());
                TerritoryCodec.read(copy, data);
                for (int x = ax - 20; x <= tx + 20; x++)
                {
                    for (int z = cz - 20; z <= cz + 20; z++)
                    {
                        final String o = engine.map.ownerAt(x, z);
                        check(o == null ? copy.map.ownerAt(x, z) == null : o.equals(copy.map.ownerAt(x, z)), "save changed the owner of " + x + ","
                            + z);
                        check(engine.claims.get(x, z) == copy.claims.get(x, z), "save changed the claim of " + x + "," + z);
                    }
                }
                note("save: " + data.length + " bytes for " + engine.terrain.sampledCount() + " sampled chunks; owners and claims come back the same");
            }
            catch (final java.io.IOException e)
            {
                throw new IllegalStateException("save round trip failed: " + e);
            }

            // 5. Tick cost.
            final List<Long> sorted = new ArrayList<>(slices);
            Collections.sort(sorted);
            final long p95 = sorted.get(Math.min(sorted.size() - 1, (int) Math.floor(sorted.size() * 0.95)));
            final long max = sorted.get(sorted.size() - 1);
            final double perSample = engine.sampledTotal() == 0 ? 0 : engine.sampleNanos() / 1000.0 / engine.sampledTotal();
            note(String.format(Locale.ROOT, "%d slices over %d ticks with a %d us budget: 95th percentile %.0f us, max %.0f us; "
                    + "%d fields, %d evaluations; mean sample %.1f us (superflat generator)", slices.size(), ticks,
                NationsConfig.TERRITORY_BUDGET_MICROS.get(), p95 / 1000.0, max / 1000.0, engine.fieldRuns(), engine.evaluations(), perSample));
            // Slices that did work, logged only: when the engine waits for the terrain thread most slices return at once
            // (74,877 slices with a 95th percentile of 1 us in CI job 146278212438), which dilutes the percentile above.
            final List<Long> working = new ArrayList<>();
            for (final long t : sorted)
            {
                if (t >= 50_000L)
                {
                    working.add(t);
                }
            }
            final long workingP95 = working.isEmpty() ? 0 : working.get(Math.min(working.size() - 1, (int) Math.floor(working.size() * 0.95)));
            note(String.format(Locale.ROOT, "%d slices of 50 us or more: 95th percentile %.0f us (logged, not asserted)", working.size(),
                workingP95 / 1000.0));
            // The limit is 2 ms on the reference runner, stretched on a slower one (RunnerSpeed).
            final double speed = RunnerSpeed.micros();
            final double limit = 2_000_000L * RunnerSpeed.factor(speed);
            note(RunnerSpeed.describe(speed));
            check(p95 < limit, String.format(Locale.ROOT, "95th percentile slice %d us is over %.0f us", p95 / 1000, limit / 1000));

            // 6. Sync to clients (Phase 2): a viewer who has met only Westmarch's faction is sent only its land.
            sync(svc, engine, ax, tx, cz);

            // 7. Border adjacency (Phase 4).
            adjacency(svc, engine, ax, tx, cz);

            // 8. Cost of the real (non-flat) generator (Phase 5).
            realGenerator(engine);
        }

        /**
         * Phase 5 (docs/territory/design.md section 11.4): times {@link TerritoryService#estimate}, the path the server
         * takes for every chunk that is not loaded, against the vanilla overworld noise generator and biome source built
         * from this server's registries and seed (the GameTest world itself is superflat). 64 chunks warm the JIT, then
         * 400 chunks on a 20 x 20 grid 5 chunks apart are timed one by one. Nothing here touches the level's chunks: the
         * check after the run looks for a chunk holder at every timed position. The pack's Terralith replaces the
         * overworld's terrain and biomes, so its cost differs (R-T23).
         */
        private void realGenerator(final TerritoryEngine engine)
        {
            final RegistryAccess reg = level.registryAccess();
            final Holder<NoiseGeneratorSettings> settings = reg.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
            final MultiNoiseBiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(
                reg.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
            final NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomes, settings);
            // the same call vanilla's ChunkMap makes for a noise generator's random state
            final RandomState random = RandomState.create(settings.value(), reg.lookupOrThrow(Registries.NOISE), level.getSeed());
            final TerrainRules rules = engine.rules();
            final TerrainCache cache = new TerrainCache();
            final int x0 = 4000;
            final int z0 = -4000;
            for (int i = 0; i < 64; i++)
            {
                TerritoryService.estimate(generator, random, level, x0 - 200 + i * 3, z0 - 200, cache, rules);
            }
            final List<Long> times = new ArrayList<>();
            int low = Integer.MAX_VALUE;
            int high = Integer.MIN_VALUE;
            final java.util.Set<Integer> kinds = new java.util.TreeSet<>();
            for (int i = 0; i < 20; i++)
            {
                for (int j = 0; j < 20; j++)
                {
                    final int cx = x0 + i * 5;
                    final int cz = z0 + j * 5;
                    final long t0 = System.nanoTime();
                    TerritoryService.estimate(generator, random, level, cx, cz, cache, rules);
                    times.add(System.nanoTime() - t0);
                    check(cache.sampled(cx, cz) && !cache.real(cx, cz), "chunk " + cx + "," + cz + " was not estimated");
                    final int h = cache.height(cx, cz);
                    check(h >= level.getMinBuildHeight() && h <= level.getMaxBuildHeight(), "planned surface " + h + " at " + cx + "," + cz);
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                    kinds.add(cache.rule(cx, cz));
                }
            }
            for (int i = 0; i < 20; i++)
            {
                for (int j = 0; j < 20; j++)
                {
                    check(level.getChunk(x0 + i * 5, z0 + j * 5, ChunkStatus.EMPTY, false) == null,
                        "chunk " + (x0 + i * 5) + "," + (z0 + j * 5) + " has a chunk holder after it was estimated");
                }
            }
            final List<Long> sorted = new ArrayList<>(times);
            Collections.sort(sorted);
            final double mean = sorted.stream().mapToLong(Long::longValue).sum() / 1000.0 / sorted.size();
            final java.util.List<String> names = new ArrayList<>();
            for (final int k : kinds)
            {
                names.add(rules.rule(k).id);
            }
            note(String.format(Locale.ROOT, "real generator: %d estimated chunks of the vanilla overworld (seed %d): mean %.1f us, median %.1f us, "
                    + "95th percentile %.1f us, max %.1f us a chunk (%.1f chunks per 500 us slice); planned surface %d to %d; terrain rules %s",
                sorted.size(), level.getSeed(), mean, sorted.get(sorted.size() / 2) / 1000.0, sorted.get((int) Math.floor(sorted.size() * 0.95)) / 1000.0,
                sorted.get(sorted.size() - 1) / 1000.0, 500.0 / Math.max(0.001, mean), low, high, names));
            terrainThread(generator, random, rules, cache, x0, z0);
        }

        /**
         * Territory 5.1 (docs/territory/design.md section 11.8). First the three calls of one estimate are timed apart
         * (100 chunks). Then the 400 chunks timed above go to a {@link TerrainWorker} while this (server) thread
         * estimates the 100 chunks again at the same time, both on the same generator and random state; every answer
         * of the thread must equal the server thread's estimate of the same chunk, and the server thread's cost is only
         * the drain. Evidence that the vanilla generator accepts these calls from two threads at once, not proof.
         */
        private void terrainThread(final NoiseBasedChunkGenerator generator, final RandomState random, final TerrainRules rules,
                                   final TerrainCache cache, final int x0, final int z0)
        {
            final int bx = x0 + 300;
            long surfaceNs = 0;
            long floorNs = 0;
            long biomeNs = 0;
            final int[] surfaces = new int[100];
            final int[] floors = new int[100];
            for (int i = 0; i < 100; i++)
            {
                final int x = ((bx + (i % 10) * 5) << 4) + 8;
                final int z = ((z0 + (i / 10) * 5) << 4) + 8;
                final long t0 = System.nanoTime();
                surfaces[i] = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random);
                final long t1 = System.nanoTime();
                floors[i] = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                final long t2 = System.nanoTime();
                TerrainProbe.biomeTags(generator.getBiomeSource(), random, x, surfaces[i], z);
                biomeNs += System.nanoTime() - t2;
                surfaceNs += t1 - t0;
                floorNs += t2 - t1;
            }
            note(String.format(Locale.ROOT, "real generator, one estimate in parts (100 chunks): planned surface %.1f us, ocean floor %.1f us, "
                + "biome tags %.1f us", surfaceNs / 1000.0 / 100, floorNs / 1000.0 / 100, biomeNs / 1000.0 / 100));

            final TerrainWorker worker = new TerrainWorker();
            try
            {
                final long start = System.nanoTime();
                for (int i = 0; i < 20; i++)
                {
                    for (int j = 0; j < 20; j++)
                    {
                        check(worker.submit("test", generator, random, level, x0 + i * 5, z0 + j * 5), "the terrain thread refused a chunk");
                    }
                }
                int sameHere = 0;
                for (int i = 0; i < 100; i++)
                {
                    final int x = ((bx + (i % 10) * 5) << 4) + 8;
                    final int z = ((z0 + (i / 10) * 5) << 4) + 8;
                    if (generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random) == surfaces[i]
                        && generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random) == floors[i])
                    {
                        sameHere++;
                    }
                }
                final int[] got = {0};
                final int[] differ = {0};
                final int[] failed = {0};
                long drainNs = 0;
                final long end = System.nanoTime() + 60_000_000_000L;
                while (got[0] < 400 && System.nanoTime() < end)
                {
                    final long d0 = System.nanoTime();
                    worker.drain(r -> {
                        got[0]++;
                        if (r.failed())
                        {
                            failed[0]++;
                            return;
                        }
                        final int rule = rules.classify(r.tags(), r.surface(), Math.min(r.surface(), r.floor()));
                        if (rule != cache.rule(r.chunkX(), r.chunkZ()) || r.surface() != cache.height(r.chunkX(), r.chunkZ()))
                        {
                            differ[0]++;
                        }
                    });
                    drainNs += System.nanoTime() - d0;
                    if (got[0] < 400)
                    {
                        try
                        {
                            Thread.sleep(2);
                        }
                        catch (final InterruptedException e)
                        {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
                final long wall = System.nanoTime() - start;
                note(String.format(Locale.ROOT, "terrain thread: %d of 400 chunks back in %.0f ms (%.1f ms a chunk on the thread); the server thread "
                        + "spent %.0f us draining them (%.2f us a chunk) and meanwhile estimated 100 chunks itself (%d of 100 the same as before); "
                        + "%d answers differ from the server thread's estimates, %d failed",
                    got[0], wall / 1e6, worker.count() == 0 ? 0 : worker.nanos() / 1e6 / worker.count(), drainNs / 1000.0,
                    drainNs / 1000.0 / Math.max(1, got[0]), sameHere, differ[0], failed[0]));
                check(got[0] == 400, "the terrain thread answered " + got[0] + " of 400 chunks in 60 s");
                check(failed[0] == 0 && worker.errors() == 0, failed[0] + " chunks failed on the terrain thread");
                check(differ[0] == 0, differ[0] + " answers of the terrain thread differ from the server thread's estimates");
                check(sameHere == 100, "the server thread's own estimates changed while the terrain thread ran: " + sameHere + " of 100 the same");
            }
            finally
            {
                worker.close();
            }
        }

        /**
         * Phase 4 (docs/territory/design.md section 10): the counts kept region by region as the engine changed the map
         * equal a count of the whole map and a count by hand; the API answers; the capital cost distance is found
         * without loading a chunk; caravans between the neighbours are safer; contested land makes the player's border
         * event possible.
         */
        private void adjacency(final NationsService svc, final TerritoryEngine engine, final int ax, final int tx, final int cz)
        {
            final TerritoryService.Dim d = svc.territory().dim(dim);
            final Adjacency fresh = new Adjacency();
            fresh.rebuild(engine.map);
            for (final String[] p : new String[][] {{fa, fb}, {fb, AI_NATION}, {fa, AI_NATION}})
            {
                // the emerald count (Emerald Economy 4b part 4) follows the economy's biome samples, so only the territory's own three counts
                final Adjacency.Counts k = d.adjacency.between(engine.map, p[0], p[1]);
                final Adjacency.Counts kept = new Adjacency.Counts(k.border(), k.aContested(), k.bContested());
                check(kept.equals(fresh.between(engine.map, p[0], p[1])), "adjacency " + p[0] + "/" + p[1] + " kept by changed regions " + kept
                    + " differs from a full count " + fresh.between(engine.map, p[0], p[1]));
            }
            int edges = 0;
            int contestedAB = 0;
            for (int x = ax - 40; x <= tx + 40; x++)
            {
                for (int z = cz - 40; z <= cz + 40; z++)
                {
                    final String o = engine.map.ownerAt(x, z);
                    if (o == null)
                    {
                        continue;
                    }
                    for (final String n : new String[] {engine.map.ownerAt(x + 1, z), engine.map.ownerAt(x, z + 1)})
                    {
                        if (n != null && (o.equals(fa) && n.equals(fb) || o.equals(fb) && n.equals(fa)))
                        {
                            edges++;
                        }
                    }
                    final String r = engine.map.runnerUpAt(x, z);
                    if (engine.map.contested(x, z) && r != null && (o.equals(fa) && r.equals(fb) || o.equals(fb) && r.equals(fa)))
                    {
                        contestedAB++;
                    }
                }
            }
            final Adjacency.Counts ab = d.adjacency.between(engine.map, fa, fb);
            check(edges > 0 && ab.border() == edges, "shared border of the two colonies' factions: " + ab.border() + " edges counted, " + edges + " by hand");
            check(ab.contested() == contestedAB, "contested between them: " + ab.contested() + " counted, " + contestedAB + " by hand");
            check(!fresh.between(engine.map, fb, AI_NATION).any(), "the abstract town 50 chunks away touches " + fb + ": "
                + fresh.between(engine.map, fb, AI_NATION));

            final INationsApi api = NationsApi.get().orElseThrow();
            svc.territory().adjacency().capitalDistancesNow();
            final INationsApi.Adjacency view = api.territoryAdjacency(fa, fb).orElseThrow();
            check(view.border() == ab.border() && view.contestedOfA() == ab.aContested() && view.contestedOfB() == ab.bContested(),
                "API adjacency " + view + " is not the counts " + ab);
            final double minCost = engine.rules().minCost();
            check(!Double.isInfinite(view.capitalDistance()) && view.capitalDistance() >= 24 * minCost - 1e-6,
                "capital cost distance between colonies 24 chunks apart: " + view.capitalDistance() + " (least chunk cost " + minCost + ")");
            check(view.proximity() > 0 && view.proximity() <= 1, "proximity " + view.proximity());
            check(api.territoryNeighbours(fa).containsKey(fb) && !api.territoryNeighbours(fb).containsKey(AI_NATION),
                "neighbours of " + fa + ": " + api.territoryNeighbours(fa).keySet() + ", of " + fb + ": " + api.territoryNeighbours(fb).keySet());
            final INationsApi.Adjacency far = api.territoryAdjacency(fb, AI_NATION).orElseThrow();

            final double risk = svc.territory().borderRoute(fa, fb, Caravans.Route.PLAIN).risk();
            check(risk < 1 && svc.territory().borderRoute(fb, AI_NATION, Caravans.Route.PLAIN).risk() == 1,
                "caravan risk between neighbours x" + risk + ", between " + fb + " and the far town x"
                    + svc.territory().borderRoute(fb, AI_NATION, Caravans.Route.PLAIN).risk());
            check(Events.contestedWith.test(fa, fb) == ab.contested() > 0, "player border event hook says " + Events.contestedWith.test(fa, fb)
                + " with " + ab.contested() + " contested chunks");
            final long[] st = svc.territory().adjacency().stats();
            note(String.format(Locale.ROOT, "adjacency: %s/%s share %d chunk edges, %d + %d contested chunks (by hand the same; region-by-region "
                    + "counts equal a full count); capital cost distance %.2f (least chunk cost %.2f), proximity %.3f, caravan risk x%.3f; "
                    + "%s and the far town: border %d, capital distance %.2f, proximity %.3f; %d capital searches in %d us",
                fa, fb, ab.border(), ab.aContested(), ab.bContested(), view.capitalDistance(), minCost, view.proximity(), risk, fb,
                far.border(), far.capitalDistance(), far.proximity(), st[1], st[2]));
        }

        private void sync(final NationsService svc, final TerritoryEngine engine, final int ax, final int tx, final int cz)
        {
            final String viewer = "00000000-0000-4000-8000-00000000c0de";
            final Nation na = state.nation(fa);
            final Nation nb = state.nation(fb);
            try
            {
                Diplomacy.learn(na, viewer, Diplomacy.MET);
                Diplomacy.learn(nb, viewer, Diplomacy.HEARD);
                // Outposts Phase 3c (design 13, roadmap 3c): one outpost each for the met and the unmet faction; only the met
                // faction's reaches the viewer, as a walled-outpost marker.
                outpostA = testOutpost(na, "cnt_outpost_a", 64);
                outpostB = testOutpost(nb, "cnt_outpost_b", -64);
                final TerritorySync.Simulation one = svc.territory().sync().simulate(viewer, dim, ax, cz, 600);
                check(one.palette().equals(List.of(fa)), "a viewer who met only " + fa + " (and heard of " + fb + ") got palette " + one.palette());
                if (outpostA != null && outpostB != null)
                {
                    check(one.markers().stream().anyMatch(m -> m.outpost() && m.faction() == 1 && outpostA.name.equals(m.name())),
                        "the met faction's outpost has no outpost marker: " + one.markers());
                    check(one.markers().stream().noneMatch(m -> outpostB.name.equals(m.name()) || m.faction() != 1),
                        "the payload names the unmet faction's outpost or another faction: " + one.markers());
                    note("sync: outpost markers for a viewer who met 1 of 3 factions: " + one.markers().stream().filter(m -> m.outpost()).count()
                        + " (own outpost of the met faction), none of the unmet faction's");
                }
                final Map<Long, int[]> held = regions(one);
                int shownA = 0;
                for (int x = ax - 40; x <= tx + 40; x++)
                {
                    for (int z = cz - 40; z <= cz + 40; z++)
                    {
                        final int cell = cellOf(held, x, z);
                        check(RegionCodec.challenger(cell) == 0, "chunk " + x + "," + z + " shows a challenger the viewer has not met");
                        if (fa.equals(engine.map.ownerAt(x, z)))
                        {
                            check(RegionCodec.owner(cell) == 1, "chunk " + x + "," + z + " of " + fa + " was not sent");
                            shownA++;
                        }
                        else
                        {
                            check(cell == 0, "chunk " + x + "," + z + " held by " + engine.map.ownerAt(x, z) + " reached a viewer who has not met it");
                        }
                    }
                }
                check(one.lastBusyTick() >= 0 && one.lastBusyTick() < 400, "the sync was still sending at tick " + one.lastBusyTick());
                note(String.format(Locale.ROOT, "sync: viewer who met 1 of 3 factions: palette %d bytes, %d regions, %d chunks shown, %d bytes in all, "
                        + "done after %d ticks, then nothing for %d ticks (steady state 0 B/s; budget %d B/s, burst %d B)", one.paletteBytes(),
                    held.size(), shownA, one.bytes(), one.lastBusyTick() + 1, 600 - one.lastBusyTick() - 1,
                    NationsConfig.TERRITORY_SYNC_BYTES_PER_SECOND.get(), NationsConfig.TERRITORY_SYNC_BURST.get()));

                explored(svc, engine, viewer, ax, tx, cz);

                Diplomacy.learn(nb, viewer, Diplomacy.MET);
                final TerritorySync.Simulation two = svc.territory().sync().simulate(viewer, dim, ax, cz, 600);
                check(two.palette().size() == 2 && two.palette().containsAll(List.of(fa, fb)), "palette after meeting both: " + two.palette());
                if (outpostB != null)
                {
                    final int b2 = two.palette().indexOf(fb) + 1;
                    check(two.markers().stream().anyMatch(m -> m.outpost() && m.faction() == b2 && outpostB.name.equals(m.name()) && m.approx()),
                        "after meeting " + fb + " its outpost is not an approximate outpost marker: " + two.markers());
                }
                final Map<Long, int[]> held2 = regions(two);
                final int ib = two.palette().indexOf(fb) + 1;
                final int bx = (X + GAP) >> 4;
                check(RegionCodec.owner(cellOf(held2, bx, cz)) == ib, "the newly met faction's town hall chunk was not sent");
                int contested = 0;
                for (int x = ax; x <= bx; x++)
                {
                    if (engine.map.contested(x, cz) && RegionCodec.challenger(cellOf(held2, x, cz)) > 0)
                    {
                        contested++;
                    }
                }
                note("sync: after meeting both, " + two.bytes() + " bytes; " + contested + " contested chunks on the line between them show both colours");
            }
            finally
            {
                for (final Nation n : new Nation[] {na, nb})
                {
                    if (n != null)
                    {
                        n.knownBy.remove(viewer);
                        n.insight.remove(viewer);
                    }
                }
                for (final Settlement o : new Settlement[] {outpostA, outpostB})
                {
                    if (o != null)
                    {
                        state.settlements.remove(o.id);
                        state.outposts.remove(o.id);
                        final Nation n = state.nation(o.nation);
                        if (n != null)
                        {
                            n.settlements.remove(o.id);
                        }
                    }
                }
            }
        }

        private Settlement outpostA;
        private Settlement outpostB;

        /** A simulated outpost of {@code n}, {@code dx} blocks east of its capital (Outposts Phase 3c marker check). */
        private Settlement testOutpost(final Nation n, final String id, final int dx)
        {
            final Settlement cap = n == null ? null : state.settlement(n.capital);
            if (cap == null)
            {
                return null;
            }
            final Settlement o = new Settlement();
            o.id = id;
            o.name = n.name + " Test Outpost";
            o.nation = n.id;
            o.dimension = cap.dimension;
            o.x = cap.x + dx;
            o.z = cap.z + 32;
            o.kind = com.aexm.colonynations.outpost.Outposts.KIND;
            o.role = com.aexm.colonynations.outpost.Outposts.ROLE;
            o.tier = com.aexm.colonynations.settlement.SettlementTier.HAMLET;
            o.state = SettlementState.ABSTRACT;
            o.population = 3;
            final com.aexm.colonynations.outpost.OutpostRecord r = new com.aexm.colonynations.outpost.OutpostRecord();
            r.parent = cap.id;
            state.settlements.put(id, o);
            state.outposts.put(id, r);
            n.settlements.add(id);
            return o;
        }

        /**
         * Phase 3, visibility "explored" (spec 03 section 3.3): the same viewer (met only fa) has been near the second
         * colony's town hall only. They are sent only explored chunks; the unmet faction whose land they explored joins
         * their palette; a faction whose land they never came near does not.
         */
        private void explored(final NationsService svc, final TerritoryEngine engine, final String viewer, final int ax, final int tx, final int cz)
        {
            final int bx = (X + GAP) >> 4;
            final ExploredSet explored = new ExploredSet();
            explored.markAround(bx, cz, 3, new ArrayList<>());
            final TerritorySync.Simulation sim = svc.territory().sync().simulate(viewer, dim, bx, cz, 600, TerritorySync.EXPLORED, explored);
            final Map<Long, int[]> held = regions(sim);
            final java.util.Set<String> onExplored = new java.util.HashSet<>(List.of(fa));
            int shown = 0;
            for (int x = ax - 40; x <= tx + 40; x++)
            {
                for (int z = cz - 40; z <= cz + 40; z++)
                {
                    final int cell = cellOf(held, x, z);
                    if (!explored.has(x, z))
                    {
                        check(cell == 0, "mode explored: unexplored chunk " + x + "," + z + " (" + engine.map.ownerAt(x, z) + ") was sent");
                        continue;
                    }
                    final String owner = engine.map.ownerAt(x, z);
                    if (owner != null)
                    {
                        onExplored.add(owner);
                        check(RegionCodec.owner(cell) == sim.palette().indexOf(owner) + 1, "mode explored: explored chunk " + x + "," + z + " of "
                            + owner + " was not sent");
                        shown++;
                    }
                    if (engine.map.contested(x, z) && engine.map.runnerUpAt(x, z) != null)
                    {
                        onExplored.add(engine.map.runnerUpAt(x, z));
                    }
                }
            }
            check(fb.equals(engine.map.ownerAt(bx, cz)), "the second colony's town hall chunk is not " + fb + "'s");
            check(sim.palette().contains(fb), "mode explored: " + fb + ", whose land the viewer explored, is not in the palette " + sim.palette());
            check(onExplored.containsAll(sim.palette()), "mode explored: palette " + sim.palette() + " names a faction the viewer neither met nor "
                + "came near (" + onExplored + ")");
            note("sync, mode explored: viewer near " + fb + "'s town hall only: palette " + sim.palette() + ", " + shown + " of "
                + explored.count() + " explored chunks shown, " + sim.bytes() + " bytes");
        }

        private static Map<Long, int[]> regions(final TerritorySync.Simulation sim)
        {
            final Map<Long, int[]> held = new HashMap<>();
            for (final SyncPlanner.Msg m : sim.messages())
            {
                if (m instanceof SyncPlanner.Palette)
                {
                    held.clear(); // a new palette: the client forgets every region (TerritoryClient.onPalette)
                }
                else if (m instanceof SyncPlanner.Region r)
                {
                    if (r.data().length == 0)
                    {
                        held.remove(Grid.key(r.rx(), r.rz()));
                    }
                    else
                    {
                        held.put(Grid.key(r.rx(), r.rz()), RegionCodec.decode(r.data()));
                    }
                }
            }
            return held;
        }

        private static int cellOf(final Map<Long, int[]> held, final int x, final int z)
        {
            final int[] cells = held.get(Grid.regionKey(x, z));
            return cells == null ? 0 : cells[((z & (Grid.REGION - 1)) << Grid.REGION_SHIFT) | (x & (Grid.REGION - 1))];
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }

        void release()
        {
            for (final IColony c : made)
            {
                try
                {
                    IColonyManager.getInstance().deleteColonyByDimension(c.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] territory: could not delete colony {}: {}", c.getID(), e.toString());
                }
            }
            made.clear();
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            if (state != null)
            {
                state.nations.remove(AI_NATION);
                state.settlements.remove(AI_TOWN);
            }
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 03 Phase 1 exit criteria on a real server: claims inside, no chunk loaded or generated, events, save, tick cost. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "colonynations_territory")
    public static void territoryClaimsAndChunkSafety(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
