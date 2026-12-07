package com.aexm.colonynations.api.event;

/**
 * A faction lost its capital (Capitals, spec 08 section 1.2; docs/capitals/design.md 4.2): cause {@code captured},
 * {@code destroyed}, {@code abandoned} or {@code left} (its owner left the faction). {@code captorId} is the faction that
 * holds it now for {@code captured}, else empty. Posted after the change; when the faction still holds a settlement a
 * {@link CapitalTransferredEvent} follows, otherwise the faction has ended.
 */
public class CapitalLostEvent extends NationsEvent
{
    private final String factionId;
    private final String settlementId;
    private final String cause;
    private final String captorId;

    public CapitalLostEvent(final String factionId, final String settlementId, final String cause, final String captorId)
    {
        this.factionId = factionId;
        this.settlementId = settlementId;
        this.cause = cause;
        this.captorId = captorId == null ? "" : captorId;
    }

    public String factionId()
    {
        return factionId;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String cause()
    {
        return cause;
    }

    public String captorId()
    {
        return captorId;
    }
}
