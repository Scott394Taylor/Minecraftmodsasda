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

    public static final ModConfigSpec.BooleanValue ENABLE_SUPPLY_ROUTES;
    public static final ModConfigSpec.IntValue     BLOCKS_PER_DAY;
    public static final ModConfigSpec.IntValue     MIN_TRAVEL_SECONDS;
    public static final ModConfigSpec.IntValue     DISPATCH_INTERVAL_SECONDS;
    public static final ModConfigSpec.BooleanValue SHOW_CARAVAN_NPC;
    public static final ModConfigSpec.BooleanValue NOTIFY_OWNER;

    public static final ModConfigSpec.BooleanValue AUTO_LEARN_RECIPES;
    public static final ModConfigSpec.IntValue     AUTO_LEARN_INTERVAL_SECONDS;
    public static final ModConfigSpec.IntValue     AUTO_LEARN_MAX_PER_ROUND;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> AUTO_LEARN_RECIPE_MODS;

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

        b.push("supplyRoutes");
        ENABLE_SUPPLY_ROUTES = b
            .comment("Allow passive supply routes: a partner colony automatically sends a caravan with what this colony's workers are waiting for.")
            .define("enableSupplyRoutes", true);
        BLOCKS_PER_DAY = b
            .comment("Caravan speed: blocks travelled per Minecraft day (24000 ticks). Travel time is proportional to the distance.")
            .defineInRange("blocksPerDay", 1000, 50, 100_000);
        MIN_TRAVEL_SECONDS = b
            .comment("Shortest possible trip in real seconds, for colonies that are very close together.")
            .defineInRange("minTravelSeconds", 30, 1, 3600);
        DISPATCH_INTERVAL_SECONDS = b
            .comment("How often (real seconds) each route checks for open requests and sends a caravan if none is on the road.")
            .defineInRange("dispatchIntervalSeconds", 60, 5, 3600);
        SHOW_CARAVAN_NPC = b
            .comment("Show the caravan trader leaving and arriving at town halls (only where the area is loaded).")
            .define("showCaravanNpc", true);
        NOTIFY_OWNER = b
            .comment("Tell the colony owner in chat when a caravan departs and arrives.")
            .define("notifyOwner", true);
        b.pop();

        b.push("autoRecipes");
        AUTO_LEARN_RECIPES = b
            .comment("Crafter huts teach themselves crafting/smelting recipes for items the colony is waiting on, until their recipe slots are full.")
            .define("autoLearnRecipes", true);
        AUTO_LEARN_INTERVAL_SECONDS = b
            .comment("How often (real seconds) each colony checks for recipes to learn.")
            .defineInRange("autoLearnIntervalSeconds", 30, 5, 3600);
        AUTO_LEARN_MAX_PER_ROUND = b
            .comment("Most recipes one colony learns per check.")
            .defineInRange("autoLearnMaxPerRound", 3, 1, 64);
        AUTO_LEARN_RECIPE_MODS = b
            .comment("Only recipes whose id comes from these mods (namespaces) are learned, e.g. minecraft:oak_stairs.")
            .defineListAllowEmpty("allowedRecipeMods", java.util.List.of("minecraft", "minecolonies"), () -> "minecraft",
                o -> o instanceof String str && !str.isBlank());
        b.pop();

        SPEC = b.build();
    }

    private ColonyTradeConfig()
    {
    }
}
