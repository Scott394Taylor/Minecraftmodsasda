package com.aexm.colonytrade.client;

import com.aexm.colonytrade.ColonyTrade;
import com.aexm.colonytrade.network.FoundColonyPayload;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.ButtonHandler;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.controls.TextField;
import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/**
 * Asks for a name before founding an additional colony at a placed town hall.
 */
public class WindowFoundColony extends BOWindow implements ButtonHandler
{
    private final BlockPos pos;

    public WindowFoundColony(final BlockPos pos)
    {
        super(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "gui/windowfoundcolony.xml"));
        this.pos = pos;

        final Minecraft mc = Minecraft.getInstance();
        final UUID me = mc.player.getUUID();
        int owned = 0;
        for (final IColonyView view : IColonyManager.getInstance().getColonyViews(mc.level))
        {
            if (me.equals(view.getPermissions().getOwner()))
            {
                owned++;
            }
        }

        findPaneOfTypeByID("info", Text.class).setText(Component.translatable("colonytrade.found.info", owned));
        findPaneOfTypeByID("colonyname", TextField.class).setText(
            Component.translatable("colonytrade.found.default_name", mc.player.getGameProfile().getName(), owned + 1).getString());
    }

    @Override
    public void onButtonClicked(final Button button)
    {
        switch (button.getID())
        {
            case "found" -> {
                final Minecraft mc = Minecraft.getInstance();
                final String name = findPaneOfTypeByID("colonyname", TextField.class).getText();
                final String pack = StructurePacks.selectedPack == null ? "" : StructurePacks.selectedPack.getName();
                final String blueprint = mc.level.getBlockEntity(pos) instanceof AbstractTileEntityColonyBuilding hut && hut.getBlueprintPath() != null
                    ? hut.getBlueprintPath() : "";
                PacketDistributor.sendToServer(new FoundColonyPayload(pos, name, pack, blueprint));
                close();
            }
            case "cancel" -> close();
            default -> {
            }
        }
    }
}
