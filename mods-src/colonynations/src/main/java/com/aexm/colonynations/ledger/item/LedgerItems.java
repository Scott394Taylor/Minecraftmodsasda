package com.aexm.colonynations.ledger.item;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The physical Realm Ledger book (D-L7): given once when the player first belongs to a faction, craftable again. */
public final class LedgerItems
{
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ColonyNations.MOD_ID);

    public static final DeferredItem<RealmLedgerItem> REALM_LEDGER = ITEMS.register("realm_ledger",
        () -> new RealmLedgerItem(new Item.Properties().stacksTo(1)));

    private LedgerItems()
    {
    }

    public static void register(final IEventBus modBus)
    {
        ITEMS.register(modBus);
        modBus.addListener(LedgerItems::onCreativeTab);
    }

    private static void onCreativeTab(final BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES))
        {
            event.accept(REALM_LEDGER.get());
        }
    }
}
