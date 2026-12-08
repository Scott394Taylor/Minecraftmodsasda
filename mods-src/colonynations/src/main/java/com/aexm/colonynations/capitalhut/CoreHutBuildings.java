package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.clergy.ClergyModules;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.creativetab.ModCreativeTabs;
import com.minecolonies.api.items.ItemBlockHut;
import com.minecolonies.core.colony.buildings.views.EmptyView;
import com.minecolonies.core.colony.jobs.views.DefaultJobView;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.registries.Registries;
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
 * Registers the 15 core buildings as huts for players (Capitals Phase 5 part 2, docs/capitals/design.md 7.1 and 15.14),
 * the way {@link CapitalHutBuildings} registers the six capital huts: per type a hut block and item
 * ({@code colonynations:blockhut<type>}), its own block-entity type and building entry ({@code colonynations:cn_<type>})
 * with one worker module per job ({@link CoreHutModules}), and each job in MineColonies' job registry
 * ({@code colonynations:core_<job>}). The Great Temple's building is {@link BuildingGreatTemple} (the Religion module's
 * temple) with the Religion module's clergy worker module and no job of its own.
 * <p>
 * The registries are fixed at start-up, so the huts exist even with {@code capitals.coreBuildings = false}; the switch
 * stops new placements and upgrades. Removing the mod: MineColonies skips the unknown buildings and loads the citizens
 * without a job, as for the capital huts.
 */
public final class CoreHutBuildings
{
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ColonyNations.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyNations.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ColonyNations.MOD_ID);
    private static final DeferredRegister<BuildingEntry> BUILDINGS = DeferredRegister.create(CapitalHutBuildings.BUILDINGS_KEY, ColonyNations.MOD_ID);
    private static final DeferredRegister<JobEntry> JOBS = DeferredRegister.create(CapitalHutBuildings.JOBS_KEY, ColonyNations.MOD_ID);

    /** Per "type|job" ({@link CoreHuts#ownJobs()}). */
    public static final Map<String, DeferredHolder<JobEntry, JobEntry>> JOB = new LinkedHashMap<>();
    /** Per type ({@link CoreHuts#TYPES}), in design 7.3's order. */
    public static final Map<String, DeferredBlock<BlockHutCore>> BLOCK = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<ItemBlockHut>> ITEM = new LinkedHashMap<>();
    public static final Map<String, DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>>> BLOCK_ENTITY = new LinkedHashMap<>();
    public static final Map<String, DeferredHolder<BuildingEntry, BuildingEntry>> BUILDING = new LinkedHashMap<>();

    static
    {
        for (final String[] tj : CoreHuts.ownJobs())
        {
            final String id = CoreHuts.jobId(tj[1]);
            JOB.put(tj[0] + "|" + tj[1], JOBS.register(id, () -> new JobEntry.Builder()
                .setJobProducer(JobCore::new)
                .setJobViewProducer(() -> DefaultJobView::new)
                .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, id))
                .createJobEntry()));
        }
        for (final String core : CoreHuts.TYPES)
        {
            final DeferredBlock<BlockHutCore> block = BLOCKS.register(CoreHuts.block(core), () -> new BlockHutCore(core));
            BLOCK.put(core, block);
            ITEM.put(core, ITEMS.register(CoreHuts.block(core), () -> new ItemBlockHut(block.get(), new Item.Properties())));
            BLOCK_ENTITY.put(core, BLOCK_ENTITIES.register(CoreHuts.type(core),
                () -> BlockEntityType.Builder.<TileEntityColonyBuilding>of((pos, state) -> new TileEntityColonyBuilding(blockEntity(core), pos, state),
                    block.get()).build(null)));
            BUILDING.put(core, BUILDINGS.register(CoreHuts.type(core), () -> entry(core, block.get())));
        }
    }

    private CoreHutBuildings()
    {
    }

    private static BuildingEntry entry(final String core, final BlockHutCore block)
    {
        final BuildingEntry.Builder b = new BuildingEntry.Builder()
            .setBuildingBlock(block)
            .setBuildingViewProducer(() -> EmptyView::new)
            .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, CoreHuts.type(core)));
        if (CoreHuts.temple(core))
        {
            return b.setBuildingProducer(BuildingGreatTemple::new).addBuildingModuleProducer(ClergyModules.CLERGY_WORK)
                .addBuildingModuleProducer(CapitalHutModules.CORE_INFO).createBuildingEntry();
        }
        b.setBuildingProducer((colony, pos) -> new BuildingCore(colony, pos, core));
        for (final var producer : CoreHutModules.work(core))
        {
            b.addBuildingModuleProducer(producer);
        }
        // Phase 5 part 3: the Core Buildings tab after the worker modules (design 9.2).
        return b.addBuildingModuleProducer(CapitalHutModules.CORE_INFO).createBuildingEntry();
    }

    public static BlockEntityType<TileEntityColonyBuilding> blockEntity(final String core)
    {
        return BLOCK_ENTITY.get(core).get();
    }

    public static BuildingEntry building(final String core)
    {
        return BUILDING.get(core).get();
    }

    public static JobEntry job(final String core, final String job)
    {
        return JOB.get(core + "|" + job).get();
    }

    /** The core type of a building entry, or null when it is not one of ours. */
    public static String coreOf(final BuildingEntry entry)
    {
        if (entry == null || entry.getRegistryName() == null || !ColonyNations.MOD_ID.equals(entry.getRegistryName().getNamespace()))
        {
            return null;
        }
        return CoreHuts.ofType(entry.getRegistryName().getPath());
    }

    public static void register(final IEventBus modBus)
    {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        BUILDINGS.register(modBus);
        JOBS.register(modBus);
        modBus.addListener(CoreHutBuildings::onCreativeTab);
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
