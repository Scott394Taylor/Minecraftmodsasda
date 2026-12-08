package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.EconomyRules;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Outposts Phase 3 (docs/outposts/design.md section 8): supply and isolation (pure).
 * <p>
 * An outpost is cut off when the faction network finds no path to the capital, when the straight line to its parent
 * crosses {@code enemyChunks} (3) or more chunks owned by a faction at war with its owner, or (Phase 5a) when it is a
 * contested siege objective. Each dawn it receives {@code sendCap x C / 100} days of food (none while cut off, at most
 * what a simulated parent can spare), eats one, and its garrison's morale and readiness follow (8.2). The numbers are game
 * balance; the decline is a game rule (Historical Basis section 18 describes no outpost's supply).
 * <p>
 * Morale here is the garrison's ({@link OutpostRecord#morale}), which the defense rating reads; MineColonies' happiness
 * and a real colony's food are never changed (D-O16).
 */
public final class Supply
{
    private Supply()
    {
    }

    /** What one day did. {@code changed}: the cut-off state flipped today. */
    public record Day(boolean cutOff, boolean changed, boolean starving, double sent, double parentFood)
    {
    }

    /** Owner of a chunk (territory), or null when unknown or unowned. */
    @FunctionalInterface
    public interface Owners
    {
        String at(int chunkX, int chunkZ);
    }

    /**
     * Chunks on the straight line from {@code s} to {@code parent} owned by a faction {@code enemy} accepts (at war with the
     * outpost's owner). The two end chunks count too (an enemy holding them holds the road's ends).
     */
    public static int enemyChunks(final Settlement s, final Settlement parent, final Owners owners, final Predicate<String> enemy)
    {
        if (s == null || parent == null || owners == null || enemy == null)
        {
            return 0;
        }
        final Set<Long> line = new HashSet<>();
        TerritoryInputs.line(s.x >> 4, s.z >> 4, parent.x >> 4, parent.z >> 4, line);
        int n = 0;
        for (final long key : line)
        {
            final String owner = owners.at(Grid.x(key), Grid.z(key));
            if (owner != null && enemy.test(owner))
            {
                n++;
            }
        }
        return n;
    }

    /**
     * Design 3.4: after the day's supply, an AI outpost's upkeep. {@code paid} below {@code due} lowers the garrison's
     * morale by {@code cutOffMorale} (1) and counts an unpaid day; a fully paid day resets the count.
     */
    public static void upkeep(final OutpostRulesDef.Supply rules, final OutpostRecord r, final double due, final double paid)
    {
        if (due > 0 && paid + 1e-9 < due)
        {
            r.morale = MathUtil.round2(Math.max(0, r.morale - rules.cutOffMorale));
            r.unpaidDays++;
        }
        else
        {
            r.unpaidDays = 0;
        }
    }

    /** Design 8.1 (siege objectives join in Phase 5a). */
    public static boolean cutOff(final OutpostRulesDef.Supply rules, final boolean networkCut, final int enemyChunks)
    {
        return networkCut || enemyChunks >= rules.enemyChunks;
    }

    /** Fills a record that never ran: food the settlers brought, morale from the settlement (else the resting value), full readiness. */
    public static void start(final OutpostRulesDef.Supply rules, final Settlement s, final OutpostRecord r)
    {
        if (r.supplyDays < 0)
        {
            r.supplyDays = rules.start;
        }
        if (r.morale < 0)
        {
            r.morale = MathUtil.round2(s != null && s.morale > 0 ? MathUtil.clamp(s.morale, 0, 100) : rules.moraleRest);
        }
        if (r.readiness < 0)
        {
            r.readiness = 1;
        }
    }

    /**
     * One dawn (design 8.2). {@code connectivity} is the outpost's network connectivity (0 to 100; below 0 = not measured,
     * read as 100). {@code parent} is the supplying settlement; {@code parentSimulated} true when Colony Nations simulates it,
     * so it pays the food from its stock (population x 1.0 a day sent, keeping one day for its own people); a real parent
     * colony pays nothing (the line is abstract until a freight module offers one, D-O16).
     */
    public static Day day(final OutpostRulesDef.Supply rules, final Settlement s, final OutpostRecord r, final Settlement parent,
                          final boolean parentSimulated, final boolean cut, final double connectivity)
    {
        return day(rules, s, r, parent, parentSimulated, cut, connectivity, rules.sendCap);
    }

    /**
     * Same, with the send cap of the owner's outpost form (Phase 5b, design 12.1: the Sapa Empire's tambo sends up to 4,
     * game balance) in place of {@code rules.sendCap}.
     */
    public static Day day(final OutpostRulesDef.Supply rules, final Settlement s, final OutpostRecord r, final Settlement parent,
                          final boolean parentSimulated, final boolean cut, final double connectivity, final double sendCap)
    {
        start(rules, s, r);
        final boolean before = r.cutOff;
        final double c = connectivity < 0 ? 100 : MathUtil.clamp(connectivity, 0, 100);
        double sent = cut || parent == null ? 0 : Math.max(0, sendCap) * c / 100.0;
        double parentFood = -1;
        if (sent > 0 && parentSimulated)
        {
            final double perDay = Math.max(1, s.population) * EconomyRules.FOOD_PER_CITIZEN;
            final double food = parent.stock(Resource.FOOD);
            final double keep = Math.max(0, parent.population) * EconomyRules.FOOD_PER_CITIZEN;
            final double spare = Math.max(0, food - keep) / perDay;
            sent = Math.min(sent, spare);
            parentFood = MathUtil.round2(food - sent * perDay);
            parent.setStock(Resource.FOOD, parentFood);
        }
        sent = MathUtil.round2(sent);
        final boolean starving = r.supplyDays < 1 && sent < 1;
        r.supplyDays = MathUtil.round2(MathUtil.clamp(r.supplyDays + sent - 1, 0, rules.max));
        if (starving)
        {
            r.morale = Math.max(0, r.morale - rules.starveMorale);
        }
        else if (cut)
        {
            r.morale = Math.max(0, r.morale - rules.cutOffMorale);
        }
        else if (r.morale < rules.moraleRest)
        {
            r.morale = Math.min(rules.moraleRest, r.morale + rules.moraleStep);
        }
        else
        {
            r.morale = Math.max(rules.moraleRest, r.morale - rules.moraleStep);
        }
        r.morale = MathUtil.round2(r.morale);
        r.readiness = MathUtil.round2(starving ? Math.max(rules.readinessMin, r.readiness - rules.readinessStep) : Math.min(1, r.readiness + rules.readinessStep));
        r.lowMoraleDays = r.morale < rules.lowMorale ? r.lowMoraleDays + 1 : 0;
        r.cutOff = cut;
        r.cutOffDays = cut ? r.cutOffDays + 1 : 0;
        return new Day(cut, before != cut, starving, sent, parentFood);
    }

    /** One outpost's dawn: what {@link #day} did, whether it is cut off and the enemy chunks on its road. */
    public record Result(Settlement outpost, Nation owner, OutpostRecord record, Day day, boolean cutOff, int enemyChunks)
    {
    }

    /** Enemy chunks on the straight line from an outpost to its parent (the server: territory on and at war; else 0). */
    @FunctionalInterface
    public interface Enemy
    {
        int chunks(Settlement outpost, Settlement parent);
    }

    /**
     * Design 8.1, 8.2 and 3.4 for every standing outpost (not a RUIN, with a record and an owner not ended), after the
     * faction network set {@code cutOff} and {@code connectivity}, as the server runs it ({@code OutpostService.supplyDay})
     * and the soak does: cut off by the network, by {@code forced} (a GameTest hook, null in play) or by {@code enemy};
     * {@link #day} with the owner's form's send cap; an AI owner pays the upkeep through the logged treasury
     * ({@code Category.OUTPOST}, arrears count toward bankruptcy). {@code simulated} tells which parents Colony Nations
     * simulates (they pay the food). The caller posts the events.
     */
    public static List<Result> dawn(final WorldState state, final Content content, final Set<String> forced, final Enemy enemy,
                                    final Predicate<Settlement> simulated)
    {
        final OutpostRulesDef.Supply rules = content.outpostRules().supply;
        final List<Result> out = new ArrayList<>();
        for (final Settlement s : new ArrayList<>(state.settlements.values()))
        {
            if (!Outposts.isOutpost(s) || s.state == SettlementState.RUIN)
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(state, s);
            final Nation n = state.nations.get(s.nation);
            if (r == null || n == null || n.ended())
            {
                continue;
            }
            final Settlement parent = r.parent == null ? null : state.settlements.get(r.parent);
            final int e = enemy == null ? 0 : enemy.chunks(s, parent);
            final boolean cut = cutOff(rules, s.cutOff || (forced != null && forced.contains(s.id)), e);
            final boolean parentSimulated = parent != null && simulated.test(parent);
            final Day d = day(rules, s, r, parent, parentSimulated, cut, s.connectivity, content.outpostForm(n.government).sendCap(rules));
            if (n.isAi())
            {
                final double due = content.outpostRules().cost.upkeep;
                upkeep(rules, r, due, due > 0 ? Treasury.upkeep(state, n, due, state.day, Category.OUTPOST) : 0);
            }
            out.add(new Result(s, n, r, d, cut, e));
        }
        return out;
    }
}
