package com.aexm.colonynations.capital;

import java.util.ArrayList;
import java.util.List;

/**
 * One faction's capital record (Capitals, spec 08; docs/capitals/design.md section 2), kept in
 * {@code WorldState.capitals} by faction id. Plain data so it saves as JSON with the rest of the world state. Version 1;
 * the save schema stays 2 (an additive field, like {@code WorldState.outposts}). A missing record is rebuilt from
 * {@code Nation.capital} at load and at each dawn ({@link Capitals#refresh}), so older saves load unchanged.
 * <p>
 * Phase 1 fills the designation, selection, history and rebuild-discount fields. The core-building slots, their
 * cooldown and the core buildings held in captured settlements (design 7) come with Phases 2 and 5, as new additive
 * fields.
 */
public final class CapitalRecord
{
    public static final int VERSION = 1;
    /** History entries kept per faction (oldest dropped first). */
    public static final int HISTORY_CAP = 32;

    public int version = VERSION;
    /** Mirror of {@code Nation.capital} at the last refresh; {@code Nation.capital} wins on conflict. */
    public String settlement;
    /** Day the current capital became the capital (founding, selection, transfer or an admin). */
    public long designatedDay;
    /** {@link Capitals#OPEN} or {@link Capitals#CONFIRMED} (design 3.2). AI factions are always confirmed. */
    public String selection = Capitals.CONFIRMED;
    /** Day the selection window opened (player factions). */
    public long selectionOpenedDay;
    /** Changes left in the selection window (design 3.2: one). */
    public int changesLeft;
    /** Designations and losses, oldest first (design 2). */
    public List<Entry> history = new ArrayList<>();
    /** Rebuild discount after a transfer (design 4.5): it applies until this day, to this many core buildings. */
    public long discountUntil = -1;
    public int discountLeft;
    /** Phase 4 part 2 (design 6.1): the day of the capital's last Feast Hall festival, -1 = never. Additive. */
    public long lastFeastDay = -1;
    /** Phase 4 part 3 (design 15.12): the last day the capital huts' upkeep was charged and luxury output counted. */
    public long hutDay = -1;
    /** Luxury units the Luxury Workshop made that are not items yet (D-C57). Additive. */
    public double luxuryCarry;
    /** Which luxury trade good the next unit is made of (an index into the sorted list, taking turns). Additive. */
    public int luxuryNext;

    /** One line of the record's history. {@code by} is the captor's faction id, or empty. */
    public static final class Entry
    {
        public long day;
        public String settlement;
        public String cause;
        public String by = "";

        public Entry()
        {
        }

        public Entry(final long day, final String settlement, final String cause, final String by)
        {
            this.day = day;
            this.settlement = settlement;
            this.cause = cause;
            this.by = by == null ? "" : by;
        }
    }

    public boolean open()
    {
        return Capitals.OPEN.equals(selection);
    }

    /** The last history entry, or null. */
    public Entry last()
    {
        return history.isEmpty() ? null : history.get(history.size() - 1);
    }

    public void add(final Entry e)
    {
        history.add(e);
        while (history.size() > HISTORY_CAP)
        {
            history.remove(0);
        }
    }

    public void repair()
    {
        if (version <= 0)
        {
            version = VERSION;
        }
        if (!Capitals.OPEN.equals(selection) && !Capitals.CONFIRMED.equals(selection))
        {
            selection = Capitals.CONFIRMED;
        }
        changesLeft = Math.max(0, changesLeft);
        if (!(luxuryCarry >= 0) || Double.isInfinite(luxuryCarry))
        {
            luxuryCarry = 0;
        }
        luxuryNext = Math.max(0, luxuryNext);
        discountLeft = Math.max(0, discountLeft);
        if (history == null)
        {
            history = new ArrayList<>();
        }
        history.removeIf(e -> e == null || e.cause == null);
        for (final Entry e : history)
        {
            if (e.by == null)
            {
                e.by = "";
            }
        }
        while (history.size() > HISTORY_CAP)
        {
            history.remove(0);
        }
    }
}
