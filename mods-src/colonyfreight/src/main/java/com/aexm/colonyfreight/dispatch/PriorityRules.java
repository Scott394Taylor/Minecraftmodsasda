package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.api.IPriorityRule;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Classifies tasks into priority classes (spec B3). Precedence, first match wins:
 * <ol>
 *     <li>player rule for this hut (position)</li>
 *     <li>player rule for this item</li>
 *     <li>player rule for this building type</li>
 *     <li>rules registered by other mods through the API</li>
 *     <li>Phase 4: Depot replenishment: Low, or Normal when the Depot is below half its minimum (docs/02 section 3)</li>
 *     <li>built-in Critical conditions: raid + guard building, food while citizens starve, hospital supplies</li>
 *     <li>MineColonies player action (native priority 15, "pick up now" button): High</li>
 *     <li>datapack default for the building type ({@code data/<ns>/colonyfreight/priority_rules/*.json})</li>
 *     <li>pickups: Low; everything else: Normal</li>
 * </ol>
 * Player rules come first because they are the player's explicit choice; the docs explain why this means a
 * player can (on purpose) demote a hospital below Critical.
 */
public final class PriorityRules
{
    public static final String HOSPITAL = "minecolonies:hospital";

    /** Guard buildings by MineColonies 1.1.1420 ids (ModBuildings.*_ID). */
    public static final Set<String> DEFAULT_GUARD_TYPES = Set.of(
        "minecolonies:guardtower", "minecolonies:barracks", "minecolonies:barrackstower",
        "minecolonies:archery", "minecolonies:combatacademy");

    private final Map<Long, PriorityClass> hutRules;
    private final Map<String, PriorityClass> itemRules;
    private final Map<String, PriorityClass> buildingRules;
    private final List<IPriorityRule> external;
    private final Map<String, PriorityClass> datapackBuildingDefaults;
    private final Set<String> guardTypes;

    public PriorityRules(
        final Map<Long, PriorityClass> hutRules,
        final Map<String, PriorityClass> itemRules,
        final Map<String, PriorityClass> buildingRules,
        final List<IPriorityRule> external,
        final Map<String, PriorityClass> datapackBuildingDefaults,
        final Set<String> guardTypes)
    {
        this.hutRules = Map.copyOf(hutRules);
        this.itemRules = Map.copyOf(itemRules);
        this.buildingRules = Map.copyOf(buildingRules);
        this.external = List.copyOf(external);
        this.datapackBuildingDefaults = Map.copyOf(datapackBuildingDefaults);
        this.guardTypes = Set.copyOf(guardTypes);
    }

    public static PriorityRules defaults()
    {
        return new PriorityRules(Map.of(), Map.of(), Map.of(), List.of(), Map.of(), DEFAULT_GUARD_TYPES);
    }

    public Classification classify(final TaskFacts f)
    {
        PriorityClass c;
        if (f.hutPos() != 0 && (c = hutRules.get(f.hutPos())) != null)
        {
            return new Classification(c, "rule_hut");
        }
        if (f.itemId() != null && (c = itemRules.get(f.itemId())) != null)
        {
            return new Classification(c, "rule_item");
        }
        if (f.hutBuildingType() != null && (c = buildingRules.get(f.hutBuildingType())) != null)
        {
            return new Classification(c, "rule_building");
        }
        for (final IPriorityRule rule : external)
        {
            final Classification ext = rule.classify(f);
            if (ext != null)
            {
                return ext;
            }
        }

        if (f.kind() == TaskKind.REPLENISHMENT)
        {
            return f.urgentRestock()
                ? new Classification(PriorityClass.NORMAL, "restock_urgent")
                : new Classification(PriorityClass.LOW, "restock");
        }

        if (f.kind() == TaskKind.PUT_AWAY)
        {
            // Phase 5: pickups from a Freight Dock carry received freight to the Warehouse.
            return f.dockFull()
                ? new Classification(PriorityClass.HIGH, "dock_full")
                : new Classification(PriorityClass.NORMAL, "put_away");
        }

        final boolean delivery = f.kind() != TaskKind.PICKUP;
        if (delivery && f.raidActive() && f.hutBuildingType() != null && guardTypes.contains(f.hutBuildingType()))
        {
            return new Classification(PriorityClass.CRITICAL, "raid_guard");
        }
        if (delivery && f.food() && f.starvingCitizens() > 0)
        {
            return new Classification(PriorityClass.CRITICAL, "starving");
        }
        if (delivery && HOSPITAL.equals(f.hutBuildingType()))
        {
            return new Classification(PriorityClass.CRITICAL, "healer");
        }
        if (f.nativePriority() >= TaskFacts.NATIVE_PLAYER_ACTION_PRIORITY)
        {
            return new Classification(PriorityClass.HIGH, "player_action");
        }
        if (f.hutBuildingType() != null && (c = datapackBuildingDefaults.get(f.hutBuildingType())) != null)
        {
            return new Classification(c, "default_building");
        }
        return f.kind() == TaskKind.PICKUP
            ? new Classification(PriorityClass.LOW, "pickup")
            : new Classification(PriorityClass.NORMAL, "routine");
    }

    public Map<Long, PriorityClass> hutRules()
    {
        return hutRules;
    }

    public Map<String, PriorityClass> itemRules()
    {
        return itemRules;
    }

    public Map<String, PriorityClass> buildingRules()
    {
        return buildingRules;
    }

    /** Mutable builder used by the save data and the datapack loader. */
    public static final class Builder
    {
        public final Map<Long, PriorityClass> hutRules = new HashMap<>();
        public final Map<String, PriorityClass> itemRules = new HashMap<>();
        public final Map<String, PriorityClass> buildingRules = new HashMap<>();
        public List<IPriorityRule> external = Collections.emptyList();
        public Map<String, PriorityClass> datapackBuildingDefaults = Collections.emptyMap();
        public Set<String> guardTypes = new HashSet<>(DEFAULT_GUARD_TYPES);

        public PriorityRules build()
        {
            return new PriorityRules(hutRules, itemRules, buildingRules, external, datapackBuildingDefaults, guardTypes);
        }
    }
}
