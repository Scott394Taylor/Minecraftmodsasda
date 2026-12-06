package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.provision.CropPlan;
import com.aexm.colonynations.provision.GrowerRules;
import com.aexm.colonynations.provision.JobKit;
import com.aexm.colonynations.provision.ToolChoice;
import com.aexm.colonynations.settlement.FarmFields;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.requestable.StackList;
import com.minecolonies.api.colony.requestsystem.requestable.Tool;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenDiseaseHandler;
import com.minecolonies.api.equipment.registry.EquipmentTypeEntry;
import com.minecolonies.api.items.ModItems;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.minecolonies.core.colony.jobs.JobLumberjack;
import com.minecolonies.core.datalistener.model.Disease;
import com.minecolonies.core.entity.ai.workers.util.Tree;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tools and planting for real AI towns (Scott, 2026-12-06: "make sure they always have access to a vanilla tool to
 * fulfill that purpose. Foresters should always have a axe that can chop a tree in their inventory, Miners should
 * always have a Pickaxe, and so on. Also grant the NPC factions the ability to plant any resource they need as long as
 * they have the correct building for growing it"). Runs every {@code provisionIntervalTicks} for awake AI towns and
 * once when a town wakes; player colonies and towns handed to a player are never touched. Items are made from nothing.
 * <ol>
 *   <li>Kit: every worker carries the tools of its job ({@link JobKit}): if its inventory has none of a type at a level
 *       its hut allows, it gets the best vanilla one within {@code providedToolMaxLevel} ({@link ToolChoice}).</li>
 *   <li>Tool requests: any tool a worker asks for (not armour) is put in its inventory and the request is marked
 *       done, the same two steps as a player's "fulfil" in the citizen window ({@code RequestWindowCitizen}: items
 *       moved to the citizen, then {@code overruleRequest}).</li>
 *   <li>Fields: scarecrows built into farmer huts are registered ({@link FarmFields}), and every field without a seed
 *       gets one ({@link CropPlan}); the farmer then claims it.</li>
 *   <li>Growers ({@link GrowerRules}): a farmer, forester, planter or florist that asks for something it plants (or the
 *       planter's bone meal, the florist's compost) gets it, at most 64 per request.</li>
 *   <li>Saplings: a forester always has the sapling of the tree it is felling, so the forest is replanted.</li>
 *   <li>Cures: a sick citizen is handed the cure items of its disease and cures itself ({@code cureSickCitizens}). AI towns
 *       have no hospital, and without one MineColonies leaves a sick citizen wandering until it carries its cure.</li>
 * </ol>
 */
public final class Provisioner
{
    /** What one run did. */
    public record Result(int kits, int toolRequests, int plantRequests, int fieldsRegistered, int fieldsSeeded, int saplings, int cures)
    {
        public int total()
        {
            return kits + toolRequests + plantRequests + fieldsRegistered + fieldsSeeded + saplings + cures;
        }

        Result plus(final Result o)
        {
            return new Result(kits + o.kits, toolRequests + o.toolRequests, plantRequests + o.plantRequests, fieldsRegistered + o.fieldsRegistered,
                fieldsSeeded + o.fieldsSeeded, saplings + o.saplings, cures + o.cures);
        }
    }

    public static final Result NONE = new Result(0, 0, 0, 0, 0, 0, 0);

    /** Vanilla tools that can be handed out (gold left out: same level as wood, a fraction of the durability). */
    private static final List<Item> TOOLS = List.of(
        Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.DIAMOND_AXE, Items.NETHERITE_AXE,
        Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE,
        Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL, Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL,
        Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE, Items.DIAMOND_HOE, Items.NETHERITE_HOE,
        Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD,
        Items.BOW, Items.CROSSBOW, Items.FISHING_ROD, Items.SHEARS, Items.SHIELD, Items.FLINT_AND_STEEL, Items.LEAD);

    private static Result totals = NONE;

    private Provisioner()
    {
    }

    /** Everything handed out since the server started (for {@code /colonynations status}). */
    public static Result totals()
    {
        return totals;
    }

    static void tick(final NationsService service, final Set<String> awake, final long ticks)
    {
        if (!enabled() || ticks % NationsConfig.PROVISION_INTERVAL.get() != 0)
        {
            return;
        }
        for (final String id : List.copyOf(awake))
        {
            final Settlement s = service.state().settlement(id);
            if (s != null)
            {
                runSafely(service, s);
            }
        }
    }

    public static boolean enabled()
    {
        return NationsConfig.PROVIDE_TOOLS.get() || NationsConfig.AI_PLANTING.get() || NationsConfig.CURE_SICK.get();
    }

    /** One run for one town; NONE if the town is not a real, active AI town or provisioning is off. */
    public static Result runSafely(final NationsService service, final Settlement s)
    {
        if (!enabled() || s.playerOwned || s.state != SettlementState.REAL)
        {
            return NONE;
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null || !colony.isActive() || !(colony.getWorld() instanceof ServerLevel))
        {
            return NONE;
        }
        try
        {
            final Result r = run(colony);
            totals = totals.plus(r);
            if (r.total() > 0)
            {
                ColonyNations.LOGGER.debug("[colonynations] {}: {} tool kit(s), {} tool and {} planting request(s) filled, {} field(s) registered, {} seeded, {} sapling(s), {} cure(s)",
                    s.name, r.kits(), r.toolRequests(), r.plantRequests(), r.fieldsRegistered(), r.fieldsSeeded(), r.saplings(), r.cures());
            }
            return r;
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] tools and planting for {} failed: {}", s.name, e.toString());
            return NONE;
        }
    }

    static Result run(final IColony colony)
    {
        final boolean tools = NationsConfig.PROVIDE_TOOLS.get();
        final boolean plant = NationsConfig.AI_PLANTING.get();
        final boolean cure = NationsConfig.CURE_SICK.get();
        final int cap = NationsConfig.TOOL_MAX_LEVEL.get();
        final ServerLevel level = (ServerLevel) colony.getWorld();
        int kits = 0;
        int toolRequests = 0;
        int plantRequests = 0;
        int registered = 0;
        int seeded = 0;
        int saplings = 0;
        int cures = 0;

        if (plant)
        {
            for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
            {
                if ("farmer".equals(buildingId(b)) && b.getBuildingLevel() >= 1)
                {
                    registered += FarmFields.registerOnce(colony, level, b);
                }
            }
            seeded = seedFields(colony);
        }

        for (final ICitizenData c : List.copyOf(colony.getCitizenManager().getCitizens()))
        {
            if (cure)
            {
                cures += cure(c);
            }
            final IBuilding work = c.getWorkBuilding();
            final IJob<?> job = c.getJob();
            if (work == null || job == null || job.getJobRegistryEntry() == null)
            {
                continue;
            }
            final String building = buildingId(work);
            if (tools)
            {
                kits += kit(c, work, job.getJobRegistryEntry().getKey().getPath(), cap);
            }
            for (final IRequest<?> r : List.copyOf(work.getOpenRequests(c.getId())))
            {
                if (r.getRequest() instanceof Tool tool)
                {
                    if (tools && !tool.isArmor() && fulfilTool(colony, c, r, tool, cap))
                    {
                        toolRequests++;
                    }
                }
                else if (plant && GrowerRules.isGrower(building) && fulfilPlanting(colony, c, r, building))
                {
                    plantRequests++;
                }
            }
            if (plant && job instanceof JobLumberjack lumberjack)
            {
                saplings += sapling(c, lumberjack);
            }
        }
        return new Result(kits, toolRequests, plantRequests, registered, seeded, saplings, cures);
    }

    static String buildingId(final IBuilding b)
    {
        return b.getBuildingType() == null ? "" : b.getBuildingType().getRegistryName().getPath();
    }

    /** Hands out the job's missing tools. Returns tools given. */
    private static int kit(final ICitizenData c, final IBuilding work, final String jobId, final int cap)
    {
        final List<String> types = JobKit.forJob(jobId);
        if (types.isEmpty())
        {
            return 0;
        }
        final int max = work.getMaxEquipmentLevel();
        int given = 0;
        for (final String id : types)
        {
            final EquipmentTypeEntry type = IMinecoloniesAPI.getInstance().getEquipmentTypeRegistry().get(ResourceLocation.fromNamespaceAndPath("minecolonies", id));
            if (type == null || InventoryUtils.isEquipmentInItemHandler(c.getInventory(), type, 0, max))
            {
                continue;
            }
            final ItemStack tool = choose(type, 0, max, cap, null);
            if (!tool.isEmpty() && give(c.getInventory(), tool))
            {
                given++;
            }
        }
        return given;
    }

    private static boolean fulfilTool(final IColony colony, final ICitizenData c, final IRequest<?> r, final Tool tool, final int cap)
    {
        final IItemHandler inv = c.getInventory();
        for (int i = 0; i < inv.getSlots(); i++)
        {
            final ItemStack have = inv.getStackInSlot(i);
            if (!have.isEmpty() && tool.matches(have))
            {
                colony.getRequestManager().overruleRequest(r.getId(), have.copy());
                return true;
            }
        }
        final ItemStack pick = choose(tool.getEquipmentType(), tool.getMinLevel(), tool.getMaxLevel(), cap, tool);
        if (pick.isEmpty() || !give(inv, pick))
        {
            return false;
        }
        colony.getRequestManager().overruleRequest(r.getId(), pick.copy());
        return true;
    }

    /** Best vanilla tool of the type within the levels ({@link ToolChoice}); EMPTY if none fits. */
    static ItemStack choose(final EquipmentTypeEntry type, final int min, final int max, final int cap, final Tool request)
    {
        final List<ItemStack> stacks = new ArrayList<>();
        final List<Integer> levels = new ArrayList<>();
        for (final Item item : TOOLS)
        {
            final ItemStack stack = new ItemStack(item);
            if (type.checkIsEquipment(stack) && (request == null || request.matches(stack)))
            {
                stacks.add(stack);
                levels.add(type.getMiningLevel(stack));
            }
        }
        final int i = ToolChoice.pick(levels.stream().mapToInt(Integer::intValue).toArray(), min, max, cap);
        return i < 0 ? ItemStack.EMPTY : stacks.get(i);
    }

    private static boolean fulfilPlanting(final IColony colony, final ICitizenData c, final IRequest<?> r, final String building)
    {
        ItemStack pick = ItemStack.EMPTY;
        int count = 0;
        if (r.getRequest() instanceof Stack stack)
        {
            if (GrowerRules.allows(building, kind(stack.getStack())))
            {
                pick = stack.getStack();
                count = stack.getCount();
            }
        }
        else if (r.getRequest() instanceof StackList list)
        {
            for (final ItemStack s : list.getStacks())
            {
                if (GrowerRules.allows(building, kind(s)))
                {
                    pick = s;
                    count = list.getCount();
                    break;
                }
            }
        }
        if (pick.isEmpty())
        {
            return false;
        }
        final ItemStack give = pick.copyWithCount(GrowerRules.amount(count, pick.getMaxStackSize()));
        if (!give(c.getInventory(), give))
        {
            return false;
        }
        colony.getRequestManager().overruleRequest(r.getId(), give.copy());
        return true;
    }

    static GrowerRules.Kind kind(final ItemStack stack)
    {
        if (stack == null || stack.isEmpty())
        {
            return GrowerRules.Kind.OTHER;
        }
        if (stack.is(Items.BONE_MEAL))
        {
            return GrowerRules.Kind.BONE_MEAL;
        }
        if (ModItems.compost != null && stack.is(ModItems.compost))
        {
            return GrowerRules.Kind.COMPOST;
        }
        return plantable(stack) ? GrowerRules.Kind.PLANT : GrowerRules.Kind.OTHER;
    }

    /** Seeds, saplings, flowers, crops and other things that are placed in the ground and grow. */
    static boolean plantable(final ItemStack stack)
    {
        if (stack.is(ItemTags.SAPLINGS) || stack.is(Tags.Items.SEEDS) || stack.is(ItemTags.FLOWERS))
        {
            return true;
        }
        if (stack.getItem() instanceof BlockItem item)
        {
            final Block b = item.getBlock();
            return b instanceof BushBlock || b instanceof SugarCaneBlock || b instanceof CactusBlock || b instanceof BambooStalkBlock
                || b instanceof BambooSaplingBlock || b instanceof CocoaBlock || b instanceof VineBlock || b instanceof GrowingPlantBlock
                || b instanceof ChorusFlowerBlock;
        }
        return false;
    }

    /** Gives every farm field without a seed one ({@link CropPlan}). Returns fields seeded. */
    public static int seedFields(final IColony colony)
    {
        final List<FarmField> fields = FarmFields.all(colony);
        final Map<String, Integer> planted = new HashMap<>();
        boolean any = false;
        for (final FarmField f : fields)
        {
            if (f.getSeed().isEmpty())
            {
                any = true;
            }
            else
            {
                planted.merge(BuiltInRegistries.ITEM.getKey(f.getSeed().getItem()).toString(), 1, Integer::sum);
            }
        }
        if (!any)
        {
            return 0;
        }
        final Map<String, Integer> demand = demand(colony);
        int n = 0;
        for (final FarmField f : fields)
        {
            if (!f.getSeed().isEmpty())
            {
                continue;
            }
            final String id = CropPlan.choose(demand, planted);
            final ResourceLocation rl = ResourceLocation.tryParse(id);
            final Item item = rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
            if (item == Items.AIR)
            {
                continue;
            }
            f.setSeed(new ItemStack(item));
            planted.merge(id, 1, Integer::sum);
            n++;
        }
        if (n > 0)
        {
            colony.getServerBuildingManager().markBuildingExtensionsDirty();
        }
        return n;
    }

    /** Items the town's workers ask for right now (open item requests), by item id. */
    private static Map<String, Integer> demand(final IColony colony)
    {
        final Map<String, Integer> demand = new HashMap<>();
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            final IBuilding work = c.getWorkBuilding();
            if (work == null)
            {
                continue;
            }
            for (final IRequest<?> r : work.getOpenRequests(c.getId()))
            {
                if (r.getRequest() instanceof Stack stack)
                {
                    demand.merge(BuiltInRegistries.ITEM.getKey(stack.getStack().getItem()).toString(), stack.getCount(), Integer::sum);
                }
                else if (r.getRequest() instanceof StackList list)
                {
                    for (final ItemStack s : list.getStacks())
                    {
                        demand.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), list.getCount(), Integer::sum);
                    }
                }
            }
        }
        return demand;
    }

    /** Tops the forester up to the saplings of the tree it is felling (one per stump, at most 4). Returns saplings given. */
    private static int sapling(final ICitizenData c, final JobLumberjack job)
    {
        final Tree tree = job.getTree();
        if (tree == null)
        {
            return 0;
        }
        final ItemStack sapling = tree.getSapling();
        if (sapling == null || sapling.isEmpty())
        {
            return 0;
        }
        final int want = Math.max(1, Math.min(4, tree.getStumpLocations().size()));
        final int have = InventoryUtils.getItemCountInItemHandler(c.getInventory(), s -> ItemStack.isSameItem(s, sapling));
        if (have >= want)
        {
            return 0;
        }
        return give(c.getInventory(), sapling.copyWithCount(want - have)) ? want - have : 0;
    }

    /** All or nothing: true if the whole stack fit in the inventory. */
    /**
     * A sick citizen gets one of each cure item of its disease that it does not carry yet. MineColonies' own sickness AI
     * ({@code EntityAISickTask#checkForCure}) then finds the cure in the citizen's inventory, applies it and uses it up,
     * the same as for a player's citizen who was handed the cure. Returns the number of citizens given a cure.
     */
    private static int cure(final ICitizenData c)
    {
        final ICitizenDiseaseHandler handler = c.getCitizenDiseaseHandler();
        if (handler == null || !handler.isSick() || handler.getDisease() == null)
        {
            return 0;
        }
        boolean given = false;
        for (final ItemStorage item : handler.getDisease().cureItems())
        {
            if (InventoryUtils.findFirstSlotInItemHandlerWith(c.getInventory(), Disease.hasCureItem(item)) < 0
                && give(c.getInventory(), item.getItemStack().copyWithCount(1)))
            {
                given = true;
            }
        }
        return given ? 1 : 0;
    }

    private static boolean give(final IItemHandler inv, final ItemStack stack)
    {
        if (!ItemHandlerHelper.insertItemStacked(inv, stack.copy(), true).isEmpty())
        {
            return false;
        }
        ItemHandlerHelper.insertItemStacked(inv, stack.copy(), false);
        return true;
    }
}
