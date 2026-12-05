package com.aexm.colonyfreight.data;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.PriorityRules;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Loads default priority rules from datapacks: {@code data/<namespace>/colonyfreight/priority_rules/*.json}.
 * <pre>
 * {
 *   "buildings": { "minecolonies:builder": "high" },
 *   "guard_buildings": ["minecolonies:guardtower"]   (optional, added to the built-in guard list)
 * }
 * </pre>
 * Files are applied in id order, so a later file overrides an earlier one for the same building.
 */
public final class PriorityRulesLoader extends SimpleJsonResourceReloadListener
{
    private static final Gson GSON = new Gson();

    private static volatile Map<String, PriorityClass> buildingDefaults = Map.of();
    private static volatile Set<String> guardTypes = PriorityRules.DEFAULT_GUARD_TYPES;

    public PriorityRulesLoader()
    {
        super(GSON, "colonyfreight/priority_rules");
    }

    public static void register(final AddReloadListenerEvent event)
    {
        event.addListener(new PriorityRulesLoader());
    }

    @Override
    protected void apply(final Map<ResourceLocation, JsonElement> files, final ResourceManager manager, final ProfilerFiller profiler)
    {
        final Map<String, PriorityClass> defaults = new HashMap<>();
        final Set<String> guards = new HashSet<>(PriorityRules.DEFAULT_GUARD_TYPES);
        for (final Map.Entry<ResourceLocation, JsonElement> e : new TreeMap<>(files).entrySet())
        {
            try
            {
                final JsonObject obj = GsonHelper.convertToJsonObject(e.getValue(), "priority rules");
                if (obj.has("buildings"))
                {
                    for (final Map.Entry<String, JsonElement> b : GsonHelper.getAsJsonObject(obj, "buildings").entrySet())
                    {
                        final PriorityClass c = PriorityClass.parse(b.getValue().getAsString());
                        if (c == null)
                        {
                            ColonyFreight.LOGGER.warn("[colonyfreight] {}: unknown priority class '{}' for {}", e.getKey(), b.getValue(), b.getKey());
                            continue;
                        }
                        defaults.put(b.getKey(), c);
                    }
                }
                if (obj.has("guard_buildings"))
                {
                    for (final JsonElement g : GsonHelper.getAsJsonArray(obj, "guard_buildings"))
                    {
                        guards.add(g.getAsString());
                    }
                }
            }
            catch (final RuntimeException ex)
            {
                ColonyFreight.LOGGER.error("[colonyfreight] could not read priority rules {}", e.getKey(), ex);
            }
        }
        buildingDefaults = Map.copyOf(defaults);
        guardTypes = Set.copyOf(guards);
        ColonyFreight.LOGGER.info("[colonyfreight] loaded {} default building priority rules", defaults.size());
    }

    public static Map<String, PriorityClass> buildingDefaults()
    {
        return buildingDefaults;
    }

    public static Set<String> guardTypes()
    {
        return guardTypes;
    }
}
