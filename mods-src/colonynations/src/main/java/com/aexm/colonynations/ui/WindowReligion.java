package com.aexm.colonynations.ui;

import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;

/**
 * The town hall's Religion page (Factions module 07, Phase 5b part 1; docs/religion/design.md section 24): the state
 * religion, the composition of each holding, customs, temples and clergy, the policy toward other religions, a change
 * of state religion and the codex. Like the Government page it is the Nations window with its own bookmark and layout:
 * the server builds every row ({@code core/ReligionViews}) and this window only lays them out and sends back the
 * action of the button that was clicked.
 */
public class WindowReligion extends WindowNations
{
    public WindowReligion(final BuildingTownHall.View townHall)
    {
        super(townHall, "colonynations_layoutreligion.xml", "rel");
    }

    @Override
    protected String getWindowId()
    {
        return TownHallTabs.REL_TAB_ID;
    }
}
