package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.core.client.gui.citizen.AbstractWindowCitizen;
import com.minecolonies.core.client.gui.citizen.MainWindowCitizen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Adds the Relationships bookmark to MineColonies' citizen windows after they are built, through NeoForge's
 * ScreenEvent and BlockUI's public Loader: no Mixin. MineColonies has no supported tab API for citizen windows
 * (Ground Truth §1), so this replaces the spec's "minimal Mixin (MindOfTheColony pattern)".
 * If anything fails the bookmark is disabled for the session, logged once, and the window is left untouched.
 */
@EventBusSubscriber(modid = ColonyRelations.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents
{
    /** Citizen windows always open on the main page, the only one that exposes its citizen publicly. */
    private static ICitizenDataView lastCitizen;
    private static boolean disabled;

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
}
