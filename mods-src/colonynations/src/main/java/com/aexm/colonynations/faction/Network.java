package com.aexm.colonynations.faction;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.SettlementRoleDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.sim.EconomyRules;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The faction network (spec 02 section 2 and 2.1; docs/factions/design.md section 12). Pure logic, unit-tested.
 * <pre>
 *   link quality   q(a,b) = H / (H + e) x (0.5 if the route passes an Unfriendly faction's settlement)
 *                                       x (0.8 if it passes any other faction's settlement)
 *                  e      = straight-line distance x (0.5 with an open faction road between a and b)
 *                  a route passing a Hostile faction's settlement is blocked (no link)
 *   connectivity   C(s) = 100 x the best product of link qualities over any path from s to the capital; C(capital) = 100
 *   cut off        no unblocked path to the capital (C = 0)
 * </pre>
 * "Passes" means the straight segment between the two settlements comes within (that settlement's radius +
 * {@code zoneBlocks}) of the other faction's settlement. This stands in for territory until spec 03 adds borders.
 * Network effects (freight, migration, knowledge, roles) scale with C / 100 and stop for cut-off settlements.
 */
public final class Network
{
    private Network()
    {
    }

    /** Every tunable number (config section {@code factions}, "network" keys). */
    public record Settings(double halfDistance, double roadFactor, double dangerFactor, double foreignFactor, double zoneBlocks,
                           double freightShare, double migrationChance, double knowledgePerLevel, double knowledgeMax,
                           double reinforcementShare, double cutOffMorale, double cutOffStability, boolean aiRoads,
                           double roadStonePer100, double roadWoodPer100, double roadBlocksPerDay, double maxRoadBlocks)
    {
        public static Settings defaults()
        {
            return new Settings(1000, 0.5, 0.5, 0.8, 200, 0.25, 0.25, 0.02, 0.2, 0.25, 1.0, 0.25, true, 5, 2, 200, 2000);
        }
    }

    /** What the network did on its last day, per faction (shown in the Faction panel). */
    public static final class Stats
    {
        public long day = -1;
        public double freight;
        public int migrants;
        public int cutOff;
        public int roads;
        public int knowledge;
    }

    public record Link(String a, String b, double distance, boolean road, boolean danger, boolean foreign, boolean blocked, double quality)
    {
    }

    public enum ChangeType
    {
        CUT_OFF,
        RECONNECTED,
        ROAD_STARTED,
        ROAD_BUILT,
        ROAD_CUT,
        MIGRATED
    }

    /** {@code a} and {@code b} are settlement ids (b may be null). */
    public record Change(ChangeType type, String faction, String a, String b)
    {
    }

    // ------------------------------------------------------------------------------------------------ geometry

    /** Distance from point p to the segment a-b on the x-z plane. */
    public static double segmentDistance(final double px, final double pz, final double ax, final double az, final double bx, final double bz)
    {
        final double dx = bx - ax;
        final double dz = bz - az;
        final double len2 = dx * dx + dz * dz;
        double t = len2 == 0 ? 0 : ((px - ax) * dx + (pz - az) * dz) / len2;
        t = Math.max(0, Math.min(1, t));
        final double cx = ax + t * dx;
        final double cz = az + t * dz;
        return Math.hypot(px - cx, pz - cz);
    }

    private static double distance(final Settlement a, final Settlement b)
    {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    // ------------------------------------------------------------------------------------------------ links

    /** The faction's standing settlements, the capital first. */
    public static List<Settlement> nodes(final WorldState state, final Nation n)
    {
        final List<Settlement> out = new ArrayList<>(Factions.holdings(state, n));
        out.sort((x, y) -> x.id.equals(n.capital) ? -1 : y.id.equals(n.capital) ? 1 : 0);
        return out;
    }

    public static FactionRoad road(final Nation n, final String a, final String b)
    {
        for (final FactionRoad r : n.roads)
        {
            if (r.joins(a, b))
            {
                return r;
            }
        }
        return null;
    }

    /** The standing of faction {@code n} toward {@code other}: NEUTRAL when they have no relation. */
    static Standing standing(final WorldState state, final Nation n, final Nation other, final long day)
    {
        final Relation r = state.relation(n.id, other.id);
        return r == null ? Standing.NEUTRAL : Relations.standing(r, day);
    }

    /** The link between two settlements of faction {@code n} (same dimension), with what lies on the way. */
    public static Link link(final WorldState state, final Nation n, final Settlement a, final Settlement b, final Settings cfg, final long day)
    {
        final double d = distance(a, b);
        final FactionRoad r = road(n, a.id, b.id);
        final boolean road = r != null && r.open(day);
        boolean danger = false;
        boolean foreign = false;
        boolean blocked = false;
        for (final Settlement o : state.settlements.values())
        {
            if (o == a || o == b || o.state == SettlementState.RUIN || o.nation == null || o.nation.equals(n.id) || o.dimension == null
                || !o.dimension.equals(a.dimension))
            {
                continue;
            }
            if (segmentDistance(o.x, o.z, a.x, a.z, b.x, b.z) > o.radius + cfg.zoneBlocks())
            {
                continue;
            }
            final Nation other = state.nation(o.nation);
            if (other == null || other.ended())
            {
                continue;
            }
            final Standing st = standing(state, n, other, day);
            if (st == Standing.HOSTILE)
            {
                blocked = true;
            }
            else if (st == Standing.UNFRIENDLY)
            {
                danger = true;
            }
            else
            {
                foreign = true;
            }
        }
        final double e = d * (road ? cfg.roadFactor() : 1.0);
        double q = cfg.halfDistance() / (cfg.halfDistance() + e);
        if (danger)
        {
            q *= cfg.dangerFactor();
        }
        if (foreign)
        {
            q *= cfg.foreignFactor();
        }
        return new Link(a.id, b.id, d, road, danger, foreign, blocked, blocked ? 0 : q);
    }

    /** Every link between the faction's settlements in the same dimension. */
    public static List<Link> links(final WorldState state, final Nation n, final Settings cfg, final long day)
    {
        final List<Settlement> nodes = nodes(state, n);
        final List<Link> out = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++)
        {
            for (int j = i + 1; j < nodes.size(); j++)
            {
                final Settlement a = nodes.get(i);
                final Settlement b = nodes.get(j);
                if (a.dimension != null && a.dimension.equals(b.dimension))
                {
                    out.add(link(state, n, a, b, cfg, day));
                }
            }
        }
        return out;
    }

    /**
     * Connectivity of every settlement of the faction, 0 to 100 (2 decimals). Best-path search (Dijkstra on the
     * product of link qualities); blocked links are skipped. A faction without a standing capital gets 0 everywhere.
     */
    public static Map<String, Double> connectivity(final WorldState state, final Nation n, final Settings cfg, final long day)
    {
        final List<Settlement> nodes = nodes(state, n);
        final Map<String, Double> best = new LinkedHashMap<>();
        for (final Settlement s : nodes)
        {
            best.put(s.id, 0.0);
        }
        final Settlement cap = state.settlement(n.capital);
        if (cap == null || !best.containsKey(cap.id))
        {
            return best;
        }
        final Map<String, List<Link>> adj = new HashMap<>();
        for (final Link l : links(state, n, cfg, day))
        {
            if (!l.blocked())
            {
                adj.computeIfAbsent(l.a(), k -> new ArrayList<>()).add(l);
                adj.computeIfAbsent(l.b(), k -> new ArrayList<>()).add(l);
            }
        }
        final Map<String, Double> score = new HashMap<>();
        score.put(cap.id, 1.0);
        final Set<String> done = new HashSet<>();
        while (true)
        {
            String next = null;
            double nextScore = -1;
            for (final Map.Entry<String, Double> e : score.entrySet())
            {
                if (!done.contains(e.getKey()) && (e.getValue() > nextScore || (e.getValue() == nextScore && e.getKey().compareTo(next) < 0)))
                {
                    next = e.getKey();
                    nextScore = e.getValue();
                }
            }
            if (next == null)
            {
                break;
            }
            done.add(next);
            for (final Link l : adj.getOrDefault(next, List.of()))
            {
                final String other = l.a().equals(next) ? l.b() : l.a();
                final double via = nextScore * l.quality();
                if (!done.contains(other) && via > score.getOrDefault(other, 0.0))
                {
                    score.put(other, via);
                }
            }
        }
        for (final Map.Entry<String, Double> e : score.entrySet())
        {
            best.put(e.getKey(), MathUtil.round2(100 * e.getValue()));
        }
        return best;
    }

    /**
     * Stores connectivity and the cut-off flag on the faction's settlements and reports settlements that became cut off
     * or reconnected. Called every day and whenever a road opens or is cut.
     */
    public static List<Change> recompute(final WorldState state, final Nation n, final Settings cfg, final long day)
    {
        final List<Change> out = new ArrayList<>();
        for (final Map.Entry<String, Double> e : connectivity(state, n, cfg, day).entrySet())
        {
            final Settlement s = state.settlement(e.getKey());
            final boolean was = s.cutOff;
            final boolean first = s.connectivity < 0;
            s.connectivity = e.getValue();
            s.cutOff = s.connectivity <= 0;
            if (!s.cutOff)
            {
                s.cutOffDays = 0;
            }
            if (s.cutOff && !was)
            {
                out.add(new Change(ChangeType.CUT_OFF, n.id, s.id, null));
                Factions.record(n, day, FactionEvent.CUT_OFF, s.name, null);
            }
            else if (!s.cutOff && was && !first)
            {
                out.add(new Change(ChangeType.RECONNECTED, n.id, s.id, null));
                Factions.record(n, day, FactionEvent.RECONNECTED, s.name, null);
            }
        }
        return out;
    }

    /** Clears the network fields of a settlement that left a faction or was lost. */
    public static void clear(final Settlement s)
    {
        s.connectivity = -1;
        s.cutOff = false;
        s.cutOffDays = 0;
        s.role = null;
        s.knowledgeBonus = 0;
    }

    /**
     * Clears the network fields of every settlement that is not a standing holding of a faction that has not ended
     * (it left, its faction ended, or it is a ruin). Returns how many were cleared.
     */
    public static int clearOrphans(final WorldState state)
    {
        final Set<String> held = new HashSet<>();
        for (final Nation n : state.nations.values())
        {
            if (!n.ended())
            {
                for (final Settlement s : Factions.holdings(state, n))
                {
                    if (n.id.equals(s.nation))
                    {
                        held.add(s.id);
                    }
                }
            }
        }
        int cleared = 0;
        for (final Settlement s : state.settlements.values())
        {
            if (!held.contains(s.id) && (s.connectivity >= 0 || s.cutOff || s.role != null || s.knowledgeBonus != 0))
            {
                clear(s);
                cleared++;
            }
        }
        return cleared;
    }

    // ------------------------------------------------------------------------------------------------ roads

    /** Removes the road between a and b (bandits, war, a lost settlement) and recomputes. Returns false if none. */
    public static boolean cutRoad(final WorldState state, final Nation n, final String a, final String b, final Settings cfg, final long day,
                                  final List<Change> out)
    {
        final FactionRoad r = road(n, a, b);
        if (r == null)
        {
            return false;
        }
        n.roads.remove(r);
        out.add(new Change(ChangeType.ROAD_CUT, n.id, a, b));
        Factions.record(n, day, FactionEvent.ROAD_CUT, name(state, a), name(state, b));
        out.addAll(recompute(state, n, cfg, day));
        return true;
    }

    /** Roads whose settlements are no longer both standing holdings of the faction are dropped. */
    static void pruneRoads(final WorldState state, final Nation n)
    {
        final Set<String> ids = new HashSet<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            ids.add(s.id);
        }
        n.roads.removeIf(r -> !ids.contains(r.a) || !ids.contains(r.b));
    }

    /** Stone and wood a road of {@code distance} blocks costs. */
    public static double[] roadCost(final double distance, final Settings cfg)
    {
        return new double[] {MathUtil.round2(cfg.roadStonePer100() * distance / 100.0), MathUtil.round2(cfg.roadWoodPer100() * distance / 100.0)};
    }

    /** Days a road of {@code distance} blocks takes to build (at least 1). */
    public static int roadDays(final double distance, final Settings cfg)
    {
        return (int) Math.max(1, Math.ceil(distance / cfg.roadBlocksPerDay() - 1e-9));
    }

    /**
     * An AI faction plans its next road (one at a time): the shortest unblocked link without a road, no longer than
     * {@code maxRoadBlocks} (times the faction's build_road goal weight), with one end already on the capital's road
     * network (the capital itself counts). The cost is paid from the capital's stock if it is simulated and has
     * enough, else nothing is built.
     */
    static FactionRoad planRoad(final WorldState state, final Nation n, final Settings cfg, final long day, final Predicate<Settlement> simulated)
    {
        return planRoad(state, n, cfg, day, simulated, 1.0);
    }

    /** Same; {@code reach} (the faction's build_road goal weight) scales the longest road it will build. */
    static FactionRoad planRoad(final WorldState state, final Nation n, final Settings cfg, final long day, final Predicate<Settlement> simulated,
                                final double reach)
    {
        for (final FactionRoad r : n.roads)
        {
            if (!r.open(day))
            {
                return null;
            }
        }
        final Settlement cap = state.settlement(n.capital);
        if (cap == null || !simulated.test(cap))
        {
            return null;
        }
        final Set<String> onNetwork = new HashSet<>();
        onNetwork.add(cap.id);
        boolean grew = true;
        while (grew)
        {
            grew = false;
            for (final FactionRoad r : n.roads)
            {
                if (onNetwork.contains(r.a) != onNetwork.contains(r.b))
                {
                    onNetwork.add(r.a);
                    onNetwork.add(r.b);
                    grew = true;
                }
            }
        }
        Link pick = null;
        for (final Link l : links(state, n, cfg, day))
        {
            if (l.blocked() || l.road() || road(n, l.a(), l.b()) != null || l.distance() > cfg.maxRoadBlocks() * reach
                || onNetwork.contains(l.a()) == onNetwork.contains(l.b()))
            {
                continue;
            }
            if (pick == null || l.distance() < pick.distance() || (l.distance() == pick.distance() && (l.a() + l.b()).compareTo(pick.a() + pick.b()) < 0))
            {
                pick = l;
            }
        }
        if (pick == null)
        {
            return null;
        }
        final double[] cost = roadCost(pick.distance(), cfg);
        if (cap.stock(Resource.STONE) < cost[0] || cap.stock(Resource.WOOD) < cost[1])
        {
            return null;
        }
        cap.setStock(Resource.STONE, MathUtil.round2(cap.stock(Resource.STONE) - cost[0]));
        cap.setStock(Resource.WOOD, MathUtil.round2(cap.stock(Resource.WOOD) - cost[1]));
        final FactionRoad road = new FactionRoad(pick.a(), pick.b(), day, day + roadDays(pick.distance(), cfg));
        n.roads.add(road);
        return road;
    }

    // ------------------------------------------------------------------------------------------------ the daily step

    /**
     * One day of the faction network: roads finish or start, connectivity is recomputed, cut-off settlements lose
     * morale and the faction Stability, then freight, migration, knowledge and roles. {@code simulated} tells which
     * settlements Colony Nations simulates (MineColonies is the truth for the others, which the network only measures).
     */
    public static List<Change> day(final WorldState state, final Content content, final Nation n, final Settings cfg, final long day,
                                   final Predicate<Settlement> simulated)
    {
        final List<Change> out = new ArrayList<>();
        pruneRoads(state, n);
        for (final FactionRoad r : n.roads)
        {
            if (r.open(day) && !r.announced)
            {
                r.announced = true;
                out.add(new Change(ChangeType.ROAD_BUILT, n.id, r.a, r.b));
                Factions.record(n, day, FactionEvent.ROAD_BUILT, name(state, r.a), name(state, r.b));
            }
        }
        if (n.isAi() && cfg.aiRoads())
        {
            final FactionRoad planned = planRoad(state, n, cfg, day, simulated, Goals.action(content, n, "build_road"));
            if (planned != null)
            {
                out.add(new Change(ChangeType.ROAD_STARTED, n.id, planned.a, planned.b));
            }
        }
        out.addAll(recompute(state, n, cfg, day));

        final Stats stats = new Stats();
        stats.day = day;
        final List<Settlement> nodes = nodes(state, n);
        for (final Settlement s : nodes)
        {
            if (s.cutOff)
            {
                s.cutOffDays++;
                stats.cutOff++;
                // Outposts (spec 05, design 8.2): an outpost's garrison morale follows its own supply rule instead.
                if (simulated.test(s) && !Outposts.isOutpost(s))
                {
                    s.morale = MathUtil.round2(Math.max(0, s.morale - cfg.cutOffMorale()));
                }
            }
        }
        if (stats.cutOff > 0 && n.gov != null)
        {
            n.gov.stability = MathUtil.round2(MathUtil.clamp(n.gov.stability - cfg.cutOffStability() * stats.cutOff, 0, 100));
        }
        for (final FactionRoad r : n.roads)
        {
            if (r.open(day))
            {
                stats.roads++;
            }
        }
        stats.freight = freight(nodes, cfg, simulated);
        final Change moved = migrate(state, content, n, nodes, cfg, day, simulated);
        if (moved != null)
        {
            stats.migrants = 1;
            out.add(moved);
        }
        stats.knowledge = knowledge(nodes, cfg);
        // spec 10 Phase 5 part 3b: a research alliance raises the knowledge bonus by 10 % a level (overhaul design 8.12)
        final double research = com.aexm.colonynations.overhaul.diplomacy.Alliances.knowledgeFactor(state, n.id, day);
        if (research != 1.0)
        {
            for (final Settlement s : nodes)
            {
                s.knowledgeBonus = MathUtil.round2(s.knowledgeBonus * research);
            }
        }
        assignRoles(content, n, nodes);
        n.network = stats;
        return out;
    }

    // ------------------------------------------------------------------------------------------------ effects

    private static boolean connected(final Settlement s)
    {
        return !s.cutOff && s.connectivity > 0;
    }

    /** Stock below {@code BUFFER_DAYS} of consumption, as an amount (Economy's need is a 0..1 ratio). */
    static double needAmount(final Settlement s, final Resource r)
    {
        final double c = Economy.consumption(s).getOrDefault(r, 0.0);
        return Math.max(0, c * EconomyRules.BUFFER_DAYS - s.stock(r));
    }

    /**
     * Freight (spec 02 section 2): for each resource, connected simulated settlements offer
     * {@code freightShare x min(stock, surplus) x C / 100}; settlements short of a 7-day buffer receive in proportion
     * to their shortfall. Moved = min(offered, short). Returns the total moved.
     */
    static double freight(final List<Settlement> nodes, final Settings cfg, final Predicate<Settlement> simulated)
    {
        double total = 0;
        for (final Resource r : Resource.values())
        {
            final Map<Settlement, Double> offer = new LinkedHashMap<>();
            final Map<Settlement, Double> want = new LinkedHashMap<>();
            for (final Settlement s : nodes)
            {
                if (!connected(s) || !simulated.test(s))
                {
                    continue;
                }
                final double give = cfg.freightShare() * Math.min(s.stock(r), s.surplus(r)) * s.connectivity / 100.0;
                if (give > 0.01)
                {
                    offer.put(s, give);
                }
                else
                {
                    final double short_ = needAmount(s, r);
                    if (short_ > 0.01)
                    {
                        want.put(s, short_);
                    }
                }
            }
            final double offered = offer.values().stream().mapToDouble(Double::doubleValue).sum();
            final double wanted = want.values().stream().mapToDouble(Double::doubleValue).sum();
            final double moved = Math.min(offered, wanted);
            if (moved <= 0.01)
            {
                continue;
            }
            offer.forEach((s, v) -> s.setStock(r, MathUtil.round2(s.stock(r) - moved * v / offered)));
            want.forEach((s, v) -> s.setStock(r, MathUtil.round2(s.stock(r) + moved * v / wanted)));
            total += moved;
        }
        return MathUtil.round2(total);
    }

    /**
     * Migration (spec 02 section 2; abstract fallback, ground truth "Migration"): at most one citizen a day per
     * faction moves from the connected simulated settlement with the lowest morale that is unhappy (morale below 40)
     * or over its housing, to the connected simulated settlement with the most free housing and morale 50 or more.
     * Chance = migrationChance x C(from) / 100 x C(to) / 100, rolled from a seed of the day and the faction id.
     */
    static Change migrate(final WorldState state, final Content content, final Nation n, final List<Settlement> nodes, final Settings cfg,
                          final long day, final Predicate<Settlement> simulated)
    {
        Settlement from = null;
        Settlement to = null;
        double freeBest = 0;
        for (final Settlement s : nodes)
        {
            // Outposts (spec 05, design 6 and 19, D-O108): an outpost's people are its garrison; they come with the founding
            // and the staffing rule and never migrate in or out.
            if (!connected(s) || !simulated.test(s) || Outposts.isOutpost(s))
            {
                continue;
            }
            final double housing = Economy.housing(s, content);
            if (s.population >= 3 && (s.morale < 40 || s.population > housing) && (from == null || s.morale < from.morale))
            {
                from = s;
            }
            final double free = housing - s.population;
            if (s.morale >= 50 && free >= 1 && free > freeBest)
            {
                to = s;
                freeBest = free;
            }
        }
        if (from == null || to == null || from == to)
        {
            return null;
        }
        final double chance = cfg.migrationChance() * from.connectivity / 100.0 * to.connectivity / 100.0;
        final double roll = new Random(day * 1_000_003L + n.id.hashCode()).nextDouble();
        if (roll >= chance)
        {
            return null;
        }
        from.population--;
        to.population++;
        // Religion Phase 3 (spec 07, docs/religion/design.md 7.4 and 17): the migrant carries its religion.
        com.aexm.colonynations.religion.Spread.migrated(state, from, to, day);
        return new Change(ChangeType.MIGRATED, n.id, from.id, to.id);
    }

    /**
     * Knowledge (fallback for research sharing, ground truth "Knowledge"; R-F5): K = the highest library + school +
     * university levels among connected settlements; each connected settlement builds
     * {@code min(knowledgeMax, knowledgePerLevel x K x C / 100)} faster. Cut-off settlements get nothing. Returns K.
     */
    static int knowledge(final List<Settlement> nodes, final Settings cfg)
    {
        int k = 0;
        for (final Settlement s : nodes)
        {
            if (connected(s))
            {
                k = Math.max(k, Math.max(0, s.levelOf("library")) + Math.max(0, s.levelOf("school")) + Math.max(0, s.levelOf("university")));
            }
        }
        for (final Settlement s : nodes)
        {
            s.knowledgeBonus = connected(s) ? MathUtil.round2(Math.min(cfg.knowledgeMax(), cfg.knowledgePerLevel() * k * s.connectivity / 100.0)) : 0;
        }
        return k;
    }

    /** Score of a role for a settlement: sum of weight x level over its match list; -1 if a requirement is missing. */
    public static double roleScore(final SettlementRoleDef role, final Settlement s)
    {
        for (final Map.Entry<String, Integer> req : role.requires.entrySet())
        {
            if (s.levelOf(req.getKey()) < req.getValue())
            {
                return -1;
            }
        }
        double score = 0;
        for (final Map.Entry<String, Double> m : role.match.entrySet())
        {
            score += m.getValue() * Math.max(0, s.levelOf(m.getKey()));
        }
        return score;
    }

    /** The role a settlement takes: the capital role for the capital, else the assignable role with the best score > 0. */
    public static String bestRole(final Content content, final Settlement s, final boolean capital)
    {
        String best = null;
        double bestScore = 0;
        for (final SettlementRoleDef r : content.roles.values())
        {
            if (r.capitalOnly)
            {
                if (capital)
                {
                    return r.id;
                }
                continue;
            }
            if (!r.assignable || capital)
            {
                continue;
            }
            final double score = roleScore(r, s);
            if (score > bestScore || (score == bestScore && score > 0 && best != null && r.id.compareTo(best) < 0))
            {
                best = r.id;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * Roles (spec 02 section 2, "Specialization"). Simplification: chosen by Colony Nations from the buildings until
     * Government ministries pick them (Government Phase 3). A role set by another module (not assignable, e.g. outpost)
     * is kept.
     */
    static void assignRoles(final Content content, final Nation n, final List<Settlement> nodes)
    {
        for (final Settlement s : nodes)
        {
            final SettlementRoleDef current = s.role == null ? null : content.roles.get(s.role);
            if (current != null && !current.assignable)
            {
                continue;
            }
            s.role = bestRole(content, s, s.id.equals(n.capital));
        }
    }

    /**
     * Production multiplier of a settlement's role for one resource: 1 + (bonus - 1) x C / 100; 1 when it has no role,
     * no network value or is cut off. Used by {@link Economy#production}.
     */
    public static double roleMultiplier(final Content content, final Settlement s, final Resource r)
    {
        if (s.role == null || s.cutOff || s.connectivity <= 0)
        {
            return 1.0;
        }
        final SettlementRoleDef role = content.roles.get(s.role);
        if (role == null)
        {
            return 1.0;
        }
        final double bonus = role.bonus.getOrDefault(r.id(), 1.0);
        return 1 + (bonus - 1) * s.connectivity / 100.0;
    }

    /**
     * Reinforcement (spec 02 section 2): the guards connected faction settlements could send to {@code s}, as defence
     * points: sum over the other connected settlements t of reinforcementShare x defence(t) x q(t, s) x role factor
     * (fortress 1.5). A hook for war (Government Phases 4 and 5); shown in the Faction panel, no effect yet.
     */
    public static double reinforcement(final WorldState state, final Content content, final Nation n, final Settlement s, final Settings cfg,
                                       final long day)
    {
        if (!connected(s))
        {
            return 0;
        }
        double total = 0;
        for (final Settlement t : nodes(state, n))
        {
            if (t == s || !connected(t) || t.dimension == null || !t.dimension.equals(s.dimension))
            {
                continue;
            }
            final Link l = link(state, n, t, s, cfg, day);
            if (l.blocked())
            {
                continue;
            }
            final SettlementRoleDef role = t.role == null ? null : content.roles.get(t.role);
            total += cfg.reinforcementShare() * Math.max(0, t.defense) * l.quality() * (role == null ? 1.0 : role.reinforcement);
        }
        return MathUtil.round2(total);
    }

    private static String name(final WorldState state, final String id)
    {
        final Settlement s = state.settlement(id);
        return s == null || s.name == null ? id : s.name;
    }
}
