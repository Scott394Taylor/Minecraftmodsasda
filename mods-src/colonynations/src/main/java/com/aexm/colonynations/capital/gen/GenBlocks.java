package com.aexm.colonynations.capital.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Capitals Phase 7 (design 15.21): materials and block shapes, the Java port of {@code tools/capitalgen/blocks.py}
 * (design 8.2 step 5). Every block it returns is attested: its name appears, with the same property names, in the
 * blueprints of MineColonies 1.1.1420's own style packs ({@code capitalgen/attested.json}, written by
 * extract_palettes.py from the pinned jar and checked in CI), so the generator invents no block name.
 */
public final class GenBlocks
{
    private static final String[] WOODS = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo", "crimson",
        "warped"};
    /** Full block of each stairs/slab base name (vanilla naming: "&lt;base&gt;_stairs", "&lt;base&gt;_slab"). */
    static final Map<String, String> FULL_OF_BASE = new LinkedHashMap<>();
    static final Map<String, String> BASE_OF_FULL = new HashMap<>();

    static
    {
        for (final String w : WOODS)
        {
            FULL_OF_BASE.put(w, w + "_planks");
        }
        final String[] pairs = {"cobblestone", "cobblestone", "mossy_cobblestone", "mossy_cobblestone", "stone", "stone", "stone_brick",
            "stone_bricks", "mossy_stone_brick", "mossy_stone_bricks", "brick", "bricks", "mud_brick", "mud_bricks", "sandstone", "sandstone",
            "red_sandstone", "red_sandstone", "smooth_sandstone", "smooth_sandstone", "smooth_red_sandstone", "smooth_red_sandstone", "quartz",
            "quartz_block", "smooth_quartz", "smooth_quartz", "andesite", "andesite", "polished_andesite", "polished_andesite", "diorite", "diorite",
            "polished_diorite", "polished_diorite", "granite", "granite", "polished_granite", "polished_granite", "cobbled_deepslate",
            "cobbled_deepslate", "polished_deepslate", "polished_deepslate", "deepslate_brick", "deepslate_bricks", "deepslate_tile",
            "deepslate_tiles", "blackstone", "blackstone", "polished_blackstone", "polished_blackstone", "polished_blackstone_brick",
            "polished_blackstone_bricks", "nether_brick", "nether_bricks", "red_nether_brick", "red_nether_bricks", "end_stone_brick",
            "end_stone_bricks", "prismarine", "prismarine", "prismarine_brick", "prismarine_bricks", "dark_prismarine", "dark_prismarine", "purpur",
            "purpur_block", "tuff", "tuff", "polished_tuff", "polished_tuff", "tuff_brick", "tuff_bricks"};
        for (int i = 0; i < pairs.length; i += 2)
        {
            FULL_OF_BASE.put(pairs[i], pairs[i + 1]);
        }
        for (final Map.Entry<String, String> e : FULL_OF_BASE.entrySet())
        {
            BASE_OF_FULL.put(e.getValue(), e.getKey());
        }
    }

    private static final String[] NOT_FULL_PARTS = {"_stairs", "_slab", "_wall", "_fence", "fence_gate", "pane", "glass", "_door", "trapdoor",
        "torch", "lantern", "carpet", "button", "pressure_plate", "sign", "banner", "bed", "path", "farmland", "leaves", "chest", "barrel", "rail",
        "ladder", "bars", "chain", "snow", "water", "lava", "grass_block", "sand", "gravel", "concrete_powder", "head", "skull", "pot", "candle",
        "slime", "honey", "scaffold"};

    /** The fallback of design 8.2 step 5, by role (a material name or block). */
    private static final Map<String, String> FALLBACK = Map.of("foundation", "minecraft:cobblestone", "wall", "minecraft:oak_planks", "floor",
        "minecraft:oak_planks", "frame", "minecraft:oak_log", "roof", "spruce", "trim", "spruce", "window", "minecraft:glass_pane", "door",
        "minecraft:oak_door", "light", "minecraft:lantern", "decoration", "minecraft:oak_planks");

    /** {block name: property names} of attested.json. */
    private final Map<String, Set<String>> attested;

    public GenBlocks(final JsonObject attestedJson)
    {
        final Map<String, Set<String>> out = new HashMap<>();
        for (final Map.Entry<String, JsonElement> e : attestedJson.getAsJsonObject("blocks").entrySet())
        {
            final Set<String> props = new TreeSet<>();
            for (final JsonElement p : e.getValue().getAsJsonArray())
            {
                props.add(p.getAsString());
            }
            out.put(e.getKey(), props);
        }
        this.attested = out;
    }

    public boolean known(final String name)
    {
        return attested.containsKey(name);
    }

    /** The block name is attested and every property it sets is one the attested block has. */
    public boolean isAttested(final GenBlock st)
    {
        final Set<String> props = attested.get(st.name);
        if (props == null)
        {
            return false;
        }
        for (int i = 0; i < st.size(); i++)
        {
            if (!props.contains(st.key(i)))
            {
                return false;
            }
        }
        return true;
    }

    static String mc(final String name)
    {
        return name.contains(":") ? name : "minecraft:" + name;
    }

    /** The stairs/slab base of a block name (oak for oak_stairs, oak_slab or oak_planks), or null. */
    static String baseOf(final String name)
    {
        final int colon = name.indexOf(':');
        final String shortName = colon >= 0 ? name.substring(colon + 1) : name;
        for (final String suffix : new String[] {"_stairs", "_slab"})
        {
            if (shortName.endsWith(suffix) && FULL_OF_BASE.containsKey(shortName.substring(0, shortName.length() - suffix.length())))
            {
                return shortName.substring(0, shortName.length() - suffix.length());
            }
        }
        return BASE_OF_FULL.get(shortName);
    }

    /** A plain full block usable for foundation, wall and floor: attested, no properties or only an axis. */
    public boolean fullOk(final String name)
    {
        if (!name.startsWith("minecraft:"))
        {
            return false;
        }
        final Set<String> props = attested.get(name);
        if (props == null)
        {
            return false;
        }
        for (final String p : props)
        {
            if (!p.isEmpty() && !"axis".equals(p))
            {
                return false;
            }
        }
        return !GenModel.containsAny(name, NOT_FULL_PARTS);
    }

    /** Can this candidate serve the role? (Vanilla only; Domum Ornamentum is left for later, D-C33.) */
    public boolean usable(final String role, final String name)
    {
        if (!name.startsWith("minecraft:") || !attested.containsKey(name))
        {
            return false;
        }
        switch (role)
        {
            case "foundation", "wall", "floor", "decoration":
                return fullOk(name);
            case "frame":
                return fullOk(name) && (name.contains("_log") || name.contains("_wood") || name.contains("pillar"));
            case "roof", "trim":
            {
                final String b = baseOf(name);
                return b != null && fullOk(mc(FULL_OF_BASE.get(b))) && attested.containsKey(mc(b + "_stairs")) && attested.containsKey(mc(b + "_slab"));
            }
            case "window":
                return name.contains("glass");
            case "door":
                return name.endsWith("_door") && !name.contains("trapdoor");
            case "light":
                return "minecraft:wall_torch".equals(name) || "minecraft:torch".equals(name) || "minecraft:lantern".equals(name)
                    || "minecraft:soul_lantern".equals(name);
            default:
                return false;
        }
    }

    /** The usable candidates of a role in a palette ({"roles": {role: {"candidates": [{"block", "f"}]}}}), in order. */
    List<JsonObject> candidates(final JsonObject palette, final String role)
    {
        final List<JsonObject> out = new ArrayList<>();
        final JsonObject roles = palette.getAsJsonObject("roles");
        if (roles == null || !roles.has(role))
        {
            return out;
        }
        final JsonArray cands = roles.getAsJsonObject(role).getAsJsonArray("candidates");
        if (cands == null)
        {
            return out;
        }
        for (final JsonElement c : cands)
        {
            final JsonObject o = c.getAsJsonObject();
            if (usable(role, o.get("block").getAsString()))
            {
                out.add(o);
            }
        }
        return out;
    }

    /**
     * The role's material for one building: a weighted pick among the usable candidates (f as weight), else the
     * fallback; exactly one random draw when there are candidates, none otherwise.
     */
    public Material pick(final String role, final JsonObject palette, final GenRandom r)
    {
        final List<JsonObject> cands = candidates(palette, role);
        String name;
        if (!cands.isEmpty())
        {
            final List<String> names = new ArrayList<>();
            final double[] weights = new double[cands.size()];
            for (int i = 0; i < cands.size(); i++)
            {
                names.add(cands.get(i).get("block").getAsString());
                weights[i] = cands.get(i).get("f").getAsDouble();
            }
            name = r.weighted(names, weights);
        }
        else
        {
            final String fb = FALLBACK.get(role);
            name = FULL_OF_BASE.containsKey(fb) ? mc(FULL_OF_BASE.get(fb)) : fb;
        }
        if ("roof".equals(role) || "trim".equals(role))
        {
            return new Material(role, mc(FULL_OF_BASE.get(baseOf(name))));
        }
        return new Material(role, name);
    }

    /** The blocks of one role: full, stairs, slab, log axis, as attested. */
    public final class Material
    {
        public final String role;
        public final String name;
        public final String base;
        public final String fullName;
        private final boolean hasAxis;

        public Material(final String role, final String name)
        {
            this.role = role;
            this.name = name;
            this.base = baseOf(name);
            this.fullName = base != null ? mc(FULL_OF_BASE.get(base)) : name;
            final Set<String> props = attested.get(fullName);
            this.hasAxis = props != null && props.contains("axis");
        }

        public GenBlock full()
        {
            return full("y");
        }

        public GenBlock full(final String axis)
        {
            return hasAxis ? new GenBlock(fullName, "axis", axis) : new GenBlock(fullName);
        }

        public GenBlock stairs(final String facing, final String half)
        {
            if (base != null)
            {
                final GenBlock st = new GenBlock(mc(base + "_stairs"), "facing", facing, "half", half, "shape", "straight", "waterlogged", "false");
                if (isAttested(st))
                {
                    return st;
                }
            }
            return full();
        }

        public GenBlock slab(final String kind)
        {
            if (base != null)
            {
                final GenBlock st = new GenBlock(mc(base + "_slab"), "type", kind, "waterlogged", "false");
                if (isAttested(st))
                {
                    return st;
                }
            }
            return full();
        }
    }

    /** The materials of one building (all levels share them, so an upgrade keeps its look). */
    public final class Look
    {
        private static final String[] ROLES = {"foundation", "wall", "frame", "roof", "floor", "trim", "window", "door", "light"};
        private final Map<String, Material> m = new HashMap<>();

        public Look(final JsonObject palette, final GenRandom r, final JsonObject hints)
        {
            for (final String role : ROLES)
            {
                m.put(role, pick(role, palette, r));
            }
            // A second wall material for patterned facades (the next usable wall candidate, else the trim's full block).
            String alt = null;
            for (final JsonObject c : candidates(palette, "wall"))
            {
                final String w = c.get("block").getAsString();
                if (!w.equals(m.get("wall").name))
                {
                    alt = w;
                    break;
                }
            }
            m.put("wall2", alt != null ? new Material("wall", alt) : new Material("wall", m.get("trim").fullName));
            if (hints != null)
            {
                for (final Map.Entry<String, JsonElement> e : hints.entrySet())
                {
                    // A documented material (archetype "materials"), used only when attested as a plain full block.
                    final String name = e.getValue().getAsString();
                    if (fullOk(name))
                    {
                        m.put(e.getKey(), new Material(e.getKey(), name));
                    }
                }
            }
        }

        public Material get(final String role)
        {
            final Material out = m.get(role);
            if (out == null)
            {
                throw new GenException("no material for role " + role);
            }
            return out;
        }

        public GenBlock window(final String axis)
        {
            final String name = m.get("window").name;
            if (name.endsWith("pane"))
            {
                final String along = Boolean.toString("x".equals(axis));
                final String across = Boolean.toString(!"x".equals(axis));
                return new GenBlock(name, "east", along, "west", along, "north", across, "south", across, "waterlogged", "false");
            }
            return new GenBlock(name);
        }

        public GenBlock door(final String facing, final String half)
        {
            return new GenBlock(m.get("door").name, "facing", facing, "half", half, "hinge", "left", "open", "false", "powered", "false");
        }

        /** Wall torches when the pack lights with torches (soul torches are not used). */
        public boolean torchLike()
        {
            final String n = m.get("light").name;
            return n.contains("torch") && !n.contains("soul");
        }

        public GenBlock wallLight(final String facing)
        {
            return new GenBlock("minecraft:wall_torch", "facing", facing);
        }

        public GenBlock hangingLight()
        {
            final boolean soul = m.get("light").name.contains("soul");
            return new GenBlock(soul ? "minecraft:soul_lantern" : "minecraft:lantern", "hanging", "true", "waterlogged", "false");
        }
    }
}
