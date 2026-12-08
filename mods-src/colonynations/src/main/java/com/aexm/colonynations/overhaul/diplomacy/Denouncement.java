package com.aexm.colonynations.overhaul.diplomacy;

/**
 * A running denouncement (spec 10 section 6.4; docs/overhaul/design.md 8.5 and 8.8): {@code from} publicly condemns
 * {@code to} from Colony Nations day {@code day} until {@code until} (it ends when the day reaches it), counted in
 * Colony Nations' days like the treaties and casus belli claims it sits beside (D-V76). {@code formalWar}: the
 * denouncer already holds the casus belli {@code formal_war} it gives after {@link Denouncements#FORMAL_WAR_DAYS} days.
 * Saved in {@code DiplomacyRecord.denouncements} under {@link Denouncements#key}.
 */
public final class Denouncement
{
    public String from;
    public String to;
    public long day;
    public long until;
    public boolean formalWar;

    public Denouncement()
    {
    }

    public Denouncement(final String from, final String to, final long day, final long until)
    {
        this.from = from;
        this.to = to;
        this.day = day;
        this.until = until;
    }

    public boolean running(final long today)
    {
        return today >= day && today < until;
    }

    public boolean valid()
    {
        return from != null && to != null && !from.equals(to) && until > day;
    }
}
