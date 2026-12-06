package com.aexm.colonynations.api.event;

/** A treaty was signed (Phase 3). */
public class TreatySignedEvent extends NationsEvent
{
    private final String treatyId;
    private final String type;
    private final String nationA;
    private final String nationB;

    public TreatySignedEvent(final String treatyId, final String type, final String nationA, final String nationB)
    {
        this.treatyId = treatyId;
        this.type = type;
        this.nationA = nationA;
        this.nationB = nationB;
    }

    public String treatyId()
    {
        return treatyId;
    }

    public String type()
    {
        return type;
    }

    public String nationA()
    {
        return nationA;
    }

    public String nationB()
    {
        return nationB;
    }
}
