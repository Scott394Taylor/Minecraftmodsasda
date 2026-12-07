package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Caravans;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Capitals Phase 4 part 2 (docs/capitals/design.md 6.1, 6.2, 15.9): what the capital huts give. */
class HutEffectsTest
{
    private static final Content C = TestContent.get();

    private static HutEffects.Hut hut(final String hut, final int level, final int workers)
    {
        return new HutEffects.Hut(hut, level, workers);
    }

    /** Design 6.2's worked example: a level-3 Palace with 2 steward slots and 1 steward. */
    @Test
    void theWorkedExampleOfTheStaffingShare()
    {
        assertEquals(2, CapitalHuts.workers(CapitalHuts.PALACE, 3));
        assertEquals(0.5, HutEffects.share(CapitalHuts.PALACE, 3, 1), 1e-9);
        final HutEffects.Effects e = HutEffects.effects(List.of(hut(CapitalHuts.PALACE, 3, 1)), null);
        assertEquals(1.5, e.gov().get(HutEffects.AUTHORITY), 1e-9);
        assertEquals(0.75, e.gov().get(HutEffects.LEGITIMACY), 1e-9);
        assertFalse(e.gov().containsKey(HutEffects.POLICY_SLOTS), "the extra slot comes at level 5");
        assertEquals(1.0, e.happiness(), 1e-9);
        assertEquals(0, HutEffects.share(CapitalHuts.PALACE, 0, 1), 1e-9, "level 0 has no slot");
        assertEquals(1.0, HutEffects.share(CapitalHuts.FEAST_HALL, 2, 3), 1e-9, "more workers than slots count as full");
    }

    /** Design 6.1 at level 5, fully staffed, and the parts that do nothing yet (D-C44). */
    @Test
    void eachHutGivesItsShare()
    {
        final HutEffects.Effects e = HutEffects.effects(List.of(hut(CapitalHuts.PALACE, 5, 2), hut(CapitalHuts.ENVOY_HALL, 5, 1),
            hut(CapitalHuts.TREASURY, 5, 1), hut(CapitalHuts.EXCHANGE, 5, 1), hut(CapitalHuts.LUXURY_WORKSHOP, 5, 2),
            hut(CapitalHuts.FEAST_HALL, 4, 1), hut(CapitalHuts.PALACE, 1, 0)), null);
        assertEquals(Map.of(HutEffects.AUTHORITY, 5.0, HutEffects.LEGITIMACY, 2.5, HutEffects.POLICY_SLOTS, 1.0, HutEffects.INFLUENCE, 0.5,
            HutEffects.ENVOY_HASTE, 0.5), e.gov(), "a second Palace is ignored; Treasury and Exchange give nothing yet");
        assertEquals(1.5, e.happiness(), 1e-9);
        assertEquals(4, e.feastLevel());
        assertEquals(1.0, e.feastShare(), 1e-9);

        // an unstaffed level-5 Palace keeps its policy slot (D-C50) and gives nothing else; an unpaid hut counts as unstaffed
        final HutEffects.Effects idle = HutEffects.effects(List.of(hut(CapitalHuts.PALACE, 5, 0), hut(CapitalHuts.ENVOY_HALL, 3, 1)),
            Map.of(CapitalHuts.ENVOY_HALL, false));
        assertEquals(Map.of(HutEffects.POLICY_SLOTS, 1.0), idle.gov());
        assertEquals(0.0, idle.shares().get(CapitalHuts.ENVOY_HALL), 1e-9);

        assertEquals(0.3, HutEffects.upkeep(CapitalHuts.PALACE, 3), 1e-9);
        assertEquals(0.5, HutEffects.upkeep(CapitalHuts.LUXURY_WORKSHOP, 5), 1e-9);
        assertEquals(0.1, HutEffects.upkeep(CapitalHuts.FEAST_HALL, 2), 1e-9);
        assertEquals(0.0, HutEffects.upkeep(CapitalHuts.TREASURY, 5), 1e-9, "no upkeep before its effects (D-C44)");
        assertEquals(0.0, HutEffects.upkeep(CapitalHuts.ENVOY_HALL, 0), 1e-9);
    }

    /** Design 6.1: a festival every 30 days while the hall has a host. */
    @Test
    void theFeastHallHoldsAFestivalEveryThirtyDays()
    {
        final HutEffects.Festival f = HutEffects.festival(4, 1.0, 12, -1);
        assertNotNull(f, "never held: due at once");
        assertEquals(2.0, f.legitimacy(), 1e-9);
        assertEquals(1.0, f.stability(), 1e-9);
        assertEquals(4.0, f.influence(), 1e-9);
        assertEquals(40, f.food());
        assertNull(HutEffects.festival(4, 1.0, 41, 12), "29 days after the last");
        assertNotNull(HutEffects.festival(4, 1.0, 42, 12), "30 days after the last");
        assertNull(HutEffects.festival(4, 0.0, 42, -1), "no host");
        assertNull(HutEffects.festival(0, 1.0, 42, -1), "not built");
        assertEquals(0.5, HutEffects.festival(1, 1.0, 0, -1).legitimacy(), 1e-9);
    }

    @Test
    void anEnvoyHallShortensTheJourney()
    {
        assertEquals(2, HutEffects.hasten(3, 0.5));
        assertEquals(7, HutEffects.hasten(10, 0.3));
        assertEquals(1, HutEffects.hasten(1, 0.5));
        assertEquals(10, HutEffects.hasten(10, 0));
        assertEquals(5, HutEffects.hasten(10, 0.9), "at most half");
    }

    private static Nation player(final String government)
    {
        final Nation n = new Nation();
        n.id = "p_" + government;
        n.name = government;
        n.kind = NationKind.PLAYER;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "First Ruler";
        n.leaderSeed = 11;
        n.personalities = new ArrayList<>(List.of("peaceful"));
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.gov.leaderTraits.clear();
        return n;
    }

    /** The government reads the map: targets, Influence a day, policy slots, and the envoy's haste. */
    @Test
    void theGovernmentReadsWhatTheHutsGive()
    {
        final Nation n = player("monarchy");
        final double authority = GovStats.target(C, n, "authority", 50);
        final double legitimacy = GovStats.target(C, n, "legitimacy", 50);
        final double stability = GovStats.target(C, n, "stability", 50);
        final double influence = GovStats.influencePerDay(C, n);
        final int slots = Policies.slots(n, 3);
        assertEquals(Policies.slots(3), slots);

        n.gov.capital.putAll(HutEffects.effects(List.of(hut(CapitalHuts.PALACE, 5, 2), hut(CapitalHuts.ENVOY_HALL, 5, 1)), null).gov());
        assertEquals(Math.min(100, authority + 5), GovStats.target(C, n, "authority", 50), 1e-9);
        assertEquals(Math.min(100, legitimacy + 2.5), GovStats.target(C, n, "legitimacy", 50), 1e-9);
        assertEquals(stability, GovStats.target(C, n, "stability", 50), 1e-9, "Stability is not moved by the huts");
        assertEquals(influence + 0.5, GovStats.influencePerDay(C, n), 1e-9);
        assertEquals(slots + 1, Policies.slots(n, 3));

        final WorldState state = new WorldState();
        state.nations.put(n.id, n);
        final Settlement cap = new Settlement();
        cap.id = "cap";
        final Settlement town = new Settlement();
        town.id = "town";
        n.capital = cap.id;
        assertEquals(0.5, HutEffects.haste(n, cap), 1e-9);
        assertEquals(0.0, HutEffects.haste(n, town), 1e-9, "only envoys sent from the capital");
        final Envoy plain = Envoys.send(state, Envoy.Kind.GIFT, n.id, "ai", "u1", "Scott", 2600, 1000, 0.0, Caravans.Route.PLAIN, false,
            null, 0.5, 10, 50);
        final Envoy fast = Envoys.send(state, Envoy.Kind.GIFT, n.id, "ai", "u1", "Scott", 2600, 1000, 0.0, Caravans.Route.PLAIN, false,
            null, 0.5, 10, 50, HutEffects.haste(n, cap));
        assertEquals(13, plain.arriveDay, "2600 blocks at 1000 a day: 3 days");
        assertEquals(12, fast.arriveDay, "half of 3 days, rounded up: 2");
        assertEquals(plain.answerDay - plain.arriveDay, fast.answerDay - fast.arriveDay, "the answer takes as long");
    }
}
