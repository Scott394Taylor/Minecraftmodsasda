package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 4 (design section 18): the worked examples of the war formulas and the declaration rules. */
class WarsTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults();
    static final long DAY = 100;

    /** The docs/02 hamlet: population 3, six level-1 buildings (Strength.of = 3), defence 1 (town hall level 1). */
    static Settlement hamlet(final String id, final String nation, final int x)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = nation;
        s.name = id;
        s.population = 3;
        s.defense = 1;
        s.x = x;
        for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
        {
            s.buildings.add(new BuildingRecord(b, 1));
        }
        return s;
    }

    /** An AI monarchy with {@code towns} hamlets, Stability 50, War Support 60, no traits and no personalities. */
    static Nation faction(final WorldState state, final String id, final int towns, final int x)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.stability = 50;
        n.gov.warSupport = 60;
        n.gov.warWeariness = 0;
        for (int i = 0; i < towns; i++)
        {
            final Settlement s = hamlet(id + i, id, x + i * 100);
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
        }
        n.capital = n.settlements.get(0);
        state.nations.put(id, n);
        return n;
    }

    static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    @Test
    void strengthAndDeclarationValue()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        a.gov.leaderTraits.add("brave");
        // power = Strength.of 3 + defence 1 = 4 a hamlet; factor = (0.5 + 50/200) x E 1 x (1 + 0) = 0.75.
        assertEquals(6.0, Wars.strength(state, C, a), 1e-9);
        assertEquals(3.0, Wars.strength(state, C, d), 1e-9);
        assertEquals(1.2, Wars.aggression(C, a), 1e-9, "Brave: riskTaking +0.2");
        Wars.addGrievance(state, C, a.id, d.id, "broken_treaty", DAY);
        // D = V 40 x P 0.6667 x J 1.0 x War Support 0.6 x A 1.2 - gap 0 - weariness 0 - penalties 0 = 19.2
        final Wars.Plan best = Wars.best(state, C, a, d, DAY);
        assertEquals("broken_treaty", best.casusBelli());
        assertEquals("tribute", best.goal());
        assertEquals(0.67, best.p(), 1e-9);
        assertEquals(19.2, best.score(), 1e-9);
        // Without a casus belli: J 0.5 and 15 penalty: 9.6 - 15 = -5.4.
        assertEquals(-5.4, Wars.plan(state, C, a, d, null, "tribute", DAY).score(), 1e-9);
        // The weaker side: P 0.3333, gap 40 x (6 - 3) / 9 = 13.33.
        final Wars.Plan back = Wars.plan(state, C, d, a, null, "tribute", DAY);
        assertEquals(13.33, back.gap(), 1e-9);
        assertTrue(back.score() < 0);
    }

    @Test
    void truceBlocksDeclarationUntilItEnds()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        final Wars.Declaration dec = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true);
        assertNull(dec.refused());
        assertEquals("at_war", Wars.check(state, C, a, d, null, "tribute", DAY, S, null));
        final Wars.News peace = Wars.makePeace(state, C, dec.war(), Wars.WHITE_PEACE, null, DAY + 10, S);
        assertEquals(Wars.Kind.PEACE, peace.kind());
        assertEquals(DAY + 10 + 60, state.relation(a.id, d.id).truceUntil);
        assertEquals("truce", Wars.check(state, C, a, d, null, "tribute", DAY + 69, S, null));
        assertEquals("truce", Wars.check(state, C, d, a, null, "tribute", DAY + 69, S, null), "the truce binds both sides");
        assertNull(Wars.check(state, C, a, d, null, "tribute", DAY + 70, S, null), "the truce has ended");
    }

    @Test
    void honourRules()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        a.gov.traits.add("honor_bound");
        assertTrue(Wars.honourBound(C, a));
        assertEquals("honour_no_cb", Wars.check(state, C, a, d, null, "tribute", DAY, S, null), "honor-bound needs a casus belli");
        Wars.addGrievance(state, C, a.id, d.id, "raid", DAY);
        assertNull(Wars.check(state, C, a, d, "raid", "tribute", DAY, S, null));
        Treaties.sign(state, C, C.treaties.get("non_aggression"), a.id, d.id, DAY, 50);
        assertEquals("honour_treaty", Wars.check(state, C, a, d, "raid", "tribute", DAY, S, null), "an honor-bound ruler keeps a treaty");
        // An Honorable ruler of a government without the trait: no war while a treaty binds them, a casus belli not needed.
        final Nation b = faction(state, "b", 1, 4000);
        b.gov.leaderTraits.add("honorable");
        assertFalse(Wars.honourBound(C, b));
        assertTrue(Wars.keepsWord(C, b));
        assertNull(Wars.check(state, C, b, d, null, "tribute", DAY, S, null));
        Treaties.sign(state, C, C.treaties.get("trade_agreement"), b.id, d.id, DAY, 50);
        assertEquals("honour_treaty", Wars.check(state, C, b, d, null, "tribute", DAY, S, null));
        // A goal the casus belli does not justify, or one a later module brings, is refused.
        assertEquals("goal", Wars.check(state, C, a, d, "raid", "border_settlement", DAY, S, null));
        assertEquals("goal", Wars.check(state, C, a, d, null, "resource_concession", DAY, S, null));
    }

    @Test
    void declarationBreaksTreatiesAndGivesTheVictimACasusBelli()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        Treaties.sign(state, C, C.treaties.get("non_aggression"), a.id, d.id, DAY - 20, 50);
        final Wars.Declaration dec = Wars.declare(state, C, a, d, null, "humiliation", DAY, S, (k, x, y) -> true);
        assertNull(dec.refused());
        assertTrue(Treaties.between(state, a.id, d.id, DAY).isEmpty(), "the attacker broke the treaty");
        assertEquals(1, a.treatiesBroken);
        assertTrue(Wars.hasCasusBelli(state, d.id, a.id, "broken_treaty", DAY), "the defender now holds a casus belli");
        assertTrue(state.relation(a.id, d.id).modifiers.stream().anyMatch(m -> Wars.AT_WAR_REASON.equals(m.reason)));
        assertEquals(FactionEvent.WAR, a.history.get(a.history.size() - 1).type);
        assertEquals("none", d.history.get(d.history.size() - 1).b);
        assertEquals("cancelled", Wars.check(state, C, d, faction(state, "e", 1, 6000), null, "tribute", DAY, S, (k, x, y) -> false),
            "the hostility hook can stop a war");
    }

    @Test
    void playerWarsFollowTheSwitches()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = faction(state, "p", 1, 2000);
        final Nation q = faction(state, "q", 1, 4000);
        p.kind = NationKind.PLAYER;
        q.kind = NationKind.PLAYER;
        assertEquals("players_off", Wars.check(state, C, a, p, null, "tribute", DAY, S, null), "off by default (spec 01: only when enabled)");
        assertEquals("players_off", Wars.check(state, C, p, a, null, "tribute", DAY, S, null));
        final Wars.Settings on = S.withPlayers(true, false, false);
        assertNull(Wars.check(state, C, a, p, null, "tribute", DAY, on, null), "Phase 5: an AI may go to war with a player's faction");
        assertNull(Wars.check(state, C, p, a, null, "tribute", DAY, on, null), "and a player's faction with an AI");
        assertEquals("pvp_off", Wars.check(state, C, p, q, null, "tribute", DAY, on, null), "player against player is off by default");
        assertNull(Wars.check(state, C, p, q, null, "tribute", DAY, S.withPlayers(true, true, false), null));
        assertEquals("pvp_addon", Wars.check(state, C, p, q, null, "tribute", DAY, S.withPlayers(true, true, true), null),
            "a loaded war addon owns player against player");
        assertEquals("disabled", Wars.check(state, C, a, p, null, "tribute", DAY, new Wars.Settings(false, 60, 8, 120, 4, 4000, 5, 50), null));
    }

    @Test
    void grievancesComeFromIncidentsAndBrokenTreaties()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 1, 0);
        final Nation d = faction(state, "d", 1, 2000);
        Wars.onIncident(state, C, a.id, d.id, "border_skirmish", DAY);
        assertTrue(Wars.hasCasusBelli(state, d.id, a.id, "border_dispute", DAY), "the victim of the skirmish holds the casus belli");
        assertFalse(Wars.hasCasusBelli(state, a.id, d.id, "border_dispute", DAY));
        assertTrue(Wars.hasCasusBelli(state, d.id, a.id, "border_dispute", DAY + 120));
        assertFalse(Wars.hasCasusBelli(state, d.id, a.id, "border_dispute", DAY + 121), "it lasts 120 days");
        Wars.onIncident(state, C, a.id, d.id, "trade_quarrel", DAY);
        assertEquals(1, state.grievances.size(), "a trade quarrel is no casus belli");
        final Treaty t = Treaties.sign(state, C, C.treaties.get("trade_agreement"), a.id, d.id, DAY, 50);
        Treaties.breakTreaty(state, C, t, d.id, DAY, 50);
        assertTrue(Wars.hasCasusBelli(state, a.id, d.id, "broken_treaty", DAY));
    }

    @Test
    void siegeOrBattle()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        // P = 6 / 9 >= 0.5 and the defender's capital is free: a siege. held = 1.25 x 3 + 0.5 x (3 - 3) = 3.75,
        // P(siege) = 6 / (6 + 3.75) = 0.6154.
        final double u = new SplittableRandom(4).nextDouble();
        final Wars.News n = Wars.engage(state, C, w, a, d, DAY + 5, new SplittableRandom(4));
        if (u < 6 / 9.75)
        {
            assertEquals(Wars.Kind.SIEGE_WON, n.kind());
            assertEquals(Wars.CAPITAL_WON, w.score, 1e-9, "the capital fell: +25");
            assertTrue(Wars.occupied(state, d.capital));
            assertEquals(0.0, Wars.strength(state, C, d), 1e-9, "an occupied settlement adds no strength");
        }
        else
        {
            assertEquals(Wars.Kind.SIEGE_LOST, n.kind());
            assertEquals(Wars.SIEGE_LOST, w.score, 1e-9);
        }
        // A weaker attacker fights in the field: the winner gains 5 + 10 x its share of the strength.
        final WorldState s2 = world();
        final Nation weak = faction(s2, "w", 1, 0);
        final Nation strong = faction(s2, "s", 2, 2000);
        final War w2 = Wars.declare(s2, C, weak, strong, null, "tribute", DAY, S, (k, x, y) -> true).war();
        final double u2 = new SplittableRandom(9).nextDouble();
        final Wars.News b = Wars.engage(s2, C, w2, weak, strong, DAY + 5, new SplittableRandom(9));
        assertEquals(Wars.Kind.BATTLE, b.kind());
        final double expected = u2 < 1 / 3.0 ? 5 + 10 / 3.0 : -(5 + 10 * 2 / 3.0);
        assertEquals(Math.round(expected * 100) / 100.0, w2.score, 1e-9);
        assertEquals(1, w2.battles);
        assertTrue(w2.casualtiesAttacker + w2.casualtiesDefender >= 1, "the loser loses at least one person");
    }

    @Test
    void peaceTermsAndAcceptance()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        Wars.addGrievance(state, C, a.id, d.id, "raid", DAY);
        final War w = Wars.declare(state, C, a, d, "raid", "tribute", DAY, S, (k, x, y) -> true).war();
        d.treasury.put("currency", 100.0);
        d.gov.warWeariness = 10;
        d.gov.warSupport = 40;
        w.score = 25;
        assertEquals("tribute", Wars.terms(C, w), "25 reaches the tribute goal's minimum");
        // Acceptance = |25| + 0.5 x 10 + 0.5 x (50 - 40) - cost 20 = 15.
        assertEquals(15.0, Wars.acceptance(C, w, d, "tribute"), 1e-9);
        final double legitimacy = a.gov.legitimacy;
        // Emerald Economy (design 3.3): a fifth of the loser's funds, its treasury first and then its capital's purse
        final double fifth = Math.round(com.aexm.colonynations.government.Treasury.funds(state, d, DAY + 7) * 0.2 * 100) / 100.0;
        final Wars.News peace = Wars.talks(state, C, w, a, d, DAY + 7, S);
        assertNotNull(peace);
        assertEquals("tribute", peace.detail());
        assertTrue(fifth > 20, "the purse counts too: " + fifth);
        assertEquals(fifth, a.treasury.get("currency"), 1e-9, "a fifth of the funds changes hands");
        assertEquals(100 - fifth, d.treasury.get("currency"), 1e-9);
        assertEquals(Math.min(100, legitimacy + 2.5), a.gov.legitimacy, 1e-9, "victory: +5 x (25 / 50)");
        assertFalse(Wars.hasCasusBelli(state, a.id, d.id, "raid", DAY + 7), "the casus belli is spent");
        assertFalse(state.relation(a.id, d.id).modifiers.stream().anyMatch(m -> Wars.AT_WAR_REASON.equals(m.reason)));
        // Below the goal's minimum the attacker asks for humiliation; inside +-15 nobody wins.
        w.score = 18;
        assertEquals("humiliation", Wars.terms(C, w));
        w.score = 10;
        assertEquals(Wars.WHITE_PEACE, Wars.terms(C, w));
        w.score = -22;
        assertEquals("reparations", Wars.terms(C, w), "a defender 20 ahead asks for reparations");
    }

    @Test
    void whitePeaceNeedsSomeoneWhoWantsOut()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        w.score = 10;
        assertNull(Wars.talks(state, C, w, a, d, DAY + 7, S), "the attacker is ahead, fresh and willing");
        a.gov.warWeariness = 35;
        assertEquals(Wars.WHITE_PEACE, Wars.talks(state, C, w, a, d, DAY + 7, S).detail());
        assertNull(w.winner);
        // A war that reaches maxWarDays ends in a white peace.
        final War w2 = Wars.declare(state, C, faction(state, "x", 1, 5000), faction(state, "y", 1, 7000), null, "tribute", DAY, S, (k, x, y) -> true).war();
        final List<Wars.News> news = Wars.day(state, C, DAY + 120, S, new SplittableRandom(1), (k, x, y) -> true);
        assertTrue(news.stream().anyMatch(n -> n.kind() == Wars.Kind.PEACE && n.war() == w2));
        assertFalse(w2.running());
    }

    @Test
    void ultimatumWhenTheTargetIsFarWeaker()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation d = faction(state, "d", 1, 2000);
        d.treasury.put("currency", 50.0);
        final Relation r = state.relationOrCreate(a.id, d.id);
        r.base = -40;
        Wars.addGrievance(state, C, a.id, d.id, "broken_treaty", DAY);
        // P = 15 / 18 = 0.83: the target's own chance 0.17 is below 0.3, so it gives in.
        final double fifth = Math.round(com.aexm.colonynations.government.Treasury.funds(state, d, DAY) * 0.2 * 100) / 100.0;
        final Wars.News n = Wars.review(state, C, a, DAY, S, (k, x, y) -> true);
        assertNotNull(n);
        assertEquals(Wars.Kind.ULTIMATUM_ACCEPTED, n.kind());
        assertEquals("tribute", n.detail());
        assertEquals(fifth, a.treasury.get("currency"), 1e-9, "a fifth of the funds (treasury 50 and the capital's purse)");
        assertTrue(Wars.truce(state, a.id, d.id, DAY + 1));
        assertTrue(state.wars.isEmpty(), "no war was fought");
        // A rival that is not Unfriendly is left alone.
        final WorldState s2 = world();
        final Nation a2 = faction(s2, "a", 5, 0);
        final Nation d2 = faction(s2, "d", 1, 2000);
        s2.relationOrCreate(a2.id, d2.id).base = 0;
        Wars.addGrievance(s2, C, a2.id, d2.id, "broken_treaty", DAY);
        assertNull(Wars.review(s2, C, a2, DAY, S, (k, x, y) -> true));
    }

    @Test
    void warsSurviveSaveAndLoad()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 1, 2000);
        Wars.addGrievance(state, C, d.id, a.id, "insult", DAY);
        final War w = Wars.declare(state, C, a, d, null, "tribute", DAY, S, (k, x, y) -> true).war();
        w.occupied.add(d.capital);
        w.score = 12.5;
        state.relationOrCreate(a.id, "z").truceUntil = 300;
        a.gov.warWeariness = 7;
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        assertEquals(1, back.wars.size());
        assertEquals(12.5, back.wars.get(0).score, 1e-9);
        assertEquals(List.of(d.capital), back.wars.get(0).occupied);
        assertEquals("insult", back.grievances.get(0).casusBelli);
        assertEquals(300, back.relation(a.id, "z").truceUntil);
        assertEquals(7, back.nation(a.id).gov.warWeariness, 1e-9);
        assertTrue(Relations.opinion(back.relation(a.id, d.id), DAY) < 0);
    }
}
