package com.aexm.colonynations.territory;

/**
 * One faction's influence over the chunk grid, the result of a {@link FieldJob}: I per chunk (0 = not reached) and
 * whether the cheapest path to the chunk crossed water (used to snap borders to rivers and coasts). Pure.
 */
public final class InfluenceField
{
    public final String faction;
    public final String signature;
    final Grid.Floats influence = new Grid.Floats(0f);
    final Grid.Bytes wet = new Grid.Bytes();
    int chunks;

    public InfluenceField(final String faction, final String signature)
    {
        this.faction = faction;
        this.signature = signature;
    }

    public float at(final int x, final int z)
    {
        return influence.get(x, z);
    }

    public boolean wet(final int x, final int z)
    {
        return wet.get(x, z) != 0;
    }

    public int chunks()
    {
        return chunks;
    }

    public java.util.List<Long> regionKeys()
    {
        return influence.regionKeys();
    }

    float[] region(final long regionKey)
    {
        return influence.region(regionKey);
    }

    byte[] wetRegion(final long regionKey)
    {
        return wet.region(regionKey);
    }
}
