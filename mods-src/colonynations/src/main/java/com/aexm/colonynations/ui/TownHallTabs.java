package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Adds the Nations, Government, Religion and Outpost bookmarks to MineColonies' town hall pages (same approach as Colony Trade's Trade bookmark, which
 * is proven in game): the bookmark panes come from our own BlockUI layout and are added to the already-built window
 * with BlockUI's public {@link Loader}; then every bookmark, MineColonies' own, Colony Trade's (when installed) and
 * ours, is re-spaced so all fit. This runs after Colony Trade's listener (EventPriority.LOWEST), so the final layout
 * is ours and includes both.
 */
public final class TownHallTabs
{
    public static final String TAB_ID = "colonynations";
    /** The Government bookmark (Factions module 01), below the Nations one. */
    public static final String GOV_TAB_ID = "colonynations_gov";
    /** The Religion bookmark (Factions module 07, Phase 5b), below the Government one. */
    public static final String REL_TAB_ID = "colonynations_rel";
    /** The Outpost bookmark (Factions module 05, Phase 3c part 2), only on an outpost's Town Hall. */
    public static final String OUTPOST_TAB_ID = "colonynations_outpost";

    private static final ResourceLocation TAB_LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/townhall_nations_tab.xml");
    private static final ResourceLocation GOV_TAB_LAYOUT =
        ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/townhall_government_tab.xml");
    private static final ResourceLocation REL_TAB_LAYOUT =
        ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/townhall_religion_tab.xml");
    private static final ResourceLocation OUTPOST_TAB_LAYOUT =
        ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/townhall_outpost_tab.xml");

    /** Bookmarks top to bottom: {button, ribbon image, hover label}. Missing ones are skipped. */
    private static final String[][] OTHER_TABS = {
        {"actions", "actions0", "actionsExt"},
        {"infopage", "infopage0", "infoExt"},
        {"permissions", "permissions0", "permissionsExt"},
        {"citizens", "citizens0", "citizensExt"},
        {"happiness", "happiness0", "happinessExt"},
        {"alliances", "alliances0", "alliancesExt"},
        {"settings", "settings0", "settingsExt"},
        {"colonytrade", "colonytrade0", "colonytradeExt"},
    };

    private static final int FIRST_Y = 73;
    private static final int LAST_Y_MAX = 225;
    private static final int DEFAULT_SPACING = 24;

    private TownHallTabs()
    {
    }

    /**
     * Makes sure the window has the Nations, Government, Religion and Outpost bookmarks, lays out all bookmarks and wires the clicks.
     *
     * @param window   a MineColonies town hall page.
     * @param townHall the town hall it shows, or null if unknown (the bookmark is then hidden).
     */
    public static void install(final BOWindow window, final BuildingTownHall.View townHall)
    {
        if (window.findPaneByID(TAB_ID) == null)
        {
            Loader.createFromXMLFile(TAB_LAYOUT, window);
        }
        // The server config is synced to the client, so the bookmark is only added while the Government module is on.
        if (window.findPaneByID(GOV_TAB_ID) == null && NationsConfig.government())
        {
            Loader.createFromXMLFile(GOV_TAB_LAYOUT, window);
        }
        // Likewise the Religion bookmark, only while the Religion module is on.
        if (window.findPaneByID(REL_TAB_ID) == null && NationsConfig.religion())
        {
            Loader.createFromXMLFile(REL_TAB_LAYOUT, window);
        }

        // Outposts Phase 3c part 2 (design 13): the Outpost bookmark, only on a Town Hall of the player's own faction's
        // outposts (the server sends that list); the page itself is built and checked on the server.
        if (window.findPaneByID(OUTPOST_TAB_ID) == null && outpost(townHall))
        {
            Loader.createFromXMLFile(OUTPOST_TAB_LAYOUT, window);
        }

        layout(window);

        // The page that is open hides its own bookmark (AbstractWindowTownHall), so only the other ones get a click.
        final boolean governmentPage = window instanceof WindowGovernment;
        final boolean religionPage = window instanceof WindowReligion;
        final boolean outpostPage = window instanceof WindowOutpost;
        final boolean nationsPage = window instanceof WindowNations && !governmentPage && !religionPage && !outpostPage;
        if (!nationsPage)
        {
            wire(window, townHall, TAB_ID, () -> new WindowNations(townHall).open());
        }
        if (!governmentPage)
        {
            wire(window, townHall, GOV_TAB_ID, () -> new WindowGovernment(townHall).open());
        }
        if (!religionPage)
        {
            wire(window, townHall, REL_TAB_ID, () -> new WindowReligion(townHall).open());
        }
        if (!outpostPage)
        {
            wire(window, townHall, OUTPOST_TAB_ID, () -> new WindowOutpost(townHall).open());
        }
    }

    private static boolean outpost(final BuildingTownHall.View townHall)
    {
        return townHall != null && townHall.getColony() != null
            && OutpostClient.isOutpost(townHall.getColony().getDimension().location().toString(), townHall.getColony().getID());
    }

    private static void wire(final BOWindow window, final BuildingTownHall.View townHall, final String id, final Runnable open)
    {
        if (window.findPaneByID(id) instanceof Button button)
        {
            if (townHall == null)
            {
                button.hide();
                hide(window, id + "0");
            }
            else
            {
                button.setHandler(b -> open.run());
            }
        }
    }

    private static void layout(final BOWindow window)
    {
        final List<String[]> tabs = new ArrayList<>();
        for (final String[] ids : OTHER_TABS)
        {
            if (window.findPaneByID(ids[0]) != null)
            {
                tabs.add(ids);
            }
        }
        tabs.add(new String[] {TAB_ID, TAB_ID + "0", TAB_ID + "Ext"});
        if (window.findPaneByID(GOV_TAB_ID) != null)
        {
            tabs.add(new String[] {GOV_TAB_ID, GOV_TAB_ID + "0", GOV_TAB_ID + "Ext"});
        }
        if (window.findPaneByID(REL_TAB_ID) != null)
        {
            tabs.add(new String[] {REL_TAB_ID, REL_TAB_ID + "0", REL_TAB_ID + "Ext"});
        }
        if (window.findPaneByID(OUTPOST_TAB_ID) != null)
        {
            tabs.add(new String[] {OUTPOST_TAB_ID, OUTPOST_TAB_ID + "0", OUTPOST_TAB_ID + "Ext"});
        }

        final int spacing = tabs.size() <= 1 ? DEFAULT_SPACING : Math.min(DEFAULT_SPACING, (LAST_Y_MAX - FIRST_Y) / (tabs.size() - 1));
        for (int i = 0; i < tabs.size(); i++)
        {
            final int y = FIRST_Y + i * spacing;
            final String[] ids = tabs.get(i);
            move(window, ids[0], 62, y - 2);
            move(window, ids[1], 56, y);
            move(window, ids[2], -17, y);
        }
    }

    private static void move(final BOWindow window, final String id, final int x, final int y)
    {
        final Pane pane = window.findPaneByID(id);
        if (pane != null)
        {
            pane.setPosition(x, y);
        }
    }

    private static void hide(final BOWindow window, final String id)
    {
        final Pane pane = window.findPaneByID(id);
        if (pane != null)
        {
            pane.hide();
        }
    }
}
