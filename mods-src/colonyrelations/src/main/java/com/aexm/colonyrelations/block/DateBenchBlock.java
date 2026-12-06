package com.aexm.colonyrelations.block;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.core.RelationsService;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Date Bench (spec 6): a wooden bench. Placed inside a colony it becomes a date spot: its position is noted in
 * the colony's save when placed and dropped when removed, so finding one never scans the world.
 */
public class DateBenchBlock extends HorizontalDirectionalBlock
{
    public static final MapCodec<DateBenchBlock> CODEC = simpleCodec(DateBenchBlock::new);
    private static final VoxelShape SEAT = Block.box(0, 6, 0, 16, 8, 16);
    private static final VoxelShape LEGS = Shapes.or(Block.box(1, 0, 1, 3, 6, 3), Block.box(13, 0, 1, 15, 6, 3), Block.box(1, 0, 13, 3, 6, 15),
        Block.box(13, 0, 13, 15, 6, 15));
    private static final VoxelShape NORTH = Shapes.or(SEAT, LEGS, Block.box(0, 8, 13, 16, 16, 15));
    private static final VoxelShape SOUTH = Shapes.or(SEAT, LEGS, Block.box(0, 8, 1, 16, 16, 3));
    private static final VoxelShape WEST = Shapes.or(SEAT, LEGS, Block.box(13, 8, 0, 15, 16, 16));
    private static final VoxelShape EAST = Shapes.or(SEAT, LEGS, Block.box(1, 8, 0, 3, 16, 16));

    public DateBenchBlock(final Properties properties)
    {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec()
    {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context)
    {
        // The seat faces the player who places it, so they can sit down facing out.
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context)
    {
        return switch (state.getValue(FACING))
        {
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
    }

    /** Save key of a bench position; it holds no "|" so no citizen clean-up can ever match it. */
    public static String markKey(final BlockPos pos)
    {
        return "bench@" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    public static BlockPos fromKey(final String key)
    {
        final String[] parts = key.substring("bench@".length()).split(",");
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    @Override
    protected void onPlace(final BlockState state, final Level level, final BlockPos pos, final BlockState old, final boolean moved)
    {
        super.onPlace(state, level, pos, old, moved);
        if (!level.isClientSide() && !old.is(this))
        {
            note(level, pos, true);
        }
    }

    @Override
    protected void onRemove(final BlockState state, final Level level, final BlockPos pos, final BlockState next, final boolean moved)
    {
        if (!level.isClientSide() && !next.is(this))
        {
            note(level, pos, false);
        }
        super.onRemove(state, level, pos, next, moved);
    }

    private static void note(final Level level, final BlockPos pos, final boolean placed)
    {
        try
        {
            final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
            if (colony == null)
            {
                return;
            }
            final RelationsService svc = RelationsService.of(colony);
            if (placed)
            {
                svc.book().setMark(markKey(pos), 1);
            }
            else
            {
                svc.book().clearMark(markKey(pos));
            }
            svc.markDirty();
        }
        catch (final RuntimeException e)
        {
            // A bench must never break block placement; a bench that was not noted is simply not offered for dates.
            ColonyRelations.LOGGER.warn("[colonyrelations] could not note a Date Bench at {}", pos, e);
        }
    }
}
