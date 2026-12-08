package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.CaptureOptionDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.overhaul.diplomacy.GrievanceScore;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spec 10 Phase 7 part 2 on a real server (docs/overhaul/design.md 12 and 12.1; spec 10 tests "raze is refused against
 * player colonies by default" and "raze follows razeOutcome"). Capture choices are off on the GameTest server (system
 * property {@code colonynations.overhaul.diplomacyRules=false}); each test turns them on through
 * {@link DiplomacyService#testCapture} and off again.
 * <ul>
 *   <li><b>Player colonies</b>: an AI faction with a grievance of 100 against a player's faction (raze its top weight)
 *       is refused Raze on the player's colony ("player") and picks another choice; with {@code razePlayerColonies} on
 *       Raze is offered.</li>
 *   <li><b>razeOutcome</b>: casualties (the default) leaves a ruin with nobody; refugees sends the 40 people to the
 *       owner's other town (60 people, 10 chunks) and a neutral town (20 people, 40 chunks): 35 and 5, design 12's worked
 *       example.</li>
 * </ul>
 * Everything added is removed again. Lines starting {@code [colonynations-test] capture} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulCaptureGameTests
{
    private static final int X = 980_000;
    private static final int Z = 60_000;
    private static final int WAIT = 3;
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE = new java.util.concurrent.atomic.AtomicInteger();

    private OverhaulCaptureGameTests()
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
        final boolean player;
        final String a;
        final String d;
        final String n;
        final List<String> all;
        final int x;
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;

        Scenario(final ServerLevel level, final boolean player)
        {
            this.level = level;
            this.player = player;
            this.a = player ? "cncp_a" : "cncr2_a";
            this.d = player ? "cncp_d" : "cncr2_d";
            this.n = player ? "cncp_n" : "cncr2_n";
            this.all = List.of(a, d, n);
            this.x = player ? X : X + 5000;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] capture: {}", line);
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
                    case RUN -> {
                        if (player)
                        {
                            playerColony(svc);
                        }
                        else
                        {
                            outcome(svc);
                        }
                    }
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note((player ? "player colonies" : "razeOutcome") + " PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] capture threw", e);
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
            ACTIVE.incrementAndGet();
            DiplomacyService.testCapture = Captures.Settings.defaults();
            faction(state, content, a, x - 3000, 1);
            final Nation nd = faction(state, content, d, x, 2);
            faction(state, content, n, x + 640, 1);
            final Settlement town = state.settlement(nd.settlements.get(0));
            final Settlement other = state.settlement(nd.settlements.get(1));
            town.population = 40;
            other.population = 60;
            other.x = town.x + 160;
            state.settlement(state.nation(n).capital).population = 20;
            if (player)
            {
                nd.kind = NationKind.PLAYER;
                nd.ownerUuid = "00000000-0000-4000-8000-0000000c0c02";
                town.playerOwned = true;
                town.ownerUuid = nd.ownerUuid;
            }
            note("set up " + all);
            stage = Stage.RUN;
            wait = WAIT;
        }

        private void playerColony(final NationsService svc)
        {
            check(Captures.settings.enabled(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final Nation na = state.nation(a);
            final Nation nd = state.nation(d);
            final Settlement town = state.settlement(nd.settlements.get(0));
            final GrievanceScore g = new GrievanceScore(a, d);
            g.value = 100;
            state.overhaul.diplomacy.grievances.put(Grievances.key(a, d), g);
            final CaptureOptionDef raze = content.captureOptions.get("raze");
            check(raze != null, "no raze option in the data");
            final String why = Captures.refusal(state, content, na, nd, town, raze);
            check("player".equals(why), "raze on a player's colony: " + why);
            final CaptureOptionDef pick = Captures.choose(state, content, na, nd, town);
            check(pick != null && !"raze".equals(pick.id), "the AI picked " + (pick == null ? "nothing" : pick.id));
            note("raze refused on the player's colony; the AI picks " + pick.id + " instead (raze weight "
                + Captures.weight(state, na, nd, town, raze) + ")");
            DiplomacyService.testCapture = new Captures.Settings(true, Captures.RazeOutcome.CASUALTIES, true);
            Captures.settings = DiplomacyService.testCapture;
            check(Captures.refusal(state, content, na, nd, town, raze) == null, "razePlayerColonies on: still refused");
            note("with razePlayerColonies on, raze is offered");
            stage = Stage.DONE;
        }

        private void outcome(final NationsService svc)
        {
            check(Captures.settings.enabled(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final Nation na = state.nation(a);
            final Nation nd = state.nation(d);
            final Wars.Declaration dec = Wars.declare(state, content, na, nd, null, "tribute", state.day, Wars.Settings.defaults(), (k, p, q) -> true);
            check(dec.refused() == null, "no war: " + dec.refused());
            final War w = dec.war();
            final CaptureOptionDef raze = content.captureOptions.get("raze");
            // Casualties: the second town (60 people) is razed and nobody survives.
            final Settlement other = state.settlement(nd.settlements.get(1));
            w.occupied.add(other.id);
            Captures.Result r = Captures.apply(state, content, w, na, nd, other, raze, state.day);
            check(r.ruined() && other.state == SettlementState.RUIN && other.population == 0 && r.killed() == 60 && r.refugees().isEmpty(),
                "casualties: " + r);
            note("razeOutcome casualties: 60 killed, a ruin");
            // Refugees: restore the second town and raze the first.
            other.state = SettlementState.ABSTRACT;
            other.population = 60;
            Captures.settings = new Captures.Settings(true, Captures.RazeOutcome.REFUGEES, false);
            DiplomacyService.testCapture = Captures.settings;
            final Settlement town = state.settlement(nd.settlements.get(0));
            final Settlement neutral = state.settlement(state.nation(n).capital);
            r = Captures.apply(state, content, w, na, nd, town, raze, state.day);
            check(r.refugees().equals(Map.of(other.id, 35, neutral.id, 5)) && other.population == 95 && neutral.population == 25
                && town.population == 0 && r.killed() == 0, "refugees: " + r.refugees() + ", " + other.population + " / " + neutral.population);
            note("razeOutcome refugees: 35 and 5 (design 12's worked example)");
            stage = Stage.DONE;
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
            Governments.setUp(nn, content, c, "temperate", content.nameLists.get(c.names), 17L, state.day, true);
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
            if (nextId >= 0 && ACTIVE.decrementAndGet() <= 0)
            {
                DiplomacyService.testCapture = null;
            }
            final WorldState state = svc.state();
            state.wars.removeIf(w -> all.contains(w.attacker) || all.contains(w.defender));
            state.grievances.removeIf(g -> all.contains(g.holder) || all.contains(g.target));
            state.overhaul.diplomacy.grievances.values().removeIf(g -> all.contains(g.holder) || all.contains(g.target));
            state.overhaul.diplomacy.crises.removeIf(c -> all.contains(c.target));
            state.overhaul.diplomacy.crisisNews.clear();
            for (final String id : all)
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
            state.relations.values().removeIf(r -> all.contains(r.a) || all.contains(r.b));
            for (final Nation other : state.nations.values())
            {
                other.knownBy.removeAll(all);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    private static void run(final GameTestHelper helper, final boolean player)
    {
        final Scenario sc = new Scenario(helper.getLevel(), player);
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("capture test at stage " + sc.stage);
            }
        });
    }

    /** Spec 10 test: raze is refused against player colonies by default. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ocapture")
    public static void razeIsRefusedAgainstPlayerColoniesByDefault(final GameTestHelper helper)
    {
        run(helper, true);
    }

    /** Spec 10 test: raze follows razeOutcome (casualties by default, refugees when set). */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ocapture")
    public static void razeFollowsRazeOutcome(final GameTestHelper helper)
    {
        run(helper, false);
    }
}
