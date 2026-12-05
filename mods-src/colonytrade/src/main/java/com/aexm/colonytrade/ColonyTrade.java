package com.aexm.colonytrade;

import com.aexm.colonytrade.entity.ModEntities;
import com.aexm.colonytrade.network.ColonyTradeNetwork;
import com.aexm.colonytrade.recipes.AutoRecipeService;
import com.aexm.colonytrade.supply.SupplyService;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Colony Trade: several MineColonies settlements per player, plus warehouse-to-warehouse trading
 * from a Trade tab in the town hall window.
 * <p>
 * Everything here goes through MineColonies' public API (com.minecolonies.api) and NeoForge events.
 * There are deliberately no mixins: MineColonies does not support addons that patch its internals.
 */
@Mod(ColonyTrade.MOD_ID)
public final class ColonyTrade
{
    public static final String MOD_ID = "colonytrade";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ColonyTrade(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, ColonyTradeConfig.SPEC);
        modBus.addListener(ColonyTradeNetwork::register);
        ModEntities.register(modBus);
        NeoForge.EVENT_BUS.addListener(SupplyService::onServerTick);
        NeoForge.EVENT_BUS.addListener(AutoRecipeService::onServerTick);
    }
}
