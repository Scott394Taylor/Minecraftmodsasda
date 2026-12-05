package com.aexm.colonyminds.textevent;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Fixed positional arguments for every line, so the client does the translation:
 * %1$s citizen, %2$s other, %3$s job, %4$s building, %5$s colony.
 */
public final class Placeholders
{
    private Placeholders()
    {
    }

    public static Object[] args(final ICitizenData speaker, @Nullable final ICitizenData other)
    {
        final IBuilding work = speaker.getWorkBuilding();
        return new Object[] {
            speaker.getName(),
            other == null ? "" : other.getName(),
            speaker.getJob() == null ? Component.translatable("colonyminds.job.none")
                : Component.translatable(speaker.getJob().getJobRegistryEntry().getTranslationKey()),
            work == null ? Component.translatable("colonyminds.building.none") : Component.literal(work.getBuildingDisplayName()),
            speaker.getColony().getName()
        };
    }
}
