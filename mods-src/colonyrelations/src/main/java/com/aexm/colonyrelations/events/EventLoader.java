package com.aexm.colonyrelations.events;

import com.aexm.colonyrelations.ColonyRelations;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Loads {@code data/<namespace>/relationship_events/*.json} (reloadable with /reload) and runs the spec's balance
 * validator: every choice without an upside or a downside is logged.
 */
public final class EventLoader extends SimpleJsonResourceReloadListener
{
    private static final Gson GSON = new GsonBuilder().create();
    public static final EventLoader INSTANCE = new EventLoader();

    private volatile Map<String, EventDef> events = Map.of();

    private EventLoader()
    {
        super(GSON, "relationship_events");
    }

    @Override
    protected void apply(final Map<ResourceLocation, JsonElement> files, final ResourceManager resourceManager, final ProfilerFiller profiler)
    {
        final Map<String, EventDef> loaded = new HashMap<>();
        int warnings = 0;
        for (final Map.Entry<ResourceLocation, JsonElement> file : files.entrySet())
        {
            final String id = file.getKey().toString();
            try
            {
                final EventDef def = EventDef.parse(id, file.getValue().getAsJsonObject());
                for (final String problem : def.problems())
                {
                    warnings++;
                    ColonyRelations.LOGGER.warn("[colonyrelations] event {}: {}", id, problem);
                }
                loaded.put(id, def);
            }
            catch (final RuntimeException e)
            {
                ColonyRelations.LOGGER.warn("[colonyrelations] skipping relationship event {}: {}", id, e.getMessage());
            }
        }
        events = Map.copyOf(loaded);
        ColonyRelations.LOGGER.info("[colonyrelations] loaded {} relationship events, {} validator warnings", loaded.size(), warnings);
    }

    @Nullable
    public static EventDef get(final String id)
    {
        return INSTANCE.events.get(id);
    }

    public static Map<String, EventDef> all()
    {
        return INSTANCE.events;
    }
}
