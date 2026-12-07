package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.HutEffects;
import com.aexm.colonynations.capitalhut.BlockHutCapital;
import com.aexm.colonynations.capitalhut.BuildingCapital;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.capitalhut.CapitalHutModules;
import com.aexm.colonynations.capitalhut.JobCapital;
import com.aexm.colonynations.core.CapitalHutDay;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.ldtteam.structurize.util.ChangeStorage;
import com.ldtteam.structurize.util.ITickedWorldOperation;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.util.CreativeBuildingStructureHandler;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Capitals (spec 08) Phase 4 in-game tests (docs/capitals/design.md 6.3, 14, 15.7; batch {@code colonynations_capitalhut},
 * X 380000, Z -20000, far from every other test):
 * <ol>
 *   <li>All 390 capital hut blueprints load from the jar's three packs through Structurize, each with its hut block and
 *       block-entity data at the primary offset (R-C12, D-C36).</li>
 *   <li>GameTest 6 of the roadmap: a capital hut is refused outside the capital (another faction's member, a colony that
 *       is not the capital) through {@code canPlaceAt} and through the build tool's paste ({@code AbstractBlockHut#setup});
 *       it is placed in the capital, a second of the same kind is refused; a creative placement outside the capital is
 *       taken down one tick later by the net while the hut already standing stays. Then one generated blueprint (Feast
 *       Hall, default form, level 1, Medieval Oak) is pasted whole through Structurize into the capital: the building
 *       registers at level 1 with its pack and path, keeps standing, and its worker module gives a citizen the host job.
 *       Phase 4 part 2 (design 15.9): the dawn run reads the staffed Feast Hall (share 1) and gives nothing for the
 *       unbuilt Palace; a festival is refused without warehouse food, inside its 30 days and for a stranger.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapitalHutGameTests
{
    private static final int X = 380_000;
    private static final int Z = -20_000;
    private static final String THEME = "medievaloak";

    private CapitalHutGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] capital huts: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new IllegalStateException(what);
        }
    }

    // -------------------------------------------------------------------------------------------- 1: blueprints

    /** Every capital hut blueprint loads from the jar's packs with its hut at the primary offset. */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "colonynations_capitalhut")
    public static void theCapitalHutBlueprintsLoadFromTheJar(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Map<String, CompletableFuture<Blueprint>> futures = new LinkedHashMap<>();
        final Map<String, String> hutOf = new LinkedHashMap<>();
        final String[] failure = {null};
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            if (futures.isEmpty())
            {
                for (final String pack : CapitalHuts.PACKS.values())
                {
                    if (!StructurePacks.hasPack(pack))
                    {
                        throw new GameTestAssertException("waiting for pack " + pack);
                    }
                }
                for (final Map.Entry<String, String> p : CapitalHuts.PACKS.entrySet())
                {
                    for (final String hut : CapitalHuts.HUTS)
                    {
                        for (final String form : CapitalHuts.FORMS.get(hut))
                        {
                            for (int l = 1; l <= CapitalHuts.MAX_LEVEL; l++)
                            {
                                final String path = CapitalHuts.path(hut, form, l);
                                final String key = p.getValue() + " | " + path;
                                futures.put(key, StructurePacks.getBlueprintFuture(p.getValue(), path, level.registryAccess()));
                                hutOf.put(key, hut);
                            }
                        }
                    }
                }
            }
            for (final CompletableFuture<Blueprint> f : futures.values())
            {
                if (!f.isDone())
                {
                    throw new GameTestAssertException("waiting for blueprints");
                }
            }
            for (final Map.Entry<String, CompletableFuture<Blueprint>> e : futures.entrySet())
            {
                final Blueprint bp = e.getValue().getNow(null);
                if (bp == null)
                {
                    failure[0] = e.getKey() + " did not load";
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
                final BlockInfo info = bp.getBlockInfoAsMap().get(bp.getPrimaryBlockOffset());
                final BlockHutCapital expected = CapitalHutBuildings.BLOCK.get(hutOf.get(e.getKey())).get();
                if (info == null || info.getState().getBlock() != expected || !info.hasTileEntityData())
                {
                    failure[0] = e.getKey() + ": primary block " + (info == null ? null : info.getState()) + ", block entity data "
                        + (info != null && info.hasTileEntityData());
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
            }
            if (futures.size() != 390)
            {
                failure[0] = futures.size() + " capital hut blueprints, 390 expected";
                throw new GameTestAssertException(failure[0]);
            }
            note(futures.size() + " capital hut blueprints loaded from " + CapitalHuts.PACKS.size() + " packs, hut at each primary offset; PASSED");
        });
    }

    // -------------------------------------------------------------------------------------------- 2: GameTest 6 + paste

    private enum Stage
    {
        SETUP,
        WAIT_BLUEPRINTS,
        REFUSE,
        BUILD_TOOL,
        NET_PLACE,
        NET_CHECK,
        PASTE,
        PASTE_WAIT,
        PASTE_CHECK,
        EFFECTS,
        DONE,
        FAILED
    }

    /** Tracks a Structurize paste (as {@code core/OutpostWallWorks.Tracked}). */
    private static final class Tracked implements ITickedWorldOperation
    {
        private final PlaceStructureOperation delegate;
        volatile boolean done;

        Tracked(final PlaceStructureOperation delegate)
        {
            this.delegate = delegate;
        }

        @Override
        public boolean apply(final ServerLevel world)
        {
            final boolean over = delegate.apply(world);
            if (over)
            {
                done = true;
            }
            return over;
        }

        @Override
        public @NotNull ChangeStorage getChangeStorage()
        {
            return delegate.getChangeStorage();
        }
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        int waited;
        long nextId = -1;
        ServerPlayer founder;
        ServerPlayer stranger;
        IColony colony;
        Settlement capital;
        Settlement elsewhere;
        String nation;
        BlockPos home;
        CompletableFuture<Blueprint> palaceBp;
        CompletableFuture<Blueprint> feastBp;
        BlockPos palacePos;
        BlockPos treasuryPos;
        BlockPos feastPos;
        int takenBefore;
        Tracked paste;

        Scenario(final ServerLevel level)
        {
            this.level = level;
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
                    case WAIT_BLUEPRINTS -> waitBlueprints();
                    case REFUSE -> refuse(svc);
                    case BUILD_TOOL -> buildTool(svc);
                    case NET_PLACE -> netPlace(svc);
                    case NET_CHECK -> netCheck(svc);
                    case PASTE -> paste();
                    case PASTE_WAIT -> pasteWait();
                    case PASTE_CHECK -> pasteCheck();
                    case EFFECTS -> effects(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] capital huts threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private Nation faction(final NationsService svc)
        {
            final Nation n = svc.state().nation(nation);
            check(n != null, "the faction is gone");
            return n;
        }

        /** The capital moves to a settlement record with no colony (so the test colony is a non-capital settlement), or back. */
        private void capitalElsewhere(final NationsService svc, final boolean away)
        {
            faction(svc).capital = away ? elsewhere.id : capital.id;
        }

        private BlockHutCapital block(final String hut)
        {
            return CapitalHutBuildings.BLOCK.get(hut).get();
        }

        // ---------------------------------------------------------------------------------------- stages

        private void setup(final NationsService svc)
        {
            check(CapitalHuts.enabled, "capitals.capitalHuts is off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            forceLoad(X, Z, 4);
            founder = QuietPlayer.create(level, "CNCapitalHuts");
            stranger = QuietPlayer.create(level, "CNCapitalStranger");
            home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, home, founder, "Capital Huts Home", "Caledonia");
            check(colony != null, "the colony was not created");
            // createColony posts no "colony created" event (only MineColonies' own UI does), so record it as the hook would.
            MineColoniesHooks.registerPlayerColony(svc, colony);
            capital = PlayerNations.find(state, level.dimension().location().toString(), colony.getID());
            check(capital != null && capital.playerOwned, "the colony was not recorded as a player colony");
            nation = capital.nation;
            final Nation n = faction(svc);
            check(capital.id.equals(n.capital), "the colony is not its faction's capital: capital " + n.capital + ", colony " + capital.id);
            elsewhere = new Settlement();
            elsewhere.id = "cnhut-elsewhere";
            elsewhere.name = "Elsewhere";
            elsewhere.nation = n.id;
            elsewhere.dimension = capital.dimension;
            elsewhere.state = SettlementState.ABSTRACT;
            elsewhere.x = X + 4000;
            elsewhere.z = Z;
            state.settlements.put(elsewhere.id, elsewhere);
            n.settlements.add(elsewhere.id);
            final String pack = CapitalHuts.PACKS.get(THEME);
            palaceBp = StructurePacks.getBlueprintFuture(pack, CapitalHuts.path(CapitalHuts.PALACE, "default", 1), level.registryAccess());
            feastBp = StructurePacks.getBlueprintFuture(pack, CapitalHuts.path(CapitalHuts.FEAST_HALL, "default", 1), level.registryAccess());
            palacePos = home.offset(10, 0, 0);
            treasuryPos = home.offset(0, 0, 10);
            feastPos = home.offset(30, 0, 0);
            note("colony " + colony.getID() + " (" + capital.id + ") of faction " + nation + " at " + home.toShortString());
            stage = Stage.WAIT_BLUEPRINTS;
        }

        private void waitBlueprints()
        {
            if (!palaceBp.isDone() || !feastBp.isDone())
            {
                check(++waited < 1200, "blueprints not loaded after 1200 ticks");
                return;
            }
            check(palaceBp.getNow(null) != null && feastBp.getNow(null) != null, "a blueprint did not load");
            stage = Stage.REFUSE;
        }

        /** {@code canPlaceAt} and its reasons (design 6.3). */
        private void refuse(final NationsService svc)
        {
            final BlockHutCapital palace = block(CapitalHuts.PALACE);
            check(palace.canPlaceAt(palacePos, founder), "the capital refused its own Sovereign: "
                + CapitalHutKeeper.placeRefusal(CapitalHuts.PALACE, level, palacePos, founder));
            check(CapitalHutKeeper.placeRefusal(CapitalHuts.PALACE, level, palacePos, stranger) == CapitalHuts.Refusal.NOT_MEMBER,
                "a stranger got " + CapitalHutKeeper.placeRefusal(CapitalHuts.PALACE, level, palacePos, stranger));
            check(!palace.canPlaceAt(palacePos, stranger), "a stranger may place a capital hut");
            capitalElsewhere(svc, true);
            check(CapitalHutKeeper.placeRefusal(CapitalHuts.PALACE, level, palacePos, founder) == CapitalHuts.Refusal.NOT_CAPITAL,
                "outside the capital got " + CapitalHutKeeper.placeRefusal(CapitalHuts.PALACE, level, palacePos, founder));
            check(!palace.canPlaceAt(palacePos, founder), "a capital hut may be placed outside the capital");
            check(!CapitalHutKeeper.mayUpgrade(colony, founder), "an upgrade outside the capital was allowed");
            note("refused: stranger NOT_MEMBER, outside the capital NOT_CAPITAL, upgrade refused");
            stage = Stage.BUILD_TOOL;
        }

        /** The build tool's paste path ({@code AbstractBlockHut#setup} -> {@code canPaste} -> {@code canPlaceAt}). */
        private void buildTool(final NationsService svc)
        {
            final BlockHutCapital palace = block(CapitalHuts.PALACE);
            final String pack = CapitalHuts.PACKS.get(THEME);
            final String path = CapitalHuts.path(CapitalHuts.PALACE, "default", 1);
            final Blueprint bp = palaceBp.getNow(null);
            bp.setRotationMirror(RotationMirror.NONE, level);
            // still outside the capital: the build tool refuses
            check(!palace.setup(founder, level, palacePos, bp, RotationMirror.NONE, true, pack, path), "the build tool placed a palace outside the capital");
            check(colony.getServerBuildingManager().getBuilding(palacePos) == null, "a refused palace registered");
            // in the capital: placed and registered
            capitalElsewhere(svc, false);
            check(palace.setup(founder, level, palacePos, bp, RotationMirror.NONE, true, pack, path), "the build tool refused a palace in the capital");
            final IBuilding b = colony.getServerBuildingManager().getBuilding(palacePos);
            check(b instanceof BuildingCapital c && CapitalHuts.PALACE.equals(c.hut()), "no palace building at " + palacePos.toShortString() + ": " + b);
            // one of each: a second palace is refused
            final BlockPos second = home.offset(-10, 0, 0);
            check(!palace.setup(founder, level, second, bp, RotationMirror.NONE, true, pack, path), "a second palace was placed");
            check(colony.getServerBuildingManager().getBuilding(second) == null, "a second palace registered");
            check(CapitalHutKeeper.mayUpgrade(colony, founder), "an upgrade in the capital was refused");
            note("build tool: refused outside the capital, palace level " + b.getBuildingLevel() + " placed in the capital, second refused (DUPLICATE)");
            stage = Stage.NET_PLACE;
        }

        /** A creative placement that skips {@code canPlaceAt}: the hut block placed and {@code setPlacedBy} called. */
        private void netPlace(final NationsService svc)
        {
            capitalElsewhere(svc, true);
            takenBefore = CapitalHutKeeper.takenDownCount();
            final BlockHutCapital treasury = block(CapitalHuts.TREASURY);
            final BlockState st = treasury.defaultBlockState();
            level.setBlock(treasuryPos, st, 3);
            treasury.setPlacedBy(level, treasuryPos, st, founder, new ItemStack(treasury));
            check(colony.getServerBuildingManager().getBuilding(treasuryPos) != null, "the creative treasury did not register");
            wait = 3;
            stage = Stage.NET_CHECK;
        }

        private void netCheck(final NationsService svc)
        {
            final BlockHutCapital treasury = block(CapitalHuts.TREASURY);
            check(colony.getServerBuildingManager().getBuilding(treasuryPos) == null, "the net left the treasury outside the capital");
            check(!level.getBlockState(treasuryPos).is(treasury), "the treasury block is still there");
            check(CapitalHutKeeper.takenDownCount() == takenBefore + 1, "taken down " + (CapitalHutKeeper.takenDownCount() - takenBefore) + ", expected 1");
            int items = 0;
            for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(treasuryPos).inflate(3)))
            {
                if (e.getItem().is(treasury.asItem()))
                {
                    items += e.getItem().getCount();
                }
            }
            check(items == 1, items + " treasury items dropped, expected 1 (the founder is not a listed player)");
            check(colony.getServerBuildingManager().getBuilding(palacePos) instanceof BuildingCapital, "the palace already standing was taken down");
            capitalElsewhere(svc, false);
            note("net: treasury taken down one tick after a creative placement outside the capital, item dropped, palace kept");
            stage = Stage.PASTE;
        }

        /** R-C12: one generated blueprint pasted whole through Structurize, the way an AI town is built. */
        private void paste()
        {
            final Blueprint bp = feastBp.getNow(null);
            bp.setRotationMirror(RotationMirror.NONE, level);
            feastPos = new BlockPos(feastPos.getX(), TerrainProbe.baseHeight(level, feastPos.getX(), feastPos.getZ()) + bp.getPrimaryBlockOffset().getY(),
                feastPos.getZ());
            takenBefore = CapitalHutKeeper.takenDownCount();
            final CreativeBuildingStructureHandler handler = new CreativeBuildingStructureHandler(level, feastPos, bp, RotationMirror.NONE, true);
            paste = new Tracked(new PlaceStructureOperation(new StructurePlacer(handler), founder));
            Manager.addToQueue(paste);
            waited = 0;
            note("pasting " + CapitalHuts.path(CapitalHuts.FEAST_HALL, "default", 1) + " (" + bp.getSizeX() + " x " + bp.getSizeY() + " x " + bp.getSizeZ()
                + ") with the hut at " + feastPos.toShortString());
            stage = Stage.PASTE_WAIT;
        }

        private void pasteWait()
        {
            if (!paste.done)
            {
                check(++waited < 2400, "the paste did not finish in 2400 ticks");
                return;
            }
            wait = 3;
            stage = Stage.PASTE_CHECK;
        }

        private void pasteCheck()
        {
            final IBuilding b = colony.getServerBuildingManager().getBuilding(feastPos);
            check(b instanceof BuildingCapital c && CapitalHuts.FEAST_HALL.equals(c.hut()), "no feast hall building at " + feastPos.toShortString() + ": " + b);
            check(b.getBuildingLevel() == 1, "feast hall level " + b.getBuildingLevel());
            check(CapitalHuts.PACKS.get(THEME).equals(b.getStructurePack()), "feast hall pack " + b.getStructurePack());
            // A creative paste stores the centre hut's path without ".blueprint": MineColonies sets it from the blueprint's
            // file name (core/placementhandlers/HutPlacementHandler.java:73-74), which Structurize keeps without the
            // extension (storage/StructurePacks.java:432). The build tool's path keeps it.
            final String expected = CapitalHuts.path(CapitalHuts.FEAST_HALL, "default", 1);
            final String stored = b.getBlueprintPath();
            check(expected.equals(stored) || expected.equals(stored + ".blueprint"), "feast hall path " + stored);
            check(CapitalHutKeeper.takenDownCount() == takenBefore, "the net took down a hut pasted in the capital");
            final WorkerBuildingModule work = b.getModule(CapitalHutModules.work(CapitalHuts.FEAST_HALL));
            check(work != null, "no worker module");
            check(work.getJobEntry() == CapitalHutBuildings.job(CapitalHuts.FEAST_HALL), "the worker module's job is " + work.getJobEntry().getKey());
            final ICitizenData c = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(home.above())), true);
            check(c != null, "no citizen was created");
            check(work.assignCitizen(c), "the feast hall did not take the citizen");
            check(c.getJob() instanceof JobCapital j && CapitalHuts.FEAST_HALL.equals(j.hut()), "the citizen's job is " + c.getJob());
            note("pasted feast hall registered at level 1 from " + b.getStructurePack() + " " + b.getBlueprintPath() + ", job "
                + c.getJob().getJobRegistryEntry().getKey() + ", model " + c.getJob().getModel());
            stage = Stage.EFFECTS;
        }

        /**
         * Phase 4 part 2 (design 15.9): the dawn run reads the staffed Feast Hall (level 1, its one host slot filled, so
         * s = 1) and the unbuilt Palace (level 0, so nothing); the festival is refused without warehouse food, and
         * refused again inside its 30 days.
         */
        private void effects(final NationsService svc)
        {
            final Nation n = faction(svc);
            // A new player faction has no government state until it chooses one on the Government page, and the huts act
            // on that state, so choose one the way GovernmentService#adopt does.
            if (n.gov == null)
            {
                n.government = "monarchy";
                Governments.setUp(n, svc.content(), null, "temperate", null, 7L, svc.state().day, false);
                n.gov.chosen = true;
            }
            CapitalHutDay.run(svc);
            final HutEffects.Effects e = CapitalHutDay.last(nation);
            check(e != null, "the dawn run read no capital huts");
            check(e.feastLevel() == 1 && e.feastShare() == 1.0, "feast hall level " + e.feastLevel() + ", share " + e.feastShare());
            check(n.gov.capital.getOrDefault(HutEffects.AUTHORITY, 0.0) == 0.0, "an unbuilt palace gave authority " + n.gov.capital);
            check(e.happiness() == 1.0, "happiness without a luxury workshop is " + e.happiness());
            final String noFood = key(CapitalHutDay.holdFestival(svc, founder, n));
            check("colonynations.capital.festival.no_food".equals(noFood), "a festival without a warehouse gave " + noFood);
            final CapitalRecord rec = svc.state().capitals.computeIfAbsent(nation, k -> new CapitalRecord());
            rec.lastFeastDay = svc.state().day;
            final String wait = key(CapitalHutDay.holdFestival(svc, founder, n));
            check("colonynations.capital.festival.wait".equals(wait), "a second festival the same day gave " + wait);
            rec.lastFeastDay = -1;
            final String rank = key(CapitalHutDay.holdFestival(svc, stranger, n));
            check("colonynations.capital.festival.rank".equals(rank), "a stranger's festival gave " + rank);
            note("dawn run: " + e.shares() + " -> " + n.gov.capital + "; festival refusals " + noFood + ", " + wait + ", " + rank);
            stage = Stage.DONE;
        }

        private static String key(final Component c)
        {
            return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
        }

        // ---------------------------------------------------------------------------------------- clean up

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
            if (colony != null)
            {
                try
                {
                    for (final ICitizenData c : List.copyOf(colony.getCitizenManager().getCitizens()))
                    {
                        c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                        colony.getCitizenManager().removeCivilian(c);
                    }
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    note("could not delete colony " + colony.getID() + ": " + e);
                }
            }
            if (home != null)
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(home).inflate(48)))
                {
                    e.discard();
                }
            }
            if (nation != null)
            {
                final Nation n = state.nation(nation);
                if (n != null)
                {
                    for (final String id : List.copyOf(n.settlements))
                    {
                        state.settlements.remove(id);
                    }
                }
                state.nations.remove(nation);
                state.capitals.remove(nation);
                state.relations.values().removeIf(r -> nation.equals(r.a) || nation.equals(r.b));
                state.treaties.removeIf(t -> nation.equals(t.a) || nation.equals(t.b));
                state.ledgers.remove(nation);
            }
            if (capital != null)
            {
                state.settlements.remove(capital.id);
            }
            if (elsewhere != null)
            {
                state.settlements.remove(elsewhere.id);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            svc.markDirty();
            NationsGameTests.undrive(this);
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
    }

    /** GameTest 6 (roadmap Phase 4) and the paste test (R-C12). */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "colonynations_capitalhut")
    public static void capitalHutsStandOnlyInTheCapital(final GameTestHelper helper)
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
