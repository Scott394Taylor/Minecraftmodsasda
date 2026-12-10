package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.TreatySignedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.EventService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.ProjectService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.TickStats;
import com.aexm.colonynations.core.TradeService;
import com.aexm.colonynations.core.WarehouseStore;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.EventDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.event.ColonyMood;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Phase 6 in-game test (docs/15-phase-6.md, "Tests"). A founded village with a real MineColonies warehouse is handed
 * to a {@link QuietPlayer}, as in the Phase 4 and 5 tests. Then:
 * <ol>
 *   <li><b>Give</b>: an aid request started with the admin helper; the generous answer is refused while the
 *       warehouse is short, then takes food and wood by value from the real warehouse and raises opinion and trust.</li>
 *   <li><b>Receive</b>: accepting a gift sends a caravan that unloads luxury goods into the warehouse.</li>
 *   <li><b>Refugees</b>: welcomed refugees become citizens of the colony (up to its free beds) and leave their town.</li>
 *   <li><b>Default</b>: an insult nobody answers takes its default on the due day; the colony's citizens get the
 *       Colony Nations happiness modifier (factor 1 - 3/10).</li>
 *   <li><b>Leader change</b>: a new ruler, the news in the ledger and the leader_change event.</li>
 *   <li><b>Soak</b>: 30+ more AI settlements, the player meets every nation, and 100 days pass with the mod's own tick
 *       simulating the towns. Events are answered at once, so the roll is never blocked; with eventFrequency 3.5 the
 *       expected count is 100 x 0.5 = 50 (4 sd = 20). AI nations must sign treaties among themselves and the player
 *       must hear of it. Colony Nations' tick and new-day cost is reported from {@link TickStats}.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] events} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EventGameTests
{
    private static final int HX = 21000;
    private static final int HZ = 13000;
    private static final int TX = 23000;
    private static final int TZ = 13000;
    /** The soak's grid of sites: 7 x 7 sites 1500 blocks apart, far from every other test. */
    private static final int SOAK_X = 40000;
    private static final int SOAK_Z = 40000;
    private static final int SOAK_GRID = 7;
    private static final int SOAK_STEP = 1500;
    private static final int SOAK_DAYS = 100;
    private static final double SOAK_FREQUENCY = 3.5;

    private EventGameTests()
    {
    }

    private enum Stage
    {
        FOUND_HOME,
        WAIT_HOME,
        RUN,
        SOAK,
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

        // Handed over to the soak.
        ServerPlayer player;
        Nation self;
        int soakInterval;
        int soakDay;
        long soakFirstDay;
        long ticksInSoak;
        int soakSettlements;
        double frequencyBefore;
        final Set<String> rolled = new HashSet<>();
        final Map<String, Integer> rolledByType = new LinkedHashMap<>();
        final List<Double> dayMillis = new ArrayList<>();
        /**
         * Each soak day's cost in CPU time of the server thread, milliseconds (wall time where the JVM cannot measure it).
         * The time limits judge this: it counts the work the day did on the server thread, and not the time the thread
         * waited while the runner ran something else or the JVM paused every thread for garbage collection. On shared
         * GitHub runners those waits made 4 to 6 of 100 days read over 50 ms of wall time (worst 89 to 147 ms) while the
         * median day stayed at 10 to 20 ms, without any change to the code.
         */
        final List<Double> dayCpuMillis = new ArrayList<>();
        /** Days over a tick of wall time: day, wall ms, CPU ms, garbage collection ms during it. For the log. */
        final List<String> slowDays = new ArrayList<>();
        /** RunnerSpeed calibration at the start of the soak, microseconds. */
        double soakSpeed;
        int newsSeen;
        int aiSigned;
        int answerErrors;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] events: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            finish();
        }

        void finish()
        {
            if (frequencyBefore > 0)
            {
                NationsConfig.EVENT_FREQUENCY.set(frequencyBefore);
                frequencyBefore = 0;
            }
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
                ColonyNations.LOGGER.error("[colonynations-test] events step {} threw", stage, e);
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
                    homeTown = Founding.found(svc.state(), content, new SitePlanner.Site(HX >> 10, HZ >> 10, HX, HZ, 61L),
                        level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, HX, y, HZ), NationsConfig.foundingSettings());
                    check(homeTown != null, "no culture fits the test biome");
                    Founding.applyTemplate(homeTown, content, SettlementTier.VILLAGE);
                    check(homeTown.count("warehouse") > 0, "the village template has no warehouse");
                    // Caledonia places all eleven village buildings, the warehouse included (see the Phase 5 test).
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
                    events(svc);
                    startSoak(svc);
                    stage = Stage.SOAK;
                }
                case SOAK -> {
                    if (soak(svc))
                    {
                        stage = Stage.DONE;
                        finish();
                        note("PASSED");
                    }
                }
                default -> {
                }
            }
        }

        // ------------------------------------------------------------------------------------------------ events

        private void events(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final DiplomacyService dip = svc.diplomacy();
            final TradeService trade = svc.trade();
            final ProjectService projects = svc.projects();
            final EventService events = svc.events();
            final ResourceLocation dim = level.dimension().location();
            check(EventService.enabled(), "events are turned off in the config");

            // The founded village becomes a player colony (as in the Phase 4 and 5 tests).
            final IColony home = RealColonies.colony(homeTown);
            check(home != null, "the village has no colony");
            player = QuietPlayer.create(level, "CNHerald");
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
            self = Diplomacy.nationsOf(state, uuid).get(0);
            final WarehouseStore store = trade.warehouse(home);
            check(store != null, "the village's warehouse was not found");
            final Settlement homeRecord = PlayerNations.find(state, dim.toString(), home.getID());
            check(homeRecord != null, "no settlement record for the player colony");

            // The neighbour: an abstract village 2000 blocks east.
            final int ty = TerrainProbe.baseHeight(level, TX, TZ);
            final Settlement town = Founding.found(state, content, new SitePlanner.Site(TX >> 10, TZ >> 10, TX, TZ, 67L), dim.toString(), ty,
                TerrainProbe.biomeTags(level, TX, ty, TZ), NationsConfig.foundingSettings());
            check(town != null, "no culture fits the neighbour's biome");
            Founding.applyTemplate(town, content, SettlementTier.VILLAGE);
            town.setStock(Resource.LUXURY, 60);
            Market.refresh(town, Resource.LUXURY);
            final Nation ai = state.nation(town.nation);
            dip.meetPlayer(player, uuid, ai, Diplomacy.MET);
            dip.adminSet(player, self, ai, 10.0, 60.0);
            final Relation rel = state.relation(self.id, ai.id);
            check(rel != null, "no relation after meeting");
            view = dip.view(player, home.getID(), dim, "open");
            check(actions(view.left()).contains("events") || actions(view.right()).contains("events"), "the Nations tab has no events row");

            // 1. Give: refused while the warehouse is short, then paid from it by value.
            for (final TradeGoodDef g : content.tradeGoods.values())
            {
                if (g.resource.equals("food") || g.resource.equals("wood"))
                {
                    final ItemStack template = new ItemStack(item(g.item));
                    store.extract(template, store.count(template));
                }
            }
            note("fire aid_request: " + events.adminFire(self, "aid_request", ai).getString());
            final GameEvent aid = Events.openWith(state, self.id, ai.id);
            check(aid != null && aid.type.equals("aid_request"), "no open aid request");
            final String aidAction = "evchoose:" + aid.id + ":send_generous";
            view = dip.view(player, home.getID(), dim, "event:" + aid.id);
            check(!actions(view.right()).contains(aidAction), "the generous choice is offered with an empty warehouse");
            check(actions(view.right()).contains("evchoose:" + aid.id + ":decline"), "the decline choice is missing: " + actions(view.right()));
            view = dip.view(player, home.getID(), dim, aidAction);
            note("send_generous with an empty warehouse: " + view.status().getString());
            check(aid.open(), "the aid request closed although the warehouse could not pay");
            final Map<String, Integer> gives = Events.gives(state, content, aid, Events.choice(content.events.get("aid_request"), "send_generous"));
            final int food = gives.getOrDefault("food", 0);
            final int wood = gives.getOrDefault("wood", 0);
            check(food > 0 && wood > 0, "send_generous gives " + gives);
            insert(store, item("minecraft:bread"), Projects.itemsFor(content.tradeGoods.get("bread"), food / Events.ITEMS_PER_UNIT) + 16);
            insert(store, item("minecraft:oak_log"), Projects.itemsFor(content.tradeGoods.get("oak_log"), wood / Events.ITEMS_PER_UNIT) + 16);
            final double foodBefore = projects.warehouseUnits(store, "food");
            final double woodBefore = projects.warehouseUnits(store, "wood");
            final double trustBefore = rel.trust;
            view = dip.view(player, home.getID(), dim, "event:" + aid.id);
            check(actions(view.right()).contains(aidAction), "the generous choice is not offered with a full warehouse: " + actions(view.right()));
            view = dip.view(player, home.getID(), dim, aidAction);
            note("send_generous: " + view.status().getString());
            check(aid.state == GameEvent.State.ANSWERED && "send_generous".equals(aid.choice), "the aid request is " + aid.state + " / " + aid.choice);
            final double foodGiven = foodBefore - projects.warehouseUnits(store, "food");
            final double woodGiven = woodBefore - projects.warehouseUnits(store, "wood");
            final double foodNeed = food / Events.ITEMS_PER_UNIT;
            final double woodNeed = wood / Events.ITEMS_PER_UNIT;
            check(foodGiven + 1e-6 >= foodNeed && foodGiven < foodNeed + 1, "the warehouse gave " + foodGiven + " food for " + foodNeed);
            check(woodGiven + 1e-6 >= woodNeed && woodGiven < woodNeed + 1, "the warehouse gave " + woodGiven + " wood for " + woodNeed);
            check(modifier(rel, "colonynations.modifier.aid_given") == 25, "no +25 aid modifier: " + reasons(rel));
            check(Math.abs(rel.trust - trustBefore - 8) < 1e-6, "trust " + trustBefore + " -> " + rel.trust + ", expected +8");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.event_answered"), "the answer is not in the ledger");
            note("aid given: " + round(foodGiven) + " food and " + round(woodGiven) + " wood (" + food + " / " + wood + " items by value), trust "
                + round(trustBefore) + " -> " + round(rel.trust));

            // 2. Receive: a gift comes by caravan into the warehouse.
            note("fire gift_received: " + events.adminFire(self, "gift_received", ai).getString());
            final GameEvent gift = Events.openWith(state, self.id, ai.id);
            check(gift != null && gift.type.equals("gift_received"), "no open gift event");
            final double luxBefore = projects.warehouseUnits(store, "luxury");
            note("accept the gift: " + events.choose(player, gift.id, "accept").getString());
            check(gift.state == GameEvent.State.ANSWERED, "the gift is " + gift.state);
            final Caravan c = state.caravans.stream().filter(x -> x.kind == Caravan.Kind.BUY && self.id.equals(x.playerNation)
                && x.sentDay == state.day && x.risk == 0).findFirst().orElse(null);
            check(c != null, "no gift caravan");
            c.lost = false;
            final int giftDays = (int) (c.arriveDay - state.day);
            final Settlement from = state.settlement(gift.town);
            check(from != null && c.town.equals(from.id), "the gift caravan does not come from the event's town");
            check(giftDays == Math.max(1, trade.caravanDays(homeRecord, from)), "the gift arrives in " + giftDays + " days, expected "
                + trade.caravanDays(homeRecord, from));
            advance(svc, giftDays);
            final double luxGot = projects.warehouseUnits(store, "luxury") - luxBefore;
            check(luxGot + 1e-6 >= 6 / Events.ITEMS_PER_UNIT, "the warehouse got " + luxGot + " luxury units, expected at least " + 6 / Events.ITEMS_PER_UNIT);
            note("gift arrived after " + giftDays + " days: +" + round(luxGot) + " luxury units");

            // 3. Refugees: welcomed ones become citizens of the colony, up to its free beds.
            insert(store, item("minecraft:bread"), Projects.itemsFor(content.tradeGoods.get("bread"), 32 / Events.ITEMS_PER_UNIT) + 16);
            note("fire refugees: " + events.adminFire(self, "refugees", ai).getString());
            final GameEvent refugees = Events.openWith(state, self.id, ai.id);
            check(refugees != null && refugees.type.equals("refugees"), "no open refugees event");
            final Settlement refugeeTown = state.settlement(refugees.town);
            final int townPeople = refugeeTown.population;
            final int citizensBefore = home.getCitizenManager().getCurrentCitizenCount();
            final int freeBeds = Math.max(0, home.getCitizenManager().getMaxCitizens() - citizensBefore);
            note("welcome refugees: " + events.choose(player, refugees.id, "welcome").getString());
            check(refugees.state == GameEvent.State.ANSWERED, "the refugees event is " + refugees.state);
            final int joined = home.getCitizenManager().getCurrentCitizenCount() - citizensBefore;
            check(joined >= 1 && joined <= Math.min(3, freeBeds), joined + " newcomers joined with " + freeBeds + " free beds");
            check(refugeeTown.population == Math.max(1, townPeople - joined), refugeeTown.name + " has " + refugeeTown.population + " people, had "
                + townPeople);
            note(joined + " refugees joined (free beds " + freeBeds + "); " + refugeeTown.name + " " + townPeople + " -> " + refugeeTown.population
                + " people; the welcome's own -3 happiness applies too");
            state.moods.removeIf(m -> refugees.id.equals(m.event));

            // 4. Default: an insult nobody answers.
            note("fire envoy_insulted: " + events.adminFire(self, "envoy_insulted", ai).getString());
            final GameEvent insult = Events.openWith(state, self.id, ai.id);
            check(insult != null && insult.type.equals("envoy_insulted"), "no open insult event");
            final EventDef insultDef = content.events.get("envoy_insulted");
            advance(svc, (int) (insult.dueDay - state.day) - 1);
            check(insult.open(), "the insult closed before its due day");
            svc.advanceDays(1);
            check(insult.state == GameEvent.State.DEFAULTED && insultDef.defaultChoice.equals(insult.choice), "the insult is " + insult.state + " / "
                + insult.choice);
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.event_default"), "the default is not in the ledger");
            final ColonyMood mood = state.moods.stream().filter(m -> insult.id.equals(m.event)).findFirst().orElse(null);
            check(mood != null && mood.colonyId == home.getID() && mood.amount == -3, "no -3 colony mood for the insult");
            int with = 0;
            int citizens = 0;
            for (final ICitizenData cd : home.getCitizenManager().getCitizens())
            {
                citizens++;
                final IHappinessModifier m = cd.getCitizenHappinessHandler().getModifier(EventService.HAPPINESS_ID);
                if (m != null && Math.abs(m.getFactor(cd) - 0.7) < 1e-6)
                {
                    with++;
                }
            }
            check(citizens > 0 && with == citizens, with + " of " + citizens + " citizens have the 0.7 happiness modifier");
            note("insult defaulted to '" + insult.choice + "' on day " + state.day + "; " + with + " of " + citizens
                + " citizens have happiness factor 0.7 until day " + mood.untilDay);

            // 5. Leader change: a new ruler, news and the leader_change event.
            final String oldLeader = ai.leaderName;
            final int successions = ai.successions;
            final Succession.Change change = svc.ai().forceSuccession(ai);
            check(change.oldLeader() == null ? oldLeader == null : change.oldLeader().equals(oldLeader), "the change names the wrong old leader");
            check(ai.leaderName != null && !ai.leaderName.equals(oldLeader), "the leader is still " + ai.leaderName);
            check(ai.successions == successions + 1 && ai.leaderSince == state.day, "successions " + ai.successions + ", since " + ai.leaderSince);
            final GameEvent leader = Events.openWith(state, self.id, ai.id);
            check(leader != null && leader.type.equals(Events.LEADER_CHANGE), "no leader_change event: " + leader);
            check(Ledger.read(state, self.id, null, 50).stream().anyMatch(e -> e.key.equals("colonynations.ledger.news.leader")),
                "the player's ledger has no news of the new ruler");
            note("answer leader_change: " + events.choose(player, leader.id, "wait").getString());
            check(leader.state == GameEvent.State.ANSWERED, "the leader_change event is " + leader.state);
            note(oldLeader + " succeeded by " + ai.leaderName + " on day " + state.day);
        }

        // ------------------------------------------------------------------------------------------------ soak

        private void startSoak(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final ResourceLocation dim = level.dimension().location();
            int founded = 0;
            // The soak's day-cost limits were measured on the world joinDistance makes (45 factions for 57 towns). With the
            // expansion border (docs/territory/expansion-border.md) these sites, a grid step apart, would nearly all found
            // their own faction (61), a different and costlier world: measured in risk R-T29. The border is off for this
            // synchronous founding loop only (the server sets it again from config on the next tick).
            final com.aexm.colonynations.territory.ExpansionBorder.Settings border = com.aexm.colonynations.territory.ExpansionBorder.settings;
            com.aexm.colonynations.territory.ExpansionBorder.settings = border.withEnabled(false);
            try
            {
            for (int i = 0; i < SOAK_GRID; i++)
            {
                for (int j = 0; j < SOAK_GRID; j++)
                {
                    final int x = SOAK_X + i * SOAK_STEP;
                    final int z = SOAK_Z + j * SOAK_STEP;
                    final int y = TerrainProbe.baseHeight(level, x, z);
                    final Settlement s = Founding.found(state, content, new SitePlanner.Site(x >> 10, z >> 10, x, z, 1000L + i * 31L + j), dim.toString(), y,
                        TerrainProbe.biomeTags(level, x, y, z), NationsConfig.foundingSettings());
                    if (s != null)
                    {
                        founded++;
                    }
                }
            }
            }
            finally
            {
                com.aexm.colonynations.territory.ExpansionBorder.settings = border;
            }
            soakSettlements = (int) state.settlements.values().stream().filter(s -> !s.playerOwned).count();
            check(founded >= 30, "only " + founded + " of " + SOAK_GRID * SOAK_GRID + " soak sites found a settlement");
            int met = 0;
            for (final Nation n : List.copyOf(state.nations.values()))
            {
                if (n.isAi() && !n.settlements.isEmpty())
                {
                    svc.diplomacy().meetPlayer(player, player.getStringUUID(), n, Diplomacy.MET);
                    met++;
                }
            }
            // Close what is still open, so the soak starts with no event and every rolled event is counted.
            for (final GameEvent e : List.copyOf(state.events))
            {
                if (e.open() && self.id.equals(e.playerNation))
                {
                    answer(svc, e);
                }
            }
            NeoForge.EVENT_BUS.addListener(TreatySignedEvent.class, ev -> {
                if (stage != Stage.SOAK)
                {
                    return;
                }
                final Nation a = state.nation(ev.nationA());
                final Nation b = state.nation(ev.nationB());
                if (a != null && b != null && a.isAi() && b.isAi())
                {
                    aiSigned++;
                }
            });
            frequencyBefore = NationsConfig.EVENT_FREQUENCY.get();
            NationsConfig.EVENT_FREQUENCY.set(SOAK_FREQUENCY);
            svc.events().treatAsOnline(player);
            soakInterval = Math.max(20, state.settlements.size() / NationsConfig.SETTLEMENTS_PER_TICK.get() + 10);
            soakFirstDay = state.day + 1;
            svc.stats().reset();
            soakSpeed = RunnerSpeed.micros();
            stageStart = level.getGameTime();
            note("soak: founded " + founded + " settlements (" + soakSettlements + " AI settlements, " + state.nations.size() + " nations in the world), "
                + "the player met " + met + " nations; one day every " + soakInterval + " ticks, eventFrequency " + SOAK_FREQUENCY);
        }

        /** One tick of the soak; true when it is over and every check passed. */
        private boolean soak(final NationsService svc)
        {
            final WorldState state = svc.state();
            ticksInSoak++;
            if (ticksInSoak % soakInterval != 0)
            {
                return false;
            }
            if (soakDay < SOAK_DAYS)
            {
                final long cpu0 = cpuNanos();
                final long gc0 = gcMillis();
                svc.advanceDays(1);
                final long cpu1 = cpuNanos();
                soakDay++;
                final double wall = svc.stats().lastDayMillis();
                final double cpu = cpu0 < 0 || cpu1 < 0 ? wall : (cpu1 - cpu0) / 1e6;
                dayMillis.add(wall);
                dayCpuMillis.add(cpu);
                if (wall > 50)
                {
                    slowDays.add(String.format(Locale.ROOT, "day %d: wall %.1f ms, cpu %.1f ms, gc %d ms", soakDay, wall, cpu, gcMillis() - gc0));
                }
                for (final GameEvent e : List.copyOf(state.events))
                {
                    if (self.id.equals(e.playerNation) && e.startDay == state.day && !Events.LEADER_CHANGE.equals(e.type) && rolled.add(e.id))
                    {
                        rolledByType.merge(e.type, 1, Integer::sum);
                    }
                }
                for (final GameEvent e : List.copyOf(state.events))
                {
                    if (e.open() && self.id.equals(e.playerNation))
                    {
                        answer(svc, e);
                    }
                }
                final List<LedgerEntry> recent = Ledger.read(state, self.id, null, 40);
                newsSeen += (int) recent.stream().filter(e -> e.day == state.day && e.key.startsWith("colonynations.ledger.news.")).count();
                return false;
            }
            // 100 days have passed (one more interval, so the last day's towns are simulated by the mod's tick too).
            final TickStats st = svc.stats();
            final double expected = SOAK_DAYS * Events.dailyChance(SOAK_FREQUENCY);
            final double sd = Math.sqrt(SOAK_DAYS * Events.dailyChance(SOAK_FREQUENCY) * (1 - Events.dailyChance(SOAK_FREQUENCY)));
            final double median = median(dayMillis);
            final double cpuMedian = median(dayCpuMillis);
            final double cpuMean = dayCpuMillis.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            final double cpuWorst = dayCpuMillis.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            // Time limits hold as written on the reference runner and stretch on a slower one (RunnerSpeed): the slower
            // of the calibrations taken before and after the soak counts.
            final double speed = Math.max(soakSpeed, RunnerSpeed.micros());
            final double stretch = RunnerSpeed.factor(speed);
            final double tickMillis = 50 * stretch;
            final long over50 = dayCpuMillis.stream().filter(d -> d > tickMillis).count();
            final long wallOver50 = dayMillis.stream().filter(d -> d > tickMillis).count();
            note(RunnerSpeed.describe(speed));
            note(String.format(Locale.ROOT, "soak cost: %d ticks of Colony Nations, mean %.1f us, worst %.2f ms, %d over 5 ms; %d new days, mean %.2f ms, "
                    + "median %.2f ms, worst %.2f ms, %d over %.0f ms (%d AI settlements, %d ticks); Balance of Power's last dawn run %.2f ms, spread "
                    + "over the three ticks after the dawn tick", st.ticks(), st.meanMicros(), st.worstMillis(),
                st.slowTicks(), st.days(), st.meanDayMillis(), median, st.worstDayMillis(), wallOver50, tickMillis, soakSettlements,
                level.getGameTime() - stageStart, svc.power().lastNanos() / 1e6));
            note(String.format(Locale.ROOT, "soak day cost in server-thread CPU time (%s): mean %.2f ms, median %.2f ms, worst %.2f ms, %d over %.0f ms "
                    + "(wall time: %d over %.0f ms); days over 50 ms of wall time %s", cpuNanos() >= 0 ? "measured" : "not available, wall time used", cpuMean,
                cpuMedian, cpuWorst, over50, tickMillis, wallOver50, tickMillis, slowDays));
            note(String.format(Locale.ROOT, "soak events: %d rolled in %d days (expected %.1f, sd %.1f) %s; answer errors %d", rolled.size(), SOAK_DAYS,
                expected, sd, rolledByType, answerErrors));
            note("soak AI-to-AI: " + aiSigned + " treaties signed, " + newsSeen + " news entries in the player's ledger, " + aiTreaties(state)
                + " AI-to-AI treaties running");
            check(Math.abs(rolled.size() - expected) <= 4 * sd, rolled.size() + " events rolled, expected " + expected + " +- " + 4 * sd);
            check(answerErrors == 0, answerErrors + " default answers failed");
            check(aiSigned > 0, "no AI nations signed a treaty in " + SOAK_DAYS + " days");
            check(newsSeen > 0, "the player heard no news of AI diplomacy");
            check(cpuMean < 25 * stretch, String.format(Locale.ROOT, "a new day takes %.2f ms of CPU time on average (limit %.1f ms)",
                cpuMean, 25 * stretch));
            // A backstop in wall time that a few slow days cannot move: the median day.
            check(median < 25 * stretch, String.format(Locale.ROOT, "the median new day takes %.2f ms (limit %.1f ms)", median, 25 * stretch));
            check(over50 <= 3, String.format(Locale.ROOT, "%d new days took over %.0f ms of CPU time (a whole tick on the reference runner): %s", over50,
                tickMillis, slowDays));
            check(st.meanMicros() < 2000 * stretch, String.format(Locale.ROOT, "Colony Nations' tick takes %.1f us on average (limit %.0f us)",
                st.meanMicros(), 2000 * stretch));
            // The dawn run is spread over the three ticks after the dawn tick (power design section 5): by now it is done
            // for the last day, index, threats, strategies and effects.
            check(!svc.power().pending(), "Balance of Power's dawn run was still pending " + soakInterval + " ticks after the last day");
            check(state.power.values().stream().allMatch(r -> r.day == state.day) && state.strategiesDay == state.day
                    && state.effectsDay == state.day && state.coalitionsDay == state.day,
                "Balance of Power's spread dawn run did not finish for day " + state.day + ": strategies " + state.strategiesDay + ", effects "
                    + state.effectsDay + ", coalitions " + state.coalitionsDay);
            return true;
        }

        private static double median(final List<Double> values)
        {
            final List<Double> sorted = new ArrayList<>(values);
            sorted.sort(Double::compare);
            return sorted.isEmpty() ? 0 : sorted.get(sorted.size() / 2);
        }

        /** CPU time of this (the server) thread, nanoseconds, or -1 where the JVM does not measure it. */
        private static long cpuNanos()
        {
            final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
            if (!threads.isCurrentThreadCpuTimeSupported() || !threads.isThreadCpuTimeEnabled())
            {
                return -1;
            }
            return threads.getCurrentThreadCpuTime();
        }

        /** Time every garbage collector has spent collecting since the JVM started, milliseconds (for the log). */
        private static long gcMillis()
        {
            long total = 0;
            for (final GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans())
            {
                total += Math.max(0, gc.getCollectionTime());
            }
            return total;
        }

        private void answer(final NationsService svc, final GameEvent e)
        {
            final EventDef def = svc.content().events.get(e.type);
            if (def == null)
            {
                answerErrors++;
                return;
            }
            svc.events().choose(player, e.id, def.defaultChoice);
            if (e.open())
            {
                answerErrors++;
                note("could not answer " + e.id + " " + e.type + " with " + def.defaultChoice);
                Events.cancel(e, svc.state().day);
            }
        }

        private static int aiTreaties(final WorldState state)
        {
            int n = 0;
            for (final var t : state.treaties)
            {
                final Nation a = state.nation(t.a);
                final Nation b = state.nation(t.b);
                if (a != null && b != null && a.isAi() && b.isAi() && (t.expiresDay < 0 || t.expiresDay > state.day))
                {
                    n++;
                }
            }
            return n;
        }

        // ------------------------------------------------------------------------------------------------ helpers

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

    /** Phase 6 exit criteria: events with a real colony, leader changes, and a 100-day soak with 30+ settlements. */
    @GameTest(template = "empty", timeoutTicks = 120000, batch = "colonynations_phase6")
    public static void eventsAndSoak(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(120000);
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
