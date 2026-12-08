package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.map.RegionLayer;
import com.aexm.colonynations.overhaul.net.RegionLayerPayload;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.ExploredSavedData;
import com.aexm.colonynations.territory.ExploredSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sends the region layer to players (design 1.3 and 14.2, D-V22). Per online player with Colony Nations: the blocks of
 * 32 x 32 chunks within {@code overhaul.mapSync.radiusBlocks} are checked nearest first, a few a tick; a block is sent
 * when what this player would see in it changed since it was last sent (new cells, ownership, a faction met, a region
 * explored), within the player's own byte budget. A sweep is followed by a rest of {@link #REST_TICKS}, cut short when
 * the player enters another block. Visibility follows Territory 03 (design 14.2): an owner is sent only when the faction
 * is on the player's territory palette; a region's name and its province's name only when the player has explored a
 * chunk of it in that block (03's explored chunks), or always in visibility "everything"; a settled region's name (its
 * settlement's) never. Server thread, called from {@link RegionService}'s tick.
 */
public final class RegionSync
{
    /** Fixed cost counted per message besides its data (as Territory 03's {@code SyncPlanner.REGION_OVERHEAD}). */
    public static final int OVERHEAD = 24;
    public static final int REST_TICKS = 100;
    private static final byte[] EMPTY = new byte[0];
    private static final Map<Integer, int[][]> ORDERS = new HashMap<>();

    private final Map<String, Viewer> viewers = new HashMap<>();
    private final Map<String, Map<String, Integer>> provinceKeys = new HashMap<>();
    private long ticks;
    private long bytes;
    private long messages;
    private long built;
    private int errors;

    private static final class Viewer
    {
        String dim;
        double tokens;
        final Map<Long, Integer> sent = new HashMap<>();
        int cursor;
        int bx = Integer.MIN_VALUE;
        int bz = Integer.MIN_VALUE;
        long restUntil;

        Viewer(final double tokens)
        {
            this.tokens = tokens;
        }
    }

    /** One tick; true when any player's blocks were checked. */
    boolean tick(final NationsService svc, final long deadline)
    {
        ticks++;
        if (!OverhaulConfig.mapSync())
        {
            viewers.clear();
            return false;
        }
        final double rate = OverhaulConfig.mapSyncBytesPerSecond() / 20.0;
        final int burst = OverhaulConfig.mapSyncBurst();
        final int checks = OverhaulConfig.mapSyncChecks();
        final int[][] order = order(OverhaulConfig.mapSyncRadius());
        final boolean everything = everything();
        final Set<String> online = new HashSet<>();
        boolean worked = false;
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            online.add(uuid);
            if (!NetworkRegistry.hasChannel(p.connection, RegionLayerPayload.TYPE.id()) || !(p.level() instanceof ServerLevel level))
            {
                continue;
            }
            final Viewer v = viewers.computeIfAbsent(uuid, k -> new Viewer(burst));
            v.tokens = Math.min(burst, v.tokens + rate);
            final String dim = level.dimension().location().toString();
            if (!dim.equals(v.dim))
            {
                v.dim = dim;
                v.sent.clear();
                v.cursor = 0;
                v.restUntil = 0;
            }
            final int bx = RegionLayer.blockOf(p.chunkPosition().x);
            final int bz = RegionLayer.blockOf(p.chunkPosition().z);
            if (bx != v.bx || bz != v.bz)
            {
                v.bx = bx;
                v.bz = bz;
                v.cursor = 0;
                v.restUntil = 0;
            }
            if (ticks < v.restUntil)
            {
                continue;
            }
            final RegionStore store = RegionService.store(dim);
            if (store == null || store.cellCount() == 0)
            {
                continue;
            }
            final ExploredSet explored = everything ? null : ExploredSavedData.get(level).of(uuid);
            final List<String> palette = svc.territory().sync().paletteOf(uuid);
            worked = true;
            try
            {
                for (int k = 0; k < checks; k++)
                {
                    if (k > 0 && System.nanoTime() > deadline)
                    {
                        break;
                    }
                    if (v.cursor >= order.length)
                    {
                        v.cursor = 0;
                        v.restUntil = ticks + REST_TICKS;
                        break;
                    }
                    final int x = bx + order[v.cursor][0];
                    final int z = bz + order[v.cursor][1];
                    final byte[] data = data(store, dim, x, z, palette, explored);
                    final long key = key(x, z);
                    final int sig = data.length == 0 ? 0 : Arrays.hashCode(data) | 1;
                    final Integer prev = v.sent.get(key);
                    if (prev == null ? sig == 0 : prev == sig)
                    {
                        v.cursor++;
                        continue;
                    }
                    final int cost = data.length + OVERHEAD;
                    if (v.tokens < cost)
                    {
                        break; // this block again once the budget allows
                    }
                    v.tokens -= cost;
                    PacketDistributor.sendToPlayer(p, new RegionLayerPayload(dim, x, z, data));
                    bytes += cost;
                    messages++;
                    if (sig == 0)
                    {
                        v.sent.remove(key);
                    }
                    else
                    {
                        v.sent.put(key, sig);
                    }
                    v.cursor++;
                }
            }
            catch (final RuntimeException e)
            {
                v.cursor++;
                if (errors++ < 5)
                {
                    ColonyNations.LOGGER.error("[colonynations] overhaul: region layer for a player failed; skipping a block", e);
                }
            }
        }
        viewers.keySet().retainAll(online);
        return worked;
    }

    /** Territory 03's visibility "everything": every region's name and every faction is sent. */
    static boolean everything()
    {
        return NationsConfig.loaded() && "everything".equals(NationsConfig.TERRITORY_VISIBILITY.get());
    }

    /** The coded block a viewer with this palette and explored set gets (empty: no region there). */
    byte[] data(final RegionStore store, final String dim, final int bx, final int bz, final List<String> palette, final ExploredSet explored)
    {
        built++;
        final Map<String, Integer> keys = provinceKeys.computeIfAbsent(dim, k -> new HashMap<>());
        final RegionLayer.Block b = RegionLayer.build(store, bx, bz, RegionService::owner, palette::contains, explored == null ? null : explored::has,
            id -> keys.computeIfAbsent(id, k -> keys.size() + 1));
        if (b == null)
        {
            return EMPTY;
        }
        final byte[] data = RegionLayer.encode(b);
        return data.length > RegionLayer.MAX_BYTES ? EMPTY : data;
    }

    /** GameTests: the block as a viewer (online or not) with this explored set would get it now, decoded; null when empty. */
    public RegionLayer.Block preview(final NationsService svc, final String uuid, final String dim, final int bx, final int bz, final ExploredSet explored)
    {
        final RegionStore store = RegionService.store(dim);
        if (store == null)
        {
            return null;
        }
        final byte[] data = data(store, dim, bx, bz, svc.territory().sync().paletteOf(uuid), explored);
        return data.length == 0 ? null : RegionLayer.decode(data);
    }

    private static long key(final int bx, final int bz)
    {
        return ((long) bx << 32) | (bz & 0xFFFFFFFFL);
    }

    /** Offsets within a square of the radius, nearest first (ring, then distance, then x, then z). */
    static int[][] order(final int radius)
    {
        return ORDERS.computeIfAbsent(radius, r -> {
            final List<int[]> out = new ArrayList<>();
            for (int x = -r; x <= r; x++)
            {
                for (int z = -r; z <= r; z++)
                {
                    out.add(new int[] {x, z});
                }
            }
            out.sort(Comparator.<int[]>comparingInt(o -> Math.max(Math.abs(o[0]), Math.abs(o[1])))
                .thenComparingInt(o -> o[0] * o[0] + o[1] * o[1]).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
            return out.toArray(new int[0][]);
        });
    }

    /** Bytes (with overhead), messages sent and blocks built since the server started. */
    public long[] stats()
    {
        return new long[] {bytes, messages, built};
    }

    void clear()
    {
        viewers.clear();
        provinceKeys.clear();
    }
}
