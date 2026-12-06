package com.aexm.colonynations.settlement;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.Provisioner;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.provision.FieldPick;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePackMeta;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Tuple;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Lays out a farm field next to an AI town's farmer that has none (Scott, 2026-12-06: AI towns can plant what they need
 * when they have the building for it). Most style packs' farmer huts have no field of their own (in MineColonies a
 * player builds fields separately), so without this an AI farmer has nothing to plant.
 * <ul>
 *   <li>Wanted: for every farmer hut of level 1+, min(hut level, {@code aiFieldsPerFarmer}) fields; fields built into
 *       the hut count (registered first, {@link FarmFields#registerInBuilding}), and so does every field nobody has
 *       claimed yet. One field is laid out at a time for the whole server.</li>
 *   <li>Blueprint: a blueprint with a scarecrow from the field folders of the town's style packs ({@link FieldPick}),
 *       the town's own style first, "Minecolonies Original" last.</li>
 *   <li>Place: the nearest free spot (8-block grid, at most 64 blocks from the farmer) that is loaded, inside the
 *       colony's claim, flat and dry enough, and clear of buildings and other fields ({@link Layout}). Pasted like a
 *       decoration (Structurize's creative paste); then its scarecrow is registered and given a seed, and the farmer
 *       claims it on its next colony tick.</li>
 * </ul>
 * A town where nothing could be done is not looked at again for 5 minutes (an hour if a pasted field could not be
 * registered, so a broken blueprint never fills the claim with fields).
 */
public final class FieldPlots
{
    private static final long RESOLVE_TIMEOUT = 1200;
    private static final long PLACE_TIMEOUT = 6000;
    private static final long IDLE_COOLDOWN = 6000;
    private static final long BROKEN_COOLDOWN = 72000;
    private static final int CHECK_EVERY = 200;
    /** A field goes at most this far from its farmer. */
    private static final int MAX_RADIUS = 64;

    private enum Phase
    {
        RESOLVING,
        PLACING
    }

    private static final class Job
    {
        final Settlement settlement;
        final IColony colony;
        final ServerLevel level;
        final IBuilding farmer;
        final List<BlockPos> filled = new ArrayList<>();
        CompletableFuture<List<Blueprint>> future;
        Blueprint bp;
        BlockPos anchor;
        Layout.Box box;
        Materializer.TrackedOperation op;
        Phase phase = Phase.RESOLVING;
        long phaseStart;

        Job(final Settlement settlement, final IColony colony, final ServerLevel level, final IBuilding farmer, final long now)
        {
            this.settlement = settlement;
            this.colony = colony;
            this.level = level;
            this.farmer = farmer;
            this.phaseStart = now;
        }
    }

    private Job job;
    private final Map<String, Long> idleUntil = new HashMap<>();
    private int laid;

    public boolean busy()
    {
        return job != null;
    }

    /** Status line for {@code /colonynations status}. */
    public String describe()
    {
        return job == null ? "idle, " + laid + " laid out" : job.settlement.name + " " + job.phase.name().toLowerCase(Locale.ROOT);
    }

    public int laid()
    {
        return laid;
    }

    /** Forget cooldowns (command and tests). */
    public void wakeAll()
    {
        idleUntil.clear();
    }

    public static boolean enabled()
    {
        return NationsConfig.AI_PLANTING.get() && NationsConfig.FIELDS_PER_FARMER.get() > 0;
    }

    public void tick(final NationsService service, final Set<String> awake, final long now)
    {
        if (!enabled())
        {
            return;
        }
        try
        {
            if (job != null)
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
                if (start(service, s, colony, level, now))
                {
                    return;
                }
                idleUntil.put(id, now + IDLE_COOLDOWN);
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] laying out a farm field failed", e);
            if (job != null)
            {
                idleUntil.put(job.settlement.id, now + IDLE_COOLDOWN);
            }
            job = null;
        }
    }

    /** The farmer that should get a field next, or null if every farmer has (or will claim) enough fields. */
    public static IBuilding farmerWanting(final IColony colony, final ServerLevel level)
    {
        final List<IBuilding> farmers = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingType() != null && "farmer".equals(b.getBuildingType().getRegistryName().getPath()) && b.getBuildingLevel() >= 1)
            {
                FarmFields.registerOnce(colony, level, b);
                farmers.add(b);
            }
        }
        if (farmers.isEmpty())
        {
            return null;
        }
        final List<FarmField> fields = FarmFields.all(colony);
        int free = 0;
        for (final FarmField f : fields)
        {
            if (!f.isTaken())
            {
                free++;
            }
        }
        final int perFarmer = NationsConfig.FIELDS_PER_FARMER.get();
        IBuilding first = null;
        int missing = 0;
        for (final IBuilding b : farmers)
        {
            final int want = Math.min(b.getBuildingLevel(), perFarmer);
            final int have = FarmFields.ownedBy(fields, b);
            if (have < want)
            {
                missing += want - have;
                if (first == null)
                {
                    first = b;
                }
            }
        }
        return missing > free ? first : null;
    }

    private boolean start(final NationsService service, final Settlement s, final IColony colony, final ServerLevel level, final long now)
    {
        final IBuilding farmer = farmerWanting(colony, level);
        if (farmer == null)
        {
            return false;
        }
        final Nation nation = service.state().nation(s.nation);
        final CultureDef culture = nation == null ? null : service.content().cultures.get(nation.culture);
        final List<String> packs = Materializer.packs(s, culture);
        if (nation == null || packs.isEmpty())
        {
            return false;
        }
        final Job j = new Job(s, colony, level, farmer, now);
        j.future = resolve(packs, level);
        job = j;
        ColonyNations.LOGGER.info("[colonynations] {}: laying out a farm field for the farmer at {}", s.name, farmer.getPosition().toShortString());
        return true;
    }

    /** Field blueprints to try, best of each pack in pack order ({@link FieldPick}). */
    static CompletableFuture<List<Blueprint>> resolve(final List<String> packs, final ServerLevel level)
    {
        final List<CompletableFuture<List<Map.Entry<FieldPick.Candidate, Blueprint>>>> parts = new ArrayList<>();
        for (int i = 0; i < packs.size(); i++)
        {
            final String pack = packs.get(i);
            final StructurePackMeta meta = StructurePacks.getStructurePack(pack);
            if (meta == null)
            {
                continue;
            }
            final int rank = i;
            for (final String folder : FieldPick.FOLDERS)
            {
                final Path dir = meta.getPath().resolve(meta.getNormalizedSubPath(folder));
                if (!Files.isDirectory(dir))
                {
                    continue;
                }
                parts.add(StructurePacks.getBlueprintsFuture(pack, folder, level.registryAccess()).thenApply(list -> {
                    final List<Map.Entry<FieldPick.Candidate, Blueprint>> out = new ArrayList<>();
                    for (final Blueprint bp : list)
                    {
                        if (bp != null && FarmFields.hasScarecrow(bp))
                        {
                            out.add(Map.entry(new FieldPick.Candidate(rank, pack, bp.getFileName(), bp.getSizeX(), bp.getSizeZ()), bp));
                        }
                    }
                    return out;
                }));
            }
        }
        return CompletableFuture.allOf(parts.toArray(new CompletableFuture[0])).thenApply(v -> {
            final Map<FieldPick.Candidate, Blueprint> found = new LinkedHashMap<>();
            for (final CompletableFuture<List<Map.Entry<FieldPick.Candidate, Blueprint>>> part : parts)
            {
                for (final Map.Entry<FieldPick.Candidate, Blueprint> e : part.join())
                {
                    found.putIfAbsent(e.getKey(), e.getValue());
                }
            }
            final List<Blueprint> ordered = new ArrayList<>();
            for (final FieldPick.Candidate c : FieldPick.order(new ArrayList<>(found.keySet())))
            {
                ordered.add(found.get(c));
            }
            return ordered;
        });
    }

    private void advance(final NationsService service, final long now)
    {
        final Job j = job;
        if (RealColonies.colony(j.settlement) != j.colony || j.settlement.state != SettlementState.REAL || j.settlement.playerOwned)
        {
            job = null;
            return;
        }
        switch (j.phase)
        {
            case RESOLVING -> {
                if (!j.future.isDone() && now - j.phaseStart <= RESOLVE_TIMEOUT)
                {
                    return;
                }
                List<Blueprint> list = null;
                try
                {
                    list = j.future.isDone() ? j.future.join() : null;
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations] {}: field blueprints could not be read: {}", j.settlement.name, e.toString());
                }
                if (list == null || list.isEmpty())
                {
                    ColonyNations.LOGGER.info("[colonynations] {}: no farm field blueprint in its style packs", j.settlement.name);
                    finish(j, now, IDLE_COOLDOWN);
                    return;
                }
                place(service, j, list, now);
            }
            case PLACING -> {
                if (j.op.done || now - j.phaseStart > PLACE_TIMEOUT)
                {
                    settle(j, now);
                }
            }
        }
    }

    private void place(final NationsService service, final Job j, final List<Blueprint> list, final long now)
    {
        final Nation nation = service.state().nation(j.settlement.nation);
        if (nation == null)
        {
            finish(j, now, IDLE_COOLDOWN);
            return;
        }
        final List<Layout.Box> taken = taken(j.colony);
        final BlockPos at = j.farmer.getPosition();
        for (final Blueprint bp : list)
        {
            final int[] c = Layout.place(at.getX(), at.getZ(), MAX_RADIUS, bp.getSizeX(), bp.getSizeZ(), taken, xz -> plotOk(j, xz, bp));
            if (c == null)
            {
                continue;
            }
            bp.setRotationMirror(RotationMirror.NONE, j.level);
            j.bp = bp;
            j.box = Layout.Box.around(c[0], c[1], bp.getSizeX(), bp.getSizeZ(), 0);
            j.anchor = Materializer.anchorFor(j.level, j.settlement.y, j.filled, bp, c[0], c[1]);
            final FakePlayer owner = FakeOwners.get(j.level, nation);
            final CreativeStructureHandler handler = new CreativeStructureHandler(j.level, j.anchor, bp, RotationMirror.NONE, true);
            j.op = new Materializer.TrackedOperation(new PlaceStructureOperation(new StructurePlacer(handler), owner));
            Manager.addToQueue(j.op);
            j.phase = Phase.PLACING;
            j.phaseStart = now;
            return;
        }
        ColonyNations.LOGGER.info("[colonynations] {}: no free flat spot for a farm field near its farmer", j.settlement.name);
        finish(j, now, IDLE_COOLDOWN);
    }

    /** Ground already used: every building (MineColonies corners) and every farm field's working area. */
    public static List<Layout.Box> taken(final IColony colony)
    {
        final List<Layout.Box> taken = new ArrayList<>();
        for (final IBuilding existing : colony.getServerBuildingManager().getBuildings().values())
        {
            final Tuple<BlockPos, BlockPos> c = existing.getCorners();
            if (c != null && c.getA() != null && c.getB() != null)
            {
                taken.add(Layout.Box.of(c.getA().getX(), c.getA().getZ(), c.getB().getX(), c.getB().getZ()));
            }
        }
        for (final FarmField f : FarmFields.all(colony))
        {
            taken.add(FarmFields.box(f));
        }
        return taken;
    }

    /** Loaded, inside the claim (centre and corners), flat and dry enough. */
    private static boolean plotOk(final Job j, final int[] c, final Blueprint bp)
    {
        final int half = Math.max(bp.getSizeX(), bp.getSizeZ()) / 2 + Layout.MARGIN;
        if (!TerrainProbe.loaded(j.level, c[0], c[1], half + 2))
        {
            return false;
        }
        final Layout.Box box = Layout.Box.around(c[0], c[1], bp.getSizeX(), bp.getSizeZ(), 0);
        final int y = j.settlement.y;
        for (final BlockPos p : List.of(new BlockPos(c[0], y, c[1]), new BlockPos(box.minX(), y, box.minZ()), new BlockPos(box.maxX(), y, box.minZ()),
            new BlockPos(box.minX(), y, box.maxZ()), new BlockPos(box.maxX(), y, box.maxZ())))
        {
            if (!j.colony.isCoordInColony(j.level, p))
            {
                return false;
            }
        }
        final TerrainProbe.Surface surface = TerrainProbe.surface(j.level, c[0], c[1], Math.max(4, half));
        return surface.water() <= NationsConfig.MAX_WATER.get() && surface.roughness() <= NationsConfig.MAX_ROUGHNESS.get();
    }

    private void settle(final Job j, final long now)
    {
        final int bottom = j.anchor.getY() - j.bp.getPrimaryBlockOffset().getY();
        final BlockPos low = new BlockPos(j.box.minX(), bottom, j.box.minZ());
        final BlockPos high = new BlockPos(j.box.maxX(), bottom + j.bp.getSizeY() - 1, j.box.maxZ());
        // Structurize's paste calls Block#setPlacedBy (PlacementHandlers#simplePlacement), so the scarecrow usually
        // registered itself already (BlockScarecrow#setPlacedBy); register whatever it did not.
        final int added = FarmFields.registerIn(j.colony, j.level, low, high);
        final int n = FarmFields.inBox(j.colony, low, high);
        if (n <= 0)
        {
            ColonyNations.LOGGER.warn("[colonynations] {}: pasted farm field {} at {} but no field is registered in it", j.settlement.name,
                j.bp.getFileName(), j.anchor.toShortString());
            finish(j, now, BROKEN_COOLDOWN);
            return;
        }
        laid++;
        final int seeded = Provisioner.seedFields(j.colony);
        ColonyNations.LOGGER.info("[colonynations] {}: laid out farm field {} ({}x{}) at {}: {} field(s) in it ({} registered here), {} seeded",
            j.settlement.name, j.bp.getFileName(), j.bp.getSizeX(), j.bp.getSizeZ(), j.anchor.toShortString(), n, added, seeded);
        finish(j, now, 0);
    }

    private void finish(final Job j, final long now, final long cooldown)
    {
        if (cooldown > 0)
        {
            idleUntil.put(j.settlement.id, now + cooldown);
        }
        job = null;
    }
}
