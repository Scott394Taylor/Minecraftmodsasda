package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.HutCap;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
import com.aexm.colonynations.overhaul.tier.SiteTiers.Tier;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.BuildPlanner;
import com.aexm.colonynations.sim.Economy;
import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Site tiers and their hut caps (spec 10 Phase 3 part 1; docs/overhaul/design.md 3.1 and 3.3): the tier from where a
 * settlement stands, the caps from {@code settlement_tiers/}, the AI planner's cap and the permission rule for players'
 * settlements.
 */
class SiteTiersTest
{
    private static final String DIM = "minecraft:overworld";

    private static Content content()
    {
        return TestContent.get();
    }

    /**
     * RegionRulesTest's strip (chunks 0..7 region A, 8..15 B, 16..31 C, 32..39 D, 40..47 open sea), with provinces: P1 = A
     * and B with its capital site in B, P2 = C and D with its capital site in C.
     */
    static RegionStore store()
    {
        final RegionStore s = new RegionStore(2, 16);
        final int[] ab = new int[64];
        final int[] c = new int[64];
        final int[] d = new int[64];
        for (int i = 0; i < 64; i++)
        {
            ab[i] = (i % 8) < 4 ? 0 : 1;
            d[i] = (i % 8) < 4 ? 0 : -1;
        }
        s.apply(new CellResult(0, 0, ab, List.of(part("rA", "p1", 3), part("rB", "p1", 12)),
            List.of(new CellResult.ProvincePart("p1", "P1", List.of("rA", "rB"), "rB", false))), i -> "temperate");
        s.apply(new CellResult(1, 0, c, List.of(part("rC", "p2", 24)),
            List.of(new CellResult.ProvincePart("p2", "P2", List.of("rC", "rD"), "rC", false))), i -> "temperate");
        s.apply(new CellResult(2, 0, d, List.of(part("rD", "p2", 35)), List.of()), i -> "temperate");
        return s;
    }

    private static CellResult.RegionPart part(final String id, final String province, final int siteX)
    {
        return new CellResult.RegionPart(id, id, province, false, siteX, 4, 0.7, 1L, 0, 32, new double[6]);
    }

    private static Nation faction(final WorldState st, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = content().cultures.keySet().iterator().next();
        n.government = "monarchy";
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int chunkX, final long day)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n == null ? null : n.id;
        s.dimension = DIM;
        s.x = chunkX * 16 + 8;
        s.z = 72;
        s.foundedDay = day;
        s.state = SettlementState.ABSTRACT;
        s.tier = SettlementTier.VILLAGE;
        s.buildings.add(new BuildingRecord("townhall", 2));
        st.settlements.put(id, s);
        if (n != null)
        {
            n.settlements.add(id);
            if (n.capital == null)
            {
                n.capital = id;
            }
        }
        return s;
    }

    @AfterEach
    void reset()
    {
        RegionRules.stores = null;
        SiteTiers.settings = SiteTiers.Settings.defaults();
    }

    @Test
    void theTierComesFromWhereTheSettlementStands()
    {
        final RegionStore store = store();
        final WorldState st = new WorldState();
        final Nation f = faction(st, "f1", NationKind.AI);
        final Settlement capital = town(st, f, "t_cap", 2, 1);          // region A: the faction's capital
        final Settlement provincial = town(st, f, "t_prov", 10, 2);     // region B: P1's capital region, its holder
        final Settlement second = town(st, f, "t_late", 13, 5);         // region B too, founded later: not the holder
        final Settlement minor = town(st, f, "t_minor", 35, 3);         // region D: an ordinary region
        final Settlement outpost = town(st, f, "t_out", 24, 4);         // region C: an outpost (05)
        outpost.kind = Outposts.KIND;
        assertEquals(Tier.FACTION_CAPITAL, SiteTiers.of(st, capital, store));
        assertEquals(Tier.PROVINCE_CAPITAL, SiteTiers.of(st, provincial, store));
        assertEquals(Tier.MINOR, SiteTiers.of(st, second, store));
        assertEquals(Tier.MINOR, SiteTiers.of(st, minor, store));
        assertEquals(Tier.OUTPOST, SiteTiers.of(st, outpost, store), "an outpost stays an outpost, even in a province capital region");
        // The capital stays the faction capital wherever it stands (spec 3.1: no upgrade between site tiers, the site decides).
        f.capital = "t_minor";
        assertEquals(Tier.FACTION_CAPITAL, SiteTiers.of(st, minor, store));
        assertEquals(Tier.MINOR, SiteTiers.of(st, capital, store));
        // No tier: no faction, a ruin, open sea, no store (regions off).
        final Settlement free = town(st, null, "t_free", 3, 0);
        assertNull(SiteTiers.of(st, free, store));
        final Settlement sea = town(st, f, "t_sea", 44, 6);
        assertNull(SiteTiers.of(st, sea, store));
        minor.state = SettlementState.RUIN;
        assertNull(SiteTiers.of(st, minor, store));
        assertNull(SiteTiers.of(st, capital, null));
    }

    @Test
    void theCapsComeFromTheDataAndReachThePlayerOnlyWhenAsked()
    {
        final RegionStore store = store();
        final WorldState st = new WorldState();
        final Nation ai = faction(st, "f_ai", NationKind.AI);
        final Settlement aiCap = town(st, ai, "t_aicap", 2, 1);
        final Settlement aiMinor = town(st, ai, "t_aimin", 35, 2);
        final Settlement aiProv = town(st, ai, "t_aiprov", 10, 0);     // region B (P1's capital region), founded first: its holder
        final Nation player = faction(st, "f_pl", NationKind.PLAYER);
        final Settlement plCap = town(st, player, "t_plcap", 26, 1);    // region C, P2's capital region, but the faction's capital first
        final Settlement plMinor = town(st, player, "t_plmin", 13, 9);  // region B, founded later: not its holder, a minor settlement
        assertEquals(15, content().settlementTiers.get("minor").hutCap, "spec 10 section 3.1: minor settlements, 15 huts");
        assertEquals(-1, content().settlementTiers.get("faction_capital").hutCap);
        assertEquals(-1, content().settlementTiers.get("province_capital").hutCap);
        assertEquals(-1, content().settlementTiers.get("outpost").hutCap, "outposts keep 05's own cap");
        final SiteTiers.Settings on = SiteTiers.Settings.defaults();
        assertEquals(-1, SiteTiers.cap(content(), st, aiCap, SiteTiers.of(st, aiCap, store), on));
        assertEquals(Tier.PROVINCE_CAPITAL, SiteTiers.of(st, aiProv, store));
        assertEquals(-1, SiteTiers.cap(content(), st, aiProv, Tier.PROVINCE_CAPITAL, on));
        assertEquals(Tier.MINOR, SiteTiers.of(st, plMinor, store));
        assertEquals(15, SiteTiers.cap(content(), st, aiMinor, SiteTiers.of(st, aiMinor, store), on));
        assertEquals(-1, SiteTiers.cap(content(), st, plCap, SiteTiers.of(st, plCap, store), on), "Scott's capital never has a cap");
        assertEquals(15, SiteTiers.cap(content(), st, plMinor, SiteTiers.of(st, plMinor, store), on), "playerSettlementCaps on: his later settlements");
        final SiteTiers.Settings noPlayer = new SiteTiers.Settings(true, false);
        assertEquals(-1, SiteTiers.cap(content(), st, plMinor, SiteTiers.of(st, plMinor, store), noPlayer));
        assertEquals(15, SiteTiers.cap(content(), st, aiMinor, SiteTiers.of(st, aiMinor, store), noPlayer), "AI factions stay capped");
        final SiteTiers.Settings off = new SiteTiers.Settings(false, true);
        assertEquals(-1, SiteTiers.cap(content(), st, aiMinor, SiteTiers.of(st, aiMinor, store), off));
        // capNow reads the server's stores: none in pure tests, so no cap; once set, the store's tier.
        assertEquals(-1, SiteTiers.capNow(content(), st, aiMinor));
        RegionRules.stores = dim -> DIM.equals(dim) ? store : null;
        assertEquals(15, SiteTiers.capNow(content(), st, aiMinor));
        assertEquals(Tier.MINOR, SiteTiers.tierNow(st, aiMinor));
        SiteTiers.settings = off;
        assertEquals(-1, SiteTiers.capNow(content(), st, aiMinor));
    }

    @Test
    void aSettlementAtItsCapTakesNoNewHutButKeepsTheOnesItHas()
    {
        assertFalse(SiteTiers.full(14, 15));
        assertTrue(SiteTiers.full(15, 15));
        assertTrue(SiteTiers.full(17, 15));
        assertFalse(SiteTiers.full(100, -1));
        assertFalse(SiteTiers.overCap(15, 15), "the fifteenth hut stays");
        assertTrue(SiteTiers.overCap(16, 15), "the sixteenth is taken down");
        assertFalse(SiteTiers.overCap(100, -1));
        // Permissions (design 3.3): Outposts' rule with no Officer to switch on, so a player's colony keeps its own settings.
        final List<HutCap.RankState> atCap = List.of(new HutCap.RankState(0, true), new HutCap.RankState(1, true), new HutCap.RankState(2, false));
        final HutCap.Plan full = HutCap.permissions(true, SiteTiers.full(15, 15), atCap, List.of(), -1);
        assertEquals(List.of(0, 1), full.switchOff());
        assertEquals(List.of(0, 1), full.remembered());
        final List<HutCap.RankState> after = List.of(new HutCap.RankState(0, false), new HutCap.RankState(1, false), new HutCap.RankState(2, false));
        final HutCap.Plan below = HutCap.permissions(true, SiteTiers.full(14, 15), after, full.remembered(), -1);
        assertEquals(List.of(0, 1), below.switchOn(), "exactly the ranks taken come back; rank 2 never had it");
        assertTrue(below.remembered().isEmpty());
        final HutCap.Plan lifted = HutCap.permissions(false, SiteTiers.full(20, -1), after, full.remembered(), -1);
        assertEquals(List.of(0, 1), lifted.switchOn(), "the cap gone (tiers off, a capital now): every rank taken comes back");
    }

    @Test
    void theAiPlannerStopsAtTheCapAndAnOrdinaryTownGrowsPastIt()
    {
        final WorldState st = new WorldState();
        final Nation f = faction(st, "f1", NationKind.AI);
        town(st, f, "t_cap", 2, 1);
        final Settlement capped = grown(town(st, f, "t_minor", 35, 3));
        final Settlement free = grown(town(st, f, "t_free", 36, 3));
        final int start = Outposts.countedHuts(capped);
        assertEquals(14, start);
        final BuildPlanner withCap = new BuildPlanner(content(), List.of()).government(f.government).siteCap(15);
        final BuildPlanner without = new BuildPlanner(content(), List.of()).government(f.government);
        int most = 0;
        for (int day = 0; day < 400; day++)
        {
            feed(capped);
            feed(free);
            Economy.simulateDay(capped, content(), null, withCap, 20);
            Economy.simulateDay(free, content(), null, without, 20);
            assertTrue(Outposts.countedHuts(capped) <= 15, "day " + day + ": " + Outposts.countedHuts(capped));
            most = Math.max(most, Outposts.countedHuts(free));
        }
        assertEquals(15, Outposts.countedHuts(capped), "it fills its fifteenth place");
        assertTrue(most > 15, "the same town without a cap builds past 15 counted huts: " + most);
        // A town already over the cap keeps every hut and plans no new one (Rule 6).
        final int over = Outposts.countedHuts(free);
        final BuildPlanner.Choice next = new BuildPlanner(content(), List.of()).government(f.government).siteCap(15).choose(free);
        assertTrue(next == null || !Outposts.counts(next.type(), false) || free.count(next.type()) > 0 && next.targetLevel() > 1,
            "no new counted hut over the cap: " + next);
        assertEquals(over, Outposts.countedHuts(free));
        // An outpost keeps 05's cap: the site cap is not applied to it.
        assertEquals(-1, SiteTiers.cap(content(), st, capped, Tier.OUTPOST, SiteTiers.Settings.defaults()));
    }

    /** A CITY with 14 counted huts of level 1 (and its Town Hall), plenty of people. */
    private static Settlement grown(final Settlement s)
    {
        s.tier = SettlementTier.CITY;
        s.population = 120;
        s.buildings.clear();
        s.buildings.add(new BuildingRecord("townhall", 5));
        for (final String type : List.of("farmer", "lumberjack", "miner", "fisherman", "cook", "baker", "builder", "warehouse",
            "residence", "guardtower", "barracks", "stonemason", "sawmill", "blacksmith"))
        {
            s.buildings.add(new BuildingRecord(type, 1));
        }
        return s;
    }

    private static void feed(final Settlement s)
    {
        for (final Resource r : Resource.values())
        {
            s.setStock(r, 400);
        }
        s.morale = 90;
        s.population = Math.max(s.population, 120);
    }

    @Test
    void rememberedRanksSurviveASaveAndBadEntriesAreDropped()
    {
        final OverhaulRecord r = new OverhaulRecord();
        r.placeHutsOff.put("t_a", new java.util.ArrayList<>(List.of(0, 3)));
        r.placeHutsOff.put("t_empty", new java.util.ArrayList<>());
        final Gson gson = new Gson();
        final OverhaulRecord back = gson.fromJson(gson.toJson(r), OverhaulRecord.class);
        back.repair();
        assertEquals(List.of(0, 3), back.placeHutsOff.get("t_a"));
        assertFalse(back.placeHutsOff.containsKey("t_empty"));
        final OverhaulRecord old = gson.fromJson("{\"version\":1,\"borders\":{},\"migrations\":{}}", OverhaulRecord.class);
        old.repair();
        assertTrue(old.placeHutsOff.isEmpty(), "a save from before Phase 3 loads with nothing remembered");
    }
}
