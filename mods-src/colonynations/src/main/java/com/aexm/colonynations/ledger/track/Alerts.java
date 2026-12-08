package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One player's alerts and the chapters they muted (spec 09 section 4.1; design 7.2). Raising the same message again
 * refreshes it; expired alerts go at {@link #expire}; at most {@link #MAX} are kept, the oldest of the lowest priority
 * going first. Muting a chapter hides its alerts from Today and the toasts; they still expire. Pure.
 */
public final class Alerts
{
    public static final int MAX = 64;

    private final List<Alert> list = new ArrayList<>();
    private final Set<Chapter> muted = EnumSet.noneOf(Chapter.class);
    private long nextId = 1;

    /**
     * Adds {@code a} at Ledger tick {@code now} (its id and raise tick are set here); an equal message already there is
     * replaced, keeping its place. Returns the stored alert.
     */
    public Alert add(final Alert a, final long now)
    {
        for (int i = 0; i < list.size(); i++)
        {
            if (list.get(i).sameAs(a))
            {
                final Alert fresh = a.at(list.get(i).id(), now);
                list.set(i, fresh);
                return fresh;
            }
        }
        final Alert stored = a.at(nextId++, now);
        list.add(stored);
        while (list.size() > MAX)
        {
            list.remove(list.stream().min(Comparator.comparingInt((Alert x) -> x.priority().weight()).thenComparingLong(Alert::raisedTick)).orElseThrow());
        }
        return stored;
    }

    /** Removes the alerts expired at {@code now}; returns how many. */
    public int expire(final long now)
    {
        final int before = list.size();
        list.removeIf(a -> a.expired(now));
        return before - list.size();
    }

    /** Removes one alert by id; true when it was there. */
    public boolean dismiss(final long id)
    {
        return list.removeIf(a -> a.id() == id);
    }

    /** Removes the alert {@code id} and, when it has a group, every alert of its chapter and group (one line). */
    public int dismissLine(final long id)
    {
        final Alert a = list.stream().filter(x -> x.id() == id).findFirst().orElse(null);
        if (a == null)
        {
            return 0;
        }
        final int before = list.size();
        list.removeIf(x -> x.id() == id || !a.group().isEmpty() && x.chapter() == a.chapter() && x.group().equals(a.group()));
        return before - list.size();
    }

    public List<Alert> all()
    {
        return List.copyOf(list);
    }

    public Set<Chapter> muted()
    {
        return muted.isEmpty() ? Set.of() : EnumSet.copyOf(muted);
    }

    public void mute(final Chapter c, final boolean on)
    {
        if (on)
        {
            muted.add(c);
        }
        else
        {
            muted.remove(c);
        }
    }

    public boolean isMuted(final Chapter c)
    {
        return muted.contains(c);
    }

    /** For loading: the stored alerts (ids kept) and the next id. */
    public void restore(final List<Alert> alerts, final Set<Chapter> mutedChapters)
    {
        list.clear();
        muted.clear();
        long max = 0;
        for (final Alert a : alerts)
        {
            if (list.size() < MAX)
            {
                list.add(a);
                max = Math.max(max, a.id());
            }
        }
        muted.addAll(mutedChapters);
        nextId = max + 1;
    }

    /**
     * One displayed line: a single alert, or a group of alerts of one chapter collapsed ({@code count} > 1). The line
     * takes the highest priority of the group and the newest alert's message and link.
     */
    public record Line(Alert.Priority priority, Alert newest, int count)
    {
    }

    /** The lines to show, without muted chapters: by priority, then newest first. */
    public List<Line> lines()
    {
        final Map<String, List<Alert>> groups = new LinkedHashMap<>();
        for (final Alert a : list)
        {
            if (muted.contains(a.chapter()))
            {
                continue;
            }
            final String k = a.group().isEmpty() ? "#" + a.id() : a.chapter().id() + "|" + a.group();
            groups.computeIfAbsent(k, x -> new ArrayList<>()).add(a);
        }
        final List<Line> out = new ArrayList<>();
        for (final List<Alert> g : groups.values())
        {
            final Alert newest = g.stream().max(Comparator.comparingLong(Alert::raisedTick).thenComparingLong(Alert::id)).orElseThrow();
            final Alert.Priority top = g.stream().map(Alert::priority).max(Comparator.comparingInt(Alert.Priority::weight)).orElseThrow();
            out.add(new Line(top, newest, g.size()));
        }
        out.sort(Comparator.comparingInt((Line l) -> -l.priority().weight()).thenComparingLong(l -> -l.newest().raisedTick()).thenComparingLong(l -> -l.newest().id()));
        return out;
    }
}
