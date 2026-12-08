package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.geo.EmeraldPolitics;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 4b part 3: emeralds in AI choices (docs/economy/design.md 5.3, 20.13). */
class EmeraldPoliticsTest
{
    private Content content;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
    }

    @AfterEach
    void reset()
    {
        EmeraldPolitics.enabled = true;
        Goals.resetHooks();
    }

    private static Nation faction(final WorldState state, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.government = "monarchy";
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int x, final double richness)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = "minecraft:overworld";
        s.x = x;
        s.z = 0;
        s.population = 20;
        s.state = SettlementState.ABSTRACT;
        s.emeraldRichness = richness;
        s.buildings.add(new BuildingRecord("townhall", 2));
        state.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    /** Design 5.3's example: R_near 0.4 gives x1.2 on the Mineral Wealth goal's score, and only on it. */
    @Test
    void emeraldCountryNearbyRaisesMineralWealth()
    {
        assertEquals(1.2, EmeraldPolitics.mineralFactor(0.4), 1e-9);
        assertEquals(1.0, EmeraldPolitics.mineralFactor(0), 1e-9);
        assertEquals(1.5, EmeraldPolitics.mineralFactor(3), 1e-9, "R_near is a share, at most 1");

        final WorldState state = new WorldState();
        final Nation n = faction(state, "ai", NationKind.AI);
        n.government = "mining_free_town";
        final double before = score(Goals.scores(content, n, List.of("mountain")), EmeraldPolitics.MINERAL_WEALTH);
        final double other = score(Goals.scores(content, n, List.of("mountain")), "hegemony");
        MoneyLedger.record(state).near.put("ai", 0.4);
        Goals.goalHook = (f, goal) -> EmeraldPolitics.MINERAL_WEALTH.equals(goal) ? EmeraldPolitics.mineralFactor(EmeraldPolitics.near(state, f.id)) : 1.0;
        final List<Goals.Score> after = Goals.scores(content, n, List.of("mountain"));
        assertEquals(before * 1.2, score(after, EmeraldPolitics.MINERAL_WEALTH), 1e-9);
        assertEquals(other, score(after, "hegemony"), 1e-9, "other goals unchanged");
        assertTrue(after.stream().filter(s -> s.goal().equals(EmeraldPolitics.MINERAL_WEALTH)).findFirst().orElseThrow().factors().stream()
            .anyMatch(f -> f.kind().equals("emerald_country") && Math.abs(f.value() - 1.2) < 1e-9), "the factor is listed");

        EmeraldPolitics.enabled = false;
        assertEquals(before, score(Goals.scores(content, n, List.of("mountain")), EmeraldPolitics.MINERAL_WEALTH), 1e-9, "politics off");
    }

    private static double score(final List<Goals.Score> scores, final String goal)
    {
        return scores.stream().filter(s -> s.goal().equals(goal)).findFirst().orElseThrow().score();
    }

    /** R_near: the 4-chunk grid within the reach, the faction's own land left out, NaN until every point is known. */
    @Test
    void nearRichnessCountsOnlyLandTheFactionDoesNotHold()
    {
        final List<int[]> towns = List.of(new int[] {0, 0});
        final List<int[]> points = EmeraldPolitics.points(towns, 8, 4);
        // radius 8 on a 4-chunk grid: the centre, 4 at distance 4, 4 at distance 8, 4 diagonal (5.66); (4, 8) is 8.94 away
        assertEquals(13, points.size());
        final EmeraldPolitics.Held own = EmeraldPolitics.nearTowns(towns);
        // the 9 points within 4 chunks are the town's own square; of the 4 left, only (8, 0) is emerald country
        assertEquals(0.25, EmeraldPolitics.near(points, own, (x, z) -> x == 8 ? 1 : 0), 1e-9);
        assertTrue(Double.isNaN(EmeraldPolitics.near(points, own, (x, z) -> z == 8 ? -1 : 0)), "a point not sampled yet");
        assertEquals(0.0, EmeraldPolitics.near(points, (x, z) -> true, (x, z) -> -1), 1e-9, "holds it all: nothing to want");
        assertEquals(13, EmeraldPolitics.points(List.of(new int[] {0, 0}, new int[] {0, 0}), 8, 4).size(), "each point once");
        assertArrayEquals(new int[] {-8, 0}, points.get(0), "a fixed order");
    }

    /** A conquest of a rival's emerald country adds 2 to the war plan when the attacker holds none. */
    @Test
    void conquestOfEmeraldCountryAddsToTheWarPlan()
    {
        final WorldState state = new WorldState();
        final Nation a = faction(state, "a", NationKind.AI);
        final Nation d = faction(state, "d", NationKind.AI);
        town(state, a, "a1", 0, 0);
        town(state, d, "d1", 1600, 0.5);
        town(state, d, "d2", 1800, 0);
        assertEquals(2.0, EmeraldPolitics.contestedBonus(state, a, d, "border_settlement"), 1e-9);
        assertEquals(2.0, EmeraldPolitics.contestedBonus(state, a, d, "capture_capital"), 1e-9);
        assertEquals(0.0, EmeraldPolitics.contestedBonus(state, a, d, "tribute"), 1e-9, "only goals that take a settlement");
        assertEquals(0.0, EmeraldPolitics.contestedBonus(state, d, a, "border_settlement"), 1e-9, "the target holds none");
        final Wars.Plan p = Wars.plan(state, content, a, d, null, "border_settlement", 10);
        assertEquals(2.0, p.emerald(), 1e-9, "Wars.plan carries it");
        state.settlement("a1").emeraldRichness = 0.1;
        assertEquals(0.0, EmeraldPolitics.contestedBonus(state, a, d, "border_settlement"), 1e-9, "the attacker has its own");
        state.settlement("a1").emeraldRichness = -1;
        EmeraldPolitics.enabled = false;
        assertEquals(0.0, EmeraldPolitics.contestedBonus(state, a, d, "border_settlement"), 1e-9, "politics off");
    }

    /** Income below upkeep over 30 days: trade x1.25, raid x1.15, conquest x1.15, tribute asked; not before 30 days. */
    @Test
    void anEmeraldPoorFactionTradesRaidsAndConquersMore()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "ai", NationKind.AI);
        final Nation p = faction(state, "pl", NationKind.PLAYER);
        final Nation d = faction(state, "d", NationKind.AI);
        town(state, n, "n1", 0, 0);
        town(state, d, "d1", 1600, 0);
        final EconomyRecord rec = MoneyLedger.record(state);
        rec.baselineDay = 0;
        MoneyLedger.credit(state, Account.faction("ai"), 40, Category.ADMIN, -5, "start");
        for (int day = 1; day <= 30; day++)
        {
            MoneyLedger.credit(state, Account.faction("ai"), 1.0, Category.TAX, day, null);
            MoneyLedger.debit(state, Account.faction("ai"), 2.0, Category.WAGES, day, null);
        }
        assertArrayEquals(new double[] {30, 60}, EmeraldPolitics.incomeAndUpkeep(state, n, 30), 1e-9);
        assertTrue(EmeraldPolitics.poorToday(state, n, 30));
        assertFalse(EmeraldPolitics.poorToday(state, p, 30), "players are never emerald-poor");
        assertEquals(List.of("+ai"), EmeraldPolitics.dawn(state, 30));
        assertEquals(30L, rec.poor.get("ai"));

        assertEquals(1.25, EmeraldPolitics.actionFactor(state, "ai", "propose_trade"), 1e-9);
        assertEquals(1.15, EmeraldPolitics.actionFactor(state, "ai", "raid"), 1e-9);
        assertEquals(1.0, EmeraldPolitics.actionFactor(state, "ai", "found_settlement"), 1e-9);
        assertEquals(1.0, EmeraldPolitics.actionFactor(state, "d", "raid"), 1e-9, "a faction that is not poor");
        Goals.actionHook = (f, act) -> EmeraldPolitics.actionFactor(state, f.id, act);
        assertEquals(1.15, Goals.action(content, n, "raid"), 1e-9, "no goals: 1 x 1.15 through the hook");
        assertEquals(1.15, EmeraldPolitics.conquestFactor(state, n, "border_settlement"), 1e-9);
        assertEquals(1.0, EmeraldPolitics.conquestFactor(state, n, "tribute"), 1e-9);
        final double v = content.warGoals.get("border_settlement").value;
        assertEquals(v * 1.15, Wars.plan(state, content, n, d, null, "border_settlement", 30).value(), 1e-9);
        assertTrue(EmeraldPolitics.asksTribute(state, "ai", "ai"), "the poor faction is the stronger: it asks");
        assertFalse(EmeraldPolitics.asksTribute(state, "ai", "d"), "it never offers to pay");

        rec.baselineDay = 5;
        assertNull(EmeraldPolitics.incomeAndUpkeep(state, n, 30), "the books cover fewer than 30 days");
        rec.baselineDay = 0;
        EmeraldPolitics.enabled = false;
        assertEquals(List.of("-ai"), EmeraldPolitics.dawn(state, 31));
        assertFalse(EmeraldPolitics.poor(state, "ai"));
    }
}
