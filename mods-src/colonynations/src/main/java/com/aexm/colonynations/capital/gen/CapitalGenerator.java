package com.aexm.colonynations.capital.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Capitals Phase 7 (design 15.21): the seven generator steps for one hut, one form and one style pack, the Java port of
 * {@code tools/capitalgen/generate.py} (design 8.2, 8.5). The archetypes, the huts' needs and the generator's constants
 * come from {@code capitalgen/forms.json} and the attested block list from {@code capitalgen/attested.json}, both
 * written by {@code tools/capitalgen/gen_capitals.py}, so the Python generator stays the one definition of the forms.
 * Given the same pack name and palette, {@link #generate} gives the blueprints the Python generator gives, byte for
 * byte ({@code CapitalGeneratorTest} regenerates all 930 shipped blueprints against {@code digests.json}).
 */
public final class CapitalGenerator
{
    public static final String RESOURCES = "/capitalgen/";
    /** Structurize's placeholder that keeps what is there (Structurize 1.0.840 blocks/ModBlocks.java:52). */
    public static final String KEEP = "structurize:blocksubstitution";
    private static final String[] REQUIRED = {"blockhut", "blockminecoloniesrack", "_bed", "minecraft:lectern", "minecraft:barrel", "minecraft:loom",
        "minecraft:smoker", "minecraft:blast_furnace", "minecraft:cartography_table", "minecraft:crafting_table", "minecraft:smithing_table",
        "minecraft:stonecutter", "minecraft:composter", "minecraft:cauldron", "minecraft:target"};
    public static final int LEVELS = 5;
    public static final int MC_VERSION = 3955;

    public final String generatorVersion;
    public final String packVersion;
    public final int maxAttempts;
    public final String rack;
    public final GenBlocks blocks;
    private final Map<String, JsonObject> forms = new TreeMap<>();
    private final Map<String, GenLayout.HutSpec> huts = new TreeMap<>();

    public CapitalGenerator(final JsonObject formsJson, final JsonObject attestedJson)
    {
        generatorVersion = formsJson.get("generator").getAsString();
        packVersion = formsJson.get("packVersion").getAsString();
        maxAttempts = formsJson.get("maxAttempts").getAsInt();
        rack = formsJson.get("rack").getAsString();
        blocks = new GenBlocks(attestedJson);
        for (final Map.Entry<String, JsonElement> e : formsJson.getAsJsonObject("forms").entrySet())
        {
            forms.put(e.getKey(), e.getValue().getAsJsonObject());
        }
        for (final Map.Entry<String, JsonElement> e : formsJson.getAsJsonObject("huts").entrySet())
        {
            final JsonObject h = e.getValue().getAsJsonObject();
            final JsonArray plots = h.getAsJsonArray("plots");
            final int[][] p = new int[plots.size()][];
            for (int i = 0; i < p.length; i++)
            {
                p[i] = ints(plots.get(i).getAsJsonArray());
            }
            final JsonArray work = h.getAsJsonArray("work");
            final String[] w = new String[work.size()];
            for (int i = 0; i < w.length; i++)
            {
                w[i] = work.get(i).getAsString();
            }
            huts.put(e.getKey(), new GenLayout.HutSpec(e.getKey(), ints(h.getAsJsonArray("workers")), w, ints(h.getAsJsonArray("beds")),
                ints(h.getAsJsonArray("racks")), p, ints(h.getAsJsonArray("budget")), h.get("bed").getAsString(), h.get("core").getAsBoolean()));
        }
    }

    private static int[] ints(final JsonArray a)
    {
        final int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++)
        {
            out[i] = a.get(i).getAsInt();
        }
        return out;
    }

    /** The generator with the data shipped in the jar. */
    public static CapitalGenerator load()
    {
        return new CapitalGenerator(resource("forms.json"), resource("attested.json"));
    }

    public static JsonObject resource(final String name)
    {
        try (InputStream in = CapitalGenerator.class.getResourceAsStream(RESOURCES + name))
        {
            if (in == null)
            {
                throw new IllegalStateException("missing resource " + RESOURCES + name);
            }
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (final IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /** "form|hut" keys of every archetype, sorted as the Python generator walks them. */
    public List<String[]> forms()
    {
        final List<String[]> out = new ArrayList<>();
        for (final JsonObject f : forms.values())
        {
            out.add(new String[] {f.get("form").getAsString(), f.get("hut").getAsString()});
        }
        out.sort((a, b) -> {
            final int c = a[0].compareTo(b[0]);
            return c != 0 ? c : a[1].compareTo(b[1]);
        });
        return out;
    }

    public boolean has(final String form, final String hut)
    {
        return forms.containsKey(form + "|" + hut);
    }

    public GenLayout.HutSpec hut(final String hut)
    {
        return huts.get(hut);
    }

    private JsonObject form(final String form, final String hut)
    {
        final JsonObject f = forms.get(form + "|" + hut);
        if (f == null)
        {
            throw new GenException("no archetype " + form + " for " + hut);
        }
        return f;
    }

    static boolean required(final GenBlock st)
    {
        return GenModel.containsAny(st.name, REQUIRED);
    }

    /** One level as generated: its cropped model, origin in the frame and its own columns. */
    public record Level(int level, GenModel model, int[] origin, Set<Long> columns)
    {
    }

    /** The generated levels and the attempt that passed, or the failures of the last attempt. */
    public record Result(Map<Integer, Level> levels, int attempt, List<String> failures)
    {
        public boolean ok()
        {
            return levels != null;
        }
    }

    /** Shifts the parts so the level-5 building starts at x = z = 0; returns the frame size {w, h, d}. */
    static int[] frame(final List<GenPart> parts)
    {
        final GenShell shell = GenGrammar.build(parts, LEVELS);
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (final long k : shell.cells.keySet())
        {
            minX = Math.min(minX, GenModel.kx(k));
            maxX = Math.max(maxX, GenModel.kx(k));
            minZ = Math.min(minZ, GenModel.kz(k));
            maxZ = Math.max(maxZ, GenModel.kz(k));
            maxY = Math.max(maxY, GenModel.ky(k));
        }
        for (final long k : shell.columns)
        {
            minX = Math.min(minX, GenModel.kx(k));
            maxX = Math.max(maxX, GenModel.kx(k));
            minZ = Math.min(minZ, GenModel.kz(k));
            maxZ = Math.max(maxZ, GenModel.kz(k));
        }
        final int dx = -minX;
        final int dz = -minZ;
        for (final GenPart p : parts)
        {
            p.x += dx;
            p.z += dz;
        }
        return new int[] {maxX + dx + 3, maxY + 4, maxZ + dz + 3};
    }

    static Level crop(final GenModel m, final Set<Long> columns, final int level)
    {
        int x0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE;
        int z0 = Integer.MAX_VALUE;
        int z1 = Integer.MIN_VALUE;
        for (final long c : columns)
        {
            x0 = Math.min(x0, GenModel.kx(c));
            x1 = Math.max(x1, GenModel.kx(c));
            z0 = Math.min(z0, GenModel.kz(c));
            z1 = Math.max(z1, GenModel.kz(c));
        }
        int maxY = Integer.MIN_VALUE;
        for (final Map.Entry<Long, GenBlock> e : m.blocks.entrySet())
        {
            if (!GenBlock.isAir(e.getValue()))
            {
                maxY = Math.max(maxY, GenModel.ky(e.getKey()));
            }
        }
        final int w = x1 - x0 + 1;
        final int d = z1 - z0 + 1;
        final int h = maxY + 1;
        final GenModel out = new GenModel(w, h, d);
        long hut = Long.MAX_VALUE;
        for (final Map.Entry<Long, GenBlock> e : m.blocks.entrySet())
        {
            final int x = GenModel.kx(e.getKey());
            final int y = GenModel.ky(e.getKey());
            final int z = GenModel.kz(e.getKey());
            if (x0 <= x && x < x0 + w && z0 <= z && z < z0 + d && y < h)
            {
                out.set(x - x0, y, z - z0, e.getValue());
            }
            if (e.getValue().name.contains("blockhut") && GenModel.compareKeys(e.getKey(), hut) < 0)
            {
                hut = e.getKey();
            }
        }
        out.anchor = hut == Long.MAX_VALUE ? null : new int[] {GenModel.kx(hut) - x0, GenModel.ky(hut), GenModel.kz(hut) - z0};
        shift(m.entrances, out.entrances, x0, z0);
        shift(m.workPoints, out.workPoints, x0, z0);
        shift(m.racks, out.racks, x0, z0);
        shift(m.beds, out.beds, x0, z0);
        final Set<Long> cols = new HashSet<>();
        for (final long c : columns)
        {
            cols.add(GenPart.col(GenModel.kx(c) - x0, GenModel.kz(c) - z0));
        }
        return new Level(level, out, new int[] {x0, z0}, cols);
    }

    private static void shift(final List<int[]> from, final List<int[]> to, final int x0, final int z0)
    {
        to.clear();
        for (final int[] c : from)
        {
            to.add(new int[] {c[0] - x0, c[1], c[2] - z0});
        }
    }

    private static GenPart mainPart(final List<GenPart> parts)
    {
        for (final GenPart p : parts)
        {
            if (p.level == 1 && p.isBuilding() && (p.door != null || p.arcade != null))
            {
                return p;
            }
        }
        throw new GenException("no main part");
    }

    /** One attempt (design 8.5): seeds per level + attempt, the look from level 1's numbers. */
    public Result attempt(final String pack, final JsonObject palette, final String hut, final String form, final int a)
    {
        final JsonObject f = form(form, hut);
        final GenLayout.HutSpec spec = huts.get(hut);
        final List<GenPart> parts = GenPart.of(f.getAsJsonArray("parts"));
        final int[] frame = frame(parts);
        final long[] seeds = new long[LEVELS + 1];
        for (int l = 1; l <= LEVELS; l++)
        {
            seeds[l] = GenRandom.seed(pack, packVersion, form, hut, l, generatorVersion) + a;
        }
        final GenBlocks.Look look = blocks.new Look(palette, new GenRandom(seeds[1]), f.getAsJsonObject("materials"));
        final GenPart main = mainPart(parts);
        List<GenLayout.Placed> earlier = new ArrayList<>();
        final Map<Integer, Level> levels = new TreeMap<>();
        final List<String> failures = new ArrayList<>();
        for (int l = 1; l <= LEVELS; l++)
        {
            final GenShell shell = GenGrammar.build(parts, l);
            final GenModel m = GenGrammar.materialize(shell, look, frame);
            m.entrances.clear();
            for (final int[] c : shell.entrances)
            {
                if (c[1] == 1)
                {
                    m.entrances.add(c);
                }
            }
            final List<GenPart> present = GenGrammar.present(parts, l);
            try
            {
                earlier = GenLayout.placeItems(m, shell, spec, rack, l, present, main, earlier, new GenRandom(seeds[l]));
                GenLayout.lightUp(m, look);
            }
            catch (final GenException e)
            {
                return new Result(null, a, List.of("level " + l + ": " + e.getMessage()));
            }
            final Level lv = crop(m, shell.columns, l);
            levels.put(l, lv);
            for (final String s : check(lv, spec))
            {
                failures.add("level " + l + ": " + s);
            }
        }
        for (int l = 1; l < LEVELS; l++)
        {
            for (final String s : GenValidate.v6Upgrade(levels.get(l).model(), levels.get(l + 1).model(), CapitalGenerator::required))
            {
                failures.add("level " + l + "->" + (l + 1) + ": " + s);
            }
        }
        return failures.isEmpty() ? new Result(levels, a, List.of()) : new Result(null, a, failures);
    }

    List<String> check(final Level lv, final GenLayout.HutSpec spec)
    {
        final GenModel m = lv.model();
        final int i = lv.level() - 1;
        final List<String> out = new ArrayList<>();
        out.addAll(GenValidate.v1Floating(m));
        out.addAll(GenValidate.v2Required(m, spec.hutBlock(), rack, spec.racks()[i], spec.beds()[i], spec.workBlocks(lv.level())));
        out.addAll(GenValidate.v3Light(m));
        out.addAll(GenValidate.v4Paths(m));
        out.addAll(GenValidate.v5Footprint(m, spec.plots()[i]));
        out.addAll(GenValidate.v7Cost(m, spec.budget()[i]));
        for (final GenBlock st : new TreeSet<>(m.blocks.values()))
        {
            if ((st.name.startsWith("minecraft:") || st.name.startsWith("minecolonies:")) && !blocks.isAttested(st))
            {
                out.add("block " + st + " is not attested");
            }
        }
        return out;
    }

    /** The first attempt that passes every check, else the last attempt's failures (levels null). */
    public Result generate(final String pack, final JsonObject palette, final String hut, final String form)
    {
        return generate(pack, palette, hut, form, maxAttempts);
    }

    /** As {@link #generate(String, JsonObject, String, String)} with at most {@code attempts} attempts (0: none, a failure). */
    public Result generate(final String pack, final JsonObject palette, final String hut, final String form, final int attempts)
    {
        Result last = new Result(null, -1, List.of("no attempt allowed"));
        for (int a = 0; a < attempts; a++)
        {
            last = attempt(pack, palette, hut, form, a);
            if (last.ok())
            {
                return last;
            }
        }
        return last;
    }

    // ------------------------------------------------------------------------------------------------ export (step 7)

    /** Served path in the pack: the six capital huts under capitals/, the 15 core buildings under core/. */
    public String pathOf(final String hut, final String form, final int level)
    {
        final GenLayout.HutSpec spec = huts.get(hut);
        return (spec.core() ? "core" : "capitals") + "/" + spec.folder() + "/" + form + "/" + spec.schematic() + level + ".blueprint";
    }

    private static Map<String, Object> pos(final int x, final int y, final int z)
    {
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", x);
        m.put("y", y);
        m.put("z", z);
        return m;
    }

    /** The level as Structurize blueprint NBT (the layout of generate.py's blueprint()). */
    public Map<String, Object> blueprint(final String pack, final String hut, final String form, final Level lv)
    {
        final GenLayout.HutSpec spec = huts.get(hut);
        final GenModel m = lv.model();
        final GenBlock keep = new GenBlock(KEEP);
        boolean usedKeep = false;
        final GenBlock[] cells = new GenBlock[m.w * m.h * m.d];
        int n = 0;
        for (int y = 0; y < m.h; y++)
        {
            for (int z = 0; z < m.d; z++)
            {
                for (int x = 0; x < m.w; x++)
                {
                    GenBlock st = m.blocks.get(GenModel.key(x, y, z));
                    if (st == null)
                    {
                        if (lv.columns().contains(GenPart.col(x, z)))
                        {
                            st = GenBlock.AIR;
                        }
                        else
                        {
                            st = keep;
                            usedKeep = true;
                        }
                    }
                    cells[n++] = st;
                }
            }
        }
        final TreeSet<GenBlock> distinct = new TreeSet<>();
        Collections.addAll(distinct, cells);
        distinct.remove(GenBlock.AIR);
        final List<GenBlock> palette = new ArrayList<>();
        palette.add(GenBlock.AIR);
        palette.addAll(distinct);
        final Map<GenBlock, Integer> index = new java.util.HashMap<>();
        for (int i = 0; i < palette.size(); i++)
        {
            index.put(palette.get(i), i);
        }
        final int[] flat = new int[cells.length + (cells.length % 2)];
        for (int i = 0; i < cells.length; i++)
        {
            flat[i] = index.get(cells[i]);
        }
        final int[] ints = new int[flat.length / 2];
        for (int i = 0; i < ints.length; i++)
        {
            ints[i] = (flat[2 * i] << 16) | flat[2 * i + 1];
        }
        final GenNbt.NbtList pal = new GenNbt.NbtList(GenNbt.COMPOUND, new ArrayList<>());
        for (final GenBlock st : palette)
        {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("Name", st.name);
            if (st.size() > 0)
            {
                final Map<String, Object> props = new LinkedHashMap<>();
                for (int i = 0; i < st.size(); i++)
                {
                    props.put(st.key(i), st.value(i));
                }
                entry.put("Properties", props);
            }
            pal.items().add(entry);
        }
        final int hx = m.anchor[0];
        final int hy = m.anchor[1];
        final int hz = m.anchor[2];
        final String path = pathOf(hut, form, lv.level());
        final String teId = "colonynations:" + spec.schematic();
        final Map<String, Object> provider = new LinkedHashMap<>();
        provider.put("schematicName", spec.schematic() + lv.level());
        provider.put("corner1", pos(-hx, -hy, -hz));
        provider.put("corner2", pos(m.w - 1 - hx, m.h - 1 - hy, m.d - 1 - hz));
        provider.put("pack", pack);
        provider.put("path", path);
        provider.put("posTagMap", new GenNbt.NbtList(GenNbt.COMPOUND, new ArrayList<>()));
        final Map<String, Object> hutTe = new LinkedHashMap<>();
        hutTe.put("id", teId);
        hutTe.put("x", (short) hx);
        hutTe.put("y", (short) hy);
        hutTe.put("z", (short) hz);
        hutTe.put("type", teId);
        hutTe.put("pack", pack);
        hutTe.put("path", path);
        hutTe.put("blueprintDataProvider", provider);
        final List<Object> mods = new ArrayList<>(List.of("minecolonies", "colonynations"));
        if (usedKeep)
        {
            mods.add("structurize");
        }
        final Map<String, Object> structurize = new LinkedHashMap<>();
        structurize.put("primary_offset", pos(hx, hy, hz));
        final Map<String, Object> optional = new LinkedHashMap<>();
        optional.put("structurize", structurize);
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", (byte) 1);
        root.put("size_x", (short) m.w);
        root.put("size_y", (short) m.h);
        root.put("size_z", (short) m.d);
        root.put("palette", pal);
        root.put("blocks", ints);
        root.put("tile_entities", new GenNbt.NbtList(GenNbt.COMPOUND, new ArrayList<>(List.of(hutTe))));
        root.put("entities", new GenNbt.NbtList(GenNbt.COMPOUND, new ArrayList<>()));
        root.put("required_mods", new GenNbt.NbtList(GenNbt.STRING, mods));
        root.put("name", spec.schematic() + lv.level() + ".blueprint");
        root.put("architects", new GenNbt.NbtList(GenNbt.STRING, new ArrayList<>(List.of("Colony Nations generator"))));
        root.put("mcversion", MC_VERSION);
        root.put("optional_data", optional);
        return root;
    }
}
