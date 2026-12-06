package com.aexm.colonynations.settlement;

import java.util.Locale;

/**
 * Settlement size tiers. Thresholds (docs/02, "Tiers"): a settlement reaches a tier when it meets every
 * minimum; it drops a tier when population falls below 70% of that tier's minimum (hysteresis, so a settlement
 * at the edge does not flip every day).
 */
public enum SettlementTier
{
    HAMLET(0, 0, 1, 3),
    VILLAGE(10, 6, 2, 4),
    TOWN(25, 12, 3, 5),
    CITY(50, 20, 4, 5);

    public final int minPopulation;
    public final int minBuildings;
    public final int minTownHallLevel;
    /** Highest building level a settlement of this tier builds. */
    public final int maxBuildingLevel;

    SettlementTier(final int minPopulation, final int minBuildings, final int minTownHallLevel, final int maxBuildingLevel)
    {
        this.minPopulation = minPopulation;
        this.minBuildings = minBuildings;
        this.minTownHallLevel = minTownHallLevel;
        this.maxBuildingLevel = maxBuildingLevel;
    }

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonynations.tier." + id();
    }

    public static SettlementTier byId(final String id)
    {
        for (final SettlementTier t : values())
        {
            if (t.id().equalsIgnoreCase(id))
            {
                return t;
            }
        }
        return HAMLET;
    }

    public SettlementTier next()
    {
        return this == CITY ? CITY : values()[ordinal() + 1];
    }

    public SettlementTier previous()
    {
        return this == HAMLET ? HAMLET : values()[ordinal() - 1];
    }
}
