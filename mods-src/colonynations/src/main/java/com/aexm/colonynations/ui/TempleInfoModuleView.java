package com.aexm.colonynations.ui;

import com.aexm.colonynations.clergy.TempleInfoModule;
import com.aexm.colonynations.network.NationsViewPayload;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModuleView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Client side of {@link TempleInfoModule}: the rows of the temple's tab, filled by MineColonies' normal building sync. */
public class TempleInfoModuleView extends AbstractBuildingModuleView
{
    private List<NationsViewPayload.Row> rows = List.of();

    @Override
    public void deserialize(@NotNull final RegistryFriendlyByteBuf buf)
    {
        rows = TempleInfoModule.ROWS.decode(buf);
    }

    public List<NationsViewPayload.Row> rows()
    {
        return rows;
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public BOWindow getWindow()
    {
        return new WindowTemple(this);
    }

    @Override
    public Component getDesc()
    {
        return Component.translatable("colonynations.temple.tab");
    }

    @Override
    public ResourceLocation getIconResourceLocation()
    {
        // MineColonies' own info icon (textures/gui/modules/info.png at tag v1.21.1-1.1.1420); Colony Nations ships no textures.
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/info.png");
    }
}
