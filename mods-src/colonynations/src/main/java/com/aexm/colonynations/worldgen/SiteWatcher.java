package com.aexm.colonynations.worldgen;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.SettlementPlannedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.config.NationsConfig.ExistingWorldMode;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.SiteScreenWorker;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.overhaul.order.MinorFactions;
import com.aexm.colonynations.overhaul.region.Expansion;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;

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
 * <p>
 * Site screen (docs/17-founding-sites.md, config {@code spawning.screenSites}): before the explored check, the land
 * around the site is judged from the generator ({@link SiteScreen}, on {@link SiteScreenWorker}'s thread). A site on
 * water or rough ground moves to the nearest land that fits within {@code screenShift} blocks; with none the region is
 * rejected ("water" or "terrain"). When founding later refuses a planned settlement's real ground, {@link #rescreen}
 * asks the generator again around it and moves the settlement (at most twice).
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
    /** Regions waiting for the site screen, by region key. */
    private final Map<String, Screening> screening = new LinkedHashMap<>();
    /** Planned settlements waiting for a rescreen after founding refused their ground, by settlement id. */
    private final Map<String, Long> rescreening = new HashMap<>();
    private SiteScreenWorker worker;
    private static final int MAX_SCREENS_IN_FLIGHT = 8;
    private static final long SCREEN_TIMEOUT_TICKS = 6000;
    private static final String REGION = "r:";
    private static final String SETTLEMENT = "s:";
    private static final String NEAR_SPAWN = "n:";
    /** Near-spawn settlement: how many directions were tried this session, whether a screen is out, the last reason. */
    private int nearSpawnTried;
    private boolean nearSpawnBusy;
    private long nearSpawnStarted;
    private String nearSpawnReason = "none";

    private record Screening(SitePlanner.Site site, ServerLevel level, String dimension, ExistingWorldMode mode, long startedTick)
    {
    }
    private SitePlanner planner;
    private SitePlanner.Settings plannerSettings;
    private long plannerSeed;
    private long tick;
    /** Expansion proposals waiting for the region cell of their site (design 1.7), by key; value = tick queued. */
    private final Map<String, Expansion.Proposal> expansionWaiting = new LinkedHashMap<>();
    private final Map<String, Long> expansionWaitingSince = new HashMap<>();
    private long expansionDay = Long.MIN_VALUE;
    private static final long EXPANSION_WAIT_TICKS = 48000;

    public int pendingCount()
    {
        return pending.size() + screening.size() + rescreening.size();
    }

    /** The site thread, started on first use; null while screening is off or the thread gave up. */
    private SiteScreenWorker worker()
    {
        if (worker != null && worker.broken())
        {
            return null;
        }
        if (worker == null)
        {
            worker = new SiteScreenWorker();
        }
        return worker;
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
        if (NationsConfig.NEAR_SPAWN_TOWN.get() && state.nearSpawnTown == null && dims.contains("minecraft:overworld"))
        {
            // The near-spawn settlement first, so the regional sites around it keep their distance from it (section 17.6).
            nearSpawn(service);
            if (state.nearSpawnTown == null)
            {
                return;
            }
        }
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
                        if (state.plannedRegions.contains(key) || state.rejectedRegions.containsKey(key) || pending.containsKey(key)
                            || screening.containsKey(key))
                        {
                            continue;
                        }
                        if (screening.size() >= MAX_SCREENS_IN_FLIGHT)
                        {
                            return; // the site thread is busy; the next scan carries on
                        }
                        started++;
                        consider(service, level, dim, key, p.site(rx, rz), mode);
                    }
                }
            }
        }
        started = planMinors(service, dims, mode, started);
        planExpansion(service, dims, mode, started);
    }

    /**
     * Spec 10 Phase 6 part 1 (overhaul design 9.5): chosen minor sites of the generated regions near each player get a minor
     * faction's town, through the same checks as a regional site (distance, colony, screen, explored). Keys start with
     * {@link MinorFactions#KEY}, so their planned and rejected marks stay apart from the planner's regions. Server thread.
     */
    private int planMinors(final NationsService service, final List<? extends String> dims, final ExistingWorldMode mode, int started)
    {
        final MinorFactions.Settings set = MinorFactions.settings;
        final RegionRules.Stores stores = RegionRules.stores;
        if (!set.enabled() || stores == null)
        {
            return started;
        }
        final WorldState state = service.state();
        final long seed = service.server().overworld().getSeed();
        final long reach = (long) NationsConfig.PLAN_RADIUS_REGIONS.get() * planner(seed).settings().regionSize() + 512;
        for (final ServerPlayer player : service.server().getPlayerList().getPlayers())
        {
            final ServerLevel level = player.serverLevel();
            final String dim = level.dimension().location().toString();
            final RegionStore store = dims.contains(dim) ? stores.store(dim) : null;
            if (store == null)
            {
                continue;
            }
            for (final RegionRecord r : store.regions())
            {
                if (started >= MAX_NEW_PER_SCAN || screening.size() >= MAX_SCREENS_IN_FLIGHT)
                {
                    return started;
                }
                final String key = MinorFactions.KEY + dim + "|" + r.id;
                if (state.plannedRegions.contains(key) || state.rejectedRegions.containsKey(key) || pending.containsKey(key)
                    || screening.containsKey(key) || !MinorFactions.candidate(seed, store, r, set))
                {
                    continue;
                }
                final SitePlanner.Site site = MinorFactions.site(seed, r);
                if (dist2(player.blockPosition(), site.x(), site.z()) > reach * reach)
                {
                    continue;
                }
                started++;
                consider(service, level, dim, key, site, mode);
            }
        }
        return started;
    }

    /**
     * Spec 10 Phase 8 part 4 (overhaul design 1.7, D-V164): once a day each due AI faction proposes the best neutral region
     * bordering its own ({@link Expansion#proposals}). A proposal whose site lies in a region cell not generated yet asks
     * for that cell and waits (at most 48,000 ticks, two days at normal speed); then the site goes through the same checks as any regional site, and
     * {@link #plan} founds the town for that faction. Keys start with {@link Expansion#KEY}. Server thread.
     */
    private void planExpansion(final NationsService service, final List<? extends String> dims, final ExistingWorldMode mode, int started)
    {
        final RegionRules.Stores stores = RegionRules.stores;
        if (!Expansion.settings.enabled() || stores == null)
        {
            expansionWaiting.clear();
            expansionWaitingSince.clear();
            return;
        }
        final WorldState state = service.state();
        if (expansionDay != state.day)
        {
            expansionDay = state.day;
            final long seed = service.server().overworld().getSeed();
            final MinorFactions.Settings minors = MinorFactions.settings;
            for (final Expansion.Proposal p : Expansion.proposals(state, service.content(), stores, state.day, NationsConfig.foundingSettings(),
                k -> state.plannedRegions.contains(k) || state.rejectedRegions.containsKey(k) || pending.containsKey(k) || screening.containsKey(k)
                    || expansionWaiting.containsKey(k),
                (store, r) -> minors.enabled() && MinorFactions.candidate(seed, store, r, minors)))
            {
                expansionWaiting.put(p.key(), p);
                expansionWaitingSince.put(p.key(), tick);
            }
        }
        final var it = expansionWaiting.entrySet().iterator();
        while (it.hasNext())
        {
            final Expansion.Proposal p = it.next().getValue();
            if (!dims.contains(p.dimension()))
            {
                it.remove();
                expansionWaitingSince.remove(p.key());
                continue;
            }
            final ServerLevel level = service.server().getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(p.dimension())));
            final RegionStore store = stores.store(p.dimension());
            if (level == null || store == null)
            {
                it.remove();
                expansionWaitingSince.remove(p.key());
                continue;
            }
            final int cx = store.cellOf(p.blockX() >> 4);
            final int cz = store.cellOf(p.blockZ() >> 4);
            if (!store.hasCell(cx, cz))
            {
                if (tick - expansionWaitingSince.getOrDefault(p.key(), tick) > EXPANSION_WAIT_TICKS)
                {
                    it.remove(); // the cell did not come; the faction tries again on its next due day
                    expansionWaitingSince.remove(p.key());
                }
                else
                {
                    com.aexm.colonynations.overhaul.server.RegionService.request(level, cx, cz);
                }
                continue;
            }
            if (started >= MAX_NEW_PER_SCAN || screening.size() >= MAX_SCREENS_IN_FLIGHT)
            {
                return;
            }
            it.remove();
            expansionWaitingSince.remove(p.key());
            started++;
            final long roll = service.server().overworld().getSeed() ^ (p.key().hashCode() * 0x9E3779B97F4A7C15L);
            consider(service, level, p.dimension(), p.key(), new SitePlanner.Site(cx, cz, p.blockX(), p.blockZ(), roll), mode);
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
        // An expansion town (design 1.7) keeps its own, smaller distance: regions already hold one settlement each.
        final int min = key.startsWith(Expansion.KEY) ? Expansion.settings.minDistance()
            : planner(service.server().overworld().getSeed()).settings().minSettlementDistance();
        if (tooCloseToASettlement(service, dim, site.x(), site.z(), min))
        {
            reject(service, key, "settlement"); // the near-spawn settlement, a moved site or an outpost is already there
            return;
        }
        if (regionSettled(service, dim, site.x(), site.z(), null))
        {
            reject(service, key, "region");
            return;
        }
        final IColony near = IColonyManager.getInstance().getClosestColony(level, new BlockPos(site.x(), level.getSeaLevel(), site.z()));
        if (near != null && dist2(near.getCenter(), site.x(), site.z()) < (long) NationsConfig.MIN_COLONY_DISTANCE.get() * NationsConfig.MIN_COLONY_DISTANCE.get())
        {
            reject(service, key, "colony");
            return;
        }
        if (NationsConfig.SCREEN_SITES.get() && screen(service, level, dim, key, site, mode))
        {
            return; // carries on in poll() when the screen answers
        }
        checkExplored(service, level, dim, key, site, mode);
    }

    /** Queues the site screen for a region. False if the site thread cannot take it (then planning goes on without one). */
    private boolean screen(final NationsService service, final ServerLevel level, final String dim, final String key, final SitePlanner.Site site,
                           final ExistingWorldMode mode)
    {
        final SiteScreenWorker w = worker();
        if (w == null)
        {
            return false;
        }
        final SiteScreen.Params params = params(NationsConfig.SCREEN_SHIFT.get());
        final BiPredicate<Integer, Integer> allowed = allowed(service, level, dim, null, planner(service.server().overworld().getSeed()).settings());
        final ServerChunkCache cache = level.getChunkSource();
        if (!w.submit(REGION + key, SiteScreenWorker.sampler(cache.getGenerator(), cache.randomState(), level), site.x(), site.z(), params, allowed))
        {
            return false;
        }
        screening.put(key, new Screening(site, level, dim, mode, tick));
        return true;
    }

    private static boolean tooCloseToASettlement(final NationsService service, final String dim, final int x, final int z, final int min)
    {
        final long m = (long) min * min;
        for (final Settlement o : service.state().settlements.values())
        {
            if (dim.equals(o.dimension) && o.state != SettlementState.RUIN)
            {
                final long dx = o.x - x;
                final long dz = o.z - z;
                if (dx * dx + dz * dz < m)
                {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The near-spawn settlement (docs/17-founding-sites.md section 17.6): one AI settlement due north, east, south or west
     * of world spawn, between {@code nearSpawnMin} and {@code nearSpawnMax} blocks from it. Directions are tried in the
     * seed's order ({@link NearSpawn#order}); each is screened from the generator within its cone; the first with land
     * that fits is planned. When none has, {@code WorldState.nearSpawnTown} records "none:<reason>" and the regional
     * planner carries on alone.
     */
    private void nearSpawn(final NationsService service)
    {
        final WorldState state = service.state();
        if (nearSpawnBusy)
        {
            if (tick - nearSpawnStarted > SCREEN_TIMEOUT_TICKS)
            {
                nearSpawnBusy = false; // the thread did not answer: try this direction again
                nearSpawnTried--;
            }
            return;
        }
        final ServerLevel level = service.server().overworld();
        boolean online = false;
        for (final ServerPlayer p : service.server().getPlayerList().getPlayers())
        {
            online |= p.serverLevel() == level;
        }
        if (!online)
        {
            return;
        }
        if (nearSpawnTried >= 4)
        {
            state.nearSpawnTown = "none:" + nearSpawnReason;
            service.markDirty();
            ColonyNations.LOGGER.info("[colonynations] no settlement near spawn: no direction had land that fits ({})", nearSpawnReason);
            return;
        }
        final int min = NationsConfig.NEAR_SPAWN_MIN.get();
        final int max = Math.max(min, NationsConfig.NEAR_SPAWN_MAX.get());
        final BlockPos spawn = level.getSharedSpawnPos();
        final long seed = level.getSeed();
        final int dir = NearSpawn.order(seed)[nearSpawnTried++];
        final int[] planned = NearSpawn.planned(spawn.getX(), spawn.getZ(), dir, min, max);
        final SiteScreenWorker w = NationsConfig.SCREEN_SITES.get() ? worker() : null;
        if (w == null)
        {
            foundNearSpawn(service, level, dir, planned[0], planned[1]); // no screen: the planned spot as it is
            return;
        }
        final SitePlanner.Settings settings = planner(seed).settings();
        final BiPredicate<Integer, Integer> spacing = allowed(service, level, "minecraft:overworld", null,
            new SitePlanner.Settings(settings.regionSize(), settings.density(), 0, settings.margin(), settings.minSettlementDistance()));
        final int sx = spawn.getX();
        final int sz = spawn.getZ();
        final BiPredicate<Integer, Integer> allowed = (x, z) -> NearSpawn.inCone(sx, sz, dir, min, max, x, z) && spacing.test(x, z);
        final SiteScreen.Params base = params(NearSpawn.shift(min, max));
        final SiteScreen.Params p = new SiteScreen.Params(base.radius(), base.step(), base.maxWater(), base.maxRoughness(), base.maxShift(),
            base.shiftStep(), 900);
        final ServerChunkCache cache = level.getChunkSource();
        if (!w.submit(NEAR_SPAWN + dir, SiteScreenWorker.sampler(cache.getGenerator(), cache.randomState(), level), planned[0], planned[1], p,
            allowed))
        {
            foundNearSpawn(service, level, dir, planned[0], planned[1]);
            return;
        }
        nearSpawnBusy = true;
        nearSpawnStarted = tick;
    }

    private void nearSpawnScreened(final NationsService service, final int dir, final SiteScreenWorker.Answer a)
    {
        if (!nearSpawnBusy)
        {
            return;
        }
        nearSpawnBusy = false;
        final ServerLevel level = service.server().overworld();
        final int min = NationsConfig.NEAR_SPAWN_MIN.get();
        final int max = Math.max(min, NationsConfig.NEAR_SPAWN_MAX.get());
        final BlockPos spawn = level.getSharedSpawnPos();
        if (a.failed() || a.result() == null)
        {
            final int[] planned = NearSpawn.planned(spawn.getX(), spawn.getZ(), dir, min, max);
            foundNearSpawn(service, level, dir, planned[0], planned[1]);
            return;
        }
        final SiteScreen.Result r = a.result();
        // The planned spot itself is judged without the cone rule; take it only if it is inside the cone (it always is).
        if (r.best() == null || !NearSpawn.inCone(spawn.getX(), spawn.getZ(), dir, min, max, r.best().x(), r.best().z()))
        {
            nearSpawnReason = NearSpawn.NAMES[dir] + " " + (r.best() == null ? r.reason() : "cone");
            ColonyNations.LOGGER.info("[colonynations] near spawn, {}: no land that fits ({}, {} samples)", NearSpawn.NAMES[dir], r.reason(), r.samples());
            return; // the next scan tries the next direction
        }
        foundNearSpawn(service, level, dir, r.best().x(), r.best().z());
    }

    /**
     * Plans the near-spawn settlement at (x, z) when the server-side checks pass: no colony within
     * {@code minColonyDistance}, no settlement within {@code minSettlementDistance}, the chunks there not explored (loaded
     * chunks only, D-S3), and a culture fits the biome. Otherwise the next direction is tried on the next scan.
     */
    private void foundNearSpawn(final NationsService service, final ServerLevel level, final int dir, final int x, final int z)
    {
        final String dim = "minecraft:overworld";
        final String name = NearSpawn.NAMES[dir];
        final IColony near = IColonyManager.getInstance().getClosestColony(level, new BlockPos(x, level.getSeaLevel(), z));
        if (near != null && dist2(near.getCenter(), x, z) < (long) NationsConfig.MIN_COLONY_DISTANCE.get() * NationsConfig.MIN_COLONY_DISTANCE.get())
        {
            nearSpawnReason = name + " colony";
            return;
        }
        if (tooCloseToASettlement(service, dim, x, z, planner(level.getSeed()).settings().minSettlementDistance()))
        {
            nearSpawnReason = name + " settlement";
            return;
        }
        if (regionSettled(service, dim, x, z, null))
        {
            nearSpawnReason = name + " region"; // an older world's town already holds the region there (D-V17)
            return;
        }
        if (NationsConfig.EXISTING_WORLD.get() == ExistingWorldMode.UNEXPLORED_ONLY)
        {
            long inhabited = 0;
            for (final int[] o : SAMPLES)
            {
                final LevelChunk live = level.getChunkSource().getChunkNow((x + o[0]) >> 4, (z + o[1]) >> 4);
                inhabited += live == null ? 0 : live.getInhabitedTime();
            }
            if (inhabited > NationsConfig.EXPLORED_TICKS.get())
            {
                nearSpawnReason = name + " explored";
                return;
            }
        }
        final int size = planner(level.getSeed()).settings().regionSize();
        final SitePlanner.Site site = new SitePlanner.Site(SitePlanner.regionOf(x, size), SitePlanner.regionOf(z, size), x, z,
            NearSpawn.roll(level.getSeed(), dir));
        final Settlement s = plan(service, level, dim, site.regionKey(dim), site);
        if (s == null)
        {
            nearSpawnReason = name + " biome";
            return;
        }
        service.state().nearSpawnTown = s.id;
        service.markDirty();
        final BlockPos spawn = level.getSharedSpawnPos();
        ColonyNations.LOGGER.info("[colonynations] near spawn: planned {} {} of spawn at {} {} ({} blocks)", s.name, name, s.x, s.z,
            (int) Math.round(Math.sqrt(dist2(spawn, s.x, s.z))));
    }

    static SiteScreen.Params params(final int shift)
    {
        return SiteScreen.Params.defaults(NationsConfig.MAX_WATER.get(), NationsConfig.foundingRoughness()).withShift(shift);
    }

    /**
     * Spots a moved site may take, read on the worker thread from copies made here: at least {@code minSettlementDistance}
     * from every other settlement in the dimension (the planner's own rule) and {@code minColonyDistance} from every
     * MineColonies colony, and not closer to world spawn than {@code minSpawnDistance}.
     */
    private static BiPredicate<Integer, Integer> allowed(final NationsService service, final ServerLevel level, final String dim, final String self,
                                                         final SitePlanner.Settings settings)
    {
        final List<int[]> others = new ArrayList<>();
        for (final Settlement s : service.state().settlements.values())
        {
            if (dim.equals(s.dimension) && !s.id.equals(self) && s.state != SettlementState.RUIN)
            {
                others.add(new int[] {s.x, s.z});
            }
        }
        final List<int[]> colonies = new ArrayList<>();
        for (final IColony c : IColonyManager.getInstance().getColonies(level))
        {
            colonies.add(new int[] {c.getCenter().getX(), c.getCenter().getZ()});
        }
        final long minSettlement = (long) settings.minSettlementDistance() * settings.minSettlementDistance();
        final long minColony = (long) NationsConfig.MIN_COLONY_DISTANCE.get() * NationsConfig.MIN_COLONY_DISTANCE.get();
        final long minSpawn = (long) settings.minSpawnDistance() * settings.minSpawnDistance();
        return (x, z) -> {
            if ((long) x * x + (long) z * z < minSpawn)
            {
                return false;
            }
            for (final int[] o : others)
            {
                final long dx = o[0] - x;
                final long dz = o[1] - z;
                if (dx * dx + dz * dz < minSettlement)
                {
                    return false;
                }
            }
            for (final int[] c : colonies)
            {
                final long dx = c[0] - x;
                final long dz = c[1] - z;
                if (dx * dx + dz * dz < minColony)
                {
                    return false;
                }
            }
            return true;
        };
    }

    /**
     * Founding refused a planned settlement's ground ({@code Materializer}): asks the generator for the nearest land that
     * fits within {@code relocateShift} blocks. The answer moves the settlement in {@link #poll} (its borders follow, as
     * the territory reads its position). AI settlements that are still abstract only, not outposts (they keep their own
     * site rules), at most twice each. Returns true when a search was queued.
     */
    public boolean rescreen(final NationsService service, final Settlement s)
    {
        final int shift = NationsConfig.RELOCATE_SHIFT.get();
        if (shift <= 0 || s.state != SettlementState.ABSTRACT || s.playerOwned || s.rescreens >= 2 || rescreening.containsKey(s.id)
            || com.aexm.colonynations.outpost.Outposts.isOutpost(s))
        {
            return false;
        }
        final ServerLevel level = service.server().getLevel(com.aexm.colonynations.core.RealColonies.dimension(s.dimension));
        final SiteScreenWorker w = level == null ? null : worker();
        if (w == null)
        {
            return false;
        }
        final SitePlanner.Settings settings = planner(service.server().overworld().getSeed()).settings();
        final ServerChunkCache cache = level.getChunkSource();
        if (!w.submit(SETTLEMENT + s.id, SiteScreenWorker.sampler(cache.getGenerator(), cache.randomState(), level), s.x, s.z, params(shift),
            allowed(service, level, s.dimension, s.id, settings)))
        {
            return false;
        }
        s.rescreens++;
        service.markDirty();
        rescreening.put(s.id, tick);
        return true;
    }

    private void checkExplored(final NationsService service, final ServerLevel level, final String dim, final String key, final SitePlanner.Site site,
                               final ExistingWorldMode mode)
    {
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
        drainScreens(service);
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

    /** Server thread: acts on finished screens and drops ones that took too long (the region is tried on a later scan). */
    private void drainScreens(final NationsService service)
    {
        if (worker != null)
        {
            worker.drain(a -> {
                if (a.key().startsWith(REGION))
                {
                    regionScreened(service, a.key().substring(REGION.length()), a);
                }
                else if (a.key().startsWith(SETTLEMENT))
                {
                    settlementScreened(service, a.key().substring(SETTLEMENT.length()), a);
                }
                else if (a.key().startsWith(NEAR_SPAWN))
                {
                    nearSpawnScreened(service, Integer.parseInt(a.key().substring(NEAR_SPAWN.length())), a);
                }
            });
        }
        screening.values().removeIf(sc -> tick - sc.startedTick() > SCREEN_TIMEOUT_TICKS);
        rescreening.values().removeIf(started -> tick - started > SCREEN_TIMEOUT_TICKS);
    }

    private void regionScreened(final NationsService service, final String key, final SiteScreenWorker.Answer a)
    {
        final Screening sc = screening.remove(key);
        if (sc == null)
        {
            return;
        }
        if (a.failed() || a.result() == null)
        {
            checkExplored(service, sc.level(), sc.dimension(), key, sc.site(), sc.mode()); // no screen: as before
            return;
        }
        final SiteScreen.Result r = a.result();
        if (r.best() == null)
        {
            ColonyNations.LOGGER.debug("[colonynations] region {} left empty: {} ({} samples)", key, r.reason(), r.samples());
            reject(service, key, r.reason());
            return;
        }
        SitePlanner.Site site = sc.site();
        if (r.moved())
        {
            site = new SitePlanner.Site(site.regionX(), site.regionZ(), r.best().x(), r.best().z(), site.roll());
            ColonyNations.LOGGER.debug("[colonynations] region {}: site moved from {} {} to {} {} ({} at the planned spot)", key, sc.site().x(),
                sc.site().z(), site.x(), site.z(), r.planned() == null ? "?" : r.planned().problem(params(0)));
        }
        // A colony may have been founded while the thread worked: the planner's rule again, on the server thread.
        final IColony near = IColonyManager.getInstance().getClosestColony(sc.level(), new BlockPos(site.x(), sc.level().getSeaLevel(), site.z()));
        if (near != null && dist2(near.getCenter(), site.x(), site.z()) < (long) NationsConfig.MIN_COLONY_DISTANCE.get() * NationsConfig.MIN_COLONY_DISTANCE.get())
        {
            reject(service, key, "colony");
            return;
        }
        checkExplored(service, sc.level(), sc.dimension(), key, site, sc.mode());
    }

    private void settlementScreened(final NationsService service, final String id, final SiteScreenWorker.Answer a)
    {
        if (rescreening.remove(id) == null)
        {
            return;
        }
        final Settlement s = service.state().settlements.get(id);
        if (s == null || s.state != SettlementState.ABSTRACT || a.failed() || a.result() == null)
        {
            return;
        }
        final SiteScreen.Result r = a.result();
        if (r.best() == null || !r.moved())
        {
            ColonyNations.LOGGER.info("[colonynations] {}: the generator finds no better land within {} blocks ({}); it stays at {} {}", s.name,
                NationsConfig.RELOCATE_SHIFT.get(), r.best() == null ? r.reason() : "the planned spot looks fine", s.x, s.z);
            return;
        }
        if (regionSettled(service, s.dimension, r.best().x(), r.best().z(), s.id))
        {
            ColonyNations.LOGGER.info("[colonynations] {}: the better land at {} {} lies in a region that already has its settlement; it stays at {} {}",
                s.name, r.best().x(), r.best().z(), s.x, s.z);
            return;
        }
        ColonyNations.LOGGER.info("[colonynations] {} moved from {} {} to {} {} (founding refused its ground: {})", s.name, s.x, s.z, r.best().x(),
            r.best().z(), s.blockedReason);
        s.x = r.best().x();
        s.z = r.best().z();
        s.y = (int) Math.round(r.best().meanSurface());
        s.blockedReason = null; // try the new spot as soon as a player is near
        s.blockedCount = 0;
        s.blockedTick = -1;
        service.markDirty();
    }

    private void found(final NationsService service, final ServerLevel level, final String dim, final String key, final SitePlanner.Site site)
    {
        if (regionSettled(service, dim, site.x(), site.z(), null))
        {
            reject(service, key, "region"); // the region was settled while the site was screened or explored
            return;
        }
        if (key.startsWith(Expansion.KEY) && !Expansion.mayStill(service.state(), service.content(),
            service.state().nation(Expansion.factionOf(key)), dim, site.x(), site.z(), NationsConfig.foundingSettings()))
        {
            // Design 1.7 (D-V164): the faction must still stand, be under its cap and border the region when the checks end.
            reject(service, key, "faction");
            return;
        }
        if (plan(service, level, dim, key, site) == null)
        {
            reject(service, key, "biome");
        }
    }

    /** Creates the abstract settlement and marks its region planned; null (nothing changed) if no culture fits the biome. */
    private Settlement plan(final NationsService service, final ServerLevel level, final String dim, final String key, final SitePlanner.Site site)
    {
        final WorldState state = service.state();
        final int y = TerrainProbe.baseHeight(level, site.x(), site.z());
        final Set<String> tags = TerrainProbe.biomeTags(level, site.x(), y, site.z());
        final Settlement s;
        if (key.startsWith(Expansion.KEY))
        {
            // (found() checked it with Expansion.mayStill just before.)
            s = Founding.foundFor(state, service.content(), site, dim, y, tags, NationsConfig.foundingSettings(),
                state.nation(Expansion.factionOf(key)));
        }
        else
        {
            s = key.startsWith(MinorFactions.KEY)
                ? MinorFactions.found(state, service.content(), site, dim, y, tags, NationsConfig.foundingSettings().relationRadius(),
                    com.aexm.colonynations.overhaul.OverhaulClock.day())
                : Founding.found(state, service.content(), site, dim, y, tags, NationsConfig.foundingSettings());
        }
        if (s == null)
        {
            return null;
        }
        state.plannedRegions.add(key);
        service.markDirty();
        ColonyNations.LOGGER.debug("[colonynations] planned {} ({}) at {} {} in {}", s.name, s.tier.id(), s.x, s.z, dim);
        NeoForge.EVENT_BUS.post(new SettlementPlannedEvent(s.id, s.nation, dim, s.x, s.z));
        // Capitals (spec 08, docs/capitals/design.md 3.1): a new faction's first settlement is its capital.
        com.aexm.colonynations.core.CapitalService.afterFounding(service, s);
        return s;
    }

    /**
     * Spec 10's one settlement per region (overhaul design 1.2 and 1.6): true when regions are on and (x, z) lies in a
     * region that already has its settlement ({@code exceptId}, the settlement being moved, left out). A spot whose region
     * is not generated yet keeps the planner's own rules (overhaul D-V24). Server thread.
     */
    private static boolean regionSettled(final NationsService service, final String dim, final int x, final int z, final String exceptId)
    {
        final RegionRules.Verdict v = RegionRules.settlement(service.state(), null, dim, x, z, exceptId);
        return v != null && v.reason() == RegionRules.Reason.SETTLED;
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
        screening.clear();
        rescreening.clear();
    }

    /** Server stopped: ends the site thread. */
    public void close()
    {
        clear();
        if (worker != null)
        {
            worker.close();
            worker = null;
        }
    }
}
