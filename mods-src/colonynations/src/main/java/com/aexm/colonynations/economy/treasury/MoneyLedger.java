package com.aexm.colonynations.economy.treasury;

import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

/**
 * The one way emeralds move (docs/economy/design.md section 2.2): checks the balance, moves the money, logs the
 * transfer and books it on the factions on both sides. Pure: no Minecraft classes.
 */
public final class MoneyLedger
{
    public static final String CURRENCY = com.aexm.colonynations.event.Events.CURRENCY;

    public enum Result
    {
        OK,
        INSUFFICIENT,
        INVALID
    }

    private MoneyLedger()
    {
    }

    public static EconomyRecord record(final WorldState state)
    {
        if (state.economy == null)
        {
            state.economy = new EconomyRecord();
        }
        return state.economy;
    }

    /** The account's balance on {@code day} (a town purse gets its lazy refill first, as {@link Market#purse} does). */
    public static double balance(final WorldState state, final Account a, final long day)
    {
        return switch (a.kind())
        {
            case FACTION -> {
                final Nation n = state.nation(a.id());
                yield n == null ? 0 : Math.max(0, n.treasury.getOrDefault(CURRENCY, 0.0));
            }
            case TOWN -> {
                final Settlement s = state.settlement(a.id());
                yield s == null ? 0 : Math.max(0, Market.purse(s, day));
            }
            case WORLD -> Double.POSITIVE_INFINITY;
            case HOUSEHOLD -> Math.max(0, record(state).households.getOrDefault(a.id(), 0.0));
            case PAYROLL -> Math.max(0, record(state).payroll.getOrDefault(a.id(), 0.0));
        };
    }

    /** Moves {@code amount} (rounded to 0.01) or nothing. */
    public static Result transfer(final WorldState state, final Account from, final Account to, final double amount, final Category category,
                                  final long day, final String note)
    {
        final double amt = MathUtil.round2(amount);
        if (!(amt > 0) || Double.isInfinite(amt) || from == null || to == null || category == null || from.equals(to)
            || !exists(state, from) || !exists(state, to))
        {
            return Result.INVALID;
        }
        final double have = balance(state, from, day);
        if (have + 1e-9 < amt)
        {
            return Result.INSUFFICIENT;
        }
        if (playerFaction(state, to))
        {
            // Phase 1b (design 2.5): a player's treasury is physical. The money leaves the abstract world here and
            // is delivered as emerald items to the capital colony (EconomyService); the player's books show it as in.
            add(state, from, -amt);
            book(state, from, Account.WORLD, amt, category, day, note == null ? "to " + to.key() : note + " to " + to.key());
            final EconomyRecord rec = record(state);
            final String fo = fundsOwner(state, from);
            if (fo != null)
            {
                final FactionBook.DayRow r = rec.book(fo).row(day);
                r.toFactions = MathUtil.round2(r.toFactions + amt);
            }
            rec.book(to.id()).row(day).in.merge(category.id(), amt, Double::sum);
            Dues.payout(state, to.id(), amt);
            return Result.OK;
        }
        // The receiving purse gets its lazy refill before it is credited, so the refill is not lost.
        if (to.kind() == Account.Kind.TOWN)
        {
            balance(state, to, day);
        }
        add(state, from, -amt);
        add(state, to, amt);
        book(state, from, to, amt, category, day, note);
        return Result.OK;
    }

    /** Money that comes from outside the abstract world (a player paid it, a mine yielded it). */
    public static Result credit(final WorldState state, final Account to, final double amount, final Category category, final long day,
                                final String note)
    {
        return transfer(state, Account.WORLD, to, amount, category, day, note);
    }

    /** Money that leaves the abstract world (spent on upkeep, paid out to a player as items). */
    public static Result debit(final WorldState state, final Account from, final double amount, final Category category, final long day,
                               final String note)
    {
        return transfer(state, from, Account.WORLD, amount, category, day, note);
    }

    /** Takes {@code min(amount, balance)} from {@code from} to {@code to}; returns what moved. */
    public static double transferUpTo(final WorldState state, final Account from, final Account to, final double amount, final Category category,
                                      final long day, final String note)
    {
        final double take = MathUtil.round2(Math.min(amount, balance(state, from, day)));
        if (take <= 0)
        {
            return 0;
        }
        return transfer(state, from, to, take, category, day, note) == Result.OK ? take : 0;
    }

    /**
     * Books money a town's purse refilled by itself ({@code Market.purse}): it already sits in the purse, so only the
     * books and the "created" total change. Called once a day per settlement by {@code EconomyDay}.
     */
    public static void bookCreated(final WorldState state, final Account to, final double amount, final Category category, final long day)
    {
        if (amount > 1e-9)
        {
            book(state, Account.WORLD, to, amount, category, day, null);
        }
    }

    /**
     * Money that a player received with nobody in the abstract world to pay it (design 3.3: an event's "receive" beyond
     * what the town and its faction hold): created under {@code source} and destroyed under {@code sink} at once, so
     * balances do not change but the totals show it.
     */
    public static void passThrough(final WorldState state, final double amount, final Category source, final Category sink, final long day,
                                   final String note)
    {
        final double amt = MathUtil.round2(amount);
        if (amt > 0)
        {
            final EconomyRecord rec = record(state);
            rec.created.merge(source.id(), amt, Double::sum);
            rec.destroyed.merge(sink.id(), amt, Double::sum);
            rec.log.add(new MoneyEntry(day, Account.WORLD.key(), Account.WORLD.key(), amt, source.id() + ">" + sink.id(), note));
            trim(rec);
        }
    }

    /**
     * For emeralds a player paid out of the world (items outside the money supply M), so the drift stays 0. A player's
     * faction paid {@code amount} in emerald items to nobody (spec 10's chunk purchase, design 2.3): the items
     * are outside the money supply, so it is logged as money in and used up under {@code category} ({@link #passThrough},
     * the supply's drift stays 0) and shown as money out in the faction's own books, as {@code Dues.settle} does for a due
     * to the world.
     */
    public static void playerSpent(final WorldState state, final String faction, final double amount, final Category category, final long day,
                                   final String note)
    {
        final double amt = MathUtil.round2(amount);
        if (amt > 0 && faction != null && category != null)
        {
            passThrough(state, amt, category, category, day, note);
            record(state).book(faction).row(day).out.merge(category.id(), amt, Double::sum);
        }
    }

    /**
     * Money already taken out of balances that no longer exist (the purses and payroll of a settlement that is gone):
     * booked as destroyed under ATTRITION so the identity still holds.
     */
    public static void passThroughGone(final WorldState state, final double amount, final long day)
    {
        final double amt = MathUtil.round2(amount);
        if (amt > 0)
        {
            final EconomyRecord rec = record(state);
            rec.destroyed.merge(Category.ATTRITION.id(), amt, Double::sum);
            rec.log.add(new MoneyEntry(day, "gone", Account.WORLD.key(), amt, Category.ATTRITION.id(), "settlement gone"));
            trim(rec);
        }
    }

    /**
     * Phase 4b part 2 (design 4.1): coin lost, worn, buried or hoarded. Takes {@code rate} of every AI town purse and every
     * citizen purse (each rounded to 0.01, so purses under 0.005 / rate keep everything), destroyed under ATTRITION with
     * one log line for the day. An AI capital's share counts in its faction's books. Returns what was destroyed.
     */
    public static double attrition(final WorldState state, final double rate, final long day)
    {
        if (!(rate > 0))
        {
            return 0;
        }
        final EconomyRecord rec = record(state);
        final String cat = Category.ATTRITION.id();
        double total = 0;
        for (final Settlement s : state.settlements.values())
        {
            if (s.playerOwned || s.state == com.aexm.colonynations.settlement.SettlementState.RUIN || !(s.purse > 0))
            {
                continue;
            }
            final double take = MathUtil.round2(s.purse * rate);
            if (take <= 0)
            {
                continue;
            }
            final Account a = Account.town(s.id);
            add(state, a, -take);
            final String fo = fundsOwner(state, a);
            if (fo != null)
            {
                rec.book(fo).row(day).out.merge(cat, take, Double::sum);
                rec.changed.computeIfAbsent(fo, k -> new double[1])[0] -= take;
            }
            total += take;
        }
        for (final java.util.Map.Entry<String, Double> e : new java.util.ArrayList<>(rec.households.entrySet()))
        {
            final double take = MathUtil.round2(Math.max(0, e.getValue()) * rate);
            if (take > 0)
            {
                put(rec.households, e.getKey(), -take);
                total += take;
            }
        }
        total = MathUtil.round2(total);
        if (total > 0)
        {
            rec.destroyed.merge(cat, total, Double::sum);
            rec.log.add(new MoneyEntry(day, "purses", Account.WORLD.key(), total, cat, "attrition " + rate));
            trim(rec);
        }
        return total;
    }

    /** The faction whose funds an account belongs to: its treasury, or an AI faction's capital purse; else null. */
    public static String fundsOwner(final WorldState state, final Account a)
    {
        return switch (a.kind())
        {
            case FACTION -> a.id();
            case TOWN -> {
                final Settlement s = state.settlement(a.id());
                final Nation n = s == null || s.playerOwned ? null : state.nation(s.nation);
                yield n != null && a.id().equals(n.capital) ? n.id : null;
            }
            case WORLD, HOUSEHOLD, PAYROLL -> null;
        };
    }

    /** A player's faction treasury (physical since Phase 1b, design 2.5). */
    public static boolean playerFaction(final WorldState state, final Account a)
    {
        if (a == null || a.kind() != Account.Kind.FACTION)
        {
            return false;
        }
        final Nation n = state.nation(a.id());
        return n != null && !n.isAi();
    }

    /** The faction an account belongs to: a treasury's faction, or the faction holding a town; else null. */
    public static String nationOf(final WorldState state, final Account a)
    {
        return switch (a.kind())
        {
            case FACTION -> a.id();
            case TOWN -> {
                final Settlement s = state.settlement(a.id());
                yield s == null ? null : s.nation;
            }
            case HOUSEHOLD, PAYROLL -> {
                final Settlement s = state.settlement(a.settlementId());
                yield s == null ? null : s.nation;
            }
            case WORLD -> null;
        };
    }

    private static boolean exists(final WorldState state, final Account a)
    {
        return switch (a.kind())
        {
            case FACTION -> state.nation(a.id()) != null;
            case TOWN -> state.settlement(a.id()) != null;
            case WORLD -> true;
            case HOUSEHOLD, PAYROLL -> state.settlement(a.settlementId()) != null;
        };
    }

    private static void add(final WorldState state, final Account a, final double delta)
    {
        switch (a.kind())
        {
            case FACTION -> {
                final Nation n = state.nation(a.id());
                final double before = Math.max(0, n.treasury.getOrDefault(CURRENCY, 0.0));
                n.treasury.put(CURRENCY, MathUtil.round2(Math.max(0, before + delta)));
            }
            case TOWN -> {
                final Settlement s = state.settlement(a.id());
                s.purse = MathUtil.round2(Math.max(0, s.purse) + delta);
            }
            case WORLD -> {
            }
            case HOUSEHOLD -> put(record(state).households, a.id(), delta);
            case PAYROLL -> put(record(state).payroll, a.id(), delta);
        }
    }

    private static void put(final java.util.Map<String, Double> m, final String id, final double delta)
    {
        final double v = MathUtil.round2(Math.max(0, m.getOrDefault(id, 0.0)) + delta);
        if (v <= 0)
        {
            m.remove(id);
        }
        else
        {
            m.put(id, v);
        }
    }

    private static void book(final WorldState state, final Account from, final Account to, final double amt, final Category category, final long day,
                             final String note)
    {
        final EconomyRecord rec = record(state);
        final String cat = category.id();
        if (from.world())
        {
            rec.created.merge(cat, amt, Double::sum);
        }
        if (to.world())
        {
            rec.destroyed.merge(cat, amt, Double::sum);
        }
        final String fo = fundsOwner(state, from);
        final String to2 = fundsOwner(state, to);
        if (fo != null && !fo.equals(to2))
        {
            final FactionBook.DayRow r = rec.book(fo).row(day);
            r.out.merge(cat, amt, Double::sum);
            final String toNation = nationOf(state, to);
            if (toNation != null && !toNation.equals(fo))
            {
                r.toFactions = MathUtil.round2(r.toFactions + amt);
            }
            rec.changed.computeIfAbsent(fo, k -> new double[1])[0] -= amt;
        }
        if (to2 != null && !to2.equals(fo))
        {
            rec.book(to2).row(day).in.merge(cat, amt, Double::sum);
            rec.changed.computeIfAbsent(to2, k -> new double[1])[0] += amt;
        }
        rec.log.add(new MoneyEntry(day, from.key(), to.key(), amt, cat, note));
        trim(rec);
    }

    private static void trim(final EconomyRecord rec)
    {
        final int cap = Math.max(50, EconomySettings.get().logSize());
        if (rec.log.size() > cap)
        {
            rec.log.subList(0, rec.log.size() - cap).clear();
        }
    }
}
