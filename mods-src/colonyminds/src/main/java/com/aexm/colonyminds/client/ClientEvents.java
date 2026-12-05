package com.aexm.colonyminds.client;

import com.aexm.colonyminds.ColonyMinds;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.core.client.gui.citizen.AbstractWindowCitizen;
import com.minecolonies.core.client.gui.citizen.MainWindowCitizen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Client-side hooks, all through NeoForge events: the Mind bookmark on citizen windows, and speech bubbles.
 */
@EventBusSubscriber(modid = ColonyMinds.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents
{
    /**
     * The citizen whose window was opened last. Citizen windows always open on the main page, which exposes its
     * citizen publicly ({@link MainWindowCitizen#getCitizen()}); the other pages keep it in a protected field.
     */
    private static ICitizenDataView lastCitizen;

    private ClientEvents()
    {
    }

    @SubscribeEvent
    public static void onScreenInit(final ScreenEvent.Init.Post event)
    {
        if (!(event.getScreen() instanceof BOScreen screen))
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
            if (lastCitizen != null)
            {
                MindTab.install(window, lastCitizen);
            }
        }
        catch (final RuntimeException e)
        {
            // Never break MineColonies' own window because of the extra bookmark.
            ColonyMinds.LOGGER.error("[colonyminds] could not add the Mind tab to the citizen window", e);
        }
    }

    @SubscribeEvent
    public static void onRenderLiving(final RenderLivingEvent.Post<?, ?> event)
    {
        SpeechBubbles.onRenderLiving(event);
    }
}
