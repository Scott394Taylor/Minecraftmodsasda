package com.aexm.colonyfreight.gametest;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.FreightActions;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.FreightClock;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * In-game tests and the benchmark (docs/08-roadmap.md). They build real MineColonies colonies far from the test
 * structures, so the template is a single air block.
 * <p>
 * The harnesses are driven from a server tick listener rather than {@code GameTestHelper#onEachTick}, which schedules
 * one task per remaining tick and does not scale to a 10-day run; the GameTest itself only waits for the outcome.
 * <p>
 * System properties (set by the {@code gameTestServer} run from Gradle properties):
 * {@code colonyfreight.bench} = vanilla | dispatch runs the benchmark and skips the other tests;
 * {@code colonyfreight.benchDays} = days to run (default 10).
 */
@GameTestHolder(ColonyFreight.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FreightGameTests
{
    private static final List<Runnable> DRIVERS = new ArrayList<>();
    private static boolean listening;

    private FreightGameTests()
    {
    }

    static String benchMode()
    {
        final String v = System.getProperty("colonyfreight.bench", "").trim().toLowerCase(Locale.ROOT);
        return v.isEmpty() || "off".equals(v) ? null : v;
    }

    private static void drive(final Runnable r)
    {
        if (!listening)
        {
            listening = true;
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
                for (final Runnable d : List.copyOf(DRIVERS))
                {
                    d.run();
                }
            });
        }
        DRIVERS.add(r);
    }

    private static void stop(final Runnable r)
    {
        DRIVERS.remove(r);
    }

    /**
     * Waits until {@code check} stops throwing. A setup failure also throws {@link GameTestAssertException} (any other
     * exception there crashes the whole test server), so the test then fails at its timeout with that message; the
     * driver has already stopped, so the remaining ticks are idle and fast in sprint mode.
     */
    private static void await(final GameTestHelper helper, final Runnable check)
    {
        helper.succeedWhen(check);
    }

    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Smoke and vanilla-toggle round trip: a small colony gets six orders in dispatch mode; the addon is switched to
     * vanilla and back while they are open; every order must still be delivered (docs/08 "Vanilla toggle round trip").
     */
    @GameTest(template = "empty", timeoutTicks = 54000, batch = "colonyfreight_smoke")
    public static void toggleRoundTrip(final GameTestHelper helper)
    {
        if (benchMode() != null)
        {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final TestColony tc = new TestColony(level, new TestColony.Spec("CF Smoke", -2000, 2000, 2, 2,
            List.of("bakery", "blacksmith", "sawmill"), 6));
        final int[] phase = {0};
        final long[] t0 = {0};
        final Bench[] bench = {null};
        final String[] outcome = {null};
        final Runnable driver = new Runnable()
        {
            @Override
            public void run()
            {
                final long now = level.getGameTime();
                if (!tc.ready())
                {
                    tc.tick(now);
                    if (tc.failed())
                    {
                        outcome[0] = "setup failed: " + tc.failure;
                        stop(this);
                    }
                    return;
                }
                final ColonyFreightData data = FreightState.data(tc.colony);
                switch (phase[0])
                {
                    case 0 -> {
                        bench[0] = new Bench(tc, Bench.Mode.DISPATCH, 1, 6060, Workload.HEAVY_LOAD);
                        bench[0].begin(now);
                        t0[0] = now;
                        phase[0] = 1;
                    }
                    case 1 -> {
                        bench[0].tick(now);
                        final long t = now - t0[0];
                        if (t == 3000 && data != null)
                        {
                            FreightActions.setEnabled(data, false);
                            tc.note("toggled to vanilla with " + bench[0].open.size() + " open orders");
                        }
                        if (t == 6000 && data != null)
                        {
                            FreightActions.setEnabled(data, true);
                            tc.note("toggled back to dispatch with " + bench[0].open.size() + " open orders");
                        }
                        if (bench[0].done)
                        {
                            bench[0].write("smoke-toggle");
                            outcome[0] = bench[0].open.isEmpty() && bench[0].failed == 0 ? "ok"
                                : bench[0].open.size() + " orders still open, " + bench[0].failed + " failed";
                            tc.release();
                            stop(this);
                        }
                    }
                    default -> {
                    }
                }
            }
        };
        drive(driver);
        level.getServer().tickRateManager().requestGameToSprint(54000);
        await(helper, () -> {
            if (outcome[0] == null)
            {
                throw new GameTestAssertException("waiting: " + tc.stage + (bench[0] == null ? "" : ", open " + bench[0].open.size()));
            }
            if (!"ok".equals(outcome[0]))
            {
                throw new GameTestAssertException(outcome[0]);
            }
        });
    }

    /**
     * The benchmark (deliverable 7): 60+ citizens, 8 couriers, 12 consumer huts and a builder's large order, run for
     * 10 in-game days in one mode. CI runs it once per mode and compares the two JSON reports.
     */
    @GameTest(template = "empty", timeoutTicks = 300000, batch = "colonyfreight_bench")
    public static void benchmark(final GameTestHelper helper)
    {
        final String m = benchMode();
        if (m == null)
        {
            helper.succeed();
            return;
        }
        final Bench.Mode mode = "vanilla".equals(m) ? Bench.Mode.VANILLA : Bench.Mode.DISPATCH;
        final int days = Integer.getInteger("colonyfreight.benchDays", 10);
        final String load = "heavy".equals(System.getProperty("colonyfreight.benchLoad")) ? "heavy" : "normal";
        final ServerLevel level = helper.getLevel();
        final TestColony tc = new TestColony(level, new TestColony.Spec("CF Bench", 2000, 2000, 4, 8,
            List.of("builder", "bakery", "blacksmith", "sawmill", "cookery", "fletcher", "dyer", "glassblower", "mechanic", "composter",
                "library", "stonemason"), 62));
        final Bench[] bench = {null};
        final String[] outcome = {null};
        final Runnable driver = new Runnable()
        {
            @Override
            public void run()
            {
                final long now = level.getGameTime();
                if (!tc.ready())
                {
                    tc.tick(now);
                    if (tc.failed())
                    {
                        outcome[0] = "setup failed: " + tc.failure;
                        stop(this);
                    }
                    return;
                }
                if (bench[0] == null)
                {
                    bench[0] = new Bench(tc, mode, days, 6060, "heavy".equals(load) ? Workload.HEAVY_LOAD : Workload.NORMAL_LOAD);
                    bench[0].begin(now);
                    return;
                }
                bench[0].tick(now);
                if (bench[0].done)
                {
                    bench[0].write("bench-" + m + "-" + load);
                    outcome[0] = "ok";
                    FreightConfig.ENABLED.set(true);
                    stop(this);
                }
            }
        };
        drive(driver);
        level.getServer().tickRateManager().requestGameToSprint(300000);
        await(helper, () -> {
            if (outcome[0] == null)
            {
                throw new GameTestAssertException("waiting: " + tc.stage);
            }
            if (!"ok".equals(outcome[0]))
            {
                throw new GameTestAssertException(outcome[0]);
            }
        });
    }

    /**
     * Single-player audit SP-3 (Scott, Q-L1: a slept night is a day): Colony Freight's day follows the sun. A jump to
     * the next morning (what sleeping does) starts a new day at once; with the daylight cycle off the day stands still;
     * {@code /time set} backwards never takes the day back.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "colonyfreight_clock")
    public static void sunDays(final GameTestHelper helper)
    {
        if (benchMode() != null)
        {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel().getServer().overworld();
        final GameRules.BooleanValue daylight = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        final boolean wasDaylight = daylight.get();
        daylight.set(true, level.getServer());
        final long[] mark = new long[3];
        final String[] outcome = {null};
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> {
                mark[0] = FreightClock.current().day(level.getGameTime());
                // sleeping: the time of day jumps to the next morning in one tick
                level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L);
            })
            .thenIdle(3)
            .thenExecute(() -> {
                final long day = FreightClock.current().day(level.getGameTime());
                if (day != mark[0] + 1)
                {
                    outcome[0] = "after a slept night the day is " + day + ", expected " + (mark[0] + 1);
                }
                daylight.set(false, level.getServer());
                mark[1] = FreightClock.current().sun(level.getGameTime());
            })
            .thenIdle(40)
            .thenExecute(() -> {
                final long sun = FreightClock.current().sun(level.getGameTime());
                if (outcome[0] == null && sun != mark[1])
                {
                    outcome[0] = "with the daylight cycle off the sun clock moved from " + mark[1] + " to " + sun;
                }
                daylight.set(true, level.getServer());
                mark[2] = FreightClock.current().day(level.getGameTime());
                level.setDayTime(1000L); // /time set 1000
            })
            .thenIdle(3)
            .thenExecute(() -> {
                daylight.set(wasDaylight, level.getServer());
                final long day = FreightClock.current().day(level.getGameTime());
                if (outcome[0] == null && day < mark[2])
                {
                    outcome[0] = "/time set backwards took the day back from " + mark[2] + " to " + day;
                }
                if (outcome[0] != null)
                {
                    throw new GameTestAssertException(outcome[0]);
                }
            })
            .thenSucceed();
    }
}
