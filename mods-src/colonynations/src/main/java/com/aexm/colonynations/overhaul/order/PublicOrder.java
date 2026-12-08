package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.tax.Storehouse;
import com.aexm.colonynations.economy.tax.Taxes;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.WallDay;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Conquests;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.util.MathUtil;

import java.util.SplittableRandom;

/**
 * Public Order (spec 10 section 4.2; docs/overhaul/design.md 5 and 5.3). Each settlement with an Allegiance has an order
 * value O, -100..100, that moves toward O* once per overhaul day; a province's Public Order PO, per faction, is the
 * population-weighted mean of its settlements' O. Low PO lowers simulated output, below -50 sends rebel bands, and at
 * -100 a rebellion. Pure; {@link OrderDay} runs it after Allegiance and the server applies what touches the world.
 */
public final class PublicOrder
{
    public static final double HAPPY_WEIGHT = 8;
    public static final double FOOD_BASE = -30;
    public static final double FOOD_RANGE = 40;
    /** Food days at which the Food term is full. */
    public static final double FOOD_DAYS = 10;
    /** MineColonies' {@code AVERAGE_SATURATION} ({@code api/util/constant/CitizenConstants.java:46} at v1.21.1-1.1.1420). */
    public static final double AVERAGE_SATURATION = 10;
    public static final double TAX_WEIGHT = 100;
    public static final double TAX_MAX = 0.5;
    public static final double GUARD_WEIGHT = 40;
    public static final double GUARD_MAX = 20;
    public static final double CONQUEST_TERM = 30;
    public static final int CONQUEST_DAYS = 30;
    public static final double CAPTIVE_WEIGHT = 80;
    public static final double CAPTIVE_MAX = 0.375;
    public static final double RELIGION_WEIGHT = 20;
    /** Governor with the Order specialisation (design 6; half from a governor of one settlement). */
    public static final double GOVERNOR_ORDER = 15;
    public static final double RATE = 0.2;
    public static final double MAX_STEP = 10;
    /** Rebel bands below this PO (design 5.2). */
    public static final double BAND_LINE = -50;
    public static final double BAND_RATE = 0.5;
    /** A rebellion at this PO (design 5.2). */
    public static final double REBELLION_LINE = -100;
    /** An abstract band takes this share of the town's defence and of each stock. */
    public static final double BAND_DEFENSE = 0.10;
    public static final double BAND_STOCK = 0.02;
    private static final long SALT = 0x4F524445_52424E44L;

    /**
     * Config section {@code overhaul.order}: {@code enabled}; {@code rebelBands}; {@code rebellions}. The rebellion
     * cooldown and its length are Allegiance's ({@code rebellionCooldown}, {@code rebellionDays}).
     */
    public record Settings(boolean enabled, boolean bands, boolean rebellions)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, true);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** The terms of one day, for the Ledger and the command. */
    public record Terms(double hap, double food, double tax, double gar, double dec, double conq, double capt, double rel, double gov,
                        double target)
    {
    }

    private PublicOrder()
    {
    }

    /** O* and its terms for {@code s} on overhaul day {@code overhaulDay}; {@code day} is Colony Nations' day (religion, economy). */
    public static Terms terms(final WorldState state, final Content content, final Settlement s, final Allegiance.Inputs in,
                              final OrderRecord rec, final long overhaulDay, final long day)
    {
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        // Provincial Decrees (design 7.1): happiness terms (Coyne and Livery -1, ...) on H.
        final double h = (Double.isFinite(in.happiness()) ? in.happiness() : s.morale / 10.0)
            + com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.HAPPINESS);
        // A real colony's food share also moves by the decrees' food days / 10 (D-V64); a simulated town's stock moves itself.
        final double f = Double.isFinite(in.food())
            ? MathUtil.clamp(in.food() + com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s,
                com.aexm.colonynations.overhaul.decree.Decrees.FOOD_DAYS) / FOOD_DAYS, 0, 1)
            : foodShare(s);
        final int guards = in.guards() >= 0 ? in.guards() : WallDay.guards(s);
        final double hap = hap(h);
        final double food = food(f);
        // 06's tau_eff before the decrees' tax terms: a decree's own drawback stands for the heavier tax (D-V63).
        final double tax = tax(content == null ? 0 : taxShare(state, content, s, day));
        // Muster and the like: guards count x (1 + the decrees' garrison terms).
        final double gar = gar(guards * com.aexm.colonynations.overhaul.decree.Decrees.factor(state, s,
            com.aexm.colonynations.overhaul.decree.Decrees.GARRISON), s.population);
        // Dec: the Provincial Decrees' order terms (design 5.1 and 7.1).
        final double dec = round(com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.ORDER));
        final double conq = conq(rec, overhaulDay);
        final double capt = capt(n == null || n.gov == null ? 0 : n.gov.captiveRatio);
        final double rel = rel(unrest(state, s, day));
        // A governor with the Order specialisation adds GOVERNOR_ORDER, half from a governor of the settlement alone (design 6.2).
        final double gov = round(GOVERNOR_ORDER * Governors.share(state, s, Governors.Spec.ORDER));
        return new Terms(round(hap), round(food), round(tax), round(gar), dec, round(conq), round(capt), round(rel), gov,
            target(hap, food, tax, gar, dec, conq, capt, rel, gov));
    }

    /** O* = clamp(Hap + Food + Tax + Gar + Dec + Conq + Capt + Rel (+ a governor's Order), -100, 100), rounded to 2 places. */
    public static double target(final double hap, final double food, final double tax, final double gar, final double dec, final double conq,
                                final double capt, final double rel, final double gov)
    {
        return round(MathUtil.clamp(hap + food + tax + gar + dec + conq + capt + rel + gov, -100, 100));
    }

    /** Hap = 8 x (H - 5), H 0..10. */
    public static double hap(final double h)
    {
        return HAPPY_WEIGHT * (MathUtil.clamp(h, 0, 10) - 5);
    }

    /** Food = -30 + 40 x f. */
    public static double food(final double f)
    {
        return FOOD_BASE + FOOD_RANGE * MathUtil.clamp(f, 0, 1);
    }

    /** Tax = -100 x tau_eff, tau_eff at most 0.5. */
    public static double tax(final double tauEff)
    {
        return -TAX_WEIGHT * MathUtil.clamp(tauEff, 0, TAX_MAX);
    }

    /** Gar = min(20, 40 x guards / population). */
    public static double gar(final int guards, final int population)
    {
        return gar((double) guards, population);
    }

    /** Gar with guards weighed (a decree's garrison term), as {@link #gar(int, int)}. */
    public static double gar(final double guards, final int population)
    {
        return Math.min(GUARD_MAX, GUARD_WEIGHT * Math.max(0, guards) / Math.max(1, population));
    }

    /**
     * Conq = -30 x (1 - days since capture / 30), 0 after 30 days or never captured; plus Phase 7 part 2's harm (design
     * 12.1: loot, sack, refugees), {@code harm} x (1 - days since / its days).
     */
    public static double conq(final OrderRecord rec, final long overhaulDay)
    {
        if (rec == null)
        {
            return 0;
        }
        return conquest(rec, overhaulDay) + harm(rec, overhaulDay);
    }

    private static double conquest(final OrderRecord rec, final long overhaulDay)
    {
        if (rec.captured < 0 || overhaulDay < rec.captured)
        {
            return 0;
        }
        final long since = overhaulDay - rec.captured;
        return since >= CONQUEST_DAYS ? 0 : -CONQUEST_TERM * (1 - since / (double) CONQUEST_DAYS);
    }

    /** Phase 7 part 2 (design 12.1): the fading harm term of a capture choice or of refugees. */
    public static double harm(final OrderRecord rec, final long overhaulDay)
    {
        if (rec == null || rec.harm >= 0 || rec.harmDay < 0 || rec.harmDays <= 0 || overhaulDay < rec.harmDay)
        {
            return 0;
        }
        final long since = overhaulDay - rec.harmDay;
        return since >= rec.harmDays ? 0 : rec.harm * (1 - since / (double) rec.harmDays);
    }

    /** Adds a harm term at {@code s} (the stronger of the current one and the new one is kept). */
    public static void harm(final com.aexm.colonynations.persist.WorldState state, final String settlementId, final double amount, final int days,
                            final long overhaulDay)
    {
        if (!(amount < 0) || days <= 0)
        {
            return;
        }
        final OrderRecord rec = state.overhaul.orders.computeIfAbsent(settlementId, k -> new OrderRecord());
        if (harm(rec, overhaulDay) <= amount)
        {
            return;
        }
        rec.harm = amount;
        rec.harmDay = overhaulDay;
        rec.harmDays = days;
    }

    /** Capt = -80 x min(captive ratio, 0.375). */
    public static double capt(final double ratio)
    {
        return -CAPTIVE_WEIGHT * MathUtil.clamp(ratio, 0, CAPTIVE_MAX);
    }

    /** Rel = -20 x minority share while 07 reports unrest. */
    public static double rel(final double minority)
    {
        return -RELIGION_WEIGHT * MathUtil.clamp(minority, 0, 1);
    }

    /** O <- O + clamp(0.2 x (O* - O), -10, +10), within -100..100. */
    public static double step(final double o, final double target)
    {
        return round(MathUtil.clamp(o + MathUtil.clamp(RATE * (target - o), -MAX_STEP, MAX_STEP), -100, 100));
    }

    /** The output factor m = 1 + min(0, PO) / 200 (design 5.2). */
    public static double factor(final double po)
    {
        return 1 + Math.min(0, MathUtil.clamp(po, -100, 100)) / 200.0;
    }

    /**
     * What simulated output of {@code s} is multiplied by (design 5.2): 1 with the module off or no record, 0 while a
     * rebellion stops it, else {@link #factor} of its province's PO. Read by {@code WorldSim}.
     */
    public static double outputFactor(final WorldState state, final Settlement s)
    {
        if (!settings.enabled() || !Allegiance.settings.enabled() || state == null || state.overhaul == null || s == null)
        {
            return 1;
        }
        final OrderRecord rec = state.overhaul.orders.get(s.id);
        if (rec == null)
        {
            return 1;
        }
        if (rec.rebelUntil > state.overhaul.orderDay)
        {
            return 0;
        }
        return factor(rec.po);
    }

    /** The day's chance of a rebel band in a province: 0.5 x (-50 - PO) / 50 below -50, at most 0.5. */
    public static double bandChance(final double po)
    {
        return po >= BAND_LINE ? 0 : Math.min(BAND_RATE, BAND_RATE * (BAND_LINE - po) / -BAND_LINE);
    }

    /** {@link #bandChance} x (1 + a decree's rebellion term, e.g. 1 = twice as likely), within 0..1 (design 7.1). */
    public static double bandChance(final double po, final double rebellion)
    {
        return MathUtil.clamp(bandChance(po) * Math.max(0, 1 + rebellion), 0, 1);
    }

    /** A stable draw in [0, 1) for a province key and an overhaul day. */
    public static double roll(final String key, final long overhaulDay)
    {
        return new SplittableRandom(SALT ^ key.hashCode() * 0x9E3779B97F4A7C15L ^ overhaulDay).nextDouble();
    }

    /** An abstract rebel band (design 5.2): the town loses 10% of its defence and 2% of each stock. */
    public static void abstractBand(final Settlement s)
    {
        s.defense = round(Math.max(0, s.defense) * (1 - BAND_DEFENSE));
        for (final Resource r : Resource.values())
        {
            final double v = s.stock(r);
            if (v > 0)
            {
                s.setStock(r, round(v * (1 - BAND_STOCK)));
            }
        }
    }

    /**
     * The key of the province {@code s} stands in, for its faction: "dimension|province|faction"; a settlement where no
     * province is known (no region store, a cell not generated) is a province of its own ("s|id").
     */
    public static String provinceKey(final Settlement s, final RegionStore store)
    {
        final RegionRecord r = store == null ? null : store.regionAt(s.x >> 4, s.z >> 4);
        if (r == null || r.province == null)
        {
            return "s|" + s.id;
        }
        return s.dimension + "|" + r.province + "|" + s.nation;
    }

    /** f of the Food term for a simulated town (or an AI colony fed from the town's stock): min(1, food days / 10). */
    public static double foodShare(final Settlement s)
    {
        final double need = Economy.consumption(s).getOrDefault(Resource.FOOD, 0.0);
        if (need <= 0)
        {
            return 1;
        }
        return MathUtil.clamp(Math.max(0, s.stock(Resource.FOOD)) / need / FOOD_DAYS, 0, 1);
    }

    /** f of the Food term for a REAL colony from its citizens' mean saturation (0..20 in MineColonies). */
    public static double saturationShare(final double meanSaturation)
    {
        return Double.isFinite(meanSaturation) ? MathUtil.clamp(meanSaturation / AVERAGE_SATURATION, 0, 1) : Double.NaN;
    }

    /**
     * tau_eff, the share of a settlement's day the Emerald Economy (06) takes (economy design 11.1): 0 with the economy
     * off. An AI town (not the capital, which is neither taxed nor paid): the coin tax taxCoin x pi x c plus the
     * storehouse's kind and labour share (outposts are not levied). A player's colony: 06's rate on its citizens'
     * wages. At most 0.5.
     */
    public static double taxShare(final WorldState state, final Content content, final Settlement s, final long day)
    {
        if (!EconomySettings.get().enabled() || !Taxes.active)
        {
            return 0;
        }
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        if (n == null || !(s.state == SettlementState.ABSTRACT || s.state == SettlementState.REAL))
        {
            return 0;
        }
        final ExchangeModeDef mode = ExchangeModes.of(content, n);
        final PriceRulesDef rules = PriceFormula.rules(content, mode);
        if (rules == null)
        {
            return 0;
        }
        final double c = ExchangeModes.coinShare(state, content, s, day);
        if (!n.isAi())
        {
            return Taxes.playerTaxes ? MathUtil.clamp(Taxes.playerRate(rules, Taxes.policy(n), Taxes.capital(n, Taxes.CAPITAL_TAX), c), 0, TAX_MAX) : 0;
        }
        if (s.playerOwned || s.id.equals(n.capital))
        {
            return 0;
        }
        final double pi = Taxes.policy(n) * (1 + Taxes.capital(n, Taxes.CAPITAL_TAX));
        double tau = Math.max(0, rules.taxCoin * pi * MathUtil.clamp(c, 0, 1));
        if (Storehouse.active && !(Outposts.settings.enabled() && Outposts.isOutpost(s)))
        {
            tau += Math.min(0.9, Storehouse.kindShare(rules, mode, pi, c) + Storehouse.labourShare(rules, mode, pi));
        }
        return MathUtil.clamp(tau, 0, TAX_MAX);
    }

    /**
     * The minority share behind Rel while 07 reports unrest in the town: a settlement its faction took under the
     * {@code conquest_conversion} policy, within the rising window, while the people outside the state religion are at
     * least {@code Conquests.RISING_STOP} (religion design 6.4). 0 otherwise or with the religion module off.
     */
    public static double unrest(final WorldState state, final Settlement s, final long day)
    {
        if (!Religion.settings.enabled() || !Conquests.settings.enabled() || state.religion == null || s.nation == null)
        {
            return 0;
        }
        final ReligionRecord rec = state.religion;
        final ReligionRecord.Conquest c = rec.conquests.get(s.id);
        if (c == null || !s.nation.equals(c.holder) || !Conquests.recent(day - c.day))
        {
            return 0;
        }
        final ReligionRecord.State st = rec.state(c.holder);
        if (st == null || !Religion.CONQUEST_CONVERSION.equals(st.policy))
        {
            return 0;
        }
        final double m = Conquests.minority(rec.town(s.id), st.religion);
        return m < Conquests.RISING_STOP ? 0 : m;
    }

    static double round(final double v)
    {
        return Math.round(v * 100) / 100.0;
    }
}
