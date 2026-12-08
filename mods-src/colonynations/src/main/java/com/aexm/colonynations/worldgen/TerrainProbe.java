package com.aexm.colonynations.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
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
        return biomeTags(cache.getGenerator().getBiomeSource(), cache.randomState(), x, y, z);
    }

    /** Biome tags at a block from any biome source and its random state (the territory benchmark uses the vanilla overworld's). */
    public static Set<String> biomeTags(final BiomeSource source, final RandomState random, final int x, final int y, final int z)
    {
        final Holder<Biome> biome = source.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler());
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

    /**
     * True if a structure piece (village house, outpost, ruin, ...) stands at ground level anywhere in the square.
     * Structures that only pass underneath (mineshafts, strongholds, ancient cities) do not count: their pieces are
     * below the surface, and nearly every chunk is crossed by a mineshaft reference. Loaded chunks only.
     */
    public static boolean touchesStructure(final ServerLevel level, final int x, final int z, final int radius)
    {
        final Set<Structure> nearby = new java.util.HashSet<>();
        for (int cx = (x - radius) >> 4; cx <= (x + radius) >> 4; cx++)
        {
            for (int cz = (z - radius) >> 4; cz <= (z + radius) >> 4; cz++)
            {
                final ChunkAccess chunk = level.getChunk(cx, cz);
                for (final Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet())
                {
                    if (e.getValue() != null && e.getValue().isValid())
                    {
                        nearby.add(e.getKey());
                    }
                }
                for (final var e : chunk.getAllReferences().entrySet())
                {
                    if (e.getValue() != null && !e.getValue().isEmpty())
                    {
                        nearby.add(e.getKey());
                    }
                }
            }
        }
        if (nearby.isEmpty())
        {
            return false;
        }
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx += 8)
        {
            for (int dz = -radius; dz <= radius; dz += 8)
            {
                final int ground = groundTop(level, x + dx, z + dz);
                for (final int dy : new int[] {0, 3})
                {
                    pos.set(x + dx, ground + dy, z + dz);
                    for (final Structure structure : nearby)
                    {
                        if (level.structureManager().getStructureWithPieceAt(pos, structure).isValid())
                        {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Blocks that stand on the ground but are not the ground: tree trunks and crowns, cacti, bamboo, huge mushrooms. */
    /** Trees, cacti, bamboo and huge mushrooms: blocks that stand on the ground but are not ground. */
    public static boolean notGround(final BlockState state)
    {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.CACTUS) || state.is(Blocks.BAMBOO)
            || state.is(Blocks.BROWN_MUSHROOM_BLOCK) || state.is(Blocks.RED_MUSHROOM_BLOCK) || state.is(Blocks.MUSHROOM_STEM);
    }

    /**
     * Y of the top ground block in a loaded column, looking through trees. MOTION_BLOCKING_NO_LEAVES alone stops at
     * tree trunks, which made forest sites look far rougher than they are (Aldford/Darara, 2026-12-05).
     */
    public static int groundTop(final ServerLevel level, final int x, final int z)
    {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        final int min = level.getMinBuildHeight();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        int steps = 0;
        while (y > min && steps++ < 40)
        {
            pos.setY(y);
            final BlockState state = level.getBlockState(pos);
            if (!notGround(state) && (state.blocksMotion() || !state.getFluidState().isEmpty()))
            {
                break;
            }
            y--;
        }
        return y;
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
                final int top = groundTop(level, x + dx, z + dz);
                final int h = top + 1;
                pos.set(x + dx, top, z + dz);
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
