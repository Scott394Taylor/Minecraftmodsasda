package com.aexm.colonynations.ledger;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.data.LedgerMemory;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.item.LedgerItems;
import com.aexm.colonynations.ledger.net.LedgerOpenPayload;
import com.aexm.colonynations.ledger.net.LedgerSavePayload;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Server side of the Realm Ledger shell (Phase 1; docs/ledger/design.md sections 5 and 6): answers the book's key with
 * the world's settings and the player's saved place, saves the place when the book closes, and gives each player one
 * book when they first belong to a faction (D-L7). Runs on the server thread; every string from the client is parsed
 * again.
 */
public final class LedgerService
{
    /** How often online players are checked for a book to give (server ticks). */
    static final int GIVE_CHECK_TICKS = 100;

    private LedgerService()
    {
    }

    /**
     * The key was pressed ({@code fromItem} false) or the book item used. With the Ledger off, the key's answer tells
     * the client to open the Faction panel instead; the item only says the book is off.
     */
    public static void onRequest(final ServerPlayer player, final boolean fromItem)
    {
        try
        {
            if (!LedgerConfig.enabled())
            {
                if (fromItem)
                {
                    player.displayClientMessage(Component.translatable("colonynations.ledger.off"), true);
                }
                else
                {
                    PacketDistributor.sendToPlayer(player, new LedgerOpenPayload(false, false, "", java.util.List.of()));
                }
                return;
            }
            final LedgerMemory m = LedgerSavedData.get(player.server).of(player.getStringUUID());
            PacketDistributor.sendToPlayer(player, new LedgerOpenPayload(true, LedgerConfig.pauseWhileOpen(), m.last().toString(), m.encodedPlaces()));
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] Realm Ledger open failed", e);
        }
    }

    /** The book closed: keep its place. */
    public static void onSave(final ServerPlayer player, final LedgerSavePayload payload)
    {
        LedgerPages.closed(player.getStringUUID());
        if (!LedgerConfig.enabled())
        {
            return;
        }
        final LedgerSavedData data = LedgerSavedData.get(player.server);
        final LedgerMemory m = data.of(player.getStringUUID());
        final LinkId last = LinkId.parse(payload.last());
        m.last(last);
        m.places(payload.places());
        data.setDirty();
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        final MinecraftServer server = event.getServer();
        if (server.getTickCount() % GIVE_CHECK_TICKS != 0 || !LedgerConfig.giveBook())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            try
            {
                for (final ServerPlayer player : server.getPlayerList().getPlayers())
                {
                    giveIfDue(server, svc.state(), player);
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] Realm Ledger book check failed", e);
            }
        });
    }

    /** Gives the book once, the first time the player belongs to a faction. True when it was given now. */
    public static boolean giveIfDue(final MinecraftServer server, final WorldState state, final ServerPlayer player)
    {
        final String uuid = player.getStringUUID();
        if (factionOf(state, uuid) == null)
        {
            return false;
        }
        final LedgerSavedData data = LedgerSavedData.get(server);
        final LedgerMemory m = data.of(uuid);
        if (m.bookGiven())
        {
            return false;
        }
        final ItemStack book = new ItemStack(LedgerItems.REALM_LEDGER.get());
        if (!player.getInventory().add(book))
        {
            player.drop(book, false);
        }
        m.bookGiven(true);
        data.setDirty();
        player.sendSystemMessage(Component.translatable("colonynations.ledger.given", Component.keybind("key.colonynations.panel")));
        return true;
    }

    /** The faction the player belongs to: a member's faction, or one they own without members (as the war module reads it). */
    static Nation factionOf(final WorldState state, final String uuid)
    {
        final Nation n = Factions.factionOf(state, uuid);
        if (n != null || uuid == null)
        {
            return n;
        }
        for (final Nation x : state.nations.values())
        {
            if (!x.isAi() && !x.ended() && x.members.isEmpty() && uuid.equals(x.ownerUuid))
            {
                return x;
            }
        }
        return null;
    }
}
