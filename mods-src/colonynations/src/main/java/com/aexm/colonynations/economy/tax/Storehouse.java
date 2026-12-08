package com.aexm.colonynations.economy.tax;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.citizen.Purchasing;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Emerald Economy Phase 4b part 5 (docs/economy/design.md 11.1, 12.1, 12.2, as built 20.15): taxes in kind and in
 * labour, the faction storehouse, the ration issue and adequacy, for AI factions. Pure; moves goods, never money.
 * <pre>
 *   kind share   = taxKind x pi x (1 - c_s)        where the exchange mode's tax has "kind"
 *   labour share = labourShare x pi                where it has "labour" (the state's share of the town's work, D-E40)
 *   T_k = min(stock_k, (kind + labour) x output_k)   town stock -> the capital's stock (the storehouse), up to its storage
 *
 *   rations and redistribution (storehouse true), each dawn after the taxes:
 *   short_k(s) = max(0, n_k x N_s x issueDays - stock_k(s))   k = food, goods, luxury; N_s = people (D-E41)
 *   I_k(s) = short_k(s) x min(1, S_k / sum_s short_k(s))      S_k = the capital's stock: shared by need
 *   A_s = sum_k w_k x min(1, stock_k(s) / (n_k x N_s)) / sum_k w_k     w: food 3, goods 1, luxury 0.5
 *   h_s = clamp((A_s - A0) / (1 - A0), -1, 1)   A0 = 0.8;   the town's economy morale term = moraleWeight x h_s
 * </pre>
 * Outposts (module on) are issued to but never levied (the Outposts thread's request).
 * pi as for coin taxes (tax policy x (1 + the capital Treasury's tax)). The capital is neither taxed nor issued to (its
 * stock is the storehouse) but its adequacy is measured. Numbers are game balance ({@code price_rules/}).
 */
public final class Storehouse
{
    public static final String KIND = "kind";
    public static final String LABOUR = "labour";
    /** Off = no kind or labour taxes, issue or adequacy (the soak compares). */
    public static volatile boolean active = !Boolean.getBoolean("colonynations.storehouseOff");
    /** The household goods a ration covers (wood, stone and ore are the town's building stock, D-E23). */
    public static final Resource[] RATION = Purchasing.HOUSEHOLD;

    /** What one faction's dawn did: units by resource id taken in tax and issued, and its towns' mean adequacy (NaN: none). */
    public record Day(String faction, Map<String, Double> collected, Map<String, Double> issued, double adequacy)
    {
        public double collectedTotal()
        {
            return collected.values().stream().mapToDouble(Double::doubleValue).sum();
        }

        public double issuedTotal()
        {
            return issued.values().stream().mapToDouble(Double::doubleValue).sum();
        }
    }

    private Storehouse()
    {
    }

    /** Share of each output unit taken in kind. */
    public static double kindShare(final PriceRulesDef rules, final ExchangeModeDef mode, final double pi, final double coinShare)
    {
        return mode != null && mode.tax.contains(KIND) ? Math.max(0, rules.taxKind * pi * (1 - MathUtil.clamp(coinShare, 0, 1))) : 0;
    }

    /** Share of each output unit owed as labour on the state's land. */
    public static double labourShare(final PriceRulesDef rules, final ExchangeModeDef mode, final double pi)
    {
        return mode != null && mode.tax.contains(LABOUR) ? Math.max(0, rules.labourShare * pi) : 0;
    }

    /** The storehouse issues rations: rations and redistribution modes with a storehouse (design 12.1). */
    public static boolean issues(final ExchangeModeDef mode)
    {
        return mode != null && mode.storehouse && (ExchangeModeDef.RATIONS.equals(mode.mode) || ExchangeModeDef.REDISTRIBUTION.equals(mode.mode));
    }

    /** n_k x N: what the town's people use of {@code r} a day (sim/EconomyRules). */
    public static double need(final Settlement s, final Resource r)
    {
        return Economy.consumption(s).getOrDefault(r, 0.0);
    }

    /** Adequacy A of a town from what it holds against a day's need (design 12.2); 1 for a town that needs nothing. */
    public static double adequacy(final PriceRulesDef rules, final Settlement s)
    {
        double sum = 0;
        double weights = 0;
        for (final Resource r : RATION)
        {
            final double w = weight(rules, r);
            final double n = need(s, r);
            if (w <= 0 || n <= 0)
            {
                continue;
            }
            sum += w * Math.min(1, Math.max(0, s.stock(r)) / n);
            weights += w;
        }
        return weights <= 0 ? 1 : sum / weights;
    }

    public static double weight(final PriceRulesDef rules, final Resource r)
    {
        return switch (r)
        {
            case FOOD -> rules.adequacyFood;
            case GOODS -> rules.adequacyGoods;
            case LUXURY -> rules.adequacyLuxury;
            default -> 0;
        };
    }

    /** h = clamp((A - A0) / (1 - A0), -1, 1). */
    public static double h(final double a, final double a0)
    {
        if (a0 >= 1)
        {
            return a >= 1 ? 0 : -1;
        }
        return MathUtil.clamp((a - a0) / (1 - a0), -1, 1);
    }

    /** Each share of {@code shortfalls} filled from {@code stock}: in full when it covers them all, else in proportion. */
    public static double[] share(final double stock, final double[] shortfalls)
    {
        double total = 0;
        for (final double x : shortfalls)
        {
            total += Math.max(0, x);
        }
        final double f = total <= 0 ? 0 : Math.min(1, Math.max(0, stock) / total);
        final double[] out = new double[shortfalls.length];
        for (int i = 0; i < out.length; i++)
        {
            out[i] = MathUtil.round2(Math.max(0, shortfalls[i]) * f);
        }
        return out;
    }

    /** The dawn step for every standing AI faction. */
    public static List<Day> dawn(final WorldState state, final Content content, final long day)
    {
        final List<Day> out = new ArrayList<>();
        if (!active || !EconomySettings.get().enabled())
        {
            return out;
        }
        for (final Nation n : new ArrayList<>(state.nations.values()))
        {
            if (!n.isAi() || n.ended())
            {
                continue;
            }
            final Day d = faction(state, content, n, day);
            if (d != null)
            {
                out.add(d);
            }
        }
        return out;
    }

    static Day faction(final WorldState state, final Content content, final Nation n, final long day)
    {
        final Settlement cap = state.settlement(n.capital);
        if (cap == null || cap.playerOwned || cap.state == SettlementState.RUIN)
        {
            return null;
        }
        final ExchangeModeDef mode = ExchangeModes.of(content, n);
        final PriceRulesDef rules = PriceFormula.rules(content, mode);
        final double pi = Taxes.policy(n) * (1 + Taxes.capital(n, Taxes.CAPITAL_TAX));
        final double labour = labourShare(rules, mode, pi);
        final double room = Economy.storageCap(cap);
        final Map<Resource, Double> collected = new EnumMap<>(Resource.class);
        final List<Settlement> towns = new ArrayList<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (s.playerOwned || s.id.equals(cap.id) || !(s.state == SettlementState.ABSTRACT || s.state == SettlementState.REAL))
            {
                continue;
            }
            towns.add(s);
            // Outposts are garrisons fed by their parent's supply (Outposts design 8): issued to, never levied.
            if (Outposts.settings.enabled() && Outposts.isOutpost(s))
            {
                continue;
            }
            final double share = Math.min(0.9, kindShare(rules, mode, pi, ExchangeModes.coinShare(state, content, s, day)) + labour);
            if (share <= 0)
            {
                continue;
            }
            for (final Resource r : Resource.values())
            {
                final double t = MathUtil.round2(Math.min(Math.max(0, s.stock(r)), Math.min(share * Math.max(0, s.output(r)),
                    Math.max(0, room - cap.stock(r)))));
                if (t <= 0)
                {
                    continue;
                }
                s.setStock(r, MathUtil.round2(s.stock(r) - t));
                cap.setStock(r, MathUtil.round2(cap.stock(r) + t));
                collected.merge(r, t, Double::sum);
            }
        }
        final Map<Resource, Double> issued = new EnumMap<>(Resource.class);
        double adequacy = Double.NaN;
        if (issues(mode))
        {
            final int days = Math.max(1, rules.issueDays);
            for (final Resource r : RATION)
            {
                final double[] short_ = new double[towns.size()];
                for (int i = 0; i < short_.length; i++)
                {
                    final Settlement s = towns.get(i);
                    short_[i] = Math.max(0, need(s, r) * days - s.stock(r));
                }
                final double[] give = share(cap.stock(r), short_);
                for (int i = 0; i < give.length; i++)
                {
                    if (give[i] <= 0)
                    {
                        continue;
                    }
                    final Settlement s = towns.get(i);
                    s.setStock(r, MathUtil.round2(s.stock(r) + give[i]));
                    cap.setStock(r, MathUtil.round2(Math.max(0, cap.stock(r) - give[i])));
                    issued.merge(r, give[i], Double::sum);
                }
            }
            // Adequacy replaces the purchasing-power morale term in these towns (design 12.2: "exactly like 10.3").
            double sum = 0;
            int count = 0;
            final List<Settlement> all = new ArrayList<>(towns);
            all.add(cap);
            for (final Settlement s : all)
            {
                final double a = adequacy(rules, s);
                s.economyMorale = MathUtil.round2(Purchasing.moraleTerm(h(a, rules.adequacyFloor), rules));
                sum += a;
                count++;
            }
            adequacy = count == 0 ? Double.NaN : Math.round(sum / count * 1000) / 1000.0;
        }
        return new Day(n.id, ids(collected), ids(issued), adequacy);
    }

    private static Map<String, Double> ids(final Map<Resource, Double> m)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        m.forEach((r, v) -> out.put(r.id(), MathUtil.round2(v)));
        return out;
    }
}
