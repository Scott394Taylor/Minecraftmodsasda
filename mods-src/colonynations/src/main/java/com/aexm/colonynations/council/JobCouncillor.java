package com.aexm.colonynations.council;

import com.aexm.colonynations.capital.LeaderLook;
import com.aexm.colonynations.government.Council;
import com.minecolonies.api.client.render.modeltype.ModModelTypes;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * A council seat as a job (spec 01 section 1.4). The seat ("leader", "steward", ...) comes from the job entry that
 * made the job, so it needs no saved data of its own. Councillors look like MineColonies' nobles, the leader's seat
 * like an aristocrat (both are stock citizen models), except an AI capital's leader seat, which wears the faction's own
 * leader look (capitals design 15.27, {@link LeaderLook}).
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
        if (!Council.LEADER.equals(seat))
        {
            return ModModelTypes.NOBLE_ID;
        }
        final String look = getColony() == null ? null : LeaderLook.forColony(getColony().getID());
        return look == null ? ModModelTypes.ARISTOCRAT_ID : ResourceLocation.parse(look);
    }
}
