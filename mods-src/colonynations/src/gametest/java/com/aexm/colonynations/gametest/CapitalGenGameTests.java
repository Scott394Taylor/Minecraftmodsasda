package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BlueprintGeneratedEvent;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.capital.gen.CapitalGenerator;
import com.aexm.colonynations.capital.gen.GenPack;
import com.aexm.colonynations.capital.gen.GenPalette;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.capitalhut.CoreHutBuildings;
import com.aexm.colonynations.core.CapitalGenService;
import com.google.gson.JsonObject;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePackMeta;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Capitals Phase 7 part 2 (docs/capitals/design.md 15.22, roadmap Phase 7 exit): runtime capital packs on a real server.
 * <ol>
 *   <li>The palette the Java port reads from MineColonies' installed style packs (through Structurize, as the runtime
 *   does) equals the one {@code tools/capitalgen/extract_palettes.py} read from the same jar (shipped in
 *   {@code capitalgen/<theme>.json}): digest, hut count and every role's candidates.</li>
 *   <li>An installed style pack without a shipped theme ("Caledonia") gets its pack "Colony Nations Capitals: Caledonia"
 *   on the background thread; it registers with Structurize, all 310 blueprints load with their hut at the primary
 *   offset (every one passed V1 to V7 when written, or is a logged fallback), one {@link BlueprintGeneratedEvent} per
 *   building and form, a second request reuses the pack, and every server tick of the service but one stays within
 *   1 ms x runner speed, the one outlier within 5 ms (Rule 5, D-C83).</li>
 * </ol>
 * The automatic look at capitals is off in this server ({@code colonynations.capitalgen.autoScan=false}, build.gradle). The
 * GameTest server does not wait between ticks, so both tests sleep 25 ms a tick while they wait for a background thread.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public class CapitalGenGameTests
{
    private static final String SOURCE = "Caledonia";

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] capital gen: {}", line);
    }

    // -------------------------------------------------------------------------------------------- 1: palettes

    /** The Java palette reader on the real packs gives the shipped palettes. */
    @GameTest(template = "empty", timeoutTicks = 4800, batch = "colonynations_capitalpalette")
    public static void thePaletteOfAnInstalledPackMatchesTheShippedOne(final GameTestHelper helper)
    {
        final Map<String, CompletableFuture<JsonObject>> futures = new LinkedHashMap<>();
        final String[] failure = {null};
        // the GameTest server does not wait between ticks: pace them while the palettes are read off the server thread
        helper.onEachTick(() -> {
            if (!futures.isEmpty() && futures.values().stream().anyMatch(f -> !f.isDone()))
            {
                pace();
            }
        });
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            if (futures.isEmpty())
            {
                for (final String source : GenPack.SHIPPED.keySet())
                {
                    if (!StructurePacks.hasPack(source))
                    {
                        throw new GameTestAssertException("waiting for pack " + source);
                    }
                }
                for (final Map.Entry<String, String> e : GenPack.SHIPPED.entrySet())
                {
                    final StructurePackMeta meta = StructurePacks.getStructurePack(e.getKey());
                    final Path root = meta.getPath();
                    futures.put(e.getValue(), CompletableFuture.supplyAsync(() -> {
                        try
                        {
                            final long t0 = System.nanoTime();
                            final JsonObject p = GenPalette.extract(e.getKey(), e.getValue(), read(root));
                            note(e.getKey() + ": palette read in " + (System.nanoTime() - t0) / 1_000_000 + " ms from " + root);
                            return p;
                        }
                        catch (final IOException x)
                        {
                            throw new java.io.UncheckedIOException(x);
                        }
                    }));
                }
            }
            for (final CompletableFuture<JsonObject> f : futures.values())
            {
                if (!f.isDone())
                {
                    throw new GameTestAssertException("waiting for palettes");
                }
            }
            for (final Map.Entry<String, CompletableFuture<JsonObject>> e : futures.entrySet())
            {
                final JsonObject inGame;
                try
                {
                    inGame = e.getValue().join();
                }
                catch (final RuntimeException x)
                {
                    failure[0] = e.getKey() + ": reading failed: " + x;
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
                final JsonObject shipped = CapitalGenerator.resource(e.getKey() + ".json");
                for (final String field : new String[] {"pack", "huts", "digest", "roles"})
                {
                    if (!shipped.get(field).equals(inGame.get(field)))
                    {
                        failure[0] = e.getKey() + ": " + field + " differs: shipped " + abbreviate(shipped.get(field).toString()) + ", in game "
                            + abbreviate(String.valueOf(inGame.get(field)));
                        note("FAILED " + failure[0]);
                        throw new GameTestAssertException(failure[0]);
                    }
                }
                if (inGame.has("unreadable"))
                {
                    failure[0] = e.getKey() + ": " + inGame.get("unreadable") + " unreadable blueprints";
                    throw new GameTestAssertException(failure[0]);
                }
                note(e.getKey() + ": " + inGame.get("huts") + " hut blueprints, digest " + inGame.get("digest").getAsString().substring(0, 12)
                    + " equals the shipped palette");
            }
            note(futures.size() + " palettes read in game equal tools/capitalgen's; PASSED");
        });
    }

    // -------------------------------------------------------------------------------------------- 2: runtime pack

    private enum Stage
    {
        WAIT_PACKS, GENERATING, LOADING, REUSING, DONE
    }

    /** "Caledonia" gets a generated capital pack that Structurize serves, and it is reused the next time. */
    @GameTest(template = "empty", timeoutTicks = 9600, batch = "colonynations_capitalgen")
    public static void anInstalledStylePackGetsAGeneratedCapitalPack(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Stage[] stage = {Stage.WAIT_PACKS};
        final String[] failure = {null};
        final AtomicInteger events = new AtomicInteger();
        final AtomicInteger fallbacks = new AtomicInteger();
        final Consumer<BlueprintGeneratedEvent> listener = ev -> {
            if (GenPack.packName(SOURCE).equals(ev.pack()))
            {
                events.incrementAndGet();
                if (ev.fallback())
                {
                    fallbacks.incrementAndGet();
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(BlueprintGeneratedEvent.class, listener);
        final String pack = GenPack.packName(SOURCE);
        final Map<String, CompletableFuture<Blueprint>> futures = new LinkedHashMap<>();
        final Map<String, Block> hutOf = new LinkedHashMap<>();
        final boolean[] generatedNow = {false};
        final long[] t0 = {0};
        helper.onEachTick(() -> {
            if (failure[0] != null || stage[0] == Stage.DONE)
            {
                return;
            }
            try
            {
                step(level, stage, failure, futures, hutOf, generatedNow, t0, events, fallbacks, pack);
                if (stage[0] != Stage.DONE && failure[0] == null)
                {
                    pace();
                }
            }
            catch (final RuntimeException e)
            {
                failure[0] = "stage " + stage[0] + ": " + e;
                note("FAILED " + failure[0]);
            }
        });
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            if (stage[0] != Stage.DONE)
            {
                throw new GameTestAssertException("stage " + stage[0]);
            }
        });
    }

    private static void step(final ServerLevel level, final Stage[] stage, final String[] failure, final Map<String, CompletableFuture<Blueprint>> futures,
                             final Map<String, Block> hutOf, final boolean[] generatedNow, final long[] t0, final AtomicInteger events,
                             final AtomicInteger fallbacks, final String pack)
    {
        switch (stage[0])
        {
            case WAIT_PACKS -> {
                if (!StructurePacks.hasPack(SOURCE) || !StructurePacks.hasPack(CapitalHuts.PACKS.get(GenPack.FALLBACK_THEME)))
                {
                    return;
                }
                final String no = CapitalGenService.request(SOURCE, true);
                if (no != null)
                {
                    failure[0] = "request refused: " + no;
                    return;
                }
                t0[0] = System.nanoTime();
                stage[0] = Stage.GENERATING;
            }
            case GENERATING -> {
                final CapitalGenService.Status st = CapitalGenService.status(SOURCE);
                if (st == null || st.state() == CapitalGenService.State.QUEUED || st.state() == CapitalGenService.State.RUNNING)
                {
                    return;
                }
                if (st.state() != CapitalGenService.State.GENERATED && st.state() != CapitalGenService.State.REUSED)
                {
                    failure[0] = "generation ended " + st.state() + " (" + st.note() + ")";
                    return;
                }
                generatedNow[0] = st.state() == CapitalGenService.State.GENERATED;
                note(SOURCE + ": " + st.state() + " \"" + pack + "\" in " + st.nanos() / 1_000_000 + " ms on the background thread, " + st.blueprints()
                    + " blueprints, " + st.fallbacks() + " fallbacks (" + (System.nanoTime() - t0[0]) / 1_000_000 + " ms wall clock)");
                if (st.blueprints() != 310)
                {
                    failure[0] = st.blueprints() + " blueprints, 310 expected";
                    return;
                }
                if (!StructurePacks.hasPack(pack))
                {
                    failure[0] = pack + " is not registered with Structurize";
                    return;
                }
                if (generatedNow[0] && (events.get() != 62 || fallbacks.get() != st.fallbacks()))
                {
                    failure[0] = events.get() + " BlueprintGeneratedEvents (" + fallbacks.get() + " fallbacks), 62 expected (" + st.fallbacks() + ")";
                    return;
                }
                final Path dir = CapitalGenService.packDir(SOURCE);
                if (!Files.isRegularFile(dir.resolve(GenPack.INDEX)) || !Files.isRegularFile(dir.resolve("pack.json")))
                {
                    failure[0] = "no index or pack.json in " + dir;
                    return;
                }
                for (final String hut : CapitalHuts.HUTS)
                {
                    for (final String form : CapitalHuts.FORMS.get(hut))
                    {
                        for (int l = 1; l <= CapitalHuts.MAX_LEVEL; l++)
                        {
                            final String path = CapitalHuts.path(hut, form, l);
                            futures.put(path, StructurePacks.getBlueprintFuture(pack, path, level.registryAccess()));
                            hutOf.put(path, CapitalHutBuildings.BLOCK.get(hut).get());
                        }
                    }
                }
                for (final String core : CoreHuts.TYPES)
                {
                    for (final String form : CoreHuts.FORMS.get(core))
                    {
                        for (int l = 1; l <= CoreHuts.MAX_LEVEL; l++)
                        {
                            final String path = CoreHuts.path(core, form, l);
                            futures.put(path, StructurePacks.getBlueprintFuture(pack, path, level.registryAccess()));
                            hutOf.put(path, CoreHutBuildings.BLOCK.get(core).get());
                        }
                    }
                }
                stage[0] = Stage.LOADING;
            }
            case LOADING -> {
                for (final CompletableFuture<Blueprint> f : futures.values())
                {
                    if (!f.isDone())
                    {
                        return;
                    }
                }
                for (final Map.Entry<String, CompletableFuture<Blueprint>> e : futures.entrySet())
                {
                    final Blueprint bp = e.getValue().getNow(null);
                    if (bp == null)
                    {
                        failure[0] = pack + " | " + e.getKey() + " did not load";
                        return;
                    }
                    final BlockInfo info = bp.getBlockInfoAsMap().get(bp.getPrimaryBlockOffset());
                    if (info == null || info.getState().getBlock() != hutOf.get(e.getKey()) || !info.hasTileEntityData())
                    {
                        failure[0] = pack + " | " + e.getKey() + ": primary block " + (info == null ? null : info.getState());
                        return;
                    }
                }
                if (futures.size() != 310)
                {
                    failure[0] = futures.size() + " blueprints asked for, 310 expected";
                    return;
                }
                note(futures.size() + " blueprints of \"" + pack + "\" load through Structurize with their hut at the primary offset");
                final String no = CapitalGenService.request(SOURCE, true);
                if (no != null)
                {
                    failure[0] = "second request refused: " + no;
                    return;
                }
                stage[0] = Stage.REUSING;
            }
            case REUSING -> {
                final CapitalGenService.Status st = CapitalGenService.status(SOURCE);
                if (st == null || st.state() == CapitalGenService.State.QUEUED || st.state() == CapitalGenService.State.RUNNING)
                {
                    return;
                }
                if (st.state() != CapitalGenService.State.REUSED)
                {
                    failure[0] = "second request ended " + st.state() + ", REUSED expected";
                    return;
                }
                final double factor = RunnerSpeed.factor(RunnerSpeed.micros());
                final double worstMs = CapitalGenService.worstTickNanos() / 1e6;
                final double secondMs = CapitalGenService.secondWorstTickNanos() / 1e6;
                // D-C83: the budget holds for every tick but one; a single outlier (a GC pause or first-use cost) may reach 5 ms
                final double limit = 1.0 * factor;
                final double outlier = 5.0 * factor;
                note("reused in " + st.nanos() / 1_000_000 + " ms; server ticks of the service: longest "
                    + String.format(java.util.Locale.ROOT, "%.3f", worstMs) + " ms with " + CapitalGenService.worstTickEvents()
                    + " events posted, second " + String.format(java.util.Locale.ROOT, "%.3f", secondMs) + " ms (limits "
                    + String.format(java.util.Locale.ROOT, "%.3f", limit) + " ms, one tick up to " + String.format(java.util.Locale.ROOT, "%.3f", outlier)
                    + " ms; " + RunnerSpeed.describe(RunnerSpeed.micros()) + "); ticks over 0.25 ms: " + CapitalGenService.slowTicks()
                    + "; generated this run: " + generatedNow[0]);
                if (secondMs > limit)
                {
                    failure[0] = "second-worst server tick " + secondMs + " ms is over " + limit + " ms";
                    return;
                }
                if (worstMs > outlier)
                {
                    failure[0] = "worst server tick " + worstMs + " ms is over " + outlier + " ms";
                    return;
                }
                note("PASSED");
                stage[0] = Stage.DONE;
            }
            default -> {
            }
        }
    }

    /**
     * The GameTest server runs ticks back to back (this test's 9,600 ticks took 4.4 s in CI run 47949806220), so a test that
     * waits for a background thread sleeps 25 ms a tick while it waits: the timeouts are then about 4 and 2 minutes.
     */
    private static void pace()
    {
        try
        {
            Thread.sleep(25);
        }
        catch (final InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    private static List<GenPalette.PackFile> read(final Path root) throws IOException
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

    private static String abbreviate(final String s)
    {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
