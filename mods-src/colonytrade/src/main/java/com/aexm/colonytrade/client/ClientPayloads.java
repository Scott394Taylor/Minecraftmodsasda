package com.aexm.colonytrade.client;

import com.aexm.colonytrade.network.TradeDataPayload;
import com.aexm.colonytrade.network.TradeResultPayload;
import com.ldtteam.blockui.BOScreen;
import net.minecraft.client.Minecraft;

/**
 * Client packet handlers: hand the data to the open trade window, if any.
 */
public final class ClientPayloads
{
    private ClientPayloads()
    {
    }

    public static void onTradeData(final TradeDataPayload payload)
    {
        final TradeDataListener page = openTradePage();
        if (page != null)
        {
            page.onTradeData(payload);
        }
    }

    public static void onTradeResult(final TradeResultPayload payload)
    {
        final TradeDataListener page = openTradePage();
        if (page != null)
        {
            page.onTradeResult(payload);
        }
        else if (Minecraft.getInstance().player != null)
        {
            Minecraft.getInstance().player.displayClientMessage(payload.message(), false);
        }
    }

    private static TradeDataListener openTradePage()
    {
        return Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof TradeDataListener page ? page : null;
    }
}
