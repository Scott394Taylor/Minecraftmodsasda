package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenDataView;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The Relationships bookmark. It sits above MineColonies' own citizen tabs (their first tab starts at y 36,
 * see minecolonies:gui/citizen/nav.xml), so it never overlaps theirs or Colony Minds' Mind tab (y 222).
 */
public final class RelationsTab
{
    public static final String TAB_ID = "colonyrelationsTab";
    public static final String ICON_ID = "colonyrelationsIcon";

    private static final ResourceLocation TAB_LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/citizen_relations_tab.xml");

    private RelationsTab()
    {
    }

    public static void install(final BOWindow window, final ICitizenDataView citizen)
    {
        if (window.findPaneByID(TAB_ID) == null)
        {
            Loader.createFromXMLFile(TAB_LAYOUT, window);
        }
        if (window instanceof WindowCitizenRelations)
        {
            return;
        }
        for (final String id : new String[] {TAB_ID, ICON_ID})
        {
            if (window.findPaneByID(id) instanceof Button button)
            {
                button.setHandler(b -> new WindowCitizenRelations(citizen).open());
            }
        }
        final Pane icon = window.findPaneByID(ICON_ID);
        if (icon != null)
        {
            PaneBuilders.tooltipBuilder().hoverPane(icon).build().setText(Component.translatable("colonyrelations.gui.tab"));
        }
    }
}
