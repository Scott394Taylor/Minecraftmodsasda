package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.worldgen.SiteScreen;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * Runs {@link SiteScreen} searches on one background daemon thread ("Colony Nations sites", lowest priority), so the
 * server tick never waits for the world generator (docs/17-founding-sites.md). The worker asks only the generator's
 * planning call {@code getBaseHeight} (as {@link TerrainWorker} does for the territory, design 11.8; generator thread
 * safety is {@code UNVERIFIED} from source, R-T25); answers go back through a queue that the server thread drains.
 * A search that throws comes back with {@code failed} set; after {@link #MAX_ERRORS} failures the worker turns itself
 * off for the session ({@link #broken()}) and callers fall back to planning without a screen.
 */
public final class SiteScreenWorker
{
    public static final int MAX_ERRORS = 4;

    /** One finished search, keyed by what the caller asked for (a region key or a settlement id). */
    public record Answer(String key, SiteScreen.Result result, boolean failed, long nanos)
    {
    }

    private final ExecutorService executor;
    private final ConcurrentLinkedQueue<Answer> done = new ConcurrentLinkedQueue<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger errors = new AtomicInteger();
    private volatile boolean closed;

    public SiteScreenWorker()
    {
        this.executor = Executors.newSingleThreadExecutor(r -> {
            final Thread t = new Thread(r, "Colony Nations sites");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
    }

    public boolean broken()
    {
        return closed || errors.get() >= MAX_ERRORS;
    }

    public int inFlight()
    {
        return inFlight.get();
    }

    /** A sampler over the level's own generator, random state and heights (planning calls only; no chunk is touched). */
    public static SiteScreen.Sampler sampler(final ChunkGenerator generator, final RandomState random, final LevelHeightAccessor heights)
    {
        return (x, z) -> new SiteScreen.Sample(
            generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random),
            generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
    }

    /**
     * Queues a search. {@code allowed} runs on the worker thread, so it must read only data that cannot change under it
     * (the caller passes copies). Returns false (nothing queued) when the worker is broken or closed.
     */
    public boolean submit(final String key, final SiteScreen.Sampler sampler, final int x, final int z, final SiteScreen.Params params,
                          final BiPredicate<Integer, Integer> allowed)
    {
        if (broken())
        {
            return false;
        }
        inFlight.incrementAndGet();
        try
        {
            executor.execute(() -> run(key, sampler, x, z, params, allowed));
            return true;
        }
        catch (final RejectedExecutionException e)
        {
            inFlight.decrementAndGet();
            return false;
        }
    }

    private void run(final String key, final SiteScreen.Sampler sampler, final int x, final int z, final SiteScreen.Params params,
                     final BiPredicate<Integer, Integer> allowed)
    {
        final long t0 = System.nanoTime();
        Answer a;
        try
        {
            a = closed ? new Answer(key, null, true, 0) : new Answer(key, SiteScreen.search(sampler, x, z, params, allowed), false, System.nanoTime() - t0);
        }
        catch (final Throwable e)
        {
            if (errors.incrementAndGet() == 1)
            {
                ColonyNations.LOGGER.error("[colonynations] sites: screening {} at {} {} on the sites thread failed", key, x, z, e);
            }
            if (errors.get() == MAX_ERRORS)
            {
                ColonyNations.LOGGER.warn("[colonynations] sites: the sites thread failed {} times; planning without a terrain screen from now on",
                    MAX_ERRORS);
            }
            a = new Answer(key, null, true, System.nanoTime() - t0);
        }
        done.add(a);
        inFlight.decrementAndGet();
    }

    /** Server thread: hands every finished search to {@code sink}. */
    public int drain(final Consumer<Answer> sink)
    {
        int n = 0;
        Answer a;
        while ((a = done.poll()) != null)
        {
            sink.accept(a);
            n++;
        }
        return n;
    }

    public void close()
    {
        closed = true;
        executor.shutdownNow();
        done.clear();
    }
}
