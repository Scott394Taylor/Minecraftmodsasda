package com.aexm.colonynations.settlement;

/**
 * Lifecycle of a settlement (docs/01, "Hand-off").
 * <ul>
 *     <li>ABSTRACT: data only. Simulated by the economy tick; no blocks, no MineColonies colony.</li>
 *     <li>MATERIALIZING: a real colony was created and blueprints are being placed (a few seconds).</li>
 *     <li>REAL: a MineColonies colony exists. While no player is near, MineColonies keeps it INACTIVE (no ticking);
 *         our abstract model keeps simulating and the difference is applied on wake.</li>
 *     <li>RUIN: abandoned or left behind when the addon data says so; inert and protected.</li>
 * </ul>
 */
public enum SettlementState
{
    ABSTRACT,
    MATERIALIZING,
    REAL,
    RUIN
}
