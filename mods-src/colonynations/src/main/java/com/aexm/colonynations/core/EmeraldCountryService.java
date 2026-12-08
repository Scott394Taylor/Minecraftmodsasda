package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.economy.geo.EmeraldCountry;
import com.aexm.colonynations.economy.geo.EmeraldPolitics;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.Adjacency;
import com.aexm.colonynations.territory.BorderEffects;
import com.aexm.colonynations.territory.Grid;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Emerald country on the server (Emerald Economy Phase 4b part 1, docs/economy/design.md 5.1, 5.2 and 20.11).
 * <ul>
 *   <li><b>The set.</b> On the first economy tick after a server starts, every biome in the registry is emerald country if
 *   it is in the tag {@code colonynations:emerald_biomes} (shipped with the ten vanilla biomes and Terralith's, the
 *   latter optional) or if its generation settings place an ore feature whose target block is in {@code #c:ores/emerald}
 *   or is emerald ore (NeoForge's {@code Biome#getGenerationSettings} returns the settings after biome modifiers), plus
 *   the config list {@code economy.geography.extraBiomes}.</li>
 *   <li><b>Richness.</b> Each town not yet sampled is sampled from the dimension's biome source at chunk centres, never
 *   by loading a chunk (Rule 5): {@link #CHUNKS_PER_TICK} chunks a tick, so one town takes nine ticks.</li>
 * </ul>
 * Names checked against NeoForge 1.21.1: {@code Biome#getGenerationSettings} and {@code BiomeGenerationSettings#features}
 * (NeoForge repo, branch 1.21.1, patches/net/minecraft/world/level/biome/Biome.java.patch and
 * src/main/java/net/neoforged/neoforge/common/world/BiomeGenerationSettingsBuilder.java:22); {@code PlacedFeature#feature},
 * {@code ConfiguredFeature#config}, {@code ConfiguredFeature#getFeatures}, {@code OreConfiguration#targetStates},
 * {@code OreConfiguration.TargetBlockState#state}, {@code Registry#holders}, {@code Holder#unwrapKey} and
 * {@code Holder#is(TagKey)} (NeoForge 1.21.x javadoc, ForgeJavaDocs-NG). {@code registryOrThrow} and
 * {@code getNoiseBiome} are already used in this mod (TerritoryGameTests, worldgen/TerrainProbe).
 */
public final class EmeraldCountryService
{
    /** Biomes listed as emerald country by data (ten vanilla biomes, Terralith's as optional entries). */
    public static final TagKey<Biome> EMERALD_BIOMES =
        TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "emerald_biomes"));
    /** The common tag of emerald ores (NeoForge's {@code c:ores/emerald}). */
    public static final TagKey<Block> EMERALD_ORES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "ores/emerald"));
    /** Chunk biomes looked up a tick (one row; a town's 81 take nine ticks). */
    public static final int CHUNKS_PER_TICK = 9;
    /**
     * The height richness is sampled at: well above any surface, where the overworld's biome source gives the surface
     * biome (cave biomes lie below the surface). A game choice (D-E32).
     */
    public static final int SAMPLE_Y = 256;

    private static String current;
    private static int done;
    private static int hits;
    private static int total;
    /** Phase 4b part 3 (design 5.3): emerald country at the near-richness sample points, per dimension (memory only). */
    private static final Map<String, Map<Long, Boolean>> GRID = new HashMap<>();
    /** AI factions whose R_near is to be computed again (all of them each dawn). */
    private static final Deque<String> NEAR_DUE = new ArrayDeque<>();
    private static String nearFaction;
    private static NationsService hooked;
    /** Territory adjacencies that carry this server's emerald test (Phase 4b part 4); a new one gets it on the next tick. */
    private static final Set<Adjacency> TESTED = Collections.newSetFromMap(new IdentityHashMap<>());

    private EmeraldCountryService()
    {
    }

    /** Server stop: the next server reads the set again and starts sampling afresh. */
    static void clear()
    {
        EmeraldCountry.reset();
        current = null;
        done = 0;
        hits = 0;
        total = 0;
        GRID.clear();
        TESTED.clear();
        NEAR_DUE.clear();
        nearFaction = null;
        hooked = null;
        EmeraldPolitics.enabled = true;
        BorderEffects.emeraldWeight = 0;
        Goals.resetHooks();
    }

    /** Each tick: reads the set once, then samples one slice of one town. */
    static void tick(final NationsService svc)
    {
        final boolean economy = com.aexm.colonynations.economy.EconomySettings.get().enabled();
        EmeraldPolitics.enabled = economy && (!NationsConfig.loaded() || NationsConfig.ECONOMY_POLITICS.get());
        BorderEffects.emeraldWeight = EmeraldPolitics.enabled && NationsConfig.territory()
            ? (NationsConfig.loaded() ? NationsConfig.ECONOMY_BORDER_WEIGHT.get() : EmeraldPolitics.BORDER_WEIGHT) : 0;
        hook(svc);
        if (!economy)
        {
            return;
        }
        if (!EmeraldCountry.scanned())
        {
            final Set<String> ids = scan(svc.server());
            final int again = EmeraldCountry.applySet(svc.state(), ids);
            if (again > 0)
            {
                ColonyNations.LOGGER.info("Colony Nations economy: emerald country changed, {} towns sample their richness again", again);
                svc.markDirty();
            }
            GRID.clear();
            TESTED.clear(); // the adjacencies get a test over the new samples and count again
            dueAll(svc.state());
        }
        if (sample(svc, CHUNKS_PER_TICK))
        {
            svc.markDirty();
        }
        else if (current == null && BorderEffects.emeraldWeight > 0 && borders(svc, CHUNKS_PER_TICK) > 0)
        {
            return; // this tick's samples went to border chunks
        }
        else if (current == null && EmeraldPolitics.enabled && sampleNear(svc, CHUNKS_PER_TICK))
        {
            svc.markDirty();
        }
    }

    /**
     * Phase 4b part 4 (design 5.3, contested ground): border pressure counts the emerald share of shared borders. Each
     * territory dimension's adjacency gets the emerald test over this service's chunk samples once (and counts its map
     * again); the border chunks it did not know are sampled here, up to {@code budget} a tick, and their regions counted
     * again. Returns the number of chunks sampled.
     */
    static int borders(final NationsService svc, final int budget)
    {
        int used = 0;
        for (final TerritoryService.Dim d : svc.territory().dims().values())
        {
            if (d.engine == null)
            {
                continue;
            }
            final Map<Long, Boolean> grid = GRID.computeIfAbsent(d.id, k -> new HashMap<>());
            if (TESTED.add(d.adjacency))
            {
                d.adjacency.emerald((cx, cz) ->
                {
                    final Boolean e = grid.get(Grid.key(cx, cz));
                    return e == null ? -1 : e ? 1 : 0;
                });
                d.adjacency.rebuild(d.engine.map);
            }
            if (used >= budget)
            {
                continue;
            }
            final List<Long> todo = d.adjacency.drainUnknownEmerald(budget - used);
            if (todo.isEmpty())
            {
                continue;
            }
            final Set<String> set = EmeraldCountry.biomes();
            final Set<Long> regions = new LinkedHashSet<>();
            for (final long k : todo)
            {
                if (!grid.containsKey(k))
                {
                    final String id = biomeAt(d.level, Grid.x(k), Grid.z(k));
                    grid.put(k, id != null && set.contains(id));
                    used++;
                }
                regions.add(Grid.regionKey(Grid.x(k), Grid.z(k)));
            }
            d.adjacency.update(d.engine.map, regions);
        }
        return used;
    }

    /**
     * Phase 4b part 3 (design 5.3): the Goals hooks read this server's record (Mineral Wealth from R_near; an
     * emerald-poor faction's trade and raid weights). Set once per server, put back by {@link #clear()}.
     */
    private static void hook(final NationsService svc)
    {
        if (hooked == svc)
        {
            return;
        }
        hooked = svc;
        Goals.goalHook = (n, goal) -> EmeraldPolitics.MINERAL_WEALTH.equals(goal) && n != null
            ? EmeraldPolitics.mineralFactor(EmeraldPolitics.near(svc.state(), n.id)) : 1.0;
        Goals.actionHook = (n, action) -> n == null ? 1.0 : EmeraldPolitics.actionFactor(svc.state(), n.id, action);
    }

    /** Each dawn (and once the set is read): every AI faction's R_near is computed again, one faction at a time. */
    static void dueAll(final WorldState state)
    {
        NEAR_DUE.clear();
        for (final Nation n : state.nations.values())
        {
            if (n.isAi() && !n.ended())
            {
                NEAR_DUE.add(n.id);
            }
        }
    }

    /**
     * Samples up to {@code budget} near-richness points of the faction being measured (or the next due one) and stores
     * its R_near when every point it does not hold is known. Points are the 4-chunk grid within 24 chunks of its towns in
     * its capital's dimension; held = its territory with the Territory module, else its towns' own squares. Returns true
     * when an R_near was stored.
     */
    static boolean sampleNear(final NationsService svc, final int budget)
    {
        final WorldState state = svc.state();
        Nation n = nearFaction == null ? null : state.nation(nearFaction);
        if (n == null)
        {
            final String next = NEAR_DUE.poll();
            nearFaction = next;
            n = next == null ? null : state.nation(next);
            if (n == null)
            {
                return false;
            }
        }
        final Settlement cap = state.settlement(n.capital);
        final ServerLevel level = cap == null ? null : svc.trade().level(cap.dimension);
        if (!n.isAi() || n.ended() || level == null)
        {
            nearFaction = null;
            return false;
        }
        final List<int[]> towns = new ArrayList<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (cap.dimension.equals(s.dimension))
            {
                towns.add(new int[] {s.x >> 4, s.z >> 4});
            }
        }
        final List<int[]> points = EmeraldPolitics.points(towns, EmeraldPolitics.NEAR_REACH, EmeraldPolitics.NEAR_STEP);
        final EmeraldPolitics.Held held = held(svc, cap.dimension, n.id, towns);
        final Map<Long, Boolean> grid = GRID.computeIfAbsent(cap.dimension, k -> new HashMap<>());
        final Set<String> set = EmeraldCountry.biomes();
        int left = budget;
        for (final int[] p : points)
        {
            final long key = ((long) p[0] << 32) | (p[1] & 0xffffffffL);
            if (grid.containsKey(key) || held.held(p[0], p[1]))
            {
                continue;
            }
            if (left-- <= 0)
            {
                return false;
            }
            final String id = biomeAt(level, p[0], p[1]);
            grid.put(key, id != null && set.contains(id));
        }
        final double r = EmeraldPolitics.near(points, held, (cx, cz) ->
        {
            final Boolean e = grid.get(((long) cx << 32) | (cz & 0xffffffffL));
            return e == null ? -1 : e ? 1 : 0;
        });
        nearFaction = null;
        if (Double.isNaN(r))
        {
            return false;
        }
        com.aexm.colonynations.economy.treasury.MoneyLedger.record(state).near.put(n.id, r);
        return true;
    }

    /** R_near around town chunks at once, without territory (GameTest; the server samples in slices instead). */
    public static double nearNow(final ServerLevel level, final List<int[]> towns)
    {
        final Set<String> set = EmeraldCountry.biomes();
        return EmeraldPolitics.near(EmeraldPolitics.points(towns, EmeraldPolitics.NEAR_REACH, EmeraldPolitics.NEAR_STEP),
            EmeraldPolitics.nearTowns(towns), (cx, cz) ->
            {
                final String id = biomeAt(level, cx, cz);
                return id != null && set.contains(id) ? 1 : 0;
            });
    }

    /** Whether faction {@code id} holds a chunk: its territory when the Territory module runs, else its towns' squares. */
    private static EmeraldPolitics.Held held(final NationsService svc, final String dimension, final String id, final List<int[]> towns)
    {
        final TerritoryService.Dim d = NationsConfig.territory() ? svc.territory().dim(dimension) : null;
        if (d == null || d.engine == null)
        {
            return EmeraldPolitics.nearTowns(towns);
        }
        return (cx, cz) -> id.equals(d.engine.map.ownerAt(cx, cz));
    }

    /** Each dawn, before taxes: the config's mining switch. */
    static void applySettings()
    {
        EmeraldCountry.mining = !NationsConfig.loaded() || NationsConfig.ECONOMY_MINING.get();
    }

    /** Phase 4b part 3, each dawn after taxes: the emerald-poor factions, and every R_near measured again. */
    static void politicsDawn(final NationsService svc)
    {
        final WorldState state = svc.state();
        for (final String c : EmeraldPolitics.dawn(state, state.day))
        {
            ColonyNations.LOGGER.info("Colony Nations economy: faction {} {} emerald-poor on day {}", c.substring(1),
                c.startsWith("+") ? "is now" : "is no longer", state.day);
        }
        if (EmeraldPolitics.enabled && EmeraldCountry.scanned())
        {
            dueAll(state);
        }
    }

    /** The emerald biome ids of this server's biome registry (logged once). */
    public static Set<String> scan(final MinecraftServer server)
    {
        final Set<String> ids = new TreeSet<>();
        int byTag = 0;
        int byOre = 0;
        final Registry<Biome> reg = server.registryAccess().registryOrThrow(Registries.BIOME);
        for (final Iterator<Holder.Reference<Biome>> it = reg.holders().iterator(); it.hasNext(); )
        {
            final Holder.Reference<Biome> h = it.next();
            final String id = h.unwrapKey().map(k -> k.location().toString()).orElse(null);
            if (id == null)
            {
                continue;
            }
            final boolean tag = h.is(EMERALD_BIOMES);
            boolean ore = false;
            try
            {
                ore = placesEmerald(h.value());
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("Colony Nations economy: could not read the features of biome {} ({}); the tag decides", id, e.toString());
            }
            if (tag)
            {
                byTag++;
            }
            if (ore)
            {
                byOre++;
            }
            if (tag || ore)
            {
                ids.add(id);
            }
        }
        if (NationsConfig.loaded())
        {
            for (final String extra : NationsConfig.ECONOMY_EXTRA_BIOMES.get())
            {
                if (extra != null && !extra.isBlank())
                {
                    ids.add(extra.trim());
                }
            }
        }
        ColonyNations.LOGGER.info("Colony Nations economy: {} emerald biomes ({} from the tag, {} place emerald ore): {}", ids.size(), byTag, byOre, ids);
        return ids;
    }

    /** True if the biome's features (after biome modifiers) include an ore feature that places an emerald ore. */
    public static boolean placesEmerald(final Biome biome)
    {
        final List<HolderSet<PlacedFeature>> steps = biome.getGenerationSettings().features();
        for (final HolderSet<PlacedFeature> step : steps)
        {
            for (final Iterator<Holder<PlacedFeature>> it = step.stream().iterator(); it.hasNext(); )
            {
                final ConfiguredFeature<?, ?> top = it.next().value().feature().value();
                if (isEmeraldOre(top))
                {
                    return true;
                }
                for (final Iterator<ConfiguredFeature<?, ?>> nested = top.getFeatures().iterator(); nested.hasNext(); )
                {
                    if (isEmeraldOre(nested.next()))
                    {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isEmeraldOre(final ConfiguredFeature<?, ?> cf)
    {
        if (cf != null && cf.config() instanceof OreConfiguration ore)
        {
            for (final OreConfiguration.TargetBlockState t : ore.targetStates)
            {
                final BlockState s = t.state;
                if (s != null && (s.is(EMERALD_ORES) || s.is(Blocks.EMERALD_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE)))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** Samples up to {@code budget} chunks of the town being sampled (or the next one). Returns true if a town finished. */
    static boolean sample(final NationsService svc, final int budget)
    {
        final WorldState state = svc.state();
        Settlement s = current == null ? null : state.settlement(current);
        if (s == null || s.emeraldRichness >= 0)
        {
            s = next(state);
            current = s == null ? null : s.id;
            done = 0;
            hits = 0;
            total = 0;
            if (s == null)
            {
                return false;
            }
        }
        final ServerLevel level = svc.trade().level(s.dimension);
        if (level == null)
        {
            // Its dimension is not loaded: try another town next tick, this one later.
            current = null;
            return false;
        }
        final Set<String> set = EmeraldCountry.biomes();
        final int side = 2 * EmeraldCountry.RADIUS + 1;
        final int cx0 = (s.x >> 4) - EmeraldCountry.RADIUS;
        final int cz0 = (s.z >> 4) - EmeraldCountry.RADIUS;
        final int end = Math.min(side * side, done + budget);
        for (int i = done; i < end; i++)
        {
            final int cx = cx0 + i / side;
            final int cz = cz0 + i % side;
            final String id = biomeAt(level, cx, cz);
            total++;
            if (id != null && set.contains(id))
            {
                hits++;
            }
        }
        done = end;
        if (done < side * side)
        {
            return false;
        }
        s.emeraldRichness = total == 0 ? 0 : Math.round((double) hits / total * 1000) / 1000.0;
        current = null;
        return true;
    }

    /** The biome id at a chunk's centre from the level's biome source (no chunk is loaded or generated). */
    public static String biomeAt(final ServerLevel level, final int chunkX, final int chunkZ)
    {
        final ServerChunkCache cache = level.getChunkSource();
        final Holder<Biome> b = cache.getGenerator().getBiomeSource().getNoiseBiome(QuartPos.fromBlock(chunkX * 16 + 8),
            QuartPos.fromBlock(SAMPLE_Y), QuartPos.fromBlock(chunkZ * 16 + 8), cache.randomState().sampler());
        return b.unwrapKey().map(k -> k.location().toString()).orElse(null);
    }

    /** A town's richness at once (admin command and GameTest; the server samples in slices instead). */
    public static double richnessNow(final ServerLevel level, final int blockX, final int blockZ)
    {
        return EmeraldCountry.richness((cx, cz) -> biomeAt(level, cx, cz), blockX >> 4, blockZ >> 4, EmeraldCountry.RADIUS);
    }

    /** The next town to sample: any live town whose richness is unknown. */
    private static Settlement next(final WorldState state)
    {
        for (final Settlement s : state.settlements.values())
        {
            if (s.emeraldRichness < 0 && s.state != com.aexm.colonynations.settlement.SettlementState.RUIN)
            {
                return s;
            }
        }
        return null;
    }
}
