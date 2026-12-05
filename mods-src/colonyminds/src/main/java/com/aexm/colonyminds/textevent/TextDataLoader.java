package com.aexm.colonyminds.textevent;

import com.aexm.colonyminds.ColonyMinds;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Loads text events, text pools and job groups from datapacks on every /reload. Bad files are logged and skipped.
 *
 * @param <T> the decoded type.
 */
public final class TextDataLoader<T> extends SimpleJsonResourceReloadListener
{
    private static final Gson GSON = new GsonBuilder().create();

    public static final TextDataLoader<TextEventDefinition> EVENTS = new TextDataLoader<>("colonyminds/text_events", TextEventDefinition.CODEC);
    public static final TextDataLoader<TextPool> POOLS = new TextDataLoader<>("colonyminds/text_pools", TextPool.CODEC);
    public static final TextDataLoader<JobGroup> JOB_GROUPS = new TextDataLoader<>("colonyminds/job_groups", JobGroup.CODEC);

    private final String directory;
    private final Codec<T> codec;
    private volatile Map<ResourceLocation, T> entries = Map.of();

    private TextDataLoader(final String directory, final Codec<T> codec)
    {
        super(GSON, directory);
        this.directory = directory;
        this.codec = codec;
    }

    public static void register(final AddReloadListenerEvent event)
    {
        event.addListener(EVENTS);
        event.addListener(POOLS);
        event.addListener(JOB_GROUPS);
    }

    @Override
    protected void apply(final Map<ResourceLocation, JsonElement> files, final ResourceManager resourceManager, final ProfilerFiller profiler)
    {
        final Map<ResourceLocation, T> loaded = new HashMap<>();
        files.forEach((id, json) -> codec.parse(JsonOps.INSTANCE, json)
            .resultOrPartial(error -> ColonyMinds.LOGGER.warn("[colonyminds] skipping {} {}: {}", directory, id, error))
            .ifPresent(value -> loaded.put(id, value)));
        entries = Map.copyOf(loaded);
        ColonyMinds.LOGGER.info("[colonyminds] loaded {} entries from {}", loaded.size(), directory);
    }

    public Map<ResourceLocation, T> entries()
    {
        return entries;
    }
}
