package com.aexm.colonynations.api.event;

/** Two nations' standing changed tier (ids from INationsApi#standing). */
public class RelationChangedEvent extends NationsEvent
{
    private final String nationA;
    private final String nationB;
    private final String from;
    private final String to;

    public RelationChangedEvent(final String nationA, final String nationB, final String from, final String to)
    {
        this.nationA = nationA;
        this.nationB = nationB;
        this.from = from;
        this.to = to;
    }

    public String nationA()
    {
        return nationA;
    }

    public String nationB()
    {
        return nationB;
    }

    public String from()
    {
        return from;
    }

    public String to()
    {
        return to;
    }
}
