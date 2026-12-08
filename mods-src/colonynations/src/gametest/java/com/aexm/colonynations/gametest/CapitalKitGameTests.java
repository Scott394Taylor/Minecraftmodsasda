package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalKit;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.LeaderLook;
import com.aexm.colonynations.core.CapitalLeaderKeeper;
import com.aexm.colonynations.core.GovernmentService;
import com.aexm.colonynations.council.CouncilSeatModule;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The AI capital kit (Capitals design 15.25, Scott 2026-12-08), on the real server: a new AI faction's first settlement is
 * its capital; when it is founded in the world its record holds the six capital huts at level 1 and at least three level-3
 * residences, the huts that fit the founding grid stand as real buildings of their type at level 1 from a Colony Nations
 * capital pack, the Palace among them, and the take-down net leaves them standing. Then (design 15.26) people move in,
 * and one of them carries the faction leader's name, holds the council's leader seat and lives in the Palace. The GameTest server runs with the kit
 * off ({@code colonynations.aiCapitalKit=false}); this test turns it on with {@link CapitalKit#testOn}. Lines starting
 * with {@code [colonynations-test]} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapitalKitGameTests
{
    private static final int X = 560_000;
    private static final int Z = 40_000;
    private static final int FORCE_CHUNKS = 7;
    /** Ticks after the founding before the huts are checked again (the take-down net runs one tick after a hut enters). */
    private static final int SETTLE_TICKS = 60;

    private CapitalKitGameTests()
    {
    }

    private enum Stage
    {
        FOUND,
        WAIT_FOUND,
        SETTLE,
        LEADER,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND;
        long stageStart;
        String failure;
        Settlement s;
        final List<String> standing = new ArrayList<>();
        ServerPlayer watcher;
        IColony watched;
        int townLifeBefore;
        int newPerRunBefore;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] capital kit: {}", line);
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
            CapitalKit.testOn = null;
            if (townLifeBefore > 0)
            {
                NationsConfig.TOWN_LIFE_INTERVAL.set(townLifeBefore);
                NationsConfig.NEW_CITIZENS_PER_RUN.set(newPerRunBefore);
                townLifeBefore = 0;
            }
            if (watched != null && watcher != null)
            {
                watched.getPackageManager().removeImportantColonyPlayer(watcher);
                watcher = null;
            }
            NationsGameTests.undrive(this);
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
                ColonyNations.LOGGER.error("[colonynations-test] capital kit: step {} threw", stage, e);
                fail(e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND -> {
                    CapitalKit.testOn = Boolean.TRUE;
                    CapitalKit.enabled = CapitalHuts.enabled; // forceStart runs now, before the next settings tick
                    forceLoad();
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, X, Z);
                    s = Founding.found(svc.state(), content, new SitePlanner.Site(X >> 10, Z >> 10, X, Z, 41L),
                        level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, X, y, Z), NationsConfig.foundingSettings());
                    if (s == null)
                    {
                        fail("no culture fits the test biome");
                        return;
                    }
                    Founding.applyTemplate(s, content, SettlementTier.HAMLET);
                    svc.markDirty();
                    final Nation n = svc.state().nation(s.nation);
                    if (n == null || !n.isAi() || !s.id.equals(n.capital))
                    {
                        fail("the first settlement is not its AI faction's capital: faction " + (n == null ? null : n.id + " capital " + n.capital));
                        return;
                    }
                    s.stylePack = "Caledonia"; // pinned, as the other founding tests do (issue #35)
                    final String r = svc.materializer().forceStart(svc, s, svc.ticks());
                    note(s.name + " (" + s.id + "), capital of " + n.name + " (" + n.government + "), forceStart: " + r + ", records "
                        + s.buildings.stream().map(b -> b.type + b.level).toList());
                    if (!"started".equals(r))
                    {
                        fail("founding did not start: " + r + " (blocked " + s.blockedReason + ")");
                        return;
                    }
                    for (final String hut : CapitalHuts.HUTS)
                    {
                        if (s.buildings.stream().noneMatch(b -> CapitalHuts.type(hut).equals(b.type) && b.level == CapitalKit.HUT_LEVEL))
                        {
                            fail("no level-1 record of " + hut);
                            return;
                        }
                    }
                    final long residences = s.buildings.stream().filter(b -> CapitalKit.RESIDENCE.equals(b.type) && b.level >= 3).count();
                    if (residences < CapitalKit.RESIDENCES)
                    {
                        fail(residences + " residence record(s) at level 3, want " + CapitalKit.RESIDENCES);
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
                    final List<String> unplaced = new ArrayList<>();
                    for (final BuildingRecord b : s.buildings)
                    {
                        if (!b.placed)
                        {
                            unplaced.add(b.type);
                        }
                    }
                    note("founded as colony " + colony.getID() + " in style " + s.stylePack + "; not placed: " + unplaced);
                    final String problem = huts(colony);
                    if (problem != null)
                    {
                        fail(problem);
                        return;
                    }
                    if (!standing.contains(CapitalHuts.PALACE))
                    {
                        fail("the Palace was not placed (not placed: " + unplaced + ")");
                        return;
                    }
                    next(Stage.SETTLE);
                }
                case SETTLE -> {
                    if (waited() < SETTLE_TICKS)
                    {
                        return;
                    }
                    final IColony colony = RealColonies.colony(s);
                    final List<String> before = new ArrayList<>(standing);
                    final String problem = colony == null ? "the colony is gone" : huts(colony);
                    if (problem != null)
                    {
                        fail(problem);
                        return;
                    }
                    if (!standing.containsAll(before))
                    {
                        fail("capital huts taken down: before " + before + ", now " + standing);
                        return;
                    }
                    note(standing.size() + " capital hut(s) standing " + standing);
                    // Part 2 (design 15.26): people move in, and one of them becomes the leader.
                    townLifeBefore = NationsConfig.TOWN_LIFE_INTERVAL.get();
                    newPerRunBefore = NationsConfig.NEW_CITIZENS_PER_RUN.get();
                    NationsConfig.TOWN_LIFE_INTERVAL.set(200);
                    NationsConfig.NEW_CITIZENS_PER_RUN.set(10);
                    watched = colony;
                    watcher = QuietPlayer.create(level, "CNCapitalKit" + colony.getID());
                    colony.getPackageManager().addImportantColonyPlayer(watcher);
                    next(Stage.LEADER);
                }
                case LEADER -> {
                    if (waited() % 100 != 0)
                    {
                        return;
                    }
                    CapitalLeaderKeeper.runNow(svc);
                    final Nation n = svc.state().nation(s.nation);
                    final IColony colony = RealColonies.colony(s);
                    final CapitalRecord rec = Capitals.record(svc.state(), n.id);
                    final CouncilSeatModule seat = GovernmentService.seatModule(colony, Council.LEADER);
                    ICitizenData leader = null;
                    for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                    {
                        if (rec != null && c.getUUID().toString().equals(rec.leaderCitizen))
                        {
                            leader = c;
                        }
                    }
                    final IBuilding home = leader == null ? null : leader.getHomeBuilding();
                    final String homeHut = home == null || home.getBuildingType() == null ? null
                        : CapitalHuts.hutOfType(home.getBuildingType().getRegistryName().getPath());
                    final boolean named = leader != null && n.leaderName.equals(leader.getName());
                    final boolean seated = leader != null && seat != null && seat.hasAssignedCitizen(leader);
                    final boolean palace = CapitalHuts.PALACE.equals(homeHut);
                    if (!(named && seated && palace))
                    {
                        if (waited() > 12000)
                        {
                            fail("no leader citizen after 12000 ticks: citizens " + colony.getCitizenManager().getCurrentCitizenCount() + ", leader "
                                + (leader == null ? null : leader.getName()) + " (want " + n.leaderName + "), seat " + (seat == null ? "missing"
                                : seat.getModuleMax() + " max") + ", seated " + seated + ", home " + homeHut);
                        }
                        else if (waited() % 2000 == 0)
                        {
                            note("waiting for the leader: citizens " + colony.getCitizenManager().getCurrentCitizenCount() + ", leader "
                                + (leader == null ? null : leader.getName()) + ", seated " + seated + ", home " + homeHut);
                        }
                        return;
                    }
                    note("leader " + leader.getName() + " (citizen " + leader.getId() + ", born " + rec.leaderBornName + ") holds the leader seat and"
                        + " lives in the Palace");
                    // Design 15.27: the leader's look and sex.
                    final String look = LeaderLook.modelId(n.culture, n.government);
                    final String model = leader.getJob() == null ? null : String.valueOf(leader.getJob().getModel());
                    if (look == null || !look.equals(model))
                    {
                        fail("the leader seat's model is " + model + ", want the look " + look + " (" + n.culture + ", " + n.government + ")");
                    }
                    final Boolean female = CapitalLeaderKeeper.femaleLeader(svc.content(), n);
                    boolean other = false;
                    for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                    {
                        other |= female != null && !c.isChild() && c.isFemale() == female;
                    }
                    if (other && leader.isFemale() != female)
                    {
                        fail("the leader " + leader.getName() + " is " + (leader.isFemale() ? "a woman" : "a man") + " though the town has an adult "
                            + (female ? "woman" : "man"));
                    }
                    final String worn = leader.getEntity().map(e -> String.valueOf(e.getModelType())).orElse("not loaded");
                    note("leader look " + look + ", job model " + model + ", entity model " + worn + ", name "
                        + (female == null ? "of either sex" : female ? "a woman's" : "a man's") + ", leader " + (leader.isFemale() ? "a woman" : "a man"));
                    if (leader.getEntity().isPresent() && !look.equals(worn))
                    {
                        fail("the loaded leader wears " + worn + ", want " + look);
                    }
                    stage = Stage.DONE;
                    finish();
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        /** Fills {@link #standing} with the huts that stand; a problem when one stands wrong. */
        private String huts(final IColony colony)
        {
            standing.clear();
            for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
            {
                if (b.getBuildingType() == null)
                {
                    continue;
                }
                final String hut = CapitalHuts.hutOfType(b.getBuildingType().getRegistryName().getPath());
                if (hut == null)
                {
                    continue;
                }
                note(hut + " at " + b.getPosition().toShortString() + " level " + b.getBuildingLevel() + " from " + b.getStructurePack() + " | "
                    + b.getBlueprintPath());
                if (b.getBuildingLevel() != CapitalKit.HUT_LEVEL)
                {
                    return hut + " stands at level " + b.getBuildingLevel();
                }
                if (b.getStructurePack() == null || !b.getStructurePack().startsWith("Colony Nations Capitals"))
                {
                    return hut + " came from pack " + b.getStructurePack();
                }
                standing.add(hut);
            }
            return null;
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

    @GameTest(template = "empty", timeoutTicks = 40000, batch = "colonynations_capitalkit")
    public static void anAiCapitalIsFoundedWithItsCapitalHuts(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(40000);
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
