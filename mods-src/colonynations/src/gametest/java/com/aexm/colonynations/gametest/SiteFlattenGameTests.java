package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.worldgen.SiteFlatten;
import com.aexm.colonynations.worldgen.SiteFlattenFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/**
 * The ground-levelling world-gen piece (docs/17-founding-sites.md section 17.8), on the real server:
 * <ol>
 *   <li>the placed feature {@code colonynations:site_flatten} is registered and the biome modifier added it to the
 *       plains biome's {@code raw_generation} step;</li>
 *   <li>run on a chunk with a hill (0 to 7 blocks above the ground, grass on stone) beside a planned site, it brings the
 *       core within 1 block of the site's height with grass on top, and does not cut the column beside a water
 *       block below that water's surface.</li>
 * </ol>
 * The test calls the feature's column code on the loaded level (a {@code ServerLevel} is a {@code WorldGenLevel});
 * in play it runs on chunks being generated.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SiteFlattenGameTests
{
    private static final int X = 530_000;
    private static final int Z = 0;

    private SiteFlattenGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] site flatten: {}", line);
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_siteflatten")
    public static void aPlannedSiteIsSmoothedInANewChunk(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "site_flatten");
        final Holder<PlacedFeature> placed = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).getHolder(id).orElse(null);
        if (placed == null)
        {
            throw new GameTestAssertException("placed feature " + id + " is not registered");
        }
        final Biome plains = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        final List<net.minecraft.core.HolderSet<PlacedFeature>> steps = plains.getGenerationSettings().features();
        final int raw = GenerationStep.Decoration.RAW_GENERATION.ordinal();
        if (steps.size() <= raw || steps.get(raw).stream().noneMatch(h -> h.is(id)))
        {
            throw new GameTestAssertException("the biome modifier did not add " + id + " to plains at raw_generation");
        }
        note("registered and added to plains at raw_generation");

        final int cx = X >> 4;
        final int cz = Z >> 4;
        level.setChunkForced(cx, cz, true);
        try
        {
            level.getChunk(cx, cz);
            final int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, X, Z) - 1;
            final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            // A hill rising east: column x = X + i stands i / 2 blocks above the ground (0..7), stone under grass.
            for (int i = 0; i < 16; i++)
            {
                final int h = i / 2;
                for (int z = Z; z < Z + 16; z++)
                {
                    for (int y = ground; y <= ground + h; y++)
                    {
                        level.setBlock(p.set(X + i, y, z), y == ground + h ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
                    }
                }
            }
            // A water block on top of the hill at (X + 13, Z + 4), surface ground + 6.
            final int waterY = ground + 6;
            level.setBlock(p.set(X + 13, waterY, Z + 4), Blocks.WATER.defaultBlockState(), 2);
            final SiteFlatten.Snapshot snap = new SiteFlatten.Snapshot(
                Map.of(level.dimension().location().toString(), List.of(new SiteFlatten.Site(X + 8, Z + 8, ground))), new SiteFlatten.Params(40, 16, 1));
            final int changed = SiteFlattenFeature.flatten(level, level.dimension().location().toString(), cx, cz, snap);
            note("columns changed: " + changed + ", ground " + ground);
            if (changed <= 0)
            {
                throw new GameTestAssertException("no column changed");
            }
            final int far = top(level, X + 15, Z + 12, ground);
            if (far > ground + 1)
            {
                throw new GameTestAssertException("the hill's top column is at " + far + ", more than 1 above the site's height " + ground);
            }
            if (!level.getBlockState(p.set(X + 15, far, Z + 12)).is(Blocks.GRASS_BLOCK))
            {
                throw new GameTestAssertException("the cut column has no grass on top: " + level.getBlockState(p));
            }
            if (!level.getFluidState(p.set(X + 13, waterY, Z + 4)).isSource())
            {
                throw new GameTestAssertException("the water block is gone");
            }
            final int beside = top(level, X + 14, Z + 4, ground);
            if (beside < waterY)
            {
                throw new GameTestAssertException("the column beside the water was cut to " + beside + ", below the water at " + waterY);
            }
            note("hill top now " + far + ", column beside the water " + beside + " (water at " + waterY + ")");
            helper.succeed();
        }
        finally
        {
            level.setChunkForced(cx, cz, false);
        }
    }

    /** Y of the highest non-air block of a column, scanning down from 20 above the ground. */
    private static int top(final ServerLevel level, final int x, final int z, final int ground)
    {
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, ground + 20, z);
        while (p.getY() > ground - 10 && level.getBlockState(p).isAir())
        {
            p.move(0, -1, 0);
        }
        return p.getY();
    }
}
