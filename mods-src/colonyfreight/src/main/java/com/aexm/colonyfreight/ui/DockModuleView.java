package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.building.DockModule;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModuleView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** Client side of {@link DockModule}: what the Freight Dock tab shows. Filled by MineColonies' normal building sync. */
public class DockModuleView extends AbstractBuildingModuleView
{
    /** An arrival as the client sees it: how long ago (ticks), from where, how many items, how many did not fit. */
    public record ArrivalView(long ageTicks, String source, int items, int left)
    {
    }

    private int slots;
    private int usedSlots;
    private int stagedItems;
    private boolean full;
    private boolean pickupOpen;
    private final List<DockModule.Staged> staged = new ArrayList<>();
    private final List<ArrivalView> arrivals = new ArrayList<>();

    @Override
    public void deserialize(@NotNull final RegistryFriendlyByteBuf buf)
    {
        slots = buf.readInt();
        usedSlots = buf.readInt();
        stagedItems = buf.readInt();
        full = buf.readBoolean();
        pickupOpen = buf.readBoolean();
        staged.clear();
        final int n = buf.readInt();
        for (int i = 0; i < n; i++)
        {
            staged.add(new DockModule.Staged(buf.readUtf(), buf.readInt()));
        }
        arrivals.clear();
        final int m = buf.readInt();
        for (int i = 0; i < m; i++)
        {
            arrivals.add(new ArrivalView(buf.readLong(), buf.readUtf(), buf.readInt(), buf.readInt()));
        }
    }

    public int slots()
    {
        return slots;
    }

    public int usedSlots()
    {
        return usedSlots;
    }

    public int stagedItems()
    {
        return stagedItems;
    }

    public boolean full()
    {
        return full;
    }

    public boolean pickupOpen()
    {
        return pickupOpen;
    }

    public List<DockModule.Staged> staged()
    {
        return List.copyOf(staged);
    }

    public List<ArrivalView> arrivals()
    {
        return List.copyOf(arrivals);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public BOWindow getWindow()
    {
        return new WindowDock(this);
    }

    @Override
    public Component getDesc()
    {
        return Component.translatable("colonyfreight.dock.tab");
    }

    @Override
    public ResourceLocation getIconResourceLocation()
    {
        // MineColonies' own inventory icon; Colony Freight ships no textures.
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/inventory.png");
    }
}
