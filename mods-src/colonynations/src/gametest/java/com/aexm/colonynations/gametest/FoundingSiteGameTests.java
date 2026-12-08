package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.SiteScreenWorker;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.settlement.Materializer;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.SiteScreen;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Founding sites (docs/17-founding-sites.md), on the real server:
 * <ol>
 *   <li><b>Screen</b>: {@link SiteScreenWorker} answers a {@link SiteScreen} search over the level's own generator from its
 *       background thread; on the flat test world the planned spot passes as it is.</li>
 *   <li><b>Level</b>: a stone bank 6 blocks high covers the east part of an abstract hamlet's site. Founding cuts it
 *       where it touches the Town Hall: the column just east of the Town Hall's footprint holds no stone from its floor up
 *       to 5 blocks above it, and the hamlet is founded with its Town Hall.</li>
 *   <li><b>Blend</b>: one column further east the cut bank is at most one block above the pad (a slope, not a cliff).</li>
 *   <li><b>Contain</b>: a pond sunk into the bank's top is drained where the levelling reaches it and banked where it
 *       does not; 100 ticks later no liquid stands on the Town Hall's footprint or walkway.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test]} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FoundingSiteGameTests
{
    private static final int X = 520_000;
    private static final int Z = 0;
    private static final int FORCE_CHUNKS = 9;
    /** The bank: x from X + 2 to X + 30, z within 24 of Z, 6 blocks high. */
    private static final int BANK_FROM = 2;
    private static final int BANK_TO = 30;
    private static final int BANK_HALF = 24;
    private static final int BANK_HEIGHT = 6;
    /** A pond sunk into the top two layers of the bank: x from X + 14 to X + 24, z within 6 of Z. */
    private static final int POND_FROM = 14;
    private static final int POND_TO = 24;
    private static final int POND_HALF = 6;

    private FoundingSiteGameTests()
    {
    }

    private enum Stage
    {
        SCREEN,
        WAIT_SCREEN,
        FOUND,
        WAIT_FOUND,
        SETTLE,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.SCREEN;
        long stageStart;
        String failure;
        SiteScreenWorker worker;
        Settlement s;
        int ground;
        Materializer.Levelling levelled;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] founding sites: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            finish();
        }

        void next(final Stage st)
        {
            stage = st;
            stageStart = level.getGameTime();
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
        }

        void finish()
        {
            NationsGameTests.undrive(this);
            if (worker != null)
            {
                worker.close();
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
        }

        @Override
        public void run()
        {
            try
            {
                step();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] founding sites: step {} threw", stage, e);
                fail(e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case SCREEN -> {
                    worker = new SiteScreenWorker();
                    final ServerChunkCache cache = level.getChunkSource();
                    final SiteScreen.Params p = SiteScreen.Params.defaults(NationsConfig.MAX_WATER.get(), NationsConfig.foundingRoughness());
                    if (!worker.submit("test", SiteScreenWorker.sampler(cache.getGenerator(), cache.randomState(), level), X, Z, p, null))
                    {
                        fail("the site thread took nothing");
                        return;
                    }
                    next(Stage.WAIT_SCREEN);
                }
                case WAIT_SCREEN -> {
                    final SiteScreenWorker.Answer[] got = new SiteScreenWorker.Answer[1];
                    worker.drain(a -> got[0] = a);
                    if (got[0] == null)
                    {
                        if (waited() > 1200)
                        {
                            fail("no answer from the site thread in 1200 ticks");
                        }
                        return;
                    }
                    final SiteScreenWorker.Answer a = got[0];
                    if (a.failed() || a.result() == null || a.result().best() == null)
                    {
                        fail("screen failed " + a.failed() + ", result " + a.result());
                        return;
                    }
                    final SiteScreen.Result r = a.result();
                    note("screen: best " + r.best().x() + " " + r.best().z() + ", water " + r.best().water() + ", roughness " + r.best().roughness()
                        + ", " + r.samples() + " samples in " + a.nanos() / 1000 + " us");
                    if (r.moved() || r.samples() <= 0)
                    {
                        fail("flat land should pass where planned: moved " + r.moved() + ", samples " + r.samples());
                        return;
                    }
                    next(Stage.FOUND);
                }
                case FOUND -> {
                    forceLoad();
                    ground = TerrainProbe.groundTop(level, X, Z);
                    final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                    for (int x = X + BANK_FROM; x <= X + BANK_TO; x++)
                    {
                        for (int z = Z - BANK_HALF; z <= Z + BANK_HALF; z++)
                        {
                            for (int y = ground + 1; y <= ground + BANK_HEIGHT; y++)
                            {
                                level.setBlock(p.set(x, y, z), Blocks.STONE.defaultBlockState(), 2);
                            }
                        }
                    }
                    for (int x = X + POND_FROM; x <= X + POND_TO; x++)
                    {
                        for (int z = Z - POND_HALF; z <= Z + POND_HALF; z++)
                        {
                            for (int y = ground + BANK_HEIGHT - 1; y <= ground + BANK_HEIGHT; y++)
                            {
                                level.setBlock(p.set(x, y, z), Blocks.WATER.defaultBlockState(), 2);
                            }
                        }
                    }
                    s = plan(svc);
                    if (s == null)
                    {
                        fail("no culture fits the test biome");
                        return;
                    }
                    s.stylePack = "Caledonia"; // pinned, as the other founding tests do (issue #35)
                    Materializer.lastLevelling = null;
                    final String r = svc.materializer().forceStart(svc, s, svc.ticks());
                    note(s.name + " (" + s.id + ") on a stone bank, ground " + ground + ", forceStart: " + r);
                    if (!"started".equals(r))
                    {
                        fail("founding did not start: " + r + " (blocked " + s.blockedReason + ")");
                        return;
                    }
                    next(Stage.WAIT_FOUND);
                }
                case WAIT_FOUND -> {
                    if (s.state != SettlementState.REAL)
                    {
                        if (waited() > 20000)
                        {
                            fail("not founded after 20000 ticks, state " + s.state + ", blocked " + s.blockedReason);
                        }
                        return;
                    }
                    final IColony colony = RealColonies.colony(s);
                    if (colony == null || !colony.getServerBuildingManager().hasTownHall())
                    {
                        fail("no colony or no Town Hall");
                        return;
                    }
                    final Materializer.Levelling l = Materializer.lastLevelling;
                    if (l == null || !s.id.equals(l.settlementId()))
                    {
                        fail("no levelling report for " + s.id + ": " + l);
                        return;
                    }
                    note("levelled: " + l);
                    if (l.cut() <= 0)
                    {
                        fail("nothing was cut");
                        return;
                    }
                    final int ring = l.hallMaxX() + 1;
                    if (ring < X + BANK_FROM || ring > X + BANK_TO)
                    {
                        fail("the Town Hall's east side " + ring + " is not on the bank (" + (X + BANK_FROM) + ".." + (X + BANK_TO) + ")");
                        return;
                    }
                    int stone = 0;
                    final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                    for (int z = Math.max(l.hallMinZ(), Z - BANK_HALF); z <= Math.min(l.hallMaxZ(), Z + BANK_HALF); z++)
                    {
                        for (int y = l.floor(); y < l.floor() + 5 && y <= ground + BANK_HEIGHT; y++)
                        {
                            if (level.getBlockState(p.set(ring, y, z)).is(Blocks.STONE))
                            {
                                stone++;
                            }
                        }
                    }
                    note("stone left in the column east of the Town Hall: " + stone + "; floor " + l.floor() + ", ground " + ground);
                    if (stone > 0)
                    {
                        fail(stone + " stone block(s) still stand against the Town Hall");
                        return;
                    }
                    // Blending: the column just past the walkway is at most one block above the pad (the bank rose 6).
                    int steep = 0;
                    for (int z = Math.max(l.hallMinZ(), Z - BANK_HALF); z <= Math.min(l.hallMaxZ(), Z + BANK_HALF); z++)
                    {
                        for (int y = l.floor() + 1; y <= ground + BANK_HEIGHT; y++)
                        {
                            if (level.getBlockState(p.set(ring + 1, y, z)).is(Blocks.STONE))
                            {
                                steep++;
                            }
                        }
                    }
                    note("stone above one block over the pad one column past the walkway: " + steep);
                    if (steep > 0)
                    {
                        fail(steep + " stone block(s) make a cliff beside the walkway (no slope)");
                        return;
                    }
                    levelled = l;
                    next(Stage.SETTLE);
                }
                case SETTLE -> {
                    if (waited() < 100)
                    {
                        return; // let any water that found an opening run
                    }
                    final Materializer.Levelling l = levelled;
                    int wet = 0;
                    final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                    for (int x = l.hallMinX() - 1; x <= l.hallMaxX() + 1; x++)
                    {
                        for (int z = l.hallMinZ() - 1; z <= l.hallMaxZ() + 1; z++)
                        {
                            for (int y = l.floor(); y <= l.floor() + BANK_HEIGHT; y++)
                            {
                                if (!level.getFluidState(p.set(x, y, z)).isEmpty())
                                {
                                    wet++;
                                }
                            }
                        }
                    }
                    note("liquid blocks on the Town Hall's footprint and walkway after 100 ticks: " + wet + " (levelling drained or banked "
                        + l.liquids() + ", filled " + l.raised() + ")");
                    if (wet > 0)
                    {
                        fail(wet + " liquid block(s) reached the Town Hall from the pond");
                        return;
                    }
                    stage = Stage.DONE;
                    finish();
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        private Settlement plan(final NationsService svc)
        {
            final Content content = svc.content();
            final int y = TerrainProbe.baseHeight(level, X, Z);
            final Settlement st = Founding.found(svc.state(), content, new SitePlanner.Site(X >> 10, Z >> 10, X, Z, 23L),
                level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, X, y, Z), NationsConfig.foundingSettings());
            if (st != null)
            {
                Founding.applyTemplate(st, content, SettlementTier.HAMLET);
                svc.markDirty();
            }
            return st;
        }

        private void forceLoad()
        {
            final int cx = X >> 4;
            final int cz = Z >> 4;
            for (int dx = -FORCE_CHUNKS; dx <= FORCE_CHUNKS; dx++)
            {
                for (int dz = -FORCE_CHUNKS; dz <= FORCE_CHUNKS; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 30000, batch = "colonynations_foundingsite")
    public static void aStoneBankIsLevelledWhereItTouchesTheTownHall(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(30000);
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
