package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.ui.ClientPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers the Dispatch tab payloads. Handlers run on the main thread and re-check permissions there. */
public final class FreightNetwork
{
    private static final String PROTOCOL = "2";

    private FreightNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        // optional(): a client without the mod can still join; it just has no Dispatch tab.
        final PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();

        registrar.playToServer(RequestDispatchViewPayload.TYPE, RequestDispatchViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    DispatchViewService.sendView(player, payload.colonyId(), payload.dimension(), payload.warehouse());
                }
            }));

        registrar.playToServer(DispatchActionPayload.TYPE, DispatchActionPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    DispatchViewService.perform(player, payload);
                }
            }));

        registrar.playToClient(DispatchViewPayload.TYPE, DispatchViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onView(payload)));

        // Phase 6: the Deliveries tab of every hut.
        registrar.playToServer(RequestHutViewPayload.TYPE, RequestHutViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    HutViewService.sendView(player, payload.colonyId(), payload.dimension(), payload.building());
                }
            }));

        registrar.playToClient(HutViewPayload.TYPE, HutViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onHutView(payload)));
    }
}
