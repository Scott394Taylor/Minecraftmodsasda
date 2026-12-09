package com.aexm.colonynations.overhaul.config;

import com.aexm.colonynations.overhaul.region.RegionParams;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * World settings of the Settlement and Diplomacy Overhaul (spec 10; docs/overhaul/design.md section 0 "Toggles" and
 * section 1.1), in their own file {@code colonynations-overhaul-server.toml} so the overhaul never edits the shared
 * Colony Nations server config (the Realm Ledger does the same, D-L15). Like every SERVER config it is read from the
 * game's {@code config/} folder unless the world has its own copy in {@code <world>/serverconfig/}. Each phase adds the
 * switches of the systems it builds; with a switch off that system leaves today's behaviour in place (Rule 8).
 */
public final class OverhaulConfig
{
    public static final String FILE = "colonynations-overhaul-server.toml";
    /**
     * GameTest servers set this to false (build.gradle): regions are then generated only for cells a test asks for, so
     * the other tests' settlements do not keep the region thread busy.
     */
    public static final String AUTO_PLAN_PROPERTY = "colonynations.overhaul.autoPlan";
    /**
     * GameTest servers set this to false (build.gradle): culture borders then run only in the dimension a test names
     * ({@code BorderService.testDimension}), so the other tests keep 03's influence model.
     */
    public static final String BORDERS_PROPERTY = "colonynations.overhaul.cultureBorders";

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.BooleanValue REGIONS;
    public static final ModConfigSpec.IntValue BUDGET_MICROS;
    public static final ModConfigSpec.IntValue PLAN_RADIUS_CELLS;
    public static final ModConfigSpec.IntValue PARCEL_CHUNKS;
    public static final ModConfigSpec.IntValue CELL_CHUNKS;
    public static final ModConfigSpec.IntValue CELL_MARGIN;
    public static final ModConfigSpec.IntValue SITE_CANDIDATES;
    public static final ModConfigSpec.IntValue MAX_REGION_CHUNKS;
    public static final ModConfigSpec.IntValue COAST_REACH;
    public static final ModConfigSpec.IntValue ISLAND_MIN_PARCELS;
    public static final ModConfigSpec.DoubleValue LEVELLED_ROUGHNESS;
    public static final ModConfigSpec.BooleanValue MAP_SYNC;
    public static final ModConfigSpec.IntValue MAP_SYNC_RADIUS;
    public static final ModConfigSpec.IntValue MAP_SYNC_BYTES;
    public static final ModConfigSpec.IntValue MAP_SYNC_BURST;
    public static final ModConfigSpec.IntValue MAP_SYNC_CHECKS;
    public static final ModConfigSpec.BooleanValue BORDERS;
    public static final ModConfigSpec.IntValue BORDER_MIGRATE_WAIT;
    public static final ModConfigSpec.BooleanValue BORDER_BUYING;
    public static final ModConfigSpec.IntValue BORDER_RING;
    public static final ModConfigSpec.IntValue BORDER_OUTPOST_RING;
    public static final ModConfigSpec.IntValue BORDER_MAX_PER_DAY;
    public static final ModConfigSpec.BooleanValue TIERS;
    public static final ModConfigSpec.BooleanValue PLAYER_SETTLEMENT_CAPS;
    public static final ModConfigSpec.BooleanValue TIER_UNDO;
    public static final ModConfigSpec.BooleanValue CAPITAL_WALLS;
    public static final ModConfigSpec.BooleanValue ALLEGIANCE;
    public static final ModConfigSpec.BooleanValue PLAYER_FREE_CITIES;
    public static final ModConfigSpec.IntValue FREE_CITY_JOIN_DAYS;
    public static final ModConfigSpec.IntValue REBELLION_DAYS;
    public static final ModConfigSpec.IntValue REBELLION_COOLDOWN;
    public static final ModConfigSpec.BooleanValue ORDER;
    public static final ModConfigSpec.BooleanValue REBEL_BANDS;
    public static final ModConfigSpec.BooleanValue ORDER_REBELLIONS;
    public static final ModConfigSpec.BooleanValue GOVERNORS;
    public static final ModConfigSpec.BooleanValue GOVERNORS_AI;
    public static final ModConfigSpec.IntValue GOVERNORS_AI_MAX;
    public static final ModConfigSpec.DoubleValue GOVERNOR_COST;
    public static final ModConfigSpec.BooleanValue DECREES;
    public static final ModConfigSpec.BooleanValue DECREES_AI;
    public static final ModConfigSpec.IntValue DECREES_AI_MAX;
    public static final ModConfigSpec.DoubleValue DECREE_INFLUENCE;
    public static final ModConfigSpec.IntValue DECREE_COOLDOWN;
    public static final ModConfigSpec.BooleanValue RELIABILITY;
    public static final ModConfigSpec.BooleanValue GRIEVANCES;
    public static final ModConfigSpec.BooleanValue FRIENDSHIP;
    public static final ModConfigSpec.IntValue EARLY_BREAK_DAYS;
    public static final ModConfigSpec.IntValue DENOUNCE_DAYS;
    public static final ModConfigSpec.BooleanValue AI_DENOUNCES;
    public static final ModConfigSpec.BooleanValue VISIBILITY;
    public static final ModConfigSpec.BooleanValue AGENDAS;
    public static final ModConfigSpec.DoubleValue DELEGATION_COST;
    public static final ModConfigSpec.DoubleValue EMBASSY_COST;
    public static final ModConfigSpec.DoubleValue GOSSIP_CHANCE;
    public static final ModConfigSpec.BooleanValue AI_EXCHANGES;
    public static final ModConfigSpec.BooleanValue PROMISES;
    public static final ModConfigSpec.IntValue PROMISE_DAYS;
    public static final ModConfigSpec.BooleanValue AI_PROMISES;
    public static final ModConfigSpec.BooleanValue DEALS;
    public static final ModConfigSpec.DoubleValue EMERALD_UTILITY;
    public static final ModConfigSpec.IntValue MAX_PAYMENT;
    public static final ModConfigSpec.BooleanValue AI_PAYMENTS;
    public static final ModConfigSpec.IntValue COUNTER_DAYS;
    public static final ModConfigSpec.BooleanValue MILITARY_ACCESS;
    public static final ModConfigSpec.BooleanValue ALLIANCE_TYPES;
    public static final ModConfigSpec.BooleanValue CLIENT_RELATIONS;
    public static final ModConfigSpec.BooleanValue WAR_COORDINATION;
    public static final ModConfigSpec.BooleanValue RECURRING_PAYMENTS;
    public static final ModConfigSpec.BooleanValue CONFEDERATION;
    public static final ModConfigSpec.ConfigValue<String> CONFEDERATION_RULE;
    public static final ModConfigSpec.DoubleValue CONFEDERATION_CHANCE;
    public static final ModConfigSpec.BooleanValue CONFEDERATION_PLAYER;
    public static final ModConfigSpec.BooleanValue WORLD_MINORS;
    public static final ModConfigSpec.BooleanValue CRISES;
    public static final ModConfigSpec.IntValue MAX_CRISES;
    public static final ModConfigSpec.BooleanValue SIEGES;
    public static final ModConfigSpec.IntValue SIEGE_LAPSE_DAYS;
    public static final ModConfigSpec.BooleanValue CAPTURE;
    public static final ModConfigSpec.ConfigValue<String> RAZE_OUTCOME;
    public static final ModConfigSpec.BooleanValue RAZE_PLAYER_COLONIES;
    public static final ModConfigSpec.BooleanValue SIEGE_PLAYER_COLONIES;
    public static final ModConfigSpec.DoubleValue SIEGE_INDEMNITY;
    public static final ModConfigSpec.IntValue CAPTURE_DECIDE_DAYS;
    public static final ModConfigSpec.IntValue MINOR_PER_REGIONS;
    public static final ModConfigSpec.BooleanValue EXPANSION;
    public static final ModConfigSpec.IntValue EXPANSION_INTERVAL;
    public static final ModConfigSpec.IntValue EXPANSION_MIN_DISTANCE;
    public static final ModConfigSpec.BooleanValue ENVOYS;
    public static final ModConfigSpec.BooleanValue AI_ENVOYS;
    public static final ModConfigSpec.BooleanValue LEVIES;
    /**
     * GameTest servers set this to false (build.gradle): Reliability, grievances, friendship and denouncement then stay off
     * for the other modules' tests; {@code DiplomacyGameTests} of the overhaul turns them on itself.
     */
    public static final String DIPLOMACY_PROPERTY = "colonynations.overhaul.diplomacyRules";

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("overhaul");
        ENABLED = b.comment("Factions module 10 (Settlement and Diplomacy Overhaul, docs/overhaul/design.md): master switch. Off: every",
                "system of the overhaul is off and Colony Nations behaves as before it (Rule 8). Saved overhaul data stays in the world.")
            .define("enabled", true);
        REGIONS = b.comment("Regions and provinces (design section 1): the land is divided into regions of about 48 chunks, grouped into",
                "provinces, generated from the world seed on a background thread without loading chunks. Off: nothing is generated and",
                "Territory 03's influence model stays in charge (D-V1).")
            .define("regions", true);
        BUDGET_MICROS = b.comment("Server-thread time the overhaul may use in one tick, in microseconds (design 13.3). Work left over waits",
                "for the next tick.")
            .defineInRange("budgetMicros", 1000, 100, 20_000);
        b.push("regionGen");
        PLAN_RADIUS_CELLS = b.comment("Region cells generated ahead of each player, in cells on each side of the player's cell (design 1.1).",
                "Cells holding a settlement are always generated.")
            .defineInRange("planRadiusCells", 2, 0, 6);
        PARCEL_CHUNKS = b.comment("Terrain is estimated once per parcel of this many chunks on a side (design 1.1). Fixed for a dimension",
                "at its first generation: a change applies only to worlds or dimensions that have no regions yet.")
            .defineInRange("parcelChunks", 2, 1, 8);
        CELL_CHUNKS = b.comment("A site cell is this many chunks on a side and holds at most one region site, so regions are about",
                "this wide. Fixed for a dimension at its first generation, as parcelChunks.")
            .defineInRange("cellChunks", 48, 16, 128);
        CELL_MARGIN = b.comment("Candidate sites stand at least this many chunks inside their cell, so neighbouring sites are at",
                "least twice this far apart.")
            .defineInRange("cellMargin", 8, 0, 32);
        SITE_CANDIDATES = b.comment("Candidate sites scored per cell; the most suitable becomes the region's site.")
            .defineInRange("siteCandidates", 6, 1, 16);
        MAX_REGION_CHUNKS = b.comment("A region grows at most this many chunks from its site (Chebyshev). Land farther than this from",
                "every site belongs to no region.")
            .defineInRange("maxRegionChunks", 40, 8, 128);
        COAST_REACH = b.comment("Sea farther than this many chunks from land belongs to no region (spec 1.1: open ocean is unowned).")
            .defineInRange("coastReach", 3, 0, 16);
        ISLAND_MIN_PARCELS = b.comment("Land reached only across water becomes its own region and province when it has at least this many",
                "parcels (16 parcels of 2 x 2 chunks = 64 chunks); smaller islets stay with the region that reached them.")
            .defineInRange("islandMinParcels", 16, 1, 1024);
        LEVELLED_ROUGHNESS = b.comment("A candidate site rougher than this (standard deviation of the surface, in blocks) scores 0, the",
                "founding limit of the AI site screen (docs/17-founding-sites.md).")
            .defineInRange("levelledRoughness", 7.0, 1.0, 64.0);
        b.pop();
        b.push("mapSync");
        MAP_SYNC = b.comment("Send region and province lines to players' clients for Xaero's World Map and Minimap and the schematic map",
                "(F6) (design 1.3). Region names are sent only for unclaimed regions the player has been near (Territory 03's explored",
                "chunks, territory.sync.exploreRadius), or for all with territory.sync.visibility = \"everything\"; owners only for",
                "factions the player may see on the territory layer.")
            .define("enabled", true);
        MAP_SYNC_RADIUS = b.comment("Map blocks of 32 x 32 chunks around the player that are sent, in each direction (6 = 3,072 blocks).",
                "Only generated regions are sent (see regionGen.planRadiusCells).")
            .defineInRange("radiusBlocks", 6, 1, 32);
        MAP_SYNC_BYTES = b.comment("Bandwidth budget per player for the region layer, in bytes per second, beside Territory 03's own",
                "(territory.sync.bytesPerSecond) (D-V22).")
            .defineInRange("bytesPerSecond", 2048, 256, 1_048_576);
        MAP_SYNC_BURST = b.comment("Bytes of the region layer a player may receive at once when joining, above the steady rate.")
            .defineInRange("burstBytes", 32768, 1024, 4_194_304);
        MAP_SYNC_CHECKS = b.comment("Most map blocks checked for changes per player per tick.")
            .defineInRange("checksPerTick", 4, 1, 64);
        b.pop();
        b.push("borders");
        BORDERS = b.comment("Culture borders (design section 2): each settlement holds the chunks it claimed and grows by culture inside",
                "the region it holds; Territory 03's influence model no longer decides owners, its map shows these borders. The first",
                "time a dimension runs with this on, every chunk a faction held under 03 is kept (design 15). Off (or regions off): 03's",
                "influence model again; the saved borders stay and are used when this is back on.")
            .define("enabled", true);
        BORDER_RING = b.comment("A new settlement first claims the square of this many chunks around its Town Hall chunk (4 = 9 x 9), or",
                "MineColonies' initialColonySize when that is larger (design 2.1).")
            .defineInRange("initialRing", 4, 1, 12);
        BORDER_OUTPOST_RING = b.comment("An outpost's border: its colony claims and the square of this many chunks around it (2 = 5 x 5).")
            .defineInRange("outpostRing", 2, 0, 8);
        BORDER_MAX_PER_DAY = b.comment("Most chunks a settlement acquires by culture in one day; culture left over carries to the next day.")
            .defineInRange("maxChunksPerDay", 24, 1, 256);
        BORDER_MIGRATE_WAIT = b.comment("The first move of a dimension to culture borders waits for the regions of every settlement and every",
                "chunk 03 gave a faction (design 15), at most this many days; after that it moves with the cells generated so far,",
                "keeping the other chunks as overflow until their cells arrive (D-V163). -1 waits for every cell.")
            .defineInRange("migrateWaitDays", 1, -1, 30);
        BORDER_BUYING = b.comment("Factions may buy a neutral chunk of their region next to a settlement's border, up to 6 chunks from its",
                "Town Hall (design 2.3): the player from the Realm Ledger's settlement page or /colonynations overhaul buy, AI factions",
                "on their own. Prices and the AI's rule are data (region_gen/culture.json).")
            .define("buying", true);
        b.pop();
        b.push("tiers");
        TIERS = b.comment("Site tiers (design 3.1 and 3.3): a settlement in a region that is not its province's capital region (a minor",
                "settlement) holds at most the hut cap of settlement_tiers/minor.json (15 counted huts, as outposts count them). Capitals",
                "and province capitals have no cap; outposts keep the outpost rules. AI towns plan no hut past the cap; a player's",
                "settlement gets MineColonies' place-huts permission switched off at the cap. Towns already over it keep every hut. Off",
                "(or regions off): no cap, and every permission Colony Nations took is given back.")
            .define("enabled", true);
        PLAYER_SETTLEMENT_CAPS = b.comment("The caps reach the player's faction too (spec 10's open decision; default true). The faction's",
                "capital (its first settlement) never has a cap; this reaches later settlements: captured, chartered or new ones. False:",
                "only AI factions are capped.")
            .define("playerSettlementCaps", true);
        TIER_UNDO = b.comment("A hut that still enters a capped player settlement above its cap (placed by the colony's owner, who can switch",
                "the permission back on, or by creative paste) is taken down one tick later and its item given back.")
            .define("undoExtraHuts", true);
        CAPITAL_WALLS = b.comment("AI capitals of either kind raise a wall once they reach Town size (design 3.4): Outposts' wall planner,",
                "styles and rating, up to level 3 around a faction capital and level 2 around a province capital (settlement_tiers/),",
                "paid from the faction's treasury and built from the town's stock while the town is simulated. Off: no new wall is",
                "raised; walls already standing keep their rating. Needs the tiers above.")
            .define("capitalWalls", true);
        b.pop();
        b.push("allegiance");
        ALLEGIANCE = b.comment("Allegiance (design 4): each settlement's loyalty to its faction, 0..100, moved once a game day (24,000 ticks",
                "of play) toward a target from nearby own and foreign towns, the capitals, happiness, guards, religion, the network and a",
                "recent capture. At 0 an AI faction's settlement leaves as a Free City (a minor faction). Off: nothing moves or rebels.")
            .define("enabled", true);
        PLAYER_FREE_CITIES = b.comment("World setting playerFreeCities (Q-V4, default false): your faction's settlements that are not your own",
                "colonies (captured or chartered ones, owned by the faction) may become Free Cities too. Your own colonies never do: at 0",
                "they rebel for a few days instead (no output).")
            .define("playerFreeCities", false);
        FREE_CITY_JOIN_DAYS = b.comment("A Free City joins the AI faction pressing hardest on it (at least 1.5 x the next and above 10) after this",
                "many game days in a row (design 4.2).")
            .defineInRange("freeCityJoinDays", 20, 1, 3650);
        REBELLION_DAYS = b.comment("Game days a rebellion of one of your own colonies lasts (design 5.2).")
            .defineInRange("rebellionDays", 3, 1, 365);
        REBELLION_COOLDOWN = b.comment("Game days before the same colony can rebel again.")
            .defineInRange("rebellionCooldown", 20, 1, 3650);
        b.pop();
        b.push("order");
        ORDER = b.comment("Public Order (design 5): each settlement's order, -100..100, moved once a game day toward a target from",
                "happiness, food, taxes, guards, a recent capture, captives and religious unrest; a province's order (per faction) is",
                "the population-weighted mean. Below 0 it lowers simulated output (x 1 + order / 200). Needs Allegiance. Off: no",
                "effect, saved values stay.")
            .define("enabled", true);
        REBEL_BANDS = b.comment("Below -50 a province may send a rebel band on a settlement (a chance a day up to 50% at -100): a",
                "MineColonies raid on a colony while a player is there and raiders cannot break blocks, else the town loses 10% of its",
                "defence and 2% of its stock.")
            .define("rebelBands", true);
        ORDER_REBELLIONS = b.comment("At -100 a province rebels, at most once in allegiance.rebellionCooldown days: the settlement with the",
                "lowest Allegiance becomes a Free City where it may, else one of your own colonies rebels (no output for a few days).")
            .define("rebellions", true);
        b.pop();
        b.push("governors");
        GOVERNORS = b.comment("Governors (design 6): a councillor governs one province (from its capital) or one settlement with a",
                "specialisation (economy, order, military, faith, growth, culture); every governor adds 10 to Allegiance there. Each",
                "costs dailyCost emeralds a day and its council seat counts as vacant (0.5) while it governs. Needs Allegiance. Off:",
                "no effect, no cost; appointments stay saved.")
            .define("enabled", true);
        GOVERNORS_AI = b.comment("AI factions appoint governors on their council day (every 10 game days): the most skilled free",
                "councillor (not the council's focus) to the held province with the worst order, with a specialisation its",
                "government's documented office supports.")
            .define("aiAppoints", true);
        GOVERNORS_AI_MAX = b.comment("Most governors one AI faction keeps at a time (each one empties a council seat).")
            .defineInRange("aiMax", 2, 0, 5);
        GOVERNOR_COST = b.comment("Emeralds a governor costs a day (an AI faction's treasury; your faction's dues). Only while the",
                "Emerald Economy is on.")
            .defineInRange("dailyCost", 1.0, 0.0, 100.0);
        b.pop();
        b.push("decrees");
        DECREES = b.comment("Provincial Decrees (design 7): a faction that owns every region of a province issues decrees there, 1 +",
                "Authority / 34 at a time, each with an upkeep and a drawback (shared ones, and your government's own).",
                "Needs Allegiance. Off: no decree acts or costs; those in force stay saved.")
            .define("enabled", true);
        DECREES_AI = b.comment("AI factions issue decrees on their council day (every 10 game days), at most one a council day.")
            .define("aiIssues", true);
        DECREES_AI_MAX = b.comment("Most decrees one AI faction keeps in force at a time, over all its provinces.")
            .defineInRange("aiMax", 2, 0, 20);
        DECREE_INFLUENCE = b.comment("Influence it costs to issue a decree.")
            .defineInRange("issueInfluence", 10.0, 0.0, 100.0);
        DECREE_COOLDOWN = b.comment("Days before a revoked decree may be issued again in the same province.")
            .defineInRange("cooldownDays", 10, 0, 365);
        b.pop();
        b.push("diplomacy");
        RELIABILITY = b.comment("Reliability (design 8.3): a rating per faction, 0 to 100 (Oath-breaker, Doubtful, Fair, Steadfast,",
                "Honourable). Breaking treaties (early ones more), war soon after a peace, surprise wars and threats lower it; treaties",
                "kept raise it; it recovers by 0.15 a day up to 60. Every AI faction's deals weigh 0.3 x (R - 50); no AI faction signs an",
                "alliance or defensive pact with an Oath-breaker. Off: no effect; ratings stay saved. Does not need regions.")
            .define("reliability", true);
        GRIEVANCES = b.comment("Grievances (design 8.4): what a victim holds against a transgressor (denouncement 20, war 30, surprise",
                "war 60, broken treaty 30, occupied capital 40, forced conversion 20, ...), 2% less each day. Other factions think less",
                "of the transgressor (at most -30); at 60 the victim holds the casus belli 'grievances' and declares at no Reliability",
                "cost; AI deals weigh 0.3 x the grievance. Off: no effect; scores stay saved.")
            .define("grievances", true);
        FRIENDSHIP = b.comment("Declared friendship and denouncement (design 8.5): a 30-day friendship treaty from Friendly standing;",
                "friends cannot denounce or declare war on each other, and an alliance or defensive pact needs a friendship running",
                "or held in the last 30 days. A denouncement runs denounceDays, ends open borders, and after 10 days gives the casus",
                "belli 'formal war'. Off: the friendship is not offered and nobody denounces.")
            .define("friendship", true);
        EARLY_BREAK_DAYS = b.comment("A treaty broken within this many days of its signing is broken early (Reliability -25 instead of",
                "-15, grievance x 1.5).")
            .defineInRange("earlyBreakDays", 20, 0, 365);
        DENOUNCE_DAYS = b.comment("Days a denouncement runs (at least 11, so its formal-war casus belli can start).")
            .defineInRange("denounceDays", 30, 11, 365);
        AI_DENOUNCES = b.comment("AI factions denounce: one holding a grievance of 40 or more (at most every 60 days per faction), and",
                "one about to go to war without a casus belli, which then waits 10 days so its war is no surprise.")
            .define("aiDenounces", true);
        VISIBILITY = b.comment("Visibility (design 8.1, 8.9): per pair of factions none, contact (met), delegation, embassy (each capital",
                "has an Envoy Hall) or shared (an alliance, defensive pact or vassal treaty). It sets Balance of Power's intelligence band",
                "(contact 40%, delegation 20%, embassy 15%, shared 5%; treaties and spies can still raise it), what the leader page",
                "shows, and whether a hidden agenda is known. A denouncement or a war sends delegations and embassies home.",
                "Off: Balance of Power's own rule (met = 20%) and the page shows everything; exchanges stay saved.")
            .define("visibility", true);
        AGENDAS = b.comment("Leader agendas (design 8.2, 8.9): each AI leader has a public agenda (from its faction's goal) and a hidden",
                "one (drawn by its traits). A leader likes or dislikes a faction by what it does (0.5 a day, at most 15 per agenda),",
                "shown as opinion modifiers. Off: the agenda modifiers are taken away.")
            .define("agendas", true);
        DELEGATION_COST = b.comment("Emeralds a delegation costs the faction that asks (a player's faction: a due on its Treasury page).")
            .defineInRange("delegationCost", 5.0, 0.0, 10000.0);
        EMBASSY_COST = b.comment("Emeralds an embassy costs the faction that asks (a player's faction: a due on its Treasury page).")
            .defineInRange("embassyCost", 15.0, 0.0, 10000.0);
        GOSSIP_CHANCE = b.comment("Daily chance a faction that knows a leader's hidden agenda tells each of its allies.")
            .defineInRange("gossipChance", 0.05, 0.0, 1.0);
        AI_EXCHANGES = b.comment("AI factions exchange delegations and embassies among themselves (one exchange every 10 days at most).",
                "A player's faction is never asked: the player asks on the leader page.")
            .define("aiExchanges", true);
        PROMISES = b.comment("Promises (design 8.6, 8.10): a faction may ask another to stop settling near its border, to stop sending",
                "missionaries, or to give up an outpost near its border. Refusing gives the asker a grievance (10); breaking a promise",
                "gives it a grievance (25) and the casus belli \"Broken promise\" and costs the promiser 10 Reliability. AI factions",
                "keep their promises. Off: nothing is asked, checked or kept; promises stay saved.")
            .define("promises", true);
        PROMISE_DAYS = b.comment("Days a border or missionary promise runs (an outpost promise is due in 20 days).")
            .defineInRange("promiseDays", 60, 10, 365);
        AI_PROMISES = b.comment("AI factions ask for promises (one request every 10 days at most, one per pair in 30 days). A player's",
                "faction answers on the leader page within 5 days; no answer is a refusal.")
            .define("aiPromises", true);
        DEALS = b.comment("The deal screen (design 8.7, 8.11): an AI faction's willingness W = 50 + 2.5 x U' on the Realm Ledger's deal page,",
                "emerald payments in any deal, and counter-offers instead of a flat refusal when the AI would sign for emeralds.",
                "Off: 01's proposals are answered as before (no payment, no counter-offer).")
            .define("deals", true);
        EMERALD_UTILITY = b.comment("Utility one emerald adds to a deal (v). 0.25 = V_relation's weight per opinion point, about what one",
                "emerald of 01's gift is worth at the margin (design 8.11).")
            .defineInRange("emeraldUtility", 0.25, 0.0, 10.0);
        MAX_PAYMENT = b.comment("Largest payment, in emeralds, a deal may carry or a counter-offer may ask for. A player's faction owes it",
                "as a due on its Treasury page (only while the Emerald Economy is on); an AI pays from its treasury.")
            .defineInRange("maxPayment", 100, 0, 100000);
        AI_PAYMENTS = b.comment("A refused AI proposer pays the other AI faction's counter-offer when it costs at most half its own gain and",
                "a quarter of its funds.")
            .define("aiPayments", true);
        COUNTER_DAYS = b.comment("Days a counter-offer holds (it is judged again when accepted).")
            .defineInRange("counterDays", 10, 1, 60);
        MILITARY_ACCESS = b.comment("Military Access (design 8.7, 8.12): a treaty separate from Open Borders. The two sides' guards and armies",
                "may cross and resupply: outposts may be founded on the other's land, and an AI's war reach counts the other's towns.",
                "A Military Alliance grants it too. Off: the treaty is not offered; running ones stay until they end.")
            .define("militaryAccess", true);
        ALLIANCE_TYPES = b.comment("Alliance types (design 8.7, 8.12): a Military Alliance is economic, research, religious or military and",
                "rises from level 1 to 2 after 30 days and to 3 after 90. Per level: trade prices -5 % between the two; knowledge",
                "bonus +10 %; devotion +2 a day; each ally's share of a war +5 % on the same side. Off: no bonus; types stay saved.")
            .define("allianceTypes", true);
        CLIENT_RELATIONS = b.comment("Client states (design 8.13): the client of a vassal treaty takes half of its master's opinion of every",
                "faction both have met, as one opinion modifier. Off: the modifiers are removed.")
            .define("clientRelations", true);
        WAR_COORDINATION = b.comment("War Coordination (design 8.13): a side of a war asks the allies on its side for help against one enemy",
                "town; AI allies accept at opinion 0 or more and Reliability Fair or better, and add their full strength (not half)",
                "to that side's next engagement; an AI attacker's siege goes for the named town. AI sides ask when behind.")
            .define("warCoordination", true);
        RECURRING_PAYMENTS = b.comment("Recurring payments (design 8.13): a deal may carry 5 payments, one every 10 days, valued by the AI at",
                "0.8 of their total; they end with the treaty. Needs the deal rules' payments.")
            .define("recurringPayments", true);
        CONFEDERATION = b.comment("Confederation (design 8.14): two AI factions, long allies or lord and vassal, at peace and Friendly, the",
                "smaller at most half the larger, merge for good; the larger rules. See confederationPlayer for a player's faction.")
            .define("confederation", true);
        CONFEDERATION_RULE = b.comment("Who may confederate: \"culture\" (same culture group, spec 10's default) or \"government\" (same",
                "government type, its alternative).")
            .define("confederationRule", "culture");
        CONFEDERATION_CHANCE = b.comment("Chance that a pair of AI factions that may confederate does so, checked every 30 days.")
            .defineInRange("confederationChance", 0.25, 0.0, 1.0);
        CONFEDERATION_PLAYER = b.comment("A player's faction may absorb a smaller allied AI faction from the leader page (design 8.15, Scott's",
                "answer to Q-V8); its towns become the player's colonies. The AI never absorbs a player's faction.")
            .define("confederationPlayer", true);
        b.pop();
        b.push("expansion");
        EXPANSION = b.comment("AI factions settle neutral regions bordering their own (design 1.7, D-V164, Scott's choice of 2026-12-09):",
                "every intervalDays each AI faction under its settlement cap plans a town at the site of its best neutral neighbour",
                "region, through the site watcher's usual checks. Needs regions; works while a player is online, like all site planning.")
            .define("enabled", true);
        EXPANSION_INTERVAL = b.comment("Days between one AI faction's expansion attempts (staggered by faction).")
            .defineInRange("intervalDays", 10, 1, 200);
        EXPANSION_MIN_DISTANCE = b.comment("Least distance in blocks from an expansion town to any other settlement. Regions already keep one",
                "settlement per region, so this is lower than the planner's minSettlementDistance (neighbouring sites can be 256 blocks apart).")
            .defineInRange("minDistance", 200, 64, 10000);
        b.pop();
        b.push("minors");
        WORLD_MINORS = b.comment("Minor factions placed at world generation (design 9.5): about one region in minorPerRegions whose site is not",
                "a province capital gets a small independent town (Free Town, Clan, Holy Lordship, Polis or Merchant Republic). Needs regions.",
                "Off: only Free Cities (Allegiance collapse) make minor factions.")
            .define("worldMinors", true);
        MINOR_PER_REGIONS = b.comment("One region in this many (chosen from the world seed) holds a minor faction's town.")
            .defineInRange("minorPerRegions", 6, 2, 50);
        ENVOYS = b.comment("Envoys (design 9.6): every 10 days each faction gains floor(Influence / 25) envoy tokens (0..4, at most 8 unplaced)",
                "to place with minor factions; the faction with the most envoys there, and at least 3, is its suzerain.")
            .define("envoys", true);
        AI_ENVOYS = b.comment("AI factions place their envoy tokens (nearest minor factions first, more near their rivals).")
            .define("aiEnvoys", true);
        LEVIES = b.comment("A suzerain may levy up to 4 of its minor faction's guards for 10 days at 8 emeralds each, once per 30 days;",
                "they fight in its next engagement.")
            .define("levies", true);
        b.pop();
        b.push("crises");
        CRISES = b.comment("Coalition Crises (design 10.1): a captured capital, a razed settlement, a taken holy city or a runaway power",
                "starts a crisis; AI factions join the coalition by threat, grievance, opinion and agenda, and join its wars.",
                "Winners gain influence, opinion and reliability; losers take a grievance.")
            .define("enabled", true);
        MAX_CRISES = b.comment("At most this many crises run at once.")
            .defineInRange("maxCrises", 2, 1, 10);
        b.pop();
        b.push("sieges");
        SIEGES = b.comment("Sieges between AI factions (design 11): a siege camp builds works (2 days, 4 against a walled town) before",
                "an assault, and the town surrenders when its timer (food and guards, doubled by an unblockaded harbour) runs out.",
                "Off: every siege engagement assaults at once, as before.")
            .define("enabled", true);
        SIEGE_LAPSE_DAYS = b.comment("A camp is lifted when no engagement went for the town for the war's engagement interval plus this many days.")
            .defineInRange("lapseDays", 3, 1, 30);
        SIEGE_PLAYER_COLONIES = b.comment("AI factions ahead in a war with a player's faction camp around his colony (design 11.4): no assault and no",
                "block damage; when the timer runs out the colony pays the surrender term and counts as occupied until the peace.")
            .define("playerColonies", true);
        SIEGE_INDEMNITY = b.comment("The surrender term: this share of the player's faction's last 30 days' income, owed to the besieger.")
            .defineInRange("indemnity", 0.2, 0.0, 1.0);
        b.pop();
        b.push("capture");
        CAPTURE = b.comment("Capture choices (design 12): an AI faction that takes a town in a siege occupies, loots, sacks or razes it",
                "(data capture_options/). Off: every taken town is occupied, as before.")
            .define("enabled", true);
        RAZE_OUTCOME = b.comment("What razing does to the town's people: \"casualties\" (they die, the default) or \"refugees\" (they flee to",
                "towns within 128 chunks of factions not at war with the owner, at most a quarter of each town's own people).")
            .define("razeOutcome", "casualties");
        RAZE_PLAYER_COLONIES = b.comment("May a player's colony be razed? Off by default (Q-V4).")
            .define("razePlayerColonies", false);
        CAPTURE_DECIDE_DAYS = b.comment("Days a player's faction has to pick its capture choice in the Realm Ledger (War chapter) before Occupy",
                "applies (design 12.4).")
            .defineInRange("decideDays", 3, 0, 30);
        b.pop();
        b.pop();
        SPEC = b.build();
    }

    private OverhaulConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    public static boolean enabled()
    {
        return !loaded() || ENABLED.get();
    }

    /** Regions and provinces are generated and owned (design 1). */
    public static boolean regions()
    {
        return enabled() && (!loaded() || REGIONS.get());
    }

    public static int budgetMicros()
    {
        return loaded() ? BUDGET_MICROS.get() : 1000;
    }

    public static int planRadiusCells()
    {
        return loaded() ? PLAN_RADIUS_CELLS.get() : 2;
    }

    /** Region and province lines are sent to clients (design 1.3). */
    public static boolean mapSync()
    {
        return regions() && (!loaded() || MAP_SYNC.get());
    }

    public static int mapSyncRadius()
    {
        return loaded() ? MAP_SYNC_RADIUS.get() : 6;
    }

    public static int mapSyncBytesPerSecond()
    {
        return loaded() ? MAP_SYNC_BYTES.get() : 2048;
    }

    public static int mapSyncBurst()
    {
        return loaded() ? MAP_SYNC_BURST.get() : 32768;
    }

    public static int mapSyncChecks()
    {
        return loaded() ? MAP_SYNC_CHECKS.get() : 4;
    }

    /** Culture borders replace 03's influence model (design 2) in every dimension (see {@link #BORDERS_PROPERTY} for tests). */
    public static boolean borders()
    {
        return regions() && (!loaded() || BORDERS.get()) && !"false".equals(System.getProperty(BORDERS_PROPERTY));
    }

    /** Borders are on in the config, ignoring the GameTest property (a test turns them on for its own dimension). */
    public static boolean bordersConfigured()
    {
        return regions() && (!loaded() || BORDERS.get());
    }

    /** Days the first move to culture borders waits for region cells (design 15, D-V163); -1 = every cell. */
    public static int migrateWaitDays()
    {
        return loaded() ? BORDER_MIGRATE_WAIT.get() : 1;
    }

    /** Chunks may be bought next to borders (design 2.3). */
    public static boolean buying()
    {
        return !loaded() || BORDER_BUYING.get();
    }

    public static com.aexm.colonynations.overhaul.border.BorderMap.Settings borderSettings(final int initialColonySize)
    {
        final int ring = loaded() ? BORDER_RING.get() : 4;
        return new com.aexm.colonynations.overhaul.border.BorderMap.Settings(Math.max(ring, initialColonySize),
            loaded() ? BORDER_OUTPOST_RING.get() : 2, loaded() ? BORDER_MAX_PER_DAY.get() : 24);
    }

    /** Site tiers and their hut caps (design 3.3), read each tick into {@code SiteTiers.settings}. */
    public static com.aexm.colonynations.overhaul.tier.SiteTiers.Settings tierSettings()
    {
        return new com.aexm.colonynations.overhaul.tier.SiteTiers.Settings(regions() && (!loaded() || TIERS.get()),
            !loaded() || PLAYER_SETTLEMENT_CAPS.get());
    }

    /** Allegiance and Free Cities (design 4.3), read each tick into {@code Allegiance.settings}. */
    public static com.aexm.colonynations.overhaul.order.Allegiance.Settings allegianceSettings()
    {
        if (!loaded())
        {
            final com.aexm.colonynations.overhaul.order.Allegiance.Settings d = com.aexm.colonynations.overhaul.order.Allegiance.Settings.defaults();
            return new com.aexm.colonynations.overhaul.order.Allegiance.Settings(regions() && d.enabled(), d.playerFreeCities(), d.joinDays(),
                d.rebellionDays(), d.rebellionCooldown());
        }
        return new com.aexm.colonynations.overhaul.order.Allegiance.Settings(regions() && ALLEGIANCE.get(), PLAYER_FREE_CITIES.get(),
            FREE_CITY_JOIN_DAYS.get(), REBELLION_DAYS.get(), REBELLION_COOLDOWN.get());
    }

    /** Public Order (design 5.3), read each tick into {@code PublicOrder.settings}; needs regions and Allegiance. */
    public static com.aexm.colonynations.overhaul.order.PublicOrder.Settings orderSettings()
    {
        final boolean allegiance = allegianceSettings().enabled();
        if (!loaded())
        {
            final com.aexm.colonynations.overhaul.order.PublicOrder.Settings d = com.aexm.colonynations.overhaul.order.PublicOrder.Settings.defaults();
            return new com.aexm.colonynations.overhaul.order.PublicOrder.Settings(allegiance && d.enabled(), d.bands(), d.rebellions());
        }
        return new com.aexm.colonynations.overhaul.order.PublicOrder.Settings(allegiance && ORDER.get(), REBEL_BANDS.get(), ORDER_REBELLIONS.get());
    }

    /** Governors (design 6.2), read each tick into {@code Governors.settings}; needs regions and Allegiance. */
    public static com.aexm.colonynations.overhaul.order.Governors.Settings governorSettings()
    {
        final boolean allegiance = allegianceSettings().enabled();
        if (!loaded())
        {
            final com.aexm.colonynations.overhaul.order.Governors.Settings d = com.aexm.colonynations.overhaul.order.Governors.Settings.defaults();
            return new com.aexm.colonynations.overhaul.order.Governors.Settings(allegiance && d.enabled(), d.aiAppoints(), d.aiMax(), d.cost());
        }
        return new com.aexm.colonynations.overhaul.order.Governors.Settings(allegiance && GOVERNORS.get(), GOVERNORS_AI.get(),
            GOVERNORS_AI_MAX.get(), GOVERNOR_COST.get());
    }

    /** Provincial Decrees (design 7.1), read each tick into {@code Decrees.settings}; needs regions and Allegiance. */
    public static com.aexm.colonynations.overhaul.decree.Decrees.Settings decreeSettings()
    {
        final boolean allegiance = allegianceSettings().enabled();
        if (!loaded())
        {
            final com.aexm.colonynations.overhaul.decree.Decrees.Settings d = com.aexm.colonynations.overhaul.decree.Decrees.Settings.defaults();
            return new com.aexm.colonynations.overhaul.decree.Decrees.Settings(allegiance && d.enabled(), d.aiIssues(), d.aiMax(),
                d.issueInfluence(), d.cooldownDays());
        }
        return new com.aexm.colonynations.overhaul.decree.Decrees.Settings(allegiance && DECREES.get(), DECREES_AI.get(), DECREES_AI_MAX.get(),
            DECREE_INFLUENCE.get(), DECREE_COOLDOWN.get());
    }

    /**
     * Phase 5 part 1 (design 8.3 to 8.5), read each tick into {@code DiplomacyRules.settings}. Needs the master switch only
     * (not regions); all off on a GameTest server ({@link #DIPLOMACY_PROPERTY}) unless a test sets them.
     */
    public static com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.Settings diplomacySettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!loaded())
        {
            final com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.Settings d =
                com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.Settings.defaults();
            return new com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.Settings(on && d.reliability(), on && d.grievances(),
                on && d.friendship(), d.earlyBreakDays(), d.denounceDays(), d.aiDenounces());
        }
        return new com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.Settings(on && RELIABILITY.get(), on && GRIEVANCES.get(),
            on && FRIENDSHIP.get(), EARLY_BREAK_DAYS.get(), DENOUNCE_DAYS.get(), AI_DENOUNCES.get());
    }

    /**
     * Phase 5 part 2 (design 8.1, 8.2, 8.9), read each tick into {@code Visibility.settings}. Like {@link #diplomacySettings}:
     * the master switch only; off on a GameTest server unless a test sets them.
     */
    public static com.aexm.colonynations.overhaul.diplomacy.Visibility.Settings visibilitySettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        final com.aexm.colonynations.overhaul.diplomacy.Visibility.Settings d =
            com.aexm.colonynations.overhaul.diplomacy.Visibility.Settings.defaults();
        if (!loaded())
        {
            return new com.aexm.colonynations.overhaul.diplomacy.Visibility.Settings(on && d.visibility(), on && d.agendas(),
                d.delegationCost(), d.embassyCost(), d.gossipChance(), d.aiExchanges());
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Visibility.Settings(on && VISIBILITY.get(), on && AGENDAS.get(),
            DELEGATION_COST.get(), EMBASSY_COST.get(), GOSSIP_CHANCE.get(), AI_EXCHANGES.get());
    }

    /**
     * Phase 5 part 2b (design 8.6, 8.10), read each tick into {@code Promises.settings}. Like {@link #diplomacySettings}:
     * the master switch only; off on a GameTest server unless a test sets them.
     */
    public static com.aexm.colonynations.overhaul.diplomacy.Promises.Settings promiseSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        final com.aexm.colonynations.overhaul.diplomacy.Promises.Settings d = com.aexm.colonynations.overhaul.diplomacy.Promises.Settings.defaults();
        if (!loaded())
        {
            return new com.aexm.colonynations.overhaul.diplomacy.Promises.Settings(on && d.promises(), d.days(), d.aiAsks());
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Promises.Settings(on && PROMISES.get(), PROMISE_DAYS.get(), AI_PROMISES.get());
    }

    /**
     * Phase 5 part 3a (design 8.7, 8.11), read each tick into {@code Deals.settings}. Like {@link #diplomacySettings}: the
     * master switch only; off on a GameTest server unless a test sets them.
     */
    public static com.aexm.colonynations.overhaul.diplomacy.Deals.Settings dealSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        final com.aexm.colonynations.overhaul.diplomacy.Deals.Settings d = com.aexm.colonynations.overhaul.diplomacy.Deals.Settings.defaults();
        if (!loaded())
        {
            return new com.aexm.colonynations.overhaul.diplomacy.Deals.Settings(on && d.deals(), d.emeraldUtility(), d.maxPayment(), d.aiPayments(),
                d.counterDays());
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Deals.Settings(on && DEALS.get(), EMERALD_UTILITY.get(), MAX_PAYMENT.get(),
            AI_PAYMENTS.get(), COUNTER_DAYS.get());
    }

    /**
     * Phase 5 part 3b (design 8.7, 8.12), read each tick into {@code Alliances.settings}. Like {@link #diplomacySettings}:
     * the master switch only; off on a GameTest server unless a test sets them.
     */
    public static com.aexm.colonynations.overhaul.diplomacy.Alliances.Settings allianceSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!loaded())
        {
            return new com.aexm.colonynations.overhaul.diplomacy.Alliances.Settings(on, on);
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Alliances.Settings(on && MILITARY_ACCESS.get(), on && ALLIANCE_TYPES.get());
    }

    /** Phase 5 part 3b2's switches (design 8.13), with the master switch and the GameTest property. */
    public static com.aexm.colonynations.overhaul.diplomacy.Pacts.Settings pactSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!loaded())
        {
            return new com.aexm.colonynations.overhaul.diplomacy.Pacts.Settings(on, on, on);
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Pacts.Settings(on && CLIENT_RELATIONS.get(), on && WAR_COORDINATION.get(),
            on && RECURRING_PAYMENTS.get());
    }

    /** Confederation (design 8.14), read each tick into {@code Confederation.settings}. */
    public static com.aexm.colonynations.overhaul.diplomacy.Confederation.Settings confederationSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!loaded())
        {
            return on ? com.aexm.colonynations.overhaul.diplomacy.Confederation.Settings.defaults()
                : com.aexm.colonynations.overhaul.diplomacy.Confederation.Settings.off();
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Confederation.Settings(on && CONFEDERATION.get(),
            com.aexm.colonynations.overhaul.diplomacy.Confederation.Rule.of(CONFEDERATION_RULE.get()), CONFEDERATION_CHANCE.get(),
            CONFEDERATION_PLAYER.get());
    }

    /** Minor factions at world generation (design 9.5), read each tick into {@code MinorFactions.settings}; needs regions. */
    public static com.aexm.colonynations.overhaul.order.MinorFactions.Settings minorSettings()
    {
        if (!regions())
        {
            return com.aexm.colonynations.overhaul.order.MinorFactions.Settings.off();
        }
        if (!loaded())
        {
            return com.aexm.colonynations.overhaul.order.MinorFactions.Settings.defaults();
        }
        return new com.aexm.colonynations.overhaul.order.MinorFactions.Settings(WORLD_MINORS.get(), MINOR_PER_REGIONS.get());
    }

    /** AI expansion into neighbouring regions (design 1.7), read each tick into {@code Expansion.settings}; off on GameTest servers. */
    public static com.aexm.colonynations.overhaul.region.Expansion.Settings expansionSettings()
    {
        if (!regions() || !autoPlan())
        {
            return com.aexm.colonynations.overhaul.region.Expansion.Settings.off();
        }
        if (!loaded())
        {
            return com.aexm.colonynations.overhaul.region.Expansion.Settings.defaults();
        }
        return new com.aexm.colonynations.overhaul.region.Expansion.Settings(EXPANSION.get(), EXPANSION_INTERVAL.get(), EXPANSION_MIN_DISTANCE.get());
    }

    /** Envoys, suzerains and levies (design 9.6), read each tick into {@code MinorEnvoys.settings}; off on GameTest servers. */
    public static com.aexm.colonynations.overhaul.order.MinorEnvoys.Settings envoySettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!on)
        {
            return com.aexm.colonynations.overhaul.order.MinorEnvoys.Settings.off();
        }
        if (!loaded())
        {
            return com.aexm.colonynations.overhaul.order.MinorEnvoys.Settings.defaults();
        }
        return new com.aexm.colonynations.overhaul.order.MinorEnvoys.Settings(ENVOYS.get(), ENVOYS.get() && AI_ENVOYS.get(), ENVOYS.get() && LEVIES.get());
    }

    /** Coalition Crises (design 10.1), read each tick into {@code Crises.settings}; off on GameTest servers. */
    public static com.aexm.colonynations.overhaul.diplomacy.Crises.Settings crisisSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!on)
        {
            return com.aexm.colonynations.overhaul.diplomacy.Crises.Settings.off();
        }
        if (!loaded())
        {
            return com.aexm.colonynations.overhaul.diplomacy.Crises.Settings.defaults();
        }
        return new com.aexm.colonynations.overhaul.diplomacy.Crises.Settings(CRISES.get(), MAX_CRISES.get());
    }

    /** Sieges (design 11.3), read each tick into {@code SiegeCamps.settings}; off on GameTest servers. */
    public static com.aexm.colonynations.overhaul.siege.SiegeCamps.Settings siegeSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!on)
        {
            return com.aexm.colonynations.overhaul.siege.SiegeCamps.Settings.off();
        }
        if (!loaded())
        {
            return com.aexm.colonynations.overhaul.siege.SiegeCamps.Settings.defaults();
        }
        return new com.aexm.colonynations.overhaul.siege.SiegeCamps.Settings(SIEGES.get(), SIEGE_LAPSE_DAYS.get(), SIEGE_PLAYER_COLONIES.get(),
            SIEGE_INDEMNITY.get());
    }

    /** Capture choices (design 12.1), read each tick into {@code Captures.settings}; off on GameTest servers. */
    public static com.aexm.colonynations.overhaul.capture.Captures.Settings captureSettings()
    {
        final boolean on = enabled() && !"false".equals(System.getProperty(DIPLOMACY_PROPERTY));
        if (!on)
        {
            return com.aexm.colonynations.overhaul.capture.Captures.Settings.off();
        }
        if (!loaded())
        {
            return com.aexm.colonynations.overhaul.capture.Captures.Settings.defaults();
        }
        return new com.aexm.colonynations.overhaul.capture.Captures.Settings(CAPTURE.get(),
            com.aexm.colonynations.overhaul.capture.Captures.RazeOutcome.of(RAZE_OUTCOME.get()), RAZE_PLAYER_COLONIES.get(), CAPTURE_DECIDE_DAYS.get());
    }

    /** AI capitals raise walls (design 3.4), read each tick into {@code CapitalWalls.enabled}. */
    public static boolean capitalWalls()
    {
        return !loaded() || CAPITAL_WALLS.get();
    }

    /** A hut above a player settlement's cap is taken down (design 3.3). */
    public static boolean tierUndo()
    {
        return !loaded() || TIER_UNDO.get();
    }

    /** Cells around players are generated on their own (false on GameTest servers, see {@link #AUTO_PLAN_PROPERTY}). */
    public static boolean autoPlan()
    {
        return !"false".equals(System.getProperty(AUTO_PLAN_PROPERTY));
    }

    /** Geometry and limits from this config; the weights are the defaults until the datapack's are applied. */
    public static RegionParams regionParams()
    {
        final RegionParams d = RegionParams.defaults();
        if (!loaded())
        {
            return d;
        }
        return new RegionParams(PARCEL_CHUNKS.get(), CELL_CHUNKS.get(), CELL_MARGIN.get(), SITE_CANDIDATES.get(), MAX_REGION_CHUNKS.get(),
            COAST_REACH.get(), ISLAND_MIN_PARCELS.get(), LEVELLED_ROUGHNESS.get(), d.roughnessFull(), d.wFlat(), d.wWater(), d.wBiome(),
            d.wResources()).normalized();
    }
}
