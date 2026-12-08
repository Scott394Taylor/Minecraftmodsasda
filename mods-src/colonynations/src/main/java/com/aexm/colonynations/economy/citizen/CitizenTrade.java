package com.aexm.colonynations.economy.citizen;

import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Emerald Economy Phase 3b (docs/economy/design.md 10.2 to 10.4): citizen trade in a real colony, pure. The game side
 * (core/CitizenTradeService) reads the colony (citizens, jobs, the Market's stalls, family and friends) and calls this.
 * <pre>
 *   needs (D-E24): one item of each need every interval days at the town's prices:
 *                  food variety 1 day (only while PP >= 1, an extra), clothing 10, tools 10, luxury 5
 *   basket C     = sum over needs of item price / interval        item price = reference item value x the town's factor
 *   payday       : each working citizen gets wageLevel x C from the settlement's payroll (as far as it goes)
 *   batch        : each shopper buys the cheapest stall item for each need that is due, if the purse covers it;
 *                  the money goes to the seller (a player colony's payroll, an AI town's purse)
 *   sharing      : after a batch, Purchasing.gift from each giver to each receiver it is linked to (design 10.4)
 *   PP           = yesterday's income (wage + gifts) / C          h, happiness factor 1 + 0.5 h (design 10.3)
 * </pre>
 * Money only moves through MoneyLedger, so the faction soak's conservation check covers it.
 */
public final class CitizenTrade
{
    /** design 10.2: the polling minute; a Market of level L runs L batches in it. */
    public static final int BATCH_TICKS = 1200;
    /** Ticks between batch slots: one slot per Market level each minute, a level L Market uses the first L. */
    public static final int SLOT_TICKS = BATCH_TICKS / com.aexm.colonynations.economy.market.MarketHut.MAX_LEVEL;
    /** design 10.2 and 18.3: at most 8 citizens in one batch (one tick). */
    public static final int PER_BATCH = 8;

    /** A settlement's phase within a slot, so colonies do not all trade on the same tick. */
    public static int phase(final String settlementId)
    {
        return Math.floorMod(settlementId.hashCode() * 31 + 37, SLOT_TICKS);
    }

    /** Whether tick {@code ticks} is one of this settlement's slot ticks (cheap filter before any colony lookup). */
    public static boolean slot(final String settlementId, final long ticks)
    {
        return Math.floorMod(ticks - phase(settlementId), SLOT_TICKS) == 0;
    }

    /** Whether a level {@code level} Market of this settlement runs a batch on tick {@code ticks}: L slots a minute. */
    public static boolean due(final String settlementId, final int level, final long ticks)
    {
        final long t = ticks - phase(settlementId);
        return Math.floorMod(t, SLOT_TICKS) == 0
            && Math.floorMod(Math.floorDiv(t, SLOT_TICKS), com.aexm.colonynations.economy.market.MarketHut.MAX_LEVEL) < com.aexm.colonynations.economy.market.MarketHut.served(level) / PER_BATCH;
    }

    private CitizenTrade()
    {
    }

    /** What a citizen buys (D-E24): the resource whose price it follows and how many days one item lasts. */
    public enum Need
    {
        FOOD(Resource.FOOD, 1),
        CLOTHING(Resource.GOODS, 10),
        TOOLS(Resource.GOODS, 10),
        LUXURY(Resource.LUXURY, 5);

        public final Resource resource;
        public final int interval;

        Need(final Resource resource, final int interval)
        {
            this.resource = resource;
            this.interval = interval;
        }
    }

    /** One stall slot: an item, the need it meets, its price today and how many are on the rack. */
    public static final class Offer
    {
        public final String item;
        public final Need need;
        public final double price;
        public int count;

        public Offer(final String item, final Need need, final double price, final int count)
        {
            this.item = item;
            this.need = need;
            this.price = price;
            this.count = count;
        }
    }

    public record Purchase(String citizen, String item, Need need, double price)
    {
    }

    public record Gift(String from, String to, double amount)
    {
    }

    /** A giver linked to a receiver: family, or a Close Friend or Confidant (design 10.4), with the giver's trait factor. */
    public record Link(String giver, String receiver, double trait)
    {
    }

    /** A citizen's trade state, saved in {@code EconomyRecord.citizens} under "settlementId|citizen". */
    public static final class State
    {
        /** Day each need was last bought, by Need ordinal; -1 never. */
        public long[] last = {-1, -1, -1, -1};
        /** Income booked today and the day it is for. */
        public double income;
        public long incomeDay = -1;
        /** The wage part of {@link #income} (Phase 4a part 2: a player colony's tax base, design 11.1). */
        public double wage;
        /** Purchasing power from the last full day; NaN until one passed. */
        public double pp = Double.NaN;

        void repair()
        {
            if (last == null || last.length != Need.values().length)
            {
                last = new long[]{-1, -1, -1, -1};
            }
        }
    }

    /** An item's price in a town today: its value x the town's dawn factor for the need's resource (1 before a dawn). */
    public static double price(final Settlement s, final Need need, final double itemValue)
    {
        final Double f = s.priceFactor == null ? null : s.priceFactor.get(need.resource.id());
        return itemValue * (f == null || f.isNaN() ? 1 : f);
    }

    /** C: what one citizen's needs cost a day at the town's prices (reference items). */
    public static double basket(final Settlement s, final Valuation table)
    {
        double c = 0;
        for (final Need n : Need.values())
        {
            c += price(s, n, table.referencePrice(n.resource)) / n.interval;
        }
        return c;
    }

    public static String key(final String settlementId, final String citizen)
    {
        return settlementId + "|" + citizen;
    }

    public static State state(final WorldState state, final String settlementId, final String citizen)
    {
        final State st = MoneyLedger.record(state).citizens.computeIfAbsent(key(settlementId, citizen), k -> new State());
        st.repair();
        return st;
    }

    /** Rolls a citizen's day: yesterday's income becomes its PP. Called at most once a day per citizen. */
    static void roll(final State st, final long day, final double basket)
    {
        if (st.incomeDay >= 0 && st.incomeDay < day)
        {
            st.pp = basket > 0 ? MathUtil.round2(st.income / basket * 1000) / 1000.0 : Double.NaN;
            st.income = 0;
            st.wage = 0;
            st.incomeDay = day;
        }
        else if (st.incomeDay < 0)
        {
            st.incomeDay = day;
        }
    }

    private static void earn(final State st, final double amount, final long day)
    {
        if (st.incomeDay != day)
        {
            st.income = 0;
            st.wage = 0;
            st.incomeDay = day;
        }
        st.income += amount;
    }

    private static void earnWage(final State st, final double amount, final long day)
    {
        earn(st, amount, day);
        st.wage += amount;
    }

    /**
     * The day's wages (design 10.2 "payroll deposit"): each worker gets {@code wageLevel x C} from the settlement's
     * payroll while it lasts, in the order given. Returns what was paid in total.
     */
    public static double payday(final WorldState state, final Settlement s, final Collection<String> workers, final double wageLevel,
                                final Valuation table, final long day)
    {
        final double c = basket(s, table);
        final double wage = MathUtil.round2(Math.max(0, wageLevel) * c);
        double paid = 0;
        for (final String w : workers)
        {
            final State st = state(state, s.id, w);
            roll(st, day, c);
            if (wage <= 0)
            {
                continue;
            }
            final double got = MoneyLedger.transferUpTo(state, Account.payroll(s.id), Account.household(s.id, w), wage, Category.WAGES, day, null);
            earnWage(st, got, day);
            paid += got;
        }
        return MathUtil.round2(paid);
    }

    /**
     * One batch (design 10.2): each shopper, in order, buys for each need that is due the cheapest offer it can pay.
     * Food variety is bought only by a citizen whose PP is at least 1 (an extra, MineColonies feeds citizens itself).
     * {@code seller} receives the money: a player colony's payroll, an AI town's purse.
     */
    public static List<Purchase> batch(final WorldState state, final Settlement s, final List<String> shoppers, final List<Offer> offers,
                                       final Account seller, final Valuation table, final long day)
    {
        final List<Purchase> out = new ArrayList<>();
        final double c = basket(s, table);
        for (final String who : shoppers)
        {
            final State st = state(state, s.id, who);
            roll(st, day, c);
            for (final Need n : Need.values())
            {
                if (st.last[n.ordinal()] >= 0 && day - st.last[n.ordinal()] < n.interval)
                {
                    continue;
                }
                if (n == Need.FOOD && !(st.pp >= 1))
                {
                    continue;
                }
                final Account purse = Account.household(s.id, who);
                Offer best = null;
                for (final Offer o : offers)
                {
                    if (o.need == n && o.count > 0 && o.price > 0 && (best == null || o.price < best.price))
                    {
                        best = o;
                    }
                }
                if (best == null)
                {
                    continue;
                }
                final double p = MathUtil.round2(Math.max(0.01, best.price));
                if (MoneyLedger.transfer(state, purse, seller, p, Category.TRADE, day, best.item) == MoneyLedger.Result.OK)
                {
                    best.count--;
                    st.last[n.ordinal()] = day;
                    out.add(new Purchase(who, best.item, n, p));
                }
            }
        }
        return out;
    }

    /**
     * Sharing after a batch (design 10.4): for each link, the giver's PP and basket against the receiver's. Gifts move
     * between purses and count as the receiver's income today (not the giver's loss of income).
     */
    public static List<Gift> share(final WorldState state, final Settlement s, final Collection<Link> links, final PriceRulesDef rules,
                                   final Valuation table, final long day)
    {
        final List<Gift> out = new ArrayList<>();
        final double c = basket(s, table);
        for (final Link l : links)
        {
            final State g = state(state, s.id, l.giver());
            final State r = state(state, s.id, l.receiver());
            final double amt = MathUtil.round2(Purchasing.gift(g.pp, c, r.pp, c, l.trait(), rules));
            if (amt <= 0)
            {
                continue;
            }
            final double moved = MoneyLedger.transferUpTo(state, Account.household(s.id, l.giver()), Account.household(s.id, l.receiver()), amt,
                Category.GIFT, day, null);
            if (moved > 0)
            {
                earn(r, moved, day);
                out.add(new Gift(l.giver(), l.receiver(), moved));
            }
        }
        return out;
    }

    /** The happiness factor for a citizen (design 10.3), 1 (neutral) until a full day has passed. */
    public static double happiness(final State st, final PriceRulesDef rules)
    {
        return st == null || Double.isNaN(st.pp) ? 1 : Purchasing.happinessFactor(Purchasing.h(st.pp, rules));
    }

    /**
     * Drops citizens no longer in the colony: their purse goes to the settlement's payroll (an heir's share is not
     * modelled), their state is forgotten. {@code present} = the colony's citizens now.
     */
    public static void forget(final WorldState state, final Settlement s, final Collection<String> present, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final String prefix = s.id + "|";
        final List<String> gone = new ArrayList<>();
        for (final String k : rec.citizens.keySet())
        {
            if (k.startsWith(prefix) && !present.contains(k.substring(prefix.length())))
            {
                gone.add(k);
            }
        }
        for (final String k : rec.households.keySet())
        {
            if (k.startsWith(prefix) && !present.contains(k.substring(prefix.length())) && !gone.contains(k))
            {
                gone.add(k);
            }
        }
        for (final String k : gone)
        {
            final String citizen = k.substring(prefix.length());
            MoneyLedger.transferUpTo(state, Account.household(s.id, citizen), Account.payroll(s.id), Double.MAX_VALUE / 4, Category.OTHER, day,
                "left the colony");
            rec.citizens.remove(k);
        }
    }

    /** Purses and payrolls of settlements that no longer exist leave the economy (ATTRITION). */
    public static void dropGone(final WorldState state, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final Map<String, Double> gone = new LinkedHashMap<>();
        rec.households.forEach((k, v) -> {
            final String sid = k.substring(0, Math.max(0, k.indexOf('|')));
            if (state.settlement(sid) == null)
            {
                gone.put(k, v);
            }
        });
        double total = 0;
        for (final Map.Entry<String, Double> e : gone.entrySet())
        {
            rec.households.remove(e.getKey());
            total += e.getValue();
        }
        for (final String sid : new ArrayList<>(rec.payroll.keySet()))
        {
            if (state.settlement(sid) == null)
            {
                total += rec.payroll.remove(sid);
            }
        }
        rec.citizens.keySet().removeIf(k -> state.settlement(k.substring(0, Math.max(0, k.indexOf('|')))) == null);
        MoneyLedger.passThroughGone(state, total, day);
    }
}
