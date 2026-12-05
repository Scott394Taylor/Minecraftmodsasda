package com.aexm.colonyminds.core;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.aexm.colonyminds.autonomy.TraitGenerator;
import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.relationship.BuiltinStates;
import com.aexm.colonyminds.relationship.RelationshipGraph;
import com.aexm.colonyminds.textevent.TextEventService;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.util.Tuple;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Colony-level polling for things MineColonies has no event for (docs/00-ground-truth.md §6):
 * births ({@code CitizenAddedSource.BORN} is never posted in 1.1.1420), raid end, children growing up, and
 * MineColonies' partner links (mirrored as the spouse state). Also enforces the age rule on every pair.
 */
public final class ColonyScan
{
    private static final Random RANDOM = new Random();

    private ColonyScan()
    {
    }

    public static void scan(final IColony colony, final ColonyData data)
    {
        final List<ICitizenData> citizens = colony.getCitizenManager().getCitizens();
        final Set<Integer> present = new HashSet<>();
        for (final ICitizenData c : citizens)
        {
            present.add(c.getId());
            CitizenMind mind = data.minds.get(c.getId());
            final boolean isNew = !data.knownCitizens.contains(c.getId());
            if (mind == null)
            {
                mind = createMind(colony, c, isNew);
                data.minds.put(c.getId(), mind);
            }
            if (isNew && c.isChild() && hasParents(c) && !data.knownCitizens.isEmpty())
            {
                onBirth(colony, c);
            }
            mind.wasChild = c.isChild();
            data.knownCitizens.add(c.getId());
            mirrorPartner(data, c);
        }
        // Removed or dead citizens: drop their rows (MineColonies also fires CitizenRemovedModEvent).
        data.minds.keySet().removeIf(id -> !present.contains(id));
        data.knownCitizens.retainAll(present);
        enforceAgeRule(colony, data);

        final boolean raided = colony.getRaiderManager().isRaided();
        if (data.wasRaided && !raided)
        {
            onRaidEnded(colony, citizens);
        }
        data.wasRaided = raided;
        ColonyMindsState.markDirty();
    }

    private static CitizenMind createMind(final IColony colony, final ICitizenData c, final boolean isNew)
    {
        final CitizenMind mind = new CitizenMind();
        final Tuple<String, String> parents = c.getParents();
        final CitizenMind a = parents == null ? null : mindByName(colony, parents.getA());
        final CitizenMind b = parents == null ? null : mindByName(colony, parents.getB());
        if (isNew && (a != null || b != null))
        {
            mind.traits.putAll(TraitGenerator.inherit(a == null ? Map.of() : a.traits, b == null ? Map.of() : b.traits, RANDOM));
        }
        else
        {
            mind.traits.putAll(TraitGenerator.generate(RANDOM));
        }
        mind.wasChild = c.isChild();
        return mind;
    }

    private static CitizenMind mindByName(final IColony colony, final String name)
    {
        if (name == null || name.isEmpty())
        {
            return null;
        }
        for (final ICitizenData other : colony.getCitizenManager().getCitizens())
        {
            if (name.equals(other.getName()))
            {
                final ColonyData data = ColonyMindsState.colonyData(colony);
                return data == null ? null : data.minds.get(other.getId());
            }
        }
        return null;
    }

    private static boolean hasParents(final ICitizenData c)
    {
        final Tuple<String, String> p = c.getParents();
        return p != null && ((p.getA() != null && !p.getA().isEmpty()) || (p.getB() != null && !p.getB().isEmpty()));
    }

    private static void onBirth(final IColony colony, final ICitizenData child)
    {
        final ResourceLocation cause = ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "birth");
        for (final ICitizenData other : colony.getCitizenManager().getCitizens())
        {
            if (other.getId() != child.getId() && (other.getChildren().contains(child.getId()) || child.getSiblings().contains(other.getId())))
            {
                ColonyMinds.relationships().applyDelta(child, other, RelationshipDelta.of(10, 10, 10, 0, 0), cause);
                ColonyMinds.textEvents().fire(TextEventService.CITIZEN_BORN, other, child);
            }
        }
    }

    private static void onRaidEnded(final IColony colony, final List<ICitizenData> citizens)
    {
        final ResourceLocation cause = ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "survived_raid");
        // Pairs limited to housemates and coworkers to keep this O(n) per citizen rather than O(n²).
        for (final ICitizenData a : citizens)
        {
            for (final ICitizenData b : citizens)
            {
                if (a.getId() < b.getId() && (a.doesLiveWith(b) || (a.getWorkBuilding() != null && a.getWorkBuilding() == b.getWorkBuilding())))
                {
                    ColonyMinds.relationships().applyDelta(a, b, RelationshipDelta.of(5, 5, 5, -5, 0), cause);
                }
            }
            ColonyMinds.textEvents().fire(TextEventService.RAID_ENDED, a, null);
        }
    }

    /** MineColonies' partner field is the source of truth for the spouse state. */
    private static void mirrorPartner(final ColonyData data, final ICitizenData c)
    {
        final ICitizenData partner = c.getPartner();
        if (partner == null || partner.getId() == c.getId())
        {
            return;
        }
        final RelationshipGraph.Edge edge = data.relationships.getOrCreate(RelationshipKey.of(c.getId(), partner.getId()));
        if (!c.isChild() && !partner.isChild())
        {
            edge.state = BuiltinStates.SPOUSE.id();
        }
    }

    private static void enforceAgeRule(final IColony colony, final ColonyData data)
    {
        for (final Long packed : List.copyOf(data.relationships.raw().keySet()))
        {
            final RelationshipKey key = RelationshipKey.unpack(packed);
            final ICitizenData a = colony.getCitizenManager().getCivilian(key.low());
            final ICitizenData b = colony.getCitizenManager().getCivilian(key.high());
            if (a == null || b == null)
            {
                data.relationships.raw().remove(packed);
                continue;
            }
            data.relationships.enforceAgeRule(key, a.isChild(), b.isChild(), a.isRelatedTo(b) || b.isRelatedTo(a), ColonyMinds.stateRegistry().all());
        }
    }
}
