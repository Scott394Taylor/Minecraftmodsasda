package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.clergy.BuildingTemple;
import com.aexm.colonynations.clergy.ClergyBuildings;
import com.aexm.colonynations.clergy.ClergyModules;
import com.aexm.colonynations.clergy.EntityAIService;
import com.aexm.colonynations.clergy.JobClergy;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.core.ServiceKeeper;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Services;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.api.RotationMirror;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Religion Phase 2b part 2 in-game test (spec 07 roadmap 2b "festival schedule integrates with work without deadlocks";
 * docs/religion/design.md section 16; batch {@code colonynations_service}). It drives the D-R1 Mixin
 * ({@code mixin/citizen/CitizenAIServiceMixin}) through MineColonies' own citizen AI, step by step over server ticks:
 * <ol>
 *   <li><b>Set up</b>: a real colony of eight citizens of an AI faction with a level-1 temple and a hired clergy worker;
 *       one citizen is made a Utraquist. Today's customs are pinned through {@link ServiceKeeper#testToday} to a service
 *       open all day for every Latin adherent, with happiness 0.15. The happiness keeper gives adherents factor 1.6
 *       (1 + 4 x 0.15) and everyone else none; {@link ServiceKeeper#decide} sends exactly the eligible adherents (adult,
 *       Latin, not the clergy) when MineColonies chose work or idle, and nobody when it chose sleep.</li>
 *   <li><b>Go</b>: within 1200 ticks at least half of the eligible adherents are in a service state of their own accord
 *       (MineColonies' event transition, the Mixin, {@link EntityAIService}), and the clergy worker and the Utraquist
 *       never are.</li>
 *   <li><b>Arrive</b>: at least one adherent reaches the temple ({@code AT_SERVICE}) and the town command's count sees it.</li>
 *   <li><b>Return</b>: the service ends; within 600 ticks no citizen is left in a service state (MineColonies' next choice
 *       takes them back, so nobody is stuck), and the happiness factor is back to neutral.</li>
 * </ol>
 * The clergy worker keeps its job throughout. Only unemployed citizens are sent here (no other hut in the colony), so
 * MineColonies' work path is checked through {@code decide} with {@code WORK}, not by a real worker (R-R31).
 * Everything added is removed again. Lines starting with {@code [colonynations-test] services} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ServiceGameTests
{
    /** 3000 blocks east of the temple town test, far from every other test's colony. */
    private static final int X = 286_000;
    private static final int Z = 50_000;
    private static final int FORCE_CHUNKS = 3;
    private static final int CITIZENS = 8;
    private static final String AI = "cns_ai";
    private static final String TOWN = AI + "_real";
    private static final String LATIN = "latin_christianity";
    private static final double HAPPINESS = 0.15;

    private ServiceGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] services: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private enum Stage
    {
        SET_UP,
        WAIT_GO,
        WAIT_ARRIVE,
        WAIT_RETURN,
        DONE,
        FAILED
    }

    private static final class Service implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.SET_UP;
        long stageStart;
        String failure;
        IColony colony;
        ServerPlayer watcher;
        BlockPos templePos;
        long nextId;
        boolean cleaned;
        /** Citizens the Mixin must send (adult Latin adherents, not the clergy), and those it must never send. */
        final List<ICitizenData> expected = new ArrayList<>();
        final List<ICitizenData> never = new ArrayList<>();

        Service(final ServerLevel level)
        {
            this.level = level;
        }

        void next(final Stage s)
        {
            stage = s;
            stageStart = level.getGameTime();
            note("stage " + s.name().toLowerCase(Locale.ROOT) + " at tick " + stageStart + ", hour " + level.getDayTime() % 24000L);
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            finish();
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
                ColonyNations.LOGGER.error("[colonynations-test] services step {} threw", stage, e);
                fail(e instanceof GameTestAssertException ? e.getMessage() : e.toString());
            }
        }

        private static IState aiState(final ICitizenData d)
        {
            return d.getEntity().filter(e -> e instanceof EntityCitizen).map(e -> ((EntityCitizen) e).getCitizenAI().getState()).orElse(null);
        }

        private static boolean atService(final ICitizenData d)
        {
            return aiState(d) instanceof EntityAIService.ServiceState;
        }

        private String states()
        {
            final Map<String, String> out = new LinkedHashMap<>();
            for (final ICitizenData d : colony.getCitizenManager().getCitizens())
            {
                out.put(d.getName(), String.valueOf(aiState(d)));
            }
            return out.toString();
        }

        private void neverSent()
        {
            for (final ICitizenData d : never)
            {
                check(!atService(d), d.getName() + " (" + (d.getJob() == null ? "no job" : d.getJob().getClass().getSimpleName()) + ") is at a service: "
                    + aiState(d));
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case SET_UP -> setUp(svc);
                case WAIT_GO -> {
                    neverSent();
                    int going = 0;
                    for (final ICitizenData d : expected)
                    {
                        if (atService(d))
                        {
                            going++;
                        }
                    }
                    if (going * 2 < expected.size() || going == 0)
                    {
                        if (waited() % 200 == 0)
                        {
                            note("waiting for adherents to go: " + going + " of " + expected.size() + ", states " + states());
                        }
                        check(waited() <= 1200, going + " of " + expected.size() + " eligible adherents at a service after 1200 ticks: " + states());
                        return;
                    }
                    note(going + " of " + expected.size() + " eligible adherents left work or idleness for the service: " + states() + "; PASSED");
                    next(Stage.WAIT_ARRIVE);
                }
                case WAIT_ARRIVE -> {
                    neverSent();
                    ICitizenData arrived = null;
                    for (final ICitizenData d : expected)
                    {
                        if (aiState(d) == EntityAIService.ServiceState.AT_SERVICE)
                        {
                            arrived = d;
                            break;
                        }
                    }
                    if (arrived == null)
                    {
                        if (waited() % 200 == 0)
                        {
                            note("waiting for an adherent at the temple: " + states());
                        }
                        check(waited() <= 1200, "no adherent reached the temple after 1200 ticks: " + states());
                        return;
                    }
                    final double dist = arrived.getEntity().map(e -> Math.sqrt(e.blockPosition().distSqr(templePos))).orElse(-1.0);
                    check(dist >= 0 && dist <= 12, arrived.getName() + " is at the service " + dist + " blocks from the temple");
                    final int[] count = ServiceKeeper.attending(svc, colony);
                    check(count[0] >= 1 && count[1] == expected.size() + latinNever(svc), "town command count " + count[0] + " of " + count[1]);
                    note(arrived.getName() + " is at the temple, " + String.format(Locale.ROOT, "%.1f", dist) + " blocks away; command count " + count[0] + " of "
                        + count[1] + "; PASSED");
                    // The service ends: nothing today.
                    ServiceKeeper.testToday = Map.of(TOWN, Services.Today.NONE);
                    ServiceKeeper.refresh(svc);
                    next(Stage.WAIT_RETURN);
                }
                case WAIT_RETURN -> {
                    final List<String> left = new ArrayList<>();
                    for (final ICitizenData d : colony.getCitizenManager().getCitizens())
                    {
                        if (atService(d))
                        {
                            left.add(d.getName());
                        }
                    }
                    if (!left.isEmpty())
                    {
                        check(waited() <= 600, "still at the service 600 ticks after it ended: " + left + ", states " + states());
                        return;
                    }
                    ServiceKeeper.applyNow(svc);
                    for (final ICitizenData d : colony.getCitizenManager().getCitizens())
                    {
                        check(Math.abs(ServiceKeeper.factorOf(d) - 1.0) < 1e-6, d.getName() + " happiness factor " + ServiceKeeper.factorOf(d) + " after the service");
                    }
                    final ICitizenData priest = never.stream().filter(d -> d.getJob() instanceof JobClergy).findFirst().orElse(null);
                    check(priest != null && priest.getJob() instanceof JobClergy, "the clergy worker lost the job");
                    note("everyone left the service within " + waited() + " ticks: " + states() + "; clergy " + priest.getName() + " kept the job; PASSED");
                    stage = Stage.DONE;
                    finish();
                }
                default -> {
                }
            }
        }

        private int latinNever(final NationsService svc)
        {
            int n = 0;
            for (final ICitizenData d : never)
            {
                final ReligionRecord.Faith f = svc.state().religion.faiths.get(d.getUUID().toString());
                if (f != null && LATIN.equals(f.tradition) && !f.captive)
                {
                    n++;
                }
            }
            return n;
        }

        private void setUp(final NationsService svc)
        {
            final GameRules rules = level.getGameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
            IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
            check(NationsConfig.loaded() && NationsConfig.ENABLED.get() && Religion.settings.enabled(), "Colony Nations or religion.enabled is off");
            check(ServiceKeeper.hookActive(), "the citizen AI Mixin did not apply to MineColonies' CitizenAI");
            // Morning of the next day: awake, fed and before MineColonies' evening (sleep from tick 10600).
            final long hour = level.getDayTime() % 24000L;
            level.setDayTime(level.getDayTime() - hour + 24000L + Services.SERVICE_START);
            level.setWeatherParameters(24000, 0, false, false);

            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            final Nation ai = new Nation();
            ai.id = AI;
            ai.name = "Service Test Town";
            ai.culture = "northfolk";
            ai.government = "mining_free_town";
            ai.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(ai.culture);
            Governments.setUp(ai, content, c, "temperate", content.nameLists.get(c.names), 17L, state.day, true);
            ai.personalities = new ArrayList<>();
            ai.gov.traits.clear();
            ai.gov.leaderTraits.clear();
            state.nations.put(ai.id, ai);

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
            final BlockPos centre = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, centre, FakeOwners.get(level, ai), "Service Test Colony", "Caledonia");
            check(colony != null, "the colony was not created");
            final Settlement town = new Settlement();
            town.id = TOWN;
            town.nation = AI;
            town.name = TOWN;
            town.dimension = level.dimension().location().toString();
            town.x = X;
            town.z = Z;
            town.population = CITIZENS;
            town.state = SettlementState.REAL;
            town.colonyId = colony.getID();
            town.buildings.add(new BuildingRecord("townhall", 1));
            ai.settlements.add(TOWN);
            ai.capital = TOWN;
            state.settlements.put(TOWN, town);
            for (int i = 0; i < CITIZENS; i++)
            {
                final ICitizenData d = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(centre.above())), true);
                check(d != null, "citizen " + i + " was not created");
            }

            final int tx = X + 8;
            final int tz = Z + 4;
            templePos = new BlockPos(tx, TerrainProbe.baseHeight(level, tx, tz), tz);
            final var block = ClergyBuildings.TEMPLE_BLOCK.get();
            final BlockState bs = block.defaultBlockState();
            level.setBlock(templePos, bs, 3);
            block.onBlockPlacedByBuildTool(level, templePos, bs, FakeOwners.get(level, ai), new ItemStack(block), RotationMirror.NONE,
                com.aexm.colonynations.religion.Temples.PACK_NAMES.get("valeborn"), com.aexm.colonynations.religion.Temples.path("parish_church", 1));
            final IBuilding temple = colony.getServerBuildingManager().getBuilding(templePos);
            check(temple instanceof BuildingTemple, "the temple hut registered as " + (temple == null ? null : temple.getClass().getName()));
            temple.setBuildingLevel(1);
            check(EntityAIService.nearestTemple(colony, centre) == temple, "the service place is not the temple");
            final WorkerBuildingModule work = temple.getModule(ClergyModules.CLERGY_WORK);
            ICitizenData priest = null;
            for (final ICitizenData d : colony.getCitizenManager().getCitizens())
            {
                if (d.getJob() == null && !d.isChild())
                {
                    priest = d;
                    break;
                }
            }
            check(priest != null && work != null && work.assignCitizen(priest), "no clergy hired");

            check(ReligionService.run(svc).ran(), "the daily run did not run");
            ICitizenData utraquist = null;
            for (final ICitizenData d : colony.getCitizenManager().getCitizens())
            {
                final ReligionRecord.Faith f = state.religion.faiths.get(d.getUUID().toString());
                check(f != null, "no faith for " + d.getName());
                f.captive = false;
                if (utraquist == null && d != priest && !d.isChild())
                {
                    utraquist = d;
                    f.tradition = "utraquism";
                    never.add(d);
                    continue;
                }
                f.tradition = LATIN;
                if (d == priest || d.isChild())
                {
                    never.add(d);
                }
                else
                {
                    expected.add(d);
                }
            }
            check(expected.size() >= 2, "only " + expected.size() + " eligible adherents");

            ServiceKeeper.testToday = Map.of(TOWN, new Services.Today(LATIN, new Services.Window(0, Services.DAY_TICKS, 1.0), HAPPINESS, 0));
            ServiceKeeper.applyNow(svc);
            final double want = Services.factor(new Services.Today(LATIN, Services.Window.NONE, HAPPINESS, 0), false);
            check(Math.abs(want - 1.6) < 1e-9, "factor formula " + want);
            for (final ICitizenData d : colony.getCitizenManager().getCitizens())
            {
                final double f = ServiceKeeper.factorOf(d);
                final boolean adherent = d != utraquist;
                check(Math.abs(f - (adherent ? want : 1.0)) < 1e-6, d.getName() + (adherent ? " (Latin)" : " (Utraquist)") + " happiness factor " + f);
                final EntityCitizen e = d.getEntity().filter(en -> en instanceof EntityCitizen).map(en -> (EntityCitizen) en).orElse(null);
                check(e != null, d.getName() + " has no entity");
                final boolean go = expected.contains(d);
                for (final IState chosen : List.of(CitizenAIState.IDLE, CitizenAIState.WORK))
                {
                    final IState got = ServiceKeeper.decide(e, chosen);
                    check(go ? got == EntityAIService.ServiceState.GO_TO_SERVICE : got == null, d.getName() + " decide(" + chosen + ") = " + got);
                }
                check(ServiceKeeper.decide(e, CitizenAIState.SLEEP) == null && ServiceKeeper.decide(e, CitizenAIState.EATING) == null,
                    d.getName() + " was taken from sleep or food");
            }
            note("colony " + colony.getID() + ": " + expected.size() + " eligible adherents, clergy " + priest.getName() + ", Utraquist " + utraquist.getName()
                + ", children " + (never.size() - 2) + "; happiness factor " + want + " on adherents only; decide() PASSED");
            watcher = QuietPlayer.create(level, "CNService" + colony.getID());
            colony.getPackageManager().addImportantColonyPlayer(watcher);
            next(Stage.WAIT_GO);
        }

        void finish()
        {
            if (cleaned)
            {
                return;
            }
            cleaned = true;
            NationsGameTests.undrive(this);
            final NationsService svc = NationsService.of(level.getServer());
            final WorldState state = svc.state();
            ServiceKeeper.testToday = null;
            if (colony != null)
            {
                try
                {
                    if (watcher != null)
                    {
                        colony.getPackageManager().removeImportantColonyPlayer(watcher);
                    }
                    for (final ICitizenData d : List.copyOf(colony.getCitizenManager().getCitizens()))
                    {
                        d.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                        colony.getCitizenManager().removeCivilian(d);
                        state.religion.faiths.remove(d.getUUID().toString());
                    }
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] services: could not delete colony: {}", e.toString());
                }
            }
            state.settlements.remove(TOWN);
            state.nations.remove(AI);
            state.religion.states.remove(AI);
            state.religion.towns.remove(TOWN);
            state.ledgers.remove(AI);
            if (nextId > 0)
            {
                state.nextId = nextId;
            }
            ServiceKeeper.refresh(svc);
            for (final long[] f : forced)
            {
                level.setChunkForced((int) f[0], (int) f[1], false);
            }
            forced.clear();
            svc.markDirty();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 6000, batch = "colonynations_service")
    public static void servicesTakeAdherentsAndGiveThemBack(final GameTestHelper helper)
    {
        final Service sc = new Service(helper.getLevel());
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
