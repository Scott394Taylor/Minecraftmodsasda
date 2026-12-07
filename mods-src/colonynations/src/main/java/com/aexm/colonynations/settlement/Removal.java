package com.aexm.colonynations.settlement;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.modules.ICommonSettingsModule;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * What happens to the real colony of an AI town that is abandoned (the simulation drops it below 2 people) or
 * dissolved with {@code /colonynations dissolve} (config {@code removal.onRemoval}, docs/11-phase-2.md):
 * <ul>
 *   <li>RUINS (default): the colony and its buildings stay, protected by MineColonies as before, but everyone leaves:
 *       citizens are removed (not killed: no deaths, no graves) and the Town Hall's "move in" setting is switched off
 *       so MineColonies does not refill its first citizens. The record becomes a ruin; nothing simulates it.</li>
 *   <li>REMOVE: the colony is deleted through MineColonies ({@code deleteColonyByDimension}, buildings are kept as
 *       plain blocks); the record becomes a ruin without a colony.</li>
 * </ul>
 * The "move in" setting is the only MineColonies core class Colony Nations touches (listed in docs/00 section 7).
 */
public final class Removal
{
    private Removal()
    {
    }

    /** Applies {@code mode} to the settlement's colony; returns a short outcome id for logs and commands. */
    public static String dissolve(final NationsService service, final Settlement s, final NationsConfig.Removal mode)
    {
        if (s.playerOwned)
        {
            return "player";
        }
        final IColony colony = RealColonies.colony(s);
        s.state = SettlementState.RUIN;
        service.markDirty();
        if (colony == null)
        {
            s.colonyId = -1;
            return "ruin";
        }
        if (mode == NationsConfig.Removal.REMOVE)
        {
            final int id = colony.getID();
            s.colonyId = -1;
            IColonyManager.getInstance().deleteColonyByDimension(id, false, colony.getDimension());
            ColonyNations.LOGGER.info("[colonynations] {}: colony {} deleted (onRemoval REMOVE)", s.name, id);
            return "removed";
        }
        final int left = emptyOut(colony);
        ColonyNations.LOGGER.info("[colonynations] {}: {} citizen(s) left, colony {} kept as a ruin", s.name, left, colony.getID());
        return "ruins";
    }

    /**
     * Removes every citizen (entity discarded, data removed) and switches off moving in. Returns how many left. Public for
     * Outposts Phase 5a part 2 (an abandoned outpost's colony, after its citizens went home).
     */
    public static int emptyOut(final IColony colony)
    {
        int n = 0;
        for (final ICitizenData c : List.copyOf(colony.getCitizenManager().getCitizens()))
        {
            c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
            colony.getCitizenManager().removeCivilian(c);
            n++;
        }
        final ICommonSettingsModule settings = colony.getSettings();
        final BoolSetting moveIn = settings == null ? null : settings.getSetting(BuildingTownHall.MOVE_IN);
        if (moveIn != null && moveIn.getValue())
        {
            settings.updateSetting(BuildingTownHall.MOVE_IN, new BoolSetting(false, true), null);
        }
        colony.markDirty();
        return n;
    }
}
