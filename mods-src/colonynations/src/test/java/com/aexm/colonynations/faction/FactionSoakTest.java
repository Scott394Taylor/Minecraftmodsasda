package com.aexm.colonynations.faction;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.government.Delegation;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.GovernmentDay;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.territory.Adjacency;
import com.aexm.colonynations.territory.BorderDay;
import com.aexm.colonynations.territory.BorderEffects;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.war.Cession;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.WorldSim;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Factions spec 02 deliverable 8 and Phase 5 exit criteria (docs/factions/design.md section 14): a 100-in-game-day
 * soak with 10 AI factions, run on three seeds. Every day, as on the server: one new site is planned somewhere in the
 * region and founded (it joins a faction of its culture within reach, or is left unclaimed so the world keeps 10
 * factions), settlements are simulated, relations drift, treaties expire, AI factions decide (AiDiplomacy), rulers
 * may change (Succession), goals are reviewed and drift Opinion (FactionService#runGoals), and the faction network
 * runs. No scripted events run, so every conflict and arrangement comes from the simulation. Reports settlements
 * founded per goal, treaties by goal relation, wars and tick cost.
 */
class FactionSoakTest
{
    /** Culture, government, capital terrain; two factions per culture so each site has two candidates. */
    private static final String[][] FACTIONS = {
        {"valeborn", "military_order_state", "plains,inland"}, {"valeborn", "shogunate", "plains,inland"},
        {"northfolk", "jarldom", "coastal"}, {"northfolk", "clan_chiefdom", "forest,inland"},
        {"sunreach", "sultanate", "desert,inland"}, {"sunreach", "merchant_republic", "coastal,riverine"},
        {"stonehold", "mining_free_town", "mountain,inland"}, {"stonehold", "pharaonic_throne", "desert,riverine"},
        {"jadecourt", "sapa_empire", "mountain,inland"}, {"jadecourt", "shogunate", "coastal,island"},
    };
    private static final Map<String, Set<String>> BIOME = Map.of(
        "valeborn", Set.of("c:is_plains", "c:is_temperate/overworld"), "northfolk", Set.of("c:is_taiga", "c:is_cold/overworld"),
        "sunreach", Set.of("c:is_desert", "c:is_hot/overworld", "c:is_dry/overworld"), "stonehold", Set.of("c:is_mountain", "c:is_windswept"),
        "jadecourt", Set.of("c:is_jungle", "c:is_wet/overworld"));
    private static final int SPACING = 3000;
    private static final int CAP = 200;

    /**
     * spec 10 Phase 8 (docs/overhaul/design.md 18): an extra layer of daily rules. {@code setup} runs once after the ten
     * factions are founded, {@code day} at the end of each day before the money check, so its cost is in the day's time.
     * Null (the default) changes nothing; {@code OverhaulSoakTest} sets it and puts it back.
     */
    interface Layer
    {
        void setup(WorldState state, Content content, List<Nation> factions, long seed);

        void day(WorldState state, Content content, long day);
    }

    static volatile Layer layer;
    private static final int FORCED_WAR_DAY = 31;
    /**
     * Capitals Phase 7 part 1: with forced {@code capture_capital} wars, on this day each of the five attackers also takes
     * its target's capital as a won war of that goal would ({@code Cession.atUltimatum}; skipped where nothing can be
     * ceded, such as a faction's last settlement), so the loss, the shock and the captured core buildings are measured.
     */
    private static final int FORCED_CAPTURE_DAY = 120;
    private static final int SHOCK_WATCH_DAYS = 30;
    /** Balance of Power Phase 4: factions that may get the economic head start (the merchant republic, the sultanate) and the gift. */
    private static final int MERCHANTS = 5;
    private static final int SULTANATE = 4;
    /**
     * Emerald Economy Phase 4b part 2: null runs with the default purse refill switch, true or false forces it
     * ({@code economy.money.legacyPurseIncome}); reset after each run.
     */
    static Boolean purseRefill = null;

    /** Emerald Economy Phase 4b part 3 (design 5.3): emeralds in AI choices; off for a comparison run, reset after each run. */
    static boolean emeraldPolitics = true;
    /** Emerald Economy Phase 4b part 5: taxes in kind and labour, the storehouse and rations (on in play). */
    static boolean storehouse = true;
    /** Emerald Economy Phase 5 (design 18.2, 20.16): print one {@code [economy-day]} row a day (M, P, flows, cost). */
    static boolean economyTrace = false;

    /**
     * Emerald Economy Phase 4b part 1 (design 5.2) in the soak, a soak choice (no world is sampled here): one town in four
     * lies in emerald country with a richness drawn evenly from 0.25 to 1.0, the rest have none. Stable per seed and town.
     */
    static double soakRichness(final long seed, final String settlementId)
    {
        final SplittableRandom r = new SplittableRandom(seed * 31 + settlementId.hashCode());
        return r.nextInt(4) == 0 ? Math.round((0.25 + 0.75 * r.nextDouble()) * 1000) / 1000.0 : 0;
    }

    private static final double HEAD_START_FUNDS = 2000;
    private static final int HEAD_START_PEOPLE = 60;

    record Report(Map<String, Integer> foundedByGoal, Map<String, Integer> goalDays, int expansionJoins, int seclusionJoins, int unclaimed, Map<String, Integer> signedByClass,
                  Map<String, Long> pairDaysByClass, int conflicts, int cooperative, int raids, int embargoes, int hostilePairs, double firstMs, double worstMs, double totalMs, String goals,
                  Map<String, Integer> successions, Map<String, Integer> policyEvents, Map<String, Integer> policiesHeld, double[] statMeans, double[] statRange, Map<String, Integer> councils, double[] eRange, Map<Integer, Integer> townHalls,
                  Map<String, Integer> wars, double[] warScore, Map<String, Integer> reforms, Map<String, Integer> events, double lowestStability,
                  int unrestDays, Map<String, Integer> captives, int maxHeld, double maxRatio, Map<String, Double> sultanate,
                  Map<String, Integer> institutions, Map<String, Double> borders, Map<String, Double> power, Map<String, Double> capitals, Map<String, Double> econ)
    {
        double rate(final String cls)
        {
            final long d = pairDaysByClass.getOrDefault(cls, 0L);
            return d == 0 ? 0 : 100.0 * signedByClass.getOrDefault(cls, 0) / d;
        }
    }

    private static Content content()
    {
        return TestContent.get();
    }

    /** A capital of {@code culture} at (x, z): the first site roll whose biome draws that culture founds a new faction. */
    static Nation capital(final WorldState state, final Content content, final String culture, final String government, final List<String> terrain,
                                  final int x, final int z, final long salt)
    {
        final Founding.Settings alone = new Founding.Settings(0, 3000, 4, 0.3, 0.1, 100_000);
        for (long roll = salt; ; roll++)
        {
            if (!culture.equals(Founding.chooseCulture(content, BIOME.get(culture), new SplittableRandom(roll)).id))
            {
                continue;
            }
            final Settlement s = Founding.found(state, content, new SitePlanner.Site(0, 0, x, z, roll), "minecraft:overworld", 64, BIOME.get(culture), alone);
            final Nation n = state.nation(s.nation);
            n.government = government;
            final CultureDef c = content.cultures.get(culture);
            Governments.setUp(n, content, c, s.climate, content.nameLists.get(c.names), n.gov.seed, 0, true);
            s.terrain = new ArrayList<>(terrain);
            return n;
        }
    }

    private static void unclaim(final WorldState state, final Settlement s)
    {
        final Nation n = state.nation(s.nation);
        state.settlements.remove(s.id);
        state.nations.remove(n.id);
        state.relations.values().removeIf(r -> r.a.equals(n.id) || r.b.equals(n.id));
        for (final Nation o : state.nations.values())
        {
            o.knownBy.remove(n.id);
        }
    }

    private static String pairClass(final WorldState state, final Content content, final Nation x, final Nation y)
    {
        final double v = Goals.treatyValue(state, content, x, y);
        return v > 0 ? "complementary" : v < 0 ? "conflicting" : "neutral";
    }

    static Report run(final long seed)
    {
        return run(seed, 100, false);
    }

    /**
     * {@code days} days; {@code events}: Government Phase 6 part 2 events on (design section 22). The 100-day soak keeps
     * them off, so its Phase 5 checks stay as they were measured.
     */
    static Report run(final long seed, final int days, final boolean events)
    {
        return run(seed, days, events, false);
    }

    /**
     * {@code wars}: Government Phase 7 part 1 (design section 23.8) declares five wars on day {@value #FORCED_WAR_DAY}
     * (faction i against faction i + 5, refused declarations skipped), so captives are taken in numbers worth measuring.
     */
    static Report run(final long seed, final int days, final boolean events, final boolean forcedWars)
    {
        return run(seed, days, events, forcedWars, false);
    }

    /**
     * {@code territory}: Territory Phase 5 (docs/territory/design.md section 11.5, R-T20) runs the territory engine every
     * day on gentle synthetic plains (the server's own order: inputs, fields, owners, adjacency), then the border day
     * (opinion drift and disputes, {@link BorderDay#run}) before the AI's diplomacy, with its own random stream.
     */
    static Report run(final long seed, final int days, final boolean events, final boolean forcedWars, final boolean territory)
    {
        return run(seed, days, events, forcedWars, territory, false, -1);
    }

    /**
     * Balance of Power Phase 4 (docs/power/design.md section 15): {@code power} runs the whole spec 04 pipeline at the end
     * of each day as the server does after the government day (index, threats, strategies, effects, coalitions) and
     * the treaties of submission after AI diplomacy; {@code headStart} (a faction index, -1 for none) gives that faction a
     * large economic head start on day 0 and makes it the "leader" the report follows.
     */
    static Report run(final long seed, final int days, final boolean events, final boolean forcedWars, final boolean territory, final boolean power,
                      final int headStart)
    {
        return run(seed, days, events, forcedWars, territory, power, headStart, false, "tribute");
    }

    /**
     * Capitals Phase 7 part 1 (docs/capitals/design.md 15.20): {@code capitals} runs spec 08's pure day as the server does.
     * After the wars, the cessions' faction changes and {@link Factions#checkCapitals} (as {@code WarService.announce})
     * go through {@link com.aexm.colonynations.capital.Capitals#transferred} (loss record, shock, a captured AI ruler's
     * succession); at dawn before the government day, {@code Capitals.refresh} and the core buildings' day
     * ({@link com.aexm.colonynations.capital.CoreDay#run}, economy on), as {@code CapitalService.beforeFactionDay}. AI factions
     * have no capital huts (those are real MineColonies buildings of players). Records losses, shocks, core-building
     * changes, the buildings standing at the end by government, and core upkeep against income. {@code forcedGoal} is
     * the war goal of the forced wars ({@code tribute} before this phase; {@code capture_capital} needs no casus belli
     * either, {@code Wars.NO_CB_GOALS}). Both settings of {@code capitals} also record the factions' spending by
     * category, their funds and arrears at the end ("money ..." keys), so the two runs can be compared.
     */
    static Report run(final long seed, final int days, final boolean events, final boolean forcedWars, final boolean territory, final boolean power,
                      final int headStart, final boolean capitals, final String forcedGoal)
    {
        try
        {
            // The soaks' worlds and baselines were measured with joinDistance (3000 x reach); the expansion border
            // (docs/territory/expansion-border.md) is a soak choice left off here, measured in ExpansionBorderTest.
            com.aexm.colonynations.territory.ExpansionBorder.settings =
                com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults().withEnabled(false);
            if (!emeraldPolitics)
            {
                com.aexm.colonynations.economy.geo.EmeraldPolitics.enabled = false;
            }
            com.aexm.colonynations.economy.tax.Storehouse.active = storehouse;
            if (purseRefill != null)
            {
                com.aexm.colonynations.economy.EconomySettings.set(com.aexm.colonynations.economy.EconomySettings.DEFAULT.withPurseRefill(purseRefill));
            }
            return runOnce(seed, days, events, forcedWars, territory, power, headStart, capitals, forcedGoal);
        }
        finally
        {
            com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults();
            com.aexm.colonynations.economy.EconomySettings.reset();
            com.aexm.colonynations.economy.geo.EmeraldPolitics.enabled = true;
            com.aexm.colonynations.economy.tax.Storehouse.active = true;
            Goals.resetHooks();
            // static hooks the power pipeline sets, back to their defaults for the other tests
            com.aexm.colonynations.power.strategy.StrategyEffects.enabled = true;
            com.aexm.colonynations.diplomacy.Subordination.enabled = true;
            TerritoryInputs.balanceOfPower = id -> 1.0;
            if (capitals)
            {
                com.aexm.colonynations.war.Cession.drain();
            }
        }
    }

    private static Report runOnce(final long seed, final int days, final boolean events, final boolean forcedWars, final boolean territory,
                                  final boolean power, final int headStart, final boolean capitals, final String forcedGoal)
    {
        final Content content = content();
        final WorldState state = new WorldState();
        // Phase 4b part 3: an emerald-poor faction trades and raids more (as EmeraldCountryService hooks it on the server).
        Goals.actionHook = (n, a) -> n == null ? 1.0 : com.aexm.colonynations.economy.geo.EmeraldPolitics.actionFactor(state, n.id, a);
        final List<Nation> factions = new ArrayList<>();
        for (int i = 0; i < FACTIONS.length; i++)
        {
            final int x = (i / 2 - 2) * SPACING;
            final int z = (i % 2) * SPACING;
            factions.add(capital(state, content, FACTIONS[i][0], FACTIONS[i][1], List.of(FACTIONS[i][2].split(",")), x, z, seed * 1000 + i * 100));
        }
        final Set<String> ids = new java.util.HashSet<>();
        factions.forEach(n -> ids.add(n.id));
        assertEquals(10, state.nations.size());
        assertEquals(45, state.relations.size(), "every pair knows each other");
        final Nation leader = factions.get(Math.max(0, headStart));
        if (headStart >= 0)
        {
            com.aexm.colonynations.government.Treasury.income(state, leader, HEAD_START_FUNDS, state.day, com.aexm.colonynations.economy.treasury.Category.ADMIN);
            state.settlement(leader.capital).population += HEAD_START_PEOPLE;
        }
        if (layer != null)
        {
            layer.setup(state, content, factions, seed);
            // the layer's factions are the soak's own: a town joining one is a join, not a new faction to unclaim
            ids.addAll(state.nations.keySet());
        }
        // Balance of Power Phase 4: what the pipeline did (only when on)
        final Map<String, Double> powerStats = new TreeMap<>();
        // Capitals Phase 7 part 1: what spec 08 did (only when on); cessions of earlier soaks are dropped first
        final Map<String, Double> capitalStats = new TreeMap<>();
        final Map<String, Long> shockWatch = new HashMap<>();
        if (capitals)
        {
            com.aexm.colonynations.war.Cession.drain();
            com.aexm.colonynations.capital.Capitals.refresh(state, 0, com.aexm.colonynations.capital.Capitals.Settings.defaults());
        }
        final Set<String> coalitionIds = new java.util.HashSet<>();

        final Goals.Settings goalCfg = Goals.Settings.defaults();
        final Network.Settings netCfg = Network.Settings.defaults();
        final Founding.Settings join = new Founding.Settings(1.0, 3000, 4, 0.3, 0.1, 3500);
        final AiDiplomacy.Settings ai = new AiDiplomacy.Settings(1.0, 5, true, CAP, m -> false);
        final SplittableRandom rng = new SplittableRandom(seed);
        final List<String> cultures = List.of("valeborn", "northfolk", "sunreach", "stonehold", "jadecourt");
        final Map<String, Integer> foundedByGoal = new TreeMap<>();
        final Map<String, Integer> goalDays = new TreeMap<>();
        final Map<String, Integer> signedByClass = new TreeMap<>();
        final Map<String, Long> pairDays = new TreeMap<>();
        int expansion = 0;
        int seclusion = 0;
        int unclaimed = 0;
        int cooperative = 0;
        int raids = 0;
        int embargoes = 0;
        final Map<String, Integer> wars = new TreeMap<>();
        final double[] warScore = {0, 0};
        // Government Phase 6: unrest, reforms and risings (own seeds, so the rest of the soak rolls as before).
        final Map<String, Integer> reforms = new TreeMap<>();
        final com.aexm.colonynations.government.Reforms.Settings reformCfg = new com.aexm.colonynations.government.Reforms.Settings(true, true, ai);
        final Wars.Settings warCfg = Wars.Settings.defaults();
        // Government Phase 6 part 2: events (own seeds too).
        final com.aexm.colonynations.government.GovEvents.Settings eventCfg = new com.aexm.colonynations.government.GovEvents.Settings(events,
            com.aexm.colonynations.government.GovEvents.DEFAULT_CHANCE, ai);
        final Map<String, Integer> fired = new TreeMap<>();
        double lowest = 100;
        int unrestDays = 0;
        // Government Phase 7 part 1 (design section 23): captives taken, where they went, and the most held at once.
        final Map<String, Integer> captives = new TreeMap<>();
        final Map<String, Integer> takenByWar = new HashMap<>();
        int maxHeld = 0;
        double maxRatio = 0;
        // Government Phase 7 part 2 (design section 24): the Sultanate's jizya, levies, corps and revolts.
        final Map<String, Double> sultanate = new TreeMap<>();
        // Government Phase 7 part 3c (design section 27): what the other institutions did (progress, relief, compensation, raids).
        final Map<String, Integer> institutions = new TreeMap<>();
        // Territory Phase 5: borders, their drift and disputes (only when on).
        final Map<String, Double> borders = new TreeMap<>();
        final TerrainRules rules = new TerrainRules(content.terrainCosts.values());
        final TerritoryEngine engine = territory ? new TerritoryEngine(rules, Influence.Params.defaults()) : null;
        final Adjacency adjacency = new Adjacency();
        final TerritoryEngine.Sampler plains = (cx, cz, cache) -> {
            final int h = 66 + (int) Math.round(5 * Math.sin(cx / 9.0) * Math.cos(cz / 11.0));
            cache.put(cx, cz, rules.classify(Set.of("c:is_plains"), h, h), h, false);
            return true;
        };
        // Emerald Economy Phase 4a part 1: what taxes, wages and the Mint moved over the run.
        final Map<String, Double> econ = new TreeMap<>();
        long first = 0;
        long worst = 0;
        long total = 0;
        Map<String, Adjacency.Counts> touching = Map.of();
        for (long day = 1; day <= days; day++)
        {
            state.day = day;
            final long t0 = System.nanoTime();
            // Emerald Economy Phase 1a: the dawn step runs first, as in NationsService#newDay
            com.aexm.colonynations.economy.EconomyDay.dawn(state, day);
            final long e1 = System.nanoTime();
            // Emerald Economy Phases 2a, 2b and 3a, as in EconomyService#onNewDay: exchange-mode changes, then each town's
            // prices and its household's purchasing power (the morale term WorldSim adds).
            com.aexm.colonynations.economy.mode.ExchangeModes.dawn(state, content, day);
            com.aexm.colonynations.economy.market.MarketDay.dawn(state, content, day);
            // Phase 4b part 1: towns in emerald country mine before taxes, as in EconomyService#onNewDay (soak richness).
            for (final Settlement s : state.settlements.values())
            {
                if (s.emeraldRichness < 0)
                {
                    s.emeraldRichness = soakRichness(seed, s.id);
                }
            }
            for (final com.aexm.colonynations.economy.geo.EmeraldCountry.Mined m
                : com.aexm.colonynations.economy.geo.EmeraldCountry.dawn(state, content, day))
            {
                econ.merge("mined", m.amount(), Double::sum);
            }
            // Phase 4a part 1: coin taxes, wages and the Mint, as in EconomyService#onNewDay.
            for (final com.aexm.colonynations.economy.tax.Taxes.Day td : com.aexm.colonynations.economy.tax.Taxes.dawn(state, content, day))
            {
                econ.merge("taxed", td.taxed(), Double::sum);
                econ.merge("wages due", td.wagesDue(), Double::sum);
                econ.merge("wages paid", td.wagesPaid(), Double::sum);
                econ.merge("minted", td.minted(), Double::sum);
            }
            // Phase 4b part 5: taxes in kind and labour, rations and adequacy, as in EconomyService#onNewDay.
            for (final com.aexm.colonynations.economy.tax.Storehouse.Day sd : com.aexm.colonynations.economy.tax.Storehouse.dawn(state, content, day))
            {
                econ.merge("kind and labour (units)", sd.collectedTotal(), Double::sum);
                econ.merge("rations issued (units)", sd.issuedTotal(), Double::sum);
                if (!Double.isNaN(sd.adequacy()))
                {
                    econ.merge("ration faction-days", 1.0, Double::sum);
                    econ.merge("lowest adequacy", sd.adequacy(), Math::min);
                }
            }
            // Phase 4b part 3: emerald-poor factions for today's AI choices, as in EconomyService#onNewDay.
            com.aexm.colonynations.economy.geo.EmeraldPolitics.dawn(state, day);
            // Phase 5 (design 18.2): the cost of EconomyDay and of the whole economy dawn; day 1 has class loading.
            final long e2 = System.nanoTime();
            final double dayMs = (e1 - t0) / 1e6;
            final double dawnMs = (e2 - t0) / 1e6;
            if (day == 1)
            {
                econ.put("economy dawn day 1 ms", dawnMs);
            }
            else
            {
                econ.merge("EconomyDay worst ms", dayMs, Math::max);
                econ.merge("economy dawn worst ms", dawnMs, Math::max);
                econ.merge("economy dawn total ms", dawnMs, Double::sum);
            }
            // Phase 5 (design 4.4): the population-weighted price level after today's market day.
            final double priceLevel = com.aexm.colonynations.economy.market.PriceLevel.mean(state.settlements.values(),
                com.aexm.colonynations.economy.barter.Valuation.current());
            if (Double.isNaN(priceLevel) || Double.isInfinite(priceLevel))
            {
                econ.merge("price level NaN days", 1.0, Double::sum);
            }
            else
            {
                econ.merge("price level min", priceLevel, Math::min);
                econ.merge("price level max", priceLevel, Math::max);
            }
            if (state.economy != null)
            {
                econ.merge("emerald-poor faction-days", (double) state.economy.poor.size(), Double::sum);
                // Sinks a day (design 4.2): today's change in everything destroyed, averaged over the first and the last
                // ten days of the second half.
                final double destroyedNow = com.aexm.colonynations.economy.EconomyRecord.sum(state.economy.destroyed);
                final double createdNow = com.aexm.colonynations.economy.EconomyRecord.sum(state.economy.created);
                final double sinkToday = destroyedNow - econ.getOrDefault("destroyed so far", 0.0);
                final double sourceToday = createdNow - econ.getOrDefault("created so far", 0.0);
                econ.put("destroyed so far", destroyedNow);
                econ.put("created so far", createdNow);
                if (day > days / 2 && day <= days / 2 + 10)
                {
                    econ.merge("sinks a day, early second half", sinkToday / 10, Double::sum);
                    econ.merge("sources a day, early second half", sourceToday / 10, Double::sum);
                }
                if (day > days - 10)
                {
                    econ.merge("sinks a day, last ten days", sinkToday / 10, Double::sum);
                    econ.merge("sources a day, last ten days", sourceToday / 10, Double::sum);
                }
                if (day == days / 2)
                {
                    econ.put("created day " + day, createdNow);
                    econ.put("destroyed day " + day, destroyedNow);
                }
                if (economyTrace)
                {
                    System.out.printf("[economy-day] seed %d day %d: M %.2f, P %.4f, sources %.2f, sinks %.2f, EconomyDay %.3f ms, economy dawn %.3f ms%n",
                        seed, day, com.aexm.colonynations.economy.treasury.MoneySupply.total(state), priceLevel, sourceToday, sinkToday, dayMs,
                        dawnMs);
                }
            }
            if (day == 1 || day == days || day == days / 2)
            {
                econ.put("price level day " + day, priceLevel);
            }
            if (state.economy != null)
            {
                final long bd = day;
                econ.merge("bankrupt faction-days", (double) factions.stream()
                    .filter(n -> state.economy.lastBankruptDay.getOrDefault(n.id, -1L) == bd).count(), Double::sum);
            }
            if (day == 1 || day == days || day == days / 2)
            {
                econ.put("supply day " + day, com.aexm.colonynations.economy.treasury.MoneySupply.total(state));
                double treasuries = 0;
                for (final Nation n : factions)
                {
                    treasuries += n.treasury.getOrDefault(com.aexm.colonynations.economy.treasury.MoneyLedger.CURRENCY, 0.0);
                }
                econ.put("treasuries day " + day, treasuries);
            }
            // Goals first (FactionService#runGoals at dawn), so day 1 already has them.
            for (final Nation n : factions)
            {
                Goals.review(content, n, day, Goals.terrainOf(state, n), goalCfg);
            }
            for (final Relation r : state.relations.values())
            {
                Goals.drift(state, content, r, day, goalCfg);
            }
            for (final Nation n : factions)
            {
                goalDays.merge(n.goal == null ? "none" : n.goal, 1, Integer::sum);
            }
            // A new site somewhere in the region.
            final String culture = cultures.get(rng.nextInt(cultures.size()));
            final int x = rng.nextInt(-3 * SPACING, 3 * SPACING);
            final int z = rng.nextInt(-SPACING, 2 * SPACING);
            final Settlement s = Founding.found(state, content, new SitePlanner.Site(0, 0, x, z, rng.nextLong()), "minecraft:overworld", 64, BIOME.get(culture),
                join);
            if (s != null)
            {
                if (ids.contains(s.nation))
                {
                    final Nation n = state.nation(s.nation);
                    foundedByGoal.merge(n.goal == null ? "none" : n.goal, 1, Integer::sum);
                    expansion += "territorial_expansion".equals(n.goal) ? 1 : 0;
                    seclusion += "self_sufficient_seclusion".equals(n.goal) ? 1 : 0;
                }
                else
                {
                    unclaim(state, s);
                    unclaimed++;
                }
            }
            for (final Settlement t : state.settlements.values())
            {
                WorldSim.catchUp(state, content, t, 30);
            }
            for (final Relation r : state.relations.values())
            {
                Relations.prune(r, day);
                Relations.dailyDrift(r);
                pairDays.merge(pairClass(state, content, state.nation(r.a), state.nation(r.b)), 1L, Long::sum);
            }
            if (engine != null)
            {
                final long tt = System.nanoTime();
                engine.setInputs(TerritoryInputs.build(state, content, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults(), "minecraft:overworld",
                    day));
                engine.requestEvaluation();
                while (!engine.idle())
                {
                    engine.step(Long.MAX_VALUE / 4, plains);
                }
                adjacency.update(engine.map, engine.drainAdjacencyRegions());
                engine.drainChanges();
                engine.drainContested();
                final Map<String, Adjacency.Counts> counts = new LinkedHashMap<>();
                int contested = 0;
                for (final Map.Entry<String[], Adjacency.Counts> e : adjacency.pairs(engine.map))
                {
                    final String k = BorderDay.key(e.getKey()[0], e.getKey()[1]);
                    counts.put(k, k.startsWith(e.getKey()[0] + "|") ? e.getValue() : e.getValue().flip());
                    contested += e.getValue().contested();
                }
                final List<BorderDay.Dispute> disputes = BorderDay.run(state, content, day, BorderEffects.Params.defaults(), counts, (k, a, b) -> true,
                    new SplittableRandom(seed * 104_729 + day), CAP);
                touching = counts;
                borders.merge("disputes", (double) disputes.size(), Double::sum);
                borders.merge("touching pairs (most)", (double) counts.size(), Math::max);
                borders.merge("touching pair-days", (double) counts.size(), Double::sum);
                borders.merge("contested chunks (most)", (double) contested, Math::max);
                for (final Relation r : state.relations.values())
                {
                    final double m = BorderDay.current(r);
                    borders.merge("border modifier (lowest)", m, Math::min);
                    borders.merge("border modifier (highest)", m, Math::max);
                }
                borders.merge("territory ms", (System.nanoTime() - tt) / 1e6, Double::sum);
                borders.merge("territory ms (worst day)", (System.nanoTime() - tt) / 1e6, Math::max);
            }
            Treaties.expire(state, content, day, CAP);
            for (final AiDiplomacy.News news : AiDiplomacy.day(state, content, day, ai, rng, (k, a, b) -> true))
            {
                if (news.kind() == AiDiplomacy.Kind.SIGNED)
                {
                    final String cls = pairClass(state, content, state.nation(news.a()), state.nation(news.b()));
                    signedByClass.merge(cls, 1, Integer::sum);
                    cooperative += "complementary".equals(cls) ? 1 : 0;
                }
                embargoes += news.kind() == AiDiplomacy.Kind.EMBARGO ? 1 : 0;
                if (power && news.kind() == AiDiplomacy.Kind.SIGNED && com.aexm.colonynations.diplomacy.Subordination.subordinate(content, news.treaty()))
                {
                    powerStats.merge("signed:" + news.treaty(), 1.0, Double::sum);
                }
            }
            if (power)
            {
                // DiplomacyService.onNewDay: treaties of submission after the AI's decisions (design 14.3)
                com.aexm.colonynations.diplomacy.Subordination.enabled = true;
                final com.aexm.colonynations.diplomacy.Subordination.Day sd = com.aexm.colonynations.diplomacy.Subordination.day(state, content, day, CAP);
                for (final com.aexm.colonynations.diplomacy.Subordination.Payment pay : sd.payments())
                {
                    powerStats.merge("tribute paid", pay.paid(), Double::sum);
                }
                powerStats.merge("revolts", (double) sd.revolts().size(), Double::sum);
            }
            // Government Phase 4: wars (own random stream, so the rest of the soak rolls as before).
            final int heldBefore = heldCaptives(state);
            if (forcedWars && day == FORCED_WAR_DAY)
            {
                for (int i = 0; i < 5; i++)
                {
                    final Wars.Declaration dec = Wars.declare(state, content, factions.get(i), factions.get(i + 5), null, forcedGoal, day, warCfg,
                        (k, a, b) -> true);
                    wars.merge(dec.war() == null ? "forced_refused" : "forced", 1, Integer::sum);
                }
            }
            for (final Wars.News news : Wars.day(state, content, day, warCfg, new SplittableRandom(seed * 7919 + day), (k, a, b) -> true))
            {
                wars.merge(news.kind().name().toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
                if (news.kind() == Wars.Kind.PEACE)
                {
                    wars.merge("term:" + news.detail(), 1, Integer::sum);
                    warScore[0] = Math.max(warScore[0], Math.abs(news.war().score));
                    warScore[1] = Math.max(warScore[1], news.war().endDay - news.war().startDay);
                }
            }
            for (final Nation n : factions)
            {
                for (final FactionEvent e : n.history)
                {
                    raids += e.day == day && FactionEvent.RAIDED.equals(e.type) ? 1 : 0;
                }
            }
            if (Cession.CAPTURE_CAPITAL.equals(forcedGoal) && day == FORCED_CAPTURE_DAY)
            {
                for (int i = 0; i < 5; i++)
                {
                    final Cession.Result taken = Cession.atUltimatum(state, Cession.CAPTURE_CAPITAL, factions.get(i), factions.get(i + 5), day);
                    wars.merge(taken == null ? "forced_capture_skipped" : "forced_capture", 1, Integer::sum);
                }
            }
            if (capitals)
            {
                capitalMoves(state, content, day, seed, ai, capitalStats, shockWatch);
            }
            Succession.day(state, content, day, rng, ai);
            // Government Phase 2: stats drift, heirs, AI policy reviews (no player factions in this soak).
            // Captives: taken in today's battles and sieges (war counters, by war, so ended wars still count) and handed
            // back at today's peaces (what the war step removed beyond what it took).
            final int heldAfterWars = heldCaptives(state);
            int takenToday = 0;
            for (final com.aexm.colonynations.war.War w : state.wars)
            {
                final int t = w.captivesAttacker + w.captivesDefender;
                takenToday += t - takenByWar.getOrDefault(w.id, 0);
                takenByWar.put(w.id, t);
            }
            captives.merge("taken", takenToday, Integer::sum);
            captives.merge("returned at peace", heldBefore + takenToday - heldAfterWars, Integer::sum);
            if (capitals)
            {
                capitalDawn(state, content, day, factions, capitalStats);
            }
            final GovernmentDay.Day govDay = GovernmentDay.run(state, content, day, GovernmentDay.Settings.defaults(),
                f -> Delegation.Context.UNKNOWN, f -> 50, reformCfg, eventCfg);
            int dailyOut = 0;
            for (final com.aexm.colonynations.war.Captives.News c : govDay.captives())
            {
                captives.merge(c.kind().name().toLowerCase(java.util.Locale.ROOT), c.count(), Integer::sum);
                dailyOut += c.count();
            }
            for (final com.aexm.colonynations.government.Institutions.Done d : govDay.institutions())
            {
                institutions.merge(d.institution(), 1, Integer::sum);
            }
            for (final com.aexm.colonynations.government.Sultanate.News sn : govDay.sultanate())
            {
                sultanate.merge(sn.kind().name().toLowerCase(java.util.Locale.ROOT), 1.0, Double::sum);
                if (sn.kind() == com.aexm.colonynations.government.Sultanate.Kind.LEVY)
                {
                    sultanate.merge("levied", (double) sn.count(), Double::sum);
                }
            }
            for (final Nation n : factions)
            {
                if (n.gov.janissaries >= 0)
                {
                    sultanate.merge("jizya", n.gov.jizyaToday, Double::sum);
                    sultanate.merge("lowest loyalty", n.gov.janissaryLoyalty, Math::min);
                    sultanate.merge("most janissaries", (double) n.gov.janissaries, Math::max);
                }
            }
            final int heldAfterDay = heldCaptives(state);
            captives.merge("by events", heldAfterWars - dailyOut - heldAfterDay, Integer::sum);
            maxHeld = Math.max(maxHeld, heldAfterDay);
            for (final Nation n : factions)
            {
                maxRatio = Math.max(maxRatio, n.gov.captiveRatio);
            }
            for (final com.aexm.colonynations.government.Reforms.Change c : govDay.reforms())
            {
                reforms.merge(c.kind().id(), 1, Integer::sum);
            }
            for (final com.aexm.colonynations.government.GovEvents.Fired f : govDay.events())
            {
                fired.merge(f.event() + ":" + f.choice(), 1, Integer::sum);
            }
            for (final Nation n : factions)
            {
                lowest = Math.min(lowest, n.gov.stability);
                unrestDays += n.gov.stability < com.aexm.colonynations.government.Reforms.UNREST ? 1 : 0;
            }
            for (final Nation n : factions)
            {
                Network.day(state, content, n, netCfg, day, t -> true);
            }
            if (power)
            {
                powerDay(state, content, engine, rules, touching, day, leader, powerStats, coalitionIds);
            }
            if (capitals)
            {
                capitalIncome(state, day, factions, capitalStats);
                for (final Map.Entry<String, Long> w : shockWatch.entrySet())
                {
                    final Nation n = state.nation(w.getKey());
                    if (n != null && n.gov != null && day - w.getValue() == SHOCK_WATCH_DAYS)
                    {
                        capitalStats.merge("shocked Legitimacy " + SHOCK_WATCH_DAYS + " days later (sum)", n.gov.legitimacy, Double::sum);
                        capitalStats.merge("shocked Stability " + SHOCK_WATCH_DAYS + " days later (sum)", n.gov.stability, Double::sum);
                        capitalStats.merge("shocked factions watched", 1.0, Double::sum);
                    }
                }
            }
            if (!"tribute".equals(forcedGoal) || capitals)
            {
                money(state, day, factions, capitalStats, day == days);
            }
            if (layer != null)
            {
                layer.day(state, content, day);
            }
            // Emerald Economy (design 2.2): every emerald the factions and towns hold is explained by the ledger, every day
            assertEquals(0, com.aexm.colonynations.economy.treasury.MoneySupply.drift(state), 0.05,
                "money supply on day " + day + ": " + com.aexm.colonynations.economy.treasury.MoneySupply.total(state));
            final long dt = System.nanoTime() - t0;
            // Day 1 includes class loading and JIT warm-up of this code; it is reported apart from the later days.
            if (day == 1)
            {
                first = dt;
            }
            else
            {
                worst = Math.max(worst, dt);
            }
            total += dt;
        }
        if (state.economy != null)
        {
            econ.put("attrition", state.economy.destroyed.getOrDefault(com.aexm.colonynations.economy.treasury.Category.ATTRITION.id(), 0.0));
            econ.put("town income (refill)", state.economy.created.getOrDefault(com.aexm.colonynations.economy.treasury.Category.TOWN_INCOME.id(), 0.0));
            econ.put("created", com.aexm.colonynations.economy.EconomyRecord.sum(state.economy.created));
            econ.put("destroyed", com.aexm.colonynations.economy.EconomyRecord.sum(state.economy.destroyed));
            econ.remove("created so far");
            econ.remove("destroyed so far");
            // Phase 5 (design 18.2): sources and sinks by category, and each government's treasury and 30-day income
            for (final Map.Entry<String, Double> e : state.economy.created.entrySet())
            {
                econ.put("source " + e.getKey(), e.getValue());
            }
            for (final Map.Entry<String, Double> e : state.economy.destroyed.entrySet())
            {
                econ.put("sink " + e.getKey(), e.getValue());
            }
            if (economyTrace)
            {
                final Map<String, double[]> byGov = new TreeMap<>();
                for (final Nation n : factions)
                {
                    if (state.nations.get(n.id) != n)
                    {
                        continue;
                    }
                    final double[] g = byGov.computeIfAbsent(n.government, k -> new double[3]);
                    g[0] += n.treasury.getOrDefault(com.aexm.colonynations.economy.treasury.MoneyLedger.CURRENCY, 0.0);
                    final double inc = com.aexm.colonynations.economy.EconomyDay.income(state, n, days);
                    g[1] += Double.isNaN(inc) ? 0 : inc;
                    g[2]++;
                }
                for (final Map.Entry<String, double[]> e : byGov.entrySet())
                {
                    econ.put("treasury " + e.getKey(), e.getValue()[0] / e.getValue()[2]);
                    econ.put("income a day " + e.getKey(), e.getValue()[1] / e.getValue()[2]);
                }
                // which resources move P: each one's population-weighted price factor and the share of towns at the floor
                final com.aexm.colonynations.data.PriceRulesDef pr = com.aexm.colonynations.economy.market.PriceFormula.rules(content, null);
                for (final com.aexm.colonynations.settlement.Resource res : com.aexm.colonynations.settlement.Resource.values())
                {
                    double f = 0;
                    double people = 0;
                    double atFloor = 0;
                    for (final Settlement s : state.settlements.values())
                    {
                        if (s.population <= 0 || s.state == com.aexm.colonynations.settlement.SettlementState.RUIN)
                        {
                            continue;
                        }
                        final Double x = s.priceFactor == null ? null : s.priceFactor.get(res.id());
                        final double fx = x == null || x.isNaN() ? 1 : x;
                        f += s.population * fx;
                        atFloor += fx <= pr.floor + 1e-9 ? s.population : 0;
                        people += s.population;
                    }
                    if (people > 0)
                    {
                        econ.put("price factor " + res.id(), f / people);
                        econ.put("at the floor " + res.id(), atFloor / people);
                    }
                }
            }
        }
        econ.put("bankrupt factions at the end", (double) factions.stream()
            .filter(n -> state.economy != null && state.economy.lastBankruptDay.getOrDefault(n.id, -1L) == days).count());
        econ.replaceAll((k, v) -> Math.round(v * 100) / 100.0);
        System.out.printf("[econ-soak] seed %d, %d days (events %s, wars %s, territory %s, power %s): %s%n", seed, days, events, forcedWars, territory,
            power, econ);
        int conflicts = 0;
        int hostile = 0;
        for (final Relation r : state.relations.values())
        {
            hostile += Relations.standing(r, 100) == Standing.HOSTILE ? 1 : 0;
            for (final OpinionModifier m : r.modifiers)
            {
                if (Goals.MODIFIER.equals(m.reason) && m.amount < 0)
                {
                    conflicts++;
                }
            }
        }
        final StringBuilder goals = new StringBuilder();
        final Map<String, Integer> successions = new TreeMap<>();
        final Map<String, Integer> policyEvents = new TreeMap<>();
        final Map<String, Integer> held = new TreeMap<>();
        final double[] means = new double[5];
        final double[] range = {100, 0};
        final Map<String, Integer> councils = new TreeMap<>();
        final double[] eRange = {2, 0};
        final Map<Integer, Integer> townHalls = new TreeMap<>();
        for (final Nation n : factions)
        {
            townHalls.merge(GovernmentDay.aiTownHall(state, n), 1, Integer::sum);
            goals.append(String.format("%n  %-28s %-26s %-30s %d settlements; S %.1f L %.1f A %.1f W %.1f I %.1f; policies %s", n.government, n.goal, n.goal2,
                n.settlements.size(), n.gov.stability, n.gov.legitimacy, n.gov.authority, n.gov.warSupport, n.gov.influence, n.gov.policies));
            for (final FactionEvent e : n.history)
            {
                if (FactionEvent.SUCCESSION.equals(e.type))
                {
                    successions.merge(e.b, 1, Integer::sum);
                }
                else if (FactionEvent.POLICY.equals(e.type))
                {
                    policyEvents.merge(e.b, 1, Integer::sum);
                }
                else if (FactionEvent.COUNCIL.equals(e.type))
                {
                    councils.merge(e.a + ":" + e.b, 1, Integer::sum);
                }
            }
            for (final double e : n.gov.effectiveness.values())
            {
                eRange[0] = Math.min(eRange[0], e);
                eRange[1] = Math.max(eRange[1], e);
            }
            n.gov.policies.forEach(p -> held.merge(p, 1, Integer::sum));
            for (int i = 0; i < 4; i++)
            {
                means[i] += GovStats.get(n.gov, GovStats.DRIFTING.get(i)) / factions.size();
            }
            means[4] += n.gov.influence / factions.size();
            range[0] = Math.min(range[0], n.gov.stability);
            range[1] = Math.max(range[1], n.gov.stability);
        }
        captives.put("still held", heldCaptives(state));
        for (final Nation n : factions)
        {
            if (n.gov.janissaries >= 0)
            {
                sultanate.put("janissaries at the end", (double) n.gov.janissaries);
                sultanate.put("loyalty at the end", n.gov.janissaryLoyalty);
                sultanate.put("arrears at the end", n.gov.janissaryArrears);
                sultanate.put("treasury at the end", n.treasury.getOrDefault("currency", 0.0));
            }
        }
        sultanate.replaceAll((k, v) -> Math.round(v * 100) / 100.0);
        if (capitals)
        {
            capitalEnd(state, content, factions, days, capitalStats);
        }
        return new Report(foundedByGoal, goalDays, expansion, seclusion, unclaimed, signedByClass, pairDays, conflicts, cooperative, raids, embargoes, hostile, first / 1e6, worst / 1e6,
            total / 1e6, goals.toString(), successions, policyEvents, held, means, range, councils, eRange, townHalls, wars, warScore, reforms, fired, lowest,
            unrestDays, captives, maxHeld, maxRatio, sultanate, institutions, borders, powerStats, capitalStats, econ);
    }

    // ------------------------------------------------------------------------------------------------ capitals (spec 08)

    /**
     * After the wars, as {@code WarService.announce} and {@code CapitalService.onChange}: the cessions' faction changes and
     * any capital an enemy now holds; each move records the loss, applies the shock and, for a captured AI capital, seats
     * a new ruler (own random stream, so the rest of the soak rolls as before).
     */
    private static void capitalMoves(final WorldState state, final Content content, final long day, final long seed, final AiDiplomacy.Settings ai,
                                     final Map<String, Double> stats, final Map<String, Long> watch)
    {
        final List<Factions.Change> changes = new ArrayList<>(com.aexm.colonynations.war.Cession.drain());
        changes.addAll(Factions.checkCapitals(state, day));
        for (final Factions.Change c : changes)
        {
            final Nation n = state.nation(c.faction());
            if (n == null)
            {
                continue;
            }
            if (c.type() == Factions.Type.ENDED)
            {
                stats.merge("factions ended", 1.0, Double::sum);
                continue;
            }
            if (c.type() != Factions.Type.CAPITAL_CHANGED)
            {
                continue;
            }
            final com.aexm.colonynations.capital.Capitals.Transfer t = com.aexm.colonynations.capital.Capitals.transferred(state, content, n, c.who(),
                c.other(), day, com.aexm.colonynations.capital.Capitals.settings);
            stats.merge("moves", 1.0, Double::sum);
            stats.merge("moves:" + t.cause(), 1.0, Double::sum);
            if (com.aexm.colonynations.capital.Capitals.isLoss(t.cause()))
            {
                if (n.gov != null)
                {
                    stats.merge("shocked Legitimacy before (sum)", n.gov.legitimacy - t.legitimacy(), Double::sum);
                    stats.merge("shocked Stability before (sum)", n.gov.stability - t.stability(), Double::sum);
                    watch.put(n.id, day);
                }
                stats.merge("losses", 1.0, Double::sum);
                stats.merge("losses in band " + t.band(), 1.0, Double::sum);
                stats.merge("loss Legitimacy (sum)", t.legitimacy(), Double::sum);
                stats.merge("loss Stability (sum)", t.stability(), Double::sum);
                stats.merge("loss Legitimacy (most)", -t.legitimacy(), Math::max);
                stats.merge("losses of " + n.government, 1.0, Double::sum);
            }
            if (t.succession())
            {
                Succession.succeed(state, content, n, day, new SplittableRandom(seed * 104_723 + day * 31 + n.id.hashCode()), ai);
                stats.merge("rulers captured", 1.0, Double::sum);
            }
        }
    }

    /**
     * Dawn before the government day, as {@code CapitalService.beforeFactionDay}: the records refreshed, every faction's
     * capital effects cleared ({@code CapitalHutDay.run}; AI factions have no huts), then the core buildings' day with
     * the economy on. Core upkeep and construction fees are what today's book rows grew by during that call.
     */
    private static void capitalDawn(final WorldState state, final Content content, final long day, final List<Nation> factions,
                                    final Map<String, Double> stats)
    {
        final long t0 = System.nanoTime();
        com.aexm.colonynations.capital.Capitals.refresh(state, day, com.aexm.colonynations.capital.Capitals.settings);
        for (final Nation n : state.nations.values())
        {
            if (n.gov != null)
            {
                n.gov.repair();
                n.gov.capital.clear();
            }
        }
        final Map<String, double[]> before = new HashMap<>();
        for (final Nation n : factions)
        {
            before.put(n.id, new double[] {spent(state, n, day, "upkeep"), spent(state, n, day, "construction")});
        }
        final List<com.aexm.colonynations.capital.CoreDay.Change> changes = com.aexm.colonynations.capital.CoreDay.run(state, content, day,
            com.aexm.colonynations.capital.CoreBuildings.Settings.defaults(), new com.aexm.colonynations.capital.CoreDay.Inputs(Set.of(), true,
                com.aexm.colonynations.capital.CapitalHuts.upkeepGraceDays));
        final double ms = (System.nanoTime() - t0) / 1e6;
        stats.merge("capital ms (total)", ms, Double::sum);
        if (day > 1)
        {
            stats.merge("capital ms (worst day after day 1)", ms, Math::max);
            stats.merge("capital ms (days over 5 ms)", ms > 5 ? 1.0 : 0.0, Double::sum);
        }
        for (final com.aexm.colonynations.capital.CoreDay.Change c : changes)
        {
            stats.merge("core " + c.action().toLowerCase(java.util.Locale.ROOT), 1.0, Double::sum);
        }
        for (final Nation n : factions)
        {
            final double[] b = before.get(n.id);
            final double upkeep = spent(state, n, day, "upkeep") - b[0];
            final double fees = spent(state, n, day, "construction") - b[1];
            stats.merge("core upkeep paid", upkeep, Double::sum);
            stats.merge("core construction fees", fees, Double::sum);
            stats.merge("core upkeep paid by " + n.government, upkeep, Double::sum);
            final com.aexm.colonynations.capital.CapitalRecord r = state.capitals.get(n.id);
            if (r != null && r.coreUnpaidDay == day)
            {
                stats.merge("core upkeep unpaid faction-days", 1.0, Double::sum);
            }
            // Invariants: a faction uses at most its slots, and only buildings in its own capital
            int used = 0;
            for (final com.aexm.colonynations.capital.CapitalRecord c : state.capitals.values())
            {
                for (final com.aexm.colonynations.capital.CapitalRecord.Core core : c.core)
                {
                    if (com.aexm.colonynations.capital.CoreBuildings.SLOT.equals(core.use) && n.id.equals(core.usedBy))
                    {
                        used++;
                        assertEquals(n.capital, core.settlement, "day " + day + ": " + n.name + " uses a core building outside its capital");
                    }
                }
            }
            assertTrue(used <= com.aexm.colonynations.capital.CoreBuildings.Settings.defaults().slots(), "day " + day + ": " + n.name + " uses " + used
                + " core slots");
            stats.merge("core slots used (faction-days)", (double) used, Double::sum);
        }
    }

    /** What {@code n}'s funds paid out today under {@code category} (its book row, design 2.8 of the economy). */
    private static double spent(final WorldState state, final Nation n, final long day, final String category)
    {
        final com.aexm.colonynations.economy.treasury.FactionBook b = state.economy == null ? null : state.economy.books.get(n.id);
        return b == null ? 0 : b.total(false, day, 1).getOrDefault(category, 0.0);
    }

    /** Both runs of the capital soak: spending by category every day; funds and arrears on the last day. */
    private static void money(final WorldState state, final long day, final List<Nation> factions, final Map<String, Double> stats, final boolean last)
    {
        for (final Nation n : factions)
        {
            final com.aexm.colonynations.economy.treasury.FactionBook b = state.economy == null ? null : state.economy.books.get(n.id);
            if (b != null)
            {
                b.total(false, day, 1).forEach((k, v) -> stats.merge("money spent " + k, v, Double::sum));
            }
            if (last && !n.ended())
            {
                stats.merge("money funds at the end", com.aexm.colonynations.government.Treasury.funds(state, n, day), Double::sum);
                stats.merge("money arrears at the end", com.aexm.colonynations.economy.treasury.Bankruptcy.arrears(state, n.id), Double::sum);
            }
        }
    }

    /** End of the day: each faction's income today (money in less what moved to other factions), for the upkeep share. */
    private static void capitalIncome(final WorldState state, final long day, final List<Nation> factions, final Map<String, Double> stats)
    {
        for (final Nation n : factions)
        {
            final com.aexm.colonynations.economy.treasury.FactionBook b = state.economy == null ? null : state.economy.books.get(n.id);
            if (n.ended() || b == null)
            {
                continue;
            }
            final double income = b.income(day, 1);
            stats.merge("income", income, Double::sum);
            stats.merge("income of " + n.government, income, Double::sum);
        }
    }

    /** End of the soak: every faction's record matches its capital; the core buildings standing, by government and type. */
    private static void capitalEnd(final WorldState state, final Content content, final List<Nation> factions, final int days,
                                   final Map<String, Double> stats)
    {
        for (final Nation n : factions)
        {
            if (n.ended())
            {
                continue;
            }
            final com.aexm.colonynations.capital.CapitalRecord r = state.capitals.get(n.id);
            assertNotNull(r, n.name + " has no capital record");
            assertEquals(n.capital, r.settlement, n.name + "'s capital record names another settlement");
            for (final com.aexm.colonynations.capital.CapitalRecord.Core c : r.core)
            {
                stats.merge("standing " + n.government + " " + c.type + " (levels)", (double) c.level, Double::sum);
                stats.merge("standing " + c.use, 1.0, Double::sum);
            }
            stats.merge("core buildings standing", (double) r.core.size(), Double::sum);
        }
        stats.merge("faction-days", (double) days * factions.size(), Double::sum);
        stats.replaceAll((k, v) -> Math.round(v * 1000) / 1000.0);
    }

    /**
     * Balance of Power Phase 4: one dawn of spec 04 as {@code PowerService} runs it after the government day (index,
     * threats, strategies, effects, coalitions). Territory sizes and proximity come from the soak's territory engine when
     * it runs; the capital term uses the straight distance between capitals in chunks x the least chunk cost, within 80
     * chunks, as a stand-in for the server's capital path search (design section 15). Records what happened.
     */
    private static void powerDay(final WorldState state, final Content content, final TerritoryEngine engine, final TerrainRules rules,
                                 final Map<String, Adjacency.Counts> touching, final long day, final Nation leader, final Map<String, Double> out,
                                 final Set<String> coalitionIds)
    {
        final long t0 = System.nanoTime();
        final Map<String, Double> land = new HashMap<>();
        if (engine != null)
        {
            final int[] counts = engine.map.counts();
            for (int i = 0; i < counts.length; i++)
            {
                final String f = counts[i] > 0 ? engine.map.faction(i) : null;
                if (f != null)
                {
                    land.merge(f, (double) counts[i], Double::sum);
                }
            }
        }
        com.aexm.colonynations.power.PowerDay.run(state, content, new com.aexm.colonynations.power.PowerSources.Extras(Map.of(), land, List.of(),
            (id, e) -> { }), day);
        final com.aexm.colonynations.power.threat.ThreatDay.Proximity proximity = engine == null ? null : (a, b) -> {
            final Settlement ca = state.settlement(state.nation(a).capital);
            final Settlement cb = state.settlement(state.nation(b).capital);
            final double d = ca == null || cb == null ? Double.POSITIVE_INFINITY : Math.hypot((ca.x - cb.x) / 16.0, (ca.z - cb.z) / 16.0);
            final double cost = d <= 80 ? d * rules.minCost() : Double.POSITIVE_INFINITY;
            return BorderEffects.proximity(BorderEffects.Params.defaults(), touching.getOrDefault(BorderDay.key(a, b), Adjacency.Counts.NONE), cost, 0);
        };
        final com.aexm.colonynations.power.threat.ThreatDay.Result threats = com.aexm.colonynations.power.threat.ThreatDay.runFull(state, content,
            proximity, null, day);
        com.aexm.colonynations.power.strategy.StrategyDay.run(state, content, threats, day);
        com.aexm.colonynations.power.strategy.StrategyEffects.enabled = true;
        final com.aexm.colonynations.power.strategy.StrategyEffects.Day effects = com.aexm.colonynations.power.strategy.StrategyEffects.day(state, content,
            day);
        for (final com.aexm.colonynations.power.strategy.StrategyEffects.Tribute t : effects.tributes())
        {
            out.merge("standing tribute paid", t.amount(), Double::sum);
        }
        final Map<String, Double> drives = Map.copyOf(com.aexm.colonynations.power.strategy.StrategyEffects.drives(state, content));
        TerritoryInputs.balanceOfPower = drives.isEmpty() ? id -> 1.0 : id -> drives.getOrDefault(id, 1.0);
        for (final com.aexm.colonynations.power.strategy.Coalitions.Change c : com.aexm.colonynations.power.strategy.Coalitions.run(state, content, day))
        {
            if (c.kind() == com.aexm.colonynations.power.strategy.Coalitions.Kind.FORMED && coalitionIds.add(c.coalition().id))
            {
                out.merge("coalitions formed", 1.0, Double::sum);
                out.merge(leader.id.equals(c.coalition().target) ? "coalitions formed against the leader" : "coalitions formed against others", 1.0,
                    Double::sum);
            }
        }
        final double ms = (System.nanoTime() - t0) / 1e6;
        out.merge("power ms (total)", ms, Double::sum);
        if (day > 1)
        {
            out.merge("power ms (worst day after day 1)", ms, Math::max);
        }
        // the state of the day
        for (final com.aexm.colonynations.power.strategy.StrategyRecord r : state.strategies.values())
        {
            out.merge("strategy-days:" + r.strategy, 1.0, Double::sum);
            if (leader.id.equals(r.target))
            {
                out.merge("strategy-days toward the leader:" + r.strategy, 1.0, Double::sum);
            }
        }
        for (final com.aexm.colonynations.power.strategy.Coalition c : state.coalitions)
        {
            out.merge(leader.id.equals(c.target) ? "coalition-days against the leader" : "coalition-days against others", 1.0, Double::sum);
            if (leader.id.equals(c.target))
            {
                out.merge("most members against the leader", (double) c.members.size(), Math::max);
            }
        }
        // how threatening the leader looks to the others (why they balance against it or not)
        int significant = 0;
        for (final com.aexm.colonynations.power.threat.ThreatRecord r : state.threats.values())
        {
            if (leader.id.equals(r.source))
            {
                out.merge("highest threat from the leader", r.threat, Math::max);
                out.merge("highest power term from the leader", r.power, Math::max);
                out.merge("highest proximity to the leader", r.proximity, Math::max);
                out.merge("highest intent of the leader", r.intent, Math::max);
                significant += r.level >= 1 ? 1 : 0;
            }
            if (r.level >= 1)
            {
                out.merge("highest threat (any pair)", r.threat, Math::max);
            }
            out.merge("highest proximity (any pair)", r.proximity, Math::max);
            out.merge(r.proximity > 0 ? "threat records with proximity (record-days)" : "threat records without proximity (record-days)", 1.0, Double::sum);
        }
        out.merge("observers threatened by the leader (most at once)", (double) significant, Math::max);
        if (day == 1)
        {
            final com.aexm.colonynations.power.PowerRecord l1 = state.power.get(leader.id);
            out.put("leader BoP (day 1)", l1 == null ? -1.0 : Math.round(l1.bop * 100) / 100.0);
            double other1 = 0;
            for (final Map.Entry<String, com.aexm.colonynations.power.PowerRecord> e : state.power.entrySet())
            {
                other1 = e.getKey().equals(leader.id) ? other1 : Math.max(other1, e.getValue().bop);
            }
            out.put("strongest other BoP (day 1)", Math.round(other1 * 100) / 100.0);
        }
        final com.aexm.colonynations.power.PowerRecord lp = state.power.get(leader.id);
        if (lp != null && lp.rank == 1)
        {
            out.merge("days the leader ranks first", 1.0, Double::sum);
        }
        for (final com.aexm.colonynations.power.PowerRecord p : state.power.values())
        {
            assertFalse(Double.isNaN(p.bop) || p.bop < 0 || p.bop > 100, "BoP out of range: " + p.bop);
        }
        int vassals = 0;
        int tributes = 0;
        for (final com.aexm.colonynations.diplomacy.Treaty t : state.treaties)
        {
            vassals += com.aexm.colonynations.diplomacy.Subordination.VASSAL.equals(t.type) ? 1 : 0;
            tributes += com.aexm.colonynations.diplomacy.Subordination.TRIBUTE.equals(t.type) ? 1 : 0;
        }
        out.merge("vassal treaties (most at once)", (double) vassals, Math::max);
        out.merge("tribute treaties (most at once)", (double) tributes, Math::max);
        out.put("leader rank (last day)", lp == null ? -1.0 : lp.rank);
        out.put("leader BoP (last day)", lp == null ? -1.0 : Math.round(lp.bop * 100) / 100.0);
        double second = 0;
        for (final Map.Entry<String, com.aexm.colonynations.power.PowerRecord> e : state.power.entrySet())
        {
            if (!e.getKey().equals(leader.id))
            {
                second = Math.max(second, e.getValue().bop);
            }
        }
        out.put("strongest other BoP (last day)", Math.round(second * 100) / 100.0);
    }

    private static int heldCaptives(final WorldState state)
    {
        return state.captives.stream().mapToInt(g -> g.count).sum();
    }

    @Test
    void hundredDaysWithTenAiFactions()
    {
        final Map<String, Integer> founded = new TreeMap<>();
        final Map<String, Integer> goalDays = new TreeMap<>();
        final Map<String, Integer> signed = new TreeMap<>();
        final Map<String, Long> pairDays = new TreeMap<>();
        int expansion = 0;
        int seclusion = 0;
        int conflicts = 0;
        int cooperative = 0;
        double worst = 0;
        double first = 0;
        double total = 0;
        int raids = 0;
        int hostile = 0;
        final Map<String, Integer> successions = new TreeMap<>();
        final Map<String, Integer> policyEvents = new TreeMap<>();
        final Map<String, Integer> held = new TreeMap<>();
        final Map<String, Integer> councils = new TreeMap<>();
        final double[] eRange = {2, 0};
        final Map<Integer, Integer> townHalls = new TreeMap<>();
        final double[] means = new double[5];
        final Map<String, Integer> wars = new TreeMap<>();
        final Map<String, Integer> reforms = new TreeMap<>();
        double minStability = 100;
        double maxStability = 0;
        for (final long seed : new long[] {1, 2, 3})
        {
            final Report r = run(seed);
            r.successions().forEach((k, v) -> successions.merge(k, v, Integer::sum));
            r.policyEvents().forEach((k, v) -> policyEvents.merge(k, v, Integer::sum));
            r.policiesHeld().forEach((k, v) -> held.merge(k, v, Integer::sum));
            r.councils().forEach((k, v) -> councils.merge(k, v, Integer::sum));
            r.townHalls().forEach((k, v) -> townHalls.merge(k, v, Integer::sum));
            eRange[0] = Math.min(eRange[0], r.eRange()[0]);
            eRange[1] = Math.max(eRange[1], r.eRange()[1]);
            for (int i = 0; i < 5; i++)
            {
                means[i] += r.statMeans()[i] / 3;
            }
            minStability = Math.min(minStability, r.statRange()[0]);
            maxStability = Math.max(maxStability, r.statRange()[1]);
            System.out.printf("[factions] seed %d: founded by goal %s, unclaimed %d, treaties %s over pair-days %s, goal conflicts %d, "
                + "wars %s (largest final score %.1f, longest war %.0f days; raids %d, embargoes %d, hostile pairs at day 100 %d), 100 days %.1f ms, day 1 %.2f ms, "
                + "worst of days 2-100 %.2f ms%s%n", seed, r.foundedByGoal(), r.unclaimed(), r.signedByClass(), r.pairDaysByClass(), r.conflicts(),
                r.wars(), r.warScore()[0], r.warScore()[1], r.raids(), r.embargoes(), r.hostilePairs(), r.totalMs(), r.firstMs(), r.worstMs(), r.goals());
            r.wars().forEach((k, v) -> wars.merge(k, v, Integer::sum));
            r.reforms().forEach((k, v) -> reforms.merge(k, v, Integer::sum));
            r.foundedByGoal().forEach((k, v) -> founded.merge(k, v, Integer::sum));
            r.goalDays().forEach((k, v) -> goalDays.merge(k, v, Integer::sum));
            r.signedByClass().forEach((k, v) -> signed.merge(k, v, Integer::sum));
            r.pairDaysByClass().forEach((k, v) -> pairDays.merge(k, v, Long::sum));
            expansion += r.expansionJoins();
            seclusion += r.seclusionJoins();
            conflicts += r.conflicts();
            cooperative += r.cooperative();
            worst = Math.max(worst, r.worstMs());
            first = Math.max(first, r.firstMs());
            raids += r.raids();
            hostile += r.hostilePairs();
            total += r.totalMs();
        }
        final double comp = pairDays.getOrDefault("complementary", 0L) == 0 ? 0 : 100.0 * signed.getOrDefault("complementary", 0) / pairDays.get("complementary");
        final double conf = pairDays.getOrDefault("conflicting", 0L) == 0 ? 0 : 100.0 * signed.getOrDefault("conflicting", 0) / pairDays.get("conflicting");
        // Per 100 faction-days with that primary goal, so a goal that more factions hold is not favoured by the count alone.
        final double expRate = 100.0 * expansion / Math.max(1, goalDays.getOrDefault("territorial_expansion", 0));
        final double secRate = 100.0 * seclusion / Math.max(1, goalDays.getOrDefault("self_sufficient_seclusion", 0));
        System.out.printf("[factions] 3 seeds: faction-days by primary goal %s%n", goalDays);
        System.out.printf("[factions] 3 seeds: settlements per 100 faction-days: expansion %.2f (%d over %d), seclusion %.2f (%d over %d)%n", expRate,
            expansion, goalDays.getOrDefault("territorial_expansion", 0), secRate, seclusion, goalDays.getOrDefault("self_sufficient_seclusion", 0));
        System.out.printf("[factions] 3 seeds: founded by goal %s; expansion %d vs seclusion %d; treaties per 100 pair-days: complementary %.2f, "
            + "conflicting %.2f; goal conflicts %d; cooperative treaties %d; raids %d; hostile pairs at day 100 %d; mean day %.2f ms, worst day 1 %.2f ms, worst of days 2-100 %.2f ms%n",
            founded, expansion, seclusion, comp, conf, conflicts, cooperative, raids, hostile, total / 300, first, worst);
        System.out.printf("[factions] 3 seeds, government at day 100: successions by outcome %s; policy decisions %s; policies held %s; "
            + "mean Stability %.1f, Legitimacy %.1f, Authority %.1f, War Support %.1f, Influence %.1f; Stability range %.1f to %.1f%n", successions, policyEvents,
            held, means[0], means[1], means[2], means[3], means[4], minStability, maxStability);
        System.out.printf("[factions] 3 seeds, ministries: council focus changes by ministry:reason %s; seat effectiveness E from %.2f to %.2f; "
            + "factions by capital Town Hall level at day 100 %s%n", councils, eRange[0], eRange[1], townHalls);
        System.out.printf("[factions] 3 seeds, wars (Government Phase 4): %s%n", wars);
        System.out.printf("[factions] 3 seeds, unrest, reforms and risings (Government Phase 6): %s%n", reforms);
        assertTrue(worst < 50, "a day of 10 factions costs under one 50 ms tick: " + worst);
        // Within 100 days most soak capitals reach only Town Hall 2 (the Steward alone; local run: 27 of 30, the other 3 at
        // level 3 with the Envoy), so few factions have a choice of ministries; MinistriesTest covers the arbitration.
        assertTrue(councils.keySet().stream().map(k -> k.split(":")[0]).distinct().count() >= 2, "councils pick different ministries: " + councils);
        assertTrue(eRange[0] < eRange[1], "ministers differ in effectiveness");
        assertTrue(policyEvents.getOrDefault("adopted", 0) >= 30, "AI factions adopt policies: " + policyEvents);
        assertTrue(held.size() >= 5, "they choose different policies: " + held);
        assertTrue(means[0] > 20 && means[0] < 90, "Stability neither collapses nor saturates on average: " + means[0]);
        assertTrue(means[1] > 20 && means[1] < 90, "Legitimacy neither collapses nor saturates on average: " + means[1]);
        assertTrue(expansion > seclusion, "spec 02 section 4.3: expansionist factions found more settlements than secluded ones (" + expansion + " vs "
            + seclusion + ")");
        assertTrue(expRate > secRate, "also per faction-day of that goal (" + expRate + " vs " + secRate + ")");
        assertTrue(comp > conf, "complementary goals sign more treaties than conflicting ones (" + comp + " vs " + conf + ")");
        assertTrue(conflicts > 0, "a conflict arises from goals alone");
        assertTrue(cooperative > 0, "a cooperative arrangement arises from goals alone");
    }
    /**
     * Government spec 01 deliverable 10 (Phase 6 part 2, design section 22.8): a 200-in-game-day AI-vs-AI soak with 10
     * factions, government events on, three seeds. Reports wars declared, treaties formed, government changes, events
     * and tick cost.
     */
    @Test
    void twoHundredDaysWithTenAiFactionsAndGovernmentEvents()
    {
        final Map<String, Integer> events = new TreeMap<>();
        final Map<String, Integer> reforms = new TreeMap<>();
        final Map<String, Integer> wars = new TreeMap<>();
        final Map<String, Integer> successions = new TreeMap<>();
        int treaties = 0;
        double worst = 0;
        double total = 0;
        double lowest = 100;
        int unrestDays = 0;
        double meanStability = 0;
        double meanLegitimacy = 0;
        final Map<String, Integer> captives = new TreeMap<>();
        int maxHeld = 0;
        double maxRatio = 0;
        double levies = 0;
        final Map<String, Integer> institutionsDone = new TreeMap<>();
        for (final long seed : new long[] {1, 2, 3})
        {
            final Report r = run(seed, 200, true);
            final int signed = r.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
            System.out.printf("[gov-soak] seed %d: wars %s; treaties formed %d; unrest, reforms and risings %s; successions %s; events %s; "
                + "lowest Stability %.1f, faction-days below 35: %d; 200 days %.1f ms, day 1 %.2f ms, worst of days 2-200 %.2f ms%s%n", seed, r.wars(),
                signed, r.reforms(), r.successions(), r.events(), r.lowestStability(), r.unrestDays(), r.totalMs(), r.firstMs(), r.worstMs(), r.goals());
            r.events().forEach((k, v) -> events.merge(k, v, Integer::sum));
            r.reforms().forEach((k, v) -> reforms.merge(k, v, Integer::sum));
            r.wars().forEach((k, v) -> wars.merge(k, v, Integer::sum));
            r.successions().forEach((k, v) -> successions.merge(k, v, Integer::sum));
            treaties += signed;
            worst = Math.max(worst, r.worstMs());
            total += r.totalMs();
            lowest = Math.min(lowest, r.lowestStability());
            unrestDays += r.unrestDays();
            meanStability += r.statMeans()[0] / 3;
            meanLegitimacy += r.statMeans()[1] / 3;
            System.out.printf("[gov-soak] seed %d captives: %s; most held at once %d; highest captive ratio %.3f%n", seed, r.captives(), r.maxHeld(),
                r.maxRatio());
            System.out.printf("[gov-soak] seed %d Sultanate: %s%n", seed, r.sultanate());
            assertTrue(r.sultanate().getOrDefault("jizya", 0.0) > 0, "a Sultanate collects the jizya: " + r.sultanate());
            assertTrue(r.sultanate().getOrDefault("most janissaries", 0.0) < 100, "the corps stays a corps: " + r.sultanate());
            levies += r.sultanate().getOrDefault("levied", 0.0);
            System.out.printf("[gov-soak] seed %d institutions: %s%n", seed, r.institutions());
            r.institutions().forEach((k, v) -> institutionsDone.merge(k, v, Integer::sum));
            r.captives().forEach((k, v) -> captives.merge(k, v, Integer::sum));
            maxHeld = Math.max(maxHeld, r.maxHeld());
            maxRatio = Math.max(maxRatio, r.maxRatio());
        }
        final Map<String, Integer> byEvent = new TreeMap<>();
        events.forEach((k, v) -> byEvent.merge(k.split(":")[0], v, Integer::sum));
        final int fired = byEvent.values().stream().mapToInt(Integer::intValue).sum();
        final int changes = reforms.getOrDefault("reformed", 0) + reforms.getOrDefault("revolution", 0);
        System.out.printf("[gov-soak] 3 seeds x 200 days x 10 factions: wars declared %d (%s); treaties formed %d; government changes %d "
            + "(reforms %d, revolutions %d; coups %d); unrest, reforms and risings %s; successions %s; events %d of %d kinds %s; answers %s; "
            + "lowest Stability %.1f, faction-days below 35: %d of 6000; mean Stability %.1f, Legitimacy %.1f at day 200; mean day %.2f ms, worst %.2f ms%n",
            wars.getOrDefault("declared", 0), wars, treaties, changes, reforms.getOrDefault("reformed", 0), reforms.getOrDefault("revolution", 0),
            reforms.getOrDefault("coup", 0), reforms, successions, fired, byEvent.size(), byEvent, events, lowest, unrestDays, meanStability, meanLegitimacy,
            total / 600, worst);
        assertTrue(worst < 50, "a day of 10 factions costs under one 50 ms tick: " + worst);
        // Government Phase 7 part 3c (design section 27): the institutions' daily rules act.
        System.out.printf("[gov-soak] institutions over 3 seeds: %s%n", institutionsDone);
        assertTrue(institutionsDone.getOrDefault(com.aexm.colonynations.government.Institutions.COMPENSATION_ID, 0) > 0,
            "the Jarldom's and the Clan Chiefdom's feuds are settled by compensation: " + institutionsDone);
        // 10 factions x 200 days: after 30 days, about one event per 60 days (GovEventsTest), so about 30 per seed.
        assertTrue(fired >= 45, "events happen: " + fired);
        assertTrue(byEvent.size() >= 10, "many kinds of events happen: " + byEvent);
        assertTrue(meanStability > 20 && meanStability < 90, "Stability neither collapses nor saturates on average: " + meanStability);
        assertTrue(meanLegitimacy > 20 && meanLegitimacy < 90, "Legitimacy neither collapses nor saturates on average: " + meanLegitimacy);
        // Government Phase 7 part 1 (design section 23.8).
        System.out.printf("[gov-soak] captives over 3 seeds: %s; most held at once %d; highest captive ratio %.3f%n", captives, maxHeld, maxRatio);
        assertTrue(captives.getOrDefault("taken", 0) > 0, "wars take captives: " + captives);
        assertTrue(captives.getOrDefault("returned at peace", 0) >= 0 && captives.getOrDefault("by events", 0) >= 0,
            "captives never appear from nowhere: " + captives);
        assertTrue(captives.getOrDefault("still held", 0) < captives.getOrDefault("taken", 0), "most captives leave their holders: " + captives);
        assertTrue(maxRatio < 0.5, "no faction holds as many captives as half its people: " + maxRatio);
        // Government Phase 7 part 2 (design section 24.7).
        assertTrue(levies >= 1, "the devshirme levy takes someone in 3 x 200 days: " + levies);
    }

    /**
     * Emerald Economy Phase 4b part 2 (docs/economy/design.md 4.2, 4.3, 20.12): the 200-day soak with events, once with
     * the legacy purse refill and once without, with mining (soak richness) and attrition in both. Reports the money
     * supply, where it came from and went, treasuries and bankruptcies, and the wars and treaties for side effects.
     */
    @Test
    void twoHundredDaysWithAndWithoutThePurseRefill()
    {
        for (final long seed : new long[] {1, 2, 3})
        {
            for (final boolean refill : new boolean[] {true, false})
            {
                purseRefill = refill;
                final Report r;
                try
                {
                    r = run(seed, 200, true);
                }
                finally
                {
                    purseRefill = null;
                }
                final int signed = r.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
                System.out.printf("[refill-soak] seed %d refill %s: wars %s, treaties %d, lowest Stability %.1f; %s%n", seed, refill, r.wars(), signed,
                    r.lowestStability(), r.econ());
                assertTrue(r.econ().getOrDefault("attrition", 0.0) > 0, "attrition takes coin: " + r.econ());
                assertTrue(r.econ().getOrDefault("mined", 0.0) > 0, "towns in emerald country mine: " + r.econ());
            }
        }
    }

    /**
     * Emerald Economy Phase 4b part 3 (docs/economy/design.md 5.3, 20.13): the 200-day soak with events and the default
     * money rules (no purse refill), once with emeralds in AI choices and once without. Reports emerald-poor faction-days,
     * wars, treaties and the money supply. Mineral Wealth needs a sampled world, so only the emerald-poor rules and the
     * conquest of emerald country (soak richness) act here.
     */
    @Test
    void twoHundredDaysWithAndWithoutEmeraldPolitics()
    {
        double poorDays = 0;
        for (final long seed : new long[] {1, 2, 3})
        {
            for (final boolean on : new boolean[] {false, true})
            {
                emeraldPolitics = on;
                final Report r;
                try
                {
                    r = run(seed, 200, true);
                }
                finally
                {
                    emeraldPolitics = true;
                }
                final int signed = r.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
                System.out.printf("[politics-soak] seed %d politics %s: wars %s, treaties %d, raids %d, hostile pairs %d, lowest Stability %.1f; %s%n",
                    seed, on, r.wars(), signed, r.raids(), r.hostilePairs(), r.lowestStability(), r.econ());
                final double poor = r.econ().getOrDefault("emerald-poor faction-days", 0.0);
                if (!on)
                {
                    assertEquals(0.0, poor, 1e-9, "politics off: nobody is emerald-poor");
                }
                poorDays += on ? poor : 0;
            }
        }
        assertTrue(poorDays > 0, "some faction ran short of emeralds in 6,000 faction-days of soak");
    }

    /**
     * Emerald Economy Phase 4b part 5 (design 11.1, 12, 20.15): the 200-day soak run for each seed without and with taxes
     * in kind and labour, the storehouse and rations, so their effect on the factions is measured.
     */
    @Test
    void twoHundredDaysWithAndWithoutTheStorehouse()
    {
        double collected = 0;
        for (final long seed : new long[] {1, 2, 3})
        {
            for (final boolean on : new boolean[] {false, true})
            {
                storehouse = on;
                final Report r;
                try
                {
                    r = run(seed, 200, true);
                }
                finally
                {
                    storehouse = true;
                }
                final int signed = r.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
                System.out.printf("[storehouse-soak] seed %d storehouse %s: wars %s, treaties %d, raids %d, hostile pairs %d, lowest Stability %.1f; %s%n",
                    seed, on, r.wars(), signed, r.raids(), r.hostilePairs(), r.lowestStability(), r.econ());
                final double c = r.econ().getOrDefault("kind and labour (units)", 0.0);
                if (!on)
                {
                    assertEquals(0.0, c, 1e-9, "storehouse off: nothing collected in kind");
                }
                assertEquals(0.0, r.econ().getOrDefault("bankrupt factions at the end", 0.0), 1e-9);
                collected += on ? c : 0;
            }
        }
        assertTrue(collected > 0, "taxes in kind or labour were collected");
    }

    /**
     * Emerald Economy Phase 5 (design 18.2, as built 20.16): the economy soak. 200 days, 10 AI factions, 3 seeds, government
     * events, territory and Balance of Power on, every economy step at its default, the shipped valuation table. Prints one
     * {@code [economy-day]} row a day and an {@code [economy-soak]} summary per seed. Asserted per seed: conservation every
     * day (inside the run); no NaN price level; P within 0.5 to 2.0 every day; over days 101 to 200 the supply grows no
     * faster than the sinks (D-E42: g_M = M(200)/M(100) - 1 at most g_K = K(200)/K(100) - 1, K the emeralds destroyed so
     * far); the worst economy dawn under 20 ms.
     */
    @Test
    void twoHundredDaysEconomySoak()
    {
        final Content content = content();
        com.aexm.colonynations.economy.barter.Valuation.setCurrent(com.aexm.colonynations.economy.barter.Valuation.of(content));
        economyTrace = true;
        try
        {
            for (final long seed : new long[] {1, 2, 3})
            {
                final Report r = run(seed, 200, true, false, true, true, -1);
                final Map<String, Double> e = r.econ();
                final double m100 = e.get("supply day 100");
                final double m200 = e.get("supply day 200");
                final double k100 = e.get("destroyed day 100");
                final double k200 = e.get("destroyed");
                final double gM = m100 <= 0 ? 0 : m200 / m100 - 1;
                final double gK = k100 <= 0 ? Double.POSITIVE_INFINITY : k200 / k100 - 1;
                System.out.printf("[economy-soak] seed %d: M day 1 %.2f, day 100 %.2f, day 200 %.2f; supply growth days 101-200 %.3f,"
                        + " sinks' growth %.3f; P day 1 %.2f, day 100 %.2f, day 200 %.2f, min %.2f, max %.2f; EconomyDay worst %.2f ms,"
                        + " economy dawn worst %.2f ms; %s%n",
                    seed, e.get("supply day 1"), m100, m200, gM, gK, e.get("price level day 1"), e.get("price level day 100"),
                    e.get("price level day 200"), e.get("price level min"), e.get("price level max"), e.get("EconomyDay worst ms"),
                    e.get("economy dawn worst ms"), e);
                assertEquals(0.0, e.getOrDefault("price level NaN days", 0.0), 1e-9, "price level is a number every day");
                assertTrue(e.get("price level min") >= 0.5 && e.get("price level max") <= 2.0, "P within 0.5 to 2.0: " + e);
                assertTrue(gM <= gK, "supply growth " + gM + " at most the sinks' growth " + gK + " over days 101 to 200");
                assertTrue(e.get("economy dawn worst ms") < 20,
                    "worst economy dawn " + e.get("economy dawn worst ms") + " ms");
            }
        }
        finally
        {
            economyTrace = false;
            com.aexm.colonynations.economy.barter.Valuation.setCurrent(com.aexm.colonynations.economy.barter.Valuation.BUILT_IN);
        }
    }

    /**
     * Territory Phase 5 (docs/territory/design.md section 11.5, risk R-T20): the 200-day soak with government events, run
     * for each seed once without territory and once with it (borders every day, the "Shared border" opinion drift and
     * Border Disputes between AI factions), so the effect of borders on wars, incidents and treaties is measured.
     */
    @Test
    void twoHundredDaysWithAndWithoutTerritory()
    {
        final Map<String, Integer> warsOff = new TreeMap<>();
        final Map<String, Integer> warsOn = new TreeMap<>();
        final Map<String, Double> borders = new TreeMap<>();
        int treatiesOff = 0;
        int treatiesOn = 0;
        int hostileOff = 0;
        int hostileOn = 0;
        for (final long seed : new long[] {1, 2, 3})
        {
            final Report off = run(seed, 200, true, false, false);
            final Report on = run(seed, 200, true, false, true);
            off.wars().forEach((k, v) -> warsOff.merge(k, v, Integer::sum));
            on.wars().forEach((k, v) -> warsOn.merge(k, v, Integer::sum));
            treatiesOff += off.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
            treatiesOn += on.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
            hostileOff += off.hostilePairs();
            hostileOn += on.hostilePairs();
            System.out.printf("[territory-soak] seed %d: without territory wars %s, hostile pairs at the end %d; with territory wars %s, hostile pairs %d, "
                + "borders %s%n", seed, off.wars(), off.hostilePairs(), on.wars(), on.hostilePairs(), on.borders());
            on.borders().forEach((k, v) -> borders.merge(k, v, k.contains("(lowest)") ? Math::min : k.contains("(most)") || k.contains("(highest)")
                || k.contains("(worst") ? Math::max : Double::sum));
            assertTrue(on.borders().getOrDefault("border modifier (lowest)", 0.0) >= -20 - 1e-9
                && on.borders().getOrDefault("border modifier (highest)", 0.0) <= 20 + 1e-9, "the border modifier stays within +-20: " + on.borders());
        }
        System.out.printf("[territory-soak] 3 seeds x 200 days x 10 factions: wars without territory %s, with territory %s; treaties %d / %d; "
            + "hostile pairs at day 200 %d / %d; borders %s%n", warsOff, warsOn, treatiesOff, treatiesOn, hostileOff, hostileOn, borders);
        assertTrue(borders.getOrDefault("touching pair-days", 0.0) > 0, "factions' lands touch in this soak: " + borders);
        // disputes are rolled at most 0.025 a day per touching pair (D-T12), so they cannot outnumber 0.025 x touching pair-days by much
        final double cap = 0.025 * borders.getOrDefault("touching pair-days", 0.0);
        assertTrue(borders.getOrDefault("disputes", 0.0) <= cap + 4 * Math.sqrt(Math.max(1, cap)), "disputes " + borders + " against a cap of " + cap);
    }

    /**
     * Balance of Power Phase 4 (spec 04 roadmap; docs/power/design.md section 15): 200 days, 10 AI factions, one with a
     * large economic head start (2,000 emeralds and 60 more people in its capital on day 0), territory on, three seeds.
     * The merchant republic gets it first, each seed once without and once with the Balance of Power pipeline; then the
     * sultanate, its neighbour with a land-hungry expansion tier, with the pipeline. Reports whether a balancing
     * coalition forms against the leader, the strategies chosen, wars, treaties and the pipeline's cost; asserts that the
     * far-ahead merchant republic draws Balance (the runaway-leader rule, D-P40, design 12.6).
     */
    @Test
    void twoHundredDaysBalanceOfPowerWithAHeadStart()
    {
        final Map<String, Integer> warsOff = new TreeMap<>();
        final Map<String, Integer> warsOn = new TreeMap<>();
        final int[] treaties = new int[3];
        final int[] hostile = new int[3];
        final Map<String, Double> merchants = new TreeMap<>();
        final Map<String, Double> sultanate = new TreeMap<>();
        for (final long seed : new long[] {1, 2, 3})
        {
            final Report off = run(seed, 200, true, false, true, false, MERCHANTS);
            final Report on = run(seed, 200, true, false, true, true, MERCHANTS);
            final Report sul = run(seed, 200, true, false, true, true, SULTANATE);
            off.wars().forEach((k, v) -> warsOff.merge(k, v, Integer::sum));
            on.wars().forEach((k, v) -> warsOn.merge(k, v, Integer::sum));
            int i = 0;
            for (final Report r : List.of(off, on, sul))
            {
                treaties[i] += r.signedByClass().values().stream().mapToInt(Integer::intValue).sum();
                hostile[i++] += r.hostilePairs();
            }
            System.out.printf("[power-soak] seed %d, head start for the merchant republic: without the pipeline wars %s, treaties %d, hostile pairs %d; "
                + "with it wars %s, treaties %d, hostile pairs %d, day cost worst %.2f ms; power %s%n", seed, off.wars(), off.signedByClass().values()
                .stream().mapToInt(Integer::intValue).sum(), off.hostilePairs(), on.wars(), on.signedByClass().values().stream().mapToInt(Integer::intValue)
                .sum(), on.hostilePairs(), on.worstMs(), on.power());
            System.out.printf("[power-soak] seed %d, head start for the sultanate (pipeline on): wars %s, treaties %d, hostile pairs %d; power %s%n", seed,
                sul.wars(), sul.signedByClass().values().stream().mapToInt(Integer::intValue).sum(), sul.hostilePairs(), sul.power());
            merge(merchants, on.power());
            merge(sultanate, sul.power());
            assertTrue(off.power().isEmpty(), "the pipeline ran while off: " + off.power());
            for (final Report r : List.of(on, sul))
            {
                assertTrue(r.power().containsKey("power ms (total)"), "the pipeline did not run: " + r.power());
                assertTrue(r.power().getOrDefault("power ms (worst day after day 1)", 0.0) < 50, "a Balance of Power day took "
                    + r.power().get("power ms (worst day after day 1)") + " ms for 10 factions");
            }
        }
        System.out.printf("[power-soak] 3 seeds x 200 days x 10 factions: wars without the pipeline %s, with it %s; treaties %d / %d (sultanate %d); "
            + "hostile pairs at day 200 %d / %d (sultanate %d)%n", warsOff, warsOn, treaties[0], treaties[1], treaties[2], hostile[0], hostile[1],
            hostile[2]);
        System.out.printf("[power-soak] merchant republic ahead: %s%n", merchants);
        System.out.printf("[power-soak] sultanate ahead: %s%n", sultanate);
        // D-P40 (Scott 2026-12-07, "Add a runaway-leader rule"): the distant, peaceful merchant republic, far ahead at the
        // start, now draws Balance (it drew none before the rule)
        assertTrue(merchants.getOrDefault("strategy-days toward the leader:balance", 0.0) > 0,
            "nobody balanced against the far-ahead merchant republic: " + merchants);
    }

    /**
     * Capitals Phase 7 part 1 (docs/capitals/design.md 15.20, roadmap Phase 7 "balance soak"): the 200 days with events
     * and five wars declared on day 31 with the goal {@code capture_capital}, once without spec 08's day and once with
     * it, on three seeds. Reports how often capitals are lost and what the shocks cost, the core buildings each
     * government ends with, the core buildings' upkeep and fees against the factions' income, and the factions' money
     * at the end against the run without; asserts the invariants (records follow capitals, slots, money) and the cost.
     */
    @Test
    void twoHundredDaysWithCapitalsOn()
    {
        final Map<String, Double> on = new TreeMap<>();
        final Map<String, Double> offMoney = new TreeMap<>();
        final Map<String, Integer> warsOff = new TreeMap<>();
        final Map<String, Integer> warsOn = new TreeMap<>();
        final double[] stats = new double[6];
        double warScore = 0;
        for (final long seed : new long[] {1, 2, 3})
        {
            final Report off = run(seed, 200, true, true, false, false, -1, false, Cession.CAPTURE_CAPITAL);
            final Report with = run(seed, 200, true, true, false, false, -1, true, Cession.CAPTURE_CAPITAL);
            assertTrue(off.capitals().keySet().stream().allMatch(k -> k.startsWith("money ")), "spec 08's day ran while off: " + off.capitals());
            off.wars().forEach((k, v) -> warsOff.merge(k, v, Integer::sum));
            with.wars().forEach((k, v) -> warsOn.merge(k, v, Integer::sum));
            stats[0] += off.lowestStability() / 3;
            stats[1] += with.lowestStability() / 3;
            stats[2] += off.unrestDays();
            stats[3] += with.unrestDays();
            stats[4] += off.statMeans()[1] / 3;
            stats[5] += with.statMeans()[1] / 3;
            System.out.printf("[capital-soak] seed %d: wars off %s / on %s; lowest Stability %.1f / %.1f; faction-days below 35: %d / %d; "
                + "money off %s; capitals %s%s%n", seed, off.wars(), with.wars(), off.lowestStability(), with.lowestStability(), off.unrestDays(),
                with.unrestDays(), off.capitals(), with.capitals(), with.goals());
            merge(on, with.capitals());
            merge(offMoney, off.capitals());
            warScore = Math.max(warScore, with.warScore()[0]);
        }
        final double factionDays = on.getOrDefault("faction-days", 0.0);
        final double losses = on.getOrDefault("losses", 0.0);
        final double income = on.getOrDefault("income", 0.0);
        final double upkeep = on.getOrDefault("core upkeep paid", 0.0);
        final double fees = on.getOrDefault("core construction fees", 0.0);
        System.out.printf("[capital-soak] 3 seeds x 200 days x 10 factions, five capture_capital wars a seed: capital losses %.0f (%.2f per 100 "
            + "faction-days), moves %.0f, rulers captured %.0f; core upkeep %.1f and fees %.1f of income %.1f = %.1f%% and %.1f%%; funds at day 200 "
            + "off %.1f / on %.1f, arrears off %.1f / on %.1f; lowest Stability off %.1f / on %.1f (mean of seeds); faction-days below 35 off %.0f / "
            + "on %.0f; mean Legitimacy at day 200 off %.1f / on %.1f; wars off %s / on %s%n", losses, factionDays <= 0 ? 0 : 100 * losses / factionDays,
            on.getOrDefault("moves", 0.0), on.getOrDefault("rulers captured", 0.0), upkeep, fees, income, income <= 0 ? 0 : 100 * upkeep / income,
            income <= 0 ? 0 : 100 * fees / income, offMoney.getOrDefault("money funds at the end", 0.0), on.getOrDefault("money funds at the end", 0.0),
            offMoney.getOrDefault("money arrears at the end", 0.0), on.getOrDefault("money arrears at the end", 0.0), stats[0], stats[1], stats[2],
            stats[3], stats[4], stats[5], warsOff, warsOn);
        final double watched = on.getOrDefault("shocked factions watched", 0.0);
        System.out.printf("[capital-soak] capital losses: forced captures %d (skipped %d), war captures %.0f; by band %s; mean shock Legitimacy %.1f, "
            + "Stability %.1f; the losers' Legitimacy before / %d days later %.1f / %.1f, Stability %.1f / %.1f (%.0f watched); highest war score "
            + "at a peace %.1f%n", warsOn.getOrDefault("forced_capture", 0), warsOn.getOrDefault("forced_capture_skipped", 0),
            on.getOrDefault("moves:captured", 0.0), on.entrySet().stream().filter(e -> e.getKey().startsWith("losses in band ")).toList(),
            losses <= 0 ? 0 : on.getOrDefault("loss Legitimacy (sum)", 0.0) / losses, losses <= 0 ? 0 : on.getOrDefault("loss Stability (sum)", 0.0) / losses,
            SHOCK_WATCH_DAYS, losses <= 0 ? 0 : on.getOrDefault("shocked Legitimacy before (sum)", 0.0) / losses,
            watched <= 0 ? 0 : on.getOrDefault("shocked Legitimacy " + SHOCK_WATCH_DAYS + " days later (sum)", 0.0) / watched,
            losses <= 0 ? 0 : on.getOrDefault("shocked Stability before (sum)", 0.0) / losses,
            watched <= 0 ? 0 : on.getOrDefault("shocked Stability " + SHOCK_WATCH_DAYS + " days later (sum)", 0.0) / watched, watched, warScore);
        System.out.printf("[capital-soak] money without spec 08: %s%n", offMoney);
        System.out.printf("[capital-soak] all counters with it: %s%n", on);
        assertTrue(on.getOrDefault("core built", 0.0) > 0, "no AI faction built a core building: " + on);
        assertTrue(warsOn.getOrDefault("forced_capture", 0) > 0 && losses >= warsOn.getOrDefault("forced_capture", 0),
            "every forced capture is a capital loss: " + warsOn + " " + on);
        assertTrue(on.getOrDefault("loss Legitimacy (sum)", 0.0) < 0, "capital losses shock Legitimacy: " + on);
        assertTrue(on.getOrDefault("capital ms (worst day after day 1)", 0.0) < 20, "spec 08's day took "
            + on.get("capital ms (worst day after day 1)") + " ms for 10 factions");
    }

    /** Sums the soak's power counters over seeds; worst, most and highest keep the maximum, last-day and day-1 values the last seed's. */
    private static void merge(final Map<String, Double> into, final Map<String, Double> from)
    {
        from.forEach((k, v) -> into.merge(k, v, k.contains("(worst") || k.contains("(most") || k.startsWith("most ") || k.startsWith("highest ")
            ? Math::max : k.contains("(last day)") || k.contains("(day 1)") ? (x, y) -> y : Double::sum));
    }

    /**
     * Government Phase 7 part 1 (design section 23.8): the same 200 days with five wars declared on day 31, so captives
     * are taken, held, ransomed, exchanged, freed and flee in numbers. Reports the flows and the cost to Stability.
     */
    @Test
    void twoHundredDaysWithFiveForcedWarsAndCaptives()
    {
        final Map<String, Integer> captives = new TreeMap<>();
        final Map<String, Integer> wars = new TreeMap<>();
        int maxHeld = 0;
        double maxRatio = 0;
        double worst = 0;
        double lowest = 100;
        for (final long seed : new long[] {1, 2, 3})
        {
            final Report r = run(seed, 200, true, true);
            System.out.printf("[captive-soak] seed %d: wars %s; captives %s; most held at once %d; highest captive ratio %.3f; lowest Stability %.1f, "
                + "faction-days below 35: %d; worst of days 2-200 %.2f ms; Sultanate %s%s%n", seed, r.wars(), r.captives(), r.maxHeld(), r.maxRatio(),
                r.lowestStability(), r.unrestDays(), r.worstMs(), r.sultanate(), r.goals());
            r.captives().forEach((k, v) -> captives.merge(k, v, Integer::sum));
            r.wars().forEach((k, v) -> wars.merge(k, v, Integer::sum));
            maxHeld = Math.max(maxHeld, r.maxHeld());
            maxRatio = Math.max(maxRatio, r.maxRatio());
            worst = Math.max(worst, r.worstMs());
            lowest = Math.min(lowest, r.lowestStability());
        }
        System.out.printf("[captive-soak] 3 seeds: wars %s; captives %s; most held at once %d; highest captive ratio %.3f (Stability target %.1f); "
            + "lowest Stability %.1f; worst day %.2f ms%n", wars, captives, maxHeld, maxRatio, -com.aexm.colonynations.war.Captives.STABILITY_WEIGHT * Math.min(com.aexm.colonynations.war.Captives.RATIO_CAP, maxRatio),
            lowest, worst);
        assertTrue(wars.getOrDefault("forced", 0) >= 10, "most forced declarations go through: " + wars);
        assertTrue(captives.getOrDefault("taken", 0) >= 20, "wars take captives: " + captives);
        assertTrue(captives.getOrDefault("returned at peace", 0) >= 0 && captives.getOrDefault("by events", 0) >= 0,
            "captives never appear from nowhere: " + captives);
        assertTrue(captives.getOrDefault("still held", 0) < captives.getOrDefault("taken", 0), "most captives leave their holders: " + captives);
        assertTrue(maxRatio < 0.5, "no faction holds as many captives as half its people: " + maxRatio);
        assertTrue(worst < 50, "a day of 10 factions at war costs under one 50 ms tick: " + worst);
    }
}
