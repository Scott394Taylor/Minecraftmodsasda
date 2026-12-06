package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.worldgen.TerrainProbe;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Territory 5.1 (docs/territory/design.md section 11.8): estimates the terrain of unloaded chunks on one background
 * thread, so the server tick never waits for the world generator. Only the generator's own planning calls run there
 * ({@code ChunkGenerator.getBaseHeight} and the biome source with the level's {@link RandomState}); the results are
 * handed back through a queue and written into the territory cache by the server thread ({@link #drain}). Nothing in
 * the world, the engine or the cache is touched from the worker.
 * <p>
 * Thread safety of the generator is {@code UNVERIFIED} from source: vanilla generates chunks (and places structures,
 * which ask the generator for base heights) on worker threads, so a generator must already accept these calls off the
 * server thread; the GameTest compares worker results with server-thread results while both run at once (design
 * section 11.8). Fallback: any exception on the worker marks that chunk failed, and after {@link #MAX_ERRORS} the
 * worker turns itself off for the session ({@link #broken()}); the service then estimates on the server thread again.
 */
public final class TerrainWorker
{
    /** Errors after which the worker stops taking chunks for the rest of the session. */
    public static final int MAX_ERRORS = 8;

    /** One chunk's estimate: planned surface and ocean floor at its centre and the biome tags at the surface. */
    public record Result(String dimension, int chunkX, int chunkZ, int surface, int floor, Set<String> tags, boolean failed, long nanos) {}

    private final ExecutorService executor;
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger errors = new AtomicInteger();
    private final AtomicLong nanos = new AtomicLong();
    private final AtomicLong count = new AtomicLong();
    private volatile boolean closed;

    public TerrainWorker()
    {
        this.executor = Executors.newSingleThreadExecutor(r -> {
            final Thread t = new Thread(r, "Colony Nations terrain");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
    }

    /** True once the worker has failed too often or was closed: do not hand it more chunks. */
    public boolean broken()
    {
        return closed || errors.get() >= MAX_ERRORS;
    }

    /**
     * Queues one chunk. Returns false (and queues nothing) if the worker is broken or closed. The generator, random
     * state and height accessor must be the level's own (their planning methods read only immutable data).
     */
    public boolean submit(final String dimension, final ChunkGenerator generator, final RandomState random, final LevelHeightAccessor heights,
                          final int chunkX, final int chunkZ)
    {
        if (broken())
        {
            return false;
        }
        inFlight.incrementAndGet();
        try
        {
            executor.execute(() -> run(dimension, generator, random, heights, chunkX, chunkZ));
            return true;
        }
        catch (final RejectedExecutionException e)
        {
            inFlight.decrementAndGet();
            return false;
        }
    }

    private void run(final String dimension, final ChunkGenerator generator, final RandomState random, final LevelHeightAccessor heights,
                     final int chunkX, final int chunkZ)
    {
        final long t0 = System.nanoTime();
        Result r;
        try
        {
            if (closed)
            {
                r = new Result(dimension, chunkX, chunkZ, 0, 0, Set.of(), true, 0);
            }
            else
            {
                final int x = (chunkX << 4) + 8;
                final int z = (chunkZ << 4) + 8;
                final int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                final int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
                final Set<String> tags = TerrainProbe.biomeTags(generator.getBiomeSource(), random, x, surface, z);
                final long took = System.nanoTime() - t0;
                nanos.addAndGet(took);
                count.incrementAndGet();
                r = new Result(dimension, chunkX, chunkZ, surface, floor, tags, false, took);
            }
        }
        catch (final Throwable e)
        {
            if (errors.incrementAndGet() == 1)
            {
                ColonyNations.LOGGER.error("[colonynations] territory: estimating chunk {} {} in {} on the terrain thread failed", chunkX, chunkZ, dimension, e);
            }
            if (errors.get() == MAX_ERRORS)
            {
                ColonyNations.LOGGER.warn("[colonynations] territory: the terrain thread failed {} times; estimating on the server thread from now on",
                    MAX_ERRORS);
            }
            r = new Result(dimension, chunkX, chunkZ, 0, 0, Set.of(), true, System.nanoTime() - t0);
        }
        done.add(r);
        inFlight.decrementAndGet();
    }

    /** Server thread: hands every finished chunk to {@code sink} and returns how many there were. */
    public int drain(final Consumer<Result> sink)
    {
        int n = 0;
        Result r;
        while ((r = done.poll()) != null)
        {
            sink.accept(r);
            n++;
        }
        return n;
    }

    /** Chunks queued or being estimated, not yet drained. */
    public int inFlight()
    {
        return inFlight.get();
    }

    /** Chunks estimated so far and the worker's time on them (nanoseconds). */
    public long count()
    {
        return count.get();
    }

    public long nanos()
    {
        return nanos.get();
    }

    public int errors()
    {
        return errors.get();
    }

    /** Stops the thread; chunks still queued are dropped (the service forgets them on every engine). */
    public void close()
    {
        closed = true;
        executor.shutdownNow();
        done.clear();
    }
}
