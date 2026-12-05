package com.aexm.colonytrade;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server (per-world) settings, stored in saves/&lt;world&gt;/serverconfig/colonytrade-server.toml.
 */
public final class ColonyTradeConfig
{
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.IntValue     MAX_COLONIES_PER_PLAYER;
    public static final ModConfigSpec.BooleanValue ENABLE_TRADING;
    public static final ModConfigSpec.BooleanValue ALLOW_CROSS_DIMENSION;
    public static final ModConfigSpec.IntValue     MAX_TRADE_DISTANCE;
    public static final ModConfigSpec.IntValue     TRANSPORT_LOSS_PERCENT;
    public static final ModConfigSpec.IntValue     MAX_LISTED_ITEMS;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("colonies");
        MAX_COLONIES_PER_PLAYER = b
            .comment("How many colonies one player may own in a world. 1 = normal MineColonies behaviour.")
            .defineInRange("maxColoniesPerPlayer", 5, 1, 64);
        b.pop();

        b.push("trading");
        ENABLE_TRADING = b
            .comment("Show the Trade tab in the town hall and allow trades between your colonies.")
            .define("enableTrading", true);
        ALLOW_CROSS_DIMENSION = b
            .comment("Allow trades between colonies in different dimensions.")
            .define("allowCrossDimension", true);
        MAX_TRADE_DISTANCE = b
            .comment("Maximum distance in blocks between two town halls for them to trade. 0 = no limit.")
            .defineInRange("maxTradeDistance", 0, 0, 1_000_000);
        TRANSPORT_LOSS_PERCENT = b
            .comment("Percent of each shipment lost in transport (rounded down). 0 = nothing lost.")
            .defineInRange("transportLossPercent", 0, 0, 90);
        MAX_LISTED_ITEMS = b
            .comment("Most distinct item types listed per warehouse in the trade window (largest stacks first).")
            .defineInRange("maxListedItems", 300, 16, 2000);
        b.pop();

        SPEC = b.build();
    }

    private ColonyTradeConfig()
    {
    }
}
