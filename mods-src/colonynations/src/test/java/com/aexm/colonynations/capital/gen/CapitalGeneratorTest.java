package com.aexm.colonynations.capital.gen;

import com.aexm.colonynations.capital.CapitalHuts;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Capitals Phase 7 part 2 (design 15.21): the Java generator gives the Python generator's blueprints byte for byte.
 * Every shipped blueprint (3 packs x 62 archetypes x 5 levels = 930) is generated again in Java from the jar's
 * {@code capitalgen/} data and its uncompressed NBT hashed against {@code tools/capitalgen/digests.json}; the attempt
 * used, the size and the block count must match too.
 */
class CapitalGeneratorTest
{
    static String sha256(final byte[] data)
    {
        try
        {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        }
        catch (final NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void everyShippedBlueprintComesOutTheSameInJava() throws IOException
    {
        final JsonObject digests = JsonParser.parseString(Files.readString(Path.of("tools/capitalgen/digests.json"), StandardCharsets.UTF_8))
            .getAsJsonObject();
        final JsonObject want = digests.getAsJsonObject("blueprints");
        final CapitalGenerator gen = CapitalGenerator.load();
        assertEquals(digests.get("generator").getAsString(), gen.generatorVersion);
        assertEquals(digests.get("pack_version").getAsString(), gen.packVersion);
        final List<String> wrong = new ArrayList<>();
        final Map<String, String> got = new TreeMap<>();
        final long start = System.nanoTime();
        long worst = 0;
        String worstName = "";
        for (final Map.Entry<String, String> theme : new TreeMap<>(CapitalHuts.PACKS).entrySet())
        {
            final JsonObject palette = CapitalGenerator.resource(theme.getKey() + ".json");
            for (final String[] fh : gen.forms())
            {
                final long t0 = System.nanoTime();
                final CapitalGenerator.Result r = gen.generate(theme.getValue(), palette, fh[1], fh[0]);
                final long took = System.nanoTime() - t0;
                if (took > worst)
                {
                    worst = took;
                    worstName = theme.getKey() + "/" + fh[0] + "/" + fh[1];
                }
                if (!r.ok())
                {
                    wrong.add(theme.getKey() + "/" + fh[0] + "/" + fh[1] + ": no attempt passed: " + String.join("; ", r.failures()));
                    continue;
                }
                for (final CapitalGenerator.Level lv : r.levels().values())
                {
                    final String key = "capitals_" + theme.getKey() + "/" + gen.pathOf(fh[1], fh[0], lv.level());
                    final byte[] raw = GenNbt.rawBytes(gen.blueprint(theme.getValue(), fh[1], fh[0], lv));
                    final String sha = sha256(raw);
                    got.put(key, sha);
                    final JsonObject w = want.getAsJsonObject(key);
                    if (w == null)
                    {
                        wrong.add(key + ": not in digests.json");
                        continue;
                    }
                    final GenModel m = lv.model();
                    final String size = "[" + m.w + ", " + m.h + ", " + m.d + "]";
                    final String wantSize = "[" + w.getAsJsonArray("size").get(0) + ", " + w.getAsJsonArray("size").get(1) + ", "
                        + w.getAsJsonArray("size").get(2) + "]";
                    if (!sha.equals(w.get("sha256").getAsString()))
                    {
                        wrong.add(key + ": sha " + sha.substring(0, 12) + " want " + w.get("sha256").getAsString().substring(0, 12) + ", attempt "
                            + r.attempt() + " want " + w.get("attempt").getAsInt() + ", size " + size + " want " + wantSize + ", blocks "
                            + m.blocks.size() + " want " + w.get("blocks").getAsInt());
                    }
                }
            }
        }
        final double ms = (System.nanoTime() - start) / 1e6;
        System.out.printf("[capitalgen] %d blueprints in %.0f ms, slowest building %s %.1f ms, %d differ%n", got.size(), ms, worstName, worst / 1e6,
            wrong.size());
        for (final String s : wrong.subList(0, Math.min(25, wrong.size())))
        {
            System.out.println("[capitalgen] " + s);
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " blueprints differ, first: " + (wrong.isEmpty() ? "" : wrong.get(0)));
        assertEquals(want.keySet(), got.keySet());
        assertEquals(930, got.size());
    }

    /** The NBT reader reads back what the writer wrote (palette extraction reads installed packs with it). */
    @Test
    void theNbtReaderReadsTheWriter() throws IOException
    {
        final CapitalGenerator gen = CapitalGenerator.load();
        final CapitalGenerator.Result r = gen.generate(CapitalHuts.PACKS.get("medievaloak"), CapitalGenerator.resource("medievaloak.json"),
            "feast_hall", "default");
        assertTrue(r.ok(), String.join("; ", r.failures()));
        final Map<String, Object> root = gen.blueprint("Colony Nations Capitals: Medieval Oak", "feast_hall", "default", r.levels().get(1));
        final byte[] gz = GenNbt.gzipBytes(root);
        final Map<String, Object> back = GenNbt.read(gz);
        assertEquals(sha256(GenNbt.rawBytes(root)), sha256(GenNbt.rawBytes(back)));
    }
}
