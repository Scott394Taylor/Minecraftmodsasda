package com.aexm.colonynations.overhaul.border;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The move of one dimension from 03's influence model to culture borders (spec 10 deliverable 3; docs/overhaul/design.md
 * section 15), saved in {@code WorldState.overhaul.migrations} by dimension id. Record version 1.
 * <ul>
 *   <li>{@link #WAITING}: the regions of the settlements and of every chunk 03 gives a faction are being generated.</li>
 *   <li>{@link #DONE}: every chunk a faction held under 03 is held by one of its settlements; culture borders run.</li>
 *   <li>{@link #FAILED}: some chunk would have been lost (step 6): 03's model keeps running in this dimension and the
 *       first {@link #SAMPLE} missing chunks are listed.</li>
 * </ul>
 */
public final class MigrationRecord
{
    public static final int VERSION = 1;
    public static final String WAITING = "waiting";
    public static final String DONE = "done";
    public static final String FAILED = "failed";
    public static final int SAMPLE = 64;

    public int version = VERSION;
    public String dimension;
    public String status = WAITING;
    public long startedDay = -1;
    public long day = -1;
    /** Chunks per faction under 03 before, and held by its settlements after. */
    public Map<String, Integer> before = new LinkedHashMap<>();
    public Map<String, Integer> after = new LinkedHashMap<>();
    /** Chunks per faction kept as overflow (in a region the faction does not hold). */
    public Map<String, Integer> overflow = new LinkedHashMap<>();
    public int missing;
    /** The first missing chunks as "x,z" (chunk coordinates). */
    public List<String> missingChunks = new ArrayList<>();
    /** Copy of 03's saved territory kept (design 15 step 1). */
    public boolean backedUp;

    public MigrationRecord()
    {
    }

    public MigrationRecord(final String dimension, final long day)
    {
        this.dimension = dimension;
        this.startedDay = day;
    }

    public boolean done()
    {
        return DONE.equals(status);
    }

    public boolean failed()
    {
        return FAILED.equals(status);
    }

    /**
     * Phase 8 part 4 (design 15, D-V163): the move stops waiting for region cells once {@code waitDays} Colony Nations days
     * have passed since it started; chunks in cells still not generated are then kept as overflow of their faction's
     * nearest settlement and sorted into its region when the cell arrives. {@code waitDays} below 0 waits for every cell.
     */
    public boolean waitOver(final long today, final int waitDays)
    {
        return waitDays >= 0 && startedDay >= 0 && today - startedDay >= waitDays;
    }

    public void repair()
    {
        if (version < 1) version = VERSION;
        if (status == null || !(WAITING.equals(status) || DONE.equals(status) || FAILED.equals(status))) status = WAITING;
        if (before == null) before = new LinkedHashMap<>();
        if (after == null) after = new LinkedHashMap<>();
        if (overflow == null) overflow = new LinkedHashMap<>();
        if (missingChunks == null) missingChunks = new ArrayList<>();
        before.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        after.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        overflow.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        missingChunks.removeIf(java.util.Objects::isNull);
    }
}
