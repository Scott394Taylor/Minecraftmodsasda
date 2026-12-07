package com.aexm.colonynations.markethut;

import com.minecolonies.api.client.render.modeltype.ModModelTypes;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * The Merchant job (docs/economy/design.md 13). MineColonies has no merchant model, so the worker reuses the stock
 * teacher's model (no new textures), as the clergy do.
 */
public class JobMerchant extends AbstractJob<EntityAIMerchant, JobMerchant>
{
    public JobMerchant(final ICitizenData citizen)
    {
        super(citizen);
    }

    @NotNull
    @Override
    public EntityAIMerchant generateAI()
    {
        return new EntityAIMerchant(this);
    }

    @NotNull
    @Override
    public ResourceLocation getModel()
    {
        return ModModelTypes.TEACHER_ID;
    }
}
