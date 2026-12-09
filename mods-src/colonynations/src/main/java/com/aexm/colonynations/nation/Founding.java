package com.aexm.colonynations.nation;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.data.SettlementTemplate;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.government.Climates;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.territory.ExpansionBorder;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.worldgen.SitePlanner;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Turns a planned site into an abstract settlement and puts it in a nation (spec A1-A3, docs/02 "Nations").
 * <ul>
 *     <li>Culture: weighted by {@code culture.weight * sum(matching biome tag weights)}; a culture with an avoided
 *         tag at the site gets 0; with no match at all it keeps 10% of its weight. No culture fits: no settlement.</li>
 *     <li>Nation: with chance {@code joinChance} (default 0.35) the site joins the nearest AI nation of the same
 *         culture whose capital is within {@code joinDistance} and that has fewer than {@code maxSettlements}
 *         (default 4); otherwise it founds a new nation and becomes its capital.</li>
 *     <li>Starting tier: Hamlet 60%, Village 30%, Town 10% (config); buildings from settlement_templates.</li>
 *     <li>Government (Government v2, spec 01): {@link Governments#found} from culture, climate, style pack and
 *         personalities; the settlement's climate comes from its biome tags ({@link Climates}).</li>
 * </ul>
 */
public final class Founding
{
    /**
     * @param tierFounding territory Phase 5 (spec 03 section 2.5): the government's expansion drive tier scales the reach
     *                     within which a new settlement joins a faction and how many it may hold
     *                     ({@code ExpansionDriveDef.founding})
     */
    public record Settings(double joinChance, int joinDistance, int maxSettlements, double villageChance, double townChance, int relationRadius,
                           boolean tierFounding)
    {
        public Settings(final double joinChance, final int joinDistance, final int maxSettlements, final double villageChance,
                        final double townChance, final int relationRadius)
        {
            this(joinChance, joinDistance, maxSettlements, villageChance, townChance, relationRadius, true);
        }

        public static Settings defaults()
        {
            return new Settings(0.35, 3000, 4, 0.30, 0.10, 3500);
        }
    }

    /**
     * How far (and how many settlements) a faction's founding reaches: its goals' found_settlement weight (spec 02,
     * 0.5 to 1.5) times its government's drive tier (spec 03 section 2.5: high 1.25, moderate 1, low (trade) 0.8, low
     * (consolidating) 0.75), kept within 0.4 to 1.6.
     */
    public static double foundingReach(final Content content, final Nation n, final Settings settings)
    {
        final double goals = com.aexm.colonynations.faction.Goals.reach(content, n);
        final double tier = settings.tierFounding() ? com.aexm.colonynations.territory.TerritoryInputs.drive(content, n).founding : 1.0;
        return Math.max(0.4, Math.min(1.6, goals * tier));
    }

    private Founding()
    {
    }

    public static CultureDef chooseCulture(final Content content, final Set<String> biomeTags, final SplittableRandom rng)
    {
        final Map<CultureDef, Double> weights = new LinkedHashMap<>();
        for (final CultureDef c : content.cultures.values())
        {
            if (c.avoidBiomeTags.stream().anyMatch(biomeTags::contains))
            {
                continue;
            }
            double match = 0;
            for (final var e : c.biomeTags.entrySet())
            {
                if (biomeTags.contains(e.getKey()))
                {
                    match += e.getValue();
                }
            }
            weights.put(c, c.weight * (match > 0 ? match : 0.1));
        }
        return Rng.weighted(rng, weights);
    }

    /**
     * Creates the abstract settlement (and its nation if new) in {@code state}. Returns the settlement, or null
     * if no culture fits the site's biome.
     */
    public static Settlement found(final WorldState state, final Content content, final SitePlanner.Site site,
                                   final String dimension, final int y, final Set<String> biomeTags, final Settings settings)
    {
        return found(state, content, site, dimension, y, biomeTags, settings, null);
    }

    /**
     * Founds a town for AI faction {@code forced} (spec 10 expansion, docs/overhaul/design.md 1.7, D-V164): the town takes
     * the faction's culture and joins it without the join roll. The caller has checked the region rules and the faction's
     * cap. Returns null if the faction's culture is unknown.
     */
    public static Settlement foundFor(final WorldState state, final Content content, final SitePlanner.Site site,
                                      final String dimension, final int y, final Set<String> biomeTags, final Settings settings,
                                      final Nation forced)
    {
        return forced == null ? null : found(state, content, site, dimension, y, biomeTags, settings, forced);
    }

    private static Settlement found(final WorldState state, final Content content, final SitePlanner.Site site,
                                    final String dimension, final int y, final Set<String> biomeTags, final Settings settings,
                                    final Nation forced)
    {
        final SplittableRandom rng = new SplittableRandom(site.roll());
        final CultureDef culture = forced == null ? chooseCulture(content, biomeTags, rng) : content.cultures.get(forced.culture);
        if (culture == null)
        {
            return null;
        }
        final NameList names = content.nameLists.get(culture.names);

        final Settlement s = new Settlement();
        s.id = state.newId("s");
        s.name = Names.settlement(names, rng);
        s.dimension = dimension;
        s.x = site.x();
        s.y = y;
        s.z = site.z();
        s.foundedDay = state.day;
        s.lastSimDay = state.day;
        s.state = SettlementState.ABSTRACT;
        s.leaderName = Names.leader(names, rng);

        s.climate = Climates.classify(content, biomeTags);

        final double tierRoll = rng.nextDouble();
        final SettlementTier tier = tierRoll < settings.townChance() ? SettlementTier.TOWN
            : tierRoll < settings.townChance() + settings.villageChance() ? SettlementTier.VILLAGE : SettlementTier.HAMLET;
        applyTemplate(s, content, tier);

        Nation nation = null;
        if (forced != null)
        {
            nation = forced;
            final String goal = com.aexm.colonynations.faction.Goals.driver(content, nation, "found_settlement");
            com.aexm.colonynations.faction.Factions.record(nation, state.day, com.aexm.colonynations.faction.FactionEvent.EXPANDED, s.name, goal);
        }
        else if (rng.nextDouble() < settings.joinChance())
        {
            nation = joinable(state, content, culture.id, s, settings);
            final String goal = nation == null ? null : com.aexm.colonynations.faction.Goals.driver(content, nation, "found_settlement");
            if (goal != null)
            {
                // Spec 02 section 4.1: the decision is logged in goal terms.
                com.aexm.colonynations.faction.Factions.record(nation, state.day, com.aexm.colonynations.faction.FactionEvent.EXPANDED, s.name, goal);
            }
        }
        if (nation == null)
        {
            nation = newNation(state, content, culture, names, s, rng, settings);
        }
        else if (com.aexm.colonynations.capital.Capitals.settings.enabled())
        {
            // Capitals (spec 08 section 2.1, docs/capitals/design.md 3.1, D-C9): a joiner never starts above its capital's
            // tier, population or building count. No random draw, so the rest of the founding stream is unchanged.
            com.aexm.colonynations.capital.Capitals.clampJoiner(s, state.settlement(nation.capital), content);
        }
        if (s.plannedStyle == null)
        {
            // A town that joins a nation builds in a style that suits the nation's government when its culture has one.
            s.plannedStyle = Governments.plannedStylePack(culture, nation.government == null ? null : content.governments.get(nation.government), s.id);
        }
        s.nation = nation.id;
        nation.settlements.add(s.id);
        state.settlements.put(s.id, s);
        return s;
    }

    /** Sets tier, buildings and starting stock from the tier's settlement template (also used by the GameTests). */
    public static void applyTemplate(final Settlement s, final Content content, final SettlementTier tier)
    {
        SettlementTemplate tpl = content.templates.get(tier.id());
        // Capitals (docs/capitals/risks-and-questions.md R-C22): a tier without a template (no "city" one ships) takes the
        // nearest lower tier's template instead of the hamlet one.
        for (SettlementTier t = tier; tpl == null && t != SettlementTier.HAMLET; t = t.previous())
        {
            tpl = content.templates.get(t.previous().id());
        }
        if (tpl == null)
        {
            tpl = content.templates.get(SettlementTier.HAMLET.id());
        }
        s.tier = tier;
        s.buildings.clear();
        if (tpl != null)
        {
            s.population = tpl.population;
            for (final SettlementTemplate.Entry e : tpl.buildings)
            {
                for (int i = 0; i < Math.max(1, e.count); i++)
                {
                    s.buildings.add(new BuildingRecord(e.type, Math.max(1, e.level)));
                }
            }
        }
        // A week of food and some materials, so a new settlement does not start in famine.
        s.setStock(Resource.FOOD, s.population * 7.0);
        s.setStock(Resource.WOOD, 20);
        s.setStock(Resource.STONE, 20);
        s.setStock(Resource.GOODS, s.population * 2.0);
    }

    /**
     * The AI nation of the same culture a new settlement joins: the one with the smallest distance / reach among those
     * whose capital is within joinDistance x reach and that hold fewer than maxSettlements x reach settlements. While the
     * expansion border is on, the site must lie inside the nation's expansion border instead of within joinDistance;
     * while spec 10's regions are on and the site lies in a region, the region rules decide instead (overhaul D-V17).
     * Reach comes from the nation's goals (Factions spec 02 Phase 4, design section 13.4): 0.5 to 1.5, 1 without goals.
     */
    private static Nation joinable(final WorldState state, final Content content, final String culture, final Settlement s, final Settings settings)
    {
        Nation best = null;
        double bestDist = Double.MAX_VALUE;
        for (final Nation n : state.nations.values())
        {
            // Spec 10 (overhaul design 9.1): no new town joins a minor faction (a Free City).
            if (!n.isAi() || n.ended() || n.minor || !culture.equals(n.culture))
            {
                continue;
            }
            final double reach = foundingReach(content, n, settings);
            if (n.settlements.size() >= Math.max(1, Math.round(settings.maxSettlements() * reach)))
            {
                continue;
            }
            final Settlement cap = state.settlement(n.capital);
            if (cap == null || !cap.dimension.equals(s.dimension))
            {
                continue;
            }
            // Spec 10 promises (overhaul design 8.10): an AI faction keeps its promise not to settle near another's border.
            if (com.aexm.colonynations.overhaul.diplomacy.Promises.forbids(state, n.id, s.dimension, s.x, s.z))
            {
                continue;
            }
            final double scaled;
            final RegionRules.Verdict verdict = RegionRules.settlement(state, n.id, s.dimension, s.x, s.z, s.id);
            if (verdict != null && verdict.decides())
            {
                // Spec 10 regions (overhaul design 1.2, D-V17): a faction takes a town in a neutral region next to one it
                // holds (or holding its outpost); among those, the one whose capital is nearest (distance / reach).
                if (!verdict.allowed())
                {
                    continue;
                }
                scaled = Math.hypot(cap.x - s.x, cap.z - s.z) / reach;
            }
            else if (ExpansionBorder.settings.enabled())
            {
                // Expansion border (docs/territory/expansion-border.md): the site must lie inside the faction's border;
                // among those, the one where it lies deepest (distance / limit) takes it. Replaces joinDistance.
                final ExpansionBorder.Zone zone = ExpansionBorder.zone(state, content, n, s.dimension, s.x, s.z, ExpansionBorder.Kind.SETTLEMENT);
                if (zone == null || !zone.inside())
                {
                    continue;
                }
                scaled = zone.limitBlocks() <= 0 ? 0 : zone.distanceBlocks() / zone.limitBlocks();
            }
            else
            {
                final double d = Math.hypot(cap.x - s.x, cap.z - s.z);
                if (d > settings.joinDistance() * reach)
                {
                    continue;
                }
                scaled = d / reach;
            }
            if (scaled < bestDist)
            {
                best = n;
                bestDist = scaled;
            }
        }
        return best;
    }

    private static Nation newNation(final WorldState state, final Content content, final CultureDef culture,
                                    final NameList names, final Settlement capital, final SplittableRandom rng,
                                    final Settings settings)
    {
        final Nation n = new Nation();
        n.id = state.newId("n");
        n.kind = NationKind.AI;
        n.culture = culture.id;
        n.name = capital.name;
        // The name-list form is only the fallback now: the government gives the form (a Kingdom is always a Monarchy).
        n.nameForm = Names.form(names, rng);
        // One draw, where the government used to be rolled, so every later roll of the founding stream is unchanged.
        final long govSeed = rng.nextLong();
        n.personalities = twoPersonalities(content, culture, rng);
        n.capital = capital.id;
        n.leaderName = capital.leaderName;
        n.leaderSeed = rng.nextLong();
        n.foundedDay = state.day;
        n.lastDecisionDay = state.day;
        // Government v2 (docs/government/design.md): style pack first, then the government from culture, climate,
        // style and personalities, then its traits, the leader's traits, the stats and the council.
        capital.plannedStyle = Governments.plannedStylePack(culture, null, capital.id);
        Governments.found(n, content, culture, capital.climate, capital.plannedStyle, names, govSeed, state.day);
        if (n.government == null && !content.governments.isEmpty())
        {
            n.government = content.governments.keySet().iterator().next();
        }
        state.nations.put(n.id, n);

        // AI nations whose capitals are within relationRadius know each other from the start (neighbours), so AI-to-AI
        // diplomacy (Phase 6) has its numbers ready. Farther nations meet later through discovery. This keeps the
        // number of relations proportional to the number of nations, not its square.
        final long r2 = (long) settings.relationRadius() * settings.relationRadius();
        for (final Nation other : state.nations.values())
        {
            final Settlement otherCap = state.settlement(other.capital);
            if (other == n || !other.isAi() || otherCap == null || !otherCap.dimension.equals(capital.dimension))
            {
                continue;
            }
            final long dx = otherCap.x - capital.x;
            final long dz = otherCap.z - capital.z;
            if (dx * dx + dz * dz <= r2)
            {
                final Relation r = state.relationOrCreate(n.id, other.id);
                r.base = Relations.base(n, other, content);
                n.knownBy.add(other.id);
                other.knownBy.add(n.id);
            }
        }
        return n;
    }

    /** Two personalities drawn by the culture's weights (also spec 10's Free Cities, overhaul design 4.3). */
    public static List<String> twoPersonalities(final Content content, final CultureDef culture, final SplittableRandom rng)
    {
        final Map<String, Double> pool = new LinkedHashMap<>();
        for (final String p : content.personalities.keySet())
        {
            pool.put(p, culture.personalities.getOrDefault(p, 0.5));
        }
        final List<String> out = new ArrayList<>();
        final String first = Rng.weighted(rng, pool);
        if (first != null)
        {
            out.add(first);
            pool.remove(first);
            // The second trait may not be one the first dislikes (no "Peaceful + Expansionist" contradictions).
            final var def = content.personalities.get(first);
            if (def != null)
            {
                def.dislikes.forEach(pool::remove);
            }
            final String second = Rng.weighted(rng, pool);
            if (second != null)
            {
                out.add(second);
            }
        }
        return out;
    }
}
