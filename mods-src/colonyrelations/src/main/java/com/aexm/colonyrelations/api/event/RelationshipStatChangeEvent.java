package com.aexm.colonyrelations.api.event;

import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.Stat;
import com.minecolonies.api.colony.IColony;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Posted on {@code NeoForge.EVENT_BUS} (server thread) before a stat change is applied. Cancel it to drop the change,
 * or scale/replace the amount. The amount here is before trait multipliers and diminishing returns.
 * RomanceGate runs after every listener: a romance change on a pair that fails the gate is dropped regardless.
 */
public class RelationshipStatChangeEvent extends Event implements ICancellableEvent
{
    private final IColony colony;
    private final PartyRef from;
    private final PartyRef to;
    private final Stat stat;
    private final Reason reason;
    private float amount;

    public RelationshipStatChangeEvent(final IColony colony, final PartyRef from, final PartyRef to, final Stat stat, final float amount, final Reason reason)
    {
        this.colony = colony;
        this.from = from;
        this.to = to;
        this.stat = stat;
        this.amount = amount;
        this.reason = reason;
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

    public Stat getStat()
    {
        return stat;
    }

    public Reason getReason()
    {
        return reason;
    }

    public float getAmount()
    {
        return amount;
    }

    public void setAmount(final float amount)
    {
        this.amount = amount;
    }

    public void scale(final float factor)
    {
        this.amount *= factor;
    }
}
