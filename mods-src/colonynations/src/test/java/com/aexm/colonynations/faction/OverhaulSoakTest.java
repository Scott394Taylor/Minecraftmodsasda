package com.aexm.colonynations.faction;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.diplomacy.Alliances;
import com.aexm.colonynations.overhaul.diplomacy.Confederation;
import com.aexm.colonynations.overhaul.diplomacy.Crises;
import com.aexm.colonynations.overhaul.diplomacy.Crisis;
import com.aexm.colonynations.overhaul.diplomacy.Deals;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.Pacts;
import com.aexm.colonynations.overhaul.diplomacy.Promises;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.MinorEnvoys;
import com.aexm.colonynations.overhaul.order.MinorFactions;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.siege.SiegeCamps;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * spec 10 Phase 8, deliverable 7 in the unit tests (docs/overhaul/design.md 18): 200 days, 12 AI factions and 6 minor
 * factions. {@link FactionSoakTest}'s world and day (economy, governments, AI diplomacy, wars) with spec 10's own day on
 * top, as the server runs it: {@code OrderDay.run} (governors, Allegiance, Public Order, Free Cities, decrees) and
 * {@code DiplomacyDay.run} (visibility, agendas, grievances, promises, Reliability, pacts, alliances, confederation,
 * denouncements, envoys and suzerains, Coalition Crises); sieges and capture choices run inside 01's war day. Every
 * spec 10 switch at its shipped default (all on, as {@code OverhaulConfig}). Not here: regions and provinces (they need
 * the region generator over real terrain; part 2), real colonies, the player, Public Order's output term on simulated
 * towns (the server keeps it in {@code OrderService}), the client.
 */
class OverhaulSoakTest
{
    private static final int DAYS = 200;
    private static final int CAP = 200;
    /** Six minor factions between the capitals (FactionSoakTest's capitals sit at x -6000..6000 step 3000, z 0 and 3000). */
    private static final int[][] MINORS = {{-4500, 1500}, {-1500, 1500}, {1500, 1500}, {4500, 1500}, {7500, 1500}, {0, -1500}};
    private static final Set<String> PLAINS = Set.of("c:is_plains", "c:is_temperate/overworld");

    /** What the overhaul layer saw over a run. */
    static final class Seen implements FactionSoakTest.Layer
    {
        final Map<String, Double> stats = new TreeMap<>();
        final Set<String> wars = new HashSet<>();
        final Set<String> crises = new HashSet<>();
        final Set<String> treaties = new HashSet<>();
        final Set<String> sieges = new HashSet<>();
        final Set<String> captures = new HashSet<>();
        final Set<String> freeCities = new HashSet<>();
        final Set<String> suzerains = new HashSet<>();
        long worstNanos;
        double lowestAllegiance = 100;
        String lowestWhere = "";
        int minorsFounded;
        WorldState last;

        @Override
        public void setup(final WorldState state, final Content content, final List<Nation> factions, final long seed)
        {
            // Two more AI factions: 12 in all (spec 10 deliverable 7).
            FactionSoakTest.capital(state, content, "valeborn", "polis", List.of("plains", "inland"), 9000, 0, seed * 1000 + 1000);
            FactionSoakTest.capital(state, content, "northfolk", "monarchy", List.of("forest", "inland"), 9000, 3000, seed * 1000 + 1100);
            for (int i = 0; i < MINORS.length; i++)
            {
                final Settlement s = MinorFactions.found(state, content, new SitePlanner.Site(0, 0, MINORS[i][0], MINORS[i][1], seed * 7 + i * 31L),
                    "minecraft:overworld", 64, PLAINS, 3000, 0);
                if (s != null)
                {
                    minorsFounded++;
                }
            }
        }

        @Override
        public void day(final WorldState state, final Content content, final long day)
        {
            final long t0 = System.nanoTime();
            final OrderDay.Result order = OrderDay.run(state, content, null, null, Allegiance.settings, day, day);
            final DiplomacyDay.Result dip = DiplomacyDay.run(state, content, day, day, CAP);
            final long dt = System.nanoTime() - t0;
            if (day > 1)
            {
                worstNanos = Math.max(worstNanos, dt);
            }
            stats.merge("overhaul ms (sum)", dt / 1e6, Double::sum);
            for (final OrderDay.Event e : order.events())
            {
                stats.merge("order " + e.kind().name().toLowerCase(java.util.Locale.ROOT), 1.0, Double::sum);
            }
            stats.merge("grievances raised", (double) dip.grievances(), Double::sum);
            stats.merge("denouncements", (double) dip.denouncements(), Double::sum);
            stats.merge("promises asked", (double) dip.promises().asked(), Double::sum);
            stats.merge("promises kept", (double) dip.promises().kept(), Double::sum);
            stats.merge("promises broken", (double) dip.promises().broken(), Double::sum);
            for (final War w : state.wars)
            {
                wars.add(w.id);
                for (final String l : w.log)
                {
                    final int at = l.indexOf("capture_");
                    if (at >= 0)
                    {
                        captures.add(w.id + "|" + l);
                    }
                }
            }
            for (final Map.Entry<String, com.aexm.colonynations.overhaul.order.OrderRecord> e : state.overhaul.orders.entrySet())
            {
                final Settlement t = state.settlement(e.getKey());
                final Nation n = t == null || t.nation == null ? null : state.nation(t.nation);
                if (n != null && !e.getKey().equals(n.capital) && e.getValue().allegiance < lowestAllegiance)
                {
                    lowestAllegiance = e.getValue().allegiance;
                    lowestWhere = "day " + day + (e.getValue().captured >= 0 ? " captured" : "");
                }
            }
            for (final Crisis c : state.overhaul.diplomacy.crises)
            {
                crises.add(c.id);
            }
            for (final Treaty t : state.treaties)
            {
                treaties.add(t.type + "|" + t.id);
            }
            sieges.addAll(state.overhaul.sieges.keySet().stream().map(k -> k + "@" + state.overhaul.sieges.get(k).war).toList());
            for (final MinorRecord m : state.overhaul.minors.values())
            {
                if (MinorRecord.FREE_CITY.equals(m.origin))
                {
                    freeCities.add(m.nation);
                }
                if (m.suzerain != null)
                {
                    suzerains.add(m.nation + "<-" + m.suzerain);
                }
            }
            last = state;
        }

        Map<String, Object> report()
        {
            final Map<String, Object> r = new TreeMap<>(stats);
            final WorldState s = last;
            r.put("ai factions standing at the end", s.nations.values().stream().filter(n -> n.isAi() && !n.ended() && !n.minor).count());
            r.put("minor factions standing at the end", s.nations.values().stream().filter(n -> n.minor && !n.ended()).count());
            r.put("factions ended", s.nations.values().stream().filter(Nation::ended).count());
            r.put("minors founded", minorsFounded);
            r.put("free cities formed", freeCities.size());
            r.put("suzerain pairs seen", suzerains.size());
            r.put("wars seen", wars.size());
            r.put("crises seen", crises.size());
            r.put("treaties seen", treaties.size());
            final Map<String, Integer> byType = new TreeMap<>();
            treaties.forEach(t -> byType.merge(t.substring(0, t.indexOf('|')), 1, Integer::sum));
            r.put("treaties by type", byType);
            r.put("siege camps seen", sieges.size());
            final Map<String, Integer> byChoice = new TreeMap<>();
            for (final String c : captures)
            {
                final String rest = c.substring(c.indexOf("capture_") + "capture_".length());
                byChoice.merge(rest.contains(" ") ? rest.substring(0, rest.indexOf(' ')) : rest, 1, Integer::sum);
            }
            r.put("captures by choice", byChoice);
            r.put("grievance pairs at the end", s.overhaul.diplomacy.grievances.size());
            r.put("worst overhaul day ms (after day 1)", worstNanos / 1e6);
            r.put("lowest Allegiance of a town not a capital", Math.round(lowestAllegiance * 10) / 10.0 + " (" + lowestWhere + ")");
            return r;
        }
    }

    static Seen run(final long seed)
    {
        final DiplomacyRules.Settings dr = DiplomacyRules.settings;
        final Visibility.Settings vi = Visibility.settings;
        final Promises.Settings pr = Promises.settings;
        final Deals.Settings de = Deals.settings;
        final Alliances.Settings al = Alliances.settings;
        final Pacts.Settings pa = Pacts.settings;
        final Confederation.Settings co = Confederation.settings;
        final MinorEnvoys.Settings en = MinorEnvoys.settings;
        final MinorFactions.Settings mi = MinorFactions.settings;
        final Crises.Settings cr = Crises.settings;
        final SiegeCamps.Settings si = SiegeCamps.settings;
        final Captures.Settings ca = Captures.settings;
        final Allegiance.Settings ag = Allegiance.settings;
        final PublicOrder.Settings po = PublicOrder.settings;
        final Governors.Settings go = Governors.settings;
        final Decrees.Settings dc = Decrees.settings;
        final Seen seen = new Seen();
        try
        {
            DiplomacyRules.settings = DiplomacyRules.Settings.defaults();
            Visibility.settings = Visibility.Settings.defaults();
            Promises.settings = Promises.Settings.defaults();
            Deals.settings = Deals.Settings.defaults();
            Alliances.settings = Alliances.Settings.defaults();
            Pacts.settings = Pacts.Settings.defaults();
            Confederation.settings = Confederation.Settings.defaults();
            MinorEnvoys.settings = MinorEnvoys.Settings.defaults();
            MinorFactions.settings = MinorFactions.Settings.defaults();
            Crises.settings = Crises.Settings.defaults();
            SiegeCamps.settings = SiegeCamps.Settings.defaults();
            Captures.settings = Captures.Settings.defaults();
            Allegiance.settings = Allegiance.Settings.defaults();
            PublicOrder.settings = PublicOrder.Settings.defaults();
            Governors.settings = Governors.Settings.defaults();
            Decrees.settings = Decrees.Settings.defaults();
            FactionSoakTest.layer = seen;
            FactionSoakTest.run(seed, DAYS, true, false, false, false, -1);
        }
        finally
        {
            FactionSoakTest.layer = null;
            DiplomacyRules.settings = dr;
            Visibility.settings = vi;
            Promises.settings = pr;
            Deals.settings = de;
            Alliances.settings = al;
            Pacts.settings = pa;
            Confederation.settings = co;
            MinorEnvoys.settings = en;
            MinorFactions.settings = mi;
            Crises.settings = cr;
            SiegeCamps.settings = si;
            Captures.settings = ca;
            Allegiance.settings = ag;
            PublicOrder.settings = po;
            Governors.settings = go;
            Decrees.settings = dc;
            Captures.drain();
        }
        return seen;
    }

    @Test
    void twoHundredDaysTwelveFactionsSixMinors()
    {
        for (long seed = 1; seed <= 3; seed++)
        {
            final Seen s = run(seed);
            assertNotNull(s.last, "the layer ran");
            final Map<String, Object> r = s.report();
            System.out.println("[overhaul-soak] seed " + seed + " " + r);
            assertEquals(6, s.minorsFounded, "six minor factions founded");
            assertTrue(s.last.nations.values().stream().filter(n -> n.isAi() && !n.minor).count() >= 12, "twelve AI factions");
            // the overhaul's own day stays small next to a 50 ms tick (design 13.3 budget)
            assertTrue(s.worstNanos / 1e6 < 50, "worst overhaul day " + s.worstNanos / 1e6 + " ms");
            assertFalse(Double.isNaN((Double) r.getOrDefault("overhaul ms (sum)", 0.0)));
        }
    }

    @Test
    void theSameSeedGivesTheSameRun()
    {
        final Map<String, Object> a = run(5).report();
        final Map<String, Object> b = run(5).report();
        a.keySet().removeIf(k -> k.contains("ms"));
        b.keySet().removeIf(k -> k.contains("ms"));
        assertEquals(a, b);
    }
}
