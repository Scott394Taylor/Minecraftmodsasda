package com.aexm.colonynations.sim;

import com.aexm.colonynations.data.BuildingProfile;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.MathUtil;

import java.util.EnumMap;
import java.util.Map;

import static com.aexm.colonynations.sim.EconomyRules.*;

/**
 * One abstract economy day for one settlement (spec A4, formulas in docs/02 with worked examples).
 * Pure Java: no world access, so it runs for every settlement at a cost of microseconds, and it is the same code
 * the 100-day soak test measures.
 */
public final class Economy
{
    private Economy()
    {
    }

    /**
     * Production per day by resource (before morale): sum over buildings of produces[r] * level * culture bonus *
     * faction role multiplier (docs/factions/design.md section 12.5).
     */
    public static Map<Resource, Double> production(final Settlement s, final Content content, final CultureDef culture)
    {
        final Map<Resource, Double> out = new EnumMap<>(Resource.class);
        for (final BuildingRecord b : s.buildings)
        {
            final BuildingProfile p = content.buildings.get(b.type);
            if (p == null || b.level <= 0)
            {
                continue;
            }
            p.produces.forEach((rid, perLevel) -> {
                final Resource r = Resource.byId(rid);
                if (r != null)
                {
                    out.merge(r, perLevel * b.level, Double::sum);
                }
            });
        }
        if (culture != null)
        {
            culture.resourceBonus.forEach((rid, mult) -> {
                final Resource r = Resource.byId(rid);
                if (r != null && out.containsKey(r))
                {
                    out.put(r, out.get(r) * mult);
                }
            });
        }
        // Factions module 02 Phase 3: the settlement's role in its faction, scaled by connectivity (1 without a role).
        out.replaceAll((r, v) -> v * com.aexm.colonynations.faction.Network.roleMultiplier(content, s, r));
        return out;
    }

    public static Map<Resource, Double> consumption(final Settlement s)
    {
        final Map<Resource, Double> out = new EnumMap<>(Resource.class);
        out.put(Resource.FOOD, s.population * FOOD_PER_CITIZEN);
        out.put(Resource.GOODS, s.population * GOODS_PER_CITIZEN);
        out.put(Resource.LUXURY, s.population * LUXURY_PER_CITIZEN);
        out.put(Resource.WOOD, s.totalLevels() * WOOD_UPKEEP_PER_LEVEL);
        out.put(Resource.STONE, s.totalLevels() * STONE_UPKEEP_PER_LEVEL);
        return out;
    }

    public static double housing(final Settlement s, final Content content)
    {
        double h = 0;
        for (final BuildingRecord b : s.buildings)
        {
            final BuildingProfile p = content.buildings.get(b.type);
            if (p != null)
            {
                h += p.housingPerLevel * b.level;
            }
        }
        return h;
    }

    public static double defense(final Settlement s, final Content content)
    {
        double d = 0;
        for (final BuildingRecord b : s.buildings)
        {
            final BuildingProfile p = content.buildings.get(b.type);
            if (p != null)
            {
                d += p.defensePerLevel * b.level;
            }
        }
        return d;
    }

    public static double storageCap(final Settlement s)
    {
        return STORAGE_BASE + STORAGE_PER_LEVEL * s.totalLevels() + STORAGE_PER_WAREHOUSE_LEVEL * s.levelOf("warehouse");
    }

    /** Morale multiplier on production: 0.5 at morale 0, 1.0 at morale 100. */
    public static double moraleFactor(final double morale)
    {
        return 0.5 + MathUtil.clamp(morale, 0, 100) / 200.0;
    }

    /**
     * Runs one day. Order: produce, consume, cap stock, needs/surplus, morale, population, construction, tier.
     * {@code extraMorale} carries morale effects from outside (treaties, festivals, projects): a flat bonus on the
     * morale target.
     */
    /**
     * Outside multipliers on a simulated day (Government Phase 2 policies, docs/government/design.md section 11):
     * each is a fraction added to 1 (production 0.1 = +10% output; build = construction speed; consumption = food use).
     */
    public record Mods(double production, double build, double consumption, double growth)
    {
        public static final Mods NONE = new Mods(0, 0, 0, 0);

        public Mods(final double production, final double build, final double consumption)
        {
            this(production, build, consumption, 0);
        }
    }

    public static DayReport simulateDay(final Settlement s, final Content content, final CultureDef culture,
                                        final BuildPlanner planner, final double extraMorale)
    {
        return simulateDay(s, content, culture, planner, extraMorale, Mods.NONE);
    }

    public static DayReport simulateDay(final Settlement s, final Content content, final CultureDef culture,
                                        final BuildPlanner planner, final double extraMorale, final Mods mods)
    {
        final DayReport report = new DayReport();
        report.tierBefore = s.tier;
        report.populationBefore = s.population;

        final double mf = moraleFactor(s.morale);
        final Map<Resource, Double> prod = production(s, content, culture);
        final Map<Resource, Double> cons = consumption(s);
        final double cap = storageCap(s);

        boolean starving = false;
        for (final Resource r : Resource.values())
        {
            final double p = prod.getOrDefault(r, 0.0) * mf * Math.max(0, 1 + mods.production());
            final double c = cons.getOrDefault(r, 0.0) * (r == Resource.FOOD ? Math.max(0, 1 + mods.consumption()) : 1);
            double stock = s.stock(r) + p - c;
            if (r == Resource.FOOD && stock < 0)
            {
                starving = true;
            }
            stock = MathUtil.clamp(stock, 0, cap);
            s.setStock(r, MathUtil.round2(stock));

            final double buffer = c * BUFFER_DAYS;
            final double need = buffer <= 0 ? 0 : MathUtil.clamp((buffer - stock) / buffer, 0, 1);
            final double surplus = Math.max(0, stock - c * SURPLUS_DAYS);
            s.lastNeed.put(r.id(), MathUtil.round2(need));
            s.lastSurplus.put(r.id(), MathUtil.round2(surplus));
            s.lastOutput.put(r.id(), MathUtil.round2(p));
        }

        // Morale target (docs/02): 60 base, +20 food secure, -40 starving, housing +-, luxury +5, outside effects.
        final double housing = housing(s, content);
        double target = 60;
        target += 20 * (1 - s.need(Resource.FOOD));
        if (starving)
        {
            target -= 40;
        }
        target += s.population <= housing ? 10 : -15;
        if (s.need(Resource.LUXURY) < 0.5)
        {
            target += 5;
        }
        target += extraMorale;
        target = MathUtil.clamp(target, 0, 100);
        s.morale = MathUtil.round2(s.morale + (target - s.morale) * MORALE_INERTIA);

        // Population.
        if (starving)
        {
            s.famineDays++;
            report.famine = true;
        }
        else
        {
            s.famineDays = 0;
        }
        s.lowMoraleDays = s.morale < LOW_MORALE ? s.lowMoraleDays + 1 : 0;

        // Outposts (spec 05 s1, design section 6): an outpost stops growing at its population cap (spec default 8).
        final int popCap = com.aexm.colonynations.outpost.Outposts.populationCap(s);
        if (s.famineDays > FAMINE_GRACE_DAYS)
        {
            s.population -= Math.max(1, (int) Math.round(s.population * FAMINE_LOSS));
            report.notes.add("famine");
        }
        else if (s.lowMoraleDays > LOW_MORALE_DAYS)
        {
            s.population -= Math.max(1, (int) Math.round(s.population * EMIGRATION));
            report.notes.add("emigration");
        }
        else if (!starving && s.population < housing && s.population < popCap && s.stock(Resource.FOOD) >= cons.getOrDefault(Resource.FOOD, 0.0) * 3)
        {
            // Government Phase 7 part 3c: metics (resident foreigners) add to growth (mods.growth, design section 27).
            s.growthAccumulator += (Math.max(0.25, s.population) * GROWTH_RATE * (s.morale / 100.0) + 0.05) * Math.max(0, 1 + mods.growth());
            while (s.growthAccumulator >= 1 && s.population < housing && s.population < popCap)
            {
                s.growthAccumulator -= 1;
                s.population++;
            }
        }
        s.population = Math.max(0, s.population);
        s.defense = MathUtil.round2(defense(s, content));

        // Outposts (spec 05, design 9.3 and 19, D-O109): while the module runs, a depopulated outpost is abandoned at the next
        // dawn by Fates.dawn (people and stores home, history, event) instead of turning into a ruin here.
        if (s.population < ABANDON_POPULATION && s.state != SettlementState.RUIN
            && !(com.aexm.colonynations.outpost.Outposts.isOutpost(s) && com.aexm.colonynations.outpost.Outposts.settings.enabled()))
        {
            s.state = SettlementState.RUIN;
            report.abandoned = true;
        }

        // Construction.
        if (s.state != SettlementState.RUIN && planner != null)
        {
            construct(s, content, planner, report, mods.build());
        }

        s.tier = tierFor(s, s.tier);
        report.tierAfter = s.tier;
        report.populationAfter = s.population;
        return report;
    }

    private static void construct(final Settlement s, final Content content, final BuildPlanner planner, final DayReport report, final double build)
    {
        if (s.building == null)
        {
            final BuildPlanner.Choice choice = planner.choose(s);
            if (choice == null)
            {
                return;
            }
            s.building = choice.type();
            s.buildProgress = 0;
            report.startedBuilding = choice.type();
        }
        final BuildingProfile p = content.buildings.get(s.building);
        if (p == null)
        {
            s.building = null;
            return;
        }
        // Factions module 02 Phase 3: knowledge shared in the faction speeds building (0 without a network).
        s.buildProgress += (BUILD_POINTS_BASE + BUILD_POINTS_PER_BUILDER_LEVEL * s.levelOf("builder")) * (1 + Math.max(0, s.knowledgeBonus))
            * Math.max(0, 1 + build);
        final int targetLevel = BuildPlanner.targetLevel(s, p);
        final double cost = p.buildPoints * targetLevel;
        if (s.buildProgress >= cost)
        {
            BuildPlanner.apply(s, p, targetLevel);
            report.completedBuilding = s.building;
            report.completedLevel = targetLevel;
            s.building = null;
            s.buildProgress = 0;
        }
    }

    /** Tier with hysteresis: rise when all minimums of the next tier are met; fall below 70% of the current minimum. */
    public static SettlementTier tierFor(final Settlement s, final SettlementTier current)
    {
        SettlementTier t = current;
        while (t != SettlementTier.CITY)
        {
            final SettlementTier next = t.next();
            if (s.population >= next.minPopulation && s.buildings.size() >= next.minBuildings && s.levelOf("townhall") >= next.minTownHallLevel)
            {
                t = next;
            }
            else
            {
                break;
            }
        }
        while (t != SettlementTier.HAMLET && s.population < t.minPopulation * 0.7)
        {
            t = t.previous();
        }
        return t;
    }
}
