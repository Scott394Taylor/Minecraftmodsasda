package com.aexm.colonynations.government;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

/**
 * An AI faction's emeralds until the Emerald Economy module (06) brings a real treasury: the treasury's abstract
 * {@code currency} (ransoms, the jizya) and the purse of its capital's market (docs/13-phase-4.md "Purse"). Pays from
 * the treasury first, then the purse. Pure: no Minecraft classes.
 */
public final class Treasury
{
    public static final String CURRENCY = com.aexm.colonynations.event.Events.CURRENCY;

    private Treasury()
    {
    }

    /** Emeralds the faction can pay now: its treasury's currency plus its capital's purse (a player's colony has none). */
    public static double funds(final WorldState state, final Nation n, final long day)
    {
        double f = Math.max(0, n.treasury.getOrDefault(CURRENCY, 0.0));
        final Settlement cap = state.settlement(n.capital);
        if (cap != null && !cap.playerOwned)
        {
            f += Math.max(0, Market.purse(cap, day));
        }
        return f;
    }

    /** Adds emeralds to the treasury's currency. */
    public static void income(final Nation n, final double amount)
    {
        if (amount > 0)
        {
            n.treasury.put(CURRENCY, MathUtil.round2(Math.max(0, n.treasury.getOrDefault(CURRENCY, 0.0)) + amount));
        }
    }

    /** Pays up to {@code amount}: the treasury first, then the capital's purse. Returns what was paid. */
    public static double spend(final WorldState state, final Nation payer, final double amount, final long day)
    {
        if (amount <= 0)
        {
            return 0;
        }
        double left = amount;
        final double cur = Math.max(0, payer.treasury.getOrDefault(CURRENCY, 0.0));
        final double fromTreasury = Math.min(cur, left);
        if (fromTreasury > 0)
        {
            payer.treasury.put(CURRENCY, MathUtil.round2(cur - fromTreasury));
            left -= fromTreasury;
        }
        final Settlement cap = state.settlement(payer.capital);
        if (left > 0 && cap != null && !cap.playerOwned)
        {
            final double purse = Math.max(0, Market.purse(cap, day));
            final double fromPurse = Math.min(purse, left);
            cap.purse = MathUtil.round2(purse - fromPurse);
            left -= fromPurse;
        }
        return MathUtil.round2(amount - left);
    }
}
