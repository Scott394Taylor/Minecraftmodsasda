package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.TierRules;

import java.util.List;

/**
 * What the life-path rules need from the relationship store, in citizen ids only. In game this is
 * {@code RelationsService} (events, trait multipliers, diminishing returns, RomanceGate); the unit tests use a small
 * in-memory stand-in with the same maths.
 */
public interface Relations
{
    float get(int from, int to, Stat stat);

    /** Changes one directed stat; returns what was really applied. */
    float modify(int from, int to, Stat stat, float amount, String reason);

    RomanticState state(int from, int to);

    /** Sets the state in both directions through RomanceGate. False when the gate (or a listener) refused. */
    boolean setBond(int a, int b, RomanticState state);

    void remember(int from, int to, String eventId, int valence, boolean permanent);

    /** Citizens this citizen has a record toward. */
    List<Integer> known(int from);

    List<Trait> traits(int citizenId);

    /** Small saved counters and dates (cooldowns, ring requests, streaks); {@code fallback} when unset. */
    long mark(String key, long fallback);

    void setMark(String key, long value);

    void clearMark(String key);

    /** Keys of the saved marks that start with {@code prefix}. */
    default List<String> markKeys(final String prefix)
    {
        return List.of();
    }

    /** The tier of from's record toward to, computed the same way RelationshipRecord's is. */
    default Tier tier(final int from, final int to)
    {
        return TierRules.compute(get(from, to, Stat.FAMILIARITY), get(from, to, Stat.AFFINITY), get(from, to, Stat.TRUST),
            get(from, to, Stat.RESPECT), traits(from).contains(Trait.GENTLE));
    }

    /** True when this citizen is courting, engaged to, married to or separated from a player. */
    default boolean bondedToPlayer(final int citizenId)
    {
        return false;
    }
}
