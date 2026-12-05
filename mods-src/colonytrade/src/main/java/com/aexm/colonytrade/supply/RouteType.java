package com.aexm.colonytrade.supply;

/**
 * How a caravan travels between two colonies, decided from the terrain between their town halls.
 */
public enum RouteType
{
    LAND,
    SEA,
    MIXED;

    public String translationKey()
    {
        return "colonytrade.route." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
