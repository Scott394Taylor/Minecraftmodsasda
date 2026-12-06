package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 6 worked examples for AI-to-AI diplomacy (docs/15-phase-6.md, section "AI-to-AI diplomacy"). */
class AiDiplomacyTest
{
    private static final int CAP = 200;
    private static final AiDiplomacy.Settings QUIET = new AiDiplomacy.Settings(1.0, 3, false, CAP, m -> false);
    /** Each decision draws one number for "look for a treaty" (chance 0.5); seed 7 draws 0.39 and 0.02, so both look. */
    private static final long BOTH_LOOK = 7;

    private Content content;
    private WorldState state;
    private Nation x;
    private Nation y;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        state = new WorldState();
        x = nation("n1", 0);
        y = nation("n2", 3000);
        final Relation r = state.relationOrCreate(x.id, y.id);
        r.base = Relations.base(x, y, content);
    }

    private Nation nation(final String id, final int at)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.personalities = new java.util.ArrayList<>(List.of("peaceful", "mercantile"));
        final Settlement s = new Settlement();
        s.id = "s" + id;
        s.nation = id;
        s.x = at;
        s.population = 10;
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        return n;
    }

    private Relation rel()
    {
        return state.relation(x.id, y.id);
    }

    @Test
    void likeMindedNeighboursSignTheTreatyTheyValueMost()
    {
        // base = 10 (culture) + 3 (government) + 15 (peaceful and mercantile like each other) = 28, Cordial.
        assertEquals(28, rel().base, 1e-9);
        // Trade agreement: terms 8 x 1.6 + 1 x 1.76 = 14.56, relation 0.25 x 28 = 7, risk 4 x 0.5 = 2, threshold 5: U = 14.56.
        final ProposalEvaluator.Result ta = AiDiplomacy.value(state, content, x, y, content.treaties.get("trade_agreement"), null, 6, QUIET);
        assertEquals(14.56, ta.utility(), 1e-9);
        assertEquals(6, AiDiplomacy.interval(content, x, 3), "monarchy decides every 2 x 3 days");
        assertTrue(AiDiplomacy.day(state, content, 5, QUIET, new SplittableRandom(BOTH_LOOK), (k, a, b) -> true).isEmpty(), "nobody decides before day 6");
        final List<AiDiplomacy.News> news = AiDiplomacy.day(state, content, 6, QUIET, new SplittableRandom(BOTH_LOOK), (k, a, b) -> true);
        // n1 proposes the trade agreement; then n2 (now Friendly at opinion 40) proposes non-aggression, worth 17.16 to it.
        assertEquals(List.of(new AiDiplomacy.News(AiDiplomacy.Kind.SIGNED, "n1", "n2", "trade_agreement", null),
            new AiDiplomacy.News(AiDiplomacy.Kind.SIGNED, "n2", "n1", "non_aggression", null)), news);
        assertTrue(news.get(0).notable());
        assertEquals(2, Treaties.between(state, x.id, y.id, 6).size());
    }

    @Test
    void hostileNeighboursEmbargoUntilTheyCoolDown()
    {
        rel().base = -60;
        final List<AiDiplomacy.News> a = AiDiplomacy.day(state, content, 1, QUIET, new SplittableRandom(1), (k, p, q) -> true);
        assertEquals(AiDiplomacy.Kind.EMBARGO, a.get(0).kind());
        assertTrue(rel().embargo);
        rel().base = -20;
        final List<AiDiplomacy.News> b = AiDiplomacy.day(state, content, 2, QUIET, new SplittableRandom(1), (k, p, q) -> true);
        assertEquals(AiDiplomacy.Kind.EMBARGO_LIFTED, b.get(0).kind());
        assertFalse(rel().embargo);
    }

    @Test
    void theHostilityHookCanStopAnEmbargo()
    {
        rel().base = -60;
        AiDiplomacy.day(state, content, 1, QUIET, new SplittableRandom(1), (k, p, q) -> false);
        assertFalse(rel().embargo);
    }

    @Test
    void aTreatyIsDroppedWhenTheStandingFallsTwoTiersBelowIt()
    {
        final Treaty t = Treaties.sign(state, content, content.treaties.get("trade_agreement"), x.id, y.id, 0, CAP);
        rel().base = -30; // -30 + 12 = -18: Cold, two tiers below Cordial
        final List<AiDiplomacy.News> news = AiDiplomacy.day(state, content, 6, QUIET, new SplittableRandom(1), (k, p, q) -> true);
        assertEquals(AiDiplomacy.Kind.WITHDRAWN, news.get(0).kind());
        assertFalse(state.treaties.contains(t));
    }

    @Test
    void restlessRulersHaveMoreBadIncidents()
    {
        x.personalities = List.of("proud", "expansionist");
        y.personalities = List.of("proud", "isolationist");
        assertEquals(0.8, AiDiplomacy.badChance(x, y), 1e-9, "0.5 + 4 x 0.08 = 0.82, capped at 0.8");
        x.personalities = List.of("peaceful", "mercantile");
        y.personalities = List.of("scholarly", "pious");
        assertEquals(0.2, AiDiplomacy.badChance(x, y), 1e-9);
        x.personalities = List.of("proud", "peaceful");
        y.personalities = List.of("mercantile", "opportunistic");
        assertEquals(0.5, AiDiplomacy.badChance(x, y), 1e-9);
    }

    @Test
    void incidentsChangeOpinionAndFade()
    {
        final AiDiplomacy.Settings lively = new AiDiplomacy.Settings(1.0, 3, true, CAP, m -> false);
        final SplittableRandom rng = new SplittableRandom(5);
        int incidents = 0;
        for (long day = 1; day <= 800; day++)
        {
            final List<AiDiplomacy.News> news = new java.util.ArrayList<>();
            AiDiplomacy.incidents(state, day, lively, rng, news);
            incidents += news.size();
        }
        // One pair, 800 days, chance 1/40 a day: 20 on average (sd about 4.4).
        assertEquals(20, incidents, 12);
        Relations.prune(rel(), 800);
        for (final AiDiplomacy.Incident i : AiDiplomacy.BAD)
        {
            assertTrue(rel().modifiers.stream().filter(m -> m.reason.equals(AiDiplomacy.INCIDENT_REASON + i.id())).count() <= 2, "at most 2 of a kind");
        }
        assertTrue(rel().modifiers.stream().allMatch(m -> m.expiresDay > 800), "older ones have faded and gone");
    }

    @Test
    void tradePartnersMoveWhatOneSparesToTheOneInNeed()
    {
        Treaties.sign(state, content, content.treaties.get("trade_agreement"), x.id, y.id, 0, CAP);
        final Settlement sx = state.settlement(x.capital);
        final Settlement sy = state.settlement(y.capital);
        sx.setStock(Resource.FOOD, 100);
        sy.setStock(Resource.FOOD, 0);
        Market.refresh(sy, Resource.FOOD);
        assertTrue(sy.need(Resource.FOOD) > 0);
        final List<AiDiplomacy.News> news = AiDiplomacy.day(state, content, 7, QUIET, new SplittableRandom(1), (k, p, q) -> true);
        final AiDiplomacy.News trade = news.stream().filter(n -> n.kind() == AiDiplomacy.Kind.TRADE).findFirst().orElseThrow();
        assertEquals(96, sx.stock(Resource.FOOD), 1e-9, "4 units moved");
        assertEquals(4, sy.stock(Resource.FOOD), 1e-9);
        assertEquals("3.2", trade.detail(), "4 units x 16 bread x 0.05");
        assertEquals(Market.tradeOpinion(3.2), rel().modifiers.stream().filter(m -> m.reason.equals(Market.TRADE_REASON)).findFirst().orElseThrow().amount,
            1e-9);
    }
}
