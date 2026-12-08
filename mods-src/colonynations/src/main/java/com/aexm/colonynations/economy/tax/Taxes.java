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
 */
public final class Taxes
{
    public static final String HEAVY = "heavy_taxes";
    public static final String LIGHT = "light_taxes";
    public static final String MINE_WAGES = "mine_wages";
    public static final String MINT = "mint";
    /** Off = no taxes, wages or minting (the soak compares; set from config by the server in later parts). */
    public static volatile boolean active = !Boolean.getBoolean("colonynations.taxesOff");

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
        final double spare = Math.max(0, oreStock - rules.mintBufferDays * Math.max(0, oreNeed));
        final double cap = rules.mintCap * (institution ? 2 : 1);
        return Math.min(rules.mintPerOreUnit * spare, cap);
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
        return out;
    }

    static Day faction(final WorldState state, final Content content, final Nation n, final Valuation table, final long day)
    {
        final ExchangeModeDef mode = ExchangeModes.of(content, n);
        final PriceRulesDef rules = PriceFormula.rules(content, mode);
        final double pi = policy(n);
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
            final double t = MathUtil.round2(coinTax(rules, pi, c, outputValue(s, table)));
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
            minted = MathUtil.round2(mint(rules, cap.stock(Resource.ORE), cap.need(Resource.ORE), Institutions.has(content, n, MINT)));
            if (minted > 0 && MoneyLedger.credit(state, treasury, minted, Category.MINTED, day, cap.id) == MoneyLedger.Result.OK)
            {
                cap.setStock(Resource.ORE, MathUtil.round2(cap.stock(Resource.ORE) - minted / rules.mintPerOreUnit));
            }
        }
        return new Day(n.id, MathUtil.round2(taxed), MathUtil.round2(due), MathUtil.round2(paid), minted);
    }
}
