package com.aexm.colonynations.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Terrain questions asked without loading or generating chunks (planning) or only of chunks that are already loaded
 * (founding). Spec hard constraint: no force-loaded chunks; nothing here calls getChunk on an unloaded chunk.
 */
public final class TerrainProbe
{
    private TerrainProbe()
    {
    }

    /** Biome tags at a block, from the generator's biome source (works for chunks that were never generated). */
    public static Set<String> biomeTags(final ServerLevel level, final int x, final int y, final int z)
    {
        final ServerChunkCache cache = level.getChunkSource();
        final Holder<Biome> biome = cache.getGenerator().getBiomeSource()
            .getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), cache.randomState().sampler());
        final Set<String> tags = new LinkedHashSet<>();
        biome.tags().forEach(t -> tags.add(t.location().toString()));
        return tags;
    }

    /** Planned surface height from the noise generator (no chunk is generated). */
    public static int baseHeight(final ServerLevel level, final int x, final int z)
    {
        final ServerChunkCache cache = level.getChunkSource();
        final ChunkGenerator gen = cache.getGenerator();
        return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, cache.randomState());
    }

    /** True if every chunk touching the square of {@code radius} blocks around (x, z) is loaded right now. */
    public static boolean loaded(final ServerLevel level, final int x, final int z, final int radius)
    {
        for (int cx = (x - radius) >> 4; cx <= (x + radius) >> 4; cx++)
        {
            for (int cz = (z - radius) >> 4; cz <= (z + radius) >> 4; cz++)
            {
                if (!level.hasChunk(cx, cz))
                {
                    return false;
                }
            }
        }
        return true;
    }

    /** True if any structure (village, outpost, ...) starts in or reaches into the square. Loaded chunks only. */
    public static boolean touchesStructure(final ServerLevel level, final int x, final int z, final int radius)
    {
        for (int cx = (x - radius) >> 4; cx <= (x + radius) >> 4; cx++)
        {
            for (int cz = (z - radius) >> 4; cz <= (z + radius) >> 4; cz++)
            {
                final ChunkAccess chunk = level.getChunk(cx, cz);
                for (final Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet())
                {
                    if (e.getValue() != null && e.getValue().isValid())
                    {
                        return true;
                    }
                }
                for (final var refs : chunk.getAllReferences().values())
                {
                    if (refs != null && !refs.isEmpty())
                    {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Height and water statistics of the loaded surface on an 8-block grid. */
    public record Surface(double meanHeight, double roughness, double water, int samples)
    {
    }

    public static Surface surface(final ServerLevel level, final int x, final int z, final int radius)
    {
        int n = 0;
        int wet = 0;
        double sum = 0;
        double sumSq = 0;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx += 8)
        {
            for (int dz = -radius; dz <= radius; dz += 8)
            {
                final int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
                pos.set(x + dx, h - 1, z + dz);
                if (!level.getFluidState(pos).isEmpty())
                {
                    wet++;
                }
                sum += h;
                sumSq += (double) h * h;
                n++;
            }
        }
        final double mean = sum / Math.max(1, n);
        final double var = Math.max(0, sumSq / Math.max(1, n) - mean * mean);
        return new Surface(mean, Math.sqrt(var), (double) wet / Math.max(1, n), n);
    }
}
