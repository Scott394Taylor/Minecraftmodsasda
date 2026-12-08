package com.aexm.colonynations.api.event;

import java.util.List;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 6.7 and "Public API"; docs/overhaul/design.md 10.3): Coalition
 * Crisis {@code crisisId} of type {@code type} (capital_taken, settlement_razed, holy_city_taken or runaway_power) started
 * against faction {@code targetId}. {@code victimId} is the faction wronged (null for runaway_power); {@code coalition}
 * the factions in the coalition on the first day. Posted on the server thread within a tick; a notification, not
 * cancellable.
 */
public class CrisisStartedEvent extends NationsEvent
{
    private final String crisisId;
    private final String type;
    private final String targetId;
    private final String victimId;
    private final List<String> coalition;

    public CrisisStartedEvent(final String crisisId, final String type, final String targetId, final String victimId, final List<String> coalition)
    {
        this.crisisId = crisisId;
        this.type = type;
        this.targetId = targetId;
        this.victimId = victimId;
        this.coalition = List.copyOf(coalition);
    }

    public String crisisId()
    {
        return crisisId;
    }

    public String type()
    {
        return type;
    }

    public String targetId()
    {
        return targetId;
    }

    public String victimId()
    {
        return victimId;
    }

    public List<String> coalition()
    {
        return coalition;
    }
}
