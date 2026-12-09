package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.ProvinceCompletedEvent;
import com.aexm.colonynations.api.event.RegionClaimedEvent;
import com.aexm.colonynations.core.EmeraldCountryService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.RegionGenDef;
import com.aexm.colonynations.economy.geo.EmeraldCountry;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.OverhaulPerf;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.region.BiomeProfiles;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.overhaul.region.RegionParams;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.TerrainRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Regions and provinces on the server (spec 10 sections 1.1 and 1.2; docs/overhaul/design.md sections 1.1, 1.2 and
 * 13.3). Per dimension it keeps the saved {@link RegionStore} and one {@link RegionGenerator} that only the
 * {@link RegionWorker} thread uses. Each tick, inside {@code overhaul.budgetMicros}: finished cells are put into the
 * store (at least one a tick), every {@link #PLAN_TICKS} ticks the cells to generate next are queued (cells a test or
 * command asked for, the ring of {@code planRadiusCells} cells around each player, the cells of settlements), and every
 * {@link #OWNERSHIP_TICKS} ticks or after new cells region ownership follows the settlements
 * ({@link RegionStore#refreshOwnership}), posting {@link RegionClaimedEvent} and {@link ProvinceCompletedEvent}.
 * Everything here runs on the server thread except the generation itself. A failure is logged and the tick skipped.
 */
public final class RegionService
{
    public static final int PLAN_TICKS = 100;
    public static final int OWNERSHIP_TICKS = 200;
    /** Cells queued at once per dimension: the queue stays short, so the cells nearest the player go first when he moves. */
    public static final int MAX_QUEUED = 4;
    private static final RegionRules.Stores STORES = RegionService::store;
    /** A dimension's store and generator. */
    static final class Dim
    {
        final ServerLevel level;
        final String id;
        final RegionSavedData saved;
        final RegionStore store;
        RegionGenerator generator;
        List<String> climateIds;
        Content content;
        final Set<Long> pending = new HashSet<>();
        final Set<Long> failed = new HashSet<>();
        final LinkedHashSet<Long> requested = new LinkedHashSet<>();
        final Map<String, String> provinceOwners = new HashMap<>();
        boolean ownershipDue = true;
        boolean ownersKnown;

        Dim(final ServerLevel level, final String id, final RegionSavedData saved, final RegionStore store)
        {
            this.level = level;
            this.id = id;
            this.saved = saved;
            this.store = store;
        }
    }

    private static final Map<String, Dim> DIMS = new LinkedHashMap<>();
    private static final OverhaulPerf PERF = new OverhaulPerf();
    private static final RegionSync SYNC = new RegionSync();
    private static RegionWorker worker;
    private static Set<String> emerald;
    private static int errors;
    /** GameTest hook: replaces a dimension's generator input (null in play). */
    public static volatile TestSource testSource;

    /** Parcel estimates made by a test source's sampler off the region thread (must stay 0). */
    private static final java.util.concurrent.atomic.AtomicLong OFF_THREAD = new java.util.concurrent.atomic.AtomicLong();

    /**
     * What a GameTest generates from instead of the level's own generator (the GameTest world is superflat): its
     * parameters, a sampler (built with {@link RegionSampling#sampler} over the vanilla overworld generator) and a seed.
     */
    public record TestSource(String dimension, RegionParams params, RegionGenerator.Sampler sampler, long seed)
    {
    }

    private RegionService()
    {
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || svc.server() != event.getServer())
        {
            return;
        }
        try
        {
            tick(svc);
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: region tick failed; skipping this tick", e);
            }
        }
    }

    public static void onServerStopped(final ServerStoppedEvent event)
    {
        clear();
    }

    /** Server stop: the next world starts afresh (the stores were saved with their levels). */
    public static void clear()
    {
        if (worker != null)
        {
            worker.close();
            worker = null;
        }
        RegionRules.stores = null;
        com.aexm.colonynations.overhaul.order.MinorFactions.settings = com.aexm.colonynations.overhaul.order.MinorFactions.Settings.off();
        com.aexm.colonynations.overhaul.region.Expansion.settings = com.aexm.colonynations.overhaul.region.Expansion.Settings.off();
        BorderService.clear();
        TierCapService.clear();
        CapitalWallWorks.clear();
        OrderService.clear();
        DiplomacyService.clear();
        DIMS.clear();
        SYNC.clear();
        PERF.reset();
        emerald = null;
        errors = 0;
    }

    static void tick(final NationsService svc)
    {
        // Design 13.1 (D-V15, D-V113): spec 10's daily rules count the overworld's day time, as Colony Nations' days do.
        OverhaulClock.set(svc.server().overworld().getDayTime());
        // Phase 5 (design 8.8): Reliability, grievances, friendship and denouncement need the master switch, not regions.
        DiplomacyService.tick(svc);
        if (!OverhaulConfig.regions())
        {
            RegionRules.stores = null;
            BorderService.off(svc);
            TierCapService.off(svc);
            OrderService.off();
            com.aexm.colonynations.overhaul.order.MinorFactions.settings = com.aexm.colonynations.overhaul.order.MinorFactions.Settings.off();
            com.aexm.colonynations.overhaul.region.Expansion.settings = com.aexm.colonynations.overhaul.region.Expansion.Settings.off();
            return;
        }
        // Phase 6 part 1 (design 9.5): the site watcher plans minor factions' towns on chosen minor sites.
        com.aexm.colonynations.overhaul.order.MinorFactions.settings = OverhaulConfig.minorSettings();
        // Phase 8 part 4 (design 1.7, D-V164): AI factions settle the neutral regions next to their own.
        com.aexm.colonynations.overhaul.region.Expansion.settings = OverhaulConfig.expansionSettings();
        // Phase 2 part 1 (design 1.6, D-V17): the founding checks of other modules read the stores through RegionRules.
        RegionRules.stores = STORES;
        final Content content = svc.content();
        if (content.terrainCosts.isEmpty() || content.regionGen.isEmpty())
        {
            return;
        }
        final long t0 = System.nanoTime();
        final long deadline = t0 + OverhaulConfig.budgetMicros() * 1000L;
        final long ticks = svc.server().getTickCount();
        boolean worked = false;
        if (ticks % PLAN_TICKS == 0)
        {
            final long p0 = System.nanoTime();
            for (final ServerLevel level : svc.server().getAllLevels())
            {
                final Dim d = dim(level, content, false);
                if (d != null)
                {
                    plan(svc, d);
                }
            }
            PERF.add("region.plan", System.nanoTime() - p0);
            worked = true;
        }
        if (worker != null)
        {
            final long a0 = System.nanoTime();
            int applied = 0;
            while (applied == 0 || System.nanoTime() < deadline)
            {
                if (worker.drain(1, RegionService::apply) == 0)
                {
                    break;
                }
                applied++;
            }
            if (applied > 0)
            {
                PERF.add("region.apply", System.nanoTime() - a0);
                worked = true;
            }
        }
        for (final Dim d : DIMS.values())
        {
            if ((d.ownershipDue || ticks % OWNERSHIP_TICKS == 0) && d.store.cellCount() > 0 && (System.nanoTime() < deadline || d.ownershipDue))
            {
                final long o0 = System.nanoTime();
                ownership(svc, d);
                PERF.add("region.ownership", System.nanoTime() - o0);
                worked = true;
            }
        }
        // Phase 2 part 2 (design 2 and 15): culture borders, written into 03's owner map.
        final long b0 = System.nanoTime();
        BorderService.tick(svc, DIMS.values(), deadline, PERF::add);
        if (System.nanoTime() - b0 > 20_000)
        {
            worked = true;
        }
        // Phase 3 part 1 (design 3.3): site tiers' hut caps on players' settlements (AI towns: BuildPlanner).
        final long t1 = System.nanoTime();
        if (OverhaulConfig.tierSettings().enabled())
        {
            TierCapService.tick(svc);
            // Phase 3 part 5b (design 3.5): AI capitals' walls on real ground.
            CapitalWallWorks.tick(svc);
        }
        else
        {
            TierCapService.off(svc);
        }
        if (System.nanoTime() - t1 > 20_000)
        {
            PERF.add("tier.caps", System.nanoTime() - t1);
            worked = true;
        }
        // Phase 3 part 2 (design 4.3): Allegiance and Free Cities, once per overhaul day.
        final long a1 = System.nanoTime();
        OrderService.tick(svc);
        if (System.nanoTime() - a1 > 20_000)
        {
            PERF.add("allegiance.day", System.nanoTime() - a1);
            worked = true;
        }
        final long s0 = System.nanoTime();
        if (SYNC.tick(svc, deadline))
        {
            PERF.add("region.sync", System.nanoTime() - s0);
            worked = true;
        }
        if (worked)
        {
            PERF.tick(System.nanoTime() - t0);
        }
    }

    /** The dimension's store and generator, made on first use (only for levels with players, settlements or requests). */
    private static Dim dim(final ServerLevel level, final Content content, final boolean force)
    {
        final String id = level.dimension().location().toString();
        Dim d = DIMS.get(id);
        if (d == null)
        {
            if (!force && level.players().isEmpty() && !hasSettlement(id))
            {
                return null;
            }
            final RegionParams params = params(id, content);
            final RegionSavedData saved = RegionSavedData.get(level);
            final RegionStore store = saved.attach(params.parcelChunks(), params.cellChunks(), id);
            d = new Dim(level, id, saved, store);
            DIMS.put(id, d);
        }
        if (d.content != content)
        {
            build(d, content);
        }
        return d;
    }

    private static boolean hasSettlement(final String dimension)
    {
        return NationsService.current().map(s -> s.state().settlements.values().stream().anyMatch(x -> dimension.equals(x.dimension))).orElse(false);
    }

    private static RegionParams params(final String dimension, final Content content)
    {
        final TestSource t = testSource;
        final RegionParams base = t != null && t.dimension().equals(dimension) ? t.params() : OverhaulConfig.regionParams();
        return RegionGenDef.weights(content.regionGen.values(), base);
    }

    /** A new generator for the dimension's store and the current content; stored sites are pinned when the data changed. */
    private static void build(final Dim d, final Content content)
    {
        final RegionParams wanted = params(d.id, content);
        if (d.store.cellCount() == 0)
        {
            // geometry is fixed by the first generation in the dimension; until then the config's (or a test's) applies
            d.store.parcelChunks = wanted.parcelChunks();
            d.store.cellChunks = wanted.cellChunks();
        }
        final RegionParams params = wanted.withGeometry(d.store.parcelChunks, d.store.cellChunks);
        final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
        final BiomeProfiles profiles = RegionGenDef.profiles(content.regionGen.values());
        final List<String> climates = RegionSampling.climateIds(content);
        final Set<String> emeraldSet = emerald(d.level.getServer());
        final TestSource t = testSource;
        final boolean test = t != null && t.dimension().equals(d.id);
        final RegionGenerator.Sampler sampler;
        if (test)
        {
            final RegionGenerator.Sampler inner = t.sampler();
            sampler = (px, pz) -> {
                if (worker == null || !worker.onWorkerThread())
                {
                    OFF_THREAD.incrementAndGet();
                }
                return inner.sample(px, pz);
            };
        }
        else
        {
            final ChunkGenerator generator = d.level.getChunkSource().getGenerator();
            final RandomState random = d.level.getChunkSource().randomState();
            sampler = RegionSampling.sampler(generator, random, d.level, params.parcelChunks(), rules, profiles, content, climates, emeraldSet);
        }
        final long seed = seed(test ? t.seed() : d.level.getServer().overworld().getSeed(), d.id);
        final RegionGenerator gen = new RegionGenerator(params, rules, profiles, RegionGenDef.names(content.regionGen.values()), seed, sampler);
        final String signature = gen.signature() + "|" + EmeraldCountry.fingerprint(emeraldSet);
        if (d.store.cellCount() == 0)
        {
            d.store.signature = signature;
        }
        else if (!signature.equals(d.store.signature))
        {
            pin(d.store, gen);
            ColonyNations.LOGGER.info("[colonynations] overhaul: region data or settings changed in {}; the {} cells already generated keep "
                + "their regions and new cells meet them", d.id, d.store.cellCount());
        }
        d.generator = gen;
        d.climateIds = climates;
        d.content = content;
    }

    /** Each stored cell keeps its saved site (or its lack of one), so new cells meet the regions already saved. */
    static void pin(final RegionStore store, final RegionGenerator gen)
    {
        for (final long key : store.cellKeys())
        {
            final int cx = (int) (key >> 32);
            final int cz = (int) key;
            final RegionRecord r = store.region(RegionGenerator.regionId(cx, cz));
            if (r == null)
            {
                gen.pinNone(cx, cz);
            }
            else
            {
                gen.pinSite(cx, cz, r.genX, r.genZ, r.suit, r.hash);
            }
        }
    }

    /** The world seed mixed with the dimension, so the Nether's regions are not the overworld's. */
    public static long seed(final long worldSeed, final String dimension)
    {
        return "minecraft:overworld".equals(dimension) ? worldSeed : com.aexm.colonynations.util.Rng.hash(worldSeed, dimension.hashCode(),
            dimension.length(), "cn_region_dimension");
    }

    private static Set<String> emerald(final MinecraftServer server)
    {
        if (emerald == null)
        {
            emerald = Set.copyOf(EmeraldCountry.scanned() ? EmeraldCountry.biomes() : EmeraldCountryService.scan(server));
        }
        return emerald;
    }

    private static RegionWorker worker()
    {
        if (worker == null)
        {
            worker = new RegionWorker();
        }
        return worker;
    }

    /** Queues the next cells of one dimension. */
    private static void plan(final NationsService svc, final Dim d)
    {
        final RegionWorker w = worker();
        if (w.broken() || d.pending.size() >= MAX_QUEUED)
        {
            return;
        }
        final Map<Long, Integer> wanted = new LinkedHashMap<>();
        for (final long key : d.requested)
        {
            wanted.put(key, -1);
        }
        if (OverhaulConfig.autoPlan())
        {
            final int radius = OverhaulConfig.planRadiusCells();
            for (final ServerPlayer p : d.level.players())
            {
                final int cx = d.store.cellOf(p.chunkPosition().x);
                final int cz = d.store.cellOf(p.chunkPosition().z);
                for (int dx = -radius; dx <= radius; dx++)
                {
                    for (int dz = -radius; dz <= radius; dz++)
                    {
                        // the player's own cell and the ring around it first, then the settlements, then the rest of the rings
                        wanted.merge(RegionGenerator.cellKey(cx + dx, cz + dz), Math.max(Math.abs(dx), Math.abs(dz)) * 2, Math::min);
                    }
                }
            }
            for (final Settlement s : svc.state().settlements.values())
            {
                if (d.id.equals(s.dimension) && s.state != SettlementState.RUIN)
                {
                    wanted.merge(RegionGenerator.cellKey(d.store.cellOf(s.x >> 4), d.store.cellOf(s.z >> 4)), 3, Math::min);
                }
            }
        }
        final List<Map.Entry<Long, Integer>> order = new ArrayList<>(wanted.entrySet());
        order.sort(Map.Entry.comparingByValue());
        for (final Map.Entry<Long, Integer> e : order)
        {
            if (d.pending.size() >= MAX_QUEUED)
            {
                break;
            }
            final long key = e.getKey();
            final int cx = (int) (key >> 32);
            final int cz = (int) key;
            if (d.store.hasCell(cx, cz) || d.pending.contains(key) || d.failed.contains(key))
            {
                d.requested.remove(key);
                continue;
            }
            if (!w.submit(d.id, d.generator, cx, cz))
            {
                return;
            }
            d.pending.add(key);
        }
    }

    private static void apply(final RegionWorker.Answer a)
    {
        final Dim d = DIMS.get(a.dimension());
        if (d == null)
        {
            return;
        }
        final long key = RegionGenerator.cellKey(a.cellX(), a.cellZ());
        d.pending.remove(key);
        d.requested.remove(key);
        if (a.failed() || a.result() == null)
        {
            d.failed.add(key);
            return;
        }
        final List<String> climates = d.climateIds;
        if (d.store.apply(a.result(), i -> i >= 0 && i < climates.size() ? climates.get(i) : ""))
        {
            d.saved.setDirty();
            d.ownershipDue = true;
        }
    }

    /** Region ownership follows the settlements (design 1.2); province owners are compared with the last refresh. */
    private static void ownership(final NationsService svc, final Dim d)
    {
        d.ownershipDue = false;
        final WorldState state = svc.state();
        final List<RegionStore.Holding> holdings = new ArrayList<>();
        for (final Settlement s : state.settlements.values())
        {
            if (!d.id.equals(s.dimension) || s.state == SettlementState.RUIN)
            {
                continue;
            }
            final Nation n = s.nation == null ? null : state.nation(s.nation);
            holdings.add(new RegionStore.Holding(s.id, s.nation, s.name, s.x >> 4, s.z >> 4, s.foundedDay, Outposts.isOutpost(s),
                n != null && s.id.equals(n.capital)));
        }
        final List<RegionStore.Claim> claims = d.store.refreshOwnership(holdings);
        if (!claims.isEmpty())
        {
            d.saved.setDirty();
        }
        for (final RegionStore.Claim c : claims)
        {
            final RegionRecord r = d.store.region(c.region());
            ColonyNations.LOGGER.info("[colonynations] overhaul: region {} ({}) {} {}", r == null ? c.region() : r.name, c.region(),
                c.settlement() != null ? "is held through" : "lost its settlement", c.settlement() != null ? c.settlement() : c.previous());
            NeoForge.EVENT_BUS.post(new RegionClaimedEvent(d.id, c.region(), r == null ? null : r.name, r == null ? null : r.province,
                c.settlement(), c.faction(), c.previous()));
        }
        final java.util.function.Function<String, String> factionOf = id -> {
            final Settlement s = state.settlement(id);
            return s == null ? null : s.nation;
        };
        for (final ProvinceRecord p : d.store.provinces())
        {
            final String owner = d.store.provinceOwner(p, factionOf);
            final String before = d.provinceOwners.get(p.id);
            if (owner == null ? before != null : !owner.equals(before))
            {
                if (owner == null)
                {
                    d.provinceOwners.remove(p.id);
                }
                else
                {
                    d.provinceOwners.put(p.id, owner);
                }
                // the first refresh of a session learns the owners; only later changes are news
                if (d.ownersKnown)
                {
                    NeoForge.EVENT_BUS.post(new ProvinceCompletedEvent(d.id, p.id, p.name, owner, before));
                }
            }
        }
        d.ownersKnown = true;
    }

    // ------------------------------------------------------------------------------------------- queries and hooks

    /** The dimension's store and generator, or null (package: the border service's purchases). */
    static Dim dimOf(final String dimension)
    {
        return DIMS.get(dimension);
    }

    /** The dimension's store, or null when nothing is generated there this session. */
    public static RegionStore store(final String dimension)
    {
        final Dim d = DIMS.get(dimension);
        return d == null ? null : d.store;
    }

    /** The store of a level, made (and loaded) if needed; null while the regions are off or the content not loaded. */
    public static RegionStore storeFor(final ServerLevel level)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || !OverhaulConfig.regions() || svc.content().regionGen.isEmpty() || svc.content().terrainCosts.isEmpty())
        {
            return null;
        }
        final Dim d = dim(level, svc.content(), true);
        return d == null ? null : d.store;
    }

    /** Asks for a cell to be generated soon (commands and GameTests); false when the regions are off. */
    public static boolean request(final ServerLevel level, final int cellX, final int cellZ)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || !OverhaulConfig.regions() || svc.content().regionGen.isEmpty() || svc.content().terrainCosts.isEmpty())
        {
            return false;
        }
        final Dim d = dim(level, svc.content(), true);
        if (d == null)
        {
            return false;
        }
        d.requested.add(RegionGenerator.cellKey(cellX, cellZ));
        return true;
    }

    /** Cells queued or being generated in a dimension. */
    public static int pending(final String dimension)
    {
        final Dim d = DIMS.get(dimension);
        return d == null ? 0 : d.pending.size() + d.requested.size();
    }

    /** Region ownership is refreshed on the next tick (a test or command changed a settlement). */
    public static void markOwnershipDue(final String dimension)
    {
        final Dim d = DIMS.get(dimension);
        if (d != null)
        {
            d.ownershipDue = true;
        }
    }

    /** GameTest hook: forgets a dimension's in-memory state (the saved store stays) so the next use builds it again. */
    public static void forget(final String dimension)
    {
        DIMS.remove(dimension);
    }

    /** GameTest: parcel estimates of a test source made off the region thread (0 when generation never ran on another thread). */
    public static long testSamplesOffThread()
    {
        return OFF_THREAD.get();
    }

    public static OverhaulPerf perf()
    {
        return PERF;
    }

    /** The region layer sender (design 1.3). */
    public static RegionSync sync()
    {
        return SYNC;
    }

    /** The region thread, or null before the first cell was asked for. */
    public static RegionWorker regionWorker()
    {
        return worker;
    }

    /** The faction owning a region: its settlement's faction (design 1.2). */
    public static String owner(final RegionRecord r)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return null;
        }
        return RegionStore.owner(r, id -> {
            final Settlement s = svc.state().settlement(id);
            return s == null ? null : s.nation;
        });
    }

    /** A province's owner (every region held by one faction), or null. */
    public static String provinceOwner(final RegionStore store, final ProvinceRecord p)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || store == null || p == null)
        {
            return null;
        }
        return store.provinceOwner(p, id -> {
            final Settlement s = svc.state().settlement(id);
            return s == null ? null : s.nation;
        });
    }

    /** Dimensions with a store this session, in the order they were made. */
    public static List<String> dimensions()
    {
        return new ArrayList<>(DIMS.keySet());
    }

    /** Sorted resource names of a region with their means (for the command and the API). */
    public static Map<String, Double> resources(final RegionRecord r)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (int i = 0; i < CellResult.RESOURCES.length; i++)
        {
            out.put(CellResult.RESOURCES[i], r.resource(i));
        }
        return out;
    }
}
