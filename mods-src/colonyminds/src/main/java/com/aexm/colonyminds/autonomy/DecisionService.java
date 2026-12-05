package com.aexm.colonyminds.autonomy;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.pathing.HazardMap;
import com.aexm.colonyminds.relationship.RelationshipGraph;
import com.aexm.colonyminds.textevent.TextEventService;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One citizen's scheduler turn: needs, leisure choice, proximity drivers, random text events.
 * Career and upgrade decisions (docs B3, B4) run from {@link CareerAndUpgradeAdvisor} once per Minecraft day.
 */
public final class DecisionService
{
    private static final Random RANDOM = new Random();
    private static final double PROXIMITY_SQ = 6 * 6;

    private DecisionService()
    {
    }

    public static void onTurn(final ICitizenData citizen, final EntityCitizen entity, final CitizenActivityHook hook, final ColonyData data)
    {
        final CitizenMind mind = data.minds.get(citizen.getId());
        if (mind == null)
        {
            return;
        }
        final long now = entity.level().getGameTime();
        updateNeeds(citizen, entity, mind, data, now);

        final ICitizenData nearby = nearestCitizen(citizen, entity);
        if (nearby != null && ColonyMindsConfig.RELATIONSHIPS_ENABLED.get())
        {
            proximityDriver(citizen, nearby, data, now);
        }
        if (nearby != null || entity.getCitizenAI().getState() == CitizenAIState.IDLE)
        {
            ColonyMinds.textEvents().onTurn(citizen, nearby);
        }

        if (entity.getCitizenAI().getState() == CitizenAIState.IDLE)
        {
            chooseLeisure(citizen, entity, hook, mind, data, now);
        }
        CareerAndUpgradeAdvisor.maybeRunDaily(citizen, mind, data, now);
    }

    /** Needs from docs B2. Food and rest mirror MineColonies; the rest are Colony Minds' own. */
    static void updateNeeds(final ICitizenData citizen, final EntityCitizen entity, final CitizenMind mind, final ColonyData data, final long now)
    {
        final long time = entity.level().getDayTime() % 24000L;
        mind.needs.put(Need.FOOD, (float) (1.0 - citizen.getSaturation() / ICitizenData.MAX_SATURATION));
        mind.needs.put(Need.REST, (float) Math.max(0, Math.min(1, (time - 11000) / 2000.0)));
        float safety = 0;
        final Map<Long, Float> heat = data.hazards.snapshot();
        if (citizen.getHomeBuilding() != null)
        {
            safety = Math.max(safety, heatAt(heat, citizen.getHomeBuilding().getPosition()));
        }
        if (citizen.getWorkBuilding() != null)
        {
            safety = Math.max(safety, heatAt(heat, citizen.getWorkBuilding().getPosition()));
        }
        mind.needs.put(Need.SAFETY, safety);
        final float rate = 1f + 0.5f * mind.traits.getOrDefault(Trait.SOCIABLE, 0f) - 0.5f * mind.traits.getOrDefault(Trait.RESERVED, 0f);
        mind.needs.put(Need.SOCIAL, (float) Math.min(1, (now - mind.lastSocialTick) * rate / 48000.0));
        final boolean working = entity.getCitizenAI().getState() == CitizenAIState.WORKING;
        final float leisure = mind.needs.getOrDefault(Need.LEISURE, 0f) + (working ? 200f / 24000f : -200f / 6000f);
        mind.needs.put(Need.LEISURE, Math.max(0, Math.min(1, leisure)));
        final float duty = 0.5f + 0.3f * mind.traits.getOrDefault(Trait.AMBITIOUS, 0f) + 0.2f * mind.traits.getOrDefault(Trait.DILIGENT, 0f)
            - 0.3f * mind.traits.getOrDefault(Trait.LAZY, 0f) - 0.2f * mind.traits.getOrDefault(Trait.EASYGOING, 0f);
        mind.needs.put(Need.DUTY, Math.max(0, Math.min(1, duty)));
    }

    private static float heatAt(final Map<Long, Float> heat, final BlockPos pos)
    {
        return heat.getOrDefault(HazardMap.cellKey(pos.getX(), pos.getY(), pos.getZ()), 0f);
    }

    private static ICitizenData nearestCitizen(final ICitizenData citizen, final EntityCitizen entity)
    {
        ICitizenData best = null;
        double bestDist = PROXIMITY_SQ;
        for (final ICitizenData other : citizen.getColony().getCitizenManager().getCitizens())
        {
            if (other.getId() == citizen.getId() || other.getEntity().isEmpty())
            {
                continue;
            }
            final double d = other.getEntity().get().distanceToSqr(entity);
            if (d <= bestDist)
            {
                bestDist = d;
                best = other;
            }
        }
        return best;
    }

    private static void proximityDriver(final ICitizenData a, final ICitizenData b, final ColonyData data, final long now)
    {
        final RelationshipGraph.Edge edge = data.relationships.get(RelationshipKey.of(a.getId(), b.getId()));
        if (edge != null && now - edge.lastInteraction < 2400)
        {
            return; // once per pair per 2 minutes
        }
        final CitizenMind ma = data.minds.get(a.getId());
        final CitizenMind mb = data.minds.get(b.getId());
        final float social = 1f + 0.25f * (sociable(ma) + sociable(mb)) - 0.25f * (reserved(ma) + reserved(mb));
        ColonyMinds.relationships().applyDelta(a, b, RelationshipDelta.of(0.5f * social, 0, 0, 0, 0),
            ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "proximity"));
    }

    private static float sociable(final CitizenMind m)
    {
        return m == null ? 0 : m.traits.getOrDefault(Trait.SOCIABLE, 0f);
    }

    private static float reserved(final CitizenMind m)
    {
        return m == null ? 0 : m.traits.getOrDefault(Trait.RESERVED, 0f);
    }

    private static void chooseLeisure(final ICitizenData citizen, final EntityCitizen entity, final CitizenActivityHook hook,
        final CitizenMind mind, final ColonyData data, final long now)
    {
        final Map<Need, Double> needs = new EnumMap<>(Need.class);
        mind.needs.forEach((k, v) -> needs.put(k, v.doubleValue()));
        final Map<Activity, Double> distances = new EnumMap<>(Activity.class);
        final Map<Activity, BlockPos> targets = new EnumMap<>(Activity.class);

        final IBuilding home = citizen.getHomeBuilding();
        if (home != null)
        {
            put(distances, targets, Activity.REST_AT_HOME, home.getPosition(), entity);
            put(distances, targets, Activity.STROLL_SAFE, home.getPosition().offset(RANDOM.nextInt(17) - 8, 0, RANDOM.nextInt(17) - 8), entity);
        }
        final BlockPos leisure = citizen.getColony().getServerBuildingManager().getRandomLeisureSite();
        if (leisure != null)
        {
            put(distances, targets, Activity.GATHER_AT_LEISURE, leisure, entity);
        }
        // VISIT_FRIEND and STUDY targets: best idle friend's home within 64 blocks; the colony's library. (Skeleton: not resolved yet.)
        distances.keySet().removeIf(a -> ColonyMindsState.isBadTarget(citizen, targets.get(a)));

        final UtilityModel.Inputs in = new UtilityModel.Inputs(needs, mind.traits, 0, distances);
        final Activity choice = UtilityModel.choose(in, ColonyMindsConfig.SOFTMAX_TEMPERATURE.get(), RANDOM);
        if (choice == Activity.DEFER)
        {
            return;
        }
        hook.request(choice, targets.get(choice), 600 + RANDOM.nextInt(1200));
        mind.addDecision(new CitizenMind.DecisionRecord(now, "activity", choice.name().toLowerCase(java.util.Locale.ROOT),
            "colonyminds.reason.activity." + choice.name().toLowerCase(java.util.Locale.ROOT), List.of(),
            (float) UtilityModel.utility(choice, in)));
    }

    private static void put(final Map<Activity, Double> d, final Map<Activity, BlockPos> t, final Activity a, final BlockPos pos, final EntityCitizen e)
    {
        d.put(a, Math.sqrt(pos.distSqr(e.blockPosition())));
        t.put(a, pos);
    }

    /** Used by the death hook: grief events for coworkers, housemates and friends of the deceased. */
    public static void onDeath(final ICitizenData deceased)
    {
        for (final ICitizenData other : deceased.getColony().getCitizenManager().getCitizens())
        {
            if (other.getId() != deceased.getId() && (other.doesLiveWith(deceased)
                || (other.getWorkBuilding() != null && other.getWorkBuilding() == deceased.getWorkBuilding())))
            {
                ColonyMinds.textEvents().fire(TextEventService.CITIZEN_DIED, other, deceased);
            }
        }
    }
}
