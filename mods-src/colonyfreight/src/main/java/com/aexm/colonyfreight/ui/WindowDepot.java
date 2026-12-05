package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.core.FreightText;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractModuleWindow;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * The Depot tab: district, whether this Depot is the district's active one, lead time, rack use, and one row per
 * forward-stock item (player or automatic rule, on hand, min/max, open order, state). Read-only; rules are changed
 * with {@code /colonyfreight depot} while looking at the Depot (docs/04). Re-reads the synced view every second.
 */
public class WindowDepot extends AbstractModuleWindow<DepotModuleView>
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "gui/depot.xml");
    private static final int REFRESH_TICKS = 20;

    private final List<DepotModule.Line> lines = new ArrayList<>();
    private int ticks;

    public WindowDepot(final DepotModuleView module)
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
                final DepotModule.Line l = lines.get(index);
                row.findPaneOfTypeByID("main", Text.class).setText(FreightText.depotMain(l));
                row.findPaneOfTypeByID("detail", Text.class).setText(FreightText.depotDetail(l));
            }
        });
    }

    @Override
    public void onOpened()
    {
        super.onOpened();
        refresh();
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (++ticks >= REFRESH_TICKS)
        {
            ticks = 0;
            refresh();
        }
    }

    private void refresh()
    {
        final DepotModuleView v = moduleView;
        final Component district = v.district().isEmpty() ? Component.translatable("colonyfreight.depot.no_district") : Component.literal(v.district());
        findPaneOfTypeByID("status", Text.class).setText(Component.translatable(v.active() ? "colonyfreight.depot.status.active" : "colonyfreight.depot.status.idle",
            district));
        findPaneOfTypeByID("summary", Text.class).setText(Component.translatable("colonyfreight.depot.summary",
            Component.translatable(v.auto() ? "colonyfreight.depot.auto.on" : "colonyfreight.depot.auto.off"),
            String.format(java.util.Locale.ROOT, "%.2f", v.leadDays()),
            Component.translatable(v.leadMeasured() ? "colonyfreight.depot.lead.measured" : "colonyfreight.depot.lead.default"),
            v.usedSlots(), v.slots(), v.excludedCount()));
        lines.clear();
        lines.addAll(v.lines());
        findPaneOfTypeByID("empty", Text.class).setText(lines.isEmpty() ? Component.translatable("colonyfreight.depot.empty") : Component.empty());
        findPaneOfTypeByID("lines", ScrollingList.class).refreshElementPanes();
    }
}
