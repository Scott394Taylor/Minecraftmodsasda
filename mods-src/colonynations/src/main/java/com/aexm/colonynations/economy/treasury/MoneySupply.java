package com.aexm.colonynations.economy.treasury;

import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

/**
 * The abstract money supply and the conservation identity (docs/economy/design.md 2.2 and 4.1). Pure.
 * <pre>
 *   total     = sum of faction treasuries + town purses + citizen purses + payrolls (Phase 3b)
 *   pending   = purse refills not yet booked (Settlement.purseAccrued - EconomyRecord.purseLogged)
 *   identity  : total = baseline + created - destroyed + pending
 * </pre>
 * The physical emeralds players hold are not part of it: they enter and leave through categories with the world on
 * the other side.
 */
public final class MoneySupply
{
    private MoneySupply()
    {
    }

    public static double total(final WorldState state)
    {
        double t = 0;
        for (final Nation n : state.nations.values())
        {
            t += Math.max(0, n.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0));
        }
        for (final Settlement s : state.settlements.values())
        {
            t += Math.max(0, s.purse);
        }
        final EconomyRecord rec = MoneyLedger.record(state);
        for (final double v : rec.households.values())
        {
            t += Math.max(0, v);
        }
        for (final double v : rec.payroll.values())
        {
            t += Math.max(0, v);
        }
        return MathUtil.round2(t);
    }

    public static double pending(final WorldState state)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        double p = 0;
        for (final Settlement s : state.settlements.values())
        {
            p += s.purseAccrued - rec.purseLogged.getOrDefault(s.id, 0.0);
        }
        return MathUtil.round2(p);
    }

    /** What the identity says the total should be; NaN before the first dawn set the baseline. */
    public static double expected(final WorldState state)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        if (rec.baseline < 0)
        {
            return Double.NaN;
        }
        return MathUtil.round2(rec.baseline + EconomyRecord.sum(rec.created) - EconomyRecord.sum(rec.destroyed) + pending(state));
    }

    /** total - expected (0 when every emerald is accounted for, NaN before the baseline). */
    public static double drift(final WorldState state)
    {
        return MathUtil.round2(total(state) - expected(state));
    }
}
