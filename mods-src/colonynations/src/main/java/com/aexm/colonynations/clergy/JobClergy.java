package com.aexm.colonynations.clergy;

import com.minecolonies.api.client.render.modeltype.ModModelTypes;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.jobs.AbstractJob;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * The clergy job (design 4.1). MineColonies has no priest model (ground-truth Q1.4), so the worker reuses a stock one:
 * the teacher's for most traditions, the noble's for the Military Order's priest-brothers (D-R18, no new textures). The
 * model is read when the job is set ({@code CitizenJobHandler}), so a colony whose government changes shows the new look
 * from the next job change or reload.
 */
public class JobClergy extends AbstractJob<EntityAIClergy, JobClergy>
{
    public JobClergy(final ICitizenData citizen)
    {
        super(citizen);
    }

    @NotNull
    @Override
    public EntityAIClergy generateAI()
    {
        return new EntityAIClergy(this);
    }

    @NotNull
    @Override
    public ResourceLocation getModel()
    {
        final IColony colony = getColony();
        final boolean brother = colony != null && ClergyLook.priestBrothers(colony.getID());
        return brother ? ModModelTypes.NOBLE_ID : ModModelTypes.TEACHER_ID;
    }
}
