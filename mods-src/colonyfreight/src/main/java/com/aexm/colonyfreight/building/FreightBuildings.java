package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.creativetab.ModCreativeTabs;
import com.minecolonies.api.items.ItemBlockHut;
import com.minecolonies.core.colony.buildings.views.EmptyView;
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
 * Registers the Depot: hut block and item, its own block entity type (MineColonies' shared "colonybuilding" type
 * only accepts MineColonies' own huts), and the building entry in MineColonies' building registry
 * ({@code minecolonies:buildings}, the same registry MineColonies fills with DeferredRegister).
 */
public final class FreightBuildings
{
    public static final String DEPOT_ID = "depot";
    public static final String DEPOT_HUT = "blockhutdepot";
    public static final String DOCK_ID = "freightdock";
    public static final String DOCK_HUT = "blockhutfreightdock";

    /** MineColonies' building registry key (CommonMinecoloniesAPIImpl.BUILDINGS = minecolonies:buildings in 1.1.1420). */
    public static final ResourceKey<Registry<BuildingEntry>> BUILDINGS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "buildings"));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ColonyFreight.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyFreight.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ColonyFreight.MOD_ID);
    private static final DeferredRegister<BuildingEntry> BUILDINGS = DeferredRegister.create(BUILDINGS_KEY, ColonyFreight.MOD_ID);

    public static final DeferredBlock<BlockHutDepot> DEPOT_BLOCK = BLOCKS.register(DEPOT_HUT, () -> new BlockHutDepot());

    public static final DeferredItem<ItemBlockHut> DEPOT_ITEM = ITEMS.register(DEPOT_HUT, () -> new ItemBlockHut(DEPOT_BLOCK.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>> DEPOT_BE = BLOCK_ENTITIES.register(DEPOT_ID,
        () -> BlockEntityType.Builder.<TileEntityColonyBuilding>of((pos, state) -> new TileEntityColonyBuilding(FreightBuildings.DEPOT_BE.get(), pos, state),
            DEPOT_BLOCK.get()).build(null));

    public static final DeferredHolder<BuildingEntry, BuildingEntry> DEPOT = BUILDINGS.register(DEPOT_ID, () -> new BuildingEntry.Builder()
        .setBuildingBlock(DEPOT_BLOCK.get())
        .setBuildingProducer(BuildingDepot::new)
        .setBuildingViewProducer(() -> EmptyView::new)
        .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, DEPOT_ID))
        .addBuildingModuleProducer(DepotModules.DEPOT)
        .createBuildingEntry());

    // Phase 5: the Freight Dock, same pattern as the Depot.
    public static final DeferredBlock<BlockHutFreightDock> DOCK_BLOCK = BLOCKS.register(DOCK_HUT, () -> new BlockHutFreightDock());

    public static final DeferredItem<ItemBlockHut> DOCK_ITEM = ITEMS.register(DOCK_HUT, () -> new ItemBlockHut(DOCK_BLOCK.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileEntityColonyBuilding>> DOCK_BE = BLOCK_ENTITIES.register(DOCK_ID,
        () -> BlockEntityType.Builder.<TileEntityColonyBuilding>of((pos, state) -> new TileEntityColonyBuilding(FreightBuildings.DOCK_BE.get(), pos, state),
            DOCK_BLOCK.get()).build(null));

    public static final DeferredHolder<BuildingEntry, BuildingEntry> DOCK = BUILDINGS.register(DOCK_ID, () -> new BuildingEntry.Builder()
        .setBuildingBlock(DOCK_BLOCK.get())
        .setBuildingProducer(BuildingFreightDock::new)
        .setBuildingViewProducer(() -> EmptyView::new)
        .setRegistryName(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, DOCK_ID))
        .addBuildingModuleProducer(DockModules.DOCK)
        .createBuildingEntry());

    private FreightBuildings()
    {
    }

    public static void register(final IEventBus modBus)
    {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        BUILDINGS.register(modBus);
        modBus.addListener(FreightBuildings::onCreativeTab);
    }

    private static void onCreativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey().equals(ModCreativeTabs.HUTS.getKey()))
        {
            event.accept(DEPOT_ITEM.get());
            event.accept(DOCK_ITEM.get());
        }
    }
}
