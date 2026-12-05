package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.building.DockModule;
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
 * The Freight Dock tab: rack use, whether a put-away pickup is open, staged items, and the last arrivals (source,
 * items, how many did not fit). Read-only. Re-reads the synced view every second.
 */
public class WindowDock extends AbstractModuleWindow<DockModuleView>
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "gui/dock.xml");
    private static final int REFRESH_TICKS = 20;

    private final List<Component[]> rows = new ArrayList<>();
    private int ticks;

    public WindowDock(final DockModuleView module)
    {
        super(module, LAYOUT);
        findPaneOfTypeByID("lines", ScrollingList.class).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rows.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final Component[] r = rows.get(index);
                row.findPaneOfTypeByID("main", Text.class).setText(r[0]);
                row.findPaneOfTypeByID("detail", Text.class).setText(r[1]);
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
        final DockModuleView v = moduleView;
        findPaneOfTypeByID("status", Text.class).setText(Component.translatable(
            v.stagedItems() == 0 ? "colonyfreight.dock.status.empty" : v.pickupOpen() ? "colonyfreight.dock.status.putting_away" : "colonyfreight.dock.status.waiting",
            v.stagedItems()));
        findPaneOfTypeByID("summary", Text.class).setText(Component.translatable(v.full() ? "colonyfreight.dock.summary_full" : "colonyfreight.dock.summary",
            v.usedSlots(), v.slots()));
        rows.clear();
        for (final DockModule.Staged s : v.staged())
        {
            rows.add(new Component[] {FreightText.itemName(s.item()), Component.translatable("colonyfreight.dock.staged", s.qty())});
        }
        for (final DockModuleView.ArrivalView a : v.arrivals())
        {
            rows.add(new Component[] {Component.translatable("colonyfreight.dock.arrival", a.source()),
                Component.translatable(a.left() > 0 ? "colonyfreight.dock.arrival_detail_left" : "colonyfreight.dock.arrival_detail",
                    FreightText.seconds(a.ageTicks()), a.items(), a.left())});
        }
        findPaneOfTypeByID("empty", Text.class).setText(rows.isEmpty() ? Component.translatable("colonyfreight.dock.empty") : Component.empty());
        findPaneOfTypeByID("lines", ScrollingList.class).refreshElementPanes();
    }
}
