package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.ProjectService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.TradeService;
import com.aexm.colonynations.core.WarehouseStore;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Funding;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Phase 5 in-game test (docs/14-phase-5.md, "Tests"): a joint trade road between a player colony with a real
 * MineColonies warehouse and an AI town about 2600 blocks away. Set up like the Phase 4 test (a founded village
 * handed to a {@link QuietPlayer}); then, in one server tick, with days passed one at a time:
 * <ol>
 *   <li><b>Proposal</b>: the nation page links the project composer; the proposal travels by envoy, and the AI's
 *       answer follows the rules (agreed, or a counter-offer the player accepts on the project page).</li>
 *   <li><b>Funding</b>: "Send all you owe" takes goods by value from the warehouse onto FUND caravans; they reach the
 *       site after the computed days; the AI pays its share from its town's spare stock.</li>
 *   <li><b>Building</b>: fully funded, it is built in buildDays; completion is a kept agreement (trust up, the
 *       Shared road opinion modifier, ledger).</li>
 *   <li><b>Benefit</b>: caravans between the two nations take the road's days and risk.</li>
 *   <li><b>Upkeep</b>: a week later the player's part leaves the warehouse; a missed week wears it down and pauses
 *       the road; a paid week restores it.</li>
 *   <li><b>Reneging</b>: a second project the player never funds ends at its deadline with trust -15 and opinion -20.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] project} in the log tell what happened. Not covered: the client
 * window, and the research and raid benefits (need researchers and raids).
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProjectGameTests
{
    private static final int HX = 13000;
    private static final int HZ = 13000;
    private static final int MX = 15600;
    private static final int MZ = 13000;

    private ProjectGameTests()
    {
    }

    private enum Stage
    {
        FOUND_HOME,
        WAIT_HOME,
        RUN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND_HOME;
        long stageStart;
        String failure;
        Settlement homeTown;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] project: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            release();
            NationsGameTests.undrive(this);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            try
            {
                step();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] project step {} threw", stage, e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND_HOME -> {
                    final GameRules rules = level.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
                    forceLoad(HX, HZ, 9);
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, HX, HZ);
                    homeTown = Founding.found(svc.state(), content, new SitePlanner.Site(HX >> 10, HZ >> 10, HX, HZ, 53L),
                        level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, HX, y, HZ), NationsConfig.foundingSettings());
                    check(homeTown != null, "no culture fits the test biome");
                    Founding.applyTemplate(homeTown, content, SettlementTier.VILLAGE);
                    check(homeTown.count("warehouse") > 0, "the village template has no warehouse");
                    // The style is rotated per settlement id. In CI a village in "Minecolonies Original" got 9 of 11
                    // buildings and no warehouse, so use the style the Phase 4 test founds with all 11 (Caledonia).
                    homeTown.stylePack = "Caledonia";
                    svc.markDirty();
                    final String r = svc.materializer().forceStart(svc, homeTown, svc.ticks());
                    note("home village = " + homeTown.name + " (" + homeTown.id + "), forceStart: " + r);
                    check("started".equals(r), "founding did not start: " + r);
                    stage = Stage.WAIT_HOME;
                    stageStart = level.getGameTime();
                }
                case WAIT_HOME -> {
                    if (homeTown.state != SettlementState.REAL)
                    {
                        check(level.getGameTime() - stageStart <= 20000, "home village not founded after 20000 ticks, state " + homeTown.state
                            + ", blocked " + homeTown.blockedReason);
                        return;
                    }
                    final List<String> missing = homeTown.buildings.stream().filter(b -> !b.placed).map(b -> b.type).toList();
                    note("home village founded in style " + homeTown.stylePack + "; not placed: " + missing);
                    check(!missing.contains("warehouse"), "the warehouse was not placed (style " + homeTown.stylePack + ")");
                    stage = Stage.RUN;
                }
                case RUN -> {
                    projects(svc);
                    stage = Stage.DONE;
                    release();
                    NationsGameTests.undrive(this);
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        // ------------------------------------------------------------------------------------------------ the scenario

        private void projects(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final DiplomacyService dip = svc.diplomacy();
            final TradeService trade = svc.trade();
            final ProjectService projects = svc.projects();
            final ResourceLocation dim = level.dimension().location();
            final int cap = NationsConfig.LEDGER_SIZE.get();
            final int bpd = NationsConfig.CARAVAN_BLOCKS_PER_DAY.get();

            // The founded village becomes a player colony (as in the Phase 4 test).
            final IColony home = RealColonies.colony(homeTown);
            check(home != null, "the village has no colony");
            final ServerPlayer player = QuietPlayer.create(level, "CNBuilder");
            final String uuid = player.getStringUUID();
            home.getPermissions().setOwner(player);
            final Nation oldNation = state.nation(homeTown.nation);
            state.settlements.remove(homeTown.id);
            if (oldNation != null)
            {
                oldNation.settlements.remove(homeTown.id);
                if (oldNation.settlements.isEmpty())
                {
                    state.nations.remove(oldNation.id);
                }
            }
            NationsViewPayload view = dip.view(player, home.getID(), dim, "open");
            check(view != null && Diplomacy.nationsOf(state, uuid).size() == 1, "the handed-over village did not become a player nation");
            final Nation self = Diplomacy.nationsOf(state, uuid).get(0);
            final WarehouseStore store = trade.warehouse(home);
            check(store != null, "the village's warehouse was not found");
            final Settlement homeRecord = PlayerNations.find(state, dim.toString(), home.getID());
            check(homeRecord != null, "no settlement record for the player colony");

            // The partner: an abstract village about 2600 blocks east with plenty to spare.
            final int my = TerrainProbe.baseHeight(level, MX, MZ);
            final Settlement town = Founding.found(state, content, new SitePlanner.Site(MX >> 10, MZ >> 10, MX, MZ, 91L), dim.toString(), my,
                TerrainProbe.biomeTags(level, MX, my, MZ), NationsConfig.foundingSettings());
            check(town != null, "no culture fits the partner's biome");
            Founding.applyTemplate(town, content, SettlementTier.VILLAGE);
            town.setStock(Resource.STONE, 400);
            town.setStock(Resource.WOOD, 300);
            town.setStock(Resource.FOOD, 300);
            town.setStock(Resource.GOODS, 150);
            town.setStock(Resource.LUXURY, 60);
            town.setStock(Resource.ORE, 60);
            for (final Resource r : Resource.values())
            {
                Market.refresh(town, r);
            }
            town.purse = 300;
            town.purseDay = state.day;
            final Nation ai = state.nation(town.nation);
            dip.meetPlayer(player, uuid, ai, Diplomacy.MET);
            dip.adminSet(player, self, ai, 40.0, 60.0);
            final Relation rel = state.relation(self.id, ai.id);
            check(rel != null, "no relation after meeting");

            final ProjectDef road = content.projects.get("trade_road");
            check(road != null, "no trade_road project in the data");
            final Caravans.Route roadRoute = new Caravans.Route(Projects.number(Projects.benefit(road, "caravan_speed"), "multiplier", 1),
                Projects.number(Projects.benefit(road, "caravan_risk"), "multiplier", 1), 1);
            final double distance = DiplomacyService.distance(homeRecord, town);
            final int plainDays = Caravans.days(distance, bpd);
            final int roadDays = Caravans.days(distance, bpd, roadRoute);
            check(roadDays < plainDays, "at " + Math.round(distance) + " blocks the road saves no day (" + plainDays + " vs " + roadDays + ")");
            note("route: " + Math.round(distance) + " blocks, " + plainDays + " days now, " + roadDays + " days with a trade road (speed x"
                + roadRoute.speed() + ", risk x" + roadRoute.risk() + ")");

            // 1. The proposal: composer, envoy, answer.
            view = dip.view(player, home.getID(), dim, "nation:" + ai.id);
            check(actions(view.right()).contains("projects:" + ai.id + ":50"), "the nation page has no project composer link: " + actions(view.right()));
            final Diplomacy.View v = Diplomacy.view(state, self, ai, state.day);
            int share = -1;
            Projects.Evaluation chosen = null;
            for (final int s : Projects.SHARES)
            {
                final Projects.Evaluation ev = Projects.evaluate(ai, road, s, v.opinion(), v.trust(), false, content, NationsConfig.AGGRESSIVENESS.get(),
                    Projects.context(state, content, self, ai, state.day));
                note("share " + s + ": utility " + ev.utility() + " (terms " + ev.terms() + ", relation " + ev.relation() + ", needs " + ev.needs()
                    + ", risk " + ev.risk() + ", burden " + ev.burden() + ", threshold " + ev.threshold() + ") " + ev.reason() + ", counter " + ev.counterShare());
                if (chosen == null && (ev.accepted() || ev.counterShare() > 0))
                {
                    share = s;
                    chosen = ev;
                }
            }
            check(chosen != null, "the AI would not build a trade road at any share");
            view = dip.view(player, home.getID(), dim, "projects:" + ai.id + ":" + share);
            final String propose = "project:" + ai.id + ":trade_road:" + share;
            check(actions(view.right()).contains(propose), "the composer has no proposal button " + propose + ": " + actions(view.right()));
            view = dip.view(player, home.getID(), dim, propose);
            note("propose at " + share + "%: " + view.status().getString());
            final Envoy envoy = Envoys.onTheRoad(state, self.id, ai.id);
            check(envoy != null && envoy.kind == Envoy.Kind.PROJECT && envoy.colonyId == home.getID(), "no project envoy on the road");
            envoy.lost = false;
            final long answerDay = envoy.answerDay;
            restock(town);
            advance(svc, (int) Math.max(1, answerDay - state.day));
            JointProject p = between(state, self, ai, "trade_road");
            check(p != null, "no trade road after the envoy's answer (ledger " + ledgerKeys(state, self, ai) + ")");
            if (p.stage == JointProject.Stage.NEGOTIATING)
            {
                note("they countered: you pay " + Math.round(p.shareA * 100) + "%; accepting on the project page");
                view = dip.view(player, home.getID(), dim, "pview:" + p.id);
                check(actions(view.right()).contains("paccept:" + p.id), "the project page has no Accept button");
                view = dip.view(player, home.getID(), dim, "paccept:" + p.id);
            }
            check(p.stage == JointProject.Stage.FUNDING, "the trade road is " + p.stage + ", not funding");
            check(p.fundingDeadlineDay == state.day + road.fundingDays, "the deadline is day " + p.fundingDeadlineDay);
            note("agreed on day " + state.day + ": you pay " + Math.round(p.shareA * 100) + "%, site " + p.siteX + " " + p.siteZ + ", deadline day "
                + p.fundingDeadlineDay);

            // 2. Funding: goods by value from the warehouse to the site; the AI pays from its spare stock.
            final double owedStone = Funding.owed(road, p, p.a, "stone", false);
            final double owedWood = Funding.owed(road, p, p.a, "wood", false);
            insert(store, Items.BRICKS, Projects.itemsFor(content.tradeGoods.get("bricks"), owedStone) + 16);
            insert(store, Items.OAK_LOG, Projects.itemsFor(content.tradeGoods.get("oak_log"), owedWood) + 16);
            final double stoneBefore = projects.warehouseUnits(store, "stone");
            final double woodBefore = projects.warehouseUnits(store, "wood");
            view = dip.view(player, home.getID(), dim, "pview:" + p.id);
            check(actions(view.right()).contains("pfund:" + p.id + ":stone:0"), "the project page has no Send button: " + actions(view.right()));
            view = dip.view(player, home.getID(), dim, "pfund:" + p.id + ":stone:0");
            note("send stone: " + view.status().getString());
            view = dip.view(player, home.getID(), dim, "pfund:" + p.id + ":wood:0");
            note("send wood: " + view.status().getString());
            final List<Caravan> fund = state.caravans.stream().filter(c -> c.kind == Caravan.Kind.FUND && p.id.equals(c.project)).toList();
            check(fund.size() == 2, "expected two FUND caravans, got " + fund.size());
            check(projects.toSend(road, p, "stone") < 1e-6 && projects.toSend(road, p, "wood") < 1e-6, "something is still owed after sending all");
            final double stoneSent = stoneBefore - projects.warehouseUnits(store, "stone");
            final double woodSent = woodBefore - projects.warehouseUnits(store, "wood");
            check(stoneSent + 1e-6 >= owedStone && stoneSent < owedStone + 1, "the warehouse gave " + stoneSent + " stone for " + owedStone + " owed");
            check(woodSent + 1e-6 >= owedWood && woodSent < owedWood + 1, "the warehouse gave " + woodSent + " wood for " + owedWood + " owed");
            final double siteDistance = Math.sqrt(Math.pow(homeRecord.x - p.siteX, 2) + Math.pow(homeRecord.z - p.siteZ, 2));
            final int fundDays = Caravans.days(siteDistance, bpd);
            for (final Caravan c : fund)
            {
                c.lost = false;
                check(c.arriveDay == state.day + fundDays, "a FUND caravan arrives on day " + c.arriveDay + ", expected " + (state.day + fundDays));
            }
            note("sent " + round(stoneSent) + " stone and " + round(woodSent) + " wood (owed " + owedStone + " / " + owedWood + "), " + fundDays
                + " days to the site " + Math.round(siteDistance) + " blocks away");
            restock(town);
            advance(svc, fundDays - 1);
            check(Projects.paid(p, p.a, "stone") < 1e-6, "the stone arrived a day early");
            if (fundDays > 1)
            {
                check(Projects.paid(p, p.b, "stone") > 0, "the AI has paid no stone after " + (fundDays - 1) + " days");
            }
            svc.advanceDays(1);
            check(Projects.paid(p, p.a, "stone") + 1e-6 >= owedStone && Projects.paid(p, p.a, "wood") + 1e-6 >= owedWood,
                "after " + fundDays + " days the player has paid " + Projects.paid(p, p.a, "stone") + " stone, " + Projects.paid(p, p.a, "wood") + " wood");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.project_delivered"), "the delivery is not in the ledger");
            check(p.stage == JointProject.Stage.BUILDING, "fully paid but the stage is " + p.stage + " (AI paid " + Funding.funded(road, p, p.b, false) + ")");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.project_funded"), "funding is not in the ledger");
            final long funded = state.day;
            note("fully funded on day " + funded + " (AI paid " + round(Projects.paid(p, p.b, "stone")) + " stone, " + round(Projects.paid(p, p.b, "wood"))
                + " wood from " + town.name + "'s spare stock)");

            // 3. Building, then a kept agreement.
            final double trustBefore = rel.trust;
            advance(svc, road.buildDays - 1);
            check(p.stage == JointProject.Stage.BUILDING, "finished a day early: " + p.stage);
            svc.advanceDays(1);
            check(p.stage == JointProject.Stage.COMPLETE, "not finished after " + road.buildDays + " days: " + p.stage + " " + p.buildProgress);
            check(rel.trust > trustBefore, "completion did not raise trust (" + trustBefore + " -> " + rel.trust + ")");
            check(modifier(rel, "colonynations.modifier.shared_road") == 10, "no Shared road +10 opinion modifier: " + reasons(rel));
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.project_complete"), "completion is not in the ledger");
            note("finished on day " + state.day + " (funded day " + funded + " + " + road.buildDays + "); trust " + round(trustBefore) + " -> " + round(rel.trust));

            // 4. The road: caravans between the two nations travel faster and safer.
            check(Projects.route(state, content, self.id, ai.id).equals(roadRoute), "the route is " + Projects.route(state, content, self.id, ai.id));
            player.getInventory().add(new ItemStack(Items.EMERALD, 64));
            view = dip.view(player, home.getID(), dim, "buy:" + town.id + ":bread:1");
            note("buy bread on the road: " + view.status().getString());
            final Caravan buy = state.caravans.stream().filter(c -> c.kind == Caravan.Kind.BUY && c.playerNation.equals(self.id)).findFirst().orElse(null);
            check(buy != null, "no bread caravan: " + view.status().getString());
            check(buy.arriveDay == state.day + roadDays, "the bread caravan arrives on day " + buy.arriveDay + ", expected " + (state.day + roadDays));
            check(Math.abs(buy.risk - Caravans.risk(distance, NationsConfig.CARAVAN_RISK_PER_1000.get(), roadRoute, false)) < 1e-9,
                "the bread caravan's risk is " + buy.risk);
            buy.lost = false;
            note("a caravan now takes " + roadDays + " days (was " + plainDays + "), risk " + Math.round(buy.risk * 100) + "%");

            // 5. Upkeep: paid, missed, paid again.
            final double due = Projects.upkeepShare(road, p, p.a).getOrDefault("stone", 0.0);
            restock(town);
            insert(store, Items.COBBLESTONE, 256);
            final double before = projects.warehouseUnits(store, "stone");
            advance(svc, (int) (p.nextUpkeepDay - state.day));
            final double paid = before - projects.warehouseUnits(store, "stone");
            check(p.stage == JointProject.Stage.COMPLETE && Math.abs(p.condition - 1) < 1e-9, "after a paid week: " + p.stage + " " + p.condition);
            check(paid + 1e-6 >= due && paid < due + 1, "the week's upkeep took " + paid + " stone, " + due + " due");
            note("upkeep paid: " + round(paid) + " stone (your part " + due + ")");
            for (final String id : List.of("cobblestone", "stone", "stone_bricks", "bricks"))
            {
                final TradeGoodDef g = content.tradeGoods.get(id);
                final ItemStack template = new ItemStack(item(g.item));
                store.extract(template, store.count(template));
            }
            check(projects.warehouseUnits(store, "stone") < due, "could not empty the warehouse of stone");
            restock(town);
            advance(svc, (int) (p.nextUpkeepDay - state.day));
            check(p.stage == JointProject.Stage.DECAYING && Math.abs(p.condition - 0.75) < 1e-9, "after a missed week: " + p.stage + " " + p.condition);
            check(Projects.route(state, content, self.id, ai.id).plain(), "the road still works while decaying");
            check(trade.caravanDays(homeRecord, town) == plainDays, "caravans still take the road's days");
            check(modifier(rel, Projects.NEGLECT_REASON) < 0 && modifier(rel, "colonynations.modifier.shared_road") == 0,
                "missed upkeep modifiers wrong: " + reasons(rel));
            note("missed a week: condition 75%, road paused, " + reasons(rel));
            insert(store, Items.COBBLESTONE, 640);
            restock(town);
            advance(svc, (int) (p.nextUpkeepDay - state.day));
            check(p.stage == JointProject.Stage.COMPLETE && Math.abs(p.condition - 1) < 1e-9, "after paying again: " + p.stage + " " + p.condition);
            check(trade.caravanDays(homeRecord, town) == roadDays, "the road did not come back");
            note("paid again: condition 100%, road back");

            // 6. Reneging: a market fair agreed at 50%, never funded by the player.
            final ProjectDef fair = content.projects.get("market_fair");
            check(fair != null, "no market_fair project in the data");
            final JointProject q = Projects.agree(state, fair, self.id, ai.id, town.id, home.getID(), dim.toString(), uuid, "CNBuilder", 50,
                Projects.site(fair, homeRecord, town), state.day, cap);
            view = dip.view(player, home.getID(), dim, "pboard");
            check(actions(view.right()).contains("pview:" + q.id) && actions(view.right()).contains("pview:" + p.id), "the board misses a project");
            final int broken = self.treatiesBroken;
            restock(town);
            advance(svc, (int) (q.fundingDeadlineDay - state.day) - 1);
            check(Projects.find(state, q.id) != null && q.stage == JointProject.Stage.FUNDING, "the market fair ended before its deadline");
            final double trust0 = rel.trust;
            check(trust0 >= 50, "trust " + trust0 + " would drift on the deadline day");
            svc.advanceDays(1);
            check(Projects.find(state, q.id) == null, "the unfunded market fair is still there");
            check(Math.abs(rel.trust - (trust0 + Funding.RENEGE_TRUST)) < 1e-6, "reneging cost " + round(trust0 - rel.trust) + " trust, expected 15");
            check(modifier(rel, Projects.RENEGE_REASON) == Funding.RENEGE_OPINION, "no -20 renege modifier: " + reasons(rel));
            check(self.treatiesBroken == broken + 1, "treatiesBroken did not go up");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.project_reneged"), "reneging is not in the ledger");
            note("reneged on the market fair: trust " + round(trust0) + " -> " + round(rel.trust) + ", opinion modifier " + Funding.RENEGE_OPINION);
            note("trade road after the market fair: " + p.stage + ", condition " + p.condition);
        }

        /** Keeps the partner able to pay its part of the upkeep while the abstract simulation runs its days. */
        private static void restock(final Settlement town)
        {
            for (final Resource r : List.of(Resource.STONE, Resource.WOOD, Resource.FOOD))
            {
                town.setStock(r, Math.max(town.stock(r), 300));
                Market.refresh(town, r);
            }
        }

        private static JointProject between(final WorldState state, final Nation self, final Nation ai, final String type)
        {
            return Projects.between(state, self.id, ai.id).stream().filter(x -> x.type.equals(type)).findFirst().orElse(null);
        }

        private static double modifier(final Relation r, final String reason)
        {
            return r.modifiers.stream().filter(m -> m.reason.equals(reason)).mapToDouble(m -> m.amount).sum();
        }

        private static String reasons(final Relation r)
        {
            return r.modifiers.stream().map(m -> m.reason + "=" + m.amount).toList().toString();
        }

        private static Item item(final String id)
        {
            return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        }

        private static void insert(final WarehouseStore store, final Item item, final int count)
        {
            int left = count;
            while (left > 0)
            {
                final int n = Math.min(64, left);
                final ItemStack rest = store.insert(new ItemStack(item, n));
                check(rest.isEmpty(), "the warehouse is full (" + left + " " + item + " left)");
                left -= n;
            }
        }

        private static String round(final double v)
        {
            return String.format(Locale.ROOT, "%.2f", v);
        }

        private static void advance(final NationsService svc, final int days)
        {
            for (int i = 0; i < days; i++)
            {
                svc.advanceDays(1);
            }
        }

        private static List<String> actions(final List<NationsViewPayload.Row> rows)
        {
            return rows.stream().map(NationsViewPayload.Row::action).filter(a -> !a.isEmpty()).toList();
        }

        private static List<String> ledgerKeys(final WorldState state, final Nation self, final Nation ai)
        {
            return Ledger.read(state, self.id, ai.id, 200).stream().map(e -> e.key).toList();
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }

        void release()
        {
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
        }
    }

    /** Phase 5 exit criteria: fund and finish a trade road; reneging costs trust. */
    @GameTest(template = "empty", timeoutTicks = 100000, batch = "colonynations_phase5")
    public static void projectLifecycle(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(100000);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
