package com.aexm.colonynations.worldgen;

import com.aexm.colonynations.settlement.Materializer;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.List;

/**
 * The ground-levelling world-gen piece (docs/17-founding-sites.md section 17.8): placed in every overworld biome at
 * step {@code raw_generation} by the biome modifier {@code colonynations:site_flatten}, so it runs once for each newly
 * generated chunk, before lakes, ores, trees and structure pieces. In a chunk within reach of a planned, still abstract
 * AI settlement ({@link SiteFlatten#snapshot}), it cuts or fills each land column of that chunk to
 * {@link SiteFlatten#target} and puts the column's own surface block back on top. It never places a building, never
 * writes outside its own chunk, leaves columns under water alone, does not cut a column below the water surface of a
 * neighbouring column, and leaves a column whose cut would open an underground pocket of water or lava. Existing chunks
 * are never changed.
 */
public final class SiteFlattenFeature extends Feature<NoneFeatureConfiguration>
{
    public SiteFlattenFeature(final Codec<NoneFeatureConfiguration> codec)
    {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<NoneFeatureConfiguration> ctx)
    {
        final SiteFlatten.Snapshot snap = SiteFlatten.snapshot();
        if (snap == null)
        {
            return false;
        }
        final WorldGenLevel level = ctx.level();
        final String dim = level.getLevel().dimension().location().toString();
        // The origin lies in the chunk being decorated (no placement modifiers); UNVERIFIED that it is the chunk's corner.
        final BlockPos origin = ctx.origin();
        return flatten(level, dim, origin.getX() >> 4, origin.getZ() >> 4, snap) > 0;
    }

    /** Flattens chunk (cx, cz) toward the sites that reach it; returns the number of columns changed. */
    public static int flatten(final WorldGenLevel level, final String dim, final int cx, final int cz, final SiteFlatten.Snapshot snap)
    {
        final List<SiteFlatten.Site> sites = SiteFlatten.touching(snap.in(dim), snap.params(), cx, cz);
        if (sites.isEmpty())
        {
            return 0;
        }
        int changed = 0;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = cx << 4; x < (cx << 4) + 16; x++)
        {
            for (int z = cz << 4; z < (cz << 4) + 16; z++)
            {
                if (column(level, sites, snap.params(), x, z, p))
                {
                    changed++;
                }
            }
        }
        return changed;
    }

    private static boolean column(final WorldGenLevel level, final List<SiteFlatten.Site> sites, final SiteFlatten.Params params, final int x,
                                  final int z, final BlockPos.MutableBlockPos p)
    {
        final int natural = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        final int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        if (surfaceY > natural)
        {
            return false; // water (or another liquid) stands on this column: leave it
        }
        int target = SiteFlatten.target(sites, params, x, z, natural);
        if (target == natural)
        {
            return false;
        }
        final BlockState surface = level.getBlockState(p.set(x, natural, z));
        if (!Materializer.natural(surface))
        {
            return false;
        }
        if (target < natural)
        {
            // Never cut below the water of a neighbouring column (in this chunk or the next).
            final int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (final int[] s : steps)
            {
                final int nFloor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + s[0], z + s[1]) - 1;
                final int nSurface = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + s[0], z + s[1]) - 1;
                if (nSurface > nFloor)
                {
                    target = Math.max(target, nSurface);
                }
            }
            if (target >= natural)
            {
                return false;
            }
            for (int y = natural; y > target; y--)
            {
                final BlockState s = level.getBlockState(p.setY(y));
                if (!s.getFluidState().isEmpty() || s.hasBlockEntity())
                {
                    return false; // the cut would open a pocket of water or lava
                }
            }
            for (int y = natural; y > target; y--)
            {
                level.setBlock(p.setY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            level.setBlock(p.setY(target), surface, Block.UPDATE_CLIENTS);
            return true;
        }
        final BlockState below = level.getBlockState(p.set(x, natural - 1, z));
        final BlockState fill = below.isAir() || !below.getFluidState().isEmpty() || below.hasBlockEntity() || !Materializer.natural(below)
            ? Blocks.DIRT.defaultBlockState() : below;
        for (int y = natural + 1; y <= target; y++)
        {
            if (!level.getBlockState(p.setY(y)).canBeReplaced())
            {
                return false;
            }
        }
        level.setBlock(p.setY(natural), fill, Block.UPDATE_CLIENTS);
        for (int y = natural + 1; y < target; y++)
        {
            level.setBlock(p.setY(y), fill, Block.UPDATE_CLIENTS);
        }
        level.setBlock(p.setY(target), surface, Block.UPDATE_CLIENTS);
        return true;
    }
}
