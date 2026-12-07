package com.aexm.colonynations.markethut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.economy.market.MarketHut;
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
 * Registers the Market hut (docs/economy/design.md 13) as the clergy's temple is registered: hut block and item, its own
 * block-entity type, the building entry in MineColonies' building registry ({@code minecolonies:buildings}) with one
 * worker module for the Merchant job ({@code minecolonies:jobs}). Neither id exists in MineColonies. The registries are
 * fixed at start-up, so the hut exists with {@code economy.enabled = false}; it then stays closed
 * ({@link MarketHut#closedReason}). Removing the mod: MineColonies skips the unknown building and loads the citizen
 * without a job (Religion ground-truth Q1.12).
 */
public final class MarketBuildings
{
    /** The hut block's registry path; translation key {@code block.colonynations.blockhutmarket}. */
    public static final String HUT = "blockhutmarket";
    /** The job's registry path; translation key {@code com.colonynations.job.merchant}. */
    public static final String JOB = "merchant";
    /** Serialization key of the Market's worker module; never change it (it names the module's saved data). */
    public static final String WORK_MODULE = ColonyNations.MOD_ID + "_merchant_work";

    public static final ResourceKey<Registry<BuildingEntry>> BUILDINGS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "buildings"));
    public static final ResourceKey<Registry<JobEntry>> JOBS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "jobs"));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ColonyNations.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyNations.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ColonyNations.MOD_ID);
    private static final DeferredRegister<BuildingEntry> BUILDINGS = DeferredRegister.create(BUILDINGS_KEY, ColonyNations.MOD_ID);
    private static final DeferredRegister<JobEntry> JOBS = DeferredRegister.create(JOBS_KEY, ColonyNations.MOD_ID);

    public static final DeferredHolder<JobEntry, JobEntry> MERCHANT = JOBS.register(JOB, () -> new JobEntry.Builder()
        .setJobProducer(JobMerchant::new)
        .setJobViewProducer(() -> DefaultJobView::new)
        .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, JOB))
        .createJobEntry());

    public static final DeferredBlock<BlockHutMarket> MARKET_BLOCK = BLOCKS.register(HUT, () -> new BlockHutMarket());

    public static final DeferredItem<ItemBlockHut> MARKET_ITEM = ITEMS.register(HUT, () -> new ItemBlockHut(MARKET_BLOCK.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>> MARKET_BE = BLOCK_ENTITIES.register(MarketHut.TYPE,
        () -> BlockEntityType.Builder.<TileEntityColonyBuilding>of((pos, state) -> new TileEntityColonyBuilding(MarketBuildings.MARKET_BE.get(), pos, state),
            MARKET_BLOCK.get()).build(null));

    public static final DeferredHolder<BuildingEntry, BuildingEntry> MARKET = BUILDINGS.register(MarketHut.TYPE, () -> new BuildingEntry.Builder()
        .setBuildingBlock(MARKET_BLOCK.get())
        .setBuildingProducer(BuildingMarket::new)
        .setBuildingViewProducer(() -> EmptyView::new)
        .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, MarketHut.TYPE))
        .addBuildingModuleProducer(MarketModules.MERCHANT_WORK)
        .createBuildingEntry());

    private MarketBuildings()
    {
    }

    public static void register(final IEventBus modBus)
    {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        BUILDINGS.register(modBus);
        JOBS.register(modBus);
        modBus.addListener(MarketBuildings::onCreativeTab);
    }

    private static void onCreativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey().equals(ModCreativeTabs.HUTS.getKey()))
        {
            event.accept(MARKET_ITEM.get());
        }
    }
}
