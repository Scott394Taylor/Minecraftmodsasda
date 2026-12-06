package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.quest.Quest;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReputationTest
{
    private static final String PLAYER = "00000000-0000-0000-0000-000000000001";

    private static WorldState world()
    {
        final WorldState w = new WorldState();
        final Nation n = new Nation();
        n.id = "n1";
        w.nations.put(n.id, n);
        for (final String id : new String[] {"aldford", "bramford"})
        {
            final Settlement s = new Settlement();
            s.id = id;
            s.nation = "n1";
            w.settlements.put(id, s);
        }
        return w;
    }

    @Test
    void wordTravelsToSisterTowns()
    {
        final WorldState w = world();
        final Reputation aldford = Reputations.get(w, w.settlement("aldford"), PLAYER, "Scott", 0);
        Reputations.add(aldford, "q", 10, 60, 0);
        Reputations.add(aldford, "talk", 6, 30, 0);
        final Reputation bramford = Reputations.get(w, w.settlement("bramford"), PLAYER, "Scott", 0);
        assertEquals(16, Reputations.opinion(w, aldford, 0), 1e-9);
        assertEquals(Standing.CORDIAL, Reputations.standing(w, aldford, 0));
        assertEquals(4, Reputations.opinion(w, bramford, 0), 1e-9);
        assertEquals(Standing.NEUTRAL, Reputations.standing(w, bramford, 0));
        assertSame(aldford, Reputations.get(w, w.settlement("aldford"), PLAYER, null, 5));
    }

    @Test
    void firstImpressionComesFromThePlayersColony()
    {
        final WorldState w = world();
        final Nation mine = new Nation();
        mine.id = "p1";
        mine.kind = NationKind.PLAYER;
        mine.ownerUuid = PLAYER;
        w.nations.put(mine.id, mine);
        final Relation rel = w.relationOrCreate("p1", "n1");
        rel.base = -30;
        final Reputation r = Reputations.get(w, w.settlement("aldford"), PLAYER, "Scott", 0);
        assertEquals(-15, r.base, 1e-9);
        assertEquals(Standing.COLD, Reputations.standing(w, r, 0));
    }

    @Test
    void lastingPartIsCapped()
    {
        final Reputation r = new Reputation();
        for (int i = 0; i < 30; i++)
        {
            Reputations.shiftBase(r, 2, Reputations.BASE_CAP);
        }
        assertEquals(40, r.base, 1e-9);
        final Reputation low = new Reputation();
        low.base = -3;
        Reputations.shiftBase(low, 1, 0);
        Reputations.shiftBase(low, 1, 0);
        Reputations.shiftBase(low, 1, 0);
        Reputations.shiftBase(low, 1, 0);
        assertEquals(0, low.base, 1e-9, "tribute only lifts the lasting part up to 0");
    }

    @Test
    void killingMakesATownUnfriendlyOrWorse()
    {
        final WorldState w = world();
        final Reputation r = Reputations.get(w, w.settlement("aldford"), PLAYER, "Scott", 0);
        Reputations.killed(r, 0);
        Reputations.attacked(r, 0);
        assertEquals(-35, Reputations.opinion(w, r, 0), 1e-9);
        assertEquals(Standing.UNFRIENDLY, Reputations.standing(w, r, 0));
        assertEquals(40, r.trust, 1e-9);
        Reputations.killed(r, 0);
        Reputations.killed(r, 0);
        assertTrue(Reputations.standing(w, r, 0) == Standing.HOSTILE);
    }

    @Test
    void reputationsAndQuestsSurviveSaving()
    {
        final WorldState w = world();
        final Reputation r = Reputations.get(w, w.settlement("aldford"), PLAYER, "Scott", 2);
        Reputations.add(r, "colonynations.modifier.conversation", 6, 30, 2);
        r.quest = new Quest();
        r.quest.item = "minecraft:bread";
        r.quest.amount = 32;
        r.quest.dueDay = 7;
        r.recentEncounters.add("shrine");
        final WorldState back = WorldStateJson.read(WorldStateJson.write(w), msg -> { });
        final Reputation b = Reputations.find(back, "aldford", PLAYER);
        assertEquals("Scott", b.playerName);
        assertEquals(6, Reputations.opinion(back, b, 2), 1e-9);
        assertEquals("minecraft:bread", b.quest.item);
        assertEquals(32, b.quest.amount);
        assertEquals(Quest.Kind.SUPPLY, b.quest.kind);
        assertEquals("shrine", b.recentEncounters.get(0));
    }
}
