package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 4.1 and "Public API"; docs/overhaul/design.md 4.3 and 14.4):
 * settlement {@code settlementId} left faction {@code fromId} and became the Free City {@code freeCityId} (a new minor
 * faction), because its Allegiance fell to 0 or, when {@code publicOrder} is true, because its province rebelled at
 * Public Order -100 (design 5.3). Posted on the server thread within a tick of the break-away; a notification, not
 * cancellable.
 */
public class AllegianceCollapsedEvent extends NationsEvent
{
    private final String settlementId;
    private final String fromId;
    private final String freeCityId;
    private final boolean publicOrder;

    public AllegianceCollapsedEvent(final String settlementId, final String fromId, final String freeCityId, final boolean publicOrder)
    {
        this.settlementId = settlementId;
        this.fromId = fromId;
        this.freeCityId = freeCityId;
        this.publicOrder = publicOrder;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String fromId()
    {
        return fromId;
    }

    public String freeCityId()
    {
        return freeCityId;
    }

    public boolean publicOrder()
    {
        return publicOrder;
    }
}
