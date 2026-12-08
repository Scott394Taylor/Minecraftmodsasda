package com.aexm.colonynations.ledger.data;

import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.History;
import com.aexm.colonynations.ledger.book.LinkId;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What the book remembers for one player, saved with the world (audit fix S09-5, D-L12; docs/ledger/design.md section
 * 6): the page open when the book was closed, each chapter's last page and scroll position, and whether the player was
 * given the physical book (D-L7). Places travel as strings {@code "<link>|<scroll>"}, which is also how they are saved
 * and sent; a string that is not a valid place is dropped. Pure.
 */
public final class LedgerMemory
{
    /**
     * Save format of one player's entry. Phase 4's alerts and muted chapters are extra keys that older builds ignore,
     * so the format stays 1 and a rollback keeps every player's place and book.
     */
    public static final int VERSION = 1;

    private LinkId last = LinkId.CONTENTS;
    private final Map<Chapter, History.Place> places = new EnumMap<>(Chapter.class);
    private boolean bookGiven;
    /** The Chronicle's sequence number up to which this player has looked ("since you last looked", Phase 4). */
    private long chronicleSeen;
    /** Pinned HUD trackers (Phase 4 part 3, D-L5). */
    private final com.aexm.colonynations.ledger.track.Trackers trackers = new com.aexm.colonynations.ledger.track.Trackers();
    private final com.aexm.colonynations.ledger.track.Alerts alerts = new com.aexm.colonynations.ledger.track.Alerts();
    /** Per chapter, the Ledger clock's tick when the player last left it (Phase 5 part 3, D-L41); absent = never. */
    private final Map<Chapter, Long> looked = new EnumMap<>(Chapter.class);

    /** The player's alerts and muted chapters (Phase 4). */
    public com.aexm.colonynations.ledger.track.Alerts alerts()
    {
        return alerts;
    }

    public LinkId last()
    {
        return last;
    }

    public void last(final LinkId link)
    {
        this.last = link == null ? LinkId.CONTENTS : link;
    }

    public Map<Chapter, History.Place> places()
    {
        return Map.copyOf(places);
    }

    public com.aexm.colonynations.ledger.track.Trackers trackers()
    {
        return trackers;
    }

    public long chronicleSeen()
    {
        return chronicleSeen;
    }

    public void chronicleSeen(final long seq)
    {
        chronicleSeen = Math.max(0, seq);
    }

    /** When the player last left each chapter (ticks of the Ledger clock). */
    public Map<Chapter, Long> looked()
    {
        return Map.copyOf(looked);
    }

    public void looked(final Chapter c, final long tick)
    {
        if (c != null)
        {
            looked.merge(c, tick, Math::max);
        }
    }

    /** Replaces the markers with the valid ones of {@code encoded}. */
    public void restoreLooked(final List<String> encoded)
    {
        looked.clear();
        if (encoded != null)
        {
            for (final String s : encoded)
            {
                final Map.Entry<Chapter, Long> e = com.aexm.colonynations.ledger.track.Unread.decode(s);
                if (e != null)
                {
                    looked.merge(e.getKey(), e.getValue(), Math::max);
                }
            }
        }
    }

    public List<String> encodedLooked()
    {
        final List<String> out = new ArrayList<>();
        looked.forEach((c, t) -> out.add(com.aexm.colonynations.ledger.track.Unread.encode(c, t)));
        return out;
    }

    public boolean bookGiven()
    {
        return bookGiven;
    }

    public void bookGiven(final boolean given)
    {
        this.bookGiven = given;
    }

    /** Replaces the places with the valid ones of {@code encoded}; one per chapter, the last one wins. */
    public void places(final List<String> encoded)
    {
        places.clear();
        if (encoded == null)
        {
            return;
        }
        for (final String s : encoded)
        {
            final History.Place p = decode(s);
            if (p != null)
            {
                places.put(p.link().chapter(), p);
            }
        }
    }

    /** The places as strings, in chapter order. */
    public List<String> encodedPlaces()
    {
        final List<String> out = new ArrayList<>();
        for (final History.Place p : places.values())
        {
            out.add(encode(p));
        }
        return out;
    }

    public static String encode(final History.Place place)
    {
        return place.link() + "|" + place.scroll();
    }

    /** The place in {@code s}, or null. Scroll positions are clamped to 0..100000. */
    public static History.Place decode(final String s)
    {
        if (s == null)
        {
            return null;
        }
        final int bar = s.lastIndexOf('|');
        if (bar <= 0)
        {
            return null;
        }
        final LinkId link = LinkId.parse(s.substring(0, bar));
        if (link == null)
        {
            return null;
        }
        try
        {
            final int scroll = Integer.parseInt(s.substring(bar + 1));
            return new History.Place(link, Math.min(100_000, Math.max(0, scroll)));
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }
}
