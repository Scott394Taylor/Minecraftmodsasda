package com.aexm.colonynations.capital;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;

import java.util.ArrayList;
import java.util.List;

/**
 * Capitals (Factions module 08, spec {@code docs/specs/factions/08_Capital_Settlements_Prompt.md};
 * docs/capitals/design.md sections 2 to 5), Phase 1: designation, the selection window, the transfer order, the founding
 * invariant, the capital-loss shock and the growth bonus. Pure: no Minecraft classes; {@code core/CapitalService} runs
 * it on the server and sets {@link #settings} and {@link #costDistance}.
 *
 * <pre>
 *   transfer order (design 4.3): tier desc, population desc, connectivity desc, cost distance to the old capital asc
 *                                (only among candidates still tied), founding day asc, id; outposts last (Factions)
 *   joiner (design 3.1):         tier_j = min(tier_rolled, tier_c); pop_j = min(pop(template_j), pop_c);
 *                                buildings_j = min(count(template_j), buildings_c)
 *   shock (design 4.4):          dL = -lossLegitimacy x band, dS = -lossStability x band; band low 0.5, normal 1,
 *                                high 1.5, severe 2 (game balance; each government's band in Historical Basis 21.14)
 * </pre>
 */
public final class Capitals
{
    /** Selection states (design 3.2). */
    public static final String OPEN = "open";
    public static final String CONFIRMED = "confirmed";

    /** Causes in the record's history (design 2, 4.2). */
    public static final String FOUNDED = "founded";
    public static final String SELECTED = "selected";
    public static final String CAPTURED = "captured";
    public static final String DESTROYED = "destroyed";
    public static final String ABANDONED = "abandoned";
    public static final String LEFT = "left";
    public static final String TRANSFERRED = "transferred";
    public static final String ADMIN = "admin";
    /** Q-C6 (Scott, 2026-12-08): a capital an enemy took is freed in the same war and becomes the capital again. */
    public static final String LIBERATED = "liberated";
    /** Spec 10 confederation: the faction merged for good into another AI faction; not a loss (no shock, no news of a loss). */
    public static final String MERGED = "merged";
    /** Spec 10 Liberate: an ended AI faction is restored by a liberator in one of its towns; not a loss. */
    public static final String RESTORED = "restored";

    /** Shock bands of Historical Basis 21.14, mildest first. */
    public static final List<String> BANDS = List.of("low", "normal", "high", "severe");

    /**
     * Config section {@code capitals} (design 10.3). Phase 1 reads these; the huts, slots and generator keys come with
     * their phases.
     *
     * @param syncPlayers player settlements' tier, population and buildings are read from their colony each dawn
     *                    (design 4.3, D-C8)
     * @param liberationReturns a capital lost to an enemy's occupation is the capital again when it is freed in the same
     *                    war (Q-C6, Scott 2026-12-08; design 4.2, D-C81)
     */
    public record Settings(boolean enabled, int selectionDays, double lossLegitimacy, double lossStability, double bandLow, double bandNormal,
                           double bandHigh, double bandSevere, double rebuildDiscount, int rebuildDiscountDays, int rebuildDiscountCount,
                           double capitalGrowthBonus, boolean syncPlayers, boolean liberationReturns)
    {
        public static Settings defaults()
        {
            return new Settings(true, 30, 15, 10, 0.5, 1.0, 1.5, 2.0, 0.5, 120, 3, 1.25, true, true);
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, selectionDays, lossLegitimacy, lossStability, bandLow, bandNormal, bandHigh, bandSevere, rebuildDiscount,
                rebuildDiscountDays, rebuildDiscountCount, capitalGrowthBonus, syncPlayers, liberationReturns);
        }

        public Settings withLiberationReturns(final boolean on)
        {
            return new Settings(enabled, selectionDays, lossLegitimacy, lossStability, bandLow, bandNormal, bandHigh, bandSevere, rebuildDiscount,
                rebuildDiscountDays, rebuildDiscountCount, capitalGrowthBonus, syncPlayers, on);
        }
    }

    /** Set by the server from the config each tick; tests keep the defaults. */
    public static volatile Settings settings = Settings.defaults();

    /**
     * Cost distance between two settlements in chunk-cost units (design 4.3 step 4), or a negative number / NaN /
     * infinity when unknown. The server sets it to {@code Outposts.pathCost} over the territory engine; null (tests, or
     * territory off) means the straight fallback.
     */
    public interface CostDistance
    {
        double cost(Settlement from, Settlement to);
    }

    public static volatile CostDistance costDistance;
    /** Cheapest step cost of the terrain rules ({@code TerrainRules.minCost()}), for the straight fallback. */
    public static volatile double minCost = 1.0;

    private Capitals()
    {
    }

    /** Back to the defaults (a new world, {@code NationsService.clear}). */
    public static void reset()
    {
        settings = Settings.defaults();
        costDistance = null;
        minCost = 1.0;
    }

    // ------------------------------------------------------------------------------------------------ transfer order

    /**
     * Design 4.3: the best capital among {@code candidates} after {@code old} was lost (steps 1-5). The caller removes the
     * lost settlement and puts outposts in a second list (D-O19). Cost distance is computed only for the candidates still
     * tied after steps 1-3. Null when there is no candidate. With the module off, the order from before spec 08 (tier,
     * population, straight distance, founding day, id; design 10.3 "off: today's capital rule").
     */
    public static Settlement best(final List<Settlement> candidates, final Settlement old)
    {
        if (!settings.enabled())
        {
            return legacy(candidates, old);
        }
        Settlement top = null;
        for (final Settlement s : candidates)
        {
            if (top == null || head(s, top) < 0)
            {
                top = s;
            }
        }
        if (top == null)
        {
            return null;
        }
        Settlement best = null;
        double bestCost = 0;
        int tied = 0;
        for (final Settlement s : candidates)
        {
            if (head(s, top) == 0)
            {
                tied++;
            }
        }
        if (tied == 1)
        {
            return top;
        }
        for (final Settlement s : candidates)
        {
            if (head(s, top) != 0)
            {
                continue;
            }
            final double c = distance(old, s);
            if (best == null || tail(c, s, bestCost, best) < 0)
            {
                best = s;
                bestCost = c;
            }
        }
        return best;
    }

    /** The capital order before spec 08 (module off): tier, population, squared block distance, founding day, id. */
    static Settlement legacy(final List<Settlement> candidates, final Settlement old)
    {
        Settlement best = null;
        for (final Settlement s : candidates)
        {
            if (best == null || legacyCompare(s, best, old) < 0)
            {
                best = s;
            }
        }
        return best;
    }

    private static int legacyCompare(final Settlement a, final Settlement b, final Settlement old)
    {
        int c = Integer.compare(b.tier.ordinal(), a.tier.ordinal());
        if (c != 0)
        {
            return c;
        }
        c = Integer.compare(b.population, a.population);
        if (c != 0)
        {
            return c;
        }
        c = Long.compare(distanceSq(a, old), distanceSq(b, old));
        if (c != 0)
        {
            return c;
        }
        c = Long.compare(a.foundedDay, b.foundedDay);
        return c != 0 ? c : a.id.compareTo(b.id);
    }

    private static long distanceSq(final Settlement s, final Settlement old)
    {
        if (old == null || old.dimension == null || !old.dimension.equals(s.dimension))
        {
            return Long.MAX_VALUE;
        }
        final long dx = s.x - old.x;
        final long dz = s.z - old.z;
        return dx * dx + dz * dz;
    }

    /** Steps 1-3: negative when {@code a} is the better capital. A connectivity of -1 (not measured) ranks lowest. */
    static int head(final Settlement a, final Settlement b)
    {
        int c = Integer.compare(b.tier.ordinal(), a.tier.ordinal());
        if (c != 0)
        {
            return c;
        }
        c = Integer.compare(b.population, a.population);
        if (c != 0)
        {
            return c;
        }
        return Double.compare(b.connectivity, a.connectivity);
    }

    /** Steps 4-5. */
    static int tail(final double costA, final Settlement a, final double costB, final Settlement b)
    {
        int c = Double.compare(costA, costB);
        if (c != 0)
        {
            return c;
        }
        c = Long.compare(a.foundedDay, b.foundedDay);
        return c != 0 ? c : a.id.compareTo(b.id);
    }

    /**
     * Step 4's cost distance from the old capital: {@link #costDistance} when it knows a path, else straight chunks x
     * {@link #minCost}; infinity with no old capital or in another dimension.
     */
    public static double distance(final Settlement old, final Settlement s)
    {
        if (old == null || old.dimension == null || !old.dimension.equals(s.dimension))
        {
            return Double.POSITIVE_INFINITY;
        }
        final CostDistance hook = costDistance;
        if (hook != null)
        {
            final double c = hook.cost(old, s);
            if (c >= 0 && !Double.isInfinite(c) && !Double.isNaN(c))
            {
                return c;
            }
        }
        return Outposts.chunkDistance(old.x, old.z, s.x, s.z) * Math.max(0, minCost);
    }

    // ------------------------------------------------------------------------------------------------ founding invariant

    /**
     * Design 3.1 (D-C9): a settlement that joins a faction never starts above its capital's tier, population or building
     * count ("exceed" is strictly greater, so ties are allowed). No random draw. Returns true when the joiner changed.
     */
    public static boolean clampJoiner(final Settlement joiner, final Settlement capital, final Content content)
    {
        if (joiner == null || capital == null || joiner == capital)
        {
            return false;
        }
        boolean changed = false;
        if (joiner.tier.ordinal() > capital.tier.ordinal())
        {
            Founding.applyTemplate(joiner, content, capital.tier);
            changed = true;
        }
        if (joiner.population > capital.population)
        {
            joiner.population = Math.max(0, capital.population);
            changed = true;
        }
        final int maxBuildings = Math.max(1, capital.buildings.size());
        if (joiner.buildings.size() > maxBuildings)
        {
            while (joiner.buildings.size() > maxBuildings)
            {
                joiner.buildings.remove(joiner.buildings.size() - 1);
            }
            changed = true;
        }
        if (changed)
        {
            // Starting stock as Founding.applyTemplate gives it, for the clamped population.
            joiner.setStock(Resource.FOOD, joiner.population * 7.0);
            joiner.setStock(Resource.GOODS, joiner.population * 2.0);
        }
        return changed;
    }

    // ------------------------------------------------------------------------------------------------ records

    public static CapitalRecord record(final WorldState state, final String faction)
    {
        return faction == null ? null : state.capitals.get(faction);
    }

    /**
     * The faction's record, made from {@code Nation.capital} when missing (design 2). A player faction's window opens on
     * {@code day} (a new faction, or an older save's faction meeting Capitals for the first time); an AI faction's record
     * is confirmed. Returns null for a faction without a capital.
     */
    public static CapitalRecord ensure(final WorldState state, final Nation n, final long day)
    {
        if (n == null || n.capital == null)
        {
            return null;
        }
        CapitalRecord r = state.capitals.get(n.id);
        if (r != null)
        {
            return r;
        }
        r = new CapitalRecord();
        r.settlement = n.capital;
        r.designatedDay = n.foundedDay;
        if (n.isAi())
        {
            r.selection = CONFIRMED;
            r.changesLeft = 0;
        }
        else
        {
            r.selection = OPEN;
            r.changesLeft = 1;
            r.selectionOpenedDay = day;
        }
        r.add(new CapitalRecord.Entry(n.foundedDay, n.capital, FOUNDED, ""));
        state.capitals.put(n.id, r);
        return r;
    }

    /** What {@link #refresh} did. */
    public record Refresh(List<String> created, List<String> closed, List<String> mismatched)
    {
    }

    /**
     * Load and each dawn (design 2, 3.2): a record for every faction that has a capital; selection windows older than
     * {@code selectionDays} close; a record whose settlement differs from {@code Nation.capital} (changed by code that
     * did not report it) follows the nation, as a transfer; records of factions no longer in the save are dropped.
     */
    public static Refresh refresh(final WorldState state, final long day, final Settings set)
    {
        final List<String> created = new ArrayList<>();
        final List<String> closed = new ArrayList<>();
        final List<String> mismatched = new ArrayList<>();
        state.capitals.keySet().removeIf(id -> !state.nations.containsKey(id));
        for (final Nation n : state.nations.values())
        {
            if (n.capital == null)
            {
                continue;
            }
            final boolean had = state.capitals.containsKey(n.id);
            final CapitalRecord r = ensure(state, n, day);
            if (!had)
            {
                created.add(n.id);
            }
            if (!n.capital.equals(r.settlement))
            {
                r.settlement = n.capital;
                r.designatedDay = day;
                r.add(new CapitalRecord.Entry(day, n.capital, TRANSFERRED, ""));
                mismatched.add(n.id);
            }
            if (r.open() && (n.ended() || n.isAi() || day - r.selectionOpenedDay >= Math.max(0, set.selectionDays())))
            {
                r.selection = CONFIRMED;
                r.changesLeft = 0;
                closed.add(n.id);
            }
        }
        return new Refresh(created, closed, mismatched);
    }

    // ------------------------------------------------------------------------------------------------ loss and transfer

    /** Why a capital was lost and who took it ({@code by} = captor faction id or ""). */
    public record Loss(String cause, String by)
    {
    }

    /**
     * Single-player audit SP-1: the owner took the colony into {@code other}. With {@code factions.multiplayer} off only
     * the Sovereign of {@code other} counts: that is spec 02's grouping of one player's factions, which happens in
     * single player too. A plain member of another player's faction (an owner who left and joined someone else) exists
     * only with several humans, so it needs the flag.
     */
    static boolean ownerJoined(final Nation other, final String owner)
    {
        final com.aexm.colonynations.faction.FactionRank rank = other.members.get(owner);
        return rank != null && (com.aexm.colonynations.faction.Factions.multiplayer || rank == com.aexm.colonynations.faction.FactionRank.SOVEREIGN);
    }

    /**
     * Design 4.2: the cause, read from what is left of the old capital {@code oldId} after the change: gone from the save
     * = destroyed; a ruin = abandoned; held by another faction = left (a player faction its owner belongs to: the owner
     * left, joined another faction or had their factions grouped, taking the colony along) or captured; otherwise
     * transferred.
     */
    public static Loss lossOf(final WorldState state, final Nation n, final String oldId)
    {
        final Settlement old = oldId == null ? null : state.settlement(oldId);
        if (old == null)
        {
            return new Loss(DESTROYED, "");
        }
        if (old.state == SettlementState.RUIN)
        {
            // Spec 10 Raze (design 15.29): a town an enemy razed into a ruin was destroyed by it, not abandoned
            final String razer = com.aexm.colonynations.overhaul.capture.Captures.razedBy(state, old.id);
            return razer != null ? new Loss(DESTROYED, razer) : new Loss(ABANDONED, "");
        }
        if (old.nation != null && !old.nation.equals(n.id))
        {
            final Nation other = state.nation(old.nation);
            if (other != null && !other.isAi() && old.ownerUuid != null && ownerJoined(other, old.ownerUuid))
            {
                return new Loss(LEFT, "");
            }
            return new Loss(CAPTURED, old.nation);
        }
        if (old.nation == null)
        {
            return new Loss(ABANDONED, "");
        }
        final String occupier = occupier(state, old);
        if (occupier != null)
        {
            return new Loss(CAPTURED, occupier); // Phase 2: held by an enemy in war, still the faction's settlement
        }
        return new Loss(TRANSFERRED, "");
    }

    // ------------------------------------------------------------------------------------------------ occupation (Phase 2)

    /**
     * Design 4.2 ({@code CAPTURED}): the enemy faction that holds {@code s} in a running war (abstract occupation,
     * {@code War.occupied} / {@code War.occupiedByDefender}), or null. Nothing in the world changes hands.
     */
    public static String occupier(final WorldState state, final Settlement s)
    {
        final com.aexm.colonynations.war.War w = occupation(state, s);
        return w == null ? null : w.enemyOf(s.nation);
    }

    /** The running war in which an enemy holds {@code s}, or null (see {@link #occupier}). */
    public static com.aexm.colonynations.war.War occupation(final WorldState state, final Settlement s)
    {
        if (s == null || s.nation == null)
        {
            return null;
        }
        for (final com.aexm.colonynations.war.War w : state.wars)
        {
            if (w.running() && w.involves(s.nation))
            {
                final String enemy = w.enemyOf(s.nation);
                if (enemy != null && w.heldBy(enemy).contains(s.id))
                {
                    return w;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ liberation (Q-C6)

    /**
     * Q-C6 (Scott, 2026-12-08; design 4.2, D-C81): {@code Factions.checkCapitals} calls this when an enemy's occupation
     * takes the capital {@code cap} from {@code n}. The record keeps the first capital taken in a war while that war runs
     * (a later capital taken in the same war does not replace it), so freeing the old capital brings the status back there.
     */
    public static void noteOccupied(final WorldState state, final Nation n, final Settlement cap, final long day)
    {
        final com.aexm.colonynations.war.War w = occupation(state, cap);
        final CapitalRecord r = w == null ? null : ensure(state, n, day);
        if (r == null)
        {
            return;
        }
        if (r.takenCapital != null && warRunning(state, r.takenWar) && n.id.equals(nationOf(state, r.takenCapital)))
        {
            return;
        }
        r.takenCapital = cap.id;
        r.takenWar = w.id;
    }

    /**
     * Q-C6: the faction's capital taken by an enemy in a war that still runs, now free again and still the faction's, so it
     * becomes the capital again; null otherwise. Forgets the taken capital once it can no longer come back (the war ended,
     * the town is gone, a ruin or another faction's, or it is the capital already). Null with the module or the rule off.
     */
    public static Settlement liberatedCapital(final WorldState state, final Nation n)
    {
        final CapitalRecord r = state.capitals.get(n.id);
        if (!settings.enabled() || !settings.liberationReturns() || r == null || r.takenCapital == null)
        {
            return null;
        }
        final Settlement s = state.settlement(r.takenCapital);
        if (s == null || s.state == SettlementState.RUIN || !n.id.equals(s.nation) || !n.settlements.contains(s.id) || s.id.equals(n.capital)
            || !warRunning(state, r.takenWar))
        {
            r.takenCapital = null;
            r.takenWar = null;
            return null;
        }
        return occupier(state, s) == null ? s : null;
    }

    private static boolean warRunning(final WorldState state, final String warId)
    {
        for (final com.aexm.colonynations.war.War w : state.wars)
        {
            if (w.id != null && w.id.equals(warId))
            {
                return w.running();
            }
        }
        return false;
    }

    private static String nationOf(final WorldState state, final String settlementId)
    {
        final Settlement s = state.settlement(settlementId);
        return s == null ? null : s.nation;
    }

    /** With the module on: {@code s} is occupied by an enemy, so it cannot stay or become the capital while others are free. */
    public static boolean lostToOccupation(final WorldState state, final Settlement s)
    {
        return settings.enabled() && occupier(state, s) != null;
    }

    /** The members of {@code candidates} an enemy occupies (empty with the module off). */
    public static List<Settlement> occupiedOnes(final WorldState state, final List<Settlement> candidates)
    {
        final List<Settlement> out = new ArrayList<>();
        if (!settings.enabled())
        {
            return out;
        }
        for (final Settlement s : candidates)
        {
            if (occupier(state, s) != null)
            {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * Spec 10 confederation (design 15.28): {@code n} merges for good into {@code into}. Call before its settlements move
     * (or before {@code Factions.checkCapitals} ends it): the record notes {@link #MERGED}, so ending the faction is not
     * read as a capture of its capital (no loss entry, event or news). Returns false when {@code n} has no record.
     */
    public static boolean merged(final WorldState state, final Nation n, final Nation into, final long day)
    {
        final CapitalRecord r = n == null ? null : record(state, n.id);
        if (r == null || n.capital == null)
        {
            return false;
        }
        r.add(new CapitalRecord.Entry(day, n.capital, MERGED, into == null ? "" : into.id));
        return true;
    }

    /**
     * Spec 10 Liberate (design 15.29): the ended faction {@code n} is restored in {@code townId} by {@code by} (the
     * liberator's faction id). Call after {@code n.capital = townId} and before the faction changes are posted: the
     * record (made if missing) notes {@link #RESTORED} and points at the town, so the {@code CAPITAL_CHANGED} that follows
     * is read as the restoration (no loss, shock or succession). Returns false when no record can be made.
     */
    public static boolean restored(final WorldState state, final Nation n, final String townId, final String by, final long day)
    {
        final CapitalRecord r = n == null || townId == null ? null : ensure(state, n, day);
        if (r == null)
        {
            return false;
        }
        r.add(new CapitalRecord.Entry(day, townId, RESTORED, by == null ? "" : by));
        r.settlement = townId;
        r.designatedDay = day;
        r.takenCapital = null;
        r.takenWar = null;
        return true;
    }

    /** Whether the record's last entry says the faction merged into another (spec 10 confederation). */
    public static boolean wasMerged(final CapitalRecord r)
    {
        final CapitalRecord.Entry last = r == null ? null : r.last();
        return last != null && MERGED.equals(last.cause);
    }

    /** Whether a cause is a loss that shocks the faction (design 4.4). */
    public static boolean isLoss(final String cause)
    {
        return CAPTURED.equals(cause) || DESTROYED.equals(cause) || ABANDONED.equals(cause) || LEFT.equals(cause);
    }

    /** What a transfer did (for events, news and the leader). */
    public record Transfer(String faction, String from, String to, String cause, String by, String band, double legitimacy, double stability,
                           boolean succession)
    {
    }

    /**
     * Design 4.2 to 4.5: capital status moved from {@code oldId} to {@code newId} (already set in {@code Nation.capital} by
     * {@code Factions}). Records the loss and the transfer, applies the shock and opens the rebuild discount. The leader
     * is captured (succession) when the capital was captured; otherwise the leader moves (D-C23). Returns what happened.
     */
    public static Transfer transferred(final WorldState state, final Content content, final Nation n, final String oldId, final String newId,
                                       final long day, final Settings set)
    {
        final CapitalRecord r = ensure(state, n, day);
        if (r != null && newId != null && newId.equals(r.takenCapital))
        {
            // Q-C6 (D-C81): the capital taken in this war was freed and is the capital again; no shock, no new discount
            r.add(new CapitalRecord.Entry(day, newId, LIBERATED, ""));
            r.settlement = newId;
            r.designatedDay = day;
            r.takenCapital = null;
            r.takenWar = null;
            return new Transfer(n.id, oldId, newId, LIBERATED, "", band(content, n), 0, 0, false);
        }
        final CapitalRecord.Entry last = r == null ? null : r.last();
        if (last != null && RESTORED.equals(last.cause) && last.day == day && newId != null && newId.equals(r.settlement))
        {
            // Spec 10 Liberate (design 15.29): restored today in this town by Capitals.restored; nothing was lost
            return new Transfer(n.id, oldId, newId, RESTORED, last.by, band(content, n), 0, 0, false);
        }
        final Loss loss = lossOf(state, n, oldId);
        if (r != null)
        {
            if (oldId != null && !TRANSFERRED.equals(loss.cause()))
            {
                r.add(new CapitalRecord.Entry(day, oldId, loss.cause(), loss.by()));
            }
            r.add(new CapitalRecord.Entry(day, newId, TRANSFERRED, ""));
            r.settlement = newId;
            r.designatedDay = day;
            r.discountUntil = day + Math.max(0, set.rebuildDiscountDays());
            r.discountLeft = Math.max(0, set.rebuildDiscountCount());
        }
        final String band = band(content, n);
        double dL = 0;
        double dS = 0;
        if (set.enabled() && isLoss(loss.cause()) && n.gov != null)
        {
            final double f = bandFactor(band, set);
            dL = -set.lossLegitimacy() * f;
            dS = -set.lossStability() * f;
            GovStats.shock(n.gov, "legitimacy", dL);
            GovStats.shock(n.gov, "stability", dS);
        }
        final boolean succession = set.enabled() && n.isAi() && CAPTURED.equals(loss.cause());
        return new Transfer(n.id, oldId, newId, loss.cause(), loss.by(), band, dL, dS, succession);
    }

    /** The faction's capital-loss band from its government's data (Historical Basis 21.14); "normal" without one. */
    public static String band(final Content content, final Nation n)
    {
        final GovernmentDef g = n == null || n.government == null || content == null ? null : content.governments.get(n.government);
        final String b = g == null || g.capitalLoss == null ? null : g.capitalLoss.band;
        return b != null && BANDS.contains(b) ? b : "normal";
    }

    public static double bandFactor(final String band, final Settings set)
    {
        return switch (band == null ? "normal" : band)
        {
            case "low" -> set.bandLow();
            case "high" -> set.bandHigh();
            case "severe" -> set.bandSevere();
            default -> set.bandNormal();
        };
    }

    // ------------------------------------------------------------------------------------------------ selection window

    /** Answers to a player's capital selection or confirmation (lang {@code colonynations.capital.select.<id>}). */
    public enum Select
    {
        OK,
        DISABLED,
        NO_FACTION,
        AI_FACTION,
        NOT_SOVEREIGN,
        CLOSED,
        UNKNOWN_SETTLEMENT,
        NOT_OWN,
        OUTPOST,
        RUIN,
        ALREADY_CAPITAL;

        public String key()
        {
            return "colonynations.capital.select." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Design 3.2: may {@code uuid} make {@code target} its faction's capital now? Reads only. */
    public static Select checkSelect(final WorldState state, final Nation n, final String uuid, final Settlement target, final long day,
                                     final Settings set)
    {
        final Select base = checkWindow(state, n, uuid, day, set);
        if (base != Select.OK)
        {
            return base;
        }
        if (target == null)
        {
            return Select.UNKNOWN_SETTLEMENT;
        }
        if (!n.id.equals(target.nation) || !n.settlements.contains(target.id) || !uuid.equals(target.ownerUuid))
        {
            return Select.NOT_OWN;
        }
        if (Outposts.isOutpost(target))
        {
            return Select.OUTPOST;
        }
        if (target.state == SettlementState.RUIN)
        {
            return Select.RUIN;
        }
        if (target.id.equals(n.capital))
        {
            return Select.ALREADY_CAPITAL;
        }
        return Select.OK;
    }

    private static Select checkWindow(final WorldState state, final Nation n, final String uuid, final long day, final Settings set)
    {
        if (!set.enabled())
        {
            return Select.DISABLED;
        }
        if (n == null || n.ended())
        {
            return Select.NO_FACTION;
        }
        if (n.isAi())
        {
            return Select.AI_FACTION;
        }
        if (uuid == null || n.members.get(uuid) != FactionRank.SOVEREIGN)
        {
            return Select.NOT_SOVEREIGN;
        }
        final CapitalRecord r = ensure(state, n, day);
        if (r == null || !r.open() || r.changesLeft <= 0 || day - r.selectionOpenedDay >= Math.max(0, set.selectionDays()))
        {
            return Select.CLOSED;
        }
        return Select.OK;
    }

    /**
     * Design 3.2: the Sovereign makes {@code target} the capital; the one change is used and the capital is confirmed.
     * Returns the check's answer; changes nothing unless it is OK.
     */
    public static Select select(final WorldState state, final Nation n, final String uuid, final Settlement target, final long day,
                                final Settings set)
    {
        final Select c = checkSelect(state, n, uuid, target, day, set);
        if (c != Select.OK)
        {
            return c;
        }
        final String old = n.capital;
        final Settlement before = state.settlement(old);
        n.capital = target.id;
        final CapitalRecord r = ensure(state, n, day);
        r.settlement = target.id;
        r.designatedDay = day;
        r.changesLeft = Math.max(0, r.changesLeft - 1);
        r.selection = CONFIRMED;
        r.add(new CapitalRecord.Entry(day, target.id, SELECTED, ""));
        Factions.record(n, day, com.aexm.colonynations.faction.FactionEvent.CAPITAL, target.name, before == null ? null : before.name);
        return Select.OK;
    }

    /** Design 3.2: the Sovereign confirms the current capital and the window closes. */
    public static Select confirm(final WorldState state, final Nation n, final String uuid, final long day, final Settings set)
    {
        final Select c = checkWindow(state, n, uuid, day, set);
        if (c != Select.OK)
        {
            return c;
        }
        final CapitalRecord r = ensure(state, n, day);
        r.selection = CONFIRMED;
        r.changesLeft = 0;
        return Select.OK;
    }

    /**
     * Admin ({@code /colonynations capital set}): {@code target}, one of the faction's own standing settlements, becomes
     * its capital at once. Returns false (and changes nothing) for any other settlement.
     */
    public static boolean set(final WorldState state, final Nation n, final Settlement target, final long day)
    {
        if (n == null || n.ended() || target == null || !n.id.equals(target.nation) || !n.settlements.contains(target.id)
            || target.state == SettlementState.RUIN || target.id.equals(n.capital))
        {
            return false;
        }
        final Settlement before = state.settlement(n.capital);
        n.capital = target.id;
        final CapitalRecord r = ensure(state, n, day);
        r.settlement = target.id;
        r.designatedDay = day;
        r.add(new CapitalRecord.Entry(day, target.id, ADMIN, ""));
        Factions.record(n, day, com.aexm.colonynations.faction.FactionEvent.CAPITAL, target.name, before == null ? null : before.name);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ capital properties

    /**
     * Design 5.1: daily growth multiplier of a simulated town: {@code capitalGrowthBonus} for its faction's capital (not an
     * outpost), 1 otherwise or with the module off.
     */
    public static double growthFactor(final Nation n, final Settlement s, final Settings set)
    {
        if (!set.enabled() || n == null || s == null || !s.id.equals(n.capital) || Outposts.isOutpost(s))
        {
            return 1.0;
        }
        return Math.max(0, set.capitalGrowthBonus());
    }

    /**
     * Design 4.3 (D-C8): a player settlement's tier from what its colony has (population, buildings, Town Hall level),
     * with the same thresholds and drop rule as simulated towns.
     */
    public static SettlementTier playerTier(final Settlement s)
    {
        return com.aexm.colonynations.sim.Economy.tierFor(s, s.tier);
    }

    /** Settlements of {@code n}'s capital id or null; a convenience for views. */
    public static Settlement capital(final WorldState state, final Nation n)
    {
        return n == null ? null : state.settlement(n.capital);
    }

    /** History causes known to the lang file (for views and tests). */
    public static final List<String> CAUSES = List.of(FOUNDED, SELECTED, CAPTURED, DESTROYED, ABANDONED, LEFT, TRANSFERRED, ADMIN, LIBERATED, MERGED, RESTORED);
}
