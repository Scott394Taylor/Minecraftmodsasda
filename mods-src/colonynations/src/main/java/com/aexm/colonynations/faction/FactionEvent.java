package com.aexm.colonynations.faction;

/**
 * One line of a faction's history (spec 02 section 1.1, "History: founding day, key events, lost and gained
 * settlements"). {@code a} and {@code b} hold ids or names depending on the type; the UI turns them into text with
 * the translation key {@code colonynations.faction.history.<type>}.
 */
public final class FactionEvent
{
    public static final String FOUNDED = "founded";
    public static final String ENDED = "ended";
    public static final String JOINED = "joined";
    public static final String LEFT = "left";
    public static final String GAINED = "gained";
    public static final String LOST = "lost";
    public static final String CAPITAL = "capital";

    public long day;
    public String type;
    public String a;
    public String b;

    public FactionEvent()
    {
    }

    public FactionEvent(final long day, final String type, final String a, final String b)
    {
        this.day = day;
        this.type = type;
        this.a = a;
        this.b = b;
    }
}
