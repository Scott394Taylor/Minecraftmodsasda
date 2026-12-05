package com.aexm.colonyminds.pathing;

import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.ColonyData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Feeds the hazard memory from NeoForge events (docs A2).
 */
public final class HazardListener
{
    private HazardListener()
    {
    }

    public static void onCitizenDamaged(final LivingDamageEvent.Post event)
    {
        if (!(event.getEntity() instanceof AbstractEntityCitizen citizen) || citizen.level().isClientSide() || citizen.getCitizenData() == null
            || !ColonyMindsConfig.PATHING_ENABLED.get())
        {
            return;
        }
        final float max = Math.max(1f, citizen.getMaxHealth());
        final float heat = Math.min(1f, event.getNewDamage() / max) * 0.5f;
        ColonyMindsState.recordHazard(citizen.getCitizenData(), citizen.blockPosition(), heat, causeOf(event.getSource()));
    }

    public static int causeOf(final DamageSource source)
    {
        if (source.is(DamageTypeTags.IS_FIRE))
        {
            return HazardMap.CAUSE_FIRE;
        }
        if (source.is(DamageTypeTags.IS_DROWNING))
        {
            return HazardMap.CAUSE_DROWN;
        }
        if (source.is(DamageTypeTags.IS_FALL))
        {
            return HazardMap.CAUSE_FALL;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION))
        {
            return HazardMap.CAUSE_EXPLOSION;
        }
        if (source.getEntity() != null)
        {
            return HazardMap.CAUSE_MOB;
        }
        return HazardMap.CAUSE_OTHER;
    }

    public static void onBlockBroken(final BlockEvent.BreakEvent event)
    {
        clear(event.getLevel() instanceof Level level ? level : null, event.getPos());
    }

    public static void onBlockPlaced(final BlockEvent.EntityPlaceEvent event)
    {
        clear(event.getLevel() instanceof Level level ? level : null, event.getPos());
    }

    private static void clear(final Level level, final net.minecraft.core.BlockPos pos)
    {
        if (level == null || level.isClientSide() || !ColonyMindsConfig.loaded())
        {
            return;
        }
        final IColony colony = IColonyManager.getInstance().getIColony(level, pos);
        final ColonyData data = ColonyMindsState.colonyData(colony);
        if (data != null)
        {
            data.hazards.clearAround(pos, 2);
        }
    }
}
