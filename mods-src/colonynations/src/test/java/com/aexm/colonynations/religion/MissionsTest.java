package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 4a (docs/religion/design.md sections 6.1, 6.2 and 18): who may send missionaries and apostles, the
 * temple slots, the refusals, worked example 2 with a real mission's K_m, congregations, the AI's review, missionaries
 * away from their temple, the conversion veto (ConversionEvent) and the save.
 */
class MissionsTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 300;
    private static final Religion.Settings ON = Religion.Settings.defaults().withCustoms(false);
    private static final String LATIN = "latin_christianity";
    private static final String NORSE = "norse";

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

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    private static void all(final WorldState state, final String town, final String tradition, final int people)
    {
        final ReligionRecord.Town t = state.religion.town(town);
        t.counts = new java.util.LinkedHashMap<>(Map.of(tradition, people));
        t.devotion = new java.util.LinkedHashMap<>(Map.of(tradition, 50.0));
    }

    @Test
    void everyRefusalHasALangLine() throws java.io.IOException
    {
        final String text = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/colonynations/lang/en_us.json"));
        final com.google.gson.JsonObject lang = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
        for (final Missions.Failure f : Missions.Failure.values())
        {
            assertTrue(lang.has("colonynations.religion.mission.fail." + f.id()), "no lang line for " + f.id());
        }
    }

    @Test
    void slotsAndRowsFollowTheTempleAndTheGovernment()
    {
        final int[] missionaries = {0, 0, 1, 1, 2, 2};
        final int[] apostles = {0, 0, 0, 0, 1, 2};
        for (int level = 0; level <= 5; level++)
        {
            assertEquals(missionaries[level], Missions.missionarySlots(level), "missionaries at level " + level);
            assertEquals(apostles[level], Missions.apostleSlots(level), "apostles at level " + level);
        }
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        final Nation jar = faction(state, "jar", "jarldom");
        final Nation sul = faction(state, "sul", "sultanate");
        final Nation sho = faction(state, "sho", "shogunate");
        final Nation mft = faction(state, "mft", "mining_free_town");
        final Nation ecc = faction(state, "ecc", "ecclesiastical_principality");
        assertEquals("colonynations.religion.title.friar", Missions.row(C, mon, LATIN, false).title);
        assertEquals("colonynations.religion.title.apostle", Missions.row(C, mon, LATIN, true).title);
        assertEquals("colonynations.religion.title.mission_bishop", Missions.row(C, ecc, LATIN, true).title);
        assertEquals("colonynations.religion.title.dervish", Missions.row(C, sul, "islam", false).title);
        assertNull(Missions.row(C, jar, NORSE, false), "ethnic: never");
        assertNull(Missions.row(C, jar, NORSE, true));
        assertNull(Missions.row(C, sho, "shinbutsu", false), "the Shogunate sends none (F93, F94)");
        assertNull(Missions.row(C, mft, LATIN, false), "Mining Free Town: no documented missions");
        // A player's faction without a government: the tradition's type alone decides (design 6.1).
        final Nation player = faction(state, "pl", "monarchy");
        player.government = null;
        assertNotNull(Missions.row(C, player, LATIN, false));
        assertNotNull(Missions.row(C, player, LATIN, true));
        assertNull(Missions.row(C, player, NORSE, false), "ethnic");
        assertNull(Missions.row(C, player, "shinbutsu", true), "apostles: universalizing traditions only (spec 4.2)");
        assertNull(Missions.row(C, player, "utraquism", false), "a universalizing tradition with no row sends nobody");
    }

    @Test
    void workedExampleTwoWithARealMission()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        final Settlement m0 = town(state, mon, "m0", 20, 0, 2);
        final Settlement m1 = town(state, mon, "m1", 20, 100, 3);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 1000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 30);
        assertEquals(Map.of("m0", 1, "m1", 1), Missions.freeMissionaries(state, mon, null, DAY), "levels 2 and 3: one each");

        final ReligionRecord.Mission one = Missions.send(state, C, mon, j0, null, DAY);
        assertNotNull(one);
        assertEquals("rm1", one.id);
        assertEquals(LATIN, one.tradition);
        assertEquals(DAY + 30, one.end);
        assertEquals(95.0, mon.gov.influence, 1e-9, "5 Influence");
        assertEquals(Map.of(LATIN, 0.5), Missions.channels(state.religion, DAY).get("j0"), "K_m = 1 - 0.5^1");

        // Example 2: a friar in a Jarldom town of 30 Norse at d = 50: 0.01 x 0.5 x 0.5 x 1 x H 0.5 x P 1 = 0.00125.
        final Map<String, Double> pull = ReligionDay.withChannels(Map.of(), Missions.channels(state.religion, DAY)).get("j0");
        final ReligionRecord.State host = state.religion.state("jar");
        final double p = Spread.chances(C, Spread.settings, NORSE, 50, Map.of(NORSE, 1.0), pull, host.religion, host.policy).get(LATIN);
        assertEquals(0.00125, p, 1e-12);
        assertEquals(0.0375, 30 * p, 1e-12, "about 1.1 converts in a 30-day mission");

        // Two missions: K_m = 1 - 0.5^2 = 0.75; then no slot is left.
        assertNotNull(Missions.send(state, C, mon, j0, null, DAY));
        assertEquals(0.75, Missions.channels(state.religion, DAY).get("j0").get(LATIN), 1e-12);
        assertEquals(Missions.Failure.NO_SLOT, Missions.mission(state, C, mon, j0, null, DAY).failure());

        // The channel reaches the daily run: at a base so high every chance is 1, the whole town turns Latin; without a
        // mission (another town, also beyond the border radius) nobody does.
        final Settlement j1 = town(state, jar, "j1", 30, -1000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 30);
        all(state, "j1", NORSE, 30);
        Spread.settings = Spread.settings.withBase(1000);
        final ReligionDay.Result r = ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertEquals(Map.of("norse>latin_christianity", 30), state.religion.town("j0").converts);
        assertTrue(state.religion.town("j1").converts.isEmpty(), "no mission, no pull: " + state.religion.town("j1").converts);
        assertEquals(30, r.converts());
        assertNotNull(j1);
        assertNotNull(m0);
        assertNotNull(m1);
    }

    @Test
    void refusalsFollowDesignSixTwo()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 2);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 300, 5);
        final Nation sho = faction(state, "sho", "shogunate");
        final Settlement s0 = town(state, sho, "s0", 30, -300, 0);
        final Nation sul = faction(state, "sul", "sultanate");
        town(state, sul, "u0", 30, 0, 3);
        final Nation bare = faction(state, "bare", "monarchy");
        town(state, bare, "b0", 30, 0, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 30);

        assertEquals(Missions.Failure.NO_ROW, Missions.mission(state, C, jar, state.settlement("m0"), null, DAY).failure(),
            "ethnic traditions never send missionaries");
        assertEquals(Missions.Failure.OWN_TOWN, Missions.mission(state, C, mon, state.settlement("m0"), null, DAY).failure());
        assertEquals(Missions.Failure.NO_SLOT, Missions.mission(state, C, bare, j0, null, DAY).failure(), "no temple");
        assertEquals(Missions.Failure.BANNED, Missions.mission(state, C, mon, s0, null, DAY).failure(),
            "the Shogunate's registration ban (F95, F96)");
        assertEquals(Missions.Failure.SCOPE, Missions.mission(state, C, sul, j0, null, DAY).failure(),
            "dervishes: own and conquered settlements only");
        all(state, "u0", "islam", 30);
        assertEquals(Missions.Failure.NOTHING_TO_DO, Missions.mission(state, C, sul, state.settlement("u0"), null, DAY).failure(),
            "an all-Muslim town of its own needs no dervish");
        state.religion.town("u0").counts.put(Religion.OTHER, 5);
        assertTrue(Missions.mission(state, C, sul, state.settlement("u0"), null, DAY).ok(), "a protected minority at home");
        all(state, "m0", LATIN, 20);
        assertEquals(Missions.Failure.NO_ROW, Missions.mission(state, C, sho, state.settlement("m0"), null, DAY).failure());

        mon.gov.influence = 4;
        assertEquals(Missions.Failure.INFLUENCE, Missions.mission(state, C, mon, j0, null, DAY).failure());
        mon.gov.influence = 100;
        assertTrue(Missions.mission(state, C, mon, j0, null, DAY).ok());
        assertEquals("m0", Missions.mission(state, C, mon, j0, null, DAY).from());

        Relations.addModifier(state.relationOrCreate("mon", "jar"), new OpinionModifier("test", -90, 0, -1, OpinionModifier.Mode.FIXED));
        assertEquals(Missions.Failure.HOSTILE, Missions.mission(state, C, mon, j0, null, DAY).failure());
        state.relationOrCreate("mon", "jar").modifiers.clear();
        final War w = new War();
        w.id = "w1";
        w.attacker = "mon";
        w.defender = "jar";
        w.startDay = DAY;
        state.wars.add(w);
        assertEquals(Missions.Failure.AT_WAR, Missions.mission(state, C, mon, j0, null, DAY).failure());
        state.wars.clear();

        Missions.settings = Missions.Settings.defaults().withMissions(false);
        assertEquals(Missions.Failure.OFF, Missions.mission(state, C, mon, j0, null, DAY).failure());
        Missions.settings = Missions.Settings.defaults();
        Spread.settings = Spread.settings.withEnabled(false);
        assertEquals(Missions.Failure.OFF, Missions.mission(state, C, mon, j0, null, DAY).failure(), "no conversion, no missions");
        Spread.reset();
        mon.endedDay = DAY;
        assertEquals(Missions.Failure.ENDED, Missions.mission(state, C, mon, j0, null, DAY).failure());
    }

    @Test
    void apostlesFoundCongregationsOnlyForUniversalizingTraditions()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 4);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 300, 5);
        final Nation sho = faction(state, "sho", "shogunate");
        town(state, sho, "s0", 30, -300, 5);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 30);

        assertEquals(1, Missions.freeApostles(state, mon, null));
        assertEquals(Missions.Failure.SHARE, Missions.congregation(state, C, mon, j0, null, DAY).failure(), "Latin has 0% there");
        state.religion.town("j0").counts.put(NORSE, 27);
        state.religion.town("j0").counts.put(LATIN, 3);
        final double funds = Treasury.funds(state, mon, DAY);
        final ReligionRecord.Congregation g = Missions.found(state, C, mon, j0, null, DAY);
        assertNotNull(g, "10% Latin: an apostle founds one");
        assertEquals("rc1", g.id);
        assertEquals(80.0, mon.gov.influence, 1e-9, "20 Influence");
        assertEquals(funds - 10, Treasury.funds(state, mon, DAY), 1e-9, "10 emeralds");
        assertEquals(Missions.Failure.EXISTS, Missions.congregation(state, C, mon, j0, null, DAY).failure());
        final Nation ven = faction(state, "ven", "merchant_republic");
        final Settlement v0 = town(state, ven, "v0", 30, -300, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        state.religion.town("v0").counts.put(NORSE, 10);
        assertEquals(Missions.Failure.HOST_RELIGION, Missions.congregation(state, C, mon, v0, null, DAY).failure(),
            "Venice already holds Latin Christianity as its state religion");
        assertEquals(0, Missions.freeApostles(state, mon, null));
        assertEquals(Map.of(LATIN, 0.5), Missions.channels(state.religion, DAY).get("j0"), "K_g = 0.5");

        // Ethnic and mixed traditions found none, whatever their temple.
        state.religion.town("m0").counts.put(NORSE, 5);
        assertEquals(Missions.Failure.NO_ROW, Missions.congregation(state, C, jar, state.settlement("m0"), null, DAY).failure());
        state.religion.town("m0").counts.put("shinbutsu", 5);
        assertEquals(Missions.Failure.NO_ROW, Missions.congregation(state, C, sho, state.settlement("m0"), null, DAY).failure());
        for (final String id : C.traditions.keySet())
        {
            final Nation n = faction(state, "x_" + id, "monarchy");
            n.government = null;
            final boolean universal = "universalizing".equals(C.traditions.get(id).type);
            if (!universal)
            {
                assertNull(Missions.row(C, n, id, true), id + " is " + C.traditions.get(id).type);
            }
            for (final String gov : C.governments.keySet())
            {
                n.government = gov;
                if (!universal)
                {
                    assertNull(Missions.row(C, n, id, true), id + " under " + gov);
                }
                if (C.traditions.get(id).ethnic())
                {
                    assertNull(Missions.row(C, n, id, false), id + " under " + gov);
                }
            }
            state.nations.remove(n.id);
        }

        // The congregation closes when the host bans it, or takes its tradition as state religion.
        state.religion.state("jar").policy = Religion.REGISTRATION_BAN;
        state.religion.state("jar").religion = "shinbutsu";
        assertEquals(LATIN, g.tradition);
        Missions.day(state, C, null, DAY + 1);
        assertTrue(state.religion.congregations.isEmpty(), "Latin is the banned tradition under registration_ban");
        state.religion.state("jar").policy = Religion.TOLERATION;
        state.religion.state("jar").religion = NORSE;
        assertNotNull(Missions.found(state, C, mon, j0, null, DAY + 1));
        state.religion.state("jar").religion = LATIN;
        assertEquals(1, Missions.day(state, C, null, DAY + 2).closed(), "Latin is now the host's own state religion");
    }

    @Test
    void aiFactionsSendOnTheirReviewDayAndEthnicOnesNever()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 2);
        final Nation jar = faction(state, "jar", "jarldom");
        town(state, jar, "j0", 30, 300, 5);
        town(state, jar, "j1", 30, 3000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 30);
        all(state, "j1", NORSE, 30);
        all(state, "m0", LATIN, 15);
        state.religion.town("m0").counts.put(NORSE, 5);

        // No goal and one free slot: 1 x 1 does not pass 1 (D-R38). (Today's run already reviewed, so start tomorrow.)
        assertEquals(DAY, state.religion.missionsDay);
        for (long d = DAY + 1; d <= DAY + 10; d++)
        {
            assertTrue(Missions.day(state, C, null, d).sent().isEmpty());
        }
        mon.goal = "faith_propagation";
        assertEquals(2.0, com.aexm.colonynations.faction.Goals.action(C, mon, Missions.ACTION), 1e-9);
        final List<ReligionRecord.Mission> sent = new ArrayList<>();
        state.religion.missionsDay = -1;
        for (long d = DAY; d < DAY + 10; d++)
        {
            final Missions.Day md = Missions.day(state, C, null, d);
            assertTrue(Missions.day(state, C, null, d).sent().isEmpty(), "a second run on the same day sends nobody");
            sent.addAll(md.sent());
            assertTrue(md.founded().isEmpty(), "a level 2 temple has no apostle");
        }
        assertEquals(1, sent.size(), "one review day in ten, one free slot");
        assertEquals("j0", sent.get(0).target, "the nearest target; j1 is 3,000 blocks away");
        assertTrue(Missions.reviewDay(mon, state.religion.missions.get(0).start, Missions.settings));

        // The Jarldom has a level 5 temple and a goal that wants missions, but Norse is ethnic: never.
        jar.goal = "faith_propagation";
        for (long d = DAY; d < DAY + 40; d++)
        {
            final Missions.Day md = Missions.day(state, C, null, d);
            assertTrue(md.sent().stream().noneMatch(m -> m.faction.equals("jar")), "an ethnic tradition sent a missionary");
            assertTrue(md.founded().stream().noneMatch(g -> g.faction.equals("jar")));
        }
        assertTrue(state.religion.missions.stream().noneMatch(m -> m.faction.equals("jar")));
        // The mission ended after 30 days and the slot was used again on a later review day.
        assertTrue(state.religion.missions.stream().allMatch(m -> m.end > DAY + 39));
    }

    @Test
    void missionariesAwayLeaveTheirTempleShortHanded()
    {
        final List<ReligionDay.Temple> one = List.of(new ReligionDay.Temple(2, 1));
        assertEquals(List.of(new ReligionDay.Temple(2, 0)), Missions.lessAway(one, 1));
        assertEquals(one, Missions.lessAway(one, 0));
        final List<ReligionDay.Temple> two = List.of(new ReligionDay.Temple(2, 1), new ReligionDay.Temple(5, 3));
        assertEquals(List.of(new ReligionDay.Temple(5, 1), new ReligionDay.Temple(2, 1)), Missions.lessAway(two, 2), "highest level first");
        assertEquals(List.of(new ReligionDay.Temple(5, 0), new ReligionDay.Temple(2, 0)), Missions.lessAway(two, 9), "never below 0");

        // On the daily run the sender's adherents get a lower devotion target while the friar is out.
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 2);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 1000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 30);
        final WorldState twin = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertNotNull(Missions.send(state, C, mon, j0, null, DAY + 1));
        ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        ReligionDay.run(twin, C, ON, Map.of(), DAY + 1);
        final double away = state.religion.town("m0").devotion.get(LATIN);
        final double home = twin.religion.town("m0").devotion.get(LATIN);
        assertTrue(away < home, "devotion with the friar away " + away + " vs at home " + home);
    }

    @Test
    void theVetoCancelsConversions()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 0, 0, 2);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 1000, 0);
        final List<ReligionDay.Citizen> list = new ArrayList<>();
        for (int i = 0; i < 4; i++)
        {
            list.add(new ReligionDay.Citizen("u" + i, "N" + i, false, "", "", false, null));
        }
        ReligionDay.run(state, C, ON, Map.of("m0", list), DAY);
        all(state, "j0", NORSE, 30);
        state.religion.faiths.get("u0").tradition = NORSE;
        state.religion.faiths.get("u0").devotion = 0;
        state.religion.faiths.get("u0").sinceDay = DAY - 1;
        assertNotNull(Missions.send(state, C, mon, j0, null, DAY + 1));
        Spread.settings = Spread.settings.withBase(1000);
        final List<String> asked = new ArrayList<>();
        Spread.veto = (settlement, citizen, moves) -> {
            asked.add(settlement + "|" + citizen + "|" + moves);
            return true;
        };
        final ReligionDay.Result r = ReligionDay.run(state, C, ON, Map.of("m0", list), DAY + 1);
        assertEquals(0, r.converts(), "every conversion vetoed");
        assertEquals(NORSE, state.religion.faiths.get("u0").tradition);
        assertEquals(30, state.religion.town("j0").counts.get(NORSE));
        assertTrue(asked.contains("m0|u0|{norse={latin_christianity=1}}"), "one ask per real citizen: " + asked);
        assertTrue(asked.contains("j0|null|{norse={latin_christianity=30}}"), "one ask per simulated town and day: " + asked);
        Spread.veto = (settlement, citizen, moves) -> false;
        for (int i = 1; i < 4; i++)
        {
            state.religion.faiths.get("u" + i).devotion = 100;
        }
        assertEquals(31, ReligionDay.run(state, C, ON, Map.of("m0", list), DAY + 2).converts());
    }

    @Test
    void sixtyFactionsReviewMissionsCheaply()
    {
        final String[] govs = {"monarchy", "jarldom", "sultanate", "polis", "shogunate", "pharaonic_throne", "mining_free_town", "sapa_empire",
            "holy_lordship", "merchant_republic", "ecclesiastical_principality", "military_order_state"};
        final WorldState state = world();
        for (int i = 0; i < 60; i++)
        {
            final Nation n = faction(state, "f" + i, govs[i % govs.length]);
            n.goal = "faith_propagation";
            for (int k = 0; k < 3; k++)
            {
                town(state, n, "f" + i + "_" + k, 30 + k * 10, (i % 10) * 400 + k * 120, k == 0 ? 5 : 3);
                state.settlement("f" + i + "_" + k).z = (i / 10) * 400;
            }
        }
        // Warm up for 60 days, then 30 days with missions and congregations and 30 without (both off).
        for (int d = -60; d <= 0; d++)
        {
            ReligionDay.run(state, C, ON, Map.of(), DAY + d);
        }
        final int days = 30;
        long on = 0;
        long step = 0;
        for (int d = 1; d <= days; d++)
        {
            final long t0 = System.nanoTime();
            ReligionDay.run(state, C, ON, Map.of(), DAY + d);
            on += System.nanoTime() - t0;
        }
        final int missions = state.religion.missions.size();
        final int congregations = state.religion.congregations.size();
        for (int d = 0; d < days; d++)
        {
            state.religion.missionsDay = -1;
            final long t0 = System.nanoTime();
            Missions.day(state, C, null, DAY + days);
            step += System.nanoTime() - t0;
        }
        Missions.settings = Missions.Settings.defaults().withMissions(false).withCongregations(false);
        long off = 0;
        for (int d = days + 1; d <= 2 * days; d++)
        {
            final long t0 = System.nanoTime();
            ReligionDay.run(state, C, ON, Map.of(), DAY + d);
            off += System.nanoTime() - t0;
        }
        final double onMs = on / 1e6 / days;
        final double offMs = off / 1e6 / days;
        System.out.println(String.format(java.util.Locale.ROOT,
            "[perf] religion day, 60 factions, 180 towns: %.3f ms with missions, %.3f ms without; the step alone %.3f ms; %d missions out, %d congregations",
            onMs, offMs, step / 1e6 / days, missions, congregations));
        assertTrue(missions > 0, "nobody sent a mission in 30 days");
        // Budget 1 ms (a game choice, Rule 5); CI runners vary up to about 2.5x, so the hard limit is 10 ms.
        assertTrue(step / 1e6 / days < 10.0, "the missions step costs " + step / 1e6 / days + " ms");
    }

    @Test
    void missionsAndCongregationsSaveAndRepair()
    {
        final WorldState state = world();
        final Nation mon = faction(state, "mon", "monarchy");
        town(state, mon, "m0", 20, 0, 5);
        final Nation jar = faction(state, "jar", "jarldom");
        final Settlement j0 = town(state, jar, "j0", 30, 1000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        all(state, "j0", NORSE, 27);
        state.religion.town("j0").counts.put(LATIN, 3);
        assertNotNull(Missions.send(state, C, mon, j0, null, DAY));
        assertNotNull(Missions.found(state, C, mon, j0, null, DAY));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(1, back.religion.missions.size());
        assertEquals("rm1", back.religion.missions.get(0).id);
        assertEquals("m0", back.religion.missions.get(0).from);
        assertEquals(1, back.religion.congregations.size());
        assertEquals("rc2", back.religion.congregations.get(0).id);
        assertEquals(3, back.religion.nextId);
        assertEquals(DAY, back.religion.missionsDay);
        back.religion.missions = null;
        back.religion.congregations.add(new ReligionRecord.Congregation());
        back.religion.nextId = 0;
        back.religion.repair();
        assertTrue(back.religion.missions.isEmpty());
        assertEquals(1, back.religion.congregations.size(), "the broken entry is dropped");
        assertEquals(1, back.religion.nextId);
        assertFalse(back.religion.congregations.get(0).tradition.isEmpty());
    }
}
