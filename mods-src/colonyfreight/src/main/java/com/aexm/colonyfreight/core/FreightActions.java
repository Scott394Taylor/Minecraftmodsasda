package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.jobs.JobDeliveryman;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The player-facing changes, shared by {@code /colonyfreight} commands and the Warehouse Dispatch tab so both
 * validate the same way. Callers check MineColonies permissions (MANAGE_HUTS) before calling.
 */
public final class FreightActions
{
    public enum Result
    {
        OK,
        NO_CITIZEN,
        NOT_COURIER
    }

    private FreightActions()
    {
    }

    /** Dispatch mode on, or vanilla mode (the next scan hands unstarted assigned work back to MineColonies). */
    public static void setEnabled(final ColonyFreightData data, final boolean enabled)
    {
        data.enabled = enabled;
        data.nextScanTick = 0;
        FreightState.markDirty();
    }

    /** Seats a citizen as Dispatcher; a negative id clears the seat. The citizen keeps their job (docs/09 Q1). */
    public static Result setDispatcher(final IColony colony, final ColonyFreightData data, final int citizenId)
    {
        if (citizenId < 0)
        {
            data.dispatcherId = -1;
            FreightState.markDirty();
            return Result.OK;
        }
        if (colony.getCitizenManager().getCivilian(citizenId) == null)
        {
            return Result.NO_CITIZEN;
        }
        data.dispatcherId = citizenId;
        data.nextScanTick = 0;
        FreightState.markDirty();
        return Result.OK;
    }

    /** Sets a courier's routing role; Generalist removes the entry. */
    public static Result setRole(final IColony colony, final ColonyFreightData data, final int citizenId, final Specialization sp)
    {
        final ICitizenData c = colony.getCitizenManager().getCivilian(citizenId);
        if (c == null)
        {
            return Result.NO_CITIZEN;
        }
        if (!(c.getJob() instanceof JobDeliveryman))
        {
            return Result.NOT_COURIER;
        }
        if (sp == Specialization.GENERALIST)
        {
            data.specializations.remove(citizenId);
        }
        else
        {
            data.specializations.put(citizenId, sp);
        }
        FreightState.markDirty();
        return Result.OK;
    }

    /** Citizens ranked by Intelligence + Adaptability, the two skills that drive {@code DispatcherProfile}. */
    public static List<ICitizenData> candidates(final IColony colony, final int max)
    {
        final List<ICitizenData> all = new ArrayList<>(colony.getCitizenManager().getCitizens());
        all.sort(Comparator.comparingInt(FreightActions::dispatchSkill).reversed().thenComparingInt(ICitizenData::getId));
        return all.subList(0, Math.min(max, all.size()));
    }

    public static int dispatchSkill(final ICitizenData c)
    {
        return c.getCitizenSkillHandler().getLevel(Skill.Intelligence) + c.getCitizenSkillHandler().getLevel(Skill.Adaptability);
    }
}
