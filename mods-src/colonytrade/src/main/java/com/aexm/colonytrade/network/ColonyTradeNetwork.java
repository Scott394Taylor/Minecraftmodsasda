package com.aexm.colonytrade.network;

import com.aexm.colonytrade.client.ClientPayloads;
import com.aexm.colonytrade.server.ColonyFounding;
import com.aexm.colonytrade.server.TradeService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers the mod's packets. Handlers run on the main thread through enqueueWork.
 */
public final class ColonyTradeNetwork
{
    private static final String PROTOCOL = "2";

    private ColonyTradeNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        final PayloadRegistrar registrar = event.registrar(PROTOCOL);

        registrar.playToServer(RequestTradeDataPayload.TYPE, RequestTradeDataPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    TradeService.sendTradeData(player, payload.colonyId(), payload.dimension());
                }
            }));

        registrar.playToServer(ExecuteTradePayload.TYPE, ExecuteTradePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    TradeService.executeTrade(player, payload);
                }
            }));

        registrar.playToServer(FoundColonyPayload.TYPE, FoundColonyPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    ColonyFounding.found(player, payload);
                }
            }));

        registrar.playToServer(SetSupplyRoutePayload.TYPE, SetSupplyRoutePayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player)
                {
                    TradeService.setSupplyRoute(player, payload);
                }
            }));

        // Client handlers: the lambda bodies only touch client classes when a packet actually arrives on the client.
        registrar.playToClient(TradeDataPayload.TYPE, TradeDataPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onTradeData(payload)));

        registrar.playToClient(TradeResultPayload.TYPE, TradeResultPayload.CODEC, (payload, ctx) ->
            ctx.enqueueWork(() -> ClientPayloads.onTradeResult(payload)));
    }
}
