package com.aexm.colonynations.project;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.trade.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 5 worked examples (docs/14-phase-5.md): proposing, counter-offers, funding, reneging, building, upkeep, benefits. */
class ProjectsTest
{
    private static final int CAP = 200;
    private static final int[] SITE = {1250, 0};

    private Content content;
    private WorldState state;
    private Nation player;
    private Nation ai;
    private Settlement town;
    private ProjectDef road;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        road = content.projects.get("trade_road");
        state = new WorldState();
        player = new Nation();
        player.id = "n1";
        player.kind = NationKind.PLAYER;
        player.name = "Hearthold";
        player.ownerUuid = "u1";
        ai = new Nation();
        ai.id = "n2";
        ai.name = "Aldford";
        ai.culture = "valeborn";
        ai.government = "polis";
        state.nations.put(player.id, player);
        state.nations.put(ai.id, ai);
        town = new Settlement();
        town.id = "s3";
        town.nation = ai.id;
        town.name = "Wickwick";
        town.population = 8;
        town.x = 2500;
        town.buildings.add(new BuildingRecord("townhall", 2));
        town.buildings.add(new BuildingRecord("residence", 6));
        town.buildings.add(new BuildingRecord("farmer", 8));
        town.buildings.add(new BuildingRecord("warehouse", 1));
        town.setStock(Resource.FOOD, 100);
        town.setStock(Resource.STONE, 200);
        town.setStock(Resource.WOOD, 100);
        for (final Resource r : Resource.values())
        {
            Market.refresh(town, r);
        }
        state.settlements.put(town.id, town);
        ai.capital = town.id;
        state.nextId = 10;
        state.relationOrCreate(player.id, ai.id);
    }

    /** A context with fixed answers (no treaties, nothing needed, plenty in stock unless told). */
    private static Projects.Context ctx(final double spare, final boolean treaty)
    {
        return ctx(spare, treaty, 0);
    }

    /** As above, with the value of a border project between neighbours (territory Phase 4). */
    private static Projects.Context ctx(final double spare, final boolean treaty, final double border)
    {
        return new Projects.Context()
        {
            @Override
            public double borderValue()
            {
                return border;
            }

            @Override
            public boolean hasTreaty(final String type)
            {
                return treaty;
            }

            @Override
            public double neediest()
            {
                return 0;
            }

            @Override
            public double spare(final Resource r)
            {
                return spare;
            }

            @Override
            public int open()
            {
                return 0;
            }

            @Override
            public boolean hasType(final String type)
            {
                return false;
            }

            @Override
            public boolean alliance()
            {
                return false;
            }
        };
    }

    @Test
    void aBorderProjectIsWorthMoreBetweenNeighbours()
    {
        // the cheap split of the test below: U = -1.5, refused; with 40 chunk edges of shared border the road is
        // worth 4 x 40/64 = 2.5 more (docs/territory/design.md section 10.3): U = 1.0, accepted
        assertTrue(road.border, "the trade road is a border project");
        final Projects.Evaluation neighbours = Projects.evaluate(ai, road, 40, 12, 50, false, content, 1.0, ctx(1000, false, 2.5));
        assertEquals(1.0, neighbours.utility(), 1e-9);
        assertEquals(9.5, neighbours.terms(), 1e-9, "7 + 2.5");
        assertTrue(neighbours.accepted());
        final ProjectDef notBorder = content.projects.values().stream().filter(d -> !d.border).findFirst().orElseThrow();
        assertEquals(Projects.evaluate(ai, notBorder, 50, 20, 50, false, content, 1.0, ctx(1000, false)).terms(),
            Projects.evaluate(ai, notBorder, 50, 20, 50, false, content, 1.0, ctx(1000, false, 2.5)).terms(), 1e-9,
            "only roads, bridges and border markets gain");
    }

    @Test
    void theAiWeighsTheProjectAndTheSplit()
    {
        // Council (threshold 8), no traits: terms 6 + 1 = 7; opinion 20, trust 50: relation 5; risk 3 x 0.5 = 1.5.
        final Projects.Evaluation fair = Projects.evaluate(ai, road, 50, 20, 50, false, content, 1.0, ctx(1000, false));
        assertTrue(fair.accepted());
        assertEquals(7, fair.terms(), 1e-9);
        assertEquals(5, fair.relation(), 1e-9);
        assertEquals(1.5, fair.risk(), 1e-9);
        assertEquals(0, fair.burden(), 1e-9);
        assertEquals(2.5, fair.utility(), 1e-9, "7 + 5 - 1.5 - 0 - 8");

        // Opinion 12: relation 3. At 40% for you they carry 60%: burden 20 x 0.1 = 2, U = -1.5, refused; 50% works.
        final Projects.Evaluation cheap = Projects.evaluate(ai, road, 40, 12, 50, false, content, 1.0, ctx(1000, false));
        assertFalse(cheap.accepted());
        assertEquals(-1.5, cheap.utility(), 1e-9);
        assertEquals("colonynations.reason.better_terms", cheap.reason(), "the split is the worst part");
        assertEquals(50, cheap.counterShare(), "-1.5 + 20 x 0.1 = 0.5");
        assertTrue(Projects.evaluate(ai, road, 70, 12, 50, false, content, 1.0, ctx(1000, false)).utility() > fair.utility() - 2,
            "paying more makes it easier");

        assertEquals("colonynations.reason.standing", Projects.evaluate(ai, road, 50, 5, 50, false, content, 1.0, ctx(1000, false)).reason(),
            "a trade road needs Cordial");
        assertEquals(Projects.CANNOT_AFFORD, Projects.evaluate(ai, road, 50, 20, 50, false, content, 1.0, ctx(29, false)).reason(),
            "they owe 60 stone and must have half of it spare");
        assertEquals("colonynations.reason.prerequisite",
            Projects.evaluate(ai, content.projects.get("academy"), 50, 60, 70, false, content, 1.0, ctx(1000, false)).reason());
        assertEquals("colonynations.reason.embargo", Projects.evaluate(ai, road, 50, 20, 50, true, content, 1.0, ctx(1000, false)).reason());
    }

    @Test
    void goodsCountByValue()
    {
        assertEquals(60, Projects.unitsOf(content.tradeGoods.get("cobblestone"), 960), 1e-9, "16 cobblestone = 1 unit of stone");
        assertEquals(5, Projects.unitsOf(content.tradeGoods.get("bricks"), 16), 1e-9, "bricks are worth 5x cobblestone");
        assertEquals(0.3, Projects.unitsOf(content.tradeGoods.get("oak_planks"), 16), 1e-9, "planks 0.03 against a log's 0.10");
        assertEquals(192, Projects.itemsFor(content.tradeGoods.get("bricks"), 60));
        assertEquals(320, Projects.itemsFor(content.tradeGoods.get("oak_log"), 20));
    }

    @Test
    void aTradeRoadIsFundedBuiltAndKeptUp()
    {
        final JointProject p = Projects.agree(state, road, player.id, ai.id, town.id, 7, "minecraft:overworld", "u1", "Scott", 50, SITE, 0, CAP);
        assertEquals(JointProject.Stage.FUNDING, p.stage);
        assertEquals(28, p.fundingDeadlineDay);
        assertEquals(60, Projects.remaining(road, p, player.id, "stone", false), 1e-9);

        // Day 1: they pay their 60 stone and 20 wood from the town's spare stock.
        List<Projects.Change> ch = Projects.onNewDay(state, content, 1, x -> false, CAP);
        assertTrue(ch.isEmpty());
        assertEquals(1, Funding.funded(road, p, ai.id, false), 1e-9);
        assertEquals(140, town.stock(Resource.STONE), 1e-9);
        assertEquals(80, town.stock(Resource.WOOD), 1e-9);

        // You deliver 960 cobblestone and 320 logs.
        Projects.credit(p, player.id, "stone", Projects.unitsOf(content.tradeGoods.get("cobblestone"), 960));
        Projects.credit(p, player.id, "wood", Projects.unitsOf(content.tradeGoods.get("oak_log"), 320));
        ch = Projects.onNewDay(state, content, 5, x -> false, CAP);
        assertEquals(List.of(new Projects.Change(p, Projects.Event.FUNDED)), ch);
        assertEquals(JointProject.Stage.BUILDING, p.stage);

        Projects.onNewDay(state, content, 11, x -> false, CAP);
        assertEquals(0.5, p.buildProgress, 1e-9, "6 of 12 days");
        final Relation r = state.relation(player.id, ai.id);
        final double trust = r.trust;
        ch = Projects.onNewDay(state, content, 17, x -> false, CAP);
        assertEquals(Projects.Event.COMPLETED, ch.get(0).event());
        assertEquals(trust + 5 * (1 - trust / 100), r.trust, 1e-9, "a kept agreement");

        // The road: 2500 blocks take 2 days instead of 3; risk 0.05 becomes 0.01.
        final Caravans.Route route = Projects.route(state, content, player.id, ai.id);
        assertEquals(new Caravans.Route(1.5, 0.25, 1), route);
        assertEquals(2, Caravans.days(2500, 1000, route));
        assertEquals(3, Caravans.days(2500, 1000, Caravans.Route.PLAIN));
        assertEquals(0.01, Caravans.risk(2500, 0.02, route, false), 1e-9);
        Projects.syncModifiers(state, content, 17);
        assertTrue(r.modifiers.stream().anyMatch(m -> m.reason.equals("colonynations.modifier.shared_road") && m.amount == 10));

        // Upkeep every 7 days: you owe 2 stone a week. A missed week pauses the road.
        assertEquals(2, Projects.upkeepShare(road, p, player.id).get("stone"), 1e-9);
        ch = Projects.onNewDay(state, content, 24, x -> false, CAP);
        assertEquals(Projects.Event.UPKEEP_DUE, ch.get(0).event());
        assertEquals(Projects.Upkeep.PLAYER_MISSED, Projects.settleUpkeep(state, content, p, false, 24, CAP));
        assertEquals(0.75, p.condition, 1e-9);
        Projects.syncModifiers(state, content, 24);
        assertEquals(Caravans.Route.PLAIN, Projects.route(state, content, player.id, ai.id), "paused while decaying");
        assertTrue(r.modifiers.stream().noneMatch(m -> m.reason.equals("colonynations.modifier.shared_road")));
        assertTrue(r.modifiers.stream().anyMatch(m -> m.reason.equals(Projects.NEGLECT_REASON)));
        assertEquals(Projects.Upkeep.PAID, Projects.settleUpkeep(state, content, p, true, 31, CAP));
        assertEquals(JointProject.Stage.COMPLETE, p.stage);
        assertEquals(1.0, p.condition, 1e-9);
        for (int i = 0; i < 3; i++)
        {
            Projects.settleUpkeep(state, content, p, false, 38 + 7 * i, CAP);
        }
        assertEquals(0.25, p.condition, 1e-9);
        assertEquals(Projects.Upkeep.ABANDONED, Projects.settleUpkeep(state, content, p, false, 59, CAP));
        assertTrue(state.projects.isEmpty());
        final List<String> keys = Ledger.read(state, player.id, ai.id, 100).stream().map((LedgerEntry e) -> e.key).toList();
        assertTrue(keys.containsAll(List.of("colonynations.ledger.project_agreed", "colonynations.ledger.project_funded",
            "colonynations.ledger.project_complete", "colonynations.ledger.project_upkeep_missed_player", "colonynations.ledger.project_abandoned")),
            keys.toString());
    }

    @Test
    void renegingCostsTrust()
    {
        final JointProject p = Projects.agree(state, road, player.id, ai.id, town.id, 7, "minecraft:overworld", "u1", "Scott", 50, SITE, 0, CAP);
        Projects.credit(p, player.id, "stone", 30);
        assertTrue(Projects.onNewDay(state, content, 28, x -> true, CAP).isEmpty(), "a delivery still on the road holds the deadline");
        final Relation r = state.relation(player.id, ai.id);
        assertEquals(List.of(new Projects.Change(p, Projects.Event.RENEGED_PLAYER)), Projects.onNewDay(state, content, 29, x -> false, CAP));
        assertTrue(state.projects.isEmpty());
        assertEquals(35, r.trust, 1e-9, "50 - 15");
        assertEquals(-20, Relations.opinion(r, 29) - r.base, 1e-9);
        assertEquals(-10, Relations.opinion(r, 59) - r.base, 1e-9, "fading over 60 days");
        assertEquals(1, player.treatiesBroken);

        // They renege when their towns run dry: your goods come back (the caller returns p.delivered).
        town.setStock(Resource.STONE, 0);
        town.setStock(Resource.WOOD, 0);
        final JointProject q = Projects.agree(state, road, player.id, ai.id, town.id, 7, "minecraft:overworld", "u1", "Scott", 50, SITE, 30, CAP);
        Projects.credit(q, player.id, "stone", 60);
        Projects.credit(q, player.id, "wood", 20);
        q.delivered.put("minecraft:cobblestone", 960);
        assertEquals(Projects.Event.RENEGED_AI, Projects.onNewDay(state, content, 58, x -> false, CAP).get(0).event());
        assertEquals(1, ai.treatiesBroken);
        assertEquals(35, r.trust, 1e-9, "no cost to you");

        // Leaving a finished project: opinion -10 fading over 30 days.
        town.setStock(Resource.STONE, 200);
        final JointProject done = Projects.agree(state, road, player.id, ai.id, town.id, 7, "minecraft:overworld", "u1", "Scott", 50, SITE, 60, CAP);
        done.stage = JointProject.Stage.COMPLETE;
        Projects.leave(state, done, 60, CAP);
        assertTrue(r.modifiers.stream().anyMatch(m -> m.reason.equals(Projects.LEAVE_REASON) && m.amount == -10));
        assertEquals(35, r.trust, 1e-9);
    }

    @Test
    void counterOffersAndLimits()
    {
        final JointProject p = Projects.counter(state, road, player.id, ai.id, town.id, 7, "minecraft:overworld", "u1", "Scott", 60, SITE, 0, CAP);
        assertEquals(JointProject.Stage.NEGOTIATING, p.stage);
        assertEquals(10, p.offerUntilDay);
        Projects.acceptOffer(state, road, p, 3, CAP);
        assertEquals(JointProject.Stage.FUNDING, p.stage);
        assertEquals(0.6, p.shareA, 1e-9);
        assertEquals(31, p.fundingDeadlineDay);
        assertEquals(72, Projects.remaining(road, p, player.id, "stone", false), 1e-9, "60% of 120");

        final JointProject q = Projects.counter(state, content.projects.get("monument"), player.id, ai.id, town.id, 7, "minecraft:overworld", "u1",
            "Scott", 70, SITE, 4, CAP);
        assertEquals(List.of(new Projects.Change(q, Projects.Event.OFFER_EXPIRED)),
            Projects.onNewDay(state, content, 14, x -> false, CAP).stream().filter(c -> c.project() == q).toList());
        assertNull(Projects.find(state, q.id));

        final Projects.Context real = Projects.context(state, content, player, ai, 14);
        assertEquals(1, real.open());
        assertTrue(real.hasType("trade_road"));
        assertEquals(146.05, real.spare(Resource.STONE), 1e-6, "200 - their 48 for the road - a week of 0.85 a day (17 levels x 0.05)");

        // Allies pay 80%.
        Treaties.sign(state, content, content.treaties.get("non_aggression"), player.id, ai.id, 0, CAP);
        Treaties.sign(state, content, content.treaties.get("alliance"), player.id, ai.id, 0, CAP);
        assertEquals(57.6, Projects.remaining(road, p, player.id, "stone", true), 1e-9);
    }

    @Test
    void otherBenefits()
    {
        // Market fair: completed on day 10, fair days 10-12, 24-26, ... at 0.9.
        final JointProject fair = Projects.agree(state, content.projects.get("market_fair"), player.id, ai.id, town.id, 7, "minecraft:overworld", "u1",
            "Scott", 50, SITE, 0, CAP);
        fair.stage = JointProject.Stage.COMPLETE;
        fair.completeDay = 10;
        assertEquals(0.9, Projects.fair(state, content, player.id, ai.id, 12), 1e-9);
        assertEquals(1.0, Projects.fair(state, content, player.id, ai.id, 13), 1e-9);
        assertEquals(11, Projects.nextFair(state, content, player.id, ai.id, 13));
        assertEquals(0.9, Projects.fair(state, content, player.id, ai.id, 24), 1e-9);
        assertEquals(5, Projects.townBonus(state, content, town.id, "morale"), 1e-9);
        final Market.Quote normal = Market.quoteBuy(content.tradeGoods.get("bread"), "bread", town,
            new Market.Terms(com.aexm.colonynations.diplomacy.Standing.CORDIAL, false, false, false), 4, 24);
        final Market.Quote atFair = Market.quoteBuy(content.tradeGoods.get("bread"), "bread", town,
            new Market.Terms(com.aexm.colonynations.diplomacy.Standing.CORDIAL, false, false, false).withFair(0.9), 4, 24);
        assertEquals(normal.unitPrice() * 0.9, atFair.unitPrice(), 0.006);

        // Monument: prestige 5 toward every nation you know; academy: research x1.15; watchtowers warn of raids.
        final JointProject mon = Projects.agree(state, content.projects.get("monument"), player.id, ai.id, town.id, 7, "minecraft:overworld", "u1",
            "Scott", 50, SITE, 0, CAP);
        mon.stage = JointProject.Stage.COMPLETE;
        assertEquals(5, Projects.prestige(state, content, player.id), 1e-9);
        Projects.syncModifiers(state, content, 20);
        assertTrue(state.relation(player.id, ai.id).modifiers.stream().anyMatch(m -> m.reason.equals(Projects.PRESTIGE_REASON) && m.amount == 5));
        assertEquals(1.0, Projects.research(state, content, player.id), 1e-9);
        assertFalse(Projects.raidWarning(state, content, player.id, 7));

        // Shared granary: holds the food paid in (up to 200); the town draws on it below a week of food.
        final JointProject granary = Projects.agree(state, content.projects.get("shared_granary"), player.id, ai.id, town.id, 7, "minecraft:overworld",
            "u1", "Scott", 50, SITE, 0, CAP);
        granary.stage = JointProject.Stage.BUILDING;
        granary.buildStartDay = 0;
        Projects.credit(granary, player.id, "food", 75);
        Projects.credit(granary, ai.id, "food", 75);
        Projects.onNewDay(state, content, 8, x -> false, CAP);
        assertEquals(JointProject.Stage.COMPLETE, granary.stage);
        assertEquals(150, granary.reserve, 1e-9);
        town.setStock(Resource.FOOD, 20);
        Projects.onNewDay(state, content, 9, x -> false, CAP);
        assertEquals(56, town.stock(Resource.FOOD), 1e-9, "topped up to a week of food");
        assertEquals(114, granary.reserve, 1e-9);
        assertEquals(16, Projects.draw(granary, 16), 1e-9);
        assertEquals(98, granary.reserve, 1e-9);
    }

    @Test
    void projectsAreSaved()
    {
        final JointProject p = Projects.agree(state, road, player.id, ai.id, town.id, 7, "minecraft:overworld", "u1", "Scott", 60, SITE, 2, CAP);
        Projects.credit(p, player.id, "stone", 12.5);
        p.delivered.put("minecraft:cobblestone", 200);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        final JointProject b = back.projects.get(0);
        assertEquals(JointProject.Stage.FUNDING, b.stage);
        assertEquals(0.6, b.shareA, 1e-9);
        assertEquals(12.5, Projects.paid(b, player.id, "stone"), 1e-9);
        assertEquals(200, b.delivered.get("minecraft:cobblestone"));
        assertEquals(SITE[0], b.siteX);
        final WorldState old = WorldStateJson.read("{\"schema\":1,\"day\":3}", w -> { });
        assertNotNull(old.projects);
    }
}
