package com.aexm.colonynations.economy.treasury;

import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Bankruptcy (spec 06 "treasury below zero with upkeep due"; docs/economy/design.md section 2.7). Pure.
 * <pre>
 *   unpaid upkeep           -> arrears[f] (the day the oldest part fell due is kept)
 *   bankrupt                 while funds - arrears - janissaryArrears < 0 and upkeep fell due today
 *   at dawn                  arrears are paid first, from any funds (category arrears)
 *   arrears older than 60 d  written off, Legitimacy -5
 *   event                    once when it goes bankrupt; again only after 10 days without being bankrupt
 *   while bankrupt           Stability target -5 (GovStats.target)
 * </pre>
 * Worked example: funds 3.0, upkeep 4.4 due: pays 3.0, arrears 1.4, 0 - 1.4 &lt; 0, bankrupt, shortfall 1.4. Next dawn
 * the faction mined 0.6: 0.6 goes to the arrears first (now 0.8).
 */
public final class Bankruptcy
{
    /** A faction went bankrupt today: what it was short of and what it owed (for BankruptcyEvent). */
    public record Notice(String faction, double shortfall, double arrears, long day)
    {
    }

    private Bankruptcy()
    {
    }

    /** Upkeep of {@code amountDue} fell due today and {@code unpaid} of it was not paid. */
    public static void due(final WorldState state, final String faction, final double amountDue, final double unpaid, final long day)
    {
        if (faction == null || !(amountDue > 0))
        {
            return;
        }
        final EconomyRecord rec = MoneyLedger.record(state);
        rec.dueDay.put(faction, day);
        if (unpaid > 1e-9)
        {
            rec.arrears.merge(faction, MathUtil.round2(unpaid), (x, y) -> MathUtil.round2(x + y));
            rec.arrearsSince.putIfAbsent(faction, day);
        }
        check(state, faction, day);
    }

    public static double arrears(final WorldState state, final String faction)
    {
        return state.economy == null ? 0 : state.economy.arrears.getOrDefault(faction, 0.0);
    }

    /** What the faction owes in all: its arrears plus its Janissaries' unpaid wages. */
    public static double owed(final WorldState state, final Nation n)
    {
        return arrears(state, n.id) + (n.gov == null ? 0 : Math.max(0, n.gov.janissaryArrears));
    }

    /** funds - owed (negative = short). */
    public static double margin(final WorldState state, final Nation n, final long day)
    {
        return MathUtil.round2(Treasury.funds(state, n, day) - owed(state, n));
    }

    /** Applies the bankruptcy test for a faction whose upkeep fell due today. */
    static void check(final WorldState state, final String faction, final long day)
    {
        final Nation n = state.nation(faction);
        final EconomyRecord rec = MoneyLedger.record(state);
        if (n == null || n.gov == null || !EconomySettings.get().enabled())
        {
            return;
        }
        final double margin = margin(state, n, day);
        if (margin >= -1e-9)
        {
            return;
        }
        final Long last = rec.lastBankruptDay.get(faction);
        if (!n.gov.bankrupt && (last == null || day - last > EconomySettings.get().solventDays()))
        {
            rec.bankruptEventDay.put(faction, day);
            rec.notices.add(new Notice(faction, MathUtil.round2(-margin), MathUtil.round2(owed(state, n)), day));
        }
        n.gov.bankrupt = true;
        rec.lastBankruptDay.put(faction, day);
    }

    /**
     * The dawn step, before the day's upkeep: pays arrears from whatever came in, writes off old arrears, and clears the
     * flag of factions that are solvent again or had no upkeep due yesterday. Returns the factions written off today.
     */
    public static List<String> dawn(final WorldState state, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final EconomySettings set = EconomySettings.get();
        final List<String> writtenOff = new ArrayList<>();
        for (final Map.Entry<String, Double> e : List.copyOf(rec.arrears.entrySet()))
        {
            final String f = e.getKey();
            final Nation n = state.nation(f);
            if (n == null || n.ended())
            {
                rec.arrears.remove(f);
                rec.arrearsSince.remove(f);
                continue;
            }
            final double paid = Treasury.spend(state, n, e.getValue(), day, Category.ARREARS);
            final double left = MathUtil.round2(e.getValue() - paid);
            if (left <= 1e-9)
            {
                rec.arrears.remove(f);
                rec.arrearsSince.remove(f);
                continue;
            }
            rec.arrears.put(f, left);
            final long since = rec.arrearsSince.getOrDefault(f, day);
            if (day - since >= set.writeOffDays())
            {
                rec.writtenOff = MathUtil.round2(rec.writtenOff + left);
                rec.arrears.remove(f);
                rec.arrearsSince.remove(f);
                writtenOff.add(f);
                if (set.enabled() && n.gov != null)
                {
                    GovStats.shock(n.gov, "legitimacy", -set.legitimacyCost());
                }
            }
        }
        for (final Nation n : state.nations.values())
        {
            if (n.gov == null || !n.gov.bankrupt)
            {
                continue;
            }
            final long dueDay = rec.dueDay.getOrDefault(n.id, -1L);
            if (!set.enabled() || n.ended() || dueDay < day - 1 || margin(state, n, day) >= -1e-9)
            {
                n.gov.bankrupt = false;
            }
        }
        return writtenOff;
    }
}
