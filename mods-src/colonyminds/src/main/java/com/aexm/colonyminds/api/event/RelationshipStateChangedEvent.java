package com.aexm.colonyminds.api.event;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;

/**
 * Fired on {@code NeoForge.EVENT_BUS}, server thread, after a pair moved to a new state. Not cancellable.
 */
public class RelationshipStateChangedEvent extends Event
{
    private final ICitizenData a;
    private final ICitizenData b;
    private final ResourceLocation from;
    private final ResourceLocation to;

    public RelationshipStateChangedEvent(final ICitizenData a, final ICitizenData b, final ResourceLocation from, final ResourceLocation to)
    {
        this.a = a;
        this.b = b;
        this.from = from;
        this.to = to;
    }

    public ICitizenData getCitizenA()
    {
        return a;
    }

    public ICitizenData getCitizenB()
    {
        return b;
    }

    public ResourceLocation getFrom()
    {
        return from;
    }

    public ResourceLocation getTo()
    {
        return to;
    }
}
