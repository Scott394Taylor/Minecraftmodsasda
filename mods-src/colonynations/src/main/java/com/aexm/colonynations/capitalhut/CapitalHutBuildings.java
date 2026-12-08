package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.creativetab.ModCreativeTabs;
import com.minecolonies.api.items.ItemBlockHut;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.views.EmptyView;
import com.minecolonies.core.colony.jobs.views.DefaultJobView;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registers the six capital-only huts (Capitals Phase 4, docs/capitals/design.md 6.1 and 15.7), the way
 * {@code clergy/ClergyBuildings} registers the temple: per hut a hut block and item, its own block-entity type
 * ({@code colonynations:cn_<hut>}, the id the generated blueprints carry), a building entry in MineColonies' building
 * registry ({@code minecolonies:buildings}) with one worker module ({@link CapitalHutModules}), and the hut's job in
 * MineColonies' job registry ({@code minecolonies:jobs}). Names come from {@link CapitalHuts}.
 * <p>
 * The registries are fixed at start-up, so the huts exist even with {@code capitals.capitalHuts = false}; the switch
 * stops new placements and upgrades (design 6.3). Removing the mod: MineColonies skips the unknown buildings and loads the
 * citizens without a job, as for the temple (Religion ground-truth Q1.12).
 */
public final class CapitalHutBuildings
{
    public static final ResourceKey<Registry<BuildingEntry>> BUILDINGS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "buildings"));
    public static final ResourceKey<Registry<JobEntry>> JOBS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "jobs"));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ColonyNations.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyNations.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ColonyNations.MOD_ID);
    private static final DeferredRegister<BuildingEntry> BUILDINGS = DeferredRegister.create(BUILDINGS_KEY, ColonyNations.MOD_ID);
    private static final DeferredRegister<JobEntry> JOBS = DeferredRegister.create(JOBS_KEY, ColonyNations.MOD_ID);

    /** Per hut id ({@link CapitalHuts#HUTS}), in design 6.1's order. */
    public static final Map<String, DeferredHolder<JobEntry, JobEntry>> JOB = new LinkedHashMap<>();
    public static final Map<String, DeferredBlock<BlockHutCapital>> BLOCK = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<ItemBlockHut>> ITEM = new LinkedHashMap<>();
    public static final Map<String, DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>>> BLOCK_ENTITY = new LinkedHashMap<>();
    public static final Map<String, DeferredHolder<BuildingEntry, BuildingEntry>> BUILDING = new LinkedHashMap<>();

    static
    {
        for (final String hut : CapitalHuts.HUTS)
        {
            final String job = CapitalHuts.job(hut);
            JOB.put(hut, JOBS.register(job, () -> new JobEntry.Builder()
                .setJobProducer(JobCapital::new)
                .setJobViewProducer(() -> DefaultJobView::new)
                .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, job))
                .createJobEntry()));
            final DeferredBlock<BlockHutCapital> block = BLOCKS.register(CapitalHuts.block(hut), () -> new BlockHutCapital(hut));
            BLOCK.put(hut, block);
            ITEM.put(hut, ITEMS.register(CapitalHuts.block(hut), () -> new ItemBlockHut(block.get(), new Item.Properties())));
            BLOCK_ENTITY.put(hut, BLOCK_ENTITIES.register(CapitalHuts.type(hut),
                () -> BlockEntityType.Builder.<TileEntityColonyBuilding>of((pos, state) -> new TileEntityColonyBuilding(blockEntity(hut), pos, state),
                    block.get()).build(null)));
            BUILDING.put(hut, BUILDINGS.register(CapitalHuts.type(hut), () -> entry(hut, block.get())));
        }
    }

    private CapitalHutBuildings()
    {
    }

    /**
     * The hut's building entry. A housing hut lists its living module first, then {@code BED}, then the worker module:
     * a sleeping citizen's bed is picked by its index in the building's FIRST assigned-citizen module
     * ({@code EntityAISleep.java:167}), so the residents' module must come before the workers' (design 15.10, R-C53).
     */
    private static BuildingEntry entry(final String hut, final BlockHutCapital block)
    {
        final BuildingEntry.Builder b = new BuildingEntry.Builder()
            .setBuildingBlock(block)
            .setBuildingProducer((colony, pos) -> new BuildingCapital(colony, pos, hut))
            .setBuildingViewProducer(() -> EmptyView::new)
            .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, CapitalHuts.type(hut)));
        if (CapitalHuts.houses(hut))
        {
            b.addBuildingModuleProducer(CapitalHutModules.living(hut)).addBuildingModuleProducer(BuildingModules.BED);
        }
        b.addBuildingModuleProducer(CapitalHutModules.work(hut));
        if (CapitalHuts.PALACE.equals(hut))
        {
            // Phase 5 part 3: the Core Buildings tab, after the worker module (design 9.2).
            b.addBuildingModuleProducer(CapitalHutModules.CORE_INFO);
        }
        return b.createBuildingEntry();
    }

    public static BlockEntityType<TileEntityColonyBuilding> blockEntity(final String hut)
    {
        return BLOCK_ENTITY.get(hut).get();
    }

    public static BuildingEntry building(final String hut)
    {
        return BUILDING.get(hut).get();
    }

    public static JobEntry job(final String hut)
    {
        return JOB.get(hut).get();
    }

    /** The capital hut id of a building entry, or null when it is not one of ours. */
    public static String hutOf(final BuildingEntry entry)
    {
        if (entry == null || entry.getRegistryName() == null || !ColonyNations.MOD_ID.equals(entry.getRegistryName().getNamespace()))
        {
            return null;
        }
        return CapitalHuts.hutOfType(entry.getRegistryName().getPath());
    }

    public static void register(final IEventBus modBus)
    {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        BUILDINGS.register(modBus);
        JOBS.register(modBus);
        modBus.addListener(CapitalHutBuildings::onCreativeTab);
    }

    private static void onCreativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey().equals(ModCreativeTabs.HUTS.getKey()))
        {
            for (final DeferredItem<ItemBlockHut> item : ITEM.values())
            {
                event.accept(item.get());
            }
        }
    }
}
