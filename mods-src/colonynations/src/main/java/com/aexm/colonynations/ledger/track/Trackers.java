package com.aexm.colonynations.ledger.track;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One player's pinned trackers (spec 09 section 4.3, D-L5): at most {@link #MAX} ids {@code <kind>:<entity>}, in pin
 * order. The kind names a tracker provider registered with the Ledger API; the entity is the provider's (an event id,
 * a siege id). Pure.
 */
public final class Trackers
{
    public static final int MAX = 5;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}:[^|/\\s]{1,64}");

    private final List<String> pins = new ArrayList<>();

    public static boolean valid(final String id)
    {
        return id != null && ID.matcher(id).matches();
    }

    /** The kind part of an id. */
    public static String kind(final String id)
    {
        return id.substring(0, id.indexOf(':'));
    }

    /** The entity part of an id. */
    public static String entity(final String id)
    {
        return id.substring(id.indexOf(':') + 1);
    }

    public List<String> pins()
    {
        return List.copyOf(pins);
    }

    public boolean pinned(final String id)
    {
        return pins.contains(id);
    }

    public boolean full()
    {
        return pins.size() >= MAX;
    }

    /** Pins {@code id}; false when it is not valid, already pinned or the list is full. */
    public boolean pin(final String id)
    {
        if (!valid(id) || pins.contains(id) || full())
        {
            return false;
        }
        pins.add(id);
        return true;
    }

    public boolean unpin(final String id)
    {
        return pins.remove(id);
    }

    /** Replaces the list (a load); invalid and repeated ids and any past {@link #MAX} are dropped. */
    public void restore(final List<String> ids)
    {
        pins.clear();
        if (ids != null)
        {
            ids.forEach(this::pin);
        }
    }
}
