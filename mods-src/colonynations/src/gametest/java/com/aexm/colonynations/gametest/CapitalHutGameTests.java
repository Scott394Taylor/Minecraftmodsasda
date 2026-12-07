package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.HutEffects;
import com.aexm.colonynations.capitalhut.BlockHutCapital;
import com.aexm.colonynations.capitalhut.BuildingCapital;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.capitalhut.CapitalHutModules;
import com.aexm.colonynations.capitalhut.CapitalLivingModule;
import com.aexm.colonynations.capitalhut.JobCapital;
import com.aexm.colonynations.core.CapitalHutDay;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.aexm.colonynations.core.EconomyService;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.TreasuryHutStorage;
import com.aexm.colonynations.core.WarehouseStore;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BlockRegistration;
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
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.api.util.CreativeBuildingStructureHandler;
import com.minecolonies.core.colony.buildings.modules.AbstractAssignedCitizenModule;
import com.minecolonies.core.colony.buildings.modules.BedHandlingModule;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.LivingBuildingModule;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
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
        HOUSE_PASTE,
        HOUSE_WAIT,
        HOUSE_CHECK,
        TREASURY_PASTE,
        TREASURY_WAIT,
        TREASURY_CHECK,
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
        CompletableFuture<Blueprint> envoyBp;
        CompletableFuture<Blueprint> treasuryBp;
        CompletableFuture<Blueprint> luxuryBp;
        BlockPos vaultPos;
        BlockPos luxuryPos;
        Tracked paste2;
        BlockPos envoyPos;
        int maxBefore;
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
                    case HOUSE_PASTE -> housePaste();
                    case HOUSE_WAIT -> houseWait();
                    case HOUSE_CHECK -> houseCheck(svc);
                    case TREASURY_PASTE -> treasuryPaste();
                    case TREASURY_WAIT -> treasuryWait();
                    case TREASURY_CHECK -> treasuryCheck(svc);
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
            envoyBp = StructurePacks.getBlueprintFuture(pack, CapitalHuts.path(CapitalHuts.ENVOY_HALL, "default", 1), level.registryAccess());
            treasuryBp = StructurePacks.getBlueprintFuture(pack, CapitalHuts.path(CapitalHuts.TREASURY, "default", 1), level.registryAccess());
            luxuryBp = StructurePacks.getBlueprintFuture(pack, CapitalHuts.path(CapitalHuts.LUXURY_WORKSHOP, "default", 1), level.registryAccess());
            palacePos = home.offset(10, 0, 0);
            treasuryPos = home.offset(0, 0, 10);
            feastPos = home.offset(30, 0, 0);
            envoyPos = home.offset(0, 0, -30);
            vaultPos = home.offset(-30, 0, 0);
            luxuryPos = home.offset(-30, 0, -30);
            note("colony " + colony.getID() + " (" + capital.id + ") of faction " + nation + " at " + home.toShortString());
            stage = Stage.WAIT_BLUEPRINTS;
        }

        private void waitBlueprints()
        {
            if (!palaceBp.isDone() || !feastBp.isDone() || !envoyBp.isDone() || !treasuryBp.isDone() || !luxuryBp.isDone())
            {
                check(++waited < 1200, "blueprints not loaded after 1200 ticks");
                return;
            }
            check(palaceBp.getNow(null) != null && feastBp.getNow(null) != null && envoyBp.getNow(null) != null && treasuryBp.getNow(null) != null
                && luxuryBp.getNow(null) != null, "a blueprint did not load");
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
            stage = Stage.HOUSE_PASTE;
        }

        /** Phase 4 part 4 (design 15.10): an Envoy Hall, level 1, pasted whole into the capital. */
        private void housePaste()
        {
            colony.getCitizenManager().calculateMaxCitizens();
            maxBefore = colony.getCitizenManager().getMaxCitizens();
            final Blueprint bp = envoyBp.getNow(null);
            bp.setRotationMirror(RotationMirror.NONE, level);
            envoyPos = new BlockPos(envoyPos.getX(), TerrainProbe.baseHeight(level, envoyPos.getX(), envoyPos.getZ()) + bp.getPrimaryBlockOffset().getY(),
                envoyPos.getZ());
            final CreativeBuildingStructureHandler handler = new CreativeBuildingStructureHandler(level, envoyPos, bp, RotationMirror.NONE, true);
            paste = new Tracked(new PlaceStructureOperation(new StructurePlacer(handler), founder));
            Manager.addToQueue(paste);
            waited = 0;
            note("pasting " + CapitalHuts.path(CapitalHuts.ENVOY_HALL, "default", 1) + " with the hut at " + envoyPos.toShortString()
                + "; citizen cap before " + maxBefore);
            stage = Stage.HOUSE_WAIT;
        }

        private void houseWait()
        {
            if (!paste.done)
            {
                check(++waited < 2400, "the envoy hall paste did not finish in 2400 ticks");
                return;
            }
            wait = 3;
            stage = Stage.HOUSE_CHECK;
        }

        /**
         * The Envoy Hall houses L residents: its living module comes first among the building's assigned-citizen modules
         * (the sleep AI picks a bed by that index, {@code EntityAISleep.java:167}), its {@code BED} module holds the
         * blueprint's bed, the colony's citizen cap rises by one, a resident gets it as home, and a herald hired at the
         * same time works there and gives the government its Influence and envoy haste.
         */
        private void houseCheck(final NationsService svc)
        {
            final IBuilding b = colony.getServerBuildingManager().getBuilding(envoyPos);
            check(b instanceof BuildingCapital c && CapitalHuts.ENVOY_HALL.equals(c.hut()), "no envoy hall building at " + envoyPos.toShortString() + ": " + b);
            check(b.getBuildingLevel() == 1, "envoy hall level " + b.getBuildingLevel());
            // A creative paste of a NEW hut registers no beds (the handler looks its building up before the hut block
            // exists; see settlement/BlockRegistration); a builder registers each bed as it places it. Do what the builder does.
            final int registered = BlockRegistration.pasted(level, b, envoyBp.getNow(null), envoyPos);
            final LivingBuildingModule living = b.getFirstModuleOccurance(LivingBuildingModule.class);
            check(living instanceof CapitalLivingModule, "the envoy hall has no capital living module: " + living);
            check(living.getModuleMax() == CapitalHuts.beds(CapitalHuts.ENVOY_HALL, 1), "envoy hall residents " + living.getModuleMax());
            check(b.getFirstModuleOccurance(AbstractAssignedCitizenModule.class) == living, "the residents' module is not the first assigned-citizen module");
            final BedHandlingModule beds = b.getModule(BuildingModules.BED);
            check(beds != null, "the envoy hall has no BED module");
            check(beds.getRegisteredBlocks().size() >= CapitalHuts.beds(CapitalHuts.ENVOY_HALL, 1), "beds registered " + beds.getRegisteredBlocks());
            colony.getCitizenManager().calculateMaxCitizens();
            final int maxAfter = colony.getCitizenManager().getMaxCitizens();
            check(maxAfter == maxBefore + CapitalHuts.beds(CapitalHuts.ENVOY_HALL, 1), "citizen cap " + maxBefore + " -> " + maxAfter);
            ICitizenData resident = living.getAssignedCitizen().isEmpty() ? null : living.getAssignedCitizen().get(0);
            if (resident == null)
            {
                resident = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(home.above())), true);
                check(resident != null, "no citizen was created");
                if (!living.getAssignedCitizen().contains(resident))
                {
                    // MineColonies may already have housed the new citizen elsewhere (the Palace houses too); move it as
                    // the hut window's assign button does (AssignUnassignMessage.java:107).
                    if (resident.getHomeBuilding() != null && resident.getHomeBuilding().hasModule(LivingBuildingModule.class))
                    {
                        resident.getHomeBuilding().getFirstModuleOccurance(LivingBuildingModule.class).removeCitizen(resident);
                    }
                    check(living.assignCitizen(resident), "the envoy hall did not house the citizen");
                }
            }
            check(resident.getHomeBuilding() == b, "the resident's home is " + resident.getHomeBuilding());
            check(living.getAssignedCitizen().indexOf(resident) == 0, "the resident's bed index is " + living.getAssignedCitizen().indexOf(resident));
            final WorkerBuildingModule work = b.getModule(CapitalHutModules.work(CapitalHuts.ENVOY_HALL));
            final ICitizenData herald = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(home.above())), true);
            check(herald != null && work.assignCitizen(herald), "the envoy hall did not take a herald");
            check(herald.getJob() instanceof JobCapital j && CapitalHuts.ENVOY_HALL.equals(j.hut()), "the herald's job is " + herald.getJob());
            check(b.getFirstModuleOccurance(AbstractAssignedCitizenModule.class) == living, "hiring moved the residents' module");
            CapitalHutDay.run(svc);
            final Nation n = faction(svc);
            check(n.gov.capital.getOrDefault(HutEffects.INFLUENCE, 0.0) == 0.1 && n.gov.capital.getOrDefault(HutEffects.ENVOY_HASTE, 0.0) == 0.1,
                "a staffed level-1 envoy hall gave " + n.gov.capital);
            note("envoy hall houses " + living.getModuleMax() + " (" + registered + " blocks registered, beds " + beds.getRegisteredBlocks().size()
                + "), cap " + maxBefore + " -> " + maxAfter + ", resident " + resident.getName() + ", herald " + herald.getName() + " -> " + n.gov.capital);
            stage = Stage.TREASURY_PASTE;
        }

        /** Phase 4 part 3 (design 15.12): a Treasury and a Luxury Workshop, level 1, pasted whole into the capital. */
        private void treasuryPaste()
        {
            vaultPos = pastePos(treasuryBp.getNow(null), vaultPos);
            luxuryPos = pastePos(luxuryBp.getNow(null), luxuryPos);
            paste = queue(treasuryBp.getNow(null), vaultPos);
            paste2 = queue(luxuryBp.getNow(null), luxuryPos);
            waited = 0;
            note("pasting a treasury at " + vaultPos.toShortString() + " and a luxury workshop at " + luxuryPos.toShortString());
            stage = Stage.TREASURY_WAIT;
        }

        private BlockPos pastePos(final Blueprint bp, final BlockPos at)
        {
            bp.setRotationMirror(RotationMirror.NONE, level);
            return new BlockPos(at.getX(), TerrainProbe.baseHeight(level, at.getX(), at.getZ()) + bp.getPrimaryBlockOffset().getY(), at.getZ());
        }

        private Tracked queue(final Blueprint bp, final BlockPos at)
        {
            final CreativeBuildingStructureHandler handler = new CreativeBuildingStructureHandler(level, at, bp, RotationMirror.NONE, true);
            final Tracked t = new Tracked(new PlaceStructureOperation(new StructurePlacer(handler), founder));
            Manager.addToQueue(t);
            return t;
        }

        private void treasuryWait()
        {
            if (!paste.done || !paste2.done)
            {
                check(++waited < 2400, "the treasury and workshop pastes did not finish in 2400 ticks");
                return;
            }
            wait = 3;
            stage = Stage.TREASURY_CHECK;
        }

        /** The capital's Treasury hut, level 1 or more (else null). */
        private static IBuilding vault(final IColony colony)
        {
            return TreasuryHutStorage.treasury(colony);
        }

        /** What the faction owes the world for upkeep (0 when nothing). */
        private double upkeepOwed(final NationsService svc)
        {
            for (final Due d : Dues.of(svc.state(), nation))
            {
                if (Category.UPKEEP.id().equals(d.category) && Account.WORLD.key().equals(d.creditor))
                {
                    return d.amount;
                }
            }
            return 0;
        }

        private Due upkeepDue(final NationsService svc)
        {
            for (final Due d : Dues.of(svc.state(), nation))
            {
                if (Category.UPKEEP.id().equals(d.category) && Account.WORLD.key().equals(d.creditor))
                {
                    return d;
                }
            }
            return null;
        }

        /**
         * The faction's emeralds live in the Treasury's racks (not its hut block) and stay there against pickups; the
         * huts' upkeep becomes a due and, owed too long, idles the huts; the Treasury and the Exchange's numbers reach the
         * government; the Luxury Workshop's units become items in its racks (D-C54 to D-C57).
         */
        private void treasuryCheck(final NationsService svc)
        {
            check(EconomySettings.get().enabled(), "the Emerald Economy is off in the test config");
            final IBuilding b = colony.getServerBuildingManager().getBuilding(vaultPos);
            check(b instanceof BuildingCapital c && CapitalHuts.TREASURY.equals(c.hut()) && b.getBuildingLevel() == 1,
                "no level-1 treasury at " + vaultPos.toShortString() + ": " + b);
            check(vault(colony) == b, "the treasury is not the colony's treasury");
            final int registered = BlockRegistration.pasted(level, b, treasuryBp.getNow(null), vaultPos);
            final java.util.Set<BlockPos> racks = TreasuryHutStorage.racks(colony);
            check(racks != null && !racks.isEmpty() && !racks.contains(b.getPosition()), "treasury racks " + racks);
            check(EconomyService.treasuryStorage() instanceof TreasuryHutStorage, "the treasury storage is " + EconomyService.treasuryStorage().id());

            // 5 emeralds in a rack, 7 in the hut block's own inventory: only the rack's count (R-C13)
            final BlockEntity rackBe = level.getBlockEntity(racks.iterator().next());
            check(rackBe instanceof AbstractTileEntityRack, "no rack at " + racks.iterator().next().toShortString());
            check(((AbstractTileEntityRack) rackBe).getInventory().insertItem(0, new ItemStack(Items.EMERALD, 5), false).isEmpty(), "the rack took no emeralds");
            final BlockEntity hutBe = level.getBlockEntity(b.getPosition());
            check(hutBe instanceof AbstractTileEntityRack, "the treasury hut block has no inventory: " + hutBe);
            ((AbstractTileEntityRack) hutBe).getInventory().insertItem(0, new ItemStack(Items.EMERALD, 7), false);
            final int counted = EconomyService.treasuryStorage().count(level, colony);
            check(counted == 5, "the treasury counted " + counted + " emeralds, expected the rack's 5");
            check(b.buildingRequiresCertainAmountOfItem(new ItemStack(Items.EMERALD, 5), new ArrayList<>(), false) == 0,
                "a pickup would take emeralds from the treasury");
            check(b.buildingRequiresCertainAmountOfItem(new ItemStack(Items.DIRT, 5), new ArrayList<>(), false) == 5, "the treasury keeps dirt");
            final int taken = EconomyService.treasuryStorage().take(level, colony, 3);
            check(taken == 3 && EconomyService.treasuryStorage().count(level, colony) == 2, "took " + taken + ", left "
                + EconomyService.treasuryStorage().count(level, colony));

            // staff the treasury and the workshop
            final IBuilding w = colony.getServerBuildingManager().getBuilding(luxuryPos);
            check(w instanceof BuildingCapital c && CapitalHuts.LUXURY_WORKSHOP.equals(c.hut()) && w.getBuildingLevel() == 1,
                "no level-1 luxury workshop at " + luxuryPos.toShortString() + ": " + w);
            BlockRegistration.pasted(level, w, luxuryBp.getNow(null), luxuryPos);
            hire(b, CapitalHuts.TREASURY);
            hire(w, CapitalHuts.LUXURY_WORKSHOP);

            // the day's upkeep becomes a due; the numbers reach the government
            final Nation n = faction(svc);
            final CapitalRecord rec = svc.state().capitals.computeIfAbsent(nation, k -> new CapitalRecord());
            final double before = upkeepOwed(svc);
            rec.hutDay = -1;
            CapitalHutDay.run(svc);
            final double expected = CapitalHutDay.upkeep(CapitalHutDay.huts(colony));
            check(Math.abs(upkeepOwed(svc) - before - expected) < 0.011, "upkeep due " + before + " -> " + upkeepOwed(svc) + ", expected + " + expected);
            check(n.gov.capital.getOrDefault(HutEffects.TAX, 0.0) == 0.02, "a staffed level-1 treasury gave " + n.gov.capital);
            check(CapitalHutDay.last(nation).luxury() == 0.5, "a staffed level-1 workshop makes " + CapitalHutDay.last(nation).luxury());
            CapitalHutDay.run(svc);
            check(Math.abs(upkeepOwed(svc) - before - expected) < 0.011, "a second run the same day charged again: " + upkeepOwed(svc));

            // whole luxury units become items in the workshop's racks
            final List<String> goods = HutEffects.luxuryGoods(svc.content().tradeGoods);
            final TradeGoodDef good = svc.content().tradeGoods.get(goods.get(0));
            final Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(good.item));
            final WarehouseStore shop = WarehouseStore.of(level, w.getContainers());
            check(shop != null, "the luxury workshop has no rack or inventory");
            final int had = shop.count(new ItemStack(item));
            rec.luxuryCarry = 1.6;
            rec.luxuryNext = 0;
            CapitalHutDay.run(svc);
            final int made = shop.count(new ItemStack(item)) - had;
            check(made == good.perUnit, "the workshop made " + made + " " + good.item + ", expected " + good.perUnit);
            check(Math.abs(rec.luxuryCarry - 0.6) < 1e-6 && rec.luxuryNext == 1, "carry " + rec.luxuryCarry + ", next " + rec.luxuryNext);

            // owed for longer than the grace days: the huts give nothing, no festival; paid: back
            final Due due = upkeepDue(svc);
            check(due != null, "no upkeep due");
            due.since = svc.state().day - CapitalHuts.upkeepGraceDays - 1;
            CapitalHutDay.run(svc);
            check(CapitalHutDay.idleUnpaid(nation), "the huts are not idle with old upkeep owed");
            check(!n.gov.capital.containsKey(HutEffects.INFLUENCE) && !n.gov.capital.containsKey(HutEffects.TAX), "unpaid huts gave " + n.gov.capital);
            final String refused = key(CapitalHutDay.holdFestival(svc, founder, n));
            check("colonynations.capital.festival.unpaid".equals(refused), "a festival with unpaid upkeep gave " + refused);
            for (Due d = upkeepDue(svc); d != null; d = upkeepDue(svc))
            {
                Dues.settle(svc.state(), d, Dues.payable(d), svc.state().day);
            }
            CapitalHutDay.run(svc);
            check(!CapitalHutDay.idleUnpaid(nation) && n.gov.capital.getOrDefault(HutEffects.INFLUENCE, 0.0) == 0.1,
                "paid upkeep did not bring the huts back: " + n.gov.capital);
            note("treasury: " + racks.size() + " racks (" + registered + " blocks registered), counted 5 of 12 emeralds, took 3; upkeep due + "
                + expected + "; luxury " + made + " x " + good.item + "; unpaid idles the huts and refuses the festival -> " + n.gov.capital);
            stage = Stage.DONE;
        }

        private void hire(final IBuilding b, final String hut)
        {
            final WorkerBuildingModule work = b.getModule(CapitalHutModules.work(hut));
            final ICitizenData c = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(home.above())), true);
            check(c != null && work.assignCitizen(c), "the " + hut + " did not take a worker");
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
                if (state.economy != null)
                {
                    state.economy.dues.removeIf(d -> nation.equals(d.faction));
                    state.economy.books.remove(nation);
                    state.economy.counts.remove(nation);
                }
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
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "colonynations_capitalhut")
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
