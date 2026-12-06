package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.client.ClientPayloads;
import com.aexm.colonyrelations.core.SocialService;
import com.aexm.colonyrelations.core.SocialViews;
import com.aexm.colonyrelations.core.romance.Journal;
import com.aexm.colonyrelations.core.romance.PlayerRomance;
import com.aexm.colonyrelations.events.EventService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Packets (spec section 11). Server-authoritative: handlers run on the main thread and re-check permissions,
 * range and limits; clients only display what the server sends.
 */
public final class RelationsNetwork
{
    private static final String PROTOCOL = "3";

    private RelationsNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        // optional(): a client without the mod can still join; it just has no Relationships tab.
        final PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();

        registrar.playToServer(RequestCitizenSocialPayload.TYPE, RequestCitizenSocialPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    SocialService.sendView(player, payload.colonyId(), payload.dimension(), payload.citizenId());
                }
            }));

        registrar.playToServer(PerformSocialActionPayload.TYPE, PerformSocialActionPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    SocialService.perform(player, payload);
                }
            }));

        registrar.playToServer(EventChoicePayload.TYPE, EventChoicePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    EventService.choose(player, payload.colonyId(), payload.dimension(), payload.uid(), payload.choiceId());
                }
            }));

        // Phase 3: the dialogue window and the Relationship Journal.
        registrar.playToServer(DialogueRequestPayload.TYPE, DialogueRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    PlayerRomance.handle(player, payload);
                }
            }));

        registrar.playToServer(JournalRequestPayload.TYPE, JournalRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    Journal.send(player);
                }
            }));

        // Phase 4: the Town Hall's Social page and the family tree.
        registrar.playToServer(SocialRequestPayload.TYPE, SocialRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    SocialViews.handle(player, payload);
                }
            }));

        registrar.playToClient(SocialViewPayload.TYPE, SocialViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onSocial(payload)));

        registrar.playToClient(FamilyTreePayload.TYPE, FamilyTreePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onFamily(payload)));

        registrar.playToClient(DialogueViewPayload.TYPE, DialogueViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onDialogue(payload)));

        registrar.playToClient(JournalPayload.TYPE, JournalPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onJournal(payload)));

        registrar.playToClient(CitizenSocialViewPayload.TYPE, CitizenSocialViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onView(payload)));

        registrar.playToClient(DialogueLinePayload.TYPE, DialogueLinePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onLine(payload)));

        registrar.playToClient(EventOpenPayload.TYPE, EventOpenPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onEvent(payload)));
    }
}
