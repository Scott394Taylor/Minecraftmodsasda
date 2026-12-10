package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.Provisioner;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.ServiceKeeper;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.provision.JobKit;
import com.aexm.colonynations.religion.Services;
import com.aexm.colonynations.settlement.FarmFields;
import com.aexm.colonynations.settlement.Layout;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.colony.requestsystem.requestable.Tool;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.equipment.registry.EquipmentTypeEntry;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.minecolonies.core.datalistener.DiseasesListener;
import com.minecolonies.core.datalistener.model.Disease;
import com.minecolonies.core.colony.buildings.modules.BuildingExtensionsModule;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * In-game test for tools and planting in AI towns (docs/16-tools-and-planting.md). One scenario, step by step over
 * server ticks, on a real colony at (29000, 3000):
 * <ol>
 *   <li><b>Found</b>: an AI village (Caledonia style, whose farmer huts have no field of their own) is founded and a
 *       {@link QuietPlayer} becomes its important player, so it is ACTIVE and awake. Citizens move in faster than
 *       normal (town life every 200 ticks, 10 per run) so the jobs fill up.</li>
 *   <li><b>Tools</b>: every worker whose job has a kit ({@link JobKit}) carries each of its tools at a level its hut
 *       allows; at least a forester and a farmer must be among them. A tool request (shears for the forester, which
 *       its kit does not have) is filled within one provisioning run.</li>
 *   <li><b>Player colonies</b>: the same town marked as player-owned gets nothing.</li>
 *   <li><b>Fields</b>: a farm field is laid out next to the farmer, registered, seeded and claimed by the farmer.</li>
 *   <li><b>Planting</b>: crops grow on that field within {@link #CROP_DAYS} colony days (the farmer tilled and
 *       planted it with seeds handed over on request).</li>
 *   <li><b>Saplings</b>: with oaks grown next to the forester's hut (the test world is flat and treeless), the
 *       forester is handed a sapling of the tree it picks.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] provision} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProvisionGameTests
{
    private static final int X = 29000;
    private static final int Z = 3000;
    private static final int FORCE_CHUNKS = 12;
    /**
     * WAIT_CROPS: colony days the farmer gets to hoe and plant its new field. MineColonies works a field at most once per
     * colony day: a finished pass ends the visit and records the day ({@code EntityAIWorkFarmer#workAtField} calls
     * {@code BuildingExtensionsModule#resetCurrentExtension}), and {@code getBuildingExtensionToWorkOn} skips a field
     * worked today. Hoeing a fresh field is one pass and planting the next, so planting comes a colony day after hoeing
     * ends. Hoeing 80 blocks takes most of a working day, and MineColonies' afternoon leisure can stop it, so it may end on
     * the second day; planting is then on the third (issue 24: every 36000-tick failure since PR 26 was a field hoed
     * on day 1 and waiting for day 2). Three colony days: day 0 and day 1 to hoe, day 2 to plant.
     */
    private static final int CROP_DAYS = 3;
    /** WAIT_CROPS also ends after this many ticks, in case the colony day stops counting (three days and a margin). */
    private static final int CROP_TICKS = CROP_DAYS * 24000 + 2000;

    private ProvisionGameTests()
    {
    }

    private enum Stage
    {
        FOUND,
        WAIT_FOUNDED,
        WAIT_WORKERS,
        TOOL_REQUEST,
        WAIT_TOOL_REQUEST,
        WAIT_FIELD,
        WAIT_CROPS,
        TREES,
        WAIT_SAPLING,
        SICK,
        WAIT_CURED,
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
        Settlement town;
        IColony colony;
        ServerPlayer watcher;
        ICitizenData forester;
        IToken<?> shearsRequest;
        FarmField field;
        IBuilding farmerHut;
        ICitizenData patient;
        int curesBefore;
        int townLifeBefore;
        int newPerRunBefore;
        int saplingsBefore;
        /** The colony day WAIT_CROPS started on. */
        int cropsDay;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] provision: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            finish();
        }

        void next(final Stage s)
        {
            stage = s;
            stageStart = level.getGameTime();
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        void finish()
        {
            if (townLifeBefore > 0)
            {
                NationsConfig.TOWN_LIFE_INTERVAL.set(townLifeBefore);
                NationsConfig.NEW_CITIZENS_PER_RUN.set(newPerRunBefore);
                townLifeBefore = 0;
            }
            if (colony != null && watcher != null)
            {
                colony.getPackageManager().removeImportantColonyPlayer(watcher);
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            ServiceKeeper.testToday = null;
            NationsGameTests.undrive(this);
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
                ColonyNations.LOGGER.error("[colonynations-test] provision step {} threw", stage, e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND -> {
                    final GameRules rules = level.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
                    // Citizens work by day, so how long hoeing and planting take depends on the hour this batch starts at,
                    // and that depends on the batches that ran before it. Start at dawn, so WAIT_CROPS's limit (CROP_DAYS
                    // colony days) means the same in every run; the hour found is logged.
                    final long hour = level.getDayTime() % 24000L;
                    level.setDayTime(level.getDayTime() - hour + 24000L);
                    note("day time at batch start was " + hour + " of 24000; set to dawn; " + (level.isRaining() ? "raining" : "clear") + "; handed out by earlier batches "
                        + Provisioner.totals());
                    check(Provisioner.enabled() && NationsConfig.PROVIDE_TOOLS.get() && NationsConfig.AI_PLANTING.get(),
                        "tools or planting are turned off in the config");
                    forceLoad(X, Z, FORCE_CHUNKS);
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, X, Z);
                    town = Founding.found(svc.state(), content, new SitePlanner.Site(X >> 10, Z >> 10, X, Z, 91L), level.dimension().location().toString(),
                        y, TerrainProbe.biomeTags(level, X, y, Z), NationsConfig.foundingSettings());
                    check(town != null, "no culture fits the test biome");
                    Founding.applyTemplate(town, content, SettlementTier.VILLAGE);
                    town.stylePack = "Caledonia";
                    // Religion (spec 07) design 16: on a festival day (a 10-hour custom) adherents spend the working day at the
                    // service, so WAIT_CROPS's limit (colony days of work) would depend on the religious calendar (it failed twice on
                    // PR 76 when day 1 was a festival). This test is about tools and planting: no services in its village.
                    ServiceKeeper.testToday = Map.of(town.id, Services.Today.NONE);
                    svc.markDirty();
                    final String r = svc.materializer().forceStart(svc, town, svc.ticks());
                    note("village = " + town.name + " (" + town.id + "), forceStart: " + r);
                    check("started".equals(r), "founding did not start: " + r);
                    next(Stage.WAIT_FOUNDED);
                }
                case WAIT_FOUNDED -> {
                    if (town.state != SettlementState.REAL)
                    {
                        check(waited() <= 20000, "village not founded after 20000 ticks, state " + town.state + ", blocked " + town.blockedReason);
                        return;
                    }
                    colony = RealColonies.colony(town);
                    check(colony != null, "no colony");
                    check(!town.playerOwned, "the village is player-owned");
                    final List<String> missing = town.buildings.stream().filter(b -> !b.placed).map(b -> b.type).toList();
                    note("founded as colony " + colony.getID() + " in style " + town.stylePack + "; not placed: " + missing);
                    check(!missing.contains("farmer") && !missing.contains("lumberjack"), "farmer or forester hut not placed");
                    townLifeBefore = NationsConfig.TOWN_LIFE_INTERVAL.get();
                    newPerRunBefore = NationsConfig.NEW_CITIZENS_PER_RUN.get();
                    NationsConfig.TOWN_LIFE_INTERVAL.set(200);
                    NationsConfig.NEW_CITIZENS_PER_RUN.set(10);
                    watcher = QuietPlayer.create(level, "CNProvision" + colony.getID());
                    colony.getPackageManager().addImportantColonyPlayer(watcher);
                    next(Stage.WAIT_WORKERS);
                }
                case WAIT_WORKERS -> {
                    final List<String> lacking = new ArrayList<>();
                    final List<String> equipped = new ArrayList<>();
                    boolean farmer = false;
                    forester = null;
                    for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                    {
                        final IBuilding work = c.getWorkBuilding();
                        if (work == null || c.getJob() == null)
                        {
                            continue;
                        }
                        final String job = c.getJob().getJobRegistryEntry().getKey().getPath();
                        final List<String> kit = JobKit.forJob(job);
                        if (kit.isEmpty())
                        {
                            continue;
                        }
                        final int max = work.getMaxEquipmentLevel();
                        boolean ok = true;
                        for (final String id : kit)
                        {
                            final EquipmentTypeEntry type = IMinecoloniesAPI.getInstance().getEquipmentTypeRegistry()
                                .get(ResourceLocation.fromNamespaceAndPath("minecolonies", id));
                            if (type == null || !InventoryUtils.isEquipmentInItemHandler(c.getInventory(), type, 0, max))
                            {
                                ok = false;
                                lacking.add(job + " " + c.getName() + " has no " + id + " (hut max " + max + ")");
                            }
                        }
                        if (ok)
                        {
                            equipped.add(job + " " + c.getName() + " " + tools(c));
                            farmer |= "farmer".equals(job);
                            if ("lumberjack".equals(job))
                            {
                                forester = c;
                            }
                        }
                    }
                    final boolean done = lacking.isEmpty() && farmer && forester != null;
                    if (!done)
                    {
                        if (waited() % 2000 == 0)
                        {
                            note("waiting for equipped workers: active " + colony.isActive() + ", awake " + svc.isAwake(town.id) + ", citizens "
                                + colony.getCitizenManager().getCurrentCitizenCount() + ", equipped " + equipped + ", lacking " + lacking);
                        }
                        check(waited() <= 24000, "after 24000 ticks: equipped " + equipped + ", lacking " + lacking + ", citizens "
                            + colony.getCitizenManager().getCurrentCitizenCount() + ", active " + colony.isActive());
                        return;
                    }
                    note("every worker carries its tools: " + equipped + "; handed out so far " + Provisioner.totals());
                    next(Stage.TOOL_REQUEST);
                }
                case TOOL_REQUEST -> {
                    final IBuilding work = forester.getWorkBuilding();
                    shearsRequest = forester.createRequest(new Tool(ModEquipmentTypes.shears.get(), 0, work.getMaxEquipmentLevel()));
                    check(shearsRequest != null, "could not create the shears request");
                    note("forester " + forester.getName() + " asked for shears");
                    next(Stage.WAIT_TOOL_REQUEST);
                }
                case WAIT_TOOL_REQUEST -> {
                    final IBuilding work = forester.getWorkBuilding();
                    final boolean open = work.getOpenRequests(forester.getId()).stream().anyMatch(r -> r.getId().equals(shearsRequest));
                    final boolean has = InventoryUtils.isEquipmentInItemHandler(forester.getInventory(), ModEquipmentTypes.shears.get(), 0,
                        work.getMaxEquipmentLevel());
                    if (open || !has)
                    {
                        check(waited() <= NationsConfig.PROVISION_INTERVAL.get() * 2L + 40, "shears request still open " + open + ", has shears " + has
                            + " after " + waited() + " ticks");
                        return;
                    }
                    note("shears handed over in " + waited() + " ticks, forester now has " + tools(forester));

                    // A player's colony is never provisioned: the same town marked player-owned gets nothing.
                    town.playerOwned = true;
                    final Provisioner.Result none = Provisioner.runSafely(svc, town);
                    town.playerOwned = false;
                    check(none.total() == 0, "a player-owned town was provisioned: " + none);
                    note("player-owned town: nothing handed out");
                    next(Stage.WAIT_FIELD);
                }
                case WAIT_FIELD -> {
                    final List<FarmField> fields = FarmFields.all(colony);
                    farmerHut = null;
                    for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
                    {
                        if (b.getBuildingType() != null && "farmer".equals(b.getBuildingType().getRegistryName().getPath()))
                        {
                            farmerHut = b;
                        }
                    }
                    check(farmerHut != null, "no farmer hut");
                    field = null;
                    for (final FarmField f : fields)
                    {
                        if (farmerHut.getID().equals(f.getBuildingId()) && !f.getSeed().isEmpty())
                        {
                            field = f;
                        }
                    }
                    if (field == null)
                    {
                        if (waited() % 2000 == 0)
                        {
                            note("waiting for a field: " + fields.size() + " field(s) " + describe(fields) + ", laying out " + svc.fieldPlots().describe());
                        }
                        check(waited() <= 20000, "no seeded field claimed by the farmer after 20000 ticks: " + describe(fields) + ", laying out "
                            + svc.fieldPlots().describe());
                        return;
                    }
                    note("farmer at " + farmerHut.getPosition().toShortString() + " works field at " + field.getPosition().toShortString() + " growing "
                        + field.getSeed().getHoverName().getString() + "; fields laid out " + svc.fieldPlots().laid() + ", all fields " + describe(fields));
                    // Caledonia's farmer huts have no field of their own: this one was laid out by FieldPlots.
                    check(svc.fieldPlots().laid() >= 1, "the farmer has a field but FieldPlots laid out none");
                    cropsDay = colony.getDay();
                    next(Stage.WAIT_CROPS);
                }
                case WAIT_CROPS -> {
                    final int crops = crops(field);
                    if (crops == 0)
                    {
                        if (waited() % 1000 == 0)
                        {
                            note("waiting for crops on " + field.getPosition().toShortString() + ": stage " + field.getFieldStage() + ", handed out "
                                + Provisioner.totals() + "; " + farmerState());
                        }
                        final int days = colony.getDay() - cropsDay;
                        if (days >= CROP_DAYS || waited() > CROP_TICKS)
                        {
                            note("citizens at the time of failure: " + citizens());
                            check(false, "nothing planted on the field after " + days + " colony day(s), " + waited() + " ticks (stage "
                                + field.getFieldStage() + "), handed out " + Provisioner.totals() + "; " + farmerState());
                        }
                        return;
                    }
                    final Provisioner.Result t = Provisioner.totals();
                    note(crops + " crop block(s) on the field after " + waited() + " ticks, on colony day " + (colony.getDay() - cropsDay) + " of the stage; handed out "
                        + t + "; " + farmerState());
                    check(t.plantRequests() > 0, "crops grew but no seed request was filled: " + t);
                    next(Stage.TREES);
                }
                case TREES -> {
                    // The test world is flat and treeless: grow a few oaks next to the forester's hut.
                    final BlockPos hut = forester.getWorkBuilding().getPosition();
                    int grown = 0;
                    for (final int[] d : new int[][] {{16, 0}, {-16, 0}, {0, 16}, {0, -16}, {14, 14}, {-14, -14}, {14, -14}, {-14, 14}})
                    {
                        final int x = hut.getX() + d[0];
                        final int z = hut.getZ() + d[1];
                        final BlockPos p = new BlockPos(x, TerrainProbe.groundTop(level, x, z) + 1, z);
                        if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).is(BlockTags.DIRT))
                        {
                            continue;
                        }
                        level.setBlock(p, Blocks.OAK_SAPLING.defaultBlockState(), 3);
                        for (int i = 0; i < 4 && level.getBlockState(p).is(Blocks.OAK_SAPLING); i++)
                        {
                            ((SaplingBlock) Blocks.OAK_SAPLING).advanceTree(level, p, level.getBlockState(p), level.random);
                        }
                        if (level.getBlockState(p).is(BlockTags.LOGS))
                        {
                            grown++;
                        }
                    }
                    check(grown > 0, "no oak could be grown next to the forester's hut at " + hut.toShortString());
                    saplingsBefore = Provisioner.totals().saplings();
                    note(grown + " oak(s) grown next to the forester's hut at " + hut.toShortString());
                    next(Stage.WAIT_SAPLING);
                }
                case WAIT_SAPLING -> {
                    final int given = Provisioner.totals().saplings() - saplingsBefore;
                    if (given <= 0)
                    {
                        if (waited() % 2000 == 0)
                        {
                            note("waiting for the forester to pick a tree: " + tools(forester) + ", status " + forester.getJobStatus());
                        }
                        check(waited() <= 24000, "no sapling handed to the forester after 24000 ticks; it carries " + tools(forester));
                        return;
                    }
                    note(given + " sapling(s) handed to the forester after " + waited() + " ticks; handed out " + Provisioner.totals());
                    next(Stage.SICK);
                }
                case SICK -> {
                    // MineColonies makes a citizen sick at random (CitizenDiseaseHandler#update). An AI town has no hospital,
                    // and without one a sick citizen wanders until it carries its cure (EntityAISickTask#searchHospital).
                    final Disease disease = DiseasesListener.getRandomDisease(level.random);
                    check(disease != null, "MineColonies has no diseases loaded");
                    // setDisease refuses a citizen that is immune or while the colony is small. A citizen that fell sick by
                    // itself earlier in the run and was handed its cure stays immune for 45 minutes or more (MineColonies
                    // CitizenDiseaseHandler#cure), far longer than this step waits, so every healthy citizen is tried, not
                    // only the first one (CI run 2026-12-06, job 146278212438: the farmer had been cured and was the first).
                    patient = null;
                    int healthy = 0;
                    for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                    {
                        if (patient == null && c.getEntity().isPresent() && !c.getCitizenDiseaseHandler().isSick())
                        {
                            healthy++;
                            if (c.getCitizenDiseaseHandler().setDisease(disease))
                            {
                                patient = c;
                            }
                        }
                    }
                    if (patient == null)
                    {
                        check(healthy > 0 || waited() <= 2000, "no citizen to make sick");
                        check(waited() <= 2000, "none of the " + healthy + " healthy citizens can be made sick");
                        return;
                    }
                    curesBefore = Provisioner.totals().cures();
                    note(patient.getName() + " made sick with " + disease.name().getString() + ", cure " + disease.getCureString().getString());
                    next(Stage.WAIT_CURED);
                }
                case WAIT_CURED -> {
                    if (patient.getCitizenDiseaseHandler().isSick())
                    {
                        if (waited() % 400 == 0)
                        {
                            note("waiting for " + patient.getName() + " to be cured; cures handed out " + (Provisioner.totals().cures() - curesBefore));
                        }
                        check(waited() <= 3000, patient.getName() + " still sick after 3000 ticks; cures handed out "
                            + (Provisioner.totals().cures() - curesBefore));
                        return;
                    }
                    check(Provisioner.totals().cures() > curesBefore, patient.getName() + " got well without being handed a cure");
                    note(patient.getName() + " cured after " + waited() + " ticks; handed out " + Provisioner.totals());
                    next(Stage.DONE);
                    finish();
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        /** What the farmer is doing right now, for the log (issue 24: why planting sometimes takes more than a day and a half). */
        private String farmerState()
        {
            final StringBuilder sb = new StringBuilder("hour " + level.getDayTime() % 24000L + ", colony day " + colony.getDay() + ", farmland "
                + farmland(field) + (level.isRaining() ? ", RAINING" : "") + (level.isThundering() ? ", THUNDER" : "") + ", " + fieldWork());
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                if (farmerHut == null || c.getWorkBuilding() == null || !farmerHut.getID().equals(c.getWorkBuilding().getID()))
                {
                    continue;
                }
                sb.append(", farmer ").append(c.getId()).append(' ').append(c.getName())
                    .append(" stamina ").append(c.getCitizenSkillHandler().getLevel(Skill.Stamina))
                    .append(" job ").append(c.getJobStatus())
                    .append(" ai ").append(c.getJob() == null || c.getJob().getWorkerAI() == null ? "none" : String.valueOf(c.getJob().getWorkerAI().getState()))
                    .append(" food ").append(String.format(Locale.ROOT, "%.1f", c.getSaturation()))
                    .append(c.isAsleep() ? " asleep" : "")
                    .append(c.getCitizenDiseaseHandler().isSick() ? " SICK" : "")
                    .append(c.getCitizenMournHandler().isMourning() ? " MOURNING" : "")
                    .append(" leisure ").append(c.getLeisureTime())
                    .append(c.getEntity().map(e -> " at " + e.blockPosition().toShortString() + " mind "
                        + (e instanceof EntityCitizen ec ? String.valueOf(ec.getCitizenAI().getState()) : "?")).orElse(" no entity"));
            }
            return sb.toString();
        }

        /** Every citizen's job, AI state, place and needs, for the failure message. */
        private String citizens()
        {
            final StringBuilder sb = new StringBuilder();
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                sb.append("\n  ").append(c.getId()).append(' ').append(c.getName())
                    .append(" job ").append(c.getJob() == null ? "none" : c.getJob().getClass().getSimpleName())
                    .append(" status ").append(c.getJobStatus())
                    .append(" ai ").append(c.getJob() == null || c.getJob().getWorkerAI() == null ? "none" : String.valueOf(c.getJob().getWorkerAI().getState()))
                    .append(" food ").append(String.format(Locale.ROOT, "%.1f", c.getSaturation()))
                    .append(c.isAsleep() ? " asleep" : "").append(c.getCitizenDiseaseHandler().isSick() ? " SICK" : "")
                    .append(c.getEntity().map(e -> " at " + e.blockPosition().toShortString() + " mind "
                        + (e instanceof EntityCitizen ec ? String.valueOf(ec.getCitizenAI().getState()) : "?")).orElse(" no entity"));
            }
            return sb.toString();
        }

        /**
         * Which field the farmer hut is working on (MineColonies works a field at most once per colony day,
         * {@code BuildingExtensionsModule#getBuildingExtensionToWorkOn}).
         */
        private String fieldWork()
        {
            if (farmerHut == null)
            {
                return "no farmer hut";
            }
            final BuildingExtensionsModule module;
            try
            {
                module = farmerHut.getModule(BuildingExtensionsModule.class);
            }
            catch (final RuntimeException e)
            {
                return "no field module (" + e.getClass().getSimpleName() + ")";
            }
            if (module == null)
            {
                return "no field module";
            }
            final IBuildingExtension current = module.getCurrentExtension();
            return "current field " + (current == null ? "none" : current.getPosition().toShortString()) + ", owned " + module.getOwnedExtensions().size();
        }

        /** Tilled blocks on the field so far. */
        private int farmland(final FarmField f)
        {
            final Layout.Box box = FarmFields.box(f);
            final int y = f.getPosition().getY();
            int n = 0;
            final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = box.minX(); x <= box.maxX(); x++)
            {
                for (int z = box.minZ(); z <= box.maxZ(); z++)
                {
                    for (int dy = -2; dy <= 2; dy++)
                    {
                        if (level.getBlockState(p.set(x, y + dy, z)).is(Blocks.FARMLAND))
                        {
                            n++;
                        }
                    }
                }
            }
            return n;
        }

        private int crops(final FarmField f)
        {
            final Layout.Box box = FarmFields.box(f);
            final int y = f.getPosition().getY();
            int n = 0;
            final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = box.minX(); x <= box.maxX(); x++)
            {
                for (int z = box.minZ(); z <= box.maxZ(); z++)
                {
                    for (int dy = -2; dy <= 2; dy++)
                    {
                        if (level.getBlockState(p.set(x, y + dy, z)).getBlock() instanceof CropBlock)
                        {
                            n++;
                        }
                    }
                }
            }
            return n;
        }

        private static String describe(final List<FarmField> fields)
        {
            final List<String> out = new ArrayList<>();
            for (final FarmField f : fields)
            {
                out.add(f.getPosition().toShortString() + (f.getSeed().isEmpty() ? " no seed" : " " + f.getSeed().getHoverName().getString())
                    + (f.getBuildingId() == null ? " free" : " of " + f.getBuildingId().toShortString()));
            }
            return out.toString();
        }

        private static String tools(final ICitizenData c)
        {
            final List<String> out = new ArrayList<>();
            for (int i = 0; i < c.getInventory().getSlots(); i++)
            {
                final ItemStack s = c.getInventory().getStackInSlot(i);
                if (!s.isEmpty() && s.getMaxDamage() > 0)
                {
                    out.add(s.getHoverName().getString());
                }
            }
            return out.toString();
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

    /** Tools always on hand and planting in AI towns (Scott, 2026-12-06). */
    @GameTest(template = "empty", timeoutTicks = 150000, batch = "colonynations_provision")
    public static void toolsAndPlanting(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(150000);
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
