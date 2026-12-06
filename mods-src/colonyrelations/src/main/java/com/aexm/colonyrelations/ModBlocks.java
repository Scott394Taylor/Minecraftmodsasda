package com.aexm.colonyrelations;

import com.aexm.colonyrelations.block.DateBenchBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Blocks. Phase 3 adds the Date Bench (spec 6). */
public final class ModBlocks
{
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ColonyRelations.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyRelations.MOD_ID);

    public static final DeferredBlock<DateBenchBlock> DATE_BENCH = BLOCKS.registerBlock("date_bench", DateBenchBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 3.0f).sound(SoundType.WOOD).noOcclusion().ignitedByLava());
    public static final DeferredItem<BlockItem> DATE_BENCH_ITEM = ITEMS.registerSimpleBlockItem("date_bench", DATE_BENCH, new Item.Properties());

    private ModBlocks()
    {
    }

    public static void register(final IEventBus modBus)
    {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(ModBlocks::creativeTab);
    }

    private static void creativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS)
        {
            event.accept(DATE_BENCH_ITEM);
        }
    }
}
