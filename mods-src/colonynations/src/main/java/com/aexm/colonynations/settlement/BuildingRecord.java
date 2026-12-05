package com.aexm.colonynations.settlement;

/**
 * One building of a settlement in the abstract model. {@code type} is the MineColonies building registry path
 * (e.g. "residence", "farmer"); {@code x/z} are offsets from the town hall, filled in when the settlement is
 * materialized so the abstract and real forms can be matched up on later hand-offs.
 */
public final class BuildingRecord
{
    public String type;
    public int level;
    public int dx;
    public int dz;
    public boolean placed;

    public BuildingRecord()
    {
    }

    public BuildingRecord(final String type, final int level)
    {
        this.type = type;
        this.level = level;
    }

    public BuildingRecord copy()
    {
        final BuildingRecord b = new BuildingRecord(type, level);
        b.dx = dx;
        b.dz = dz;
        b.placed = placed;
        return b;
    }
}
