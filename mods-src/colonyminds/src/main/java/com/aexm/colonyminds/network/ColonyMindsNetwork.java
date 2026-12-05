package com.aexm.colonyminds.network;

import com.aexm.colonyminds.client.ClientPayloads;
import com.aexm.colonyminds.core.MindService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers Colony Minds' packets. Server handlers run on the main thread through enqueueWork and re-check
 * permissions; the client is never trusted.
 */
public final class ColonyMindsNetwork
{
    private static final String PROTOCOL = "1";

    private ColonyMindsNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        // optional(): a client without Colony Minds can still join a server that has it (it just sees no bubbles).
        final PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();

        registrar.playToServer(RequestMindPayload.TYPE, RequestMindPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    MindService.sendSnapshot(player, payload.colonyId(), payload.dimension(), payload.citizenId());
                }
            }));

        registrar.playToServer(DecideRequestPayload.TYPE, DecideRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    MindService.decide(player, payload);
                }
            }));

        // Client handlers: the lambda bodies only touch client classes when a packet actually arrives on the client.
        registrar.playToClient(SpeechBubblePayload.TYPE, SpeechBubblePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onSpeechBubble(payload)));

        registrar.playToClient(MindSnapshotPayload.TYPE, MindSnapshotPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onMindSnapshot(payload)));
    }
}
