package com.aexm.colonynations.war;

/**
 * An ultimatum to a player's faction (Phase 5, design 19.2), saved in {@code WorldState.demands}: an AI faction that
 * means war first demands the goal's peace term. The player meets it (the term is applied and a truce starts) or
 * refuses; when it is refused or runs out, the AI declares if it still may.
 */
public final class Demand
{
    public String id;
    /** The AI faction that demands. */
    public String from;
    /** The player's faction. */
    public String to;
    /** Casus belli id, or null for none. */
    public String casusBelli;
    public String goal;
    /** The peace term asked for (the goal's term). */
    public String term;
    public long day;
    /** Last day to answer. */
    public long until;

    public Demand()
    {
    }

    public Demand(final String id, final String from, final String to, final String casusBelli, final String goal, final String term,
                  final long day, final long until)
    {
        this.id = id;
        this.from = from;
        this.to = to;
        this.casusBelli = casusBelli;
        this.goal = goal;
        this.term = term;
        this.day = day;
        this.until = until;
    }
}
