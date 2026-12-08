package com.aexm.colonynations.economy;

import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.FactionBook;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

import java.util.List;

/**
 * The Emerald Economy's dawn step (docs/economy/design.md sections 2.7 and 4.3), run first in each new day. Pure.
 * <ol>
 *   <li>every AI town's purse refills for today (it used to refill only when something read it, so a read changed the
 *       save), and every refill since the last dawn is booked as {@code town_income} created from the world;</li>
 *   <li>attrition takes its share of every AI town purse and citizen purse (Phase 4b part 2, design 4.1);</li>
 *   <li>arrears are paid from what came in, old arrears are written off, solvent factions stop being bankrupt;</li>
 *   <li>on the first dawn the baseline of the conservation identity is set.</li>
 * </ol>
 */
public final class EconomyDay
{
    /** What the dawn did, for the server log and tests. */
    public record Result(double booked, List<String> writtenOff, double supply)
    {
    }

    private EconomyDay()
    {
    }

    public static Result dawn(final WorldState state, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        if (rec.lastDawn >= day)
        {
            return new Result(0, List.of(), MoneySupply.total(state));
        }
        rec.lastDawn = day;
        for (final Settlement s : state.settlements.values())
        {
            if (!s.playerOwned && s.state != SettlementState.RUIN)
            {
                Market.purse(s, day);
            }
        }
        final double booked = bookAccruals(state, day);
        // Phase 4b part 2 (design 4.1): attrition, the sink that keeps the supply bounded.
        if (EconomySettings.get().enabled())
        {
            MoneyLedger.attrition(state, EconomySettings.get().attrition(), day);
        }
        payOutOldTreasuries(state, day);
        // Phase 3b (design 10.2): purses and payroll of settlements that are gone leave the economy.
        com.aexm.colonynations.economy.citizen.CitizenTrade.dropGone(state, day);
        final List<String> off = Bankruptcy.dawn(state, day);
        if (rec.baseline < 0)
        {
            rec.baseline = MathUtil.round2(MoneySupply.total(state) - EconomyRecord.sum(rec.created) + EconomyRecord.sum(rec.destroyed)
                - MoneySupply.pending(state));
            rec.baselineDay = day;
        }
        return new Result(booked, off, MoneySupply.total(state));
    }

    /**
     * Phase 1b (design 2.5): a player's faction keeps no abstract emeralds. Whatever its old hidden treasury holds (from
     * a peace term or an admin command before 1b) leaves as a delivery of emerald items to its capital.
     */
    public static void payOutOldTreasuries(final WorldState state, final long day)
    {
        for (final Nation n : state.nations.values())
        {
            final double money = n.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0);
            if (!n.isAi() && !n.ended() && money >= 0.01
                && MoneyLedger.debit(state, Account.faction(n.id), money, Category.OTHER, day, "old treasury paid out") == MoneyLedger.Result.OK)
            {
                com.aexm.colonynations.economy.treasury.Dues.payout(state, n.id, money);
            }
        }
    }

    /** Books every purse refill not yet in the ledger. Returns the amount booked. */
    public static double bookAccruals(final WorldState state, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        double total = 0;
        for (final Settlement s : state.settlements.values())
        {
            final double delta = MathUtil.round2(s.purseAccrued - rec.purseLogged.getOrDefault(s.id, 0.0));
            if (delta > 0)
            {
                MoneyLedger.bookCreated(state, Account.town(s.id), delta, Category.TOWN_INCOME, day);
                rec.purseLogged.put(s.id, s.purseAccrued);
                total += delta;
            }
        }
        rec.purseLogged.keySet().removeIf(id -> state.settlement(id) == null);
        return MathUtil.round2(total);
    }

    /**
     * Income for Balance of Power (design 2.8): from the faction's books over the last 30 days, or over the days the
     * books cover when they are younger. NaN when the ledger has no full day yet (the caller then keeps D-P9).
     */
    public static double income(final WorldState state, final Nation n, final long day)
    {
        final EconomyRecord rec = state.economy;
        if (rec == null || rec.baselineDay < 0 || day <= rec.baselineDay || n == null)
        {
            return Double.NaN;
        }
        final FactionBook book = rec.books.get(n.id);
        final int window = (int) Math.min(FactionBook.DAYS, day - rec.baselineDay);
        return book == null ? 0 : MathUtil.round2(book.income(day, window));
    }
}
