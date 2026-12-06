package com.aexm.colonynations.event;

import com.aexm.colonynations.diplomacy.LedgerEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * One diplomatic event put before a player's nation (spec B5, Phase 6). Plain data saved with the world. The rules
 * that start, answer and time it out are in {@link Events}; docs/15-phase-6.md has the formulas.
 */
public final class GameEvent
{
    public enum State
    {
        /** Waiting for the player's answer until {@link #dueDay}. */
        OPEN,
        /** The player picked {@link #choice}. */
        ANSWERED,
        /** Nobody answered in time: the event's default choice was applied. */
        DEFAULTED,
        /** It no longer made sense (the nation, project or treaty is gone): closed without effects. */
        CANCELLED
    }

    public String id;
    /** Event definition id (data/.../events). */
    public String type;
    /** The AI nation the event is about ("them" in effects). */
    public String nation;
    /** A third AI nation ("third" in effects), only for events that need one. */
    public String third;
    /** The player's nation ("us") and its owner, who is asked. */
    public String playerNation;
    public String player;
    /** The player colony that pays or receives (its warehouse) and its dimension. */
    public int colonyId = -1;
    public String dimension;
    /** The AI town nearest to that colony: it sends what the player receives and gets what the player gives. */
    public String town;
    /** Joint project id (project_overrun) or treaty id (treaty_renewal), else null. */
    public String project;
    public String treaty;
    public long startDay;
    public long dueDay;
    public State state = State.OPEN;
    /** The choice taken (by the player or the default). */
    public String choice;
    public long closedDay = -1;
    /** What happened, one ledger-style line per effect (shown on the event's page afterwards). */
    public List<LedgerEntry> outcome = new ArrayList<>();

    public boolean open()
    {
        return state == State.OPEN;
    }
}
