package com.aexm.colonyminds.api.relationship;

/**
 * Unordered pair of citizen ids inside one colony. {@code low < high} always.
 *
 * @param low  the smaller citizen id.
 * @param high the larger citizen id.
 */
public record RelationshipKey(int low, int high)
{
    public RelationshipKey
    {
        if (low == high)
        {
            throw new IllegalArgumentException("A citizen has no relationship with itself: " + low);
        }
        if (low > high)
        {
            final int t = low;
            low = high;
            high = t;
        }
    }

    public static RelationshipKey of(final int a, final int b)
    {
        return new RelationshipKey(a, b);
    }

    /** Packs the pair into one long for compact maps. */
    public long pack()
    {
        return ((long) low << 32) | (high & 0xFFFFFFFFL);
    }

    public static RelationshipKey unpack(final long packed)
    {
        return new RelationshipKey((int) (packed >> 32), (int) packed);
    }

    public boolean involves(final int citizenId)
    {
        return low == citizenId || high == citizenId;
    }

    public int other(final int citizenId)
    {
        if (low == citizenId)
        {
            return high;
        }
        if (high == citizenId)
        {
            return low;
        }
        throw new IllegalArgumentException(citizenId + " is not part of " + this);
    }
}
