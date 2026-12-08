package com.aexm.colonynations.trade;

import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.sim.EconomyRules;
import com.aexm.colonynations.util.MathUtil;

/**
 * A settlement's market (spec B4 "Spot trade"; Phase 4, docs/13-phase-4.md "Markets"). Pure Java.
 * <pre>
 *   lot        = one abstract resource unit = good.perUnit items (16 for every shipped good)
 *   keep_r     = 7 days of the town's own use of r (EconomyRules.BUFFER_DAYS)
 *   available  = floor(max(0, stock_r - keep_r))           lots the town will sell
 *   room       = floor(max(0, storageCap - stock_r))        lots the town can still store
 *   buy total  = ceil(Prices.buyPrice  * items)             what the player pays
 *   sell total = floor(Prices.sellPrice * items)            what the town pays (refused when 0)
 *   purse      : cap 32 + 4 * population, income 1 + 0.25 * population per day, starts at cap / 2;
 *                the town pays sales out of it and puts the price of what it sells into it
 * </pre>
 * Trade also makes friends (spec "trade volume" in Opinion inputs):
 * <pre>
 *   volume  = volume * 0.5^((day - volumeDay) / 15) + value of this trade
 *   opinion = clamp(3 * ln(1 + volume / 16), 0, 12), a decaying modifier over 30 days, refreshed by every trade
 * </pre>
 * Worked example (MarketTest): a village of 8 (food stock 100, use 8/day) keeps 56 food and sells 44 lots of bread;
 * at Cordial standing and no need or surplus a lot of 16 bread costs ceil(0.25 * 16) = 4 emeralds and sells back for
 * floor(0.2 * 16) = 3. Three trades worth 16 each on one day: volume 48, opinion +4.16.
 */
public final class Market
{
    public static final int[] LOT_CHOICES = {1, 4};
    public static final double PURSE_BASE = 32;
    public static final double PURSE_PER_CITIZEN = 4;
    public static final double INCOME_BASE = 1;
    public static final double INCOME_PER_CITIZEN = 0.25;
    public static final double VOLUME_HALF_LIFE = 15;
    public static final double VOLUME_SCALE = 16;
    public static final double TRADE_OPINION_WEIGHT = 3;
    public static final double TRADE_OPINION_MAX = 12;
    public static final int TRADE_OPINION_DAYS = 30;
    public static final String TRADE_REASON = "colonynations.modifier.trade";

    private Market()
    {
    }

    /** Why a trade cannot happen. */
    public enum Refusal
    {
        NONE("colonynations.trade.refusal.none"),
        HOSTILE("colonynations.trade.refusal.hostile"),
        EMBARGO("colonynations.trade.refusal.embargo"),
        NO_STOCK("colonynations.trade.refusal.no_stock"),
        NO_ROOM("colonynations.trade.refusal.no_room"),
        NO_PURSE("colonynations.trade.refusal.no_purse"),
        WORTHLESS("colonynations.trade.refusal.worthless"),
        UNKNOWN_GOOD("colonynations.trade.refusal.unknown_good"),
        /** Emerald Economy Phase 4a part 3 (D-E3): a player sells to a town's market in person only at Friendly or better. */
        NOT_FRIENDLY("colonynations.trade.refusal.sell_friendly");

        public final String key;

        Refusal(final String key)
        {
            this.key = key;
        }
    }

    /**
     * A priced offer. {@code total} is in whole currency items (rounded up when the player pays, down when the
     * town pays); {@code unitPrice} is per item, before rounding.
     */
    public record Quote(String good, boolean buy, int lots, int items, double units, double unitPrice, int total, Refusal refusal)
    {
        public boolean ok()
        {
            return refusal == Refusal.NONE;
        }
    }

    /** What decides a price besides the town itself (spec B4 multipliers). */
    /**
     * Who is trading with whom. {@code fair} is 1 normally and the market fair's multiplier (0.9) on its fair days
     * (Phase 5, docs/14): buying costs x fair, selling pays x (2 - fair). {@code trade} (Emerald Economy Phase 4a part 3,
     * docs/economy/design.md 20.10) is the seller's trade income bonus from its capital Exchange (spec 08,
     * {@code GovState.capital} "trade"): selling pays x (1 + trade); 0 when there is none.
     */
    /*
     * {@code own} (spec 10 Phase 6 part 3, docs/overhaul/design.md 9.7): the resource id the buyer, a minor faction's
     * suzerain, buys at the town's own price (base x market, without the relation, agreement or third-party factors, when
     * that is lower); null for none.
     */
    public record Terms(Standing standing, boolean tradeAgreement, boolean thirdParty, boolean embargo, double fair, double trade, String own)
    {
        public Terms(final Standing standing, final boolean tradeAgreement, final boolean thirdParty, final boolean embargo)
        {
            this(standing, tradeAgreement, thirdParty, embargo, 1.0, 0.0, null);
        }

        public Terms(final Standing standing, final boolean tradeAgreement, final boolean thirdParty, final boolean embargo, final double fair)
        {
            this(standing, tradeAgreement, thirdParty, embargo, fair, 0.0, null);
        }

        public Terms(final Standing standing, final boolean tradeAgreement, final boolean thirdParty, final boolean embargo, final double fair,
                     final double trade)
        {
            this(standing, tradeAgreement, thirdParty, embargo, fair, trade, null);
        }

        public Terms withFair(final double multiplier)
        {
            return new Terms(standing, tradeAgreement, thirdParty, embargo, multiplier, trade, own);
        }

        public Terms withTrade(final double bonus)
        {
            return new Terms(standing, tradeAgreement, thirdParty, embargo, fair, Double.isNaN(bonus) ? 0 : Math.max(0, bonus), own);
        }

        /** Spec 10 Phase 6 part 3: the resource bought at the town's own price (null: none). */
        public Terms withOwn(final String resource)
        {
            return new Terms(standing, tradeAgreement, thirdParty, embargo, fair, trade, resource);
        }
    }

    /** Price per item the player pays, with the fair (B4 price x fair). */
    static double unitBuy(final TradeGoodDef good, final Settlement s, final Terms terms)
    {
        double p = Prices.buyPrice(good, s, terms.standing(), terms.tradeAgreement(), terms.thirdParty(), terms.embargo());
        // spec 10 Phase 6 part 3 (overhaul design 9.7): a suzerain buys the minor faction's resource at the town's own price.
        if (terms.own() != null && terms.own().equals(good.resource) && !Double.isNaN(p))
        {
            final double own = Prices.buyPrice(good, s, Standing.CORDIAL, false, false, false);
            p = Double.isNaN(own) ? p : Math.min(p, own);
        }
        return terms.fair() == 1.0 || Double.isNaN(p) ? p : MathUtil.round2(p * terms.fair());
    }

    /** Price per item the town pays, with the fair (B4 sell price x (2 - fair)) and the seller's trade bonus (x (1 + trade)). */
    static double unitSell(final TradeGoodDef good, final Settlement s, final Terms terms)
    {
        final double p = Prices.sellPrice(Prices.buyPrice(good, s, terms.standing(), terms.tradeAgreement(), terms.thirdParty(), terms.embargo()));
        final double m = (terms.fair() == 1.0 ? 1 : 2 - terms.fair()) * (1 + Math.max(0, terms.trade()));
        return m == 1.0 || Double.isNaN(p) ? p : MathUtil.round2(p * m);
    }

    public static boolean validLots(final int lots)
    {
        for (final int l : LOT_CHOICES)
        {
            if (l == lots)
            {
                return true;
            }
        }
        return false;
    }

    /** The town's own daily use of a resource (what Prices and the economy tick use). */
    public static double use(final Settlement s, final Resource r)
    {
        return Prices.consumption(s, r);
    }

    public static double keep(final Settlement s, final Resource r)
    {
        return EconomyRules.BUFFER_DAYS * use(s, r);
    }

    /** Lots of resource {@code r} the town will sell (it keeps a week of its own use). */
    public static int available(final Settlement s, final Resource r)
    {
        return (int) Math.floor(Math.max(0, s.stock(r) - keep(s, r)) + 1e-9);
    }

    /** Lots of resource {@code r} the town can still store. */
    public static int room(final Settlement s, final Resource r)
    {
        return (int) Math.floor(Math.max(0, Economy.storageCap(s) - s.stock(r)) + 1e-9);
    }

    public static double purseCap(final Settlement s)
    {
        return PURSE_BASE + PURSE_PER_CITIZEN * Math.max(0, s.population);
    }

    public static double income(final Settlement s)
    {
        return INCOME_BASE + INCOME_PER_CITIZEN * Math.max(0, s.population);
    }

    /** The town's purse on {@code day}: started at half the cap, then income per day up to the cap (lazy, no daily cost). */
    public static double purse(final Settlement s, final long day)
    {
        final double cap = purseCap(s);
        final double before = Math.max(0, s.purse);
        if (s.purse < 0)
        {
            s.purse = cap / 2;
            s.purseDay = day;
        }
        if (day > s.purseDay)
        {
            // Emerald Economy Phase 4b part 2 (design 4.3): the refill can be switched off (economy.money.legacyPurseIncome)
            if (s.purse < cap && com.aexm.colonynations.economy.EconomySettings.get().purseRefill())
            {
                s.purse = Math.min(cap, s.purse + income(s) * (day - s.purseDay));
            }
            s.purseDay = day;
        }
        s.purse = MathUtil.round2(s.purse);
        // Emerald Economy: what the refill created, booked by the ledger at the next dawn (EconomyDay)
        if (s.purse > before)
        {
            s.purseAccrued = MathUtil.round2(s.purseAccrued + s.purse - before);
        }
        return s.purse;
    }

    public static Quote quoteBuy(final TradeGoodDef good, final String goodId, final Settlement s, final Terms terms, final int lots, final long day)
    {
        final Resource r = good == null ? null : Resource.byId(good.resource);
        final int items = good == null ? 0 : lots * good.perUnit;
        if (good == null || r == null)
        {
            return new Quote(goodId, true, lots, items, lots, Double.NaN, 0, Refusal.UNKNOWN_GOOD);
        }
        final Refusal closed = closed(terms);
        final double unit = unitBuy(good, s, terms);
        if (closed != Refusal.NONE)
        {
            return new Quote(goodId, true, lots, items, lots, unit, 0, closed);
        }
        final int total = Math.max(1, (int) Math.ceil(unit * items - 1e-9));
        return new Quote(goodId, true, lots, items, lots, unit, total, available(s, r) < lots ? Refusal.NO_STOCK : Refusal.NONE);
    }

    public static Quote quoteSell(final TradeGoodDef good, final String goodId, final Settlement s, final Terms terms, final int lots, final long day)
    {
        final Resource r = good == null ? null : Resource.byId(good.resource);
        final int items = good == null ? 0 : lots * good.perUnit;
        if (good == null || r == null)
        {
            return new Quote(goodId, false, lots, items, lots, Double.NaN, 0, Refusal.UNKNOWN_GOOD);
        }
        final Refusal closed = closed(terms);
        final double unit = unitSell(good, s, terms);
        if (closed != Refusal.NONE)
        {
            return new Quote(goodId, false, lots, items, lots, unit, 0, closed);
        }
        final int total = (int) Math.floor(unit * items + 1e-9);
        final Refusal refusal;
        if (total < 1)
        {
            refusal = Refusal.WORTHLESS;
        }
        else if (room(s, r) < lots)
        {
            refusal = Refusal.NO_ROOM;
        }
        else if (purse(s, day) < total)
        {
            refusal = Refusal.NO_PURSE;
        }
        else
        {
            refusal = Refusal.NONE;
        }
        return new Quote(goodId, false, lots, items, lots, unit, total, refusal);
    }

    private static Refusal closed(final Terms terms)
    {
        if (terms.embargo())
        {
            return Refusal.EMBARGO;
        }
        if (terms.standing() == Standing.HOSTILE)
        {
            return Refusal.HOSTILE;
        }
        return Refusal.NONE;
    }

    /**
     * The town sells: its stock falls by the quote's units at once and its purse gains the price. Needs and surplus
     * are recomputed for that resource, so the next price already reflects the sale.
     */
    public static void sold(final Settlement s, final TradeGoodDef good, final Quote q, final long day)
    {
        final Resource r = Resource.byId(good.resource);
        purse(s, day);
        s.purse = MathUtil.round2(s.purse + q.total());
        s.setStock(r, MathUtil.round2(Math.max(0, s.stock(r) - q.units())));
        refresh(s, r);
    }

    /** The town pays for what it bought (the goods arrive later, see {@link #received}). */
    public static void paid(final Settlement s, final int total, final long day)
    {
        purse(s, day);
        s.purse = MathUtil.round2(Math.max(0, s.purse - total));
    }

    /**
     * Emerald Economy: the same sale with the price logged (a player paid it: category trade, from the world). The town's
     * purse gains it through the ledger instead of directly.
     */
    public static void sold(final com.aexm.colonynations.persist.WorldState state, final Settlement s, final TradeGoodDef good, final Quote q,
                            final long day)
    {
        final Resource r = Resource.byId(good.resource);
        com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state, com.aexm.colonynations.economy.treasury.Account.town(s.id), q.total(),
            com.aexm.colonynations.economy.treasury.Category.TRADE, day, good.resource);
        s.setStock(r, MathUtil.round2(Math.max(0, s.stock(r) - q.units())));
        refresh(s, r);
    }

    /** Emerald Economy: the same payment, logged (the money leaves the abstract world as items for a player). */
    public static void paid(final com.aexm.colonynations.persist.WorldState state, final Settlement s, final int total, final long day)
    {
        com.aexm.colonynations.economy.treasury.MoneyLedger.transferUpTo(state, com.aexm.colonynations.economy.treasury.Account.town(s.id),
            com.aexm.colonynations.economy.treasury.Account.WORLD, total, com.aexm.colonynations.economy.treasury.Category.TRADE, day, null);
    }

    /** Goods reach the town's stores (capped by storage, like production). */
    public static void received(final Settlement s, final Resource r, final double units)
    {
        s.setStock(r, MathUtil.round2(Math.min(Economy.storageCap(s), s.stock(r) + units)));
        refresh(s, r);
    }

    /** Need and surplus of one resource from today's stock (the same formula as the economy tick, docs/02). */
    public static void refresh(final Settlement s, final Resource r)
    {
        final double c = use(s, r);
        final double stock = s.stock(r);
        final double buffer = c * EconomyRules.BUFFER_DAYS;
        final double need = buffer <= 0 ? 0 : MathUtil.clamp((buffer - stock) / buffer, 0, 1);
        s.lastNeed.put(r.id(), MathUtil.round2(need));
        s.lastSurplus.put(r.id(), MathUtil.round2(Math.max(0, stock - c * EconomyRules.SURPLUS_DAYS)));
        com.aexm.colonynations.economy.market.PriceFormula.refresh(s, r);
    }

    // ------------------------------------------------------------------------------------------------ trade opinion

    public static double decayedVolume(final double volume, final long volumeDay, final long day)
    {
        if (volume <= 0 || volumeDay < 0)
        {
            return 0;
        }
        return volume * Math.pow(0.5, Math.max(0, day - volumeDay) / VOLUME_HALF_LIFE);
    }

    public static double tradeOpinion(final double volume)
    {
        return MathUtil.round2(MathUtil.clamp(TRADE_OPINION_WEIGHT * Math.log(1 + Math.max(0, volume) / VOLUME_SCALE), 0, TRADE_OPINION_MAX));
    }

    /** A trade between a player nation and an AI nation: adds to the volume and refreshes the "trade partner" modifier. */
    public static double recordTrade(final Relation r, final double value, final long day)
    {
        r.tradeVolume = MathUtil.round2(decayedVolume(r.tradeVolume, r.tradeDay, day) + Math.max(0, value));
        r.tradeDay = day;
        final double amount = tradeOpinion(r.tradeVolume);
        Relations.addModifier(r, new OpinionModifier(TRADE_REASON, amount, day, day + TRADE_OPINION_DAYS, OpinionModifier.Mode.DECAY));
        return amount;
    }

    /** A trade in person with one town: the same rule on what that town thinks of the player. */
    public static double recordTrade(final Reputation r, final double value, final long day)
    {
        r.tradeVolume = MathUtil.round2(decayedVolume(r.tradeVolume, r.tradeDay, day) + Math.max(0, value));
        r.tradeDay = day;
        final double amount = tradeOpinion(r.tradeVolume);
        r.modifiers.removeIf(m -> TRADE_REASON.equals(m.reason));
        r.modifiers.add(new OpinionModifier(TRADE_REASON, amount, day, day + TRADE_OPINION_DAYS, OpinionModifier.Mode.DECAY));
        return amount;
    }
}
