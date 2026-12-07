package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.threat.Threat;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 5a part 1 (docs/religion/design.md sections 8.1, 8.2, 8.4 and 20): shared faith, friction and its
 * worked example, the pious leader, treaty value, the religious bloc, incidents, Goals' {@code other_religion} and the
 * save.
 */
class FrictionTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 300;
    private static final Religion.Settings ON = Religion.Settings.defaults().withCustoms(false);
    private static final String LATIN = "latin_christianity";
    private static final String ISLAM = "islam";
    private static final BiPredicate<String, String> BORDER = (a, b) -> true;

    @AfterEach
    void reset()
    {
        Religion.reset();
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

    /** Factions with one town each (x apart by 2,000), their state religions set by a religion day. */
    private static WorldState world(final String... idGov)
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        for (int i = 0; i < idGov.length; i += 2)
        {
            town(state, faction(state, idGov[i], idGov[i + 1]), idGov[i] + "0", 20, i * 1000, 0);
        }
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        return state;
    }

    private static ReligionRecord.Mission mission(final WorldState state, final String faction, final String target, final long start)
    {
        final ReligionRecord.Mission m = new ReligionRecord.Mission();
        m.id = "m" + state.religion.missions.size();
        m.tradition = state.religion.state(faction).religion;
        m.faction = faction;
        m.from = faction + "0";
        m.target = target;
        m.start = start;
        m.end = start + 30;
        state.religion.missions.add(m);
        return m;
    }

    private static void days(final WorldState state, final BiPredicate<String, String> borders, final long from, final long to)
    {
        for (long d = from; d <= to; d++)
        {
            FaithRelations.day(state, C, borders, d);
        }
    }

    @Test
    void fTypeFollowsDesignEightTwo()
    {
        assertEquals(1.0, FaithRelations.fType(C, LATIN, ISLAM), "two universalizing religions");
        assertEquals(0.4, FaithRelations.fType(C, LATIN, "norse"), "universalizing and ethnic");
        assertEquals(0.4, FaithRelations.fType(C, ISLAM, "shinbutsu"), "universalizing and mixed");
        assertEquals(0.0, FaithRelations.fType(C, "norse", "inca"), "two ethnic religions: low friction abroad");
        assertEquals(0.0, FaithRelations.fType(C, LATIN, LATIN));
        assertEquals(0.0, FaithRelations.fType(C, LATIN, null));
        assertEquals(1.5, FaithRelations.friction(C, LATIN, ISLAM, true), 1e-12);
        assertEquals(0.6, FaithRelations.friction(C, LATIN, "norse", true), 1e-12);
    }

    @Test
    void workedExampleSultanateAndMonarchy()
    {
        final WorldState state = world("sul", "sultanate", "mon", "monarchy");
        assertEquals(ISLAM, state.religion.state("sul").religion);
        assertEquals(LATIN, state.religion.state("mon").religion);
        final Relation r = state.relationOrCreate("sul", "mon");
        mission(state, "mon", "sul0", DAY + 1);
        FaithRelations.day(state, C, BORDER, DAY + 1);
        // f = 1.0 x 1.5 = 1.5; the threat intent gets 0.10 x min(1, 1.5) = 0.10.
        assertEquals(1.5, FaithRelations.friction(state, "sul", "mon"), 1e-12);
        assertEquals(1.5, FaithRelations.friction(state, "mon", "sul"), 1e-12);
        assertEquals(-0.5, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12, "0.5 a day");
        final Threat.Intent intent = Threat.intent(C.threat(), new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, false,
            FaithRelations.friction(state, "mon", "sul")));
        assertEquals(0.10, intent.value(), 1e-12);
        assertEquals(List.of("religion"), intent.reasons());
        // The opinion drifts toward -8 x 1.5 = -12 and stays there.
        days(state, BORDER, DAY + 2, DAY + 29);
        assertEquals(-12, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12);
        assertEquals(-12, Relations.opinion(r, DAY + 29), 1e-12);
        // The mission ends: f = 1.0, back up toward -8.
        FaithRelations.day(state, C, BORDER, DAY + 31);
        assertEquals(1.0, FaithRelations.friction(state, "sul", "mon"), 1e-12);
        assertEquals(-11.5, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12);
        days(state, BORDER, DAY + 32, DAY + 40);
        assertEquals(-8, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12);
    }

    @Test
    void frictionNeedsContact()
    {
        final WorldState state = world("sul", "sultanate", "mon", "monarchy", "jar", "jarldom", "sap", "sapa_empire");
        final Relation far = state.relationOrCreate("sul", "mon");
        final Relation ethnic = state.relationOrCreate("jar", "sap");
        final Relation mixed = state.relationOrCreate("jar", "mon");
        days(state, null, DAY + 1, DAY + 5);
        assertEquals(0, FaithRelations.friction(state, "sul", "mon"));
        assertTrue(far.modifiers.isEmpty(), "no border, no mission: no friction");
        // A mission alone is contact (design 8.2).
        mission(state, "mon", "sul0", DAY + 6);
        FaithRelations.day(state, C, null, DAY + 6);
        assertEquals(1.5, FaithRelations.friction(state, "sul", "mon"), 1e-12);
        // Two ethnic religions on one border: no friction; universalizing and ethnic: 0.4.
        days(state, BORDER, DAY + 7, DAY + 20);
        assertEquals(0, FaithRelations.friction(state, "jar", "sap"));
        assertTrue(ethnic.modifiers.isEmpty());
        assertEquals(0.4, FaithRelations.friction(state, "jar", "mon"), 1e-12);
        assertEquals(-3.2, FaithRelations.modifier(mixed, FaithRelations.FRICTION), 1e-12);
    }

    @Test
    void sharedFaithDriftsUpAndFadesWhenOneConverts()
    {
        final WorldState state = world("m1", "monarchy", "m2", "merchant_republic");
        final Relation r = state.relationOrCreate("m1", "m2");
        FaithRelations.day(state, C, BORDER, DAY + 1);
        assertEquals(0.5, FaithRelations.modifier(r, FaithRelations.SHARED_FAITH), 1e-12);
        days(state, BORDER, DAY + 2, DAY + 30);
        assertEquals(10, FaithRelations.modifier(r, FaithRelations.SHARED_FAITH), 1e-12, "capped at +10");
        assertEquals(0, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12, "one religion: no friction");
        assertEquals(FaithRelations.TREATY_VALUE, FaithRelations.treatyValue(state, state.nation("m1"), state.nation("m2")));
        // m2 turns to Islam: shared faith fades by 0.5 a day and is gone at 0; friction starts.
        state.religion.state("m2").religion = ISLAM;
        FaithRelations.day(state, C, BORDER, DAY + 31);
        assertEquals(9.5, FaithRelations.modifier(r, FaithRelations.SHARED_FAITH), 1e-12);
        assertEquals(-0.5, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12);
        assertEquals(0, FaithRelations.treatyValue(state, state.nation("m1"), state.nation("m2")));
        days(state, BORDER, DAY + 32, DAY + 60);
        assertTrue(r.modifiers.stream().noneMatch(m -> FaithRelations.SHARED_FAITH.equals(m.reason)), "removed at 0");
        // Off: both modifiers fade, and nothing between them counts.
        FaithRelations.settings = new FaithRelations.Settings(false);
        assertEquals(0, FaithRelations.friction(state, "m1", "m2"));
        days(state, BORDER, DAY + 61, DAY + 80);
        assertTrue(r.modifiers.isEmpty());
        state.religion.state("m2").religion = LATIN;
        assertEquals(0, FaithRelations.treatyValue(state, state.nation("m1"), state.nation("m2")));
        // With the whole religion module off, a religion day lets the modifiers fade too.
        FaithRelations.settings = FaithRelations.Settings.defaults();
        days(state, BORDER, DAY + 81, DAY + 85);
        assertEquals(2.5, FaithRelations.modifier(r, FaithRelations.SHARED_FAITH), 1e-12);
        final Religion.Settings off = ON.withEnabled(false);
        for (long d = DAY + 86; d <= DAY + 90; d++)
        {
            ReligionDay.run(state, C, off, Map.of(), null, BORDER, d);
        }
        assertEquals(0, FaithRelations.modifier(r, FaithRelations.SHARED_FAITH), 1e-12);
    }

    @Test
    void aPiousLeaderIsLessPatientWithOtherFaithsInContact()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate", "jar", "jarldom", "sap", "sapa_empire");
        state.nation("mon").gov.leaderTraits.add("pious_leader");
        state.nation("jar").gov.leaderTraits.add("pious_leader");
        assertEquals(-5, FaithRelations.otherFaithOpinion(C, state.nation("mon")), 1e-12);
        final Relation r = state.relationOrCreate("mon", "sul");
        final Relation ethnic = state.relationOrCreate("jar", "sap");
        days(state, BORDER, DAY + 1, DAY + 40);
        // -8 x 1.0 - 5 = -13 (D-R40: the trait's -5 adds to the target).
        assertEquals(-13, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12);
        assertEquals(1.0, FaithRelations.friction(state, "mon", "sul"), 1e-12, "the trait does not change f");
        assertEquals(-5, FaithRelations.modifier(ethnic, FaithRelations.FRICTION), 1e-12);
        // Out of contact the trait does nothing.
        days(state, null, DAY + 41, DAY + 80);
        assertEquals(0, FaithRelations.modifier(r, FaithRelations.FRICTION), 1e-12);
    }

    @Test
    void theReligiousBlocCountsCoReligionistsInGoodStanding()
    {
        final WorldState state = world("m1", "monarchy", "m2", "merchant_republic", "m3", "ecclesiastical_principality",
            "m4", "military_order_state", "sul", "sultanate");
        bop(state, "m2", 150);
        bop(state, "m3", 400);
        bop(state, "m4", 100);
        bop(state, "sul", 300);
        state.relationOrCreate("m1", "m2").base = 30;
        state.relationOrCreate("m1", "m3").base = 20;
        state.relationOrCreate("m1", "sul").base = 60;
        assertEquals(1.5, FaithRelations.bloc(state, "m1", DAY), 1e-12, "m3 at opinion 20, m4 without a relation, sul of another faith");
        state.relation("m1", "m3").base = 25;
        assertEquals(3.0, FaithRelations.bloc(state, "m1", DAY), 1e-12, "(150 + 400) / 100 capped at 3");
        state.nation("m3").endedDay = DAY;
        assertEquals(1.5, FaithRelations.bloc(state, "m1", DAY), 1e-12, "an ended faction does not count");
        assertEquals(0, FaithRelations.bloc(state, "sul", DAY), 1e-12);
        FaithRelations.settings = new FaithRelations.Settings(false);
        assertEquals(0, FaithRelations.bloc(state, "m1", DAY), 1e-12);
    }

    private static void bop(final WorldState state, final String id, final double bop)
    {
        final PowerRecord p = new PowerRecord();
        p.bop = bop;
        state.power.put(id, p);
    }

    @Test
    void incidentsStackFadeAndAreRemembered()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        for (int i = 0; i < 4; i++)
        {
            assertNotNull(FaithRelations.incident(state, FaithRelations.FESTIVAL_DISPUTE_KIND, "mon", "sul", null, DAY));
        }
        final Relation r = state.relation("mon", "sul");
        assertEquals(-30, Relations.opinion(r, DAY), 1e-12, "at most 3 at once");
        assertEquals(-15, Relations.opinion(r, DAY + 30), 1e-12, "fading over 60 days");
        assertEquals(0, Relations.opinion(r, DAY + 60), 1e-12);
        assertTrue(FaithRelations.recentIncident(state, "sul", "mon", DAY + 119));
        assertFalse(FaithRelations.recentIncident(state, "sul", "mon", DAY + 120), "120 days for the casus belli");
        FaithRelations.day(state, C, null, DAY + 120);
        assertTrue(state.religion.incidents.isEmpty(), "forgotten after 120 days");

        // A refused missionary: one incident a pair in 60 days.
        assertNotNull(FaithRelations.refused(state, "mon", "sul", "sul0", DAY + 200));
        assertNull(FaithRelations.refused(state, "sul", "mon", "mon0", DAY + 259));
        assertNotNull(FaithRelations.refused(state, "mon", "sul", "sul0", DAY + 260));
        assertTrue(Missions.refuses(Missions.Failure.BANNED));
        assertTrue(Missions.refuses(Missions.Failure.HOSTILE));
        assertFalse(Missions.refuses(Missions.Failure.AT_WAR));
        assertFalse(Missions.refuses(null));

        FaithRelations.settings = new FaithRelations.Settings(false);
        assertNull(FaithRelations.incident(state, FaithRelations.CONGREGATION_CLOSED, "mon", "sul", "sul0", DAY + 300));
    }

    @Test
    void aCongregationClosedByABanIsAnIncident()
    {
        final WorldState state = world("mon", "monarchy", "sho", "shogunate");
        assertEquals(Religion.REGISTRATION_BAN, state.religion.state("sho").policy);
        final ReligionRecord.Congregation g = new ReligionRecord.Congregation();
        g.id = "g1";
        g.tradition = LATIN;
        g.faction = "mon";
        g.settlement = "sho0";
        g.day = DAY;
        state.religion.congregations.add(g);
        final Missions.Day md = Missions.day(state, C, null, DAY + 1);
        assertEquals(1, md.closed());
        assertEquals(1, md.incidents().size());
        final ReligionRecord.Incident i = md.incidents().get(0);
        assertEquals(FaithRelations.CONGREGATION_CLOSED, i.kind);
        assertEquals("mon", i.a);
        assertEquals("sho", i.b);
        assertEquals("sho0", i.settlement);
        assertEquals(-10, FaithRelations.modifier(state.relation("mon", "sho"), FaithRelations.INCIDENT), 1e-12);
    }

    @Test
    void anAiMissionaryTurnedAwayIsAnIncident()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "mon0", 20, 0, 2);
        final Nation sho = faction(state, "sho", "shogunate");
        town(state, sho, "sho0", 30, 300, 0);
        final Nation jar = faction(state, "jar", "jarldom");
        town(state, jar, "jar0", 30, 450, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        counts(state, "mon0", LATIN, 20);
        counts(state, "sho0", "shinbutsu", 30);
        counts(state, "jar0", "norse", 30);
        mon.goal = "faith_propagation";
        state.religion.missionsDay = -1;
        ReligionRecord.Incident refused = null;
        ReligionRecord.Mission sent = null;
        for (long d = DAY + 1; d <= DAY + 10 && sent == null; d++)
        {
            final Missions.Day md = Missions.day(state, C, null, d);
            if (!md.incidents().isEmpty())
            {
                refused = md.incidents().get(0);
            }
            if (!md.sent().isEmpty())
            {
                sent = md.sent().get(0);
            }
        }
        assertNotNull(refused, "the Shogunate's registration ban turns the Latin missionary away");
        assertEquals(FaithRelations.MISSION_REFUSED, refused.kind);
        assertEquals("mon", refused.a);
        assertEquals("sho", refused.b);
        assertEquals("sho0", refused.settlement);
        assertNotNull(sent, "the missionary goes on to the next town");
        assertEquals("jar0", sent.target);
        assertEquals(1, state.religion.incidents.size());
    }

    private static void counts(final WorldState state, final String town, final String tradition, final int people)
    {
        state.religion.town(town).counts = new LinkedHashMap<>(Map.of(tradition, people));
    }

    @Test
    void aFestivalOnABorderCanBringADispute()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        final Relation r = state.relationOrCreate("mon", "sul");
        long d = DAY + 1;
        while (Religion.unit(r.key() + "|festival_dispute|" + d) >= FaithRelations.FESTIVAL_DISPUTE)
        {
            d++;
        }
        assertTrue(FaithRelations.day(state, C, BORDER, d).isEmpty(), "no festival today");
        state.religion.incidents.clear();
        state.religion.state("mon").today = new java.util.ArrayList<>(List.of("holy_days"));
        final List<ReligionRecord.Incident> out = FaithRelations.day(state, C, BORDER, d);
        assertEquals(1, out.size());
        assertEquals(FaithRelations.FESTIVAL_DISPUTE_KIND, out.get(0).kind);
        assertNull(out.get(0).settlement);
        assertTrue(FaithRelations.day(state, C, null, d).isEmpty(), "border towns only");
    }

    @Test
    void goalsOtherReligionMatchesWhenStateReligionsDiffer()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate", "m2", "merchant_republic");
        state.nation("mon").goal = "faith_propagation";
        assertTrue(Goals.interactions(state, C, state.nation("mon"), state.nation("sul")).stream()
            .anyMatch(m -> "faith_other_religion".equals(m.def().id)));
        assertTrue(Goals.interactions(state, C, state.nation("mon"), state.nation("m2")).stream()
            .noneMatch(m -> "faith_other_religion".equals(m.def().id)), "one religion");
        Religion.settings = Religion.settings.withEnabled(false);
        assertFalse(FaithRelations.differ(state, state.nation("mon"), state.nation("sul")));
    }

    @Test
    void sixtyFactionsInContactCostLittle()
    {
        final String[] govs = {"monarchy", "jarldom", "sultanate", "polis", "shogunate", "pharaonic_throne", "mining_free_town", "sapa_empire",
            "holy_lordship", "merchant_republic", "ecclesiastical_principality", "military_order_state"};
        final String[] idGov = new String[120];
        for (int i = 0; i < 60; i++)
        {
            idGov[2 * i] = "f" + i;
            idGov[2 * i + 1] = govs[i % govs.length];
        }
        final WorldState state = world(idGov);
        for (int i = 0; i < 60; i++)
        {
            for (int j = i + 1; j < 60; j++)
            {
                state.relationOrCreate("f" + i, "f" + j);
            }
        }
        for (int i = 0; i < 75; i++)
        {
            mission(state, "f" + (i % 60), "f" + ((i * 7 + 3) % 60) + "0", DAY);
        }
        // Every pair borders (worst case): 1,770 relations, 75 missions.
        days(state, BORDER, DAY + 1, DAY + 10);
        final int days = 30;
        final long t0 = System.nanoTime();
        days(state, BORDER, DAY + 11, DAY + 10 + days);
        final double ms = (System.nanoTime() - t0) / 1e6 / days;
        System.out.println(String.format(java.util.Locale.ROOT,
            "[perf] faith relations, 60 factions, 1770 pairs all bordering, 75 missions: %.3f ms a day; %d pairs in friction",
            ms, state.religion.friction.size()));
        assertTrue(state.religion.friction.size() > 500);
        // Budget 1 ms (a game choice, Rule 5); CI runners vary up to about 2.5x, so the hard limit is 10 ms.
        assertTrue(ms < 10.0, "faith relations cost " + ms + " ms a day");
    }

    @Test
    void everyIncidentHasALangLine() throws java.io.IOException
    {
        final String text = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/colonynations/lang/en_us.json"));
        final com.google.gson.JsonObject lang = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
        for (final String k : FaithRelations.KINDS)
        {
            assertTrue(lang.has("colonynations.news.religion.incident." + k), k);
            assertTrue(lang.has("colonynations.religion.incident." + k), k);
        }
        for (final String k : List.of(FaithRelations.SHARED_FAITH, FaithRelations.FRICTION, FaithRelations.INCIDENT))
        {
            assertTrue(lang.has(k), k);
        }
    }

    @Test
    void frictionAndIncidentsSaveAndRepair()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        state.relationOrCreate("mon", "sul");
        mission(state, "mon", "sul0", DAY + 1);
        FaithRelations.day(state, C, BORDER, DAY + 1);
        FaithRelations.refused(state, "mon", "sul", "sul0", DAY + 1);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(1.5, back.religion.friction.get(Relation.key("mon", "sul")), 1e-12);
        assertEquals(1, back.religion.incidents.size());
        assertEquals(FaithRelations.MISSION_REFUSED, back.religion.incidents.get(0).kind);
        assertEquals(DAY + 1, back.religion.incidents.get(0).day);
        back.religion.friction = null;
        back.religion.incidents.add(new ReligionRecord.Incident());
        back.religion.repair();
        assertNotNull(back.religion.friction);
        assertEquals(1, back.religion.incidents.size());
    }
}
