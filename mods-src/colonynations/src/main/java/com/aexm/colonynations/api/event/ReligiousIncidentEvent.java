package com.aexm.colonynations.api.event;

/**
 * Religion (spec 07 Public API; docs/religion/design.md sections 8.4 and 20): a religious incident between two factions
 * ({@code mission_refused}, {@code congregation_closed} or {@code festival_dispute}). Posted on the NeoForge bus after
 * the incident is recorded (opinion -10 both ways); not cancellable.
 */
public class ReligiousIncidentEvent extends NationsEvent
{
    private final String kind;
    private final String factionA;
    private final String factionB;
    private final String settlementId;

    public ReligiousIncidentEvent(final String kind, final String factionA, final String factionB, final String settlementId)
    {
        this.kind = kind;
        this.factionA = factionA;
        this.factionB = factionB;
        this.settlementId = settlementId;
    }

    /** {@code mission_refused}, {@code congregation_closed} or {@code festival_dispute}. */
    public String kind()
    {
        return kind;
    }

    /** The faction whose missionary or congregation it was (for a festival dispute, one of the two). */
    public String factionA()
    {
        return factionA;
    }

    /** The other faction (the one that refused or closed). */
    public String factionB()
    {
        return factionB;
    }

    /** The settlement it happened in, or null (a festival dispute along a border). */
    public String settlementId()
    {
        return settlementId;
    }
}
