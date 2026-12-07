package com.aexm.colonynations.capital.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Capitals Phase 7 (design 15.21): a style pack's palette by building role (design 8.2 step 1), the Java port of
 * {@code tools/capitalgen/palette.py} ({@code classify} and {@code extract}). Reads the hut blueprints of an installed
 * Structurize pack and sorts each block into foundation, wall, frame, roof, floor, trim, window, door, light or
 * decoration; the candidates of a role are its top 3 blocks with a share of at least 0.05. Only block names and counts
 * are read; nothing of the pack is copied. The rules are labeled game rules (design 15.5, D-C31, D-C32). The result has
 * the shape of {@code palettes/<theme>.json}, digest included, and the GameTest compares it with the shipped files.
 */
public final class GenPalette
{
    public static final String[] ROLES = {"foundation", "wall", "frame", "roof", "floor", "trim", "window", "door", "light", "decoration"};
    private static final int TOP = 3;
    private static final double MIN_SHARE = 0.05;
    private static final String[] LIGHT_PARTS = {"torch", "lantern", "glowstone", "shroomlight", "froglight", "candle", "end_rod", "campfire",
        "sea_lantern", "redstone_lamp", "beacon", "jack_o_lantern", "magma_block"};
    private static final String[] NOT_SOLID_PARTS = {"torch", "lantern", "candle", "carpet", "button", "lever", "pressure_plate", "sign", "banner",
        "rail", "flower", "sapling", "grass", "fern", "vine", "ladder", "_door", "trapdoor", "pane", "bars", "chain", "end_rod", "flower_pot", "head",
        "skull", "snow", "water", "lava", "web", "tripwire", "redstone_wire", "lily_pad", "bush", "mushroom", "sugar_cane", "kelp", "seagrass", "crop",
        "wheat", "carrots", "potatoes", "beetroots", "torchflower", "dripleaf", "spore_blossom", "moss_carpet", "scaffolding", "item_frame"};
    private static final String[] FRAME_PARTS = {"_log", "_wood", "_stem", "_hyphae", "pillar", "basalt"};
    private static final String[] TRIM_PARTS = {"_slab", "_stairs", "_wall", "_fence", "fence_gate"};

    private GenPalette()
    {
    }

    /** One blueprint file of a pack: its path relative to the pack folder ("/" separators) and its bytes. */
    public record PackFile(String rel, byte[] data)
    {
    }

    static boolean ignored(final String name)
    {
        if ("minecraft:air".equals(name) || "minecraft:cave_air".equals(name) || "minecraft:void_air".equals(name)
            || "minecraft:structure_void".equals(name))
        {
            return true;
        }
        final int colon = name.indexOf(':');
        final String ns = colon >= 0 ? name.substring(0, colon) : name;
        return !"minecraft".equals(ns) && !"domum_ornamentum".equals(ns);
    }

    static boolean isSolid(final String name)
    {
        return !ignored(name) && !GenModel.containsAny(name, NOT_SOLID_PARTS);
    }

    static boolean isStairsOrSlab(final String name)
    {
        return name.endsWith("_stairs") || name.endsWith("_slab") || name.contains("stair") || name.contains("slab");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> compounds(final Object list)
    {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (list instanceof GenNbt.NbtList l)
        {
            for (final Object o : l.items())
            {
                if (o instanceof Map)
                {
                    out.add((Map<String, Object>) o);
                }
            }
        }
        return out;
    }

    public static boolean isHut(final Map<String, Object> root)
    {
        for (final Map<String, Object> e : compounds(root.get("palette")))
        {
            if (String.valueOf(e.getOrDefault("Name", "")).startsWith("minecolonies:blockhut"))
            {
                return true;
            }
        }
        return false;
    }

    private static int num(final Object o)
    {
        return ((Number) o).intValue();
    }

    /** Domum Ornamentum cells: position -> Python's json.dumps of their sorted textureData. */
    @SuppressWarnings("unchecked")
    static Map<Long, String> textureKeys(final Map<String, Object> root)
    {
        final Map<Long, String> out = new HashMap<>();
        for (final Map<String, Object> te : compounds(root.get("tile_entities")))
        {
            final Object td = te.get("textureData");
            if (td instanceof Map && !((Map<String, Object>) td).isEmpty())
            {
                out.put(GenModel.key(num(te.get("x")), num(te.get("y")), num(te.get("z"))), pyJson(new TreeMap<>((Map<String, Object>) td)));
            }
        }
        return out;
    }

    /** Python's {@code json.dumps(value, sort_keys=True)} for the values NBT texture data holds. */
    @SuppressWarnings("unchecked")
    static String pyJson(final Object v)
    {
        if (v instanceof Map)
        {
            final StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (final Map.Entry<String, Object> e : new TreeMap<>((Map<String, Object>) v).entrySet())
            {
                if (!first)
                {
                    sb.append(", ");
                }
                first = false;
                sb.append(pyJson(e.getKey())).append(": ").append(pyJson(e.getValue()));
            }
            return sb.append('}').toString();
        }
        if (v instanceof GenNbt.NbtList l)
        {
            final StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < l.items().size(); i++)
            {
                sb.append(i > 0 ? ", " : "").append(pyJson(l.items().get(i)));
            }
            return sb.append(']').toString();
        }
        if (v instanceof String s)
        {
            final StringBuilder sb = new StringBuilder("\"");
            for (int i = 0; i < s.length(); i++)
            {
                final char c = s.charAt(i);
                switch (c)
                {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    case '\b' -> sb.append("\\b");
                    case '\f' -> sb.append("\\f");
                    default -> {
                        if (c < 0x20 || c > 0x7e)
                        {
                            sb.append(String.format("\\u%04x", (int) c));
                        }
                        else
                        {
                            sb.append(c);
                        }
                    }
                }
            }
            return sb.append('"').toString();
        }
        if (v instanceof Byte || v instanceof Short || v instanceof Integer || v instanceof Long)
        {
            return String.valueOf(((Number) v).longValue());
        }
        // Floats in texture data are not expected; Python's repr is not reproduced for them (UNVERIFIED: none seen).
        return String.valueOf(v);
    }

    /** Counts of (role, block key) for one blueprint, ordered by role then key as Python sorts the pairs. */
    @SuppressWarnings("unchecked")
    public static TreeMap<String[], Integer> classify(final Map<String, Object> root)
    {
        final TreeMap<String[], Integer> counts = new TreeMap<>(PAIR);
        final int sx = num(root.get("size_x"));
        final int sy = num(root.get("size_y"));
        final int sz = num(root.get("size_z"));
        final int[] packed = (int[]) root.get("blocks");
        final int n = sx * sy * sz;
        final int[] flat = new int[n];
        for (int i = 0; i < n && i / 2 < packed.length; i++)
        {
            final long u = packed[i / 2] & 0xFFFFFFFFL;
            flat[i] = (int) (i % 2 == 0 ? u >>> 16 : u & 0xFFFF);
        }
        final List<Map<String, Object>> palette = compounds(root.get("palette"));
        final String[] pal = new String[palette.size()];
        for (int i = 0; i < pal.length; i++)
        {
            pal[i] = String.valueOf(palette.get(i).get("Name"));
        }
        for (final int idx : flat)
        {
            if (idx < 0 || idx >= pal.length)
            {
                throw new GenException("palette index " + idx + " out of range");
            }
        }
        final Map<Long, String> tex = textureKeys(root);
        final boolean[] solid = new boolean[n];
        for (int i = 0; i < n; i++)
        {
            solid[i] = isSolid(pal[flat[i]]);
        }
        int y0 = -1;
        for (int y = 0; y < sy && y0 < 0; y++)
        {
            for (int i = y * sz * sx; i < (y + 1) * sz * sx; i++)
            {
                if (solid[i])
                {
                    y0 = y;
                    break;
                }
            }
        }
        if (y0 < 0)
        {
            return counts;
        }
        final boolean[] roof = new boolean[n];
        for (int z = 0; z < sz; z++)
        {
            for (int x = 0; x < sx; x++)
            {
                int top = -1;
                for (int y = sy - 1; y >= 0; y--)
                {
                    if (solid[(y * sz + z) * sx + x])
                    {
                        top = y;
                        break;
                    }
                }
                if (top < 0 || top <= y0 + 2)
                {
                    continue;
                }
                roof[(top * sz + z) * sx + x] = true;
                for (int y = top - 1; y > Math.max(-1, top - 3); y--)
                {
                    final int i = (y * sz + z) * sx + x;
                    if (solid[i] && isStairsOrSlab(pal[flat[i]]))
                    {
                        roof[i] = true;
                    }
                }
            }
        }
        final boolean[] shell = new boolean[n];
        for (int y = 0; y < sy; y++)
        {
            final boolean[] outside = new boolean[sx * sz];
            final ArrayDeque<int[]> queue = new ArrayDeque<>();
            for (int z = 0; z < sz; z++)
            {
                for (int x = 0; x < sx; x++)
                {
                    if ((x == 0 || x == sx - 1 || z == 0 || z == sz - 1) && !solid[(y * sz + z) * sx + x])
                    {
                        outside[z * sx + x] = true;
                        queue.add(new int[] {x, z});
                    }
                }
            }
            while (!queue.isEmpty())
            {
                final int[] c = queue.poll();
                for (final int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                {
                    final int nx = c[0] + d[0];
                    final int nz = c[1] + d[1];
                    if (nx >= 0 && nx < sx && nz >= 0 && nz < sz && !outside[nz * sx + nx] && !solid[(y * sz + nz) * sx + nx])
                    {
                        outside[nz * sx + nx] = true;
                        queue.add(new int[] {nx, nz});
                    }
                }
            }
            for (int z = 0; z < sz; z++)
            {
                for (int x = 0; x < sx; x++)
                {
                    if (!solid[(y * sz + z) * sx + x])
                    {
                        continue;
                    }
                    boolean edge = x == 0 || x == sx - 1 || z == 0 || z == sz - 1;
                    for (final int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                    {
                        final int nx = x + d[0];
                        final int nz = z + d[1];
                        edge |= nx >= 0 && nx < sx && nz >= 0 && nz < sz && outside[nz * sx + nx];
                    }
                    if (edge)
                    {
                        shell[(y * sz + z) * sx + x] = true;
                    }
                }
            }
        }
        for (int y = 0; y < sy; y++)
        {
            for (int z = 0; z < sz; z++)
            {
                for (int x = 0; x < sx; x++)
                {
                    final int i = (y * sz + z) * sx + x;
                    final String name = pal[flat[i]];
                    if (ignored(name))
                    {
                        continue;
                    }
                    final String t = tex.get(GenModel.key(x, y, z));
                    final String key = t == null ? name : name + "|" + t;
                    final String role;
                    if (name.contains("glass"))
                    {
                        role = "window";
                    }
                    else if (name.endsWith("_door") || name.endsWith("trapdoor"))
                    {
                        role = "door";
                    }
                    else if (GenModel.containsAny(name, LIGHT_PARTS))
                    {
                        role = "light";
                    }
                    else if (roof[i])
                    {
                        role = "roof";
                    }
                    else if (!solid[i])
                    {
                        role = "decoration";
                    }
                    else if (y == y0)
                    {
                        role = "foundation";
                    }
                    else if (shell[i])
                    {
                        role = GenModel.containsAny(name, FRAME_PARTS) ? "frame" : GenModel.containsAny(name, TRIM_PARTS) ? "trim" : "wall";
                    }
                    else if (y + 1 < sy && !solid[((y + 1) * sz + z) * sx + x])
                    {
                        role = "floor";
                    }
                    else
                    {
                        role = "decoration";
                    }
                    counts.merge(new String[] {role, key}, 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    static final Comparator<String[]> PAIR = (a, b) -> {
        final int c = a[0].compareTo(b[0]);
        return c != 0 ? c : a[1].compareTo(b[1]);
    };

    /** Python's {@code round(f, 3)} (round half to even on the exact binary value). */
    static double round3(final double f)
    {
        return Double.parseDouble(new BigDecimal(f).setScale(3, RoundingMode.HALF_EVEN).toPlainString());
    }

    /**
     * The palette of a pack from its blueprint files (any order; sorted by path here), as {@code palette.extract}:
     * {"pack", "folder", "huts", "digest", "roles": {role: {"blocks", "candidates": [{"block", "f", "textureData"?}]}}}.
     * A blueprint that cannot be read is skipped and counted in "unreadable" (Python would stop on it).
     */
    public static JsonObject extract(final String packName, final String folder, final List<PackFile> files)
    {
        final List<PackFile> sorted = new ArrayList<>(files);
        sorted.sort(Comparator.comparing(PackFile::rel));
        final MessageDigest digest;
        try
        {
            digest = MessageDigest.getInstance("SHA-256");
        }
        catch (final NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
        final TreeMap<String[], Integer> total = new TreeMap<>(PAIR);
        int huts = 0;
        int unreadable = 0;
        for (final PackFile f : sorted)
        {
            final TreeMap<String[], Integer> counts;
            try
            {
                final Map<String, Object> root = GenNbt.read(f.data());
                if (!isHut(root))
                {
                    continue;
                }
                counts = classify(root);
            }
            catch (final Exception e)
            {
                unreadable++;
                continue;
            }
            huts++;
            digest.update(f.rel().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            for (final Map.Entry<String[], Integer> e : counts.entrySet())
            {
                digest.update((e.getKey()[0] + "|" + e.getKey()[1] + "|" + e.getValue() + "\n").getBytes(StandardCharsets.UTF_8));
                total.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }
        final JsonObject roles = new JsonObject();
        for (final String role : ROLES)
        {
            final List<Map.Entry<String, Integer>> row = new ArrayList<>();
            long size = 0;
            for (final Map.Entry<String[], Integer> e : total.entrySet())
            {
                if (e.getKey()[0].equals(role))
                {
                    row.add(Map.entry(e.getKey()[1], e.getValue()));
                    size += e.getValue();
                }
            }
            row.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(e -> -e.getValue()).thenComparing(Map.Entry::getKey));
            final JsonArray cands = new JsonArray();
            for (final Map.Entry<String, Integer> e : row.subList(0, Math.min(TOP, row.size())))
            {
                final double f = e.getValue() / (double) size;
                if (f < MIN_SHARE)
                {
                    break;
                }
                final String key = e.getKey();
                final int bar = key.indexOf('|');
                final JsonObject entry = new JsonObject();
                entry.addProperty("block", bar < 0 ? key : key.substring(0, bar));
                entry.addProperty("f", round3(f));
                if (bar >= 0)
                {
                    entry.add("textureData", JsonParser.parseString(key.substring(bar + 1)));
                }
                cands.add(entry);
            }
            final JsonObject r = new JsonObject();
            r.addProperty("blocks", size);
            r.add("candidates", cands);
            roles.add(role, r);
        }
        final JsonObject out = new JsonObject();
        out.addProperty("pack", packName);
        out.addProperty("folder", folder);
        out.addProperty("huts", huts);
        out.addProperty("digest", HexFormat.of().formatHex(digest.digest()));
        out.add("roles", roles);
        if (unreadable > 0)
        {
            out.addProperty("unreadable", unreadable);
        }
        return out;
    }
}
