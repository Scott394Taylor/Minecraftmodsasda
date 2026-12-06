package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.network.SocialRequestPayload;
import com.aexm.colonyrelations.network.SocialViewPayload;
import com.minecolonies.core.client.gui.townhall.AbstractWindowTownHall;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The town hall's Social page (Phase 4, spec 10): couples, decisions waiting, what is coming up, your Reputation,
 * happiness from relationships and your household. Built by the server (core/SocialViews); the page asks for it when
 * it opens and again after each button.
 */
public class WindowSocial extends AbstractWindowTownHall
{
    private final BuildingTownHall.View townHall;
    private final SocialLists lists;

    public WindowSocial(final BuildingTownHall.View townHall)
    {
        super(townHall, "colonyrelations_layoutsocial.xml");
        this.townHall = townHall;
        ClientEvents.rememberTownHall(townHall);
        lists = new SocialLists(this, this::send);
        send("open");
    }

    BuildingTownHall.View townHall()
    {
        return townHall;
    }

    @Override
    protected String getWindowId()
    {
        return SocialTab.TAB_ID;
    }

    private void send(final String action)
    {
        PacketDistributor.sendToServer(new SocialRequestPayload(townHall.getColony().getID(), townHall.getColony().getDimension().location(), action));
    }

    void onView(final SocialViewPayload payload)
    {
        if (payload.colonyId() == townHall.getColony().getID())
        {
            lists.show(payload);
        }
    }
}
