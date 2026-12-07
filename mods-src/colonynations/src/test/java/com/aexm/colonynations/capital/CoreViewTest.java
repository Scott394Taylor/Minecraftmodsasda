package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Capitals Phase 5 part 3 (docs/capitals/design.md 9.2, 7.5, 15.15): what the Core Buildings view shows (slots in use,
 * cooling and free, effects now, buildings elsewhere, the government's unlocks with their checks) and who may demolish.
 */
class CoreViewTest
{
    private static final Content C = TestContent.get();

    @AfterEach
    void reset()
    {
        CoreBuildings.settings = CoreBuildings.Settings.defaults();
    }

    @Test
    void theViewShowsSlotsElsewhereAndUnlocks()
    {
        final WorldState st = new WorldState();
        st.day = 50;
        final Nation n = player(st);
        final CapitalRecord rec = st.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
        // slot 0: a Grand Market at level 2, staffed and working (k = 2); slot 1 cooling after a demolition until day 60;
        // slot 2 free; a Garrison left in the old capital "town" (idle).
        final CapitalRecord.Core market = new CapitalRecord.Core("grand_market", "cap", 0, 2, 10);
        market.workers = 1;
        market.k = 2;
        market.use = CoreBuildings.SLOT;
        rec.core.add(market);
        rec.slotFree.add(-1L);
        rec.slotFree.add(60L);
        final CapitalRecord.Core old = new CapitalRecord.Core("garrison", "town", 1, 3, 5);
        old.use = CoreBuildings.IDLE;
        rec.core.add(old);

        final CoreView.View v = CoreView.of(st, C, n, "u1", st.day, Set.of());
        assertNotNull(v);
        assertEquals("cap", v.capital());
        assertEquals(3, v.slots());
        assertEquals(1, v.used());
        assertEquals(3, v.slotList().size());
        final CoreView.Slot s0 = v.slotList().get(0);
        assertEquals(market, s0.core());
        assertEquals(C.coreBuildings.get("grand_market").workers(2), s0.staff());
        assertEquals(CoreBuildings.upkeep(C.coreBuildings.get("grand_market"), 2), s0.upkeep());
        // trade 0.05 x 2 = 0.10, price drift 0.08 x 2, trader visits 0.1 x 2
        assertEquals(0.10, s0.effects().get("trade"), 1e-9);
        assertEquals(3, s0.effects().size());
        assertTrue(v.slotList().get(1).cooling(st.day));
        assertEquals(60L, v.slotList().get(1).freeDay());
        assertTrue(v.slotList().get(2).empty());
        assertFalse(v.slotList().get(2).cooling(st.day));
        assertEquals(List.of(old), v.others());
        // Monarchy unlocks six; the built Grand Market reads BUILT, the Garrison (only idle elsewhere) can go up again
        assertEquals(6, v.unlocks().size());
        for (final CoreView.Unlock u : v.unlocks())
        {
            assertNotNull(u.def(), u.type());
            assertEquals(u.type().equals("grand_market") ? CoreBuildings.Check.BUILT : CoreBuildings.Check.OK, u.check(), u.type());
            assertEquals(CoreBuildings.fee(u.def(), 1, 0), u.firstFee(), 1e-9);
        }
        assertTrue(v.mayDemolish());
        assertEquals(30, v.replaceCost(), 1e-9);
        assertEquals(20, v.cooldownDays());

        // a member who is not the Sovereign sees the same page without "Demolish"
        n.members.put("u2", FactionRank.MEMBER);
        assertFalse(CoreView.of(st, C, n, "u2", st.day, Set.of()).mayDemolish());
        // off: no view
        CoreBuildings.settings = new CoreBuildings.Settings(false, 3, 0, 30, 20, 10);
        assertNull(CoreView.of(st, C, n, "u1", st.day, Set.of()));
    }

    @Test
    void onlyTheSovereignDemolishesTheBuildingThePageShowed()
    {
        final WorldState st = new WorldState();
        final Nation n = player(st);
        n.members.put("u2", FactionRank.LORD);
        final CapitalRecord rec = st.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
        rec.core.add(new CapitalRecord.Core("monument", "cap", 1, 1, 3));

        assertEquals(CoreView.Demolish.OK, CoreView.demolish(st, n, "u1", 1, "monument"));
        assertEquals(CoreView.Demolish.NOT_SOVEREIGN, CoreView.demolish(st, n, "u2", 1, "monument"));
        assertEquals(CoreView.Demolish.NOT_OWN, CoreView.demolish(st, n, "stranger", 1, "monument"));
        assertEquals(CoreView.Demolish.EMPTY, CoreView.demolish(st, n, "u1", 0, "monument"));
        assertEquals(CoreView.Demolish.CHANGED, CoreView.demolish(st, n, "u1", 1, "garrison"));
        n.kind = NationKind.AI;
        assertEquals(CoreView.Demolish.NOT_OWN, CoreView.demolish(st, n, "u1", 1, "monument"));
        n.kind = NationKind.PLAYER;
        CoreBuildings.settings = new CoreBuildings.Settings(false, 3, 0, 30, 20, 10);
        assertEquals(CoreView.Demolish.DISABLED, CoreView.demolish(st, n, "u1", 1, "monument"));
    }

    @Test
    void valuesReadAsPercentagesOrNumbers()
    {
        assertEquals("+8%", CoreView.value("warStrength", 0.08));
        assertEquals("+12.5%", CoreView.value("trade", 0.125));
        assertEquals("+0.8", CoreView.value("legitimacy", 0.8));
        assertEquals("+12", CoreView.value("out.food", 12));
        assertEquals("+0.33", CoreView.value("influence", 1.0 / 3));
        assertEquals("-2", CoreView.value("stability", -2));
    }

    private static Nation player(final WorldState st)
    {
        final Nation n = new Nation();
        n.id = "p";
        n.name = "p";
        n.kind = NationKind.PLAYER;
        n.government = "monarchy";
        n.members.put("u1", FactionRank.SOVEREIGN);
        st.nations.put(n.id, n);
        for (final String id : List.of("cap", "town"))
        {
            final Settlement s = new Settlement();
            s.id = id;
            s.name = id;
            s.nation = n.id;
            s.dimension = "minecraft:overworld";
            s.colonyId = id.equals("cap") ? 7 : 8;
            s.state = SettlementState.REAL;
            s.playerOwned = true;
            st.settlements.put(s.id, s);
            n.settlements.add(s.id);
        }
        n.capital = "cap";
        return n;
    }
}
