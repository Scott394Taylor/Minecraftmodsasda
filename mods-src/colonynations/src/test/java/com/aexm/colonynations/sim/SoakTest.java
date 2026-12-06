package com.aexm.colonynations.sim;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 100-in-game-day soak test (deliverable 7) of the abstract simulation: plans settlements on a 9x9 region grid
 * (about 40-80 sites), runs 100 days and reports the tick cost. The in-game part of the soak test (real colonies,
 * TPS) is in docs/06-test-plan.md and needs a running server.
 */
class SoakTest
{
    static final List<Set<String>> BIOMES = List.of(
        Set.of("c:is_plains", "c:is_temperate/overworld"), Set.of("c:is_forest", "c:is_temperate/overworld"),
        Set.of("c:is_taiga", "c:is_cold/overworld"), Set.of("c:is_desert", "c:is_hot/overworld", "c:is_dry/overworld"),
        Set.of("c:is_jungle", "c:is_wet/overworld"), Set.of("c:is_mountain", "c:is_windswept"), Set.of("c:is_savanna", "c:is_hot/overworld"));

    static WorldState plan(final long seed, final int radius)
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final SitePlanner planner = new SitePlanner(seed, SitePlanner.Settings.defaults());
        for (int rx = -radius; rx <= radius; rx++)
        {
            for (int rz = -radius; rz <= radius; rz++)
            {
                final SitePlanner.Site site = planner.site(rx, rz);
                if (site != null)
                {
                    final Set<String> biome = BIOMES.get(Math.floorMod(rx * 31 + rz * 17, BIOMES.size()));
                    Founding.found(state, content, site, "minecraft:overworld", 64, biome, Founding.Settings.defaults());
                }
            }
        }
        return state;
    }

    @Test
    void hundredDaysOfFortyPlusSettlements()
    {
        final Content content = TestContent.get();
        final WorldState state = plan(12345L, 4);
        final int n = state.settlements.size();
        assertTrue(n >= 30, "the spec's 30-settlement target is covered, got " + n);

        long worstDayNanos = 0;
        long totalNanos = 0;
        for (int day = 1; day <= 100; day++)
        {
            state.day = day;
            final long t0 = System.nanoTime();
            for (final Settlement s : state.settlements.values())
            {
                WorldSim.catchUp(state, content, s, 30);
            }
            final long dt = System.nanoTime() - t0;
            totalNanos += dt;
            worstDayNanos = Math.max(worstDayNanos, dt);
        }

        final Map<SettlementTier, Integer> tiers = new EnumMap<>(SettlementTier.class);
        int ruins = 0;
        int pop = 0;
        for (final Settlement s : state.settlements.values())
        {
            tiers.merge(s.tier, 1, Integer::sum);
            if (s.state == SettlementState.RUIN)
            {
                ruins++;
            }
            pop += s.population;
            for (final Resource r : Resource.values())
            {
                assertFalse(Double.isNaN(s.stock(r)), "no NaN stock");
            }
            assertTrue(s.morale >= 0 && s.morale <= 100);
        }
        final String json = WorldStateJson.write(state);
        System.out.printf("[soak] settlements=%d nations=%d tiers=%s ruins=%d population=%d%n", n, state.nations.size(), tiers, ruins, pop);
        System.out.printf("[soak] 100 days: total %.2f ms, worst day %.3f ms, mean per settlement-day %.2f us, save %d KB%n",
            totalNanos / 1e6, worstDayNanos / 1e6, totalNanos / 1e3 / (100.0 * n), json.length() / 1024);
        // Budget (docs/06): the whole world's day must cost well under one 50 ms server tick, even unsliced.
        assertTrue(worstDayNanos < 50_000_000L, "a full world day costs under one tick");
        assertTrue(ruins <= n / 5, "most settlements survive 100 days: ruins=" + ruins);
    }
}
