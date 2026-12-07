package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.OutpostBuildingsDef;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Names;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.EconomyRules;
import com.aexm.colonynations.territory.CapitalPath;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Outposts (Factions module 05, spec {@code docs/specs/factions/05_Outposts_Prompt.md}; docs/outposts/design.md), Phase 1a:
 * the settlement kind and record, the hut count, the founding requirements, the per-faction maximum, the cost and the
 * founding of a simulated outpost. Pure: no Minecraft classes; the server passes what it reads from the world through
 * {@link World}.
 *
 * <pre>
 *   maxOutposts = perSettlement x N_full + extra                     (design 3.3; spec: 1 and 1)
 *   emeralds    = base + perChunk x d + perOutpost x k               (design 3.4; game balance 40, 1.0, 20)
 *   d           = cost distance from the site's chunk to the parent's (CapitalPath; straight distance in chunks where
 *                 the corridor was never sampled), k = outposts the faction holds now
 * </pre>
 */
public final class Outposts
{
    /** {@link Settlement#kind} of an outpost, and its role id ({@code settlement_roles/outpost.json}, not assignable). */
    public static final String KIND = "outpost";
    public static final String ROLE = "outpost";
    /** The hub: MineColonies' Town Hall (design 5.5). */
    public static final String HUB = "townhall";
    /** Request-system helpers that do not count toward the cap (design 5.1, D-O9; MineColonies ids, ground-truth 8.4). */
    public static final Set<String> HELPERS = Set.of("postbox", "stash");
    /** Never allowed: recruits would break the population cap, and a Gate House claims chunks (design 5.4). */
    public static final Set<String> NEVER = Set.of("tavern", "gatehouse");
    /** Most chunks one cost-distance search may expand (design 3.2; about a 60-chunk radius). */
    public static final int PATH_NODES = 20000;

    private Outposts()
    {
    }

    /** Server config section {@code outposts} (design section 16): the spec's headline numbers. */
    public record Settings(boolean enabled, int buildingCap, int populationCap, int footprintChunks, int hubMaxLevel, double maxDistanceChunks,
                           double minForeignChunks, int perSettlement, int extra)
    {
        public static Settings defaults()
        {
            return new Settings(true, 3, 8, 2, 3, 30, 12, 1, 1);
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, buildingCap, populationCap, footprintChunks, hubMaxLevel, maxDistanceChunks, minForeignChunks, perSettlement, extra);
        }
    }

    /** Set by the server from the config each tick and when it loads; tests keep the defaults. */
    public static volatile Settings settings = Settings.defaults();

    // ------------------------------------------------------------------------------------------------ kind and record

    public static boolean isOutpost(final Settlement s)
    {
        return s != null && KIND.equals(s.kind);
    }

    public static OutpostRecord record(final WorldState state, final Settlement s)
    {
        return s == null ? null : state.outposts.get(s.id);
    }

    /** The faction's standing outposts (not ruins). */
    public static List<Settlement> outposts(final WorldState state, final Nation n)
    {
        final List<Settlement> out = new ArrayList<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (isOutpost(s))
            {
                out.add(s);
            }
        }
        return out;
    }

    /** The faction's standing settlements that are not outposts, the capital included ({@code N_full}, design 3.3). */
    public static List<Settlement> full(final WorldState state, final Nation n)
    {
        final List<Settlement> out = new ArrayList<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (!isOutpost(s))
            {
                out.add(s);
            }
        }
        return out;
    }

    /** Design 3.3: outposts are left out of N_full, or each one would raise the limit for the next (D-O6). */
    public static int maxOutposts(final Settings set, final int nFull)
    {
        return Math.max(0, set.perSettlement() * Math.max(0, nFull) + set.extra());
    }

    /** Design 3.4: emeralds to found an outpost at cost distance {@code d} while holding {@code held} outposts. */
    public static double cost(final OutpostRulesDef r, final double d, final int held)
    {
        return MathUtil.round2(Math.max(0, r.cost.base + r.cost.perChunk * Math.max(0, d) + r.cost.perOutpost * Math.max(0, held)));
    }

    // ------------------------------------------------------------------------------------------------ the hut count

    /** One building of a colony for the count: its MineColonies id and whether it has a parent building. */
    public record Hut(String type, boolean child)
    {
    }

    /**
     * Design 5.1: a top-level hut counts, level 0 included; the hub (Town Hall), child buildings (Barracks Towers belong to
     * their Barracks) and the post box and stash do not. Wall, gates and towers are not buildings, so they never appear.
     */
    public static boolean counts(final String type, final boolean child)
    {
        return type != null && !child && !HUB.equals(type) && !HELPERS.contains(type);
    }

    public static int countedHuts(final Collection<Hut> huts)
    {
        int n = 0;
        for (final Hut h : huts)
        {
            if (counts(h.type(), h.child()))
            {
                n++;
            }
        }
        return n;
    }

    /** The count of a simulated settlement: its building records are all top-level. */
    public static int countedHuts(final Settlement s)
    {
        int n = 0;
        for (final BuildingRecord b : s.buildings)
        {
            if (counts(b.type, false))
            {
                n++;
            }
        }
        return n;
    }

    /**
     * Counted huts as players see them: a real outpost's last count of its colony ({@code OutpostRecord.realHuts},
     * Phase 1b, level-0 huts included), else the simulated building list.
     */
    public static int huts(final WorldState state, final Settlement s)
    {
        final OutpostRecord r = state == null || s == null ? null : state.outposts.get(s.id);
        if (s != null && s.state == SettlementState.REAL && r != null && r.realHuts >= 0)
        {
            return r.realHuts;
        }
        return s == null ? 0 : countedHuts(s);
    }

    /** Whether an outpost of this government may hold the building (design 5.4); the hub always. */
    public static boolean allowed(final Content content, final String government, final String type)
    {
        if (HUB.equals(type))
        {
            return true;
        }
        if (type == null || NEVER.contains(type))
        {
            return false;
        }
        return content.outpostBuildings(government).entry(type) != null;
    }

    /** Highest level an outpost may build {@code type} to: the hub to {@code hubMaxLevel}, others to their list entry. */
    public static int levelCap(final Content content, final String government, final String type, final Settings set)
    {
        if (HUB.equals(type))
        {
            return Math.max(1, set.hubMaxLevel());
        }
        final OutpostBuildingsDef.Entry e = content.outpostBuildings(government).entry(type);
        return e == null ? 0 : e.maxLevel;
    }

    /** Population an outpost keeps (design section 6; spec default 8); unlimited for other settlements. */
    public static int populationCap(final Settlement s)
    {
        return isOutpost(s) ? Math.max(1, settings.populationCap()) : Integer.MAX_VALUE;
    }

    // ------------------------------------------------------------------------------------------------ founding

    /** Why a site is refused (design 3.1); each has a lang key {@code colonynations.outpost.fail.<id>}. */
    public enum Failure
    {
        DISABLED,
        ENDED,
        NO_CAPITAL,
        /** Phase 1a: a player's outpost is a real colony, founded with the charter from Phase 1b (design 3.5). */
        PLAYER_FACTION,
        NO_PARENT,
        TOO_FAR,
        TOO_CLOSE,
        FOREIGN_TERRITORY,
        LIMIT,
        CLAIMED,
        /** Phase 1a: settlers can leave only a simulated parent; a real colony sends them from Phase 1b (design 3.5 step 4). */
        PARENT_REAL,
        SETTLERS,
        MATERIALS,
        FUNDS;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }

        public String key()
        {
            return "colonynations.outpost.fail." + id();
        }
    }

    /** What the server reads from the world for the checks; every default means "nothing there" or "unknown". */
    public interface World
    {
        /** Cost distance from the settlement's chunk to the chunk (design 3.2); infinity when unknown. */
        default double costDistance(final Settlement from, final int chunkX, final int chunkZ)
        {
            return CapitalPath.INFINITY;
        }

        /** Lower bound of one chunk's cost (roads included), to skip settlements too far for any path. */
        default double minCost()
        {
            return 1.0;
        }

        /** The faction holding the chunk (spec 03), or null. */
        default String owner(final String dimension, final int chunkX, final int chunkZ)
        {
            return null;
        }

        default boolean contested(final String dimension, final int chunkX, final int chunkZ)
        {
            return false;
        }

        /** True when a MineColonies colony claims the chunk ({@code IColonyManager#getClaimData}, ground-truth section 1). */
        default boolean claimed(final String dimension, final int chunkX, final int chunkZ)
        {
            return false;
        }

        /** MineColonies' {@code initialColonySize}: the radius of a new colony's claim square (default 4). */
        default int claimRadius()
        {
            return 4;
        }
    }

    /** The site: block coordinates of the hub. */
    public record Site(String dimension, int x, int y, int z)
    {
        public int chunkX()
        {
            return x >> 4;
        }

        public int chunkZ()
        {
            return z >> 4;
        }
    }

    /**
     * The checks' result: failures (empty when the site is allowed), the parent (cheapest own settlement by cost distance,
     * or null), that distance and whether it is the straight-line fallback, outposts held, the maximum and the cost.
     */
    public record Check(List<Failure> failures, Settlement parent, double distance, boolean straight, int held, int max, double cost)
    {
        public boolean ok()
        {
            return failures.isEmpty();
        }
    }

    /** Straight distance in chunks between two block positions' chunks. */
    public static double chunkDistance(final int x1, final int z1, final int x2, final int z2)
    {
        final double dx = (x1 >> 4) - (x2 >> 4);
        final double dz = (z1 >> 4) - (z2 >> 4);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Design 3.2: cost distance between two chunks over {@code costs}, run to the end; infinity when no path is known. */
    public static double pathCost(final int fromX, final int fromZ, final int toX, final int toZ, final CapitalPath.Costs costs, final double minCost)
    {
        final CapitalPath p = new CapitalPath(fromX, fromZ, toX, toZ, costs, minCost, PATH_NODES);
        p.run(Long.MAX_VALUE);
        return p.result();
    }

    /** Design 3.1: every requirement, in the table's order. Reads only; {@link #found} applies an allowed founding. */
    public static Check check(final WorldState state, final Content content, final Nation n, final Site site, final Settings set, final World world,
                              final long day)
    {
        final OutpostRulesDef rules = content.outpostRules();
        final List<Failure> f = new ArrayList<>();
        if (!set.enabled())
        {
            f.add(Failure.DISABLED);
        }
        if (n.ended())
        {
            f.add(Failure.ENDED);
        }
        final Settlement capital = state.settlement(n.capital);
        if (capital == null || capital.state == SettlementState.RUIN || !n.id.equals(capital.nation))
        {
            f.add(Failure.NO_CAPITAL);
        }
        if (!n.isAi())
        {
            f.add(Failure.PLAYER_FACTION);
        }
        // Rule 2 (and 7): the cheapest own non-outpost settlement in the same dimension is the parent.
        Settlement parent = null;
        double distance = CapitalPath.INFINITY;
        boolean straight = false;
        boolean any = false;
        final double reach = set.maxDistanceChunks() / Math.max(1e-3, world.minCost());
        for (final Settlement s : full(state, n))
        {
            if (!site.dimension().equals(s.dimension))
            {
                continue;
            }
            any = true;
            final double line = chunkDistance(site.x(), site.z(), s.x, s.z);
            if (line > reach)
            {
                continue;
            }
            double d = world.costDistance(s, site.chunkX(), site.chunkZ());
            boolean fallback = false;
            if (Double.isInfinite(d) || Double.isNaN(d) || d < 0)
            {
                d = line;
                fallback = true;
            }
            if (d < distance || (d == distance && parent != null && s.id.compareTo(parent.id) < 0))
            {
                parent = s;
                distance = d;
                straight = fallback;
            }
        }
        if (!any)
        {
            f.add(Failure.NO_PARENT);
        }
        else if (parent == null || distance > set.maxDistanceChunks() + 1e-9)
        {
            f.add(Failure.TOO_FAR);
        }
        // Rule 3: straight distance to every other faction's settlement and outpost.
        for (final Settlement s : state.settlements.values())
        {
            if (n.id.equals(s.nation) || s.state == SettlementState.RUIN || !site.dimension().equals(s.dimension))
            {
                continue;
            }
            if (chunkDistance(site.x(), site.z(), s.x, s.z) < set.minForeignChunks())
            {
                f.add(Failure.TOO_CLOSE);
                break;
            }
        }
        // Rule 4: not in another faction's uncontested territory unless at war or a treaty allows it, over the footprint.
        final int r = Math.max(0, set.footprintChunks());
        outer:
        for (int dx = -r; dx <= r; dx++)
        {
            for (int dz = -r; dz <= r; dz++)
            {
                final int cx = site.chunkX() + dx;
                final int cz = site.chunkZ() + dz;
                final String owner = world.owner(site.dimension(), cx, cz);
                if (owner != null && !owner.equals(n.id) && !world.contested(site.dimension(), cx, cz) && !mayEnter(state, rules, n.id, owner, day))
                {
                    f.add(Failure.FOREIGN_TERRITORY);
                    break outer;
                }
            }
        }
        // Rule 5: the per-faction maximum.
        final int held = outposts(state, n).size();
        final int max = maxOutposts(set, full(state, n).size());
        if (held >= max)
        {
            f.add(Failure.LIMIT);
        }
        // Rule 6: MineColonies' whole claim square must be free, or the hub would join the colony that owns the chunk.
        if (!claimFree(world, site.dimension(), site.chunkX(), site.chunkZ()))
        {
            f.add(Failure.CLAIMED);
        }
        // Rule 8: settlers, materials and emeralds.
        final double cost = cost(rules, Double.isInfinite(distance) ? 0 : distance, held);
        if (parent != null)
        {
            if (parent.state != SettlementState.ABSTRACT || parent.playerOwned)
            {
                f.add(Failure.PARENT_REAL);
            }
            else
            {
                final int settlers = rules.settlers.total();
                if (parent.population - settlers < rules.settlers.parentKeeps)
                {
                    f.add(Failure.SETTLERS);
                }
                if (parent.stock(Resource.WOOD) < rules.materials.wood || parent.stock(Resource.STONE) < rules.materials.stone
                    || parent.stock(Resource.FOOD) < food(rules))
                {
                    f.add(Failure.MATERIALS);
                }
            }
        }
        if (n.isAi() && Treasury.funds(state, n, day) + 1e-9 < cost)
        {
            f.add(Failure.FUNDS);
        }
        return new Check(List.copyOf(f), parent, distance, straight, held, max, cost);
    }

    /**
     * Design 3.1 rule 6: no chunk of MineColonies' claim square around the centre chunk (radius {@code initialColonySize})
     * belongs to a colony. Also used where the {@code Materializer} picks the real centre of an AI outpost (Phase 1b).
     */
    public static boolean claimFree(final World world, final String dimension, final int chunkX, final int chunkZ)
    {
        final int claim = Math.max(0, world.claimRadius());
        for (int dx = -claim; dx <= claim; dx++)
        {
            for (int dz = -claim; dz <= claim; dz++)
            {
                if (world.claimed(dimension, chunkX + dx, chunkZ + dz))
                {
                    return false;
                }
            }
        }
        return true;
    }

    /** Food the settlers bring: supply.start days x settlers x food per person a day (design 3.4). */
    public static double food(final OutpostRulesDef rules)
    {
        return MathUtil.round2(rules.supply.start * rules.settlers.total() * EconomyRules.FOOD_PER_CITIZEN);
    }

    /**
     * Design 3.1 rule 4: "unless the two are at war or a treaty allows it". A treaty allows it when its type is in
     * {@code treatiesAllow}; a vassal treaty only for its lord (D-O11).
     */
    public static boolean mayEnter(final WorldState state, final OutpostRulesDef rules, final String founder, final String owner, final long day)
    {
        if (Wars.atWar(state, founder, owner))
        {
            return true;
        }
        for (final Treaty t : Treaties.between(state, founder, owner, day))
        {
            if (!rules.treatiesAllow.contains(t.type))
            {
                continue;
            }
            if (!"vassal_treaty".equals(t.type) || founder.equals(t.lord))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Founds a simulated outpost after {@link #check} allowed it (an AI faction with a simulated parent): pays the cost
     * (treasury, then the capital's purse), moves the settlers, materials and food from the parent, creates the settlement
     * (kind and role outpost, a level-1 Town Hall, Hamlet) and its record. Returns the outpost, or null if the check failed.
     */
    public static Settlement found(final WorldState state, final Content content, final Nation n, final Check c, final Site site,
                                   final String purpose, final long day)
    {
        if (!c.ok() || c.parent() == null)
        {
            return null;
        }
        final OutpostRulesDef rules = content.outpostRules();
        final Settlement parent = c.parent();
        final double paid = Treasury.spend(state, n, c.cost(), day);
        final int settlers = rules.settlers.total();
        final double food = food(rules);
        parent.population -= settlers;
        parent.setStock(Resource.WOOD, MathUtil.round2(parent.stock(Resource.WOOD) - rules.materials.wood));
        parent.setStock(Resource.STONE, MathUtil.round2(parent.stock(Resource.STONE) - rules.materials.stone));
        parent.setStock(Resource.FOOD, MathUtil.round2(parent.stock(Resource.FOOD) - food));

        final Settlement s = new Settlement();
        s.id = state.newId("s");
        s.nation = n.id;
        s.kind = KIND;
        s.role = ROLE;
        final CultureDef culture = n.culture == null ? null : content.cultures.get(n.culture);
        final SplittableRandom rng = new SplittableRandom(31L * s.id.hashCode() + 17L * site.x() + site.z());
        s.name = Names.settlement(culture == null ? null : content.nameLists.get(culture.names), rng);
        s.dimension = site.dimension();
        s.x = site.x();
        s.y = site.y();
        s.z = site.z();
        s.radius = (2 * Math.max(0, settings.footprintChunks()) + 1) * 8;
        s.tier = SettlementTier.HAMLET;
        s.state = SettlementState.ABSTRACT;
        s.population = settlers;
        s.buildings.add(new BuildingRecord(HUB, 1));
        s.setStock(Resource.FOOD, food);
        s.setStock(Resource.WOOD, rules.materials.wood);
        s.setStock(Resource.STONE, rules.materials.stone);
        s.stylePack = parent.stylePack;
        s.plannedStyle = parent.plannedStyle;
        s.climate = parent.climate;
        s.leaderName = parent.leaderName;
        s.foundedDay = day;
        s.lastSimDay = day;
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);

        final OutpostRecord r = new OutpostRecord();
        r.parent = parent.id;
        r.foundedDay = day;
        r.heldSince = day;
        r.purpose = purpose == null ? (n.isAi() ? "resource" : "player") : purpose;
        r.distance = MathUtil.round2(c.distance());
        r.paid = paid;
        state.outposts.put(s.id, r);
        Factions.record(n, day, FactionEvent.OUTPOST, s.name, parent.name);
        return s;
    }

    // ------------------------------------------------------------------------------------------------ load and dawn

    /**
     * Keeps kind, role and records in step (design 2.3), at load and each dawn: a settlement with role {@code outpost} but
     * no kind (saved by an older build, which drops the kind and the record map) becomes an outpost again with a fresh
     * record; an outpost without a record gets one; a record whose settlement is gone or no longer an outpost is dropped;
     * a parent that is no longer one of the faction's standing settlements is replaced by the nearest one (or null).
     * Returns how many records it created.
     */
    public static int refresh(final WorldState state)
    {
        int created = 0;
        for (final Settlement s : state.settlements.values())
        {
            if (s.kind == null && ROLE.equals(s.role))
            {
                s.kind = KIND;
            }
            if (!isOutpost(s))
            {
                continue;
            }
            if (!ROLE.equals(s.role))
            {
                s.role = ROLE;
            }
            OutpostRecord r = state.outposts.get(s.id);
            if (r == null)
            {
                r = new OutpostRecord();
                r.foundedDay = s.foundedDay;
                r.heldSince = s.foundedDay;
                r.purpose = s.playerOwned ? "player" : "unknown";
                r.rebuilt = true;
                state.outposts.put(s.id, r);
                created++;
            }
            if (!parentHolds(state, s, r.parent))
            {
                final Settlement p = nearestParent(state, s);
                r.parent = p == null ? null : p.id;
            }
        }
        state.outposts.keySet().removeIf(id -> !isOutpost(state.settlement(id)));
        return created;
    }

    private static boolean parentHolds(final WorldState state, final Settlement outpost, final String parentId)
    {
        final Settlement p = state.settlement(parentId);
        return p != null && !isOutpost(p) && p.state != SettlementState.RUIN && outpost.nation != null && outpost.nation.equals(p.nation);
    }

    /** The faction's nearest standing non-outpost settlement in the outpost's dimension (straight distance), or null. */
    public static Settlement nearestParent(final WorldState state, final Settlement outpost)
    {
        final Nation n = state.nation(outpost.nation);
        if (n == null)
        {
            return null;
        }
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final Settlement s : full(state, n))
        {
            if (s.dimension == null || !s.dimension.equals(outpost.dimension))
            {
                continue;
            }
            final double d = chunkDistance(outpost.x, outpost.z, s.x, s.z);
            if (d < bestD || (d == bestD && best != null && s.id.compareTo(best.id) < 0))
            {
                best = s;
                bestD = d;
            }
        }
        return best;
    }
}
