package com.aexm.colonynations.settlement;

import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Registers a building's beds and block entities (racks, chests, workstations) with the building, the same
 * {@code IBuilding#registerBlockPosition} call that MineColonies' {@code CreativeBuildingStructureHandler#triggerSuccess}
 * makes for every block it pastes.
 * <p>
 * Why this is needed: that handler looks up its building once, when it is created
 * ({@code CreativeBuildingStructureHandler#setupBuilding}, MineColonies 1.1.1420). For a new building the hut block does
 * not exist yet at that moment, so the paste registers nothing: residents had no registered beds and racks were not
 * listed as the building's storage. Upgrades are not affected (the building exists when the handler is made).
 * MineColonies' own lists are sets, so registering a block twice changes nothing.
 */
public final class BlockRegistration
{
    private BlockRegistration()
    {
    }

    /** After pasting {@code bp} with rotation NONE at {@code anchor} (the hut block). Returns blocks registered. */
    public static int pasted(final ServerLevel level, final IBuilding building, final Blueprint bp, final BlockPos anchor)
    {
        final BlockPos min = anchor.subtract(bp.getPrimaryBlockOffset());
        return box(level, building, min, min.offset(bp.getSizeX() - 1, bp.getSizeY() - 1, bp.getSizeZ() - 1));
    }

    /** Over the building's in-world corners (repair for towns founded before this fix). 0 if it has no corners. */
    public static int corners(final ServerLevel level, final IBuilding building)
    {
        final Tuple<BlockPos, BlockPos> c = building.getCorners();
        if (c == null || c.getA() == null || c.getB() == null || c.getA().equals(c.getB()))
        {
            return 0;
        }
        return box(level, building, c.getA(), c.getB());
    }

    private static int box(final ServerLevel level, final IBuilding building, final BlockPos a, final BlockPos b)
    {
        final int minX = Math.min(a.getX(), b.getX());
        final int minY = Math.min(a.getY(), b.getY());
        final int minZ = Math.min(a.getZ(), b.getZ());
        final int maxX = Math.max(a.getX(), b.getX());
        final int maxY = Math.max(a.getY(), b.getY());
        final int maxZ = Math.max(a.getZ(), b.getZ());
        int n = 0;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++)
        {
            for (int z = minZ; z <= maxZ; z++)
            {
                if (!level.hasChunkAt(p.set(x, minY, z)))
                {
                    continue;
                }
                for (int y = minY; y <= maxY; y++)
                {
                    p.set(x, y, z);
                    final BlockState state = level.getBlockState(p);
                    if (!state.isAir() && (state.hasBlockEntity() || state.getBlock() instanceof BedBlock))
                    {
                        building.registerBlockPosition(state, p.immutable(), level);
                        n++;
                    }
                }
            }
        }
        return n;
    }
}
