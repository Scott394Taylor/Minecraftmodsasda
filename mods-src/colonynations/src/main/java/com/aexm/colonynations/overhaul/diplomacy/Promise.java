package com.aexm.colonynations.overhaul.diplomacy;

import java.util.ArrayList;
import java.util.List;

/**
 * One promise (spec 10 section 6.4; docs/overhaul/design.md 8.6 and 8.10), saved in {@code DiplomacyRecord.promises},
 * or a request a player's faction has not answered yet ({@code DiplomacyRecord.requests}, state {@link #ASKED}).
 * {@code asker} asked {@code promiser}; {@code kind} is one of {@link Promises.Kind}; {@code target} is the outpost's
 * settlement id for {@link Promises.Kind#OUTPOST}, else null. Days are Colony Nations' days. Saved additively.
 */
public final class Promise
{
    public static final String ASKED = "asked";
    public static final String RUNNING = "running";
    public static final String KEPT = "kept";
    public static final String BROKEN = "broken";
    /** Ended without being kept or broken: the two went to war, or a side is gone. */
    public static final String LAPSED = "lapsed";

    public String kind;
    public String asker;
    public String promiser;
    public String target;
    /** The day it was asked (a request) or made (a promise). */
    public long day;
    /** A request: the last day to answer; a promise: the day it is kept (border, missionaries) or due (outpost). */
    public long until;
    public String state = RUNNING;
    /** The day it ended (kept, broken, lapsed), else -1. */
    public long ended = -1;
    /** Border promises: the promiser's settlements on the day it was made (a settlement not in it is new). */
    public List<String> had = new ArrayList<>();

    public Promise()
    {
    }

    public Promise(final Promises.Kind kind, final String asker, final String promiser, final String target, final long day, final long until,
                   final String state)
    {
        this.kind = kind.id();
        this.asker = asker;
        this.promiser = promiser;
        this.target = target;
        this.day = day;
        this.until = until;
        this.state = state;
    }

    public Promises.Kind kindOf()
    {
        return Promises.Kind.byId(kind);
    }

    public boolean running()
    {
        return RUNNING.equals(state);
    }

    public boolean valid()
    {
        return kindOf() != null && asker != null && promiser != null && !asker.equals(promiser) && state != null
            && (kindOf() != Promises.Kind.OUTPOST || target != null);
    }

    public void repair()
    {
        if (had == null) had = new ArrayList<>();
        had.removeIf(java.util.Objects::isNull);
        if (ended < -1) ended = -1;
    }
}
