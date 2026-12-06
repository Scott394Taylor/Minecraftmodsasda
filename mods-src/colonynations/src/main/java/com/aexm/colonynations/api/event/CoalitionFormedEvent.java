package com.aexm.colonynations.api.event;

import java.util.List;

/**
 * Balance of Power (Factions module 04) Phase 3b: factions that all balance against {@link #targetId()} and are bound to
 * each other by alliances or defensive pacts formed a coalition at dawn (spec 04 "Coalition formed"; docs/power/design.md
 * section 13.9). Posted on the NeoForge event bus, server side, once per new coalition; not on the module's very first
 * run in a world (coalitions found then were not formed that day).
 */
public class CoalitionFormedEvent extends NationsEvent
{
    private final String coalitionId;
    private final String targetId;
    private final List<String> memberIds;

    public CoalitionFormedEvent(final String coalitionId, final String targetId, final List<String> memberIds)
    {
        this.coalitionId = coalitionId;
        this.targetId = targetId;
        this.memberIds = List.copyOf(memberIds);
    }

    public String coalitionId()
    {
        return coalitionId;
    }

    /** The faction the coalition balances against. */
    public String targetId()
    {
        return targetId;
    }

    /** Member faction ids, sorted. */
    public List<String> memberIds()
    {
        return memberIds;
    }
}
