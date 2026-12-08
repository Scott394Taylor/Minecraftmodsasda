package com.aexm.colonynations.capital;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The AI faction leader as a citizen (docs/capitals/design.md 15.26, Scott 2026-12-08). */
class LeaderCitizenTest
{
    @AfterEach
    void reset()
    {
        LeaderCitizen.enabled = true;
    }

    private static LeaderCitizen.Candidate c(final int id, final boolean child, final boolean captive, final boolean jobless, final boolean guard,
                                             final boolean seated)
    {
        return new LeaderCitizen.Candidate(id, "u" + id, child, captive, jobless, guard, seated);
    }

    @Test
    void theCurrentLeaderStaysWhileEligible()
    {
        final List<LeaderCitizen.Candidate> cs = List.of(c(1, false, false, true, false, false), c(5, false, false, false, false, true));
        assertEquals(5, LeaderCitizen.choose(cs, "u5").id());
        assertEquals(5, LeaderCitizen.choose(cs, "u9").id(), "gone: the seated one");
        final List<LeaderCitizen.Candidate> taken = List.of(c(1, false, false, true, false, false), c(5, false, true, false, false, true));
        assertEquals(1, LeaderCitizen.choose(taken, "u5").id(), "a leader taken captive is replaced");
    }

    @Test
    void seatedThenJoblessThenWorkersNeverGuardsChildrenOrCaptives()
    {
        assertEquals(3, LeaderCitizen.choose(List.of(c(2, false, false, false, false, false), c(4, false, false, true, false, false),
            c(3, false, false, true, false, false)), null).id(), "lowest jobless id");
        assertEquals(2, LeaderCitizen.choose(List.of(c(1, false, false, false, true, false), c(2, false, false, false, false, false)), null).id(),
            "a worker, not the guard");
        assertNull(LeaderCitizen.choose(List.of(c(1, true, false, true, false, false), c(2, false, true, true, false, false),
            c(3, false, false, false, true, false)), null), "only a child, a captive and a guard");
    }

    @Test
    void onlyAStandingAiFactionsRealCapitalHoldsTheLeader()
    {
        final WorldState st = new WorldState();
        final Nation n = new Nation();
        n.id = "n1";
        n.kind = NationKind.AI;
        n.leaderName = "Harald";
        n.capital = "s1";
        st.nations.put(n.id, n);
        final Settlement s = new Settlement();
        s.id = "s1";
        s.nation = "n1";
        s.state = SettlementState.ABSTRACT;
        st.settlements.put(s.id, s);
        assertNull(LeaderCitizen.seat(st, n), "not built yet");
        s.state = SettlementState.REAL;
        s.colonyId = 7;
        assertSame(s, LeaderCitizen.seat(st, n));
        n.kind = NationKind.PLAYER;
        assertNull(LeaderCitizen.seat(st, n), "a player is their own leader");
        n.kind = NationKind.AI;
        LeaderCitizen.enabled = false;
        assertNull(LeaderCitizen.seat(st, n), "off");
        LeaderCitizen.enabled = true;
        n.endedDay = 4;
        assertNull(LeaderCitizen.seat(st, n), "ended");
    }
}
