package com.aexm.colonynations.territory;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Border crossings of one player (spec 03 section 3.5 "You are entering [Faction]" and the Public API event "Faction
 * entered"; docs/territory/design.md section 9.2). Fed the holder of the player's chunk now and then; reports a
 * {@link Crossing} whenever it differs from the last one. Joining the game or changing dimension is not a crossing.
 * <p>
 * {@code announce} is true when the player entered a faction's land and had not left that same faction's land within
 * the last {@code cooldownTicks}: walking along a ragged border, in and out of the same territory, shows the toast once.
 * The event fires on every crossing; only the toast waits. Pure.
 */
public final class EntryTracker
{
    /** A change of holder under the player. {@code from} or {@code to} null = land of nobody (or of no one known). */
    public record Crossing(String from, String to, boolean announce)
    {
    }

    private final int cooldownTicks;
    private final Map<String, Long> lastLeft = new HashMap<>();
    private boolean started;
    private String dimension;
    private String current;

    public EntryTracker(final int cooldownTicks)
    {
        this.cooldownTicks = Math.max(0, cooldownTicks);
    }

    /** The holder under the player at {@code tick}; returns the crossing, or null when nothing changed. */
    public Crossing update(final String dim, final String holder, final long tick)
    {
        if (!started || !Objects.equals(dim, dimension))
        {
            started = true;
            dimension = dim;
            current = holder;
            lastLeft.clear();
            return null;
        }
        if (Objects.equals(holder, current))
        {
            return null;
        }
        final String from = current;
        current = holder;
        if (from != null)
        {
            lastLeft.put(from, tick);
        }
        boolean announce = false;
        if (holder != null)
        {
            final Long left = lastLeft.get(holder);
            announce = left == null || tick - left >= cooldownTicks;
        }
        if (lastLeft.size() > 64)
        {
            lastLeft.values().removeIf(t -> tick - t >= cooldownTicks);
        }
        return new Crossing(from, holder, announce);
    }

    public String current()
    {
        return current;
    }
}
