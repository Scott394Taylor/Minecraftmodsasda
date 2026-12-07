package com.aexm.colonynations.network;

import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.FactionPanelService;
import com.aexm.colonynations.ui.ClientPayloads;
import com.aexm.colonynations.ui.TerritoryClient;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers Colony Nations' packets (docs/05). Server handlers run on the main thread through enqueueWork and
 * re-check permissions; the client is never trusted.
 */
public final class NationsNetwork
{
    private static final String PROTOCOL = "1";

    private NationsNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        // optional(): a client without Colony Nations can still join a server that has it (it just has no Nations tab).
        final PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();

        registrar.playToServer(NationsRequestPayload.TYPE, NationsRequestPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    DiplomacyService.onRequest(player, payload);
                }
            }));

        // Client handler: the lambda body only touches client classes when a packet actually arrives on the client.
        registrar.playToClient(NationsViewPayload.TYPE, NationsViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onView(payload)));

        // Faction panel (spec 02 Phase 2). The server answers only with factions this player has met.
        registrar.playToServer(RequestFactionListPayload.TYPE, RequestFactionListPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    FactionPanelService.onListRequest(player);
                }
            }));
        registrar.playToServer(RequestFactionDetailPayload.TYPE, RequestFactionDetailPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    FactionPanelService.onDetailRequest(player, payload);
                }
            }));
        registrar.playToClient(FactionListViewPayload.TYPE, FactionListViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onFactionList(payload)));
        registrar.playToClient(FactionDetailViewPayload.TYPE, FactionDetailViewPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onFactionDetail(payload)));
        // Capitals (spec 08, design 9.4): the capital news line's click opens the panel on that faction.
        registrar.playToClient(OpenFactionPanelPayload.TYPE, OpenFactionPanelPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onOpenFactionPanel(payload)));

        // Capitals Phase 4 (design 9.3): the player's capital colony, for greying the capital huts in the build tool.
        registrar.playToClient(CapitalHutPayload.TYPE, CapitalHutPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ui.CapitalHutClient.onCapital(payload)));

        // Outposts Phase 3c part 2 (design 13): the player's own faction's outpost colonies, for the Outpost bookmark.
        registrar.playToClient(OutpostColoniesPayload.TYPE, OutpostColoniesPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> com.aexm.colonynations.ui.OutpostClient.onColonies(payload)));

        // Territory layer (spec 03 Phase 2): server to client only; the server sends nothing an unmet faction owns.
        registrar.playToClient(TerritoryPalettePayload.TYPE, TerritoryPalettePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> TerritoryClient.onPalette(payload)));
        registrar.playToClient(TerritoryRegionPayload.TYPE, TerritoryRegionPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> TerritoryClient.onRegion(payload)));
        // Phase 3: border crossings for the "You are entering [Faction]" toast (unmet factions are sent as "").
        registrar.playToClient(TerritoryCrossingPayload.TYPE, TerritoryCrossingPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> TerritoryClient.onCrossing(payload)));
    }
}
