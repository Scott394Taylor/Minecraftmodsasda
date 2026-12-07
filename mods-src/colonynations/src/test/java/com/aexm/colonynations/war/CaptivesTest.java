package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovEvents;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.GovernmentDay;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.sim.WorldSim;
import com.aexm.colonynations.trade.Market;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 7 part 1 (design section 23): the worked examples of taking, holding, labour, exits and peace. */
class CaptivesTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = WarsTest.DAY;
    private static final AiDiplomacy.Settings AI = new AiDiplomacy.Settings(1.0, 3, false, 200, m -> false);

    @AfterEach
    void switchesBack()
    {
        Captives.active = true;
        Captives.labourActive = true;
    }

    /** An AI faction of {@code government} with one hamlet of {@code population}. */
    private static Nation faction(final WorldState state, final String id, final String government, final int population)
    {
        final Nation n = WarsTest.faction(state, id, 1, id.hashCode() % 1000 * 10);
        n.government = government;
        state.settlement(n.capital).population = population;
        return n;
    }

    private static War war(final WorldState state, final Nation a, final Nation d, final double score)
    {
        final War w = new War();
        w.id = "w1";
        w.attacker = a.id;
        w.defender = d.id;
        w.startDay = DAY - 10;
        w.score = score;
        state.wars.add(w);
        return w;
    }

    @Test
    void takingFollowsTheFormula()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "monarchy", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        final War w = war(state, a, d, 0);
        // captives = min(lost, round(lost x 0.5 x (1 + lead / 100)))
        assertEquals(1, Captives.take(state, C, w, a, d, 1, DAY), "1 x 0.5 x 1.0 = 0.5, rounds to 1");
        w.score = 20;
        assertEquals(2, Captives.take(state, C, w, a, d, 4, DAY), "4 x 0.5 x 1.2 = 2.4");
        w.score = 60;
        assertEquals(8, Captives.take(state, C, w, a, d, 10, DAY), "10 x 0.5 x 1.6 = 8");
        w.score = 100;
        assertEquals(3, Captives.take(state, C, w, a, d, 3, DAY), "3 x 0.5 x 2 = 3, never more than were lost");
        w.score = -50;
        assertEquals(1, Captives.take(state, C, w, a, d, 2, DAY), "the lead counts from the taker's side, at least 0: 2 x 0.5 = 1");
        assertEquals(0, Captives.take(state, C, w, a, d, 0, DAY));
        assertEquals(15, Captives.held(state, a.id, d.id));
        assertEquals(1, state.captives.size(), "one group per holder, home and war");
        assertEquals(15, w.captivesAttacker);
        assertEquals(15, Captives.heldFrom(state, d.id));
        assertEquals(50 - 5 * 2, state.relation(a.id, d.id).trust, 1e-9, "trust -2 for each of the five takings");
        Captives.active = false;
        assertEquals(0, Captives.take(state, C, w, a, d, 5, DAY), "captives switched off");
    }

    @Test
    void monumentRecordsRaiseLegitimacy()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "holy_lordship", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        a.gov.legitimacy = 50;
        Captives.take(state, C, war(state, a, d, 0), a, d, 2, DAY);
        assertEquals(50, a.gov.legitimacy, 1e-9, "no policy, no record");
        a.gov.policies.add(Captives.MONUMENT_POLICY);
        Captives.take(state, C, state.wars.get(0), a, d, 2, DAY);
        assertEquals(51, a.gov.legitimacy, 1e-9, "Monument Records: captures raise Legitimacy +1 (Holy Lordship S5)");
    }

    @Test
    void ratioStabilityAndLabour()
    {
        final WorldState state = WarsTest.world();
        final Nation j = faction(state, "j", "jarldom", 10);
        final Nation p = faction(state, "p", "polis", 10);
        final Nation m = faction(state, "m", "monarchy", 10);
        final Nation h = faction(state, "h", "monarchy", 10);
        Captives.add(state, j.id, h.id, null, 2, DAY);
        Captives.day(state, C, DAY);
        // ratio 2 / 10 = 0.2; Stability target -40 x 0.2 = -8.
        assertEquals(0.2, j.gov.captiveRatio, 1e-9);
        assertEquals(-8, Captives.stability(j.gov), 1e-9);
        j.gov.captiveRatio = 0.9;
        assertEquals(-15, Captives.stability(j.gov), 1e-9, "capped at ratio 0.375");
        j.gov.captiveRatio = 0.2;
        final double withCaptives = GovStats.target(C, j, "stability", 50);
        j.gov.captiveRatio = 0;
        assertEquals(8, GovStats.target(C, j, "stability", 50) - withCaptives, 1e-9);
        j.gov.captiveRatio = 0.2;
        assertEquals(Resource.FOOD, Captives.work(C, j), "Jarldom S7: farm work");
        assertEquals(Resource.ORE, Captives.work(C, p), "Polis S7: the state mines");
        assertNull(Captives.work(C, m), "the Monarchy's captives do not work");
        // labour share = 0.5 x 2 / 10 = 0.1, at the capital only.
        assertEquals(0.1, Captives.labourShare(state, C, j, state.settlement(j.capital)), 1e-9);
        assertEquals(0, Captives.labourShare(state, C, j, state.settlement(m.capital)), 1e-9);
        Captives.labourActive = false;
        assertNull(Captives.work(C, j), "enableCaptiveLabor off");
        assertEquals(0, Captives.labourShare(state, C, j, state.settlement(j.capital)), 1e-9);
    }

    @Test
    void labourAddsToTheCapitalsFood()
    {
        final WorldState with = WarsTest.world();
        final WorldState without = WarsTest.world();
        final Nation j = faction(with, "j", "jarldom", 10);
        faction(with, "h", "monarchy", 10);
        faction(without, "j", "jarldom", 10);
        Captives.add(with, "j", "h", null, 4, DAY);
        for (final WorldState s : List.of(with, without))
        {
            final Settlement cap = s.settlement("j0");
            cap.setStock(Resource.FOOD, 10);
            cap.lastSimDay = DAY - 1;
        }
        WorldSim.catchUp(with, C, with.settlement("j0"), 5);
        WorldSim.catchUp(without, C, without.settlement("j0"), 5);
        final Settlement cap = with.settlement("j0");
        final CultureDef culture = C.cultures.get(j.culture);
        // + production(food) x morale factor x 0.5 x 4 / 10
        final double expected = Economy.production(cap, C, culture).getOrDefault(Resource.FOOD, 0.0) * Economy.moraleFactor(cap.morale) * 0.2;
        assertTrue(expected > 0, "the hamlet has a farm");
        assertEquals(expected, cap.stock(Resource.FOOD) - without.settlement("j0").stock(Resource.FOOD), 0.011);
    }

    @Test
    void ransomPaysFromTreasuryThenPurse()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "monarchy", 20);
        final Nation d = faction(state, "d", "monarchy", 3);
        Captives.add(state, a.id, d.id, null, 5, DAY);
        d.treasury.put("currency", 30.0);
        final Settlement dc = state.settlement(d.capital);
        // purse starts at half its cap: (32 + 4 x 3) / 2 = 22; funds 30 + 22 = 52 = 4 captives at 12.
        assertEquals(22, Market.purse(dc, DAY), 1e-9);
        final Captives.News r = Captives.ransom(state, C, a, d.id, 5, DAY);
        assertNotNull(r);
        assertEquals(4, r.count());
        assertEquals(48, r.emeralds());
        assertEquals(0, d.treasury.get("currency"), 1e-9, "the treasury pays first");
        assertEquals(4, dc.purse, 1e-9, "then the purse: 22 - 18");
        assertEquals(48, a.treasury.get("currency"), 1e-9);
        assertEquals(1, Captives.held(state, a.id, d.id));
        assertEquals(3 + 4, dc.population, "they go home");
        assertNull(Captives.ransom(state, C, a, d.id, 1, DAY), "4 emeralds left: no more");
    }

    @Test
    void ransomNeedsTheExitAndPaysAPlayerLater()
    {
        final WorldState state = WarsTest.world();
        final Nation hl = faction(state, "hl", "holy_lordship", 20);
        final Nation pl = faction(state, "pl", "monarchy", 20);
        pl.kind = NationKind.PLAYER;
        final Nation d = faction(state, "d", "monarchy", 20);
        d.treasury.put("currency", 100.0);
        Captives.add(state, hl.id, d.id, null, 2, DAY);
        Captives.add(state, pl.id, d.id, null, 2, DAY);
        assertNull(Captives.ransom(state, C, hl, d.id, 2, DAY), "Holy Lordship S5: exchange and release only");
        assertFalse(Captives.ransomable(state, C, hl, DAY));
        assertTrue(Captives.ransomable(state, C, pl, DAY));
        final Captives.News r = Captives.ransom(state, C, pl, d.id, 2, DAY);
        assertEquals(24, r.emeralds());
        // Emerald Economy Phase 1b (design 2.5): a player's ransom leaves the abstract world and is delivered as items
        assertEquals(24, state.economy.payouts.get(pl.id), 1e-9, "a player's ransom is owed and delivered to its colony");
        assertNull(pl.treasury.get("currency"));
    }

    @Test
    void releaseAndManumission()
    {
        final WorldState state = WarsTest.world();
        final Nation j = faction(state, "j", "jarldom", 10);
        final Nation p = faction(state, "p", "polis", 10);
        final Nation d = faction(state, "d", "monarchy", 10);
        Captives.add(state, j.id, d.id, null, 3, DAY);
        Captives.add(state, p.id, d.id, null, 2, DAY);
        final Captives.News freed = Captives.free(state, C, j, d.id, DAY);
        assertEquals(Captives.Kind.FREED, freed.kind(), "Jarldom S7: manumission");
        assertEquals(13, state.settlement(j.capital).population, "freed thralls stay with their former owners");
        assertEquals(10, state.settlement(d.capital).population);
        final Captives.News released = Captives.free(state, C, p, d.id, DAY);
        assertEquals(Captives.Kind.RELEASED, released.kind(), "no manumission for the Polis: they go home");
        assertEquals(12, state.settlement(d.capital).population);
        assertTrue(state.captives.isEmpty());
    }

    @Test
    void peaceExchangesThenSettlesTheRest()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "monarchy", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        final War w = war(state, a, d, 0);
        Captives.add(state, a.id, d.id, w.id, 3, DAY);
        Captives.add(state, d.id, a.id, w.id, 1, DAY);
        final List<Captives.News> white = Captives.atPeace(state, C, w, null, DAY);
        assertEquals(Captives.Kind.EXCHANGED, white.get(0).kind());
        assertEquals(1, white.get(0).count(), "one for one");
        assertTrue(state.captives.isEmpty(), "after a white peace the rest go home");
        assertEquals(20 + 3, state.settlement(d.capital).population);
        assertEquals(20 + 1, state.settlement(a.capital).population);

        // A victory: the loser hands back what it holds and ransoms its own people as far as it can.
        Captives.add(state, a.id, d.id, w.id, 4, DAY);
        Captives.add(state, d.id, a.id, w.id, 1, DAY);
        d.treasury.put("currency", 0.0);
        state.settlement(d.capital).purse = 30;
        state.settlement(d.capital).purseDay = DAY;
        Captives.atPeace(state, C, w, a, DAY);
        assertEquals(0, Captives.held(state, d.id, a.id));
        assertEquals(1, Captives.held(state, a.id, d.id), "3 exchanged... 1 for 1, then 2 of 3 ransomed for 24 of 30 emeralds");
        assertEquals(24, a.treasury.get("currency"), 1e-9);
    }

    @Test
    void peaceByGovernment()
    {
        final WorldState state = WarsTest.world();
        final Nation ph = faction(state, "ph", "pharaonic_throne", 20);
        final Nation hl = faction(state, "hl", "holy_lordship", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        d.treasury.put("currency", 500.0);
        final War w1 = war(state, ph, d, 40);
        Captives.add(state, ph.id, d.id, w1.id, 3, DAY);
        Captives.atPeace(state, C, w1, ph, DAY);
        assertEquals(3, Captives.held(state, ph.id, d.id), "Pharaonic: exchange only, so the winner keeps them for crown estate work");
        final War w2 = war(state, hl, d, 40);
        w2.id = "w2";
        Captives.add(state, hl.id, d.id, w2.id, 3, DAY);
        Captives.atPeace(state, C, w2, hl, DAY);
        assertEquals(0, Captives.held(state, hl.id, d.id), "Holy Lordship: exchange or release");
    }

    @Test
    void makePeaceCarriesTheClauses()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "monarchy", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        final War w = war(state, a, d, 0);
        Captives.add(state, a.id, d.id, w.id, 2, DAY);
        Wars.makePeace(state, C, w, Wars.WHITE_PEACE, null, DAY, Wars.Settings.defaults());
        assertTrue(state.captives.isEmpty());
        assertTrue(C.peaceTerms.get("ransom").clause && C.peaceTerms.get("prisoner_exchange").clause);
        assertFalse(Wars.proposable(C).contains("ransom"), "a clause is never proposed on its own");
    }

    @Test
    void revoltAndFlight()
    {
        final WorldState state = WarsTest.world();
        final Nation p = faction(state, "p", "pharaonic_throne", 10);
        final Nation d = faction(state, "d", "monarchy", 10);
        Captives.add(state, p.id, d.id, null, 5, DAY);
        p.gov.stability = 50;
        final Captives.News r = Captives.revolt(state, p, DAY);
        assertEquals(3, r.count(), "half flee, rounded up");
        assertEquals(42, p.gov.stability, 1e-9);
        assertEquals(-0.1, GovEvents.effect(p.gov, "production"), 1e-9, "town output -10% for 30 days");
        assertEquals(2, Captives.held(state, p.id));

        // Flight: with 50 captives and a large free population (ratio about 0), p = 0.003 a captive a day.
        final WorldState s2 = WarsTest.world();
        final Nation big = faction(s2, "big", "pharaonic_throne", 1000);
        faction(s2, "home", "monarchy", 10);
        Captives.add(s2, big.id, "home", null, 50, DAY);
        for (long day = DAY; day < DAY + 200; day++)
        {
            Captives.day(s2, C, day);
        }
        // Expected left: 50 x (1 - 0.003 - 0.02 x 0.05)^200 = about 22; a wide band for the roll.
        final int left = Captives.held(s2, big.id);
        assertTrue(left >= 10 && left <= 35, "left " + left);
        assertEquals(10 + 50 - left, s2.settlement("home0").population, "the fled are home");
    }

    @Test
    void aiReviewDays()
    {
        final WorldState state = WarsTest.world();
        final Nation j = faction(state, "j", "jarldom", 10);
        final Nation m = faction(state, "m", "monarchy", 40);
        final Nation hl = faction(state, "hl", "holy_lordship", 40);
        final Nation d = faction(state, "d", "monarchy", 10);
        d.treasury.put("currency", 1000.0);
        Captives.add(state, j.id, d.id, null, 2, DAY - Captives.MANUMIT_DAYS);
        Captives.add(state, j.id, d.id, "w9", 1, DAY);
        // Jarldom: thralls held 120 days are freed; one is kept (keep = floor(0.2 x 12) = 2).
        List<Captives.News> out = Captives.aiDecides(state, C, j, DAY);
        assertEquals(Captives.Kind.FREED, out.get(0).kind());
        assertEquals(1, Captives.held(state, j.id));
        // Monarchy: ransoms them all (no labour to keep).
        Captives.add(state, m.id, d.id, null, 3, DAY);
        out = Captives.aiDecides(state, C, m, DAY);
        assertEquals(Captives.Kind.RANSOMED, out.get(0).kind());
        assertEquals(0, Captives.held(state, m.id));
        // Holy Lordship: no ransom; kept while at war (for the exchange), released in peace.
        Captives.add(state, hl.id, d.id, null, 3, DAY);
        war(state, hl, d, 0);
        assertTrue(Captives.aiDecides(state, C, hl, DAY).isEmpty());
        state.wars.get(0).endDay = DAY;
        out = Captives.aiDecides(state, C, hl, DAY);
        assertEquals(Captives.Kind.RELEASED, out.get(0).kind());
    }

    @Test
    void opinionWhileHeld()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "monarchy", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        final Nation ally = faction(state, "ally", "monarchy", 20);
        final Treaty t = new Treaty();
        t.id = "t1";
        t.type = "alliance";
        t.a = d.id;
        t.b = ally.id;
        t.signedDay = DAY - 1;
        state.treaties.add(t);
        Captives.add(state, a.id, d.id, null, 3, DAY);
        Captives.opinions(state, C, DAY);
        final Relation r = state.relation(a.id, d.id);
        final OpinionModifier m = r.modifiers.stream().filter(x -> Captives.OPINION_REASON.equals(x.reason)).findFirst().orElseThrow();
        assertEquals(-11, m.amount, 1e-9, "-5 - 2 x 3");
        assertTrue(state.relation(ally.id, a.id).modifiers.stream().anyMatch(x -> Captives.ALLY_REASON.equals(x.reason)), "d's ally");
        Captives.add(state, a.id, d.id, null, 20, DAY);
        Captives.opinions(state, C, DAY + 1);
        assertEquals(-25, state.relation(a.id, d.id).modifiers.stream().filter(x -> Captives.OPINION_REASON.equals(x.reason)).findFirst()
            .orElseThrow().amount, 1e-9, "at most -25");
    }

    @Test
    void eventsFleeFreeAndRansom()
    {
        final WorldState state = WarsTest.world();
        final Nation j = faction(state, "j", "jarldom", 40);
        final Nation m = faction(state, "m", "monarchy", 40);
        final Nation d = faction(state, "d", "monarchy", 10);
        d.treasury.put("currency", 1000.0);
        final GovEvents.Settings on = new GovEvents.Settings(true, GovEvents.DEFAULT_CHANCE, AI);
        state.day = DAY;
        assertFalse(GovEvents.triggered(state, C, j, C.govEvents.get("captives_flee")), "no captives at work, no event");
        Captives.add(state, j.id, d.id, null, 8, DAY);
        assertTrue(GovEvents.triggered(state, C, j, C.govEvents.get("captives_flee")));
        assertFalse(GovEvents.triggered(state, C, m, C.govEvents.get("ransom_offer")));
        GovEvents.force(state, C, j, "captives_flee", DAY, on);
        assertTrue(Captives.held(state, j.id) <= 6, "a quarter fled (2 of 8), and the AI may have freed the rest");
        Captives.add(state, m.id, d.id, null, 2, DAY);
        assertTrue(GovEvents.triggered(state, C, m, C.govEvents.get("ransom_offer")));
        final GovEvents.Fired f = GovEvents.force(state, C, m, "ransom_offer", DAY, on);
        assertEquals("accept", f.choice(), "ransom 3 + Legitimacy beats holding out");
        assertEquals(0, Captives.held(state, m.id));
        assertEquals(24, m.treasury.get("currency"), 1e-9);
    }

    @Test
    void saveRoundTripAndSwitchOff()
    {
        final WorldState state = WarsTest.world();
        final Nation a = faction(state, "a", "jarldom", 20);
        final Nation d = faction(state, "d", "monarchy", 20);
        Captives.add(state, a.id, d.id, "w1", 3, DAY - 5);
        a.gov.ransomDue = 12;
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), msg -> { });
        assertEquals(1, back.captives.size());
        assertEquals(3, back.captives.get(0).count);
        assertEquals(DAY - 5, back.captives.get(0).since);
        assertEquals("w1", back.captives.get(0).war);
        assertEquals(12, back.nation("a").gov.ransomDue, 1e-9);
        Captives.active = false;
        final List<Captives.News> out = Captives.day(back, C, DAY);
        assertEquals(Captives.Kind.RELEASED, out.get(0).kind(), "switched off: everyone held goes home");
        assertTrue(back.captives.isEmpty());
        assertEquals(23, back.settlement("d0").population);
    }

    @Test
    void ransomTextMatchesThePrice() throws Exception
    {
        final var lang = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/colonynations/lang/en_us.json"),
            StandardCharsets.UTF_8)).getAsJsonObject();
        final String text = lang.get("colonynations.gov_event.ransom_offer.choice.accept.effects").getAsString();
        assertTrue(text.contains(Captives.RANSOM_PRICE + " emeralds each"), text);
        assertEquals(GovernmentDay.POLICY_REVIEW, 10, "AI holders decide on the government's review days");
    }
}
