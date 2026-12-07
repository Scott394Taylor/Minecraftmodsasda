package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 4b (docs/religion/design.md sections 6.3, 6.4 and 19): settlements taken by occupation or cession, the
 * holder's policy and its conquest factors (worked example 3), risings and their exit, policy changes, the reset on a
 * reform, communal autonomy, the Sultanate's dervishes in occupied towns and the save.
 */
class ConquestTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 300;
    private static final Religion.Settings ON = Religion.Settings.defaults().withCustoms(false);
    private static final String LATIN = "latin_christianity";
    private static final String NORSE = "norse";
    private static final String ISLAM = "islam";

    @AfterEach
    void reset()
    {
        Religion.reset();
        Institutions.active = true;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population, final int x, final int temple)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.dimension = "minecraft:overworld";
        s.x = x;
        s.z = 0;
        s.buildings.add(new BuildingRecord("townhall", 1));
        if (temple > 0)
        {
            s.buildings.add(new BuildingRecord(Temples.TYPE, temple));
        }
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        if (n.capital == null)
        {
            n.capital = s.id;
        }
        return s;
    }

    private static Nation faction(final WorldState state, final String id, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.influence = 100;
        n.treasury.put(Treasury.CURRENCY, 100.0);
        n.goal = null;
        n.goal2 = null;
        state.nations.put(id, n);
        return n;
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    private static War war(final WorldState state, final String attacker, final String defender, final String... occupied)
    {
        final War w = new War();
        w.id = "w" + state.wars.size();
        w.attacker = attacker;
        w.defender = defender;
        w.startDay = DAY - 10;
        w.occupied.addAll(List.of(occupied));
        state.wars.add(w);
        return w;
    }

    private static void counts(final WorldState state, final String town, final Map<String, Integer> counts, final Map<String, Double> devotion)
    {
        final ReligionRecord.Town t = state.religion.town(town);
        t.counts = new LinkedHashMap<>(counts);
        t.devotion = new LinkedHashMap<>(devotion);
    }

    @Test
    void workedExampleThree()
    {
        // A Military Order State takes a Norse town of 20 (17 Norse at d = 40, 3 garrison Christians: x = 0.15).
        final WorldState state = world();
        final Nation mos = faction(state, "mos", "military_order_state");
        town(state, mos, "m0", 20, 0, 0);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 20, 2000, 0);
        war(state, "mos", "jar", "j0");
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        assertEquals("mos", Conquests.holder(state, j0), "the occupier's policy applies (design 6.4)");
        assertEquals(0, Conquests.taken(state, "j0", "mos", DAY));
        assertEquals(Conquests.NOT_TAKEN, Conquests.taken(state, "j0", "jar", DAY));
        final ReligionRecord.State holder = state.religion.state("mos");
        assertEquals(LATIN, holder.religion);
        assertEquals(Religion.CONQUEST_CONVERSION, holder.policy);

        final Map<String, Double> share = Map.of(NORSE, 0.85, LATIN, 0.15);
        final double p = Spread.chances(C, Spread.settings, NORSE, 40, share, null, holder.religion, holder.policy,
            Conquests.taken(state, "j0", "mos", DAY)).get(LATIN);
        // p = 0.01 x K 0.15 x (1 - 0.4) x C 1 x H 1 x P_to 4 = 0.0036.
        assertEquals(0.0036, p, 1e-12);
        // Corrected from design 7.1's "20 x 0.0036 = 0.072": only the 17 Norse can convert.
        assertEquals(0.0612, 17 * p, 1e-12);
        assertEquals(0.0017, Conquests.RISING_RATE * Conquests.minority(townOf(17, 3), LATIN), 1e-12);
        // After the window: P_to 2.0.
        assertEquals(0.0018, Spread.chances(C, Spread.settings, NORSE, 40, share, null, LATIN, Religion.CONQUEST_CONVERSION, 100).get(LATIN), 1e-12);
        // Incorporation: 1.5 in a conquered settlement, 1.0 elsewhere.
        assertEquals(1.5, Spread.policy(Religion.INCORPORATION, NORSE, "inca", "inca", 0));
        assertEquals(1.5, Spread.policy(Religion.INCORPORATION, NORSE, "inca", "inca", 500));
        assertEquals(1.0, Spread.policy(Religion.INCORPORATION, NORSE, "inca", "inca", Conquests.NOT_TAKEN));
        assertEquals(0.25, Spread.policy(Religion.CONQUEST_CONVERSION, LATIN, NORSE, LATIN, 0), "P_from is not a conquest factor");
        Conquests.settings = Conquests.settings.withEnabled(false);
        assertEquals(Conquests.NOT_TAKEN, Conquests.taken(state, "j0", "mos", DAY), "off: nothing counts as taken");
        assertEquals("jar", Conquests.holder(state, j0));
    }

    private static ReligionRecord.Town townOf(final int norse, final int latin)
    {
        final ReligionRecord.Town t = new ReligionRecord.Town();
        t.counts = new LinkedHashMap<>(Map.of(NORSE, norse, LATIN, latin));
        return t;
    }

    @Test
    void theHolderDecidesConversionsInAnOccupiedTown()
    {
        final WorldState state = world();
        final Nation mos = faction(state, "mos", "military_order_state");
        town(state, mos, "m0", 20, 0, 0);
        final Nation jar = faction(state, "jar", "jarldom");
        town(state, jar, "j0", 1000, 5000, 0);
        town(state, jar, "j1", 1000, -5000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        for (final String id : List.of("j0", "j1"))
        {
            counts(state, id, Map.of(NORSE, 850, LATIN, 150), Map.of(NORSE, 40.0, LATIN, 50.0));
        }
        war(state, "mos", "jar", "j0");
        ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        // j0 under the Order: 850 x 0.01 x 0.15 x 0.6 x 4 = 3.06 a day. j1 under its own Jarldom: Norse at home (H 0.5),
        // toleration: 850 x 0.01 x 0.15 x 0.6 x 0.5 = 0.38.
        final int occupied = state.religion.town("j0").converts.getOrDefault("norse>latin_christianity", 0);
        final int free = state.religion.town("j1").converts.getOrDefault("norse>latin_christianity", 0);
        assertTrue(occupied >= 3 && occupied <= 4, "occupied: " + occupied);
        assertTrue(free <= 1, "free: " + free);
    }

    @Test
    void occupationsAndCessionsAreRecordedAndDropped()
    {
        final WorldState state = world();
        final Nation mos = faction(state, "mos", "military_order_state");
        town(state, mos, "m0", 20, 0, 0);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 20, 2000, 0);
        final Settlement j1 = town(state, jar, "j1", 20, 2500, 0);
        final War w = war(state, "mos", "jar", "j0");
        Conquests.observe(state, DAY);
        final ReligionRecord.Conquest c = state.religion.conquests.get("j0");
        assertNotNull(c);
        assertEquals("mos", c.holder);
        assertEquals("jar", c.from);
        assertEquals(DAY, c.day);
        assertTrue(c.occupied);
        Conquests.observe(state, DAY + 5);
        assertEquals(DAY, state.religion.conquests.get("j0").day, "the same holder keeps its first day");

        // A peace cedes j0 twenty days later: the taking still counts from the occupation (design 19.1).
        j0.nation = "mos";
        jar.settlements.remove("j0");
        mos.settlements.add("j0");
        w.occupied.remove("j0");
        Conquests.ceded(state.religion, "j0", "jar", "mos", DAY + 20);
        assertEquals(DAY, state.religion.conquests.get("j0").day);
        assertFalse(state.religion.conquests.get("j0").occupied);
        w.endDay = DAY + 20;
        Conquests.observe(state, DAY + 21);
        assertNotNull(state.religion.conquests.get("j0"), "ceded: the holder holds it");
        assertEquals(21, Conquests.taken(state, "j0", "mos", DAY + 21));

        // An occupation that ends without a cession is forgotten; so is a ruin.
        final War w2 = war(state, "mos", "jar", "j1");
        Conquests.observe(state, DAY + 30);
        assertTrue(state.religion.conquests.containsKey("j1"));
        w2.occupied.clear();
        Conquests.observe(state, DAY + 31);
        assertFalse(state.religion.conquests.containsKey("j1"));
        j0.state = SettlementState.RUIN;
        Conquests.observe(state, DAY + 32);
        assertFalse(state.religion.conquests.containsKey("j0"));

        // A cession to a new holder starts a new record; off, nothing is recorded.
        j0.state = SettlementState.ABSTRACT;
        Conquests.ceded(state.religion, "j1", "jar", "mos", DAY + 40);
        assertEquals(DAY + 40, state.religion.conquests.get("j1").day);
        Conquests.settings = Conquests.settings.withEnabled(false);
        Conquests.ceded(state.religion, "j0", "jar", "mos", DAY + 40);
        assertFalse(state.religion.conquests.containsKey("j0"));
        assertNotNull(j1);
    }

    @Test
    void risingsFollowTheMinorityAndStopWithTheConverts()
    {
        final WorldState state = world();
        final Nation mos = faction(state, "mos", "military_order_state");
        town(state, mos, "m0", 20, 0, 0);
        final Nation jar = faction(state, "jar", "jarldom");
        town(state, jar, "j0", 20, 2000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        // The first day whose draw falls under 0.002 x 0.85 (draws are stable for the settlement and the day).
        long rise = DAY;
        while (Religion.unit("j0|rising|" + rise) >= Conquests.RISING_RATE * 0.85)
        {
            rise++;
        }
        Conquests.ceded(state.religion, "j0", "jar", "mos", rise - 5);
        counts(state, "j0", Map.of(NORSE, 17, LATIN, 3), Map.of(NORSE, 40.0, LATIN, 50.0));
        mos.gov.stability = 60;
        final List<Conquests.Rising> r = Conquests.risings(state, C, rise);
        assertEquals(1, r.size());
        assertEquals("mos", r.get(0).holder());
        assertEquals(0.85, r.get(0).minority(), 1e-12);
        assertEquals(55, mos.gov.stability, 1e-9, "Stability -5, the shock of a rising");
        assertEquals(1, state.religion.conquests.get("j0").risings);
        final FactionEvent last = mos.history.get(mos.history.size() - 1);
        assertEquals(FactionEvent.INSTITUTION, last.type);
        assertEquals(Religion.CONQUEST_CONVERSION, last.a);
        assertEquals("j0", last.b);

        // The Christburg exit: converts bring the minority below 20%, and no rising is rolled.
        counts(state, "j0", Map.of(NORSE, 3, LATIN, 17), Map.of(NORSE, 40.0, LATIN, 50.0));
        assertTrue(Conquests.risings(state, C, rise).isEmpty());
        // Outside the window, or under another policy, none either.
        counts(state, "j0", Map.of(NORSE, 17, LATIN, 3), Map.of(NORSE, 40.0, LATIN, 50.0));
        state.religion.conquests.get("j0").day = rise - 100;
        assertTrue(Conquests.risings(state, C, rise).isEmpty());
        state.religion.conquests.get("j0").day = rise - 5;
        state.religion.state("mos").policy = Religion.TOLERATION;
        assertTrue(Conquests.risings(state, C, rise).isEmpty());
        state.religion.state("mos").policy = Religion.CONQUEST_CONVERSION;
        assertEquals(1, Conquests.risings(state, C, rise).size());
    }

    @Test
    void policyChangesCostInfluenceAndNeedTheCouncil() throws java.io.IOException
    {
        final String text = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/colonynations/lang/en_us.json"));
        final com.google.gson.JsonObject lang = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
        for (final ReligionPolicies.Failure f : ReligionPolicies.Failure.values())
        {
            assertTrue(lang.has("colonynations.religion.policy_change.fail." + f.id()), f.id());
        }
        for (final ReligionPolicies.Outcome o : ReligionPolicies.Outcome.values())
        {
            assertTrue(lang.has("colonynations.religion.policy_change." + o.id()), o.id());
        }
        for (final String p : ReligionPolicies.ALL)
        {
            assertTrue(lang.has("colonynations.policy.religion." + p), "history line for " + p);
        }

        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        final ReligionRecord.State st = state.religion.state("mon");
        assertEquals(Religion.TOLERATION, st.policy);
        assertEquals(ReligionPolicies.Failure.NOT_ALLOWED, ReligionPolicies.check(mon, st, Religion.CONQUEST_CONVERSION, DAY));
        assertEquals(ReligionPolicies.Failure.ALREADY, ReligionPolicies.check(mon, st, Religion.TOLERATION, DAY));
        assertEquals(ReligionPolicies.Failure.UNKNOWN, ReligionPolicies.check(mon, st, "inquisition", DAY));
        mon.gov.influence = 20;
        assertEquals(ReligionPolicies.Failure.INFLUENCE, ReligionPolicies.check(mon, st, Religion.CONVERSION_PRESSURE, DAY));

        // Authority 60: the ruler decrees it.
        mon.gov.influence = 100;
        mon.gov.authority = 70;
        ReligionPolicies.Result r = ReligionPolicies.change(C, mon, st, Religion.CONVERSION_PRESSURE, DAY, 0.99);
        assertEquals(ReligionPolicies.Outcome.DECREED, r.outcome());
        assertEquals(Religion.CONVERSION_PRESSURE, st.policy);
        assertEquals(75, mon.gov.influence, 1e-9, "25 Influence");
        assertEquals("religion." + Religion.CONVERSION_PRESSURE, mon.history.get(mon.history.size() - 1).a);

        // Below it the council votes: 0.5 + (L - 50) / 100 + (S - 50) / 200.
        mon.gov.authority = 30;
        mon.gov.legitimacy = 50;
        mon.gov.stability = 50;
        assertEquals(0.5, ReligionPolicies.approval(C, mon), 1e-9);
        r = ReligionPolicies.change(C, mon, st, Religion.TOLERATION, DAY, 0.7);
        assertEquals(ReligionPolicies.Outcome.REJECTED, r.outcome());
        assertEquals(Religion.CONVERSION_PRESSURE, st.policy);
        assertEquals(62.5, mon.gov.influence, 1e-9, "half comes back");
        assertEquals("rejected", mon.history.get(mon.history.size() - 1).b);
        assertEquals(ReligionPolicies.Failure.COOLDOWN, ReligionPolicies.check(mon, st, Religion.TOLERATION, DAY + 9));
        r = ReligionPolicies.change(C, mon, st, Religion.TOLERATION, DAY + 10, 0.2);
        assertEquals(ReligionPolicies.Outcome.ADOPTED, r.outcome());
        assertEquals(Religion.TOLERATION, st.policy);

        mon.government = null;
        assertEquals(ReligionPolicies.Failure.NO_GOVERNMENT, ReligionPolicies.check(mon, st, Religion.CONVERSION_PRESSURE, DAY + 20));
    }

    @Test
    void allowedPoliciesFollowDesignSixThree()
    {
        for (final String g : C.governments.keySet())
        {
            assertTrue(ReligionPolicies.allowed(g, Religion.defaultPolicy(g)), g + " may hold its default");
        }
        assertEquals(List.of(Religion.TOLERATION, Religion.CONVERSION_PRESSURE), ReligionPolicies.allowed("monarchy"));
        assertEquals(List.of(Religion.CONVERSION_PRESSURE, Religion.CONQUEST_CONVERSION), ReligionPolicies.allowed("ecclesiastical_principality"));
        assertEquals(List.of(Religion.TOLERATION), ReligionPolicies.allowed("holy_lordship"), "D-R15");
        assertEquals(List.of(Religion.TOLERATION), ReligionPolicies.allowed(null));
        for (final String p : ReligionPolicies.ALL)
        {
            assertTrue(C.governments.keySet().stream().anyMatch(g -> ReligionPolicies.allowed(g, p)), p + " is allowed somewhere");
        }
    }

    @Test
    void aReformResetsAPolicyTheNewGovernmentMayNotHold()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        final ReligionRecord.State st = state.religion.state("mon");
        st.policy = Religion.CONVERSION_PRESSURE;
        mon.government = "ecclesiastical_principality";
        ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertEquals(Religion.CONVERSION_PRESSURE, st.policy, "allowed in both: kept");
        mon.government = "merchant_republic";
        ReligionDay.run(state, C, ON, Map.of(), DAY + 2);
        assertEquals(Religion.TOLERATION, st.policy, "not allowed for a Merchant Republic: its default");
        assertEquals(LATIN, st.religion);
    }

    @Test
    void communalAutonomyHoldsTheProtectedCommunitiesDevotion()
    {
        final WorldState state = world();
        final Nation sul = faction(state, "sul", "sultanate");
        town(state, sul, "s0", 100, 0, 0);
        assertTrue(Institutions.has(C, sul, Conquests.COMMUNAL_AUTONOMY), "in play since Phase 4b");
        assertTrue(Institutions.has(C, faction(state, "mos", "military_order_state"), Religion.CONQUEST_CONVERSION));
        Spread.settings = Spread.settings.withEnabled(false);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        counts(state, "s0", Map.of(ISLAM, 70, LATIN, 25, NORSE, 5), Map.of(ISLAM, 50.0, LATIN, 20.0, NORSE, 20.0));
        for (long d = DAY + 1; d < DAY + 200; d++)
        {
            ReligionDay.run(state, C, ON, Map.of(), d);
        }
        final ReligionRecord.Town t = state.religion.town("s0");
        // 25% is a protected community of its own: T = 20 + 35 x 0.5 = 37.5; 5% is too small: T = 20.
        assertEquals(37.5, t.devotion.get(LATIN), 0.5);
        assertEquals(20.0, t.devotion.get(NORSE), 0.5);

        Institutions.active = false;
        for (long d = DAY + 200; d < DAY + 400; d++)
        {
            ReligionDay.run(state, C, ON, Map.of(), d);
        }
        assertEquals(20.0, t.devotion.get(LATIN), 0.5, "without the institution: no clergy of its own");
    }

    @Test
    void theSultanatesDervishesWorkInTownsItOccupies()
    {
        final WorldState state = world();
        final Nation sul = faction(state, "sul", "sultanate");
        town(state, sul, "s0", 40, 0, 2);
        final Nation mon = faction(state, "mon", "monarchy");
        final Settlement m0 = town(state, mon, "m0", 30, 300, 2);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 600, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        counts(state, "m0", Map.of(LATIN, 30), Map.of(LATIN, 50.0));
        counts(state, "j0", Map.of(NORSE, 30), Map.of(NORSE, 50.0));
        assertEquals(Missions.Failure.SCOPE, Missions.mission(state, C, sul, m0, null, DAY).failure(), "not its own");
        war(state, "sul", "mon", "m0");
        assertTrue(Missions.mission(state, C, sul, m0, null, DAY).ok(), "a town it occupies: own and newly conquered (6.1)");
        // A Latin monarchy at war still may not preach in a town it does not hold; in one it occupies, it may.
        war(state, "mon", "jar");
        assertEquals(Missions.Failure.AT_WAR, Missions.mission(state, C, mon, j0, null, DAY).failure());
        state.wars.get(1).occupied.add("j0");
        assertTrue(Missions.mission(state, C, mon, j0, null, DAY).ok());
    }

    @Test
    void conquestsSaveAndRepair()
    {
        final WorldState state = world();
        final Nation mos = faction(state, "mos", "military_order_state");
        town(state, mos, "m0", 20, 0, 0);
        Conquests.ceded(state.religion, "x1", "jar", "mos", DAY);
        state.religion.conquests.get("x1").risings = 2;
        state.religion.states.computeIfAbsent("mos", k -> new ReligionRecord.State()).policyCooldown = DAY + 3;
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        final ReligionRecord.Conquest c = back.religion.conquests.get("x1");
        assertEquals("mos", c.holder);
        assertEquals("jar", c.from);
        assertEquals(DAY, c.day);
        assertEquals(2, c.risings);
        assertEquals(DAY + 3, back.religion.state("mos").policyCooldown);
        back.religion.conquests = null;
        back.religion.repair();
        assertNotNull(back.religion.conquests);
        back.religion.conquests.put("bad", new ReligionRecord.Conquest());
        back.religion.repair();
        assertNull(back.religion.conquests.get("bad"));
    }
}
