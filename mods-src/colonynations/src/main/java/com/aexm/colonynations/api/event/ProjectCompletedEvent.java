package com.aexm.colonynations.api.event;

/** A joint project finished (Phase 5). */
public class ProjectCompletedEvent extends NationsEvent
{
    private final String projectId;
    private final String type;
    private final String nationA;
    private final String nationB;

    public ProjectCompletedEvent(final String projectId, final String type, final String nationA, final String nationB)
    {
        this.projectId = projectId;
        this.type = type;
        this.nationA = nationA;
        this.nationB = nationB;
    }

    public String projectId()
    {
        return projectId;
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
