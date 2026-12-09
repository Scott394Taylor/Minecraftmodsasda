package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.api.TrackerSnapshot;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.overhaul.ledger.CapturePage;
import com.aexm.colonynations.overhaul.ledger.SiegePage;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.overhaul.siege.SiegeCamps;
import com.aexm.colonynations.overhaul.siege.SiegeRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Sieges;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Spec 10 Phase 7 part 3 on a real server (docs/overhaul/design.md 11.4 and 12.4; spec 10 section 8 "siege timers,
 * trackable on the HUD" and "after-capture choice as a decision card with consequences previewed"). Sieges and capture
 * choices are off on the GameTest server; the test turns them on through {@link DiplomacyService#testSieges} and
 * {@link DiplomacyService#testCapture}. A player's faction (no player online) is at war with an AI faction:
 * <ol>
 *   <li>the AI camps around the player's colony; the server marks the camp told (the Ledger alert) within a second; the
 *       War chapter's siege page lists it with its timer and the "siege" tracker shows days over the timer;</li>
 *   <li>the timer runs out: the colony stays the player's, the indemnity is a due, the colony counts as held;</li>
 *   <li>the player's faction takes an AI town: its choice waits on the capture page, with every option's preview; the
 *       Sovereign picks Loot there and the town's purse share goes to the faction.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] player siege} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulPlayerSiegeGameTests
{
    private static final int X = 1_020_000;
    private static final int Z = 60_000;
    private static final String A = "cnps_a";
    private static final String P = "cnps_p";
    private static final List<String> ALL = List.of(A, P);
    private static final String OWNER = "00000000-0000-4000-8000-0000000c0e01";

    private OverhaulPlayerSiegeGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        TOLD,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.SETUP;
        String failure;
        int ticks;
        long nextId = -1;
        War war;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] player siege: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case TOLD -> told(svc);
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note("PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] player siege threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private void setup(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            DiplomacyService.testSieges = SiegeCamps.Settings.defaults();
            DiplomacyService.testCapture = Captures.Settings.defaults();
            final Nation a = faction(state, content, A, X, 3);
            final Nation p = faction(state, content, P, X + 2000, 1);
            p.kind = NationKind.PLAYER;
            p.ownerUuid = OWNER;
            final Settlement colony = state.settlement(p.capital);
            colony.playerOwned = true;
            final Wars.Declaration dec = Wars.declare(state, content, a, p, null, "tribute", state.day, Wars.Settings.defaults().withPlayers(true, false, false),
                (k, x, y) -> true);
            check(dec.war() != null, "no war: " + dec.refused());
            war = dec.war();
            // Sieges.settings are read into SiegeCamps by the server tick; set them now too for this tick's call.
            SiegeCamps.settings = DiplomacyService.testSieges;
            final SiegeRecord r = SiegeCamps.besiegeColony(state, war, a, colony, state.day);
            check(r != null, "no camp around the player's colony");
            check(Math.abs(r.base - 7.0) < 1e-9, "timer " + r.base + ", expected 7 (10 food days, no guards)");
            check(!r.told, "told before the server ran");
            svc.markDirty();
            note("camp around " + colony.name + ", timer " + r.base);
            stage = Stage.TOLD;
        }

        private void told(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final Nation a = state.nation(A);
            final Nation p = state.nation(P);
            final Settlement colony = state.settlement(p.capital);
            final SiegeRecord r = SiegeCamps.get(state, colony.id);
            check(r != null, "the camp went away");
            if (!r.told)
            {
                check(++ticks < 60, "the server did not tell the player's faction of the camp within 60 ticks");
                return;
            }
            note("told after " + ticks + " tick(s)");
            // The siege page and tracker (the reader is the faction's owner, offline: no pin buttons).
            r.days = 3;
            final LedgerContext c = new LedgerContext(null, OWNER, svc, state, p, state.day, LinkId.parse(SiegePage.link()), "");
            final PageSnapshot page = LedgerApi.page(LinkId.parse(SiegePage.link())).provider().build(c);
            check(has(page, "colonynations.overhaul.ledger.sieges.against_us"), "the siege page lacks the camp: " + keys(page));
            check(has(page, "colonynations.overhaul.ledger.sieges.line"), "the siege page lacks the timer line");
            final TrackerSnapshot t = LedgerApi.tracker(SiegePage.TRACKER).provider().build(c, colony.id);
            check(t != null && Math.abs(t.progress() - 3f / 7f) < 1e-4, "tracker " + t);
            check(LedgerApi.tracker(SiegePage.TRACKER).provider().build(c, "cnps_none") == null, "a tracker for no camp");
            // The timer runs out: the surrender term.
            r.days = 7;
            final Wars.News n = Wars.surrendered(state, war, a, p, colony, state.day);
            SiegeCamps.end(state, colony.id);
            check(n.kind() == Wars.Kind.SURRENDERED && P.equals(colony.nation), "the colony changed hands");
            check(war.heldBy(A).contains(colony.id), "the colony is not counted as held");
            note("surrendered: " + n.detail() + ", dues " + Dues.total(state, P));

            // The player's faction takes an AI town; its choice waits on the capture page.
            final Settlement town = state.settlement(a.settlements.get(1));
            town.purse = 50;
            Sieges.captured(state, war, p, a, town, state.day);
            DiplomacyService.playerCaptured(svc, war, p, a, town);
            check(state.overhaul.choices.containsKey(town.id), "no choice waits");
            final LedgerContext look = new LedgerContext(null, OWNER, svc, state, p, state.day, LinkId.parse(CapturePage.link()), "");
            final PageSnapshot choice = LedgerApi.page(LinkId.parse(CapturePage.link())).provider().build(look);
            check(has(choice, "colonynations.overhaul.ledger.captures.head"), "the capture page lacks the town: " + keys(choice));
            check(count(choice, "colonynations.overhaul.ledger.captures.preview") == 3, "previews: " + keys(choice) + " (occupy, loot, raze)");
            check(choice.blocks().stream().anyMatch(b -> ("pick_loot|" + town.id).equals(b.action())), "no Loot button");
            final LedgerContext pick = new LedgerContext(null, OWNER, svc, state, p, state.day, LinkId.parse(CapturePage.link()), "pick_loot|" + town.id);
            final PageSnapshot after = LedgerApi.page(LinkId.parse(CapturePage.link())).provider().build(pick);
            check(key(after.status()).equals("colonynations.overhaul.ledger.captures.done"), "status " + key(after.status()));
            check(!state.overhaul.choices.containsKey(town.id), "the choice still waits");
            check(Math.abs(town.purse - 35) < 1e-6, "purse " + town.purse + ", expected 35 after 30% taken");
            check(war.log.stream().anyMatch(l -> l.contains("capture_loot " + town.id)), "no capture_loot in " + war.log);
            stage = Stage.DONE;
        }

        private static String key(final Component c)
        {
            return c != null && c.getContents() instanceof TranslatableContents tc ? tc.getKey() : String.valueOf(c);
        }

        private static List<String> keys(final PageSnapshot page)
        {
            final List<String> out = new ArrayList<>();
            for (final LedgerBlock b : page.blocks())
            {
                out.add(key(b.text()));
            }
            return out;
        }

        private static boolean has(final PageSnapshot page, final String k)
        {
            return count(page, k) > 0;
        }

        private static long count(final PageSnapshot page, final String k)
        {
            return keys(page).stream().filter(k::equals).count();
        }

        private Nation faction(final WorldState state, final Content content, final String id, final int fx, final int towns)
        {
            final Nation nn = new Nation();
            nn.id = id;
            nn.name = id;
            nn.culture = "northfolk";
            nn.government = "monarchy";
            nn.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(nn.culture);
            Governments.setUp(nn, content, c, "temperate", content.nameLists.get(c.names), 19L, state.day, true);
            nn.personalities = new ArrayList<>();
            nn.goal = null;
            nn.goal2 = null;
            for (int i = 0; i < towns; i++)
            {
                final Settlement s = new Settlement();
                s.id = id + "_s" + i;
                s.nation = id;
                s.name = id + " Hall " + i;
                s.dimension = level.dimension().location().toString();
                s.x = fx + i * 400;
                s.z = Z;
                s.population = 20;
                s.state = SettlementState.ABSTRACT;
                for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
                {
                    s.buildings.add(new BuildingRecord(b, 1));
                }
                nn.settlements.add(s.id);
                state.settlements.put(s.id, s);
            }
            nn.capital = nn.settlements.get(0);
            state.nations.put(id, nn);
            return nn;
        }

        private void cleanUp(final NationsService svc)
        {
            DiplomacyService.testSieges = null;
            DiplomacyService.testCapture = null;
            final WorldState state = svc.state();
            state.wars.removeIf(w -> ALL.contains(w.attacker) || ALL.contains(w.defender));
            state.grievances.removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            state.overhaul.sieges.values().removeIf(r -> ALL.contains(r.besieger) || ALL.contains(r.defender));
            state.overhaul.choices.values().removeIf(c -> ALL.contains(c.captor) || ALL.contains(c.owner));
            state.overhaul.origins.values().removeIf(ALL::contains);
            state.captives.removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.home));
            Captures.drain();
            Captures.drainReal();
            if (state.economy != null)
            {
                state.economy.dues.removeIf(d -> P.equals(d.faction));
            }
            for (final String id : ALL)
            {
                final Nation nn = state.nations.remove(id);
                if (nn != null)
                {
                    for (final String s : nn.settlements)
                    {
                        state.settlements.remove(s);
                        state.religion.towns.remove(s);
                        state.overhaul.orders.remove(s);
                    }
                }
                state.ledgers.remove(id);
                state.capitals.remove(id);
                state.religion.states.remove(id);
            }
            state.relations.values().removeIf(r -> ALL.contains(r.a) || ALL.contains(r.b));
            for (final Nation other : state.nations.values())
            {
                other.knownBy.removeAll(ALL);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 10: siege timers are trackable on the HUD; the after-capture choice is a decision with consequences previewed. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_oplayersiege")
    public static void aiSiegeOfAPlayerColonyAndThePlayersCaptureChoice(final GameTestHelper helper)
    {
        final Scenario sc = new Scenario(helper.getLevel());
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("player siege test at stage " + sc.stage);
            }
        });
    }
}
