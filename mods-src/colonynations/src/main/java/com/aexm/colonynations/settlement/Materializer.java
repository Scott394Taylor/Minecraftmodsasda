package com.aexm.colonynations.settlement;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.SettlementFoundedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.BuildingProfile;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.worldgen.TerrainProbe;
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
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.util.CreativeBuildingStructureHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Turns a planned (abstract) settlement into a real MineColonies colony when a player comes within
 * {@code foundRadius} and its chunks are loaded (docs/01-architecture.md section 3, "materialization").
 * <p>
 * Steps, one settlement at a time, spread over ticks:
 * <ol>
 *   <li>Site check on loaded chunks only: flatness, water, no vanilla structure, no colony nearby. Loaded centres up
 *       to 144 blocks away are tried (up to 288 after two failed days); if none fits the settlement stays abstract
 *       with a {@code blockedReason} and is tried again the next day.</li>
 *   <li>Blueprints are resolved asynchronously from the culture's style pack (with fallbacks) and loaded fully
 *       before use (ground truth item 5: a Future that is not done makes Structurize skip the placement silently).</li>
 *   <li>The colony is created through {@code IColonyManager#createColony} with the nation's FakePlayer as owner,
 *       which is then removed from the colony's subscribers so MineColonies keeps the colony INACTIVE (zero ticking)
 *       whenever no real player is near.</li>
 *   <li>Each building is pasted with MineColonies' own {@link CreativeBuildingStructureHandler} (fancy placement, so
 *       the hut block registers the building exactly as a player-placed hut would) through Structurize's tick queue,
 *       which spreads the blocks over many ticks.</li>
 *   <li>When the pastes finish, each building gets its pack, blueprint path, level and {@code onUpgradeComplete},
 *       the same calls MineColonies' own creative paste makes (AbstractBlockHut, ground truth item 4).</li>
 * </ol>
 * Outposts (spec 05 Phase 1b, docs/outposts/design.md 3.6): their centre moves at most {@value #OUTPOST_SHIFT} blocks, never to
 * the far ring, and instead of the {@code minColonyDistance} check (500 blocks by default, which would refuse every
 * outpost near its parent) MineColonies' whole claim square must be free ({@code Outposts#claimFree}). After the paste
 * {@code OutpostColonies#afterSettle} switches "move in" off and applies the hut cap.
 * Buildings that do not fit inside the colony's initial claim stay in the record with {@code placed = false};
 * {@link Construction} places them as the colony's claim grows.
 */
public final class Materializer
{
    /** True while this class creates a colony, so the ColonyCreated hook does not mistake it for a player colony. */
    private static boolean creating;

    private static final int MAX_FILL = 8;
    private static final int SITE_RADIUS = 40;
    private static final int STRUCTURE_RADIUS = 64;
    private static final long RESOLVE_TIMEOUT = 1200;
    private static final long PLACE_TIMEOUT = 12000;
    /** Candidate centres: the planned spot, then a 24-block grid out to 144 blocks, nearest first. */
    private static final List<int[]> ALTERNATIVES = alternatives(144, 24);
    /**
     * Relocation (Phase 2): after {@value #FAR_AFTER} failed attempts the search continues on a 32-block grid from 144
     * out to 288 blocks (only loaded chunks are checked, so it finds land near where the player is).
     */
    private static final List<int[]> FAR = far(144, 288, 32);
    public static final int FAR_AFTER = 2;
    /** A site that did not fit is tried again after this many in-game days (the player may stand elsewhere then). */
    private static final long RETRY_DAYS = 1;
    /**
     * A site refused for its ground (terrain, water, structure) is tried again after this many ticks, one minute
     * (docs/17-founding-sites.md): more chunks are loaded by then, and after {@value #FAR_AFTER} refusals the far ring is
     * searched, so a player standing at the site no longer waits two in-game days.
     */
    public static final long RETRY_TICKS = 1200;
    /** Ground refusals that are retried after {@link #RETRY_TICKS} and that ask the generator for a better spot. */
    private static final Set<String> GROUND = Set.of("terrain", "water", "structure");
    /** Levelling (docs/17-founding-sites.md): natural blocks cut above a building's floor, at most this many. */
    static final int MAX_CUT = 10;
    /** Blocks changed per tick while levelling, so a rough site does not stall one tick. */
    private static final int CUT_PER_TICK = 2048;
    /** Columns planned per tick while levelling (each reads up to about 60 block states). */
    private static final int COLUMNS_PER_TICK = 256;
    /** Blended ground rises or falls at most this many blocks per block away from a building's walkway. */
    static final int SLOPE = 1;

    /**
     * What the last founding levelled (GameTest {@code FoundingSiteGameTests}; written in play too, read by nothing else):
     * the settlement, blocks cut, the Town Hall's footprint (inclusive) and its floor (first block above the ground layer).
     */
    public record Levelling(String settlementId, int cut, int hallMinX, int hallMinZ, int hallMaxX, int hallMaxZ, int floor, int raised,
                            int liquids)
    {
    }

    public static volatile Levelling lastLevelling;
    /** An outpost's centre moves at most this far (blocks, each axis) from its founded site (design 3.1 distances). */
    static final int OUTPOST_SHIFT = 48;

    private static List<int[]> alternatives(final int radius, final int step)
    {
        final List<int[]> out = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx += step)
        {
            for (int dz = -radius; dz <= radius; dz += step)
            {
                if (dx * dx + dz * dz <= radius * radius)
                {
                    out.add(new int[] {dx, dz});
                }
            }
        }
        out.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        return List.copyOf(out);
    }

    private static List<int[]> far(final int inner, final int outer, final int step)
    {
        final List<int[]> out = new ArrayList<>();
        for (final int[] o : alternatives(outer, step))
        {
            if (o[0] * o[0] + o[1] * o[1] > inner * inner)
            {
                out.add(o);
            }
        }
        return List.copyOf(out);
    }

    private enum Phase
    {
        RESOLVING,
        LEVELLING,
        PLACING
    }

    record Resolved(String pack, String subPath, Blueprint blueprint)
    {
    }

    private static final class Entry
    {
        final int index;
        final String type;
        final int level;
        CompletableFuture<Resolved> future;
        Resolved resolved;
        BlockPos anchor;
        TrackedOperation op;

        Entry(final int index, final String type, final int level)
        {
            this.index = index;
            this.type = type;
            this.level = level;
        }
    }

    private static final class Job
    {
        final Settlement settlement;
        final ServerLevel level;
        final List<Entry> entries = new ArrayList<>();
        final List<BlockPos> filled = new ArrayList<>();
        /**
         * Levelling and blending (docs/17-founding-sites.md): the pads, the columns still to plan, then the planned changes,
         * solid blocks first (fills, banks against water, surface blocks) and air after them (cuts, drained water), so
         * water never finds an opening while the work runs. What each changed block was is kept and put back if founding
         * fails before the colony exists.
         */
        final List<GroundBlend.Pad> pads = new ArrayList<>();
        List<Long> columns = List.of();
        Set<Long> worked = Set.of();
        int planNext;
        final List<BlockPos> editPos = new ArrayList<>();
        final List<BlockState> editTo = new ArrayList<>();
        final List<BlockPos> airPos = new ArrayList<>();
        final List<BlockState> airTo = new ArrayList<>();
        int editNext;
        final List<BlockPos> donePos = new ArrayList<>();
        final List<BlockState> doneWas = new ArrayList<>();
        final List<BlockState> doneTo = new ArrayList<>();
        int cut;
        int raised;
        int liquids;
        Entry townHall;
        Phase phase = Phase.RESOLVING;
        long phaseStart;
        IColony colony;

        Job(final Settlement settlement, final ServerLevel level, final long now)
        {
            this.settlement = settlement;
            this.level = level;
            this.phaseStart = now;
        }
    }

    /** Wraps Structurize's operation so we learn when it has finished (public interface, no Mixin). */
    static final class TrackedOperation implements ITickedWorldOperation
    {
        private final PlaceStructureOperation delegate;
        volatile boolean done;

        TrackedOperation(final PlaceStructureOperation delegate)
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

    private Job job;

    public static boolean isCreating()
    {
        return creating;
    }

    public boolean busy()
    {
        return job != null;
    }

    public String describe()
    {
        return job == null ? "idle" : job.settlement.name + " " + job.phase.name().toLowerCase(java.util.Locale.ROOT);
    }

    public void tick(final NationsService service, final long now)
    {
        try
        {
            if (job == null)
            {
                if (now % 20 == 0)
                {
                    final Settlement s = candidate(service);
                    if (s != null)
                    {
                        start(service, s, now);
                    }
                }
                return;
            }
            advance(service, now);
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] founding failed", e);
            if (job != null)
            {
                fail(service, job, "error");
            }
        }
    }

    /** Forces founding of one settlement now (command), ignoring the player distance but not the site checks. */
    public String forceStart(final NationsService service, final Settlement s, final long now)
    {
        if (job != null)
        {
            return "busy";
        }
        if (s.state != SettlementState.ABSTRACT || s.playerOwned)
        {
            return "state";
        }
        s.blockedReason = null;
        start(service, s, now);
        return job == null ? (s.blockedReason == null ? "failed" : s.blockedReason) : "started";
    }

    private Settlement candidate(final NationsService service)
    {
        final int r = NationsConfig.FOUND_RADIUS.get();
        final long r2 = (long) r * r;
        for (final ServerPlayer player : service.server().getPlayerList().getPlayers())
        {
            final String dim = player.serverLevel().dimension().location().toString();
            for (final Settlement s : service.state().settlements.values())
            {
                if (s.state != SettlementState.ABSTRACT || s.playerOwned || !dim.equals(s.dimension) || waiting(service, s))
                {
                    continue;
                }
                final long dx = s.x - player.getBlockX();
                final long dz = s.z - player.getBlockZ();
                if (dx * dx + dz * dz <= r2 && TerrainProbe.loaded(player.serverLevel(), s.x, s.z, SITE_RADIUS + 16))
                {
                    return s;
                }
            }
        }
        return null;
    }

    /** True while a refused settlement waits for its retry: a minute after a ground refusal, else a day. */
    static boolean waiting(final NationsService service, final Settlement s)
    {
        if (s.blockedReason == null)
        {
            return false;
        }
        if (s.blockedTick >= 0 && GROUND.contains(s.blockedReason))
        {
            return service.server().overworld().getGameTime() - s.blockedTick < RETRY_TICKS;
        }
        return service.state().day - s.blockedDay < RETRY_DAYS;
    }

    private void start(final NationsService service, final Settlement s, final long now)
    {
        final ServerLevel level = service.server().getLevel(com.aexm.colonynations.core.RealColonies.dimension(s.dimension));
        if (level == null)
        {
            block(service, s, "dimension");
            return;
        }
        if (!TerrainProbe.loaded(level, s.x, s.z, SITE_RADIUS + 16))
        {
            return; // try again when the chunks are loaded
        }
        final String siteProblem = chooseCentre(level, s);
        if ("unloaded".equals(siteProblem))
        {
            return; // nothing could be checked yet; try again when more chunks are loaded
        }
        if (siteProblem != null)
        {
            block(service, s, siteProblem);
            return;
        }
        s.blockedReason = null;
        s.blockedCount = 0;
        final Content content = service.content();
        final Nation nation = service.state().nation(s.nation);
        final CultureDef culture = nation == null ? null : content.cultures.get(nation.culture);
        final List<String> packs = packs(s, culture);
        if (packs.isEmpty())
        {
            block(service, s, "no_style");
            return;
        }
        s.stylePack = packs.get(0);
        // Capitals (design 15.25): an AI faction's capital is built with its six capital huts at level 1 and three level-3
        // residences (CapitalKit); the records go after the Town Hall, so the huts take the first plots.
        final int kit = com.aexm.colonynations.capital.CapitalKit.apply(s, nation);
        if (kit > 0)
        {
            ColonyNations.LOGGER.info("[colonynations] {} is its faction's capital: {} capital building record(s) added or raised", s.name, kit);
        }
        final Job j = new Job(s, level, now);
        for (int i = 0; i < s.buildings.size(); i++)
        {
            final BuildingRecord b = s.buildings.get(i);
            final BuildingProfile profile = content.buildings.get(b.type);
            final String base = profile == null || profile.blueprint == null ? b.type : profile.blueprint;
            final int lvl = Math.max(1, Math.min(5, b.level));
            final Entry e = new Entry(i, b.type, lvl);
            // Religion (spec 07 Phase 2a): a temple's blueprint comes from the temple packs, not from the style pack by name.
            // Capitals (design 15.25): a capital hut's blueprint comes from the capital pack of the town's style.
            final String hut = com.aexm.colonynations.capital.CapitalHuts.hutOfType(b.type);
            e.future = Temples.TYPE.equals(b.type) ? templeBlueprint(content, service.state(), nation, lvl, level)
                : hut != null ? CapitalKitBlueprints.future(nation, s.stylePack, hut, lvl, level) : resolve(packs, 0, base + lvl, level);
            j.entries.add(e);
        }
        s.state = SettlementState.MATERIALIZING;
        service.markDirty();
        job = j;
    }

    /**
     * Style packs to try, in order: the pack already used, the pack planned at founding (Government v2: it decided the
     * government), the culture's own that are installed (rotated per settlement), then the default.
     */
    public static List<String> packs(final Settlement s, final CultureDef culture)
    {
        final List<String> own = new ArrayList<>();
        if (culture != null)
        {
            for (final String p : culture.stylePacks)
            {
                if (StructurePacks.hasPack(p))
                {
                    own.add(p);
                }
            }
        }
        final Set<String> out = new LinkedHashSet<>();
        if (s.stylePack != null && StructurePacks.hasPack(s.stylePack))
        {
            out.add(s.stylePack);
        }
        if (s.plannedStyle != null && StructurePacks.hasPack(s.plannedStyle))
        {
            out.add(s.plannedStyle);
        }
        if (!own.isEmpty())
        {
            final int start = Math.floorMod(s.id.hashCode(), own.size());
            for (int i = 0; i < own.size(); i++)
            {
                out.add(own.get((start + i) % own.size()));
            }
        }
        if (StructurePacks.hasPack("Minecolonies Original"))
        {
            out.add("Minecolonies Original");
        }
        return new ArrayList<>(out);
    }

    static CompletableFuture<Resolved> resolve(final List<String> packs, final int i, final String name, final ServerLevel level)
    {
        if (i >= packs.size())
        {
            return CompletableFuture.completedFuture(null);
        }
        final String pack = packs.get(i);
        return StructurePacks.findBlueprintFuture(pack, name).thenCompose(path -> {
            if (path == null)
            {
                return resolve(packs, i + 1, name, level);
            }
            return StructurePacks.getBlueprintFuture(pack, path, level.registryAccess())
                .thenCompose(bp -> bp == null ? resolve(packs, i + 1, name, level) : CompletableFuture.completedFuture(new Resolved(pack, subPath(pack, path), bp)));
        });
    }

    /**
     * The temple blueprint of a faction (Religion Phase 2a part 2, docs/religion/design.md section 14): the form of its state
     * religion ({@code Temples.formFor}) in the pack of its culture's theme ({@code Temples.blueprint}), loaded with
     * Structurize's {@code StructurePacks#getBlueprintFuture(String, String, boolean, HolderLookup.Provider)}. Completes with
     * null when the faction has no form or the pack is missing, so the record waits like any other unresolved building.
     */
    static CompletableFuture<Resolved> templeBlueprint(final Content content, final WorldState state, final Nation nation, final int lvl,
                                                       final ServerLevel level)
    {
        final String form = nation == null ? null : Temples.formFor(content, state == null ? null : state.religion, nation.id, nation.government);
        final Temples.Blueprint t = form == null ? null : Temples.blueprint(form, nation.culture, lvl);
        if (t == null || !StructurePacks.hasPack(t.pack()))
        {
            return CompletableFuture.completedFuture(null);
        }
        return StructurePacks.getBlueprintFuture(t.pack(), t.path(), true, level.registryAccess())
            .handle((bp, err) -> err == null && bp != null ? new Resolved(t.pack(), t.path(), bp) : null);
    }

    static String subPath(final String pack, final Path path)
    {
        return StructurePacks.getStructurePack(pack).getSubPath(path);
    }

    /**
     * Picks a centre: the planned spot, else the nearest loaded spot up to 144 blocks away that is flat, dry and free
     * of surface structures. Returns a problem id (the most common reason candidates failed), or null.
     */
    private static String chooseCentre(final ServerLevel level, final Settlement s)
    {
        final int minColony = NationsConfig.MIN_COLONY_DISTANCE.get();
        final boolean outpost = com.aexm.colonynations.outpost.Outposts.isOutpost(s);
        final com.aexm.colonynations.outpost.Outposts.World claims = outpost ? com.aexm.colonynations.core.OutpostService.claims() : null;
        int rough = 0;
        int wet = 0;
        int structure = 0;
        int unloaded = 0;
        final List<int[]> candidates = new ArrayList<>();
        for (final int[] o : ALTERNATIVES)
        {
            if (!outpost || (Math.abs(o[0]) <= OUTPOST_SHIFT && Math.abs(o[1]) <= OUTPOST_SHIFT))
            {
                candidates.add(o);
            }
        }
        if (!outpost && s.blockedCount >= FAR_AFTER)
        {
            candidates.addAll(FAR);
        }
        for (final int[] o : candidates)
        {
            final int x = s.x + o[0];
            final int z = s.z + o[1];
            if (!TerrainProbe.loaded(level, x, z, STRUCTURE_RADIUS))
            {
                unloaded++;
                continue;
            }
            if (outpost)
            {
                // Design 3.1 rule 6 instead of minColonyDistance: the whole claim square must be free.
                if (!com.aexm.colonynations.outpost.Outposts.claimFree(claims, s.dimension, x >> 4, z >> 4))
                {
                    continue;
                }
            }
            final IColony near = outpost ? null : IColonyManager.getInstance().getClosestColony(level, new BlockPos(x, s.y, z));
            if (near != null)
            {
                final long dx = near.getCenter().getX() - x;
                final long dz = near.getCenter().getZ() - z;
                if (dx * dx + dz * dz < (long) minColony * minColony)
                {
                    continue;
                }
            }
            final TerrainProbe.Surface surface = TerrainProbe.surface(level, x, z, SITE_RADIUS);
            if (surface.water() > NationsConfig.MAX_WATER.get())
            {
                wet++;
                continue;
            }
            if (surface.roughness() > NationsConfig.foundingRoughness())
            {
                rough++;
                continue;
            }
            if (TerrainProbe.touchesStructure(level, x, z, STRUCTURE_RADIUS))
            {
                structure++;
                continue;
            }
            s.x = x;
            s.z = z;
            s.y = (int) Math.round(surface.meanHeight());
            return null;
        }
        if (rough + wet + structure == 0)
        {
            return unloaded > 0 ? "unloaded" : "colony";
        }
        return rough >= wet && rough >= structure ? "terrain" : wet >= structure ? "water" : "structure";
    }

    private void advance(final NationsService service, final long now)
    {
        final Job j = job;
        switch (j.phase)
        {
            case RESOLVING -> {
                final boolean ready = j.entries.stream().allMatch(e -> e.future.isDone());
                if (!ready)
                {
                    if (now - j.phaseStart > RESOLVE_TIMEOUT)
                    {
                        fail(service, j, "blueprints");
                    }
                    return;
                }
                for (final Entry e : j.entries)
                {
                    try
                    {
                        e.resolved = e.future.join();
                    }
                    catch (final RuntimeException ex)
                    {
                        e.resolved = null;
                    }
                }
                place(service, j, now);
            }
            case LEVELLING -> {
                if (level(j))
                {
                    create(service, j, now);
                }
            }
            case PLACING -> {
                final boolean done = j.entries.stream().allMatch(e -> e.op == null || e.op.done);
                if (done || now - j.phaseStart > PLACE_TIMEOUT)
                {
                    settle(service, j);
                }
            }
        }
    }

    private void place(final NationsService service, final Job j, final long now)
    {
        final Settlement s = j.settlement;
        final Entry townHall = j.entries.stream().filter(e -> "townhall".equals(e.type) && e.resolved != null).findFirst().orElse(null);
        if (townHall == null)
        {
            fail(service, j, "blueprints");
            return;
        }
        // Grid layout: town hall in the centre cell, the rest in the nearest cells that stay inside the colony's
        // initial claim (initialColonySize chunks around the centre), so every hut block registers with the colony.
        int largest = 0;
        for (final Entry e : j.entries)
        {
            if (e.resolved != null)
            {
                largest = Math.max(largest, Math.max(e.resolved.blueprint().getSizeX(), e.resolved.blueprint().getSizeZ()));
            }
        }
        final int cell = Math.min(48, largest + 3);
        final int claim = IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get() * 16 - 4;
        final List<int[]> slots = new ArrayList<>();
        for (int gx = -3; gx <= 3; gx++)
        {
            for (int gz = -3; gz <= 3; gz++)
            {
                if (gx == 0 && gz == 0)
                {
                    continue;
                }
                final double d = Math.sqrt((double) gx * gx + (double) gz * gz) * cell;
                if (d + cell / 2.0 <= claim)
                {
                    slots.add(new int[] {gx * cell, gz * cell});
                }
            }
        }
        slots.sort(Comparator.comparingDouble(o -> Math.hypot(o[0], o[1])));

        townHall.anchor = anchorFor(j, townHall.resolved.blueprint(), s.x, s.z);
        int next = 0;
        for (final Entry e : j.entries)
        {
            if (e == townHall || e.resolved == null)
            {
                continue;
            }
            if (next >= slots.size())
            {
                break;
            }
            final int[] o = slots.get(next++);
            e.anchor = anchorFor(j, e.resolved.blueprint(), s.x + o[0], s.z + o[1]);
        }
        j.townHall = townHall;
        if (NationsConfig.LEVEL_GROUND.get())
        {
            for (final Entry e : j.entries)
            {
                if (e.anchor != null)
                {
                    j.pads.add(pad(e.resolved.blueprint(), e.anchor));
                }
            }
            j.columns = new ArrayList<>(GroundBlend.columns(j.pads, NationsConfig.BLEND_APRON.get()));
            j.worked = new java.util.HashSet<>(j.columns);
            j.phase = Phase.LEVELLING;
            j.phaseStart = now;
            return;
        }
        create(service, j, now);
    }

    /** A building's pad: its footprint and the y of its ground layer (the block below its floor). */
    static GroundBlend.Pad pad(final Blueprint bp, final BlockPos anchor)
    {
        final BlockPos off = bp.getPrimaryBlockOffset();
        final int minX = anchor.getX() - off.getX();
        final int minZ = anchor.getZ() - off.getZ();
        final int floor = anchor.getY() - BlueprintTagUtils.getGroundAnchorOffset(bp, 1) + 1; // first block above the ground layer
        return new GroundBlend.Pad(minX, minZ, minX + bp.getSizeX() - 1, minZ + bp.getSizeZ() - 1, floor - 1);
    }

    /**
     * Plans one column of the levelling (docs/17-founding-sites.md section 17.3 item 3): its target ground top from
     * {@link GroundBlend#target} (the pad's height on a footprint and its walkway, a slope of {@value #SLOPE} around it),
     * then cuts natural blocks above the target (at most {@value #MAX_CUT}), fills below it (at most {@value #MAX_FILL};
     * the column's own surface block on top, its stone or sand under it, else dirt), and keeps liquids out: water or lava
     * standing above the new ground inside the worked area is drained, and where water or lava outside the area touches
     * the space above the new ground, a bank block is placed there instead. A column whose top is not natural ground
     * (a path, planks, anything with a block entity) is left alone. Loaded chunks only (never loads one).
     */
    private static void planColumn(final Job j, final long key)
    {
        final ServerLevel level = j.level;
        final int x = GroundBlend.x(key);
        final int z = GroundBlend.z(key);
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getSeaLevel(), z);
        if (!level.isLoaded(p))
        {
            return;
        }
        final int natural = solidTop(level, x, z);
        final BlockState surface = level.getBlockState(p.setY(natural));
        if (!natural(surface))
        {
            return;
        }
        final int target = GroundBlend.target(j.pads, NationsConfig.BLEND_APRON.get(), SLOPE, x, z, natural);
        final BlockState fill = fillFor(surface);
        final BlockState top = surfaceFor(surface, fill);
        final int highest = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        final List<long[]> outside = GroundBlend.outside(j.worked, x, z);
        int newTop = natural;
        if (target > natural)
        {
            for (int y = natural + 1; y <= target && y <= natural + MAX_FILL; y++)
            {
                final BlockState was = level.getBlockState(p.setY(y));
                if (!was.canBeReplaced() || was.hasBlockEntity())
                {
                    break;
                }
                edit(j, p, y == target ? top : fill);
                j.raised++;
                newTop = y;
            }
        }
        else if (target < natural)
        {
            newTop = Math.max(target, natural - MAX_CUT);
            final BlockState face = level.getBlockState(p.setY(newTop));
            if (face.is(net.minecraft.tags.BlockTags.DIRT) && !face.is(top.getBlock()) && top.is(net.minecraft.tags.BlockTags.DIRT))
            {
                edit(j, p, top); // the cut face gets the hill's grass back
            }
        }
        // Above the new ground: bank the edge against outside water or lava, drain liquids, and cut what is natural (trees and
        // plants too, so nothing is left floating).
        for (int y = newTop + 1; y <= newTop + MAX_CUT; y++)
        {
            final BlockState was = level.getBlockState(p.setY(y));
            if (was.hasBlockEntity())
            {
                continue;
            }
            final boolean wet = !was.getFluidState().isEmpty();
            final BlockState bank = outside.isEmpty() ? null : bankFor(level, outside, y, fill);
            if (bank != null)
            {
                if (wet || !was.blocksMotion())
                {
                    edit(j, p, bank);
                    j.liquids++;
                }
                continue; // a solid block here already holds the liquid back: leave it
            }
            if (wet)
            {
                if (was.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || drained(was))
                {
                    air(j, p);
                    j.liquids++;
                }
            }
            else if (y <= highest && natural(was))
            {
                air(j, p);
                j.cut++;
            }
        }
    }

    /** The bank block for a cell whose outside neighbour holds water or lava at that height, else null. */
    private static BlockState bankFor(final ServerLevel level, final List<long[]> outside, final int y, final BlockState fill)
    {
        final BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (final long[] o : outside)
        {
            q.set((int) o[0], y, (int) o[1]);
            if (!level.isLoaded(q))
            {
                continue;
            }
            final net.minecraft.world.level.material.FluidState f = level.getFluidState(q);
            if (f.is(net.minecraft.tags.FluidTags.LAVA))
            {
                return Blocks.STONE.defaultBlockState();
            }
            if (!f.isEmpty())
            {
                return fill.is(Blocks.SAND) || fill.is(Blocks.RED_SAND) ? Blocks.DIRT.defaultBlockState() : fill;
            }
        }
        return null;
    }

    /** Water plants that go with the water they stand in. */
    private static boolean drained(final BlockState state)
    {
        return state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS) || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT);
    }

    /** What a raised column is made of: its own stone or sand, else dirt. */
    static BlockState fillFor(final BlockState surface)
    {
        if (surface.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || surface.is(Blocks.SANDSTONE) || surface.is(Blocks.RED_SANDSTONE)
            || surface.is(Blocks.SAND) || surface.is(Blocks.RED_SAND) || surface.is(Blocks.TERRACOTTA))
        {
            return surface.getBlock().defaultBlockState();
        }
        return Blocks.DIRT.defaultBlockState();
    }

    /** The top block of a raised column: the column's own surface block when it is one, else the fill. */
    static BlockState surfaceFor(final BlockState surface, final BlockState fill)
    {
        if (surface.is(Blocks.GRASS_BLOCK) || surface.is(Blocks.PODZOL) || surface.is(Blocks.MYCELIUM) || surface.is(Blocks.COARSE_DIRT)
            || surface.is(Blocks.MOSS_BLOCK) || surface.is(Blocks.GRAVEL) || surface.is(Blocks.SNOW_BLOCK) || surface.is(Blocks.MUD))
        {
            return surface.getBlock().defaultBlockState();
        }
        return fill;
    }

    /** Y of the top solid ground block of a loaded column, looking through trees, plants and liquids. */
    static int solidTop(final ServerLevel level, final int x, final int z)
    {
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        final int min = level.getMinBuildHeight();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        int steps = 0;
        while (y > min && steps++ < 64)
        {
            final BlockState state = level.getBlockState(pos.setY(y));
            if (state.blocksMotion() && state.getFluidState().isEmpty() && !TerrainProbe.notGround(state))
            {
                break;
            }
            y--;
        }
        return y;
    }

    private static void edit(final Job j, final BlockPos p, final BlockState to)
    {
        j.editPos.add(p.immutable());
        j.editTo.add(to);
    }

    private static void air(final Job j, final BlockPos p)
    {
        j.airPos.add(p.immutable());
        j.airTo.add(Blocks.AIR.defaultBlockState());
    }

    /** Ground, rock, sand, snow, plants and trees without a block entity: what levelling may cut. */
    public static boolean natural(final BlockState state)
    {
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty())
        {
            return false;
        }
        return state.is(net.minecraft.tags.BlockTags.DIRT) || state.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
            || state.is(net.minecraft.tags.BlockTags.SAND) || state.is(net.minecraft.tags.BlockTags.TERRACOTTA)
            || state.is(net.minecraft.tags.BlockTags.LOGS) || state.is(net.minecraft.tags.BlockTags.LEAVES)
            || state.is(net.minecraft.tags.BlockTags.REPLACEABLE) || state.is(net.minecraft.tags.BlockTags.FLOWERS)
            || state.is(net.minecraft.tags.BlockTags.SNOW) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY)
            || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.SNOW_BLOCK)
            || state.is(Blocks.COAL_ORE) || state.is(Blocks.IRON_ORE) || state.is(Blocks.COPPER_ORE);
    }

    /**
     * One tick of levelling: plans up to {@value #COLUMNS_PER_TICK} columns, then changes up to {@value #CUT_PER_TICK}
     * blocks, solid ones first; true when all are done.
     */
    private static boolean level(final Job j)
    {
        if (j.planNext < j.columns.size())
        {
            final int end = Math.min(j.columns.size(), j.planNext + COLUMNS_PER_TICK);
            for (int i = j.planNext; i < end; i++)
            {
                planColumn(j, j.columns.get(i));
            }
            j.planNext = end;
            if (j.planNext >= j.columns.size())
            {
                j.editPos.addAll(j.airPos);
                j.editTo.addAll(j.airTo);
                j.airPos.clear();
                j.airTo.clear();
            }
            return false;
        }
        final int end = Math.min(j.editPos.size(), j.editNext + CUT_PER_TICK);
        for (int i = j.editNext; i < end; i++)
        {
            final BlockPos p = j.editPos.get(i);
            final BlockState was = j.level.getBlockState(p);
            final BlockState to = j.editTo.get(i);
            if (was == to || was.hasBlockEntity())
            {
                continue;
            }
            j.donePos.add(p);
            j.doneWas.add(was);
            j.doneTo.add(to);
            j.level.setBlock(p, to, 2);
        }
        j.editNext = end;
        return j.editNext >= j.editPos.size();
    }

    /** Creates the colony and queues the pastes (town hall first). */
    private void create(final NationsService service, final Job j, final long now)
    {
        final Settlement s = j.settlement;
        final Entry townHall = j.townHall;
        if (!j.donePos.isEmpty())
        {
            ColonyNations.LOGGER.info("[colonynations] {}: levelled the ground, {} block(s) cut, {} filled, {} liquid block(s) drained or banked",
                s.name, j.cut, j.raised, j.liquids);
        }
        final Blueprint hallBp = townHall.resolved.blueprint();
        final BlockPos hallOff = hallBp.getPrimaryBlockOffset();
        final int hallMinX = townHall.anchor.getX() - hallOff.getX();
        final int hallMinZ = townHall.anchor.getZ() - hallOff.getZ();
        lastLevelling = new Levelling(s.id, j.cut, hallMinX, hallMinZ, hallMinX + hallBp.getSizeX() - 1, hallMinZ + hallBp.getSizeZ() - 1,
            townHall.anchor.getY() - BlueprintTagUtils.getGroundAnchorOffset(hallBp, 1) + 1, j.raised, j.liquids);
        final Nation nation = service.state().nation(s.nation);
        if (nation == null)
        {
            fail(service, j, "nation");
            return;
        }
        final FakePlayer owner = FakeOwners.get(j.level, nation);
        final IColony colony;
        creating = true;
        try
        {
            colony = IColonyManager.getInstance().createColony(j.level, townHall.anchor, owner, s.name, townHall.resolved.pack());
        }
        finally
        {
            creating = false;
        }
        if (colony == null)
        {
            fail(service, j, "colony");
            return;
        }
        // The owner must not keep the colony awake: MineColonies ticks a colony while an "important" player
        // (online owner/officer) or a close subscriber exists (ground truth item 2).
        colony.getPackageManager().removeImportantColonyPlayer(owner);
        colony.getPackageManager().removeCloseSubscriber(owner);
        j.colony = colony;
        s.colonyId = colony.getID();
        s.x = townHall.anchor.getX();
        s.y = townHall.anchor.getY();
        s.z = townHall.anchor.getZ();
        service.markDirty();
        NeoForge.EVENT_BUS.post(new SettlementFoundedEvent(s.id, s.nation, s.dimension, colony.getID()));

        // Town hall first: Structurize runs its queue in order.
        final List<Entry> order = new ArrayList<>(j.entries);
        order.sort(Comparator.comparingInt(e -> e == townHall ? 0 : 1));
        for (final Entry e : order)
        {
            if (e.anchor == null)
            {
                continue;
            }
            final Blueprint bp = e.resolved.blueprint();
            bp.setRotationMirror(RotationMirror.NONE, j.level);
            final CreativeBuildingStructureHandler handler = new CreativeBuildingStructureHandler(j.level, e.anchor, bp, RotationMirror.NONE, true);
            e.op = new TrackedOperation(new PlaceStructureOperation(new StructurePlacer(handler), owner));
            Manager.addToQueue(e.op);
        }
        j.phase = Phase.PLACING;
        j.phaseStart = now;
    }

    /**
     * Anchor for a blueprint whose footprint is centred on (cx, cz): ground level of the blueprint on the median
     * surface of the footprint, with dirt filled under it where the ground is lower (at most {@value #MAX_FILL}).
     */
    private static BlockPos anchorFor(final Job j, final Blueprint bp, final int cx, final int cz)
    {
        return anchorFor(j.level, j.settlement.y, j.filled, bp, cx, cz);
    }

    static BlockPos anchorFor(final ServerLevel level, final int fallbackY, final List<BlockPos> filled, final Blueprint bp, final int cx,
                              final int cz)
    {
        final BlockPos off = bp.getPrimaryBlockOffset();
        final int minX = cx - bp.getSizeX() / 2;
        final int minZ = cz - bp.getSizeZ() / 2;
        final List<Integer> tops = new ArrayList<>();
        for (int x = minX; x < minX + bp.getSizeX(); x += 2)
        {
            for (int z = minZ; z < minZ + bp.getSizeZ(); z += 2)
            {
                tops.add(TerrainProbe.groundTop(level, x, z));
            }
        }
        tops.sort(Integer::compare);
        final int ground = tops.isEmpty() ? fallbackY : tops.get(tops.size() / 2);
        final int groundOffset = BlueprintTagUtils.getGroundAnchorOffset(bp, 1);
        final int anchorY = ground + groundOffset;
        final int bottom = anchorY - off.getY();
        final BlockState dirt = Blocks.DIRT.defaultBlockState();
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = minX; x < minX + bp.getSizeX(); x++)
        {
            for (int z = minZ; z < minZ + bp.getSizeZ(); z++)
            {
                final int top = TerrainProbe.groundTop(level, x, z);
                for (int y = top + 1; y < bottom && y <= top + MAX_FILL; y++)
                {
                    p.set(x, y, z);
                    if (level.getBlockState(p).canBeReplaced())
                    {
                        level.setBlock(p, dirt, 2);
                        filled.add(p.immutable());
                    }
                }
            }
        }
        return new BlockPos(minX + off.getX(), anchorY, minZ + off.getZ());
    }

    private void settle(final NationsService service, final Job j)
    {
        final Settlement s = j.settlement;
        int placed = 0;
        for (final Entry e : j.entries)
        {
            final BuildingRecord record = s.buildings.get(e.index);
            if (e.anchor == null || e.resolved == null)
            {
                record.placed = false;
                continue;
            }
            final IBuilding building = j.colony.getServerBuildingManager().getBuilding(e.anchor);
            if (building == null)
            {
                record.placed = false;
                ColonyNations.LOGGER.warn("[colonynations] {}: {} at {} did not register with the colony", s.name, e.type, e.anchor.toShortString());
                continue;
            }
            if (building.getTileEntity() != null)
            {
                building.getTileEntity().setColony(j.colony);
            }
            building.setStructurePack(e.resolved.pack());
            building.setBlueprintPath(e.resolved.subPath());
            building.setBuildingLevel(e.level);
            building.setRotationMirror(RotationMirror.NONE);
            building.onUpgradeComplete(e.resolved.blueprint(), e.level);
            // Beds, racks and workstations: the paste ran before the hut block existed (BlockRegistration).
            BlockRegistration.pasted(j.level, building, e.resolved.blueprint(), e.anchor);
            record.level = e.level;
            record.dx = e.anchor.getX() - s.x;
            record.dz = e.anchor.getZ() - s.z;
            record.placed = true;
            placed++;
        }
        s.state = SettlementState.REAL;
        s.blocksRegistered = true;
        if (com.aexm.colonynations.outpost.Outposts.isOutpost(s))
        {
            com.aexm.colonynations.core.OutpostColonies.afterSettle(service, s, j.colony);
        }
        service.markDirty();
        ColonyNations.LOGGER.info("[colonynations] founded {} (colony {}) with {}/{} buildings in style {}", s.name, s.colonyId, placed,
            s.buildings.size(), s.stylePack);
        job = null;
    }

    private void fail(final NationsService service, final Job j, final String reason)
    {
        if (j.colony == null)
        {
            // Nothing real was created: undo our ground fill and leave the settlement abstract.
            for (final BlockPos p : j.filled)
            {
                if (j.level.getBlockState(p).is(Blocks.DIRT))
                {
                    j.level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                }
            }
            // ... and put back what levelling changed, last first (only blocks still as levelling left them).
            for (int i = j.donePos.size() - 1; i >= 0; i--)
            {
                if (j.level.getBlockState(j.donePos.get(i)) == j.doneTo.get(i))
                {
                    j.level.setBlock(j.donePos.get(i), j.doneWas.get(i), 2);
                }
            }
            j.settlement.state = SettlementState.ABSTRACT;
            block(service, j.settlement, reason);
        }
        else
        {
            j.settlement.state = SettlementState.REAL;
            service.markDirty();
        }
        job = null;
    }

    private static void block(final NationsService service, final Settlement s, final String reason)
    {
        s.blockedReason = reason;
        s.blockedDay = service.state().day;
        s.blockedTick = service.server().overworld().getGameTime();
        s.blockedCount++;
        service.markDirty();
        ColonyNations.LOGGER.info("[colonynations] {} cannot be founded at {} {}: {}", s.name, s.x, s.z, reason);
        // docs/17-founding-sites.md: water or rough ground: ask the generator for the nearest land that fits.
        if (("water".equals(reason) || "terrain".equals(reason)) && service.watcher().rescreen(service, s))
        {
            ColonyNations.LOGGER.info("[colonynations] {}: looking for better land within {} blocks", s.name, NationsConfig.RELOCATE_SHIFT.get());
        }
    }
}
