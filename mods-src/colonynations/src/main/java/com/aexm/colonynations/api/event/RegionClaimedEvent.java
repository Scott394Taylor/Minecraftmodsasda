package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 1.2; docs/overhaul/design.md sections 1.2 and 14.4): a region got
 * its settlement ({@code settlementId} set: founded or first seen in a neutral region) or lost it ({@code settlementId}
 * null: the settlement is gone or became an outpost; {@code previousSettlementId} names it). The region is owned by the
 * faction of its settlement ({@code factionId}, null while neutral or for a settlement without a faction). Posted on
 * the server thread; a notification, not cancellable.
 */
public class RegionClaimedEvent extends NationsEvent
{
    private final String dimension;
    private final String regionId;
    private final String regionName;
    private final String provinceId;
    private final String settlementId;
    private final String factionId;
    private final String previousSettlementId;

    public RegionClaimedEvent(final String dimension, final String regionId, final String regionName, final String provinceId,
                              final String settlementId, final String factionId, final String previousSettlementId)
    {
        this.dimension = dimension;
        this.regionId = regionId;
        this.regionName = regionName;
        this.provinceId = provinceId;
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.previousSettlementId = previousSettlementId;
    }

    public String dimension()
    {
        return dimension;
    }

    public String regionId()
    {
        return regionId;
    }

    public String regionName()
    {
        return regionName;
    }

    public String provinceId()
    {
        return provinceId;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String factionId()
    {
        return factionId;
    }

    public String previousSettlementId()
    {
        return previousSettlementId;
    }
}
