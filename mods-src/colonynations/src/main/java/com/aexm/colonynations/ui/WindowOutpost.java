package com.aexm.colonynations.ui;

import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;

/**
 * The hub's Outpost page (spec 05 Phase 3c part 2, docs/outposts/design.md 13): buildings used of the cap, the wall and
 * its actions, garrison, supply, connectivity and influence of this outpost. Shown only on an outpost's Town Hall
 * ({@link OutpostClient}). It is the Nations window with its own bookmark and layout: the server builds every row
 * ({@code core/OutpostWindow}) and re-checks every action; this window only lays them out.
 */
public class WindowOutpost extends WindowNations
{
    public WindowOutpost(final BuildingTownHall.View townHall)
    {
        super(townHall, "colonynations_layoutoutpost.xml", "out");
    }

    @Override
    protected String getWindowId()
    {
        return TownHallTabs.OUTPOST_TAB_ID;
    }
}
