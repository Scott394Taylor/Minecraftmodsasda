package com.aexm.colonynations.trade;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.persist.WorldState;

import java.util.ArrayList;
import java.util.List;

/**
 * Trade contracts (spec B4 "recurring deliveries (item, quantity, interval, price), fulfilled by caravans"; Phase 4,
 * docs/13-phase-4.md "Contracts"). Pure Java; the warehouse work is done by core/TradeService.
 * <pre>
 *   needs        a Trade Agreement in force (an Alliance includes one); at most 4 contracts per pair of nations
 *   terms        lots per delivery 1 or 4, one delivery every 7 days, 4 deliveries, price fixed at the day of signing
 *                (the market price then, with the agreement's 5 % off)
 *   first        delivery the day after signing
 *   delivery     BUY:  the price is taken from the player's warehouse, the town loads a caravan to that warehouse
 *                SELL: the goods are taken from the player's warehouse, the town pays the price into it at once
 *   player miss  the warehouse lacks the price (BUY) or the goods (SELL): skipped; 2 misses in a row break it
 *   town short   the town lacks stock (BUY) or room or money (SELL): skipped, no blame; 2 shortfalls end it
 *   done         after 4 deliveries: a kept agreement (trust + 5 * (1 - trust / 100))
 *   broken       2 misses or cancelled by the player: trust -10 and opinion -10 decaying over 30 days
 *   lapsed       the Trade Agreement ended (broken, expired or withdrawn): the contract ends, no blame
 * </pre>
 * A delivery lost on the road still counts as delivered (the route's fault, not a broken agreement).
 */
public final class Contracts
{
    public static final String TREATY = "trade_agreement";
    public static final int INTERVAL_DAYS = 7;
    public static final int DELIVERIES = 4;
    public static final int MAX_PER_NATION = 4;
    public static final int MISSES_TO_BREAK = 2;
    public static final int SHORTFALLS_TO_END = 2;
    public static final double BREAK_TRUST = -10;
    public static final double BREAK_OPINION = -10;
    public static final int BREAK_DAYS = 30;
    public static final int BREAK_MAX_STACK = 3;
    public static final String BROKEN_REASON = "colonynations.modifier.broken_contract";

    public enum Outcome
    {
        DELIVERED,
        COMPLETED,
        MISSED,
        BROKEN,
        SHORT,
        ENDED
    }

    private Contracts()
    {
    }

    public static boolean allowed(final WorldState state, final Content content, final String playerNation, final String nation, final long day)
    {
        return Treaties.covers(state, content, playerNation, nation, TREATY, day);
    }

    public static int count(final WorldState state, final String playerNation, final String nation)
    {
        int n = 0;
        for (final Contract c : state.contracts)
        {
            if (c.playerNation.equals(playerNation) && c.nation.equals(nation))
            {
                n++;
            }
        }
        return n;
    }

    public static List<Contract> of(final WorldState state, final String playerNation)
    {
        final List<Contract> out = new ArrayList<>();
        for (final Contract c : state.contracts)
        {
            if (c.playerNation.equals(playerNation))
            {
                out.add(c);
            }
        }
        return out;
    }

    public static Contract find(final WorldState state, final String id)
    {
        for (final Contract c : state.contracts)
        {
            if (c.id.equals(id))
            {
                return c;
            }
        }
        return null;
    }

    /**
     * Why this contract cannot be signed, as a translation key, or null if it can. {@code quote} is today's price
     * for one delivery (its refusal counts: a town with no stock signs no supply contract).
     */
    public static String refusal(final WorldState state, final Content content, final String playerNation, final String nation,
                                 final Market.Quote quote, final long day)
    {
        if (!allowed(state, content, playerNation, nation, day))
        {
            return "colonynations.trade.refusal.no_agreement";
        }
        if (count(state, playerNation, nation) >= MAX_PER_NATION)
        {
            return "colonynations.trade.refusal.too_many";
        }
        if (!quote.ok())
        {
            return quote.refusal().key;
        }
        return null;
    }

    public static Contract sign(final WorldState state, final Contract.Kind kind, final Market.Quote quote, final String item,
                                final String playerNation, final String nation, final String town, final int colonyId, final String dimension,
                                final String player, final String playerName, final long day, final int ledgerCap)
    {
        final Contract c = new Contract();
        c.id = state.newId("k");
        c.kind = kind;
        c.playerNation = playerNation;
        c.nation = nation;
        c.town = town;
        c.colonyId = colonyId;
        c.dimension = dimension;
        c.player = player;
        c.playerName = playerName;
        c.good = quote.good();
        c.item = item;
        c.lots = quote.lots();
        c.items = quote.items();
        c.price = quote.total();
        c.intervalDays = INTERVAL_DAYS;
        c.deliveries = DELIVERIES;
        c.signedDay = day;
        c.nextDay = day + 1;
        state.contracts.add(c);
        log(state, c, day, "colonynations.ledger.contract_signed", List.of(Ledger.key("colonynations.trade.kind." + kind.name().toLowerCase(java.util.Locale.ROOT)),
            String.valueOf(c.items), Ledger.item(item), Ledger.town(town), String.valueOf(c.price), String.valueOf(c.intervalDays),
            String.valueOf(c.deliveries)), ledgerCap);
        return c;
    }

    /** Contracts whose delivery day has come, oldest first. */
    public static List<Contract> due(final WorldState state, final long day)
    {
        final List<Contract> out = new ArrayList<>();
        for (final Contract c : state.contracts)
        {
            if (c.nextDay <= day)
            {
                out.add(c);
            }
        }
        return out;
    }

    public static Outcome delivered(final WorldState state, final Contract c, final long day, final int ledgerCap)
    {
        c.done++;
        c.misses = 0;
        c.nextDay = day + c.intervalDays;
        if (c.done >= c.deliveries)
        {
            state.contracts.remove(c);
            Relations.agreementKept(state.relationOrCreate(c.playerNation, c.nation));
            log(state, c, day, "colonynations.ledger.contract_done", List.of(String.valueOf(c.items), Ledger.item(c.item), Ledger.town(c.town),
                String.valueOf(c.done)), ledgerCap);
            return Outcome.COMPLETED;
        }
        return Outcome.DELIVERED;
    }

    public static Outcome playerMissed(final WorldState state, final Contract c, final long day, final int ledgerCap)
    {
        c.misses++;
        c.nextDay = day + c.intervalDays;
        if (c.misses >= MISSES_TO_BREAK)
        {
            broken(state, c, day, ledgerCap);
            return Outcome.BROKEN;
        }
        log(state, c, day, "colonynations.ledger.contract_missed", List.of(String.valueOf(c.items), Ledger.item(c.item), Ledger.town(c.town)),
            ledgerCap);
        return Outcome.MISSED;
    }

    public static Outcome townShort(final WorldState state, final Contract c, final long day, final int ledgerCap)
    {
        c.shortfalls++;
        c.nextDay = day + c.intervalDays;
        if (c.shortfalls >= SHORTFALLS_TO_END)
        {
            state.contracts.remove(c);
            log(state, c, day, "colonynations.ledger.contract_ended", List.of(Ledger.town(c.town), String.valueOf(c.items), Ledger.item(c.item)),
                ledgerCap);
            return Outcome.ENDED;
        }
        log(state, c, day, "colonynations.ledger.contract_short", List.of(Ledger.town(c.town), String.valueOf(c.items), Ledger.item(c.item)),
            ledgerCap);
        return Outcome.SHORT;
    }

    /** The player ends a contract early: the same as breaking it. */
    public static void cancel(final WorldState state, final Contract c, final long day, final int ledgerCap)
    {
        broken(state, c, day, ledgerCap);
    }

    /** Ends every contract whose Trade Agreement is no longer in force. Returns them. */
    public static List<Contract> lapse(final WorldState state, final Content content, final long day, final int ledgerCap)
    {
        final List<Contract> out = new ArrayList<>();
        for (final Contract c : List.copyOf(state.contracts))
        {
            if (!allowed(state, content, c.playerNation, c.nation, day))
            {
                state.contracts.remove(c);
                out.add(c);
                log(state, c, day, "colonynations.ledger.contract_lapsed", List.of(String.valueOf(c.items), Ledger.item(c.item), Ledger.town(c.town)),
                    ledgerCap);
            }
        }
        return out;
    }

    private static void broken(final WorldState state, final Contract c, final long day, final int ledgerCap)
    {
        state.contracts.remove(c);
        final Relation r = state.relationOrCreate(c.playerNation, c.nation);
        Relations.agreementBroken(r, BREAK_TRUST);
        Relations.stackModifier(r, new OpinionModifier(BROKEN_REASON, BREAK_OPINION, day, day + BREAK_DAYS, OpinionModifier.Mode.DECAY),
            BREAK_MAX_STACK);
        log(state, c, day, "colonynations.ledger.contract_broken", List.of(String.valueOf(c.items), Ledger.item(c.item), Ledger.town(c.town)),
            ledgerCap);
    }

    private static void log(final WorldState state, final Contract c, final long day, final String key, final List<String> args, final int cap)
    {
        state.log(new LedgerEntry(day, c.playerNation, c.nation, key, args), cap);
    }
}
