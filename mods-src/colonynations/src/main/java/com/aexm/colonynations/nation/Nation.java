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

    /** Reputation memory (spec A1): treaties this nation kept and broke, with anyone. */
    public int treatiesKept;
    public int treatiesBroken;

    public boolean isAi()
    {
        return kind == NationKind.AI;
    }
}
