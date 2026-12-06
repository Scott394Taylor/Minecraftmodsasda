package com.aexm.colonynations.settlement;

import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.blocks.BlockScarecrow;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Farm fields of AI towns (Scott, 2026-12-06: AI towns can plant what they need when they have the building for it).
 * <p>
 * Why this is needed (MineColonies 1.1.1420): a farm field is a scarecrow block ({@code minecolonies:blockhutfield})
 * that the colony registers in {@code BlockScarecrow#setPlacedBy} (also called by Structurize's paste,
 * {@code PlacementHandlers#handleBlockPlacement}) or when a player right-clicks it ({@code BlockScarecrow#useItemOn}).
 * {@code setPlacedBy} only finds the colony if the spot is already claimed; a hut pasted at the edge of a town claims
 * its chunks after the paste ({@code onUpgradeComplete}), so its built-in field can be missed. {@link #registerIn} does
 * the registration a right-click would have done. And a farmer only claims a field that has a seed
 * ({@code BuildingFarmer.FarmerFieldsModule#canAssignExtensionOverride}), which a player picks in the field window: in
 * an AI town nobody does, so without Colony Nations its farmer never plants anything.
 */
public final class FarmFields
{
    /** Buildings already searched for built-in fields this session (colony, position, level). */
    private static final Set<String> SCANNED = Collections.synchronizedSet(new HashSet<>());

    private FarmFields()
    {
    }

    /** {@link #registerInBuilding} once per building and building level per session. Returns fields added. */
    public static int registerOnce(final IColony colony, final ServerLevel level, final IBuilding building)
    {
        final String key = colony.getDimension().location() + "/" + colony.getID() + "/" + building.getPosition().asLong() + "/" + building.getBuildingLevel();
        if (!SCANNED.add(key))
        {
            return 0;
        }
        return registerInBuilding(colony, level, building);
    }

    /** Forget which buildings were searched (tests). */
    public static void forgetScans()
    {
        SCANNED.clear();
    }

    /** Every farm field the colony knows. */
    public static List<FarmField> all(final IColony colony)
    {
        final List<FarmField> out = new ArrayList<>();
        for (final IBuildingExtension e : colony.getServerBuildingManager().getBuildingExtensions(x -> x instanceof FarmField))
        {
            out.add((FarmField) e);
        }
        return out;
    }

    /** Fields claimed by this building. */
    public static int ownedBy(final List<FarmField> fields, final IBuilding building)
    {
        int n = 0;
        for (final FarmField f : fields)
        {
            if (building.getID().equals(f.getBuildingId()))
            {
                n++;
            }
        }
        return n;
    }

    /** Fields nobody claimed yet that have a seed (a farmer with room claims one on its next colony tick). */
    public static int freeSeeded(final List<FarmField> fields)
    {
        int n = 0;
        for (final FarmField f : fields)
        {
            if (!f.isTaken() && !f.getSeed().isEmpty())
            {
                n++;
            }
        }
        return n;
    }

    /** The ground a field works (scarecrow plus its radius in each direction). */
    public static Layout.Box box(final FarmField f)
    {
        final BlockPos p = f.getPosition();
        return Layout.Box.of(p.getX() - f.getRadius(Direction.WEST), p.getZ() - f.getRadius(Direction.NORTH), p.getX() + f.getRadius(Direction.EAST),
            p.getZ() + f.getRadius(Direction.SOUTH));
    }

    public static boolean isScarecrowBase(final BlockState state)
    {
        return state.is(ModBlocks.blockScarecrow) && state.hasProperty(BlockScarecrow.HALF) && state.getValue(BlockScarecrow.HALF) == DoubleBlockHalf.LOWER;
    }

    /** True if the blueprint contains a scarecrow (a farm field). */
    public static boolean hasScarecrow(final Blueprint bp)
    {
        for (final BlockState s : bp.getPalette())
        {
            if (s != null && s.is(ModBlocks.blockScarecrow))
            {
                return true;
            }
        }
        return false;
    }

    /** Registers the building's own scarecrows (fields built into its blueprint). Returns fields added. */
    public static int registerInBuilding(final IColony colony, final ServerLevel level, final IBuilding building)
    {
        final Tuple<BlockPos, BlockPos> c = building.getCorners();
        if (c == null || c.getA() == null || c.getB() == null || c.getA().equals(c.getB()))
        {
            return 0;
        }
        return registerIn(colony, level, c.getA(), c.getB());
    }

    /** Registered fields whose scarecrow is inside the box (inclusive). */
    public static int inBox(final IColony colony, final BlockPos a, final BlockPos b)
    {
        int n = 0;
        for (final FarmField f : all(colony))
        {
            final BlockPos p = f.getPosition();
            if (p.getX() >= Math.min(a.getX(), b.getX()) && p.getX() <= Math.max(a.getX(), b.getX()) && p.getY() >= Math.min(a.getY(), b.getY())
                && p.getY() <= Math.max(a.getY(), b.getY()) && p.getZ() >= Math.min(a.getZ(), b.getZ()) && p.getZ() <= Math.max(a.getZ(), b.getZ()))
            {
                n++;
            }
        }
        return n;
    }

    /** Registers every scarecrow in the box (inclusive) that the colony does not know yet. Returns fields added. */
    public static int registerIn(final IColony colony, final ServerLevel level, final BlockPos a, final BlockPos b)
    {
        final List<FarmField> known = all(colony);
        int n = 0;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = Math.min(a.getX(), b.getX()); x <= Math.max(a.getX(), b.getX()); x++)
        {
            for (int z = Math.min(a.getZ(), b.getZ()); z <= Math.max(a.getZ(), b.getZ()); z++)
            {
                if (!level.hasChunkAt(p.set(x, a.getY(), z)))
                {
                    continue;
                }
                for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++)
                {
                    p.set(x, y, z);
                    if (!isScarecrowBase(level.getBlockState(p)))
                    {
                        continue;
                    }
                    final BlockPos pos = p.immutable();
                    if (known.stream().anyMatch(f -> f.getPosition().equals(pos)))
                    {
                        continue;
                    }
                    final FarmField field = FarmField.create(pos, level);
                    if (field != null && colony.getServerBuildingManager().addBuildingExtension(field))
                    {
                        known.add(field);
                        n++;
                    }
                }
            }
        }
        return n;
    }
}
