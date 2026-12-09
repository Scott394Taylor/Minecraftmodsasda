package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 7.2 and "Public API"; docs/overhaul/design.md 12 and 14.4): faction
 * {@code captorId} took settlement {@code settlementId} from {@code ownerId} and chose {@code outcome}, a
 * {@code capture_options/} id: occupy, loot, sack, raze, liberate or subjugate. Posted on the server thread within a tick
 * of the choice (after the war's news); a notification, not cancellable.
 */
public class SettlementCapturedEvent extends NationsEvent
{
    private final String settlementId;
    private final String captorId;
    private final String ownerId;
    private final String outcome;

    public SettlementCapturedEvent(final String settlementId, final String captorId, final String ownerId, final String outcome)
    {
        this.settlementId = settlementId;
        this.captorId = captorId;
        this.ownerId = ownerId;
        this.outcome = outcome;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String captorId()
    {
        return captorId;
    }

    public String ownerId()
    {
        return ownerId;
    }

    public String outcome()
    {
        return outcome;
    }
}
