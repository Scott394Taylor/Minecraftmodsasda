package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.geo.EmeraldCountry;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 4b part 1: emerald country, richness and mining (docs/economy/design.md 5.1, 5.2, 20.11). */
class EmeraldCountryTest
{
    private Content content;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        Valuation.setCurrent(Valuation.of(content));
        PriceFormula.setCurrent(content.priceRules);
        EmeraldCountry.setBiomes(Set.of("minecraft:windswept_hills", "minecraft:meadow"));
    }

    @AfterEach
    void reset()
    {
        EmeraldCountry.reset();
        EconomySettings.reset();
        Valuation.setCurrent(Valuation.BUILT_IN);
        PriceFormula.setCurrent(null);
    }

    private static Nation faction(final WorldState state, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.government = "jarldom";
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final double richness, final int... mines)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.population = 20;
        s.state = SettlementState.ABSTRACT;
        s.purse = 10;
        s.purseDay = 5; // no legacy refill pending on the test's dawn (day 5)
        s.emeraldRichness = richness;
        for (final int level : mines)
        {
            s.buildings.add(new BuildingRecord(EmeraldCountry.MINER, level));
        }
        s.buildings.add(new BuildingRecord("townhall", 2));
        state.settlements.put(id, s);
        n.settlements.add(id);
        return s;
    }

    /** Design 5.2's worked example: R 0.75, a level 3 and a level 1 mine, e 0.10: 0.30 emeralds a day. */
    @Test
    void theWorkedExampleMinesThreeTenthsOfAnEmeraldADay()
    {
        final PriceRulesDef rules = PriceFormula.rules(content, null);
        assertEquals(0.10, rules.emeraldsPerMineLevel, 1e-9, "price_rules default emeraldsPerMineLevel");
        assertEquals(0.30, EmeraldCountry.mined(rules, 0.75, 4), 1e-9);
        assertEquals(0.0, EmeraldCountry.mined(rules, 0.0, 4), 1e-9, "no emerald country, nothing mined");
        assertEquals(0.0, EmeraldCountry.mined(rules, 0.75, 0), 1e-9, "no mine, nothing mined");
    }

    /** Richness is the share of the 81 chunks around the town whose biome is emerald country. */
    @Test
    void richnessIsTheShareOfEmeraldChunks()
    {
        // Chunks with x >= 2 are windswept hills, the rest plains: 3 of 9 columns (x 2, 3, 4) of the 9 x 9 square.
        final EmeraldCountry.BiomeAt at = (cx, cz) -> cx >= 2 ? "minecraft:windswept_hills" : "minecraft:plains";
        assertEquals(0.333, EmeraldCountry.richness(at, 0, 0, EmeraldCountry.RADIUS), 1e-9);
        assertEquals(1.0, EmeraldCountry.richness((cx, cz) -> "minecraft:meadow", 0, 0, EmeraldCountry.RADIUS), 1e-9);
        assertEquals(0.0, EmeraldCountry.richness((cx, cz) -> null, 0, 0, EmeraldCountry.RADIUS), 1e-9, "an unknown biome is not emerald");
    }

    /** At dawn an AI town in emerald country mines into its purse, booked as created money; others mine nothing. */
    @Test
    void aiTownsInEmeraldCountryMineIntoTheirPurses()
    {
        final WorldState state = new WorldState();
        final Nation ai = faction(state, "f1", NationKind.AI);
        final Nation player = faction(state, "p1", NationKind.PLAYER);
        final Settlement rich = town(state, ai, "s_rich", 0.75, 3, 1);
        final Settlement poor = town(state, ai, "s_poor", 0.0, 3);
        final Settlement unsampled = town(state, ai, "s_new", -1, 2);
        final Settlement theirs = town(state, player, "s_player", 1.0, 3);
        theirs.playerOwned = true;
        MoneyLedger.record(state);
        final double drift = MoneySupply.drift(state);

        final List<EmeraldCountry.Mined> mined = EmeraldCountry.dawn(state, content, 5);

        assertEquals(1, mined.size());
        assertEquals("s_rich", mined.get(0).settlement());
        assertEquals(0.30, mined.get(0).amount(), 1e-9);
        assertEquals(10.30, rich.purse, 1e-9);
        assertEquals(10.0, poor.purse, 1e-9);
        assertEquals(10.0, unsampled.purse, 1e-9);
        assertEquals(10.0, theirs.purse, 1e-9, "a player's town mines real ore, not simulated emeralds");
        assertEquals(drift, MoneySupply.drift(state), 1e-9, "mined emeralds are booked as created");

        EmeraldCountry.mining = false;
        assertTrue(EmeraldCountry.dawn(state, content, 6).isEmpty(), "economy.geography.mining off");
    }

    /** A different emerald set (a pack change) makes every town sample again; the same set changes nothing. */
    @Test
    void aChangedBiomeSetResamplesEveryTown()
    {
        final WorldState state = new WorldState();
        final Nation ai = faction(state, "f1", NationKind.AI);
        final Settlement a = town(state, ai, "s_a", 0.5, 1);
        final Settlement b = town(state, ai, "s_b", -1, 1);

        assertEquals(1, EmeraldCountry.applySet(state, Set.of("minecraft:meadow")), "first read: the sampled town samples again");
        assertEquals(-1, a.emeraldRichness, 1e-9);
        a.emeraldRichness = 0.4;
        assertEquals(0, EmeraldCountry.applySet(state, Set.of("minecraft:meadow")), "same set: nothing to sample");
        assertEquals(0.4, a.emeraldRichness, 1e-9);
        assertEquals(1, EmeraldCountry.applySet(state, Set.of("minecraft:meadow", "terralith:alpine_grove")));
        assertEquals(-1, b.emeraldRichness, 1e-9);
        assertTrue(EmeraldCountry.scanned());
        EmeraldCountry.reset();
        assertFalse(EmeraldCountry.scanned());
    }
}
