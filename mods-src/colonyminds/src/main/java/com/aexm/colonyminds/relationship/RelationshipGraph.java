package com.aexm.colonyminds.relationship;

import com.aexm.colonyminds.api.relationship.AgeRule;
import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.aexm.colonyminds.api.relationship.RelationshipState;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * One colony's sparse relationship graph. Only pairs that interacted are stored.
 * <p>
 * The age rule is enforced here: {@link #apply} drops romance and refuses romantic states unless the caller
 * proves {@code romanceAllowed}; {@link #enforceAgeRule} repairs pairs after load or after a citizen's age or
 * family changed.
 */
public final class RelationshipGraph
{
    /** Mutable row. */
    public static final class Edge
    {
        public RelationshipValues values = RelationshipValues.ZERO;
        public ResourceLocation state = BuiltinStates.STRANGER.id();
        public long lastInteraction;
    }

    private final Map<Long, Edge> edges = new HashMap<>();

    public Edge get(final RelationshipKey key)
    {
        return edges.get(key.pack());
    }

    public Edge getOrCreate(final RelationshipKey key)
    {
        return edges.computeIfAbsent(key.pack(), k -> new Edge());
    }

    public Map<Long, Edge> raw()
    {
        return edges;
    }

    /**
     * Applies a delta and re-evaluates the state.
     *
     * @return the previous state id if it changed, otherwise null.
     */
    public ResourceLocation apply(
        final RelationshipKey key, final RelationshipDelta delta, final boolean romanceAllowed, final boolean rivalryAllowed,
        final Collection<RelationshipState> statesByPriority, final long gameTime)
    {
        final Edge edge = getOrCreate(key);
        RelationshipValues next = edge.values.plus(delta, romanceAllowed);
        if (!rivalryAllowed)
        {
            next = new RelationshipValues(next.familiarity(), next.affinity(), next.trust(), 0f, next.romance());
        }
        edge.values = next;
        edge.lastInteraction = gameTime;
        return evaluateState(edge, romanceAllowed, rivalryAllowed, statesByPriority);
    }

    /** Picks the highest-priority state that the pair qualifies for, with hysteresis for the current one. */
    public static ResourceLocation evaluateState(
        final Edge edge, final boolean romanceAllowed, final boolean rivalryAllowed, final Collection<RelationshipState> statesByPriority)
    {
        final ResourceLocation before = edge.state;
        ResourceLocation chosen = BuiltinStates.STRANGER.id();
        for (final RelationshipState s : statesByPriority)
        {
            if (s.romantic() && !romanceAllowed)
            {
                continue;
            }
            if (s.id().equals(BuiltinStates.RIVAL.id()) && !rivalryAllowed)
            {
                continue;
            }
            if (s.id().equals(BuiltinStates.SPOUSE.id()))
            {
                // Mirrored from MineColonies by the scan; keep it while the scan says so.
                if (before.equals(s.id()) && romanceAllowed)
                {
                    chosen = s.id();
                    break;
                }
                continue;
            }
            final boolean current = before.equals(s.id());
            if (current ? !s.shouldLeave(edge.values) : s.shouldEnter(edge.values))
            {
                chosen = s.id();
                break;
            }
        }
        edge.state = chosen;
        return chosen.equals(before) ? null : before;
    }

    /** Clears romance and romantic states on a pair that fails the age rule. Returns true if anything changed. */
    public boolean enforceAgeRule(final RelationshipKey key, final boolean aIsChild, final boolean bIsChild, final boolean related,
        final Collection<RelationshipState> statesByPriority)
    {
        final Edge edge = edges.get(key.pack());
        if (edge == null)
        {
            return false;
        }
        final boolean allowed = AgeRule.romanceAllowed(aIsChild, bIsChild, related);
        final boolean rivalry = AgeRule.rivalryAllowed(aIsChild, bIsChild);
        final RelationshipValues before = edge.values;
        if (!allowed)
        {
            edge.values = edge.values.withoutRomance();
        }
        if (!rivalry && edge.values.rivalry() != 0f)
        {
            edge.values = new RelationshipValues(edge.values.familiarity(), edge.values.affinity(), edge.values.trust(), 0f, edge.values.romance());
        }
        final ResourceLocation previous = evaluateState(edge, allowed, rivalry, statesByPriority);
        return previous != null || !before.equals(edge.values);
    }

    /** Removes every pair that involves a citizen (death, removal). */
    public void removeCitizen(final int citizenId)
    {
        edges.keySet().removeIf(k -> RelationshipKey.unpack(k).involves(citizenId));
    }
}
