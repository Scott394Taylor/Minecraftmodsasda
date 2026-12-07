package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Capitals Phase 5 part 2 (docs/capitals/design.md 7.1, 7.5, 15.14): the 15 core huts' names and jobs against the data,
 * the job slots, and a player's placement, binding, levels, fees and removal (GameTest 7's rule: the fourth is refused).
 */
class CoreHutsTest
{
    private static final Content C = TestContent.get();
    private static final String DIM = "minecraft:overworld";
    /** MineColonies 1.1.1420 {@code api/entity/citizen/Skill.java}. */
    private static final Set<String> SKILLS = Set.of("Athletics", "Dexterity", "Strength", "Agility", "Stamina", "Mana", "Adaptability", "Focus",
        "Creativity", "Knowledge", "Intelligence");

    @AfterEach
    void reset()
    {
        CoreBuildings.settings = CoreBuildings.Settings.defaults();
    }

    @Test
    void namesAndJobsMatchTheData()
    {
        assertEquals(15, CoreHuts.TYPES.size());
        assertEquals(C.coreBuildings.keySet(), new HashSet<>(CoreHuts.TYPES));
        final Set<String> blocks = new HashSet<>();
        final Set<String> jobIds = new HashSet<>();
        for (final String core : CoreHuts.TYPES)
        {
            final CoreBuildingDef def = C.coreBuildings.get(core);
            assertEquals(def.jobs, CoreHuts.JOBS.get(core), core);
            assertEquals(core, CoreHuts.ofType(CoreHuts.type(core)));
            assertTrue(blocks.add(CoreHuts.block(core)), core);
            assertTrue(CoreHuts.block(core).matches("blockhut[a-z]+"), core);
            // never a capital hut's block (blockhuttreasury vs blockhuttreasurymint)
            for (final String hut : CapitalHuts.HUTS)
            {
                assertTrue(!CapitalHuts.block(hut).equals(CoreHuts.block(core)), core);
            }
        }
        assertNull(CoreHuts.ofType("cn_palace"));
        assertNull(CoreHuts.ofType("cn_temple"));
        for (final String[] tj : CoreHuts.ownJobs())
        {
            assertTrue(jobIds.add(CoreHuts.jobId(tj[1])), tj[1]);
            assertTrue(CoreHuts.jobId(tj[1]).matches("core_[a-z_]+"), tj[1]);
            assertEquals(tj[0], CoreHuts.ofJob(CoreHuts.jobId(tj[1]))[0]);
            assertTrue(SKILLS.containsAll(CoreHuts.skills(tj[1])), tj[1]);
            assertNotNull(CoreHuts.model(tj[1]));
        }
        // the Great Temple's clergy are the Religion module's job
        assertTrue(CoreHuts.ownJobs().stream().noneMatch(tj -> tj[1].equals("clergy")));
        assertEquals(19, CoreHuts.ownJobs().size());
    }

    @Test
    void jobSlotsShareTheFrame()
    {
        // W(L) = 1, 1, 2, 2, 3 (design 7.3); two jobs: the first takes the odd one
        final int[][] harbor = {{0, 0}, {1, 0}, {1, 0}, {1, 1}, {1, 1}, {2, 1}};
        for (int l = 0; l <= 5; l++)
        {
            assertEquals(harbor[l][0], CoreHuts.workers("merchant_harbor", 0, l), "L" + l);
            assertEquals(harbor[l][1], CoreHuts.workers("merchant_harbor", 1, l), "L" + l);
            assertEquals(CoreHuts.slots(l), CoreHuts.workers("grand_market", 0, l), "L" + l);
            assertEquals(C.coreBuildings.get("grand_market").workers(l), CoreHuts.slots(l), "L" + l);
        }
        assertEquals(0, CoreHuts.workers("merchant_harbor", 2, 5));
    }

    private static Nation player(final WorldState st, final String government)
    {
        final Nation n = new Nation();
        n.id = "p";
        n.name = "p";
        n.kind = NationKind.PLAYER;
        n.government = government;
        n.members.put("u1", FactionRank.SOVEREIGN);
        st.nations.put(n.id, n);
        final Settlement s = new Settlement();
        s.id = "cap";
        s.name = "cap";
        s.nation = n.id;
        s.dimension = DIM;
        s.colonyId = 7;
        s.state = SettlementState.REAL;
        s.playerOwned = true;
        st.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        final Settlement t = new Settlement();
        t.id = "town";
        t.name = "town";
        t.nation = n.id;
        t.dimension = DIM;
        t.colonyId = 8;
        t.state = SettlementState.REAL;
        t.playerOwned = true;
        st.settlements.put(t.id, t);
        n.settlements.add(t.id);
        return n;
    }

    private static CoreBuildings.Check place(final WorldState st, final String core, final long day)
    {
        return CoreHuts.place(st, C, DIM, 7, "u1", core, day, Set.of());
    }

    @Test
    void aFourthCoreBuildingIsRefusedAndRemovalShutsTheSlot()
    {
        final WorldState st = new WorldState();
        final Nation n = player(st, "monarchy");
        // monarchy unlocks grand_market, treasury_mint, craft_quarter, garrison, great_temple, monastery_school (design 7.2)
        assertEquals(CoreBuildings.Check.OK, place(st, "grand_market", 0));
        assertEquals(CoreBuildings.Check.NOT_CAPITAL, CoreHuts.place(st, C, DIM, 8, "u1", "grand_market", 0, Set.of()));
        assertEquals(CoreBuildings.Check.NOT_CAPITAL, CoreHuts.place(st, C, DIM, 7, "stranger", "grand_market", 0, Set.of()));
        assertEquals(CoreBuildings.Check.LOCKED, place(st, "merchant_harbor", 0));
        final long[] pos = {101L, 102L, 103L};
        final String[] built = {"grand_market", "treasury_mint", "garrison"};
        for (int i = 0; i < 3; i++)
        {
            final CapitalRecord.Core c = CoreHuts.bind(st, DIM, 7, built[i], pos[i], 0, 0);
            assertNotNull(c, built[i]);
            assertEquals(i, c.slot);
            assertEquals(0, c.level);
        }
        final CapitalRecord rec = st.capitals.get(n.id);
        assertEquals(CoreBuildings.Check.BUILT, place(st, "grand_market", 1));
        // GameTest 7's rule: the fourth core building is refused
        assertEquals(CoreBuildings.Check.NO_SLOT, place(st, "great_temple", 1));
        assertEquals(CoreBuildings.Check.NO_SLOT, CoreHuts.admit(st, C, DIM, 7, "great_temple", 1, Set.of()));

        // levels reached cost fee(L) = f x L as dues: grand market f 15, levels 1 and 2 -> 15 + 30
        final CapitalRecord.Core market = CoreHuts.at(rec, "cap", "grand_market", 101L);
        assertEquals(45, CoreHuts.sync(st, C, n, rec, market, 2, 1, 3, true), 1e-9);
        assertEquals(2, market.level);
        assertEquals(1, market.workers);
        assertEquals(45, Dues.total(st, n.id), 1e-9);
        assertEquals(0, CoreHuts.sync(st, C, n, rec, market, 2, 2, 4, true), 1e-9);
        assertEquals(2, market.workers);

        // a hut removed before level 1 frees its slot at once, for nothing (D-C65)
        final CapitalRecord.Core mint = CoreHuts.at(rec, "cap", "treasury_mint", 102L);
        assertEquals(0, CoreHuts.removed(st, n, rec, mint, 5, true), 1e-9);
        assertEquals(CoreBuildings.Check.OK, place(st, "great_temple", 5));
        assertNotNull(CoreHuts.bind(st, DIM, 7, "great_temple", 104L, 0, 5));

        // a built one: cooldown (20 days) and the replacement cost (30) as a due (design 7.5)
        assertEquals(30, CoreHuts.removed(st, n, rec, market, 10, true), 1e-9);
        assertEquals(75, Dues.total(st, n.id), 1e-9);
        assertNull(CoreHuts.at(rec, "cap", "grand_market", 101L));
        assertEquals(CoreBuildings.Check.COOLDOWN, place(st, "monastery_school", 29));
        assertEquals(CoreBuildings.Check.OK, place(st, "monastery_school", 30));
        final CapitalRecord.Core school = CoreHuts.bind(st, DIM, 7, "monastery_school", 105L, 1, 30);
        assertEquals(0, school.slot);

        // no dues with the economy module off
        assertEquals(0, CoreHuts.sync(st, C, n, rec, school, 3, 1, 31, false), 1e-9);
        assertEquals(75, Dues.total(st, n.id), 1e-9);
    }

    @Test
    void standingNeedsTheCapitalAndTheUnlock()
    {
        final WorldState st = new WorldState();
        final Nation n = player(st, "monarchy");
        assertEquals(CoreBuildings.Check.OK, CoreHuts.standing(st, C, DIM, 7, "garrison"));
        assertEquals(CoreBuildings.Check.NOT_CAPITAL, CoreHuts.standing(st, C, DIM, 8, "garrison"));
        n.government = "polis";
        // polis does not unlock the Garrison Fortress (design 7.2)
        assertEquals(CoreBuildings.Check.LOCKED, CoreHuts.standing(st, C, DIM, 7, "garrison"));
        CoreBuildings.settings = new CoreBuildings.Settings(false, 3, 0, 30, 20, 10);
        assertEquals(CoreBuildings.Check.DISABLED, CoreHuts.standing(st, C, DIM, 7, "grand_market"));
        assertEquals(CoreBuildings.Check.DISABLED, place(st, "grand_market", 0));
        assertTrue(List.of(CoreBuildings.Check.values()).contains(CoreBuildings.Check.DISABLED));
    }
}
