package com.aexm.colonyminds.pathing;

import com.minecolonies.core.entity.pathfinding.MNode;
import com.minecolonies.core.entity.pathfinding.PathfindingUtils;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobMoveToLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.NotNull;

/**
 * MineColonies' "walk to a position" path job plus hazard costs.
 * <p>
 * Overrides only {@code modifyCost}, the per-node hook MineColonies calls after its own cost
 * ({@code AbstractPathJob#exploreInDirection}). Runs on MineColonies' pathfinding thread: it reads only the
 * job's own block cache ({@code cachedBlockLookup}) and the immutable {@link HazardContext}.
 */
public class HazardPathJobMoveToLocation extends PathJobMoveToLocation
{
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final HazardContext context;

    public HazardPathJobMoveToLocation(
        final Level world, @NotNull final BlockPos start, @NotNull final BlockPos end, final int range, final Mob entity, final HazardContext context)
    {
        super(world, start, end, range, entity);
        this.context = context;
    }

    @Override
    protected double modifyCost(
        final double cost, final MNode parent, final boolean swimstart, final boolean swimming,
        final int x, final int y, final int z, final BlockState state, final BlockState below)
    {
        final double base = super.modifyCost(cost, parent, swimstart, swimming, x, y, z, state, below);
        if (context == HazardContext.NONE)
        {
            return base;
        }
        final HazardCostModel.NodeFacts facts = new HazardCostModel.NodeFacts(
            countAdjacentDanger(x, y, z),
            lavaWithin2(x, y, z),
            isWater(state) && isWater(cachedBlockLookup.getBlockState(x, y + 1, z)),
            isWater(state) && !state.getFluidState().isSource(),
            parent == null ? 0 : parent.y - y,
            fallingBlockAbove(x, y, z),
            below.getBlock() instanceof FarmBlock || state.getBlock() instanceof CropBlock,
            false, // dark check: light reads off the server thread are not proven safe (UNVERIFIED), off until tested
            context.thunder() && isOpenSky(x, y, z),
            threatSum(x, y, z),
            context.memory().getOrDefault(HazardMap.cellKey(x, y, z), 0f));
        return base + HazardCostModel.extraCost(facts, context.weights(), context.riskMultiplier(), context.isGuard());
    }

    private int countAdjacentDanger(final int x, final int y, final int z)
    {
        int n = 0;
        for (final int[] s : SIDES)
        {
            final BlockState feet = cachedBlockLookup.getBlockState(x + s[0], y, z + s[1]);
            if (PathfindingUtils.isDangerous(feet) || feet.getFluidState().is(FluidTags.LAVA))
            {
                n++;
            }
        }
        return n;
    }

    private boolean lavaWithin2(final int x, final int y, final int z)
    {
        for (int dx = -2; dx <= 2; dx++)
        {
            for (int dz = -2; dz <= 2; dz++)
            {
                if (cachedBlockLookup.getBlockState(x + dx, y, z + dz).getFluidState().is(FluidTags.LAVA)
                    || cachedBlockLookup.getBlockState(x + dx, y - 1, z + dz).getFluidState().is(FluidTags.LAVA))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean fallingBlockAbove(final int x, final int y, final int z)
    {
        final BlockState above = cachedBlockLookup.getBlockState(x, y + 2, z);
        return above.getBlock() instanceof FallingBlock && cachedBlockLookup.getBlockState(x, y + 1, z).isAir();
    }

    /** Cheap open-sky test inside the cached area: no solid block in the next 24 blocks up. */
    private boolean isOpenSky(final int x, final int y, final int z)
    {
        for (int dy = 2; dy < 26; dy++)
        {
            if (!cachedBlockLookup.getBlockState(x, y + dy, z).isAir())
            {
                return false;
            }
        }
        return true;
    }

    private double threatSum(final int x, final int y, final int z)
    {
        double sum = 0;
        for (final HazardContext.Threat t : context.threats())
        {
            final double dx = t.x() - x;
            final double dy = t.y() - y;
            final double dz = t.z() - z;
            sum += t.relativeWeight() * HazardCostModel.threatFalloff(Math.sqrt(dx * dx + dy * dy + dz * dz), t.radius());
        }
        return sum;
    }

    private static boolean isWater(final BlockState state)
    {
        final FluidState fluid = state.getFluidState();
        return fluid.is(FluidTags.WATER);
    }
}
