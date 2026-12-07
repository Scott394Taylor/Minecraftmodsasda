package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Outposts Phase 1b (docs/outposts/design.md 5.2, 5.3, 5.4, 6): the rules that hold a real outpost colony to its caps. */
class HutCapTest
{
    private static final String GOV = "monarchy";
    private static final int OWNER = 0;
    private static final int OFFICER = 1;
    private static final int FRIEND = 2;
    private static final int NEUTRAL = 3;

    @AfterEach
    void resetSettings()
    {
        Outposts.settings = Outposts.Settings.defaults();
    }

    private static Content content()
    {
        return TestContent.get();
    }

    private static Outposts.Hut hut(final String type)
    {
        return new Outposts.Hut(type, false);
    }

    @Test
    void theHubHelpersAndChildrenAreNeverUndone()
    {
        final Outposts.Settings set = Outposts.Settings.defaults();
        assertEquals(HutCap.Verdict.KEEP, HutCap.verdict(content(), GOV, hut("townhall"), 9, set));
        assertEquals(HutCap.Verdict.KEEP, HutCap.verdict(content(), GOV, hut("postbox"), 9, set));
        assertEquals(HutCap.Verdict.KEEP, HutCap.verdict(content(), GOV, hut("stash"), 9, set));
        assertEquals(HutCap.Verdict.KEEP, HutCap.verdict(content(), GOV, new Outposts.Hut("barrackstower", true), 9, set));
        assertEquals(HutCap.Verdict.KEEP, HutCap.verdict(content(), GOV, null, 9, set));
    }

    @Test
    void aHutOffTheListIsUndoneAndAFourthCountedHutIsUndone()
    {
        final Outposts.Settings set = Outposts.Settings.defaults();
        // Design 5.4: tavern and gatehouse never; a residence is not on the default list.
        assertEquals(HutCap.Verdict.NOT_ALLOWED, HutCap.verdict(content(), GOV, hut("tavern"), 1, set));
        assertEquals(HutCap.Verdict.NOT_ALLOWED, HutCap.verdict(content(), GOV, hut("gatehouse"), 1, set));
        assertEquals(HutCap.Verdict.NOT_ALLOWED, HutCap.verdict(content(), GOV, hut("residence"), 1, set));
        // Design 5.3: counted with the new one included; the third stays, the fourth goes.
        assertEquals(HutCap.Verdict.KEEP, HutCap.verdict(content(), GOV, hut("lumberjack"), 3, set));
        assertEquals(HutCap.Verdict.OVER_CAP, HutCap.verdict(content(), GOV, hut("lumberjack"), 4, set));
        assertEquals(HutCap.Verdict.OVER_CAP, HutCap.verdict(content(), GOV, hut("guardtower"), 4, set));
        // The cap comes from the config.
        final Outposts.Settings two = new Outposts.Settings(true, 2, 8, 2, 3, 30, 12, 1, 1);
        assertEquals(HutCap.Verdict.OVER_CAP, HutCap.verdict(content(), GOV, hut("builder"), 3, two));
        assertTrue(HutCap.full(2, two));
        assertFalse(HutCap.full(2, set));
        assertTrue(HutCap.full(3, set));
    }

    private static List<HutCap.RankState> ranks(final boolean owner, final boolean officer, final boolean friend, final boolean neutral)
    {
        return List.of(new HutCap.RankState(OWNER, owner), new HutCap.RankState(OFFICER, officer), new HutCap.RankState(FRIEND, friend),
            new HutCap.RankState(NEUTRAL, neutral));
    }

    @Test
    void atTheCapEveryRankThatMayPlaceHutsIsSwitchedOffAndRemembered()
    {
        // MineColonies' default: Officer has PLACE_HUTS and Owner inherits it (ground-truth section 2).
        final HutCap.Plan full = HutCap.permissions(true, true, ranks(true, true, false, false), List.of(), OFFICER);
        assertEquals(List.of(OWNER, OFFICER), full.switchOff());
        assertTrue(full.switchOn().isEmpty());
        assertEquals(List.of(OWNER, OFFICER), full.remembered());
        // The next count at the cap changes nothing and keeps the memory.
        final HutCap.Plan again = HutCap.permissions(true, true, ranks(false, false, false, false), full.remembered(), OFFICER);
        assertFalse(again.changes());
        assertEquals(List.of(OWNER, OFFICER), again.remembered());
        // Below the cap exactly those come back, and the memory is cleared.
        final HutCap.Plan below = HutCap.permissions(true, false, ranks(false, false, false, false), again.remembered(), OFFICER);
        assertEquals(List.of(OWNER, OFFICER), below.switchOn());
        assertTrue(below.switchOff().isEmpty());
        assertTrue(below.remembered().isEmpty());
        // Friend and Neutral never had it, so they never get it.
        assertFalse(below.switchOn().contains(FRIEND));
        assertFalse(below.switchOn().contains(NEUTRAL));
    }

    @Test
    void belowTheCapOfficerGetsPlaceHutsBackEvenWithoutAMemory()
    {
        // A record rebuilt from an older save has no memory; design 5.2 gives Officer, MineColonies' default, the right back.
        final HutCap.Plan plan = HutCap.permissions(true, false, ranks(false, false, false, false), List.of(), OFFICER);
        assertEquals(List.of(OFFICER), plan.switchOn());
        // Already on: nothing to do.
        assertFalse(HutCap.permissions(true, false, ranks(true, true, false, false), List.of(), OFFICER).changes());
    }

    @Test
    void withEnforcementOffOnlyWhatColonyNationsTookIsGivenBack()
    {
        final HutCap.Plan off = HutCap.permissions(false, true, ranks(false, false, false, false), List.of(OFFICER), OFFICER);
        assertEquals(List.of(OFFICER), off.switchOn(), "the uninstall path gives the right back even at the cap");
        assertTrue(off.switchOff().isEmpty());
        assertTrue(off.remembered().isEmpty());
        // Nothing remembered: nothing changes, not even Officer (an admin's own choice stays).
        assertFalse(HutCap.permissions(false, false, ranks(false, false, false, false), List.of(), OFFICER).changes());
    }

    @Test
    void peopleAboveTheCapAreTheExcess()
    {
        assertEquals(1, HutCap.excess(9, 8));
        assertEquals(0, HutCap.excess(8, 8));
        assertEquals(0, HutCap.excess(2, 8));
        assertEquals(2, HutCap.excess(3, 0), "a cap below 1 counts as 1");
    }

    @Test
    void theClaimSquareMustBeFreeForTheRealCentre()
    {
        // Design 3.1 rule 6, also where the Materializer picks an AI outpost's centre (Phase 1b): radius 4 by default.
        final Outposts.World oneClaim = new Outposts.World()
        {
            @Override
            public boolean claimed(final String dim, final int chunkX, final int chunkZ)
            {
                return chunkX == 10 && chunkZ == 0;
            }
        };
        assertFalse(Outposts.claimFree(oneClaim, "minecraft:overworld", 6, 0), "4 chunks away is inside the square");
        assertFalse(Outposts.claimFree(oneClaim, "minecraft:overworld", 14, -4), "the corner counts");
        assertTrue(Outposts.claimFree(oneClaim, "minecraft:overworld", 5, 0), "5 chunks away is outside it");
        assertTrue(Outposts.claimFree(oneClaim, "minecraft:overworld", 10, 5));
    }

    @Test
    void aRealOutpostShowsItsColonysCountAndSavesItsMemory()
    {
        final WorldState st = new WorldState();
        final Settlement s = new Settlement();
        s.id = "o1";
        s.name = "o1";
        s.nation = "f1";
        s.dimension = "minecraft:overworld";
        s.kind = Outposts.KIND;
        s.role = Outposts.ROLE;
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 1));
        s.buildings.add(new BuildingRecord("guardtower", 1));
        st.settlements.put(s.id, s);
        final OutpostRecord r = new OutpostRecord();
        r.parent = "s1";
        st.outposts.put(s.id, r);
        assertEquals(1, Outposts.huts(st, s), "simulated: the building list");
        r.realHuts = 3;
        assertEquals(1, Outposts.huts(st, s), "a count only matters once the outpost is real");
        s.state = SettlementState.REAL;
        assertEquals(3, Outposts.huts(st, s), "real: the colony's count, level-0 huts included");
        r.placeHutsOff = new ArrayList<>(List.of(OWNER, OFFICER));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), w -> { });
        final OutpostRecord b = back.outposts.get("o1");
        assertEquals(3, b.realHuts);
        assertEquals(List.of(OWNER, OFFICER), b.placeHutsOff);
        // An older record without the fields loads with the defaults.
        final OutpostRecord old = new OutpostRecord();
        old.placeHutsOff = null;
        old.realHuts = -7;
        old.repair();
        assertNotNull(old.placeHutsOff);
        assertTrue(old.placeHutsOff.isEmpty());
        assertEquals(-1, old.realHuts);
    }
}
