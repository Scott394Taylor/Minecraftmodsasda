package com.aexm.colonynations.economy.tax;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.citizen.Purchasing;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Emerald Economy Phase 4a part 1 (docs/economy/design.md 11.1, 11.2, 6): the dawn's coin taxes, coin wages and the
 * simulated Mint of AI factions. Pure.
 * <pre>
 *   T_coin = taxCoin x pi x c_s x Y_s          town purse -> faction treasury (TAX); Y_s = sum_k output_k x p_k
 *   W_s    = wagePerWorker x people_s x c_s     faction treasury -> town purse (WAGES), only where the mode pays coin wages
 *   minted = min(mintPerOreUnit x O, mintCap)  O = max(0, ore stock - mintBufferDays x ore need); capital only (MINTED)
 * </pre>
 * pi = 1.5 with heavy taxes, 0.5 with light taxes, else 1. The capital is neither taxed nor paid (its purse is already
 * the faction's funds). Unpaid wages are arrears (design 2.7); with {@code mine_wages} they also cost Stability.
 * Taxes in kind and labour wait for the storehouses (Phase 4b, D-E27). All numbers are game balance (price_rules/).
 * <p>
 * Part 2 (design 20.9): player colonies pay {@code taxCoin x pi x (1 + tax) x c} of each citizen's wages of the day
 * before, from the citizen's purse to the player's treasury (a delivery, design 2.5); {@code tax} is the capital's
 * Treasury hut (spec 08, {@code GovState.capital}). The mint cap is {@code (mintCap + the Treasury and Mint's mintCap)}
 * doubled by the {@code mint} institution.
 */
public final class Taxes
{
    public static final String HEAVY = "heavy_taxes";
    public static final String LIGHT = "light_taxes";
    public static final String MINE_WAGES = "mine_wages";
    public static final String MINT = "mint";
    /** Off = no taxes, wages or minting (the soak compares; set from config by the server in later parts). */
    public static volatile boolean active = !Boolean.getBoolean("colonynations.taxesOff");
    /** Off while War 'N Taxes is installed: it taxes player colonies itself (design 19, D-E7). Set by the server. */
    public static volatile boolean playerTaxes = true;
    /** {@code GovState.capital} keys written by the Capitals module (spec 08): the Treasury hut and the Treasury and Mint. */
    public static final String CAPITAL_TAX = "tax";
    public static final String CAPITAL_MINT_CAP = "mintCap";
    /** The capital Exchange's trade income bonus and price-drift damping (spec 08; Phase 4a part 3, design 20.10). */
    public static final String CAPITAL_TRADE = "trade";
    public static final String CAPITAL_PRICE_DRIFT = "priceDrift";

    /** What one faction's dawn did (tests and the soak report). */
    public record Day(String faction, double taxed, double wagesDue, double wagesPaid, double minted)
    {
    }

    private Taxes()
    {
    }

    /** The tax policy multiplier pi (design 11.1). */
    public static double policy(final Nation n)
    {
        if (!Policies.active || n == null || n.gov == null)
        {
            return 1;
        }
        if (n.gov.policies.contains(HEAVY))
        {
            return 1.5;
        }
        return n.gov.policies.contains(LIGHT) ? 0.5 : 1;
    }

    /** Y_s: the value of the town's last day of output at its own dawn prices. */
    public static double outputValue(final Settlement s, final Valuation table)
    {
        double v = 0;
        for (final Resource r : Resource.values())
        {
            v += Math.max(0, s.output(r)) * Purchasing.price(s, r, table);
        }
        return v;
    }

    public static double coinTax(final PriceRulesDef rules, final double pi, final double coinShare, final double outputValue)
    {
        return Math.max(0, rules.taxCoin * pi * coinShare * outputValue);
    }

    /** Whether a mode pays wages in coin (fully, or the coin part of coin plus kind). */
    public static boolean coinWages(final ExchangeModeDef mode)
    {
        return mode != null && ("coin".equals(mode.wages) || "coin_kind".equals(mode.wages));
    }

    public static double wages(final PriceRulesDef rules, final double people, final double coinShare)
    {
        return Math.max(0, rules.wagePerWorker * Math.max(0, people) * coinShare);
    }

    /** What a capital mints today: min(r x O, cap), the cap doubled by the {@code mint} institution. */
    public static double mint(final PriceRulesDef rules, final double oreStock, final double oreNeed, final boolean institution)
    {
        return mint(rules, oreStock, oreNeed, institution, 0);
    }

    /** As above with the Treasury and Mint core building's {@code mintCap} added to the cap before the institution doubles it. */
    public static double mint(final PriceRulesDef rules, final double oreStock, final double oreNeed, final boolean institution, final double coreCap)
    {
        final double spare = Math.max(0, oreStock - rules.mintBufferDays * Math.max(0, oreNeed));
        return Math.min(rules.mintPerOreUnit * spare, mintCap(rules, institution, coreCap));
    }

    /** The day's mint cap: (mintCap + the core building's mintCap) x 2 with the {@code mint} institution. */
    public static double mintCap(final PriceRulesDef rules, final boolean institution, final double coreCap)
    {
        return (rules.mintCap + Math.max(0, coreCap)) * (institution ? 2 : 1);
    }

    /**
     * Phase 4b part 2 (design 11.1): a tax line an institution levies town by town (the Sultanate's jizya, the Polis'
     * metics' tax). With the economy on, each town's purse pays its line to the faction's treasury (TAX, a move, up to
     * what the purse holds); off, the treasury gains the total from nowhere as before 06. Returns what the treasury got.
     */
    public static double townLine(final WorldState state, final Nation n, final Iterable<Settlement> towns,
                                  final java.util.function.ToDoubleFunction<Settlement> line, final long day)
    {
        double total = 0;
        if (!com.aexm.colonynations.economy.EconomySettings.get().enabled())
        {
            for (final Settlement s : towns)
            {
                total += Math.max(0, line.applyAsDouble(s));
            }
            total = MathUtil.round2(total);
            com.aexm.colonynations.government.Treasury.income(state, n, total, day, Category.TAX);
            return total;
        }
        for (final Settlement s : towns)
        {
            final double t = MathUtil.round2(Math.max(0, line.applyAsDouble(s)));
            if (t > 0 && !s.playerOwned)
            {
                total += MoneyLedger.transferUpTo(state, Account.town(s.id), Account.faction(n.id), t, Category.TAX, day, null);
            }
        }
        return MathUtil.round2(total);
    }

    /** A {@code GovState.capital} value of the faction (0 when there is none or it is negative). */
    public static double capital(final Nation n, final String key)
    {
        if (n == null || n.gov == null || n.gov.capital == null)
        {
            return 0;
        }
        final Double v = n.gov.capital.get(key);
        return v == null || v.isNaN() ? 0 : Math.max(0, v);
    }

    /** A player colony's tax rate on its citizens' wages: taxCoin x pi x (1 + the Treasury hut's tax) x c. */
    public static double playerRate(final PriceRulesDef rules, final double pi, final double treasuryTax, final double coinShare)
    {
        return Math.max(0, rules.taxCoin * pi * (1 + Math.max(0, treasuryTax)) * Math.max(0, coinShare));
    }

    /** The dawn step for every standing AI faction. Returns what each did. */
    public static List<Day> dawn(final WorldState state, final Content content, final long day)
    {
        final List<Day> out = new ArrayList<>();
        if (!active || !com.aexm.colonynations.economy.EconomySettings.get().enabled())
        {
            return out;
        }
        final Valuation table = Valuation.current();
        for (final Nation n : new ArrayList<>(state.nations.values()))
        {
            if (!n.isAi() || n.ended())
            {
                continue;
            }
            out.add(faction(state, content, n, table, day));
        }
        if (playerTaxes)
        {
            out.addAll(playerColonies(state, content, day));
        }
        return out;
    }

    /**
     * Part 2 (design 11.1, 20.9): each player colony's citizens pay tax on yesterday's wages, from their purses to the
     * player's treasury (delivered as emerald items, design 2.5). Only citizens paid through a Market have wages, so a
     * colony without one pays nothing. The tax also comes off yesterday's income, so the citizen's purchasing power and
     * happiness fall with it ("higher taxes lower happiness", spec 06 section 4). Returns one row per faction taxed.
     */
    public static List<Day> playerColonies(final WorldState state, final Content content, final long day)
    {
        final java.util.Map<String, Double> taxed = new java.util.LinkedHashMap<>();
        final com.aexm.colonynations.economy.EconomyRecord rec = MoneyLedger.record(state);
        final java.util.Map<String, Double> rates = new java.util.HashMap<>();
        for (final java.util.Map.Entry<String, com.aexm.colonynations.economy.citizen.CitizenTrade.State> e
            : new ArrayList<>(rec.citizens.entrySet()))
        {
            final com.aexm.colonynations.economy.citizen.CitizenTrade.State st = e.getValue();
            final int bar = e.getKey().indexOf('|');
            if (st == null || bar <= 0 || st.incomeDay != day - 1 || !(st.wage > 0))
            {
                continue;
            }
            final String sid = e.getKey().substring(0, bar);
            final Settlement s = state.settlement(sid);
            final Nation n = s == null || !s.playerOwned ? null : state.nation(s.nation);
            if (n == null || n.isAi() || n.ended())
            {
                continue;
            }
            final double rate = rates.computeIfAbsent(sid, k -> {
                final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, n));
                // Spec 10 Provincial Decrees (docs/overhaul/design.md 7.1): x the decrees' tax terms; 1 with the overhaul off.
                return playerRate(rules, policy(n), capital(n, CAPITAL_TAX), ExchangeModes.coinShare(state, content, s, day))
                    * com.aexm.colonynations.overhaul.OverhaulHooks.taxFactor(state, s);
            });
            final double t = MathUtil.round2(rate * st.wage);
            if (t <= 0)
            {
                continue;
            }
            final double got = MoneyLedger.transferUpTo(state, Account.household(sid, e.getKey().substring(bar + 1)), Account.faction(n.id), t,
                Category.TAX, day, sid);
            if (got > 0)
            {
                st.income = Math.max(0, MathUtil.round2(st.income - got));
                taxed.merge(n.id, got, Double::sum);
            }
        }
        final List<Day> out = new ArrayList<>();
        taxed.forEach((f, t) -> out.add(new Day(f, MathUtil.round2(t), 0, 0, 0)));
        return out;
    }

    static Day faction(final WorldState state, final Content content, final Nation n, final Valuation table, final long day)
    {
        final ExchangeModeDef mode = ExchangeModes.of(content, n);
        final PriceRulesDef rules = PriceFormula.rules(content, mode);
        final double pi = policy(n) * (1 + capital(n, CAPITAL_TAX));
        final Account treasury = Account.faction(n.id);
        double taxed = 0;
        double due = 0;
        double paid = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (s.playerOwned || s.id.equals(n.capital) || !(s.state == SettlementState.ABSTRACT || s.state == SettlementState.REAL))
            {
                continue;
            }
            final double c = ExchangeModes.coinShare(state, content, s, day);
            // Spec 10 Provincial Decrees (docs/overhaul/design.md 7.1): x the decrees' tax terms; 1 with the overhaul off.
            final double t = MathUtil.round2(coinTax(rules, pi, c, outputValue(s, table))
                * com.aexm.colonynations.overhaul.OverhaulHooks.taxFactor(state, s));
            if (t > 0)
            {
                taxed += MoneyLedger.transferUpTo(state, Account.town(s.id), treasury, t, Category.TAX, day, null);
            }
            if (coinWages(mode))
            {
                final double w = MathUtil.round2(wages(rules, s.population, c));
                if (w > 0)
                {
                    due += w;
                    paid += MoneyLedger.transferUpTo(state, treasury, Account.town(s.id), w, Category.WAGES, day, null);
                }
            }
        }
        if (due > 0)
        {
            Bankruptcy.due(state, n.id, MathUtil.round2(due), MathUtil.round2(due - paid), day);
            if (due - paid > 0.005 && n.gov != null && Institutions.has(content, n, MINE_WAGES))
            {
                // Mining Free Town S5: wages "must be paid on time" (Historical Basis section 19)
                n.gov.stability = Math.max(0, n.gov.stability - rules.unpaidWagesStability);
            }
        }
        double minted = 0;
        final Settlement cap = state.settlement(n.capital);
        if (mode.mint && cap != null && !cap.playerOwned && cap.state != SettlementState.RUIN)
        {
            minted = MathUtil.round2(mint(rules, cap.stock(Resource.ORE), cap.need(Resource.ORE), Institutions.has(content, n, MINT),
                capital(n, CAPITAL_MINT_CAP)));
            if (minted > 0 && MoneyLedger.credit(state, treasury, minted, Category.MINTED, day, cap.id) == MoneyLedger.Result.OK)
            {
                cap.setStock(Resource.ORE, MathUtil.round2(cap.stock(Resource.ORE) - minted / rules.mintPerOreUnit));
            }
        }
        return new Day(n.id, MathUtil.round2(taxed), MathUtil.round2(due), MathUtil.round2(paid), minted);
    }
}
