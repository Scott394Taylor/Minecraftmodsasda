package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A culture (datapack {@code data/<ns>/colonynations/cultures/*.json}). Decides names, the MineColonies style pack,
 * preferred biomes and dialogue flavour. {@code stylePacks} is tried in order; the first pack installed in the
 * game is used (read at runtime from Structurize, see docs/00 section 2), so cultures work with or without
 * Stylecolonies.
 */
public final class CultureDef
{
    public String id;
    public List<String> stylePacks = new ArrayList<>();
    /** Biome tags (e.g. "minecraft:is_forest", "c:is_desert") and their suitability weight. */
    public Map<String, Double> biomeTags = new LinkedHashMap<>();
    /** Biome tags this culture never settles in. */
    public List<String> avoidBiomeTags = new ArrayList<>();
    /** Multipliers on production in this culture's settlements, by resource id. */
    public Map<String, Double> resourceBonus = new LinkedHashMap<>();
    /** Government id -> weight C in the government selection (docs/government/design.md). */
    public Map<String, Double> governments = new LinkedHashMap<>();
    /** Government trait id -> roll multiplier for this culture (missing = 1). */
    public Map<String, Double> traitWeights = new LinkedHashMap<>();
    public Map<String, Double> personalities = new LinkedHashMap<>();
    /** Name list id (data/.../name_lists/&lt;id&gt;.json). */
    public String names;
    /** Spawn weight relative to other cultures. */
    public double weight = 1.0;
    /** How this culture judges behaviour in conversations, -1..1 per virtue (event/Encounters). */
    public Map<String, Double> virtues = new LinkedHashMap<>();
    /**
     * Government Phase 5 (design 19.3): the MineColonies ground raid type (barbarian_raid, egyptian_raid, amazon_raid,
     * norsemen_raid, pirate_raid) of this culture's war raids. A look and feel choice, not a historical claim.
     */
    public String raidType = "barbarian_raid";
    /**
     * Spec 10 Phase 5 part 3c (overhaul design 8.14): the culture group for confederation; null = the culture alone.
     * The shipped cultures leave it empty; a datapack may group cultures.
     */
    public String group;
}
