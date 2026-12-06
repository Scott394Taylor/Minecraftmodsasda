package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.ProjectCompletedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Funding;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.research.IGlobalResearchBranch;
import com.minecolonies.api.research.IGlobalResearchTree;
import com.minecolonies.api.research.ILocalResearch;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Phase 5 joint projects on the server (spec Workstream C; docs/14-phase-5.md): proposals by envoy from the Town
 * Hall's Nations page, the player's deliveries (FUND caravans from the colony's warehouse to the site), the daily
 * funding, building and upkeep, and the benefits that need Minecraft (research speed, raid warnings). The rules are
 * pure Java in {@code project/Projects}; this class moves items and talks to the player.
 */
public final class ProjectService
{
    /** Research boost and raid warnings run once a minute. */
    private static final int MINUTE = 1200;

    private final NationsService service;
    private final DiplomacyService diplomacy;
    private final TradeService trade;
    private final SplittableRandom rng = new SplittableRandom(System.nanoTime() ^ 0x5DEECE66DL);
    /** Research progress seen a minute ago, by colony and research; and the fraction of a step carried over. */
    private Map<String, Integer> seenProgress = new HashMap<>();
    private final Map<String, Double> carry = new HashMap<>();
    /** World day of the last raid warning per colony. */
    private final Map<String, Long> warned = new HashMap<>();
    private int errors;

    ProjectService(final NationsService service, final DiplomacyService diplomacy, final TradeService trade)
    {
        this.service = service;
        this.diplomacy = diplomacy;
        this.trade = trade;
    }

    public static boolean enabled()
    {
        return TradeService.enabled() && NationsConfig.PROJECTS.get();
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    private long day()
    {
        return state().day;
    }

    private static int cap()
    {
        return DiplomacyService.cap();
    }

    // ------------------------------------------------------------------------------------------------ Town Hall actions

    public static boolean isAction(final String action)
    {
        return action.startsWith("project:") || action.startsWith("pfund:") || action.startsWith("paccept:") || action.startsWith("pdecline:")
            || action.startsWith("pleave:") || action.startsWith("pdraw:");
    }

    /** The page to show after a project action. */
    String pageAfter(final String action)
    {
        final String[] p = action.split(":");
        if (p.length < 2)
        {
            return "pboard";
        }
        return switch (p[0])
        {
            case "project" -> "nation:" + p[1];
            case "pfund", "paccept", "pdraw" -> Projects.find(state(), p[1]) != null ? "pview:" + p[1] : "pboard";
            default -> "pboard";
        };
    }

    /**
     * A project action from the Town Hall of {@code colony} (checked by the caller: the player is its owner or an
     * officer). Actions: project:&lt;nation&gt;:&lt;type&gt;:&lt;share&gt; (send an envoy with the proposal),
     * pfund:&lt;project&gt;:&lt;resource&gt;:&lt;units, 0 = all owed&gt;, paccept:&lt;project&gt;, pdecline:&lt;project&gt;,
     * pleave:&lt;project&gt;, pdraw:&lt;project&gt;:&lt;good&gt;:&lt;lots&gt;. Returns the status line.
     */
    public Component act(final ServerPlayer player, final Nation self, final IColony colony, final String action)
    {
        if (!enabled())
        {
            return error("colonynations.project.disabled");
        }
        final String[] p = action.split(":");
        final String dimension = colony.getDimension().location().toString();
        final Settlement home = trade.home(self, colony.getID(), dimension);
        if (p[0].equals("project"))
        {
            return propose(player, self, colony, home, p);
        }
        final JointProject project = p.length > 1 ? Projects.find(state(), p[1]) : null;
        final ProjectDef def = project == null ? null : content().projects.get(project.type);
        if (project == null || def == null || !project.a.equals(self.id))
        {
            return error("colonynations.project.not_found");
        }
        final Nation ai = state().nation(project.b);
        final long day = day();
        switch (p[0])
        {
            case "pfund" -> {
                return fund(player, self, ai, colony, home, project, def, p.length > 2 ? p[2] : "", p.length > 3 ? parse(p[3]) : 0);
            }
            case "paccept" -> {
                if (project.stage != JointProject.Stage.NEGOTIATING)
                {
                    return error("colonynations.project.not_found");
                }
                Projects.acceptOffer(state(), def, project, day, cap());
                service.markDirty();
                return Component.translatable("colonynations.project.accepted_offer", name(project.type), DiplomacyService.name(ai),
                    String.valueOf(project.fundingDeadlineDay - day)).withStyle(ChatFormatting.GREEN);
            }
            case "pdecline" -> {
                if (project.stage != JointProject.Stage.NEGOTIATING)
                {
                    return error("colonynations.project.not_found");
                }
                Projects.decline(state(), project, day, cap());
                service.markDirty();
                return Component.translatable("colonynations.project.declined", name(project.type), DiplomacyService.name(ai))
                    .withStyle(ChatFormatting.YELLOW);
            }
            case "pleave" -> {
                final JointProject.Stage was = project.stage;
                Projects.leave(state(), project, day, cap());
                Projects.syncModifiers(state(), content(), day);
                diplomacy.syncEffects();
                service.markDirty();
                return switch (was)
                {
                    case NEGOTIATING -> Component.translatable("colonynations.project.declined", name(project.type), DiplomacyService.name(ai))
                        .withStyle(ChatFormatting.YELLOW);
                    case FUNDING -> Component.translatable("colonynations.project.reneged", name(project.type), DiplomacyService.name(ai),
                        DiplomacyService.signed(Funding.RENEGE_TRUST), DiplomacyService.signed(Funding.RENEGE_OPINION)).withStyle(ChatFormatting.RED);
                    default -> Component.translatable("colonynations.project.left", name(project.type), DiplomacyService.name(ai))
                        .withStyle(ChatFormatting.YELLOW);
                };
            }
            case "pdraw" -> {
                return draw(player, self, ai, colony, home, project, def, p.length > 2 ? p[2] : "", p.length > 3 ? parse(p[3]) : 1);
            }
            default -> {
                return error("colonynations.project.not_found");
            }
        }
    }

    /** project:&lt;nation&gt;:&lt;type&gt;:&lt;share&gt;: an envoy carries the proposal to the nation's capital. */
    private Component propose(final ServerPlayer player, final Nation self, final IColony colony, final Settlement home, final String[] p)
    {
        final String uuid = player.getStringUUID();
        final Nation ai = p.length > 3 ? diplomacy.knownAi(p[1], uuid, self) : null;
        final ProjectDef def = p.length > 3 ? content().projects.get(p[2]) : null;
        final int share = p.length > 3 ? parse(p[3]) : -1;
        if (ai == null || def == null || !validShare(share) || Diplomacy.insight(ai, diplomacy.insightHolder(uuid, self, ai)) < Diplomacy.MET)
        {
            return error("colonynations.project.not_found");
        }
        final Settlement town = nearestTown(ai, home);
        if (town == null)
        {
            return error("colonynations.project.no_town", DiplomacyService.name(ai));
        }
        final Component status = diplomacy.sendEnvoy(player, self, home, ai, Envoy.Kind.PROJECT, def.id, town.id, share);
        final Envoy e = Envoys.onTheRoad(state(), self.id, ai.id);
        if (e != null && e.kind == Envoy.Kind.PROJECT && e.sentDay == day() && e.colonyId < 0)
        {
            e.colonyId = colony.getID();
            e.dimension = colony.getDimension().location().toString();
        }
        return status;
    }

    public static boolean validShare(final int share)
    {
        for (final int s : Projects.SHARES)
        {
            if (s == share)
            {
                return true;
            }
        }
        return false;
    }

    /** The AI nation's town with people nearest to the player's colony: where the project is built with. */
    Settlement nearestTown(final Nation ai, final Settlement home)
    {
        Settlement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (final String id : ai.settlements)
        {
            final Settlement s = state().settlement(id);
            if (s == null || s.playerOwned || s.state == SettlementState.RUIN || s.population <= 0)
            {
                continue;
            }
            final double d = DiplomacyService.distance(home, s);
            if (d < bestDistance)
            {
                best = s;
                bestDistance = d;
            }
        }
        return best;
    }

    /** The envoy with a proposal has arrived: the AI nation weighs it and agrees, counters or refuses. */
    void answer(final Envoy e, final Nation from, final Nation to, final long day)
    {
        final WorldState state = state();
        final Content content = content();
        final ProjectDef def = content.projects.get(e.treaty);
        if (def == null || !enabled())
        {
            diplomacy.tell(e.player, error("colonynations.project.not_found"));
            return;
        }
        Settlement home = e.colonyId >= 0 ? PlayerNations.find(state, e.dimension, e.colonyId) : null;
        if (home == null)
        {
            home = state.settlement(from.capital);
        }
        Settlement town = state.settlement(e.treatyId);
        if (town == null || town.state == SettlementState.RUIN || !to.id.equals(town.nation))
        {
            town = nearestTown(to, home);
        }
        if (town == null)
        {
            diplomacy.tell(e.player, error("colonynations.project.no_town", DiplomacyService.name(to)));
            return;
        }
        final Diplomacy.View v = Diplomacy.view(state, from, to, day);
        final Relation r = state.relation(from.id, to.id);
        // Government Phase 5 part 2: no new project with a faction one is at war with (it counts as an embargo).
        final boolean embargo = r != null && r.embargo || com.aexm.colonynations.war.Wars.atWar(state, from.id, to.id);
        final Projects.Evaluation ev = Projects.evaluate(to, def, e.amount, v.opinion(), v.trust(), embargo, content,
            DiplomacyService.aggressiveness(), Projects.context(state, content, from, to, day));
        final int colonyId = home != null && home.playerOwned ? home.colonyId : e.colonyId;
        final String dimension = home != null ? home.dimension : e.dimension;
        final int[] site = Projects.site(def, home, town);
        if (ev.accepted())
        {
            final JointProject p = Projects.agree(state, def, from.id, to.id, town.id, colonyId, dimension, e.player, e.playerName, e.amount, site, day,
                cap());
            Diplomacy.learn(to, e.player, Diplomacy.DEALT);
            diplomacy.tell(e.player, Component.translatable("colonynations.project.accepted", DiplomacyService.name(to), name(def.id),
                String.valueOf(e.amount), String.valueOf(p.fundingDeadlineDay - day)).withStyle(ChatFormatting.GREEN));
        }
        else if (ev.counterShare() > 0)
        {
            Projects.counter(state, def, from.id, to.id, town.id, colonyId, dimension, e.player, e.playerName, ev.counterShare(), site, day, cap());
            diplomacy.tell(e.player, Component.translatable("colonynations.project.countered", DiplomacyService.name(to), name(def.id),
                String.valueOf(ev.counterShare()), String.valueOf(Projects.OFFER_DAYS)).withStyle(ChatFormatting.YELLOW));
        }
        else
        {
            state.log(new LedgerEntry(day, from.id, to.id, "colonynations.ledger.project_refused", List.of(Ledger.nation(to.id), Ledger.project(def.id),
                Ledger.KEY + ev.reason())), cap());
            diplomacy.tell(e.player, Component.translatable("colonynations.project.refused", DiplomacyService.name(to), name(def.id),
                Component.translatable(ev.reason())).withStyle(ChatFormatting.RED));
        }
        service.markDirty();
    }

    // ------------------------------------------------------------------------------------------------ funding

    /** Units of a resource on the road to a project (FUND caravans not yet arrived). */
    double onTheRoad(final JointProject p, final String resource)
    {
        double sum = 0;
        for (final Caravan c : state().caravans)
        {
            if (c.kind != Caravan.Kind.FUND || !p.id.equals(c.project))
            {
                continue;
            }
            for (final Caravan.Cargo k : c.cargo)
            {
                final TradeGoodDef good = content().tradeGoods.get(k.good);
                if (good != null && resource.equals(good.resource))
                {
                    sum += k.units;
                }
            }
        }
        return sum;
    }

    boolean fundsOnTheRoad(final JointProject p)
    {
        for (final Caravan c : state().caravans)
        {
            if (c.kind == Caravan.Kind.FUND && p.id.equals(c.project))
            {
                return true;
            }
        }
        return false;
    }

    /** What the player still has to send of a resource: owed minus delivered minus on the road. */
    public double toSend(final ProjectDef def, final JointProject p, final String resource)
    {
        return Math.max(0, Projects.remaining(def, p, p.a, resource, Projects.alliance(state(), content(), p, day())) - onTheRoad(p, resource));
    }

    /** Units of a resource the warehouse holds, counted by value over every trade good of that resource. */
    public double warehouseUnits(final WarehouseStore store, final String resource)
    {
        double sum = 0;
        if (store == null)
        {
            return 0;
        }
        for (final String id : goodsOf(resource))
        {
            final TradeGoodDef good = content().tradeGoods.get(id);
            sum += Projects.unitsOf(good, store.count(new ItemStack(TradeService.item(good.item))));
        }
        return sum;
    }

    /** Trade goods of a resource, cheapest first (bulk goods such as cobblestone go before bricks). */
    List<String> goodsOf(final String resource)
    {
        final List<String> out = new ArrayList<>();
        for (final String id : trade.goods())
        {
            if (resource.equals(content().tradeGoods.get(id).resource))
            {
                out.add(id);
            }
        }
        return out;
    }

    /** One pick of goods worth {@code units}: item counts by good id, or null when the warehouse has too little. */
    Map<String, Integer> pick(final WarehouseStore store, final String resource, final double units, final boolean allOrNothing)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        double left = units;
        for (final String id : goodsOf(resource))
        {
            if (left <= 1e-6)
            {
                break;
            }
            final TradeGoodDef good = content().tradeGoods.get(id);
            final int have = store.count(new ItemStack(TradeService.item(good.item)));
            final int take = Math.min(have, Projects.itemsFor(good, left));
            if (take > 0)
            {
                out.put(id, take);
                left -= Projects.unitsOf(good, take);
            }
        }
        if (out.isEmpty() || allOrNothing && left > 1e-6)
        {
            return null;
        }
        return out;
    }

    /** Takes picked goods out of the warehouse; returns what was really taken (by good id). */
    Map<String, Integer> extract(final WarehouseStore store, final Map<String, Integer> pick)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (final var e : pick.entrySet())
        {
            final TradeGoodDef good = content().tradeGoods.get(e.getKey());
            final int got = WarehouseStore.total(store.extract(new ItemStack(TradeService.item(good.item)), e.getValue()));
            if (got > 0)
            {
                out.put(e.getKey(), got);
            }
        }
        return out;
    }

    private Component fund(final ServerPlayer player, final Nation self, final Nation ai, final IColony colony, final Settlement home,
                           final JointProject p, final ProjectDef def, final String resource, final int units)
    {
        if (p.stage != JointProject.Stage.FUNDING)
        {
            return error("colonynations.project.not_funding");
        }
        if (!def.cost.containsKey(resource) || units < 0)
        {
            return error("colonynations.project.not_found");
        }
        final Component resName = Component.translatable("colonynations.resource." + resource);
        final double owed = toSend(def, p, resource);
        if (owed <= 1e-6)
        {
            return error("colonynations.project.nothing_owed", resName);
        }
        final WarehouseStore store = trade.warehouse(colony);
        if (store == null)
        {
            return error("colonynations.trade.no_warehouse");
        }
        final double want = units == 0 ? owed : Math.min(units, owed);
        final Map<String, Integer> pick = pick(store, resource, want, false);
        if (pick == null)
        {
            return error("colonynations.project.no_goods", resName);
        }
        final Map<String, Integer> taken = extract(store, pick);
        if (taken.isEmpty())
        {
            return error("colonynations.project.no_goods", resName);
        }
        final long day = day();
        final String dimension = colony.getDimension().location().toString();
        final Caravan c = Caravans.send(state(), Caravan.Kind.FUND, p.town, p.b, self.id, colony.getID(), dimension, player.getStringUUID(),
            player.getGameProfile().getName(), siteDistance(home, p), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(),
            NationsConfig.CARAVAN_RISK_PER_1000.get(), trade.route(self, ai), trade.hostileLand(self, ai), rng.nextDouble(), day);
        c.project = p.id;
        double sent = 0;
        for (final var e : taken.entrySet())
        {
            final TradeGoodDef good = content().tradeGoods.get(e.getKey());
            final double u = Projects.unitsOf(good, e.getValue());
            Caravans.load(c, e.getKey(), good.item, e.getValue(), u);
            sent += u;
        }
        service.markDirty();
        return Component.translatable("colonynations.project.sent", TradeService.cargo(c), name(p.type), DiplomacyService.fmt(sent), resName,
            String.valueOf(c.arriveDay - day), TradeService.percent(c.risk)).withStyle(ChatFormatting.GREEN);
    }

    /** Blocks from the player's colony to the project's site (another dimension: the usual 5000). */
    static double siteDistance(final Settlement home, final JointProject p)
    {
        if (home == null || home.dimension == null || !home.dimension.equals(p.siteDimension))
        {
            return DiplomacyService.distance(null, null);
        }
        final double dx = home.x - p.siteX;
        final double dz = home.z - p.siteZ;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * A FUND caravan reached the site: the goods count toward the player's share. False when the project is no longer
     * collecting (the caller then unloads the goods back into the colony's warehouse).
     */
    boolean arrived(final Caravan c, final long day)
    {
        final WorldState state = state();
        final JointProject p = Projects.find(state, c.project);
        if (p == null || p.stage != JointProject.Stage.FUNDING)
        {
            if (c.waitingSince < 0)
            {
                diplomacy.tell(c.player, Component.translatable("colonynations.project.returned", TradeService.cargo(c)).withStyle(ChatFormatting.YELLOW));
            }
            return false;
        }
        final String load = Caravans.cargoArg(c);
        for (final Caravan.Cargo k : c.cargo)
        {
            final TradeGoodDef good = content().tradeGoods.get(k.good);
            if (good != null && k.count > 0)
            {
                Projects.credit(p, p.a, good.resource, k.units);
                p.delivered.merge(k.item, k.count, Integer::sum);
            }
        }
        state.caravans.remove(c);
        state.log(new LedgerEntry(day, p.a, p.b, "colonynations.ledger.project_delivered", List.of(load, Ledger.project(p.type))), cap());
        final ProjectDef def = content().projects.get(p.type);
        final double funded = def == null ? 0 : Funding.funded(def, p, p.a, Projects.alliance(state, content(), p, day));
        diplomacy.tell(c.player, Component.translatable("colonynations.project.delivered", TradeService.cargoText(load), name(p.type),
            String.valueOf(Math.round(funded * 100))).withStyle(ChatFormatting.GREEN));
        service.markDirty();
        return true;
    }

    // ------------------------------------------------------------------------------------------------ granary

    private Component draw(final ServerPlayer player, final Nation self, final Nation ai, final IColony colony, final Settlement home,
                           final JointProject p, final ProjectDef def, final String goodId, final int lots)
    {
        final TradeGoodDef good = content().tradeGoods.get(goodId);
        if (Projects.benefit(def, "famine_reserve") == null || !Projects.serves(state(), p, p.a) || good == null || !"food".equals(good.resource) || lots < 1
            || lots > 4 || TradeService.item(good.item) == Items.AIR)
        {
            return error("colonynations.project.not_found");
        }
        if (trade.warehouse(colony) == null)
        {
            return error("colonynations.trade.no_warehouse");
        }
        int items = 16 * lots;
        double units = Projects.unitsOf(good, items);
        if (units > p.reserve + 1e-9)
        {
            items = (int) Math.floor(p.reserve * 16.0 * Projects.referencePrice(Resource.FOOD) / good.basePrice + 1e-9);
            units = Projects.unitsOf(good, items);
        }
        if (items <= 0)
        {
            return error("colonynations.project.granary_empty");
        }
        Projects.draw(p, units);
        final long day = day();
        final Settlement town = state().settlement(p.town);
        final Caravan c = Caravans.send(state(), Caravan.Kind.BUY, p.town, p.b, self.id, colony.getID(), colony.getDimension().location().toString(),
            player.getStringUUID(), player.getGameProfile().getName(), DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(),
            NationsConfig.CARAVAN_RISK_PER_1000.get(), trade.route(self, ai), trade.hostileLand(self, ai), rng.nextDouble(), day);
        c.project = p.id;
        Caravans.load(c, goodId, good.item, items, units);
        service.markDirty();
        return Component.translatable("colonynations.project.drawn", String.valueOf(items), TradeService.itemName(good.item),
            String.valueOf(c.arriveDay - day)).withStyle(ChatFormatting.GREEN);
    }

    // ------------------------------------------------------------------------------------------------ the day

    void onNewDay(final long day)
    {
        if (!enabled())
        {
            return;
        }
        final WorldState state = state();
        final Content content = content();
        for (final Projects.Change ch : Projects.onNewDay(state, content, day, this::fundsOnTheRoad, cap()))
        {
            try
            {
                change(ch, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] project {} could not be handled", ch.project().id, e);
            }
        }
        Projects.syncModifiers(state, content, day);
        service.markDirty();
    }

    private void change(final Projects.Change ch, final long day)
    {
        final JointProject p = ch.project();
        final Nation ai = state().nation(p.b);
        final Component aiName = DiplomacyService.name(ai);
        final ProjectDef def = content().projects.get(p.type);
        switch (ch.event())
        {
            case OFFER_EXPIRED -> diplomacy.tell(p.player, Component.translatable("colonynations.project.offer_expired", aiName, name(p.type))
                .withStyle(ChatFormatting.YELLOW));
            case FUNDED -> diplomacy.tell(p.player, Component.translatable("colonynations.project.funded", name(p.type), aiName,
                String.valueOf(def == null ? 0 : def.buildDays)).withStyle(ChatFormatting.GREEN));
            case RENEGED_PLAYER -> diplomacy.tell(p.player, Component.translatable("colonynations.project.reneged", name(p.type), aiName,
                DiplomacyService.signed(Funding.RENEGE_TRUST), DiplomacyService.signed(Funding.RENEGE_OPINION)).withStyle(ChatFormatting.RED));
            case RENEGED_AI -> {
                refund(p, day);
                diplomacy.tell(p.player, Component.translatable("colonynations.project.reneged_ai", aiName, name(p.type)).withStyle(ChatFormatting.RED));
            }
            case COMPLETED -> {
                diplomacy.tell(p.player, Component.translatable("colonynations.project.complete", name(p.type), aiName).withStyle(ChatFormatting.GREEN));
                NeoForge.EVENT_BUS.post(new ProjectCompletedEvent(p.id, p.type, p.a, p.b));
                diplomacy.syncEffects();
            }
            case UPKEEP_DUE -> upkeep(p, def, aiName, day);
        }
    }

    /** The AI nation reneged: the player's delivered goods go back to the colony's warehouse by a safe caravan. */
    private void refund(final JointProject p, final long day)
    {
        if (p.delivered.isEmpty())
        {
            return;
        }
        final Nation self = state().nation(p.a);
        final Settlement home = self == null ? null : trade.home(self, p.colonyId, p.dimension);
        final Caravan c = Caravans.send(state(), Caravan.Kind.BUY, p.town, p.b, p.a, p.colonyId, p.dimension, p.player, p.playerName,
            siteDistance(home, p), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, false, 1, day);
        c.project = p.id;
        for (final var e : p.delivered.entrySet())
        {
            Caravans.load(c, goodIdOf(e.getKey()), e.getKey(), e.getValue(), 0);
        }
        p.delivered.clear();
    }

    private String goodIdOf(final String item)
    {
        for (final var e : content().tradeGoods.entrySet())
        {
            if (item.equals(e.getValue().item))
            {
                return e.getKey();
            }
        }
        return item;
    }

    /** A week's upkeep: the player's part leaves the warehouse (all of it or none), then the rules settle the week. */
    private void upkeep(final JointProject p, final ProjectDef def, final Component aiName, final long day)
    {
        final Map<String, Double> due = def == null ? Map.of() : Projects.upkeepShare(def, p, p.a);
        final IColony colony = TradeService.colony(p.colonyId, p.dimension);
        final WarehouseStore store = colony == null ? null : trade.warehouse(colony);
        boolean paid = store != null;
        final Map<String, Map<String, Integer>> picks = new LinkedHashMap<>();
        for (final var e : due.entrySet())
        {
            if (!paid || e.getValue() <= 1e-6)
            {
                continue;
            }
            final Map<String, Integer> pick = pick(store, e.getKey(), e.getValue(), true);
            if (pick == null)
            {
                paid = false;
            }
            else
            {
                picks.put(e.getKey(), pick);
            }
        }
        final MutableComponent taken = Component.empty();
        if (paid)
        {
            int n = 0;
            for (final Map<String, Integer> pick : picks.values())
            {
                for (final var e : extract(store, pick).entrySet())
                {
                    taken.append(n++ == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable("colonynations.trade.count_item",
                        String.valueOf(e.getValue()), TradeService.itemName(content().tradeGoods.get(e.getKey()).item)));
                }
            }
        }
        final Projects.Upkeep result = Projects.settleUpkeep(state(), content(), p, paid, day, cap());
        final String condition = String.valueOf(Math.round(p.condition * 100));
        final Component line = switch (result)
        {
            case PAID -> Component.translatable("colonynations.project.upkeep_paid", name(p.type), taken).withStyle(ChatFormatting.GRAY);
            case PLAYER_MISSED -> Component.translatable("colonynations.project.upkeep_missed_player", name(p.type), dueText(due), condition)
                .withStyle(ChatFormatting.RED);
            case AI_MISSED -> Component.translatable("colonynations.project.upkeep_missed_ai", aiName, name(p.type), condition)
                .withStyle(ChatFormatting.YELLOW);
            case BOTH_MISSED -> Component.translatable("colonynations.project.upkeep_missed_both", name(p.type), condition).withStyle(ChatFormatting.RED);
            case ABANDONED -> Component.translatable("colonynations.project.abandoned", name(p.type), aiName).withStyle(ChatFormatting.RED);
        };
        diplomacy.tell(p.player, line);
    }

    /** "4 Stone, 1 Wood" from units per resource. */
    static Component dueText(final Map<String, Double> due)
    {
        final MutableComponent out = Component.empty();
        int n = 0;
        for (final var e : due.entrySet())
        {
            out.append(n++ == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable("colonynations.gui.project_units",
                DiplomacyService.fmt(e.getValue()), Component.translatable("colonynations.resource." + e.getKey())));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ every minute

    void tick(final long ticks)
    {
        if (ticks % MINUTE != 0 || !enabled() || state().projects.isEmpty())
        {
            return;
        }
        try
        {
            researchBoost();
            raidWarnings();
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] project effects failed", e);
            }
        }
    }

    /**
     * Academy: research in the player nation's colonies goes {@code multiplier} times as fast. Every minute, the
     * progress MineColonies' researchers made since the last look is topped up by (multiplier - 1), never past the
     * last step (the researcher finishes it, so MineColonies' own completion runs).
     */
    void researchBoost()
    {
        final Map<String, Integer> now = new HashMap<>();
        for (final Settlement s : List.copyOf(state().settlements.values()))
        {
            if (!s.playerOwned || s.colonyId < 0 || s.nation == null)
            {
                continue;
            }
            final double m = Projects.research(state(), content(), s.nation);
            if (m <= 1 + 1e-9)
            {
                continue;
            }
            final IColony colony = TradeService.colony(s.colonyId, s.dimension);
            if (colony == null)
            {
                continue;
            }
            boolean dirty = false;
            for (final ILocalResearch r : colony.getResearchManager().getResearchTree().getResearchInProgress())
            {
                final String key = s.dimension + "|" + s.colonyId + "|" + r.getBranch() + "|" + r.getId();
                final int progress = r.getProgress();
                final Integer before = seenProgress.get(key);
                int after = progress;
                if (before != null && progress > before)
                {
                    final double extra = (progress - before) * (m - 1) + carry.getOrDefault(key, 0.0);
                    final int add = (int) Math.floor(extra);
                    carry.put(key, extra - add);
                    final IGlobalResearchBranch branch = IGlobalResearchTree.getInstance().getBranchData(r.getBranch());
                    final int last = branch == null ? progress : branch.getBaseTime(r.getDepth()) - 1;
                    after = Math.max(progress, Math.min(progress + add, last));
                    if (after > progress)
                    {
                        r.setProgress(after);
                        dirty = true;
                    }
                }
                now.put(key, after);
            }
            if (dirty)
            {
                colony.getResearchManager().markDirty();
            }
        }
        carry.keySet().retainAll(now.keySet());
        seenProgress = now;
    }

    /** Watchtower line: on a day MineColonies has planned a raid for tonight, the colony's owner is warned once. */
    void raidWarnings()
    {
        final long worldDay = service.server().overworld().getDayTime() / 24000L;
        for (final Settlement s : List.copyOf(state().settlements.values()))
        {
            if (!s.playerOwned || s.colonyId < 0 || s.nation == null || !Projects.raidWarning(state(), content(), s.nation, s.colonyId))
            {
                continue;
            }
            final IColony colony = TradeService.colony(s.colonyId, s.dimension);
            final String key = s.dimension + "|" + s.colonyId;
            if (colony == null || !colony.getRaiderManager().willRaidTonight() || Long.valueOf(worldDay).equals(warned.get(key)))
            {
                continue;
            }
            warned.put(key, worldDay);
            final UUID owner = colony.getPermissions().getOwner();
            final Component line = Component.translatable("colonynations.project.raid_warning", colony.getName()).withStyle(ChatFormatting.GOLD);
            if (owner != null)
            {
                diplomacy.tell(owner.toString(), line);
            }
            for (final JointProject p : state().projects)
            {
                if (p.colonyId == s.colonyId && p.player != null && (owner == null || !p.player.equals(owner.toString())))
                {
                    diplomacy.tell(p.player, line);
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ admin

    /** {@code /colonynations projects}: every joint project. */
    public List<Component> adminList()
    {
        final List<Component> out = new ArrayList<>();
        final long day = day();
        for (final JointProject p : state().projects)
        {
            final ProjectDef def = content().projects.get(p.type);
            final boolean alliance = Projects.alliance(state(), content(), p, day);
            out.add(Component.translatable("colonynations.command.projects.line", p.id, name(p.type), p.stage.name().toLowerCase(Locale.ROOT),
                DiplomacyService.name(state().nation(p.a)), DiplomacyService.name(state().nation(p.b)), String.valueOf(Math.round(p.shareA * 100)),
                String.valueOf(def == null ? 0 : Math.round(Funding.funded(def, p, p.a, alliance) * 100)),
                String.valueOf(def == null ? 0 : Math.round(Funding.funded(def, p, p.b, alliance) * 100)),
                String.valueOf(Math.round(p.condition * 100)), String.valueOf(p.siteX), String.valueOf(p.siteZ)));
        }
        if (out.isEmpty())
        {
            out.add(Component.translatable("colonynations.command.projects.none"));
        }
        return out;
    }

    /** {@code /colonynations projects fund <id>}: test helper, the player's share counts as delivered. */
    public Component adminFund(final String id)
    {
        final JointProject p = Projects.find(state(), id);
        final ProjectDef def = p == null ? null : content().projects.get(p.type);
        if (def == null || p.stage != JointProject.Stage.FUNDING)
        {
            return error("colonynations.project.not_funding");
        }
        final boolean alliance = Projects.alliance(state(), content(), p, day());
        for (final String r : def.cost.keySet())
        {
            Projects.credit(p, p.a, r, Projects.remaining(def, p, p.a, r, alliance));
        }
        service.markDirty();
        return Component.translatable("colonynations.command.projects.funded", p.id);
    }

    /** {@code /colonynations projects finish <id>}: test helper, a building project finishes at the next new day. */
    public Component adminFinish(final String id)
    {
        final JointProject p = Projects.find(state(), id);
        final ProjectDef def = p == null ? null : content().projects.get(p.type);
        if (def == null || p.stage != JointProject.Stage.BUILDING)
        {
            return error("colonynations.project.not_found");
        }
        p.buildStartDay = day() + 1 - Math.max(1, def.buildDays);
        service.markDirty();
        return Component.translatable("colonynations.command.projects.finished", p.id);
    }

    // ------------------------------------------------------------------------------------------------ text

    static Component name(final String type)
    {
        return Component.translatable("colonynations.project." + type);
    }

    private static int parse(final String s)
    {
        try
        {
            return Integer.parseInt(s);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }

    private static Component error(final String key, final Object... args)
    {
        return Component.translatable(key, args).withStyle(ChatFormatting.RED);
    }
}
