package com.aexm.colonytrade.client;

import com.aexm.colonytrade.ColonyTrade;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.buildings.workerbuildings.ITownHallView;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.util.constant.BuildingConstants;
import com.minecolonies.core.client.gui.townhall.AbstractWindowTownHall;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;

/**
 * Client-side hooks, all through NeoForge events:
 * <ul>
 *     <li>right-clicking an unclaimed town hall while already owning a colony opens our founding window;</li>
 *     <li>every MineColonies town hall page gets the Trade bookmark.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ColonyTrade.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents
{
    /** The town hall the player last right-clicked; town hall pages don't expose their building publicly. */
    private static ITownHallView lastTownHall;

    private ClientEvents()
    {
    }

    @SubscribeEvent
    public static void onRightClickBlock(final PlayerInteractEvent.RightClickBlock event)
    {
        final Level level = event.getLevel();
        if (!level.isClientSide() || event.getHand() != InteractionHand.MAIN_HAND)
        {
            return;
        }

        final BlockPos pos = event.getPos();
        final IBuildingView building = IColonyManager.getInstance().getBuildingView(level.dimension(), pos);
        if (building instanceof ITownHallView townHall)
        {
            lastTownHall = townHall;
            return;
        }

        if (building != null || level.getBlockState(pos).getBlock() != ModBlocks.blockHutTownHall)
        {
            return;
        }

        // Unclaimed town hall. First colony, or sneaking (e.g. to reach delete/abandon): MineColonies' own flow.
        final Player player = event.getEntity();
        if (player.isShiftKeyDown() || IColonyManager.getInstance().getIColonyByOwner(level, player) == null)
        {
            return;
        }
        if (level.getBlockEntity(pos) instanceof AbstractTileEntityColonyBuilding hut
            && hut.getPositionedTags().getOrDefault(BlockPos.ZERO, List.of()).contains(BuildingConstants.DEACTIVATED))
        {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        new WindowFoundColony(pos).open();
    }

    @SubscribeEvent
    public static void onScreenInit(final ScreenEvent.Init.Post event)
    {
        if (!(event.getScreen() instanceof BOScreen screen))
        {
            return;
        }
        final BOWindow window = screen.getWindow();
        if (!(window instanceof AbstractWindowTownHall))
        {
            return;
        }

        try
        {
            final BuildingTownHall.View townHall = window instanceof TradeDataListener page ? page.getTownHall() : resolveTownHall();
            TownHallTabs.install(window, townHall);
        }
        catch (final RuntimeException e)
        {
            // Never break MineColonies' own window because of the extra bookmark.
            ColonyTrade.LOGGER.error("[colonytrade] could not add the Trade tab to the town hall window", e);
        }
    }

    static void rememberTownHall(final ITownHallView townHall)
    {
        lastTownHall = townHall;
    }

    private static BuildingTownHall.View resolveTownHall()
    {
        if (lastTownHall instanceof BuildingTownHall.View view && view.getColony() != null)
        {
            return view;
        }

        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null)
        {
            return null;
        }
        final IColonyView colony = IColonyManager.getInstance().getColonyView(mc.level, mc.player.blockPosition());
        if (colony != null && colony.getClientBuildingManager().getTownHall() instanceof BuildingTownHall.View view)
        {
            return view;
        }
        return null;
    }
}
