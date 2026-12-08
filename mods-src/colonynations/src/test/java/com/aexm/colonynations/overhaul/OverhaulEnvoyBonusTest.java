package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.order.MinorEnvoys;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 6 part 3 (docs/overhaul/design.md 9.7): what envoys with a minor faction give: 5 % lower prices at one
 * envoy, culture and the small bonus at 3, the large bonus at 6 or as suzerain, the suzerain's resource at the town's own
 * price, and that switching envoys off takes it all away.
 */
class OverhaulEnvoyBonusTest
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

    private static Settlement town(final WorldState st, final Nation n, final String id, final int x)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = x;
        s.z = 0;
        s.population = 12;
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.buildings.add(new BuildingRecord("residence", 2));
        n.settlements.add(s.id);
        st.settlements.put(s.id, s);
        return s;
    }

    private static Nation faction(final WorldState st, final String id, final String government, final int x)
    {
        final Content c = content();
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = "northfolk";
        n.government = government;
        final CultureDef cd = c.cultures.get(n.culture);
        Governments.setUp(n, c, cd, "temperate", c.nameLists.get(cd.names), 5L, st.day, true);
        n.capital = town(st, n, id + "_s", x).id;
        st.nations.put(id, n);
        return n;
    }

    /** A minor faction of {@code template}'s government (data minor_factions/) at x. */
    private static MinorRecord minor(final WorldState st, final String id, final String template, final int x)
    {
        final Nation m = faction(st, id, template, x);
        m.minor = true;
        final MinorRecord rec = new MinorRecord(m.id, m.capital, null, 0);
        rec.origin = MinorRecord.WORLD;
        st.overhaul.minors.put(m.id, rec);
        return rec;
    }

    private static void place(final WorldState st, final MinorRecord rec, final String faction, final int envoys)
    {
        rec.envoys.put(faction, envoys);
        rec.suzerain = MinorEnvoys.suzerain(rec.envoys, rec.suzerain);
    }

    @Test
    void bonusesComeAtOneThreeAndSix()
    {
        final WorldState st = new WorldState();
        faction(st, "p", "monarchy", 0);
        faction(st, "q", "monarchy", 3000);
        final MinorRecord rec = minor(st, "m", "merchant_republic", 500);
        // none without an envoy
        assertEquals(1.0, MinorEnvoys.tradeFactor(st, content(), "p", "m"), 1e-9);
        assertTrue(MinorEnvoys.bonuses(st, content(), rec, "p").isEmpty());
        // 1 envoy: 5 % lower prices, no template bonus
        place(st, rec, "p", 1);
        assertEquals(0.95, MinorEnvoys.tradeFactor(st, content(), "p", "m"), 1e-9);
        assertTrue(MinorEnvoys.bonuses(st, content(), rec, "p").isEmpty());
        // 2 envoys for q and 3 for p: p is suzerain, so the small (8 emeralds) and the large (10 % prices) bonuses
        place(st, rec, "q", 2);
        place(st, rec, "p", 3);
        assertEquals("p", rec.suzerain);
        assertEquals(2, MinorEnvoys.bonuses(st, content(), rec, "p").size());
        assertEquals(0.95 * 0.9, MinorEnvoys.tradeFactor(st, content(), "p", "m"), 0.006);
        assertEquals("goods", MinorEnvoys.ownResource(st, content(), "p", "m"));
        assertNull(MinorEnvoys.ownResource(st, content(), "q", "m"));
        // q with 6 envoys takes the suzerainty and the large bonus; p keeps the small one only
        place(st, rec, "q", 6);
        assertEquals("q", rec.suzerain);
        assertEquals(1, MinorEnvoys.bonuses(st, content(), rec, "p").size());
        assertEquals("emeralds", MinorEnvoys.bonuses(st, content(), rec, "p").get(0).kind);
        assertEquals(0.95, MinorEnvoys.tradeFactor(st, content(), "p", "m"), 1e-9);
    }

    @Test
    void statBonusesMoveTheTargetsAndEmeraldsArePaidOnTheGrantDay()
    {
        final WorldState st = new WorldState();
        final Nation p = faction(st, "p", "monarchy", 0);
        final MinorRecord holy = minor(st, "h", "holy_lordship", 400);
        final MinorRecord mine = minor(st, "mm", "mining_free_town", -400);
        final double stability = GovStats.target(content(), p, "stability", 50);
        final double legitimacy = GovStats.target(content(), p, "legitimacy", 50);
        place(st, holy, "p", 3); // suzerain: stability +2 (small) and legitimacy +3 (large)
        place(st, mine, "p", 3); // suzerain: 5 emeralds every 10 days (small) and +10 % war strength (large)
        final double factor = Wars.factor(content(), p);
        final double funds = p.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
        MinorEnvoys.day(st, content(), 0, 0); // the first day is a grant day
        final Map<String, Double> e = p.gov.envoys;
        assertEquals(2, e.get(MinorEnvoys.STABILITY), 1e-9);
        assertEquals(3, e.get(MinorEnvoys.LEGITIMACY), 1e-9);
        assertEquals(5, e.get(MinorEnvoys.EMERALDS), 1e-9);
        assertEquals(0.1, e.get(MinorEnvoys.STRENGTH), 1e-9);
        assertEquals(Math.min(100, stability + 2), GovStats.target(content(), p, "stability", 50), 1e-6);
        assertEquals(Math.min(100, legitimacy + 3), GovStats.target(content(), p, "legitimacy", 50), 1e-6);
        assertEquals(factor * 1.1, Wars.factor(content(), p), 1e-9);
        assertEquals(funds + 5, p.treasury.getOrDefault(Treasury.CURRENCY, 0.0), 1e-6);
        // not a grant day: nothing more paid; the tenth day pays again
        MinorEnvoys.day(st, content(), 1, 1);
        assertEquals(funds + 5, p.treasury.getOrDefault(Treasury.CURRENCY, 0.0), 1e-6);
        MinorEnvoys.day(st, content(), 10, 10);
        assertEquals(funds + 10, p.treasury.getOrDefault(Treasury.CURRENCY, 0.0), 1e-6);
        // a minor faction gets nothing from envoys
        assertTrue(st.nation("h").gov.envoys.isEmpty());
    }

    @Test
    void cultureGoesToTheNearestSettlementAndDefenseToTheDefender()
    {
        final WorldState st = new WorldState();
        final Nation p = faction(st, "p", "monarchy", 0);
        final Settlement near = town(st, p, "p_near", 900);
        final MinorRecord clan = minor(st, "c", "clan_chiefdom", 1000);
        place(st, clan, "p", 2);
        MinorEnvoys.day(st, content(), 0, 0);
        assertEquals(0, MinorEnvoys.culture(st, near.id), 1e-9);
        assertEquals(0, MinorEnvoys.defense(p), 1e-9);
        place(st, clan, "p", 3);
        MinorEnvoys.day(st, content(), 1, 1);
        assertEquals(MinorEnvoys.CULTURE, MinorEnvoys.culture(st, near.id), 1e-9);
        assertEquals(0, MinorEnvoys.culture(st, p.capital), 1e-9);
        assertEquals(0.05, MinorEnvoys.defense(p), 1e-9);
    }

    @Test
    void theSuzerainBuysTheResourceAtTheTownsOwnPrice()
    {
        TradeGoodDef good = null;
        String goodId = null;
        for (final Map.Entry<String, TradeGoodDef> e : content().tradeGoods.entrySet())
        {
            if ("goods".equals(e.getValue().resource))
            {
                good = e.getValue();
                goodId = e.getKey();
                break;
            }
        }
        assertNotNull(good);
        final WorldState st = new WorldState();
        final Nation m = faction(st, "m", "merchant_republic", 0);
        final Settlement s = st.settlement(m.capital);
        final Market.Terms cold = new Market.Terms(Standing.COLD, false, false, false);
        final Market.Quote plain = Market.quoteBuy(good, goodId, s, cold, 1, 0);
        final Market.Quote own = Market.quoteBuy(good, goodId, s, cold.withOwn("goods"), 1, 0);
        final Market.Quote other = Market.quoteBuy(good, goodId, s, cold.withOwn("ore"), 1, 0);
        // Cold is x 1.25; the town's own price leaves that out
        assertEquals(plain.unitPrice() / 1.25, own.unitPrice(), 0.011);
        assertEquals(plain.unitPrice(), other.unitPrice(), 1e-9);
        // at Allied (x 0.90) the relation price is already lower and stays
        final Market.Terms allied = new Market.Terms(Standing.ALLIED, false, false, false);
        assertEquals(Market.quoteBuy(good, goodId, s, allied, 1, 0).unitPrice(),
            Market.quoteBuy(good, goodId, s, allied.withOwn("goods"), 1, 0).unitPrice(), 1e-9);
    }

    @Test
    void switchingEnvoysOffTakesTheBonusesAway()
    {
        final WorldState st = new WorldState();
        final Nation p = faction(st, "p", "monarchy", 0);
        final MinorRecord holy = minor(st, "h", "holy_lordship", 400);
        place(st, holy, "p", 6);
        MinorEnvoys.day(st, content(), 0, 0);
        assertTrue(!p.gov.envoys.isEmpty());
        assertTrue(!st.overhaul.envoyCulture.isEmpty());
        MinorEnvoys.settings = MinorEnvoys.Settings.off();
        MinorEnvoys.day(st, content(), 1, 1);
        assertTrue(p.gov.envoys.isEmpty());
        assertTrue(st.overhaul.envoyCulture.isEmpty());
        assertEquals(1.0, MinorEnvoys.tradeFactor(st, content(), "p", "h"), 1e-9);
        assertNull(MinorEnvoys.ownResource(st, content(), "p", "h"));
        assertEquals(6, holy.envoys.get("p")); // the envoys stay
    }
}
