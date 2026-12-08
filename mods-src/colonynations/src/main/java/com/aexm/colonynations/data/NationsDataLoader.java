package com.aexm.colonynations.data;

import com.aexm.colonynations.ColonyNations;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.io.Reader;
import java.util.Map;
import java.util.TreeMap;

/**
 * Loads every datapack folder of {@link Content#FOLDERS} from {@code data/<any namespace>/colonynations/<folder>/<id>.json}
 * and cross-checks them (spec: data-driven content, reloadable with /reload). The id is the file name; a datapack
 * overrides a built-in definition by shipping a file with the same name in the same folder (later packs win).
 * Bad files are logged and skipped, never fatal.
 */
public final class NationsDataLoader extends SimplePreparableReloadListener<Content>
{
    public static final NationsDataLoader INSTANCE = new NationsDataLoader();
    private static final String ROOT = "colonynations";

    private volatile Content content = Content.empty();

    private NationsDataLoader()
    {
    }

    public static void register(final AddReloadListenerEvent event)
    {
        event.addListener(INSTANCE);
    }

    public static Content content()
    {
        return INSTANCE.content;
    }

    @Override
    protected Content prepare(final ResourceManager manager, final ProfilerFiller profiler)
    {
        final Content.Builder builder = new Content.Builder();
        for (final String folder : Content.FOLDERS)
        {
            final String prefix = ROOT + "/" + folder;
            // Sorted so the result does not depend on hash order; packs are applied in pack order by getResourceStack.
            final Map<ResourceLocation, Resource> found = new TreeMap<>(manager.listResources(prefix, loc -> loc.getPath().endsWith(".json")));
            for (final ResourceLocation loc : found.keySet())
            {
                final String path = loc.getPath();
                final String id = path.substring(prefix.length() + 1, path.length() - ".json".length());
                for (final Resource resource : manager.getResourceStack(loc))
                {
                    try (Reader reader = resource.openAsReader())
                    {
                        final JsonElement json = JsonParser.parseReader(reader);
                        builder.add(folder, id, json);
                    }
                    catch (final Exception e)
                    {
                        ColonyNations.LOGGER.warn("[colonynations] skipping {} from pack {}: {}", loc, resource.sourcePackId(), e.toString());
                    }
                }
            }
        }
        return builder.build();
    }

    @Override
    protected void apply(final Content loaded, final ResourceManager manager, final ProfilerFiller profiler)
    {
        content = loaded;
        // Emerald Economy Phase 2a (docs/economy/design.md 8.1): one valuation table for projects, barter and prices.
        com.aexm.colonynations.economy.barter.Valuation.setCurrent(com.aexm.colonynations.economy.barter.Valuation.of(loaded));
        // Phase 2b (design 9.1): the price rules a trade re-prices a town by during the day.
        com.aexm.colonynations.economy.market.PriceFormula.setCurrent(loaded.priceRules);
        for (final String problem : loaded.problems)
        {
            ColonyNations.LOGGER.warn("[colonynations] data: {}", problem);
        }
        ColonyNations.LOGGER.info("[colonynations] loaded {} cultures, {} governments, {} personalities, {} treaties, {} events, {} projects, {} trade goods, {} building profiles",
            loaded.cultures.size(), loaded.governments.size(), loaded.personalities.size(), loaded.treaties.size(), loaded.events.size(),
            loaded.projects.size(), loaded.tradeGoods.size(), loaded.buildings.size());
    }
}
