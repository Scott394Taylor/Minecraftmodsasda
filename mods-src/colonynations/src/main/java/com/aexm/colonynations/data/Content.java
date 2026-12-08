package com.aexm.colonynations.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * All datapack content, immutable once built. Pure Java + Gson (Minecraft ships Gson), so the parsing and the
 * cross-reference checks are unit tested; {@code NationsDataLoader} feeds it from the resource manager on /reload.
 * <p>
 * Folders under {@code data/<namespace>/colonynations/}: cultures, governments, personalities, treaties, events,
 * projects, trade_goods, name_lists, building_profiles, settlement_templates, encounters, government_traits, leader_traits,
 * climates, settlement_roles, goals, goal_interactions, policies, leader_lines, casus_belli, war_goals, peace_terms,
 * government_events, terrain_costs, expansion_drive, bop_weights, threat_coefficients, trait_modifiers, strategy_weights,
 * outpost_rules, outpost_buildings, traditions, wall_styles, customs, core_buildings, core_unlocks, exchange_modes, valuations, price_rules,
 * outpost_forms, region_gen, settlement_tiers, governor_offices, decrees, grievance_rules, agendas, minor_factions, crises, capture_options.
 * Ids are the file names; a later
 * datapack with the same id replaces the earlier one (vanilla datapack order).
 */
public final class Content
{
    public static final List<String> FOLDERS = List.of("cultures", "governments", "personalities", "treaties", "events",
        "projects", "trade_goods", "name_lists", "building_profiles", "settlement_templates", "encounters", "government_traits",
        "leader_traits", "climates", "settlement_roles", "goals", "goal_interactions", "policies", "leader_lines", "casus_belli", "war_goals", "peace_terms",
        "government_events", "terrain_costs", "expansion_drive", "bop_weights", "threat_coefficients",
        "trait_modifiers", "strategy_weights", "outpost_rules", "outpost_buildings", "traditions", "wall_styles", "customs",
        "core_buildings", "core_unlocks",
        "exchange_modes", "valuations", "price_rules", "outpost_forms", "region_gen", "settlement_tiers",
        "governor_offices", "decrees", "grievance_rules", "agendas", "minor_factions", "crises", "capture_options");

    private static final Gson GSON = new GsonBuilder().create();

    public final Map<String, CultureDef> cultures;
    public final Map<String, GovernmentDef> governments;
    public final Map<String, PersonalityDef> personalities;
    public final Map<String, TreatyDef> treaties;
    public final Map<String, EventDef> events;
    public final Map<String, ProjectDef> projects;
    public final Map<String, TradeGoodDef> tradeGoods;
    public final Map<String, NameList> nameLists;
    public final Map<String, BuildingProfile> buildings;
    public final Map<String, SettlementTemplate> templates;
    public final Map<String, EncounterDef> encounters;
    public final Map<String, GovTraitDef> govTraits;
    public final Map<String, LeaderTraitDef> leaderTraits;
    /** Sorted by priority (lowest first), so classification walks them in order. */
    public final Map<String, ClimateDef> climates;
    /** Factions module 02 Phase 3: settlement roles, by id. */
    public final Map<String, SettlementRoleDef> roles;
    /** Factions module 02 Phase 4: faction goals and the goal interaction matrix, by id. */
    public final Map<String, GoalDef> goals;
    public final Map<String, GoalInteractionDef> goalInteractions;
    /** Government module 01 Phase 2: policies, by id. */
    public final Map<String, PolicyDef> policies;
    /** Government module 01 Phase 3: leader dialogue lines, by file id (a government id or trait_&lt;trait&gt;). */
    public final Map<String, LeaderLineSet> leaderLines;
    /** Government module 01 Phase 4: casus belli, war goals and peace terms, by id. */
    public final Map<String, CasusBelliDef> casusBelli;
    public final Map<String, WarGoalDef> warGoals;
    public final Map<String, PeaceTermDef> peaceTerms;
    /** Government module 01 Phase 6: government events, by id (design section 22). */
    public final Map<String, GovEventDef> govEvents;
    /** Factions module 03 Phase 1: terrain cost rules and each government's expansion drive (by government id). */
    public final Map<String, TerrainCostDef> terrainCosts;
    public final Map<String, ExpansionDriveDef> expansionDrives;
    /** Balance of Power (spec 04): weight sets by id; {@link #bopWeights()} is the one used. */
    public final Map<String, BopWeightsDef> bopWeightSets;
    /** Balance of Power Phase 2: threat coefficient sets by id; {@link #threat()} is the one used. */
    public final Map<String, ThreatDef> threatSets;
    /** Balance of Power Phase 2: modifiers by trait id (leader or government trait). */
    public final Map<String, TraitModifierDef> traitModifiers;
    /** Balance of Power Phase 3: strategy weights by government id (Historical Basis section 16). */
    public final Map<String, StrategyWeightsDef> strategyWeights;
    /** Outposts (spec 05): balance sets by id ({@link #outpostRules()} is the one used) and allowed huts by government id. */
    public final Map<String, OutpostRulesDef> outpostRuleSets;
    public final Map<String, OutpostBuildingsDef> outpostBuildings;
    /** Religion (spec 07): the traditions by id (docs/religion/design.md section 2). */
    public final Map<String, TraditionDef> traditions;
    /** Outposts (spec 05): wall styles by id ({@link #wallStyle(String, String)} picks one, design 12.2 D-O13). */
    public final Map<String, WallStyleDef> wallStyles;
    /** Outposts Phase 5b: the outpost form by government id ({@link #outpostForm(String)}, design 12.1). */
    public final Map<String, OutpostFormDef> outpostForms;
    /** Religion Phase 2b: the customs by id (docs/religion/design.md sections 5.3 and 15). */
    public final Map<String, CustomDef> customs;
    /** Capitals Phase 5: the core buildings and the unlocks per government (docs/capitals/design.md 7.2, 7.3). */
    public final Map<String, CoreBuildingDef> coreBuildings;
    public final Map<String, CoreUnlockDef> coreUnlocks;
    /** Emerald Economy (spec 06): exchange modes by government id (docs/economy/design.md 7.1). */
    public final Map<String, ExchangeModeDef> exchangeModes;
    /** Emerald Economy: the shared valuation table, files merged in id order (design 8.1). */
    public final Map<String, ValuationDef> valuations;
    /** Emerald Economy: price and barter rules by id ({@code default}, {@code controlled}; design 8.2, 9.1). */
    public final Map<String, PriceRulesDef> priceRules;
    /** Settlement and Diplomacy Overhaul (spec 10): region generation weights, biome profiles and names (docs/overhaul/design.md 1.1). */
    public final Map<String, RegionGenDef> regionGen;
    /** Settlement and Diplomacy Overhaul (spec 10 Phase 3): site tiers and their hut caps by tier id (docs/overhaul/design.md 3.1). */
    public final Map<String, SettlementTierDef> settlementTiers;
    /** Settlement and Diplomacy Overhaul (spec 10 Phase 3 part 4): each government's governor office (docs/overhaul/design.md 6.1). */
    public final Map<String, GovernorOfficeDef> governorOffices;
    /** Settlement and Diplomacy Overhaul (spec 10 Phase 4): Provincial Decrees by id (docs/overhaul/design.md 7 and 7.1). */
    public final Map<String, DecreeDef> decrees;
    /** Settlement and Diplomacy Overhaul (spec 10 Phase 5): grievance rules by transgression (docs/overhaul/design.md 8.4 and 8.8). */
    public final Map<String, GrievanceRuleDef> grievanceRules;
    /** Settlement and Diplomacy Overhaul (spec 10 Phase 5 part 2): leader agendas by id (docs/overhaul/design.md 8.2 and 8.9). */
    public final Map<String, AgendaDef> agendas;
    /** Settlement and Diplomacy Overhaul (spec 10 Phase 6): minor faction templates by id (docs/overhaul/design.md 9.1). */
    public final Map<String, MinorFactionDef> minorFactions;
    /** Spec 10 Phase 6 part 4 (docs/overhaul/design.md 10.3): Coalition Crisis types by id. */
    public final Map<String, CrisisDef> crises;
    /** Spec 10 Phase 7 part 2 (docs/overhaul/design.md 12.1): capture choices by id. */
    public final Map<String, CaptureOptionDef> captureOptions;
    public final List<String> problems;

    private Content(final Builder b)
    {
        cultures = Collections.unmodifiableMap(b.cultures);
        governments = Collections.unmodifiableMap(b.governments);
        personalities = Collections.unmodifiableMap(b.personalities);
        treaties = Collections.unmodifiableMap(b.treaties);
        events = Collections.unmodifiableMap(b.events);
        projects = Collections.unmodifiableMap(b.projects);
        tradeGoods = Collections.unmodifiableMap(b.tradeGoods);
        nameLists = Collections.unmodifiableMap(b.nameLists);
        buildings = Collections.unmodifiableMap(b.buildings);
        templates = Collections.unmodifiableMap(b.templates);
        encounters = Collections.unmodifiableMap(b.encounters);
        govTraits = Collections.unmodifiableMap(b.govTraits);
        leaderTraits = Collections.unmodifiableMap(b.leaderTraits);
        final Map<String, ClimateDef> sorted = new LinkedHashMap<>();
        b.climates.values().stream().sorted(java.util.Comparator.comparingInt((ClimateDef c) -> c.priority).thenComparing(c -> c.id))
            .forEach(c -> sorted.put(c.id, c));
        climates = Collections.unmodifiableMap(sorted);
        roles = Collections.unmodifiableMap(b.roles);
        goals = Collections.unmodifiableMap(b.goals);
        goalInteractions = Collections.unmodifiableMap(b.goalInteractions);
        policies = Collections.unmodifiableMap(b.policies);
        leaderLines = Collections.unmodifiableMap(b.leaderLines);
        casusBelli = Collections.unmodifiableMap(b.casusBelli);
        warGoals = Collections.unmodifiableMap(b.warGoals);
        peaceTerms = Collections.unmodifiableMap(b.peaceTerms);
        govEvents = Collections.unmodifiableMap(b.govEvents);
        terrainCosts = Collections.unmodifiableMap(b.terrainCosts);
        expansionDrives = Collections.unmodifiableMap(b.expansionDrives);
        bopWeightSets = Collections.unmodifiableMap(b.bopWeights);
        threatSets = Collections.unmodifiableMap(b.threatSets);
        traitModifiers = Collections.unmodifiableMap(b.traitModifiers);
        strategyWeights = Collections.unmodifiableMap(b.strategyWeights);
        outpostRuleSets = Collections.unmodifiableMap(b.outpostRules);
        outpostBuildings = Collections.unmodifiableMap(b.outpostBuildings);
        traditions = Collections.unmodifiableMap(b.traditions);
        wallStyles = Collections.unmodifiableMap(b.wallStyles);
        outpostForms = Collections.unmodifiableMap(b.outpostForms);
        customs = Collections.unmodifiableMap(b.customs);
        coreBuildings = Collections.unmodifiableMap(b.coreBuildings);
        coreUnlocks = Collections.unmodifiableMap(b.coreUnlocks);
        exchangeModes = Collections.unmodifiableMap(b.exchangeModes);
        valuations = Collections.unmodifiableMap(b.valuations);
        priceRules = Collections.unmodifiableMap(b.priceRules);
        regionGen = Collections.unmodifiableMap(b.regionGen);
        settlementTiers = Collections.unmodifiableMap(b.settlementTiers);
        governorOffices = Collections.unmodifiableMap(b.governorOffices);
        decrees = Collections.unmodifiableMap(b.decrees);
        grievanceRules = Collections.unmodifiableMap(b.grievanceRules);
        agendas = Collections.unmodifiableMap(b.agendas);
        minorFactions = Collections.unmodifiableMap(b.minorFactions);
        crises = Collections.unmodifiableMap(b.crises);
        captureOptions = Collections.unmodifiableMap(b.captureOptions);
        problems = List.copyOf(b.problems);
    }

    /** The Balance of Power weights in use: the file {@code default}, else the shipped defaults. */
    public BopWeightsDef bopWeights()
    {
        final BopWeightsDef d = bopWeightSets.get("default");
        return d != null ? d : DEFAULT_BOP;
    }

    private static final BopWeightsDef DEFAULT_BOP = BopWeightsDef.defaults();

    /** The threat coefficients in use: the file {@code default}, else the shipped defaults. */
    public ThreatDef threat()
    {
        final ThreatDef d = threatSets.get("default");
        return d != null ? d : DEFAULT_THREAT;
    }

    private static final ThreatDef DEFAULT_THREAT = ThreatDef.defaults();

    /** The outpost balance numbers in use: the file {@code default}, else the shipped defaults. */
    public OutpostRulesDef outpostRules()
    {
        final OutpostRulesDef d = outpostRuleSets.get("default");
        return d != null ? d : DEFAULT_OUTPOST_RULES;
    }

    private static final OutpostRulesDef DEFAULT_OUTPOST_RULES = OutpostRulesDef.defaults();

    /** The huts an outpost of this government may hold: its own file, else {@code default}, else the design 5.4 list. */
    public OutpostBuildingsDef outpostBuildings(final String government)
    {
        OutpostBuildingsDef d = government == null ? null : outpostBuildings.get(government);
        if (d == null)
        {
            d = outpostBuildings.get("default");
        }
        return d != null ? d : DEFAULT_OUTPOST_BUILDINGS;
    }

    private static final OutpostBuildingsDef DEFAULT_OUTPOST_BUILDINGS = OutpostBuildingsDef.defaults();

    /**
     * The outpost form of a government (design 12.1): its own file, else the generic game form (no bonus, no building,
     * outposts allowed: D-O22). Never null.
     */
    public OutpostFormDef outpostForm(final String government)
    {
        final OutpostFormDef d = government == null ? null : outpostForms.get(government);
        return d != null ? d : GENERIC_FORM;
    }

    private static final OutpostFormDef GENERIC_FORM = OutpostFormDef.generic(null);

    /**
     * The wall style of an outpost (design 12.2, D-O13): a style keyed by its government, else one keyed by its culture,
     * else {@code generic}, else null (no style loaded). Ties go to the lowest id.
     */
    public WallStyleDef wallStyle(final String culture, final String government)
    {
        // Phase 5b (D-O13): a government's form may name its own style.
        final OutpostFormDef form = government == null ? null : outpostForms.get(government);
        if (form != null && form.wallStyle != null && wallStyles.containsKey(form.wallStyle))
        {
            return wallStyles.get(form.wallStyle);
        }
        WallStyleDef byCulture = null;
        for (final WallStyleDef d : new java.util.TreeMap<>(wallStyles).values())
        {
            if (government != null && government.equals(d.government))
            {
                return d;
            }
            if (byCulture == null && culture != null && culture.equals(d.culture))
            {
                byCulture = d;
            }
        }
        if (byCulture != null)
        {
            return byCulture;
        }
        final WallStyleDef g = wallStyles.get(WallStyleDef.GENERIC);
        if (g != null)
        {
            return g;
        }
        for (final WallStyleDef d : new java.util.TreeMap<>(wallStyles).values())
        {
            if (d.generic)
            {
                return d;
            }
        }
        return null;
    }

    public static Content empty()
    {
        return new Builder().build();
    }

    public static final class Builder
    {
        final Map<String, CultureDef> cultures = new LinkedHashMap<>();
        final Map<String, GovernmentDef> governments = new LinkedHashMap<>();
        final Map<String, PersonalityDef> personalities = new LinkedHashMap<>();
        final Map<String, TreatyDef> treaties = new LinkedHashMap<>();
        final Map<String, EventDef> events = new LinkedHashMap<>();
        final Map<String, ProjectDef> projects = new LinkedHashMap<>();
        final Map<String, TradeGoodDef> tradeGoods = new LinkedHashMap<>();
        final Map<String, NameList> nameLists = new LinkedHashMap<>();
        final Map<String, BuildingProfile> buildings = new LinkedHashMap<>();
        final Map<String, SettlementTemplate> templates = new LinkedHashMap<>();
        final Map<String, EncounterDef> encounters = new LinkedHashMap<>();
        final Map<String, GovTraitDef> govTraits = new LinkedHashMap<>();
        final Map<String, LeaderTraitDef> leaderTraits = new LinkedHashMap<>();
        final Map<String, ClimateDef> climates = new LinkedHashMap<>();
        final Map<String, SettlementRoleDef> roles = new LinkedHashMap<>();
        final Map<String, GoalDef> goals = new LinkedHashMap<>();
        final Map<String, GoalInteractionDef> goalInteractions = new LinkedHashMap<>();
        final Map<String, PolicyDef> policies = new LinkedHashMap<>();
        final Map<String, LeaderLineSet> leaderLines = new LinkedHashMap<>();
        final Map<String, CasusBelliDef> casusBelli = new LinkedHashMap<>();
        final Map<String, WarGoalDef> warGoals = new LinkedHashMap<>();
        final Map<String, PeaceTermDef> peaceTerms = new LinkedHashMap<>();
        final Map<String, GovEventDef> govEvents = new LinkedHashMap<>();
        final Map<String, TerrainCostDef> terrainCosts = new LinkedHashMap<>();
        final Map<String, ExpansionDriveDef> expansionDrives = new LinkedHashMap<>();
        final Map<String, BopWeightsDef> bopWeights = new LinkedHashMap<>();
        final Map<String, ThreatDef> threatSets = new LinkedHashMap<>();
        final Map<String, TraitModifierDef> traitModifiers = new LinkedHashMap<>();
        final Map<String, StrategyWeightsDef> strategyWeights = new LinkedHashMap<>();
        final Map<String, OutpostRulesDef> outpostRules = new LinkedHashMap<>();
        final Map<String, OutpostBuildingsDef> outpostBuildings = new LinkedHashMap<>();
        final Map<String, TraditionDef> traditions = new LinkedHashMap<>();
        final Map<String, WallStyleDef> wallStyles = new LinkedHashMap<>();
        final Map<String, OutpostFormDef> outpostForms = new LinkedHashMap<>();
        final Map<String, CustomDef> customs = new LinkedHashMap<>();
        final Map<String, CoreBuildingDef> coreBuildings = new LinkedHashMap<>();
        final Map<String, CoreUnlockDef> coreUnlocks = new LinkedHashMap<>();
        final Map<String, ExchangeModeDef> exchangeModes = new LinkedHashMap<>();
        final Map<String, ValuationDef> valuations = new java.util.TreeMap<>();
        final Map<String, PriceRulesDef> priceRules = new LinkedHashMap<>();
        final Map<String, RegionGenDef> regionGen = new java.util.TreeMap<>();
        final Map<String, SettlementTierDef> settlementTiers = new java.util.TreeMap<>();
        final Map<String, GovernorOfficeDef> governorOffices = new java.util.TreeMap<>();
        final Map<String, DecreeDef> decrees = new java.util.TreeMap<>();
        final Map<String, GrievanceRuleDef> grievanceRules = new java.util.TreeMap<>();
        final Map<String, AgendaDef> agendas = new java.util.TreeMap<>();
        final Map<String, MinorFactionDef> minorFactions = new java.util.TreeMap<>();
        final Map<String, CrisisDef> crises = new java.util.TreeMap<>();
        final Map<String, CaptureOptionDef> captureOptions = new java.util.TreeMap<>();
        final List<String> problems = new ArrayList<>();

        /**
         * Adds one file. {@code folder} is one of {@link #FOLDERS}; {@code id} the file name without extension.
         * A file that does not parse is recorded in {@link #problems} and skipped, never fatal.
         */
        public Builder add(final String folder, final String id, final JsonElement json)
        {
            try
            {
                switch (folder)
                {
                    case "cultures" -> put(cultures, id, GSON.fromJson(json, CultureDef.class), d -> d.id = id);
                    case "governments" -> put(governments, id, GSON.fromJson(json, GovernmentDef.class), d -> d.id = id);
                    case "personalities" -> put(personalities, id, GSON.fromJson(json, PersonalityDef.class), d -> d.id = id);
                    case "treaties" -> put(treaties, id, GSON.fromJson(json, TreatyDef.class), d -> d.id = id);
                    case "events" -> put(events, id, GSON.fromJson(json, EventDef.class), d -> d.id = id);
                    case "projects" -> put(projects, id, GSON.fromJson(json, ProjectDef.class), d -> d.id = id);
                    case "trade_goods" -> put(tradeGoods, id, GSON.fromJson(json, TradeGoodDef.class), d -> { });
                    case "name_lists" -> put(nameLists, id, GSON.fromJson(json, NameList.class), d -> d.id = id);
                    case "building_profiles" -> put(buildings, id, GSON.fromJson(json, BuildingProfile.class), d -> {
                        if (d.type == null)
                        {
                            d.type = id;
                        }
                        if (d.blueprint == null)
                        {
                            d.blueprint = d.type;
                        }
                    });
                    case "settlement_templates" -> put(templates, id, GSON.fromJson(json, SettlementTemplate.class), d -> {
                        if (d.tier == null)
                        {
                            d.tier = id;
                        }
                    });
                    case "encounters" -> put(encounters, id, GSON.fromJson(json, EncounterDef.class), d -> d.id = id);
                    case "government_traits" -> put(govTraits, id, GSON.fromJson(json, GovTraitDef.class), d -> d.id = id);
                    case "leader_traits" -> put(leaderTraits, id, GSON.fromJson(json, LeaderTraitDef.class), d -> {
                        d.id = id;
                        if (d.ministries == null) d.ministries = new LinkedHashMap<>();
                    });
                    case "climates" -> put(climates, id, GSON.fromJson(json, ClimateDef.class), d -> d.id = id);
                    case "settlement_roles" -> put(roles, id, GSON.fromJson(json, SettlementRoleDef.class), d -> {
                        d.id = id;
                        if (d.match == null) d.match = new LinkedHashMap<>();
                        if (d.requires == null) d.requires = new LinkedHashMap<>();
                        if (d.bonus == null) d.bonus = new LinkedHashMap<>();
                    });
                    case "goals" -> put(goals, id, GSON.fromJson(json, GoalDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "goal_interactions" -> put(goalInteractions, id, GSON.fromJson(json, GoalInteractionDef.class), d -> {
                        d.id = id;
                        if (d.target == null) d.target = "goal";
                        if (d.kind == null) d.kind = "conflict";
                    });
                    case "policies" -> put(policies, id, GSON.fromJson(json, PolicyDef.class), d -> {
                        d.id = id;
                        if (d.effects == null) d.effects = new LinkedHashMap<>();
                        if (d.goals == null) d.goals = new LinkedHashMap<>();
                        if (d.ministry == null || d.ministry.isEmpty() || d.unique()) d.ministry = PolicyDef.SOVEREIGN;
                    });
                    case "leader_lines" -> put(leaderLines, id, GSON.fromJson(json, LeaderLineSet.class), d -> {
                        d.id = id;
                        if (d.lines == null) d.lines = new ArrayList<>();
                        d.lines.removeIf(java.util.Objects::isNull);
                        for (final LeaderLineSet.Line l : d.lines)
                        {
                            if (l.institutions == null) l.institutions = new ArrayList<>();
                            if (l.basis == null) l.basis = new ArrayList<>();
                        }
                    });
                    case "casus_belli" -> put(casusBelli, id, GSON.fromJson(json, CasusBelliDef.class), d -> {
                        d.id = id;
                        if (d.goals == null) d.goals = new ArrayList<>();
                        if (d.sources == null) d.sources = new ArrayList<>();
                        d.justification = Math.max(0, Math.min(1, d.justification));
                    });
                    case "war_goals" -> put(warGoals, id, GSON.fromJson(json, WarGoalDef.class), d -> d.id = id);
                    case "peace_terms" -> put(peaceTerms, id, GSON.fromJson(json, PeaceTermDef.class), d -> {
                        d.id = id;
                        if (d.effects == null) d.effects = new LinkedHashMap<>();
                    });
                    case "government_events" -> put(govEvents, id, GSON.fromJson(json, GovEventDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "terrain_costs" -> put(terrainCosts, id, GSON.fromJson(json, TerrainCostDef.class), d -> {
                        d.id = id;
                        if (d.tags == null) d.tags = new java.util.ArrayList<>();
                        if (d.type == null) d.type = "biome";
                    });
                    case "expansion_drive" -> put(expansionDrives, id, GSON.fromJson(json, ExpansionDriveDef.class), d -> {
                        d.id = id;
                        if (d.basis == null) d.basis = new java.util.ArrayList<>();
                        if (d.tier == null) d.tier = "moderate";
                    });
                    case "bop_weights" -> put(bopWeights, id, GSON.fromJson(json, BopWeightsDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "threat_coefficients" -> put(threatSets, id, GSON.fromJson(json, ThreatDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "trait_modifiers" -> put(traitModifiers, id, GSON.fromJson(json, TraitModifierDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "strategy_weights" -> put(strategyWeights, id, GSON.fromJson(json, StrategyWeightsDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "outpost_rules" -> put(outpostRules, id, GSON.fromJson(json, OutpostRulesDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "outpost_buildings" -> put(outpostBuildings, id, GSON.fromJson(json, OutpostBuildingsDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "traditions" -> put(traditions, id, GSON.fromJson(json, TraditionDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "wall_styles" -> put(wallStyles, id, GSON.fromJson(json, WallStyleDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "outpost_forms" -> put(outpostForms, id, GSON.fromJson(json, OutpostFormDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "customs" -> put(customs, id, GSON.fromJson(json, CustomDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "core_buildings" -> put(coreBuildings, id, GSON.fromJson(json, CoreBuildingDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "core_unlocks" -> put(coreUnlocks, id, GSON.fromJson(json, CoreUnlockDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "exchange_modes" -> put(exchangeModes, id, GSON.fromJson(json, ExchangeModeDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "valuations" -> put(valuations, id, GSON.fromJson(json, ValuationDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "price_rules" -> put(priceRules, id, GSON.fromJson(json, PriceRulesDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "region_gen" -> put(regionGen, id, GSON.fromJson(json, RegionGenDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "settlement_tiers" -> put(settlementTiers, id, GSON.fromJson(json, SettlementTierDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "governor_offices" -> put(governorOffices, id, GSON.fromJson(json, GovernorOfficeDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "decrees" -> put(decrees, id, GSON.fromJson(json, DecreeDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "grievance_rules" -> put(grievanceRules, id, GSON.fromJson(json, GrievanceRuleDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "agendas" -> put(agendas, id, GSON.fromJson(json, AgendaDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "minor_factions" -> put(minorFactions, id, GSON.fromJson(json, MinorFactionDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "crises" -> put(crises, id, GSON.fromJson(json, CrisisDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    case "capture_options" -> put(captureOptions, id, GSON.fromJson(json, CaptureOptionDef.class), d -> {
                        d.id = id;
                        d.repair();
                    });
                    default -> problems.add("unknown folder " + folder + " for " + id);
                }
            }
            catch (final JsonParseException | IllegalStateException | ClassCastException e)
            {
                problems.add(folder + "/" + id + ": " + e.getMessage());
            }
            return this;
        }

        private <T> void put(final Map<String, T> map, final String id, final T value, final Consumer<T> fix)
        {
            if (value == null)
            {
                problems.add("empty file " + id);
                return;
            }
            fix.accept(value);
            map.put(id, value);
        }

        public Content build()
        {
            crossCheck();
            return new Content(this);
        }

        /**
         * Government v2: fills null collections a datapack left out, drops unknown climates, governments and traits
         * from the weight maps, and drops leader-trait exclusions that point nowhere.
         */
        /**
         * Leader lines (spec 00 Rule 1): a set belongs to a known government or leader trait; a line needs an id and a
         * context; a government line naming an institution must find it in that government's data, with the basis
         * section that institution cites. Lines that fail are dropped and recorded in {@link #problems}.
         */
        private void leaderLineChecks()
        {
            leaderLines.values().removeIf(set -> {
                final GovernmentDef g = set.government == null ? null : governments.get(set.government);
                final boolean bad = g == null && (set.trait == null || !leaderTraits.containsKey(set.trait));
                if (bad)
                {
                    problems.add("leader lines " + set.id + ": unknown government or trait");
                    return true;
                }
                set.lines.removeIf(l -> {
                    if (l.id == null || l.context == null)
                    {
                        problems.add("leader lines " + set.id + ": a line without id or context");
                        return true;
                    }
                    for (final String inst : l.institutions)
                    {
                        final GovernmentDef.Institution found = g == null ? null
                            : g.institutions.stream().filter(i -> inst.equals(i.id)).findFirst().orElse(null);
                        if (found == null || !l.basis.contains("basis-" + g.id + " " + found.source))
                        {
                            problems.add("leader lines " + set.id + "/" + l.id + ": institution " + inst + " not in its government or basis wrong");
                            return true;
                        }
                    }
                    return false;
                });
                return false;
            });
        }

        /**
         * Government Phase 4: a war goal's term must exist (else the goal is dropped); a casus belli keeps only goals
         * that exist. Problems are recorded, never fatal.
         */
        private void warChecks()
        {
            warGoals.values().removeIf(g -> {
                final boolean bad = g.term == null || !peaceTerms.containsKey(g.term);
                if (bad)
                {
                    problems.add("war goal " + g.id + ": unknown peace term " + g.term);
                }
                return bad;
            });
            for (final CasusBelliDef c : casusBelli.values())
            {
                c.goals.removeIf(g -> {
                    final boolean bad = !warGoals.containsKey(g);
                    if (bad)
                    {
                        problems.add("casus belli " + c.id + ": unknown war goal " + g);
                    }
                    return bad;
                });
            }
        }

        /**
         * Government Phase 6 (design section 22): an event needs choices and a default that is one of them and open to
         * players; governments, policies and repealed policies must exist (unknown ones are dropped, an event left
         * with no government it named is dropped). Problems are recorded, never fatal.
         */
        private void govEventChecks()
        {
            govEvents.values().removeIf(e -> {
                final GovEventDef.Choice def = e.choice(e.defaultChoice);
                if (def == null || def.aiOnly || !GovEventDef.TRIGGERS.contains(e.trigger))
                {
                    problems.add("government event " + e.id + ": default choice " + e.defaultChoice + " missing or AI-only, or unknown trigger " + e.trigger);
                    return true;
                }
                final boolean named = !e.governments.isEmpty();
                e.governments.removeIf(g -> {
                    final boolean bad = !governments.containsKey(g);
                    if (bad)
                    {
                        problems.add("government event " + e.id + ": unknown government " + g);
                    }
                    return bad;
                });
                if (named && e.governments.isEmpty())
                {
                    return true;
                }
                e.policies.removeIf(p -> !policies.containsKey(p));
                if (!e.requires.isEmpty())
                {
                    e.requires.removeIf(p -> !policies.containsKey(p));
                    if (e.requires.isEmpty())
                    {
                        problems.add("government event " + e.id + ": none of its required policies exists");
                        return true;
                    }
                }
                for (final GovEventDef.Choice c : e.choices)
                {
                    c.effects.removeIf(x -> {
                        final boolean bad = "repeal".equals(x.type) && (x.policy == null || !policies.containsKey(x.policy));
                        if (bad)
                        {
                            problems.add("government event " + e.id + "/" + c.id + ": repeals unknown policy " + x.policy);
                        }
                        return bad;
                    });
                }
                return false;
            });
        }

        private void governmentChecks()
        {
            for (final GovernmentDef g : governments.values())
            {
                if (g.allowedTreaties == null) g.allowedTreaties = new ArrayList<>();
                if (g.climates == null) g.climates = new LinkedHashMap<>();
                if (g.stylePacks == null) g.stylePacks = new ArrayList<>();
                if (g.forcedStylePacks == null) g.forcedStylePacks = new ArrayList<>();
                if (g.nameForms == null) g.nameForms = new ArrayList<>();
                if (g.stats == null) g.stats = new LinkedHashMap<>();
                if (g.personalityNudge == null) g.personalityNudge = new LinkedHashMap<>();
                if (g.institutions == null) g.institutions = new ArrayList<>();
                g.institutions.removeIf(java.util.Objects::isNull);
                for (final GovernmentDef.Institution i : g.institutions)
                {
                    // Phase 7 part 3b (design 26): an unknown status is shown as none rather than trusted.
                    if (i.status != null && !GovernmentDef.Institution.STATUSES.contains(i.status)) i.status = null;
                    if ("waits".equals(i.status) && (i.module == null || !i.module.matches("0[3-8]"))) i.status = "planned";
                }
                if (!climates.isEmpty())
                {
                    g.climates.keySet().removeIf(c -> {
                        final boolean bad = !climates.containsKey(c);
                        if (bad)
                        {
                            problems.add("government " + g.id + ": unknown climate " + c);
                        }
                        return bad;
                    });
                }
            }
            for (final GovTraitDef t : govTraits.values())
            {
                if (t.benefits == null) t.benefits = new LinkedHashMap<>();
                if (t.drawbacks == null) t.drawbacks = new LinkedHashMap<>();
                if (t.governments == null) t.governments = new LinkedHashMap<>();
                if (t.climates == null) t.climates = new LinkedHashMap<>();
                t.governments.keySet().removeIf(g -> !governments.containsKey(g));
                if (t.benefits.isEmpty() || t.drawbacks.isEmpty())
                {
                    problems.add("government trait " + t.id + ": needs at least one benefit and one drawback");
                }
            }
            for (final LeaderTraitDef t : leaderTraits.values())
            {
                if (t.benefits == null) t.benefits = new LinkedHashMap<>();
                if (t.drawbacks == null) t.drawbacks = new LinkedHashMap<>();
                if (t.excludes == null) t.excludes = new ArrayList<>();
                t.excludes.removeIf(x -> !leaderTraits.containsKey(x));
                if (t.benefits.isEmpty() || t.drawbacks.isEmpty())
                {
                    problems.add("leader trait " + t.id + ": needs at least one benefit and one drawback");
                }
            }
            for (final ClimateDef c : climates.values())
            {
                if (c.tags == null) c.tags = new ArrayList<>();
            }
            for (final CultureDef c : cultures.values())
            {
                if (c.traitWeights == null) c.traitWeights = new LinkedHashMap<>();
                c.traitWeights.keySet().removeIf(t -> !govTraits.containsKey(t));
            }
        }

        /**
         * Religion (docs/religion/design.md section 2.3): a tradition's government rows name governments that exist, and
         * no government has two state religions (the first by id order wins, the other row is dropped).
         */
        private void traditionChecks()
        {
            final Map<String, String> owner = new java.util.HashMap<>();
            for (final TraditionDef t : new java.util.TreeMap<>(traditions).values())
            {
                t.governments.keySet().removeIf(g -> {
                    final boolean bad = !governments.containsKey(g) || owner.containsKey(g);
                    if (bad)
                    {
                        problems.add("tradition " + t.id + ": unknown government or a second state religion for " + g);
                    }
                    else
                    {
                        owner.put(g, t.id);
                    }
                    return bad;
                });
                t.compatibility.keySet().removeIf(o -> !traditions.containsKey(o));
            }
            // Religion Phase 2b (Rule 9): a custom of an unknown tradition, or without a benefit and a cost, is dropped.
            customs.values().removeIf(c -> {
                final boolean bad = c.tradition == null || !traditions.containsKey(c.tradition) || c.benefits.isEmpty() || c.costs.isEmpty();
                if (bad)
                {
                    problems.add("custom " + c.id + ": unknown tradition or no benefit and cost (Rule 9)");
                }
                return bad;
            });
        }

        /** Drops definitions that point at things that do not exist, so the simulation never meets a dangling id. */
        private void crossCheck()
        {
            cultures.values().removeIf(c -> {
                final boolean bad = c.names == null || !nameLists.containsKey(c.names);
                if (bad)
                {
                    problems.add("culture " + c.id + ": unknown name list " + c.names);
                }
                return bad;
            });
            for (final CultureDef c : cultures.values())
            {
                c.governments.keySet().removeIf(g -> {
                    final boolean bad = !governments.containsKey(g);
                    if (bad)
                    {
                        problems.add("culture " + c.id + ": unknown government " + g);
                    }
                    return bad;
                });
                c.personalities.keySet().removeIf(p -> {
                    final boolean bad = !personalities.containsKey(p);
                    if (bad)
                    {
                        problems.add("culture " + c.id + ": unknown personality " + p);
                    }
                    return bad;
                });
            }
            governmentChecks();
            goalInteractions.values().removeIf(d -> {
                final boolean bad = d.a == null || !goals.containsKey(d.a) || ("goal".equals(d.target) && (d.b == null || !goals.containsKey(d.b)));
                if (bad)
                {
                    problems.add("goal interaction " + d.id + ": unknown goal " + d.a + " or " + d.b);
                }
                return bad;
            });
            leaderLineChecks();
            warChecks();
            govEventChecks();
            traditionChecks();
            policies.values().removeIf(d -> {
                final boolean bad = d.unique() && !governments.containsKey(d.government);
                if (bad)
                {
                    problems.add("policy " + d.id + ": unknown government " + d.government);
                }
                return bad;
            });
            for (final TreatyDef t : treaties.values())
            {
                for (final String req : t.requiresTreaties)
                {
                    if (!treaties.containsKey(req))
                    {
                        problems.add("treaty " + t.id + ": unknown required treaty " + req);
                    }
                }
            }
            for (final SettlementTemplate tpl : templates.values())
            {
                tpl.buildings.removeIf(e -> {
                    final boolean bad = !buildings.containsKey(e.type);
                    if (bad)
                    {
                        problems.add("template " + tpl.tier + ": unknown building " + e.type);
                    }
                    return bad;
                });
            }
            for (final EventDef e : events.values())
            {
                if (e.choices.isEmpty() || e.choices.stream().noneMatch(c -> c.id.equals(e.defaultChoice)))
                {
                    problems.add("event " + e.id + ": default choice " + e.defaultChoice + " is not one of its choices");
                }
            }
        }
    }
}
