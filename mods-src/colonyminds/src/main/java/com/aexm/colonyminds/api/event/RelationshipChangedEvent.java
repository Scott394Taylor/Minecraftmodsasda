package com.aexm.colonyminds.api.event;

import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on {@code NeoForge.EVENT_BUS}, server thread, before a pair's values change.
 * <p>
 * Listeners may change {@link #getDelta()} or cancel. Romance in the delta has already been cleared if the
 * age rule fails, and it is cleared again after listeners run, so a listener cannot add romance to a pair
 * that includes a child.
 */
public class RelationshipChangedEvent extends Event implements ICancellableEvent
{
    private final ICitizenData a;
    private final ICitizenData b;
    private final RelationshipValues before;
    private final RelationshipDelta delta;
    private final ResourceLocation cause;

    public RelationshipChangedEvent(final ICitizenData a, final ICitizenData b, final RelationshipValues before, final RelationshipDelta delta, final ResourceLocation cause)
    {
        this.a = a;
        this.b = b;
        this.before = before;
        this.delta = delta;
        this.cause = cause;
    }

    public ICitizenData getCitizenA()
    {
        return a;
    }

    public ICitizenData getCitizenB()
    {
        return b;
    }

    public RelationshipValues getBefore()
    {
        return before;
    }

    /** Mutable. */
    public RelationshipDelta getDelta()
    {
        return delta;
    }

    public ResourceLocation getCause()
    {
        return cause;
    }
}
