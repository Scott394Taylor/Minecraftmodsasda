package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.overhaul.siege.SiegeCamps;
import com.aexm.colonynations.overhaul.siege.SiegeRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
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

/**
 * Spec 10 Phase 7 part 1 on a real server (docs/overhaul/design.md 11.1 to 11.3; spec 10 tests "a harbor doubles the
 * siege timer unless blockaded" and "siege timers freeze while paused and resume exactly after save and reload"). Sieges
 * are off on the GameTest server (system property {@code colonynations.overhaul.diplomacyRules=false}); each test turns
 * them on through {@link DiplomacyService#testSieges} and off again. An AI besieger and an AI port town at war; the
 * siege days are counted on chosen Colony Nations days after today, so the server's own day never counts them twice.
 * <ul>
 *   <li><b>Harbour</b>: 20 people, 80 food (4 food days), no guards: T = 2 + 2 = 4, x 2 for the port = 8. Four days go
 *       by without a surrender; then the besieger gets ships (Seafaring) and a coastal town 200 blocks away: blockaded,
 *       T = 4 and the town surrenders on the fifth day.</li>
 *   <li><b>Save and reload</b>: two days counted; the same day again changes nothing (a paused game starts no new day:
 *       R-V12, game-time part); the save's JSON carries the camp; the next day on the copy and on the server gives the
 *       same days and works.</li>
 * </ul>
 * Everything added is removed again. Lines starting {@code [colonynations-test] sieges} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulSiegeGameTests
{
    private static final int X = 970_000;
    private static final int Z = 60_000;
    private static final int WAIT = 3;
    /** Scenarios running now: the test settings go back to the config only when the last one ends. */
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE = new java.util.concurrent.atomic.AtomicInteger();

    private OverhaulSiegeGameTests()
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
        final boolean harbour;
        final String a;
        final String d;
        final List<String> all;
        final int x;
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        String war;

        Scenario(final ServerLevel level, final boolean harbour)
        {
            this.level = level;
            this.harbour = harbour;
            this.a = harbour ? "cnsh_a" : "cnss_a";
            this.d = harbour ? "cnsh_d" : "cnss_d";
            this.all = List.of(a, d);
            this.x = harbour ? X : X + 4000;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] sieges: {}", line);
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
                        if (harbour)
                        {
                            harbour(svc);
                        }
                        else
                        {
                            reload(svc);
                        }
                    }
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note((harbour ? "harbour" : "reload") + " PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] sieges threw", e);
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
            DiplomacyService.testSieges = SiegeCamps.Settings.defaults();
            final Nation na = faction(state, content, a, x, 2);
            final Nation nd = faction(state, content, d, x + 3000, 1);
            final Settlement town = state.settlement(nd.capital);
            town.population = 20;
            town.setStock(Resource.FOOD, 80);
            if (harbour)
            {
                town.role = SiegeCamps.PORT_ROLE;
            }
            final Wars.Declaration dec = Wars.declare(state, content, na, nd, null, "tribute", state.day, Wars.Settings.defaults(), (k, p, q) -> true);
            check(dec.refused() == null && dec.war() != null, "no war: " + dec.refused());
            war = dec.war().id;
            note("set up " + all + ", war " + war);
            stage = Stage.RUN;
            wait = WAIT;
        }

        private War war(final WorldState state)
        {
            for (final War w : state.wars)
            {
                if (w.id.equals(war))
                {
                    return w;
                }
            }
            throw new IllegalStateException("the war " + war + " is gone");
        }

        /** Starts the camp the way an engagement does (works 0 of 4: not yet an assault). */
        private SiegeRecord camp(final NationsService svc, final long day)
        {
            check(SiegeCamps.settings.enabled(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Nation na = state.nation(a);
            final Nation nd = state.nation(d);
            final Settlement town = state.settlement(nd.capital);
            check(!SiegeCamps.assault(state, svc.content(), war(state), na, town, day), "an assault without works");
            final SiegeRecord r = SiegeCamps.get(state, town.id);
            check(r != null && a.equals(r.besieger) && d.equals(r.defender), "no camp: " + state.overhaul.sieges.keySet());
            check(Math.abs(r.base - 4.0) < 1e-9, "base timer " + r.base + ", not 4");
            return r;
        }

        private void harbour(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day0 = state.day + 1;
            final SiegeRecord r = camp(svc, day0);
            final War w = war(state);
            final Settlement town = state.settlement(r.settlement);
            check(SiegeCamps.harbour(town) && !SiegeCamps.blockaded(state, content, state.nation(a), town), "harbour / blockade inputs");
            check(Math.abs(SiegeCamps.timerToday(state, content, r) - 8.0) < 1e-9, "harbour timer " + SiegeCamps.timerToday(state, content, r));
            for (long day = day0 + 1; day <= day0 + 4; day++)
            {
                check(SiegeCamps.day(state, content, w, day, 5).isEmpty(), "surrendered on day " + (day - day0) + " of 8");
            }
            check(r.days == 4 && SiegeCamps.get(state, town.id) == r, "after four days: " + r.days);
            note("port: 4 days of 8 without a surrender");
            final Nation na = state.nation(a);
            na.gov.traits.add("seafaring");
            final Settlement coast = state.settlement(na.settlements.get(1));
            coast.terrain = List.of(SiegeCamps.COASTAL);
            coast.x = town.x + 200;
            coast.z = town.z;
            check(SiegeCamps.blockaded(state, content, na, town), "not blockaded");
            check(Math.abs(SiegeCamps.timerToday(state, content, r) - 4.0) < 1e-9, "blockaded timer " + SiegeCamps.timerToday(state, content, r));
            final List<String> gone = SiegeCamps.day(state, content, w, day0 + 5, 5);
            check(gone.equals(List.of(town.id)) && SiegeCamps.get(state, town.id) == null, "blockaded: " + gone);
            note("blockaded: T 8 -> 4, surrendered on day 5");
            stage = Stage.DONE;
        }

        private void reload(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day0 = state.day + 1;
            final SiegeRecord r = camp(svc, day0);
            final War w = war(state);
            SiegeCamps.day(state, content, w, day0 + 1, 5);
            SiegeCamps.day(state, content, w, day0 + 2, 5);
            check(r.days == 2 && Math.abs(r.works - 2) < 1e-9, "after two days: " + r.days + " days, works " + r.works);
            // A paused game starts no new day: the same day again counts nothing.
            SiegeCamps.day(state, content, w, day0 + 2, 5);
            check(r.days == 2 && Math.abs(r.works - 2) < 1e-9, "the same day counted twice: " + r.days);
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
            final SiegeRecord copy = back.overhaul.sieges.get(r.settlement);
            check(copy != null && copy.days == r.days && copy.works == r.works && copy.base == r.base && copy.lastDay == r.lastDay
                && copy.startDay == r.startDay && w.id.equals(copy.war), "the reloaded copy differs");
            War wb = null;
            for (final War x : back.wars)
            {
                if (x.id.equals(war))
                {
                    wb = x;
                }
            }
            check(wb != null, "the war is not in the copy");
            SiegeCamps.day(back, content, wb, day0 + 3, 5);
            SiegeCamps.day(state, content, w, day0 + 3, 5);
            check(copy.days == 3 && r.days == 3 && copy.works == r.works, "the next day: server " + r.days + "/" + r.works + ", copy "
                + copy.days + "/" + copy.works);
            note("saved and reloaded: day 3, works " + r.works + " on both");
            stage = Stage.DONE;
        }

        private Nation faction(final WorldState state, final Content content, final String id, final int fx, final int towns)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 13L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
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
                n.settlements.add(s.id);
                state.settlements.put(s.id, s);
            }
            n.capital = n.settlements.get(0);
            state.nations.put(id, n);
            return n;
        }

        private void cleanUp(final NationsService svc)
        {
            if (nextId >= 0 && ACTIVE.decrementAndGet() <= 0)
            {
                DiplomacyService.testSieges = null;
            }
            final WorldState state = svc.state();
            state.overhaul.sieges.values().removeIf(r -> all.contains(r.besieger) || all.contains(r.defender));
            state.wars.removeIf(w -> all.contains(w.attacker) || all.contains(w.defender));
            state.grievances.removeIf(g -> all.contains(g.holder) || all.contains(g.target));
            for (final String id : all)
            {
                final Nation n = state.nations.remove(id);
                if (n != null)
                {
                    for (final String s : n.settlements)
                    {
                        state.settlements.remove(s);
                        state.religion.towns.remove(s);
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

    private static void run(final GameTestHelper helper, final boolean harbour)
    {
        final Scenario sc = new Scenario(helper.getLevel(), harbour);
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("siege test at stage " + sc.stage);
            }
        });
    }

    /** Spec 10 test: a harbour doubles the siege timer unless blockaded. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_osiege")
    public static void aHarbourDoublesTheSiegeTimerUnlessBlockaded(final GameTestHelper helper)
    {
        run(helper, true);
    }

    /** Spec 10 test: siege timers freeze while paused and resume exactly after save and reload. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_osiege")
    public static void siegeTimersFreezeWhilePausedAndResumeAfterReload(final GameTestHelper helper)
    {
        run(helper, false);
    }
}
