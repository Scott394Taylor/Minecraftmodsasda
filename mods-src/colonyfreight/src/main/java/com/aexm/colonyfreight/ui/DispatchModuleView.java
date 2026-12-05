package com.aexm.colonyfreight.ui;

import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModuleView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

/**
 * The "Dispatch" tab of the Warehouse window (docs/09 Q2). View-only module, the same pattern MineColonies uses
 * for its own work-order and research tabs: there is no server module, so nothing is saved in the building and
 * removing Colony Freight leaves the Warehouse untouched. Data comes from {@code DispatchViewPayload}.
 */
public class DispatchModuleView extends AbstractBuildingModuleView
{
    @Override
    public void deserialize(@NotNull final RegistryFriendlyByteBuf buf)
    {
        // No server module, so the building sync never carries data for this view.
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public BOWindow getWindow()
    {
        return new WindowDispatch(this);
    }

    @Override
    public Component getDesc()
    {
        return Component.translatable("colonyfreight.gui.tab");
    }

    @Override
    public ResourceLocation getIconResourceLocation()
    {
        // MineColonies' own map icon; Colony Freight ships no textures.
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/map.png");
    }
}
