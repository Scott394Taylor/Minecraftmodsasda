package com.aexm.colonyminds.relationship;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.api.relationship.RelationshipState;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Predicate;

/**
 * Built-in states and thresholds (docs/04-workstream-c-relationships.md, C1).
 * {@code spouse} never matches on values: it mirrors MineColonies' partner field and is set by the scan.
 */
public final class BuiltinStates
{
    public static final RelationshipState STRANGER = simple("stranger", 0, false, v -> true, v -> false);
    public static final RelationshipState ACQUAINTANCE = simple("acquaintance", 10, false,
        v -> v.familiarity() >= 15, v -> v.familiarity() < 10);
    public static final RelationshipState FRIEND = simple("friend", 20, false,
        v -> v.familiarity() >= 40 && v.affinity() >= 30, v -> v.affinity() < 20 || v.familiarity() < 30);
    public static final RelationshipState CLOSE_FRIEND = simple("close_friend", 30, false,
        v -> v.familiarity() >= 70 && v.affinity() >= 60 && v.trust() >= 50, v -> v.affinity() < 50 || v.trust() < 40);
    public static final RelationshipState RIVAL = simple("rival", 40, false,
        v -> v.rivalry() >= 50 && v.rivalry() >= v.affinity() + 50, v -> v.rivalry() < 35);
    public static final RelationshipState PARTNER = simple("partner", 80, true,
        v -> v.romance() >= 60 && v.affinity() >= 50, v -> v.romance() < 40);
    public static final RelationshipState SPOUSE = simple("spouse", 100, true, v -> false, v -> false);

    public static final List<RelationshipState> ALL = List.of(STRANGER, ACQUAINTANCE, FRIEND, CLOSE_FRIEND, RIVAL, PARTNER, SPOUSE);

    private BuiltinStates()
    {
    }

    private static RelationshipState simple(
        final String path, final int priority, final boolean romantic,
        final Predicate<RelationshipValues> enter, final Predicate<RelationshipValues> leave)
    {
        final ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, path);
        return new RelationshipState()
        {
            @Override
            public ResourceLocation id()
            {
                return id;
            }

            @Override
            public int priority()
            {
                return priority;
            }

            @Override
            public boolean romantic()
            {
                return romantic;
            }

            @Override
            public boolean shouldEnter(final RelationshipValues values)
            {
                return enter.test(values);
            }

            @Override
            public boolean shouldLeave(final RelationshipValues values)
            {
                return leave.test(values);
            }
        };
    }
}
