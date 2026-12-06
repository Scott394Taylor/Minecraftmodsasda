package com.aexm.colonynations;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Factions spec 02 deliverable 6 ("en_us.json for all UI and messages"): every whole translation key written in the
 * Java code exists in en_us.json. Keys built from a prefix and an id ("colonynations.goal." + id) are checked for the
 * data ids by tools/validate_data.py; a literal ending in "." or "_" is such a prefix and is skipped here.
 */
class LangKeysTest
{
    private static final Pattern KEY = Pattern.compile("\"(colonynations\\.[a-z0-9_.]+)\"");

    @Test
    void everyKeyInTheCodeHasEnglishText() throws IOException
    {
        final JsonObject lang = JsonParser.parseString(
            Files.readString(Path.of("src/main/resources/assets/colonynations/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        final Set<String> missing = new TreeSet<>();
        int keys = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java")))
        {
            for (final Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator)
            {
                final Matcher m = KEY.matcher(Files.readString(f, StandardCharsets.UTF_8));
                while (m.find())
                {
                    final String key = m.group(1);
                    if (key.endsWith(".") || key.endsWith("_"))
                    {
                        continue;
                    }
                    keys++;
                    if (!lang.has(key))
                    {
                        missing.add(key + " (" + f.getFileName() + ")");
                    }
                }
            }
        }
        assertTrue(keys > 100, "found the code's keys: " + keys);
        assertTrue(missing.isEmpty(), "no English text for " + missing);
    }
}
