package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.HandOff;
import com.aexm.colonynations.settlement.Materializer;
import com.aexm.colonynations.settlement.Removal;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IModuleWithExternalBlocks;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Phase 2 in-game test (docs/11-phase-2.md, "GameTests"), on a real MineColonies colony far from the test structures
 * (the template is a single air block). One scenario, step by step over server ticks:
 * <ol>
 *   <li><b>Found</b>: an abstract hamlet at (3000, 3000) is founded with {@code Materializer#forceStart}. The colony
 *       must have a Town Hall, the hamlet's buildings, and beds registered in every residence (BlockRegistration).</li>
 *   <li><b>Grow while away</b>: with nobody near (colony INACTIVE), the abstract record gains a Town Hall level and a
 *       new residence, the way the simulation's BuildPlanner records growth.</li>
 *   <li><b>Visit</b>: a {@link QuietPlayer} becomes the colony's important player, so MineColonies makes it ACTIVE.
 *       Construction must build the growth: real Town Hall at level 2, one more residence, nothing left in
 *       {@link HandOff#plan}; the town must have citizens.</li>
 *   <li><b>Ruins</b>: {@link Removal#dissolve} with RUINS: no citizens, "move in" off, and still none after
 *       2400 ticks with the colony ACTIVE.</li>
 *   <li><b>Relocation</b>: a second hamlet 300 blocks east (its whole near search lies inside
 *       {@code minColonyDistance} of the first colony) cannot be founded nearby; after {@link Materializer#FAR_AFTER}
 *       failed days the far search finds the loaded land about 256 blocks further east, where it is founded.</li>
 *   <li><b>Remove</b>: {@link Removal#dissolve} with REMOVE deletes that colony through MineColonies; the record is a
 *       ruin with no colony id.</li>
 * </ol>
 * Driven from a server tick listener (as in Colony Freight's tests); the GameTest only waits for the outcome. Lines
 * starting with {@code [colonynations-test]} in the log tell what happened at each step.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NationsGameTests
{
    private static final int AX = 3000;
    private static final int AZ = 3000;
    /**
     * 300 blocks east of A: every centre of the near search (at most 144 blocks from B) is at most 444 blocks from A's
     * colony, closer than minColonyDistance (500), whether its chunks are loaded or not. (A first version put B 400
     * blocks out; chunks next to force-loaded ones are loaded too, and a near centre 520 blocks from A was taken.)
     */
    private static final int BX = AX + 300;
    private static final int BZ = AZ;
    /** Centre of the loaded far area: 256 blocks east of B (556 from A), inside the 144-288 far ring. */
    private static final int FAR_DX = 256;
    private static final int A_FORCE_CHUNKS = 9;
    private static final int RUIN_WAIT = 2400;

    private static final List<Runnable> DRIVERS = new ArrayList<>();
    private static boolean listening;

    private NationsGameTests()
    {
    }

    static void undrive(final Runnable r)
    {
        DRIVERS.remove(r);
    }

    static void drive(final Runnable r)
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

    private enum Stage
    {
        FOUND_A,
        WAIT_A,
        VISIT,
        WAIT_GROWTH,
        RUINS,
        WAIT_RUINS,
        FOUND_B,
        WAIT_B,
        REMOVE_B,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND_A;
        long stageStart;
        String failure;
        Settlement a;
        Settlement b;
        IColony colonyA;
        ServerPlayer watcher;
        int residencesBefore;
        int citizensAfterVisit;
        int bColonyId = -1;
        boolean removeRequested;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            release();
            DRIVERS.remove(this);
        }

        void next(final Stage s)
        {
            stage = s;
            stageStart = level.getGameTime();
            note("stage " + s.name().toLowerCase(Locale.ROOT) + " at tick " + stageStart);
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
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
                ColonyNations.LOGGER.error("[colonynations-test] step {} threw", stage, e);
                fail(e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND_A -> {
                    configureWorld();
                    forceLoad(AX, AZ, A_FORCE_CHUNKS);
                    a = plan(svc, AX, AZ, 7L);
                    if (a == null)
                    {
                        fail("no culture fits the test biome");
                        return;
                    }
                    // Pin the style: settlement ids come from WorldState's shared counter (envoys, treaties, events use it too), so an
                    // earlier test that takes an id changes this one, and with it the culture's pack rotation (Materializer.packs).
                    // Run 47656201067 rolled Colonial that way and placed only the town hall (issue #35).
                    a.stylePack = "Medieval Dark Oak"; // the style A was founded in on green runs (e.g. 47654879577)
                    final String r = svc.materializer().forceStart(svc, a, svc.ticks());
                    note("A = " + a.name + " (" + a.id + "), forceStart: " + r);
                    if (!"started".equals(r))
                    {
                        fail("founding did not start: " + r);
                        return;
                    }
                    next(Stage.WAIT_A);
                }
                case WAIT_A -> {
                    if (a.state != SettlementState.REAL)
                    {
                        if (waited() > 20000)
                        {
                            fail("not founded after 20000 ticks, state " + a.state + ", blocked " + a.blockedReason);
                        }
                        return;
                    }
                    colonyA = RealColonies.colony(a);
                    if (colonyA == null || !colonyA.getServerBuildingManager().hasTownHall())
                    {
                        fail("no colony or no Town Hall");
                        return;
                    }
                    final long placed = a.buildings.stream().filter(r -> r.placed).count();
                    residencesBefore = count(colonyA, "residence");
                    note("A founded as colony " + colonyA.getID() + ": " + placed + "/" + a.buildings.size() + " buildings placed, "
                        + residencesBefore + " residence(s), beds " + beds(colonyA) + ", state " + colonyA.getState());
                    if (placed < a.buildings.size())
                    {
                        fail("only " + placed + "/" + a.buildings.size() + " buildings placed");
                        return;
                    }
                    final String bedProblem = bedProblem(colonyA);
                    if (bedProblem != null)
                    {
                        fail(bedProblem);
                        return;
                    }
                    // Growth while nobody is near: the record gains a Town Hall level and a residence.
                    for (final BuildingRecord r : a.buildings)
                    {
                        if ("townhall".equals(r.type))
                        {
                            r.level = 2;
                        }
                    }
                    a.buildings.add(new BuildingRecord("residence", 1));
                    a.population = Math.max(a.population, 5);
                    svc.markDirty();
                    note("A grew while away: " + HandOff.plan(a, RealColonies.snapshot(svc.state(), colonyA, a)).size() + " step(s) pending");
                    next(Stage.VISIT);
                }
                case VISIT -> {
                    watcher = QuietPlayer.create(level, "CNTest" + colonyA.getID());
                    colonyA.getPackageManager().addImportantColonyPlayer(watcher);
                    next(Stage.WAIT_GROWTH);
                }
                case WAIT_GROWTH -> {
                    final List<HandOff.Step> left = HandOff.plan(a, RealColonies.snapshot(svc.state(), colonyA, a));
                    final IBuilding hall = colonyA.getServerBuildingManager().getTownHall();
                    final int residences = count(colonyA, "residence");
                    final int citizens = colonyA.getCitizenManager().getCurrentCitizenCount();
                    final boolean done = left.isEmpty() && hall != null && hall.getBuildingLevel() >= 2 && residences == residencesBefore + 1
                        && citizens > 0;
                    if (!done)
                    {
                        if (waited() % 2000 == 0)
                        {
                            note("waiting for growth: active " + colonyA.isActive() + ", awake " + svc.isAwake(a.id) + ", construction "
                                + svc.construction().describe() + ", steps left " + left.size() + ", hall " + (hall == null ? "-" : hall.getBuildingLevel())
                                + ", residences " + residences + ", citizens " + citizens);
                        }
                        if (waited() > 30000)
                        {
                            fail("growth not built after 30000 ticks: steps left " + left + ", hall level " + (hall == null ? "-" : hall.getBuildingLevel())
                                + ", residences " + residences + "/" + (residencesBefore + 1) + ", citizens " + citizens + ", active " + colonyA.isActive());
                        }
                        return;
                    }
                    final String bedProblem = bedProblem(colonyA);
                    if (bedProblem != null)
                    {
                        fail("after growth: " + bedProblem);
                        return;
                    }
                    citizensAfterVisit = citizens;
                    note("A caught up: Town Hall level " + hall.getBuildingLevel() + ", " + residences + " residences, " + citizens + " citizens, beds "
                        + beds(colonyA));
                    next(Stage.RUINS);
                }
                case RUINS -> {
                    final String outcome = Removal.dissolve(svc, a, NationsConfig.Removal.RUINS);
                    note("A dissolved: " + outcome + ", citizens now " + colonyA.getCitizenManager().getCurrentCitizenCount());
                    if (!"ruins".equals(outcome))
                    {
                        fail("dissolve returned " + outcome);
                        return;
                    }
                    next(Stage.WAIT_RUINS);
                }
                case WAIT_RUINS -> {
                    final int citizens = colonyA.getCitizenManager().getCurrentCitizenCount();
                    if (citizens > 0)
                    {
                        fail(citizens + " citizen(s) in the ruin after " + waited() + " ticks (active " + colonyA.isActive() + ")");
                        return;
                    }
                    if (waited() < RUIN_WAIT)
                    {
                        return;
                    }
                    final BoolSetting moveIn = colonyA.getSettings().getSetting(BuildingTownHall.MOVE_IN);
                    if (moveIn != null && moveIn.getValue())
                    {
                        fail("move in is still on");
                        return;
                    }
                    if (a.state != SettlementState.RUIN || IColonyManager.getInstance().getColonyByDimension(colonyA.getID(), level.dimension()) == null)
                    {
                        fail("state " + a.state + ", colony kept " + (IColonyManager.getInstance().getColonyByDimension(colonyA.getID(), level.dimension()) != null));
                        return;
                    }
                    note("A is a ruin: 0 citizens after " + RUIN_WAIT + " ticks (active " + colonyA.isActive() + "), move in off, colony kept");
                    next(Stage.FOUND_B);
                }
                case FOUND_B -> {
                    // Load B's centre (the whole near search is within 500 of A) and land in the far ring.
                    forceLoad(BX, BZ, 5);
                    forceLoad(BX + FAR_DX, BZ, 5);
                    b = plan(svc, BX, BZ, 11L);
                    if (b == null)
                    {
                        fail("no culture fits the test biome");
                        return;
                    }
                    b.stylePack = "Medieval Oak"; // pinned like A (see FOUND_A); B's style on green runs
                    final String first = svc.materializer().forceStart(svc, b, svc.ticks());
                    note("B = " + b.name + " (" + b.id + "), near search: " + first + ", state " + b.state);
                    if ("started".equals(first) || b.state != SettlementState.ABSTRACT)
                    {
                        fail("B was founded next to A's colony: " + first + " at " + b.x + " " + b.z);
                        return;
                    }
                    b.blockedCount = Materializer.FAR_AFTER;
                    final String second = svc.materializer().forceStart(svc, b, svc.ticks());
                    note("B after " + Materializer.FAR_AFTER + " failed days: " + second + ", centre " + b.x + " " + b.z);
                    if (!"started".equals(second))
                    {
                        fail("far search did not start founding: " + second);
                        return;
                    }
                    if (b.x - BX < 144)
                    {
                        fail("B moved only " + (b.x - BX) + " blocks");
                        return;
                    }
                    next(Stage.WAIT_B);
                }
                case WAIT_B -> {
                    if (b.state != SettlementState.REAL)
                    {
                        if (waited() > 20000)
                        {
                            fail("B not founded after 20000 ticks, state " + b.state);
                        }
                        return;
                    }
                    final IColony colonyB = RealColonies.colony(b);
                    if (colonyB == null)
                    {
                        fail("B has no colony");
                        return;
                    }
                    bColonyId = colonyB.getID();
                    note("B founded as colony " + bColonyId + " at " + b.x + " " + b.z + " (" + (b.x - BX) + " blocks from its planned spot)");
                    next(Stage.REMOVE_B);
                }
                case REMOVE_B -> {
                    if (!removeRequested)
                    {
                        // A flag, not waited() == 0: next() runs in the tick before this stage's first step.
                        removeRequested = true;
                        final String outcome = Removal.dissolve(svc, b, NationsConfig.Removal.REMOVE);
                        note("B dissolved: " + outcome);
                        if (!"removed".equals(outcome))
                        {
                            fail("dissolve returned " + outcome);
                        }
                        stageStart = level.getGameTime();
                        return;
                    }
                    if (waited() < 40)
                    {
                        return;
                    }
                    final boolean gone = IColonyManager.getInstance().getColonyByDimension(bColonyId, level.dimension()) == null;
                    if (!gone || b.colonyId != -1 || b.state != SettlementState.RUIN)
                    {
                        fail("after REMOVE: colony gone " + gone + ", colonyId " + b.colonyId + ", state " + b.state);
                        return;
                    }
                    note("B removed: colony " + bColonyId + " deleted, record is a ruin without a colony");
                    stage = Stage.DONE;
                    release();
                    DRIVERS.remove(this);
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        private void configureWorld()
        {
            final GameRules rules = level.getGameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
            IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
        }

        private Settlement plan(final NationsService svc, final int x, final int z, final long roll)
        {
            final Content content = svc.content();
            final int y = TerrainProbe.baseHeight(level, x, z);
            final Settlement s = Founding.found(svc.state(), content, new SitePlanner.Site(x >> 10, z >> 10, x, z, roll),
                level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, x, y, z), NationsConfig.foundingSettings());
            if (s != null)
            {
                Founding.applyTemplate(s, content, SettlementTier.HAMLET);
                svc.markDirty();
            }
            return s;
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }

        void release()
        {
            if (colonyA != null && watcher != null)
            {
                colonyA.getPackageManager().removeImportantColonyPlayer(watcher);
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
        }
    }

    static int count(final IColony colony, final String type)
    {
        int n = 0;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingType() != null && type.equals(b.getBuildingType().getRegistryName().getPath()) && b.getBuildingLevel() > 0)
            {
                n++;
            }
        }
        return n;
    }

    /** Registered beds per residence, e.g. "residence@x,y,z=2". */
    static String beds(final IColony colony)
    {
        final List<String> out = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingType() != null && "residence".equals(b.getBuildingType().getRegistryName().getPath()))
            {
                out.add(b.getPosition().toShortString() + "=" + registered(b));
            }
        }
        return out.toString();
    }

    static int registered(final IBuilding b)
    {
        int n = 0;
        for (final IModuleWithExternalBlocks m : b.getModulesByType(IModuleWithExternalBlocks.class))
        {
            n += m.getRegisteredBlocks().size();
        }
        return n;
    }

    /** Null if every residence has at least one registered bed. */
    static String bedProblem(final IColony colony)
    {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingType() != null && "residence".equals(b.getBuildingType().getRegistryName().getPath()) && registered(b) == 0)
            {
                return "residence at " + b.getPosition().toShortString() + " has no registered bed";
            }
        }
        return null;
    }

    /** Phase 2 exit criteria: grows while unvisited, shows it on the next visit; removal leaves no broken colony. */
    @GameTest(template = "empty", timeoutTicks = 100000, batch = "colonynations_phase2")
    public static void handOffLifecycle(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(100000);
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
