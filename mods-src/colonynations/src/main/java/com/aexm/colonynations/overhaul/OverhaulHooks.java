package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;

/**
 * What spec 10's governors and Provincial Decrees change in the other modules' own formulas (docs/overhaul/design.md 6.2
 * and 7.1), so each module calls one line. Pure: no world or MineColonies access. With the overhaul off (governors and
 * decrees off, as the server sets them whenever regions or Allegiance are off) every factor is exactly 1 and every term
 * exactly 0. Lines agreed with the Emerald Economy thread (06: tax and price) and the Religion thread (07: devotion),
 * 2026-12-08.
 */
public final class OverhaulHooks
{
    private OverhaulHooks()
    {
    }

    /**
     * 06's coin tax of {@code s} (an AI town's coinTax, a player's colony's rate on wages) is multiplied by this: 1 +
     * the decrees' {@code tax} terms there (Tax Collection x 1.25, Public Works x 0.9, a tax-exempt town 0), at least 0.
     */
    public static double taxFactor(final WorldState state, final Settlement s)
    {
        return Decrees.factor(state, s, Decrees.TAX);
    }

    /**
     * 06's price factor of {@code r} in {@code s} is multiplied by this: (1 + the decrees' {@code price} terms) for every
     * resource (Athenian Standards x 0.95), times (1 + their {@code food_price} terms) for food (Grain Distribution x 1.1,
     * Reserve Rice x 1.2); 1 with no decree.
     */
    public static double priceFactor(final WorldState state, final Settlement s, final Resource r)
    {
        final double all = Decrees.factor(state, s, Decrees.PRICE);
        return r == Resource.FOOD ? all * Decrees.factor(state, s, Decrees.FOOD_PRICE) : all;
    }

    /**
     * Added to 07's devotion target of the state religion in {@code s}: a Faith governor's +5 (half from one governing the
     * town alone) plus the decrees' {@code devotion} terms (Encourage Faith +5, ...).
     */
    public static double devotion(final WorldState state, final Settlement s)
    {
        return Governors.FAITH_DEVOTION * Governors.share(state, s, Governors.Spec.FAITH) + Decrees.effect(state, s, Decrees.DEVOTION)
            // Phase 5 part 3b: a religious alliance, +2 a level (design 8.12)
            + com.aexm.colonynations.overhaul.diplomacy.Alliances.devotion(state, s.nation, state.day);
    }
}
