package com.aexm.colonytrade.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/**
 * The trader who leads a caravan. It is only the visible part of a journey: it walks out of the sending town
 * hall (or into the receiving one) where that area is loaded, then disappears. The journey itself, including
 * the cargo, is tracked in the world's saved data, so it continues while nobody is near.
 * <p>
 * It is never saved to the chunk, can't be hurt and has no trades.
 */
public class CaravanTrader extends WanderingTrader
{
    private static final int MAX_AGE_TICKS = 20 * 90;

    private Vec3   walkTarget;
    private int    walkAge;
    private String destination = "";

    public CaravanTrader(final EntityType<? extends WanderingTrader> type, final Level level)
    {
        super(type, level);
        setInvulnerable(true);
        setPersistenceRequired();
    }

    /**
     * Spawns a trader at {@code start} that walks to {@code end} and then disappears.
     * Does nothing if either point is in an unloaded area.
     */
    public static void walk(final ServerLevel level, final BlockPos start, final BlockPos end, final Component name, final String destination)
    {
        if (!level.isLoaded(start) || !level.isLoaded(end))
        {
            return;
        }
        final CaravanTrader trader = ModEntities.CARAVAN_TRADER.get().create(level);
        if (trader == null)
        {
            return;
        }
        final BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, start);
        final BlockPos target = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, end);
        trader.moveTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, level.random.nextFloat() * 360f, 0f);
        trader.walkTarget = Vec3.atBottomCenterOf(target);
        trader.destination = destination;
        trader.setCustomName(name);
        trader.setCustomNameVisible(true);
        level.addFreshEntity(trader);
    }

    @Override
    protected void registerGoals()
    {
        // Replace the wandering trader's goals (trading, drinking potions, wandering) with just these.
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6.0F));
    }

    @Override
    public void tick()
    {
        super.tick();
        if (level().isClientSide)
        {
            return;
        }
        walkAge++;
        if (walkTarget == null || walkAge > MAX_AGE_TICKS || position().distanceToSqr(walkTarget) < 4.0)
        {
            discard();
            return;
        }
        if (walkAge % 20 == 1 || getNavigation().isDone())
        {
            getNavigation().moveTo(walkTarget.x, walkTarget.y, walkTarget.z, 0.7);
        }
    }

    @Override
    public @NotNull InteractionResult mobInteract(final @NotNull Player player, final @NotNull InteractionHand hand)
    {
        if (!level().isClientSide && hand == InteractionHand.MAIN_HAND)
        {
            player.sendSystemMessage(Component.translatable("colonytrade.caravan.greeting", destination));
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean shouldBeSaved()
    {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(final double distance)
    {
        return false;
    }
}
