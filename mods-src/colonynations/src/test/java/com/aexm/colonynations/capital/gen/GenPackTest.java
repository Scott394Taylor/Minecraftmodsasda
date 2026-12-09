package com.aexm.colonynations.capital.gen;

import com.aexm.colonynations.capital.CapitalHuts;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Capitals Phase 7 part 2 (design 15.22): palette reading in Java and runtime packs (generation, cache, fallback). */
class GenPackTest
{
    private static byte[] shipped(final String key) throws IOException
    {
        try (InputStream in = GenPackTest.class.getResourceAsStream("/blueprints/colonynations/" + key))
        {
            assertNotNull(in, key);
            return in.readAllBytes();
        }
    }

    /** The Java palette reader gives palette.py's result on the shared vector (palette_vector.json). */
    @Test
    @SuppressWarnings("unchecked")
    void thePaletteReaderMatchesThePythonVector() throws IOException
    {
        final JsonObject v = JsonParser.parseString(Files.readString(Path.of("tools/capitalgen/palette_vector.json"), StandardCharsets.UTF_8))
            .getAsJsonObject();
        final List<GenPalette.PackFile> files = new ArrayList<>();
        for (final JsonElement e : v.getAsJsonArray("files"))
        {
            final JsonObject f = e.getAsJsonObject();
            final Map<String, Object> root = GenNbt.read(shipped(f.get("key").getAsString()));
            if (f.get("renamed").getAsBoolean())
            {
                for (final Object o : ((GenNbt.NbtList) root.get("palette")).items())
                {
                    final Map<String, Object> entry = (Map<String, Object>) o;
                    final String name = (String) entry.get("Name");
                    if (name.startsWith("colonynations:blockhut"))
                    {
                        entry.put("Name", "minecolonies:" + name.substring(name.indexOf(':') + 1));
                    }
                }
            }
            files.add(new GenPalette.PackFile(f.get("rel").getAsString(), GenNbt.rawBytes(root)));
        }
        final JsonObject got = GenPalette.extract("Vector Pack", "vector", files);
        final JsonObject want = v.getAsJsonObject("palette");
        assertEquals(want.get("digest").getAsString(), got.get("digest").getAsString());
        assertEquals(3, got.get("huts").getAsInt());
        assertEquals(want, got);
    }

    @Test
    void pythonRoundAndSumAreReproduced()
    {
        assertEquals(0.062, GenPalette.round3(0.0625));
        assertEquals(0.343, GenPalette.round3(0.34271));
        assertEquals(1.0, GenPalette.round3(0.99951));
        assertEquals(0.6, GenRandom.pythonSum(new double[] {0.1, 0.2, 0.3}));
        assertEquals("{\"a\": \"b\", \"c\": \"\\u00e9\"}", GenPalette.pyJson(new java.util.TreeMap<>(Map.of("c", "\u00e9", "a", "b"))));
    }

    /**
     * A runtime pack for a "new" style (the Nordic Spruce palette under another name) is written in full, reused when
     * nothing changed, and with no attempt allowed every archetype falls back to the shipped Original blueprints with
     * the pack fields rewritten.
     */
    @Test
    void aRuntimePackIsWrittenReusedAndFallsBack() throws IOException
    {
        final CapitalGenerator gen = CapitalGenerator.load();
        final JsonObject palette = CapitalGenerator.resource("nordic.json");
        final Path root = Files.createTempDirectory("cn-capgen");
        final Path blueprints = root.resolve("blueprints");
        final Path scratch = root.resolve("scratch");
        final Path dir = blueprints.resolve(GenPack.folder("Test Style"));
        assertTrue(dir.getFileName().toString().startsWith("colonynations_capitals_test_style_"));
        final byte[] icon = new byte[] {1, 2, 3};

        final GenPack.Report first = GenPack.write(dir, scratch, gen, "Test Style", 1.0, palette, gen.maxAttempts, GenPack.jarTheme("original"), icon);
        assertFalse(first.reused());
        assertEquals(930 / 3, first.blueprints());
        assertTrue(first.fallbacks().isEmpty(), first.fallbacks().toString());
        assertEquals(gen.forms().size(), first.built().size(), "one record per building and form");
        assertTrue(first.built().stream().noneMatch(GenPack.Built::fallback));
        assertTrue(first.built().stream().allMatch(b -> b.attempts() >= 1 && b.attempts() <= gen.maxAttempts));
        final JsonObject meta = JsonParser.parseString(Files.readString(dir.resolve("pack.json"))).getAsJsonObject();
        assertEquals("Colony Nations Capitals: Test Style", meta.get("name").getAsString());
        assertEquals(1, meta.get("pack-format").getAsInt());
        assertTrue(meta.get("version").getAsDouble() >= 1);
        final Map<String, Object> bp = GenNbt.read(Files.readAllBytes(dir.resolve("capitals/palace/default/cn_palace1.blueprint")));
        final String sha = CapitalGeneratorTest.sha256(GenNbt.rawBytes(bp));
        final CapitalGenerator.Result r = gen.generate("Colony Nations Capitals: Test Style", palette, "palace", "default");
        assertEquals(CapitalGeneratorTest.sha256(GenNbt.rawBytes(gen.blueprint("Colony Nations Capitals: Test Style", "palace", "default",
            r.levels().get(1)))), sha, "the file is the generator's blueprint");
        assertFalse(Files.exists(scratch.resolve(dir.getFileName().toString())), "nothing left in the scratch folder");

        final GenPack.Report again = GenPack.write(dir, scratch, gen, "Test Style", 1.0, palette, gen.maxAttempts, GenPack.jarTheme("original"), icon);
        assertTrue(again.reused());

        final GenPack.Report fell = GenPack.write(dir, scratch, gen, "Test Style", 2.0, palette, 0, GenPack.jarTheme("original"), icon);
        assertFalse(fell.reused());
        assertEquals(gen.forms().size(), fell.fallbacks().size());
        assertTrue(fell.built().stream().allMatch(b -> b.fallback() && b.attempts() == 0 && !b.failure().isEmpty()));
        assertEquals(930 / 3, fell.blueprints());
        final String path = "core/observatory/default/cn_observatory2.blueprint";
        final Map<String, Object> fallback = GenNbt.read(Files.readAllBytes(dir.resolve(path)));
        final Map<String, Object> original = GenNbt.read(shipped("capitals_original/" + path));
        assertEquals(original.get("size_x"), fallback.get("size_x"));
        final Map<?, ?> te = (Map<?, ?>) ((GenNbt.NbtList) fallback.get("tile_entities")).items().get(0);
        assertEquals("Colony Nations Capitals: Test Style", te.get("pack"));
        assertEquals("Colony Nations Capitals: Test Style", ((Map<?, ?>) te.get("blueprintDataProvider")).get("pack"));
        assertEquals(CapitalHuts.PACKS.get("original"), ((Map<?, ?>) ((GenNbt.NbtList) original.get("tile_entities")).items().get(0)).get("pack"));

        assertThrows(IllegalArgumentException.class, () -> GenPack.deleteTree(blueprints));
        GenPack.deleteTree(dir);
        assertFalse(Files.exists(dir));
    }

    @Test
    void theShippedSourcesAreNeverGenerated()
    {
        for (final Map.Entry<String, String> e : GenPack.SHIPPED.entrySet())
        {
            assertEquals(e.getKey(), CapitalGenerator.resource(e.getValue() + ".json").get("pack").getAsString(), "palette of " + e.getValue());
            assertEquals("shipped", GenPack.refusal(e.getKey()));
        }
        assertEquals(3, GenPack.SHIPPED.size());
        assertEquals("ours", GenPack.refusal("Colony Nations Capitals: Caledonia"));
        assertEquals("ours", GenPack.refusal("Colony Nations Walls"));
        assertEquals("empty", GenPack.refusal(""));
        assertEquals("empty", GenPack.refusal(null));
        assertEquals(null, GenPack.refusal("Caledonia"));
        assertEquals("Colony Nations Capitals: Caledonia", GenPack.packName("Caledonia"));
    }

    @Test
    void aRefusedMoveIsRetriedThenCopied() throws IOException
    {
        final Path root = Files.createTempDirectory("cn-genmove");
        final Path tmp = root.resolve("stage").resolve("colonynations_capitals_fortress_abc123");
        final Path dir = root.resolve("blueprints").resolve("colonynations_capitals_fortress_abc123");
        Files.createDirectories(tmp.resolve("core/palace/default"));
        Files.writeString(tmp.resolve("pack.json"), "{}");
        Files.writeString(tmp.resolve("core/palace/default/palace1.blueprint"), "bp");
        Files.writeString(tmp.resolve(GenPack.INDEX), "{\"key\":\"k\"}");
        Files.createDirectories(dir.getParent());
        final int[] tries = {0};
        // Windows refusing the rename every time (Scott's soak, 2026-12-09): retried, then copied
        GenPack.place(tmp, dir, (a, b) -> {
            tries[0]++;
            throw new java.nio.file.AccessDeniedException(a + " -> " + b);
        }, new long[] {0, 0, 0});
        assertEquals(4, tries[0], "first try and one per wait");
        assertEquals("bp", Files.readString(dir.resolve("core/palace/default/palace1.blueprint")));
        assertEquals("{\"key\":\"k\"}", Files.readString(dir.resolve(GenPack.INDEX)));
        assertFalse(Files.exists(tmp), "the staged copy is deleted");

        // refused once, then the move goes through: no copy
        final Path tmp2 = root.resolve("stage").resolve("colonynations_capitals_fortress_def456");
        final Path dir2 = root.resolve("blueprints").resolve("colonynations_capitals_fortress_def456");
        Files.createDirectories(tmp2);
        Files.writeString(tmp2.resolve(GenPack.INDEX), "{}");
        tries[0] = 0;
        GenPack.place(tmp2, dir2, (a, b) -> {
            if (tries[0]++ == 0)
            {
                throw new java.nio.file.AccessDeniedException(a.toString());
            }
            GenPack.rename(a, b);
        }, new long[] {0, 0});
        assertEquals(2, tries[0]);
        assertTrue(Files.exists(dir2.resolve(GenPack.INDEX)));
        assertFalse(Files.exists(tmp2));
    }
}
