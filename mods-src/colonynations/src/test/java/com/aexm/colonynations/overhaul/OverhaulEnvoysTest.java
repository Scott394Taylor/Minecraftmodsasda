package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.diplomacy.Denouncement;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.overhaul.order.MinorEnvoys;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 6 part 2 (docs/overhaul/design.md 9.2, 9.3 and 9.6): envoy tokens, the suzerain rule with design 9.3's
 * worked example, war and denouncement sending envoys home, the envoy opinion, the levy, and AI placement.
 */
class OverhaulEnvoysTest
{
    private static final String DIM = "minecraft:overworld";

    private static Content content()
    {
        return TestContent.get();
    }

    @BeforeEach
    void on()
    {
        MinorEnvoys.settings = MinorEnvoys.Settings.defaults();
    }

    @AfterEach
    void off()
    {
        MinorEnvoys.settings = MinorEnvoys.Settings.off();
    }

    private static Nation faction(final WorldState st, final String id, final NationKind kind, final int x, final double influence)
    {
        final Content c = content();
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = "northfolk";
        n.government = "monarchy";
        final CultureDef cd = c.cultures.get(n.culture);
        Governments.setUp(n, c, cd, "temperate", c.nameLists.get(cd.names), 5L, st.day, true);
        n.gov.influence = influence;
        final Settlement s = new Settlement();
        s.id = id + "_s";
        s.name = id;
        s.nation = id;
        s.dimension = DIM;
        s.x = x;
        s.z = 0;
        s.population = 12;
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.buildings.add(new BuildingRecord("residence", 2));
        n.settlements.add(s.id);
        n.capital = s.id;
        st.settlements.put(s.id, s);
        st.nations.put(id, n);
        return n;
    }

    private static MinorRecord minor(final WorldState st, final String id, final int x)
    {
        final Nation m = faction(st, id, NationKind.AI, x, 0);
        m.minor = true;
        final MinorRecord rec = new MinorRecord(m.id, m.capital, null, 0);
        rec.origin = MinorRecord.WORLD;
        st.overhaul.minors.put(m.id, rec);
        return rec;
    }

    private static void tokens(final WorldState st, final String faction, final int n)
    {
        st.overhaul.envoyTokens.put(faction, n);
    }

    @Test
    void theSuzerainNeedsTheMostEnvoysAndAtLeastThree()
    {
        // Design 9.3 worked example: Scott 4, X 4, Y 3, nobody suzerain yet: a tie at 4, no one; Scott's fifth makes him suzerain.
        final Map<String, Integer> counts = new TreeMap<>(Map.of("scott", 4, "x", 4, "y", 3));
        assertNull(MinorEnvoys.suzerain(counts, null));
        counts.put("scott", 5);
        assertEquals("scott", MinorEnvoys.suzerain(counts, null));
        // the current suzerain keeps it on a tie; a tie without it gives no one; fewer than 3 never
        counts.put("x", 5);
        assertEquals("scott", MinorEnvoys.suzerain(counts, "scott"));
        assertNull(MinorEnvoys.suzerain(counts, "y"));
        assertNull(MinorEnvoys.suzerain(new TreeMap<>(Map.of("a", 2)), null));
        assertEquals("a", MinorEnvoys.suzerain(new TreeMap<>(Map.of("a", 3, "b", 2)), null));
    }

    @Test
    void sendingAndTheWorkedExampleOnARecord()
    {
        final WorldState st = new WorldState();
        faction(st, "scott", NationKind.PLAYER, 0, 0);
        faction(st, "x", NationKind.AI, 800, 0);
        faction(st, "y", NationKind.AI, -800, 0);
        final MinorRecord rec = minor(st, "mine", 300);
        // Placed one by one, the first to reach 3 would be suzerain and keep it on ties; the worked example starts from
        // the counts 4, 4 and 3 with no suzerain.
        rec.envoys.put("scott", 4);
        rec.envoys.put("x", 4);
        rec.envoys.put("y", 3);
        tokens(st, "scott", 1);
        assertNull(rec.suzerain);
        assertEquals(MinorEnvoys.Verdict.NO_TOKEN, MinorEnvoys.send(st, "x", "mine", 1));
        assertEquals(MinorEnvoys.Verdict.OK, MinorEnvoys.send(st, "scott", "mine", 2));
        assertEquals("scott", rec.suzerain);
        assertEquals(2, rec.suzerainSince);
        assertEquals(0, MinorEnvoys.tokens(st, "scott"));
        assertEquals(5, MinorEnvoys.placed(st, "scott"));
        // the levy: 12 people -> 4 guards, 32 emeralds (a player's faction owes them as a due)
        assertEquals(4, MinorEnvoys.guards(st, rec));
        assertEquals(MinorEnvoys.Verdict.NOT_SUZERAIN, MinorEnvoys.levy(st, "x", "mine", 2));
        assertEquals(MinorEnvoys.Verdict.OK, MinorEnvoys.levy(st, "scott", "mine", 2));
        assertEquals(4, rec.levyGuards);
        assertEquals(MinorEnvoys.Verdict.LEVY_RUNNING, MinorEnvoys.levyCheck(st, "scott", "mine", 3));
        double owed = 0;
        for (final com.aexm.colonynations.economy.treasury.Due d : st.economy.dues)
        {
            if ("scott".equals(d.faction))
            {
                owed += d.amount;
            }
        }
        assertEquals(32, owed, 1e-9);
        // refusals
        assertEquals(MinorEnvoys.Verdict.NOT_MINOR, MinorEnvoys.check(st, "x", "y", 2));
        assertEquals(MinorEnvoys.Verdict.SELF, MinorEnvoys.check(st, "mine", "mine", 2));
        MinorEnvoys.settings = MinorEnvoys.Settings.off();
        assertEquals(MinorEnvoys.Verdict.OFF, MinorEnvoys.check(st, "x", "mine", 2));
    }

    @Test
    void aLevyFightsOnceAndWaitsThirtyDays()
    {
        final WorldState st = new WorldState();
        faction(st, "ai", NationKind.AI, 0, 0);
        final MinorRecord rec = minor(st, "town", 300);
        rec.envoys.put("ai", 3);
        rec.suzerain = "ai";
        MoneyLedger.credit(st, Account.faction("ai"), 100, Category.OTHER, 0, null);
        final double before = Treasury.funds(st, st.nation("ai"), 10);
        assertEquals(MinorEnvoys.Verdict.OK, MinorEnvoys.levy(st, "ai", "town", 10));
        assertEquals(32, before - Treasury.funds(st, st.nation("ai"), 10), 1e-6);
        final double strength = MinorEnvoys.levyStrength(st, content(), "ai", 12);
        assertTrue(strength > 0, "levied guards add strength");
        assertEquals(0, MinorEnvoys.levyStrength(st, content(), "other", 12));
        MinorEnvoys.levyUsed(st, "ai", 12);
        assertEquals(0, MinorEnvoys.levyStrength(st, content(), "ai", 12), "used in one engagement");
        assertEquals(MinorEnvoys.Verdict.COOLDOWN, MinorEnvoys.levyCheck(st, "ai", "town", 39));
        assertEquals(MinorEnvoys.Verdict.OK, MinorEnvoys.levyCheck(st, "ai", "town", 40));
        // a levy not used ends after 10 days
        MinorEnvoys.levy(st, "ai", "town", 40);
        assertTrue(MinorEnvoys.levyStrength(st, content(), "ai", 49) > 0);
        assertEquals(0, MinorEnvoys.levyStrength(st, content(), "ai", 50));
    }

    @Test
    void tokensComeFromInfluenceEveryTenDays()
    {
        final WorldState st = new WorldState();
        faction(st, "rich", NationKind.AI, 0, 100);
        faction(st, "mid", NationKind.PLAYER, 5000, 60);
        faction(st, "poor", NationKind.AI, -5000, 24);
        MinorEnvoys.settings = new MinorEnvoys.Settings(true, false, true);
        MinorEnvoys.day(st, content(), 20, 20);
        assertEquals(4, MinorEnvoys.tokens(st, "rich"));
        assertEquals(2, MinorEnvoys.tokens(st, "mid"));
        assertEquals(0, MinorEnvoys.tokens(st, "poor"));
        assertEquals(1, st.nation("rich").gov.influence > 0 ? 1 : 0, "Influence is not spent");
        MinorEnvoys.day(st, content(), 20, 20); // the same day again: nothing
        MinorEnvoys.day(st, content(), 25, 25); // not yet ten days
        assertEquals(4, MinorEnvoys.tokens(st, "rich"));
        MinorEnvoys.day(st, content(), 30, 30);
        assertEquals(8, MinorEnvoys.tokens(st, "rich"));
        MinorEnvoys.day(st, content(), 40, 40);
        assertEquals(MinorEnvoys.TOKEN_CAP, MinorEnvoys.tokens(st, "rich"), "at most 8 unplaced");
        assertEquals(6, MinorEnvoys.tokens(st, "mid"));
        assertEquals(0, MinorEnvoys.daysToGrant(st, 50) , "due on day 50");
        assertEquals(4, MinorEnvoys.daysToGrant(st, 46));
    }

    @Test
    void warOrADenouncementSendsTheEnvoysHomeAndTheOpinionGoes()
    {
        final WorldState st = new WorldState();
        faction(st, "a", NationKind.AI, 0, 0);
        faction(st, "b", NationKind.AI, 600, 0);
        final MinorRecord rec = minor(st, "town", 300);
        tokens(st, "a", 3);
        tokens(st, "b", 2);
        for (int i = 0; i < 3; i++)
        {
            MinorEnvoys.send(st, "a", "town", 1);
        }
        MinorEnvoys.send(st, "b", "town", 1);
        MinorEnvoys.send(st, "b", "town", 1);
        assertEquals("a", rec.suzerain);
        assertEquals(MinorEnvoys.OPINION, modifier(st.relation("a", "town")), 1e-9);
        assertEquals(MinorEnvoys.OPINION, modifier(st.relation("b", "town")), 1e-9);
        final War w = new War();
        w.id = "w1";
        w.attacker = "town";
        w.defender = "a";
        w.startDay = 3;
        st.wars.add(w);
        MinorEnvoys.settings = new MinorEnvoys.Settings(true, false, true);
        MinorEnvoys.day(st, content(), 3, 3);
        assertEquals(0, MinorEnvoys.envoys(rec, "a"));
        assertEquals(3, MinorEnvoys.tokens(st, "a"), "home as tokens");
        assertNull(rec.suzerain, "b has 2 only");
        assertEquals(0, modifier(st.relation("a", "town")), 1e-9);
        assertEquals(MinorEnvoys.Verdict.AT_WAR, MinorEnvoys.check(st, "a", "town", 3));
        st.overhaul.diplomacy.denouncements.put(Denouncements.key("town", "b"), new Denouncement("town", "b", 4, 40));
        MinorEnvoys.day(st, content(), 4, 4);
        assertEquals(0, MinorEnvoys.envoys(rec, "b"));
        assertEquals(2, MinorEnvoys.tokens(st, "b"));
        assertEquals(MinorEnvoys.Verdict.DENOUNCED, MinorEnvoys.check(st, "b", "town", 4));
        assertEquals(0, modifier(st.relation("b", "town")), 1e-9);
    }

    private static double modifier(final Relation r)
    {
        double v = 0;
        for (final OpinionModifier m : r == null ? List.<OpinionModifier>of() : r.modifiers)
        {
            if (MinorEnvoys.MODIFIER.equals(m.reason))
            {
                v += m.amount;
            }
        }
        return v;
    }

    @Test
    void anAiPlacesItsTokensNearItsPreyAndWinsTheSuzerainty()
    {
        final WorldState st = new WorldState();
        final Nation ai = faction(st, "ai", NationKind.AI, 0, 0);
        faction(st, "rival", NationKind.AI, 3000, 0);
        minor(st, "near_home", 900);      // closer to the AI's capital
        minor(st, "near_rival", 2600);    // beside the rival it preys on
        tokens(st, "ai", 3);
        // without a strategy: the nearer minor faction gets every token
        final WorldState plain = new WorldState();
        final Nation ai2 = faction(plain, "ai", NationKind.AI, 0, 0);
        faction(plain, "rival", NationKind.AI, 3000, 0);
        minor(plain, "near_home", 900);
        minor(plain, "near_rival", 2600);
        tokens(plain, "ai", 3);
        assertEquals(3, MinorEnvoys.aiPlace(plain, ai2, 1));
        assertEquals(3, MinorEnvoys.envoys(plain.overhaul.minors.get("near_home"), "ai"));
        assertEquals("ai", plain.overhaul.minors.get("near_home").suzerain);
        // Hegemonic toward the rival and a runaway Balance against it: weight 3, so e^(-2600/2000) x 3 = 0.82 beats
        // e^(-900/2000) = 0.64 at home.
        final StrategyRecord prey = new StrategyRecord();
        prey.observer = "ai";
        prey.target = "rival";
        prey.strategy = "hegemonic";
        st.strategies.put("ai|rival", prey);
        final StrategyRecord bal = new StrategyRecord();
        bal.observer = "ai";
        bal.target = "rival";
        bal.strategy = "balance";
        bal.runaway = 0.5;
        st.strategies.put("ai|rival|balance", bal);
        final double home = MinorEnvoys.aiScore(st, ai, st.overhaul.minors.get("near_home"));
        final double rival = MinorEnvoys.aiScore(st, ai, st.overhaul.minors.get("near_rival"));
        assertEquals(Math.exp(-900 / 2000.0), home, 1e-9);
        assertEquals(Math.exp(-2600 / 2000.0) * 3, rival, 1e-9);
        assertEquals(3, MinorEnvoys.aiPlace(st, ai, 1));
        assertEquals(3, MinorEnvoys.envoys(st.overhaul.minors.get("near_rival"), "ai"));
        assertEquals("ai", st.overhaul.minors.get("near_rival").suzerain);
        assertEquals(0, MinorEnvoys.tokens(st, "ai"));
    }

    @Test
    void theRecordsSurviveRepair()
    {
        final WorldState st = new WorldState();
        final MinorRecord rec = minor(st, "town", 0);
        rec.envoys.put("a", 0);
        rec.envoys.put("b", 2);
        rec.levyGuards = 3;
        rec.levyBy = null;
        st.overhaul.envoyTokens.put("x", 0);
        st.overhaul.repair();
        assertEquals(new ArrayList<>(List.of("b")), new ArrayList<>(rec.envoys.keySet()));
        assertEquals(0, rec.levyGuards);
        assertFalse(st.overhaul.envoyTokens.containsKey("x"));
    }
}
