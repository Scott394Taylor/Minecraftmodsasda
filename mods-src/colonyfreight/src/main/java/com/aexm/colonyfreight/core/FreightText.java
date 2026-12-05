package com.aexm.colonyfreight.core;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Text shared by the commands and the Dispatch tab, so both explain assignments the same way. */
public final class FreightText
{
    private FreightText()
    {
    }

    public static String seconds(final double ticks)
    {
        return String.format(Locale.ROOT, "%.1f", ticks / 20.0);
    }

    public static Component citizenName(final IColony colony, final int id)
    {
        final ICitizenData c = colony.getCitizenManager().getCivilian(id);
        return Component.literal(c == null ? "#" + id : c.getName());
    }

    /** "Name" for native picks, or "Name (Hauler, 3 stops, 182 blocks)" for Dispatcher assignments. */
    public static Component assignedTo(final IColony colony, final int id, final String note)
    {
        final Component name = citizenName(colony, id);
        if (note == null)
        {
            return name;
        }
        final String[] f = note.split("\\|");
        if (f.length < 4)
        {
            return name;
        }
        return Component.translatable("true".equals(f[3]) ? "colonyfreight.board.assigned_preempt" : "colonyfreight.board.assigned",
            name, Component.translatable("colonyfreight.spec." + f[0]), f[1], f[2]);
    }
}
