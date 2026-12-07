package com.aexm.colonynations.clergy;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.religion.Temples;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.creativetab.ModCreativeTabs;
import com.minecolonies.api.items.ItemBlockHut;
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

/**
 * Registers the temple (design 4.1): hut block and item, its own block-entity type (MineColonies' shared "colonybuilding"
 * type only accepts MineColonies' own huts, ground-truth Q1.9), the building entry in MineColonies' building registry
 * ({@code minecolonies:buildings}, {@code CommonMinecoloniesAPIImpl.BUILDINGS} at tag v1.21.1-1.1.1420) with one
 * worker module ({@link ClergyModules}) for the clergy job (primary skill Mana, secondary Knowledge, workers per level from
 * {@link Temples#workers}), and the clergy job in MineColonies' job registry ({@code minecolonies:jobs}).
 * <p>
 * The registries are fixed at start-up, so the hut exists even with {@code religion.enabled = false}; the switch only stops
 * the daily religion run (design 9.5). Removing the mod: MineColonies skips the unknown building and loads the citizen
 * without a job (ground-truth Q1.12).
 */
public final class ClergyBuildings
{
    /** The hut block's registry path; translation key {@code block.colonynations.blockhuttemple}. */
    public static final String HUT = "blockhuttemple";
    /** The job's registry path; translation key {@code com.colonynations.job.clergy}. */
    public static final String JOB = "clergy";
    /** Serialization key of the temple's worker module; never change it (it names the module's saved data). */
    public static final String WORK_MODULE = ColonyNations.MOD_ID + "_clergy_work";
    /** Phase 5b part 2: the temple's own window tab ({@link TempleInfoModule}). */
    public static final String INFO_MODULE = ColonyNations.MOD_ID + "_temple_info";

    public static final ResourceKey<Registry<BuildingEntry>> BUILDINGS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "buildings"));
    public static final ResourceKey<Registry<JobEntry>> JOBS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "jobs"));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ColonyNations.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyNations.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ColonyNations.MOD_ID);
    private static final DeferredRegister<BuildingEntry> BUILDINGS = DeferredRegister.create(BUILDINGS_KEY, ColonyNations.MOD_ID);
    private static final DeferredRegister<JobEntry> JOBS = DeferredRegister.create(JOBS_KEY, ColonyNations.MOD_ID);

    public static final DeferredHolder<JobEntry, JobEntry> CLERGY = JOBS.register(JOB, () -> new JobEntry.Builder()
        .setJobProducer(JobClergy::new)
        .setJobViewProducer(() -> DefaultJobView::new)
        .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, JOB))
        .createJobEntry());

    public static final DeferredBlock<BlockHutTemple> TEMPLE_BLOCK = BLOCKS.register(HUT, () -> new BlockHutTemple());

    public static final DeferredItem<ItemBlockHut> TEMPLE_ITEM = ITEMS.register(HUT, () -> new ItemBlockHut(TEMPLE_BLOCK.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>> TEMPLE_BE = BLOCK_ENTITIES.register(Temples.TYPE,
        () -> BlockEntityType.Builder.<TileEntityColonyBuilding>of((pos, state) -> new TileEntityColonyBuilding(ClergyBuildings.TEMPLE_BE.get(), pos, state),
            TEMPLE_BLOCK.get()).build(null));

    public static final DeferredHolder<BuildingEntry, BuildingEntry> TEMPLE = BUILDINGS.register(Temples.TYPE, () -> new BuildingEntry.Builder()
        .setBuildingBlock(TEMPLE_BLOCK.get())
        .setBuildingProducer(BuildingTemple::new)
        .setBuildingViewProducer(() -> EmptyView::new)
        .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, Temples.TYPE))
        .addBuildingModuleProducer(ClergyModules.CLERGY_WORK)
        .addBuildingModuleProducer(ClergyModules.TEMPLE_INFO)
        .createBuildingEntry());

    private ClergyBuildings()
    {
    }

    public static void register(final IEventBus modBus)
    {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        BUILDINGS.register(modBus);
        JOBS.register(modBus);
        modBus.addListener(ClergyBuildings::onCreativeTab);
    }

    private static void onCreativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey().equals(ModCreativeTabs.HUTS.getKey()))
        {
            event.accept(TEMPLE_ITEM.get());
        }
    }
}
