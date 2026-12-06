package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BorderContestedEvent;
import com.aexm.colonynations.api.event.ChunkOwnerChangedEvent;
import com.aexm.colonynations.api.event.TerritoryChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.persist.TerritorySavedData;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.Adjacency;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.OwnershipJob;
import com.aexm.colonynations.territory.TerrainCache;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerritoryCodec;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.util.ColonyUtils;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server side of Factions module 03 (Territory and Borders; docs/territory/design.md section 5): one
 * {@link TerritoryEngine} per dimension that holds settlements, fed from the world state, given a slice of each tick,
 * saved per dimension, and refined from real heightmaps and MineColonies claims as chunks load. Never loads or
 * generates a chunk: unloaded terrain comes from the generator ({@link TerrainProbe}), loaded terrain from the chunk
 * that is already there ({@code getChunkNow}).
 */
public final class TerritoryService
{
    /** Most chunk-load notes kept waiting for the next tick (more are dropped; they only refine estimates). */
    private static final int QUEUE_CAP = 20_000;
    private static final ConcurrentLinkedQueue<long[]> LOADED = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger QUEUED = new AtomicInteger();

    private final NationsService svc;
    private final Map<String, Dim> dims = new LinkedHashMap<>();
    private final TerritorySync sync;
    private final TerritoryAdjacency adjacency;
    private long lastDay = Long.MIN_VALUE;
    private long lastRefresh;
    private int errors;
    /** Territory 5.1: the background thread that estimates unloaded chunks (null until needed, or when turned off). */
    private TerrainWorker worker;
    /** True once a broken worker's deferred chunks were handed back to the engines. */
    private boolean workerReleased;

    /** One dimension's engine and save. */
    public static final class Dim
    {
        public final ServerLevel level;
        public final String id;
        public TerritoryEngine engine;
        final TerritorySavedData saved;
        /** Factions whose field covers a chunk refined since their last field (recomputed at dawn). */
        final Set<String> refined = new LinkedHashSet<>();
        /** Border adjacency counts of this dimension's map (Phase 4), kept current by {@link TerritoryAdjacency}. */
        public final Adjacency adjacency = new Adjacency();

        Dim(final ServerLevel level, final String id, final TerritoryEngine engine, final TerritorySavedData saved)
        {
            this.level = level;
            this.id = id;
            this.engine = engine;
            this.saved = saved;
        }
    }

    TerritoryService(final NationsService svc)
    {
        this.svc = svc;
        this.sync = new TerritorySync(svc);
        this.adjacency = new TerritoryAdjacency(svc);
    }

    /** Phase 2: what players are sent of the layer (docs/territory/design.md section 8.2). */
    public TerritorySync sync()
    {
        return sync;
    }

    /** NeoForge {@link ChunkEvent.Load} listener: notes the chunk for the next tick (may run off the server thread). */
    public static void onChunkLoad(final ChunkEvent.Load event)
    {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk) || !NationsConfig.loaded()
            || !NationsConfig.territory())
        {
            return;
        }
        if (QUEUED.get() >= QUEUE_CAP)
        {
            return;
        }
        final int colony = ColonyUtils.getOwningColony(chunk);
        LOADED.add(new long[] {level.dimension().location().toString().hashCode(), chunk.getPos().x, chunk.getPos().z, colony});
        QUEUED.incrementAndGet();
    }

    public Map<String, Dim> dims()
    {
        return dims;
    }

    public Dim dim(final String dimension)
    {
        return dims.get(dimension);
    }

    /** Border adjacency (Phase 4). */
    public TerritoryAdjacency adjacency()
    {
        return adjacency;
    }

    /** Spec 03 section 4.1: caravans between neighbours are safer (TradeService). */
    public com.aexm.colonynations.trade.Caravans.Route borderRoute(final String a, final String b, final com.aexm.colonynations.trade.Caravans.Route base)
    {
        return adjacency.borderRoute(a, b, base);
    }

    void tick(final long ticks)
    {
        if (!NationsConfig.territory())
        {
            LOADED.clear();
            QUEUED.set(0);
            return;
        }
        try
        {
            final Content content = svc.content();
            if (content.terrainCosts.isEmpty())
            {
                return;
            }
            final WorldState state = svc.state();
            final boolean newDay = state.day != lastDay;
            if (newDay && lastDay != Long.MIN_VALUE)
            {
                adjacency.day(dims, state.day); // the borders as they stood at the end of the day before
            }
            if (newDay || ticks - lastRefresh >= 200)
            {
                lastRefresh = ticks;
                refresh(content, state, newDay);
                adjacency.scanCaravans(state);
                lastDay = state.day;
            }
            drainLoaded();
            drainWorker();
            if (!dims.isEmpty())
            {
                final long budget = NationsConfig.TERRITORY_BUDGET_MICROS.get() * 1000L / dims.size();
                for (final Dim d : dims.values())
                {
                    d.engine.step(budget, sampler(d, worker()));
                    publish(d);
                }
            }
            adjacency.step();
            sync.tick(dims);
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] territory tick failed; skipping", e);
            }
        }
    }

    /** Builds missing engines, gives every engine its factions' current inputs and, at dawn, an evaluation. */
    private void refresh(final Content content, final WorldState state, final boolean newDay)
    {
        final Set<String> wanted = new LinkedHashSet<>();
        for (final Settlement s : state.settlements.values())
        {
            wanted.add(s.dimension);
        }
        final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
        for (final ServerLevel level : svc.server().getAllLevels())
        {
            final String id = level.dimension().location().toString();
            if (!wanted.contains(id))
            {
                continue;
            }
            Dim d = dims.get(id);
            if (d == null)
            {
                final TerritoryEngine e = new TerritoryEngine(rules, NationsConfig.territoryParams());
                final TerritorySavedData saved = TerritorySavedData.get(level);
                final String note = saved.attach(e);
                if (note != null)
                {
                    ColonyNations.LOGGER.info("[colonynations] territory {}: {}", id, note);
                }
                d = new Dim(level, id, e, saved);
                dims.put(id, d);
                d.adjacency.rebuild(e.map);
            }
            else if (!d.engine.rules().signature().equals(rules.signature()))
            {
                d.engine = rebuilt(d.engine, rules);
                d.saved.attach(d.engine);
                d.adjacency.rebuild(d.engine.map);
                ColonyNations.LOGGER.info("[colonynations] territory {}: terrain_costs changed, terrain will be sampled again", id);
            }
            d.engine.setParams(NationsConfig.territoryParams());
            d.engine.setInputs(TerritoryInputs.build(state, content, d.engine.params(), NationsConfig.driveParams(), id, state.day));
            if (newDay)
            {
                refreshClaims(d, state);
                for (final String f : d.refined)
                {
                    d.engine.markDirty(f);
                }
                d.refined.clear();
                d.engine.requestEvaluation();
                d.saved.setDirty();
            }
        }
    }

    private static TerritoryEngine rebuilt(final TerritoryEngine old, final TerrainRules rules)
    {
        final TerritoryEngine e = new TerritoryEngine(rules, old.params());
        try
        {
            TerritoryCodec.read(e, TerritoryCodec.write(old));
        }
        catch (final Exception ex)
        {
            ColonyNations.LOGGER.warn("[colonynations] territory could not be carried over to new terrain rules", ex);
        }
        return e;
    }

    /** Claims of every real colony's loaded chunks (MineColonies tracks those per colony). */
    private void refreshClaims(final Dim d, final WorldState state)
    {
        final ServerChunkCache cache = d.level.getChunkSource();
        for (final Settlement s : state.settlements.values())
        {
            if (s.colonyId < 0 || !d.id.equals(s.dimension))
            {
                continue;
            }
            final IColony colony = IColonyManager.getInstance().getColonyByDimension(s.colonyId, d.level.dimension());
            if (colony == null)
            {
                continue;
            }
            for (final long packed : List.copyOf(colony.getLoadedChunks()))
            {
                final ChunkPos pos = new ChunkPos(packed);
                final LevelChunk chunk = cache.getChunkNow(pos.x, pos.z);
                if (chunk != null)
                {
                    d.engine.claims.set(pos.x, pos.z, ColonyUtils.getOwningColony(chunk));
                }
            }
        }
    }

    /** Chunk loads since the last tick: record claims, and replace estimates with the real chunk where we have one. */
    private void drainLoaded()
    {
        final boolean refine = NationsConfig.TERRITORY_REFINE.get();
        final Map<Integer, Dim> byHash = new HashMap<>();
        for (final Dim d : dims.values())
        {
            byHash.put(d.id.hashCode(), d);
        }
        final long deadline = System.nanoTime() + NationsConfig.TERRITORY_BUDGET_MICROS.get() * 500L;
        long[] note;
        while ((note = LOADED.poll()) != null)
        {
            QUEUED.decrementAndGet();
            final Dim d = byHash.get((int) note[0]);
            if (d == null)
            {
                continue;
            }
            final int x = (int) note[1];
            final int z = (int) note[2];
            // Read the claim again now: the colony may have claimed the chunk after it loaded (a new colony claims chunks
            // that are already loaded), and a stale note must not undo that.
            final LevelChunk now = d.level.getChunkSource().getChunkNow(x, z);
            final int colony = now != null ? ColonyUtils.getOwningColony(now) : (int) note[3];
            if (d.engine.claims.get(x, z) != colony)
            {
                d.engine.claims.set(x, z, colony);
                d.saved.setDirty();
            }
            final TerrainCache cache = d.engine.terrain;
            if (refine && cache.sampled(x, z) && !cache.real(x, z) && d.level.getChunkSource().getChunkNow(x, z) != null)
            {
                final int before = cache.rule(x, z);
                final int beforeH = cache.height(x, z);
                sample(d.level, x, z, cache, d.engine.rules());
                if (cache.rule(x, z) != before || Math.abs(cache.height(x, z) - beforeH) >= 4)
                {
                    d.engine.fields().forEach((f, field) -> {
                        if (field.at(x, z) > 0)
                        {
                            d.refined.add(f);
                        }
                    });
                }
                d.saved.setDirty();
            }
            if (System.nanoTime() > deadline)
            {
                break;
            }
        }
    }

    /**
     * The sampler a slice uses: loaded chunks are read at once (cheap); unloaded ones go to {@code w}, the terrain
     * thread, when there is one (design section 11.8), and are otherwise estimated here.
     */
    private static TerritoryEngine.Sampler sampler(final Dim d, final TerrainWorker w)
    {
        return new TerritoryEngine.Sampler()
        {
            @Override
            public boolean sample(final int chunkX, final int chunkZ, final TerrainCache cache)
            {
                return TerritoryService.sample(d.level, chunkX, chunkZ, cache, d.engine.rules());
            }

            @Override
            public boolean defer(final int chunkX, final int chunkZ)
            {
                if (w == null || w.broken())
                {
                    return false;
                }
                final ServerChunkCache chunks = d.level.getChunkSource();
                if (chunks.getChunkNow(chunkX, chunkZ) != null)
                {
                    return false;
                }
                return w.submit(d.id, chunks.getGenerator(), chunks.randomState(), d.level, chunkX, chunkZ);
            }
        };
    }

    /** The terrain thread if config {@code territory.estimateThread} is on and it has not failed; starts it on first use. */
    private TerrainWorker worker()
    {
        if (!NationsConfig.TERRITORY_ESTIMATE_THREAD.get())
        {
            if (worker != null)
            {
                closeWorker();
            }
            return null;
        }
        if (worker == null)
        {
            worker = new TerrainWorker();
            workerReleased = false;
        }
        return worker.broken() ? null : worker;
    }

    /** Server thread: writes the terrain thread's finished estimates into the caches; hands chunks back if it broke. */
    private void drainWorker()
    {
        if (worker == null)
        {
            return;
        }
        if (worker.broken() && !workerReleased)
        {
            workerReleased = true;
            dims.values().forEach(d -> d.engine.forgetDeferred());
        }
        worker.drain(r -> {
            final Dim d = dims.get(r.dimension());
            if (d == null)
            {
                return;
            }
            final int x = r.chunkX();
            final int z = r.chunkZ();
            final TerrainCache cache = d.engine.terrain;
            if (cache.sampled(x, z))
            {
                return; // a loaded chunk, or an earlier answer, got there first
            }
            if (r.failed())
            {
                try
                {
                    sample(d.level, x, z, cache, d.engine.rules());
                }
                catch (final RuntimeException e)
                {
                    d.engine.fallback(x, z);
                }
                return;
            }
            cache.put(x, z, d.engine.rules().classify(r.tags(), r.surface(), Math.min(r.surface(), r.floor())), r.surface(), false);
        });
    }

    private void closeWorker()
    {
        worker.close();
        worker = null;
        dims.values().forEach(d -> d.engine.forgetDeferred());
    }

    /** Server stopped: ends the terrain thread. */
    public void close()
    {
        if (worker != null)
        {
            closeWorker();
        }
    }

    /** The terrain thread, if one is running (command {@code territory stats}). */
    public TerrainWorker terrainWorker()
    {
        return worker;
    }

    /**
     * Samples one chunk without loading it: the real chunk when it is already loaded (ground looked for through trees,
     * ocean floor from its heightmap), otherwise the generator's planned surface and ocean floor. Biome tags come from
     * the biome source at the surface, the same in both cases.
     */
    static boolean sample(final ServerLevel level, final int cx, final int cz, final TerrainCache cache, final TerrainRules rules)
    {
        final int x = (cx << 4) + 8;
        final int z = (cz << 4) + 8;
        final ServerChunkCache chunks = level.getChunkSource();
        final LevelChunk loaded = chunks.getChunkNow(cx, cz);
        if (loaded == null)
        {
            estimate(chunks.getGenerator(), chunks.randomState(), level, cx, cz, cache, rules);
            return true;
        }
        final int surface = TerrainProbe.groundTop(level, x, z) + 1;
        final int floor = loaded.getHeight(Heightmap.Types.OCEAN_FLOOR, 8, 8) + 1;
        final Set<String> tags = TerrainProbe.biomeTags(level, x, surface, z);
        cache.put(cx, cz, rules.classify(tags, surface, Math.min(surface, floor)), surface, true);
        return true;
    }

    /**
     * Estimates one chunk from a generator's plan, never loading it: planned surface and ocean floor at the chunk's
     * centre ({@code getBaseHeight} with {@code WORLD_SURFACE_WG} / {@code OCEAN_FLOOR_WG}) and the biome source's tags at
     * the surface. Public so the GameTest can time it against the vanilla overworld generator (design section 11.4).
     */
    public static void estimate(final ChunkGenerator generator, final RandomState random, final LevelHeightAccessor heights, final int cx,
                                final int cz, final TerrainCache cache, final TerrainRules rules)
    {
        final int x = (cx << 4) + 8;
        final int z = (cz << 4) + 8;
        final int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
        final int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
        final Set<String> tags = TerrainProbe.biomeTags(generator.getBiomeSource(), random, x, surface, z);
        cache.put(cx, cz, rules.classify(tags, surface, Math.min(surface, floor)), surface, false);
    }

    /** Posts the engine's changes as API events and marks the save dirty. */
    private void publish(final Dim d)
    {
        final List<OwnershipJob.Change> changes = d.engine.drainChanges();
        final List<Long> contested = d.engine.drainContested();
        final List<Long> adjacencyRegions = d.engine.drainAdjacencyRegions();
        if (!adjacencyRegions.isEmpty())
        {
            adjacency.noteChanged(d, adjacencyRegions);
        }
        if (changes.isEmpty() && contested.isEmpty())
        {
            return;
        }
        d.saved.setDirty();
        final Map<Long, List<Long>> byRegion = new TreeMap<>();
        for (final OwnershipJob.Change c : changes)
        {
            final int x = Grid.x(c.chunk());
            final int z = Grid.z(c.chunk());
            NeoForge.EVENT_BUS.post(new ChunkOwnerChangedEvent(d.id, x, z, d.engine.map.faction(c.from()), d.engine.map.faction(c.to())));
            byRegion.computeIfAbsent(Grid.regionKey(x, z), k -> new ArrayList<>()).add(ChunkPos.asLong(x, z));
        }
        byRegion.forEach((rk, list) -> NeoForge.EVENT_BUS.post(new TerritoryChangedEvent(d.id, Grid.x(rk), Grid.z(rk), list)));
        sync.noteChanged(d.id, byRegion.keySet());
        for (final long k : contested)
        {
            final int x = Grid.x(k);
            final int z = Grid.z(k);
            sync.noteChanged(d.id, List.of(Grid.regionKey(x, z)));
            final String holder = d.engine.map.ownerAt(x, z);
            final String challenger = d.engine.map.runnerUpAt(x, z);
            if (holder != null && challenger != null)
            {
                NeoForge.EVENT_BUS.post(new BorderContestedEvent(d.id, x, z, holder, challenger));
            }
        }
    }

    /** Admin command: drop every field in a dimension and recompute it, a slice per tick. */
    public boolean recompute(final String dimension)
    {
        final Dim d = dims.get(dimension);
        if (d == null)
        {
            return false;
        }
        d.engine.recomputeAll();
        return true;
    }

    /** Runs a dimension's engine to idle now (GameTests and the admin command {@code territory now}). */
    public boolean runNow(final String dimension, final long maxMillis)
    {
        final Dim d = dims.get(dimension);
        if (d == null)
        {
            return false;
        }
        final long end = System.nanoTime() + maxMillis * 1_000_000L;
        while (System.nanoTime() < end)
        {
            if (d.engine.step(5_000_000L, (x, z, cache) -> sample(d.level, x, z, cache, d.engine.rules())))
            {
                publish(d);
                return true;
            }
        }
        publish(d);
        return false;
    }

    /**
     * One slice of a dimension's engine with the real sampler, as the server tick gives it (GameTests measure slices
     * with this). Returns the slice's wall time in nanoseconds, or -1 if the dimension has no engine.
     */
    public long stepOnce(final String dimension, final long budgetNanos)
    {
        final Dim d = dims.get(dimension);
        if (d == null)
        {
            return -1;
        }
        final long t0 = System.nanoTime();
        d.engine.step(budgetNanos, (x, z, cache) -> sample(d.level, x, z, cache, d.engine.rules()));
        final long took = System.nanoTime() - t0;
        publish(d);
        return took;
    }

    /** GameTests: refresh inputs, claims and an evaluation now, as at dawn. */
    public void refreshNow()
    {
        refresh(svc.content(), svc.state(), true);
        lastDay = svc.state().day;
    }
}
