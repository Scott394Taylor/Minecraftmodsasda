package com.aexm.colonyminds.pathing;

import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.ColonyData;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.colony.interactionhandling.InteractionValidatorRegistry;
import com.minecolonies.core.colony.interactionhandling.StandardInteraction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * Hazard and stuck reports through MineColonies' citizen interactions (docs A4, A5).
 * <p>
 * MineColonies only keeps a standard interaction while a validator registered for its key returns true
 * ({@code ServerCitizenInteraction#isValid}). Colony Minds registers its validators at setup; if the mod is
 * removed, the validators are gone, the saved interactions become invalid and MineColonies deletes them.
 */
public final class HazardReporter
{
    public static final String[] CAUSES = {"fire", "drown", "fall", "mob", "explosion", "stuck", "other"};
    public static final String STUCK_KEY = "colonyminds.stuck.report";

    private HazardReporter()
    {
    }

    /** Called once from common setup. Validators keep a report open while the cause still applies. */
    public static void registerValidators()
    {
        for (final String cause : CAUSES)
        {
            InteractionValidatorRegistry.registerStandardPredicate(
                Component.translatable("colonyminds.hazard.report." + cause), HazardReporter::anyHotCell);
        }
        InteractionValidatorRegistry.registerStandardPredicate(Component.translatable(STUCK_KEY), HazardReporter::anyHotCell);
    }

    /**
     * Shows a stuck report. The validator component must be the same key (without arguments) that was
     * registered, so the inquiry carries the arguments and the validator does not.
     */
    public static void reportStuck(final ICitizenData citizen, final BlockPos where)
    {
        citizen.triggerInteraction(new StandardInteraction(
            Component.translatable(STUCK_KEY + ".text", citizen.getName(), where.getX(), where.getY(), where.getZ()),
            Component.translatable(STUCK_KEY),
            ChatPriority.CHITCHAT));
    }

    public static void reportHazard(final ICitizenData citizen, final String cause, final String place)
    {
        citizen.triggerInteraction(new StandardInteraction(
            Component.translatable("colonyminds.hazard.report." + cause + ".text", citizen.getName(), place),
            Component.translatable("colonyminds.hazard.report." + cause),
            ChatPriority.CHITCHAT));
    }

    /** Valid while the colony still has a cell hot enough to report. */
    private static boolean anyHotCell(final ICitizenData citizen)
    {
        final ColonyData data = ColonyMindsState.colonyData(citizen.getColony());
        if (data == null)
        {
            return false;
        }
        for (final Map.Entry<Long, Float> e : data.hazards.snapshot().entrySet())
        {
            if (e.getValue() >= 0.3f)
            {
                return true;
            }
        }
        return false;
    }
}
