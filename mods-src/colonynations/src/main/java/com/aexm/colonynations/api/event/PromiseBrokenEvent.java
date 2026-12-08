package com.aexm.colonynations.api.event;

/**
 * Settlement and Diplomacy Overhaul (spec 10 sections 6.4 and "Public API"; docs/overhaul/design.md 8.10): faction
 * {@code promiserId} broke the promise it made to {@code askerId}. {@code kind} is border (it settled near the asker's
 * border), missionaries (it sent missionaries to the asker's towns) or outpost (the outpost {@code targetId} still stood
 * when due; null for the other kinds). Posted on the server thread within a tick of the break; a notification, not
 * cancellable.
 */
public class PromiseBrokenEvent extends NationsEvent
{
    private final String promiserId;
    private final String askerId;
    private final String kind;
    private final String targetId;

    public PromiseBrokenEvent(final String promiserId, final String askerId, final String kind, final String targetId)
    {
        this.promiserId = promiserId;
        this.askerId = askerId;
        this.kind = kind;
        this.targetId = targetId;
    }

    public String promiserId()
    {
        return promiserId;
    }

    public String askerId()
    {
        return askerId;
    }

    public String kind()
    {
        return kind;
    }

    public String targetId()
    {
        return targetId;
    }
}
