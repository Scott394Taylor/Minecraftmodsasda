package com.aexm.colonynations.overhaul.net;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The overhaul's packets (design 14.2), registered by its own listener so the shared {@code NationsNetwork} stays unedited. */
public final class OverhaulNetwork
{
    private static final String PROTOCOL = "1";

    private OverhaulNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        // optional(): a client without Colony Nations can still join; it is never sent the layer.
        final PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();
        // Client handler: the lambda body only touches client classes when a packet actually arrives on the client.
        registrar.playToClient(RegionLayerPayload.TYPE, RegionLayerPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.overhaul.client.RegionMapClient.onLayer(payload)));
    }
}
