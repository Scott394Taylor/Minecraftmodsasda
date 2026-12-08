package com.aexm.colonynations.api.event;

/**
 * A capital building was generated at runtime (Capitals, spec 08 Phase 7; docs/capitals/design.md 8.6, 11 and 15.22):
 * one event per building and form of a runtime pack, covering its five levels. Posted on the server thread once the pack
 * is written and registered with Structurize; not posted when a pack is reused from its cache.
 * <p>
 * {@code attempts} is how many attempts were made; {@code seed} is the level-1 seed of the attempt that passed (or of the
 * last one); with {@code fallback} the shipped "Minecolonies Original" blueprints were written instead and
 * {@code failure} names the check the last attempt failed (design 8.4).
 */
public class BlueprintGeneratedEvent extends NationsEvent
{
    private final String pack;
    private final String source;
    private final String building;
    private final String form;
    private final int attempts;
    private final long seed;
    private final boolean fallback;
    private final String failure;

    public BlueprintGeneratedEvent(final String pack, final String source, final String building, final String form, final int attempts,
                                   final long seed, final boolean fallback, final String failure)
    {
        this.pack = pack;
        this.source = source;
        this.building = building;
        this.form = form;
        this.attempts = attempts;
        this.seed = seed;
        this.fallback = fallback;
        this.failure = failure;
    }

    /** The generated Structurize pack, {@code "Colony Nations Capitals: <source>"}. */
    public String pack()
    {
        return pack;
    }

    /** The style pack whose materials were used. */
    public String source()
    {
        return source;
    }

    /** A capital hut ({@code palace} ...) or core building type ({@code grand_market} ...). */
    public String building()
    {
        return building;
    }

    /** {@code default} or a government id with a documented form. */
    public String form()
    {
        return form;
    }

    public int attempts()
    {
        return attempts;
    }

    public long seed()
    {
        return seed;
    }

    public boolean fallback()
    {
        return fallback;
    }

    /** The failed check of the last attempt; empty when an attempt passed. */
    public String failure()
    {
        return failure;
    }
}
