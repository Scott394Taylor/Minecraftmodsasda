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
    /**
     * Phase 5 (design 7): the core buildings this faction built, wherever they stand now (a building stays where it is
     * when the capital moves or the settlement changes hands, design 4.5 and 7.7). Additive.
     */
    public List<Core> core = new ArrayList<>();
    /** Day each core slot (index = slot) may be filled again after a demolition (design 7.5); missing = free. Additive. */
    public List<Long> slotFree = new ArrayList<>();
    /** The last council review day on which an AI faction looked at its core buildings (design 7.4), -1 = never. */
    public long coreReview = -1;
    /** The last day core upkeep was charged and the buildings' strength set. */
    public long coreDay = -1;
    /** The last day an AI faction could not pay its core upkeep in full (its buildings work at s = 0 that day). */
    public long coreUnpaidDay = -1;
    /**
     * Q-C6 (Scott, 2026-12-08; design 4.2, D-C81): the capital an enemy's occupation took from this faction, and the war's
     * id, while that war runs; it becomes the capital again when freed in that war. Null = none. Additive.
     */
    public String takenCapital;
    public String takenWar;
    /**
     * Design 15.26 (Scott, 2026-12-08): an AI faction's leader as a citizen of its capital. The settlement whose colony the
     * citizen lives in, the citizen's UUID, and the name it had before it took the leader's name (given back when the
     * capital moves away). Null = none chosen yet. Additive.
     */
    public String leaderSettlement;
    public String leaderCitizen;
    public String leaderBornName;

    /** One core building (design 7.1, 7.3). */
    public static final class Core
    {
        /** {@link #pos} of a building with no real hut. */
        public static final long NO_POS = Long.MIN_VALUE;

        public String type;
        /** Settlement it stands in (the capital when it was built). */
        public String settlement;
        public int slot;
        public int level;
        /** Workers at work (a player's real hut, Phase 5 part 2); an AI capital's are counted full. */
        public int workers;
        /** The resource it produces, for a building with choices (design 7.3 rows 7-9); null = the first choice. */
        public String choice;
        public long builtDay;
        /** Today's strength k = L x s (0 when unpaid, idle or disabled), set at dawn. */
        public double k;
        /** Today's use: {@code slot} (in its builder's capital), {@code held} (by a captor that unlocks it), {@code idle}, {@code disabled}. */
        public String use = "";
        /** The faction that uses it today (its builder, a captor, or nobody). */
        public String usedBy;
        /**
         * A player's real hut ({@code BlockPos#asLong}) in the settlement's colony, Phase 5 part 2; {@link #NO_POS} for an
         * AI faction's simulated building. Removing that hut frees the slot (design 7.5).
         */
        public long pos = NO_POS;

        public Core()
        {
        }

        public Core(final String type, final String settlement, final int slot, final int level, final long builtDay)
        {
            this.type = type;
            this.settlement = settlement;
            this.slot = slot;
            this.level = level;
            this.builtDay = builtDay;
        }
    }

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
        if (core == null)
        {
            core = new ArrayList<>();
        }
        core.removeIf(c -> c == null || c.type == null || c.settlement == null);
        for (final Core c : core)
        {
            c.level = Math.max(1, Math.min(5, c.level));
            c.workers = Math.max(0, c.workers);
            c.slot = Math.max(0, c.slot);
            c.k = Double.isFinite(c.k) ? Math.max(0, c.k) : 0;
            if (c.use == null)
            {
                c.use = "";
            }
        }
        if (slotFree == null)
        {
            slotFree = new ArrayList<>();
        }
        slotFree.replaceAll(v -> v == null ? -1L : v);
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
