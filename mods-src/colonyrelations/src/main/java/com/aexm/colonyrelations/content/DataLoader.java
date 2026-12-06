package com.aexm.colonyrelations.content;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.events.EventLoader;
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
 * Datapack definitions (spec section 11), reloaded with /reload. Bad files are logged and skipped, never fatal.
 * Directories: {@code data/<namespace>/traits}, {@code gift_tastes}, {@code dialogue}, {@code job_groups}.
 * {@code relationship_events} (Phase 2) has its own loader, {@link EventLoader}, registered here with the others.
 */
public final class DataLoader<T> extends SimpleJsonResourceReloadListener
{
    private static final Gson GSON = new GsonBuilder().create();

    public static final DataLoader<TraitWeight> TRAITS = new DataLoader<>("traits", TraitWeight.CODEC);
    public static final DataLoader<GiftTaste> GIFT_TASTES = new DataLoader<>("gift_tastes", GiftTaste.CODEC);
    public static final DataLoader<DialoguePool> DIALOGUE = new DataLoader<>("dialogue", DialoguePool.CODEC);
    public static final DataLoader<JobGroup> JOB_GROUPS = new DataLoader<>("job_groups", JobGroup.CODEC);

    private final String directory;
    private final Codec<T> codec;
    private volatile Map<ResourceLocation, T> entries = Map.of();

    private DataLoader(final String directory, final Codec<T> codec)
    {
        super(GSON, directory);
        this.directory = directory;
        this.codec = codec;
    }

    public static void register(final AddReloadListenerEvent event)
    {
        event.addListener(TRAITS);
        event.addListener(GIFT_TASTES);
        event.addListener(DIALOGUE);
        event.addListener(JOB_GROUPS);
        event.addListener(EventLoader.INSTANCE);
    }

    @Override
    protected void apply(final Map<ResourceLocation, JsonElement> files, final ResourceManager resourceManager, final ProfilerFiller profiler)
    {
        final Map<ResourceLocation, T> loaded = new HashMap<>();
        files.forEach((id, json) -> codec.parse(JsonOps.INSTANCE, json)
            .resultOrPartial(error -> ColonyRelations.LOGGER.warn("[colonyrelations] skipping {} {}: {}", directory, id, error))
            .ifPresent(value -> loaded.put(id, value)));
        entries = Map.copyOf(loaded);
        ColonyRelations.LOGGER.info("[colonyrelations] loaded {} {} definitions", loaded.size(), directory);
        if (this == DIALOGUE)
        {
            Dialogue.invalidate();
        }
    }

    public Map<ResourceLocation, T> entries()
    {
        return entries;
    }
}
