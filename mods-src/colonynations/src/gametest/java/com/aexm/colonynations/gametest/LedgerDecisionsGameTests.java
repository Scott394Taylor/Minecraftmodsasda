package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.EventService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.LedgerTracking;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.api.TrackerSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.track.Alert;
import com.aexm.colonynations.ledger.track.Chronicle;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Realm Ledger Phase 4 part 2 (docs/ledger/design.md section 17):
 * <ol>
 *   <li><b>Decision queue</b>: two open diplomatic events of the player's faction show on Today, the one due sooner
 *       first (D-L8), and on the decisions page; the card page answers for the event.</li>
 *   <li><b>Toasts</b>: a Critical alert asks for a toast, an Info alert does not, and a muted chapter's Critical alert
 *       does not either.</li>
 *   <li><b>Since you last looked</b>: a Chronicle entry added after the player's marker is counted on Today and marked on
 *       the Chronicle page; opening the Chronicle moves the marker, so Today no longer counts it.</li>
 *   <li><b>Trackers</b> (Phase 4 part 3, spec deliverable 8 "trackers survive save and reload mid-timer"): an open
 *       event pinned from Today shows as a tracker with its countdown and link; the pin survives a save and reload;
 *       a sixth pin is refused; once the event is answered the tracker ends and unpins itself.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerDecisionsGameTests
{
    private LedgerDecisionsGameTests()
    {
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] ledger decisions: {}", line);
    }

    private static Nation nation(final WorldState state, final String id, final String name, final NationKind kind, final String owner)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        n.kind = kind;
        n.ownerUuid = owner;
        n.government = "polis";
        state.nations.put(id, n);
        return n;
    }

    private static GameEvent event(final String id, final String type, final Nation us, final Nation them, final String player, final long start, final long due)
    {
        final GameEvent e = new GameEvent();
        e.id = id;
        e.type = type;
        e.nation = them.id;
        e.playerNation = us.id;
        e.player = player;
        e.startDay = start;
        e.dueDay = due;
        return e;
    }

    private static String text(final PageSnapshot p)
    {
        final StringBuilder sb = new StringBuilder();
        for (final LedgerBlock b : p.blocks())
        {
            sb.append('|').append(b.text()).append('|').append(b.link()).append('|').append(b.action());
        }
        return sb.toString();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void ledgerDecisionQueueToastsAndSince(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final MinecraftServer server = level.getServer();
        final WorldState state = NationsService.of(server).state();
        final ServerPlayer player = QuietPlayer.create(level, "CNLedgerDecide");
        final String uuid = player.getStringUUID();
        final LedgerSavedData data = LedgerSavedData.get(server);
        final int chronicleBefore = data.chronicle().entries().size();
        final List<GameEvent> added = new ArrayList<>();
        try
        {
            final Nation mine = nation(state, "cnld_mine", "Ostmark", NationKind.PLAYER, uuid);
            mine.members.put(uuid, FactionRank.SOVEREIGN);
            final Nation foe = nation(state, "cnld_foe", "Weidenau", NationKind.AI, null);
            final LinkId today = LinkId.cover(Chapter.TODAY);

            // 1. The decision queue.
            if (EventService.enabled())
            {
                final long day = state.day;
                added.add(event("cnld_later", "aid_request", mine, foe, uuid, day - 3, day + 5));
                added.add(event("cnld_soon", "border_dispute", mine, foe, uuid, day, day + 1));
                state.events.addAll(added);
                final String t = text(LedgerPages.build(player, today, ""));
                final int soon = t.indexOf("today/decision/cnld_soon");
                final int later = t.indexOf("today/decision/cnld_later");
                check(t.contains("colonynations.ledger.decisions.header") && soon >= 0 && later > soon,
                    "Today does not list the two decisions, the sooner one first: " + t);
                final String list = text(LedgerPages.build(player, new LinkId(Chapter.TODAY, "decisions", ""), ""));
                check(list.contains("cnld_soon") && list.contains("cnld_later"), "the decisions page misses one: " + list);
                final PageSnapshot card = LedgerPages.build(player, new LinkId(Chapter.TODAY, "decision", "cnld_soon"), "");
                check(!card.blocks().isEmpty(), "the decision card is empty");
                note("two open events on Today, due in 1 day before due in 5 days; decisions page and card answer");
            }
            else
            {
                note("diplomatic events are off on this server: queue skipped");
            }

            // 2. Toasts for Critical alerts only, not for a muted chapter.
            final int w0 = LedgerTracking.toastsWanted;
            LedgerTracking.raise(server, uuid, LedgerTracking.alert(Alert.Priority.INFO, Chapter.WAR, "", "colonynations.ledger.alerts.none", List.of("i"), "", state.day));
            check(LedgerTracking.toastsWanted == w0, "an Info alert asked for a toast");
            LedgerTracking.raise(server, uuid, LedgerTracking.alert(Alert.Priority.CRITICAL, Chapter.WAR, "", "colonynations.ledger.alerts.none", List.of("c"), "", state.day));
            check(LedgerTracking.toastsWanted == w0 + 1, "a Critical alert asked for no toast");
            data.of(uuid).alerts().mute(Chapter.WAR, true);
            LedgerTracking.raise(server, uuid, LedgerTracking.alert(Alert.Priority.CRITICAL, Chapter.WAR, "", "colonynations.ledger.alerts.none", List.of("m"), "", state.day));
            check(LedgerTracking.toastsWanted == w0 + 1, "a muted chapter's Critical alert asked for a toast");
            note("Critical alert: toast; Info alert and muted chapter: none");

            // 3. Since you last looked.
            data.of(uuid).chronicleSeen(data.chronicle().added());
            check(!text(LedgerPages.build(player, today, "")).contains("colonynations.ledger.chron.latest_new"), "Today counts new entries before any");
            LedgerTracking.chronicle(server, new Chronicle.Entry(state.day, Chapter.WAR, "colonynations.ledger.chron.empty", List.of(), List.of(mine.id), ""));
            check(text(LedgerPages.build(player, today, "")).contains("colonynations.ledger.chron.latest_new"), "Today does not count the new entry");
            final String chron = text(LedgerPages.build(player, LinkId.cover(Chapter.CHRONICLE), ""));
            check(chron.contains("colonynations.ledger.chron.since") && chron.contains("colonynations.ledger.chron.line_new"), "the Chronicle does not mark the new entry: " + chron);
            check(data.of(uuid).chronicleSeen() == data.chronicle().added(), "opening the Chronicle did not move the marker");
            check(!text(LedgerPages.build(player, today, "")).contains("colonynations.ledger.chron.latest_new"), "Today still counts the entry after the Chronicle was read");
            note("a new Chronicle entry counted on Today, marked in the Chronicle, then read");
            note("PASSED");
            cleanup(state, data, uuid, added, chronicleBefore);
            helper.succeed();
        }
        catch (final RuntimeException e)
        {
            cleanup(state, data, uuid, added, chronicleBefore);
            throw e;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void ledgerTrackersPinSurviveReloadAndEnd(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final MinecraftServer server = level.getServer();
        final WorldState state = NationsService.of(server).state();
        final ServerPlayer player = QuietPlayer.create(level, "CNLedgerPins");
        final String uuid = player.getStringUUID();
        final LedgerSavedData data = LedgerSavedData.get(server);
        final int chronicleBefore = data.chronicle().entries().size();
        final List<GameEvent> added = new ArrayList<>();
        try
        {
            if (!EventService.enabled())
            {
                note("diplomatic events are off on this server: trackers skipped");
                note("PASSED");
                cleanup(state, data, uuid, added, chronicleBefore);
                helper.succeed();
                return;
            }
            final Nation mine = nation(state, "cnld_mine", "Ostmark", NationKind.PLAYER, uuid);
            mine.members.put(uuid, FactionRank.SOVEREIGN);
            final Nation foe = nation(state, "cnld_foe", "Weidenau", NationKind.AI, null);
            final long day = state.day;
            final GameEvent e = event("cnld_pin", "border_dispute", mine, foe, uuid, day - 1, day + 3);
            added.add(e);
            state.events.add(e);
            final LinkId today = LinkId.cover(Chapter.TODAY);
            final String pin = LedgerTracking.PIN + "event:cnld_pin";
            check(text(LedgerPages.build(player, today, "")).contains(pin), "Today has no Pin button for the decision");
            final PageSnapshot after = LedgerPages.build(player, today, pin);
            check("colonynations.ledger.trackers.pinned".equals(keyOf(after.status())), "pinning said " + after.status());
            check(data.of(uuid).trackers().pinned("event:cnld_pin"), "the pin was not kept");
            final List<TrackerSnapshot> shown = LedgerTracking.trackers(player);
            check(shown.size() == 1 && "today/decision/cnld_pin".equals(shown.get(0).link()) && shown.get(0).progress() >= 0
                && shown.get(0).progress() <= 1, "the tracker is not the event's: " + shown);
            check(text(LedgerPages.build(player, today, "")).contains("colonynations.ledger.trackers.header"), "Today does not list the pinned tracker");
            // Save and reload mid-timer: the pin comes back.
            final LedgerSavedData loaded = LedgerSavedData.load(data.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            check(loaded.of(uuid).trackers().pins().equals(List.of("event:cnld_pin")), "the pin did not survive the reload: " + loaded.of(uuid).trackers().pins());
            // At most five.
            for (int i = 0; i < 4; i++)
            {
                data.of(uuid).trackers().pin("event:cnld_other" + i);
            }
            check("colonynations.ledger.trackers.full".equals(LedgerTracking.pinAction(server, uuid, LedgerTracking.PIN + "event:cnld_sixth")), "a sixth pin was not refused");
            // The event is answered: its tracker ends and unpins itself (the four others name no event and go too).
            e.state = GameEvent.State.ANSWERED;
            check(LedgerTracking.trackers(player).isEmpty() && data.of(uuid).trackers().pins().isEmpty(), "ended trackers stayed pinned: " + data.of(uuid).trackers().pins());
            note("pinned from Today, tracker with countdown and link, kept through a reload, sixth refused, ended with the event");
            note("PASSED");
            cleanup(state, data, uuid, added, chronicleBefore);
            helper.succeed();
        }
        catch (final RuntimeException ex)
        {
            cleanup(state, data, uuid, added, chronicleBefore);
            throw ex;
        }
    }

    private static String keyOf(final net.minecraft.network.chat.Component c)
    {
        return c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : c.getString();
    }

    private static void cleanup(final WorldState state, final LedgerSavedData data, final String uuid, final List<GameEvent> added, final int chronicleBefore)
    {
        state.events.removeAll(added);
        state.nations.remove("cnld_mine");
        state.nations.remove("cnld_foe");
        data.forget(uuid);
        final List<Chronicle.Entry> keep = data.chronicle().entries();
        final long count = data.chronicle().added();
        data.chronicle().restore(keep.subList(0, Math.min(chronicleBefore, keep.size())), data.chronicle().summaries());
        data.chronicle().added(count);
    }
}
