package com.aexm.colonytrade.client;

import com.aexm.colonytrade.network.TradeDataPayload;
import com.aexm.colonytrade.network.TradeResultPayload;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;

/**
 * A town hall page of this mod that shows server trade data (Trade page, Supply Routes page).
 */
public interface TradeDataListener
{
    BuildingTownHall.View getTownHall();

    void onTradeData(TradeDataPayload payload);

    void onTradeResult(TradeResultPayload payload);
}
