package com.aexm.colonynations.api.event;

import java.util.List;

/**
 * Settlement and Diplomacy Overhaul (spec 10 section 6.7 and "Public API"; docs/overhaul/design.md 10.3): Coalition
 * Crisis {@code crisisId} against {@code targetId} ended. {@code winner} is "coalition" or "target"; {@code winners} the
 * factions on the winning side, which gained influence, opinion and reliability. Posted on the server thread within a
 * tick; a notification, not cancellable.
 */
public class CrisisResolvedEvent extends NationsEvent
{
    private final String crisisId;
    private final String type;
    private final String targetId;
    private final String winner;
    private final List<String> winners;

    public CrisisResolvedEvent(final String crisisId, final String type, final String targetId, final String winner, final List<String> winners)
    {
        this.crisisId = crisisId;
        this.type = type;
        this.targetId = targetId;
        this.winner = winner;
        this.winners = List.copyOf(winners);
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

    public String winner()
    {
        return winner;
    }

    public List<String> winners()
    {
        return winners;
    }
}
