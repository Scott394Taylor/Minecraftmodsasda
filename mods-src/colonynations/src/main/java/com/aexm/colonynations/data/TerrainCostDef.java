package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/**
 * One terrain cost rule (data/.../terrain_costs, spec 03 section 2.1; docs/territory/design.md section 2). Game-balance
 * values, not historical claims. Types:
 * <ul>
 *   <li>{@code biome}: matches when the chunk's biome has any of {@code tags}; a biome rule with no tags matches every
 *       chunk (the fallback). Rules are tried by {@code priority}, lowest first; the first match classifies the chunk.</li>
 *   <li>{@code depth}: matches when the water over the chunk centre is at least {@code minDepth} blocks deep (lakes).</li>
 *   <li>{@code slope}: a slope band, applied to every land chunk whose slope is at least {@code slopeMin}.</li>
 *   <li>{@code road}: the cost of a chunk on a road built by the faction (land only).</li>
 * </ul>
 * {@code water} is "river" or "ocean" for water rules (a river is crossed at {@code cost}; an ocean costs
 * {@code navalCost} instead for a faction with naval capacity). When {@code maxCost} is above {@code cost}, the cost
 * rises linearly from {@code cost} at slope {@code slopeMin} to {@code maxCost} at slope {@code slopeFull} (rise per
 * block, chunk centre to chunk centre).
 */
public final class TerrainCostDef
{
    public String id;
    public String type = "biome";
    public List<String> tags = new ArrayList<>();
    public int priority = 100;
    public double cost = 1.0;
    public double maxCost = -1;
    public double slopeMin;
    public double slopeFull = 1.5;
    public String water;
    public double navalCost = -1;
    public int minDepth = 3;
}
