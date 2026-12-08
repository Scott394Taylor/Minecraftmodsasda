package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Network;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallSite;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerDay;
import com.aexm.colonynations.power.PowerSources;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.WorldSim;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.TerrainCache;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.war.Cession;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Outposts Phase 5b part 3 (docs/outposts/roadmap.md row 5b part 3, design section 19): the whole outpost life over
 * {@value #DAYS} days of twelve AI factions, one of each government but the Mining Free Town, close enough to touch:
 * founding through the AI site search, supply and isolation, the fates of section 9 (capture in a siege, cession at a
 * peace, surrender, abandonment, charter), walls, and wars, some declared by the AI and some forced with the war goal
 * {@code border_settlement}. It reports outposts founded, captured, abandoned and chartered, how much the outposts term
 * changes the threat of spec 04, the tick cost of each outpost step, and R-O58 (how often AI wars trade outposts).
 * <p>
 * Each day runs, in the server's dawn order where both have the step: {@code EconomyDay.dawn}; {@code Wars.day}
 * ({@code WarService}); the faction network ({@code Network.day}, roads and cut-off, {@code FactionService}); the Balance
 * of Power index and threat every {@value #THREAT_EVERY} days ({@code PowerService}); {@code Outposts.refresh},
 * {@link Supply#dawn}, {@link Fates#dawn} and the AI site search ({@code OutpostService.onNewDay}, which calls the same two
 * pure dawn methods); then each settlement's simulated day ({@code WorldSim.catchUp}, walls through {@code WallDay}),
 * which the server spreads over the day. The territory engine runs to completion each dawn (the server slices it).
 * Soak choices: synthetic terrain (as {@code OutpostAiSoakTest}); every faction's capital is topped up to the means of
 * one founding each dawn for the first {@value #PROVISIONED_DAYS} days (D-O89), then lives on its own economy; forced
 * wars on days {@value #FORCED_FIRST} and {@value #FORCED_SECOND}.
 */
class OutpostSoakTest
{
    private static final String[] GOVERNMENTS = {"military_order_state", "sapa_empire", "sultanate", "jarldom", "monarchy", "polis", "merchant_republic",
        "shogunate", "pharaonic_throne", "clan_chiefdom", "holy_lordship", "ecclesiastical_principality"};
    private static final int COLUMNS = 4;
    private static final int SPACING = 1400;
    static final int DAYS = 200;
    private static final int PROVISIONED_DAYS = 90;
    private static final int FORCED_FIRST = 60;
    private static final int FORCED_SECOND = 130;
    private static final int THREAT_EVERY = 10;
    private static final long SLICE_NANOS = 200_000;
    private static final String DIM = "minecraft:overworld";
    private static final Set<String> BIOME = Set.of("c:is_plains", "c:is_temperate/overworld");

    /** What one soak saw. Counts are over the whole run; {@code ms} holds tick costs in milliseconds. */
    record Report(Map<String, Integer> counts, Map<String, Integer> founded, Map<String, Integer> fates, Map<String, Integer> wars,
                  Map<String, Integer> walls, List<String> threat, Map<String, Double> ms)
    {
        int count(final String key)
        {
            return counts.getOrDefault(key, 0);
        }
    }

    @Test
    void twoHundredDaysOfOutpostsInPeaceAndWar()
    {
        final Report r = run(5005L, DAYS, true);
        print("default", r);
        assertTrue(r.count("founded") > 0, "AI factions founded outposts: " + r.counts());
        assertTrue(r.count("outpost-days") > 0, "outposts stood");
        assertTrue(r.count("searches") > 0, "the site search ran");
        // Bookkeeping: every outpost founded is still standing, a ruin, chartered or held by another faction.
        assertEquals(r.count("founded"), r.count("standing at the end") + r.count("ruins at the end") + r.count("chartered at the end")
            + r.count("gone at the end"),
            "every founded outpost is accounted for: " + r.counts());
        assertEquals(0, r.count("gone at the end"), "no outpost record vanished: " + r.counts());
        // D-O109: an outpost never becomes a ruin without a fate (the economy's silent ruin rule skips outposts).
        assertEquals(0, r.count("silent ruins"), "every ruined outpost was abandoned through Fates: " + r.counts());
        // D-O108: the faction network does not move people out of outposts.
        assertEquals(0, r.count("migrants out of outposts"), "no migration out of outposts: " + r.counts());
        // Loose bounds for slow test machines (the measured numbers are printed above); design 11.6 slices the search.
        assertTrue(r.ms().get("search slice (worst)") < 50, "worst search slice " + r.ms());
        assertTrue(r.ms().get("outpost dawn (worst day)") < 50, "worst outpost dawn " + r.ms());
    }

    /** The same world with the AI charter off (fates.charter false): outposts stay outposts, build walls and press. */
    @Test
    void withoutChartersOutpostsStayAndPressTheirNeighbours()
    {
        final Report r = run(5005L, DAYS, false);
        print("no charter", r);
        assertTrue(r.count("founded") > 0, "AI factions founded outposts: " + r.counts());
        assertEquals(0, r.count("chartered at the end"), "no charter with charters off: " + r.counts());
        assertEquals(0, r.count("silent ruins"), "every ruined outpost was abandoned through Fates: " + r.counts());
        assertEquals(0, r.count("migrants out of outposts"), "no migration out of outposts: " + r.counts());
        assertTrue(r.count("wall pieces built") > 0, "AI outposts built walls: " + r.counts() + " " + r.walls());
    }

    @Test
    void theSoakIsDeterministic()
    {
        final Report a = run(77L, 120, true);
        final Report b = run(77L, 120, true);
        final Map<String, Integer> ca = new TreeMap<>(a.counts());
        final Map<String, Integer> cb = new TreeMap<>(b.counts());
        // The number of search slices depends on the machine's speed, not on the world.
        ca.remove("search slices");
        cb.remove("search slices");
        assertEquals(ca, cb);
        assertEquals(a.founded(), b.founded());
        assertEquals(a.fates(), b.fates());
        assertEquals(a.wars(), b.wars());
        assertEquals(a.walls(), b.walls());
        assertEquals(a.threat(), b.threat());
    }

    private static void print(final String name, final Report r)
    {
        System.out.println("[outpost soak " + name + "] counts " + r.counts());
        System.out.println("[outpost soak " + name + "] founded by government " + r.founded());
        System.out.println("[outpost soak " + name + "] fates " + r.fates());
        System.out.println("[outpost soak " + name + "] wars " + r.wars());
        System.out.println("[outpost soak " + name + "] wall levels at the end " + r.walls());
        for (final String line : r.threat())
        {
            System.out.println("[outpost soak " + name + "] threat " + line);
        }
        System.out.println("[outpost soak " + name + "] ms " + r.ms());
    }

    // ------------------------------------------------------------------------------------------------ the run

    static Report run(final long seed, final int days, final boolean charter)
    {
        final Content content = TestContent.get();
        final Outposts.Settings outpostsBefore = Outposts.settings;
        final Fates.Settings fatesBefore = Fates.settings;
        final Cession.Listener listener = Fates.listener(() -> content);
        Cession.outpostRule = Fates.RULE;
        Cession.LISTENERS.add(listener);
        Fates.drain();
        Fates.drainFactions();
        Pressure.clear();
        try
        {
            final Fates.Settings d = Fates.Settings.defaults();
            Fates.settings = new Fates.Settings(d.capture(), charter, d.charterDays(), d.charterEmeralds(), d.aiTakesPlayers(), d.playerSurrender(),
                d.realColonies());
            return soak(content, seed, days);
        }
        finally
        {
            Cession.LISTENERS.remove(listener);
            Cession.reset();
            Cession.drain();
            Capitals.reset();
            Pressure.clear();
            Fates.drain();
            Fates.drainFactions();
            Outposts.settings = outpostsBefore;
            Fates.settings = fatesBefore;
        }
    }

    private static Report soak(final Content content, final long seed, final int days)
    {
        final WorldState state = new WorldState();
        final OutpostRulesDef rules = content.outpostRules();
        final OutpostRulesDef.Sites sites = rules.sites;
        final Outposts.Settings set = Outposts.Settings.defaults();
        Outposts.settings = set;
        final SplittableRandom rng = new SplittableRandom(seed);
        final List<Nation> factions = new ArrayList<>();
        for (int i = 0; i < GOVERNMENTS.length; i++)
        {
            final Nation n = capital(state, content, GOVERNMENTS[i], (i % COLUMNS) * SPACING, (i / COLUMNS) * SPACING, rng.nextLong());
            final Settlement cap = state.settlement(n.capital);
            cap.population = Math.max(cap.population, 14);
            Treasury.income(state, n, 300, 0, Category.OTHER);
            factions.add(n);
        }
        final TerrainRules terrain = new TerrainRules(content.terrainCosts.values());
        final TerritoryEngine engine = new TerritoryEngine(terrain, Influence.Params.defaults());
        final TerritoryEngine.Sampler land = (cx, cz, cache) -> {
            final double a = Math.sin(cx / 7.0) * Math.cos(cz / 9.0);
            final double b = Math.sin((cx + 3 * cz) / 11.0);
            final int h = 66 + (int) Math.round(9 * a + 4 * b);
            final Set<String> tags = a > 0.55 ? Set.of("c:is_hill") : b > 0.6 ? Set.of("c:is_forest") : b < -0.85 ? Set.of("c:is_river") : Set.of("c:is_plains");
            cache.put(cx, cz, terrain.classify(tags, h, h), h, false);
            return true;
        };
        Pressure.owners = (dim, x, z) -> engine.map.ownerAt(x, z);
        final Supply.Owners owners = (x, z) -> engine.map.ownerAt(x, z);
        final Wars.Settings warCfg = Wars.Settings.defaults();
        final Network.Settings netCfg = Network.Settings.defaults();

        final Map<String, Integer> counts = new LinkedHashMap<>();
        final Map<String, Integer> founded = new TreeMap<>();
        final Map<String, Integer> fates = new TreeMap<>();
        final Map<String, Integer> wars = new TreeMap<>();
        final List<String> threat = new ArrayList<>();
        final Map<String, Double> ms = new LinkedHashMap<>();
        final Map<String, String> foundedBy = new HashMap<>();
        long searchNanos = 0;
        long worstSearch = 0;
        long worstSlice = 0;
        long worstFound = 0;
        int searches = 0;
        int slices = 0;
        long outpostDawnTotal = 0;
        long outpostDawnWorst = 0;
        long pressureWorst = 0;
        long outpostSimTotal = 0;
        long outpostSimWorst = 0;
        double lowestMorale = 100;
        long wallPlanWorst = 0;
        final Set<String> abandonedIds = new HashSet<>();
        for (long day = 1; day <= days; day++)
        {
            state.day = day;
            com.aexm.colonynations.economy.EconomyDay.dawn(state, day);
            for (final Nation n : factions)
            {
                final Settlement cap = state.settlement(n.capital);
                if (n.ended() || cap == null)
                {
                    continue;
                }
                Ministries.updateAi(content, n, cap.levelOf(Outposts.HUB));
                if (day <= PROVISIONED_DAYS)
                {
                    // D-O89: the same means for every faction, so the founding decision (design 11.4) decides.
                    cap.population = Math.max(cap.population, rules.settlers.total() + rules.settlers.parentKeeps + 2);
                    cap.setStock(Resource.WOOD, Math.max(cap.stock(Resource.WOOD), rules.materials.wood));
                    cap.setStock(Resource.STONE, Math.max(cap.stock(Resource.STONE), rules.materials.stone));
                    cap.setStock(Resource.FOOD, Math.max(cap.stock(Resource.FOOD), Outposts.food(rules)));
                    final double want = 3 * Outposts.cost(rules, sites.ringMax, Outposts.outposts(state, n).size());
                    final double have = Treasury.funds(state, n, day);
                    if (have < want)
                    {
                        Treasury.income(state, n, want - have, day, Category.OTHER);
                    }
                }
            }

            // Wars (WarService): forced border_settlement wars on two days, then every running war's day and the reviews.
            if (day == FORCED_FIRST || day == FORCED_SECOND)
            {
                forceWars(state, content, factions, day, warCfg, wars);
            }
            for (final Wars.News news : Wars.day(state, content, day, warCfg, new SplittableRandom(seed * 7919 + day), (k, a, b) -> true))
            {
                wars.merge(news.kind().name().toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
                if (news.kind() == Wars.Kind.PEACE)
                {
                    wars.merge("term:" + news.detail(), 1, Integer::sum);
                }
                if (news.kind() == Wars.Kind.SIEGE_WON || news.kind() == Wars.Kind.SIEGE_LOST)
                {
                    final Settlement target = state.settlement(news.detail());
                    final boolean outpost = target != null && (Outposts.isOutpost(target) || state.outposts.containsKey(target.id));
                    wars.merge(outpost ? "siege on an outpost" : "siege on another settlement", 1, Integer::sum);
                    wars.merge((outpost ? "siege on an outpost " : "siege on another settlement ") + (news.kind() == Wars.Kind.SIEGE_WON ? "won" : "lost"), 1,
                        Integer::sum);
                }
            }
            Cession.drain();
            Fates.drainFactions();

            // The faction network (FactionService): roads, connectivity, cut-off, migration.
            final Map<String, Integer> before = new HashMap<>();
            for (final Settlement s : state.settlements.values())
            {
                if (Outposts.isOutpost(s))
                {
                    before.put(s.id, s.population);
                }
            }
            for (final Nation n : factions)
            {
                if (!n.ended())
                {
                    Network.day(state, content, n, netCfg, day, s -> true);
                }
            }
            for (final Map.Entry<String, Integer> e : before.entrySet())
            {
                final Settlement s = state.settlement(e.getKey());
                if (s != null && s.population < e.getValue())
                {
                    counts.merge("migrants out of outposts", e.getValue() - s.population, Integer::sum);
                }
            }

            // Territory, as the server keeps it: borders from today's settlements (outposts' influence, design 10.1).
            engine.setInputs(TerritoryInputs.build(state, content, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults(), DIM, day));
            engine.requestEvaluation();
            while (!engine.idle())
            {
                engine.step(Long.MAX_VALUE / 4, land);
            }
            engine.drainChanges();
            engine.drainContested();
            engine.drainAdjacencyRegions();

            // The Balance of Power and threat (PowerService), with and without the outposts term (design 10.2).
            if (day % THREAT_EVERY == 0)
            {
                threat.add(threatDay(state, content, engine, day, ms));
            }

            // Outposts (OutpostService.onNewDay): refresh, supply, fates, then the AI site search.
            final long o0 = System.nanoTime();
            Outposts.refresh(state);
            final List<Supply.Result> supplied = Supply.dawn(state, content, null, (s, parent) -> parent == null || !Wars.atWar(state, s.nation)
                ? 0 : Supply.enemyChunks(s, parent, owners, owner -> !owner.equals(s.nation) && Wars.atWar(state, s.nation, owner)), s -> true);
            final long o1 = System.nanoTime();
            // Read before the fates: a charter starts the record afresh.
            for (final Supply.Result x : supplied)
            {
                counts.merge("cut-off outpost-days", x.cutOff() ? 1 : 0, Integer::sum);
                counts.merge("enemy-road outpost-days", x.enemyChunks() >= rules.supply.enemyChunks ? 1 : 0, Integer::sum);
                counts.merge("starving outpost-days", x.day().starving() ? 1 : 0, Integer::sum);
                counts.merge("unpaid outpost-days", x.record().unpaidDays > 0 ? 1 : 0, Integer::sum);
                counts.merge("low-morale outpost-days", x.record().morale < 40 ? 1 : 0, Integer::sum);
                lowestMorale = Math.min(lowestMorale, x.record().morale);
            }
            final List<Factions.Change> posted = new ArrayList<>();
            final long o2 = System.nanoTime();
            Fates.dawn(state, content, (s, radius) -> Fates.chunksNear(owners, s, radius), day, posted::addAll);
            final long o3 = System.nanoTime();
            final long p0 = System.nanoTime();
            final Map<String, Map<String, Integer>> table = Pressure.compute(state, content, Pressure.owners, set.pressureChunks());
            pressureWorst = Math.max(pressureWorst, System.nanoTime() - p0);
            int pairs = 0;
            for (final Map<String, Integer> row : table.values())
            {
                pairs += row.size();
            }
            counts.merge("pressing pairs (most on one day)", pairs, Math::max);
            counts.merge("pressing pair-days", pairs, Integer::sum);
            counts.merge("faction changes posted by fates", posted.size(), Integer::sum);
            for (final Fates.Change c : Fates.drain())
            {
                fates.merge(c.kind() + (c.reason() == null ? "" : ":" + c.reason()), 1, Integer::sum);
                if ("abandoned".equals(c.kind()))
                {
                    abandonedIds.add(c.settlement());
                }
                if ("chartered".equals(c.kind()))
                {
                    final Settlement cs = state.settlement(c.settlement());
                    final OutpostRecord cr = Outposts.chartered(state, cs);
                    if (cr != null)
                    {
                        counts.merge(day <= PROVISIONED_DAYS ? "chartered while provisioned" : "chartered later", 1, Integer::sum);
                        counts.merge("days held before the charter (sum)", (int) (day - cr.foundedDay), Integer::sum);
                    }
                }
            }

            for (final Nation n : factions)
            {
                if (n.ended() || !Ministries.councilDay(n, day))
                {
                    continue;
                }
                final AiSites.Skip skip = AiSites.gate(state, content, n, set, day);
                if (skip != null)
                {
                    counts.merge("search skipped: " + skip.id(), 1, Integer::sum);
                    continue;
                }
                if (!AiSites.roll(sites, Founding.foundingReach(content, n, new Founding.Settings(0.3, 3000, 4, 0.3, 0.1, 7000)), n.id, day))
                {
                    counts.merge("search not rolled", 1, Integer::sum);
                    continue;
                }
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
                        job = new SiteSearch.Job(sites, AiSites.terrain(engine), builder.context(), AiSites.works(n), AiSites.marshal(n));
                    }
                    done = job != null && System.nanoTime() < deadline && job.step(deadline);
                    final long dt = System.nanoTime() - t0;
                    spent += dt;
                    worstSlice = Math.max(worstSlice, dt);
                    slices++;
                    t0 = System.nanoTime();
                }
                searches++;
                searchNanos += spent;
                worstSearch = Math.max(worstSearch, spent);
                final long today = day;
                final long f0 = System.nanoTime();
                final AiSites.Attempt a = AiSites.attempt(state, sites, job.ranked(), DIM, AiSites.terrain(engine), (site, purpose) -> {
                    final Outposts.Check ch = Outposts.check(state, content, n, site, set, world(engine, n), today);
                    return new AiSites.Tried(ch, ch.ok() ? Outposts.found(state, content, n, ch, site, purpose, today) : null);
                });
                worstFound = Math.max(worstFound, System.nanoTime() - f0);
                counts.merge("search " + a.outcome(), 1, Integer::sum);
                if (a.outpost() != null)
                {
                    counts.merge("founded", 1, Integer::sum);
                    founded.merge(n.government, 1, Integer::sum);
                    foundedBy.put(a.outpost().id, n.id);
                }
            }
            final long dawn = (o1 - o0) + (o3 - o2);
            outpostDawnTotal += dawn;
            outpostDawnWorst = Math.max(outpostDawnWorst, dawn);

            // Wall plans (OutpostWalls' estimate on the territory's chunk heights, design 7.1), before the simulated days build.
            for (final Settlement s : new ArrayList<>(state.settlements.values()))
            {
                final OutpostRecord r = Outposts.record(state, s);
                if (r != null && s.state != SettlementState.RUIN && (r.wall == null || (!built(r.wall) && wallSite(s, rules, set).buildingsHash() != r.wall.buildingsHash)))
                {
                    final long w0 = System.nanoTime();
                    r.wall = planWalls(state, rules, set, engine, land, s, r, day);
                    wallPlanWorst = Math.max(wallPlanWorst, System.nanoTime() - w0);
                    counts.merge("wall plans made", 1, Integer::sum);
                }
            }

            // Each settlement's simulated day (the server's slicer); outposts' days measured apart (economy and WallDay).
            long sim = 0;
            for (final Settlement s : new ArrayList<>(state.settlements.values()))
            {
                final boolean outpost = Outposts.isOutpost(s);
                final long w0 = System.nanoTime();
                WorldSim.catchUp(state, content, s, 30);
                if (outpost)
                {
                    sim += System.nanoTime() - w0;
                }
            }
            outpostSimTotal += sim;
            outpostSimWorst = Math.max(outpostSimWorst, sim);

            int standing = 0;
            for (final Nation n : factions)
            {
                standing += Outposts.outposts(state, n).size();
            }
            counts.merge("outpost-days", standing, Integer::sum);
            counts.merge("most standing at once", standing, Math::max);
        }

        // The end: where every founded outpost is.
        final Map<String, Integer> walls = new TreeMap<>();
        for (final Map.Entry<String, String> e : foundedBy.entrySet())
        {
            final Settlement s = state.settlement(e.getKey());
            if (s != null && s.state == SettlementState.RUIN)
            {
                counts.merge("ruins at the end", 1, Integer::sum);
                if (!abandonedIds.contains(s.id))
                {
                    counts.merge("silent ruins", 1, Integer::sum);
                }
            }
            else if (s != null && Outposts.isOutpost(s))
            {
                counts.merge("standing at the end", 1, Integer::sum);
                counts.merge(e.getValue().equals(s.nation) ? "held by the founder at the end" : "held by another faction at the end", 1, Integer::sum);
                final OutpostRecord r = Outposts.record(state, s);
                final int level = r == null || r.wall == null ? 0 : com.aexm.colonynations.outpost.wall.WallBuild.level(r.wall);
                walls.merge("level " + level + (r == null || r.wallStyle == null ? "" : " " + r.wallStyle), 1, Integer::sum);
                if (r != null && r.wall != null)
                {
                    counts.merge("wall plans at the end", 1, Integer::sum);
                    counts.merge("ok wall plans at the end", r.wall.ok() ? 1 : 0, Integer::sum);
                    int pieces = 0;
                    for (final WallPlan.Cell c : r.wall.loop)
                    {
                        pieces += c.built > 0 ? 1 : 0;
                    }
                    counts.merge("wall pieces built", pieces, Integer::sum);
                }
            }
            else if (s != null)
            {
                counts.merge("chartered at the end", 1, Integer::sum);
            }
            else
            {
                counts.merge("gone at the end", 1, Integer::sum);
            }
        }
        int roads = 0;
        for (final Nation n : factions)
        {
            roads += n.roads.size();
            counts.merge("factions ended", n.ended() ? 1 : 0, Integer::sum);
        }
        counts.put("faction roads", roads);
        counts.put("searches", searches);
        counts.put("search slices", slices);
        counts.put("lowest garrison morale", (int) Math.floor(lowestMorale));
        ms.put("search (mean)", searches == 0 ? 0 : round3(searchNanos / 1e6 / searches));
        ms.put("search (worst)", round3(worstSearch / 1e6));
        ms.put("search slice (worst)", round3(worstSlice / 1e6));
        ms.put("founding attempt (worst)", round3(worstFound / 1e6));
        ms.put("outpost dawn (mean day)", round3(outpostDawnTotal / 1e6 / days));
        ms.put("outpost dawn (worst day)", round3(outpostDawnWorst / 1e6));
        ms.put("pressure table (worst day)", round3(pressureWorst / 1e6));
        ms.put("wall plan (worst)", round3(wallPlanWorst / 1e6));
        ms.put("outposts' simulated days (mean day)", round3(outpostSimTotal / 1e6 / days));
        ms.put("outposts' simulated days (worst day)", round3(outpostSimWorst / 1e6));
        return new Report(counts, founded, fates, wars, walls, threat, ms);
    }

    /**
     * Forced wars (a soak choice): in faction order, each faction not at war declares {@code border_settlement} with the
     * casus belli {@code claim} on the nearest faction holding an outpost it could take ({@code Cession.target}), as far
     * as {@code maxActiveWars} allows.
     */
    private static void forceWars(final WorldState state, final Content content, final List<Nation> factions, final long day, final Wars.Settings cfg,
                                  final Map<String, Integer> wars)
    {
        for (final Nation a : factions)
        {
            if (a.ended() || Wars.atWar(state, a.id))
            {
                continue;
            }
            Nation best = null;
            double bestDistance = Double.MAX_VALUE;
            for (final Nation d : factions)
            {
                if (d == a || d.ended() || Wars.atWar(state, d.id) || Cession.target(state, Cession.BORDER_SETTLEMENT, day, a, d) == null)
                {
                    continue;
                }
                final Settlement ca = state.settlement(a.capital);
                final Settlement cd = state.settlement(d.capital);
                final double dist = ca == null || cd == null ? Double.MAX_VALUE : Math.hypot(ca.x - cd.x, ca.z - cd.z);
                if (dist < bestDistance)
                {
                    best = d;
                    bestDistance = dist;
                }
            }
            if (best == null)
            {
                wars.merge("forced: no target", 1, Integer::sum);
                continue;
            }
            Wars.addGrievance(state, content, a.id, best.id, "claim", day);
            final Wars.Declaration dec = Wars.declare(state, content, a, best, "claim", Cession.BORDER_SETTLEMENT, day, cfg, (k, x, y) -> true);
            wars.merge(dec.war() == null ? "forced refused: " + dec.refused() : "forced declared", 1, Integer::sum);
        }
    }

    /**
     * One threat run as {@code PowerService} does it (the index, then {@code ThreatDay.runFull}), worked out twice on the
     * same old records: without the outposts term (the module off, {@code Pressure.near} 0) and with it. The run with it
     * is kept. Returns "day D: P pairs pressed by outposts, mean +x, max +y, z pairs a level higher".
     */
    private static String threatDay(final WorldState state, final Content content, final TerritoryEngine engine, final long day, final Map<String, Double> ms)
    {
        final Map<String, Double> land = new HashMap<>();
        final int[] chunks = engine.map.counts();
        for (int i = 0; i < chunks.length; i++)
        {
            final String f = chunks[i] > 0 ? engine.map.faction(i) : null;
            if (f != null)
            {
                land.merge(f, (double) chunks[i], Double::sum);
            }
        }
        PowerDay.run(state, content, new PowerSources.Extras(Map.of(), land, List.of(), (id, e) -> { }), day);
        final Map<String, ThreatRecord> old = new LinkedHashMap<>(state.threats);
        final Outposts.Settings on = Outposts.settings;
        Outposts.settings = on.withEnabled(false);
        final Map<String, ThreatRecord> without = new HashMap<>();
        try
        {
            for (final List<ThreatRecord> list : ThreatDay.runFull(state, content, null, ThreatDay.Spies.NONE, day).all().values())
            {
                for (final ThreatRecord r : list)
                {
                    without.put(ThreatRecord.key(r.observer, r.source), r);
                }
            }
        }
        finally
        {
            Outposts.settings = on;
        }
        state.threats.clear();
        state.threats.putAll(old);
        final long t0 = System.nanoTime();
        final ThreatDay.Result with = ThreatDay.runFull(state, content, null, ThreatDay.Spies.NONE, day);
        ms.merge("threat run (worst)", round3((System.nanoTime() - t0) / 1e6), Math::max);
        int pressed = 0;
        int higher = 0;
        double sum = 0;
        double max = 0;
        for (final List<ThreatRecord> list : with.all().values())
        {
            for (final ThreatRecord r : list)
            {
                final ThreatRecord w = without.get(ThreatRecord.key(r.observer, r.source));
                if (w == null || Pressure.near(state, content, r.source, r.observer) <= 0)
                {
                    continue;
                }
                pressed++;
                final double delta = r.threat - w.threat;
                sum += delta;
                max = Math.max(max, delta);
                higher += r.level > w.level ? 1 : 0;
            }
        }
        return "day " + day + ": " + pressed + " pairs pressed by outposts, mean +" + round3(pressed == 0 ? 0 : sum / pressed) + ", max +" + round3(max) + ", "
            + higher + " a level higher";
    }

    private static double round3(final double v)
    {
        return Math.round(v * 1000) / 1000.0;
    }

    /** {@code OutpostWalls.built}: a plan with any piece standing. */
    private static boolean built(final WallPlan p)
    {
        for (final WallPlan.Cell c : p.loop)
        {
            if (c.built > 0)
            {
                return true;
            }
        }
        return false;
    }

    /** {@code OutpostWalls.site} for a simulated outpost: the footprint with the hub and its buildings marked. */
    private static WallSite wallSite(final Settlement s, final OutpostRulesDef rules, final Outposts.Settings set)
    {
        final WallSite site = WallSite.around(s.x >> 4, s.z >> 4, set.footprintChunks(), rules.wallCell);
        site.building(s.x, s.z);
        for (final BuildingRecord b : s.buildings)
        {
            if (b.dx != 0 || b.dz != 0)
            {
                site.building(s.x + b.dx, s.z + b.dz);
            }
        }
        return site;
    }

    /**
     * {@code OutpostWalls}' estimated plan without a server: the territory's per-chunk heights (an ocean chunk is water 2),
     * the planner run to the end, and the gates aimed as {@code OutpostWalls.finish} aims them (no road blocks are read on
     * an estimate). Chunks the territory has not sampled yet are sampled here with the soak's land.
     */
    private static WallPlan planWalls(final WorldState state, final OutpostRulesDef rules, final Outposts.Settings set, final TerritoryEngine engine,
                                      final TerritoryEngine.Sampler land, final Settlement s, final OutpostRecord r, final long day)
    {
        final WallSite site = wallSite(s, rules, set);
        final TerrainCache cache = engine.terrain;
        final TerrainRules terrainRules = engine.rules();
        for (int cz = site.minChunkZ(); cz <= site.maxChunkZ(); cz++)
        {
            for (int cx = site.minChunkX(); cx <= site.maxChunkX(); cx++)
            {
                if (!cache.sampled(cx, cz))
                {
                    land.sample(cx, cz, cache);
                }
                final int water = terrainRules.water(cache.rule(cx, cz)) == TerrainRules.WATER_OCEAN ? 2 : 0;
                site.chunk(cx, cz, cache.height(cx, cz), water);
            }
        }
        final WallPlanner planner = new WallPlanner(site.terrain()).run();
        final List<double[]> ends = new ArrayList<>();
        final Nation n = state.nation(s.nation);
        if (n != null && n.roads != null)
        {
            for (final FactionRoad road : n.roads)
            {
                if (road == null || !road.open(day) || (!s.id.equals(road.a) && !s.id.equals(road.b)))
                {
                    continue;
                }
                final Settlement other = state.settlement(s.id.equals(road.a) ? road.b : road.a);
                if (other != null)
                {
                    ends.add(new double[] {other.x + 0.5, other.z + 0.5});
                }
            }
        }
        final Settlement parent = state.settlement(r.parent);
        final double[] toParent = parent == null ? null : new double[] {parent.x + 0.5, parent.z + 0.5};
        final List<double[]> targets = site.targets(new double[] {s.x + 0.5, s.z + 0.5}, List.of(), ends, toParent);
        final WallPlan p = planner.plan(site.originX, site.originZ, site.cell, targets, rules.towerSpacing);
        p.day = day;
        p.buildingsHash = site.buildingsHash();
        p.real = false;
        p.gateTarget = !ends.isEmpty() ? "faction_road" : toParent != null ? "parent" : "none";
        return p;
    }

    /** The server's {@code OutpostService.world} without MineColonies (as {@code OutpostAiSoakTest}). */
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

    /** A capital of the valeborn culture at (x, z) with the given government (as {@code OutpostAiSoakTest}). */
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
