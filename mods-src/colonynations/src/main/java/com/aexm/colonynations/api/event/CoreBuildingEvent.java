package com.aexm.colonynations.api.event;

/**
 * A capital core building changed (Capitals, spec 08 Phase 5; docs/capitals/design.md 7 and 11): action {@code BUILT},
 * {@code UPGRADED}, {@code REPLACED} (demolished to free its slot), {@code DISABLED} (its holder may not use it) or
 * {@code HELD} (a captor whose government unlocks it uses it). Posted after the change on the server thread.
 */
public class CoreBuildingEvent extends NationsEvent
{
    private final String factionId;
    private final String settlementId;
    private final String type;
    private final int slot;
    private final String action;

    public CoreBuildingEvent(final String factionId, final String settlementId, final String type, final int slot, final String action)
    {
        this.factionId = factionId;
        this.settlementId = settlementId;
        this.type = type;
        this.slot = slot;
        this.action = action;
    }

    public String factionId()
    {
        return factionId;
    }

    public String settlementId()
    {
        return settlementId;
    }

    /** The core building type ({@code core_buildings/<type>.json}). */
    public String type()
    {
        return type;
    }

    public int slot()
    {
        return slot;
    }

    /** {@code BUILT}, {@code UPGRADED}, {@code REPLACED}, {@code DISABLED} or {@code HELD}. */
    public String action()
    {
        return action;
    }
}
