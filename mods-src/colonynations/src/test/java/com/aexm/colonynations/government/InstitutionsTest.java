package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.War;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 7 part 3c (design section 27): the worked examples of the 33 institutions' rules. */
class InstitutionsTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 100;
    private static final AiDiplomacy.Settings AI = new AiDiplomacy.Settings(1.0, 3, false, 200, m -> false);

    @AfterEach
    void switchesBack()
    {
        Institutions.active = true;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.purse = 0;
        s.purseDay = DAY + 1000;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        return s;
    }

    /** An AI faction of {@code government} with one town (its capital), stats at 50, no traits. */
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
        n.gov.stability = 50;
        n.gov.legitimacy = 50;
        n.gov.authority = 50;
        town(state, n, id + "0", 40);
        n.capital = n.settlements.get(0);
        state.nations.put(id, n);
        return n;
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    /** The first day at or after {@code from} that is {@code n}'s review day. */
    private static long reviewDay(final Nation n, final long from)
    {
        long d = from;
        while (!GovernmentDay.reviewDay(n, d))
        {
            d++;
        }
        return d;
    }

    // ------------------------------------------------------------------------------------------------ data and text

    @Test
    void everyRuleBelongsToOneGovernmentAsAMechanicWithItsText() throws IOException
    {
        final JsonObject lang = JsonParser.parseString(
            Files.readString(Path.of("src/main/resources/assets/colonynations/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(34, Institutions.RULES.size(), "33 built in part 3c, and Divine Kingship's battles");
        for (final String id : Institutions.RULES)
        {
            final List<String> owners = new ArrayList<>();
            for (final GovernmentDef g : C.governments.values())
            {
                for (final GovernmentDef.Institution i : g.institutions)
                {
                    if (id.equals(i.id))
                    {
                        owners.add(g.id);
                        assertEquals("mechanic", i.status, g.id + "." + id);
                    }
                }
            }
            assertEquals(1, owners.size(), id + " belongs to exactly one government: " + owners);
            assertTrue(lang.has("colonynations.institution.effect." + id), id + " explains its rule");
        }
        for (final GovernmentDef g : C.governments.values())
        {
            for (final GovernmentDef.Institution i : g.institutions)
            {
                assertFalse("planned".equals(i.status), g.id + "." + i.id + " is still planned");
            }
        }
        // The numbers in the text are the numbers in the code.
        assertTrue(lang.get("colonynations.institution.effect.royal_progress").getAsString().contains("every 30 days"));
        assertTrue(lang.get("colonynations.institution.effect.royal_progress").getAsString().contains("+10"));
        assertTrue(lang.get("colonynations.institution.effect.ship_levy").getAsString().contains("+5%"));
        assertTrue(lang.get("colonynations.institution.effect.feud_compensation").getAsString().contains("10 emeralds"));
        assertTrue(lang.get("colonynations.institution.effect.assembly").getAsString().contains("below 40"));
        assertTrue(lang.get("colonynations.institution.effect.sortition").getAsString().contains("5 to 95"));
        assertTrue(lang.get("colonynations.institution.effect.hired_companies").getAsString().contains("0.5 emeralds"));
        assertTrue(lang.get("colonynations.institution.effect.ore_depletion").getAsString().contains("-15%"));
    }

    // ------------------------------------------------------------------------------------------------ stat targets

    @Test
    void institutionsMoveStatTargetsAndInfluence()
    {
        final WorldState state = world();
        final Nation jarl = faction(state, "j", "jarldom");
        final Nation sapa = faction(state, "s", "sapa_empire");
        final Nation maya = faction(state, "h", "holy_lordship");
        final Nation mine = faction(state, "m", "mining_free_town");
        final Nation shogun = faction(state, "g", "shogunate");
        // Skald: Legitimacy +2 x E(spiritual); Influence +0.1 x E. With E = 1.2: +2.4 and +0.12.
        jarl.gov.effectiveness.put(Council.SPIRITUAL, 1.2);
        assertEquals(2.4, Institutions.stat(C, jarl, "legitimacy"), 1e-9);
        assertEquals(0.12, Institutions.influence(C, jarl), 1e-9);
        assertEquals(GovStats.influencePerDay(C, jarl.gov) + 0.12, GovStats.influencePerDay(C, jarl), 1e-9);
        assertEquals(2, Institutions.stat(C, sapa, "authority"), 1e-9, "inspectors");
        assertEquals(-3, Institutions.stat(C, maya, "authority"), 1e-9, "subordinate lords");
        assertEquals(2, Institutions.stat(C, shogun, "stability"), 1e-9, "status order");
        assertEquals(0, Institutions.stat(C, mine, "stability"), 1e-9, "the mining court needs Mining Freedom");
        mine.gov.policies.add(Institutions.MINING_FREEDOM_POLICY);
        assertEquals(2, Institutions.stat(C, mine, "stability"), 1e-9);
        // The config switch turns every rule off.
        Institutions.active = false;
        assertEquals(0, Institutions.stat(C, jarl, "legitimacy"), 1e-9);
        assertEquals(0, Institutions.influence(C, jarl), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ councils

    @Test
    void councilsDecideWhatALeaderMayDecree()
    {
        final Nation monarchy = GovTestNations.ai(C, "monarchy");
        final Nation venice = GovTestNations.ai(C, "merchant_republic");
        GovTestNations.stats(monarchy, 50, 50, 90, 100);
        GovTestNations.stats(venice, 50, 50, 90, 100);
        assertEquals(1, Policies.approval(C, monarchy, "light_taxes"), 1e-9, "Authority 90 decrees light taxes");
        assertEquals(0.5, Policies.approval(C, monarchy, "heavy_taxes"), 1e-9, "the barons vote on heavy taxes");
        assertEquals(0.5, Policies.approval(C, monarchy, "conscription"), 1e-9, "and on conscription");
        assertEquals(1, Policies.approval(C, monarchy, null), 1e-9, "a reform is decreed");
        assertEquals(0.5, Policies.approval(C, venice, "light_taxes"), 1e-9, "the Great Council votes on everything");
        assertEquals(0.5, Policies.approval(C, venice, null), 1e-9, "reforms too");
        assertEquals(1, Policies.approval(venice.gov), 1e-9, "the old formula, without the council, would decree");
    }

    @Test
    void sortitionWidensTheRangeOfSkills()
    {
        boolean below = false;
        boolean above = false;
        for (int i = 0; i < 200; i++)
        {
            for (final int v : Ministries.aiSkills(7L, Council.STEWARD, "Citizen " + i, Institutions.MIN_SKILL_BY_LOT, Institutions.MAX_SKILL_BY_LOT))
            {
                assertTrue(v >= 5 && v <= 95, "within 5..95: " + v);
                below |= v < Ministries.SKILL_MIN;
                above |= v > Ministries.SKILL_MAX;
            }
        }
        assertTrue(below && above, "the lot picks the unable and the able");
    }

    // ------------------------------------------------------------------------------------------------ towns

    @Test
    void townRulesWorkedExamples()
    {
        final WorldState state = world();
        final Nation monarchy = faction(state, "k", "monarchy");
        final Settlement other = town(state, monarchy, "k1", 30);
        final Settlement capital = state.settlement(monarchy.capital);
        assertEquals(0.05, Institutions.town(C, monarchy, capital, "production", DAY), 1e-9, "demesne labour at the capital");
        assertEquals(0, Institutions.town(C, monarchy, other, "production", DAY), 1e-9);

        final Nation sultan = faction(state, "t", "sultanate");
        final Settlement timar = town(state, sultan, "t1", 30);
        assertEquals(-0.05, Institutions.town(C, sultan, timar, "production", DAY), 1e-9, "timar: revenues go to the cavalry");
        assertEquals(1.1, Institutions.power(C, sultan, timar), 1e-9);
        assertEquals(1, Institutions.power(C, sultan, state.settlement(sultan.capital)), 1e-9);

        final Nation maya = faction(state, "h", "holy_lordship");
        final Settlement lord = town(state, maya, "h1", 30);
        assertEquals(5, Institutions.town(C, maya, lord, "morale", DAY), 1e-9, "a lesser lord's town");
        assertEquals(0, Institutions.town(C, maya, state.settlement(maya.capital), "morale", DAY), 1e-9);

        final Nation church = faction(state, "e", "ecclesiastical_principality");
        final Settlement poor = state.settlement(church.capital);
        poor.morale = 60;
        assertEquals(0.05, Institutions.town(C, church, poor, "production", DAY), 1e-9, "church estates");
        assertEquals(0, Institutions.town(C, church, poor, "morale", DAY), 1e-9);
        poor.famineDays = 2;
        assertEquals(5, Institutions.town(C, church, poor, "morale", DAY), 1e-9, "alms in famine");

        final Nation venice = faction(state, "v", "merchant_republic");
        assertEquals(0.10, Institutions.town(C, venice, state.settlement(venice.capital), "build", DAY), 1e-9, "arsenal");
        final Nation sapa = faction(state, "s", "sapa_empire");
        assertEquals(-0.05, Institutions.town(C, sapa, state.settlement(sapa.capital), "consumption", DAY), 1e-9, "quipu-keeper");
        final Nation polis = faction(state, "p", "polis");
        assertEquals(0.10, Institutions.town(C, polis, state.settlement(polis.capital), "growth", DAY), 1e-9, "metics");
        final Nation order = faction(state, "o", "military_order_state");
        assertEquals(0.25, Institutions.town(C, order, state.settlement(order.capital), "defence", DAY), 1e-9, "commanderies");
    }

    @Test
    void theFloodIsOneNumberAYearAndOnlyRiverTownsFeelIt()
    {
        final WorldState state = world();
        final Nation egypt = faction(state, "f", "pharaonic_throne");
        final Settlement river = state.settlement(egypt.capital);
        river.terrain = new ArrayList<>(List.of("riverine"));
        final Settlement dry = town(state, egypt, "f1", 20);
        boolean differs = false;
        for (long year = 0; year < 20; year++)
        {
            final double f = Institutions.flood(egypt, year * Institutions.YEAR_DAYS);
            assertTrue(f >= -0.15 && f <= 0.15, "flood " + f);
            assertEquals(f, Institutions.flood(egypt, year * Institutions.YEAR_DAYS + 119), 1e-12, "the same all year");
            differs |= f != Institutions.flood(egypt, 0);
        }
        assertTrue(differs, "a year's flood is not every year's");
        assertEquals(Institutions.flood(egypt, DAY), Institutions.town(C, egypt, river, "production", DAY), 1e-9);
        assertEquals(0, Institutions.town(C, egypt, dry, "production", DAY), 1e-9);
    }

    @Test
    void minesThinOutUntilDrainageWorksAreBuilt()
    {
        final WorldState state = world();
        final Nation mine = faction(state, "m", "mining_free_town");
        mine.gov.since = 0;
        assertEquals(0, Institutions.depletion(mine.gov, 29), 1e-9);
        assertEquals(0.03, Institutions.depletion(mine.gov, 95), 1e-9, "3 steps of 30 days");
        assertEquals(0.15, Institutions.depletion(mine.gov, 3000), 1e-9, "at most 15%");
        assertEquals(-0.03, Institutions.town(C, mine, state.settlement(mine.capital), "production", 95), 1e-9);
        // A player Mining Free Town answers the flood with drainage works: the count starts again.
        mine.kind = NationKind.PLAYER;
        mine.gov.influence = 50;
        mine.gov.event = "mines_flood";
        mine.gov.eventUntil = 400;
        assertEquals(GovEvents.Answer.CHOSEN, GovEvents.answer(state, C, mine, "drainage_works", 300, new GovEvents.Settings(true, 0.3, AI)));
        assertEquals(300, mine.gov.drainedDay);
        assertEquals(0, Institutions.depletion(mine.gov, 310), 1e-9);
        assertEquals(0.01, Institutions.depletion(mine.gov, 330), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ war

    @Test
    void warStrengthWorkedExamples()
    {
        final WorldState state = world();
        // Rice assessment: food made 6 for a need of 4 gives 0.5 + 0.5 x 1.5 = 1.25; 2 for 4 gives 0.75.
        final Settlement s = new Settlement();
        s.lastNeed.put(Resource.FOOD.id(), 4.0);
        s.lastSurplus.put(Resource.FOOD.id(), 2.0);
        assertEquals(1.25, Institutions.levy(s), 1e-9);
        s.lastSurplus.put(Resource.FOOD.id(), -2.0);
        assertEquals(0.75, Institutions.levy(s), 1e-9);
        s.lastSurplus.put(Resource.FOOD.id(), -1.0);
        assertEquals(0.875, Institutions.levy(s), 1e-9);
        s.lastNeed.clear();
        assertEquals(1, Institutions.levy(s), 1e-9, "unknown need: no change");

        // Jarldom: retinue x1.1 fed, ship levy +5% per coastal settlement.
        final Nation jarl = faction(state, "j", "jarldom");
        assertEquals(1.1, Institutions.war(state, C, jarl, DAY), 1e-9);
        state.settlement(jarl.capital).terrain = new ArrayList<>(List.of("coastal"));
        town(state, jarl, "j1", 20).terrain = new ArrayList<>(List.of("island"));
        assertEquals(1.1 * 1.10, Institutions.war(state, C, jarl, DAY), 1e-9);
        for (int i = 2; i < 7; i++)
        {
            town(state, jarl, "j" + i, 20).terrain = new ArrayList<>(List.of("coastal"));
        }
        assertEquals(1.1 * 1.20, Institutions.war(state, C, jarl, DAY), 1e-9, "at most +20%");
        state.settlement(jarl.capital).famineDays = 3;
        assertEquals(0.9 * 1.20, Institutions.war(state, C, jarl, DAY), 1e-9, "a hungry retinue");

        // Hired companies: paid at war, stronger that day.
        final Nation venice = faction(state, "v", "merchant_republic");
        final Nation foe = faction(state, "x", "monarchy");
        final War w = new War();
        w.id = "w1";
        w.attacker = venice.id;
        w.defender = foe.id;
        w.startDay = DAY - 5;
        state.wars.add(w);
        assertEquals(1, Institutions.war(state, C, venice, DAY), 1e-9, "not paid yet");
        venice.treasury.put(Treasury.CURRENCY, 1.0);
        Institutions.day(state, C, venice, DAY);
        assertEquals(0.5, venice.treasury.get(Treasury.CURRENCY), 1e-9, "0.5 emeralds a day");
        assertEquals(1.2, Institutions.war(state, C, venice, DAY), 1e-9);
        Institutions.day(state, C, venice, DAY + 1);
        Institutions.day(state, C, venice, DAY + 2);
        assertEquals(DAY + 1, venice.gov.companiesPaidDay, "day 3: the treasury is empty");
        assertEquals(1, Institutions.war(state, C, venice, DAY + 3), 1e-9, "unpaid companies do not fight");
        assertEquals(1.05, Institutions.war(state, C, faction(state, "g", "shogunate"), DAY), 1e-9, "status order x1.05");
    }

    @Test
    void aDivineKingRisesAndFallsWithHisBattles()
    {
        final WorldState state = world();
        final Nation maya = faction(state, "h", "holy_lordship");
        final Nation foe = faction(state, "x", "monarchy");
        Institutions.battle(C, maya, foe);
        assertEquals(53, maya.gov.legitimacy, 1e-9);
        assertEquals(50, foe.gov.legitimacy, 1e-9, "no Divine Kingship");
        Institutions.battle(C, foe, maya);
        assertEquals(50, maya.gov.legitimacy, 1e-9);
        maya.gov.mode = Successions.COUNCIL;
        Institutions.battle(C, maya, foe);
        assertEquals(50, maya.gov.legitimacy, 1e-9, "under Council Rule the king's person is not at stake");
    }

    @Test
    void thePoetsSatireLowersEachEnemysLegitimacyTarget()
    {
        final WorldState state = world();
        final Nation clan = faction(state, "c", "clan_chiefdom");
        final Nation foe = faction(state, "x", "monarchy");
        final War w = new War();
        w.id = "w1";
        w.attacker = foe.id;
        w.defender = clan.id;
        w.startDay = DAY - 5;
        state.wars.add(w);
        final double before = GovStats.target(C, foe, "legitimacy", 50);
        Institutions.day(state, C, clan, DAY);
        Institutions.day(state, C, clan, DAY + 1);
        assertEquals(before - 2, GovStats.target(C, foe, "legitimacy", 50), 1e-9, "one satire, renewed, not two");
    }

    // ------------------------------------------------------------------------------------------------ elsewhere

    @Test
    void anAngryAssemblyRefusesWarAndTreaties()
    {
        final Nation polis = GovTestNations.ai(C, "polis");
        polis.gov.support = 30;
        assertTrue(Institutions.assemblyRefuses(C, polis));
        polis.gov.support = 40;
        assertFalse(Institutions.assemblyRefuses(C, polis));
        final Nation player = GovTestNations.player(C, "polis");
        player.gov.support = 10;
        assertFalse(Institutions.assemblyRefuses(C, player), "a player decides for their own Polis");
        assertFalse(Institutions.assemblyRefuses(C, GovTestNations.ai(C, "monarchy")));
    }

    @Test
    void closedPortsAndRelayRunners()
    {
        final Nation shogun = GovTestNations.ai(C, "shogunate");
        assertTrue(Institutions.portsClosed(C, shogun, false));
        assertFalse(Institutions.portsClosed(C, shogun, true), "a trade agreement opens them");
        assertFalse(Institutions.portsClosed(C, GovTestNations.ai(C, "monarchy"), false));

        final WorldState state = world();
        final GovernmentDef sapa = C.governments.get("sapa_empire");
        final GovernmentDef monarchy = C.governments.get("monarchy");
        final Envoy fast = Envoys.send(state, Envoy.Kind.INTRODUCE, "a", "b", "p", "P", 900, 100, 10, false, sapa, 0.99, DAY, 50);
        final Envoy slow = Envoys.send(state, Envoy.Kind.INTRODUCE, "a", "c", "p", "P", 900, 100, 10, false, monarchy, 0.99, DAY, 50);
        assertEquals(DAY + 6, fast.arriveDay, "900 / (100 x 1.5) = 6 days");
        assertEquals(DAY + 9, slow.arriveDay);
        final Caravans.Route road = new Caravans.Route(2, 0.1, 0.75);
        final Caravans.Route relay = Institutions.relay(road);
        assertEquals(2, relay.speed(), 1e-9, "a better road stays better");
        assertEquals(0.1, relay.risk(), 1e-9);
        assertEquals(0.75, relay.distance(), 1e-9);
    }

    @Test
    void inspectorsHalveTheCorruptionScandal()
    {
        final WorldState state = world();
        final Nation sapa = faction(state, "s", "sapa_empire");
        final Nation polis = faction(state, "p", "polis");
        final Map<String, Double> inspected = GovEvents.candidates(state, C, sapa, false);
        final Map<String, Double> plain = GovEvents.candidates(state, C, polis, false);
        assertEquals(plain.get(Institutions.CORRUPTION_EVENT) * 0.5, inspected.get(Institutions.CORRUPTION_EVENT), 1e-9);
    }

    @Test
    void theCouncilOfTenUncoversHalfThePlots()
    {
        int uncovered = 0;
        int risings = 0;
        for (int i = 0; i < 400; i++)
        {
            final WorldState state = world();
            final Nation venice = faction(state, "v" + i, "merchant_republic");
            venice.gov.since = 0;
            venice.gov.stability = 10;
            venice.gov.legitimacy = 20;
            venice.gov.lowDays = Reforms.UNREST_DAYS;
            final long day = reviewDay(venice, 400);
            Reforms.day(state, C, venice, day, new Reforms.Settings(true, true, AI));
            if (Reforms.RISING.equals(venice.gov.reformStage))
            {
                risings++;
            }
            else if (!venice.history.isEmpty() && FactionEvent.INSTITUTION.equals(venice.history.get(venice.history.size() - 1).type))
            {
                uncovered++;
                assertEquals(day + Reforms.AI_COOLDOWN, venice.gov.reformCooldown);
            }
        }
        // Crisis chance at Stability 10 is 0.75; half of those plots are uncovered: about 150 each of 400.
        assertEquals(0.5, uncovered / (double) (uncovered + risings), 0.08, uncovered + " uncovered, " + risings + " risings");
    }

    // ------------------------------------------------------------------------------------------------ AI days

    @Test
    void aRoyalProgressVisitsTheUnhappiestTown()
    {
        final WorldState state = world();
        final Nation monarchy = faction(state, "k", "monarchy");
        final Settlement sad = town(state, monarchy, "k1", 30);
        sad.morale = 30;
        state.settlement(monarchy.capital).morale = 70;
        long day = DAY;
        while (Math.floorMod(day + monarchy.id.hashCode(), Institutions.PROGRESS_DAYS) != 0)
        {
            day++;
        }
        Institutions.day(state, C, monarchy, day - 1);
        assertEquals(30, sad.morale, 1e-9, "not a progress day");
        final List<Institutions.Done> done = Institutions.day(state, C, monarchy, day);
        assertEquals(40, sad.morale, 1e-9);
        assertEquals(51, monarchy.gov.legitimacy, 1e-9);
        assertEquals(Institutions.ROYAL_PROGRESS, done.get(0).institution());
        assertEquals("k1", monarchy.history.get(monarchy.history.size() - 1).b);
    }

    @Test
    void governorsAndStorehousesFeedFamishedTowns()
    {
        final WorldState state = world();
        final Nation egypt = faction(state, "f", "pharaonic_throne");
        final Settlement capital = state.settlement(egypt.capital);
        final Settlement hungry = town(state, egypt, "f1", 20);
        final Settlement rich = town(state, egypt, "f2", 20);
        capital.setStock(Resource.FOOD, 40);
        rich.setStock(Resource.FOOD, 200);
        hungry.famineDays = 2;
        hungry.lastNeed.put(Resource.FOOD.id(), 4.0);
        Institutions.day(state, C, egypt, DAY);
        // Nome governors: from the capital only, min(25% of 40, 3 x 4) = 10.
        assertEquals(10, hungry.stock(Resource.FOOD), 1e-9);
        assertEquals(30, capital.stock(Resource.FOOD), 1e-9);
        assertEquals(200, rich.stock(Resource.FOOD), 1e-9);

        final WorldState state2 = world();
        final Nation sapa = faction(state2, "s", "sapa_empire");
        final Settlement h2 = town(state2, sapa, "s1", 20);
        final Settlement r2 = town(state2, sapa, "s2", 20);
        state2.settlement(sapa.capital).setStock(Resource.FOOD, 40);
        r2.setStock(Resource.FOOD, 200);
        h2.famineDays = 2;
        h2.lastNeed.put(Resource.FOOD.id(), 4.0);
        Institutions.day(state2, C, sapa, DAY);
        // Storehouses: from the best-stocked town, min(25% of 200, 3 x 4) = 12.
        assertEquals(12, h2.stock(Resource.FOOD), 1e-9);
        assertEquals(188, r2.stock(Resource.FOOD), 1e-9);
    }

    @Test
    void compensationSettlesAFeudBetweenAiFactions()
    {
        final WorldState state = world();
        final Nation jarl = faction(state, "j", "jarldom");
        final Nation offender = faction(state, "x", "monarchy");
        offender.treasury.put(Treasury.CURRENCY, 15.0);
        state.grievances.add(new Grievance(jarl.id, offender.id, "insult", DAY - 3, DAY + 100));
        state.grievances.add(new Grievance(jarl.id, offender.id, "conquest", DAY - 3, DAY + 100));
        final long day = reviewDay(jarl, DAY);
        final List<Institutions.Done> done = Institutions.day(state, C, jarl, day);
        assertEquals(1, done.size());
        assertEquals(Institutions.COMPENSATION_ID, done.get(0).institution());
        assertEquals(5, offender.treasury.get(Treasury.CURRENCY), 1e-9, "10 emeralds paid");
        assertEquals(10, jarl.treasury.get(Treasury.CURRENCY), 1e-9);
        assertEquals(1, state.grievances.size(), "only the insult is settled; a conquest claim is not compensable");
        assertEquals(5, Relations.opinion(state.relation(jarl.id, offender.id), day), 1e-9);
        // Nobody pays what they cannot.
        state.grievances.add(new Grievance(jarl.id, offender.id, "raid", day, day + 100));
        Institutions.day(state, C, jarl, reviewDay(jarl, day + 1));
        assertEquals(2, state.grievances.size());
    }

    @Test
    void cattleRaidsAgainstUnfriendlyNeighbours()
    {
        int raids = 0;
        int tries = 0;
        for (int i = 0; i < 40; i++)
        {
            final WorldState state = world();
            final Nation clan = faction(state, "c" + i, "clan_chiefdom");
            final Nation foe = faction(state, "x" + i, "monarchy");
            final Nation friend = faction(state, "y" + i, "monarchy");
            state.settlement(clan.capital).setStock(Resource.FOOD, 0);
            state.settlement(foe.capital).setStock(Resource.FOOD, 300);
            state.settlement(friend.capital).setStock(Resource.FOOD, 300);
            final Relation bad = state.relationOrCreate(clan.id, foe.id);
            bad.base = -60;
            state.relationOrCreate(clan.id, friend.id).base = 40;
            assertTrue(Relations.standing(bad, DAY).ordinal() <= Standing.UNFRIENDLY.ordinal());
            final long day = reviewDay(clan, DAY);
            Institutions.day(state, C, clan, day);
            tries++;
            assertEquals(300, state.settlement(friend.capital).stock(Resource.FOOD), 1e-9, "never a friend");
            if (state.settlement(foe.capital).stock(Resource.FOOD) < 300)
            {
                raids++;
                assertEquals(280, state.settlement(foe.capital).stock(Resource.FOOD), 1e-9, "min(20, 10% of 300)");
                assertEquals(20, state.settlement(clan.capital).stock(Resource.FOOD), 1e-9);
                assertTrue(state.grievances.stream().anyMatch(g -> foe.id.equals(g.holder) && clan.id.equals(g.target)), "a raid grievance");
            }
        }
        assertTrue(raids > 3 && raids < 20, "about a quarter of " + tries + ": " + raids);
    }

    @Test
    void playerFactionsKeepOnlyTheRulesThatAreNotAiDays()
    {
        final WorldState state = world();
        final Nation monarchy = faction(state, "k", "monarchy");
        monarchy.kind = NationKind.PLAYER;
        final Settlement sad = town(state, monarchy, "k1", 30);
        sad.morale = 30;
        for (long d = DAY; d < DAY + 31; d++)
        {
            assertTrue(Institutions.day(state, C, monarchy, d).isEmpty());
        }
        assertEquals(30, sad.morale, 1e-9, "no royal progress in a player's colonies");
    }
}
