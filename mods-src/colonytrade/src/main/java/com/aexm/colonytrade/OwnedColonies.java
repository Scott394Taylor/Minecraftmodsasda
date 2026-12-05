package com.aexm.colonytrade;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server-side helpers about which colonies a player owns.
 */
public final class OwnedColonies
{
    private OwnedColonies()
    {
    }

    /**
     * @return every colony (any dimension) whose owner is the given player.
     */
    public static List<IColony> of(final UUID owner)
    {
        final List<IColony> result = new ArrayList<>();
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (isOwner(colony, owner))
            {
                result.add(colony);
            }
        }
        return result;
    }

    public static boolean isOwner(final IColony colony, final UUID player)
    {
        return colony != null && player != null && player.equals(colony.getPermissions().getOwner());
    }

    public static int limit()
    {
        return ColonyTradeConfig.MAX_COLONIES_PER_PLAYER.get();
    }
}
