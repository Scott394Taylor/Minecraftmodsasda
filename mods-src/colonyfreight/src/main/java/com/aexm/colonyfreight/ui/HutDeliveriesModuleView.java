package com.aexm.colonyfreight.ui;

import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModuleView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

/** Phase 6: the "Deliveries" tab of a hut (docs/04 "Hut window additions"). View-only; data from {@code HutViewPayload}. */
public class HutDeliveriesModuleView extends AbstractBuildingModuleView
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
        return new WindowHutDeliveries(this);
    }

    @Override
    public Component getDesc()
    {
        return Component.translatable("colonyfreight.hut.tab");
    }

    @Override
    public ResourceLocation getIconResourceLocation()
    {
        // MineColonies' own inventory icon; Colony Freight ships no textures.
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/inventory.png");
    }
}
