package com.aexm.colonynations.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only query API for other mods (spec: "public API + events for war/diplomacy addons"). Obtain it with
 * {@link NationsApi#get()}. All methods are server-side and return snapshots; they never expose mutable state.
 * Writes go through the agreed mechanics only (treaties, proposals), never through this interface, except the Emerald
 * Economy's logged {@link #transfer} (spec 06 Public API).
 */
public interface INationsApi
{
    /** Every nation known to the world (AI and player). Empty before the server has started. */
    List<NationInfo> nations();

    Optional<NationInfo> nation(String nationId);

    /** The nation a MineColonies colony belongs to, if any. {@code dimension} is e.g. "minecraft:overworld". */
    Optional<NationInfo> nationOfColony(String dimension, int colonyId);

    /** The settlement record of a MineColonies colony, if Colony Nations knows it. */
    Optional<SettlementInfo> settlementOfColony(String dimension, int colonyId);

    List<SettlementInfo> settlements(String nationId);

    /** Current opinion of the two nations of each other (-100..100); empty if they have never met. */
    Optional<Double> opinion(String nationA, String nationB);

    /** Standing id ("hostile", "unfriendly", "cold", "neutral", "cordial", "friendly", "allied"); empty if they have never met. */
    Optional<String> standing(String nationA, String nationB);

    /** Treaty type ids active between the two nations. */
    List<String> activeTreaties(String nationA, String nationB);

    /** Joint projects between the two nations, any stage (Phase 5). */
    List<ProjectInfo> projects(String nationA, String nationB);

    /**
     * Defense from finished joint projects (watchtower line, joint fortress) for a colony: the player colony that
     * funded them, or the AI town they were built with. Colony Nations has no combat; this is for war addons.
     */
    double projectDefense(String dimension, int colonyId);

    /** Factions (spec 02): the faction a player belongs to (at most one), if any. */
    Optional<NationInfo> factionOfPlayer(java.util.UUID player);

    /** Factions (spec 02): player members of a faction and their rank (SOVEREIGN, LORD, MEMBER). Empty for AI factions. */
    java.util.Map<java.util.UUID, String> factionMembers(String factionId);

    /** Factions (spec 02): true once the faction has ended (no settlement left, or merged into another). */
    boolean factionEnded(String factionId);

    /**
     * Faction network (spec 02 Phase 3): how well a settlement is connected to its faction's capital, 0 to 100 (100 for
     * the capital, 0 when cut off). Empty when the settlement is unknown, has no faction or has not been measured yet.
     */
    Optional<Double> connectivity(String settlementId);

    /** Faction network: true when the settlement has no unblocked route to its faction's capital. */
    boolean cutOff(String settlementId);

    /** Faction network: the settlement's role id (capital, breadbasket, mining_town, port, fortress, outpost), if any. */
    Optional<String> settlementRole(String settlementId);

    /**
     * Faction goals (spec 02 Phase 4): the primary goal id first, then the secondary, if chosen. Empty for a player
     * faction, an unknown faction, or an AI faction that has not chosen its goals yet.
     */
    List<String> goals(String factionId);

    /**
     * Territory (spec 03 Public API): the faction holding a chunk (chunk coordinates) in a dimension such as
     * "minecraft:overworld"; empty if nobody holds it or territory is off. Territory is political only: it never
     * changes MineColonies claims or protection.
     */
    Optional<String> territoryOwner(String dimension, int chunkX, int chunkZ);

    /** Territory: true if the chunk's runner-up is within the contested margin of its holder. */
    boolean territoryContested(String dimension, int chunkX, int chunkZ);

    /** Territory: how many chunks a faction holds in a dimension. */
    int territorySize(String factionId, String dimension);

    /**
     * Territory adjacency (spec 03 Public API "adjacency between factions"; docs/territory/design.md section 10), over
     * every dimension, as seen from {@code factionA}: shared border in chunk edges, chunks of A that B contests, chunks of
     * B that A contests, capital cost distance (infinity when unknown or far), B's outposts near A's border (0 until
     * module 05), crossings per day over the last 7 days, and proximity 0..1 (how close B is to A; the geographic
     * input of Balance of Power's threat). Empty if territory is off.
     */
    Optional<Adjacency> territoryAdjacency(String factionA, String factionB);

    /** Territory: the factions sharing a border or contested land with a faction, with their adjacency. */
    java.util.Map<String, Adjacency> territoryNeighbours(String factionId);

    /**
     * Balance of Power (spec 04 Public API "query BoP, pillars"; docs/power/design.md section 6): a faction's last
     * computed index, exact. Empty if it has none (power off, not yet computed, or the faction is gone). What a player
     * may be shown is the caller's business: the Faction panel shows exact values only for the player's own faction and
     * Alliance partners.
     */
    Optional<PowerInfo> balanceOfPower(String factionId);

    /**
     * Emerald Economy (spec 06 Public API; docs/economy/design.md section 16): a faction's money: spendable funds
     * (treasury plus an AI faction's capital purse), arrears, whether it is bankrupt, and income and expense by category
     * over the last 30 days. Empty if the faction is unknown or no world is loaded.
     */
    Optional<TreasuryInfo> treasury(String factionId);

    /** Emerald Economy: every emerald in the abstract world (treasuries and purses) and what was created and destroyed. */
    Optional<MoneySupplyInfo> moneySupply();

    /**
     * Emerald Economy: moves emeralds between accounts as a logged transfer. Accounts are written {@code f:<factionId>},
     * {@code t:<settlementId>} or {@code w} (the world: money created or destroyed). {@code category} is a category id
     * such as {@code gift} or {@code mercenaries} (unknown ids log as {@code other}). Returns {@code OK},
     * {@code INSUFFICIENT} (nothing moved) or {@code INVALID}. Server thread only. A player's faction or colony can never
     * be debited through it: a player pays by acting (design 2.5).
     */
    String transfer(String from, String to, double amount, String category, String note);

    /** Balance of Power: every ranked faction, rank 1 first. */
    List<PowerInfo> powerRanking();

    /**
     * Balance of Power: adds another mod's input to a pillar (spec 04 "register pillar input providers"). Called once per
     * faction each dawn on the server thread; a provider with the same id replaces the old one.
     */
    void registerPowerInput(com.aexm.colonynations.power.PowerInputs.Provider provider);

    /**
     * Balance of Power Phase 2 (spec 04 section 2.1; docs/power/design.md section 10): what {@code observerFactionId}
     * believes about {@code targetFactionId}'s power today: exact for its own faction, else an estimate whose error band
     * its intelligence sets (no contact 40%, met 20%, trade agreement 15%, alliance or spy 5%), skewed for AI rulers by
     * their traits (Paranoid +20%, Ambitious -15%). A null observer is a player without a faction (no contact). Empty
     * when the target has no Balance of Power yet.
     */
    Optional<PowerEstimate> perceivedPower(String observerFactionId, String targetFactionId);

    /**
     * Balance of Power Phase 2 (spec 04 section 2.2; design section 11): the threat {@code observerFactionId} perceives
     * from {@code sourceFactionId}, worked out now. Empty when either has no Balance of Power or they are the same.
     */
    Optional<ThreatInfo> threat(String observerFactionId, String sourceFactionId);

    /** Balance of Power Phase 2: the threats a faction perceived at the last dawn (those worth saving), highest first. */
    List<ThreatInfo> threats(String observerFactionId);

    /**
     * Balance of Power Phase 2: another mod's spies (spec 04 2.1 "Alliance or spy"). The predicate gets (observer faction,
     * target faction) and returns true when the observer has a spy there, which gives alliance-level intelligence. Called
     * on the server thread; a source with the same id replaces the old one.
     */
    void registerIntelligenceSource(String id, java.util.function.BiPredicate<String, String> hasSpy);

    /**
     * Balance of Power Phase 3 (spec 04 section 3; design section 12): the strategy AI faction {@code observerFactionId}
     * followed toward {@code targetFactionId} at the last dawn. Empty when it follows none (no significant threat and no
     * opportunity) or the observer is a player's faction.
     */
    Optional<StrategyInfo> strategy(String observerFactionId, String targetFactionId);

    /** Balance of Power Phase 3: every strategy a faction followed at the last dawn, most threatening target first. */
    List<StrategyInfo> strategies(String observerFactionId);

    /** Balance of Power Phase 3: the strategies other factions follow toward {@code targetFactionId}. */
    List<StrategyInfo> strategiesToward(String targetFactionId);

    /**
     * Balance of Power Phase 3b (design section 13.9): the balancing coalitions found at the last dawn, each a group of
     * factions that balance against the same target and are bound by alliances or defensive pacts.
     */
    List<CoalitionInfo> coalitions();

    /**
     * Balance of Power Phase 3b (design section 13.5): what an AI faction's strategies do to it today: "armament" (0..1),
     * and stat-target shifts "legitimacy" (bandwagoning) and "stability" (unpaid armament upkeep). Empty for a player's
     * faction, an unknown id, or when strategy effects are off.
     */
    java.util.Map<String, Double> strategyStance(String factionId);

    /** A balancing coalition (see {@link #coalitions}): member ids sorted. */
    record CoalitionInfo(String id, String targetId, List<String> memberIds, long formedDay)
    {
    }

    /**
     * A chosen strategy (see {@link #strategy}): id (balance, bandwagon, buck_pass, opportunist, hegemonic, seclusion,
     * accommodate), the day it was chosen, its score, the threat score of the pair, whether the target is a threat (else
     * an opportunity), whether a weak faction's Balance means seeking a protector, and every candidate's score.
     */
    record StrategyInfo(String observerId, String targetId, String strategy, long sinceDay, long day, double score, double threat,
                        boolean threatPair, boolean protector, java.util.Map<String, Double> scores)
    {
    }

    /**
     * An estimate of a faction's Balance of Power (see {@link #perceivedPower}): each value with the lowest and highest
     * the observer thinks possible. {@code intelligence}: none, envoys, trade or alliance; {@code band}: the error share
     * (0.2 = 20%); {@code bias}: the ruler's skew; {@code exact}: the observer's own faction.
     */
    record PowerEstimate(String observerId, String targetId, String intelligence, double band, double bias, boolean exact, long day,
                         double bop, double bopLow, double bopHigh, double military, double militaryLow, double militaryHigh,
                         double diplomacy, double diplomacyLow, double diplomacyHigh, double economics, double economicsLow,
                         double economicsHigh)
    {
    }

    /**
     * One faction's perceived threat from another (see {@link #threat}). Every term 0..1: power ratio, proximity,
     * offense, intent; {@code level} 0 low, 1 significant, 2 severe; {@code reasons} name what makes the intent hostile
     * (at_war, goal:&lt;goal id&gt;, wars_on_you, wars_on_others, grievance, distrust, hostile_opinion, ultimatum).
     */
    record ThreatInfo(String observerId, String sourceId, long day, double threat, int level, double power, double proximity, double offense,
                      double intent, String intelligence, double perceivedBop, List<String> reasons)
    {
    }

    /**
     * One faction's Balance of Power: score 0..100, world rank of {@code of}, each pillar with its latent (could field)
     * and mobilized (fields now) halves (NaN when a half has no input), and the change over the last {@code trendDays}.
     */
    record PowerInfo(String factionId, long day, double bop, int rank, int of, double military, double militaryLatent,
                     double militaryMobilized, double diplomacy, double diplomacyLatent, double diplomacyMobilized, double economics,
                     double economicsLatent, double economicsMobilized, double trend, long trendDays, String trendId)
    {
    }

    /**
     * Outposts (spec 05 Public API "query"; docs/outposts/design.md section 15): ids of the faction's standing outposts.
     * Empty for an unknown faction or one without outposts.
     */
    List<String> outposts(String factionId);

    /** Outposts: the outpost's state, or empty when the settlement is unknown or not an outpost. */
    Optional<OutpostInfo> outpost(String settlementId);

    /** Outposts: true when the settlement is an outpost. */
    boolean isOutpost(String settlementId);

    /**
     * Religion (spec 07 Public API "query"; docs/religion/design.md section 9.1): the faction's state religion, a
     * tradition id from {@code traditions/} ({@code latin_christianity}, {@code norse}, ...). Empty for an unknown faction,
     * one without a state religion, or while Religion is off. New traditions come as datapack files
     * {@code data/<namespace>/colonynations/traditions/<id>.json} (same format as the built-in ones).
     */
    Optional<String> stateReligion(String factionId);

    /**
     * Religion: people per tradition in a settlement at the last daily run ({@code other} = a religion the game does not
     * model). Captives are not counted. Empty when unknown or while Religion is off.
     */
    Map<String, Integer> religiousComposition(String settlementId);

    /** Religion: people per tradition over all the faction's standing settlements. */
    Map<String, Integer> factionReligiousComposition(String factionId);

    /** Religion: mean devotion (0-100) per tradition in a settlement at the last daily run. */
    Map<String, Double> devotion(String settlementId);

    /** Religion: a real citizen's tradition and devotion, by the citizen's UUID. */
    Optional<FaithInfo> citizenFaith(java.util.UUID citizen);

    /** One real citizen's faith: tradition id, devotion 0-100, the day it was recorded, the settlement last counted in. */
    record FaithInfo(String tradition, double devotion, long sinceDay, String settlementId, boolean captive)
    {
    }

    /**
     * Capitals (spec 08 Public API "query"; docs/capitals/design.md section 11): the settlement id of the faction's capital.
     * Empty for an unknown faction or one without a capital. Events: {@code CapitalDesignatedEvent},
     * {@code CapitalLostEvent}, {@code CapitalTransferredEvent} and {@code CapitalChangedEvent}.
     */
    Optional<String> capital(String factionId);

    /** Capitals: the faction's capital with its selection state, designation day and the cause of its last change. */
    Optional<CapitalInfo> capitalInfo(String factionId);

    /**
     * One faction's capital: settlement id, selection {@code open} or {@code confirmed}, changes left in the window, the day
     * it became the capital, and the cause of the record's last entry ({@code founded}, {@code selected}, {@code captured},
     * {@code destroyed}, {@code abandoned}, {@code left}, {@code transferred} or {@code admin}).
     */
    record CapitalInfo(String settlementId, String selection, int changesLeft, long designatedDay, String lastCause)
    {
    }

    /**
     * One outpost: its faction and parent settlement (the one that supplies it), the huts that count toward the cap and
     * the cap, the people and their cap, the day founded and the day its owner took it, and its purpose (player,
     * resource, defense or unknown). Wall, supply and charter values come with later phases.
     */
    record OutpostInfo(String settlementId, String factionId, String parentId, int countedHuts, int hutCap, int population, int populationCap,
                       long foundedDay, long heldSince, String purpose)
    {
    }

    /** One pair's adjacency (see {@link #territoryAdjacency}). */
    record Adjacency(int border, int contestedOfA, int contestedOfB, double capitalDistance, int outposts, double crossingsPerDay,
                     double proximity)
    {
    }

    /** {@code stage}: negotiating, funding, building, complete, decaying. */
    /** Emerald Economy: see {@link #treasury}. Maps are category id to emeralds over {@code days} days. */
    record TreasuryInfo(String factionId, long day, double funds, double treasury, double purse, double arrears, boolean bankrupt,
                        double incomePerDay, int days, Map<String, Double> income, Map<String, Double> expense) {}

    /** Emerald Economy: see {@link #moneySupply}. {@code drift} is total - expected (0 when every emerald is accounted for). */
    record MoneySupplyInfo(long day, double total, double baseline, double created, double destroyed, double pending, double drift,
                           Map<String, Double> createdBy, Map<String, Double> destroyedBy) {}

    record ProjectInfo(String id, String type, String nationA, String nationB, String stage, double condition) {}

    record NationInfo(String id, String name, boolean ai, String culture, String government, List<String> personalities,
                      String capitalSettlementId, List<String> settlementIds, String ownerUuid) {}

    record SettlementInfo(String id, String nationId, String name, String tier, String state, String dimension,
                          int x, int y, int z, int colonyId, int population, boolean playerOwned) {}
}
