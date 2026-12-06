package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.network.SocialRequestPayload;
import com.aexm.colonyrelations.network.SocialViewPayload;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/** The Social page in a window of its own: what {@code /colonyrelations social} opens when no town hall page is open. */
public class WindowSocialBook extends AbstractWindowSkeleton
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/social.xml");

    private final int colonyId;
    private final ResourceLocation dimension;
    private final SocialLists lists;

    public WindowSocialBook(final SocialViewPayload payload)
    {
        super(LAYOUT);
        this.colonyId = payload.colonyId();
        this.dimension = payload.dimension();
        registerButton("close", this::close);
        lists = new SocialLists(this, action -> PacketDistributor.sendToServer(new SocialRequestPayload(colonyId, dimension, action)));
        lists.show(payload);
    }

    void onView(final SocialViewPayload payload)
    {
        if (payload.colonyId() == colonyId)
        {
            lists.show(payload);
        }
    }
}
