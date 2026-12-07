package com.aexm.colonynations.core;

import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.economy.treasury.FactionBook;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Treasury page of the Government bookmark (Emerald Economy Phase 1b, docs/economy/design.md sections 2.5 and 14):
 * the faction's emeralds as last counted, what it owes with a Pay button per due, what is on its way to it, and 30 days
 * of income and spending by category. Server side; the rows travel in {@link NationsViewPayload}.
 */
public final class EconomyPages
{
    /** Government page id and action verbs. */
    public static final String PAGE = "treasury";
    public static final String PAY = "treasury_pay";

    private EconomyPages()
    {
    }

    public static Row menuRow(final WorldState state, final Nation self)
    {
        final double owed = Dues.total(state, self.id);
        final Component text = Component.translatable("colonynations.economy.menu", fmt(counted(state, self)), fmt(owed));
        return new Row(text, "gov:" + PAGE, Component.translatable("colonynations.gov.open"), owed >= 1 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN);
    }

    private static double counted(final WorldState state, final Nation self)
    {
        final EconomyRecord.PlayerCount c = state.economy == null ? null : state.economy.counts.get(self.id);
        return c == null ? 0 : c.emeralds;
    }

    /** Phase 2a (design 7.1, 7.4): the page with the faction's exchange mode and any change of mode under way. */
    public static void page(final List<Row> rows, final WorldState state, final com.aexm.colonynations.data.Content content, final Nation self)
    {
        page(rows, state, self);
        final com.aexm.colonynations.data.ExchangeModeDef mode = com.aexm.colonynations.economy.mode.ExchangeModes.of(content, self);
        final Settlement cap = state.settlement(self.capital);
        final double share = com.aexm.colonynations.economy.mode.ExchangeModes.coinShare(state, content, self,
            cap == null ? com.aexm.colonynations.settlement.SettlementTier.VILLAGE : cap.tier, state.day);
        rows.add(Row.line(Component.translatable("colonynations.economy.mode_line",
            Component.translatable("colonynations.economy.mode." + mode.mode), String.valueOf(Math.round(share * 100))), NationsViewPayload.HEADER));
        final long left = com.aexm.colonynations.economy.mode.ExchangeModes.daysLeft(state, self, state.day);
        if (left > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.economy.mode_changing", String.valueOf(left))));
        }
    }

    public static void page(final List<Row> rows, final WorldState state, final Nation self)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final long day = state.day;
        rows.add(Row.line(Component.translatable("colonynations.economy.note", Component.translatable("colonynations.economy.storage."
            + EconomyService.treasuryStorage().id()))));
        final EconomyRecord.PlayerCount c = rec.counts.get(self.id);
        final Settlement cap = state.settlement(self.capital);
        rows.add(Row.line(c == null ? Component.translatable("colonynations.economy.count.never", cap == null ? "-" : cap.name)
            : Component.translatable("colonynations.economy.count", String.valueOf(c.emeralds), cap == null ? "-" : cap.name, String.valueOf(c.day)),
            NationsViewPayload.HEADER));
        if (self.isAi())
        {
            rows.add(Row.line(Component.translatable("colonynations.economy.ai_funds", fmt2(com.aexm.colonynations.government.Treasury.funds(state, self, day)),
                fmt2(Bankruptcy.arrears(state, self.id)))));
        }
        final List<Due> dues = Dues.of(state, self.id);
        if (dues.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.economy.due.nothing")));
        }
        for (final Due d : dues)
        {
            rows.add(Row.button(Component.translatable("colonynations.economy.due.line", fmt2(d.amount), category(d.category), creditor(state, d.creditor),
                String.valueOf(d.since)), "gov:" + PAY + ":" + d.id, Component.translatable("colonynations.economy.due.pay", String.valueOf(Dues.payable(d)))));
        }
        final double coming = rec.payouts.getOrDefault(self.id, 0.0);
        if (coming >= 0.01)
        {
            rows.add(Row.line(Component.translatable("colonynations.economy.coming", fmt2(coming)), NationsViewPayload.GOOD));
        }
        final FactionBook book = rec.books.get(self.id);
        rows.add(Row.line(Component.translatable("colonynations.economy.in", String.valueOf(FactionBook.DAYS),
            breakdown(book == null ? Map.of() : book.total(true, day, FactionBook.DAYS))), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.economy.out", String.valueOf(FactionBook.DAYS),
            breakdown(book == null ? Map.of() : book.total(false, day, FactionBook.DAYS))), NationsViewPayload.HEADER));
        final double income = EconomyDay.income(state, self, day);
        if (!Double.isNaN(income))
        {
            rows.add(Row.line(Component.translatable("colonynations.economy.income", fmt2(income))));
        }
    }

    private static Component category(final String id)
    {
        return Component.translatable("colonynations.economy.category." + id);
    }

    private static Component creditor(final WorldState state, final String key)
    {
        final Account a = Account.parse(key);
        if (a == null || a.world())
        {
            return Component.translatable("colonynations.economy.creditor.world");
        }
        if (a.kind() == Account.Kind.FACTION)
        {
            final Nation n = state.nation(a.id());
            return Component.literal(n == null ? a.id() : n.name);
        }
        final Settlement s = state.settlement(a.id());
        return Component.literal(s == null ? a.id() : s.name);
    }

    private static Component breakdown(final Map<String, Double> m)
    {
        if (m.isEmpty())
        {
            return Component.translatable("colonynations.command.economy.none");
        }
        final net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean first = true;
        for (final Map.Entry<String, Double> e : m.entrySet())
        {
            if (!first)
            {
                out.append(", ");
            }
            first = false;
            out.append(category(e.getKey())).append(" " + fmt2(e.getValue()));
        }
        return out;
    }

    private static String fmt(final double v)
    {
        return String.valueOf(Math.round(v));
    }

    private static String fmt2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
