package com.aexm.colonynations.economy.treasury;

import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * What player factions owe and what is owed to them (docs/economy/design.md 2.5). Pure.
 * <ul>
 *   <li>A payment a player faction owes ({@code Treasury.pay} to another account, {@code Treasury.upkeep}) becomes a
 *       {@link Due}: one per faction, creditor and category, amounts added up. The player pays it by action, whole
 *       emeralds, and the creditor is credited then (category as owed, from the world: the items were used up).</li>
 *   <li>Money paid to a player faction ({@code MoneyLedger} to its account) leaves the abstract world and waits in
 *       {@code EconomyRecord.payouts} until the server delivers it as emerald items to the capital colony.</li>
 * </ul>
 */
public final class Dues
{
    private Dues()
    {
    }

    /** Adds {@code amount} to what {@code faction} owes {@code creditor} for {@code category}. Returns the due. */
    public static Due add(final WorldState state, final String faction, final Account creditor, final double amount, final Category category,
                          final long day)
    {
        final double amt = MathUtil.round2(amount);
        if (faction == null || creditor == null || category == null || !(amt > 0))
        {
            return null;
        }
        final EconomyRecord rec = MoneyLedger.record(state);
        final String key = creditor.key();
        for (final Due d : rec.dues)
        {
            if (d.faction.equals(faction) && d.creditor.equals(key) && d.category.equals(category.id()))
            {
                d.amount = MathUtil.round2(d.amount + amt);
                d.day = day;
                return d;
            }
        }
        final Due d = new Due();
        d.id = "d" + rec.nextDue++;
        d.faction = faction;
        d.creditor = key;
        d.category = category.id();
        d.amount = amt;
        d.since = day;
        d.day = day;
        rec.dues.add(d);
        return d;
    }

    public static List<Due> of(final WorldState state, final String faction)
    {
        final List<Due> out = new ArrayList<>();
        if (state.economy != null)
        {
            for (final Due d : state.economy.dues)
            {
                if (d.faction.equals(faction))
                {
                    out.add(d);
                }
            }
        }
        return out;
    }

    public static Due find(final WorldState state, final String id)
    {
        if (state.economy != null && id != null)
        {
            for (final Due d : state.economy.dues)
            {
                if (id.equals(d.id))
                {
                    return d;
                }
            }
        }
        return null;
    }

    public static double total(final WorldState state, final String faction)
    {
        double t = 0;
        for (final Due d : of(state, faction))
        {
            t += d.amount;
        }
        return MathUtil.round2(t);
    }

    /** Whole emeralds the player pays for this due now: the whole part, at least 1 while anything is owed. */
    public static int payable(final Due d)
    {
        return d == null || d.amount <= 1e-9 ? 0 : (int) Math.max(1, Math.floor(d.amount + 1e-9));
    }

    /**
     * The player handed over {@code items} emeralds for the due: its creditor is credited (from the world, as the items
     * are used up) and the due falls; a due paid down to below 0.01 is closed. Returns what was credited.
     */
    public static double settle(final WorldState state, final Due d, final int items, final long day)
    {
        if (d == null || items <= 0)
        {
            return 0;
        }
        final EconomyRecord rec = MoneyLedger.record(state);
        final double credited = MathUtil.round2(Math.min(items, d.amount));
        final Category cat = Category.of(d.category);
        final Account to = Account.parse(d.creditor);
        if (to != null && !to.world())
        {
            if (MoneyLedger.credit(state, to, credited, cat == null ? Category.OTHER : cat, day, "paid by " + d.faction) != MoneyLedger.Result.OK)
            {
                // the creditor is gone: the money still left the player, logged as used up
                MoneyLedger.passThrough(state, credited, cat == null ? Category.OTHER : cat, cat == null ? Category.OTHER : cat, day, d.id);
            }
        }
        else
        {
            MoneyLedger.passThrough(state, credited, cat == null ? Category.OTHER : cat, cat == null ? Category.OTHER : cat, day, d.id);
        }
        // the player's own books show it as money out
        rec.book(d.faction).row(day).out.merge(d.category, credited, Double::sum);
        d.amount = MathUtil.round2(d.amount - items);
        if (d.amount < 0.01)
        {
            rec.dues.remove(d);
        }
        return credited;
    }

    /** Money paid to a player faction, waiting to be delivered as items. */
    public static void payout(final WorldState state, final String faction, final double amount)
    {
        if (amount > 0)
        {
            MoneyLedger.record(state).payouts.merge(faction, MathUtil.round2(amount), (a, b) -> MathUtil.round2(a + b));
        }
    }

    /** Takes the whole emeralds waiting for {@code faction} (the fraction stays). */
    public static int takePayout(final WorldState state, final String faction)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final double owed = rec.payouts.getOrDefault(faction, 0.0);
        final int items = (int) Math.floor(owed + 1e-9);
        if (items <= 0)
        {
            return 0;
        }
        final double left = MathUtil.round2(owed - items);
        if (left < 0.01)
        {
            rec.payouts.remove(faction);
        }
        else
        {
            rec.payouts.put(faction, left);
        }
        return items;
    }
}
