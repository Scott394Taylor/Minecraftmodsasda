package com.aexm.colonynations.ledger.book;

import java.util.regex.Pattern;

/**
 * A Ledger link: {@code <chapter>/<page>[/<entity>]}, for example {@code diplomacy/faction/12} (docs/ledger/design.md
 * section 5). Every page, bookmark, history entry and deep link is one of these strings. Chapter and page are lower-case
 * ids ({@code [a-z0-9_]+}); the entity is any id without a slash, at most 64 characters. Pure.
 */
public record LinkId(Chapter chapter, String page, String entity)
{
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");
    private static final int MAX_ENTITY = 64;

    /** Each chapter's first page. */
    public static final String COVER = "cover";
    /** The table of contents, a page of the Today chapter. */
    public static final LinkId CONTENTS = new LinkId(Chapter.TODAY, "contents", "");


    public LinkId
    {
        if (chapter == null)
        {
            throw new IllegalArgumentException("no chapter");
        }
        if (page == null || !ID.matcher(page).matches())
        {
            throw new IllegalArgumentException("bad page id: " + page);
        }
        entity = entity == null ? "" : entity;
        if (entity.length() > MAX_ENTITY || entity.indexOf('/') >= 0 || entity.indexOf('|') >= 0)
        {
            throw new IllegalArgumentException("bad entity id: " + entity);
        }
    }

    /** The cover of {@code chapter}. */
    public static LinkId cover(final Chapter chapter)
    {
        return new LinkId(chapter, COVER, "");
    }

    /** Parses a link, or returns null when it is not one (never throws). */
    public static LinkId parse(final String text)
    {
        if (text == null || text.isEmpty() || text.length() > 140)
        {
            return null;
        }
        final String[] parts = text.split("/", 3);
        final Chapter chapter = Chapter.byId(parts[0]);
        if (chapter == null)
        {
            return null;
        }
        try
        {
            return new LinkId(chapter, parts.length > 1 ? parts[1] : COVER, parts.length > 2 ? parts[2] : "");
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    /** True for a chapter cover. */
    public boolean isCover()
    {
        return COVER.equals(page) && entity.isEmpty();
    }

    @Override
    public String toString()
    {
        return chapter.id() + "/" + page + (entity.isEmpty() ? "" : "/" + entity);
    }
}
