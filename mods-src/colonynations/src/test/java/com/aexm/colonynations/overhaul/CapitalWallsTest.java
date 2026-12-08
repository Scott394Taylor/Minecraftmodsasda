package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.tier.CapitalWallRecord;
import com.aexm.colonynations.overhaul.tier.CapitalWalls;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.WorldSim;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Walls of AI capitals (docs/overhaul/design.md 3.4; spec 10 Phase 3 part 5a): 05's wall code around simulated capitals. */
public class CapitalWallsTest
{
    private static final Content CONTENT = TestContent.get();

    private static Nation faction(final WorldState st, final NationKind kind, final double funds)
    {
        final Nation n = new Nation();
        n.id = "f1";
        n.name = "f1";
        n.kind = kind;
        n.culture = "valeborn";
        n.government = "monarchy";
        st.nations.put(n.id, n);
        if (funds > 0)
        {
            Treasury.income(st, n, funds, 0, Category.ADMIN);
        }
        return n;
    }

    /** A Town of 60 people at {@code x}, 0 with radius 48, wood and stone for every level, and an empty purse. */
    private static Settlement town(final WorldState st, final Nation n, final String id, final int x)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = "minecraft:overworld";
        s.state = SettlementState.ABSTRACT;
        s.tier = SettlementTier.TOWN;
        s.population = 60;
        s.x = x;
        s.y = 70;
        s.z = 0;
        s.radius = 48;
        s.morale = 60;
        s.purse = 0;
        s.purseDay = 1_000_000;
        s.buildings.add(new BuildingRecord("townhall", 3));
        s.setStock(Resource.FOOD, 500);
        s.setStock(Resource.WOOD, 2000);
        s.setStock(Resource.STONE, 5000);
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    private static double treasury(final Nation n)
    {
        return n.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
    }

    /** Runs {@link CapitalWalls#day} until the wall reaches {@code level} or {@code max} days pass; returns the days run. */
    private static int until(final WorldState st, final Nation n, final Settlement s, final SiteTiers.Tier tier, final int level, final int max)
    {
        int d = 0;
        while (d < max)
        {
            d++;
            CapitalWalls.day(st, CONTENT, n, s, tier, d, d);
            final CapitalWallRecord r = st.overhaul.walls.get(s.id);
            if (r != null && r.level >= level)
            {
                break;
            }
        }
        return d;
    }

    @Test
    void onlyAiCapitalsOfTownSizeRaiseWalls()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 0);
        final Settlement s = town(st, n, "cwt_a", 0);
        assertEquals(3, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "faction capital: towers");
        assertEquals(2, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.PROVINCE_CAPITAL), "province capital: stone wall");
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.MINOR), "minor settlements: none (Public Works, Phase 4)");
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.OUTPOST), "outposts keep 05's wall");
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, null), "no tier (regions off, cell not generated)");
        s.tier = SettlementTier.VILLAGE;
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "below Town size");
        s.tier = SettlementTier.CITY;
        assertEquals(3, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL));
        st.outposts.put(s.id, new OutpostRecord());
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "an outpost record wins");
        st.outposts.clear();
        s.playerOwned = true;
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "a player's colony builds its own");
        s.playerOwned = false;
        n.kind = NationKind.PLAYER;
        assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "the player's faction builds its own");
        n.kind = NationKind.AI;
        n.minor = true;
        assertEquals(2, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.PROVINCE_CAPITAL), "a Free City on a province capital site");
        n.minor = false;
        try
        {
            CapitalWalls.enabled = false;
            assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "config capitalWalls off");
            CapitalWalls.enabled = true;
            SiteTiers.settings = new SiteTiers.Settings(false, true);
            assertEquals(0, CapitalWalls.maxLevel(st, CONTENT, s, SiteTiers.Tier.FACTION_CAPITAL), "tiers off");
        }
        finally
        {
            CapitalWalls.enabled = true;
            SiteTiers.settings = SiteTiers.Settings.defaults();
        }
    }

    @Test
    void thePlanRingsTheTownWithItsGateTowardsTheFactionCapital()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 0);
        final Settlement s = town(st, n, "cwt_a", 0);
        final WallPlan p = CapitalWalls.plan(s, CONTENT.outpostRules(), 0, 600);
        assertTrue(p.ok(), p.status);
        assertEquals(24, p.size, "inner 2 x ceil(48 / 5) = 20 cells, one cell of margin and the loop each side");
        assertEquals(5, p.cell);
        assertEquals(-60, p.originX);
        assertTrue(p.region >= 20 * 20, "the town's nominal square is inside: " + p.region);
        assertFalse(p.gates.isEmpty());
        assertEquals("capital", p.gateTarget);
        final WallPlan.Cell gate = p.loop.get(p.gates.get(0));
        assertTrue(p.blockZ(gate) > s.z, "the gate faces the capital to the south-east: " + p.blockX(gate) + ", " + p.blockZ(gate));
        assertTrue(p.loop.size() > CapitalWalls.REFERENCE_LOOP, "longer than 05's worked example: " + p.loop.size());
        final double scale = p.loop.size() / CapitalWalls.REFERENCE_LOOP;
        assertEquals(Math.round(10 * scale * 100) / 100.0, CapitalWalls.fee(CONTENT.outpostRules(), p, 1), 1e-9, "05's palisade fee x loop / 36");
        assertEquals("none", CapitalWalls.plan(s, CONTENT.outpostRules(), null, null).gateTarget);
        s.radius = 4;
        assertEquals(CapitalWalls.MIN_SIDE, CapitalWalls.plan(s, CONTENT.outpostRules(), null, null).size, "the smallest grid");
        s.radius = 400;
        assertEquals(CapitalWalls.MAX_SIDE, CapitalWalls.plan(s, CONTENT.outpostRules(), null, null).size, "the largest grid");
    }

    @Test
    void anAiCapitalPaysBuildsAndRatesItsWallDayByDay()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 1000);
        final Settlement s = town(st, n, "cwt_a", 0);
        assertEquals(0, CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.FACTION_CAPITAL, 1, 1), 1e-9, "nothing stands on day 1");
        final CapitalWallRecord r = st.overhaul.walls.get(s.id);
        assertNotNull(r, "planned when walls first apply");
        assertEquals("none", r.wall.gateTarget, "the faction capital itself has no capital to face");
        assertEquals(1, r.target);
        assertEquals(1, r.planned);
        final double fee1 = CapitalWalls.fee(CONTENT.outpostRules(), r.wall, 1);
        assertEquals(1000 - fee1, treasury(n), 1e-6, "the palisade's fee, paid from the treasury");
        assertEquals("valeborn", r.style, "the faction's 05 style, pinned while a level is raised");
        final long built = r.wall.loop.stream().filter(c -> c.built >= 1).count();
        assertEquals(4, built, "faction capital: 4 pieces a day");
        assertEquals(2000 - 4 * 6, s.stock(Resource.WOOD), 1e-9, "6 wood a palisade piece, from the town's stock");

        final int days = until(st, n, s, SiteTiers.Tier.FACTION_CAPITAL, 1, 200);
        assertEquals(1, WallBuild.level(r.wall));
        assertEquals((r.wall.loop.size() + 3) / 4, days + 1, "the loop at 4 pieces a day (day 1 above)");
        // 05's rating (outposts design 7.8): (W[1] = 4 + no towers + no guards) x (0.5 + 0.5 x 60 / 100) x readiness 1.
        assertEquals(3.2, r.defense, 1e-9);
        assertEquals(3.2, CapitalWalls.recorded(st, s), 1e-9);
        assertArrayEquals(new int[] {r.wall.loop.size(), r.wall.loop.size()}, CapitalWalls.pieces(r.wall, 1), "every loop piece is a palisade");
        assertArrayEquals(new int[] {r.wall.loop.size(), 0}, CapitalWalls.pieces(r.wall, 2));
        assertEquals(r.wall.towers.size(), CapitalWalls.pieces(r.wall, 3)[0], "level 3 raises the towers only");

        until(st, n, s, SiteTiers.Tier.FACTION_CAPITAL, 3, 400);
        assertEquals(3, WallBuild.level(r.wall), "a faction capital goes on to towers");
        assertEquals(r.wall.towers.size(), WallBuild.towersBuilt(r.wall));
        assertEquals((8 + 1.5 * r.wall.towers.size()) * 0.8, r.defense, 1e-6);
        final double left = treasury(n);
        CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.FACTION_CAPITAL, 999, 999);
        assertEquals(left, treasury(n), 1e-9, "nothing above level 3");
        assertEquals("valeborn", r.style, "the style stays pinned while the wall stands (05's D-O105)");
    }

    @Test
    void aProvinceCapitalStopsAtTheStoneWallAndKeepsAReserve()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 0);
        town(st, n, "cwt_cap", 0);
        final Settlement s = town(st, n, "cwt_b", 600);
        Treasury.income(st, n, 5, 0, Category.ADMIN);
        CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.PROVINCE_CAPITAL, 1, 1);
        final CapitalWallRecord r = st.overhaul.walls.get(s.id);
        assertEquals("capital", r.wall.gateTarget);
        assertEquals(0, r.target, "5 emeralds do not cover the palisade's fee");
        assertEquals(5, treasury(n), 1e-9);
        Treasury.income(st, n, 1000, 1, Category.ADMIN);
        until(st, n, s, SiteTiers.Tier.PROVINCE_CAPITAL, 2, 400);
        assertEquals(2, WallBuild.level(r.wall));
        final double left = treasury(n);
        for (int d = 0; d < 10; d++)
        {
            CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.PROVINCE_CAPITAL, 500 + d, 500 + d);
        }
        assertEquals(left, treasury(n), 1e-9, "a province capital raises no towers");
        assertEquals(2, r.level);
        assertEquals(8 * 0.8, r.defense, 1e-9);

        // 05's reserve: the stone wall waits for 2 x its fee on hand.
        final WorldState st2 = new WorldState();
        final Nation n2 = faction(st2, NationKind.AI, 0);
        town(st2, n2, "cwt_cap", 0);
        final Settlement s2 = town(st2, n2, "cwt_b", 600);
        final CapitalWallRecord r2 = new CapitalWallRecord();
        r2.wall = CapitalWalls.plan(s2, CONTENT.outpostRules(), 0, 0);
        for (final int i : WallBuild.todo(r2.wall, 1))
        {
            WallBuild.markBuilt(r2.wall, i, 1);
        }
        final double fee2 = CapitalWalls.fee(CONTENT.outpostRules(), r2.wall, 2);
        Treasury.income(st2, n2, 2 * fee2 - 0.5, 0, Category.ADMIN);
        assertFalse(CapitalWalls.decide(st2, CONTENT, n2, r2, 2, 1));
        Treasury.income(st2, n2, 0.5, 0, Category.ADMIN);
        assertTrue(CapitalWalls.decide(st2, CONTENT, n2, r2, 2, 1));
        assertEquals(fee2, treasury(n2), 1e-6);
    }

    @Test
    void aTownThatStopsBeingACapitalKeepsItsWallButRaisesNoMore()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 1000);
        final Settlement s = town(st, n, "cwt_a", 0);
        until(st, n, s, SiteTiers.Tier.FACTION_CAPITAL, 1, 200);
        final CapitalWallRecord r = st.overhaul.walls.get(s.id);
        final double rating = r.defense;
        final double left = treasury(n);
        assertEquals(rating, CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.MINOR, 300, 300), 1e-9, "the wall still stands");
        assertEquals(left, treasury(n), 1e-9, "no new level is paid for");
        assertEquals(1, r.level);
        s.tier = SettlementTier.VILLAGE;
        assertEquals(rating, CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.FACTION_CAPITAL, 301, 301), 1e-9, "nor below Town size");

        // One new plan a tick on the server: a second capital waits for a later day.
        final Settlement second = town(st, n, "cwt_d", 4000);
        try
        {
            CapitalWalls.planBudget = 0;
            assertEquals(0, CapitalWalls.day(st, CONTENT, n, second, SiteTiers.Tier.PROVINCE_CAPITAL, 303, 303), 1e-9);
            assertFalse(st.overhaul.walls.containsKey(second.id), "no plan without budget");
            CapitalWalls.planBudget = 1;
            CapitalWalls.day(st, CONTENT, n, second, SiteTiers.Tier.PROVINCE_CAPITAL, 304, 304);
            assertTrue(st.overhaul.walls.containsKey(second.id));
            assertEquals(0, CapitalWalls.planBudget, "the plan used the tick's budget");
        }
        finally
        {
            CapitalWalls.planBudget = -1;
        }

        // A settlement that never raised a wall gets nothing and no record.
        final Settlement other = town(st, n, "cwt_c", 2000);
        assertEquals(0, CapitalWalls.day(st, CONTENT, n, other, SiteTiers.Tier.MINOR, 302, 302), 1e-9);
        assertFalse(st.overhaul.walls.containsKey(other.id));
    }

    @Test
    void theSimulationAddsTheRatingToTheTownsDefence()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 1000);
        final Settlement s = town(st, n, "cwt_a", 0);
        s.lastSimDay = 0;
        try
        {
            SiteTiers.testTiers = Map.of(s.id, SiteTiers.Tier.FACTION_CAPITAL);
            st.day = 1;
            WorldSim.catchUp(st, CONTENT, s, 30);
            final CapitalWallRecord r = st.overhaul.walls.get(s.id);
            assertNotNull(r, "WorldSim plans the wall of an AI capital of Town size");
            assertEquals(1, r.target);
            final double before = s.defense;
            for (int i = 0; i < 40 && r.level < 1; i++)
            {
                // The town's own building uses wood too: keep enough for the wall (a test choice, as the soaks top up).
                s.setStock(Resource.WOOD, 300);
                st.day++;
                WorldSim.catchUp(st, CONTENT, s, 30);
            }
            assertEquals(1, r.level, "the palisade stands: " + r.wall.loop.stream().filter(c -> c.built >= 1).count() + " of "
                + r.wall.loop.size() + " built, wood " + s.stock(Resource.WOOD) + ", tier " + s.tier + ", day " + st.day);
            assertTrue(r.defense > 0);
            assertTrue(s.defense >= before + r.defense - 1e-6, "the rating is added: " + before + " before, " + s.defense + " after");
            final double left = treasury(n);
            final int target = r.target;
            SiteTiers.testTiers = Map.of();
            st.day++;
            WorldSim.catchUp(st, CONTENT, s, 30);
            assertTrue(r.defense > 0 && s.defense >= r.defense, "the rating stays when the tier goes");
            assertEquals(target, r.target, "nothing more is raised");
            assertEquals(left, treasury(n), 1e-9);
        }
        finally
        {
            SiteTiers.testTiers = null;
        }
    }

    /** Spec 10 section 3.1 (design 3.4): a lost faction capital passes preferably to a held province capital. */
    @Test
    void aLostCapitalPassesToAHeldProvinceCapitalFirst()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 0);
        final Nation enemy = new Nation();
        enemy.id = "f2";
        enemy.name = "f2";
        enemy.kind = NationKind.AI;
        st.nations.put(enemy.id, enemy);
        final Settlement a = town(st, n, "cwt_a", 0);
        a.tier = SettlementTier.CITY;
        final Settlement b = town(st, n, "cwt_b", 300);
        b.tier = SettlementTier.CITY;
        b.population = 90;
        final Settlement c = town(st, n, "cwt_c", 600);
        c.population = 20;
        try
        {
            assertSame(b, com.aexm.colonynations.faction.Factions.nextCapital(st, n, a), "no hook: 08's order (City first)");
            SiteTiers.testTiers = Map.of(c.id, SiteTiers.Tier.PROVINCE_CAPITAL, b.id, SiteTiers.Tier.MINOR);
            assertSame(b, com.aexm.colonynations.faction.Factions.nextCapital(st, n, a), "tiers known but no hook: unchanged");
            com.aexm.colonynations.faction.Factions.preferredCapital = SiteTiers::provinceCapital;
            assertSame(c, com.aexm.colonynations.faction.Factions.nextCapital(st, n, a), "the held province capital first");
            // An occupied province capital waits behind every free town (the Capitals thread's ask).
            final com.aexm.colonynations.war.War w = new com.aexm.colonynations.war.War();
            w.id = "w1";
            w.attacker = enemy.id;
            w.defender = n.id;
            w.startDay = 1;
            st.wars.add(w);
            w.occupied.add(c.id);
            assertSame(b, com.aexm.colonynations.faction.Factions.nextCapital(st, n, a), "occupied: the free City");
            w.occupied.clear();
            c.state = SettlementState.RUIN;
            assertSame(b, com.aexm.colonynations.faction.Factions.nextCapital(st, n, a), "no province capital held: 08's order");
        }
        finally
        {
            com.aexm.colonynations.faction.Factions.preferredCapital = null;
            SiteTiers.testTiers = null;
        }
    }

    @Test
    void theWallSurvivesASave()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, NationKind.AI, 1000);
        final Settlement s = town(st, n, "cwt_a", 0);
        for (int d = 1; d <= 5; d++)
        {
            CapitalWalls.day(st, CONTENT, n, s, SiteTiers.Tier.FACTION_CAPITAL, d, d);
        }
        final Gson gson = new Gson();
        final OverhaulRecord back = gson.fromJson(gson.toJson(st.overhaul), OverhaulRecord.class);
        back.repair();
        final CapitalWallRecord r = back.walls.get(s.id);
        assertNotNull(r);
        assertEquals(1, r.target);
        assertEquals(20, r.wall.loop.stream().filter(c -> c.built >= 1).count(), "5 days x 4 pieces");
        assertEquals("valeborn", r.style);
        final OverhaulRecord old = gson.fromJson("{\"version\":1,\"borders\":{},\"migrations\":{}}", OverhaulRecord.class);
        old.repair();
        assertTrue(old.walls.isEmpty(), "a save from before part 5 loads with no walls");
    }
}
