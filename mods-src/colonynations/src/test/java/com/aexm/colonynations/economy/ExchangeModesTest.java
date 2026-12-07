package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 2a: exchange modes and the reform transition (docs/economy/design.md 7.1, 7.4). */
class ExchangeModesTest
{
    private static final double EPS = 1e-6;

    @AfterEach
    void reset()
    {
        EconomySettings.reset();
    }

    private static Nation faction(final WorldState state, final String id, final String gov)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.government = gov;
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    @Test
    void everyGovernmentHasItsMode()
    {
        final Content content = TestContent.get();
        assertEquals(content.governments.keySet(), content.exchangeModes.keySet());
        assertEquals(ExchangeModeDef.REDISTRIBUTION, ExchangeModes.of(content, "sapa_empire").mode);
        assertFalse(ExchangeModes.of(content, "sapa_empire").internalMarket(), "the Sapa Empire runs no internal market");
        assertFalse(ExchangeModes.of(content, "sapa_empire").foreignCitizenTrade, "state to state only");
        assertTrue(ExchangeModes.of(content, "pharaonic_throne").internalMarket(), "rations with local barter of surplus");
        assertTrue(ExchangeModes.of(content, "pharaonic_throne").localBarter);
        assertEquals(ExchangeModeDef.MIXED, ExchangeModes.of(content, "sultanate").mode, "corrected to mixed (section 19, X25)");
        assertTrue(ExchangeModes.of(content, "jarldom").weighed, "weighed silver");
        assertFalse(ExchangeModes.of(content, "shogunate").foreignCitizenTrade, "X32: no Japanese is permitted to go abroad");
        assertEquals(0.6, ExchangeModes.of(content, "monarchy").coinShare("village"), EPS);
        assertEquals(1, ExchangeModes.of(content, "polis").coinShare("hamlet"), EPS);
        assertEquals(ExchangeModes.DEFAULT, ExchangeModes.of(content, "a_datapack_government"), "unknown governments run the coin default");
        for (final ExchangeModeDef d : content.exchangeModes.values())
        {
            for (final String field : ExchangeModeDef.CITED)
            {
                final String b = d.basis.get(field);
                assertNotNull(b, d.id + " cites nothing for " + field);
                assertTrue(b.equals("UNVERIFIED") || b.startsWith("basis-economy "), d.id + " " + field + ": " + b);
            }
        }
    }

    @Test
    void aReformMovesTheCoinShareOverThirtyDays()
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, "a", "monarchy");
        ExchangeModes.dawn(state, content, 1);
        assertEquals(0.6, ExchangeModes.coinShare(state, content, n, SettlementTier.VILLAGE, 1), EPS);
        n.government = "polis";
        assertEquals(java.util.List.of("a"), ExchangeModes.dawn(state, content, 10), "the dawn after the reform starts the transition");
        assertTrue(n.gov.modeTransition);
        // Design 7.4 worked example: day 12 of 30 from 0.6 to 1.0 is 0.76.
        assertEquals(0.76, ExchangeModes.coinShare(state, content, n, SettlementTier.VILLAGE, 22), EPS);
        assertEquals(30 - 12, ExchangeModes.daysLeft(state, n, 22));
        // A save keeps the transition.
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(0.76, ExchangeModes.coinShare(back, content, back.nation("a"), SettlementTier.VILLAGE, 22), EPS);
        ExchangeModes.dawn(state, content, 40);
        assertFalse(n.gov.modeTransition, "done after 30 days");
        assertEquals(1, ExchangeModes.coinShare(state, content, n, SettlementTier.VILLAGE, 40), EPS);
    }

    @Test
    void theTransitionCostsStabilityWhileItRuns()
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, "a", "monarchy");
        ExchangeModes.dawn(state, content, 1);
        n.government = "polis";
        ExchangeModes.dawn(state, content, 2);
        assertTrue(n.gov.modeTransition);
        final double during = GovStats.target(content, n, "stability", 50);
        n.gov.modeTransition = false;
        final double calm = GovStats.target(content, n, "stability", 50);
        assertEquals(EconomySettings.get().reformStabilityCost(), calm - during, EPS);
    }

    @Test
    void sameSharesStartNoTransition()
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, "a", "polis");
        ExchangeModes.dawn(state, content, 1);
        n.government = "merchant_republic";
        assertTrue(ExchangeModes.dawn(state, content, 2).isEmpty(), "both run fully in coin");
        assertFalse(n.gov.modeTransition);
    }

    @Test
    void aReformDuringATransitionStartsFromWhereItGot()
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, "a", "monarchy");
        ExchangeModes.dawn(state, content, 0);
        n.government = "polis";
        ExchangeModes.dawn(state, content, 0);
        // Day 15: village 0.6 -> 1.0, half way = 0.8. Now to Jarldom (barter, 0).
        n.government = "jarldom";
        ExchangeModes.dawn(state, content, 15);
        assertEquals(0.8, ExchangeModes.coinShare(state, content, n, SettlementTier.VILLAGE, 15), EPS);
        assertEquals(0.4, ExchangeModes.coinShare(state, content, n, SettlementTier.VILLAGE, 30), EPS);
        assertEquals(0, ExchangeModes.coinShare(state, content, n, SettlementTier.VILLAGE, 45), EPS);
    }

    @Test
    void offMeansNoTransition()
    {
        EconomySettings.set(new EconomySettings(false, 2000, 10, 60, 5, 5, true));
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, "a", "monarchy");
        ExchangeModes.dawn(state, content, 1);
        n.government = "polis";
        assertTrue(ExchangeModes.dawn(state, content, 2).isEmpty());
        assertFalse(n.gov.modeTransition);
    }
}
