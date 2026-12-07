package com.aexm.colonynations.capital;

import com.aexm.colonynations.util.MathUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capitals Phase 4 part 2 (docs/capitals/design.md 6.1, 6.2 and 15.9): what the capital huts of a player faction's
 * capital do, from what stands there. Pure: the caller reads each hut's level and assigned workers from the real
 * building and pays the upkeep.
 * <pre>
 *   s (staffed share)  = min(1, assigned workers / job slots at the level)        (0 at level 0 or with no slot)
 *   an unpaid hut      : s = 0 for that day
 *   Palace             : Authority target + L x s; Legitimacy target + 0.5 x L x s; at L5 one extra policy slot (D-C50)
 *   Envoy Hall         : Influence per day + 0.1 x L x s; envoys sent from the capital travel 10% x L x s fewer days
 *   Luxury Workshop    : happiness factor of the capital's citizens 1 + 0.1 x L x s
 *   Feast Hall         : a festival every 30 days (Legitimacy + 0.5 x L x s, Stability + 1, Influence + L x s once),
 *                        10 x L food from the capital's warehouses
 *   Treasury           : holds the faction's emeralds (core/TreasuryHutStorage); tax collection + 2% x L x s
 *   Exchange           : trade income + 4% x L x s and price drift x (1 - 0.08 x L x s); for redistribution
 *                        governments ({@link CapitalHuts#REDISTRIBUTION}) storehouse adequacy + 0.04 x L x s instead
 *   Luxury Workshop    : also 0.5 x L x s units a day of the luxury trade goods
 *   upkeep (emeralds/day): Palace, Envoy Hall, Luxury Workshop 0.10 x L; Treasury, Exchange, Feast Hall 0.05 x L
 * </pre>
 * Phase 4 part 3 (design 15.12): the tax, trade, price-drift and storehouse numbers go into {@code GovState.capital} for
 * the Emerald Economy's taxes, prices and storehouses to read (its Phases 2b, 4a and 4b); nothing reads them yet, so the
 * Exchange still costs no upkeep (D-C44, D-C56). Worked example (design 6.2): a level-3 Palace with 2 steward slots and 1
 * steward: s = 0.5, Authority + 1.5, Legitimacy + 0.75.
 */
public final class HutEffects
{
    /** Keys of {@code GovState.capital}: stat-target shifts and the other numbers the government reads. */
    public static final String AUTHORITY = "authority";
    public static final String LEGITIMACY = "legitimacy";
    public static final String INFLUENCE = "influence";
    public static final String ENVOY_HASTE = "envoyHaste";
    public static final String POLICY_SLOTS = "policySlots";
    /** Phase 4 part 3 (D-C56): the Treasury's tax collection share (0.02 x L x s), for the Emerald Economy's taxes. */
    public static final String TAX = "tax";
    /** The Exchange's trade income share (0.04 x L x s), for the Emerald Economy's trade. */
    public static final String TRADE = "trade";
    /** The Exchange's cut in price drift (0.08 x L x s: drift x (1 - this)), for the Emerald Economy's prices. */
    public static final String PRICE_DRIFT = "priceDrift";
    /** A storehouse administration's adequacy bonus (0.04 x L x s), for the Emerald Economy's storehouses. */
    public static final String STOREHOUSE = "storehouse";

    public static final int FESTIVAL_DAYS = 30;
    public static final int FOOD_PER_LEVEL = 10;
    /** Design 6.1: luxury units a day per level at full staff. */
    public static final double LUXURY_PER_LEVEL = 0.5;
    /** Phase 4 part 3 (D-C57): luxury units not yet made into items are kept for at most this many days of output. */
    public static final int LUXURY_CARRY_DAYS = 7;

    /**
     * Huts whose effects act, so their upkeep is charged (D-C44): the Treasury since it holds the faction's emeralds
     * (Phase 4 part 3); the Exchange once the Emerald Economy reads its numbers (D-C56).
     */
    public static final List<String> ACTIVE = List.of(CapitalHuts.PALACE, CapitalHuts.ENVOY_HALL, CapitalHuts.TREASURY, CapitalHuts.LUXURY_WORKSHOP,
        CapitalHuts.FEAST_HALL);

    private HutEffects()
    {
    }

    /** One capital hut as it stands: its level (0 = not built yet) and the workers assigned to it. */
    public record Hut(String hut, int level, int workers)
    {
    }

    /** Design 6.2: the share of the hut's job slots that are filled, 0..1. */
    public static double share(final String hut, final int level, final int workers)
    {
        final int slots = CapitalHuts.workers(hut, level);
        return slots <= 0 || workers <= 0 ? 0 : Math.min(1.0, (double) workers / slots);
    }

    /** Design 6.1: upkeep in emeralds a day; 0 for a hut not built yet or whose effects are not built (D-C44). */
    public static double upkeep(final String hut, final int level)
    {
        if (level <= 0 || !ACTIVE.contains(hut))
        {
            return 0;
        }
        final double perLevel = switch (hut)
        {
            case CapitalHuts.PALACE, CapitalHuts.ENVOY_HALL, CapitalHuts.LUXURY_WORKSHOP -> 0.10;
            default -> 0.05;
        };
        return MathUtil.round2(perLevel * Math.min(level, CapitalHuts.MAX_LEVEL));
    }

    /** What the capital's huts give today, for a government with a market Exchange. */
    public static Effects effects(final List<Hut> huts, final Map<String, Boolean> paid)
    {
        return effects(huts, paid, false);
    }

    /**
     * What the capital's huts give today.
     *
     * @param huts           the capital huts that stand (one of each; a second of a kind is ignored)
     * @param paid           by hut id, whether its upkeep was paid in full today (a missing entry counts as paid)
     * @param redistribution the government's Exchange is a storehouse administration ({@link CapitalHuts#REDISTRIBUTION})
     */
    public static Effects effects(final List<Hut> huts, final Map<String, Boolean> paid, final boolean redistribution)
    {
        final Map<String, Double> gov = new LinkedHashMap<>();
        final Map<String, Double> shares = new LinkedHashMap<>();
        final Map<String, Integer> levels = new LinkedHashMap<>();
        for (final Hut h : huts)
        {
            if (h == null || !CapitalHuts.HUTS.contains(h.hut()) || levels.containsKey(h.hut()))
            {
                continue;
            }
            final int level = Math.max(0, Math.min(h.level(), CapitalHuts.MAX_LEVEL));
            final double s = paid == null || paid.getOrDefault(h.hut(), true) ? share(h.hut(), level, h.workers()) : 0;
            levels.put(h.hut(), level);
            shares.put(h.hut(), s);
        }
        double happiness = 1.0;
        final double palace = levels.getOrDefault(CapitalHuts.PALACE, 0) * shares.getOrDefault(CapitalHuts.PALACE, 0.0);
        if (palace > 0)
        {
            gov.put(AUTHORITY, MathUtil.round2(palace));
            gov.put(LEGITIMACY, MathUtil.round2(0.5 * palace));
        }
        // The fifth level's extra slot belongs to the building, not the day's staffing, so a policy is never dropped
        // for one unstaffed or unpaid day (D-C50).
        if (levels.getOrDefault(CapitalHuts.PALACE, 0) >= CapitalHuts.MAX_LEVEL)
        {
            gov.put(POLICY_SLOTS, 1.0);
        }
        final double envoy = levels.getOrDefault(CapitalHuts.ENVOY_HALL, 0) * shares.getOrDefault(CapitalHuts.ENVOY_HALL, 0.0);
        if (envoy > 0)
        {
            gov.put(INFLUENCE, MathUtil.round2(0.1 * envoy));
            gov.put(ENVOY_HASTE, MathUtil.round2(0.1 * envoy));
        }
        final double luxury = levels.getOrDefault(CapitalHuts.LUXURY_WORKSHOP, 0) * shares.getOrDefault(CapitalHuts.LUXURY_WORKSHOP, 0.0);
        if (luxury > 0)
        {
            happiness = MathUtil.round2(1.0 + 0.1 * luxury);
        }
        final double treasury = levels.getOrDefault(CapitalHuts.TREASURY, 0) * shares.getOrDefault(CapitalHuts.TREASURY, 0.0);
        if (treasury > 0)
        {
            gov.put(TAX, MathUtil.round2(0.02 * treasury));
        }
        final double exchange = levels.getOrDefault(CapitalHuts.EXCHANGE, 0) * shares.getOrDefault(CapitalHuts.EXCHANGE, 0.0);
        if (exchange > 0 && redistribution)
        {
            gov.put(STOREHOUSE, MathUtil.round2(0.04 * exchange));
        }
        else if (exchange > 0)
        {
            gov.put(TRADE, MathUtil.round2(0.04 * exchange));
            gov.put(PRICE_DRIFT, MathUtil.round2(0.08 * exchange));
        }
        return new Effects(gov, happiness, levels.getOrDefault(CapitalHuts.FEAST_HALL, 0), shares.getOrDefault(CapitalHuts.FEAST_HALL, 0.0),
            shares, MathUtil.round2(LUXURY_PER_LEVEL * luxury));
    }

    /**
     * Phase 4 part 3 (D-C55): whether the capital huts work at s = 0 today because the faction's upkeep due has been owed
     * for more than {@code graceDays} days ({@code since} = the day it was first owed, negative = nothing owed).
     */
    public static boolean unpaid(final long since, final long day, final int graceDays)
    {
        return since >= 0 && day - since > Math.max(0, graceDays);
    }

    /**
     * Phase 4 part 3 (D-C57): the Luxury Workshop's units not yet made into items, after today's output. Kept for at most
     * {@value #LUXURY_CARRY_DAYS} days of today's output; a day with no output keeps what is there.
     */
    public static double luxuryCarry(final double carry, final double perDay)
    {
        final double c = Math.max(0, carry);
        if (!(perDay > 0))
        {
            return MathUtil.round2(c);
        }
        return MathUtil.round2(Math.min(c + perDay, LUXURY_CARRY_DAYS * perDay));
    }

    /**
     * Phase 4 part 3 (D-C57): the luxury trade goods the workshop makes, in id order: every trade good whose resource is
     * {@code luxury} (the existing {@code trade_goods} data). They take turns, one unit ({@code perUnit} items) at a time.
     */
    public static List<String> luxuryGoods(final Map<String, com.aexm.colonynations.data.TradeGoodDef> goods)
    {
        final List<String> out = new java.util.ArrayList<>();
        if (goods != null)
        {
            for (final Map.Entry<String, com.aexm.colonynations.data.TradeGoodDef> e : goods.entrySet())
            {
                final com.aexm.colonynations.data.TradeGoodDef d = e.getValue();
                if (d != null && d.item != null && "luxury".equals(d.resource) && d.perUnit > 0)
                {
                    out.add(e.getKey());
                }
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    /**
     * @param gov        what goes into {@code GovState.capital} (only non-zero entries)
     * @param happiness  the capital citizens' happiness factor (1 = neutral)
     * @param feastLevel the Feast Hall's level (0 = none)
     * @param feastShare the Feast Hall's staffed share today
     * @param shares     every standing hut's share today
     * @param luxury     the Luxury Workshop's luxury units today (0.5 x L x s)
     */
    public record Effects(Map<String, Double> gov, double happiness, int feastLevel, double feastShare, Map<String, Double> shares, double luxury)
    {
    }

    /** A festival: what it gives at once and the food it takes. */
    public record Festival(double legitimacy, double stability, double influence, int food)
    {
    }

    /**
     * Design 6.1: the Feast Hall's festival when one is due today, else null. Due when the hall is staffed (and paid) and
     * at least {@value #FESTIVAL_DAYS} days have passed since the last one ({@code lastDay} < 0: never held).
     */
    public static Festival festival(final int level, final double share, final long day, final long lastDay)
    {
        if (level <= 0 || !(share > 0) || lastDay >= 0 && day - lastDay < FESTIVAL_DAYS)
        {
            return null;
        }
        final int l = Math.min(level, CapitalHuts.MAX_LEVEL);
        return new Festival(MathUtil.round2(0.5 * l * share), 1.0, MathUtil.round2(l * share), FOOD_PER_LEVEL * l);
    }

    /** Design 6.1: the haste of an envoy {@code n} sends from {@code from}: its Envoy Hall's, if {@code from} is its capital. */
    public static double haste(final com.aexm.colonynations.nation.Nation n, final com.aexm.colonynations.settlement.Settlement from)
    {
        if (n == null || from == null || n.gov == null || n.gov.capital == null || !from.id.equals(n.capital))
        {
            return 0;
        }
        return n.gov.capital.getOrDefault(ENVOY_HASTE, 0.0);
    }

    /** Design 6.1: travel days of an envoy sent from the capital with this haste (0..0.5), rounded up, at least 1. */
    public static int hasten(final int travelDays, final double haste)
    {
        if (travelDays <= 1 || !(haste > 0))
        {
            return travelDays;
        }
        return Math.max(1, (int) Math.ceil(travelDays * (1.0 - Math.min(0.5, haste)) - 1e-9));
    }
}
