package com.aexm.colonynations.ui;

import com.aexm.colonynations.capitalhut.CoreInfoModule;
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

/** Client side of {@link CoreInfoModule}: the faction id and the rows of the Core Buildings tab, filled by MineColonies' building sync. */
public class CoreInfoModuleView extends AbstractBuildingModuleView
{
    private String faction = "";
    private List<NationsViewPayload.Row> rows = List.of();

    @Override
    public void deserialize(@NotNull final RegistryFriendlyByteBuf buf)
    {
        faction = buf.readUtf(64);
        rows = CoreInfoModule.ROWS.decode(buf);
    }

    public String faction()
    {
        return faction;
    }

    public List<NationsViewPayload.Row> rows()
    {
        return rows;
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public BOWindow getWindow()
    {
        return new WindowCoreInfo(this);
    }

    @Override
    public Component getDesc()
    {
        return Component.translatable("colonynations.core.view.tab");
    }

    @Override
    public ResourceLocation getIconResourceLocation()
    {
        // MineColonies' own info icon (textures/gui/modules/info.png at tag v1.21.1-1.1.1420), as the temple tab uses.
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/info.png");
    }
}
