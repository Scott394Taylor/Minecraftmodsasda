package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;

import java.util.List;

/**
 * One alert (spec 09 section 4.1; docs/ledger/design.md sections 6 and 7.2): a priority, a one-line message (a
 * translation key and plain string arguments, resolved on the client), a deep link, an expiry and the module that raised
 * it. Times are Ledger ticks (the counter in {@code LedgerSavedData}): they advance only while the server ticks, so a paused game freezes
 * them and a save keeps them exactly (audit fix S09-2), and a slept night counts in full ({@link LedgerClock}, D-L51). Pure.
 *
 * @param id          unique per player (given by {@link Alerts#add})
 * @param priority    Critical, Decision or Info
 * @param chapter     the chapter whose ribbon and mute switch it belongs to
 * @param module      the module that raised it, for logs and the line's tooltip
 * @param group       alerts of one chapter with the same non-empty group collapse into one line ("3 caravans delayed")
 * @param key         translation key of the message
 * @param args        plain arguments of the message
 * @param link        deep link ({@code chapter/page[/entity]}) or ""
 * @param raisedTick  Ledger tick it was raised
 * @param expiresTick Ledger tick it expires at, or -1 for never (until dismissed)
 * @param day         realm day it was raised ({@code WorldState.day})
 */
public record Alert(long id, Priority priority, Chapter chapter, String module, String group, String key, List<String> args, String link,
                    long raisedTick, long expiresTick, long day)
{
    /** Spec 09 section 4.1; the weights order the decision queue too (D-L8). */
    public enum Priority
    {
        CRITICAL(3), DECISION(2), INFO(1);

        private final int weight;

        Priority(final int weight)
        {
            this.weight = weight;
        }

        public int weight()
        {
            return weight;
        }

        public String id()
        {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Priority byId(final String id)
        {
            for (final Priority p : values())
            {
                if (p.id().equals(id))
                {
                    return p;
                }
            }
            return null;
        }
    }

    /** An argument that starts with this is a translation key (a treaty type, a government), not a plain name. */
    public static final String KEY = "#";

    /** Arguments longer than this are cut (the message is one line). */
    public static final int MAX_ARG = 80;
    public static final int MAX_ARGS = 6;

    public Alert
    {
        if (priority == null || chapter == null || key == null || key.isEmpty())
        {
            throw new IllegalArgumentException("bad alert");
        }
        module = module == null ? "" : module;
        group = group == null ? "" : group;
        link = link == null ? "" : link;
        args = args == null ? List.of() : args.stream().limit(MAX_ARGS).map(a -> a == null ? "" : a.length() > MAX_ARG ? a.substring(0, MAX_ARG) : a).toList();
    }

    /** A copy with another id and raise time (an alert enters a player's list). */
    public Alert at(final long newId, final long tick)
    {
        final long life = expiresTick < 0 ? -1 : expiresTick - raisedTick;
        return new Alert(newId, priority, chapter, module, group, key, args, link, tick, life < 0 ? -1 : tick + life, day);
    }

    /** True once {@code now} has reached the expiry. */
    public boolean expired(final long now)
    {
        return expiresTick >= 0 && now >= expiresTick;
    }

    /** Ticks left, or -1 for never. */
    public long left(final long now)
    {
        return expiresTick < 0 ? -1 : Math.max(0, expiresTick - now);
    }

    /** Same message and place: a new one replaces the old instead of adding a line. */
    boolean sameAs(final Alert o)
    {
        return chapter == o.chapter && group.equals(o.group) && key.equals(o.key) && link.equals(o.link) && args.equals(o.args);
    }
}
