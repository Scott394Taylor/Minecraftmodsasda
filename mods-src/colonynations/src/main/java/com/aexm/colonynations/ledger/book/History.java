package com.aexm.colonynations.ledger.book;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;

/**
 * The book's back and forward history and each chapter's last page and scroll position (spec 09 section 3,
 * "Navigation" and "Memory"; docs/ledger/design.md section 5). Opening a page pushes the current one onto the back
 * stack and clears the forward stack, as a web browser does. Each stack keeps the newest {@link #LIMIT} entries.
 * Pure.
 */
public final class History
{
    public static final int LIMIT = 64;

    /** A chapter's place: the page and how far it was scrolled (pixels). */
    public record Place(LinkId link, int scroll)
    {
        public Place
        {
            scroll = Math.max(0, scroll);
        }
    }

    private final Deque<LinkId> back = new ArrayDeque<>();
    private final Deque<LinkId> forward = new ArrayDeque<>();
    private final Map<Chapter, Place> places = new EnumMap<>(Chapter.class);
    private LinkId current;

    public History(final LinkId start)
    {
        this.current = start == null ? LinkId.CONTENTS : start;
    }

    public LinkId current()
    {
        return current;
    }

    /** Opens {@code link}; the page left goes onto the back stack. Opening the page already open changes nothing. */
    public void open(final LinkId link)
    {
        if (link == null || link.equals(current))
        {
            return;
        }
        push(back, current);
        forward.clear();
        current = link;
    }

    /** Goes back one page; false when there is none. */
    public boolean back()
    {
        if (back.isEmpty())
        {
            return false;
        }
        push(forward, current);
        current = back.pop();
        return true;
    }

    /** Goes forward one page; false when there is none. */
    public boolean forward()
    {
        if (forward.isEmpty())
        {
            return false;
        }
        push(back, current);
        current = forward.pop();
        return true;
    }

    public boolean canGoBack()
    {
        return !back.isEmpty();
    }

    public boolean canGoForward()
    {
        return !forward.isEmpty();
    }

    /** Remembers where the player was in the current page's chapter. */
    public void remember(final int scroll)
    {
        places.put(current.chapter(), new Place(current, scroll));
    }

    /** Sets a chapter's remembered place (from the save). */
    public void place(final Chapter chapter, final Place place)
    {
        if (chapter != null && place != null && place.link().chapter() == chapter)
        {
            places.put(chapter, place);
        }
    }

    /** Where to go when the chapter's ribbon is clicked: its last page, else its cover. */
    public Place placeOf(final Chapter chapter)
    {
        final Place p = places.get(chapter);
        return p != null ? p : new Place(chapter == Chapter.TODAY ? LinkId.CONTENTS : LinkId.cover(chapter), 0);
    }

    /** The remembered places, for the save. */
    public Map<Chapter, Place> places()
    {
        return Map.copyOf(places);
    }

    private static void push(final Deque<LinkId> stack, final LinkId link)
    {
        stack.push(link);
        while (stack.size() > LIMIT)
        {
            stack.removeLast();
        }
    }
}
