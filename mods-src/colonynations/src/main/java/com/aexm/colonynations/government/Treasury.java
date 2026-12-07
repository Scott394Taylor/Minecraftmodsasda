package com.aexm.colonynations.government;

import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

/**
 * A faction's emeralds: the treasury's abstract {@code currency} plus, for an AI faction, its capital's purse
 * (docs/13-phase-4.md "Purse"). Since the Emerald Economy (docs/economy/design.md section 2.4) every change is a logged
 * transfer through {@link MoneyLedger}; the signatures of {@link #funds} and {@link #spend} are kept for their callers
 * (Outposts among them). Pure: no Minecraft classes.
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
        final Settlement cap = capitalPurse(state, n);
        if (cap != null)
        {
            f += Math.max(0, Market.purse(cap, day));
        }
        return f;
    }

    /** Emeralds that come into the faction's treasury from outside (a tax, a mine, a head start), logged. */
    public static void income(final WorldState state, final Nation n, final double amount, final long day, final Category category)
    {
        if (amount > 0)
        {
            MoneyLedger.credit(state, Account.faction(n.id), amount, category, day, null);
        }
    }

    /**
     * What a faction is worth in emeralds for a share-of-funds demand (peace tribute, a treaty's tribute): its
     * {@link #funds} for an AI faction; for a player's faction the emeralds last counted in its capital's storage (Phase
     * 1b, design 2.5) plus anything left in its old abstract treasury. {@link #funds} itself stays what can be paid now.
     */
    public static double wealth(final WorldState state, final Nation n, final long day)
    {
        if (n == null || n.isAi())
        {
            return n == null ? 0 : funds(state, n, day);
        }
        final com.aexm.colonynations.economy.EconomyRecord.PlayerCount c = state.economy == null ? null : state.economy.counts.get(n.id);
        return funds(state, n, day) + (c == null ? 0 : Math.max(0, c.emeralds));
    }

    /** Pays up to {@code amount}: the treasury first, then the capital's purse; the money leaves the world. */
    public static double spend(final WorldState state, final Nation payer, final double amount, final long day)
    {
        return spend(state, payer, amount, day, Category.OTHER);
    }

    /** Same, with what it was for (design 2.3). Returns what was paid. */
    public static double spend(final WorldState state, final Nation payer, final double amount, final long day, final Category category)
    {
        return payNow(state, payer, Account.WORLD, amount, day, category);
    }

    /**
     * Pays up to {@code amount} to {@code to} (another faction's treasury, a town's purse, or the world): the treasury
     * first, then the capital's purse. Returns what was paid; nothing is created or lost on the way. A player's faction
     * paying another account pays nothing now: the amount becomes a due its player pays by action (design 2.5).
     */
    public static double pay(final WorldState state, final Nation payer, final Account to, final double amount, final long day,
                             final Category category)
    {
        if (payer != null && !payer.isAi() && to != null && !to.world() && amount > 0)
        {
            Dues.add(state, payer.id, to, amount, category, day);
            return 0;
        }
        return payNow(state, payer, to, amount, day, category);
    }

    private static double payNow(final WorldState state, final Nation payer, final Account to, final double amount, final long day,
                                 final Category category)
    {
        if (!(amount > 0) || payer == null)
        {
            return 0;
        }
        final double want = MathUtil.round2(amount);
        double paid = MoneyLedger.transferUpTo(state, Account.faction(payer.id), to, want, category, day, null);
        final Settlement cap = capitalPurse(state, payer);
        if (paid + 1e-9 < want && cap != null)
        {
            paid += MoneyLedger.transferUpTo(state, Account.town(cap.id), to, want - paid, category, day, null);
        }
        return MathUtil.round2(paid);
    }

    /**
     * Upkeep that falls due today (design 2.7): pays what it can to the world and books the rest as arrears, which
     * count toward bankruptcy. Returns what was paid.
     */
    public static double upkeep(final WorldState state, final Nation payer, final double amount, final long day, final Category category)
    {
        if (payer != null && !payer.isAi())
        {
            // a player's faction: owed, paid by action (design 2.5); no arrears, no bankruptcy
            Dues.add(state, payer.id, Account.WORLD, amount, category, day);
            return 0;
        }
        final double paid = spend(state, payer, amount, day, category);
        Bankruptcy.due(state, payer.id, amount, amount - paid, day);
        return paid;
    }

    /** The capital whose purse counts as the faction's funds: an AI faction's capital town, else null. */
    static Settlement capitalPurse(final WorldState state, final Nation n)
    {
        final Settlement cap = state.settlement(n.capital);
        return cap != null && !cap.playerOwned ? cap : null;
    }
}
