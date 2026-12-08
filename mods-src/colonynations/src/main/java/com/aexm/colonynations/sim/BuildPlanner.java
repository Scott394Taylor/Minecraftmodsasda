package com.aexm.colonynations.sim;

import com.aexm.colonynations.data.BuildingProfile;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PersonalityDef;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.MathUtil;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Utility AI that picks the next building or upgrade (spec A4). Formula and a worked example in docs/02
 * ("Build planner"):
 * <pre>
 *   score(b) = sum over needs n of  weight_n * need_n * helps(b, n)   /   (cost(b) / 5)
 * </pre>
 * need_n in [0,1] (food, housing, defense, production, prestige), weight_n = product of the nation's two
 * personalities' {@code needs} weights (default 1), helps(b, n) = 1 + 0.2 * the building's per-level output for
 * that need (0 if it does not help), cost = buildPoints * target level. MineColonies' own rule is kept: no hut
 * may be above the town hall's level.
 */
public final class BuildPlanner
{
    public enum Need
    {
        FOOD,
        HOUSING,
        DEFENSE,
        PRODUCTION,
        PRESTIGE
    }

    public record Choice(String type, int targetLevel, double score) {}

    private final Content content;
    private final Map<Need, Double> weights;
    /** The faction's government, for an outpost's allowed huts (Outposts design 5.4); null = the default list. */
    private String government;

    public BuildPlanner(final Content content, final List<PersonalityDef> personalities)
    {
        this(content, personalities, Map.of());
    }

    /**
     * With the nation's goal weights on the needs (Factions spec 02 Phase 4: fortify raises defence, great works raise
     * prestige, and so on; {@code Goals.needWeights}).
     */
    public BuildPlanner(final Content content, final List<PersonalityDef> personalities, final Map<String, Double> goalNeeds)
    {
        this.content = content;
        this.weights = new EnumMap<>(Need.class);
        for (final Need n : Need.values())
        {
            double w = goalNeeds.getOrDefault(n.name().toLowerCase(java.util.Locale.ROOT), 1.0);
            for (final PersonalityDef p : personalities)
            {
                w *= p.needs.getOrDefault(n.name().toLowerCase(java.util.Locale.ROOT), 1.0);
            }
            weights.put(n, w);
        }
    }

    /** Outposts Phase 4 (design 5.6): the hut an AI outpost builds first, or null. */
    private String firstHut;

    /** Sets the outpost's first hut ({@code Outposts.firstHut}); null for none. Returns this planner. */
    public BuildPlanner firstHut(final String type)
    {
        this.firstHut = type;
        return this;
    }

    /** Spec 10 site tiers (docs/overhaul/design.md 3.3): counted huts this settlement may hold, -1 for no cap. */
    private int siteCap = -1;

    /**
     * Sets the site tier's hut cap ({@code SiteTiers.capNow}; -1 for none, and outposts keep 05's own cap). Counted as
     * Outposts count ({@code Outposts.counts}); a town already over it keeps its huts and plans no new one. Returns this
     * planner.
     */
    public BuildPlanner siteCap(final int cap)
    {
        this.siteCap = cap;
        return this;
    }

    /** Sets the faction's government (Outposts: which huts its outposts may hold). Returns this planner. */
    public BuildPlanner government(final String gov)
    {
        this.government = gov;
        return this;
    }

    public static Map<Need, Double> needs(final Settlement s, final Content content)
    {
        final Map<Need, Double> out = new EnumMap<>(Need.class);
        final Map<Resource, Double> prod = Economy.production(s, content, null);
        final double foodUse = Math.max(1, s.population * EconomyRules.FOOD_PER_CITIZEN);
        final double foodGap = MathUtil.clamp(1 - prod.getOrDefault(Resource.FOOD, 0.0) / foodUse, 0, 1);
        out.put(Need.FOOD, Math.max(s.need(Resource.FOOD), foodGap));
        final double housing = Economy.housing(s, content);
        out.put(Need.HOUSING, MathUtil.clamp((s.population + 2 - housing) / 3.0, 0, 1));
        out.put(Need.DEFENSE, MathUtil.clamp(1 - Economy.defense(s, content) / Math.max(1, s.population * 0.5), 0, 1));
        out.put(Need.PRODUCTION, (s.need(Resource.WOOD) + s.need(Resource.STONE) + s.need(Resource.GOODS)) / 3.0);
        final SettlementTier next = s.tier.next();
        double prestige = 0.15;
        if (next != s.tier && s.levelOf("townhall") < next.minTownHallLevel)
        {
            prestige = 0.6;
        }
        out.put(Need.PRESTIGE, prestige);
        return out;
    }

    /** Highest number of buildings a settlement of this tier keeps. */
    public static int buildingCap(final SettlementTier tier)
    {
        return tier == SettlementTier.CITY ? 36 : tier.next().minBuildings + 6;
    }

    /** Level the next construction of this type reaches: an upgrade of the lowest existing one, or a new level 1. */
    public static int targetLevel(final Settlement s, final BuildingProfile p)
    {
        BuildingRecord lowest = null;
        for (final BuildingRecord b : s.buildings)
        {
            if (b.type.equals(p.type) && (lowest == null || b.level < lowest.level))
            {
                lowest = b;
            }
        }
        if (lowest == null)
        {
            return 1;
        }
        final int cap = maxLevel(s, p);
        if (lowest.level < cap)
        {
            return lowest.level + 1;
        }
        return p.repeatable ? 1 : lowest.level;
    }

    static int maxLevel(final Settlement s, final BuildingProfile p)
    {
        int cap = Math.min(p.maxLevel, s.tier.maxBuildingLevel);
        if (!"townhall".equals(p.type))
        {
            cap = Math.min(cap, Math.max(1, s.levelOf("townhall")));
        }
        return cap;
    }

    /** Applies a finished construction: level 1 is a new building, higher levels upgrade one at level - 1. */
    public static void apply(final Settlement s, final BuildingProfile p, final int level)
    {
        if (level > 1)
        {
            for (final BuildingRecord b : s.buildings)
            {
                if (b.type.equals(p.type) && b.level == level - 1)
                {
                    b.level = level;
                    return;
                }
            }
        }
        s.buildings.add(new BuildingRecord(p.type, Math.max(1, level)));
    }

    public Choice choose(final Settlement s)
    {
        final Map<Need, Double> needs = needs(s, content);
        final SettlementTier tier = s.tier;
        // Outposts (spec 05 s2; design 5.6): at most buildingCap counted huts, only allowed ones, each to its level cap.
        final boolean outpost = Outposts.isOutpost(s);
        final Outposts.Settings os = Outposts.settings;
        final int counted = outpost ? Outposts.countedHuts(s) : 0;
        // Spec 10 site tiers (design 3.3): a minor settlement plans no new counted hut at its cap.
        final int siteCounted = !outpost && siteCap >= 0 ? Outposts.countedHuts(s) : 0;
        // Design 5.6: the first counted hut follows the outpost's purpose (a guard tower, or the resource's hut).
        if (outpost && counted == 0 && firstHut != null && s.count(firstHut) == 0 && counted < os.buildingCap())
        {
            final BuildingProfile p = content.buildings.get(firstHut);
            if (p != null && SettlementTier.byId(p.minTier).ordinal() <= tier.ordinal() && s.buildings.size() < buildingCap(tier))
            {
                return new Choice(firstHut, 1, 1.0);
            }
        }
        Choice best = null;
        for (final BuildingProfile p : content.buildings.values())
        {
            if (SettlementTier.byId(p.minTier).ordinal() > tier.ordinal())
            {
                continue;
            }
            if (outpost && !Outposts.allowed(content, government, p.type))
            {
                continue;
            }
            // Religion (spec 07 Phase 2a): a temple only while Religion is on and the government has a state religion.
            if (Temples.TYPE.equals(p.type) && !Temples.plannable(content, government))
            {
                continue;
            }
            final int existing = s.count(p.type);
            final int target = targetLevel(s, p);
            final boolean isNew = existing == 0 || (target == 1 && p.repeatable);
            if (!isNew && target <= minLevelOf(s, p.type))
            {
                continue;
            }
            if (isNew && s.buildings.size() >= buildingCap(tier))
            {
                continue;
            }
            if (outpost && isNew && Outposts.counts(p.type, false) && counted >= os.buildingCap())
            {
                continue;
            }
            if (!outpost && siteCap >= 0 && isNew && Outposts.counts(p.type, false) && siteCounted >= siteCap)
            {
                continue;
            }
            if (!isNew && target > maxLevel(s, p))
            {
                continue;
            }
            if (outpost && target > Outposts.levelCap(content, government, p.type, os))
            {
                continue;
            }
            final double score = score(p, target, needs);
            if (score > 0 && (best == null || score > best.score() || (score == best.score() && p.type.compareTo(best.type()) < 0)))
            {
                best = new Choice(p.type, target, MathUtil.round2(score));
            }
        }
        return best;
    }

    private static int minLevelOf(final Settlement s, final String type)
    {
        int min = Integer.MAX_VALUE;
        for (final BuildingRecord b : s.buildings)
        {
            if (b.type.equals(type))
            {
                min = Math.min(min, b.level);
            }
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    double score(final BuildingProfile p, final int targetLevel, final Map<Need, Double> needs)
    {
        double sum = 0;
        final double food = p.produces.getOrDefault("food", 0.0);
        final double prod = p.produces.getOrDefault("wood", 0.0) + p.produces.getOrDefault("stone", 0.0)
            + p.produces.getOrDefault("ore", 0.0) + p.produces.getOrDefault("goods", 0.0);
        sum += helps(Need.FOOD, food, needs);
        sum += helps(Need.HOUSING, p.housingPerLevel, needs);
        sum += helps(Need.DEFENSE, p.defensePerLevel, needs);
        sum += helps(Need.PRODUCTION, prod, needs);
        sum += helps(Need.PRESTIGE, p.prestigePerLevel + ("townhall".equals(p.type) ? 1 : 0), needs);
        final double cost = Math.max(1, p.buildPoints * targetLevel);
        return sum / (cost / 5.0);
    }

    private double helps(final Need n, final double perLevel, final Map<Need, Double> needs)
    {
        if (perLevel <= 0)
        {
            return 0;
        }
        return weights.get(n) * needs.getOrDefault(n, 0.0) * (1 + 0.2 * perLevel);
    }

    public Map<Need, Double> weights()
    {
        return weights;
    }
}
