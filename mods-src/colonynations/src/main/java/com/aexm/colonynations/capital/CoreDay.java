package com.aexm.colonynations.capital;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.data.CoreUnlockDef;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Capitals Phase 5 part 1 (docs/capitals/design.md 7 and 15.13): the core buildings' day, for every faction. Pure; the
 * server calls {@link #run} at dawn right after the capital huts ({@code CapitalService.beforeFactionDay}), so the
 * buildings' faction effects are added to what the huts put into {@code GovState.capital}.
 * <ol>
 *   <li>Use: a building in its builder's capital fills a slot; one in a settlement the builder still holds but that is no
 *       longer the capital is idle (design 4.5); one in another faction's settlement is held by that faction when its
 *       government unlocks the type, else disabled (design 7.7); one whose builder's government no longer unlocks it is
 *       disabled.</li>
 *   <li>AI review every {@code reviewDays} (design 7.4): build the best-scoring unlocked type into a free slot, else raise
 *       the lowest building one level, else replace the weakest when the best unbuilt type scores 1.5 times it.</li>
 *   <li>Once a day: upkeep {@code u x L} for every building a faction uses, less the Treasury and Mint's cut, through
 *       {@code Treasury.upkeep} (an AI faction pays now, short = unpaid today; a player's faction owes a due, idle after
 *       {@code capitals.hutUpkeepGraceDays}); then k = L x s for each building (AI: s = 1).</li>
 *   <li>Faction effects (all but {@link CoreBuildings#TOWN}) go into {@code GovState.capital}; town effects are read by
 *       the world simulation through {@link #town}; the pillar inputs through {@link #pillar}.</li>
 * </ol>
 */
public final class CoreDay
{
    public static final String BUILT = "BUILT";
    public static final String UPGRADED = "UPGRADED";
    public static final String REPLACED = "REPLACED";
    public static final String DISABLED = "DISABLED";
    public static final String HELD = "HELD";

    /** One change for {@code CoreBuildingEvent} (design 11): faction, settlement, type, slot, action. */
    public record Change(String faction, String settlement, String type, int slot, String action)
    {
    }

    /**
     * @param modulesOff modules switched off ({@code economy}, {@code religion}): their buildings are not built by AI
     * @param economy    the Emerald Economy is on (upkeep is charged only then, as the capital huts')
     */
    public record Inputs(Set<String> modulesOff, boolean economy, int graceDays)
    {
    }

    private CoreDay()
    {
    }

    public static List<Change> run(final WorldState state, final Content content, final long day, final CoreBuildings.Settings set,
                                   final Inputs in)
    {
        final List<Change> changes = new ArrayList<>();
        if (content == null || content.coreBuildings.isEmpty())
        {
            return changes;
        }
        assignUse(state, content, changes);
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.ended() || n.gov == null || !n.isAi() || !set.enabled())
            {
                continue;
            }
            final CapitalRecord rec = state.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
            if (rec.coreReview < 0 || day - rec.coreReview >= Math.max(1, set.reviewDays()))
            {
                rec.coreReview = day;
                review(state, content, n, rec, day, set, in, changes);
            }
        }
        if (!changes.isEmpty())
        {
            assignUse(state, content, new ArrayList<>());
        }
        strength(state, content, day, in);
        for (final Nation n : state.nations.values())
        {
            if (n.gov == null || n.ended())
            {
                continue;
            }
            for (final Map.Entry<String, Double> e : effects(state, content, n.id).entrySet())
            {
                if (!CoreBuildings.TOWN.contains(e.getKey()) && !e.getKey().startsWith(CoreBuildings.OUT + "."))
                {
                    n.gov.capital.merge(e.getKey(), MathUtil.round2(e.getValue()), Double::sum);
                }
            }
        }
        return changes;
    }

    // ------------------------------------------------------------------------------------------------ use

    /** Step 1: sets {@code use} and {@code usedBy} of every building; records DISABLED and HELD changes. */
    static void assignUse(final WorldState state, final Content content, final List<Change> changes)
    {
        for (final Map.Entry<String, CapitalRecord> r : state.capitals.entrySet())
        {
            final Nation builder = state.nation(r.getKey());
            for (final CapitalRecord.Core c : r.getValue().core)
            {
                final String before = c.use;
                final Settlement s = state.settlement(c.settlement);
                final Nation holder = s == null || s.state == SettlementState.RUIN ? null : state.nation(s.nation);
                if (holder == null || holder.ended())
                {
                    c.use = CoreBuildings.DISABLED;
                    c.usedBy = null;
                }
                else if (builder != null && holder.id.equals(builder.id))
                {
                    final boolean unlocked = unlock(content, holder, c.type) != null;
                    c.use = !unlocked ? CoreBuildings.DISABLED : c.settlement.equals(holder.capital) ? CoreBuildings.SLOT : CoreBuildings.IDLE;
                    c.usedBy = CoreBuildings.SLOT.equals(c.use) ? holder.id : null;
                }
                else if (unlock(content, holder, c.type) != null)
                {
                    c.use = CoreBuildings.HELD;
                    c.usedBy = holder.id;
                }
                else
                {
                    c.use = CoreBuildings.DISABLED;
                    c.usedBy = null;
                }
                if (!c.use.equals(before) && (CoreBuildings.DISABLED.equals(c.use) || CoreBuildings.HELD.equals(c.use)) && before != null && !before.isEmpty())
                {
                    changes.add(new Change(c.usedBy == null ? r.getKey() : c.usedBy, c.settlement, c.type, c.slot, c.use.toUpperCase(java.util.Locale.ROOT)));
                }
            }
        }
    }

    /** The unlock entry of {@code type} for {@code n}'s government, or null. */
    public static CoreUnlockDef.Entry unlock(final Content content, final Nation n, final String type)
    {
        final CoreUnlockDef u = n == null || n.government == null ? null : content.coreUnlocks.get(n.government);
        return u == null ? null : u.entry(type);
    }

    // ------------------------------------------------------------------------------------------------ AI review (7.4)

    /** Goal weights of an AI faction: primary 1.0, secondary 0.5 (design 7.4). */
    public static Map<String, Double> goals(final Nation n)
    {
        final Map<String, Double> g = new LinkedHashMap<>();
        if (n.goal != null)
        {
            g.put(n.goal, 1.0);
        }
        if (n.goal2 != null && !n.goal2.equals(n.goal))
        {
            g.put(n.goal2, 0.5);
        }
        return g;
    }

    /** Design 7.4: the scores of the types the faction's government unlocks (built ones included), best first. */
    public static List<CoreBuildings.Score> scores(final WorldState state, final Content content, final Nation n, final long day)
    {
        final List<CoreBuildings.Score> out = new ArrayList<>();
        final CoreUnlockDef u = n.government == null ? null : content.coreUnlocks.get(n.government);
        if (u == null)
        {
            return out;
        }
        final double funds = Treasury.funds(state, n, day);
        final Map<String, Double> goals = goals(n);
        final Map<String, Double> needs = new LinkedHashMap<>();
        for (final String type : u.buildings())
        {
            final CoreBuildingDef def = content.coreBuildings.get(type);
            if (def == null)
            {
                continue;
            }
            final double need = needs.computeIfAbsent(def.ministry, m -> MathUtil.clamp(Ministries.need(state, content, n, m, day).value(), 0, 1));
            out.add(CoreBuildings.score(def, goals, need, Ministries.e(n.gov, def.ministry), funds, CoreBuildings.fee(def, 1, 0)));
        }
        return CoreBuildings.rank(out);
    }

    static void review(final WorldState state, final Content content, final Nation n, final CapitalRecord rec, final long day,
                       final CoreBuildings.Settings set, final Inputs in, final List<Change> changes)
    {
        final Settlement cap = state.settlement(n.capital);
        if (cap == null || cap.state == SettlementState.RUIN || Outposts.isOutpost(cap) || cap.playerOwned)
        {
            return;
        }
        final List<CoreBuildings.Score> ranked = scores(state, content, n, day);
        final List<CapitalRecord.Core> built = CoreBuildings.inCapital(rec, cap.id);
        final Set<String> builtTypes = new java.util.HashSet<>();
        built.forEach(c -> builtTypes.add(c.type));
        CoreBuildings.Score best = null;
        for (final CoreBuildings.Score s : ranked)
        {
            final CoreBuildingDef def = content.coreBuildings.get(s.type());
            if (!builtTypes.contains(s.type()) && def != null && (def.module == null || in.modulesOff() == null || !in.modulesOff().contains(def.module)))
            {
                best = s;
                break;
            }
        }
        final double funds = Treasury.funds(state, n, day);
        final double discount = CoreBuildings.discount(rec, day, Capitals.settings.rebuildDiscount());
        // 1. a free slot: the best unbuilt type, if it scores above 0 and the fee can be paid
        if (best != null && best.score() > 0 && CoreBuildings.freeSlot(rec, cap.id, set.slots(), day) >= 0)
        {
            final CoreBuildingDef def = content.coreBuildings.get(best.type());
            final double fee = CoreBuildings.fee(def, 1, discount);
            final CoreBuildings.Check check = CoreBuildings.check(rec, cap.id, cap.id, content.coreUnlocks.get(n.government), def, set.slots(), day, fee,
                funds, in.modulesOff());
            if (check == CoreBuildings.Check.OK)
            {
                Treasury.spend(state, n, fee, day, Category.CONSTRUCTION);
                if (discount > 0)
                {
                    rec.discountLeft--;
                }
                final CapitalRecord.Core c = CoreBuildings.build(rec, cap.id, def.id, set.slots(), day);
                c.workers = def.workers(1);
                changes.add(new Change(n.id, cap.id, def.id, c.slot, BUILT));
                return;
            }
        }
        // 2. raise the lowest building (ties: lower slot) one level
        CapitalRecord.Core low = null;
        for (final CapitalRecord.Core c : built)
        {
            if (c.level < 5 && CoreBuildings.SLOT.equals(c.use) && (low == null || c.level < low.level || c.level == low.level && c.slot < low.slot))
            {
                low = c;
            }
        }
        if (low != null)
        {
            final CoreBuildingDef def = content.coreBuildings.get(low.type);
            final double fee = CoreBuildings.fee(def, low.level + 1, 0);
            if (def != null && funds + 1e-9 >= fee)
            {
                Treasury.spend(state, n, fee, day, Category.CONSTRUCTION);
                low.level++;
                low.workers = def.workers(low.level);
                changes.add(new Change(n.id, cap.id, low.type, low.slot, UPGRADED));
                return;
            }
        }
        // 3. replace the weakest when the best unbuilt type is 1.5 times better (design 7.4, 7.5)
        if (best != null && CoreBuildings.freeSlot(rec, cap.id, set.slots(), day) < 0 && built.size() >= set.slots())
        {
            final List<CoreBuildings.Score> builtScores = new ArrayList<>();
            for (final CapitalRecord.Core c : built)
            {
                final CoreBuildings.Score s = ranked.stream().filter(x -> x.type().equals(c.type)).findFirst().orElse(null);
                builtScores.add(s != null && !CoreBuildings.DISABLED.equals(c.use) ? s : new CoreBuildings.Score(c.type, 0, 0, 1, 0));
            }
            final String weakest = CoreBuildings.replace(builtScores, best);
            if (weakest != null && funds + 1e-9 >= set.replaceCost())
            {
                final CapitalRecord.Core gone = built.stream().filter(c -> c.type.equals(weakest)).findFirst().orElse(null);
                if (gone != null)
                {
                    Treasury.spend(state, n, set.replaceCost(), day, Category.CONSTRUCTION);
                    CoreBuildings.demolish(rec, gone, day, set.replaceCooldownDays());
                    changes.add(new Change(n.id, cap.id, gone.type, gone.slot, REPLACED));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ upkeep and strength

    /** Step 3: once a day the upkeep; every call the strength k of each building. */
    static void strength(final WorldState state, final Content content, final long day, final Inputs in)
    {
        final Map<String, List<CapitalRecord.Core>> used = usedBy(state);
        for (final Map.Entry<String, List<CapitalRecord.Core>> e : used.entrySet())
        {
            final Nation n = state.nation(e.getKey());
            if (n == null)
            {
                continue;
            }
            final CapitalRecord rec = state.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
            final boolean firstToday = rec.coreDay != day;
            rec.coreDay = day;
            boolean unpaid = false;
            if (in.economy())
            {
                double due = 0;
                for (final CapitalRecord.Core c : e.getValue())
                {
                    due += CoreBuildings.upkeep(content.coreBuildings.get(c.type), c.level);
                }
                due = MathUtil.round2(due * (1 - upkeepCut(state, content, n)));
                if (firstToday && due > 0)
                {
                    final double paid = Treasury.upkeep(state, n, due, day, Category.UPKEEP);
                    if (n.isAi() && paid + 0.005 < due)
                    {
                        rec.coreUnpaidDay = day;
                    }
                }
                unpaid = n.isAi() ? rec.coreUnpaidDay == day : HutEffects.unpaid(upkeepSince(state, n.id), day, in.graceDays());
            }
            for (final CapitalRecord.Core c : e.getValue())
            {
                final CoreBuildingDef def = content.coreBuildings.get(c.type);
                final double s = unpaid ? 0 : n.isAi() ? 1.0 : CoreBuildings.share(def, c.level, c.workers);
                c.k = MathUtil.round2(CoreBuildings.strength(c.level, s));
            }
        }
        for (final CapitalRecord rec : state.capitals.values())
        {
            for (final CapitalRecord.Core c : rec.core)
            {
                if (c.usedBy == null)
                {
                    c.k = 0;
                }
            }
        }
    }

    /** Buildings by the faction that uses them today. */
    static Map<String, List<CapitalRecord.Core>> usedBy(final WorldState state)
    {
        final Map<String, List<CapitalRecord.Core>> out = new LinkedHashMap<>();
        for (final CapitalRecord rec : state.capitals.values())
        {
            for (final CapitalRecord.Core c : rec.core)
            {
                if (c.usedBy != null)
                {
                    out.computeIfAbsent(c.usedBy, k -> new ArrayList<>()).add(c);
                }
            }
        }
        return out;
    }

    /** The Treasury and Mint's upkeep cut for {@code n} (0.02 x k at full staff, before today's payment). */
    public static double upkeepCut(final WorldState state, final Content content, final Nation n)
    {
        double cut = 0;
        for (final CapitalRecord.Core c : usedBy(state).getOrDefault(n.id, List.of()))
        {
            final CoreBuildingDef def = content.coreBuildings.get(c.type);
            final double s = n.isAi() ? 1.0 : CoreBuildings.share(def, c.level, c.workers);
            cut += CoreBuildings.effects(def, CoreBuildings.strength(c.level, s), c.choice, List.of()).getOrDefault("upkeepCut", 0.0);
        }
        return MathUtil.clamp(cut, 0, 0.5);
    }

    /** When a player faction's world upkeep due was first owed, -1 when nothing is owed (the capital huts' rule, D-C55). */
    public static long upkeepSince(final WorldState state, final String factionId)
    {
        for (final Due d : Dues.of(state, factionId))
        {
            if (Category.UPKEEP.id().equals(d.category) && Account.WORLD.key().equals(d.creditor))
            {
                return d.since;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------------------------------------ effects

    /** Everything the buildings {@code factionId} uses give today, summed by key (town keys included). */
    public static Map<String, Double> effects(final WorldState state, final Content content, final String factionId)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        final Nation n = state.nation(factionId);
        for (final CapitalRecord.Core c : usedBy(state).getOrDefault(factionId, List.of()))
        {
            final CoreUnlockDef.Entry u = unlock(content, n, c.type);
            CoreBuildings.effects(content.coreBuildings.get(c.type), c.k, c.choice, u == null ? List.of() : u.drop)
                .forEach((k, v) -> out.merge(k, v, Double::sum));
        }
        return out;
    }

    /** Effects on the settlement {@code settlementId} (outputs {@code out.<resource>}, defence, food output share). */
    public static Map<String, Double> town(final WorldState state, final Content content, final String settlementId)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        if (content == null || settlementId == null || state.capitals.isEmpty())
        {
            return out;
        }
        for (final CapitalRecord rec : state.capitals.values())
        {
            for (final CapitalRecord.Core c : rec.core)
            {
                if (c.usedBy == null || c.k <= 0 || !settlementId.equals(c.settlement))
                {
                    continue;
                }
                final CoreUnlockDef.Entry u = unlock(content, state.nation(c.usedBy), c.type);
                CoreBuildings.effects(content.coreBuildings.get(c.type), c.k, c.choice, u == null ? List.of() : u.drop).forEach((k, v) -> {
                    if (CoreBuildings.TOWN.contains(k) || k.startsWith(CoreBuildings.OUT + "."))
                    {
                        out.merge(k, v, Double::sum);
                    }
                });
            }
        }
        return out;
    }

    /** Pilgrimage destination id of the Great Temple (agreed with Religion: {@code Pilgrimages.registerDestinations}). */
    public static final String GREAT_TEMPLE_PILGRIMAGE = "colonynations:great_temple";
    /** Its weight against Religion's own capital temple (1): design 13, agreed 2026-12-07. */
    public static final double GREAT_TEMPLE_WEIGHT = 2;

    /**
     * Design 7.3 row 11: every Great Temple at work (k >= 1) is a pilgrimage destination of the faction that uses it; Religion
     * keeps only those of a faction whose state religion is the pilgrims' and that holds the settlement.
     */
    public static List<com.aexm.colonynations.religion.Pilgrimages.Destination> greatTemples(final WorldState state)
    {
        final List<com.aexm.colonynations.religion.Pilgrimages.Destination> out = new ArrayList<>();
        for (final CapitalRecord rec : state.capitals.values())
        {
            for (final CapitalRecord.Core c : rec.core)
            {
                if ("great_temple".equals(c.type) && c.usedBy != null && c.k + 1e-9 >= 1)
                {
                    out.add(new com.aexm.colonynations.religion.Pilgrimages.Destination(c.settlement, c.usedBy, GREAT_TEMPLE_WEIGHT));
                }
            }
        }
        return out;
    }

    /** Design 7.6: the pillar input {@code capital_<type>} of a faction = sum of p x k over the buildings of that type it uses. */
    public static double pillar(final WorldState state, final Content content, final String factionId, final String type)
    {
        double v = 0;
        for (final CapitalRecord.Core c : usedBy(state).getOrDefault(factionId, List.of()))
        {
            if (c.type.equals(type))
            {
                v += CoreBuildings.pillar(content.coreBuildings.get(type), c.k);
            }
        }
        return MathUtil.round2(v);
    }
}
