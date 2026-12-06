package com.aexm.colonynations.nation;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 6 worked examples for leader changes (docs/15-phase-6.md, section "Leader changes"). */
class SuccessionTest
{
    private static final int CAP = 200;
    private static final AiDiplomacy.Settings S = new AiDiplomacy.Settings(1.0, 3, false, CAP, m -> false);

    private static Nation nation(final WorldState state, final String id)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Old King";
        n.personalities = new ArrayList<>(List.of("peaceful", "mercantile"));
        final Settlement s = new Settlement();
        s.id = "s" + id;
        s.nation = id;
        s.leaderName = "Old King";
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        return n;
    }

    @Test
    void chancePerDayIsTheGovernmentsChancePerDecisionOverItsInterval()
    {
        final Content content = TestContent.get();
        assertEquals(0.004, Succession.dailyChance(content.governments.get("monarchy")), 1e-12, "0.008 / 2");
        assertEquals(0.0008, Succession.dailyChance(content.governments.get("council")), 1e-12, "0.004 / 5");
        assertEquals(0.006, Succession.dailyChance(content.governments.get("tribal_chiefdom")), 1e-12, "0.012 / 2");
    }

    @Test
    void aNewRulerRollsTraitsRecomputesRelationsAndReviewsTreaties()
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = nation(state, "n1");
        final Nation m = nation(state, "n2");
        final Relation r = state.relationOrCreate(n.id, m.id);
        r.base = Relations.base(n, m, content);
        final Treaty t = Treaties.sign(state, content, content.treaties.get("trade_agreement"), n.id, m.id, 0, CAP);
        // A grudge that will leave the new ruler below Cordial whatever traits it gets (base at most 13 + 20).
        r.modifiers.add(new OpinionModifier("test", -45, 0, -1, OpinionModifier.Mode.FIXED));
        Diplomacy.learn(n, "u1", Diplomacy.TRUSTED);

        final Succession.Change c = Succession.succeed(state, content, n, 50, new SplittableRandom(7), S);
        assertNotEquals("Old King", n.leaderName);
        assertEquals(n.leaderName, state.settlement(n.capital).leaderName);
        assertEquals(List.of("peaceful", "mercantile"), c.oldTraits());
        assertEquals(2, n.personalities.size());
        assertEquals(Relations.base(n, m, content), r.base, 1e-9, "base worked out from the new traits");
        assertEquals(Diplomacy.MET, Diplomacy.insight(n, "u1"), "the old ruler's character is no longer known");
        assertEquals(50, n.leaderSince);
        assertEquals(1, n.successions);
        assertFalse(state.treaties.contains(t), "the new ruler would not sign it again: withdrawn");
        assertEquals(1, c.ended().size());
    }

    @Test
    void aboutOneChangeInTwoHundredFiftyDaysForAMonarchy()
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        for (int i = 0; i < 40; i++)
        {
            nation(state, "n" + i);
        }
        final SplittableRandom rng = new SplittableRandom(3);
        int changes = 0;
        for (long day = 1; day <= 250; day++)
        {
            changes += Succession.day(state, content, day, rng, S).size();
        }
        // 40 monarchies x 250 days x 0.004 = 40 on average, binomial sd about 6.3.
        assertEquals(40, changes, 20);
    }
}
