package com.aexm.colonyfreight.api.event;

import com.minecolonies.api.colony.IColony;
import net.neoforged.bus.api.Event;

/**
 * Storage events (Phase 3), posted on {@code NeoForge.EVENT_BUS} on the server thread. Informational only:
 * Colony Freight never adds or removes items because of them.
 */
public abstract class FreightStockEvent extends Event
{
    private final IColony colony;

    protected FreightStockEvent(final IColony colony)
    {
        this.colony = colony;
    }

    public IColony getColony()
    {
        return colony;
    }

    /**
     * The daily cycle count found items that left the Warehouse without a courier task ({@code delta < 0}).
     * Item is a registry id such as {@code minecraft:cobblestone}.
     */
    public static final class Discrepancy extends FreightStockEvent
    {
        private final String item;
        private final int delta;
        private final int colonyDay;

        public Discrepancy(final IColony colony, final String item, final int delta, final int colonyDay)
        {
            super(colony);
            this.item = item;
            this.delta = delta;
            this.colonyDay = colonyDay;
        }

        public String getItem()
        {
            return item;
        }

        public int getDelta()
        {
            return delta;
        }

        /**
         * The day the count ran on. Since 0.6.2 this is Colony Freight's day by the sun ({@code FreightClock}: a slept
         * night counts as a day, the same days as the KPI panel); before, it was MineColonies' colony day.
         */
        public int getColonyDay()
        {
            return colonyDay;
        }
    }
}
