package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.WarDeclaredEvent;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.LedgerTracking;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Realm Ledger Phase 4 part 1 (docs/ledger/design.md section 16), spec 09 deliverable 8:
 * <ol>
 *   <li><b>Alerts expire</b>: an alert of 100 Ledger ticks is there at tick 99 and gone at tick 100; one without expiry
 *       stays.</li>
 *   <li><b>Alerts and the Chronicle survive a save and reload mid-timer</b>: the save tag read back has the same clock,
 *       the alert with exactly the ticks it had left, and the Chronicle entry.</li>
 *   <li><b>Timers freeze while the game is paused</b>: the Ledger clock moves only when the server ticks. A quarter
 *       second of real time inside one tick moves it by nothing; 20 server ticks later it has moved by about 20. (A paused
 *       single-player game does not tick the server, GT section 7.)</li>
 *   <li>A war declared on the player's faction writes the Chronicle and raises a Critical alert that Today shows with a
 *       link to War; Dismiss removes it; a stranger's Chronicle does not show a war between factions they never heard of.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerTrackingGameTests
{
    private LedgerTrackingGameTests()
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
        ColonyNations.LOGGER.info("[colonynations-test] ledger tracking: {}", line);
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

    private static String text(final PageSnapshot p)
    {
        final StringBuilder sb = new StringBuilder();
        for (final LedgerBlock b : p.blocks())
        {
            sb.append('|').append(b.text()).append('|').append(b.link()).append('|').append(b.action());
        }
        return sb.toString();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ledger")
    public static void ledgerAlertsExpireSurviveReloadAndFreeze(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final MinecraftServer server = level.getServer();
        final NationsService svc = NationsService.of(server);
        final WorldState state = svc.state();
        final ServerPlayer player = QuietPlayer.create(level, "CNLedgerTracking");
        final ServerPlayer stranger = QuietPlayer.create(level, "CNLedgerTrackStranger");
        final String uuid = player.getStringUUID();
        final LedgerSavedData data = LedgerSavedData.get(server);
        final long t0 = data.ticks();
        final int chronicleBefore = data.chronicle().entries().size();
        try
        {
            // 1. Alerts expire.
            final Alert shortOne = LedgerTracking.raise(server, uuid, new Alert(0, Alert.Priority.INFO, Chapter.ECONOMY, "test", "", "colonynations.ledger.alerts.none",
                List.of(), "", 0, 100, state.day));
            final Alert forever = LedgerTracking.raise(server, uuid, new Alert(0, Alert.Priority.CRITICAL, Chapter.WAR, "test", "", "colonynations.ledger.alerts.none",
                List.of("x"), "", 0, -1, state.day));
            check(shortOne != null && forever != null, "the alerts were not raised");
            data.ticksForTest(t0 + 99);
            LedgerTracking.expire(data);
            check(data.of(uuid).alerts().all().size() == 2, "an alert expired early");
            data.ticksForTest(t0 + 100);
            LedgerTracking.expire(data);
            check(data.of(uuid).alerts().all().size() == 1 && data.of(uuid).alerts().all().get(0).id() == forever.id(), "the 100-tick alert did not expire at tick 100");
            note("an alert of 100 ticks expired at tick 100, one without expiry stayed");

            // 2. Save and reload mid-timer.
            data.ticksForTest(t0);
            final Alert timed = LedgerTracking.raise(server, uuid, new Alert(0, Alert.Priority.DECISION, Chapter.DIPLOMACY, "test", "", "colonynations.ledger.alerts.none",
                List.of("y"), "", 0, 1000, state.day));
            LedgerTracking.chronicle(server, new Chronicle.Entry(state.day, Chapter.WAR, "colonynations.ledger.chron.empty", List.of(), List.of(), ""));
            data.ticksForTest(t0 + 400);
            final CompoundTag tag = data.save(new CompoundTag(), level.registryAccess());
            final LedgerSavedData loaded = LedgerSavedData.load(tag, level.registryAccess());
            check(loaded.ticks() == t0 + 400, "the clock read back as " + loaded.ticks());
            final Alert back = loaded.of(uuid).alerts().all().stream().filter(a -> a.id() == timed.id()).findFirst().orElse(null);
            check(back != null && back.left(loaded.ticks()) == 600, "the alert came back with " + (back == null ? "nothing" : back.left(loaded.ticks())) + " ticks left, not 600");
            check(loaded.chronicle().entries().size() == data.chronicle().entries().size(), "the Chronicle lost entries in the round trip");
            loaded.ticksForTest(t0 + 1000);
            LedgerTracking.expire(loaded);
            check(loaded.of(uuid).alerts().all().stream().noneMatch(a -> a.id() == timed.id()), "the reloaded alert did not expire on time");
            note("saved at 400 of 1000 ticks: read back with 600 left, expired at 1000; Chronicle kept");

            // 3. Timers freeze while the server does not tick.
            data.ticksForTest(t0);
            final long before = data.ticks();
            try
            {
                Thread.sleep(250);
            }
            catch (final InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            check(data.ticks() == before, "the clock moved without a server tick");
            helper.runAfterDelay(20, () -> {
                final long moved = data.ticks() - before;
                check(moved >= 15 && moved <= 25, "20 server ticks moved the clock by " + moved);
                note("250 ms without a tick moved the clock by 0; 20 server ticks moved it by " + moved);
                // 3b. Q-L1 (D-L51): a forward jump of the time of day, such as a slept night, moves the clock in full.
                // Driven through LedgerSavedData.tick with the real time of day plus a slept night's jump, so the
                // world's own time is not changed for the other tests of this batch.
                final long now = level.getDayTime();
                data.tick(now);
                final long atNow = data.ticks();
                data.tick(now + 11458);
                check(data.ticks() - atNow == 11458, "a slept night of 11458 ticks moved the clock by " + (data.ticks() - atNow));
                data.tick(now + 1);
                check(data.ticks() - atNow == 11459, "a time of day going back moved the clock by more than one tick");
                data.ticksForTest(atNow);
                note("a slept night of 11458 ticks moved the clock by 11458; a step back moved it by 1");
                warAndToday(helper, state, data, player, stranger, chronicleBefore);
            });
        }
        catch (final RuntimeException e)
        {
            cleanup(state, data, player, stranger, chronicleBefore);
            throw e;
        }
    }

    private static void warAndToday(final GameTestHelper helper, final WorldState state, final LedgerSavedData data,
                                    final ServerPlayer player, final ServerPlayer stranger, final int chronicleBefore)
    {
        try
        {
            // 4. A war on the player's faction: Chronicle, Critical alert on Today, Dismiss; nothing for a stranger.
            data.of(player.getStringUUID()).alerts().restore(List.of(), java.util.Set.of());
            final Nation mine = nation(state, "cnlt_mine", "Lindholm", NationKind.PLAYER, player.getStringUUID());
            mine.members.put(player.getStringUUID(), com.aexm.colonynations.faction.FactionRank.SOVEREIGN);
            final Nation foe = nation(state, "cnlt_foe", "Grauwald", NationKind.AI, null);
            Diplomacy.learn(foe, player.getStringUUID(), Diplomacy.MET);
            // Meeting the foe raises its own Info alert ("met"); check it, then start the war from an empty list.
            final List<Alert> met = data.of(player.getStringUUID()).alerts().all();
            check(met.size() == 1 && met.get(0).priority() == Alert.Priority.INFO && "colonynations.ledger.alert.met".equals(met.get(0).key()),
                "meeting a faction raised no Info alert: " + met);
            data.of(player.getStringUUID()).alerts().restore(List.of(), java.util.Set.of());
            NeoForge.EVENT_BUS.post(new WarDeclaredEvent("cnlt_war", foe.id, mine.id, "", "tribute"));
            final Chronicle.Entry last = data.chronicle().entries().get(data.chronicle().entries().size() - 1);
            check("colonynations.ledger.chron.war".equals(last.key()) && last.args().equals(List.of("Grauwald", "Lindholm")), "no Chronicle entry for the war: " + last);
            final List<Alert> alerts = data.of(player.getStringUUID()).alerts().all();
            check(alerts.size() == 1 && alerts.get(0).priority() == Alert.Priority.CRITICAL && "war/cover".equals(alerts.get(0).link()),
                "the war raised no Critical alert with a link to War: " + alerts);
            final PageSnapshot today = LedgerPages.build(player, LinkId.cover(Chapter.TODAY), "");
            final String t = text(today);
            check(t.contains("colonynations.ledger.alert.war_on_you") && t.contains("Grauwald") && t.contains("war/cover"), "Today does not show the war alert: " + t);
            final PageSnapshot chron = LedgerPages.build(player, LinkId.cover(Chapter.CHRONICLE), "");
            check(text(chron).contains("colonynations.ledger.chron.war"), "the Chronicle page does not show the war");
            final PageSnapshot strangers = LedgerPages.build(stranger, LinkId.cover(Chapter.CHRONICLE), "");
            check(!text(strangers).contains("Grauwald"), "a stranger's Chronicle shows a war between factions they never heard of");
            LedgerPages.build(player, LinkId.cover(Chapter.TODAY), "alert:dismiss:" + alerts.get(0).id());
            check(data.of(player.getStringUUID()).alerts().all().isEmpty(), "Dismiss left the alert");
            note("meeting a faction: Info alert; war on the player's faction: Chronicle entry, Critical alert on Today linking to War, dismissed; a stranger sees nothing");
            note("PASSED");
            cleanup(state, data, player, stranger, chronicleBefore);
            helper.succeed();
        }
        catch (final RuntimeException e)
        {
            cleanup(state, data, player, stranger, chronicleBefore);
            throw e;
        }
    }

    private static void cleanup(final WorldState state, final LedgerSavedData data, final ServerPlayer player, final ServerPlayer stranger, final int chronicleBefore)
    {
        state.nations.remove("cnlt_mine");
        state.nations.remove("cnlt_foe");
        data.forget(player.getStringUUID());
        data.forget(stranger.getStringUUID());
        // The test's Chronicle lines go too (the GameTest world is thrown away, but keep it tidy for later tests).
        final List<Chronicle.Entry> keep = data.chronicle().entries();
        data.chronicle().restore(keep.subList(0, Math.min(chronicleBefore, keep.size())), data.chronicle().summaries());
    }
}
