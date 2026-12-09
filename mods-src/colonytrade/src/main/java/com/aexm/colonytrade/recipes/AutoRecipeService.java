package com.aexm.colonytrade.recipes;

import com.aexm.colonytrade.ColonyTrade;
import com.aexm.colonytrade.ColonyTradeConfig;
import com.aexm.colonytrade.network.StockEntry;
import com.aexm.colonytrade.server.WarehouseStorage;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.ICraftingBuildingModule;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.crafting.GenericRecipe;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.crafting.IRecipeStorage;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.crafting.ModCraftingTypes;
import com.minecolonies.api.crafting.RecipeStorage;
import com.minecolonies.api.crafting.registry.CraftingType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets crafter huts teach themselves the recipes their colony is waiting for.
 * <p>
 * Every {@code autoLearnIntervalSeconds}, for each colony, this looks at open requests MineColonies could not fill
 * (the ones that would otherwise land in the player's hands, e.g. a builder needing planks or stairs). If no hut in
 * the colony knows a recipe for that item, it finds a vanilla crafting or smelting recipe that makes it and adds it
 * to a crafter hut that accepts that recipe (the same check MineColonies does when a player teaches one) and still
 * has a free recipe slot. When every suitable hut is full nothing more is added and the player is told once.
 * <p>
 * The recipe is stored exactly like a player-taught one (no datapack source), so it counts towards the hut's limit,
 * shows in its recipe list and can be removed or disabled there as usual.
 */
public final class AutoRecipeService
{
    /** How long to skip an item after nothing could learn it, in ticks (10 minutes). */
    private static final long RETRY_AFTER_FAIL = 20L * 60 * 10;

    private static final Map<String, Long> failedUntil = new HashMap<>();

    private AutoRecipeService()
    {
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        if (!ColonyTradeConfig.AUTO_LEARN_RECIPES.get())
        {
            return;
        }
        final MinecraftServer server = event.getServer();
        final long now = server.overworld().getGameTime();
        if (now % (ColonyTradeConfig.AUTO_LEARN_INTERVAL_SECONDS.get() * 20L) != 7)
        {
            return;
        }
        try
        {
            for (final IColony colony : IColonyManager.getInstance().getAllColonies())
            {
                learnFor(server, colony, now);
            }
        }
        catch (final RuntimeException e)
        {
            ColonyTrade.LOGGER.error("[colonytrade] automatic recipe learning failed", e);
        }
    }

    private static void learnFor(final MinecraftServer server, final IColony colony, final long now)
    {
        final ServerLevel level = server.getLevel(colony.getDimension());
        if (level == null)
        {
            return;
        }

        final List<ICraftingBuildingModule> modules = new ArrayList<>();
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values())
        {
            modules.addAll(building.getModules(ICraftingBuildingModule.class));
        }
        if (modules.isEmpty())
        {
            return;
        }

        int learned = 0;
        final int maxPerRound = ColonyTradeConfig.AUTO_LEARN_MAX_PER_ROUND.get();
        for (final IDeliverable wanted : stuckRequests(colony))
        {
            if (learned >= maxPerRound)
            {
                return;
            }
            if (alreadyKnown(modules, wanted))
            {
                continue;
            }
            final List<IGenericRecipe> candidates = recipesFor(level, wanted);
            if (candidates.isEmpty())
            {
                continue;
            }
            final ItemStack sample = candidates.get(0).getPrimaryOutput();
            final String failKey = colony.getDimension().location() + "#" + colony.getID() + "#" + sample.getItem();
            final Long until = failedUntil.get(failKey);
            if (until != null && until > now)
            {
                continue;
            }

            final Result result = teach(colony, level, modules, candidates);
            if (result == Result.LEARNED)
            {
                learned++;
                failedUntil.remove(failKey);
            }
            else
            {
                failedUntil.put(failKey, now + RETRY_AFTER_FAIL);
                if (result == Result.NO_SPACE)
                {
                    notifyOwner(server, colony, Component.translatable("colonytrade.recipes.full", sample.getHoverName(), colony.getName())
                        .withStyle(ChatFormatting.YELLOW));
                }
            }
        }
    }

    private enum Result
    {
        LEARNED,
        NO_RECIPE,
        NO_SPACE
    }

    private static Result teach(final IColony colony, final ServerLevel level, final List<ICraftingBuildingModule> modules, final List<IGenericRecipe> candidates)
    {
        final Map<Item, Integer> stock = warehouseStock(colony, level);
        boolean someoneCouldLearn = false;
        for (final IGenericRecipe recipe : candidates)
        {
            final CraftingType type = typeOf(recipe);
            for (final ICraftingBuildingModule module : modules)
            {
                if (!module.canLearn(type) || !module.isRecipeCompatible(recipe))
                {
                    continue;
                }
                someoneCouldLearn = true;

                final IRecipeStorage storage = toStorage(recipe, stock);
                if (storage == null)
                {
                    continue;
                }
                final IToken<?> token = IColonyManager.getInstance().getRecipeManager().checkOrAddRecipe(storage);
                if (module.holdsRecipe(token))
                {
                    return Result.LEARNED;
                }
                // addRecipe enforces the hut's recipe limit and tells the request system about the new recipe.
                if (module.addRecipe(token))
                {
                    final IBuilding building = buildingOf(colony, module);
                    if (building != null)
                    {
                        building.markDirty();
                    }
                    final String hut = building == null ? "?" : building.getBuildingDisplayName();
                    ColonyTrade.LOGGER.info("[colonytrade] '{}': {} learned {} ({})", colony.getName(), hut,
                        storage.getPrimaryOutput().getItem(), recipe.getRecipeId());
                    notifyOwner(level.getServer(), colony, Component.translatable("colonytrade.recipes.learned",
                        Component.translatable(hut), storage.getPrimaryOutput().getHoverName(), colony.getName()).withStyle(ChatFormatting.AQUA));
                    return Result.LEARNED;
                }
            }
        }
        return someoneCouldLearn ? Result.NO_SPACE : Result.NO_RECIPE;
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Requests MineColonies could not fill itself: those sitting with the player resolver or the retrying resolver.
     */
    private static List<IDeliverable> stuckRequests(final IColony colony)
    {
        final IRequestManager manager = colony.getRequestManager();
        final List<IToken<?>> tokens = new ArrayList<>(manager.getPlayerResolver().getAllAssignedRequests());
        tokens.addAll(manager.getRetryingRequestResolver().getAllAssignedRequests());
        final List<IDeliverable> result = new ArrayList<>();
        for (final IToken<?> token : tokens)
        {
            try
            {
                final IRequest<?> request = manager.getRequestForToken(token);
                if (request != null && request.getRequest() instanceof IDeliverable deliverable)
                {
                    result.add(deliverable);
                }
            }
            catch (final IllegalArgumentException ignored)
            {
                // request vanished meanwhile
            }
        }
        return result;
    }

    private static boolean alreadyKnown(final List<ICraftingBuildingModule> modules, final IDeliverable wanted)
    {
        for (final ICraftingBuildingModule module : modules)
        {
            if (module.getFirstRecipe(wanted::matches) != null)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Crafting and smelting recipes from the allowed mods (vanilla Minecraft and MineColonies by default) whose
     * result satisfies the request,
     * simplest first. Recipes that use their own result as an ingredient, or that turn one storage block back
     * into items, are skipped so huts don't waste slots on loops.
     */
    private static List<IGenericRecipe> recipesFor(final ServerLevel level, final IDeliverable wanted)
    {
        final List<? extends String> allowedMods = ColonyTradeConfig.AUTO_LEARN_RECIPE_MODS.get();
        final List<IGenericRecipe> out = new ArrayList<>();
        for (final Candidate candidate : allRecipes(level))
        {
            if (!allowedMods.contains(candidate.holder().id().getNamespace()) || !wanted.matches(candidate.result()))
            {
                continue;
            }
            final IGenericRecipe generic = GenericRecipe.of(candidate.holder(), level);
            if (generic == null || generic.getInputs().isEmpty() || isLoop(generic))
            {
                continue;
            }
            out.add(generic);
        }
        out.sort(Comparator.comparingInt((IGenericRecipe r) -> r.getInputs().size()).thenComparing(r -> String.valueOf(r.getRecipeId())));
        return out;
    }

    private record Candidate(ItemStack result, RecipeHolder<?> holder)
    {
    }

    private static RecipeManager    cachedManager;
    private static List<Candidate>  cachedRecipes = List.of();

    /** Crafting and smelting recipes with their results, rebuilt whenever datapacks/recipes reload. */
    private static List<Candidate> allRecipes(final ServerLevel level)
    {
        final RecipeManager manager = level.getServer().getRecipeManager();
        if (manager != cachedManager)
        {
            final List<RecipeHolder<?>> holders = new ArrayList<>();
            holders.addAll(manager.getAllRecipesFor(RecipeType.CRAFTING));
            holders.addAll(manager.getAllRecipesFor(RecipeType.SMELTING));
            final List<Candidate> list = new ArrayList<>(holders.size());
            for (final RecipeHolder<?> holder : holders)
            {
                if (holder.value().isSpecial())
                {
                    continue;
                }
                final ItemStack result = holder.value().getResultItem(level.registryAccess());
                if (!result.isEmpty())
                {
                    list.add(new Candidate(result, holder));
                }
            }
            cachedRecipes = list;
            cachedManager = manager;
        }
        return cachedRecipes;
    }

    private static boolean isLoop(final IGenericRecipe recipe)
    {
        final ItemStack output = recipe.getPrimaryOutput();
        for (final List<ItemStack> alternatives : recipe.getInputs())
        {
            for (final ItemStack in : alternatives)
            {
                if (ItemStack.isSameItem(in, output))
                {
                    return true;
                }
            }
        }
        // "uncrafting": one ingredient type in, several of something out (e.g. iron block -> 9 ingots)
        return recipe.getGridSize() > 1 && recipe.getInputs().size() == 1 && output.getCount() > 1;
    }

    private static CraftingType typeOf(final IGenericRecipe recipe)
    {
        if (recipe.getGridSize() == 1)
        {
            return ModCraftingTypes.SMELTING.get();
        }
        return recipe.getGridSize() == 2 ? ModCraftingTypes.SMALL_CRAFTING.get() : ModCraftingTypes.LARGE_CRAFTING.get();
    }

    /**
     * Builds the same kind of recipe storage MineColonies makes when a player teaches a recipe in the hut's grid.
     * For ingredients with several options (e.g. any planks) the option the colony's warehouse holds the most of
     * is used; if it holds none of them, the first option.
     */
    private static IRecipeStorage toStorage(final IGenericRecipe recipe, final Map<Item, Integer> stock)
    {
        final List<ItemStorage> inputs = new ArrayList<>();
        for (final List<ItemStack> alternatives : recipe.getInputs())
        {
            if (alternatives.isEmpty())
            {
                return null;
            }
            ItemStack best = alternatives.get(0);
            int bestCount = stock.getOrDefault(best.getItem(), 0);
            for (final ItemStack option : alternatives)
            {
                final int count = stock.getOrDefault(option.getItem(), 0);
                if (count > bestCount)
                {
                    best = option;
                    bestCount = count;
                }
            }
            final ItemStack choice = best.copy();
            if (choice.isEmpty())
            {
                return null;
            }
            inputs.add(new ItemStorage(choice, Math.max(1, choice.getCount())));
        }
        return RecipeStorage.builder()
            .withInputs(inputs)
            .withPrimaryOutput(recipe.getPrimaryOutput().copy())
            .withSecondaryOutputs(recipe.getAdditionalOutputs())
            .withGridSize(recipe.getGridSize())
            .withIntermediate(recipe.getIntermediate())
            .build();
    }

    /** Total of each item in the colony's warehouses (empty if it has none). */
    private static Map<Item, Integer> warehouseStock(final IColony colony, final ServerLevel level)
    {
        final Map<Item, Integer> totals = new HashMap<>();
        final WarehouseStorage storage = WarehouseStorage.of(colony, level);
        if (storage != null)
        {
            for (final StockEntry entry : storage.stock(Integer.MAX_VALUE))
            {
                totals.merge(entry.item().getItem(), entry.count(), Integer::sum);
            }
        }
        return totals;
    }

    private static IBuilding buildingOf(final IColony colony, final ICraftingBuildingModule module)
    {
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values())
        {
            if (building.getModules(ICraftingBuildingModule.class).contains(module))
            {
                return building;
            }
        }
        return null;
    }

    private static void notifyOwner(final MinecraftServer server, final IColony colony, final Component message)
    {
        if (!ColonyTradeConfig.NOTIFY_OWNER.get())
        {
            return;
        }
        final ServerPlayer owner = server.getPlayerList().getPlayer(colony.getPermissions().getOwner());
        if (owner != null)
        {
            owner.sendSystemMessage(message);
        }
    }

}
