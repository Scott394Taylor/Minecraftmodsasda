package com.aexm.colonynations.capital;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.List;

/**
 * The AI faction leader as a citizen (docs/capitals/design.md section 15.26, Scott 2026-12-08: "The capital should be where
 * the faction leader lives and the faction leader should serve the highest government position in the townhall").
 * <p>
 * While an AI faction's capital is a real colony, one of its citizens carries the faction leader's name
 * ({@code Nation.leaderName}), lives in the capital's Palace when it has one, and holds the council's leader seat in the
 * Town Hall (the first of {@code Council.SEATS}, open from Town Hall level 1). The server keeper ({@code
 * core/CapitalLeaderKeeper}) does the colony work; this class holds the pure choices. Pure: no game classes.
 */
public final class LeaderCitizen
{
    /** Set by the server from {@code capitals.aiLeaderCitizen} and the AI capital kit's switch; tests keep true. */
    public static volatile boolean enabled = true;

    private LeaderCitizen()
    {
    }

    /** A citizen the leader may be: its id and UUID, and what rules it in or out. */
    public record Candidate(int id, String uuid, boolean child, boolean captive, boolean jobless, boolean guard, boolean seated,
                            boolean female)
    {
        public Candidate(final int id, final String uuid, final boolean child, final boolean captive, final boolean jobless,
                         final boolean guard, final boolean seated)
        {
            this(id, uuid, child, captive, jobless, guard, seated, false);
        }

        boolean eligible()
        {
            return !child && !captive;
        }
    }

    /**
     * The settlement whose colony should hold {@code n}'s leader: its capital while the faction is a standing AI faction
     * with a leader name and the capital is a real colony; else null.
     */
    public static Settlement seat(final WorldState state, final Nation n)
    {
        if (!enabled || state == null || n == null || !n.isAi() || n.ended() || n.leaderName == null || n.leaderName.isBlank()
            || n.capital == null)
        {
            return null;
        }
        final Settlement s = state.settlement(n.capital);
        return s != null && s.state == SettlementState.REAL && s.colonyId >= 0 ? s : null;
    }

    /**
     * Whether {@code leaderName} is a woman's name: TRUE when its first word is in the name list's {@code leaderFemale},
     * FALSE when it is another of {@code leaderFirst}, null when the list does not say (design 15.27).
     */
    public static Boolean femaleName(final List<String> leaderFirst, final List<String> leaderFemale, final String leaderName)
    {
        if (leaderName == null || leaderName.isBlank())
        {
            return null;
        }
        final String first = leaderName.strip().split("\\s+", 2)[0];
        if (leaderFemale != null && leaderFemale.contains(first))
        {
            return Boolean.TRUE;
        }
        return leaderFirst != null && leaderFirst.contains(first) ? Boolean.FALSE : null;
    }

    /** {@link #choose(List, String, Boolean)} with no preference for a man or a woman. */
    public static Candidate choose(final List<Candidate> citizens, final String current)
    {
        return choose(citizens, current, null);
    }

    /**
     * Which citizen is the leader. When {@code female} is known (the leader's name is a man's or a woman's), only citizens of
     * that sex are considered while there is one who may be (so the leader's name, body and skin agree, design 15.27);
     * otherwise everyone. Among those: the current one ({@code current} UUID) while it is still an eligible citizen there;
     * else the one already in the leader seat; else a jobless adult; else an adult worker who is not a guard; lowest id
     * first in each group; null when nobody may be (children and captives never are).
     */
    public static Candidate choose(final List<Candidate> citizens, final String current, final Boolean female)
    {
        if (female != null)
        {
            final List<Candidate> same = citizens.stream().filter(c -> c.female() == female).toList();
            final Candidate pick = pick(same, current);
            if (pick != null)
            {
                return pick;
            }
        }
        return pick(citizens, current);
    }

    private static Candidate pick(final List<Candidate> citizens, final String current)
    {
        if (current != null)
        {
            for (final Candidate c : citizens)
            {
                if (current.equals(c.uuid()) && c.eligible())
                {
                    return c;
                }
            }
        }
        Candidate seated = null;
        Candidate jobless = null;
        Candidate worker = null;
        for (final Candidate c : citizens)
        {
            if (!c.eligible())
            {
                continue;
            }
            if (c.seated() && (seated == null || c.id() < seated.id()))
            {
                seated = c;
            }
            else if (c.jobless() && (jobless == null || c.id() < jobless.id()))
            {
                jobless = c;
            }
            else if (!c.jobless() && !c.guard() && (worker == null || c.id() < worker.id()))
            {
                worker = c;
            }
        }
        return seated != null ? seated : jobless != null ? jobless : worker;
    }
}
