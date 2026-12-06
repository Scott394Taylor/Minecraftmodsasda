package com.aexm.colonyfreight.gametest;

import com.aexm.colonyfreight.ColonyFreight;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintTagUtils;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.ChangeStorage;
import com.ldtteam.structurize.util.ITickedWorldOperation;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.configuration.ServerConfiguration;
import com.minecolonies.api.util.CreativeBuildingStructureHandler;
import com.minecolonies.core.colony.buildings.modules.CourierAssignmentModule;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Builds a real MineColonies colony on the test server, step by step over server ticks: town hall, a Warehouse, courier
 * huts and "consumer" huts pasted from the Colonial style pack, then citizens, couriers and stock. Everything goes
 * through MineColonies' and Structurize's public classes, the same calls a creative paste makes.
 * <p>
 * The colony is kept ACTIVE by a {@link QuietPlayer} registered as its important player, with every colony chunk
 * force-loaded (MineColonies Colony#updateState: ACTIVE needs more than 40 loaded chunks and an important player).
 */
final class TestColony
{
    static final String PACK = "Colonial";
    private static final int PLACE_TIMEOUT = 12000;
    private static final int SPAWN_WAIT = 100;
    /** MineColonies initialColonySize for test colonies (chunks around the centre); the bench needs 21 building slots. */
    static final int CLAIM_CHUNKS = 10;
    /** Chunks force-loaded around the centre: the claim plus one. */
    private static final int FORCE_CHUNKS = CLAIM_CHUNKS + 1;

    /**
     * What to build. Consumer hut names are blueprint names without level, for example {@code "bakery"}. Extras are
     * {@code "pack|blueprint|level"} entries from any style pack, for example the Colony Freight Depot.
     */
    record Spec(String name, int centreX, int centreZ, int warehouseLevel, int courierHuts, List<String> consumerHuts, int citizens,
                List<String> extras)
    {
        Spec(final String name, final int centreX, final int centreZ, final int warehouseLevel, final int courierHuts,
             final List<String> consumerHuts, final int citizens)
        {
            this(name, centreX, centreZ, warehouseLevel, courierHuts, consumerHuts, citizens, List.of());
        }
    }

    enum Stage
    {
        PREPARE,
        PLACING,
        SETTLE,
        SPAWN,
        HIRE,
        READY,
        FAILED
    }

    /** Wraps Structurize's operation so we learn when it has finished (public interface, no Mixin). */
    private static final class Tracked implements ITickedWorldOperation
    {
        private final PlaceStructureOperation delegate;
        private volatile boolean done;

        Tracked(final PlaceStructureOperation delegate)
        {
            this.delegate = delegate;
        }

        @Override
        public boolean apply(final ServerLevel world)
        {
            final boolean finished = delegate.apply(world);
            if (finished)
            {
                done = true;
            }
            return finished;
        }

        @Override
        public @NotNull ChangeStorage getChangeStorage()
        {
            return delegate.getChangeStorage();
        }
    }

    /** One building to paste. */
    static final class Site
    {
        final String role;
        final String pack;
        final String blueprintName;
        final int level;
        Blueprint blueprint;
        String subPath;
        BlockPos anchor;
        BlockPos min;
        Tracked op;
        IBuilding building;

        Site(final String role, final String blueprintName, final int level)
        {
            this(role, PACK, blueprintName, level);
        }

        Site(final String role, final String pack, final String blueprintName, final int level)
        {
            this.role = role;
            this.pack = pack;
            this.blueprintName = blueprintName;
            this.level = level;
        }
    }

    final ServerLevel level;
    final Spec spec;
    final List<Site> sites = new ArrayList<>();
    final List<String> log = new ArrayList<>();
    Stage stage = Stage.PREPARE;
    String failure;
    long stageStart;
    private boolean spawned;
    IColony colony;
    FakePlayer owner;
    ServerPlayer watcher;
    IWareHouse warehouse;
    final List<IBuilding> courierHuts = new ArrayList<>();
    final List<IBuilding> consumers = new ArrayList<>();
    final List<IBuilding> extras = new ArrayList<>();
    final List<ICitizenData> couriers = new ArrayList<>();
    final List<ICitizenData> others = new ArrayList<>();

    TestColony(final ServerLevel level, final Spec spec)
    {
        this.level = level;
        this.spec = spec;
    }

    boolean ready()
    {
        return stage == Stage.READY;
    }

    boolean failed()
    {
        return stage == Stage.FAILED;
    }

    void note(final String line)
    {
        log.add(line);
        ColonyFreight.LOGGER.info("[colonyfreight-test] {}: {}", spec.name(), line);
    }

    private void fail(final String why)
    {
        failure = why;
        stage = Stage.FAILED;
        note("FAILED: " + why);
    }

    private void next(final Stage s, final long now)
    {
        stage = s;
        stageStart = now;
        note("stage " + s.name().toLowerCase(Locale.ROOT) + " at tick " + now);
    }

    void tick(final long now)
    {
        if (stage == Stage.READY || stage == Stage.FAILED)
        {
            return;
        }
        try
        {
            switch (stage)
            {
                case PREPARE -> prepare(now);
                case PLACING -> placing(now);
                case SETTLE -> settle(now);
                case SPAWN -> spawn(now);
                case HIRE -> hire(now);
                default -> {
                }
            }
        }
        catch (final RuntimeException e)
        {
            ColonyFreight.LOGGER.error("[colonyfreight-test] {} failed in stage {}", spec.name(), stage, e);
            fail(stage.name().toLowerCase(Locale.ROOT) + ": " + e);
        }
    }

    /** Game rules and MineColonies settings shared by every test colony; idempotent. */
    static void configureWorld(final ServerLevel level)
    {
        final GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(true, level.getServer());
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        final ServerConfiguration cfg = IMinecoloniesAPI.getInstance().getConfig().getServer();
        // Room for 21+ buildings of up to ~40 blocks; raids off so no colony loses citizens to barbarians during a run.
        cfg.initialColonySize.set(CLAIM_CHUNKS);
        cfg.enableColonyRaids.set(false);
    }

    private void prepare(final long now)
    {
        configureWorld(level);
        if (!StructurePacks.hasPack(PACK))
        {
            fail("structure pack '" + PACK + "' not found; packs: " + StructurePacks.getPackMetas().stream().map(m -> m.getName()).toList());
            return;
        }
        // Force-load the claim plus a margin, and load it now.
        final int ccx = spec.centreX() >> 4;
        final int ccz = spec.centreZ() >> 4;
        for (int dx = -FORCE_CHUNKS; dx <= FORCE_CHUNKS; dx++)
        {
            for (int dz = -FORCE_CHUNKS; dz <= FORCE_CHUNKS; dz++)
            {
                level.setChunkForced(ccx + dx, ccz + dz, true);
                level.getChunk(ccx + dx, ccz + dz);
            }
        }

        sites.add(new Site("townhall", "townhall", 1));
        sites.add(new Site("warehouse", "warehouse", spec.warehouseLevel()));
        // Courier huts and consumer huts alternate so both spread over near and far slots.
        final List<Site> rest = new ArrayList<>();
        final int n = Math.max(spec.courierHuts(), spec.consumerHuts().size());
        for (int i = 0; i < n; i++)
        {
            if (i < spec.consumerHuts().size())
            {
                rest.add(new Site("consumer", spec.consumerHuts().get(i), 1));
            }
            if (i < spec.courierHuts())
            {
                rest.add(new Site("courier", "courier", 1));
            }
        }
        sites.addAll(rest);
        for (final String e : spec.extras())
        {
            final String[] p = e.split("\\|");
            sites.add(new Site("extra", p[0], p[1], Integer.parseInt(p[2])));
        }

        int largest = 0;
        for (final Site s : sites)
        {
            final Path path = StructurePacks.findBlueprint(s.pack, s.blueprintName + s.level);
            if (path == null)
            {
                note("no blueprint " + s.blueprintName + s.level + " in " + s.pack);
                continue;
            }
            s.blueprint = StructurePacks.getBlueprint(s.pack, path, level.registryAccess());
            if (s.blueprint == null)
            {
                note("blueprint " + path + " did not load");
                continue;
            }
            s.subPath = StructurePacks.getStructurePack(s.pack).getSubPath(path);
            largest = Math.max(largest, Math.max(s.blueprint.getSizeX(), s.blueprint.getSizeZ()));
        }
        for (final Site s : sites)
        {
            if (s.blueprint == null && !"consumer".equals(s.role))
            {
                fail("required blueprint missing: " + s.blueprintName + s.level);
                return;
            }
        }
        sites.removeIf(s -> s.blueprint == null);

        // Grid layout: town hall in the centre, the rest in the nearest cells inside the claim.
        final int cell = largest + 4;
        final int claim = IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get() * 16 - 4;
        final List<int[]> slots = new ArrayList<>();
        for (int gx = -5; gx <= 5; gx++)
        {
            for (int gz = -5; gz <= 5; gz++)
            {
                if ((gx != 0 || gz != 0) && Math.hypot(gx, gz) * cell + cell / 2.0 <= claim)
                {
                    slots.add(new int[] {gx * cell, gz * cell});
                }
            }
        }
        slots.sort(Comparator.<int[]>comparingDouble(o -> Math.hypot(o[0], o[1])).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
        note("cell " + cell + " blocks, " + slots.size() + " slots for " + (sites.size() - 1) + " buildings");
        if (slots.size() < sites.size() - 1)
        {
            fail("not enough room: " + slots.size() + " slots");
            return;
        }
        int next = 0;
        for (final Site s : sites)
        {
            final int[] o = "townhall".equals(s.role) ? new int[] {0, 0} : slots.get(next++);
            anchor(s, spec.centreX() + o[0], spec.centreZ() + o[1]);
        }

        owner = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes(("colonyfreight-test-owner:" + spec.name()).getBytes(StandardCharsets.UTF_8)), "CFTestOwner"));
        final Site th = sites.get(0);
        colony = IColonyManager.getInstance().createColony(level, th.anchor, owner, spec.name(), PACK);
        if (colony == null)
        {
            fail("createColony returned null");
            return;
        }
        watcher = QuietPlayer.create(level, "CFTest" + colony.getID());
        colony.getPackageManager().addImportantColonyPlayer(watcher);
        setSetting(BuildingTownHall.AUTO_HIRING_MODE, false);
        setSetting(BuildingTownHall.MOVE_IN, false);
        note("colony " + colony.getID() + " created at " + th.anchor.toShortString());

        for (final Site s : sites)
        {
            s.blueprint.setRotationMirror(RotationMirror.NONE, level);
            final CreativeBuildingStructureHandler handler = new CreativeBuildingStructureHandler(level, s.anchor, s.blueprint, RotationMirror.NONE, true);
            s.op = new Tracked(new PlaceStructureOperation(new StructurePlacer(handler), owner));
            Manager.addToQueue(s.op);
        }
        next(Stage.PLACING, now);
    }

    private void setSetting(final com.minecolonies.api.colony.buildings.modules.settings.ISettingKey<BoolSetting> key, final boolean value)
    {
        final BoolSetting s = colony.getSettings().getSetting(key);
        if (s != null && s.getValue() != value)
        {
            s.trigger();
        }
    }

    /** Anchor for a blueprint centred on (cx, cz), on the surface, with dirt filled under it where the ground is lower. */
    private void anchor(final Site s, final int cx, final int cz)
    {
        final Blueprint bp = s.blueprint;
        final BlockPos off = bp.getPrimaryBlockOffset();
        final int minX = cx - bp.getSizeX() / 2;
        final int minZ = cz - bp.getSizeZ() / 2;
        final int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz) - 1;
        final int anchorY = ground + BlueprintTagUtils.getGroundAnchorOffset(bp, 1);
        final int bottom = anchorY - off.getY();
        final BlockState dirt = Blocks.DIRT.defaultBlockState();
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = minX; x < minX + bp.getSizeX(); x++)
        {
            for (int z = minZ; z < minZ + bp.getSizeZ(); z++)
            {
                final int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                for (int y = top + 1; y < bottom; y++)
                {
                    p.set(x, y, z);
                    if (level.getBlockState(p).canBeReplaced())
                    {
                        level.setBlock(p, dirt, 2);
                    }
                }
            }
        }
        s.min = new BlockPos(minX, bottom, minZ);
        s.anchor = new BlockPos(minX + off.getX(), anchorY, minZ + off.getZ());
    }

    private void placing(final long now)
    {
        final boolean done = sites.stream().allMatch(s -> s.op == null || s.op.done);
        if (done)
        {
            next(Stage.SETTLE, now);
        }
        else if (now - stageStart > PLACE_TIMEOUT)
        {
            fail("pasting did not finish in " + PLACE_TIMEOUT + " ticks");
        }
    }

    private void settle(final long now)
    {
        int placed = 0;
        for (final Site s : sites)
        {
            final IBuilding b = colony.getServerBuildingManager().getBuilding(s.anchor);
            if (b == null)
            {
                note(s.blueprintName + s.level + " at " + s.anchor.toShortString() + " did not register");
                continue;
            }
            if (b.getTileEntity() != null)
            {
                b.getTileEntity().setColony(colony);
            }
            b.setStructurePack(s.pack);
            b.setBlueprintPath(s.subPath);
            b.setBuildingLevel(s.level);
            b.setRotationMirror(RotationMirror.NONE);
            b.onUpgradeComplete(s.blueprint, s.level);
            // The paste ran before the hut block existed, so its blocks (racks, beds) were not registered with the
            // building; register them now, the same call CreativeBuildingStructureHandler#triggerSuccess makes.
            int registered = 0;
            final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = 0; x < s.blueprint.getSizeX(); x++)
            {
                for (int y = 0; y < s.blueprint.getSizeY(); y++)
                {
                    for (int z = 0; z < s.blueprint.getSizeZ(); z++)
                    {
                        p.set(s.min.getX() + x, s.min.getY() + y, s.min.getZ() + z);
                        final BlockState state = level.getBlockState(p);
                        if (!state.isAir() && (state.hasBlockEntity() || state.getBlock() instanceof net.minecraft.world.level.block.BedBlock))
                        {
                            b.registerBlockPosition(state, p.immutable(), level);
                            registered++;
                        }
                    }
                }
            }
            s.building = b;
            placed++;
            switch (s.role)
            {
                case "warehouse" -> warehouse = b instanceof IWareHouse wh ? wh : null;
                case "courier" -> courierHuts.add(b);
                case "consumer" -> consumers.add(b);
                case "extra" -> extras.add(b);
                default -> {
                }
            }
            note(s.blueprintName + s.level + " registered at " + s.anchor.toShortString() + " (" + registered + " blocks with data, "
                + b.getContainers().size() + " containers)");
        }
        note(placed + "/" + sites.size() + " buildings registered");
        if (warehouse == null)
        {
            fail("warehouse did not register");
            return;
        }
        if (courierHuts.size() < spec.courierHuts())
        {
            fail("only " + courierHuts.size() + "/" + spec.courierHuts() + " courier huts registered");
            return;
        }
        next(Stage.SPAWN, now);
    }

    private void spawn(final long now)
    {
        if (!spawned)
        {
            spawned = true;
            final BlockPos at = colony.getCenter();
            for (int i = 0; i < spec.citizens(); i++)
            {
                final ICitizenData d = colony.getCitizenManager().createAndRegisterCivilianData();
                d.setGenderAndGenerateName(i % 2 == 0);
                colony.getCitizenManager().spawnOrCreateCivilian(d, level, List.of(at), true);
            }
            note("spawned " + spec.citizens() + " citizens");
            return;
        }
        if (now - stageStart >= SPAWN_WAIT)
        {
            final long alive = colony.getCitizenManager().getCitizens().stream().filter(c -> c.getEntity().isPresent()).count();
            note(colony.getCitizenManager().getCitizens().size() + " citizens, " + alive + " with an entity");
            next(Stage.HIRE, now);
        }
    }

    private void hire(final long now)
    {
        final List<ICitizenData> all = new ArrayList<>(colony.getCitizenManager().getCitizens());
        all.sort(Comparator.comparingInt(ICitizenData::getId));
        final CourierAssignmentModule whCouriers = warehouse.getModule(CourierAssignmentModule.class);
        int c = 0;
        for (final ICitizenData d : all)
        {
            if (c < courierHuts.size())
            {
                final IBuilding hut = courierHuts.get(c);
                final WorkerBuildingModule work = hut.getModule(WorkerBuildingModule.class);
                if (work != null && work.assignCitizen(d))
                {
                    if (whCouriers != null)
                    {
                        whCouriers.assignCitizen(d);
                    }
                    couriers.add(d);
                    c++;
                    continue;
                }
                note("could not hire citizen " + d.getId() + " at courier hut " + hut.getPosition().toShortString());
            }
            others.add(d);
        }
        note(couriers.size() + " couriers hired, warehouse lists " + (whCouriers == null ? "no module" : whCouriers.getAssignedCitizen().size()));
        if (couriers.size() < spec.courierHuts())
        {
            fail("only " + couriers.size() + " couriers hired");
            return;
        }
        next(Stage.READY, now);
    }

    /** Removes the colony's important player and the forced chunks (best effort, for tests that share a server). */
    void release()
    {
        if (colony != null && watcher != null)
        {
            colony.getPackageManager().removeImportantColonyPlayer(watcher);
        }
        final int ccx = spec.centreX() >> 4;
        final int ccz = spec.centreZ() >> 4;
        for (int dx = -FORCE_CHUNKS; dx <= FORCE_CHUNKS; dx++)
        {
            for (int dz = -FORCE_CHUNKS; dz <= FORCE_CHUNKS; dz++)
            {
                level.setChunkForced(ccx + dx, ccz + dz, false);
            }
        }
    }
}
