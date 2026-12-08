package com.aexm.colonynations;

import com.aexm.colonynations.data.Content;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** Loads the shipped datapack from src/main/resources the same way the reload listener does. */
public final class TestContent
{
    private static Content cached;

    private TestContent()
    {
    }

    public static Path root()
    {
        Path p = Path.of("src/main/resources/data/colonynations/colonynations");
        if (!Files.isDirectory(p))
        {
            p = Path.of("mods-src/colonynations").resolve(p);
        }
        return p;
    }

    /**
     * The shipped datapack plus one more file, as a later datapack would add it ({@code folder}/{@code id}.json replaces the
     * shipped file of that id). Not cached.
     */
    public static Content with(final String folder, final String id, final String json)
    {
        final Content.Builder b = builder();
        b.add(folder, id, JsonParser.parseString(json));
        return b.build();
    }

    public static synchronized Content get()
    {
        if (cached == null)
        {
            cached = builder().build();
        }
        return cached;
    }

    private static Content.Builder builder()
    {
        final Content.Builder b = new Content.Builder();
        for (final String folder : Content.FOLDERS)
        {
            final Path dir = root().resolve(folder);
            if (!Files.isDirectory(dir))
            {
                continue;
            }
            try (Stream<Path> files = Files.list(dir))
            {
                files.filter(f -> f.toString().endsWith(".json")).sorted().forEach(f -> {
                    try
                    {
                        final String id = f.getFileName().toString().replace(".json", "");
                        b.add(folder, id, JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)));
                    }
                    catch (final IOException e)
                    {
                        throw new RuntimeException(e);
                    }
                });
            }
            catch (final IOException e)
            {
                throw new RuntimeException(e);
            }
        }
        return b;
    }
}
