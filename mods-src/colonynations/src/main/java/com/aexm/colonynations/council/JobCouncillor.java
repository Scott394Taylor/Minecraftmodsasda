package com.aexm.colonynations.council;

import com.aexm.colonynations.government.Council;
import com.minecolonies.api.client.render.modeltype.ModModelTypes;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * A council seat as a job (spec 01 section 1.4). The seat ("leader", "steward", ...) comes from the job entry that
 * made the job, so it needs no saved data of its own. Councillors look like MineColonies' nobles, the leader's seat
 * like an aristocrat (both are stock citizen models).
 */
public class JobCouncillor extends AbstractJob<EntityAICouncillor, JobCouncillor>
{
    private final String seat;

    public JobCouncillor(final ICitizenData citizen, final String seat)
    {
        super(citizen);
        this.seat = seat;
    }

    public String seat()
    {
        return seat;
    }

    @NotNull
    @Override
    public EntityAICouncillor generateAI()
    {
        return new EntityAICouncillor(this);
    }

    @NotNull
    @Override
    public ResourceLocation getModel()
    {
        return Council.LEADER.equals(seat) ? ModModelTypes.ARISTOCRAT_ID : ModModelTypes.NOBLE_ID;
    }
}
