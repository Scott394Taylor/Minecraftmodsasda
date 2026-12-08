package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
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
import com.aexm.colonynations.overhaul.order.MinorEnvoys;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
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
 * Spec 10 Phase 6 part 2 on a real server (docs/overhaul/design.md 9.3 and 9.6; roadmap row 6): "the suzerain needs at
 * least 3 envoys and the most envoys". Envoys are off on the GameTest server (system property
 * {@code colonynations.overhaul.diplomacyRules=false}); this test turns them on through
 * {@link com.aexm.colonynations.overhaul.server.DiplomacyService#testEnvoys} and off again. A player's faction "cnev_p",
 * an AI faction "cnev_a" and a minor faction "cnev_m" (a world minor of 12 people).
 * <ol>
 *   <li>The Realm Ledger's leader page of the minor faction shows the envoy rows and "Send envoy".</li>
 *   <li>Two envoys of the player through the page: no suzerain (fewer than 3).</li>
 *   <li>Three of the AI: the AI is suzerain (the most, and 3).</li>
 *   <li>The player's third: a tie, the AI keeps it. The fourth: the player is suzerain.</li>
 *   <li>"Levy guards" on the page: 4 guards, 32 emeralds owed as a due; the envoys survive a save.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] envoys} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulEnvoyGameTests
{
    private static final int X = 950_000;
    private static final int Z = 60_000;
    private static final String P = "cnev_p";
    private static final String A = "cnev_a";
    private static final String M = "cnev_m";
    private static final List<String> ALL = List.of(P, A, M);
    private static final String UUID = "00000000-0000-4000-8000-0000000e0e01";
    private static final int WAIT = 3;

    private OverhaulEnvoyGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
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

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] envoys: {}", line);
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
                    case RUN -> envoys(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] envoys threw", e);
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
            com.aexm.colonynations.overhaul.server.DiplomacyService.testEnvoys = new MinorEnvoys.Settings(true, false, true);
            faction(state, content, P, X);
            faction(state, content, A, X + 600);
            faction(state, content, M, X + 300);
            final Nation p = state.nation(P);
            p.kind = NationKind.PLAYER;
            p.ownerUuid = UUID;
            p.goal = null;
            final Nation m = state.nation(M);
            m.minor = true;
            // Phase 6 part 3: a merchant republic (data minor_factions/): 8 emeralds at 3 envoys, 10 % lower prices at 6 or as suzerain
            m.government = "merchant_republic";
            final MinorRecord rec = new MinorRecord(M, M + "_s", null, 0);
            rec.origin = MinorRecord.WORLD;
            state.overhaul.minors.put(M, rec);
            state.relationOrCreate(P, M);
            state.relationOrCreate(A, M);
            state.overhaul.envoyTokens.put(P, 4);
            state.overhaul.envoyTokens.put(A, 3);
            note("set up " + ALL + "; tokens: player 4, AI 3");
            stage = Stage.RUN;
            wait = WAIT;
        }

        private void envoys(final NationsService svc)
        {
            check(MinorEnvoys.settings.enabled(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final MinorRecord rec = state.overhaul.minors.get(M);
            PageSnapshot page = page(svc, state, "");
            check(has(page, ".envoys_head") && hasAction(page, "envoy_send"), "the leader page: " + keys(page) + " actions " + actions(page));
            for (int i = 0; i < 2; i++)
            {
                page = page(svc, state, "envoy_send");
                check(key(page.status()).endsWith(".envoy_sent"), "send " + (i + 1) + ": " + key(page.status()));
            }
            check(MinorEnvoys.envoys(rec, P) == 2 && rec.suzerain == null, "two envoys made a suzerain: " + rec.suzerain);
            note("2 player envoys: no suzerain (fewer than 3)");
            for (int i = 0; i < 3; i++)
            {
                check(MinorEnvoys.send(state, A, M, state.day) == MinorEnvoys.Verdict.OK, "the AI's envoy " + (i + 1));
            }
            check(A.equals(rec.suzerain), "3 AI envoys against 2: suzerain " + rec.suzerain);
            note("3 AI envoys against 2: the AI is suzerain");
            page(svc, state, "envoy_send");
            check(MinorEnvoys.envoys(rec, P) == 3 && A.equals(rec.suzerain), "a tie at 3 moved the suzerainty: " + rec.suzerain);
            note("3 against 3: the AI keeps it");
            page(svc, state, "envoy_send");
            check(MinorEnvoys.envoys(rec, P) == 4 && P.equals(rec.suzerain), "4 against 3: suzerain " + rec.suzerain);
            check(MinorEnvoys.tokens(state, P) == 0, "tokens left " + MinorEnvoys.tokens(state, P));
            note("4 against 3: the player is suzerain");
            page = page(svc, state, "");
            check(hasAction(page, "envoy_levy") && has(page, ".suzerain"), "no levy offer for the suzerain: " + keys(page) + " " + actions(page));
            // Phase 6 part 3 (design 9.7): the suzerain's bonuses on the page, at the market and for its resource
            check(has(page, ".envoy_offers") && has(page, ".envoy_yours"), "no envoy bonus rows: " + keys(page));
            final double f = MinorEnvoys.tradeFactor(state, svc.content(), P, M);
            check(f < 0.9 && f > 0.8, "the suzerain's price factor " + f);
            check("goods".equals(MinorEnvoys.ownResource(state, svc.content(), P, M)), "the suzerain's resource");
            note("suzerain bonuses: prices x " + f + ", goods at the town's own price, rows on the page");
            page = page(svc, state, "envoy_levy");
            check(key(page.status()).endsWith(".levied") && rec.levyGuards == 4 && P.equals(rec.levyBy), "the levy: " + key(page.status())
                + " guards " + rec.levyGuards);
            double owed = 0;
            for (final com.aexm.colonynations.economy.treasury.Due d : state.economy.dues)
            {
                if (P.equals(d.faction))
                {
                    owed += d.amount;
                }
            }
            check(Math.abs(owed - 32) < 1e-6, "owed " + owed);
            check(MinorEnvoys.levyStrength(state, svc.content(), P, state.day) > 0, "the levy adds no strength");
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
            final MinorRecord b = back.overhaul.minors.get(M);
            check(b != null && MinorEnvoys.envoys(b, P) == 4 && MinorEnvoys.envoys(b, A) == 3 && P.equals(b.suzerain) && b.levyGuards == 4,
                "the reloaded minor record differs");
            note("levied 4 guards for 32 emeralds (a due); envoys, suzerain and levy survive a save");
            stage = Stage.DONE;
        }

        private PageSnapshot page(final NationsService svc, final WorldState state, final String action)
        {
            final LinkId link = new LinkId(Chapter.DIPLOMACY, "leader", M);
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
            s.population = 12;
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
            com.aexm.colonynations.overhaul.server.DiplomacyService.testEnvoys = null;
            final WorldState state = svc.state();
            state.overhaul.minors.remove(M);
            state.overhaul.envoyTokens.keySet().removeAll(ALL);
            if (state.economy != null)
            {
                state.economy.dues.removeIf(d -> ALL.contains(d.faction));
                state.economy.books.keySet().removeAll(ALL);
            }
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

    /** Spec 10 Phase 6 part 2: the suzerain needs at least 3 envoys and the most envoys; it may levy the guards. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_oenvoy")
    public static void theSuzerainNeedsAtLeastThreeEnvoysAndTheMostEnvoys(final GameTestHelper helper)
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
                throw new GameTestAssertException("envoy test at stage " + sc.stage);
            }
        });
    }
}
