package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.api.TrackerSnapshot;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import com.aexm.colonynations.ledger.net.LedgerTrackersPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

/**
 * The pinned trackers on the HUD (spec 09 section 4.3, D-L5, design section 18): layer
 * {@code colonynations:ledger_trackers} above {@code minecraft:boss_overlay} (ground truth section 4), one box per
 * tracker with its label, countdown and progress bar, on the right edge below the status-effect icons by default.
 * NeoForge does not hide modded layers under F1, so the layer returns early when the GUI is hidden or the F3 screen
 * shows (ground truth section 4). Over the chat and inventory screens the boxes are drawn again on top and a click
 * opens the tracker's page in the book. Position, scale and opacity are client options; drawing changes no game state.
 */
public final class TrackerHud
{
    public static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "ledger_trackers");
    static final int WIDTH = 124;
    static final int HEIGHT = 24;
    static final int GAP = 2;
    static final int MARGIN = 2;

    private static List<TrackerSnapshot> trackers = List.of();

    private TrackerHud()
    {
    }

    public static void init(final IEventBus modBus)
    {
        modBus.addListener(RegisterGuiLayersEvent.class, e -> e.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, LAYER, (graphics, delta) -> {
            final Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof ChatScreen || mc.screen instanceof AbstractContainerScreen<?>)
            {
                return; // drawn on top of those screens instead, where it can be clicked
            }
            draw(graphics);
        }));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, e -> {
            if (clickable(e.getScreen()))
            {
                e.getGuiGraphics().pose().pushPose();
                e.getGuiGraphics().pose().translate(0, 0, 400);
                draw(e.getGuiGraphics());
                e.getGuiGraphics().pose().popPose();
            }
        });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonPressed.Pre.class, e -> {
            if (e.getButton() != 0 || !clickable(e.getScreen()))
            {
                return;
            }
            final int i = hit(e.getScreen().width, e.getMouseX(), e.getMouseY());
            if (i >= 0)
            {
                final LinkId link = LinkId.parse(trackers.get(i).link());
                if (link != null)
                {
                    e.setCanceled(true);
                    LedgerClient.openAt(link);
                }
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> trackers = List.of());
    }

    public static void onTrackers(final LedgerTrackersPayload payload)
    {
        trackers = payload.trackers();
    }

    static boolean clickable(final Screen screen)
    {
        return !trackers.isEmpty() && (screen instanceof ChatScreen || screen instanceof AbstractContainerScreen<?>);
    }

    /** Top-left corner of box {@code i} in unscaled screen coordinates (x, y). */
    static int[] corner(final int screenWidth, final int i)
    {
        final double scale = LedgerClientConfig.hudScale();
        final int w = (int) Math.round(WIDTH * scale);
        final int h = (int) Math.round((HEIGHT + GAP) * scale);
        final int x = LedgerClientConfig.hudLeft() ? MARGIN : screenWidth - w - MARGIN;
        return new int[] {x, LedgerClientConfig.hudTop() + i * h};
    }

    /** The tracker under the mouse, or -1. */
    static int hit(final int screenWidth, final double mx, final double my)
    {
        final double scale = LedgerClientConfig.hudScale();
        for (int i = 0; i < trackers.size(); i++)
        {
            final int[] c = corner(screenWidth, i);
            if (mx >= c[0] && mx < c[0] + WIDTH * scale && my >= c[1] && my < c[1] + HEIGHT * scale)
            {
                return i;
            }
        }
        return -1;
    }

    static void draw(final GuiGraphics g)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (trackers.isEmpty() || mc.options.hideGui || mc.gui.getDebugOverlay().showDebugScreen())
        {
            return;
        }
        final Font font = mc.font;
        final double scale = LedgerClientConfig.hudScale();
        final int alpha = (int) Math.round(255 * LedgerClientConfig.hudOpacity());
        final int bg = (Math.max(0, Math.min(255, alpha * 3 / 4)) << 24);
        final int fg = (Math.max(16, Math.min(255, alpha)) << 24);
        for (int i = 0; i < trackers.size(); i++)
        {
            final TrackerSnapshot t = trackers.get(i);
            final int[] c = corner(g.guiWidth(), i);
            g.pose().pushPose();
            g.pose().translate(c[0], c[1], 0);
            g.pose().scale((float) scale, (float) scale, 1f);
            g.fill(0, 0, WIDTH, HEIGHT, bg);
            final String label = font.plainSubstrByWidth(t.label().getString(), WIDTH - 6);
            g.drawString(font, label, 3, 3, fg | 0xFFFFFF, false);
            final String count = t.countdown().getString();
            g.drawString(font, count, WIDTH - 3 - font.width(count), 12, fg | 0xFFD37F, false);
            if (t.progress() >= 0)
            {
                g.fill(3, HEIGHT - 4, WIDTH - 3, HEIGHT - 2, fg | 0x404040);
                g.fill(3, HEIGHT - 4, 3 + Math.round((WIDTH - 6) * t.progress()), HEIGHT - 2, fg | 0x55FF55);
            }
            g.pose().popPose();
        }
    }
}
