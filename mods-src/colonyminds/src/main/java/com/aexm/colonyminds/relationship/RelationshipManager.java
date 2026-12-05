package com.aexm.colonyminds.relationship;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.textevent.TextEventService;
import com.aexm.colonyminds.api.event.RelationshipChangedEvent;
import com.aexm.colonyminds.api.event.RelationshipStateChangedEvent;
import com.aexm.colonyminds.api.relationship.AgeRule;
import com.aexm.colonyminds.api.relationship.FamilyLink;
import com.aexm.colonyminds.api.relationship.IRelationshipApi;
import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipDimension;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.ColonyData;
import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;
import com.minecolonies.api.util.Tuple;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side implementation of {@link IRelationshipApi}. All writes go through {@link #applyDelta}, which
 * enforces the age rule before and after listeners run.
 */
public final class RelationshipManager implements IRelationshipApi
{
    private final RelationshipStateRegistry states;

    public RelationshipManager(final RelationshipStateRegistry states)
    {
        this.states = states;
    }

    @Override
    public RelationshipValues getValues(final ICitizenData a, final ICitizenData b)
    {
        final ColonyData data = sameColonyData(a, b);
        if (data == null)
        {
            return RelationshipValues.ZERO;
        }
        final RelationshipGraph.Edge e = data.relationships.get(RelationshipKey.of(a.getId(), b.getId()));
        return e == null ? RelationshipValues.ZERO : e.values;
    }

    @Override
    public ResourceLocation getState(final ICitizenData a, final ICitizenData b)
    {
        final ColonyData data = sameColonyData(a, b);
        if (data == null)
        {
            return BuiltinStates.STRANGER.id();
        }
        final RelationshipGraph.Edge e = data.relationships.get(RelationshipKey.of(a.getId(), b.getId()));
        return e == null ? BuiltinStates.STRANGER.id() : e.state;
    }

    @Override
    public Map<Integer, RelationshipValues> getRelationships(final ICitizenData citizen)
    {
        final ColonyData data = ColonyMindsState.colonyData(citizen.getColony());
        final Map<Integer, RelationshipValues> out = new HashMap<>();
        if (data != null)
        {
            data.relationships.raw().forEach((k, e) -> {
                final RelationshipKey key = RelationshipKey.unpack(k);
                if (key.involves(citizen.getId()))
                {
                    out.put(key.other(citizen.getId()), e.values);
                }
            });
        }
        return out;
    }

    @Override
    public RelationshipValues applyDelta(final ICitizenData a, final ICitizenData b, final RelationshipDelta delta, final ResourceLocation cause)
    {
        final ColonyData data = sameColonyData(a, b);
        if (data == null || a.getId() == b.getId() || !ColonyMinds.relationshipsActive())
        {
            return RelationshipValues.ZERO;
        }
        final boolean romance = romanceAllowed(a, b);
        final boolean rivalry = AgeRule.rivalryAllowed(a.isChild(), b.isChild());
        if (!romance)
        {
            delta.set(RelationshipDimension.ROMANCE, 0f);
        }
        final RelationshipKey key = RelationshipKey.of(a.getId(), b.getId());
        final RelationshipValues before = getValues(a, b);
        final RelationshipChangedEvent event = new RelationshipChangedEvent(a, b, before, delta, cause);
        if (NeoForge.EVENT_BUS.post(event).isCanceled())
        {
            return before;
        }
        // Listeners cannot re-add romance: the graph drops it again when the rule fails.
        final ResourceLocation previous = data.relationships.apply(key, delta, romance, rivalry, states.all(), a.getColony().getWorld().getGameTime());
        ColonyMindsState.markDirty();
        final RelationshipGraph.Edge edge = data.relationships.get(key);
        if (previous != null)
        {
            NeoForge.EVENT_BUS.post(new RelationshipStateChangedEvent(a, b, previous, edge.state));
            ColonyMinds.textEvents().fire(TextEventService.STATE_CHANGED, a, b, edge.state);
        }
        return edge.values;
    }

    @Override
    public List<FamilyLink> familyLinks(final ICitizenData citizen)
    {
        final List<FamilyLink> out = new ArrayList<>();
        final Tuple<String, String> parents = citizen.getParents();
        if (parents != null)
        {
            for (final String name : new String[] {parents.getA(), parents.getB()})
            {
                if (name != null && !name.isEmpty())
                {
                    out.add(new FamilyLink(FamilyLink.Kind.PARENT, findIdByName(citizen, name), name));
                }
            }
        }
        for (final int child : citizen.getChildren())
        {
            out.add(new FamilyLink(FamilyLink.Kind.CHILD, child, nameOf(citizen, child)));
        }
        for (final int sibling : citizen.getSiblings())
        {
            out.add(new FamilyLink(FamilyLink.Kind.SIBLING, sibling, nameOf(citizen, sibling)));
        }
        final ICitizenData partner = citizen.getPartner();
        if (partner != null)
        {
            out.add(new FamilyLink(FamilyLink.Kind.MINECOLONIES_PARTNER, partner.getId(), partner.getName()));
        }
        return out;
    }

    private static ColonyData sameColonyData(final ICitizenData a, final ICitizenData b)
    {
        if (a.getColony() == null || b.getColony() == null || a.getColony().getID() != b.getColony().getID()
            || !a.getColony().getDimension().equals(b.getColony().getDimension()))
        {
            return null;
        }
        return ColonyMindsState.colonyData(a.getColony());
    }

    private static int findIdByName(final ICitizenData citizen, final String name)
    {
        for (final ICitizenData other : citizen.getColony().getCitizenManager().getCitizens())
        {
            if (name.equals(other.getName()))
            {
                return other.getId();
            }
        }
        return -1;
    }

    private static String nameOf(final ICitizenData citizen, final int id)
    {
        final ICitizenData other = citizen.getColony().getCitizenManager().getCivilian(id);
        return other == null ? "" : other.getName();
    }
}
