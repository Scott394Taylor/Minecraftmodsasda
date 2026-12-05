package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.net.HutViewPayload;
import com.aexm.colonyfreight.net.RequestHutViewPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractModuleWindow;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Phase 6: a hut's Deliveries tab. Asks the server for its lines when opened and every 2 s while open. */
public class WindowHutDeliveries extends AbstractModuleWindow<HutDeliveriesModuleView>
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "gui/hut_deliveries.xml");
    private static final int REFRESH_TICKS = 40;

    private final List<Component> lines = new ArrayList<>();
    private int ticks;

    public WindowHutDeliveries(final HutDeliveriesModuleView module)
    {
        super(module, LAYOUT);
        findPaneOfTypeByID("lines", ScrollingList.class).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return lines.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                row.findPaneOfTypeByID("line", Text.class).setText(lines.get(index));
            }
        });
        findPaneOfTypeByID("empty", Text.class).setText(Component.translatable("colonyfreight.gui.loading"));
    }

    @Override
    public void onOpened()
    {
        super.onOpened();
        request();
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (++ticks >= REFRESH_TICKS)
        {
            ticks = 0;
            request();
        }
    }

    /** Called by {@link ClientPayloads} with the server's answer. */
    public void onView(final HutViewPayload p)
    {
        if (!p.building().equals(buildingView.getPosition()))
        {
            return;
        }
        lines.clear();
        lines.addAll(p.lines());
        findPaneOfTypeByID("empty", Text.class).setText(Component.empty());
        findPaneOfTypeByID("lines", ScrollingList.class).refreshElementPanes();
    }

    private void request()
    {
        PacketDistributor.sendToServer(new RequestHutViewPayload(buildingView.getColony().getID(),
            buildingView.getColony().getDimension().location(), buildingView.getPosition()));
    }
}
