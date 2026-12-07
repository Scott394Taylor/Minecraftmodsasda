package com.aexm.colonynations.capital.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Capitals Phase 3 (design 8.5): the Java port gives the numbers of tools/capitalgen/rng.py (vectors.json). */
class GenRandomTest
{
    private static JsonObject vectors() throws IOException
    {
        return JsonParser.parseString(Files.readString(Path.of("tools/capitalgen/vectors.json"), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void fnvAndSplitMixMatchThePythonGenerator() throws IOException
    {
        final JsonObject v = vectors();
        for (final Map.Entry<String, com.google.gson.JsonElement> e : v.getAsJsonObject("fnv1a64").entrySet())
        {
            assertEquals(e.getValue().getAsString(), Long.toUnsignedString(GenRandom.fnv1a64(e.getKey())), "FNV-1a of '" + e.getKey() + "'");
        }
        for (final Map.Entry<String, com.google.gson.JsonElement> e : v.getAsJsonObject("splitmix64").entrySet())
        {
            final GenRandom r = new GenRandom(Long.parseUnsignedLong(e.getKey()));
            final JsonArray want = e.getValue().getAsJsonArray();
            for (int i = 0; i < want.size(); i++)
            {
                assertEquals(want.get(i).getAsString(), Long.toUnsignedString(r.nextLong()), "seed " + e.getKey() + " value " + i);
            }
        }
        final GenRandom ints = new GenRandom(42);
        for (final com.google.gson.JsonElement n : v.getAsJsonArray("nextInt7_seed42"))
        {
            assertEquals(n.getAsInt(), ints.nextInt(7));
        }
        final GenRandom doubles = new GenRandom(42);
        for (final com.google.gson.JsonElement d : v.getAsJsonArray("nextDouble_seed42"))
        {
            assertEquals(Double.parseDouble(d.getAsString()), doubles.nextDouble());
        }
        assertEquals(GenRandom.fnv1a64("Medieval Oak|1|monarchy|palace|1|1"), GenRandom.seed("Medieval Oak", "1", "monarchy", "palace", 1, "1"));
    }

    @Test
    void nextLongIsSplittableRandom()
    {
        final GenRandom ours = new GenRandom(-7L);
        final SplittableRandom java = new SplittableRandom(-7L);
        for (int i = 0; i < 100; i++)
        {
            assertEquals(java.nextLong(), ours.nextLong());
        }
    }
}
