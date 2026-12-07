package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.buildings.workerbuildings.ITownHallView;
import com.minecolonies.core.client.gui.townhall.AbstractWindowTownHall;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Client hooks, all through NeoForge events: remember the town hall the player right-clicked (town hall pages do
 * not expose their building publicly) and add the Nations bookmark to every MineColonies town hall page.
 */
@EventBusSubscriber(modid = ColonyNations.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents
{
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
        final IBuildingView building = IColonyManager.getInstance().getBuildingView(level.dimension(), event.getPos());
        if (building instanceof ITownHallView townHall)
        {
            lastTownHall = townHall;
        }
    }

    /** Capitals Phase 4 (design 9.3): forget the capital colony when leaving a world. */
    @SubscribeEvent
    public static void onLoggingOut(final net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event)
    {
        CapitalHutClient.clear();
        OutpostClient.clear();
    }

    /** LOWEST: runs after other addons (Colony Trade) so our bookmark layout, which includes theirs, is the final one. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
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
            final BuildingTownHall.View townHall = window instanceof WindowNations page ? page.townHall() : resolveTownHall();
            TownHallTabs.install(window, townHall);
        }
        catch (final RuntimeException e)
        {
            // Never break MineColonies' own window because of the extra bookmark.
            ColonyNations.LOGGER.error("[colonynations] could not add the Nations tab to the town hall window", e);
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
