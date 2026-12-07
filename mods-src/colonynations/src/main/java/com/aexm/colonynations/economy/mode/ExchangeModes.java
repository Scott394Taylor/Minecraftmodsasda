package com.aexm.colonynations.economy.mode;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.MathUtil;

import java.util.Locale;

/**
 * Exchange modes (docs/economy/design.md section 7): which mode a faction's government runs, the coin share of each of
 * its settlements by tier, and the 30-day transition after a reform changes the mode (7.4). Pure.
 * <p>
 * A government with no {@code exchange_modes/} file (a datapack's own) runs the coin mode, labeled as a game default.
 * A player faction runs its chosen government's mode like an AI faction; without a government it runs the coin mode.
 */
public final class ExchangeModes
{
    /** The mode of a government without a file, and of a faction without a government. */
    public static final ExchangeModeDef DEFAULT = defaultMode();

    private ExchangeModes()
    {
    }

    private static ExchangeModeDef defaultMode()
    {
        final ExchangeModeDef d = new ExchangeModeDef();
        d.id = "default";
        d.mode = ExchangeModeDef.COIN;
        d.foreignCitizenTrade = true;
        return d;
    }

    public static ExchangeModeDef of(final Content content, final String government)
    {
        final ExchangeModeDef d = government == null || content == null ? null : content.exchangeModes.get(government);
        return d != null ? d : DEFAULT;
    }

    public static ExchangeModeDef of(final Content content, final Nation n)
    {
        return of(content, n == null ? null : n.government);
    }

    public static String tierId(final SettlementTier tier)
    {
        return (tier == null ? SettlementTier.HAMLET : tier).name().toLowerCase(Locale.ROOT);
    }

    /**
     * The effective coin share of a settlement of {@code tier} in faction {@code n} on {@code day}: the mode's share,
     * or during a reform transition the linear blend from the old share (design 7.4: day 12 of 30 from 0.6 to 1.0 is
     * 0.76).
     */
    public static double coinShare(final WorldState state, final Content content, final Nation n, final SettlementTier tier, final long day)
    {
        final String t = tierId(tier);
        final double target = of(content, n).coinShare(t);
        final EconomyRecord.ModeState m = state.economy == null || n == null ? null : state.economy.modes.get(n.id);
        if (m == null || !m.transition())
        {
            return target;
        }
        final double p = progress(m, day);
        final double from = m.fromShare[ExchangeModeDef.TIERS.indexOf(t)];
        return MathUtil.round2(from + (target - from) * p);
    }

    public static double coinShare(final WorldState state, final Content content, final Settlement s, final long day)
    {
        return coinShare(state, content, s.nation == null ? null : state.nation(s.nation), s.tier, day);
    }

    /** Share of the transition done on {@code day} (0..1); 1 when none runs. */
    public static double progress(final EconomyRecord.ModeState m, final long day)
    {
        if (m == null || !m.transition())
        {
            return 1;
        }
        final int days = Math.max(1, EconomySettings.get().reformDays());
        return MathUtil.clamp((day - m.start) / (double) days, 0, 1);
    }

    /** Days left of a faction's transition, or 0. */
    public static long daysLeft(final WorldState state, final Nation n, final long day)
    {
        final EconomyRecord.ModeState m = state.economy == null || n == null ? null : state.economy.modes.get(n.id);
        if (m == null || !m.transition())
        {
            return 0;
        }
        return Math.max(0, m.start + Math.max(1, EconomySettings.get().reformDays()) - day);
    }

    /**
     * The dawn step (design 7.4): notes each faction's government; when it changed since the last dawn and the mode's
     * coin shares differ, starts a transition from the shares in force that day (a transition that was still running
     * starts from where it had got to). Ends finished transitions and keeps {@code GovState.modeTransition} in step.
     *
     * @return factions whose transition started today
     */
    public static java.util.List<String> dawn(final WorldState state, final Content content, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final java.util.List<String> started = new java.util.ArrayList<>();
        final boolean on = EconomySettings.get().enabled();
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                rec.modes.remove(n.id);
                continue;
            }
            final String gov = n.government;
            EconomyRecord.ModeState m = rec.modes.get(n.id);
            if (m == null)
            {
                m = new EconomyRecord.ModeState();
                m.government = gov;
                rec.modes.put(n.id, m);
            }
            else if (gov != null && !gov.equals(m.government))
            {
                if (m.government != null && on)
                {
                    final double[] from = new double[4];
                    boolean differs = false;
                    for (int i = 0; i < 4; i++)
                    {
                        from[i] = blended(m, content, ExchangeModeDef.TIERS.get(i), day);
                        differs |= Math.abs(from[i] - of(content, gov).coinShare(ExchangeModeDef.TIERS.get(i))) > 1e-9;
                    }
                    if (differs)
                    {
                        m.from = m.government;
                        m.fromShare = from;
                        m.start = day;
                        started.add(n.id);
                    }
                }
                m.government = gov;
            }
            else if (gov == null)
            {
                m.government = null;
            }
            if (m.transition() && progress(m, day) >= 1)
            {
                m.from = null;
                m.fromShare = null;
                m.start = -1;
            }
            if (n.gov != null)
            {
                n.gov.modeTransition = on && m.transition();
            }
        }
        rec.modes.keySet().removeIf(id -> state.nation(id) == null);
        return started;
    }

    /** The share in force for a tier under the record's current government (blended if a transition runs). */
    private static double blended(final EconomyRecord.ModeState m, final Content content, final String tier, final long day)
    {
        final double target = of(content, m.government).coinShare(tier);
        if (!m.transition())
        {
            return target;
        }
        final double from = m.fromShare[ExchangeModeDef.TIERS.indexOf(tier)];
        return from + (target - from) * progress(m, day);
    }

    /**
     * Citizens of {@code seller}'s faction may trade with a buyer from {@code buyer}'s faction at Market stalls
     * (design 7.3): always within a faction; abroad only if the seller's mode allows foreign citizen trade.
     */
    public static boolean citizensTrade(final Content content, final Nation seller, final Nation buyer)
    {
        if (seller == null || buyer == null || seller.id.equals(buyer.id))
        {
            return true;
        }
        return of(content, seller).foreignCitizenTrade;
    }
}
