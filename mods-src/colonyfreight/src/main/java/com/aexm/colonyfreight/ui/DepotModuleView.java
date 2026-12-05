package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.network.Replenishment;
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

/** Client side of {@link DepotModule}: what the Depot tab shows. Filled by MineColonies' normal building sync. */
public class DepotModuleView extends AbstractBuildingModuleView
{
    private String district = "";
    private boolean active;
    private boolean auto = true;
    private double leadDays;
    private boolean leadMeasured;
    private int slots;
    private int usedSlots;
    private int excluded;
    private final List<DepotModule.Line> lines = new ArrayList<>();

    @Override
    public void deserialize(@NotNull final RegistryFriendlyByteBuf buf)
    {
        district = buf.readUtf();
        active = buf.readBoolean();
        auto = buf.readBoolean();
        leadDays = buf.readDouble();
        leadMeasured = buf.readBoolean();
        slots = buf.readInt();
        usedSlots = buf.readInt();
        excluded = buf.readInt();
        lines.clear();
        final int n = buf.readInt();
        for (int i = 0; i < n; i++)
        {
            final String item = buf.readUtf();
            final boolean manual = buf.readBoolean();
            final int min = buf.readInt();
            final int max = buf.readInt();
            final int onHand = buf.readInt();
            final int inTransit = buf.readInt();
            Replenishment.Action action;
            try
            {
                action = Replenishment.Action.valueOf(buf.readUtf());
            }
            catch (final IllegalArgumentException e)
            {
                action = Replenishment.Action.STOCKED;
            }
            final boolean urgent = buf.readBoolean();
            lines.add(new DepotModule.Line(item, manual, min, max, onHand, inTransit, action, urgent));
        }
    }

    public String district()
    {
        return district;
    }

    public boolean active()
    {
        return active;
    }

    public boolean auto()
    {
        return auto;
    }

    public double leadDays()
    {
        return leadDays;
    }

    public boolean leadMeasured()
    {
        return leadMeasured;
    }

    public int slots()
    {
        return slots;
    }

    public int usedSlots()
    {
        return usedSlots;
    }

    public int excludedCount()
    {
        return excluded;
    }

    public List<DepotModule.Line> lines()
    {
        return List.copyOf(lines);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public BOWindow getWindow()
    {
        return new WindowDepot(this);
    }

    @Override
    public Component getDesc()
    {
        return Component.translatable("colonyfreight.depot.tab");
    }

    @Override
    public ResourceLocation getIconResourceLocation()
    {
        // MineColonies' own stock icon; Colony Freight ships no textures.
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/stock.png");
    }
}
