package com.aexm.colonynations.api.event;

/**
 * A faction's state religion changed (Religion, spec 07; docs/religion/design.md section 9.4): it follows a new
 * government after a reform or revolution, or an admin set it. Not posted when a faction gets its first state religion.
 * Tradition ids are the file names in {@code traditions/} ({@code latin_christianity}, {@code norse}, ...); either may be
 * null for a faction without one.
 */
public class StateReligionChangedEvent extends NationsEvent
{
    private final String factionId;
    private final String oldTradition;
    private final String newTradition;

    public StateReligionChangedEvent(final String factionId, final String oldTradition, final String newTradition)
    {
        this.factionId = factionId;
        this.oldTradition = oldTradition;
        this.newTradition = newTradition;
    }

    public String factionId()
    {
        return factionId;
    }

    public String oldTradition()
    {
        return oldTradition;
    }

    public String newTradition()
    {
        return newTradition;
    }
}
