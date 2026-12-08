package com.aexm.colonynations.ledger.data;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.track.Alert;
import com.aexm.colonynations.ledger.track.Chronicle;
import com.aexm.colonynations.ledger.track.LedgerClock;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Realm Ledger's save, {@code <world>/data/colonynations_ledger.dat} (overworld storage; audit fix S09-5, D-L12):
 * one {@link LedgerMemory} per player UUID. Versioned per entry ({@code v}); an entry that cannot be read is dropped
 * (logged) and starts empty, so the worst a bad file does is forget where the book was open. Deleting the file loses
 * nothing but that memory and the "book given" marks.
 * <p>
 * Phase 4 adds, under keys that start with {@value #WORLD} (never a UUID): the Ledger clock (server ticks counted while
 * the server ticks, so a paused game freezes every Ledger timer and a reload resumes it exactly, audit fix S09-2; since
 * Phase 6 part 3 a forward jump of the time of day, such as a slept night, counts in full, Q-L1 and D-L51) and the
 * world's Chronicle; and to each player's entry (version 2) the alerts and muted chapters.
 */
public final class LedgerSavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID + "_ledger";

    /** Prefix of the world-level keys. */
    public static final String WORLD = "#";

    private final Map<String, LedgerMemory> players = new HashMap<>();
    private final Chronicle chronicle = new Chronicle();
    private long ticks;
    /** The overworld's time of day at the last tick (not saved: the first tick after a start moves the clock by one). */
    private long lastDayTime = -1;
    private int sinceDirty;

    /** The Ledger clock: server ticks since the world first had a Ledger. */
    public long ticks()
    {
        return ticks;
    }

    /**
     * One server tick passed: the clock moves by {@link LedgerClock#step} (one, or the whole forward jump of the time of
     * day after a slept night; Q-L1, D-L51). Marks the file dirty every 200 ticks and after a jump; the save at quit
     * catches the rest.
     *
     * @param dayTime the overworld's time of day now
     */
    public void tick(final long dayTime)
    {
        final long step = LedgerClock.step(lastDayTime, dayTime);
        lastDayTime = dayTime;
        ticks += step;
        if (++sinceDirty >= 200 || step > 1)
        {
            sinceDirty = 0;
            setDirty();
        }
    }

    /** For GameTests: set the clock. */
    public void ticksForTest(final long t)
    {
        ticks = t;
        setDirty();
    }

    public Chronicle chronicle()
    {
        return chronicle;
    }

    /** Every player's memory, by UUID (for alerts sent to a faction's members). */
    public Map<String, LedgerMemory> all()
    {
        return java.util.Collections.unmodifiableMap(players);
    }

    private LedgerSavedData()
    {
    }

    public static LedgerSavedData get(final MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LedgerSavedData::new, LedgerSavedData::load, null), FILE);
    }

    /** Reads a save tag (also used by the GameTest's save round trip). */
    public static LedgerSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final LedgerSavedData d = new LedgerSavedData();
        d.ticks = tag.getLong(WORLD + "ticks");
        try
        {
            d.chronicle.restore(entries(tag.getList(WORLD + "chronicle", Tag.TAG_COMPOUND)), summaries(tag.getList(WORLD + "months", Tag.TAG_COMPOUND)));
            d.chronicle.added(tag.getLong(WORLD + "added"));
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] Ledger Chronicle could not be read; starting empty", e);
        }
        for (final String uuid : tag.getAllKeys())
        {
            if (uuid.startsWith(WORLD))
            {
                continue;
            }
            try
            {
                final CompoundTag p = tag.getCompound(uuid);
                if (p.getInt("v") > LedgerMemory.VERSION)
                {
                    ColonyNations.LOGGER.warn("[colonynations] Ledger memory of {} is from a newer version ({}); starting empty", uuid, p.getInt("v"));
                    continue;
                }
                final LedgerMemory m = new LedgerMemory();
                final LinkId last = LinkId.parse(p.getString("last"));
                m.last(last);
                final ListTag list = p.getList("places", Tag.TAG_STRING);
                final List<String> places = new ArrayList<>();
                for (int i = 0; i < list.size(); i++)
                {
                    places.add(list.getString(i));
                }
                m.places(places);
                m.bookGiven(p.getBoolean("given"));
                m.chronicleSeen(p.getLong("seen"));
                m.trackers().restore(stringList(p.getList("pins", Tag.TAG_STRING)));
                m.restoreLooked(stringList(p.getList("looked", Tag.TAG_STRING)));
                final List<Alert> alerts = new ArrayList<>();
                final ListTag al = p.getList("alerts", Tag.TAG_COMPOUND);
                for (int i = 0; i < al.size(); i++)
                {
                    final Alert a = alertOf(al.getCompound(i));
                    if (a != null)
                    {
                        alerts.add(a);
                    }
                }
                final EnumSet<Chapter> muted = EnumSet.noneOf(Chapter.class);
                final ListTag ml = p.getList("muted", Tag.TAG_STRING);
                for (int i = 0; i < ml.size(); i++)
                {
                    final Chapter c = Chapter.byId(ml.getString(i));
                    if (c != null)
                    {
                        muted.add(c);
                    }
                }
                m.alerts().restore(alerts, muted);
                d.players.put(uuid, m);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] Ledger memory of {} could not be read; starting empty", uuid, e);
            }
        }
        return d;
    }

    /** The player's memory (created empty; call {@link #setDirty()} after a change). */
    public LedgerMemory of(final String uuid)
    {
        return players.computeIfAbsent(uuid, k -> new LedgerMemory());
    }

    /** Drops a player's memory (GameTests clean up with it). */
    public void forget(final String uuid)
    {
        if (players.remove(uuid) != null)
        {
            setDirty();
        }
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        for (final Map.Entry<String, LedgerMemory> e : players.entrySet())
        {
            final CompoundTag p = new CompoundTag();
            p.putInt("v", LedgerMemory.VERSION);
            p.putString("last", e.getValue().last().toString());
            final ListTag list = new ListTag();
            for (final String s : e.getValue().encodedPlaces())
            {
                list.add(StringTag.valueOf(s));
            }
            p.put("places", list);
            p.putBoolean("given", e.getValue().bookGiven());
            p.putLong("seen", e.getValue().chronicleSeen());
            p.put("pins", stringTags(e.getValue().trackers().pins()));
            p.put("looked", stringTags(e.getValue().encodedLooked()));
            final ListTag al = new ListTag();
            for (final Alert a : e.getValue().alerts().all())
            {
                al.add(alertTag(a));
            }
            p.put("alerts", al);
            final ListTag ml = new ListTag();
            for (final Chapter c : e.getValue().alerts().muted())
            {
                ml.add(StringTag.valueOf(c.id()));
            }
            p.put("muted", ml);
            tag.put(e.getKey(), p);
        }
        tag.putLong(WORLD + "ticks", ticks);
        final ListTag ch = new ListTag();
        for (final Chronicle.Entry en : chronicle.entries())
        {
            ch.add(entryTag(en));
        }
        tag.put(WORLD + "chronicle", ch);
        tag.putLong(WORLD + "added", chronicle.added());
        final ListTag mo = new ListTag();
        for (final Chronicle.Summary sm : chronicle.summaries())
        {
            final CompoundTag t = new CompoundTag();
            t.putString("c", sm.chapter().id());
            t.putLong("m", sm.month());
            t.putInt("n", sm.count());
            mo.add(t);
        }
        tag.put(WORLD + "months", mo);
        return tag;
    }

    // ------------------------------------------------------------------------------------------------ codecs

    private static ListTag stringTags(final List<String> list)
    {
        final ListTag t = new ListTag();
        for (final String x : list)
        {
            t.add(StringTag.valueOf(x));
        }
        return t;
    }

    private static List<String> stringList(final ListTag t)
    {
        final List<String> out = new ArrayList<>(t.size());
        for (int i = 0; i < t.size(); i++)
        {
            out.add(t.getString(i));
        }
        return out;
    }

    static CompoundTag alertTag(final Alert a)
    {
        final CompoundTag t = new CompoundTag();
        t.putLong("id", a.id());
        t.putString("p", a.priority().id());
        t.putString("c", a.chapter().id());
        t.putString("mod", a.module());
        t.putString("g", a.group());
        t.putString("k", a.key());
        t.put("a", stringTags(a.args()));
        t.putString("l", a.link());
        t.putLong("r", a.raisedTick());
        t.putLong("e", a.expiresTick());
        t.putLong("d", a.day());
        return t;
    }

    /** An alert from its tag, or null when it is not one. */
    static Alert alertOf(final CompoundTag t)
    {
        final Alert.Priority p = Alert.Priority.byId(t.getString("p"));
        final Chapter c = Chapter.byId(t.getString("c"));
        if (p == null || c == null || t.getString("k").isEmpty())
        {
            return null;
        }
        return new Alert(t.getLong("id"), p, c, t.getString("mod"), t.getString("g"), t.getString("k"), stringList(t.getList("a", Tag.TAG_STRING)),
            t.getString("l"), t.getLong("r"), t.getLong("e"), t.getLong("d"));
    }

    static CompoundTag entryTag(final Chronicle.Entry e)
    {
        final CompoundTag t = new CompoundTag();
        t.putLong("d", e.day());
        t.putString("c", e.chapter().id());
        t.putString("k", e.key());
        t.put("a", stringTags(e.args()));
        t.put("f", stringTags(e.factions()));
        t.putString("l", e.link());
        return t;
    }

    private static List<Chronicle.Entry> entries(final ListTag list)
    {
        final List<Chronicle.Entry> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++)
        {
            final CompoundTag t = list.getCompound(i);
            final Chapter c = Chapter.byId(t.getString("c"));
            if (c != null && !t.getString("k").isEmpty())
            {
                out.add(new Chronicle.Entry(t.getLong("d"), c, t.getString("k"), stringList(t.getList("a", Tag.TAG_STRING)),
                    stringList(t.getList("f", Tag.TAG_STRING)), t.getString("l")));
            }
        }
        return out;
    }

    private static List<Chronicle.Summary> summaries(final ListTag list)
    {
        final List<Chronicle.Summary> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++)
        {
            final CompoundTag t = list.getCompound(i);
            final Chapter c = Chapter.byId(t.getString("c"));
            if (c != null && t.getInt("n") > 0)
            {
                out.add(new Chronicle.Summary(c, t.getLong("m"), t.getInt("n")));
            }
        }
        return out;
    }
}
