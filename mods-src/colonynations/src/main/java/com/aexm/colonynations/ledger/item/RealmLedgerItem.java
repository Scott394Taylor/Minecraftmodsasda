package com.aexm.colonynations.ledger.item;

import com.aexm.colonynations.ledger.LedgerService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Using the book opens the Realm Ledger, exactly as its key does: the server answers with the open payload, so a
 * dedicated server never touches a client class.
 */
public class RealmLedgerItem extends Item
{
    public RealmLedgerItem(final Properties properties)
    {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(final Level level, final Player player, final InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer)
        {
            LedgerService.onRequest(serverPlayer, true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
