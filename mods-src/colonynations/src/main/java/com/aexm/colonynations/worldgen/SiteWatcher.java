package com.aexm.colonynations.worldgen;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.SettlementPlannedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.config.NationsConfig.ExistingWorldMode;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Plans settlements in the regions around players (spec Phase 1: "world-gen placement"). Planning is abstract:
 * a site is picked deterministically per region ({@link SitePlanner}), its biome and height come from the generator
 * (no chunk is loaded or generated), and a settlement record is created. The real colony comes later, when a player
 * walks up to it ({@link com.aexm.colonynations.settlement.Materializer}).
 * <p>
 * Existing worlds (Scott's decision 2026-12-05, {@code existingWorldMode = UNEXPLORED_ONLY}): before a site is used,
 * the inhabited time of its chunks is read from the region files asynchronously ({@code ChunkMap#read}, the same
 * I/O worker vanilla uses, without loading the chunk). A site whose chunks players have spent more than
 * {@code exploredTicks} in, together, is rejected for good. Chunks never generated count as unexplored.
 */
public final class SiteWatcher
{
    /** Chunk offsets (in blocks) sampled for the explored check: centre and four points 48 blocks out. */
    private static final int[][] SAMPLES = {{0, 0}, {48, 48}, {-48, 48}, {48, -48}, {-48, -48}};
    private static final int MAX_NEW_PER_SCAN = 4;
    private static final long PENDING_TIMEOUT_TICKS = 600;

    private record Pending(SitePlanner.Site site, ServerLevel level, String dimension, List<ChunkPos> chunks,
                           List<CompletableFuture<Optional<CompoundTag>>> reads, long startedTick)
    {
    }

    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private SitePlanner planner;
    private SitePlanner.Settings plannerSettings;
    private long plannerSeed;
    private long tick;

    public int pendingCount()
    {
        return pending.size();
    }

    private SitePlanner planner(final long seed)
    {
        final SitePlanner.Settings settings = NationsConfig.siteSettings();
        if (planner == null || plannerSeed != seed || !settings.equals(plannerSettings))
        {
            planner = new SitePlanner(seed, settings);
            plannerSettings = settings;
            plannerSeed = seed;
        }
        return planner;
    }

    /** Every 40 ticks: queue new regions around each player in an enabled dimension. */
    public void planAroundPlayers(final NationsService service)
    {
        final WorldState state = service.state();
        final ExistingWorldMode mode = NationsConfig.EXISTING_WORLD.get();
        if (mode == ExistingWorldMode.NEW_WORLDS_ONLY && state.installedGameTime > 24000)
        {
            return;
        }
        final List<? extends String> dims = NationsConfig.DIMENSIONS.get();
        final int radius = NationsConfig.PLAN_RADIUS_REGIONS.get();
        int started = 0;
        for (final ServerPlayer player : service.server().getPlayerList().getPlayers())
        {
            final ServerLevel level = player.serverLevel();
            final String dim = level.dimension().location().toString();
            if (!dims.contains(dim))
            {
                continue;
            }
            final SitePlanner p = planner(service.server().overworld().getSeed());
            final int size = p.settings().regionSize();
            final int prx = SitePlanner.regionOf(player.getBlockX(), size);
            final int prz = SitePlanner.regionOf(player.getBlockZ(), size);
            for (int r = 0; r <= radius && started < MAX_NEW_PER_SCAN; r++)
            {
                for (int rx = prx - r; rx <= prx + r && started < MAX_NEW_PER_SCAN; rx++)
                {
                    for (int rz = prz - r; rz <= prz + r && started < MAX_NEW_PER_SCAN; rz++)
                    {
                        if (Math.max(Math.abs(rx - prx), Math.abs(rz - prz)) != r)
                        {
                            continue; // ring by ring, nearest regions first
                        }
                        final String key = SitePlanner.regionKey(dim, rx, rz);
                        if (state.plannedRegions.contains(key) || state.rejectedRegions.containsKey(key) || pending.containsKey(key))
                        {
                            continue;
                        }
                        started++;
                        consider(service, level, dim, key, p.site(rx, rz), mode);
                    }
                }
            }
        }
    }

    private void consider(final NationsService service, final ServerLevel level, final String dim, final String key,
                          final SitePlanner.Site site, final ExistingWorldMode mode)
    {
        if (site == null)
        {
            reject(service, key, "empty");
            return;
        }
        final IColony near = IColonyManager.getInstance().getClosestColony(level, new BlockPos(site.x(), level.getSeaLevel(), site.z()));
        if (near != null && dist2(near.getCenter(), site.x(), site.z()) < (long) NationsConfig.MIN_COLONY_DISTANCE.get() * NationsConfig.MIN_COLONY_DISTANCE.get())
        {
            reject(service, key, "colony");
            return;
        }
        if (mode != ExistingWorldMode.UNEXPLORED_ONLY)
        {
            found(service, level, dim, key, site);
            return;
        }
        final List<ChunkPos> chunks = new ArrayList<>();
        final List<CompletableFuture<Optional<CompoundTag>>> reads = new ArrayList<>();
        for (final int[] o : SAMPLES)
        {
            final ChunkPos cp = new ChunkPos((site.x() + o[0]) >> 4, (site.z() + o[1]) >> 4);
            chunks.add(cp);
            reads.add(level.getChunkSource().chunkMap.read(cp));
        }
        pending.put(key, new Pending(site, level, dim, chunks, reads, tick));
    }

    /** Every tick: finish explored checks whose disk reads are done. */
    public void poll(final NationsService service)
    {
        tick++;
        if (pending.isEmpty())
        {
            return;
        }
        final long threshold = NationsConfig.EXPLORED_TICKS.get();
        final var it = pending.entrySet().iterator();
        while (it.hasNext())
        {
            final Map.Entry<String, Pending> e = it.next();
            final Pending p = e.getValue();
            if (!p.reads().stream().allMatch(CompletableFuture::isDone))
            {
                if (tick - p.startedTick() > PENDING_TIMEOUT_TICKS)
                {
                    it.remove(); // try again on a later scan
                }
                continue;
            }
            it.remove();
            long inhabited = 0;
            boolean failed = false;
            for (int i = 0; i < p.reads().size(); i++)
            {
                long t = 0;
                try
                {
                    final Optional<CompoundTag> tag = p.reads().get(i).join();
                    t = tag.map(c -> c.getLong("InhabitedTime")).orElse(0L);
                }
                catch (final RuntimeException ex)
                {
                    failed = true;
                }
                // A loaded chunk's in-memory value is newer than the disk copy.
                final ChunkPos cp = p.chunks().get(i);
                final LevelChunk live = p.level().getChunkSource().getChunkNow(cp.x, cp.z);
                if (live != null)
                {
                    t = Math.max(t, live.getInhabitedTime());
                }
                inhabited += t;
            }
            if (failed)
            {
                continue; // unknown: leave the region for a later scan
            }
            if (inhabited > threshold)
            {
                reject(service, e.getKey(), "explored");
            }
            else
            {
                found(service, p.level(), p.dimension(), e.getKey(), p.site());
            }
        }
    }

    private void found(final NationsService service, final ServerLevel level, final String dim, final String key, final SitePlanner.Site site)
    {
        final WorldState state = service.state();
        final int y = TerrainProbe.baseHeight(level, site.x(), site.z());
        final Set<String> tags = TerrainProbe.biomeTags(level, site.x(), y, site.z());
        final Settlement s = Founding.found(state, service.content(), site, dim, y, tags, NationsConfig.foundingSettings());
        if (s == null)
        {
            reject(service, key, "biome");
            return;
        }
        state.plannedRegions.add(key);
        service.markDirty();
        ColonyNations.LOGGER.debug("[colonynations] planned {} ({}) at {} {} in {}", s.name, s.tier.id(), s.x, s.z, dim);
        NeoForge.EVENT_BUS.post(new SettlementPlannedEvent(s.id, s.nation, dim, s.x, s.z));
        // Capitals (spec 08, docs/capitals/design.md 3.1): a new faction's first settlement is its capital.
        com.aexm.colonynations.core.CapitalService.afterFounding(service, s);
    }

    static long dist2(final BlockPos a, final int x, final int z)
    {
        final long dx = a.getX() - x;
        final long dz = a.getZ() - z;
        return dx * dx + dz * dz;
    }

    private static void reject(final NationsService service, final String key, final String reason)
    {
        service.state().rejectedRegions.put(key, reason);
        service.markDirty();
    }

    public void clear()
    {
        pending.clear();
    }
}
