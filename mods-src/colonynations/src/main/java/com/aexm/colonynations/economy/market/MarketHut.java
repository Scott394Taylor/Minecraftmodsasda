package com.aexm.colonynations.economy.market;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.nation.Nation;

/**
 * Emerald Economy (docs/economy/design.md 13): the Market hut's numbers and when it trades. Levels 1 to 3 hold 2, 4
 * and 6 stalls and serve 8, 16 and 24 citizens a batch (game balance). It trades in coin, barter and mixed modes and in
 * a rations mode with local barter of surplus; it stays closed, with a reason, in redistribution and rations without
 * local barter, under the {@code no_internal_market} institution (D-E17, the Sapa Empire) and with the economy off.
 * Closing instead of refusing the build (D-E20) keeps the hut when a reform changes the mode back.
 */
public final class MarketHut
{
    /** The building's registry path and schematic name; blueprints {@code cn_market1..3}. */
    public static final String TYPE = "cn_market";
    public static final int MAX_LEVEL = 3;
    public static final String NO_INTERNAL_MARKET = "no_internal_market";
    /** The jar's three Market packs by material theme ({@code tools/blueprints/gen_markets.py}). */
    public static final java.util.Map<String, String> PACK_NAMES = java.util.Map.of(
        "valeborn", "Colony Nations Markets: Valeborn",
        "northfolk", "Colony Nations Markets: Northfolk",
        "sunreach", "Colony Nations Markets: Sunreach");

    /** A Market blueprint's path inside its pack. */
    public static String path(final int level)
    {
        return "economy/market/" + TYPE + Math.max(1, Math.min(MAX_LEVEL, level)) + ".blueprint";
    }

    private MarketHut()
    {
    }

    public static int stalls(final int level)
    {
        return 2 * clampLevel(level);
    }

    public static int served(final int level)
    {
        return 8 * clampLevel(level);
    }

    /** One Merchant at every level. */
    public static int workers(final int level)
    {
        return level <= 0 ? 0 : 1;
    }

    private static int clampLevel(final int level)
    {
        return Math.max(0, Math.min(MAX_LEVEL, level));
    }

    /** Why a faction's Markets are closed (a lang key), or null when they trade. A colony with no faction trades. */
    public static String closedReason(final Content content, final Nation n)
    {
        if (!EconomySettings.get().enabled())
        {
            return "colonynations.market.closed.off";
        }
        if (n == null)
        {
            return null;
        }
        if (Institutions.has(content, n, NO_INTERNAL_MARKET))
        {
            return "colonynations.market.closed.institution";
        }
        final ExchangeModeDef mode = ExchangeModes.of(content, n);
        return mode.internalMarket() ? null : "colonynations.market.closed.mode";
    }
}
