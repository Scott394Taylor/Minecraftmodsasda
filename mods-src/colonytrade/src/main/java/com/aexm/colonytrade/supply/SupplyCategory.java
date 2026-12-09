package com.aexm.colonytrade.supply;

import com.minecolonies.api.colony.requestsystem.requestable.Burnable;
import com.minecolonies.api.colony.requestsystem.requestable.Food;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.Tool;

/**
 * What kinds of open requests a supply route covers (bit flags).
 */
public final class SupplyCategory
{
    /** Blocks and items for builders and other workers (Stack, StackList, tag and minimum-stack requests). */
    public static final int MATERIALS = 1;
    /** Tools, weapons and armour (MineColonies' Tool requests, e.g. guards asking for a sword). */
    public static final int GEAR = 2;
    /** Food and fuel. */
    public static final int FOOD = 4;

    public static final int ALL = MATERIALS | GEAR | FOOD;

    private SupplyCategory()
    {
    }

    public static int of(final IDeliverable deliverable)
    {
        if (deliverable instanceof Tool)
        {
            return GEAR;
        }
        if (deliverable instanceof Food || deliverable instanceof Burnable)
        {
            return FOOD;
        }
        return MATERIALS;
    }
}
