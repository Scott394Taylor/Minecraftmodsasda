package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.PromiseBrokenEvent;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Pressure;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.diplomacy.Promise;
import com.aexm.colonynations.overhaul.diplomacy.Promises;
import com.aexm.colonynations.overhaul.diplomacy.Reliability;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Wars;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spec 10 Phase 5 part 2b on a real server (docs/overhaul/design.md 8.6 and 8.10; roadmap row 5). Promises and part 1's
 * rules are off on the GameTest server (system property {@code colonynations.overhaul.diplomacyRules=false}); this test
 * turns them on through {@link DiplomacyService#testPromises} and {@link DiplomacyService#testSettings} (AI requests and
 * AI denouncements off, so no other test's factions are touched) and off again. A player's faction "cnpr_p" and an AI
 * faction "cnpr_a" that thinks well of it (opinion 30).
 * <ol>
 *   <li>The player asks the AI on the leader page to stop settling near its border: the AI promises at once (opinion
 *       25 or more), and AI founding now skips land near the player's border.</li>
 *   <li>The AI asks the player to stop sending missionaries: a request on the player's leader page with Promise and
 *       Refuse; the player presses Promise.</li>
 *   <li>The player's faction sends a mission into the AI's town anyway; on the next overhaul day the promise is broken:
 *       Reliability -10, the AI's grievance, 01's casus belli {@code broken_promise}, {@link PromiseBrokenEvent}; the
 *       AI's own promise still runs.</li>
 *   <li>Save and reload (the save's JSON) carries the promises.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] promises} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulPromiseGameTests
{
    private static final int X = 930_000;
    private static final int Z = 60_000;
    private static final String P = "cnpr_p";
    private static final String A = "cnpr_a";
    private static final List<String> ALL = List.of(P, A);
    private static final String UUID = "00000000-0000-4000-8000-0000000c0a6e";
    private static final String MISSION = "cnpr_mission";
    private static final int WAIT = 3;
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();
    private static boolean listening;

    private OverhaulPromiseGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(PromiseBrokenEvent.class, e -> {
            if (ALL.contains(e.promiserId()))
            {
                SEEN.add("broken:" + e.promiserId() + ":" + e.askerId() + ":" + e.kind());
            }
        });
    }

    private enum Stage
    {
        SETUP,
        ASK,
        BREAK,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        long recDay;
        Set<String> rated = Set.of();
        Map<String, Long> asked = Map.of();
        double reliabilityBefore;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] promises: {}", line);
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
            if (wait > 0)
            {
                wait--;
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case ASK -> ask(svc);
                    case BREAK -> breakIt(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] promises threw", e);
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
            check(OverhaulClock.day() >= 0, "the overhaul clock has not started");
            final WorldState state = svc.state();
            final Content content = svc.content();
            check(content.casusBelli.containsKey(Promises.CASUS_BELLI), "casus belli broken_promise not loaded");
            nextId = state.nextId;
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            recDay = rec.day;
            rated = new HashSet<>(rec.reliability.keySet());
            asked = new HashMap<>(rec.asked);
            listen();
            SEEN.clear();
            DiplomacyService.testSettings = new DiplomacyRules.Settings(true, true, true, 20, 30, false);
            DiplomacyService.testPromises = new Promises.Settings(true, 60, false);
            faction(state, content, P, X);
            faction(state, content, A, X + 400);
            final Nation p = state.nation(P);
            p.kind = NationKind.PLAYER;
            p.ownerUuid = UUID;
            p.goal = null;
            final Relation r = state.relationOrCreate(P, A);
            r.base = 30;
            r.trust = 50;
            note("set up " + ALL + "; the AI thinks well of the player (30)");
            stage = Stage.ASK;
            wait = WAIT;
        }

        private void ask(final NationsService svc)
        {
            check(Promises.settings.promises() && DiplomacyRules.settings.grievances(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day = state.day;
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            // The player asks the AI on the leader page.
            PageSnapshot snap = page(svc, state, "");
            check(has(snap, ".promises_none") && hasAction(snap, "ask_border") && has(snap, ".promise_rule"),
                "the leader page before asking: " + keys(snap));
            snap = page(svc, state, "ask_border");
            check(key(snap.status()).equals(Promises.Verdict.OK.key()), "the page's answer: " + key(snap.status()));
            final Promise border = find(rec, A, P, Promises.Kind.BORDER);
            check(border != null && border.running() && border.until == day + 60, "the AI's border promise: " + border);
            check(has(page(svc, state, ""), ".promise_them"), "the page does not show the AI's promise");
            if (Pressure.owners == null)
            {
                check(Promises.forbids(state, A, level.dimension().location().toString(), X + 100, Z), "AI founding is not kept off the border");
                note("the AI promised; AI founding skips land 100 blocks from the player's town");
            }
            else
            {
                note("the AI promised; territory runs, so the border test is left to the unit tests");
            }
            // The AI asks the player; the player promises on the page.
            check(Promises.ask(state, content, Promises.Kind.MISSIONARIES, A, P, null, day, DiplomacyService.ledgerCap()) == Promises.Verdict.PENDING,
                "the AI's request to the player was not pending");
            snap = page(svc, state, "");
            check(has(snap, ".promise_asked_you") && hasAction(snap, "promise_yes") && hasAction(snap, "promise_no"),
                "the request on the player's page: " + keys(snap));
            snap = page(svc, state, "promise_yes");
            check(key(snap.status()).endsWith(".promised_you"), "the page's answer to Promise: " + key(snap.status()));
            final Promise mine = find(rec, P, A, Promises.Kind.MISSIONARIES);
            check(mine != null && mine.running() && rec.requests.stream().noneMatch(q -> P.equals(q.promiser)), "the player's promise: " + mine);
            check(has(page(svc, state, ""), ".promise_you"), "the page does not show the player's promise");
            reliabilityBefore = Reliability.of(state, P);
            note("the AI asked; the player promised on the page (Reliability " + reliabilityBefore + ")");
            stage = Stage.BREAK;
            wait = WAIT;
        }

        private void breakIt(final NationsService svc)
        {
            final WorldState state = svc.state();
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            final ReligionRecord.Mission m = new ReligionRecord.Mission();
            m.id = MISSION;
            m.tradition = svc.content().traditions.keySet().stream().sorted().findFirst().orElse(null);
            m.faction = P;
            m.from = P + "_s";
            m.target = A + "_s";
            m.start = state.day;
            m.end = state.day + 30;
            state.religion.missions.add(m);
            final long d1 = Math.max(rec.day + 1, OverhaulClock.day() + 1);
            final DiplomacyDay.Result r = DiplomacyService.run(svc, d1);
            check(r.steps() >= 1 && r.promises().broken() >= 1, "the day did not break the promise: " + r.promises());
            final Promise mine = find(rec, P, A, Promises.Kind.MISSIONARIES);
            check(mine != null && Promise.BROKEN.equals(mine.state), "the player's promise: " + (mine == null ? null : mine.state));
            final double after = Reliability.of(state, P);
            check(Math.abs(after - (reliabilityBefore - Reliability.BROKEN_PROMISE)) <= 0.15 * r.steps() + 1e-6,
                "Reliability " + reliabilityBefore + " -> " + after);
            check(Grievances.value(state, A, P) > 0, "the AI holds no grievance");
            check(Wars.grievances(state, A, P, state.day).stream().anyMatch(g -> Promises.CASUS_BELLI.equals(g.casusBelli)),
                "the AI holds no casus belli broken_promise");
            check(SEEN.contains("broken:" + P + ":" + A + ":missionaries"), "no PromiseBrokenEvent: " + SEEN);
            final Promise border = find(rec, A, P, Promises.Kind.BORDER);
            check(border != null && border.running(), "the AI's own promise ended: " + (border == null ? null : border.state));
            note("a mission sent anyway: broken on day " + d1 + ", Reliability " + reliabilityBefore + " -> " + after + ", grievance "
                + Grievances.value(state, A, P) + ", casus belli broken_promise, the event posted; the AI's promise still runs");
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
            final Promise b = find(back.overhaul.diplomacy, A, P, Promises.Kind.BORDER);
            final Promise q = find(back.overhaul.diplomacy, P, A, Promises.Kind.MISSIONARIES);
            check(b != null && b.running() && b.until == border.until && q != null && Promise.BROKEN.equals(q.state),
                "the reloaded copy differs: " + b + ", " + q);
            note("saved and reloaded: both promises kept");
            stage = Stage.DONE;
        }

        private static Promise find(final DiplomacyRecord rec, final String promiser, final String asker, final Promises.Kind kind)
        {
            for (final Promise p : rec.promises)
            {
                if (promiser.equals(p.promiser) && asker.equals(p.asker) && kind.id().equals(p.kind))
                {
                    return p;
                }
            }
            return null;
        }

        private PageSnapshot page(final NationsService svc, final WorldState state, final String action)
        {
            final LinkId link = new LinkId(Chapter.DIPLOMACY, "leader", A);
            final LedgerApi.PageDef page = LedgerApi.page(link);
            check(page != null, "the leader page is not registered");
            return page.provider().build(new LedgerContext(null, UUID, svc, state, state.nation(P), state.day, link, action));
        }

        private static boolean has(final PageSnapshot snap, final String suffix)
        {
            for (final LedgerBlock b : snap.blocks())
            {
                if (key(b.text()).endsWith(suffix))
                {
                    return true;
                }
            }
            return false;
        }

        private static boolean hasAction(final PageSnapshot snap, final String action)
        {
            for (final LedgerBlock b : snap.blocks())
            {
                if (action.equals(b.action()))
                {
                    return true;
                }
            }
            return false;
        }

        private static List<String> keys(final PageSnapshot snap)
        {
            final List<String> out = new ArrayList<>();
            for (final LedgerBlock b : snap.blocks())
            {
                out.add(key(b.text()));
            }
            return out;
        }

        private static String key(final Component c)
        {
            return c != null && c.getContents() instanceof TranslatableContents t ? t.getKey() : String.valueOf(c);
        }

        private void faction(final WorldState state, final Content content, final String id, final int x)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 11L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.population = 8;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.settlements.put(s.id, s);
            state.nations.put(id, n);
        }

        private void cleanUp(final NationsService svc)
        {
            DiplomacyService.testSettings = null;
            DiplomacyService.testPromises = null;
            final WorldState state = svc.state();
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            rec.promises.removeIf(p -> ALL.contains(p.asker) || ALL.contains(p.promiser));
            rec.requests.removeIf(p -> ALL.contains(p.asker) || ALL.contains(p.promiser));
            rec.asked.clear();
            rec.asked.putAll(asked);
            rec.reliability.keySet().removeIf(id -> !rated.contains(id));
            rec.grievances.values().removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            rec.denouncements.values().removeIf(d -> ALL.contains(d.from) || ALL.contains(d.to));
            rec.drainAdded();
            rec.drainNews();
            rec.drainPromiseNews();
            rec.drainBroken();
            rec.day = recDay;
            state.grievances.removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            state.religion.missions.removeIf(m -> MISSION.equals(m.id));
            for (final String id : ALL)
            {
                state.nations.remove(id);
                state.settlements.remove(id + "_s");
                state.ledgers.remove(id);
                state.capitals.remove(id);
                state.religion.states.remove(id);
                state.religion.towns.remove(id + "_s");
            }
            state.relations.values().removeIf(r -> ALL.contains(r.a) || ALL.contains(r.b));
            state.treaties.removeIf(t -> ALL.contains(t.a) || ALL.contains(t.b));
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

    /** Spec 10 Phase 5 part 2b: an AI promises at once, a player promises on the leader page, and a broken promise costs. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "colonynations_opromise")
    public static void aBrokenPromiseCostsReliabilityAndGivesACasusBelli(final GameTestHelper helper)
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
                throw new GameTestAssertException("promise test at stage " + sc.stage);
            }
        });
    }
}
