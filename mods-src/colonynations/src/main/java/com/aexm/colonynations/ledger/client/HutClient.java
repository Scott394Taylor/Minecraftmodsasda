package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.book.HutAction;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.core.client.render.worldevent.HighlightManager;
import com.minecolonies.core.client.render.worldevent.highlightmanager.TimedBoxRenderData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.time.Duration;

/**
 * The book's hut button on the client (Phase 3c part 2, D-L2, D-L33). Within {@link HutAction#RANGE} blocks of the hut
 * and with the colony's view on this client, "Open" closes the book and opens MineColonies' own hut window
 * ({@code IBuildingView#openGui(false)}, IBuildingView.java:143 at tag v1.21.1-1.1.1420). Otherwise "Locate" closes
 * the book, outlines the hut for a minute with MineColonies' own highlight (as its "locate items" button does,
 * WindowHutAllInventory.java:123-144) and says in chat how far and which way it is.
 */
final class HutClient
{
    /** Our key in MineColonies' highlight manager: a new locate replaces the last one. */
    static final String HIGHLIGHT = "colonynations_ledger_locate";
    /** How long the outline stays. */
    static final Duration HIGHLIGHT_TIME = Duration.ofSeconds(60);
    /** Outline colour, ARGB (half-transparent gold). */
    static final int HIGHLIGHT_COLOUR = 0x80FFAA00;

    private HutClient()
    {
    }

    /** True when the player stands close enough to the hut to use its window now. */
    static boolean inRange(final HutAction hut)
    {
        final LocalPlayer p = Minecraft.getInstance().player;
        return p != null && hut.inRange(p.level().dimension().location().toString(), p.getX(), p.getY(), p.getZ());
    }

    /** The button's label as the page is drawn (the book is a screen, so the player does not move while it is open). */
    static Component label(final HutAction hut)
    {
        return Component.translatable(inRange(hut) && view(hut) != null ? "colonynations.ledger.huts.open" : "colonynations.ledger.huts.locate");
    }

    /** The button was clicked: open the hut window if it is in range, else locate it. */
    static void click(final WindowLedger book, final HutAction hut)
    {
        final IBuildingView view = inRange(hut) ? view(hut) : null;
        book.close();
        if (view != null)
        {
            view.openGui(false);
        }
        else
        {
            locate(hut);
        }
    }

    /** The building's client view, or null when this client has no view of the colony or the building. */
    static IBuildingView view(final HutAction hut)
    {
        final ResourceKey<Level> dim = dimension(hut);
        if (dim == null)
        {
            return null;
        }
        final IColonyView colony = IColonyManager.getInstance().getColonyView(hut.colony(), dim);
        return colony == null ? null : colony.getClientBuildingManager().getBuilding(new BlockPos(hut.x(), hut.y(), hut.z()));
    }

    static void locate(final HutAction hut)
    {
        final LocalPlayer p = Minecraft.getInstance().player;
        if (p == null)
        {
            return;
        }
        final String here = p.level().dimension().location().toString();
        if (!hut.dimension().equals(here))
        {
            p.displayClientMessage(Component.translatable("colonynations.ledger.huts.elsewhere", hut.x(), hut.y(), hut.z(), hut.dimension()), false);
            return;
        }
        final BlockPos pos = new BlockPos(hut.x(), hut.y(), hut.z());
        HighlightManager.clearHighlightsForKey(HIGHLIGHT);
        HighlightManager.addHighlight(HIGHLIGHT, pos.toString(), new TimedBoxRenderData(pos).setDuration(HIGHLIGHT_TIME).setColor(HIGHLIGHT_COLOUR));
        final String dir = hut.direction(p.getX(), p.getZ());
        p.displayClientMessage("here".equals(dir)
            ? Component.translatable("colonynations.ledger.huts.located_here", hut.x(), hut.y(), hut.z())
            : Component.translatable("colonynations.ledger.huts.located", hut.distance(p.getX(), p.getZ()),
                Component.translatable("colonynations.ledger.direction." + dir), hut.x(), hut.y(), hut.z()), false);
    }

    private static ResourceKey<Level> dimension(final HutAction hut)
    {
        final ResourceLocation id = ResourceLocation.tryParse(hut.dimension());
        return id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }
}
