package com.aexm.colonynations.settlement;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.BuildingProfile;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.util.CreativeBuildingStructureHandler;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Phase 2 hand-off on wake (docs/01-architecture.md section 3, docs/11-phase-2.md): while a player is near a real AI
 * town, the buildings its abstract record gained while nobody was there are built for real.
 * <ul>
 *   <li>Steps come from {@link HandOff#plan} (record vs. real colony), ordered by {@link HandOff#ordered}: Town Hall
 *       upgrades first, then other upgrades, then new buildings; at most {@code buildStepsPerBatch} per batch, one
 *       batch at a time for the whole server.</li>
 *   <li>Upgrade: the next-level blueprint of the same path in the building's own style pack (fallback: the town's
 *       packs by name) is pasted over the building at its anchor and rotation.</li>
 *   <li>New building: the nearest free plot inside the colony's claimed, loaded chunks on flat dry ground
 *       ({@link Layout}); if none, the record stays unplaced and is tried again when the claim has grown.</li>
 *   <li>After the paste, the building gets pack, blueprint path, level and {@code onUpgradeComplete} (which also
 *       claims chunks around it), the same calls as founding and MineColonies' own creative paste.</li>
 * </ul>
 * A town where nothing could be done is not looked at again for 5 minutes. On a town's first wake after updating from
 * 0.1.0-phase1, its buildings' beds, racks and workstations are registered once ({@link BlockRegistration}).
 */
public final class Construction
{
    private static final long RESOLVE_TIMEOUT = 1200;
    private static final long PLACE_TIMEOUT = 12000;
    private static final long IDLE_COOLDOWN = 6000;
    private static final int CHECK_EVERY = 100;
    /** New buildings go at most this far from the Town Hall (the claim decides the rest). */
    private static final int MAX_RADIUS = 160;

    private enum Phase
    {
        RESOLVING,
        PLACING
    }

    private static final class Work
    {
        final HandOff.Step step;
        final BuildingRecord record;
        final int level;
        IBuilding building;
        CompletableFuture<Materializer.Resolved> future;
        Materializer.Resolved resolved;
        BlockPos anchor;
        RotationMirror rotation = RotationMirror.NONE;
        Materializer.TrackedOperation op;

        Work(final HandOff.Step step, final BuildingRecord record, final int level)
        {
            this.step = step;
            this.record = record;
            this.level = level;
        }
    }

    private static final class Batch
    {
        final Settlement settlement;
        final IColony colony;
        final ServerLevel level;
        final List<Work> work = new ArrayList<>();
        final List<BlockPos> filled = new ArrayList<>();
        Phase phase = Phase.RESOLVING;
        long phaseStart;

        Batch(final Settlement settlement, final IColony colony, final ServerLevel level, final long now)
        {
            this.settlement = settlement;
            this.colony = colony;
            this.level = level;
            this.phaseStart = now;
        }
    }

    private Batch batch;
    private final Map<String, Long> idleUntil = new HashMap<>();
    private int built;

    public boolean busy()
    {
        return batch != null;
    }

    /** Status line for {@code /colonynations status}. */
    public String describe()
    {
        return batch == null ? "idle, " + built + " built" : batch.settlement.name + " " + batch.phase.name().toLowerCase(Locale.ROOT)
            + " (" + batch.work.size() + " step(s))";
    }

    /** Forget cooldowns (command and tests: look at every awake town on the next check). */
    public void wakeAll()
    {
        idleUntil.clear();
    }

    public void tick(final NationsService service, final Set<String> awake, final long now)
    {
        if (!NationsConfig.APPLY_GROWTH.get())
        {
            return;
        }
        try
        {
            if (batch != null)
            {
                advance(service, now);
                return;
            }
            if (now % CHECK_EVERY != 0)
            {
                return;
            }
            for (final String id : List.copyOf(awake))
            {
                final Long until = idleUntil.get(id);
                if (until != null && now < until)
                {
                    continue;
                }
                final Settlement s = service.state().settlement(id);
                if (s == null || s.playerOwned || s.state != SettlementState.REAL)
                {
                    continue;
                }
                final IColony colony = RealColonies.colony(s);
                if (colony == null || !colony.isActive() || !(colony.getWorld() instanceof ServerLevel level))
                {
                    continue;
                }
                if (!s.blocksRegistered)
                {
                    repairRegistrations(service, s, colony, level);
                }
                if (start(service, s, colony, level, now))
                {
                    return;
                }
                idleUntil.put(id, now + IDLE_COOLDOWN);
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] building on wake failed", e);
            if (batch != null)
            {
                idleUntil.put(batch.settlement.id, now + IDLE_COOLDOWN);
            }
            batch = null;
        }
    }

    /** Towns founded by 0.1.0-phase1: register beds, racks and workstations of every building once (BlockRegistration). */
    private static void repairRegistrations(final NationsService service, final Settlement s, final IColony colony, final ServerLevel level)
    {
        int n = 0;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            n += BlockRegistration.corners(level, b);
        }
        s.blocksRegistered = true;
        service.markDirty();
        ColonyNations.LOGGER.info("[colonynations] {}: registered {} bed/storage/workstation block(s) with its buildings", s.name, n);
    }

    private boolean start(final NationsService service, final Settlement s, final IColony colony, final ServerLevel level, final long now)
    {
        final List<HandOff.Step> steps = HandOff.ordered(HandOff.plan(s, RealColonies.snapshot(service.state(), colony, s)));
        if (steps.isEmpty())
        {
            return false;
        }
        final Content content = service.content();
        final Nation nation = service.state().nation(s.nation);
        final CultureDef culture = nation == null ? null : content.cultures.get(nation.culture);
        final List<String> packs = Materializer.packs(s, culture);
        final Batch b = new Batch(s, colony, level, now);
        final int max = NationsConfig.BUILD_STEPS_PER_BATCH.get();
        for (final HandOff.Step step : steps)
        {
            if (b.work.size() >= max)
            {
                break;
            }
            final BuildingRecord record = s.buildings.get(step.index());
            final BuildingProfile profile = content.buildings.get(record.type);
            final String base = profile == null || profile.blueprint == null ? record.type : profile.blueprint;
            final Work w = new Work(step, record, Math.max(1, Math.min(5, step.toLevel())));
            if (step.action() == HandOff.Action.UPGRADE)
            {
                final IBuilding building = realBuilding(colony, s, record);
                if (building == null || building.getBuildingLevel() >= w.level)
                {
                    continue;
                }
                w.building = building;
                w.anchor = building.getPosition();
                w.rotation = building.getRotationMirror() == null ? RotationMirror.NONE : building.getRotationMirror();
                w.future = upgradeBlueprint(building, packs, base, w.level, level);
            }
            else
            {
                if (packs.isEmpty())
                {
                    continue;
                }
                // Religion (spec 07 Phase 2a): a temple's blueprint comes from the temple packs (Materializer.templeBlueprint).
                // Capitals (design 15.25): a capital hut's blueprint comes from the capital pack of the town's style.
                final String hut = com.aexm.colonynations.capital.CapitalHuts.hutOfType(record.type);
                w.future = com.aexm.colonynations.religion.Temples.TYPE.equals(record.type)
                    ? Materializer.templeBlueprint(content, service.state(), nation, w.level, level)
                    : hut != null ? CapitalKitBlueprints.future(nation, s.stylePack != null ? s.stylePack : packs.get(0), hut, w.level, level)
                    : Materializer.resolve(packs, 0, base + w.level, level);
            }
            b.work.add(w);
        }
        if (b.work.isEmpty())
        {
            return false;
        }
        batch = b;
        ColonyNations.LOGGER.info("[colonynations] {} is catching up: {} of {} build step(s) this batch", s.name, b.work.size(), steps.size());
        return true;
    }

    /** The real building a placed record stands for (same type and position relative to the town centre). */
    private static IBuilding realBuilding(final IColony colony, final Settlement s, final BuildingRecord record)
    {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingType() != null && record.type.equals(b.getBuildingType().getRegistryName().getPath())
                && b.getPosition().getX() - s.x == record.dx && b.getPosition().getZ() - s.z == record.dz)
            {
                return b;
            }
        }
        return null;
    }

    private static CompletableFuture<Materializer.Resolved> upgradeBlueprint(final IBuilding building, final List<String> packs, final String base,
                                                                             final int toLevel, final ServerLevel level)
    {
        final String pack = building.getStructurePack();
        final String path = HandOff.upgradedPath(building.getBlueprintPath(), toLevel);
        final List<String> fallback = new ArrayList<>();
        if (pack != null && StructurePacks.hasPack(pack))
        {
            fallback.add(pack);
        }
        for (final String p : packs)
        {
            if (!fallback.contains(p))
            {
                fallback.add(p);
            }
        }
        if (pack == null || path == null || !StructurePacks.hasPack(pack))
        {
            return Materializer.resolve(fallback, 0, base + toLevel, level);
        }
        return StructurePacks.getBlueprintFuture(pack, path, true, level.registryAccess())
            .handle((bp, err) -> err == null && bp != null ? new Materializer.Resolved(pack, path, bp) : null)
            .thenCompose(r -> r != null ? CompletableFuture.completedFuture(r) : Materializer.resolve(fallback, 0, base + toLevel, level));
    }

    private void advance(final NationsService service, final long now)
    {
        final Batch b = batch;
        if (RealColonies.colony(b.settlement) != b.colony || b.settlement.state != SettlementState.REAL)
        {
            batch = null;
            return;
        }
        switch (b.phase)
        {
            case RESOLVING -> {
                final boolean ready = b.work.stream().allMatch(w -> w.future.isDone());
                if (!ready && now - b.phaseStart <= RESOLVE_TIMEOUT)
                {
                    return;
                }
                for (final Work w : b.work)
                {
                    try
                    {
                        w.resolved = w.future.isDone() ? w.future.join() : null;
                    }
                    catch (final RuntimeException ex)
                    {
                        w.resolved = null;
                    }
                }
                paste(service, b, now);
            }
            case PLACING -> {
                final boolean done = b.work.stream().allMatch(w -> w.op == null || w.op.done);
                if (done || now - b.phaseStart > PLACE_TIMEOUT)
                {
                    settle(service, b, now);
                }
            }
        }
    }

    private void paste(final NationsService service, final Batch b, final long now)
    {
        final Settlement s = b.settlement;
        final Nation nation = service.state().nation(s.nation);
        if (nation == null)
        {
            finish(b, now, 0);
            return;
        }
        final List<Layout.Box> taken = new ArrayList<>();
        for (final IBuilding existing : b.colony.getServerBuildingManager().getBuildings().values())
        {
            final Tuple<BlockPos, BlockPos> c = existing.getCorners();
            if (c != null)
            {
                taken.add(Layout.Box.of(c.getA().getX(), c.getA().getZ(), c.getB().getX(), c.getB().getZ()));
            }
        }
        for (final FarmField f : FarmFields.all(b.colony))
        {
            // Farm fields are not buildings, but nothing should be built on them (FieldPlots, Provisioner).
            taken.add(FarmFields.box(f));
        }
        final IBuilding hall = b.colony.getServerBuildingManager().hasTownHall() ? b.colony.getServerBuildingManager().getTownHall() : null;
        final int cx = hall == null ? s.x : hall.getPosition().getX();
        final int cz = hall == null ? s.z : hall.getPosition().getZ();
        final FakePlayer owner = FakeOwners.get(b.level, nation);
        int queued = 0;
        for (final Work w : b.work)
        {
            if (w.resolved == null)
            {
                continue;
            }
            final Blueprint bp = w.resolved.blueprint();
            if (w.step.action() == HandOff.Action.PLACE)
            {
                final int[] centre = Layout.place(cx, cz, MAX_RADIUS, bp.getSizeX(), bp.getSizeZ(), taken, c -> plotOk(b, c, bp));
                if (centre == null)
                {
                    continue;
                }
                w.anchor = Materializer.anchorFor(b.level, s.y, b.filled, bp, centre[0], centre[1]);
            }
            bp.setRotationMirror(w.rotation, b.level);
            final CreativeBuildingStructureHandler handler = new CreativeBuildingStructureHandler(b.level, w.anchor, bp, w.rotation, true);
            w.op = new Materializer.TrackedOperation(new PlaceStructureOperation(new StructurePlacer(handler), owner));
            Manager.addToQueue(w.op);
            queued++;
        }
        if (queued == 0)
        {
            finish(b, now, 0);
            return;
        }
        b.phase = Phase.PLACING;
        b.phaseStart = now;
    }

    /** World checks for a plot: loaded, inside this colony's claim (all corners), flat and dry enough. */
    private static boolean plotOk(final Batch b, final int[] c, final Blueprint bp)
    {
        final int half = Math.max(bp.getSizeX(), bp.getSizeZ()) / 2 + Layout.MARGIN;
        if (!TerrainProbe.loaded(b.level, c[0], c[1], half + 2))
        {
            return false;
        }
        final Layout.Box box = Layout.Box.around(c[0], c[1], bp.getSizeX(), bp.getSizeZ(), 0);
        final int y = b.settlement.y;
        for (final BlockPos p : List.of(new BlockPos(c[0], y, c[1]), new BlockPos(box.minX(), y, box.minZ()), new BlockPos(box.maxX(), y, box.minZ()),
            new BlockPos(box.minX(), y, box.maxZ()), new BlockPos(box.maxX(), y, box.maxZ())))
        {
            if (!b.colony.isCoordInColony(b.level, p))
            {
                return false;
            }
        }
        final TerrainProbe.Surface surface = TerrainProbe.surface(b.level, c[0], c[1], Math.max(4, half));
        return surface.water() <= NationsConfig.MAX_WATER.get() && surface.roughness() <= NationsConfig.MAX_ROUGHNESS.get();
    }

    private void settle(final NationsService service, final Batch b, final long now)
    {
        final Settlement s = b.settlement;
        int done = 0;
        for (final Work w : b.work)
        {
            if (w.op == null || w.anchor == null)
            {
                continue;
            }
            final IBuilding building = w.building != null ? w.building : b.colony.getServerBuildingManager().getBuilding(w.anchor);
            if (building == null)
            {
                ColonyNations.LOGGER.warn("[colonynations] {}: {} at {} did not register with the colony", s.name, w.record.type,
                    w.anchor.toShortString());
                continue;
            }
            if (w.building == null && building.getTileEntity() != null)
            {
                building.getTileEntity().setColony(b.colony);
            }
            building.setStructurePack(w.resolved.pack());
            building.setBlueprintPath(w.resolved.subPath());
            building.setBuildingLevel(w.level);
            if (w.building == null)
            {
                building.setRotationMirror(w.rotation);
            }
            building.onUpgradeComplete(w.resolved.blueprint(), w.level);
            if (w.building == null)
            {
                // New building: its beds, racks and workstations were pasted before the hut existed (BlockRegistration).
                BlockRegistration.pasted(b.level, building, w.resolved.blueprint(), w.anchor);
            }
            w.record.level = w.level;
            w.record.placed = true;
            w.record.dx = w.anchor.getX() - s.x;
            w.record.dz = w.anchor.getZ() - s.z;
            done++;
        }
        service.markDirty();
        ColonyNations.LOGGER.info("[colonynations] {}: {} of {} build step(s) done", s.name, done, b.work.size());
        finish(b, now, done);
    }

    private void finish(final Batch b, final long now, final int done)
    {
        built += done;
        if (done == 0)
        {
            idleUntil.put(b.settlement.id, now + IDLE_COOLDOWN);
        }
        batch = null;
    }
}
