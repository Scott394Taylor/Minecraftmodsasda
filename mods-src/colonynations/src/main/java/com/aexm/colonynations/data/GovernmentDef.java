package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A government type (data/.../governments). Sets decision speed, treaty access and how hard it is to convince, and
 * (Government v2, spec 01) its historical model, climate and style affinities, name forms, succession, starting
 * stats and institutions. Display text (name, ruler titles, offices, institutions, strengths) is in the lang file
 * under {@code colonynations.government.<id>.*}, {@code colonynations.office.<id>.<ministry>} and
 * {@code colonynations.institution.<id>.<institution>}; the Historical Basis appendix
 * (docs/government/historical-basis.md) holds the sources, at the anchor {@link #basis}.
 */
public final class GovernmentDef
{
    public String id;
    /** In-game days between this nation's own diplomacy decisions. */
    public int decisionIntervalDays = 3;
    /** Treaty type ids this government may sign. Empty = all. */
    public List<String> allowedTreaties = new ArrayList<>();
    /** Utility a proposal must reach before it is accepted (docs/03, "Proposal evaluation"). */
    public double acceptanceThreshold = 6.0;
    /** Chance per decision that the leader changes (events: "leader changes"). */
    public double successionChance = 0.01;

    /** Anchor of this government's section in the Historical Basis appendix, e.g. "basis-monarchy". */
    public String basis;
    /** Climate id -> selection multiplier K (docs/government/design.md, "Selection"). */
    public Map<String, Double> climates = new LinkedHashMap<>();
    /** K for a climate not listed in {@link #climates}. */
    public double otherClimates = 0.5;
    /** Style pack names that suit this government: S = 2 when the settlement's pack is one of them. */
    public List<String> stylePacks = new ArrayList<>();
    /** Style packs that always mean this government (Nordic Spruce -> Jarldom). A datapack can add pairings here. */
    public List<String> forcedStylePacks = new ArrayList<>();
    /** Nation-form keys (colonynations.nationform.&lt;key&gt;); the Kingdom form belongs to the Monarchy only. */
    public List<String> nameForms = new ArrayList<>();
    /** Succession rule id (colonynations.succession.&lt;id&gt;); Phase 2 makes each rule work. */
    public String succession;
    /** Starting stability, legitimacy and authority (0-100) before traits. */
    public Map<String, Double> stats = new LinkedHashMap<>();
    /** Personality id -> nudge n; selection multiplies by (1 + n) for each of the nation's personalities. */
    public Map<String, Double> personalityNudge = new LinkedHashMap<>();
    public List<Institution> institutions = new ArrayList<>();
    /** Documented captive labour for this model (spec 1.5); null when the model has none. Used from Phase 7. */
    public CaptiveLabor captiveLabor;
    /**
     * Phase 7 (design section 23.4): how captives held by a government without captive labour leave ("ransom",
     * "exchange"); release is always possible and not listed. Ignored when {@link #captiveLabor} is set.
     */
    public List<String> captiveExits = new ArrayList<>();
    /**
     * Capitals (spec 08 section 1.3; docs/capitals/design.md 4.4): how hard losing the capital hits this government (band
     * {@code low}, {@code normal}, {@code high} or {@code severe}), with its basis in Historical Basis section 21.14. Null
     * in data written before Capitals Phase 1: the band is then "normal".
     */
    public CapitalLoss capitalLoss;

    /** One historical institution; {@code source} is the label (S1, S2, ...) in the government's Historical Basis section. */
    public static final class Institution
    {
        /** Government Phase 7 part 3b (design section 26): the statuses an institution can have. */
        public static final java.util.List<String> STATUSES = java.util.List.of("mechanic", "office", "planned", "waits");

        public String id;
        public String source;
        /**
         * Whether it acts in play (design section 26, docs/government/institution-audit.md): "mechanic" (a rule of its
         * own), "office" (a council seat whose effectiveness drives its ministry), "planned" (not in play yet) or
         * "waits" (it comes with Factions module {@link #module}). Null in data written before Phase 7 part 3b.
         */
        public String status;
        /** The Factions module ("03" to "08") a "waits" institution needs. */
        public String module;
    }

    /** One government's capital-loss band (Historical Basis 21.14, anchor {@code basis-capitals-shock}). */
    public static final class CapitalLoss
    {
        /** low, normal, high or severe (game balance multipliers 0.5, 1, 1.5, 2 by default). */
        public String band;
        /** Anchor and source ids, e.g. "basis-capitals-shock C5", or "basis-sultanate S9". */
        public String basis;
        /** How well the sources carry the band: supported, partial, game_reading or game_rule. */
        public String fit;
    }

    public static final class CaptiveLabor
    {
        public String work;
        /**
         * Phase 7 part 3 (design section 25.3): the MineColonies job ids (paths in the {@code minecolonies} namespace) a
         * captive who lives in a real colony may hold, for example {@code farmer} for farm work.
         */
        public List<String> jobs = new ArrayList<>();
        public List<String> exits = new ArrayList<>();
    }

    /** How this government's captives leave besides release: the labour's exits, else {@link #captiveExits}. */
    public List<String> exits()
    {
        if (captiveLabor != null)
        {
            return captiveLabor.exits == null ? List.of() : captiveLabor.exits;
        }
        return captiveExits == null ? List.of() : captiveExits;
    }

    public double stat(final String key, final double fallback)
    {
        final Double v = stats == null ? null : stats.get(key);
        return v == null ? fallback : v;
    }

    /** Climate multiplier K(g, climate). */
    public double climateWeight(final String climate)
    {
        final Double k = climates == null || climate == null ? null : climates.get(climate);
        return k == null ? otherClimates : k;
    }
}
