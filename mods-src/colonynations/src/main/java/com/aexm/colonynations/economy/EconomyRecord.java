package com.aexm.colonynations.economy;

import com.aexm.colonynations.economy.treasury.FactionBook;
import com.aexm.colonynations.economy.treasury.MoneyEntry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Emerald Economy's save (docs/economy/design.md section 15), {@code WorldState.economy}. Additive: the save
 * schema stays 2 and older builds ignore the field. Balances themselves stay where they always were
 * ({@code Nation.treasury}, {@code Settlement.purse}); this record holds the books, the log, arrears and the totals that
 * prove conservation.
 */
public final class EconomyRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    /** Per faction id: 30 days of income and expense by category. */
    public Map<String, FactionBook> books = new LinkedHashMap<>();
    /** Newest last, capped by {@code economy.logSize}. */
    public List<MoneyEntry> log = new ArrayList<>();
    /** Money created (from the world) and destroyed (to the world) since {@link #baselineDay}, by category id. */
    public Map<String, Double> created = new LinkedHashMap<>();
    public Map<String, Double> destroyed = new LinkedHashMap<>();
    /** Money supply when the record started counting (design 2.2); -1 until the first dawn. */
    public double baseline = -1;
    public long baselineDay = -1;
    /** Per settlement id: how much of {@code Settlement.purseAccrued} is already in {@link #created}. */
    public Map<String, Double> purseLogged = new LinkedHashMap<>();
    /** Per faction id: upkeep owed and not paid (design 2.7), and the day the oldest unpaid part became due. */
    public Map<String, Double> arrears = new LinkedHashMap<>();
    public Map<String, Long> arrearsSince = new LinkedHashMap<>();
    /** Per faction id: the last day upkeep fell due (bankruptcy needs "upkeep due today"). */
    public Map<String, Long> dueDay = new LinkedHashMap<>();
    /** Per faction id: the day it last went bankrupt (an event was posted), and the day it was last bankrupt. */
    public Map<String, Long> bankruptEventDay = new LinkedHashMap<>();
    public Map<String, Long> lastBankruptDay = new LinkedHashMap<>();
    /** Last day the dawn step ran. */
    public long lastDawn = -1;
    // Phase 1b (design 2.5): player factions
    /** What player factions owe, paid by a player action. */
    public List<com.aexm.colonynations.economy.treasury.Due> dues = new ArrayList<>();
    public long nextDue = 1;
    /** Per player faction: emeralds paid to it, waiting to be delivered as items. */
    public Map<String, Double> payouts = new LinkedHashMap<>();
    /** Per player faction: its emeralds as last counted (only ever counted where the chunks were already loaded). */
    public Map<String, PlayerCount> counts = new LinkedHashMap<>();

    // Phase 2a (design 7.4): exchange modes
    /** Per faction id: the government its mode was last read for, and a reform transition while one runs. */
    public Map<String, ModeState> modes = new LinkedHashMap<>();

    // Phase 2b (design 9.2): prices
    /** Per settlement id, per resource: the price each dawn, oldest first, at most {@code historyDays}. */
    public Map<String, Map<String, List<Double>>> priceHistory = new LinkedHashMap<>();
    /** "settlement|resource" keys whose spike was reported and has not yet fallen back below the mean. */
    public java.util.Set<String> spiking = new java.util.LinkedHashSet<>();
    public long lastPriceDay = -1;

    // Phase 3b (design 10.2): citizen trade in real colonies
    /** Per "settlementId|citizen": a citizen's purse (Account.Kind.HOUSEHOLD). Kept here, never in a MineColonies inventory. */
    public Map<String, Double> households = new LinkedHashMap<>();
    /** Per settlement id: the wage fund its citizens are paid from (Account.Kind.PAYROLL). */
    public Map<String, Double> payroll = new LinkedHashMap<>();
    /** Per "settlementId|citizen": what the citizen last bought and its purchasing power (design 10.2, 10.3). */
    public Map<String, com.aexm.colonynations.economy.citizen.CitizenTrade.State> citizens = new LinkedHashMap<>();
    /** Per settlement id: the last day its citizens were paid. */
    public Map<String, Long> paydays = new LinkedHashMap<>();

    // Phase 4a part 2 (design 6, 20.9): the player's Coin Mint
    /** Per player faction id: emeralds its Coin Mint struck on {@link #mintDay}. */
    public Map<String, Double> minted = new LinkedHashMap<>();
    /** The day {@link #minted} is for; an older day means nothing was struck yet today. */
    public long mintDay = -1;
    /**
     * Phase 4b part 1 (design 5.1, 20.11): the fingerprint of the emerald biome set the towns' richness was sampled
     * against; a different set (a pack change) makes every town sample again.
     */
    public String emeraldSet = "";
    /**
     * Phase 4b part 3 (design 5.3, 20.13): R_near per AI faction, the share of emerald country among the sampled chunks
     * within reach of its towns that it does not hold (Mineral Wealth). Absent until sampled.
     */
    public Map<String, Double> near = new LinkedHashMap<>();
    /** Phase 4b part 3: emerald-poor AI factions (income below upkeep over the last 30 days), with the first such dawn. */
    public Map<String, Long> poor = new LinkedHashMap<>();

    /** A faction's exchange-mode state: the government seen at the last dawn and the transition it started. */
    public static final class ModeState
    {
        public String government;
        /** The government before the reform, or null when no transition runs. */
        public String from;
        /** Coin shares by tier (hamlet, village, town, city) when the transition started. */
        public double[] fromShare;
        public long start = -1;

        public boolean transition()
        {
            return from != null && fromShare != null && fromShare.length == 4 && start >= 0;
        }
    }

    /** One count of a player faction's physical treasury. */
    public static final class PlayerCount
    {
        public int emeralds;
        public long day;
        /** Game time of the count. */
        public long time;

        public PlayerCount()
        {
        }

        public PlayerCount(final int emeralds, final long day, final long time)
        {
            this.emeralds = emeralds;
            this.day = day;
            this.time = time;
        }
    }

    /** Bankruptcies found since the server last posted BankruptcyEvents (not saved). */
    public transient List<com.aexm.colonynations.economy.treasury.Bankruptcy.Notice> notices = new ArrayList<>();
    /** Arrears written off since the record started (design 2.7), for the report. */
    public double writtenOff;
    /** Net change per faction since the server last posted TreasuryChangedEvents (not saved). */
    public transient Map<String, double[]> changed = new LinkedHashMap<>();

    public FactionBook book(final String faction)
    {
        return books.computeIfAbsent(faction, k -> new FactionBook());
    }

    public static double sum(final Map<String, Double> m)
    {
        double t = 0;
        for (final double v : m.values())
        {
            t += v;
        }
        return t;
    }

    public void repair()
    {
        if (books == null) books = new LinkedHashMap<>();
        books.values().removeIf(java.util.Objects::isNull);
        books.values().forEach(FactionBook::repair);
        if (log == null) log = new ArrayList<>();
        log.removeIf(e -> e == null || e.category == null);
        if (created == null) created = new LinkedHashMap<>();
        if (destroyed == null) destroyed = new LinkedHashMap<>();
        if (purseLogged == null) purseLogged = new LinkedHashMap<>();
        if (arrears == null) arrears = new LinkedHashMap<>();
        if (arrearsSince == null) arrearsSince = new LinkedHashMap<>();
        if (dueDay == null) dueDay = new LinkedHashMap<>();
        if (bankruptEventDay == null) bankruptEventDay = new LinkedHashMap<>();
        if (lastBankruptDay == null) lastBankruptDay = new LinkedHashMap<>();
        if (changed == null) changed = new LinkedHashMap<>();
        if (notices == null) notices = new ArrayList<>();
        if (dues == null) dues = new ArrayList<>();
        dues.removeIf(d -> d == null || d.id == null || d.faction == null || d.creditor == null || d.category == null);
        if (payouts == null) payouts = new LinkedHashMap<>();
        if (counts == null) counts = new LinkedHashMap<>();
        counts.values().removeIf(java.util.Objects::isNull);
        if (modes == null) modes = new LinkedHashMap<>();
        modes.values().removeIf(m -> m == null || m.government == null);
        if (priceHistory == null) priceHistory = new LinkedHashMap<>();
        priceHistory.values().removeIf(java.util.Objects::isNull);
        priceHistory.values().forEach(h -> h.values().removeIf(java.util.Objects::isNull));
        if (spiking == null) spiking = new java.util.LinkedHashSet<>();
        if (households == null) households = new LinkedHashMap<>();
        households.values().removeIf(v -> v == null || !(v > 0));
        if (payroll == null) payroll = new LinkedHashMap<>();
        payroll.values().removeIf(v -> v == null || !(v > 0));
        if (citizens == null) citizens = new LinkedHashMap<>();
        citizens.values().removeIf(java.util.Objects::isNull);
        if (paydays == null) paydays = new LinkedHashMap<>();
        if (minted == null) minted = new LinkedHashMap<>();
        minted.values().removeIf(v -> v == null || !(v > 0));
        if (emeraldSet == null) emeraldSet = "";
        if (near == null) near = new LinkedHashMap<>();
        near.values().removeIf(v -> v == null || !(v >= 0));
        if (poor == null) poor = new LinkedHashMap<>();
        poor.values().removeIf(java.util.Objects::isNull);
    }
}
