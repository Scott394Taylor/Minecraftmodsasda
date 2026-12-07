package com.aexm.colonynations.economy;

import com.aexm.colonynations.api.INationsApi;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.FactionBook;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/** The Emerald Economy's public API answers (docs/economy/design.md section 16), worked out from the world state. Pure. */
public final class EconomyQueries
{
    private EconomyQueries()
    {
    }

    public static INationsApi.TreasuryInfo treasury(final WorldState state, final Nation n, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final FactionBook book = rec.books.get(n.id);
        final Settlement cap = state.settlement(n.capital);
        final double purse = cap == null || cap.playerOwned ? 0 : Math.max(0, Market.purse(cap, day));
        final double income = EconomyDay.income(state, n, day);
        return new INationsApi.TreasuryInfo(n.id, day, Treasury.funds(state, n, day), Math.max(0, n.treasury.getOrDefault(Treasury.CURRENCY, 0.0)),
            MathUtil.round2(purse), Bankruptcy.arrears(state, n.id), n.gov != null && n.gov.bankrupt, Double.isNaN(income) ? 0 : income,
            FactionBook.DAYS, rounded(book == null ? Map.of() : book.total(true, day, FactionBook.DAYS)),
            rounded(book == null ? Map.of() : book.total(false, day, FactionBook.DAYS)));
    }

    public static INationsApi.MoneySupplyInfo moneySupply(final WorldState state, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final double expected = MoneySupply.expected(state);
        return new INationsApi.MoneySupplyInfo(day, MoneySupply.total(state), rec.baseline, MathUtil.round2(EconomyRecord.sum(rec.created)),
            MathUtil.round2(EconomyRecord.sum(rec.destroyed)), MoneySupply.pending(state),
            Double.isNaN(expected) ? 0 : MoneySupply.drift(state), rounded(rec.created), rounded(rec.destroyed));
    }

    /** {@code f:<id>}, {@code t:<id>} or {@code w}; null if malformed. */
    public static Account parse(final String key)
    {
        if (key == null)
        {
            return null;
        }
        if (key.equals("w"))
        {
            return Account.WORLD;
        }
        if (key.length() > 2 && key.charAt(1) == ':')
        {
            return switch (key.charAt(0))
            {
                case 'f' -> Account.faction(key.substring(2));
                case 't' -> Account.town(key.substring(2));
                default -> null;
            };
        }
        return null;
    }

    /** The API's transfer: never debits a player's faction or colony (design 2.5). */
    public static MoneyLedger.Result transfer(final WorldState state, final String from, final String to, final double amount, final String category,
                                              final String note, final long day)
    {
        final Account a = parse(from);
        final Account b = parse(to);
        if (a == null || b == null || playerSide(state, a))
        {
            return MoneyLedger.Result.INVALID;
        }
        final Category cat = Category.of(category);
        return MoneyLedger.transfer(state, a, b, amount, cat == null ? Category.OTHER : cat, day, note);
    }

    static boolean playerSide(final WorldState state, final Account a)
    {
        return switch (a.kind())
        {
            case FACTION -> {
                final Nation n = state.nation(a.id());
                yield n != null && !n.isAi();
            }
            case TOWN -> {
                final Settlement s = state.settlement(a.id());
                yield s != null && s.playerOwned;
            }
            case WORLD -> false;
        };
    }

    private static Map<String, Double> rounded(final Map<String, Double> m)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, MathUtil.round2(v)));
        return java.util.Collections.unmodifiableMap(out);
    }
}
