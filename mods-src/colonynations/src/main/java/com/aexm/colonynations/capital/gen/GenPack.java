package com.aexm.colonynations.capital.gen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Capitals Phase 7 part 2 (design 15.22): writes a runtime capital pack for an installed style pack that has no shipped
 * theme (design 8.6). Every archetype is generated with the pack's palette under the name
 * {@code "Colony Nations Capitals: <pack>"}; an archetype with no passing attempt falls back to the shipped
 * "Minecolonies Original" blueprints of the same hut and form, with the pack fields rewritten, and is reported (one log
 * line each, by the caller). Output is a Structurize pack folder (pack.json, icon.png, the blueprints) plus
 * {@link #INDEX}, which names what it was made from, so a later start reuses it when nothing changed. Pure Java: files
 * only, no game classes.
 */
public final class GenPack
{
    public static final String PREFIX = "Colony Nations Capitals: ";
    public static final String FOLDER_PREFIX = "colonynations_capitals_";
    public static final String INDEX = "colonynations_index.json";
    /** The shipped theme whose blueprints are the fallback (design 8.6). */
    public static final String FALLBACK_THEME = "original";

    /**
     * Style packs with a shipped theme, never generated at runtime: the "pack" field of each shipped palette
     * (resources capitalgen/medievaloak.json, nordic.json, original.json; GenPackTest checks them) to its theme.
     */
    public static final Map<String, String> SHIPPED = Map.of("Medieval Oak", "medievaloak", "Nordic Spruce", "nordic",
        "Minecolonies Original", "original");

    /** Why a style pack never gets a runtime pack: "empty", "shipped" or "ours" (a Colony Nations pack); null when it may. */
    public static String refusal(final String source)
    {
        if (source == null || source.isBlank())
        {
            return "empty";
        }
        if (SHIPPED.containsKey(source))
        {
            return "shipped";
        }
        if (source.startsWith("Colony Nations"))
        {
            return "ours";
        }
        return null;
    }
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private GenPack()
    {
    }

    /** One archetype that fell back, and the first failure of its last attempt. */
    public record Fallback(String form, String hut, String failure)
    {
    }

    /**
     * One archetype (hut and form, levels 1 to 5) of a written pack: attempts made, the level-1 seed of the attempt that
     * passed (or of the last one), and whether the shipped fallback was written instead (design 15.22, D-C76).
     */
    public record Built(String form, String hut, int attempts, long seed, boolean fallback, String failure)
    {
    }

    /** What a write did. */
    public record Report(String pack, Path dir, int blueprints, List<Fallback> fallbacks, List<Built> built, boolean reused, long nanos)
    {
    }

    /** The runtime pack's name for a source style pack. */
    public static String packName(final String source)
    {
        return PREFIX + source;
    }

    /** A folder name for the pack: lower case letters and digits, the rest as single underscores, at most 48 characters. */
    public static String folder(final String source)
    {
        final StringBuilder sb = new StringBuilder();
        for (final char c : source.toLowerCase(Locale.ROOT).toCharArray())
        {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))
            {
                sb.append(c);
            }
            else if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '_')
            {
                sb.append('_');
            }
        }
        String s = sb.toString();
        while (s.endsWith("_"))
        {
            s = s.substring(0, s.length() - 1);
        }
        if (s.isEmpty())
        {
            s = "pack";
        }
        if (s.length() > 40)
        {
            s = s.substring(0, 40);
        }
        // a short digest keeps two packs whose names differ only in punctuation apart
        return FOLDER_PREFIX + s + "_" + sha256(source.getBytes(StandardCharsets.UTF_8)).substring(0, 6);
    }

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

    /** What the pack is made from; equal keys mean the cached pack is still right. */
    public static String key(final CapitalGenerator gen, final String source, final double sourceVersion, final String paletteDigest,
                             final int maxAttempts)
    {
        return "source=" + source + "|sourceVersion=" + sourceVersion + "|palette=" + paletteDigest + "|generator=" + gen.generatorVersion
            + "|packVersion=" + gen.packVersion + "|maxAttempts=" + maxAttempts;
    }

    /** The pack.json version: a whole number from the key, so a client with an older copy of the pack fetches the new one. */
    static long version(final String key)
    {
        return Long.parseLong(sha256(key.getBytes(StandardCharsets.UTF_8)).substring(0, 7), 16) + 1;
    }

    /** True when {@code dir} holds a complete pack written for {@code key}. */
    public static boolean current(final Path dir, final String key)
    {
        final Path index = dir.resolve(INDEX);
        if (!Files.isRegularFile(index) || !Files.isRegularFile(dir.resolve("pack.json")))
        {
            return false;
        }
        try
        {
            final JsonObject o = JsonParser.parseString(Files.readString(index, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!key.equals(o.get("key").getAsString()))
            {
                return false;
            }
            for (final var e : o.getAsJsonArray("files"))
            {
                if (!Files.isRegularFile(dir.resolve(e.getAsString())))
                {
                    return false;
                }
            }
            return true;
        }
        catch (final Exception e)
        {
            return false;
        }
    }

    /** Reads a fallback blueprint: the shipped theme's file at a served path (raw or gzip bytes), or null. */
    public interface Shipped
    {
        byte[] read(String path) throws IOException;
    }

    /** The shipped theme's blueprints from the jar's resources. */
    public static Shipped jarTheme(final String theme)
    {
        return path -> {
            try (InputStream in = GenPack.class.getResourceAsStream("/blueprints/colonynations/capitals_" + theme + "/" + path))
            {
                return in == null ? null : in.readAllBytes();
            }
        };
    }

    /** A shipped blueprint with its pack fields set to the runtime pack's name. */
    @SuppressWarnings("unchecked")
    static byte[] rename(final byte[] shipped, final String pack) throws IOException
    {
        final Map<String, Object> root = GenNbt.read(shipped);
        final Object tes = root.get("tile_entities");
        if (tes instanceof GenNbt.NbtList l)
        {
            for (final Object te : l.items())
            {
                if (te instanceof Map)
                {
                    final Map<String, Object> m = (Map<String, Object>) te;
                    if (m.containsKey("pack"))
                    {
                        m.put("pack", pack);
                    }
                    if (m.get("blueprintDataProvider") instanceof Map)
                    {
                        final Map<String, Object> p = (Map<String, Object>) m.get("blueprintDataProvider");
                        if (p.containsKey("pack"))
                        {
                            p.put("pack", pack);
                        }
                    }
                }
            }
        }
        return GenNbt.gzipBytes(root);
    }

    /**
     * Generates every archetype for a source pack into {@code dir} (replaced as a whole: written under {@code scratch}
     * first, then moved; both on the same disk). {@code attempts} is the most attempts per archetype (config
     * {@code capitals.gen.maxAttempts}).
     */
    public static Report write(final Path dir, final Path scratch, final CapitalGenerator gen, final String source, final double sourceVersion,
                               final JsonObject palette, final int attempts, final Shipped fallback, final byte[] icon) throws IOException
    {
        final long t0 = System.nanoTime();
        if (!dir.getFileName().toString().startsWith(FOLDER_PREFIX))
        {
            throw new IllegalArgumentException("not a runtime capital pack folder: " + dir);
        }
        final String pack = packName(source);
        final String key = key(gen, source, sourceVersion, palette.get("digest").getAsString(), attempts);
        if (current(dir, key))
        {
            return new Report(pack, dir, 0, List.of(), List.of(), true, System.nanoTime() - t0);
        }
        // built outside Structurize's blueprints/ folder, so a crash halfway never leaves a second pack of the same name there
        final Path tmp = scratch.resolve(dir.getFileName().toString());
        deleteTree(tmp);
        Files.createDirectories(tmp);
        Files.createDirectories(dir.getParent());
        final List<Fallback> fallbacks = new ArrayList<>();
        final List<Built> built = new ArrayList<>();
        final JsonArray files = new JsonArray();
        int count = 0;
        for (final String[] fh : gen.forms())
        {
            final String form = fh[0];
            final String hut = fh[1];
            final CapitalGenerator.Result r = gen.generate(pack, palette, hut, form, attempts);
            for (int level = 1; level <= CapitalGenerator.LEVELS; level++)
            {
                final String path = gen.pathOf(hut, form, level);
                final byte[] bytes;
                if (r.ok())
                {
                    bytes = GenNbt.gzipBytes(gen.blueprint(pack, hut, form, r.levels().get(level)));
                }
                else
                {
                    final byte[] shipped = fallback.read(path);
                    if (shipped == null)
                    {
                        continue;
                    }
                    bytes = rename(shipped, pack);
                }
                final Path out = tmp.resolve(path);
                Files.createDirectories(out.getParent());
                Files.write(out, bytes);
                files.add(path);
                count++;
            }
            final String failure = r.ok() ? "" : r.failures().isEmpty() ? "no attempt" : r.failures().get(0);
            if (!r.ok())
            {
                fallbacks.add(new Fallback(form, hut, failure));
            }
            final int tried = r.ok() ? r.attempt() + 1 : attempts;
            built.add(new Built(form, hut, tried, GenRandom.seed(pack, gen.packVersion, form, hut, 1, gen.generatorVersion) + Math.max(0, tried - 1),
                !r.ok(), failure));
        }
        final long version = version(key);
        final JsonObject meta = new JsonObject();
        meta.addProperty("name", pack);
        meta.addProperty("icon", icon != null ? "icon.png" : "");
        final JsonArray authors = new JsonArray();
        authors.add("Colony Nations generator");
        meta.add("authors", authors);
        meta.addProperty("desc", "Colony Nations capital-only huts and core buildings (Capitals, spec 08) generated at runtime in the materials of the "
            + "style pack " + source + " (Colony Nations docs/capitals/design.md 8.6). Layouts follow the documented forms where there is one; sizes, "
            + "materials and interiors are game choices. Only in your faction's capital. Made from " + palette.get("huts").getAsInt()
            + " hut blueprints of that pack; nothing of it is copied.");
        final JsonArray mods = new JsonArray();
        mods.add("structurize");
        mods.add("minecolonies");
        mods.add("colonynations");
        meta.add("mods", mods);
        meta.addProperty("version", version);
        meta.addProperty("pack-format", 1);
        Files.writeString(tmp.resolve("pack.json"), GSON.toJson(meta) + "\n", StandardCharsets.UTF_8);
        if (icon != null)
        {
            Files.write(tmp.resolve("icon.png"), icon);
        }
        final JsonObject index = new JsonObject();
        index.addProperty("note", "Written by Colony Nations (capital/gen/GenPack). Delete this folder to have it generated again.");
        index.addProperty("key", key);
        index.addProperty("source", source);
        index.addProperty("sourceVersion", sourceVersion);
        index.addProperty("palette", palette.get("digest").getAsString());
        index.addProperty("generator", gen.generatorVersion);
        index.addProperty("blueprints", count);
        final JsonArray fb = new JsonArray();
        for (final Fallback f : fallbacks)
        {
            fb.add(f.form() + "/" + f.hut() + ": " + f.failure());
        }
        index.add("fallbacks", fb);
        index.add("files", files);
        // the index last: a folder without it is never taken for a finished pack
        Files.writeString(tmp.resolve(INDEX), GSON.toJson(index) + "\n", StandardCharsets.UTF_8);
        deleteTree(dir);
        place(tmp, dir, GenPack::rename, MOVE_RETRY_MS);
        return new Report(pack, dir, count, fallbacks, built, false, System.nanoTime() - t0);
    }

    /** Waits between tries of the folder move (design 15.22): Windows may hold a just-written folder for a moment. */
    static final long[] MOVE_RETRY_MS = {100, 250, 500, 1000, 2000};

    /** Moves a folder; the operation {@link #place} retries. */
    @FunctionalInterface
    interface Mover
    {
        void move(Path from, Path to) throws IOException;
    }

    static void rename(final Path from, final Path to) throws IOException
    {
        try
        {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (final java.nio.file.AtomicMoveNotSupportedException e)
        {
            Files.move(from, to);
        }
    }

    /**
     * Puts the staged pack {@code tmp} in place at {@code dir} (which no longer exists). Windows can refuse to rename a
     * folder another program still has open (an antivirus or search indexer reading the files just written:
     * AccessDeniedException, seen in Scott's soak on 2026-12-09 with the style pack Fortress), so the move is tried again
     * after each wait in {@code waits}, and when it still fails the pack is copied file by file, the index last (a folder
     * without it is never taken for a finished pack), and the staged copy deleted as far as Windows lets it. Runs on the
     * generator's background thread, so the waits never hold a server tick.
     */
    static void place(final Path tmp, final Path dir, final Mover mover, final long[] waits) throws IOException
    {
        IOException last = null;
        for (int attempt = 0; attempt <= waits.length; attempt++)
        {
            try
            {
                mover.move(tmp, dir);
                return;
            }
            catch (final java.nio.file.FileSystemException e)
            {
                last = e;
                if (Files.exists(dir.resolve(INDEX)))
                {
                    return; // the move went through after all
                }
            }
            if (attempt < waits.length)
            {
                try
                {
                    Thread.sleep(waits[attempt]);
                }
                catch (final InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                    throw last;
                }
            }
        }
        try
        {
            copyTree(tmp, dir);
        }
        catch (final IOException e)
        {
            e.addSuppressed(last);
            throw e;
        }
        try
        {
            deleteTree(tmp);
        }
        catch (final IOException e)
        {
            // the pack is in place; a staged copy left behind is deleted at the next generation of this pack
        }
    }

    /** Copies every file of {@code from} into the new folder {@code to}, the index last. */
    static void copyTree(final Path from, final Path to) throws IOException
    {
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(from))
        {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        }
        Files.createDirectories(to);
        Path index = null;
        for (final Path f : files)
        {
            final Path rel = from.relativize(f);
            if (rel.toString().equals(INDEX))
            {
                index = f;
                continue;
            }
            final Path out = to.resolve(rel.toString());
            Files.createDirectories(out.getParent());
            Files.copy(f, out, StandardCopyOption.REPLACE_EXISTING);
        }
        if (index != null)
        {
            Files.copy(index, to.resolve(INDEX), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Deletes a folder and everything in it (nothing if it does not exist). */
    public static void deleteTree(final Path dir) throws IOException
    {
        if (!dir.getFileName().toString().startsWith(FOLDER_PREFIX))
        {
            throw new IllegalArgumentException("not a runtime capital pack folder: " + dir);
        }
        if (!Files.exists(dir))
        {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir))
        {
            for (final Path p : walk.sorted(Comparator.reverseOrder()).toList())
            {
                Files.delete(p);
            }
        }
    }
}
