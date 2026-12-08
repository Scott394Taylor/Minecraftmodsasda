package com.aexm.colonynations.nation;

import com.aexm.colonynations.government.GovState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A nation (spec A1). Plain data with public fields so it saves as JSON without a codec per field
 * (persist/WorldStateJson). Relations live in {@code WorldState.relations}, keyed by the pair of nation ids.
 */
public final class Nation
{
    public String id;
    public NationKind kind = NationKind.AI;
    /** Display name (AI: generated from the culture's name list; player: the colony name). */
    public String name;
    /** Translation key wrapping the name, e.g. "Kingdom of %s"; null for player nations (the colony name is used). */
    public String nameForm;
    public String culture;
    public String government;
    /** Government v2 (spec 01): stats, traits and council. Null until set up (player nations: until they choose). */
    public GovState gov;
    public List<String> personalities = new ArrayList<>();
    public String capital;
    public List<String> settlements = new ArrayList<>();
    /** Abstract treasury by resource id, plus "currency". */
    public Map<String, Double> treasury = new LinkedHashMap<>();
    public String leaderName;
    /** Seed for the current leader (re-rolled on succession). */
    public long leaderSeed;
    /** Phase 6: day the current leader took over (the founding day for the first one) and how many successions so far. */
    public long leaderSince;
    public int successions;
    public long foundedDay;
    public long lastDecisionDay;

    /** Player nations: owner UUID (string) and the colony each member settlement wraps. */
    public String ownerUuid;

    /** Who knows this nation: player UUIDs and nation ids (spec B1, "known"). */
    public Set<String> knownBy = new LinkedHashSet<>();
    /** How much each player has learned (0 name only .. 3 everything), drives gradual reveal in the UI. */
    public Map<String, Integer> insight = new LinkedHashMap<>();

    // ---------------------------------------------------------------- Factions (spec 02 section 1, docs/factions)

    /** Player members and their rank (player UUID -> rank). AI factions have none: their leader is an NPC. */
    public Map<String, com.aexm.colonynations.faction.FactionRank> members = new LinkedHashMap<>();
    /** Players invited to join (UUID -> day of the invitation). */
    public Map<String, Long> invites = new LinkedHashMap<>();
    /** Members who asked to leave (UUID -> day they asked); they leave with their settlements after the cooldown. */
    public Map<String, Long> leaving = new LinkedHashMap<>();
    /** Faction colour as 0xRRGGBB (also the map border colour, spec 03); -1 until assigned. */
    public int color = -1;
    /** Key events, oldest first, at most {@code Factions.HISTORY_CAP}. */
    public List<com.aexm.colonynations.faction.FactionEvent> history = new ArrayList<>();
    /** Day the faction ended (no settlement left, spec 08 section 1.3); -1 while it exists. */
    public long endedDay = -1;
    /** Roads between the faction's own settlements (spec 02 section 2, Phase 3), open or being built. */
    public List<com.aexm.colonynations.faction.FactionRoad> roads = new ArrayList<>();
    /** What the faction network did on its last day (Phase 3), for the Faction panel. */
    public com.aexm.colonynations.faction.Network.Stats network = new com.aexm.colonynations.faction.Network.Stats();
    /**
     * Factions module 02 Phase 4 (docs/factions/design.md section 13): the primary and secondary goal ids (AI factions;
     * null until chosen), the day they were last evaluated, what they were chosen from (leader, government and capital,
     * so a change forces a new choice), why, and the last scores (goal id to score) for the panel and the log.
     */
    public String goal;
    public String goal2;
    public long goalDay = -1;
    public String goalBasis;
    public String goalReason;
    public Map<String, Double> goalScores = new LinkedHashMap<>();

    /**
     * Spec 10 (docs/overhaul/design.md 4.3 and 9.1, D-V39): a minor faction (a Free City; in Phase 6 also those placed at
     * world generation). It stays kind AI; it founds no settlement or outpost, no new town joins it, it takes no capital
     * kit, and its settlement's site tier comes from its site. False for every older save.
     */
    public boolean minor;

    public boolean ended()
    {
        return endedDay >= 0;
    }

    /** Reputation memory (spec A1): treaties this nation kept and broke, with anyone. */
    public int treatiesKept;
    public int treatiesBroken;

    public boolean isAi()
    {
        return kind == NationKind.AI;
    }
}
