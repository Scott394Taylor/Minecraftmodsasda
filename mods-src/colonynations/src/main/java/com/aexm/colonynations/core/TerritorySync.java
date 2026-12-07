package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.FactionEnteredEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.TerritoryCrossingPayload;
import com.aexm.colonynations.network.TerritoryPalettePayload;
import com.aexm.colonynations.network.TerritoryRegionPayload;
import com.aexm.colonynations.persist.ExploredSavedData;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.EntryTracker;
import com.aexm.colonynations.territory.ExploredSet;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.SyncPlanner;
import com.aexm.colonynations.territory.TerritoryMap;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sends the territory layer to players (spec 03 section 3.4; docs/territory/design.md section 8.2). One
 * {@link SyncPlanner} per online player decides what to send; this class builds the palette (the factions the player
 * may see, with tooltip text and settlement markers), turns the planner's messages into payloads and sends them to
 * clients that have Colony Nations. Runs on the server thread from {@link TerritoryService#tick}.
 */
public final class TerritorySync
{
    /** How often a player's palette is rebuilt (it changes when they meet a faction or a relation changes). */
    private static final int PALETTE_TICKS = 20;
    /** How often the holder under a player is checked for "Faction entered". */
    private static final int ENTRY_TICKS = 10;
    /** How often the chunks around a player are marked explored. */
    private static final int EXPLORE_TICKS = 20;
    /** Visibility modes (config {@code territory.sync.visibility}; spec 03 section 3.3). */
    public static final String KNOWN = "known";
    public static final String EXPLORED = "explored";
    public static final String EVERYTHING = "everything";
    /** The explored set of a player not yet loaded: nothing explored. */
    private static final ExploredSet NOTHING = new ExploredSet();

    private final NationsService svc;
    private final Map<String, Player> players = new HashMap<>();
    private final Map<String, Set<Long>> changed = new HashMap<>();
    private long ticks;
    private long totalBytes;
    private long paletteMessages;
    private long entered;
    private long crossingMessages;
    private int errors;

    /** One player's planner, the palette last built for them, their border crossings and explored chunks. */
    private static final class Player
    {
        final SyncPlanner planner;
        final EntryTracker entries = new EntryTracker(0);
        final int phase = (int) (Math.random() * 20);
        /** Explored chunks of the player in {@link #exploredDim} (the world save's set, shared, not a copy). */
        ExploredSet explored;
        String exploredDim;
        /** Mode "explored": factions found on chunks the player explored (added to the palette, design.md section 9.3). */
        final Set<String> seen = new HashSet<>();
        List<String> ids = List.of();
        int signature;
        TerritoryPalettePayload payload;
        int paletteBytes;
        long builtTick = Long.MIN_VALUE;
        String builtDim;

        Player(final SyncPlanner planner)
        {
            this.planner = planner;
        }
    }

    TerritorySync(final NationsService svc)
    {
        this.svc = svc;
    }

    /** The engine changed these regions of {@code dimension} (called from {@link TerritoryService}'s publish). */
    void noteChanged(final String dimension, final Iterable<Long> regionKeys)
    {
        final Set<Long> set = changed.computeIfAbsent(dimension, k -> new LinkedHashSet<>());
        for (final long rk : regionKeys)
        {
            set.add(rk);
        }
    }

    void tick(final Map<String, TerritoryService.Dim> dims)
    {
        ticks++;
        if (!NationsConfig.loaded())
        {
            changed.clear();
            return;
        }
        try
        {
            final boolean sync = NationsConfig.TERRITORY_SYNC.get();
            final Set<String> online = new HashSet<>();
            for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
            {
                final String uuid = p.getStringUUID();
                online.add(uuid);
                final String dim = p.level().dimension().location().toString();
                final TerritoryService.Dim d = dims.get(dim);
                final TerritoryMap map = d == null ? null : d.engine.map;
                final Player pl = players.computeIfAbsent(uuid, k -> new Player(
                    new SyncPlanner(NationsConfig.TERRITORY_SYNC_BYTES_PER_SECOND.get(), NationsConfig.TERRITORY_SYNC_BURST.get())));
                final Set<Long> dirty = new LinkedHashSet<>(changed.getOrDefault(dim, Set.of()));
                // a client without Colony Nations has no channel (the payloads are optional): it is sent nothing
                final boolean send = sync && NetworkRegistry.hasChannel(p.connection, TerritoryRegionPayload.TYPE.id());
                if ((ticks + pl.phase) % ENTRY_TICKS == 0)
                {
                    crossings(p, pl, dim, map, send);
                }
                if ((ticks + pl.phase) % EXPLORE_TICKS == 0)
                {
                    explore(p, pl, uuid, dim, dirty);
                }
                if (send)
                {
                    step(p, pl, uuid, dim, map, dirty);
                }
            }
            players.keySet().retainAll(online);
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] territory sync failed; skipping", e);
            }
        }
        changed.clear();
    }

    /**
     * Spec 03 Public API "Faction entered": the holder under the player changed since the last check. The event names
     * every faction; the player's client is told only of factions in their palette (the toast, design.md section 9.2).
     */
    private void crossings(final ServerPlayer p, final Player pl, final String dim, final TerritoryMap map, final boolean send)
    {
        final int cx = p.chunkPosition().x;
        final int cz = p.chunkPosition().z;
        final EntryTracker.Crossing c = pl.entries.update(dim, map == null ? null : map.ownerAt(cx, cz), ticks);
        if (c == null)
        {
            return;
        }
        entered++;
        NeoForge.EVENT_BUS.post(new FactionEnteredEvent(p, dim, cx, cz, c.from(), c.to()));
        if (c.from() != null && c.to() != null)
        {
            svc.territory().adjacency().crossing(c.from(), c.to()); // crossing traffic (Phase 4)
        }
        if (!send)
        {
            return;
        }
        final String from = shown(pl, c.from());
        final String to = shown(pl, c.to());
        if (!from.equals(to))
        {
            PacketDistributor.sendToPlayer(p, new TerritoryCrossingPayload(dim, from, to));
            crossingMessages++;
        }
    }

    /** The faction id as this player's client may hear it: "" for nobody's land and for a faction not in their palette. */
    static String shown(final Player pl, final String faction)
    {
        return faction != null && pl.ids.contains(faction) ? faction : "";
    }

    /**
     * Visibility mode "explored only": the chunks around the player count as explored, kept per player and dimension
     * in the world save. Kept in every mode, so switching a world to "explored" later starts from where players have
     * been (design.md section 9.3).
     */
    private void explore(final ServerPlayer p, final Player pl, final String uuid, final String dim, final Set<Long> dirty)
    {
        if (!(p.level() instanceof ServerLevel level))
        {
            return;
        }
        final ExploredSavedData data = ExploredSavedData.get(level);
        final ExploredSet set = exploredOf(pl, uuid, dim, level);
        final List<Long> fresh = new ArrayList<>();
        if (set.markAround(p.chunkPosition().x, p.chunkPosition().z, NationsConfig.TERRITORY_EXPLORE_RADIUS.get(), fresh) > 0)
        {
            data.setDirty();
            dirty.addAll(fresh);
        }
    }

    /** The player's explored set for a dimension (loaded from the world save on first use there). */
    private static ExploredSet exploredOf(final Player pl, final String uuid, final String dim, final ServerLevel level)
    {
        if (pl.explored == null || !dim.equals(pl.exploredDim))
        {
            pl.explored = ExploredSavedData.get(level).of(uuid);
            pl.exploredDim = dim;
            pl.seen.clear();
        }
        return pl.explored;
    }

    private void step(final ServerPlayer p, final Player pl, final String uuid, final String dim, final TerritoryMap map, final Set<Long> dirty)
    {
        final String mode = NationsConfig.TERRITORY_VISIBILITY.get();
        final boolean exploredOnly = EXPLORED.equals(mode);
        if (exploredOnly && p.level() instanceof ServerLevel level)
        {
            exploredOf(pl, uuid, dim, level);
        }
        if (pl.payload == null || !dim.equals(pl.builtDim) || ticks - pl.builtTick >= PALETTE_TICKS)
        {
            buildPalette(pl, uuid, dim, mode);
        }
        // never null in mode "explored": null would show every chunk
        pl.planner.setExplored(exploredOnly ? (pl.explored != null && dim.equals(pl.exploredDim) ? pl.explored : NOTHING) : null);
        final int crx = Grid.regionOf(p.chunkPosition().x);
        final int crz = Grid.regionOf(p.chunkPosition().z);
        for (final SyncPlanner.Msg m : pl.planner.tick(map, dim, pl.ids, pl.signature, crx, crz, NationsConfig.TERRITORY_SYNC_RADIUS.get(),
            NationsConfig.TERRITORY_SYNC_CHECKS.get(), 100, dirty))
        {
            if (m instanceof SyncPlanner.Palette)
            {
                final int size = pl.paletteBytes;
                pl.planner.spend(size);
                totalBytes += size;
                paletteMessages++;
                PacketDistributor.sendToPlayer(p, pl.payload);
            }
            else if (m instanceof SyncPlanner.Region r)
            {
                totalBytes += r.data().length + SyncPlanner.REGION_OVERHEAD;
                PacketDistributor.sendToPlayer(p, new TerritoryRegionPayload(r.dimension(), r.rx(), r.rz(), r.data()));
            }
        }
        if (exploredOnly && pl.seen.addAll(pl.planner.drainUnseen()))
        {
            pl.payload = null; // a faction's land was found on an explored chunk: rebuild the palette next tick
        }
    }

    /**
     * The factions {@code uuid} may see in {@code dim}: their own first, then the others by id. Mode "known": the ones
     * they have met. Mode "explored": those, and every faction whose land they have been near ({@link Player#seen});
     * the planner then hides every chunk they have not explored. Mode "everything": all.
     */
    private void buildPalette(final Player pl, final String uuid, final String dim, final String mode)
    {
        final WorldState state = svc.state();
        final long day = state.day;
        final boolean everything = EVERYTHING.equals(mode);
        final boolean exploredOnly = EXPLORED.equals(mode);
        final Nation own = Factions.factionOf(state, uuid);
        final List<Nation> shown = new ArrayList<>();
        final Set<String> met = new HashSet<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                continue;
            }
            final boolean known = n == own || FactionDirectory.insight(state, n, uuid) >= Diplomacy.MET;
            if (known)
            {
                met.add(n.id);
            }
            if (known || everything || exploredOnly && pl.seen.contains(n.id))
            {
                shown.add(n);
            }
        }
        shown.sort(Comparator.comparing((Nation n) -> n != own).thenComparing(n -> n.id));
        final List<String> ids = new ArrayList<>();
        final List<TerritoryPalettePayload.Entry> entries = new ArrayList<>();
        final List<TerritoryPalettePayload.Marker> markers = new ArrayList<>();
        for (final Nation n : shown)
        {
            if (ids.size() >= TerritoryPalettePayload.MAX_FACTIONS)
            {
                break;
            }
            ids.add(n.id);
            final int index = ids.size();
            final Component government = n.government == null ? Component.translatable("colonynations.gov.title.none")
                : Component.translatable("colonynations.government." + n.government);
            final Component relation;
            if (n == own)
            {
                relation = Component.translatable("colonynations.territory.tooltip.own");
            }
            else if (own != null)
            {
                relation = NationsViews.standingText(Diplomacy.view(state, own, n, day).standing());
            }
            else
            {
                relation = Component.translatable("colonynations.territory.tooltip.no_faction");
            }
            entries.add(new TerritoryPalettePayload.Entry(n.id, n.color >= 0 ? n.color : Factions.colorFor(n.id), DiplomacyService.name(n),
                government, relation, n == own));
            for (final Settlement s : Factions.holdings(state, n))
            {
                if (!dim.equals(s.dimension) || markers.size() >= TerritoryPalettePayload.MAX_MARKERS)
                {
                    continue;
                }
                // mode "explored": a settlement of a faction not met shows only once its own chunk is explored
                if (exploredOnly && !met.contains(n.id)
                    && (pl.explored == null || !dim.equals(pl.exploredDim) || !pl.explored.has(s.x >> 4, s.z >> 4)))
                {
                    continue;
                }
                final boolean exact = n == own || everything || FactionDirectory.visited(state, s, uuid);
                markers.add(new TerritoryPalettePayload.Marker(index, s.name == null ? "" : s.name, exact ? s.x : FactionDirectory.approx(s.x),
                    exact ? s.z : FactionDirectory.approx(s.z), s.id.equals(n.capital), !exact, s.tier.ordinal(),
                    com.aexm.colonynations.outpost.Outposts.isOutpost(s)));
            }
        }
        final TerritoryPalettePayload payload = new TerritoryPalettePayload(dim, entries, markers);
        // The signature is the hash of the encoded payload: stable while nothing shown changes, whatever Component's
        // own hashCode does.
        final byte[] encoded = encode(payload);
        pl.ids = ids;
        pl.signature = java.util.Arrays.hashCode(encoded) * 31 + mode.hashCode();
        pl.paletteBytes = encoded.length + SyncPlanner.REGION_OVERHEAD;
        pl.payload = payload;
        pl.builtTick = ticks;
        pl.builtDim = dim;
    }

    private byte[] encode(final TerritoryPalettePayload payload)
    {
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), svc.server().registryAccess());
        try
        {
            TerritoryPalettePayload.CODEC.encode(buf, payload);
            final byte[] out = new byte[buf.readableBytes()];
            buf.getBytes(buf.readerIndex(), out);
            return out;
        }
        finally
        {
            buf.release();
        }
    }

    // ------------------------------------------------------------------------------------------------ GameTests, admin

    /** Bytes sent to all players since the server started (payload bodies plus a fixed overhead per message). */
    public long totalBytes()
    {
        return totalBytes;
    }

    public long paletteMessages()
    {
        return paletteMessages;
    }

    /** Border crossings seen ("Faction entered" events posted) and crossing messages sent to clients since start. */
    public long[] crossingStats()
    {
        return new long[] {entered, crossingMessages};
    }

    /** The faction ids on a player's palette, in index order (empty when the player has none yet). */
    public List<String> paletteOf(final String uuid)
    {
        final Player pl = players.get(uuid);
        return pl == null ? List.of() : pl.ids;
    }

    /** What {@link #simulate} saw: the palette, every message, bytes counted and the last tick that sent anything. */
    public record Simulation(List<String> palette, List<SyncPlanner.Msg> messages, long bytes, int lastBusyTick, int paletteBytes,
                             List<TerritoryPalettePayload.Marker> markers)
    {
    }

    /**
     * GameTests: what the sync would send a viewer (a player UUID, online or not) standing at a chunk, tick by tick,
     * without sending anything. Uses the same palette rule, planner, budget and config as real players.
     */
    public Simulation simulate(final String uuid, final String dim, final int chunkX, final int chunkZ, final int ticks)
    {
        return simulate(uuid, dim, chunkX, chunkZ, ticks, NationsConfig.TERRITORY_VISIBILITY.get(), null);
    }

    /**
     * As above, in visibility {@code mode} ({@link #KNOWN}, {@link #EXPLORED} or {@link #EVERYTHING}) whatever the config
     * says; in mode "explored" the viewer has explored the chunks of {@code explored} (null = none). The palette is
     * rebuilt when the planner finds an unmet faction's land on an explored chunk, as for a real player; the result's
     * palette is the last one.
     */
    public Simulation simulate(final String uuid, final String dim, final int chunkX, final int chunkZ, final int ticks, final String mode,
                               final ExploredSet explored)
    {
        final TerritoryService.Dim d = svc.territory().dim(dim);
        final TerritoryMap map = d == null ? null : d.engine.map;
        final Player pl = new Player(new SyncPlanner(NationsConfig.TERRITORY_SYNC_BYTES_PER_SECOND.get(), NationsConfig.TERRITORY_SYNC_BURST.get()));
        final boolean exploredOnly = EXPLORED.equals(mode);
        pl.explored = explored == null ? NOTHING : explored;
        pl.exploredDim = dim;
        buildPalette(pl, uuid, dim, mode);
        final List<SyncPlanner.Msg> all = new ArrayList<>();
        int last = -1;
        for (int t = 0; t < ticks; t++)
        {
            pl.planner.setExplored(exploredOnly ? pl.explored : null);
            final List<SyncPlanner.Msg> out = pl.planner.tick(map, dim, pl.ids, pl.signature, Grid.regionOf(chunkX), Grid.regionOf(chunkZ),
                NationsConfig.TERRITORY_SYNC_RADIUS.get(), NationsConfig.TERRITORY_SYNC_CHECKS.get(), 100, Set.of());
            for (final SyncPlanner.Msg m : out)
            {
                if (m instanceof SyncPlanner.Palette)
                {
                    pl.planner.spend(pl.paletteBytes);
                }
            }
            if (exploredOnly && pl.seen.addAll(pl.planner.drainUnseen()))
            {
                buildPalette(pl, uuid, dim, mode);
            }
            if (!out.isEmpty())
            {
                last = t;
            }
            all.addAll(out);
        }
        return new Simulation(pl.ids, all, pl.planner.sentBytes(), last, pl.paletteBytes, pl.payload == null ? List.of() : pl.payload.markers());
    }

    /** What the sync would send this player for one region now, without sending it (GameTests). */
    public int[] viewFor(final String uuid, final TerritoryMap map, final long regionKey)
    {
        final Player pl = players.get(uuid);
        if (pl == null || map == null)
        {
            return null;
        }
        final Map<String, Integer> palette = new HashMap<>();
        for (int i = 0; i < pl.ids.size(); i++)
        {
            palette.put(pl.ids.get(i), i + 1);
        }
        return com.aexm.colonynations.territory.TerritoryView.cells(map, regionKey, palette);
    }

    /** Bytes and messages the planner of one player has sent. */
    public long[] statsOf(final String uuid)
    {
        final Player pl = players.get(uuid);
        return pl == null ? new long[] {0, 0, 0, 0} : new long[] {pl.planner.sentBytes(), pl.planner.regionMessages(), pl.planner.checked(),
            pl.planner.regionsHeld()};
    }
}
