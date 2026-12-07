package com.aexm.colonynations.ui;

import com.aexm.colonynations.network.CapitalHutPayload;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;

/**
 * Client side of the capital huts' build-tool greying (spec 08 Phase 4, design 9.3): the last capital colony the server
 * sent ({@link CapitalHutPayload}). Until one arrives (a server without Colony Nations, or the first seconds after
 * joining) nothing is greyed; the server's placement check decides in every case.
 */
public final class CapitalHutClient
{
    private static volatile boolean known;
    private static volatile String dimension = "";
    private static volatile int colonyId = -1;

    private CapitalHutClient()
    {
    }

    public static void onCapital(final CapitalHutPayload payload)
    {
        dimension = payload.dimension();
        colonyId = payload.colonyId();
        known = true;
    }

    /** Leaving a world: forget it. */
    public static void clear()
    {
        known = false;
        dimension = "";
        colonyId = -1;
    }

    /**
     * The extra requirement line at {@code pos}, or null when the hut may go there as far as the client knows: the
     * colony MineColonies' own check looks at ({@code IColonyManager#getClosestColonyView}) is the player's capital.
     */
    public static MutableComponent requirement(final Level level, final BlockPos pos)
    {
        if (!known || level == null)
        {
            return null;
        }
        final IColonyView view = IColonyManager.getInstance().getClosestColonyView(level, pos);
        if (view == null)
        {
            return null;
        }
        final boolean capital = colonyId >= 0 && view.getID() == colonyId && level.dimension().location().toString().equals(dimension);
        return capital ? null : Component.translatable("colonynations.capital.place.only_capital").withStyle(ChatFormatting.RED);
    }
}
