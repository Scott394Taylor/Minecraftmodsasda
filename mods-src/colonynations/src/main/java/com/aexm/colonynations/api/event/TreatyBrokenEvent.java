package com.aexm.colonynations.api.event;

/** A treaty was broken or cancelled before it expired (Phase 3). breakerId is the nation that broke it. */
public class TreatyBrokenEvent extends NationsEvent
{
    private final String treatyId;
    private final String type;
    private final String breakerId;
    private final String otherId;

    public TreatyBrokenEvent(final String treatyId, final String type, final String breakerId, final String otherId)
    {
        this.treatyId = treatyId;
        this.type = type;
        this.breakerId = breakerId;
        this.otherId = otherId;
    }

    public String treatyId()
    {
        return treatyId;
    }

    public String type()
    {
        return type;
    }

    public String breakerId()
    {
        return breakerId;
    }

    public String otherId()
    {
        return otherId;
    }
}
