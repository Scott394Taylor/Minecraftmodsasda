package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government selection (spec 01 section 1.2; docs/government/design.md "Selection"). */
class GovernmentSelectorTest
{
    private final Content content = TestContent.get();

    private static GovernmentSelector.Weight of(final List<GovernmentSelector.Weight> weights, final String government)
    {
        return weights.stream().filter(w -> w.government().equals(government)).findFirst().orElseThrow();
    }

    @Test
    void workedExampleFromTheDesignDoc()
    {
        // Valeborn, Temperate, Medieval Oak, personalities Peaceful and Proud.
        final List<GovernmentSelector.Weight> w = GovernmentSelector.weights(content, content.cultures.get("valeborn"), "temperate", "Medieval Oak",
            List.of("peaceful", "proud"));
        assertEquals(3, w.size());
        // Monarchy: C 4 * K 2.0 * S 2 * P (1 + 0.3 proud) = 20.8
        assertEquals(20.8, of(w, "monarchy").total(), 1e-9);
        // Ecclesiastical Principality: C 2 * K 1.0 (suits every climate) * S 2 (Medieval Oak) * P 1 = 4
        assertEquals(4.0, of(w, "ecclesiastical_principality").total(), 1e-9);
        // Merchant Republic: C 1 * K 0.5 (not a maritime site) * S 1 * P 1 = 0.5
        assertEquals(0.5, of(w, "merchant_republic").total(), 1e-9);
    }

    @Test
    void norseStyleIsAlwaysAJarldom()
    {
        for (final CultureDef culture : content.cultures.values())
        {
            for (final String climate : content.climates.keySet())
            {
                for (long seed = 0; seed < 50; seed++)
                {
                    assertEquals("jarldom", GovernmentSelector.choose(content, culture, climate, "Nordic Spruce", List.of("mercantile", "pious"),
                        new SplittableRandom(seed)), culture.id + " in " + climate);
                }
            }
        }
        final List<GovernmentSelector.Weight> w = GovernmentSelector.weights(content, content.cultures.get("valeborn"), "arid", "Nordic Spruce", List.of());
        assertEquals(1, w.size());
        assertTrue(w.get(0).forced());
    }

    @Test
    void theKingdomFormBelongsToTheMonarchyOnly()
    {
        for (final GovernmentDef g : content.governments.values())
        {
            assertFalse(g.nameForms.isEmpty(), g.id + " has a name form");
            assertEquals(g.id.equals("monarchy"), g.nameForms.contains("kingdom"), g.id);
            for (long seed = 0; seed < 20; seed++)
            {
                final String form = Governments.nameForm(g, seed);
                assertEquals(g.id.equals("monarchy"), Governments.KINGDOM_FORM.equals(form), g.id);
            }
        }
    }

    @Test
    void foundedNationsFollowTheRules()
    {
        // 600 sites over every kind of biome: Kingdom <=> Monarchy, Nordic Spruce capital => Jarldom, and everything is set.
        final List<Set<String>> biomes = List.of(Set.of("c:is_plains"), Set.of("c:is_taiga", "c:is_cold/overworld"), Set.of("c:is_desert"),
            Set.of("c:is_jungle"), Set.of("c:is_mountain"), Set.of("c:is_snowy", "c:is_icy"), Set.of("c:is_savanna"), Set.of("c:is_forest"));
        final WorldState state = new WorldState();
        final Founding.Settings settings = new Founding.Settings(0.0, 3000, 4, 0.30, 0.10, 0);
        final Map<String, Integer> seen = new HashMap<>();
        int norse = 0;
        for (int i = 0; i < 600; i++)
        {
            final Settlement s = Founding.found(state, content, new SitePlanner.Site(i, 0, i * 5000, 0, 7919L * i + 13), "minecraft:overworld", 64,
                biomes.get(i % biomes.size()), settings);
            if (s == null)
            {
                continue;
            }
            final Nation n = state.nation(s.nation);
            assertNotNull(n.government);
            assertNotNull(content.governments.get(n.government), n.government);
            assertNotNull(n.gov);
            assertNotNull(s.climate);
            assertEquals(s.climate, n.gov.climate);
            assertEquals(2, n.gov.traits.size(), "two government traits");
            assertEquals(2, n.gov.leaderTraits.size(), "two leader traits");
            assertEquals(5, n.gov.council.size(), "five named ministers");
            assertEquals(n.government.equals("monarchy"), Governments.KINGDOM_FORM.equals(n.nameForm), n.nameForm + " / " + n.government);
            if ("Nordic Spruce".equals(s.plannedStyle))
            {
                norse++;
                assertEquals("jarldom", n.government);
            }
            seen.merge(n.government, 1, Integer::sum);
        }
        assertTrue(norse > 0, "some Nordic Spruce capitals were founded");
        assertTrue(seen.size() >= 10, "most governments appear: " + seen);
    }

    @Test
    void sameSeedSameGovernment()
    {
        final CultureDef culture = content.cultures.get("sunreach");
        for (long seed = 0; seed < 30; seed++)
        {
            assertEquals(
                GovernmentSelector.choose(content, culture, "arid", "Desert Oasis", List.of("proud", "pious"), new SplittableRandom(seed)),
                GovernmentSelector.choose(content, culture, "arid", "Desert Oasis", List.of("proud", "pious"), new SplittableRandom(seed)));
        }
    }

    @Test
    void climateMovesTheOdds()
    {
        // Northfolk without the Norse pack: a cold site favours the Jarldom over the Monarchy more than a temperate one.
        final CultureDef culture = content.cultures.get("northfolk");
        final List<GovernmentSelector.Weight> cold = GovernmentSelector.weights(content, culture, "cold", "Caledonia", List.of());
        final List<GovernmentSelector.Weight> mild = GovernmentSelector.weights(content, culture, "temperate", "Caledonia", List.of());
        assertTrue(of(cold, "jarldom").total() / of(cold, "monarchy").total() > of(mild, "jarldom").total() / of(mild, "monarchy").total());
        // Caledonia suits the Clan Chiefdom: S = 2.
        assertEquals(2.0, of(cold, "clan_chiefdom").style(), 1e-9);
    }

    @Test
    void playerEligibility()
    {
        assertEquals(List.of("jarldom"), GovernmentSelector.eligibleForPlayer(content, "temperate", "Nordic Spruce", false));
        final List<String> oak = GovernmentSelector.eligibleForPlayer(content, "temperate", "Medieval Oak", false);
        assertTrue(oak.contains("monarchy"));
        assertTrue(oak.contains("ecclesiastical_principality"), "suits every climate");
        assertFalse(oak.contains("pharaonic_throne"), "neither the style nor the climate fits");
        assertEquals(content.governments.size(), GovernmentSelector.eligibleForPlayer(content, "temperate", "Medieval Oak", true).size());
        assertFalse(GovernmentSelector.eligibleForPlayer(content, "frozen", "Some Unknown Pack", false).isEmpty());
    }
}
