package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BankruptcyEvent;
import com.aexm.colonynations.api.event.TreasuryChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;

/**
 * The Emerald Economy on the server (Factions module 06; docs/economy/design.md): pushes the config to the pure rules
 * each tick, runs the dawn step first in each new day, and posts {@link TreasuryChangedEvent} and
 * {@link BankruptcyEvent} for what the ledger recorded.
 */
public final class EconomyService
{
    private EconomyService()
    {
    }

    /** Each tick, before anything moves money: the config's settings for the pure rules. */
    static void applySettings()
    {
        EconomySettings.set(NationsConfig.economySettings());
    }

    /** First thing each dawn (design 2.7 and 4.3). */
    static void onNewDay(final NationsService svc)
    {
        final WorldState state = svc.state();
        final EconomyDay.Result r = EconomyDay.dawn(state, state.day);
        for (final String f : r.writtenOff())
        {
            ColonyNations.LOGGER.info("Colony Nations economy: arrears of faction {} written off on day {}", f, state.day);
        }
        svc.markDirty();
    }

    /** Each tick, after the day's work: one TreasuryChangedEvent per faction whose funds moved, and new bankruptcies. */
    static void postEvents(final NationsService svc)
    {
        final WorldState state = svc.state();
        final EconomyRecord rec = state.economy;
        if (rec == null || (rec.changed.isEmpty() && rec.notices.isEmpty()))
        {
            return;
        }
        final long day = state.day;
        final List<Map.Entry<String, double[]>> changed = List.copyOf(rec.changed.entrySet());
        rec.changed.clear();
        for (final Map.Entry<String, double[]> e : changed)
        {
            final Nation n = state.nation(e.getKey());
            if (n != null && Math.abs(e.getValue()[0]) > 1e-9)
            {
                NeoForge.EVENT_BUS.post(new TreasuryChangedEvent(n.id, Math.round(e.getValue()[0] * 100.0) / 100.0, Treasury.funds(state, n, day)));
            }
        }
        final List<Bankruptcy.Notice> notices = List.copyOf(rec.notices);
        rec.notices.clear();
        for (final Bankruptcy.Notice b : notices)
        {
            ColonyNations.LOGGER.info("Colony Nations economy: faction {} is bankrupt on day {} (short {}, owes {})", b.faction(), b.day(),
                b.shortfall(), b.arrears());
            NeoForge.EVENT_BUS.post(new BankruptcyEvent(b.faction(), b.shortfall(), b.arrears()));
        }
        svc.markDirty();
    }

    /** For /colonynations and the API: the record, created if missing. */
    static EconomyRecord record(final NationsService svc)
    {
        return MoneyLedger.record(svc.state());
    }
}
