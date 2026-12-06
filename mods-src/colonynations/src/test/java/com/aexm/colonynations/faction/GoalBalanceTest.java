package com.aexm.colonynations.faction;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GoalDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Factions spec 02 Phase 5 content balance (docs/factions/design.md section 14.2): every government, climate and
 * culture, eight capital terrain profiles and five seeds, with government and leader traits rolled as for a new AI
 * faction. Every goal must be some faction's primary goal, no goal may crowd out the rest, and each government's most
 * common primary goal must be one it weights highest. The share bounds are this project's balance targets, not numbers
 * from the spec.
 */
class GoalBalanceTest
{
    static final List<List<String>> PROFILES = List.of(List.of("plains", "inland"), List.of("forest", "inland"), List.of("mountain", "inland"),
        List.of("desert", "inland"), List.of("coastal"), List.of("coastal", "riverine"), List.of("coastal", "island"),
        List.of("plains", "riverine", "inland"));
    static final double MAX_SHARE = 0.20;
    static final double MIN_SHARE = 0.03;

    @Test
    void everyGoalIsSomeFactionsPrimaryAndNoneCrowdsOutTheRest()
    {
        final Content content = TestContent.get();
        final Map<String, Integer> primaries = new TreeMap<>();
        final Map<String, Map<String, Integer>> byGovernment = new TreeMap<>();
        int all = 0;
        for (final String government : content.governments.keySet())
        {
            for (final String climate : content.climates.keySet())
            {
                for (final CultureDef culture : content.cultures.values())
                {
                    for (final List<String> terrain : PROFILES)
                    {
                        for (long seed = 1; seed <= 5; seed++)
                        {
                            final Nation n = new Nation();
                            n.id = "probe";
                            n.government = government;
                            n.culture = culture.id;
                            n.leaderName = "Leader";
                            n.leaderSeed = seed * 31;
                            n.gov = Governments.setUp(n, content, culture, climate, content.nameLists.get(culture.names), seed, 0, true);
                            final String best = Goals.scores(content, n, terrain).get(0).goal();
                            primaries.merge(best, 1, Integer::sum);
                            byGovernment.computeIfAbsent(government, k -> new TreeMap<>()).merge(best, 1, Integer::sum);
                            all++;
                        }
                    }
                }
            }
        }
        System.out.printf("[balance] %d factions (governments %d x climates %d x cultures %d x terrain %d x seeds 5)%n", all, content.governments.size(),
            content.climates.size(), content.cultures.size(), PROFILES.size());
        for (final Map.Entry<String, Integer> e : primaries.entrySet())
        {
            System.out.printf("[balance]   %-32s %5d  %5.1f%%%n", e.getKey(), e.getValue(), 100.0 * e.getValue() / all);
        }
        byGovernment.forEach((g, m) -> System.out.printf("[balance]   %s %s%n", g, m));

        // Each government's most common primary goal is one of the goals it weights highest (its documented main aim).
        for (final Map.Entry<String, Map<String, Integer>> e : byGovernment.entrySet())
        {
            final String top = e.getValue().entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
            double highest = 0;
            for (final GoalDef g : content.goals.values())
            {
                highest = Math.max(highest, g.governments.getOrDefault(e.getKey(), 1.0));
            }
            assertEquals(highest, content.goals.get(top).governments.getOrDefault(e.getKey(), 1.0), 1e-9,
                e.getKey() + ": most common primary goal " + top + " is not one it weights highest");
        }
        for (final String goal : content.goals.keySet())
        {
            final double share = primaries.getOrDefault(goal, 0) / (double) all;
            assertTrue(share >= MIN_SHARE, goal + " is the primary goal of too few factions: " + share);
            assertTrue(share <= MAX_SHARE, goal + " is the primary goal of too many factions: " + share);
        }
    }
}
