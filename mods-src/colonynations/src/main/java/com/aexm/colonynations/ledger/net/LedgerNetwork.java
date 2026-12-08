package com.aexm.colonynations.ledger.net;

import com.aexm.colonynations.ledger.LedgerService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The Realm Ledger's packets (docs/ledger/design.md section 3). Server handlers run on the main thread. */
public final class LedgerNetwork
{
    private static final String PROTOCOL = "1";

    private LedgerNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        final PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();
        registrar.playToServer(LedgerRequestPayload.TYPE, LedgerRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    LedgerService.onRequest(player, false);
                }
            }));
        registrar.playToServer(LedgerSavePayload.TYPE, LedgerSavePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    LedgerService.onSave(player, payload);
                }
            }));
        registrar.playToServer(LedgerPageRequestPayload.TYPE, LedgerPageRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    com.aexm.colonynations.ledger.LedgerPages.onRequest(player, payload);
                }
            }));
        // Client handlers: the lambda body only touches client classes when a packet actually arrives on the client.
        registrar.playToClient(LedgerOpenPayload.TYPE, LedgerOpenPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ledger.client.LedgerClient.onOpen(payload)));
        registrar.playToClient(LedgerPagePayload.TYPE, LedgerPagePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ledger.client.LedgerClient.onPage(payload)));
        registrar.playToClient(LedgerToastPayload.TYPE, LedgerToastPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ledger.client.LedgerClient.onToast(payload)));
        registrar.playToClient(LedgerTrackersPayload.TYPE, LedgerTrackersPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ledger.client.TrackerHud.onTrackers(payload)));
        registrar.playToClient(LedgerUnreadPayload.TYPE, LedgerUnreadPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ledger.client.LedgerClient.onUnread(payload)));
    }
}
