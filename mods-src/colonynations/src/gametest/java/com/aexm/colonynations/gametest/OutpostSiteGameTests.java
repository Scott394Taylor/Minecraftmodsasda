package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostSites;
import com.aexm.colonynations.core.TerritoryService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.SiteSearch;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.TerritoryEngine;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Outposts Phase 4 part 2 in-game test (design 11, 11.6, D-O82): an AI faction's site search on the real server.
 * <ol>
 *   <li>Setup: an AI faction with one simulated capital (30 people, wood, stone, food, 500 emeralds), the territory
 *       engine run to idle, then the terrain cache around the capital overwritten with forest of gently varying height
 *       (the GameTest world is superflat, where every site scores about 0.24, R-O52); the capital's wood need is 0.8.</li>
 *   <li>{@code OutpostSites.searchNow} without founding: the ring's points are scored and the best reaches 0.40.</li>
 *   <li>The search is queued as a council day queues it ({@code queueForTest}, no roll) and runs in the server tick's
 *       slices of {@code outposts.siteSearchMicros}: it founds a resource outpost (wood) through
 *       {@code OutpostService.found}, whose first hut is a lumberjack. The founding has a tick of its own after the search
 *       (R-O61). This is done {@link #RUNS} times: after each run the outpost is taken back ({@code Outposts.unfound}) and
 *       the capital's people and stores are put back, so every run searches and founds the same way.</li>
 *   <li>Time limits: the median over the runs of the worst tick spent searching must stay under 2 ms on the reference
 *       runner, and the median founding tick under 10 ms (both stretched by {@link RunnerSpeed}); every run is logged.
 *       A single wall-clock maximum failed on shared GitHub runners without any change to the code (a 59 ms search tick
 *       against a usual 0.2 to 0.4 ms; founding ticks of 12.5 and 21.4 ms, the first founding in the JVM, against a usual
 *       1 to 2.5 ms). A pause of the runner or the JVM hits one run; a search that is not sliced, or a founding that got
 *       slower, shows in every run, so the median still catches it.</li>
 * </ol>
 * Everything added is removed again and the id counter restored. Lines starting with {@code [colonynations-test] sites}
 * in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostSiteGameTests
{
    private static final int X = 360_000;
    private static final int Z = 100_000;
    private static final String AI = "cns_sites";
    private static final String CAPITAL = AI + "_s";
    /** Chunks around the capital given test terrain: the ring's 30 plus the 7 x 7 window and the defensibility ring. */
    private static final int AREA = 36;
    /** Sliced searches with a founding, judged by their medians (odd, so the median is one run's value). */
    static final int RUNS = 5;
    /** The capital's people and stores, put back after every run. */
    private static final int CAPITAL_PEOPLE = 30;
    private static final double CAPITAL_FOOD = 500;
    private static final double CAPITAL_WOOD = 200;
    private static final double CAPITAL_STONE = 200;

    private OutpostSiteGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        QUEUED,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final String dim;
        Stage stage = Stage.SETUP;
        String failure;
        long nextId = -1;
        int waited;
        OutpostSites.Report before;
        /** Finished sliced runs and each run's worst search tick and founding tick, nanoseconds. */
        int runs;
        final List<Long> searchTicks = new ArrayList<>();
        final List<Long> foundTicks = new ArrayList<>();

        Scenario(final ServerLevel level)
        {
            this.level = level;
            this.dim = level.dimension().location().toString();
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] sites: {}", line);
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
                if (stage == Stage.SETUP)
                {
                    setUp(svc);
                    stage = Stage.QUEUED;
                }
                else
                {
                    waitForTheSlicedSearch(svc);
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] sites threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private void setUp(final NationsService svc)
        {
            check(Outposts.settings.enabled(), "outposts are switched off");
            check(NationsConfig.territory(), "the territory module is off (D-O87)");
            check(NationsConfig.OUTPOST_AI_FOUNDING.get(), "outposts.aiFounding is off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            final Nation ai = ai(state, svc.content());
            // Enough for every run's founding (each pays its cost; the gate wants 1.5 x the cost of the nearest site).
            Treasury.income(state, ai, 500L * RUNS, state.day, Category.OTHER);
            svc.territory().refreshNow();
            final TerritoryService.Dim d = svc.territory().dim(dim);
            check(d != null && d.engine != null, "no territory engine for " + dim);
            check(svc.territory().runNow(dim, 4000), "the territory engine did not reach idle in 4 s");
            terrain(d.engine);

            // 2. The whole search at once, without founding.
            final OutpostSites.Report r = OutpostSites.searchNow(svc, AI, false);
            check(r != null, "no report: the faction did not look (" + (OutpostSites.last(AI) == null ? "none" : OutpostSites.last(AI).outcome()) + ")");
            check(r.points() > 100, "only " + r.points() + " ring points");
            check(r.scored() > 0, "no site scored (are the ring's chunks sampled?)");
            check(!r.best().isEmpty(), "no best site");
            final SiteSearch.Candidate top = r.best().get(0);
            note(String.format(Locale.ROOT, "search: %d points, %d scored in %.2f ms; best chunk %d %d score %.3f (R %.3f L %.3f B %.3f D %.3f) %s %s",
                r.points(), r.scored(), r.nanos() / 1e6, top.chunkX(), top.chunkZ(), top.result().score(), top.terms().r(), top.terms().l(),
                top.terms().b(), top.terms().d(), top.result().purpose(), top.terms().resource()));
            check(top.result().score() >= svc.content().outpostRules().sites.minScore, "best score " + top.result().score() + " is under minScore");
            check("wood".equals(top.terms().resource()), "best site's resource " + top.terms().resource() + ", expected wood (all forest)");
            check(Outposts.outposts(state, ai).isEmpty(), "an outpost was founded without act");

            // 3. Queued as a council day queues it; the server tick runs it in slices.
            before = OutpostSites.last(AI);
            OutpostSites.queueForTest(AI);
        }

        private void waitForTheSlicedSearch(final NationsService svc)
        {
            final OutpostSites.Report r = OutpostSites.last(AI);
            if (r == null || r == before)
            {
                check(++waited < 300, "the queued search (run " + (runs + 1) + ") did not finish in 300 ticks");
                return;
            }
            final WorldState state = svc.state();
            final Nation ai = state.nation(AI);
            final long searchTick = OutpostSites.worstTickNanos();
            final long foundTick = OutpostSites.worstFoundNanos();
            runs++;
            note(String.format(Locale.ROOT, "sliced search run %d of %d: outcome %s after %d ticks, %.2f ms in all, worst search tick %.3f ms (budget %d us), "
                + "founding tick %.3f ms", runs, RUNS, r.outcome(), waited, r.nanos() / 1e6, searchTick / 1e6, NationsConfig.OUTPOST_SITE_MICROS.get(),
                foundTick / 1e6));
            check("founded".equals(r.outcome()), "run " + runs + ": outcome " + r.outcome() + ", expected founded");
            final List<Settlement> held = Outposts.outposts(state, ai);
            check(held.size() == 1, "run " + runs + ": " + held.size() + " outposts, expected 1");
            final Settlement o = held.get(0);
            check(o.id.equals(r.founded()), "run " + runs + ": report names " + r.founded() + ", the faction holds " + o.id);
            final OutpostRecord rec = state.outposts.get(o.id);
            check(rec != null && "resource".equals(rec.purpose) && "wood".equals(rec.resource), "record purpose " + (rec == null ? null : rec.purpose)
                + " resource " + (rec == null ? null : rec.resource) + ", expected resource / wood");
            check(CAPITAL.equals(rec.parent), "parent " + rec.parent);
            final String first = Outposts.firstHut(state, svc.content(), o, ai.government);
            check("lumberjack".equals(first), "first hut " + first + ", expected lumberjack");
            check(foundTick > 0, "run " + runs + ": no founding tick was measured");
            note("outpost " + o.name + " at " + o.x + " " + o.z + ", first hut " + first);
            searchTicks.add(searchTick);
            foundTicks.add(foundTick);

            // Take the outpost back and put the capital as it was, so the next run searches and founds the same way.
            Outposts.unfound(state, ai, o);
            final Settlement capital = state.settlement(CAPITAL);
            capital.population = CAPITAL_PEOPLE;
            capital.setStock(Resource.FOOD, CAPITAL_FOOD);
            capital.setStock(Resource.WOOD, CAPITAL_WOOD);
            capital.setStock(Resource.STONE, CAPITAL_STONE);
            if (runs < RUNS)
            {
                waited = 0;
                before = OutpostSites.last(AI);
                OutpostSites.queueForTest(AI);
                return;
            }

            final double speed = RunnerSpeed.micros();
            note(RunnerSpeed.describe(speed));
            final long searchMedian = median(searchTicks);
            final long foundMedian = median(foundTicks);
            note(String.format(Locale.ROOT, "worst search ticks %s ms, median %.3f ms; founding ticks %s ms, median %.3f ms", millis(searchTicks),
                searchMedian / 1e6, millis(foundTicks), foundMedian / 1e6));
            final double limit = 2_000_000L * RunnerSpeed.factor(speed);
            check(searchMedian < limit, String.format(Locale.ROOT, "median worst search tick %.3f ms is over %.3f ms (runs %s ms)",
                searchMedian / 1e6, limit / 1e6, millis(searchTicks)));
            // R-O61: the founding (design 3.1's check, the path cost, the new settlement) is one step on a tick of its own, once
            // per council day at most; held to 10 ms on the reference runner (a fifth of a 50 ms tick; a game choice).
            final double foundLimit = 10_000_000L * RunnerSpeed.factor(speed);
            check(foundMedian < foundLimit, String.format(Locale.ROOT, "median founding tick %.3f ms is over %.3f ms (runs %s ms)",
                foundMedian / 1e6, foundLimit / 1e6, millis(foundTicks)));
            stage = Stage.DONE;
            note("PASSED");
        }

        static long median(final List<Long> values)
        {
            final List<Long> sorted = new ArrayList<>(values);
            sorted.sort(Long::compare);
            return sorted.get(sorted.size() / 2);
        }

        static String millis(final List<Long> values)
        {
            final List<String> out = new ArrayList<>();
            for (final long v : values)
            {
                out.add(String.format(Locale.ROOT, "%.3f", v / 1e6));
            }
            return out.toString();
        }

        /** Forest everywhere around the capital, heights 64 + up to 3 (a test stand-in for real land, stored as real). */
        private void terrain(final TerritoryEngine e)
        {
            final int forest = e.rules().classify(Set.of("c:is_forest"), 66, 66);
            final int cx = X >> 4;
            final int cz = Z >> 4;
            for (int dz = -AREA; dz <= AREA; dz++)
            {
                for (int dx = -AREA; dx <= AREA; dx++)
                {
                    final int h = 66 + (int) Math.round(3 * Math.sin((cx + dx) / 5.0) * Math.cos((cz + dz) / 7.0));
                    e.terrain.put(cx + dx, cz + dz, forest, h, true);
                }
            }
        }

        private Nation ai(final WorldState state, final Content content)
        {
            final Nation n = new Nation();
            n.id = AI;
            n.name = "Site Test Realm";
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 17L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = CAPITAL;
            s.nation = AI;
            s.name = "Site Test Hall";
            s.dimension = dim;
            s.x = X;
            s.z = Z;
            s.population = CAPITAL_PEOPLE;
            s.state = SettlementState.ABSTRACT;
            s.setStock(Resource.FOOD, CAPITAL_FOOD);
            s.setStock(Resource.WOOD, CAPITAL_WOOD);
            s.setStock(Resource.STONE, CAPITAL_STONE);
            // The town needs wood (WorldSim writes lastNeed at dawn; the test runs within one day). With need 0 the forest's
            // R is only 0.5 and the best site scored 0.390 in the first CI run.
            s.lastNeed.put(Resource.WOOD.id(), 0.8);
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(n.id, n);
            state.settlements.put(s.id, s);
            return n;
        }

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
            state.settlements.values().removeIf(x -> AI.equals(x.nation));
            state.outposts.keySet().removeIf(id -> !state.settlements.containsKey(id));
            state.wars.removeIf(w -> AI.equals(w.attacker) || AI.equals(w.defender));
            state.nations.remove(AI);
            state.relations.values().removeIf(r -> AI.equals(r.a) || AI.equals(r.b));
            state.treaties.removeIf(t -> AI.equals(t.a) || AI.equals(t.b));
            state.ledgers.remove(AI);
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.territory().refreshNow();
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    /** Design 11 and 11.6 on the real server: the search scores the ring, runs in tick slices and founds the best site. */
    @GameTest(template = "empty", timeoutTicks = 1600, batch = "colonynations_outpostsite")
    public static void anAiFactionFindsAndFoundsAnOutpostSite(final GameTestHelper helper)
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
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
