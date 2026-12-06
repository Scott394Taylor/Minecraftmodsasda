package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.buildings.workerbuildings.ITownHallView;
import com.minecolonies.core.client.gui.citizen.AbstractWindowCitizen;
import com.minecolonies.core.client.gui.citizen.MainWindowCitizen;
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
import org.jetbrains.annotations.Nullable;

/**
 * Adds the Relationships bookmark to MineColonies' citizen windows after they are built, through NeoForge's
 * ScreenEvent and BlockUI's public Loader: no Mixin. MineColonies has no supported tab API for citizen windows
 * (Ground Truth §1), so this replaces the spec's "minimal Mixin (MindOfTheColony pattern)".
 * If anything fails the bookmark is disabled for the session, logged once, and the window is left untouched.
 * <p>
 * Phase 4: the Social bookmark on the town hall's pages ({@link SocialTab}), same rules. Town hall pages do not expose
 * their building publicly, so the town hall the player right-clicked is remembered (as Colony Nations does).
 */
@EventBusSubscriber(modid = ColonyRelations.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents
{
    /** Citizen windows always open on the main page, the only one that exposes its citizen publicly. */
    private static ICitizenDataView lastCitizen;
    private static boolean disabled;
    private static ITownHallView lastTownHall;
    private static boolean socialDisabled;

    private ClientEvents()
    {
    }

    @SubscribeEvent
    public static void onScreenInit(final ScreenEvent.Init.Post event)
    {
        if (disabled || !(event.getScreen() instanceof BOScreen screen))
        {
            return;
        }
        final BOWindow window = screen.getWindow();
        if (!(window instanceof AbstractWindowCitizen))
        {
            return;
        }
        try
        {
            if (window instanceof MainWindowCitizen main)
            {
                lastCitizen = main.getCitizen();
            }
            if (window instanceof WindowCitizenRelations own)
            {
                lastCitizen = own.citizenView();
            }
            if (lastCitizen != null)
            {
                RelationsTab.install(window, lastCitizen);
            }
        }
        catch (final RuntimeException | LinkageError e)
        {
            disabled = true;
            ColonyRelations.LOGGER.error("[colonyrelations] could not add the Relationships tab to the citizen window; tab disabled for this session", e);
        }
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

    /** LOWEST: after Colony Trade's listener, so our layout (which includes theirs) wins; see SocialTab for Nations. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTownHallInit(final ScreenEvent.Init.Post event)
    {
        if (socialDisabled || !(event.getScreen() instanceof BOScreen screen) || !(screen.getWindow() instanceof AbstractWindowTownHall window))
        {
            return;
        }
        try
        {
            SocialTab.install(window, window instanceof WindowSocial page ? page.townHall() : townHall());
        }
        catch (final RuntimeException | LinkageError e)
        {
            socialDisabled = true;
            ColonyRelations.LOGGER.error("[colonyrelations] could not add the Social tab to the town hall window; tab disabled for this session"
                + " (/colonyrelations social still opens it)", e);
        }
    }

    static void rememberTownHall(final ITownHallView townHall)
    {
        lastTownHall = townHall;
    }

    /** The town hall last right-clicked, else the one of the colony the player stands in. */
    @Nullable
    static BuildingTownHall.View townHall()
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
