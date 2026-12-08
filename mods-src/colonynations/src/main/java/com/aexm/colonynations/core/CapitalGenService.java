package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BlueprintGeneratedEvent;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.gen.CapitalGenerator;
import com.aexm.colonynations.capital.gen.GenPack;
import com.aexm.colonynations.capital.gen.GenPalette;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.google.gson.JsonObject;
import com.ldtteam.structurize.api.constants.Constants;
import com.ldtteam.structurize.storage.StructurePackMeta;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColony;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforgespi.language.IModInfo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * Capitals Phase 7 part 2 (docs/capitals/design.md 8.6 and 15.22): capital packs for style packs without a shipped theme,
 * generated at runtime by the Java port of the generator ({@code capital/gen}).
 * <p>
 * Which packs: the style pack of each player faction's capital colony ({@code IColony#getStructurePack()},
 * api/colony/IColony.java:209 at tag v1.21.1-1.1.1420), looked at from the 200th tick and every minute after, plus any
 * pack an admin names ({@code /colonynations capital gen <pack>}). Never the three shipped sources ({@link #SHIPPED}),
 * never a pack whose name starts with "Colony Nations", and never one without hut blueprints.
 * <p>
 * Where the work runs: one daemon thread at the lowest priority for the whole game (a world closed in the middle of a
 * job lets it finish; its result is dropped). The thread waits for Structurize to finish loading packs
 * ({@code StructurePacks.waitUntilFinishedLoading}), reads the source pack's blueprints from its folder
 * ({@code StructurePackMeta#getPath}), reads its palette ({@link GenPalette#extract}), writes the pack into
 * {@code <game folder>/blueprints/colonynations_capitals_<name>_<hash>/} ({@link GenPack#write}: built in
 * {@code <game folder>/colonynations/capitalgen/} and moved, reused while its index key holds), and registers it with
 * {@code StructurePacks.discoverPackAtPath(dir, false, mods, false, "Local")}, as Structurize's own
 * {@code ServerStructurePackLoader.onServerStarting} does from its IO pool (storage/ServerStructurePackLoader.java:76-101
 * at Structurize 1.0.840). The server thread only hands names to the thread, logs what came back and posts
 * {@link BlueprintGeneratedEvent}s (D-C75: no tick budget key, the worst tick is measured).
 */
public final class CapitalGenService
{
    /** First look at the capitals, in server ticks after start (Structurize loads packs meanwhile). */
    public static final int START_TICKS = 200;

    /** Ticks between looks at the capitals' style packs. */
    public static final int SCAN_TICKS = 1200;

    /** Off in the GameTest server's run (build.gradle), so other tests' colonies start no generation. */
    public static final boolean AUTO_SCAN = !"false".equals(System.getProperty("colonynations.capitalgen.autoScan"));

    /** Config {@code capitals.gen.runtime} and {@code capitals.gen.maxAttempts}, set by the server each tick. */
    public record Settings(boolean runtime, int maxAttempts)
    {
        public static Settings defaults()
        {
            return new Settings(true, 5);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    public enum State
    {
        QUEUED, RUNNING, GENERATED, REUSED, SKIPPED, FAILED
    }

    /** What is known about one source pack this session. */
    public record Status(String source, State state, String pack, int blueprints, int fallbacks, String note, long nanos)
    {
    }

    /**
     * A finished job, already logged by the background thread, with its events and final {@link Status} built there; the
     * server thread only posts the events and then sets the status.
     */
    private record Outcome(int session, String source, State state, Status status, List<BlueprintGeneratedEvent> events)
    {
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "Colony Nations capital packs");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static final ConcurrentLinkedQueue<Outcome> DONE = new ConcurrentLinkedQueue<>();
    private static final Map<String, Status> STATUS = Collections.synchronizedMap(new TreeMap<>());
    private static final AtomicInteger SESSION = new AtomicInteger();
    private static final AtomicLong WORKER_NANOS = new AtomicLong();
    private static volatile CapitalGenerator generator;

    /** Server thread only. */
    private static final Set<String> asked = new HashSet<>();
    private static long nextScan = -1;
    private static long worstTickNanos;
    private static int generated;
    /** The outcome whose events are being posted, a few a tick, and how many are out. */
    private static Outcome handing;
    private static int handed;
    /** Events posted in the service's longest server tick (for the GameTest's report). */
    private static int worstTickEvents;
    /** The second-longest tick (the GameTest's budget allows one outlier, D-C83). */
    private static long secondTickNanos;
    /** Ticks of the service over {@link #SLOW_NANOS}: "micros/events", at most {@link #SLOW_CAP} (for the GameTest's report). */
    private static final List<String> SLOW = new ArrayList<>();
    static final long SLOW_NANOS = 250_000;
    static final int SLOW_CAP = 32;

    /** {@link BlueprintGeneratedEvent}s posted in one server tick (a 62-building pack takes 8 ticks). */
    static final int EVENTS_PER_TICK = 8;

    private CapitalGenService()
    {
    }

    static void applySettings()
    {
        settings = com.aexm.colonynations.config.NationsConfig.capitalGenSettings();
    }

    /** Server tick: look at the capitals once a minute, log and post what the thread finished. */
    static void tick(final NationsService svc)
    {
        final long t0 = System.nanoTime();
        final int posted = drain();
        if (AUTO_SCAN && Capitals.settings.enabled() && settings.runtime())
        {
            if (nextScan < 0)
            {
                nextScan = svc.ticks() + START_TICKS;
            }
            if (svc.ticks() >= nextScan)
            {
                nextScan = svc.ticks() + SCAN_TICKS;
                for (final String source : wanted(svc.state(), svc.content()))
                {
                    request(source, false);
                }
            }
        }
        final long spent = System.nanoTime() - t0;
        if (spent > worstTickNanos)
        {
            secondTickNanos = worstTickNanos;
            worstTickNanos = spent;
            worstTickEvents = posted;
        }
        else if (spent > secondTickNanos)
        {
            secondTickNanos = spent;
        }
        if (spent > SLOW_NANOS && SLOW.size() < SLOW_CAP)
        {
            SLOW.add(spent / 1000 + " us/" + posted + " events");
        }
    }

    /** World closed: forget this session (a job in progress finishes on its own; its result is dropped). */
    static void clear()
    {
        SESSION.incrementAndGet();
        DONE.clear();
        STATUS.clear();
        asked.clear();
        nextScan = -1;
        worstTickNanos = 0;
        generated = 0;
        handing = null;
        handed = 0;
        worstTickEvents = 0;
        secondTickNanos = 0;
        SLOW.clear();
        settings = Settings.defaults();
    }

    /** The style packs of player factions' real capital colonies that may get a generated pack, sorted. */
    public static Set<String> wanted(final WorldState state)
    {
        return wanted(state, null);
    }

    /**
     * {@link #wanted(WorldState)}, and with {@code content} also AI factions' capitals while the AI capital kit is on
     * (design 15.25, D-C85): a real one by its colony's pack, one not built yet by the first pack it would be built in
     * ({@code Materializer.packs}), so its capital huts can come from a pack of its own style.
     */
    public static Set<String> wanted(final WorldState state, final com.aexm.colonynations.data.Content content)
    {
        final Set<String> out = new TreeSet<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended() || n.isAi() && (content == null || !com.aexm.colonynations.capital.CapitalKit.enabled))
            {
                continue;
            }
            final Settlement s = Capitals.capital(state, n);
            if (s == null)
            {
                continue;
            }
            String pack = null;
            if (s.state == SettlementState.REAL)
            {
                final IColony colony = RealColonies.colony(s);
                pack = colony == null ? null : colony.getStructurePack();
            }
            else if (n.isAi() && s.state == SettlementState.ABSTRACT && !s.playerOwned)
            {
                final java.util.List<String> packs = com.aexm.colonynations.settlement.Materializer.packs(s, content.cultures.get(n.culture));
                pack = packs.isEmpty() ? null : packs.get(0);
            }
            if (refusal(pack) == null)
            {
                out.add(pack);
            }
        }
        return out;
    }

    /** Why a pack name never gets a generated pack ({@link GenPack#refusal}), or null when it may. */
    public static String refusal(final String source)
    {
        return GenPack.refusal(source);
    }

    /**
     * Queues a source pack (server thread). {@code again}: also when it was already asked for this session (the command).
     * Returns null when queued, else the refusal ("empty", "shipped", "ours", "asked", "off").
     */
    public static String request(final String source, final boolean again)
    {
        final String no = refusal(source);
        if (no != null)
        {
            return no;
        }
        if (!settings.runtime())
        {
            return "off";
        }
        if (!again && asked.contains(source))
        {
            return "asked";
        }
        asked.add(source);
        final int session = SESSION.get();
        final int attempts = settings.maxAttempts();
        STATUS.put(source, new Status(source, State.QUEUED, GenPack.packName(source), 0, 0, "", 0));
        EXECUTOR.execute(() -> run(session, source, attempts));
        return null;
    }

    /** What is known this session, by source name. */
    public static List<Status> statuses()
    {
        synchronized (STATUS)
        {
            return new ArrayList<>(STATUS.values());
        }
    }

    public static Status status(final String source)
    {
        return STATUS.get(source);
    }

    /** Longest server-thread time of {@link #tick} this session (nanoseconds). */
    public static long worstTickNanos()
    {
        return worstTickNanos;
    }

    /** The second-longest server tick of the service (nanoseconds). */
    public static long secondWorstTickNanos()
    {
        return secondTickNanos;
    }

    /** The service's ticks over 250 us, oldest first ("micros us/events events"), at most 32. */
    public static List<String> slowTicks()
    {
        return List.copyOf(SLOW);
    }

    /** Events posted in the tick of {@link #worstTickNanos}. */
    public static int worstTickEvents()
    {
        return worstTickEvents;
    }

    /** Worker time of all jobs since the game started (nanoseconds). */
    public static long workerNanos()
    {
        return WORKER_NANOS.get();
    }

    /** Packs written (not reused) this session. */
    public static int generated()
    {
        return generated;
    }

    /** The game folder Structurize reads {@code blueprints/} from (FMLPaths.GAMEDIR; its 1.21.1 loader line is UNVERIFIED). */
    public static Path gameDir()
    {
        return FMLPaths.GAMEDIR.get();
    }

    /** Where a source pack's generated pack is written. */
    public static Path packDir(final String source)
    {
        return gameDir().resolve(Constants.BLUEPRINT_FOLDER).resolve(GenPack.folder(source));
    }

    // ------------------------------------------------------------------------------------------------ worker thread

    private static void run(final int session, final String source, final int attempts)
    {
        final long t0 = System.nanoTime();
        State state;
        GenPack.Report report = null;
        String note = "";
        try
        {
            if (!StructurePacks.waitUntilFinishedLoading())
            {
                return;
            }
            if (session != SESSION.get())
            {
                return;
            }
            STATUS.computeIfPresent(source, (k, v) -> new Status(source, State.RUNNING, v.pack(), 0, 0, "", 0));
            final StructurePackMeta meta = StructurePacks.getStructurePack(source);
            if (meta == null)
            {
                state = State.SKIPPED;
                note = "not_installed";
            }
            else
            {
                final JsonObject palette = GenPalette.extract(source, folderName(meta.getPath()), readPack(meta.getPath()));
                if (palette.get("huts").getAsInt() == 0)
                {
                    state = State.SKIPPED;
                    note = "no_huts";
                }
                else
                {
                    final Path dir = packDir(source);
                    final Path scratch = gameDir().resolve(ColonyNations.MOD_ID).resolve("capitalgen");
                    report = GenPack.write(dir, scratch, generator(), source, meta.getVersion(), palette, attempts,
                        GenPack.jarTheme(GenPack.FALLBACK_THEME), icon());
                    if (!report.reused() || !StructurePacks.hasPack(report.pack()))
                    {
                        StructurePacks.discoverPackAtPath(dir, false, modIds(), false, Constants.LOCAL);
                    }
                    if (StructurePacks.hasPack(report.pack()))
                    {
                        state = report.reused() ? State.REUSED : State.GENERATED;
                    }
                    else
                    {
                        state = State.FAILED;
                        note = "not_registered";
                    }
                }
            }
        }
        catch (final Throwable e)
        {
            ColonyNations.LOGGER.error("[colonynations] capitals: generating a pack from style pack {} failed", source, e);
            state = State.FAILED;
            note = e.getClass().getSimpleName();
        }
        final long took = System.nanoTime() - t0;
        WORKER_NANOS.addAndGet(took);
        if (session != SESSION.get())
        {
            return;
        }
        // logged, and the events and status built, here: the server thread only posts and sets them (Rule 5, D-C79)
        log(source, state, report, note, took);
        final List<BlueprintGeneratedEvent> events = new ArrayList<>();
        if (state == State.GENERATED)
        {
            for (final GenPack.Built b : report.built())
            {
                events.add(new BlueprintGeneratedEvent(report.pack(), source, b.hut(), b.form(), b.attempts(), b.seed(), b.fallback(), b.failure()));
            }
        }
        final Status status = new Status(source, state, GenPack.packName(source), report == null ? 0 : count(report),
            report == null ? 0 : report.fallbacks().size(), note, took);
        DONE.add(new Outcome(session, source, state, status, List.copyOf(events)));
    }

    /** The job's log lines (background thread). */
    private static void log(final String source, final State state, final GenPack.Report r, final String note, final long nanos)
    {
        final String secs = String.format(java.util.Locale.ROOT, "%.1f", nanos / 1e9);
        switch (state)
        {
            case GENERATED -> {
                ColonyNations.LOGGER.info("[colonynations] capitals: generated pack \"{}\" from style pack {} ({} blueprints, {} fallbacks, {} s)",
                    r.pack(), source, r.blueprints(), r.fallbacks().size(), secs);
                for (final GenPack.Fallback f : r.fallbacks())
                {
                    ColonyNations.LOGGER.warn("[colonynations] capitals: pack \"{}\": {} ({}) uses the Minecolonies Original blueprints: no attempt passed ({})",
                        r.pack(), f.hut(), f.form(), f.failure());
                }
            }
            case REUSED -> ColonyNations.LOGGER.info("[colonynations] capitals: pack \"{}\" for style pack {} is up to date ({} s)", r.pack(), source, secs);
            case SKIPPED -> ColonyNations.LOGGER.info("[colonynations] capitals: no pack generated for style pack {} ({}); its capital uses the shipped packs",
                source, "no_huts".equals(note) ? "it has no hut blueprints" : "it is not installed");
            case FAILED -> ColonyNations.LOGGER.warn("[colonynations] capitals: no pack for style pack {} ({}); its capital uses the shipped packs", source,
                note);
            default -> {
            }
        }
    }

    /** Blueprints in the pack: written now, or (reused) as its index says. */
    private static int count(final GenPack.Report r)
    {
        if (!r.reused())
        {
            return r.blueprints();
        }
        try
        {
            final JsonObject index = com.google.gson.JsonParser.parseString(Files.readString(r.dir().resolve(GenPack.INDEX))).getAsJsonObject();
            return index.get("blueprints").getAsInt();
        }
        catch (final Exception e)
        {
            return 0;
        }
    }

    private static CapitalGenerator generator()
    {
        CapitalGenerator g = generator;
        if (g == null)
        {
            g = CapitalGenerator.load();
            generator = g;
        }
        return g;
    }

    /** Every .blueprint under the pack folder with its path relative to it ("/" separators), as palette.pack_files. */
    static List<GenPalette.PackFile> readPack(final Path root) throws IOException
    {
        final List<GenPalette.PackFile> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root))
        {
            for (final Path p : walk.filter(Files::isRegularFile).toList())
            {
                final String rel = root.relativize(p).toString().replace('\\', '/');
                if (rel.endsWith(".blueprint"))
                {
                    out.add(new GenPalette.PackFile(rel, Files.readAllBytes(p)));
                }
            }
        }
        return out;
    }

    private static String folderName(final Path root)
    {
        final Path name = root.getFileName();
        String s = name == null ? "" : name.toString();
        while (s.endsWith("/"))
        {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static List<String> modIds()
    {
        final List<String> out = new ArrayList<>();
        for (final IModInfo mod : ModList.get().getMods())
        {
            out.add(mod.getModId());
        }
        return out;
    }

    private static byte[] icon() throws IOException
    {
        try (InputStream in = CapitalGenService.class.getResourceAsStream("/blueprints/colonynations/capitals_original/icon.png"))
        {
            return in == null ? null : in.readAllBytes();
        }
    }

    // ------------------------------------------------------------------------------------------------ server thread

    /**
     * Hands finished jobs to the server thread: a generated pack's events are posted {@link #EVENTS_PER_TICK} a tick, and a
     * job's final {@link Status} is set only after its last one, so whoever reads GENERATED has seen them all. Returns the
     * number of events posted this tick.
     */
    private static int drain()
    {
        int posted = 0;
        while (true)
        {
            if (handing == null)
            {
                handing = DONE.poll();
                handed = 0;
                if (handing == null)
                {
                    return posted;
                }
            }
            final Outcome o = handing;
            if (o.session() != SESSION.get())
            {
                handing = null;
                continue;
            }
            final List<BlueprintGeneratedEvent> events = o.events();
            while (handed < events.size() && posted < EVENTS_PER_TICK)
            {
                NeoForge.EVENT_BUS.post(events.get(handed++));
                posted++;
            }
            if (handed < events.size())
            {
                return posted;
            }
            if (o.state() == State.GENERATED)
            {
                generated++;
            }
            STATUS.put(o.source(), o.status());
            handing = null;
            if (posted >= EVENTS_PER_TICK)
            {
                return posted;
            }
        }
    }
}
