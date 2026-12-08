package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.government.Climates;
import com.aexm.colonynations.overhaul.region.BiomeProfiles;
import com.aexm.colonynations.overhaul.region.ParcelSample;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.territory.TerrainRules;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The parcel estimate of region generation (docs/overhaul/design.md section 1.1 "Units"): at a parcel's centre block,
 * the generator's planned surface ({@code WORLD_SURFACE_WG}) and ocean floor ({@code OCEAN_FLOOR_WG}) through
 * {@code ChunkGenerator#getBaseHeight}, and the noise biome at the surface through {@code BiomeSource#getNoiseBiome}
 * with the level's {@link RandomState}. These are the planning calls the territory and site threads already make
 * ({@code core/TerrainWorker}, {@code worldgen/TerrainProbe}); no chunk is loaded or generated. The biome gives 03's
 * terrain rule, the region profile, 01's climate and whether it is emerald country (the Economy module's set, read the
 * same way as {@code core/EmeraldCountryService}).
 */
public final class RegionSampling
{
    private RegionSampling()
    {
    }

    /** Climate ids in the content's order; a sample stores the index (at most 255). */
    public static List<String> climateIds(final Content content)
    {
        return new ArrayList<>(content.climates.keySet());
    }

    /**
     * A sampler over one generator. Everything it captures is read-only, so it may run on the region thread. The
     * content is the snapshot the generator was built from (a datapack reload builds a new sampler).
     */
    public static RegionGenerator.Sampler sampler(final ChunkGenerator generator, final RandomState random, final LevelHeightAccessor heights,
                                                  final int parcelChunks, final TerrainRules rules, final BiomeProfiles profiles,
                                                  final Content content, final List<String> climateIds, final Set<String> emeraldBiomes)
    {
        final BiomeSource source = generator.getBiomeSource();
        final int half = parcelChunks * 8;
        final int size = parcelChunks * 16;
        return (px, pz) -> {
            final int x = px * size + half;
            final int z = pz * size + half;
            final int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
            final int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
            final Holder<Biome> biome = source.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(surface), QuartPos.fromBlock(z), random.sampler());
            final Set<String> tags = new HashSet<>();
            biome.tags().forEach(t -> tags.add(t.location().toString()));
            final String id = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
            final int rule = rules.classify(tags, surface, floor);
            final int profile = profiles.classify(tags);
            final int climate = Math.max(0, climateIds.indexOf(Climates.classify(content, tags)));
            return ParcelSample.pack(rule, profile, climate, emeraldBiomes.contains(id), surface, surface - floor);
        };
    }
}
