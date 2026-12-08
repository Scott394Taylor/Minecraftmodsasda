package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.LedgerTracking;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.net.LedgerPageRequestPayload;
import com.aexm.colonynations.ledger.track.Alert;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

/**
 * Realm Ledger Phase 5 part 3 (docs/ledger/design.md section 21, D-L41): "since you last looked" per chapter.
 * <ol>
 *   <li>A new alert in a chapter counts there and the chapter's cover says so in its status line.</li>
 *   <li>Leaving the chapter for another one marks it seen; a later alert counts again; a muted chapter counts 0.</li>
 *   <li>Closing the book marks the open chapter seen; the markers survive a save and reload.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerUnreadGameTests
{
    private LedgerUnreadGameTests()
    {
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static Alert raise(final MinecraftServer server, final String uuid, final Chapter chapter)
    {
        return LedgerTracking.raise(server, uuid, new Alert(0, Alert.Priority.INFO, chapter, "test", "", "colonynations.ledger.alerts.none",
            List.of(), "", 0, -1, 1));
    }

    private static int war(final ServerPlayer player)
    {
        return LedgerTracking.unread(player)[Chapter.WAR.ordinal()];
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void ledgerChaptersCountWhatIsNewSinceYouLastLooked(final GameTestHelper helper)
    {
        final MinecraftServer server = helper.getLevel().getServer();
        final ServerPlayer player = QuietPlayer.create(helper.getLevel(), "CNLedgerUnread");
        final String uuid = player.getStringUUID();
        final LedgerSavedData data = LedgerSavedData.get(server);
        final long t0 = data.ticks();
        try
        {
            data.of(uuid).alerts().restore(List.of(), Set.of());
            // 1. A new War alert counts in War and the War cover's status line says so.
            check(raise(server, uuid, Chapter.WAR) != null, "the alert was not raised");
            check(war(player) == 1, "a new War alert counts " + war(player));
            final PageSnapshot cover = LedgerPages.build(player, LinkId.cover(Chapter.WAR), "");
            check(cover.status().toString().contains("colonynations.ledger.unread_since"), "the War cover has no status line: " + cover.status());
            check(LedgerTracking.unread(player)[Chapter.DIPLOMACY.ordinal()] == 0, "Diplomacy counts an alert of War");

            // 2. Open War, then move to Diplomacy: War is seen.
            LedgerPages.onRequest(player, new LedgerPageRequestPayload(LinkId.cover(Chapter.WAR).toString(), ""));
            check(war(player) == 1, "War counted as seen while still open");
            data.ticksForTest(t0 + 1);
            LedgerPages.onRequest(player, new LedgerPageRequestPayload(LinkId.cover(Chapter.DIPLOMACY).toString(), ""));
            check(war(player) == 0, "leaving War did not mark it seen: " + war(player));
            check(LedgerPages.build(player, LinkId.cover(Chapter.WAR), "").status().getString().isEmpty(), "the War cover still says something is new");
            // A later alert counts again; muting War hides it.
            data.ticksForTest(t0 + 2);
            raise(server, uuid, Chapter.WAR);
            check(war(player) == 1, "a later War alert counts " + war(player));
            data.of(uuid).alerts().mute(Chapter.WAR, true);
            check(war(player) == 0, "a muted chapter counts " + war(player));
            data.of(uuid).alerts().mute(Chapter.WAR, false);

            // 3. Closing the book marks the open chapter (Diplomacy); the markers survive a save and reload.
            raise(server, uuid, Chapter.DIPLOMACY);
            check(LedgerTracking.unread(player)[Chapter.DIPLOMACY.ordinal()] == 1, "a Diplomacy alert does not count");
            data.ticksForTest(t0 + 3);
            LedgerPages.closed(player);
            check(LedgerTracking.unread(player)[Chapter.DIPLOMACY.ordinal()] == 0, "closing the book did not mark Diplomacy seen");
            final CompoundTag tag = data.save(new CompoundTag(), helper.getLevel().registryAccess());
            final LedgerSavedData loaded = LedgerSavedData.load(tag, helper.getLevel().registryAccess());
            check(loaded.of(uuid).looked().equals(data.of(uuid).looked()), "the markers changed on reload: " + loaded.of(uuid).looked()
                + " against " + data.of(uuid).looked());
            check(loaded.of(uuid).looked().get(Chapter.WAR) == t0 + 1, "War's marker is not the tick it was left: " + loaded.of(uuid).looked());
            ColonyNations.LOGGER.info("[colonynations-test] ledger unread: counted per chapter, cover status line, seen on leaving and closing, muted 0, markers reloaded");
            ColonyNations.LOGGER.info("[colonynations-test] ledger unread: PASSED");
            helper.succeed();
        }
        finally
        {
            data.ticksForTest(Math.max(data.ticks(), t0 + 3));
            LedgerPages.closed(uuid);
            data.forget(uuid);
        }
    }
}
