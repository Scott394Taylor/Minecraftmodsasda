package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CrisisStartedEvent;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.diplomacy.Crises;
import com.aexm.colonynations.overhaul.diplomacy.Crisis;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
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
import java.util.List;

/**
 * Spec 10 Phase 6 part 4 on a real server (docs/overhaul/design.md 10.3): a Coalition Crisis reaches the world and the
 * player can join it from the Realm Ledger. Crises are off on the GameTest server (system property
 * {@code colonynations.overhaul.diplomacyRules=false}); this test turns them on through
 * {@link com.aexm.colonynations.overhaul.server.DiplomacyService#testCrises} and off again. A player's faction "cncr_p",
 * an AI target "cncr_t" and an AI victim "cncr_v".
 * <ol>
 *   <li>A crisis started against the target: the server posts {@link CrisisStartedEvent} and drains the news.</li>
 *   <li>The player's own leader page links the crises page; the crises page shows the crisis and "Join coalition".</li>
 *   <li>Pressing it: the player is in the coalition, the page says so, and a second choice is refused.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] crises} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulCrisisGameTests
{
    private static final int X = 960_000;
    private static final int Z = 60_000;
    private static final String P = "cncr_p";
    private static final String T = "cncr_t";
    private static final String V = "cncr_v";
    private static final List<String> ALL = List.of(P, T, V);
    private static final String UUID = "00000000-0000-4000-8000-0000000c0c01";
    private static final int WAIT = 3;
    private static volatile int started;
    private static volatile boolean listening;

    private OverhaulCrisisGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        START,
        RUN,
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
        String crisis;
        int startedBefore;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] crises: {}", line);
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
                    case START -> start(svc);
                    case RUN -> join(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] crises threw", e);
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
            if (!listening)
            {
                listening = true;
                NeoForge.EVENT_BUS.addListener((CrisisStartedEvent e) -> {
                    if (T.equals(e.targetId()))
                    {
                        started++;
                    }
                });
            }
            startedBefore = started;
            com.aexm.colonynations.overhaul.server.DiplomacyService.testCrises = Crises.Settings.defaults();
            faction(state, content, P, X);
            faction(state, content, T, X + 600);
            faction(state, content, V, X + 300);
            final Nation p = state.nation(P);
            p.kind = NationKind.PLAYER;
            p.ownerUuid = UUID;
            p.goal = null;
            state.relationOrCreate(P, T);
            state.relationOrCreate(P, V);
            state.relationOrCreate(T, V);
            note("set up " + ALL);
            stage = Stage.START;
            wait = WAIT;
        }

        private void start(final NationsService svc)
        {
            check(Crises.settings.enabled(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Crisis c = Crises.start(state, svc.content(), "capital", T, V, V + "_s", state.day);
            check(c != null, "no crisis started (another running against the target, or the limit)");
            check(c.coalition.contains(V) && !c.coalition.contains(P), "coalition " + c.coalition);
            crisis = c.id;
            note("started " + c.id + " (" + c.type + ") against " + T + ", coalition " + c.coalition);
            stage = Stage.RUN;
            wait = WAIT;
        }

        private void join(final NationsService svc)
        {
            final WorldState state = svc.state();
            check(started > startedBefore, "no CrisisStartedEvent posted");
            check(state.overhaul.diplomacy.crisisNews.isEmpty(), "the crisis news were not drained");
            note("CrisisStartedEvent posted and news drained");
            final PageSnapshot leader = page(state, svc, "leader", P, "");
            check(has(leader, ".crises_link"), "no crises link on the own leader page: " + keys(leader));
            PageSnapshot page = page(state, svc, "crises", "", "");
            check(has(page, ".crises.head") && hasAction(page, "join_" + crisis), "the crises page: " + keys(page) + " actions " + actions(page));
            page = page(state, svc, "crises", "", "join_" + crisis);
            check(key(page.status()).endsWith(".verdict.ok"), "join: " + key(page.status()));
            final Crisis c = Crises.get(state, crisis);
            check(c.coalition.contains(P) && Crisis.COALITION.equals(c.side(P)), "the player is not in the coalition: " + c.coalition);
            check(has(page, ".crises.yours") && !hasAction(page, "join_" + crisis), "after joining: " + keys(page) + " " + actions(page));
            check(Crises.choose(state, P, crisis, Crisis.NONE, state.day) == Crises.Verdict.CHOSEN, "a second choice was taken");
            note("joined the coalition from the Ledger; a second choice is refused");
            stage = Stage.DONE;
        }

        private PageSnapshot page(final WorldState state, final NationsService svc, final String name, final String entity, final String action)
        {
            final LinkId link = new LinkId(Chapter.DIPLOMACY, name, entity);
            final LedgerApi.PageDef page = LedgerApi.page(link);
            check(page != null, "page " + name + " is not registered");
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

        private static List<String> actions(final PageSnapshot snap)
        {
            final List<String> out = new ArrayList<>();
            for (final LedgerBlock b : snap.blocks())
            {
                if (b.action() != null && !b.action().isEmpty())
                {
                    out.add(b.action());
                }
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
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.population = 20;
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
            com.aexm.colonynations.overhaul.server.DiplomacyService.testCrises = null;
            final WorldState state = svc.state();
            state.overhaul.diplomacy.crises.removeIf(c -> ALL.contains(c.target));
            state.overhaul.diplomacy.crisisWatch.removeIf(k -> k.contains("cncr_"));
            state.overhaul.diplomacy.crisisNews.clear();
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

    /** Spec 10 Phase 6 part 4: a crisis reaches the world and the player joins the coalition from the Ledger. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ocrisis")
    public static void aPlayerJoinsACoalitionCrisisFromTheLedger(final GameTestHelper helper)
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
                throw new GameTestAssertException("crisis test at stage " + sc.stage);
            }
        });
    }
}
