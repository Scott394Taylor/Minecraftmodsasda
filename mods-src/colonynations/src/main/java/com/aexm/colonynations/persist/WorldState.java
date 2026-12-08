package com.aexm.colonynations.persist;

import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.Settlement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything Colony Nations saves for one world (spec "Data, persistence"): nations, settlements, relations,
 * treaties, ledgers and the planner's progress. Saved as versioned JSON inside one SavedData file
 * ({@code data/colonynations.dat}); MineColonies' own save is never written to (docs/01, "Save safety").
 */
public final class WorldState
{
    /** Increase when the layout changes and add a step to {@link WorldStateJson#migrate}. */
    public static final int SCHEMA_VERSION = 2;

    public int schema = SCHEMA_VERSION;
    /** Simulation day (one in-game day = 24000 ticks of overworld game time). */
    public long day;
    /** Last overworld day number seen on the clock (dayTime / 24000); -1 before the first tick. Lets /time set backwards never rewind {@link #day}. */
    public long clockDay = -1;
    /** Overworld game time when Colony Nations first ran in this world; -1 before. Used by existingWorldMode NEW_WORLDS_ONLY. */
    public long installedGameTime = -1;
    public long nextId = 1;
    public Map<String, Nation> nations = new LinkedHashMap<>();
    public Map<String, Settlement> settlements = new LinkedHashMap<>();
    public Map<String, Relation> relations = new LinkedHashMap<>();
    public List<Treaty> treaties = new ArrayList<>();
    /** Per nation id, newest last, capped (config ledgerSize). */
    public Map<String, List<LedgerEntry>> ledgers = new LinkedHashMap<>();
    /** Regions ("dim|rx|rz") the site planner has already processed, so a site is never planned twice. */
    public Set<String> plannedRegions = new LinkedHashSet<>();
    /** Regions whose site was rejected for good (explored, near a colony, bad terrain), with the reason. */
    public Map<String, String> rejectedRegions = new LinkedHashMap<>();
    /**
     * The near-spawn settlement (docs/17-founding-sites.md section 17.7): null = not planned yet, else its settlement id,
     * or "none:<reason>" when no direction had land that fits. Additive field; schema unchanged.
     */
    public String nearSpawnTown;
    /** Settlement-to-player reputations, keyed "settlementId|playerUuid" (diplomacy/Reputations). */
    public Map<String, com.aexm.colonynations.diplomacy.Reputation> reputations = new LinkedHashMap<>();
    /** Envoys on the road (Phase 3), oldest first. */
    public List<Envoy> envoys = new ArrayList<>();
    /** Caravans on the road (Phase 4), oldest first. */
    public List<com.aexm.colonynations.trade.Caravan> caravans = new ArrayList<>();
    /** Trade contracts in force (Phase 4). */
    public List<com.aexm.colonynations.trade.Contract> contracts = new ArrayList<>();
    /** Joint projects (Phase 5), from counter-offer to completion. */
    public List<com.aexm.colonynations.project.JointProject> projects = new ArrayList<>();
    /** Diplomatic events (Phase 6): open ones and the most recent answered ones, oldest first. */
    public List<com.aexm.colonynations.event.GameEvent> events = new ArrayList<>();
    /** Happiness effects of events on player colonies (Phase 6), re-applied to the citizens until they end. */
    public List<com.aexm.colonynations.event.ColonyMood> moods = new ArrayList<>();
    /** Research progress won by events and not yet given to a research in progress, by "dimension|colonyId". */
    public Map<String, Integer> researchBank = new LinkedHashMap<>();
    /** Factions module 02, Phase 2: each player's pinned factions in the Faction panel (player UUID -> faction ids). */
    public Map<String, List<String>> factionPins = new LinkedHashMap<>();
    /** Government Phase 4: wars, running and recently ended (oldest first), and the casus belli factions hold. */
    public List<com.aexm.colonynations.war.War> wars = new ArrayList<>();
    public List<com.aexm.colonynations.war.Grievance> grievances = new ArrayList<>();
    /** Government Phase 5: ultimatums waiting for a player's answer (design 19.2). */
    public List<com.aexm.colonynations.war.Demand> demands = new ArrayList<>();
    /** Government Phase 7: war captives every faction holds (design section 23). */
    public List<com.aexm.colonynations.war.CaptiveGroup> captives = new ArrayList<>();
    /** Government Phase 7 part 3: real citizens with captive status, by UUID (design section 25). */
    public List<com.aexm.colonynations.war.CaptiveMark> captiveCitizens = new ArrayList<>();
    /** Factions module 04 (Balance of Power, docs/power/design.md): each live faction's record, by faction id. */
    public Map<String, com.aexm.colonynations.power.PowerRecord> power = new LinkedHashMap<>();
    /** Balance of Power Phase 2: threat one faction perceives from another, keyed "observer|source" (design 11.4). */
    public Map<String, com.aexm.colonynations.power.threat.ThreatRecord> threats = new LinkedHashMap<>();
    /**
     * Balance of Power Phase 3 (spec 04 section 3): the strategy each AI faction follows toward a threat or an
     * opportunity, keyed {@code observer|target} (docs/power/design.md section 12).
     */
    public Map<String, com.aexm.colonynations.power.strategy.StrategyRecord> strategies = new LinkedHashMap<>();
    /** Day strategies were last worked out (-1: never), so the very first run reports no changes. */
    public long strategiesDay = -1;
    /** Balance of Power Phase 3b: balancing coalitions found at the last dawn (docs/power/design.md section 13.9). */
    public List<com.aexm.colonynations.power.strategy.Coalition> coalitions = new ArrayList<>();
    /** Day coalitions were last found (-1: never). */
    public long coalitionsDay = -1;
    /**
     * Outposts (spec 05; docs/outposts/design.md section 2.2): each outpost's record, by settlement id. Record version 1;
     * the schema stays 2 (an additive map, as {@link #power}).
     */
    public Map<String, com.aexm.colonynations.outpost.OutpostRecord> outposts = new LinkedHashMap<>();
    /** Day strategy effects last charged upkeep and tribute and stepped the opinion drift (-1: never; design 13.8). */
    public long effectsDay = -1;
    /** Emerald Economy (spec 06; docs/economy/design.md section 15): the ledger's books, log and arrears. Additive. */
    public com.aexm.colonynations.economy.EconomyRecord economy = new com.aexm.colonynations.economy.EconomyRecord();
    /**
     * Religion (spec 07; docs/religion/design.md section 3.1): faiths of real citizens, composition of every settlement,
     * each faction's state religion. Record version 1; the schema stays 2 (an additive field, as {@link #outposts}).
     */
    public com.aexm.colonynations.religion.ReligionRecord religion = new com.aexm.colonynations.religion.ReligionRecord();
    /**
     * Capitals (spec 08; docs/capitals/design.md section 2): each faction's capital record, by faction id. Record version 1;
     * the schema stays 2 (an additive field, as {@link #outposts}). A missing record is rebuilt from {@code Nation.capital}.
     */
    public java.util.Map<String, com.aexm.colonynations.capital.CapitalRecord> capitals = new java.util.LinkedHashMap<>();
    /**
     * Settlement and Diplomacy Overhaul (spec 10; docs/overhaul/design.md section 14.1): culture borders and the migration
     * from 03, later the other module state. Record version 1; the schema stays 2 (an additive field, as {@link #outposts}).
     */
    public com.aexm.colonynations.overhaul.border.OverhaulRecord overhaul = new com.aexm.colonynations.overhaul.border.OverhaulRecord();
    /**
     * Single-player audit SP-4 (docs/ledger/single-player-audit.md, F6; R-O68): war captures under way, open
     * conversations and a pending outpost "Abandon", saved so a reload does not drop them. Record version 1; the schema
     * stays 2 (an additive field, as {@link #outposts}).
     */
    public PendingRecord pending = new PendingRecord();

    public String newId(final String prefix)
    {
        return prefix + (nextId++);
    }

    public Nation nation(final String id)
    {
        return id == null ? null : nations.get(id);
    }

    public Settlement settlement(final String id)
    {
        return id == null ? null : settlements.get(id);
    }

    public Relation relation(final String x, final String y)
    {
        return relations.get(Relation.key(x, y));
    }

    public Relation relationOrCreate(final String x, final String y)
    {
        return relations.computeIfAbsent(Relation.key(x, y), k -> {
            final Relation r = new Relation();
            final boolean xFirst = x.compareTo(y) <= 0;
            r.a = xFirst ? x : y;
            r.b = xFirst ? y : x;
            return r;
        });
    }

    public void log(final LedgerEntry entry, final int cap)
    {
        for (final String n : new String[] {entry.from, entry.to})
        {
            if (n == null)
            {
                continue;
            }
            final List<LedgerEntry> list = ledgers.computeIfAbsent(n, k -> new ArrayList<>());
            list.add(entry);
            while (list.size() > cap)
            {
                list.remove(0);
            }
        }
    }
}
