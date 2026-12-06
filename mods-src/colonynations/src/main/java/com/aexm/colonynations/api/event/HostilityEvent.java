package com.aexm.colonynations.api.event;

/** Hook for war addons (spec: war out of scope, hooks only). Posted when a nation turns hostile toward another or takes a hostile step (embargo, closed borders, protest). kind: became_hostile, embargo, closed_borders, protest, and (Government Phase 4) war, posted before an AI faction declares war. Cancel to suppress Colony Nations' own follow-up (e.g. because your mod takes over). */
public class HostilityEvent extends NationsEvent implements net.neoforged.bus.api.ICancellableEvent
{
    private final String kind;
    private final String nationId;
    private final String targetId;

    public HostilityEvent(final String kind, final String nationId, final String targetId)
    {
        this.kind = kind;
        this.nationId = nationId;
        this.targetId = targetId;
    }

    public String kind()
    {
        return kind;
    }

    public String nationId()
    {
        return nationId;
    }

    public String targetId()
    {
        return targetId;
    }
}
