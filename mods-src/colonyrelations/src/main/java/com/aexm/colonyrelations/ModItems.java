package com.aexm.colonyrelations;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/** Items. Phase 2 adds the Wedding Ring (spec 5): crafted by hand or by a Blacksmith from gold and a gem. */
public final class ModItems
{
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyRelations.MOD_ID);

    public static final DeferredItem<Item> WEDDING_RING = ITEMS.registerItem("wedding_ring", RingItem::new, new Item.Properties().stacksTo(16));

    private ModItems()
    {
    }

    public static void register(final IEventBus modBus)
    {
        ITEMS.register(modBus);
        modBus.addListener(ModItems::creativeTab);
    }

    private static void creativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS)
        {
            event.accept(WEDDING_RING);
        }
    }

    /** A plain item with one line saying what it is for. */
    private static final class RingItem extends Item
    {
        private RingItem(final Properties properties)
        {
            super(properties);
        }

        @Override
        public void appendHoverText(final ItemStack stack, final TooltipContext context, final List<Component> tooltip, final TooltipFlag flag)
        {
            tooltip.add(Component.translatable("item.colonyrelations.wedding_ring.desc").withStyle(ChatFormatting.GRAY));
        }
    }
}
