package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.economy.market.MarketHut;
import com.aexm.colonynations.markethut.MarketBuildings;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Emerald Economy Phase 2b part 2 (docs/economy/design.md 13): the nine Market blueprints (three packs x three levels)
 * load from the jar through Structurize, each with the Market hut and its block entity data at the primary offset and
 * 2 x level MineColonies racks (the stalls). The hut's registration, hiring and the closed rule are checked in
 * {@code TradeGameTests} stage 6c, in a real colony.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MarketGameTests
{
    private static final ResourceLocation RACK = ResourceLocation.fromNamespaceAndPath("minecolonies", "blockminecoloniesrack");

    private MarketGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] market: {}", line);
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "colonynations_market")
    public static void marketBlueprintsLoadWithTheHutAndStalls(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Map<String, CompletableFuture<Blueprint>> futures = new LinkedHashMap<>();
        final Map<String, Integer> levels = new LinkedHashMap<>();
        final String[] failure = {null};
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            if (futures.isEmpty())
            {
                for (final String pack : MarketHut.PACK_NAMES.values())
                {
                    if (!StructurePacks.hasPack(pack))
                    {
                        throw new GameTestAssertException("waiting for pack " + pack);
                    }
                }
                for (final String pack : MarketHut.PACK_NAMES.values())
                {
                    for (int l = 1; l <= MarketHut.MAX_LEVEL; l++)
                    {
                        final String key = pack + " | " + MarketHut.path(l);
                        futures.put(key, StructurePacks.getBlueprintFuture(pack, MarketHut.path(l), level.registryAccess()));
                        levels.put(key, l);
                    }
                }
            }
            for (final CompletableFuture<Blueprint> f : futures.values())
            {
                if (!f.isDone())
                {
                    throw new GameTestAssertException("waiting for blueprints");
                }
            }
            for (final Map.Entry<String, CompletableFuture<Blueprint>> e : futures.entrySet())
            {
                final Blueprint bp = e.getValue().getNow(null);
                if (bp == null)
                {
                    failure[0] = e.getKey() + " did not load";
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
                final BlockInfo info = bp.getBlockInfoAsMap().get(bp.getPrimaryBlockOffset());
                if (info == null || info.getState().getBlock() != MarketBuildings.MARKET_BLOCK.get() || !info.hasTileEntityData())
                {
                    failure[0] = e.getKey() + ": primary block " + (info == null ? null : info.getState()) + ", block entity data "
                        + (info != null && info.hasTileEntityData());
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
                final long racks = bp.getBlockInfoAsMap().values().stream()
                    .filter(b -> RACK.equals(BuiltInRegistries.BLOCK.getKey(b.getState().getBlock()))).count();
                if (racks != MarketHut.stalls(levels.get(e.getKey())))
                {
                    failure[0] = e.getKey() + ": " + racks + " racks, " + MarketHut.stalls(levels.get(e.getKey())) + " expected";
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
            }
            if (futures.size() != 9)
            {
                failure[0] = futures.size() + " Market blueprints, 9 expected";
                throw new GameTestAssertException(failure[0]);
            }
            note(futures.size() + " Market blueprints loaded from 3 packs, hut at each primary offset, 2/4/6 stalls; PASSED");
        });
    }
}
