package com.aexm.colonytrade.supply;

import com.aexm.colonytrade.ColonyTradeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

/**
 * Works out the route between two town halls.
 * <p>
 * The straight line between them is sampled every 32 blocks. Biomes are read from the world generator for
 * chunks that are not loaded, so planning a route never loads or generates chunks. Mostly ocean/river means a
 * sea route, mostly dry land a land route, anything in between a mixed land-and-sea route.
 */
public final class RoutePlanner
{
    private static final int STEP        = 32;
    private static final int MAX_SAMPLES = 512;
    private static final int DAY_TICKS   = 24_000;

    private RoutePlanner()
    {
    }

    public static int distance(final BlockPos a, final BlockPos b)
    {
        final double dx = a.getX() - b.getX();
        final double dz = a.getZ() - b.getZ();
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    public static RouteType plan(final ServerLevel level, final BlockPos from, final BlockPos to)
    {
        final int dist = distance(from, to);
        final int samples = Math.max(2, Math.min(MAX_SAMPLES, dist / STEP));
        final int y = level.getSeaLevel();
        int water = 0;
        for (int i = 0; i <= samples; i++)
        {
            final double t = (double) i / samples;
            final int x = (int) Math.round(from.getX() + (to.getX() - from.getX()) * t);
            final int z = (int) Math.round(from.getZ() + (to.getZ() - from.getZ()) * t);
            final Holder<Biome> biome = level.getBiome(new BlockPos(x, y, z));
            if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER))
            {
                water++;
            }
        }
        final double share = (double) water / (samples + 1);
        if (share >= 0.6)
        {
            return RouteType.SEA;
        }
        return share <= 0.2 ? RouteType.LAND : RouteType.MIXED;
    }

    /**
     * @return travel time in ticks: one Minecraft day per {@code blocksPerDay} blocks (1000 by default), proportional.
     */
    public static int travelTicks(final int distance)
    {
        final long ticks = Math.round((double) distance * DAY_TICKS / ColonyTradeConfig.BLOCKS_PER_DAY.get());
        return (int) Math.min(Integer.MAX_VALUE, Math.max(ColonyTradeConfig.MIN_TRAVEL_SECONDS.get() * 20L, ticks));
    }
}
