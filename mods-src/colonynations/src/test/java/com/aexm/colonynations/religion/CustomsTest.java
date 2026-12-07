package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Sultanate;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 2b part 1 (docs/religion/design.md sections 5 and 15): the customs data (Rule 9), the calendar on a
 * 120-day year, the worked example of 5.2, standing and active effects, paid shares, a simulated town's morale, output
 * and food with the overlap rule of 5.5, and the daily run: B_customs, Stability and Legitimacy, money through the
 * treasury with nothing created or lost, player factions (D-R32, ended in part 2) and the switch.
 */
class CustomsTest
{
    private static final Content C = TestContent.get();
    private static final Religion.Settings ON = Religion.Settings.defaults();
    private static final int YEAR = Religion.Settings.DEFAULT_YEAR_DAYS;

    @AfterEach
    void reset()
    {
        Religion.reset();
        Sultanate.protectedShare = Sultanate.DEFAULT_PROTECTED_SHARE;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        return s;
    }

    private static Nation faction(final WorldState state, final String id, final String government, final int population)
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
        n.gov.policies.clear();
        town(state, n, "c_" + id + "0", population);
        n.capital = n.settlements.get(0);
        state.nations.put(id, n);
        return n;
    }

    private static Set<Long> activeDays(final String custom)
    {
        final Set<Long> out = new HashSet<>();
        for (long d = 0; d < YEAR; d++)
        {
            if (Customs.active(C.customs.get(custom), d, YEAR))
            {
                out.add(d);
            }
        }
        return out;
    }

    @Test
    void everyCustomHasABenefitACostAndASourceOfItsTradition()
    {
        assertEquals(29, C.customs.size(), C.customs.keySet().toString());
        assertTrue(C.problems.stream().noneMatch(p -> p.startsWith("custom ")), C.problems.toString());
        final Set<String> keeping = new HashSet<>();
        for (final CustomDef c : C.customs.values())
        {
            assertFalse(c.benefits.isEmpty() || c.costs.isEmpty(), c.id + ": Rule 9");
            assertTrue(c.basis.startsWith("basis-religion-" + c.tradition + " F"), c.id + " basis " + c.basis);
            keeping.add(c.tradition);
        }
        // Utraquism keeps Latin customs through no data of its own: it is never a state religion (design 2.2).
        assertEquals(Set.of("latin_christianity", "norse", "shinbutsu", "egyptian", "inca", "greek", "classic_maya", "islam"), keeping);
        // Phase 5a part 3 (design 22): the four pilgrimages, kept only while their tradition has a centre.
        final Set<String> pilgrimages = new HashSet<>();
        C.customs.values().stream().filter(c -> Pilgrimages.KIND.equals(c.kind)).forEach(c -> pilgrimages.add(c.id + ":" + c.tradition));
        assertEquals(Set.of("pilgrimage:latin_christianity", "ise_pilgrimage:shinbutsu", "eleusis:greek", "hajj:islam"), pilgrimages);
    }

    @Test
    void theCalendarSpreadsTheYear()
    {
        final Set<Long> mass = activeDays("mass");
        assertEquals(18, mass.size(), "every 7 days, 0..119");
        assertTrue(mass.contains(0L) && mass.contains(7L) && !mass.contains(1L));
        assertEquals(Set.of(0L, 30L, 60L, 90L), activeDays("holy_days"), "four holy days, one day each");
        // Lent: 40 real days -> 13 game days, ending as the first holy day begins (offset -40).
        final Set<Long> lent = activeDays("lent");
        assertEquals(13, lent.size());
        assertTrue(lent.contains(107L) && lent.contains(119L) && !lent.contains(0L) && !lent.contains(106L), lent.toString());
        assertEquals(10, activeDays("ramadan").size(), "30 days -> 10");
        assertEquals(Set.of(0L, 60L), activeDays("inca_festivals"));
        assertEquals(Set.of(59L, 119L), activeDays("inca_fasts"), "three days before the festivals -> the day before");
        assertEquals(Set.of(0L, 20L, 40L, 60L, 80L, 100L), activeDays("period_endings"));
        assertEquals(YEAR, activeDays("zakat").size(), "daily");
        assertTrue(Customs.active(C.customs.get("holy_days"), YEAR + 30, YEAR), "the next year repeats");
        assertTrue(Customs.active(C.customs.get("lent"), -1, YEAR), "a negative day wraps");
        // A 365-day year keeps real lengths.
        assertEquals(40, Customs.length(C.customs.get("lent"), 365));
        assertEquals(1, Customs.length(C.customs.get("obon"), 28), "at least one day");
    }

    @Test
    void theWorkedExampleOfDesign52()
    {
        // Holy days: happiness +0.15, pause 0.4 for the day; at D = 70, m = 1.2: +0.18 and 48% (day 30: no Mass, no Lent).
        assertEquals(1.2, Customs.multiplier(70), 1e-9);
        assertEquals(0.5, Customs.multiplier(-5), 1e-9);
        assertEquals(1.5, Customs.multiplier(130), 1e-9);
        final Map<String, Double> fx = Customs.today(C, "latin_christianity", 70, 30, ON);
        assertEquals(0.18, fx.get("happiness"), 1e-9);
        assertEquals(0.18, fx.get(Customs.FESTIVAL_HAPPINESS), 1e-9);
        assertEquals(0.48, fx.get(Customs.WORK_LOST), 1e-9);
        assertEquals(0.12, fx.get("food"), 1e-9, "food +10% for the feast");
        assertEquals(1.2, fx.get("legitimacy"), 1e-9, "holy days' Legitimacy");
        assertEquals(1.2, fx.get("stability"), 1e-9, "Mass's Stability stands on a day without Mass");
        assertEquals(2.4, fx.get("relief"), 1e-9, "tithe and alms");
        assertEquals(-0.024, fx.get("output"), 1e-9, "the tithe's cost");
        assertNull(fx.get("devotion"), "no Lent on day 30");

        // Day 1: no Mass, no feast; standing Stability and Legitimacy stay, happiness does not.
        final Map<String, Double> quiet = Customs.today(C, "latin_christianity", 70, 1, ON);
        assertNull(quiet.get("happiness"));
        assertEquals(1.2, quiet.get("legitimacy"), 1e-9);
        assertNull(quiet.get(Customs.WORK_LOST));
        // Mass (1 hour of 10): pause 0.25 x m x 0.1.
        assertEquals(0.03, Customs.today(C, "latin_christianity", 70, 7, ON).get(Customs.WORK_LOST), 1e-9);
        // Lent: devotion +5 x m, food -15% x m.
        final Map<String, Double> lent = Customs.today(C, "latin_christianity", 50, 110, ON);
        assertEquals(5, lent.get("devotion"), 1e-9);
        assertEquals(-0.15, lent.get("food"), 1e-9);
        assertTrue(Customs.today(C, "latin_christianity", 70, 30, ON.withCustoms(false)).isEmpty());
        assertTrue(Customs.today(C, "utraquism", 70, 30, ON).isEmpty(), "no customs of its own");
    }

    @Test
    void unpaidCustomsGiveTheirBenefitsInProportion()
    {
        final Map<String, Double> half = Customs.today(C, "latin_christianity", 50, 1, ON, Map.of("tithe", 0.5, "alms", 0.0));
        assertEquals(0.5, half.get("relief"), 1e-9, "tithe half paid, alms unpaid");
        assertEquals(-0.02, half.get("output"), 1e-9, "a cost stays a cost");
    }

    @Test
    void aSimulatedTownFeelsItsCustomsAndTheLargerOfTwoSamePracticesApplies()
    {
        final Map<String, Double> fx = Customs.today(C, "latin_christianity", 70, 30, ON);
        // Morale: 40 x 0.18 = 7.2 festival points; output: -0.024 - 0.48; food +0.12; all times the adherents' share.
        assertEquals(7.2, Customs.town(fx, "morale", 1, false), 1e-9);
        assertEquals(3.6, Customs.town(fx, "morale", 0.5, false), 1e-9);
        assertEquals(-0.504, Customs.town(fx, "production", 1, false), 1e-9);
        assertEquals(0.12, Customs.town(fx, "consumption", 1, false), 1e-9);
        assertEquals(0, Customs.town(fx, "morale", 0, false), 1e-9);
        // Relief only in famine or below morale 40: 2.5 x 2.4 = 6, less the almonry's 5 where it has one.
        assertEquals(13.2, Customs.town(fx, "morale", 1, false, new Customs.Overlap(true, 0, 0, 0, 0)), 1e-9);
        assertEquals(8.2, Customs.town(fx, "morale", 1, false, new Customs.Overlap(true, 5, 0, 0, 0)), 1e-9);
        // The festival_calendar policy's +6 stands for the feasts: only 1.2 more; the pious trait's festivalMorale x 1.2.
        assertEquals(1.2, Customs.town(fx, "morale", 1, false, new Customs.Overlap(false, 0, 6, 0, 0)), 1e-9);
        assertEquals(8.64, Customs.town(fx, "morale", 1, false, new Customs.Overlap(false, 0, 0, 0, 0.2)), 1e-9);
        // Waqf: capital output +2% x m in the capital only, less church estates' 5% where both apply.
        // Day 50: no Ramadan (days 0-9), no Friday prayer, no grave visits.
        final Map<String, Double> waqf = Customs.today(C, "islam", 50, 50, ON);
        assertEquals(0.02, Customs.town(waqf, "production", 1, true), 1e-9, "waqf +2% in the capital");
        assertEquals(0, Customs.town(waqf, "production", 1, false), 1e-9);
        assertEquals(0, Customs.town(waqf, "production", 1, true, new Customs.Overlap(false, 0, 0, 0.05, 0)), 1e-9);
    }

    @Test
    void theDailyRunAddsDevotionStabilityAndLegitimacy()
    {
        final WorldState state = new WorldState();
        state.day = 110;
        final Nation m = faction(state, "m", "monarchy", 40);
        ReligionDay.run(state, C, ON, Map.of(), state.day);
        final ReligionRecord.State st = state.religion.state("m");
        // Day 110 is in Lent: B_customs = 5 x m at the town's devotion before the run (50).
        final double target = Devotion.target(0, 0, 5, 0);
        assertEquals(Devotion.step(Devotion.START, target, ON.devotionRate()), state.religion.town("c_m0").devotion.get("latin_christianity"), 1e-9);
        assertEquals(List.of("alms", "lent", "tithe"), st.today);
        final double mf = Customs.multiplier(st.devotion);
        assertEquals(mf, st.customs.get("stability"), 1e-4, "Mass, standing");
        assertEquals(mf, st.customs.get("legitimacy"), 1e-4, "holy days, standing");
        assertEquals(5.0 + st.customs.get("stability"), m.gov.religion.get(ReligionDay.STABILITY), 1e-4, "share term +5 and Mass");
        assertEquals(st.customs.get("legitimacy"), m.gov.religion.get(ReligionDay.LEGITIMACY), 1e-4);
        final double before = GovStats.target(C, m, "legitimacy", 50);
        final double shift = st.customs.get("legitimacy");
        ReligionDay.run(state, C, ON.withCustoms(false), Map.of(), state.day + 1);
        assertNull(m.gov.religion.get(ReligionDay.LEGITIMACY), "customs off: the Legitimacy shift goes");
        assertEquals(5.0, m.gov.religion.get(ReligionDay.STABILITY), 1e-9, "and only the share term stays");
        assertEquals(before - shift, GovStats.target(C, m, "legitimacy", 50), 1e-3);
        assertTrue(st.customs.isEmpty() && st.today.isEmpty());

        // D-R32 ended in part 2: a player's faction keeps its customs too (ServicesTest); its towns are never simulated.
        final Nation p = faction(state, "p", "monarchy", 10);
        p.kind = NationKind.PLAYER;
        ReligionDay.run(state, C, ON, Map.of(), state.day + 2);
        assertFalse(state.religion.state("p").customs.isEmpty());
        assertTrue(p.gov.religion.containsKey(ReligionDay.LEGITIMACY));
        assertTrue(Customs.townMods(state, C, p, state.settlement("c_p0"), state.day).equals(Customs.TownMods.NONE));
    }

    @Test
    void customsPayThroughTheTreasuryAndNoEmeraldIsCreatedOrLost()
    {
        final WorldState state = new WorldState();
        long day = 100;
        state.day = day;
        final Nation s = faction(state, "s", "sultanate", 100);
        final Settlement other = town(state, s, "c_s1", 50);
        MoneyLedger.credit(state, com.aexm.colonynations.economy.treasury.Account.faction("s"), 500, Category.ADMIN, day, null);
        EconomyDay.dawn(state, day);
        ReligionDay.run(state, C, ON, Map.of(), day);
        assertEquals(0, MoneySupply.drift(state), 1e-6);
        for (int i = 1; i <= 5; i++)
        {
            day++;
            state.day = day;
            EconomyDay.dawn(state, day);
            final Settlement capital = state.settlement(s.capital);
            final double treasury = s.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0);
            final double purse = com.aexm.colonynations.trade.Market.purse(other, day);
            final double capPurse = com.aexm.colonynations.trade.Market.purse(capital, day);
            final ReligionRecord.Town t = state.religion.town(other.id);
            final int adherents = t.counts.get("islam");
            final double owed = Math.round(Customs.multiplier(t.devotion.get("islam")) * adherents / 50.0 * 100) / 100.0;
            ReligionDay.run(state, C, ON, Map.of(), day);
            assertEquals(0, MoneySupply.drift(state), 1e-6, "day " + day);
            final double paid = treasury - s.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0);
            final double toOther = com.aexm.colonynations.trade.Market.purse(other, day) - purse;
            final double toCapital = com.aexm.colonynations.trade.Market.purse(capital, day) - capPurse;
            assertTrue(paid > 0, "zakat and waqf leave the treasury");
            assertEquals(paid, toOther + toCapital, 0.02, "all of it reaches the towns' purses (Islam has no sink)");
            assertTrue(toOther >= owed - 0.01, "zakat for " + adherents + " adherents: " + owed + ", got " + toOther);
        }
        assertEquals(1.0, state.religion.state("s").paid.get("zakat"), 1e-9);
        assertTrue(state.religion.state("s").customs.get("relief") > 0);

        // An empty treasury and an empty capital purse: zakat to the other town is not paid, nor its relief given.
        day++;
        state.day = day;
        EconomyDay.dawn(state, day);
        // Spent through the ledger (an admin sink), so the books still balance.
        com.aexm.colonynations.government.Treasury.spend(state, s, com.aexm.colonynations.government.Treasury.funds(state, s, day), day, Category.ADMIN);
        assertEquals(0, com.aexm.colonynations.government.Treasury.funds(state, s, day), 1e-9);
        ReligionDay.run(state, C, ON, Map.of(), day);
        final ReligionRecord.State st = state.religion.state("s");
        assertTrue(st.paid.get("zakat") < 1.0, "paid " + st.paid);
        assertEquals(0, MoneySupply.drift(state), 1e-6);
    }

    @Test
    void aSimulatedTownReadsTodaysCustoms()
    {
        final WorldState state = new WorldState();
        state.day = 30;
        final Nation m = faction(state, "m", "monarchy", 40);
        ReligionDay.run(state, C, ON, Map.of(), state.day);
        final Settlement s = state.settlement("c_m0");
        s.morale = 60;
        final Customs.TownMods mods = Customs.townMods(state, C, m, s, state.day);
        final double d = state.religion.town(s.id).devotion.get("latin_christianity");
        final Map<String, Double> fx = Customs.today(C, "latin_christianity", d, state.day, ON, state.religion.state("m").paid);
        assertEquals(Customs.town(fx, "morale", 1, true), mods.morale(), 1e-9);
        assertTrue(mods.morale() > 0 && mods.production() < 0 && mods.consumption() > 0, mods.toString());
        Religion.settings = ON.withCustoms(false);
        assertEquals(Customs.TownMods.NONE, Customs.townMods(state, C, m, s, state.day));
    }

    @Test
    void theNewFieldsSaveAndAnOlderRecordGetsThem()
    {
        final WorldState state = new WorldState();
        state.day = 30;
        faction(state, "m", "monarchy", 40);
        ReligionDay.run(state, C, ON, Map.of(), state.day);
        final List<String> warnings = new ArrayList<>();
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), warnings::add);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(state.religion.state("m").customs, back.religion.state("m").customs);
        assertEquals(state.religion.state("m").today, back.religion.state("m").today);
        final ReligionRecord.State old = back.religion.state("m");
        old.customs = null;
        old.today = null;
        old.paid = null;
        back.religion.repair();
        assertTrue(old.customs.isEmpty() && old.today.isEmpty() && old.paid.isEmpty());
    }
}
