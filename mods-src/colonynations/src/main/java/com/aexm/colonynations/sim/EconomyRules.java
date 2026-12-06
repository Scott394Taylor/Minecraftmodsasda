package com.aexm.colonynations.sim;

/**
 * Numbers of the abstract economy (docs/02, "Economy"). Kept together so the docs' worked examples and the unit
 * tests read the same constants.
 */
public final class EconomyRules
{
    private EconomyRules()
    {
    }

    /** Daily consumption per citizen, by resource. */
    public static final double FOOD_PER_CITIZEN = 1.0;
    public static final double GOODS_PER_CITIZEN = 0.2;
    public static final double LUXURY_PER_CITIZEN = 0.05;
    /** Building upkeep: wood and stone per total building level per day. */
    public static final double WOOD_UPKEEP_PER_LEVEL = 0.05;
    public static final double STONE_UPKEEP_PER_LEVEL = 0.05;

    /** Storage: base + per total building level, + per warehouse level. Per resource. */
    public static final double STORAGE_BASE = 50;
    public static final double STORAGE_PER_LEVEL = 10;
    public static final double STORAGE_PER_WAREHOUSE_LEVEL = 60;

    /** A week of consumption is the buffer settlements want; need = missing share of it. */
    public static final double BUFFER_DAYS = 7;
    /** Stock above two weeks of consumption is surplus (tradeable). */
    public static final double SURPLUS_DAYS = 14;

    /** Population growth per day at morale 100 with food and housing free; scaled by morale/100. */
    public static final double GROWTH_RATE = 0.01;
    /** Famine: days without food before people leave, and the share leaving per day afterwards. */
    public static final int FAMINE_GRACE_DAYS = 3;
    public static final double FAMINE_LOSS = 0.02;
    /** Morale collapse: below this for this many days, emigration at this rate. */
    public static final double LOW_MORALE = 15;
    public static final int LOW_MORALE_DAYS = 10;
    public static final double EMIGRATION = 0.03;
    /** Below this population a settlement is abandoned and becomes a ruin. */
    public static final int ABANDON_POPULATION = 2;

    /** Morale moves this share of the way to its target each day. */
    public static final double MORALE_INERTIA = 0.10;

    /** Build points per day: base + per builder hut level. */
    public static final double BUILD_POINTS_BASE = 1.0;
    public static final double BUILD_POINTS_PER_BUILDER_LEVEL = 1.0;
}
