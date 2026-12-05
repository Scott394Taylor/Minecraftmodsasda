package com.aexm.colonyfreight.api.event;

import com.aexm.colonyfreight.api.FreightTaskView;
import com.minecolonies.api.colony.IColony;
import net.neoforged.bus.api.Event;

/**
 * Task board events, posted on {@code NeoForge.EVENT_BUS} on the server thread after each scan.
 * They describe what Colony Freight observed in MineColonies' request system; cancelling is not supported.
 */
public abstract class FreightTaskEvent extends Event
{
    private final IColony colony;
    private final FreightTaskView task;

    protected FreightTaskEvent(final IColony colony, final FreightTaskView task)
    {
        this.colony = colony;
        this.task = task;
    }

    public IColony getColony()
    {
        return colony;
    }

    public FreightTaskView getTask()
    {
        return task;
    }

    /** A courier task appeared in a Warehouse queue or a courier's queue. */
    public static final class Created extends FreightTaskEvent
    {
        public Created(final IColony colony, final FreightTaskView task)
        {
            super(colony, task);
        }
    }

    /** A courier took the task (it moved into that courier's own queue). */
    public static final class Assigned extends FreightTaskEvent
    {
        public Assigned(final IColony colony, final FreightTaskView task)
        {
            super(colony, task);
        }
    }

    /** The task left MineColonies' queues without failing. {@link #getLeadTicks()} is the lead time. */
    public static final class Completed extends FreightTaskEvent
    {
        private final long leadTicks;

        public Completed(final IColony colony, final FreightTaskView task, final long leadTicks)
        {
            super(colony, task);
            this.leadTicks = leadTicks;
        }

        public long getLeadTicks()
        {
            return leadTicks;
        }
    }

    /** The request failed or was cancelled. */
    public static final class Failed extends FreightTaskEvent
    {
        public Failed(final IColony colony, final FreightTaskView task)
        {
            super(colony, task);
        }
    }
}
