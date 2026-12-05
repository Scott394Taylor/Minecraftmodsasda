package com.aexm.colonyminds.client;

import com.aexm.colonyminds.ColonyMinds;
import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenDataView;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Adds the Mind bookmark to MineColonies' citizen windows through BlockUI's public {@link Loader}.
 */
public final class MindTab
{
    public static final String TAB_ID = "colonymindsTab";
    public static final String ICON_ID = "colonymindsIcon";

    private static final ResourceLocation TAB_LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "gui/citizen_mind_tab.xml");

    private MindTab()
    {
    }

    /**
     * @param window  a MineColonies citizen window (or our own Mind window, which already includes the layout).
     * @param citizen the citizen it shows.
     */
    public static void install(final BOWindow window, final ICitizenDataView citizen)
    {
        if (window.findPaneByID(TAB_ID) == null)
        {
            Loader.createFromXMLFile(TAB_LAYOUT, window);
        }
        if (window instanceof WindowCitizenMind)
        {
            return;
        }
        for (final String id : new String[] {TAB_ID, ICON_ID})
        {
            final Pane pane = window.findPaneByID(id);
            if (pane instanceof Button button)
            {
                button.setHandler(b -> new WindowCitizenMind(citizen).open());
            }
        }
        final Pane icon = window.findPaneByID(ICON_ID);
        if (icon != null)
        {
            PaneBuilders.tooltipBuilder().hoverPane(icon).build().setText(Component.translatable("colonyminds.gui.tab"));
        }
    }
}
