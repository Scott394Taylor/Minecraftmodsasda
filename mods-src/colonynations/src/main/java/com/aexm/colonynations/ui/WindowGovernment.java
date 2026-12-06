package com.aexm.colonynations.ui;

import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;

/**
 * The town hall's Government page (Factions module 01, Phase 1): the government type and its stats, the council
 * seats with the citizens who hold them, traits, institutions and the historical basis. It is the Nations window
 * with its own bookmark and layout: the server builds every row ({@code core/GovernmentService}) and this window
 * only lays them out and sends back the action of the button that was clicked.
 */
public class WindowGovernment extends WindowNations
{
    public WindowGovernment(final BuildingTownHall.View townHall)
    {
        super(townHall, "colonynations_layoutgovernment.xml", "gov");
    }

    @Override
    protected String getWindowId()
    {
        return TownHallTabs.GOV_TAB_ID;
    }
}
