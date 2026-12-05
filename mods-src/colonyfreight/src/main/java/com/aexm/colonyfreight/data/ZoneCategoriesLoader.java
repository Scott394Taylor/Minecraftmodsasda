package com.aexm.colonyfreight.data;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.storage.Zone;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which zone an item's category belongs in: {@code data/<namespace>/colonyfreight/zone_categories/*.json}.
 * <pre>
 * { "zone": "food", "tags": ["c:foods"], "items": ["minecraft:cake"] }
 * </pre>
 * Files are read in id order; the first zone that matches an item wins. Used only for storage advice.
 */
public final class ZoneCategoriesLoader extends SimpleJsonResourceReloadListener
{
    private static final Gson GSON = new Gson();

    private record Category(Zone zone, List<TagKey<Item>> tags, List<String> items)
    {
    }

    private static volatile List<Category> categories = List.of();
    private static final Map<String, Optional<Zone>> CACHE = new ConcurrentHashMap<>();

    public ZoneCategoriesLoader()
    {
        super(GSON, "colonyfreight/zone_categories");
    }

    public static void register(final AddReloadListenerEvent event)
    {
        event.addListener(new ZoneCategoriesLoader());
    }

    @Override
    protected void apply(final Map<ResourceLocation, JsonElement> files, final ResourceManager manager, final ProfilerFiller profiler)
    {
        final List<Category> list = new ArrayList<>();
        for (final Map.Entry<ResourceLocation, JsonElement> e : new TreeMap<>(files).entrySet())
        {
            try
            {
                final JsonObject obj = GsonHelper.convertToJsonObject(e.getValue(), "zone category");
                final Zone zone = Zone.parse(GsonHelper.getAsString(obj, "zone"));
                if (zone == null)
                {
                    ColonyFreight.LOGGER.warn("[colonyfreight] {}: unknown zone '{}'", e.getKey(), obj.get("zone"));
                    continue;
                }
                final List<TagKey<Item>> tags = new ArrayList<>();
                if (obj.has("tags"))
                {
                    for (final JsonElement t : GsonHelper.getAsJsonArray(obj, "tags"))
                    {
                        tags.add(TagKey.create(Registries.ITEM, ResourceLocation.parse(t.getAsString())));
                    }
                }
                final List<String> items = new ArrayList<>();
                if (obj.has("items"))
                {
                    for (final JsonElement i : GsonHelper.getAsJsonArray(obj, "items"))
                    {
                        items.add(i.getAsString());
                    }
                }
                list.add(new Category(zone, List.copyOf(tags), List.copyOf(items)));
            }
            catch (final RuntimeException ex)
            {
                ColonyFreight.LOGGER.error("[colonyfreight] could not read zone category {}", e.getKey(), ex);
            }
        }
        categories = List.copyOf(list);
        CACHE.clear();
        ColonyFreight.LOGGER.info("[colonyfreight] loaded {} zone categories", list.size());
    }

    /** The zone an item's category belongs in, or null. Cached per item id until the next reload. */
    public static Zone zoneFor(final String itemId)
    {
        return CACHE.computeIfAbsent(itemId, ZoneCategoriesLoader::resolve).orElse(null);
    }

    private static Optional<Zone> resolve(final String itemId)
    {
        final ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null)
        {
            return Optional.empty();
        }
        final Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id);
        if (item.isEmpty())
        {
            return Optional.empty();
        }
        final ItemStack stack = new ItemStack(item.get());
        for (final Category c : categories)
        {
            if (c.items().contains(itemId))
            {
                return Optional.of(c.zone());
            }
            for (final TagKey<Item> tag : c.tags())
            {
                if (stack.is(tag))
                {
                    return Optional.of(c.zone());
                }
            }
        }
        return Optional.empty();
    }
}
