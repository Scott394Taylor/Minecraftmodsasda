package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.WorldSim;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Outposts Phase 4 part 2 (roadmap row 4, design 11.4 and 11.6): AI factions of expansionist governments (drive tier high,
 * founding 1.25) found more outposts than secluded ones (low_consolidating, founding 0.75) over the same days, on the same
 * kind of land, through the same pure path the server runs ({@link AiSites#gate}, {@link AiSites#roll}, {@link SiteSearch.Job}
 * in 200-microsecond slices, {@link AiSites#attempt} with {@link Outposts#check} and {@link Outposts#found}); and the
 * search's cost per slice and per search is measured.
 */
class OutpostAiSoakTest
{
    private static final String[] HIGH = {"military_order_state", "sapa_empire", "sultanate"};
    private static final String[] LOW = {"shogunate", "clan_chiefdom", "pharaonic_throne"};
    private static final int PER_GOVERNMENT = 4;
    private static final int SPACING = 3000;
    private static final int DAYS = 120;
    private static final long SLICE_NANOS = 200_000;
    private static final String DIM = "minecraft:overworld";
    private static final Set<String> BIOME = Set.of("c:is_plains", "c:is_temperate/overworld");

    record Result(Map<String, Integer> byTier, Map<String, Integer> heldDays, Map<String, Double> firstDay, Map<String, Integer> outcomes, int searches, int candidatesScored, double meanSearchMs,
                  double worstSearchMs, double worstSliceMs, int slices, Map<String, Integer> purposes)
    {
    }

    @Test
    void expansionistGovernmentsFoundMoreOutpostsThanSecludedOnes()
    {
        // Same means for every faction (D-O89): each dawn its settlements are topped up to the materials, food and funds
        // of one founding, so only the founding decision (design 11.4) differs between the two groups.
        final Result r = run(4242L, true);
        System.out.println("[outpost soak] provisioned " + r);
        final int high = r.heldDays().getOrDefault("high", 0);
        final int low = r.heldDays().getOrDefault("low", 0);
        assertTrue(r.searches() > 0, "searches ran");
        assertTrue(r.candidatesScored() > 0, "candidate sites were scored");
        assertTrue(r.byTier().getOrDefault("high", 0) + r.byTier().getOrDefault("low", 0) > 0, "some outposts were founded: " + r.outcomes());
        // Outpost-days: an outpost founded earlier counts for more days, so faster founding shows even after both groups
        // reach their limit (2 with one full settlement).
        assertTrue(high > low, "expansionist governments held more outpost-days (" + high + ") than secluded ones (" + low + ")");
        assertTrue(r.firstDay().get("high") < r.firstDay().get("low"), "expansionist governments found their first outpost sooner: " + r.firstDay());
        // Design 11.6: the search is sliced; a slice may overrun the budget by one point at most. Loose bound for slow
        // test machines; the measured numbers are printed above.
        assertTrue(r.worstSliceMs() < 50, "worst slice " + r.worstSliceMs() + " ms");
    }

    /**
     * The same world with each government's own economy (no top-up). Reported, not asserted beyond sanity: here the
     * governments' economies decide who has the wood, stone, food and emeralds first (R-O55).
     */
    @Test
    void theFullEconomyIsReported()
    {
        final Result r = run(4242L, false);
        System.out.println("[outpost soak] own economy " + r);
        assertTrue(r.searches() > 0, "searches ran");
        assertTrue(r.byTier().getOrDefault("high", 0) + r.byTier().getOrDefault("low", 0) > 0, "some outposts were founded: " + r.outcomes());
        assertTrue(r.worstSliceMs() < 50, "worst slice " + r.worstSliceMs() + " ms");
    }

    @Test
    void theSoakIsDeterministic()
    {
        final Result a = run(77L, true);
        final Result b = run(77L, true);
        assertEquals(a.byTier(), b.byTier());
        assertEquals(a.heldDays(), b.heldDays());
        assertEquals(a.outcomes(), b.outcomes());
        assertEquals(a.purposes(), b.purposes());
    }

    // ------------------------------------------------------------------------------------------------ the world

    private static Result run(final long seed, final boolean provisioned)
    {
        final Content content = TestContent.get();
        final WorldState state = new WorldState();
        final OutpostRulesDef.Sites p = content.outpostRules().sites;
        final Outposts.Settings set = Outposts.Settings.defaults();
        final SplittableRandom rng = new SplittableRandom(seed);
        final Map<String, String> tier = new TreeMap<>();
        final List<Nation> factions = new ArrayList<>();
        int i = 0;
        for (final String[] group : new String[][] {HIGH, LOW})
        {
            for (final String gov : group)
            {
                for (int k = 0; k < PER_GOVERNMENT; k++, i++)
                {
                    final Nation n = capital(state, content, gov, (i % 6) * SPACING, (i / 6) * SPACING, rng.nextLong());
                    final Settlement cap = state.settlement(n.capital);
                    cap.population = Math.max(cap.population, 14);
                    Treasury.income(state, n, 300, 0, Category.OTHER);
                    tier.put(n.id, group == HIGH ? "high" : "low");
                    factions.add(n);
                }
            }
        }
        final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
        final TerritoryEngine engine = new TerritoryEngine(rules, Influence.Params.defaults());
        final TerritoryEngine.Sampler land = (cx, cz, cache) -> {
            final double a = Math.sin(cx / 7.0) * Math.cos(cz / 9.0);
            final double b = Math.sin((cx + 3 * cz) / 11.0);
            final int h = 66 + (int) Math.round(9 * a + 4 * b);
            final Set<String> tags = a > 0.55 ? Set.of("c:is_hill") : b > 0.6 ? Set.of("c:is_forest") : b < -0.85 ? Set.of("c:is_river") : Set.of("c:is_plains");
            cache.put(cx, cz, rules.classify(tags, h, h), h, false);
            return true;
        };

        final Map<String, Integer> byTier = new TreeMap<>();
        final Map<String, Integer> heldDays = new TreeMap<>();
        final Map<String, Long> first = new TreeMap<>();
        final Map<String, Integer> outcomes = new TreeMap<>();
        final Map<String, Integer> purposes = new TreeMap<>();
        int searches = 0;
        int scored = 0;
        long totalNanos = 0;
        long worstSearch = 0;
        long worstSlice = 0;
        int slices = 0;
        for (long day = 1; day <= DAYS; day++)
        {
            state.day = day;
            com.aexm.colonynations.economy.EconomyDay.dawn(state, day);
            for (final Settlement s : new ArrayList<>(state.settlements.values()))
            {
                WorldSim.catchUp(state, content, s, 30);
            }
            for (final Nation n : factions)
            {
                final Settlement cap = state.settlement(n.capital);
                Ministries.updateAi(content, n, cap == null ? 1 : cap.levelOf(Outposts.HUB));
                if (provisioned && cap != null)
                {
                    final OutpostRulesDef or = content.outpostRules();
                    cap.population = Math.max(cap.population, or.settlers.total() + or.settlers.parentKeeps + 2);
                    cap.setStock(Resource.WOOD, Math.max(cap.stock(Resource.WOOD), or.materials.wood));
                    cap.setStock(Resource.STONE, Math.max(cap.stock(Resource.STONE), or.materials.stone));
                    cap.setStock(Resource.FOOD, Math.max(cap.stock(Resource.FOOD), Outposts.food(or)));
                    final double want = 3 * Outposts.cost(or, p.ringMax, Outposts.outposts(state, n).size());
                    final double have = Treasury.funds(state, n, day);
                    if (have < want)
                    {
                        Treasury.income(state, n, want - have, day, Category.OTHER);
                    }
                }
            }
            engine.setInputs(TerritoryInputs.build(state, content, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults(), DIM, day));
            engine.requestEvaluation();
            while (!engine.idle())
            {
                engine.step(Long.MAX_VALUE / 4, land);
            }
            engine.drainChanges();
            engine.drainContested();
            engine.drainAdjacencyRegions();
            Outposts.refresh(state);
            for (final Nation n : factions)
            {
                heldDays.merge(tier.get(n.id), Outposts.outposts(state, n).size(), Integer::sum);
            }
            for (final Nation n : factions)
            {
                if (!Ministries.councilDay(n, day))
                {
                    continue;
                }
                final AiSites.Skip skip = AiSites.gate(state, content, n, set, day);
                if (skip != null)
                {
                    outcomes.merge(tier.get(n.id) + ":skip_" + skip.id(), 1, Integer::sum);
                    continue;
                }
                if (!AiSites.roll(p, Founding.foundingReach(content, n, new Founding.Settings(0.3, 3000, 4, 0.3, 0.1, 7000)), n.id, day))
                {
                    outcomes.merge(tier.get(n.id) + ":roll", 1, Integer::sum);
                    continue;
                }
                // As core/OutpostSites does (R-O57): the context build and the search share the same slices.
                final long s0 = System.nanoTime();
                final AiSites.ContextBuilder builder = new AiSites.ContextBuilder(state, content, n, DIM, engine, set, day);
                SiteSearch.Job job = null;
                long spent = 0;
                boolean done = false;
                long t0 = s0;
                while (!done)
                {
                    final long deadline = t0 + SLICE_NANOS;
                    if (job == null && builder.step(deadline))
                    {
                        job = new SiteSearch.Job(p, AiSites.terrain(engine), builder.context(), AiSites.works(n), AiSites.marshal(n));
                    }
                    done = job != null && System.nanoTime() < deadline && job.step(deadline);
                    final long dt = System.nanoTime() - t0;
                    spent += dt;
                    worstSlice = Math.max(worstSlice, dt);
                    slices++;
                    t0 = System.nanoTime();
                }
                searches++;
                scored += job.scored();
                totalNanos += spent;
                worstSearch = Math.max(worstSearch, spent);
                final long today = day;
                final AiSites.Attempt a = AiSites.attempt(state, p, job.ranked(), DIM, AiSites.terrain(engine), (site, purpose) -> {
                    final Outposts.Check ch = Outposts.check(state, content, n, site, set, world(engine, n), today);
                    return new AiSites.Tried(ch, ch.ok() ? Outposts.found(state, content, n, ch, site, purpose, today) : null);
                });
                outcomes.merge(tier.get(n.id) + ":" + a.outcome(), 1, Integer::sum);
                if (a.outpost() != null)
                {
                    byTier.merge(tier.get(n.id), 1, Integer::sum);
                    first.putIfAbsent(n.id, day);
                    final OutpostRecord rec = state.outposts.get(a.outpost().id);
                    purposes.merge(rec.purpose + (rec.resource == null ? "" : ":" + rec.resource), 1, Integer::sum);
                }
            }
        }
        final Map<String, Double> firstDay = new TreeMap<>();
        for (final String t : List.of("high", "low"))
        {
            // Mean day of each faction's first outpost; a faction that founded none counts as DAYS + 1.
            double sum = 0;
            int count = 0;
            for (final Nation n : factions)
            {
                if (t.equals(tier.get(n.id)))
                {
                    sum += first.getOrDefault(n.id, (long) DAYS + 1);
                    count++;
                }
            }
            firstDay.put(t, Math.round(10 * sum / count) / 10.0);
        }
        return new Result(byTier, heldDays, firstDay, outcomes, searches, scored, searches == 0 ? 0 : totalNanos / 1e6 / searches, worstSearch / 1e6, worstSlice / 1e6, slices,
            purposes);
    }

    /** The server's {@code OutpostService.world} without MineColonies: paths, owners and contested chunks from the engine. */
    private static Outposts.World world(final TerritoryEngine e, final Nation n)
    {
        return new Outposts.World()
        {
            @Override
            public double costDistance(final Settlement from, final int chunkX, final int chunkZ)
            {
                return Outposts.pathCost(from.x >> 4, from.z >> 4, chunkX, chunkZ, (x, z) -> e.cost(x, z, n.id), minCost());
            }

            @Override
            public double minCost()
            {
                return e.rules().minCost();
            }

            @Override
            public String owner(final String dim, final int chunkX, final int chunkZ)
            {
                return e.map.ownerAt(chunkX, chunkZ);
            }

            @Override
            public boolean contested(final String dim, final int chunkX, final int chunkZ)
            {
                return e.map.contested(chunkX, chunkZ);
            }
        };
    }

    /** A capital of the valeborn culture at (x, z) with the given government (as {@code FactionSoakTest} does). */
    private static Nation capital(final WorldState state, final Content content, final String government, final int x, final int z, final long salt)
    {
        final Founding.Settings alone = new Founding.Settings(0, 3000, 4, 0.3, 0.1, 100_000);
        for (long roll = salt; ; roll++)
        {
            if (!"valeborn".equals(Founding.chooseCulture(content, BIOME, new SplittableRandom(roll)).id))
            {
                continue;
            }
            final Settlement s = Founding.found(state, content, new SitePlanner.Site(0, 0, x, z, roll), DIM, 64, BIOME, alone);
            final Nation n = state.nation(s.nation);
            n.government = government;
            final CultureDef c = content.cultures.get("valeborn");
            Governments.setUp(n, content, c, s.climate, content.nameLists.get(c.names), n.gov.seed, 0, true);
            s.terrain = new ArrayList<>(List.of("plains", "inland"));
            return n;
        }
    }
}
