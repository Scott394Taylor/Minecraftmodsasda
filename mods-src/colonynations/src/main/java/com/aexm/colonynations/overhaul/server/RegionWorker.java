package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.RegionGenerator;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Generates region cells (spec 10 section 1.1; docs/overhaul/design.md sections 1.1 and 13.3) on one background daemon
 * thread, "Colony Nations regions", at the lowest priority, on the pattern of {@code core/TerrainWorker} and
 * {@code core/SiteScreenWorker}: the whole generation of a cell (its parcel estimates from the generator's plan, the
 * sites, the cost fields, islands and provinces) runs there, and the finished {@link CellResult} goes back to the server
 * thread through a queue. The worker touches no world, no saved data and no chunk; each dimension's
 * {@link RegionGenerator} is used only on this thread once it has been handed over.
 * <p>
 * Thread safety of the generator's planning calls is {@code UNVERIFIED} from source (territory R-T25); the territory
 * and site threads already make the same calls. A cell that throws comes back failed; after {@link #MAX_ERRORS} failures
 * the worker turns itself off for the session ({@link #broken()}) and no further cells are generated (nothing waits on
 * regions: an ungenerated region has no owner, design 1.1).
 */
public final class RegionWorker
{
    public static final int MAX_ERRORS = 8;

    /** One finished cell. {@code result} is null when {@code failed}. */
    public record Answer(String dimension, int cellX, int cellZ, CellResult result, boolean failed, long nanos, long samples)
    {
    }

    private final ExecutorService executor;
    private final ConcurrentLinkedQueue<Answer> done = new ConcurrentLinkedQueue<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger errors = new AtomicInteger();
    private final AtomicLong cells = new AtomicLong();
    private final AtomicLong nanos = new AtomicLong();
    private final AtomicLong worstNanos = new AtomicLong();
    private final AtomicLong samples = new AtomicLong();
    private final AtomicLong sampleNanos = new AtomicLong();
    private final Thread[] thread = new Thread[1];
    private volatile boolean closed;

    public RegionWorker()
    {
        this.executor = Executors.newSingleThreadExecutor(r -> {
            final Thread t = new Thread(r, "Colony Nations regions");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            thread[0] = t;
            return t;
        });
    }

    public boolean broken()
    {
        return closed || errors.get() >= MAX_ERRORS;
    }

    /** True when the caller runs on the region thread (the GameTest checks that generation never runs on the server thread). */
    public boolean onWorkerThread()
    {
        return Thread.currentThread() == thread[0];
    }

    /**
     * Queues one cell of {@code generator}'s dimension. Returns false (nothing queued) when the worker is broken or
     * closed. The generator must not be used by anyone else from now on.
     */
    public boolean submit(final String dimension, final RegionGenerator generator, final int cellX, final int cellZ)
    {
        if (broken())
        {
            return false;
        }
        inFlight.incrementAndGet();
        try
        {
            executor.execute(() -> run(dimension, generator, cellX, cellZ));
            return true;
        }
        catch (final RejectedExecutionException e)
        {
            inFlight.decrementAndGet();
            return false;
        }
    }

    private void run(final String dimension, final RegionGenerator generator, final int cellX, final int cellZ)
    {
        final long t0 = System.nanoTime();
        Answer a;
        try
        {
            if (closed)
            {
                a = new Answer(dimension, cellX, cellZ, null, true, 0, 0);
            }
            else
            {
                final long s0 = generator.samples();
                final long n0 = generator.sampleNanos();
                final CellResult r = generator.cell(cellX, cellZ);
                final long took = System.nanoTime() - t0;
                final long made = generator.samples() - s0;
                cells.incrementAndGet();
                nanos.addAndGet(took);
                worstNanos.accumulateAndGet(took, Math::max);
                samples.addAndGet(made);
                sampleNanos.addAndGet(generator.sampleNanos() - n0);
                a = new Answer(dimension, cellX, cellZ, r, false, took, made);
            }
        }
        catch (final Throwable e)
        {
            if (errors.incrementAndGet() == 1)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: generating region cell {} {} in {} on the regions thread failed",
                    cellX, cellZ, dimension, e);
            }
            if (errors.get() == MAX_ERRORS)
            {
                ColonyNations.LOGGER.warn("[colonynations] overhaul: the regions thread failed {} times; no more regions are generated this session",
                    MAX_ERRORS);
            }
            a = new Answer(dimension, cellX, cellZ, null, true, System.nanoTime() - t0, 0);
        }
        done.add(a);
        inFlight.decrementAndGet();
    }

    /** Server thread: hands at most {@code max} finished cells to {@code sink}; returns how many. */
    public int drain(final int max, final Consumer<Answer> sink)
    {
        int n = 0;
        Answer a;
        while (n < max && (a = done.poll()) != null)
        {
            sink.accept(a);
            n++;
        }
        return n;
    }

    /** Cells queued or being generated, not yet drained. */
    public int inFlight()
    {
        return inFlight.get();
    }

    /** Finished cells waiting for the server thread. */
    public int waiting()
    {
        return done.size();
    }

    public int errors()
    {
        return errors.get();
    }

    public long cells()
    {
        return cells.get();
    }

    /** Worker time on cells, all and worst (nanoseconds). */
    public long nanos()
    {
        return nanos.get();
    }

    public long worstNanos()
    {
        return worstNanos.get();
    }

    /** Parcel estimates made and the time spent in the generator's planning calls for them (nanoseconds). */
    public long samples()
    {
        return samples.get();
    }

    public long sampleNanos()
    {
        return sampleNanos.get();
    }

    /** Stops the thread; queued cells are dropped (the service asks again next session). */
    public void close()
    {
        closed = true;
        executor.shutdownNow();
        done.clear();
    }
}
