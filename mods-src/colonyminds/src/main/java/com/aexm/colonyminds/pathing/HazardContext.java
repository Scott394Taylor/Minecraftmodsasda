package com.aexm.colonyminds.pathing;

import com.aexm.colonyminds.autonomy.Trait;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.world.entity.Mob;

import java.util.List;
import java.util.Map;

/**
 * Immutable inputs for one path job, captured on the server thread when the job is created, then read on
 * MineColonies' pathfinding thread.
 *
 * @param memory         hazard memory snapshot (cell key → heat), immutable.
 * @param threats        hostile mobs / explosives near the start, immutable.
 * @param night          night at job start.
 * @param thunder        thunderstorm at job start.
 * @param riskMultiplier M from {@link HazardCostModel#riskMultiplier}.
 * @param isGuard        guards ignore threat costs.
 * @param weights        cost weights from config.
 * @param checkDark      config: dark-node penalty enabled.
 */
public record HazardContext(
    Map<Long, Float> memory,
    List<Threat> threats,
    boolean night,
    boolean thunder,
    double riskMultiplier,
    boolean isGuard,
    HazardCostModel.Weights weights,
    boolean checkDark)
{
    /** A threat point: falloff radius r and weight relative to the threat weight (creepers/TNT > 1). */
    public record Threat(double x, double y, double z, double radius, double relativeWeight)
    {
    }

    public static final HazardContext NONE = new HazardContext(Map.of(), List.of(), false, false, 1.0, false, HazardCostModel.Weights.DEFAULT, false);

    /** Server thread only. */
    public static HazardContext capture(final Mob mob)
    {
        if (!(mob instanceof AbstractEntityCitizen citizen) || citizen.getCitizenData() == null
            || !ColonyMindsConfig.loaded() || !ColonyMindsConfig.PATH_COSTS.get() || citizen.level().isClientSide())
        {
            return NONE;
        }
        final ICitizenData data = citizen.getCitizenData();
        final ColonyData colony = ColonyMindsState.colonyData(data.getColony());
        final CitizenMind mind = colony == null ? null : colony.minds.get(data.getId());

        double traitFactor = 1.0;
        if (mind != null)
        {
            traitFactor += 0.4 * mind.traits.getOrDefault(Trait.CAUTIOUS, 0f);
            traitFactor -= 0.3 * mind.traits.getOrDefault(Trait.BOLD, 0f);
        }
        final double health = citizen.getMaxHealth() <= 0 ? 1 : citizen.getHealth() / citizen.getMaxHealth();
        final double m = HazardCostModel.riskMultiplier(health, citizen.getArmorValue(), traitFactor);
        final boolean guard = data.getJob() != null && data.getJob().isGuard();

        return new HazardContext(
            colony == null ? Map.of() : colony.hazards.snapshot(),
            ColonyMindsState.threatsNear(data.getColony(), citizen.blockPosition()),
            citizen.level().isNight(),
            citizen.level().isThundering(),
            m,
            guard,
            ColonyMindsConfig.weights(),
            ColonyMindsConfig.DARK_PENALTY.get());
    }
}
