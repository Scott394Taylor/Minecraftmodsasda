package com.aexm.colonyrelations.api.event;

import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.RomanticState;
import com.minecolonies.api.colony.IColony;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Posted before a romantic/family state changes. Cancellable. A listener cannot force a romantic state onto a pair
 * that fails RomanceGate: the gate is checked again after this event.
 */
public class RelationshipStateChangeEvent extends Event implements ICancellableEvent
{
    private final IColony colony;
    private final PartyRef from;
    private final PartyRef to;
    private final RomanticState previous;
    private final RomanticState next;

    public RelationshipStateChangeEvent(final IColony colony, final PartyRef from, final PartyRef to, final RomanticState previous, final RomanticState next)
    {
        this.colony = colony;
        this.from = from;
        this.to = to;
        this.previous = previous;
        this.next = next;
    }

    public IColony getColony()
    {
        return colony;
    }

    public PartyRef getFrom()
    {
        return from;
    }

    public PartyRef getTo()
    {
        return to;
    }

    public RomanticState getPrevious()
    {
        return previous;
    }

    public RomanticState getNext()
    {
        return next;
    }
}
