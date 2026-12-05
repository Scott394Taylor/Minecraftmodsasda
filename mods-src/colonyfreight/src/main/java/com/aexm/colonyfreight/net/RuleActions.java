package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.StockService;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.network.ForwardStockPlanner;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * Phase 6: the Rules and Zones pages' buttons (docs/04). Rule keys are built by {@link FreightViews#rules}:
 * "hut:&lt;pos&gt;", "item:&lt;id&gt;", "building:&lt;id&gt;" for priority rules (first button cycles the class) and
 * "depot:&lt;pos&gt;:&lt;item&gt;" for a Depot's stock rule (buttons lower and raise min and max by {@link #STEP}).
 * The caller has already checked MANAGE_HUTS.
 */
final class RuleActions
{
    static final int STEP = 16;

    private RuleActions()
    {
    }

    static void button(final ServerPlayer player, final IColony colony, final ColonyFreightData data, final String key, final boolean first)
    {
        final String[] k = parse(key);
        if (k == null)
        {
            return;
        }
        if ("depot".equals(k[0]) && k.length == 3)
        {
            final DepotModule m = depotModule(colony, k[1]);
            final ForwardStockPlanner.Rule r = m == null ? null : m.manualRules().get(k[2]);
            if (r == null)
            {
                return;
            }
            final int min = first ? Math.max(0, r.min() - STEP) : r.min() + STEP;
            final int max = first ? Math.max(Math.max(1, min), r.max() - STEP) : r.max() + STEP;
            m.setRule(k[2], min, max);
            return;
        }
        if (!first)
        {
            return;
        }
        final Map<?, PriorityClass> map = priorityMap(data, k[0]);
        final Object ruleKey = ruleKey(k[0], k[1]);
        if (map == null || ruleKey == null)
        {
            return;
        }
        final PriorityClass current = map.get(ruleKey);
        if (current == null)
        {
            return;
        }
        put(data, k[0], ruleKey, next(current));
        data.nextScanTick = 0;
        FreightState.markDirty();
    }

    static void remove(final IColony colony, final ColonyFreightData data, final String key)
    {
        final String[] k = parse(key);
        if (k == null)
        {
            return;
        }
        if ("depot".equals(k[0]) && k.length == 3)
        {
            final DepotModule m = depotModule(colony, k[1]);
            if (m != null && m.manualRules().containsKey(k[2]))
            {
                // Drops the player's rule; automatic stocking may still pick the item up again.
                m.exclude(k[2]);
                m.include(k[2]);
            }
            return;
        }
        final Map<?, PriorityClass> map = priorityMap(data, k[0]);
        final Object ruleKey = ruleKey(k[0], k[1]);
        if (map != null && ruleKey != null && map.remove(ruleKey) != null)
        {
            data.nextScanTick = 0;
            FreightState.markDirty();
        }
    }

    /** Adds a High rule for the item in the player's main hand (if it has no rule yet). */
    static void addHeld(final ServerPlayer player, final ColonyFreightData data)
    {
        final ItemStack held = player.getMainHandItem();
        if (held.isEmpty())
        {
            player.displayClientMessage(Component.translatable("colonyfreight.command.depot.hold_item"), true);
            return;
        }
        final String id = StockService.itemId(held);
        if (data.rules.itemRules.putIfAbsent(id, PriorityClass.HIGH) == null)
        {
            data.nextScanTick = 0;
            FreightState.markDirty();
            player.displayClientMessage(Component.translatable("colonyfreight.command.rule_set"), true);
        }
    }

    static void clearZone(final ColonyFreightData data, final String rack)
    {
        try
        {
            if (data.rackZones.remove(Long.parseLong(rack)) != null)
            {
                FreightState.markDirty();
            }
        }
        catch (final NumberFormatException ignored)
        {
            // a stale or forged value: nothing to clear
        }
    }

    /**
     * Splits a rule key: {kind, value} for priority rules ("item:minecraft:stone" gives "item", "minecraft:stone"),
     * {kind, pos, item} for Depot rules. Null when malformed.
     */
    static String[] parse(final String key)
    {
        final int colon = key == null ? -1 : key.indexOf(':');
        if (colon <= 0 || colon == key.length() - 1)
        {
            return null;
        }
        final String kind = key.substring(0, colon);
        final String rest = key.substring(colon + 1);
        if ("depot".equals(kind))
        {
            final String[] pr = rest.split(":", 2);
            return pr.length == 2 ? new String[] {kind, pr[0], pr[1]} : null;
        }
        return new String[] {kind, rest};
    }

    static PriorityClass next(final PriorityClass c)
    {
        return switch (c)
        {
            case CRITICAL -> PriorityClass.HIGH;
            case HIGH -> PriorityClass.NORMAL;
            case NORMAL -> PriorityClass.LOW;
            case LOW -> PriorityClass.CRITICAL;
        };
    }

    private static Map<?, PriorityClass> priorityMap(final ColonyFreightData data, final String kind)
    {
        return switch (kind)
        {
            case "hut" -> data.rules.hutRules;
            case "item" -> data.rules.itemRules;
            case "building" -> data.rules.buildingRules;
            default -> null;
        };
    }

    private static Object ruleKey(final String kind, final String value)
    {
        if ("hut".equals(kind))
        {
            try
            {
                return Long.parseLong(value);
            }
            catch (final NumberFormatException e)
            {
                return null;
            }
        }
        return value;
    }

    private static void put(final ColonyFreightData data, final String kind, final Object key, final PriorityClass c)
    {
        switch (kind)
        {
            case "hut" -> data.rules.hutRules.put((Long) key, c);
            case "item" -> data.rules.itemRules.put((String) key, c);
            case "building" -> data.rules.buildingRules.put((String) key, c);
            default ->
            {
            }
        }
    }

    private static DepotModule depotModule(final IColony colony, final String pos)
    {
        final long p;
        try
        {
            p = Long.parseLong(pos);
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
        for (final BuildingDepot d : DepotService.depots(colony))
        {
            if (d.getID().asLong() == p)
            {
                return d.depotModule();
            }
        }
        return null;
    }
}
