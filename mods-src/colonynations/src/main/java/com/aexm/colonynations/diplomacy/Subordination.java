package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.strategy.Strategy;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.List;

/**
 * Balance of Power Phase 3c: treaties of submission (spec 04 section 3, Bandwagon "tribute, vassal treaty" and
 * Hegemonic "demand vassalage or tribute"; docs/power/design.md section 14). Pure.
 * <pre>
 *   lord     : the side with the higher Balance of Power when the treaty is signed (war strength when either has no
 *              Power Index record; a tie goes to the lower id); fixed for the treaty's life ({@code Treaty.lord})
 *   value    : V_goals of the treaty: lordValue to the lord; payerValue to the payer, + bandwagonValue when the payer
 *              follows Bandwagon toward the lord (its own strategy record)
 *   tribute  : every tributeDays after signing the payer pays min(tributeMax, tributeShare x funds) emeralds
 *              ({@link Treasury}); an AI lord's go to its treasury, a player's are owed to its faction and leave as
 *              emeralds by caravan (GovState.tributeDue); a player's faction pays from its abstract treasury only
 *   revolt   : an AI vassal whose Balance of Power reaches revoltRatio x its lord's breaks the vassal treaty (full
 *              break penalties; the lord gains a casus belli), unless it keeps its word (Wars.keepsWord)
 *   chains   : a vassal holds no vassals: becoming one frees its own, and it may not take any (Wars.submissionRefused)
 *   off      : with {@link #enabled} false, running treaties of submission end without penalty at the next dawn
 * </pre>
 */
public final class Subordination
{
    public static final String VASSAL = "vassal_treaty";
    public static final String TRIBUTE = "tribute_treaty";

    /** Config {@code power.vassals}; the server sets it each dawn and when the config loads. */
    public static volatile boolean enabled = true;

    /** One payment: what was due and what the payer could pay. */
    public record Payment(String payer, String lord, String type, double due, double paid)
    {
    }

    /** What one dawn did: treaties ended (revolt, switched off, a side gone) and payments. */
    public record Day(List<Treaties.Change> changes, List<Payment> payments, List<String> revolts)
    {
    }

    private Subordination()
    {
    }

    // ------------------------------------------------------------------------------------------------ who serves whom

    /** The side with the higher Balance of Power (war strength when either has no record); a tie goes to the lower id. */
    public static String stronger(final WorldState state, final Content content, final String x, final String y)
    {
        final double[] s = power(state, content, x, y);
        if (s[0] != s[1])
        {
            return s[0] > s[1] ? x : y;
        }
        return x.compareTo(y) <= 0 ? x : y;
    }

    /** Both sides' power on one scale: Balance of Power when both have a record, else war strength. */
    public static double[] power(final WorldState state, final Content content, final String x, final String y)
    {
        final PowerRecord px = state.power.get(x);
        final PowerRecord py = state.power.get(y);
        if (px != null && py != null)
        {
            return new double[] {px.bop, py.bop};
        }
        final Nation nx = state.nation(x);
        final Nation ny = state.nation(y);
        return new double[] {nx == null ? 0 : Wars.strength(state, content, nx), ny == null ? 0 : Wars.strength(state, content, ny)};
    }

    /** Whether {@code def} is a treaty of submission. */
    public static boolean subordinate(final Content content, final String type)
    {
        final TreatyDef def = content.treaties.get(type);
        return def != null && def.subordinate;
    }

    /** Running treaties of submission whose lord is {@code lord} and type {@code type} (null: any type). */
    public static List<Treaty> heldBy(final WorldState state, final Content content, final String lord, final String type, final long day)
    {
        final List<Treaty> out = new ArrayList<>();
        for (final Treaty t : state.treaties)
        {
            if (lord.equals(t.lord) && Treaties.running(t, day) && (type == null ? subordinate(content, t.type) : type.equals(t.type)))
            {
                out.add(t);
            }
        }
        return out;
    }

    /** {@code lord}'s vassals (ids), in treaty order. */
    public static List<String> vassals(final WorldState state, final String lord, final long day)
    {
        final List<String> out = new ArrayList<>();
        for (final Treaty t : state.treaties)
        {
            if (VASSAL.equals(t.type) && lord.equals(t.lord) && Treaties.running(t, day))
            {
                out.add(t.other(lord));
            }
        }
        return out;
    }

    /** The lord {@code id} serves under a vassal treaty, or null. */
    public static String lordOf(final WorldState state, final String id, final long day)
    {
        for (final Treaty t : state.treaties)
        {
            if (VASSAL.equals(t.type) && t.involves(id) && t.lord != null && !t.lord.equals(id) && Treaties.running(t, day))
            {
                return t.lord;
            }
        }
        return null;
    }

    /** The running vassal treaty between x and y, if any. */
    public static Treaty vassalTreaty(final WorldState state, final String x, final String y, final long day)
    {
        for (final Treaty t : state.treaties)
        {
            if (VASSAL.equals(t.type) && t.between(x, y) && Treaties.running(t, day))
            {
                return t;
            }
        }
        return null;
    }

    /** True when {@code payer} pays {@code lord} under a running treaty of submission (3b's standing tribute stops then). */
    public static boolean pays(final WorldState state, final Content content, final String payer, final String lord, final long day)
    {
        for (final Treaty t : state.treaties)
        {
            if (lord.equals(t.lord) && t.between(payer, lord) && Treaties.running(t, day) && subordinate(content, t.type))
            {
                return true;
            }
        }
        return false;
    }

    /** True when {@code observer} follows Bandwagon toward {@code target} (its saved strategy). */
    public static boolean bandwagons(final WorldState state, final String observer, final String target)
    {
        final StrategyRecord r = state.strategies.get(StrategyRecord.key(observer, target));
        return r != null && r.strategy() == Strategy.BANDWAGON;
    }

    // ------------------------------------------------------------------------------------------------ value

    /**
     * V_goals of a treaty of submission to {@code evaluator} with {@code other} (design 14.2): the lord's value, or the
     * payer's (plus the bandwagon value while it bandwagons with the lord). 0 for any other treaty or while switched off.
     */
    public static double value(final WorldState state, final Content content, final Nation evaluator, final Nation other, final TreatyDef def)
    {
        if (def == null || !def.subordinate || !enabled || evaluator == null || other == null)
        {
            return 0;
        }
        if (evaluator.id.equals(stronger(state, content, evaluator.id, other.id)))
        {
            return def.lordValue;
        }
        return def.payerValue + (bandwagons(state, evaluator.id, other.id) ? def.bandwagonValue : 0);
    }

    // ------------------------------------------------------------------------------------------------ changes

    /**
     * Signs {@code def} with {@code lord} as lord (a war's or an ultimatum's vassal treaty): the vassal's own vassals
     * are freed, its other treaties of submission end, then the treaty is signed. All without break penalties.
     */
    public static List<Treaties.Change> submit(final WorldState state, final Content content, final TreatyDef def, final Nation lord,
                                               final Nation vassal, final long day, final int ledgerCap)
    {
        final List<Treaties.Change> out = new ArrayList<>();
        if (def == null || lord == null || vassal == null || lord == vassal || lord.ended() || vassal.ended())
        {
            return out;
        }
        for (final Treaty t : List.copyOf(state.treaties))
        {
            if (!state.treaties.contains(t) || !Treaties.running(t, day) || !t.involves(vassal.id) || !subordinate(content, t.type))
            {
                continue;
            }
            // its own vassals and tributaries go free; its old lord loses it; a treaty with the new lord is superseded
            out.addAll(Treaties.withdraw(state, content, t, vassal.id, day, ledgerCap));
        }
        final Treaty t = Treaties.sign(state, content, def, lord.id, vassal.id, day, ledgerCap);
        t.lord = lord.id;
        state.log(new LedgerEntry(day, lord.id, vassal.id, "colonynations.ledger.submitted",
            List.of(Ledger.nation(vassal.id), Ledger.nation(lord.id), Ledger.treaty(def.id))), ledgerCap);
        out.add(new Treaties.Change(Treaties.Kind.SIGNED, t, lord.id));
        return out;
    }

    /**
     * The peace term {@code release_vassal}: {@code loser} frees its vassal whose capital lies nearest {@code winner}'s
     * (never the winner itself). Empty when it holds none.
     */
    public static List<Treaties.Change> release(final WorldState state, final Content content, final Nation winner, final Nation loser,
                                                final long day, final int ledgerCap)
    {
        if (winner == null || loser == null)
        {
            return List.of();
        }
        final Settlement home = state.settlement(winner.capital);
        Treaty best = null;
        double bestD = Double.MAX_VALUE;
        for (final String v : vassals(state, loser.id, day))
        {
            if (v.equals(winner.id))
            {
                continue;
            }
            final Nation n = state.nation(v);
            final Settlement cap = n == null ? null : state.settlement(n.capital);
            final double d = home == null || cap == null || !home.dimension.equals(cap.dimension) ? Double.MAX_VALUE / 2
                : Math.hypot(home.x - cap.x, home.z - cap.z);
            if (best == null || d < bestD)
            {
                best = vassalTreaty(state, loser.id, v, day);
                bestD = d;
            }
        }
        if (best == null)
        {
            return List.of();
        }
        final String freed = best.other(loser.id);
        final List<Treaties.Change> out = Treaties.withdraw(state, content, best, loser.id, day, ledgerCap);
        state.log(new LedgerEntry(day, winner.id, freed, "colonynations.ledger.released",
            List.of(Ledger.nation(freed), Ledger.nation(loser.id), Ledger.nation(winner.id))), ledgerCap);
        return out;
    }

    /** Revolt rule: {@code vassal}'s Balance of Power has reached {@code ratio} of {@code lord}'s. */
    public static boolean strongEnoughToRevolt(final WorldState state, final Content content, final String vassal, final String lord,
                                               final double ratio)
    {
        if (ratio <= 0)
        {
            return false;
        }
        final double[] p = power(state, content, vassal, lord);
        return p[1] <= 0 || p[0] >= ratio * p[1];
    }

    /**
     * One dawn (design 14.3), after treaties expire: ends treaties of submission while switched off or when a side is
     * gone, lets an AI vassal strong enough revolt (unless it keeps its word), and collects tribute that is due.
     */
    public static Day day(final WorldState state, final Content content, final long day, final int ledgerCap)
    {
        final List<Treaties.Change> changes = new ArrayList<>();
        final List<Payment> payments = new ArrayList<>();
        final List<String> revolts = new ArrayList<>();
        for (final Treaty t : List.copyOf(state.treaties))
        {
            final TreatyDef def = content.treaties.get(t.type);
            if (def == null || !def.subordinate || !state.treaties.contains(t) || !Treaties.running(t, day))
            {
                continue;
            }
            if (t.lord == null || !t.involves(t.lord))
            {
                t.lord = stronger(state, content, t.a, t.b);
            }
            final Nation lord = state.nation(t.lord);
            final Nation payer = state.nation(t.other(t.lord));
            if (!enabled || lord == null || payer == null || lord.ended() || payer.ended())
            {
                changes.addAll(Treaties.withdraw(state, content, t, lord != null && !lord.ended() ? t.lord : t.other(t.lord), day, ledgerCap));
                continue;
            }
            if (def.revoltRatio > 0 && payer.isAi() && !Wars.keepsWord(content, payer)
                && strongEnoughToRevolt(state, content, payer.id, lord.id, def.revoltRatio))
            {
                state.log(new LedgerEntry(day, payer.id, lord.id, "colonynations.ledger.revolt",
                    List.of(Ledger.nation(payer.id), Ledger.nation(lord.id), Ledger.treaty(t.type))), ledgerCap);
                changes.addAll(Treaties.breakTreaty(state, content, t, payer.id, day, ledgerCap));
                revolts.add(payer.id);
                continue;
            }
            final long since = t.paidDay < 0 ? t.signedDay : t.paidDay;
            if (def.tributeShare > 0 && day - since >= Math.max(1, def.tributeDays))
            {
                t.paidDay = day;
                final double due = MathUtil.round2(Math.min(def.tributeMax, Treasury.funds(state, payer, day) * def.tributeShare));
                final double paid = receive(state, payer, lord, due, day);
                payments.add(new Payment(payer.id, lord.id, t.type, due, paid));
                state.log(new LedgerEntry(day, payer.id, lord.id, "colonynations.ledger.tribute_paid",
                    List.of(Ledger.nation(payer.id), Ledger.nation(lord.id), String.valueOf(paid), Ledger.treaty(t.type))), ledgerCap);
            }
        }
        return new Day(changes, payments, revolts);
    }

    /**
     * Pays tribute (Emerald Economy design 3): an AI lord's goes to its treasury as a logged transfer; a player's is owed
     * and leaves the abstract world, then arrives by caravan (abstract treasury without a government). Returns what was paid.
     */
    static double receive(final WorldState state, final Nation payer, final Nation lord, final double amount, final long day)
    {
        if (!lord.isAi() && lord.gov != null)
        {
            final double paid = Treasury.spend(state, payer, amount, day, Category.TRIBUTE);
            lord.gov.tributeDue = MathUtil.round2(lord.gov.tributeDue + paid);
            return paid;
        }
        return Treasury.pay(state, payer, Account.faction(lord.id), amount, day, Category.TRIBUTE);
    }
}
