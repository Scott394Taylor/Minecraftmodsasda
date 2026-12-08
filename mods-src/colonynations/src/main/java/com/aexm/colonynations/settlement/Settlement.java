package com.aexm.colonynations.settlement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A settlement (spec A1). The abstract record exists for every planned site from the moment its region is
 * simulated; the real MineColonies colony ({@link #colonyId}) exists only after materialization (docs/01).
 */
public final class Settlement
{
    public String id;
    public String nation;
    public String name;
    /**
     * Outposts (spec 05; docs/outposts/design.md section 2.2): {@code "outpost"}, or null (also {@code "settlement"}) for an
     * ordinary settlement. Older saves have null. An outpost's state is in {@code WorldState.outposts}.
     */
    public String kind;
    public SettlementTier tier = SettlementTier.HAMLET;
    public SettlementState state = SettlementState.ABSTRACT;
    public String dimension = "minecraft:overworld";
    public int x;
    public int y;
    public int z;
    /** Half-size of the area the settlement uses, in blocks. */
    public int radius = 48;
    /** Structurize style pack name, resolved from the culture when materialized. */
    public String stylePack;
    /** Government v2: the style pack chosen at founding (it feeds the government selection); used if it is installed. */
    public String plannedStyle;
    /** Government v2: climate id of the site (government/Climates); null in saves from before it. */
    public String climate;
    public int population;
    public List<BuildingRecord> buildings = new ArrayList<>();
    /** Stockpiles by resource id (string keys keep the JSON save independent of enum handling). */
    public Map<String, Double> stock = new LinkedHashMap<>();
    public double morale = 60;
    public double defense;
    public String leaderName;
    /** Building type currently under construction and its progress in build points. */
    public String building;
    public double buildProgress;
    public List<String> buildQueue = new ArrayList<>();

    /** MineColonies colony id once real, else -1. */
    public int colonyId = -1;
    /** Player-nation settlements wrap an existing player colony and are never simulated. */
    public boolean playerOwned;
    /** Player settlements: the MineColonies owner's UUID (the faction Lord of this settlement, spec 02 section 1.2). */
    public String ownerUuid;
    /**
     * MineColonies ranks Colony Nations wrote into this colony for faction members (player UUID -> rank name, see
     * {@code FactionRank.ColonyRank}). Only these are ever changed or removed again; ranks the owner set stay.
     */
    public Map<String, String> grantedRanks = new LinkedHashMap<>();
    /**
     * Factions module 02, Phase 2: players who have been to this settlement (within the wake radius). The Faction panel
     * shows its exact location to them and their faction; others see it rounded (spec 02 section 5.2).
     */
    public Set<String> visitedBy = new LinkedHashSet<>();
    /**
     * Factions module 02 Phase 3 (docs/factions/design.md section 12): connectivity to the faction's capital, 0 to 100
     * (-1 = not computed, no network effects), whether it is cut off and since how many days, its role in the faction
     * (a {@code settlement_roles} id or null) and the build-speed bonus shared knowledge gives it (0 to 0.2).
     */
    public double connectivity = -1;
    public boolean cutOff;
    public int cutOffDays;
    public String role;
    public double knowledgeBonus;
    /**
     * Factions module 02 Phase 4: terrain around the settlement (coastal, riverine, island, mountain, plains, forest,
     * desert), read once from the biome source when it is a faction capital; null until then.
     */
    public List<String> terrain;
    /** Why this planned settlement cannot be founded where it is (terrain, a colony moved in, ...); null if it can. */
    public String blockedReason;
    /** Day {@link #blockedReason} was set; the site is tried again a day later. -1 = never (older saves retry at once). */
    public long blockedDay = -1;
    /** Founding attempts in a row that found no site; from {@code Materializer.FAR_AFTER} on the search goes further. */
    public int blockedCount;
    /**
     * Overworld game time {@link #blockedReason} was set (docs/17-founding-sites.md): a site refused for its ground
     * (terrain, water, structure) is tried again {@code Materializer.RETRY_TICKS} later instead of a day later. -1 = not
     * recorded (older saves use {@link #blockedDay}).
     */
    public long blockedTick = -1;
    /** Times this planned settlement was moved by the generator screen after founding refused its ground (at most 2). */
    public int rescreens;
    /**
     * True once the real colony's beds, racks and workstations are registered with their buildings (set at founding;
     * towns founded by 0.1.0-phase1 get it on their first wake, see BlockRegistration).
     */
    public boolean blocksRegistered;
    /**
     * Phase 3: players this town's colony gave MineColonies' Friend rank because of an open-borders treaty (or an
     * alliance). Only these are demoted again when the treaty ends; ranks set by anyone else are never touched.
     */
    public Set<String> bordersOpenTo = new LinkedHashSet<>();
    /**
     * Government Phase 5 part 2 (design 20.3): players this AI town's colony gave MineColonies' Hostile rank because
     * their faction is at war with the town's, so its guards defend it. Only these are set back to Neutral at peace.
     */
    public Set<String> hostileTo = new LinkedHashSet<>();
    /**
     * Phase 4: the town's purse in currency items (trade/Market). -1 until first used, then it starts at half its
     * cap; income is added lazily from {@link #purseDay}.
     */
    public double purse = -1;
    public long purseDay = -1;
    /**
     * Emerald Economy Phase 1a: everything the purse ever refilled by itself ({@code Market.purse}), so the ledger can
     * book it as created money once a day (docs/economy/design.md 4.3). Additive.
     */
    public double purseAccrued;

    public long foundedDay;
    public long lastSimDay = -1;
    public int famineDays;
    public int lowMoraleDays;
    public double growthAccumulator;

    /** Last values of the economy tick, for the UI and for trade prices. */
    public Map<String, Double> lastNeed = new LinkedHashMap<>();
    public Map<String, Double> lastSurplus = new LinkedHashMap<>();
    /** Emerald Economy (design 9.1): the last simulated day's output per resource, and today's price factor. */
    public Map<String, Double> lastOutput = new LinkedHashMap<>();
    public Map<String, Double> priceFactor = new LinkedHashMap<>();
    /** The {@code price_rules/} id the town was priced by at dawn. */
    public String priceRules;
    /** Emerald Economy (design 10.3): the household's purchasing power at dawn (0 = unknown) and its morale term. */
    public double purchasing;
    public double economyMorale;
    /**
     * Emerald Economy (design 5.2; Phase 4b): the share of sampled chunks around the town whose biome is emerald country,
     * 0 to 1; negative until it has been sampled.
     */
    public double emeraldRichness = -1;

    public double stock(final Resource r)
    {
        return stock.getOrDefault(r.id(), 0.0);
    }

    public void setStock(final Resource r, final double v)
    {
        stock.put(r.id(), v);
    }

    public double need(final Resource r)
    {
        return lastNeed.getOrDefault(r.id(), 0.0);
    }

    public double surplus(final Resource r)
    {
        return lastSurplus.getOrDefault(r.id(), 0.0);
    }

    public double output(final Resource r)
    {
        return lastOutput == null ? 0 : lastOutput.getOrDefault(r.id(), 0.0);
    }

    public int levelOf(final String type)
    {
        int best = 0;
        for (final BuildingRecord b : buildings)
        {
            if (b.type.equals(type))
            {
                best = Math.max(best, b.level);
            }
        }
        return best;
    }

    public int count(final String type)
    {
        int n = 0;
        for (final BuildingRecord b : buildings)
        {
            if (b.type.equals(type))
            {
                n++;
            }
        }
        return n;
    }

    public int totalLevels()
    {
        int sum = 0;
        for (final BuildingRecord b : buildings)
        {
            sum += b.level;
        }
        return sum;
    }
}
