package com.aexm.colonynations.ledger;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.net.LedgerPagePayload;
import com.aexm.colonynations.ledger.net.LedgerPageRequestPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import com.aexm.colonynations.ledger.book.Chapter;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Serves the book's pages (docs/ledger/design.md section 3, Phase 2). A page is built on the server thread for the player
 * who opened it, through the provider its link names, and sent; while the book stays on it the page is built again every
 * {@link #UPDATE_TICKS} server ticks and sent only when it changed. Counted in server ticks, so a paused game sends
 * nothing (design 6). A page larger than {@link PageSnapshot#MAX_BYTES} is trimmed from the end with a line saying so.
 */
public final class LedgerPages
{
    /** At most two updates a second (spec 09 "Performance"), in server ticks. */
    public static final int UPDATE_TICKS = 10;

    /** How long an action's answer stays in the status line of an updated page, in server ticks. */
    public static final int STATUS_TICKS = 100;

    /** The page a player's book shows, its last hash, and the answer to the last action with the tick it ends. */
    private record Watch(LinkId link, int hash, Component status, long statusUntil)
    {
    }

    private static final Map<String, Watch> OPEN = new ConcurrentHashMap<>();

    private LedgerPages()
    {
    }

    public static void onRequest(final ServerPlayer player, final LedgerPageRequestPayload request)
    {
        final String uuid = player.getStringUUID();
        final Watch before = OPEN.get(uuid);
        if (!LedgerConfig.enabled() || request.link().isEmpty())
        {
            left(player, before, null);
            OPEN.remove(uuid);
            return;
        }
        final LinkId link = LinkId.parse(request.link());
        left(player, before, link);
        if (link == null || LedgerApi.page(link) == null)
        {
            OPEN.remove(uuid);
            PacketDistributor.sendToPlayer(player, new LedgerPagePayload(request.link(), false, PageSnapshot.empty()));
            return;
        }
        final PageSnapshot page = build(player, link, request.action());
        final boolean answer = !request.action().isEmpty() && !page.status().getString().isEmpty();
        OPEN.put(uuid, new Watch(link, page.hashCode(), answer ? page.status() : Component.empty(),
            answer ? player.server.getTickCount() + STATUS_TICKS : 0));
        PacketDistributor.sendToPlayer(player, new LedgerPagePayload(link.toString(), true, page));
    }

    /** The book closed (its place was saved): stop updating its page; the player has left its chapter. */
    public static void closed(final ServerPlayer player)
    {
        left(player, OPEN.remove(player.getStringUUID()), null);
    }

    /** Stops updating {@code uuid}'s page without marking its chapter as seen (tests). */
    public static void closed(final String uuid)
    {
        OPEN.remove(uuid);
    }

    /**
     * Phase 5 part 3 (D-L41): when the book moves to another chapter, to a page of its own or closes, what was raised in
     * the chapter it showed counts as seen ("since you last looked").
     */
    private static void left(final ServerPlayer player, final Watch before, final LinkId next)
    {
        if (before != null && (next == null || before.link().chapter() != next.chapter()))
        {
            LedgerTracking.looked(player, before.link().chapter());
        }
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        final MinecraftServer server = event.getServer();
        if (OPEN.isEmpty() || server.getTickCount() % UPDATE_TICKS != 0)
        {
            return;
        }
        for (final Map.Entry<String, Watch> e : OPEN.entrySet())
        {
            final ServerPlayer player = server.getPlayerList().getPlayer(java.util.UUID.fromString(e.getKey()));
            if (player == null)
            {
                OPEN.remove(e.getKey());
                continue;
            }
            final Watch w = e.getValue();
            PageSnapshot page = build(player, w.link(), "");
            if (server.getTickCount() < w.statusUntil() && page.status().getString().isEmpty())
            {
                // Keep the answer to the player's last click on the page for a few seconds.
                page = new PageSnapshot(page.title(), page.blocks(), w.status());
            }
            final int hash = page.hashCode();
            if (hash != w.hash())
            {
                OPEN.put(e.getKey(), new Watch(w.link(), hash, w.status(), w.statusUntil()));
                PacketDistributor.sendToPlayer(player, new LedgerPagePayload(w.link().toString(), true, page));
            }
        }
    }

    public static void onLogout(final PlayerEvent.PlayerLoggedOutEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
        {
            closed(player);
        }
        OPEN.remove(event.getEntity().getStringUUID());
        LedgerTracking.forget(event.getEntity().getStringUUID());
    }

    public static void onStopped(final ServerStoppedEvent event)
    {
        OPEN.clear();
    }

    /** True while the player's book watches a page (for tests). */
    public static boolean watching(final String uuid)
    {
        return OPEN.containsKey(uuid);
    }

    /**
     * Builds {@code link}'s page for {@code player}, running {@code action} first when it is not empty. Never throws: a
     * provider's failure is logged and shown as one line.
     */
    public static PageSnapshot build(final ServerPlayer player, final LinkId link, final String action)
    {
        final LedgerApi.PageDef def = LedgerApi.page(link);
        if (def == null)
        {
            return PageSnapshot.empty();
        }
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return new PageSnapshot(Component.translatable("colonynations.ledger.title"),
                List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.page.unavailable"))));
        }
        final String uuid = player.getStringUUID();
        final LedgerContext ctx = new LedgerContext(player, uuid, svc, svc.state(), LedgerService.factionOf(svc.state(), uuid),
            svc.state().day, link, action == null ? "" : action);
        // Phase 4 part 3: pinning a tracker works from any page; the page is then shown as without an action.
        final String pinned = LedgerTracking.pinAction(player.server, uuid, ctx.action());
        final LedgerContext built = pinned == null ? ctx : new LedgerContext(player, uuid, svc, svc.state(), ctx.own(), ctx.day(), link, "");
        PageSnapshot page;
        try
        {
            page = def.provider().build(built);
            if (pinned != null)
            {
                page = new PageSnapshot(page.title(), page.blocks(), Component.translatable(pinned));
            }
            else if (link.isCover() && page.status().getString().isEmpty())
            {
                page = coverStatus(player, link.chapter(), page);
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] Ledger page {} ({}) failed", link, def.module(), e);
            page = new PageSnapshot(Component.translatable("colonynations.ledger.title"),
                List.of(LedgerBlock.styled(Component.translatable("colonynations.ledger.page.failed"), LedgerBlock.WARN)));
        }
        return fit(page, player.server.registryAccess());
    }

    /**
     * A chapter cover's status line (Phase 5 part 3, D-L41): how many alerts of the chapter were raised since the player
     * last left it. Not on Today (every alert is there) or the Chronicle (its page says what is new itself, D-L39).
     */
    static PageSnapshot coverStatus(final ServerPlayer player, final Chapter chapter, final PageSnapshot page)
    {
        if (chapter == Chapter.TODAY || chapter == Chapter.CHRONICLE)
        {
            return page;
        }
        final int n = LedgerTracking.unread(player)[chapter.ordinal()];
        return n <= 0 ? page : new PageSnapshot(page.title(), page.blocks(),
            Component.translatable("colonynations.ledger.unread_since", n >= com.aexm.colonynations.ledger.track.Unread.CAP ? "99+" : String.valueOf(n)));
    }

    /** The encoded size of a page in bytes. */
    public static int bytes(final PageSnapshot page, final RegistryAccess access)
    {
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        try
        {
            PageSnapshot.CODEC.encode(buf, page);
            return buf.readableBytes();
        }
        finally
        {
            buf.release();
        }
    }

    /** Trims a page over {@link PageSnapshot#MAX_BYTES} from the end, with a line saying how many lines were left out. */
    public static PageSnapshot fit(final PageSnapshot page, final RegistryAccess access)
    {
        if (bytes(page, access) <= PageSnapshot.MAX_BYTES)
        {
            return page;
        }
        final List<LedgerBlock> blocks = new ArrayList<>(page.blocks());
        int dropped = 0;
        PageSnapshot out = page;
        while (!blocks.isEmpty())
        {
            blocks.remove(blocks.size() - 1);
            dropped++;
            final List<LedgerBlock> shown = new ArrayList<>(blocks);
            shown.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.page.trimmed", String.valueOf(dropped)), LedgerBlock.WARN));
            out = new PageSnapshot(page.title(), shown, page.status());
            if (bytes(out, access) <= PageSnapshot.MAX_BYTES)
            {
                break;
            }
        }
        return out;
    }
}
