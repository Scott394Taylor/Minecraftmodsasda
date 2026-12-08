package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.faction.Network;
import com.aexm.colonynations.government.LeaderLines;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.FactionListViewPayload;
import com.aexm.colonynations.network.FactionPortrait;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.network.RequestFactionDetailPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.perception.Estimate;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.Strength;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Factions module 02, Phase 2: what the Faction panel shows (spec 02 section 5; docs/factions/design.md section 11).
 * Everything is built here on the server; the client only lays it out. Every packet goes through
 * {@link FactionDirectory}: a faction the player has not met is never listed, and a detail request for one answers
 * "unknown" without its name. How much is shown follows the player's insight (the Nations page's rules,
 * docs/12-phase-3.md): heard of = name and roughly where its capital is; met = leader, government, culture,
 * settlements, standing, treaties; dealt with = character and council. The player's own faction is shown exactly.
 */
public final class FactionPanelService
{
    public static final List<String> FOREIGN_TABS = List.of("overview", "settlements", "statistics", "economy", "relations", "diplomacy");
    /** Action prefix of the audience's buttons on the Diplomacy tab. */
    private static final String AUDIENCE = "audience:";
    public static final List<String> OWN_TABS = List.of("overview", "settlements", "statistics", "economy", "relations", "members");
    /** {@link #OWN_TABS} without "members" while {@code factions.multiplayer} is off (single-player audit SP-1). */
    private static final List<String> OWN_TABS_SINGLE = OWN_TABS.stream().filter(t -> !"members".equals(t)).toList();

    /** The own faction's tabs: the Members tab only while {@code factions.multiplayer} is on (single-player audit SP-1). */
    public static List<String> ownTabs()
    {
        return com.aexm.colonynations.faction.Factions.multiplayer ? OWN_TABS : OWN_TABS_SINGLE;
    }
    private static final int HISTORY_ROWS = 6;

    private final NationsService service;

    FactionPanelService(final NationsService service)
    {
        this.service = service;
    }

    private WorldState state()
    {
        return service.state();
    }

    public static boolean enabled()
    {
        return NationsConfig.factions() && NationsConfig.FACTION_PANEL.get();
    }

    // ------------------------------------------------------------------------------------------------ packets

    public static void onListRequest(final ServerPlayer player)
    {
        NationsService.current().ifPresent(svc -> {
            try
            {
                PacketDistributor.sendToPlayer(player, svc.panel().list(player.getStringUUID()));
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] Faction panel list failed", e);
            }
        });
    }

    public static void onDetailRequest(final ServerPlayer player, final RequestFactionDetailPayload request)
    {
        NationsService.current().ifPresent(svc -> {
            try
            {
                PacketDistributor.sendToPlayer(player, svc.panel().detail(player.getStringUUID(), player, request.factionId(), request.action()));
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] Faction panel detail failed", e);
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ list

    /** The cards for {@code uuid}: their own faction first (if any), then every faction they have met. */
    public FactionListViewPayload list(final String uuid)
    {
        if (!enabled())
        {
            return new FactionListViewPayload("", List.of(), Component.translatable("colonynations.panel.off"));
        }
        final WorldState state = state();
        final Nation own = Factions.factionOf(state, uuid);
        final List<FactionListViewPayload.Card> cards = new ArrayList<>();
        final List<Nation> met = FactionDirectory.visible(state, uuid);
        final Map<String, Estimate> estimates = cardEstimates(uuid, own, met);
        if (own != null)
        {
            cards.add(card(uuid, own, own, estimates));
        }
        for (final Nation n : met)
        {
            if (cards.size() >= FactionListViewPayload.MAX_CARDS)
            {
                break;
            }
            cards.add(card(uuid, own, n, estimates));
        }
        final Component status = met.isEmpty() ? Component.translatable("colonynations.panel.none_met")
            : Component.translatable("colonynations.panel.count", String.valueOf(met.size()));
        return new FactionListViewPayload(own == null ? "" : own.id, cards, status);
    }

    /**
     * Balance of Power Phase 2: the number the list's "Power" sort uses (design section 10.4): the BoP estimate's middle
     * for factions the player has met (exact for the own faction and, with {@code power.alliesSeeExact}, allies), so the
     * sorted list is the world ranking by the player's own estimates. Empty when power or threat is off.
     */
    private Map<String, Estimate> cardEstimates(final String uuid, final Nation own, final List<Nation> met)
    {
        if (!NationsConfig.POWER.get() || !NationsConfig.POWER_THREAT.get())
        {
            return Map.of();
        }
        final List<String> ids = new ArrayList<>();
        if (own != null)
        {
            ids.add(own.id);
        }
        for (final Nation n : met)
        {
            if (FactionDirectory.insight(state(), n, uuid) >= Diplomacy.MET)
            {
                ids.add(n.id);
            }
        }
        return service.power().estimates(own == null ? null : own.id, ids);
    }

    FactionListViewPayload.Card card(final String uuid, final Nation own, final Nation n, final Map<String, Estimate> estimates)
    {
        final WorldState state = state();
        final long day = state.day;
        final int insight = FactionDirectory.insight(state, n, uuid);
        final boolean mine = n == own;
        final boolean met = mine || insight >= Diplomacy.MET;
        final boolean pinned = FactionDirectory.pinned(state, uuid, n.id);
        final MutableComponent name = Component.empty();
        if (pinned)
        {
            name.append(Component.literal("★ ").withStyle(ChatFormatting.GOLD));
        }
        name.append(DiplomacyService.name(n).copy().withStyle(s -> s.withColor(TextColor.fromRgb(color(n))).withBold(true)));
        final Component leader = met ? leaderLine(n) : Component.translatable("colonynations.panel.leader_unknown");
        final Component identity = met
            ? Component.translatable("colonynations.panel.identity", government(n), n.isAi() ? DiplomacyService.culture(n) : unknown(), unknown())
            : Component.translatable("colonynations.panel.heard_of");
        final int strength = FactionDirectory.strength(state, n);
        final Component power = met ? strengthText(strength, mine) : unknown();
        Component relation;
        double opinion = Double.NaN;
        if (mine)
        {
            relation = Component.translatable("colonynations.panel.own_card", String.valueOf(n.members.size()),
                String.valueOf(Factions.holdings(state, n).size()), power);
        }
        else if (met && own != null)
        {
            final Diplomacy.View v = Diplomacy.view(state, own, n, day);
            opinion = v.opinion();
            relation = Component.translatable("colonynations.panel.relation", NationsViews.standingText(v.standing()), DiplomacyService.fmt(v.opinion()),
                treatyList(own, n, day), power);
        }
        else
        {
            relation = Component.translatable("colonynations.panel.relation_unknown", power);
        }
        final double distance = met ? FactionDirectory.distance(FactionDirectory.home(state, uuid), state.settlement(n.capital)) : -1;
        final double sortPower;
        if (!NationsConfig.POWER.get() || !NationsConfig.POWER_THREAT.get())
        {
            sortPower = met ? strength : -1;
        }
        else
        {
            final Estimate e = met ? estimates.get(n.id) : null;
            final boolean exact = mayKnowPower(state, own, n, mine, NationsConfig.POWER_ALLIES_EXACT.get());
            final com.aexm.colonynations.power.PowerRecord rec = state.power.get(n.id);
            sortPower = exact && rec != null && rec.day >= 0 ? rec.bop : e == null ? -1 : e.bop().mid();
        }
        return new FactionListViewPayload.Card(n.id, name, leader, identity, relation, mine ? Diplomacy.TRUSTED : insight, pinned,
            sortPower, opinion, distance, portrait(n, met));
    }

    // ------------------------------------------------------------------------------------------------ detail

    /** One tab of a faction's detail view, or an action ("pin", "map:&lt;id&gt;") followed by the tab it belongs to. */
    public FactionDetailViewPayload detail(final String uuid, final ServerPlayer player, final String factionId, final String action)
    {
        final WorldState state = state();
        final Nation n = state.nation(factionId);
        if (!enabled() || n == null || !FactionDirectory.mayView(state, n, uuid))
        {
            // Never say anything about a faction the player has not met, not even its name.
            return new FactionDetailViewPayload(factionId == null ? "" : factionId, "overview", List.of(),
                Component.translatable("colonynations.panel.unknown_faction"), FactionPortrait.banner(0x808080),
                List.of(Row.line(Component.translatable(enabled() ? "colonynations.panel.not_met" : "colonynations.panel.off"))),
                Component.empty());
        }
        final Nation own = Factions.factionOf(state, uuid);
        final boolean mine = n == own;
        final List<String> tabs = mine ? ownTabs() : FOREIGN_TABS;
        String tab = action == null ? "overview" : action;
        Component status = Component.empty();
        if ("pin".equals(tab))
        {
            final boolean now = FactionDirectory.togglePin(state, uuid, n.id);
            service.markDirty();
            status = Component.translatable(now ? "colonynations.panel.pinned" : "colonynations.panel.unpinned", DiplomacyService.name(n));
            tab = "overview";
        }
        else if (tab.startsWith("map:"))
        {
            status = showOnMap(uuid, player, n, tab.substring(4));
            tab = "settlements";
        }
        else if (tab.startsWith(AUDIENCE))
        {
            status = audience(player, uuid, own, n, tab.substring(AUDIENCE.length()));
            tab = "diplomacy";
        }
        else if (tab.startsWith(CapitalService.ACTION))
        {
            // Capitals (spec 08, design 3.2): the Sovereign's capital choice, checked again in Capitals.checkSelect.
            final String sub = tab.substring(CapitalService.ACTION.length());
            status = mine ? CapitalService.panelAction(service, player, uuid, sub)
                : Component.translatable("colonynations.capital.select.not_own");
            tab = CapitalService.panelTab(sub);
        }
        else if (tab.startsWith(WarRoom.PREFIX))
        {
            // Government Phase 5: War Room actions, checked again in WarService.act (Sovereign, this faction, the rules).
            status = mine ? Component.translatable("colonynations.war.refused.invalid")
                : service.wars().act(player, uuid, own, n, tab.substring(WarRoom.PREFIX.length()));
            tab = "diplomacy";
        }
        // Capitals Phase 5 part 3: the own faction's capital page is not a tab button (reached from the capital's row).
        if (!tabs.contains(tab) && !(mine && CoreViews.TAB.equals(tab)))
        {
            tab = "overview";
        }
        final int insight = mine ? Diplomacy.TRUSTED : FactionDirectory.insight(state, n, uuid);
        final List<Row> rows = new ArrayList<>();
        if (!mine && insight < Diplomacy.MET)
        {
            heardOnly(rows, uuid, n);
        }
        else
        {
            switch (tab)
            {
                case "settlements" -> settlements(rows, uuid, n, mine);
                case "statistics" -> statistics(rows, uuid, own, n, mine);
                case "economy" -> economy(rows, own, n, mine, insight);
                case "relations" -> relations(rows, uuid, own, n, mine);
                case "diplomacy" -> diplomacy(rows, player, uuid, own, n);
                case "members" -> members(rows, n);
                case CoreViews.TAB -> CapitalService.capitalPage(service, rows, uuid, n);
                default -> overview(rows, own, n, mine, insight);
            }
        }
        final MutableComponent title = DiplomacyService.name(n).copy().withStyle(s -> s.withColor(TextColor.fromRgb(color(n))));
        if (FactionDirectory.pinned(state, uuid, n.id))
        {
            title.append(Component.literal(" ★").withStyle(ChatFormatting.GOLD));
        }
        return new FactionDetailViewPayload(n.id, tab, tabs, title, portrait(n, mine || insight >= Diplomacy.MET), cap(rows), status);
    }

    private static List<Row> cap(final List<Row> rows)
    {
        return rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS);
    }

    private void heardOnly(final List<Row> rows, final String uuid, final Nation n)
    {
        rows.add(Row.line(Component.translatable("colonynations.panel.heard_only")));
        final Settlement cap = state().settlement(n.capital);
        if (cap != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.capital_near", location(uuid, cap))));
        }
    }

    private void overview(final List<Row> rows, final Nation own, final Nation n, final boolean mine, final int insight)
    {
        final WorldState state = state();
        rows.add(Row.line(Component.translatable("colonynations.panel.leader_header"), NationsViewPayload.HEADER));
        rows.add(Row.line(leaderLine(n)));
        if (n.isAi() && n.successions > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.leader_since", String.valueOf(n.leaderSince))));
        }
        if (n.isAi())
        {
            service.governments().foreignRows(rows, n, insight >= Diplomacy.DEALT);
            if (insight >= Diplomacy.DEALT && !n.personalities.isEmpty())
            {
                final MutableComponent traits = Component.empty();
                for (int i = 0; i < n.personalities.size(); i++)
                {
                    traits.append(i == 0 ? Component.empty() : Component.literal(", "))
                        .append(Component.translatable("colonynations.personality." + n.personalities.get(i)));
                }
                rows.add(Row.line(Component.translatable("colonynations.gui.traits", traits)));
            }
            else
            {
                rows.add(Row.line(Component.translatable("colonynations.gui.traits_unknown")));
            }
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.government", government(n))));
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.culture", n.isAi() ? DiplomacyService.culture(n) : unknown())));
        rows.add(Row.line(Component.translatable("colonynations.panel.religion", religion(state, n))));
        final Component clergy = clergy(state, n);
        if (clergy != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.clergy", clergy)));
        }
        goals(rows, own, n, insight);
        // Capitals (spec 08, design 9.1): crown and the capital's own designation day.
        rows.add(Row.line(CapitalService.overviewLine(service, n)));

        rows.add(Row.line(Component.translatable("colonynations.panel.bop_header"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.panel.bop_military", strengthText(FactionDirectory.strength(state, n), mine))));
        rows.add(Row.line(Component.translatable("colonynations.panel.bop_diplomacy", unknown())));
        rows.add(Row.line(Component.translatable("colonynations.panel.bop_economy", unknown())));

        if (!n.history.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.history_header"), NationsViewPayload.HEADER));
            // Council decisions show only with diplomatic insight (spec 01 section 3.2).
            final boolean councils = mine || insight >= Diplomacy.DEALT;
            int shown = 0;
            for (int i = n.history.size() - 1; i >= 0 && shown < HISTORY_ROWS; i--)
            {
                final FactionEvent e = n.history.get(i);
                if (!councils && FactionEvent.COUNCIL.equals(e.type))
                {
                    continue;
                }
                rows.add(Row.line(historyLine(n, e)));
                shown++;
            }
        }
    }

    private void settlements(final List<Row> rows, final String uuid, final Nation n, final boolean mine)
    {
        final WorldState state = state();
        CapitalService.selectionRows(service, rows, uuid, n, mine);
        for (final Settlement s : Factions.holdings(state, n))
        {
            final boolean capital = s.id.equals(n.capital);
            final boolean seen = mine || FactionDirectory.visited(state, s, uuid);
            final Component pop = mine ? Component.literal(String.valueOf(s.population))
                : Component.translatable("colonynations.panel.about", String.valueOf(FactionDirectory.shownPopulation(s.population, false)));
            final Component text = Component.translatable("colonynations.panel.settlement_row", Component.literal(s.name).withStyle(ChatFormatting.BOLD),
                Component.translatable(capital ? "colonynations.panel.kind.capital"
                    : com.aexm.colonynations.outpost.Outposts.isOutpost(s) ? "colonynations.panel.kind.outpost" : "colonynations.panel.kind.settlement"),
                Component.translatable("colonynations.tier." + s.tier.name().toLowerCase(Locale.ROOT)), pop,
                Component.translatable("colonynations.strength." + Strength.rank(Strength.of(s)).name().toLowerCase(Locale.ROOT)),
                location(uuid, s));
            rows.add(new Row(text, "map:" + s.id, Component.translatable("colonynations.panel.map"), capital ? NationsViewPayload.GOOD
                : NationsViewPayload.PLAIN));
            CapitalService.settlementRows(service, rows, n, s, mine);
            OutpostService.settlementRows(service, rows, s);
            if (seen)
            {
                rows.add(Row.line(Component.translatable("colonynations.panel.buildings", String.valueOf(s.buildings.size()),
                    String.valueOf(Math.max(0, s.levelOf("townhall"))))));
            }
            if (mine)
            {
                networkRow(rows, n, s);
            }
            else if (seen && s.role != null)
            {
                rows.add(Row.line(Component.translatable("colonynations.panel.role_row", role(s.role))));
            }
        }
        if (mine)
        {
            routes(rows, n);
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.settlements_note")));
    }

    /** Own faction only (spec 02 section 5.2, "the network view"): connectivity, role, knowledge, reinforcement, cut-off. */
    private void networkRow(final List<Row> rows, final Nation n, final Settlement s)
    {
        if (!NationsConfig.network())
        {
            return;
        }
        if (s.connectivity < 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.network_unmeasured")));
            return;
        }
        if (s.cutOff)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.network_cut_off", String.valueOf(s.cutOffDays)), NationsViewPayload.WARN));
            return;
        }
        final double reinforcement = Network.reinforcement(state(), service.content(), n, s, NationsConfig.networkSettings(), state().day);
        rows.add(Row.line(Component.translatable("colonynations.panel.network_row", DiplomacyService.fmt(s.connectivity), role(s.role),
            DiplomacyService.fmt(100 * s.knowledgeBonus), DiplomacyService.fmt(reinforcement))));
    }

    private static Component role(final String role)
    {
        return Component.translatable(role == null ? "colonynations.role.none" : "colonynations.role." + role);
    }

    private void routes(final List<Row> rows, final Nation n)
    {
        if (!NationsConfig.network())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.network_off")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.routes_header"), NationsViewPayload.HEADER));
        if (n.roads.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.route_none")));
            return;
        }
        final long day = state().day;
        for (final FactionRoad r : n.roads)
        {
            final Settlement a = state().settlement(r.a);
            final Settlement b = state().settlement(r.b);
            final String an = a == null ? r.a : a.name;
            final String bn = b == null ? r.b : b.name;
            rows.add(r.open(day) ? Row.line(Component.translatable("colonynations.panel.route_open", an, bn, String.valueOf(r.doneDay)), NationsViewPayload.GOOD)
                : Row.line(Component.translatable("colonynations.panel.route_building", an, bn, String.valueOf(r.doneDay))));
        }
    }

    private void statistics(final List<Row> rows, final String uuid, final Nation own, final Nation n, final boolean mine)
    {
        final WorldState state = state();
        final int pop = FactionDirectory.population(state, n);
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_population", mine ? Component.literal(String.valueOf(pop))
            : Component.translatable("colonynations.panel.about", String.valueOf(FactionDirectory.shownPopulation(pop, false))))));
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_settlements", String.valueOf(Factions.holdings(state, n).size()),
            String.valueOf(com.aexm.colonynations.outpost.Outposts.outposts(state, n).size()))));
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_territory", unknown())));
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_treasury", funds(n, mine,
            mine ? Diplomacy.TRUSTED : FactionDirectory.insight(state, n, uuid)))));
        if (!mine)
        {
            final Relation r = own == null ? null : state.relation(own.id, n.id);
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_trade", r == null ? "0" : DiplomacyService.fmt(r.tradeVolume))));
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_military", strengthText(FactionDirectory.strength(state, n), mine))));
        power(rows, uuid, own, n, mine);
        if (mine && NationsConfig.network())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_network_header"), NationsViewPayload.HEADER));
            final Network.Stats net = n.network;
            if (net == null || net.day < 0)
            {
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_network_none")));
            }
            else
            {
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_roads", String.valueOf(net.roads))));
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_freight", DiplomacyService.fmt(net.freight))));
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_migrants", String.valueOf(net.migrants))));
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_cut_off", String.valueOf(net.cutOff)),
                    net.cutOff > 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_knowledge", String.valueOf(net.knowledge))));
            }
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.stats_note_network")));
    }

    /**
     * Balance of Power (spec 04 section 5; docs/power/design.md sections 7 and 10.4): score, rank, trend and the three
     * pillar bars, exact for the player's own faction and, with config {@code power.alliesSeeExact}, for Alliance
     * partners. Any other faction shows only the estimate the player's faction's intelligence allows (Phase 2), so only
     * estimates reach the client. The own faction also gets its threat list and the world ranking by its estimates.
     */
    private void power(final List<Row> rows, final String uuid, final Nation own, final Nation n, final boolean mine)
    {
        if (!NationsConfig.POWER.get())
        {
            return;
        }
        final WorldState state = state();
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_header"), NationsViewPayload.HEADER));
        if (!mayKnowPower(state, own, n, mine, NationsConfig.POWER_ALLIES_EXACT.get()))
        {
            final Estimate e = NationsConfig.POWER_THREAT.get() ? service.power().estimate(own == null ? null : own.id, n.id) : null;
            if (e == null)
            {
                rows.add(Row.line(Component.translatable(NationsConfig.POWER_THREAT.get() ? "colonynations.panel.stat_power_none"
                    : "colonynations.panel.stat_power_hidden")));
                return;
            }
            estimateRows(rows, e, state.power.get(n.id));
            return;
        }
        final com.aexm.colonynations.power.PowerRecord r = state.power.get(n.id);
        if (r == null || r.day < 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_none")));
            return;
        }
        final com.aexm.colonynations.data.BopWeightsDef.Trend t = service.content().bopWeights().trend;
        final String trend = r.trendId(t.days, t.threshold);
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_power", one(r.bop), String.valueOf(r.rank), String.valueOf(r.of),
            Component.translatable("colonynations.power.trend." + trend), signed(r.trend(t.days)), String.valueOf(r.trendDays(t.days))),
            "rising".equals(trend) ? NationsViewPayload.GOOD : "falling".equals(trend) ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        for (final com.aexm.colonynations.power.Pillar p : com.aexm.colonynations.power.Pillar.values())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_pillar", Component.translatable("colonynations.power." + p.id()),
                bar(r.pillar(p)), one(r.pillar(p)), one(r.latent(p)), one(r.mobilized(p)))));
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_note")));
        if (mine && NationsConfig.POWER_THREAT.get())
        {
            threatRows(rows, n);
            if (NationsConfig.POWER_STRATEGIES.get())
            {
                stanceRows(rows, uuid, n);
            }
            rankingRows(rows, uuid, n);
        }
    }

    /** A foreign faction's power as an estimate (design section 10.4): middle, range, the intelligence behind it. */
    private void estimateRows(final List<Row> rows, final Estimate e, final com.aexm.colonynations.power.PowerRecord r)
    {
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_estimate", one(e.bop().mid()), one(e.bop().low()),
            one(e.bop().high()), Component.translatable("colonynations.power.intel." + e.intel().id()), percent(e.band()))));
        for (final com.aexm.colonynations.power.Pillar p : com.aexm.colonynations.power.Pillar.values())
        {
            final Estimate.Range range = switch (p)
            {
                case MILITARY -> e.military();
                case DIPLOMACY -> e.diplomacy();
                case ECONOMICS -> e.economics();
            };
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_estimate_pillar", Component.translatable("colonynations.power." + p.id()),
                bar(range.mid()), one(range.mid()), one(range.low()), one(range.high()))));
        }
        // the trend is shown from trade-agreement intelligence up (design section 10.4, D-P15)
        if (r != null && e.intel().ordinal() >= Intel.TRADE.ordinal())
        {
            final com.aexm.colonynations.data.BopWeightsDef.Trend t = service.content().bopWeights().trend;
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_estimate_trend",
                Component.translatable("colonynations.power.trend." + r.trendId(t.days, t.threshold)))));
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_power_estimate_note")));
    }

    /** The own faction's threat list (spec 04 section 5 "Own-faction view"; design section 11.6). */
    private void threatRows(final List<Row> rows, final Nation own)
    {
        final WorldState state = state();
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_threat_header"), NationsViewPayload.HEADER));
        final List<ThreatRecord> list = ThreatDay.of(state, own.id);
        if (list.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_threat_none")));
            return;
        }
        final int top = Math.max(1, service.content().threat().store.top);
        for (int i = 0; i < list.size() && i < top; i++)
        {
            final ThreatRecord r = list.get(i);
            final Nation src = state.nation(r.source);
            if (src == null)
            {
                continue;
            }
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_threat", DiplomacyService.name(src), whole(r.threat),
                Component.translatable("colonynations.power.threat." + r.level)), r.level >= 1 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_threat_parts", whole(r.power), whole(r.proximity), whole(r.offense),
                whole(r.intent))));
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_threat_why", reasons(r.reasons))));
        }
    }

    /**
     * How other factions respond to the player's faction (spec 04 Phase 3; design section 12.5): the strategy each known
     * AI faction follows toward it. Which strategy is shown only from trade-agreement intelligence up (D-P22), the same
     * level that reveals a trend; below that the row says only that a response was chosen.
     */
    private void stanceRows(final List<Row> rows, final String uuid, final Nation own)
    {
        final WorldState state = state();
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_stance_header"), NationsViewPayload.HEADER));
        int shown = 0;
        for (final com.aexm.colonynations.power.strategy.StrategyRecord r : com.aexm.colonynations.power.strategy.StrategyDay.toward(state, own.id))
        {
            final Nation obs = state.nation(r.observer);
            if (obs == null || r.strategy() == null || FactionDirectory.insight(state, obs, uuid) < Diplomacy.MET)
            {
                continue;
            }
            if (++shown > STANCE_ROWS)
            {
                break;
            }
            final Estimate e = service.power().estimate(own.id, obs.id);
            if (e == null || e.intel().ordinal() < Intel.TRADE.ordinal())
            {
                rows.add(Row.line(Component.translatable("colonynations.panel.stat_stance_hidden", DiplomacyService.name(obs))));
                continue;
            }
            final String phrase = r.protector ? "colonynations.power.strategy.protector.toward"
                : "colonynations.power.strategy." + r.strategy + ".toward";
            final boolean hostile = r.strategy() == com.aexm.colonynations.power.strategy.Strategy.OPPORTUNIST
                || r.strategy() == com.aexm.colonynations.power.strategy.Strategy.HEGEMONIC
                || r.strategy() == com.aexm.colonynations.power.strategy.Strategy.BALANCE && !r.protector;
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_stance", DiplomacyService.name(obs), Component.translatable(phrase),
                String.valueOf(r.sinceDay)), hostile ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        }
        // Phase 3b (design section 13.9): coalitions balancing against the player's faction, by the members it has met
        if (com.aexm.colonynations.power.strategy.StrategyEffects.enabled)
        {
            for (final com.aexm.colonynations.power.strategy.Coalition c : com.aexm.colonynations.power.strategy.Coalitions.against(state, own.id))
            {
                final MutableComponent names = Component.empty();
                int known = 0;
                for (final String m : c.members)
                {
                    final Nation member = state.nation(m);
                    if (member != null && FactionDirectory.insight(state, member, uuid) >= Diplomacy.MET)
                    {
                        names.append(known++ == 0 ? Component.empty() : Component.literal(", ")).append(DiplomacyService.name(member));
                    }
                }
                if (known == 0)
                {
                    continue;
                }
                shown++;
                final int unknown = c.members.size() - known;
                rows.add(Row.line(unknown == 0
                    ? Component.translatable("colonynations.panel.stat_coalition", names, String.valueOf(c.formedDay))
                    : Component.translatable("colonynations.panel.stat_coalition_more", names, String.valueOf(unknown), String.valueOf(c.formedDay)),
                    NationsViewPayload.WARN));
            }
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.stat_stance_none")));
        }
    }

    /** Rows of the stance block at most. */
    static final int STANCE_ROWS = 5;

    /** Reason ids as one line: "aims at Territorial Expansion, attacked you lately". */
    public static Component reasons(final List<String> ids)
    {
        if (ids == null || ids.isEmpty())
        {
            return Component.translatable("colonynations.power.reason.none");
        }
        final MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++)
        {
            final String id = ids.get(i);
            out.append(i == 0 ? Component.empty() : Component.literal(", "));
            out.append(id.startsWith("goal:") ? Component.translatable("colonynations.power.reason.goal", Component.translatable("colonynations.goal."
                + id.substring(5))) : Component.translatable("colonynations.power.reason." + id));
        }
        return out;
    }

    /** All met factions and the own one, by the middle of the player's estimates (spec 04 section 5 "World ranking"). */
    private void rankingRows(final List<Row> rows, final String uuid, final Nation own)
    {
        final WorldState state = state();
        final List<String> ids = new ArrayList<>();
        ids.add(own.id);
        for (final Nation o : FactionDirectory.visible(state, uuid))
        {
            if (o != own && FactionDirectory.insight(state, o, uuid) >= Diplomacy.MET)
            {
                ids.add(o.id);
            }
        }
        final Map<String, Estimate> est = service.power().estimates(own.id, ids);
        if (est.size() < 2)
        {
            return;
        }
        final boolean allies = NationsConfig.POWER_ALLIES_EXACT.get();
        final List<Map.Entry<String, Estimate>> sorted = new ArrayList<>(est.entrySet());
        sorted.sort(java.util.Comparator.comparingDouble((Map.Entry<String, Estimate> e) -> -shownMid(state, own, e.getKey(), e.getValue(), allies))
            .thenComparing(Map.Entry::getKey));
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_ranking_header"), NationsViewPayload.HEADER));
        int place = 0;
        for (final Map.Entry<String, Estimate> e : sorted)
        {
            if (++place > RANKING_ROWS)
            {
                break;
            }
            final Nation o = state.nation(e.getKey());
            if (o == null)
            {
                continue;
            }
            final Estimate x = e.getValue();
            final boolean exact = mayKnowPower(state, own, o, o == own, allies);
            rows.add(exact ? Row.line(Component.translatable("colonynations.panel.stat_ranking_exact", String.valueOf(place), DiplomacyService.name(o),
                    one(shownMid(state, own, o.id, x, allies))), o == own ? NationsViewPayload.GOOD : NationsViewPayload.PLAIN)
                : Row.line(Component.translatable("colonynations.panel.stat_ranking_row", String.valueOf(place), DiplomacyService.name(o),
                    one(x.bop().mid()), one(x.bop().low()), one(x.bop().high()))));
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_ranking_note")));
    }

    /** Rows of the world ranking at most. */
    static final int RANKING_ROWS = 20;

    /** The value the ranking sorts and shows: exact BoP where the player may know it, else the estimate's middle. */
    private static double shownMid(final WorldState state, final Nation own, final String id, final Estimate e, final boolean allies)
    {
        final Nation o = state.nation(id);
        final com.aexm.colonynations.power.PowerRecord r = state.power.get(id);
        if (o != null && r != null && mayKnowPower(state, own, o, o == own, allies))
        {
            return r.bop;
        }
        return e.bop().mid();
    }

    private static String whole(final double share)
    {
        return String.valueOf(Math.round(share * 100));
    }

    private static String percent(final double share)
    {
        return Math.round(share * 100) + "%";
    }

    /** Exact Balance of Power is shown for the viewer's own faction, and for an Alliance partner when {@code allies} is on. */
    public static boolean mayKnowPower(final WorldState state, final Nation own, final Nation n, final boolean mine, final boolean allies)
    {
        if (mine)
        {
            return true;
        }
        if (!allies || own == null || n == null)
        {
            return false;
        }
        for (final Treaty t : Treaties.between(state, own.id, n.id, state.day))
        {
            // Balance of Power Phase 3c: a vassal treaty includes an alliance
            if ("alliance".equals(t.type) || com.aexm.colonynations.diplomacy.Subordination.VASSAL.equals(t.type))
            {
                return true;
            }
        }
        return false;
    }

    /** A ten-cell text bar, one '#' per 10 points (the default font draws '#' and '-' the same width). */
    static String bar(final double value)
    {
        final int filled = Double.isFinite(value) ? (int) Math.round(Math.max(0, Math.min(100, value)) / 10.0) : 0;
        return "[" + "#".repeat(filled) + "-".repeat(10 - filled) + "]";
    }

    private static String one(final double v)
    {
        return Double.isFinite(v) ? String.format(Locale.ROOT, "%.1f", v) : "-";
    }

    private static String signed(final double v)
    {
        return String.format(Locale.ROOT, "%+.1f", v);
    }

    private void relations(final List<Row> rows, final String uuid, final Nation own, final Nation n, final boolean mine)
    {
        final WorldState state = state();
        final long day = state.day;
        if (!mine)
        {
            if (own != null)
            {
                final Diplomacy.View v = Diplomacy.view(state, own, n, day);
                rows.add(Row.line(Component.translatable("colonynations.panel.your_standing", NationsViews.standingText(v.standing()),
                    DiplomacyService.fmt(v.opinion()), DiplomacyService.fmt(v.trust())), NationsViews.styleOf(v.standing())));
                rows.add(Row.line(Component.translatable("colonynations.panel.treaties", treatyList(own, n, day))));
            }
            else
            {
                rows.add(Row.line(Component.translatable("colonynations.panel.no_own_faction")));
            }
        }
        warRows(rows, n, day);
        rows.add(Row.line(Component.translatable(mine ? "colonynations.panel.our_relations" : "colonynations.panel.their_relations"),
            NationsViewPayload.HEADER));
        int shown = 0;
        for (final Nation o : state.nations.values())
        {
            if (o == n || o.ended() || (o != own && FactionDirectory.insight(state, o, uuid) < Diplomacy.HEARD))
            {
                continue;
            }
            final Relation r = state.relation(n.id, o.id);
            if (r == null)
            {
                continue;
            }
            final Standing st = Relations.standing(r, day);
            final int count = Treaties.between(state, n.id, o.id, day).size();
            rows.add(Row.line(Component.translatable("colonynations.panel.relation_row", DiplomacyService.name(o), NationsViews.standingText(st),
                String.valueOf(count)), NationsViews.styleOf(st)));
            shown++;
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.no_relations")));
        }
    }

    private void diplomacy(final List<Row> rows, final ServerPlayer player, final String uuid, final Nation own, final Nation n)
    {
        final WorldState state = state();
        WarRoom.rows(service, rows, uuid, own, n);
        if (n.isAi())
        {
            audienceRows(rows, player, uuid, own, n);
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.diplomacy_person")));
        if (n.isAi())
        {
            final Settlement cap = state.settlement(n.capital);
            rows.add(Row.line(Component.translatable("colonynations.panel.diplomacy_in_person", cap == null ? "-" : cap.name)));
            rows.add(Row.line(Component.translatable("colonynations.panel.diplomacy_envoy")));
            rows.add(Row.line(Component.translatable("colonynations.panel.diplomacy_conversation")));
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.diplomacy_players")));
        }
        if (own != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.treaties", treatyList(own, n, state.day))));
        }
    }

    private void members(final List<Row> rows, final Nation n)
    {
        for (final Map.Entry<String, FactionRank> m : n.members.entrySet())
        {
            rows.add(Row.line(Component.translatable("colonynations.faction.member", playerName(m.getKey()),
                Component.translatable("colonynations.faction.rank." + m.getValue().name().toLowerCase(Locale.ROOT)),
                n.leaving.containsKey(m.getKey()) ? Component.translatable("colonynations.faction.member.leaving") : Component.empty())));
        }
        for (final Map.Entry<String, Long> inv : n.invites.entrySet())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.invited", playerName(inv.getKey()), String.valueOf(inv.getValue()))));
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.members_help")));
    }

    // ------------------------------------------------------------------------------------------------ audience

    /**
     * Government Phase 3 (spec 01 section 5.3; design section 17): an audience with the AI faction's ruler. The ruler's
     * title, name and capital, a greeting for the standing between the two factions, and what the viewer may propose.
     * Proposals travel with an envoy from the viewer's capital; the answer comes back in the ruler's words.
     */
    private void audienceRows(final List<Row> rows, final ServerPlayer player, final String uuid, final Nation own, final Nation n)
    {
        if (!NationsConfig.government() || n.government == null)
        {
            return;
        }
        final WorldState state = state();
        final Settlement cap = state.settlement(n.capital);
        rows.add(Row.line(Component.translatable("colonynations.panel.audience_header"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.panel.audience_with", service.governments().speaker(n),
            cap == null ? "-" : cap.name)));
        final Relation r = own == null ? null : state.relation(own.id, n.id);
        final String band = LeaderLines.band(r == null ? null : Relations.standing(r, state.day));
        final Component greeting = service.governments().leaderSays(n, "greeting", band, state.day);
        if (greeting != null)
        {
            rows.add(Row.line(greeting));
        }
        if (player == null || own == null || !DiplomacyService.enabled() || !mayConductDiplomacy(own, uuid))
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.panel.audience_envoy", DiplomacyService.name(n))));
        if (state.settlement(own.capital) == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.audience_no_capital"), NationsViewPayload.WARN));
            return;
        }
        int offered = 0;
        for (final DiplomacyService.Option o : service.diplomacy().inPersonOptions(player, own, n))
        {
            if (o.action().startsWith("gift:"))
            {
                continue; // gifts take items from the inventory: the Nations page and talking in person handle them
            }
            rows.add(Row.button(o.label(), AUDIENCE + o.action(), Component.translatable("colonynations.panel.audience_send")));
            offered++;
        }
        if (offered == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.audience_none", service.governments().speaker(n))));
        }
    }

    /** Sovereign and Lords speak for a player faction (Q-F3 default: those ranks are colony managers in every colony). */
    private static boolean mayConductDiplomacy(final Nation own, final String uuid)
    {
        final FactionRank rank = Factions.rankOf(own, uuid);
        return rank == FactionRank.SOVEREIGN || rank == FactionRank.LORD || uuid != null && uuid.equals(own.ownerUuid);
    }

    /** Runs a proposal or renewal from the audience: same checks as the Nations page, an envoy from the capital. */
    private Component audience(final ServerPlayer player, final String uuid, final Nation own, final Nation ai, final String action)
    {
        if (player == null || own == null || !ai.isAi() || !DiplomacyService.enabled() || !mayConductDiplomacy(own, uuid))
        {
            return Component.translatable("colonynations.panel.audience_denied");
        }
        final Settlement from = state().settlement(own.capital);
        if (from == null)
        {
            return Component.translatable("colonynations.panel.audience_no_capital");
        }
        if (!action.startsWith("propose:" + ai.id + ":") && !action.startsWith("renew:"))
        {
            return Component.translatable("colonynations.diplomacy.not_now");
        }
        return service.diplomacy().act(player, own, from, action, false);
    }

    // ------------------------------------------------------------------------------------------------ actions

    /**
     * "Show on map": the settlement's location goes to chat, exact once visited, rounded otherwise; clicking it copies
     * the coordinates. A Xaero's World Map waypoint is spec 03's job (Xaero is a soft dependency).
     */
    private Component showOnMap(final String uuid, final ServerPlayer player, final Nation n, final String settlementId)
    {
        final Settlement s = state().settlement(settlementId);
        if (s == null || !n.id.equals(s.nation) || !n.settlements.contains(s.id))
        {
            return Component.translatable("colonynations.panel.map_gone");
        }
        final boolean exact = FactionDirectory.visited(state(), s, uuid);
        final int x = exact ? s.x : FactionDirectory.approx(s.x);
        final int z = exact ? s.z : FactionDirectory.approx(s.z);
        if (player != null)
        {
            final String coords = x + " ~ " + z;
            player.sendSystemMessage(Component.translatable(exact ? "colonynations.panel.map_chat" : "colonynations.panel.map_chat_approx", s.name,
                    String.valueOf(x), String.valueOf(z), s.dimension)
                .withStyle(st -> st.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, coords)).withColor(ChatFormatting.AQUA)));
        }
        return Component.translatable("colonynations.panel.map_sent", s.name);
    }

    // ------------------------------------------------------------------------------------------------ pieces

    private Component location(final String uuid, final Settlement s)
    {
        if (FactionDirectory.visited(state(), s, uuid))
        {
            return Component.translatable("colonynations.panel.location", String.valueOf(s.x), String.valueOf(s.z));
        }
        return Component.translatable("colonynations.panel.location_approx", String.valueOf(FactionDirectory.approx(s.x)),
            String.valueOf(FactionDirectory.approx(s.z)));
    }

    private Component leaderLine(final Nation n)
    {
        final Settlement cap = state().settlement(n.capital);
        final String capName = cap == null ? "-" : cap.name;
        if (!n.isAi())
        {
            final String sov = Factions.sovereign(n);
            return Component.translatable("colonynations.panel.sovereign", sov == null ? Component.literal("-") : Component.literal(playerName(sov)),
                capName);
        }
        final String leader = n.leaderName == null ? "-" : n.leaderName;
        if (n.government != null && service.content().governments.containsKey(n.government))
        {
            return Component.translatable("colonynations.panel.leader_title", Component.translatable("colonynations.government." + n.government + ".ruler"),
                leader, capName);
        }
        return Component.translatable("colonynations.panel.leader_plain", leader, capName);
    }

    private static Component government(final Nation n)
    {
        return n.government == null ? Component.translatable("colonynations.gov.title.none")
            : Component.translatable("colonynations.government." + n.government);
    }

    private Component historyLine(final Nation n, final FactionEvent e)
    {
        final Object a;
        final Object b;
        if (FactionEvent.GOAL.equals(e.type))
        {
            a = goalName(e.a);
            b = goalName(e.b);
        }
        else if (FactionEvent.POLICY.equals(e.type))
        {
            // Government Phase 2: a = policy id, b = adopted / repealed / rejected.
            a = Component.translatable("colonynations.policy." + e.a);
            b = Component.translatable("colonynations.policy_change." + (e.b == null ? "adopted" : e.b));
        }
        else if (FactionEvent.COUNCIL.equals(e.type))
        {
            // Government Phase 3: a = ministry, b = the need behind the council's course.
            a = n.government == null || e.a == null ? Component.translatable("colonynations.ministry." + e.a)
                : Component.translatable("colonynations.office." + n.government + "." + e.a);
            b = Component.translatable("colonynations.council_reason." + (e.b == null ? "food" : e.b));
        }
        else if (FactionEvent.WAR.equals(e.type))
        {
            // Government Phase 4: a = the enemy's name, b = casus belli id or "none".
            a = e.a == null ? "-" : e.a;
            b = WarService.cbName(e.b);
        }
        else if (FactionEvent.PEACE.equals(e.type) || FactionEvent.ULTIMATUM.equals(e.type))
        {
            a = e.a == null ? "-" : e.a;
            b = Component.translatable("colonynations.peace_term." + (e.b == null ? "white_peace" : e.b));
        }
        else if (FactionEvent.GOVERNMENT.equals(e.type))
        {
            // Government Phase 6: a = the government concerned, b = what happened (unrest, reform stages, rising, revolution, coup).
            a = e.a == null ? Component.literal("-") : Component.translatable("colonynations.government." + e.a);
            b = Component.translatable("colonynations.reform_kind." + (e.b == null ? "reformed" : e.b));
        }
        else if (FactionEvent.GOV_EVENT.equals(e.type))
        {
            // Government Phase 6 part 2: a = the event, b = the answer.
            a = Component.translatable("colonynations.gov_event." + e.a + ".title");
            b = e.b == null ? Component.literal("-") : Component.translatable("colonynations.gov_event." + e.a + ".choice." + e.b);
        }
        else if (FactionEvent.SUCCESSION.equals(e.type))
        {
            a = e.a == null ? "-" : e.a;
            b = Component.translatable("colonynations.succession_outcome." + (e.b == null ? "heir" : e.b));
        }
        else if (FactionEvent.CAPTIVES.equals(e.type))
        {
            // Government Phase 7: a = the other faction's name, b = "kind:count".
            final String[] k = (e.b == null ? "released:0" : e.b).split(":", 2);
            a = e.a == null ? "-" : e.a;
            b = Component.translatable("colonynations.captives.history." + k[0], k.length > 1 ? k[1] : "0");
        }
        else if (FactionEvent.SULTANATE.equals(e.type))
        {
            // Government Phase 7 part 2: a = levy, donative or revolt; b = "kind:number".
            final String[] k = (e.b == null ? "paid:0" : e.b).split(":", 2);
            a = "-";
            b = Component.translatable("colonynations.sultanate.history." + (e.a == null ? "levy" : e.a) + "." + k[0], k.length > 1 ? k[1] : "0");
        }
        else if (FactionEvent.INSTITUTION.equals(e.type))
        {
            // Government Phase 7 part 3c: a = the institution (or "compensation"), b = the other town or faction.
            a = "-";
            b = Component.translatable("colonynations.institution.history." + (e.a == null ? "compensation" : e.a), e.b == null ? "-" : e.b);
        }
        else if (FactionEvent.RELIGION.equals(e.type))
        {
            // Religion Phase 5a: a = tradition, b = proposed / rejected / reformed / converted / abandoned.
            a = e.a == null ? Component.literal("-") : Component.translatable("colonynations.religion." + e.a);
            b = Component.translatable("colonynations.religion.change." + (e.b == null ? "reformed" : e.b));
        }
        else
        {
            a = FactionEvent.JOINED.equals(e.type) || FactionEvent.LEFT.equals(e.type) ? playerName(e.a) : e.a == null ? "-" : e.a;
            b = FactionEvent.EXPANDED.equals(e.type) || FactionEvent.RAIDED.equals(e.type) ? goalName(e.b) : e.b == null ? "-" : e.b;
        }
        return Component.translatable("colonynations.panel.history_line", String.valueOf(e.day),
            Component.translatable("colonynations.faction.history." + e.type, a, b));
    }

    /** Government Phase 4: the faction's wars (war score from its side) and truces; wars are public knowledge. */
    private void warRows(final List<Row> rows, final Nation n, final long day)
    {
        final WorldState state = state();
        int shown = 0;
        for (final com.aexm.colonynations.war.War w : com.aexm.colonynations.war.Wars.wars(state, n.id))
        {
            final Nation enemy = state.nation(w.enemyOf(n.id));
            rows.add(Row.line(Component.translatable("colonynations.war.at_war", DiplomacyService.name(enemy), String.valueOf(w.startDay),
                String.format(Locale.ROOT, "%+.1f", w.scoreFor(n.id)), Component.translatable("colonynations.war_goal." + w.goal),
                WarService.cbName(w.casusBelli)), NationsViewPayload.WARN));
            shown++;
        }
        for (final com.aexm.colonynations.diplomacy.Relation r : state.relations.values())
        {
            if ((r.a.equals(n.id) || r.b.equals(n.id)) && r.truceUntil > day)
            {
                rows.add(Row.line(Component.translatable("colonynations.war.truce", DiplomacyService.name(state.nation(r.other(n.id))),
                    String.valueOf(r.truceUntil))));
                shown++;
            }
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.wars", Component.translatable("colonynations.panel.none"))));
        }
    }

    private static Component goalName(final String id)
    {
        return Component.translatable(id == null ? "colonynations.goal.none" : "colonynations.goal." + id);
    }

    /**
     * Goals (spec 02 section 5: revealed gradually through contact): the primary goal once the viewer has dealt with the
     * faction, both goals and why they were chosen once trusted; then how the two factions' goals meet (section 4.2).
     */
    private void goals(final List<Row> rows, final Nation own, final Nation n, final int insight)
    {
        if (!NationsConfig.goals())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.goals_off")));
            return;
        }
        if (!n.isAi())
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.goals_player")));
        }
        else if (insight < Diplomacy.DEALT)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.goals_hidden")));
            return;
        }
        else if (n.goal == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.goals_none")));
        }
        else if (insight >= Diplomacy.TRUSTED)
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.goals_both", goalName(n.goal), goalName(n.goal2),
                Component.translatable("colonynations.goal_reason." + (n.goalReason == null ? Goals.FOUNDED : n.goalReason)))));
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.panel.goals_primary", goalName(n.goal))));
        }
        if (own == null || own == n || insight < Diplomacy.DEALT)
        {
            return;
        }
        final java.util.Set<String> shown = new java.util.HashSet<>();
        for (final Goals.Match m : Goals.interactions(state(), service.content(), own, n))
        {
            if (shown.add(m.def().id))
            {
                final boolean good = "solution".equals(m.def().kind);
                rows.add(Row.line(Component.translatable("colonynations.panel.goal_relation",
                    Component.translatable("colonynations.goal_interaction." + m.def().id), Component.translatable("colonynations.goal_kind." + m.def().kind)),
                    good ? NationsViewPayload.GOOD : "conflict".equals(m.def().kind) ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            }
        }
    }

    private Component treatyList(final Nation own, final Nation n, final long day)
    {
        final List<Treaty> list = Treaties.between(state(), own.id, n.id, day);
        if (list.isEmpty())
        {
            return Component.translatable("colonynations.panel.none");
        }
        final MutableComponent out = Component.empty();
        for (int i = 0; i < list.size(); i++)
        {
            final Treaty t = list.get(i);
            final Component name = DiplomacyService.treatyName(t.type);
            // Balance of Power Phase 3c: who pays under a treaty of submission
            out.append(i == 0 ? Component.empty() : Component.literal(", ")).append(t.lord == null ? name
                : Component.translatable(own.id.equals(t.lord) ? "colonynations.panel.treaty_lord_you" : "colonynations.panel.treaty_lord_them", name));
        }
        return out;
    }

    /** Exact for the own faction; the strength band (Weak, Modest, Strong, Mighty) otherwise. */
    private static Component strengthText(final int strength, final boolean exact)
    {
        final Component band = Component.translatable("colonynations.strength." + Strength.rank(strength).name().toLowerCase(Locale.ROOT));
        return exact ? Component.translatable("colonynations.panel.strength_exact", band, String.valueOf(strength))
            : Component.translatable("colonynations.panel.strength_estimate", band);
    }

    /** Religion (spec 07, docs/religion/design.md section 10.2): the state religion's name, or unknown while Religion is off. */
    private Component religion(final WorldState state, final Nation n)
    {
        final com.aexm.colonynations.religion.ReligionRecord.State st = state.religion == null ? null : state.religion.state(n.id);
        if (!com.aexm.colonynations.religion.Religion.settings.enabled() || st == null)
        {
            return unknown();
        }
        return ReligionService.name(service, st.religion);
    }

    /**
     * Religion Phase 2a (design 4.2): what the faction's clergy are called in an ordinary temple (first worker, level 1,
     * outside the capital; {@code Temples.clergyTitle}). Null while Religion is off or the faction has no state religion.
     */
    private Component clergy(final WorldState state, final Nation n)
    {
        final com.aexm.colonynations.religion.ReligionRecord.State st = state.religion == null ? null : state.religion.state(n.id);
        if (!com.aexm.colonynations.religion.Religion.settings.enabled() || st == null || st.religion == null)
        {
            return null;
        }
        final com.aexm.colonynations.data.TraditionDef.Role role = com.aexm.colonynations.religion.Temples.clergyTitle(
            service.content().traditions.get(st.religion), n.government, 1, false, 0, false);
        return role == null || role.title == null ? null : Component.translatable(role.title);
    }

    // ------------------------------------------------------------------------------------------------ economy

    /**
     * Emerald Economy Phase 2a (docs/economy/design.md 7.1, 7.4, 14; D-E14): the Economy tab. The faction's exchange mode
     * and how its people are paid, taxed and supplied (each part that Historical Basis section 19 could not confirm says
     * so), any change of mode under way, its emeralds as far as the player may know them, and whether the two factions
     * can barter goods for goods.
     */
    private void economy(final List<Row> rows, final Nation own, final Nation n, final boolean mine, final int insight)
    {
        final WorldState state = state();
        final com.aexm.colonynations.data.Content content = service.content();
        final com.aexm.colonynations.data.ExchangeModeDef mode = com.aexm.colonynations.economy.mode.ExchangeModes.of(content, n);
        final Settlement cap = state.settlement(n.capital);
        final double share = com.aexm.colonynations.economy.mode.ExchangeModes.coinShare(state, content, n,
            cap == null ? com.aexm.colonynations.settlement.SettlementTier.VILLAGE : cap.tier, state.day);
        rows.add(Row.line(Component.translatable("colonynations.economy.mode_line",
            Component.translatable("colonynations.economy.mode." + mode.mode), String.valueOf(Math.round(share * 100))), NationsViewPayload.HEADER));
        final long left = com.aexm.colonynations.economy.mode.ExchangeModes.daysLeft(state, n, state.day);
        if (left > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.economy.mode_changing", String.valueOf(left)), NationsViewPayload.WARN));
        }
        rows.add(Row.line(fact(mode, "mint", Component.translatable(mode.mint ? "colonynations.economy.fact.mint_yes" : "colonynations.economy.fact.mint_no"))));
        rows.add(Row.line(fact(mode, "wages", Component.translatable("colonynations.economy.fact.wages",
            Component.translatable("colonynations.economy.wages." + mode.wages)))));
        final MutableComponent tax = Component.empty();
        for (int i = 0; i < mode.tax.size(); i++)
        {
            if (i > 0)
            {
                tax.append(", ");
            }
            tax.append(Component.translatable("colonynations.economy.tax." + mode.tax.get(i)));
        }
        rows.add(Row.line(fact(mode, "tax", Component.translatable("colonynations.economy.fact.tax", tax))));
        rows.add(Row.line(fact(mode, "storehouse", Component.translatable(mode.storehouse ? "colonynations.economy.fact.storehouse_yes"
            : "colonynations.economy.fact.storehouse_no"))));
        rows.add(Row.line(fact(mode, "priceRules", Component.translatable(mode.priceRules ? "colonynations.economy.fact.prices_yes"
            : "colonynations.economy.fact.prices_no"))));
        rows.add(Row.line(fact(mode, "foreignCitizenTrade", Component.translatable(mode.foreignCitizenTrade ? "colonynations.economy.fact.abroad_yes"
            : "colonynations.economy.fact.abroad_no"))));
        rows.add(Row.line(Component.translatable("colonynations.panel.stat_treasury", funds(n, mine, insight)), NationsViewPayload.HEADER));
        if (mine || insight >= Diplomacy.TRUSTED)
        {
            final com.aexm.colonynations.economy.treasury.FactionBook book = state.economy == null ? null : state.economy.books.get(n.id);
            final int days = com.aexm.colonynations.economy.treasury.FactionBook.DAYS;
            rows.add(Row.line(Component.translatable("colonynations.economy.panel.in_out", String.valueOf(days),
                DiplomacyService.fmt(book == null ? 0 : sum(book.total(true, state.day, days))),
                DiplomacyService.fmt(book == null ? 0 : sum(book.total(false, state.day, days))))));
        }
        if (mine)
        {
            final double owed = com.aexm.colonynations.economy.treasury.Dues.total(state, n.id);
            if (owed > 0)
            {
                rows.add(Row.line(Component.translatable("colonynations.economy.panel.owed", DiplomacyService.fmt(owed)), NationsViewPayload.WARN));
            }
        }
        else if (own != null)
        {
            final com.aexm.colonynations.data.ExchangeModeDef ours = com.aexm.colonynations.economy.mode.ExchangeModes.of(content, own);
            rows.add(Row.line(Component.translatable(com.aexm.colonynations.economy.barter.Barter.allowed(ours, mode)
                ? "colonynations.economy.panel.barter_yes" : "colonynations.economy.panel.barter_no")));
        }
    }

    /** A line of the mode's table, marked when Historical Basis section 19 found no source for it. */
    private static Component fact(final com.aexm.colonynations.data.ExchangeModeDef mode, final String field, final Component text)
    {
        return "UNVERIFIED".equals(mode.basis.get(field))
            ? Component.translatable("colonynations.economy.fact.unverified", text) : text;
    }

    /** A faction's emeralds as far as the player may know them (design 2.5, 2.6). */
    private Component funds(final Nation n, final boolean mine, final int insight)
    {
        final WorldState state = state();
        if (!n.isAi())
        {
            if (!mine)
            {
                return unknown();
            }
            final com.aexm.colonynations.economy.EconomyRecord.PlayerCount c = state.economy == null ? null : state.economy.counts.get(n.id);
            return c == null ? Component.translatable("colonynations.economy.panel.not_counted")
                : Component.translatable("colonynations.economy.panel.counted", String.valueOf(c.emeralds), String.valueOf(c.day));
        }
        if (insight >= Diplomacy.TRUSTED)
        {
            return Component.literal(DiplomacyService.fmt(com.aexm.colonynations.government.Treasury.funds(state, n, state.day)));
        }
        if (insight >= Diplomacy.DEALT)
        {
            final long about = Math.round(com.aexm.colonynations.government.Treasury.funds(state, n, state.day) / 10.0) * 10;
            return Component.translatable("colonynations.panel.about", String.valueOf(about));
        }
        return unknown();
    }

    private static double sum(final java.util.Map<String, Double> m)
    {
        double t = 0;
        for (final double v : m.values())
        {
            t += v;
        }
        return t;
    }

    private static Component unknown()
    {
        return Component.translatable("colonynations.panel.unknown");
    }

    private String playerName(final String uuid)
    {
        try
        {
            final String name = uuid == null ? null : service.factions().playerName(UUID.fromString(uuid));
            return name == null ? String.valueOf(uuid) : name;
        }
        catch (final IllegalArgumentException e)
        {
            return String.valueOf(uuid);
        }
    }

    private static int color(final Nation n)
    {
        return n.color >= 0 ? n.color : Factions.colorFor(n.id);
    }

    /** The leader's look from their seed (no gender or face data exists; docs/factions/design.md section 11). */
    static FactionPortrait portrait(final Nation n, final boolean met)
    {
        if (!met || !n.isAi() || n.leaderName == null)
        {
            return FactionPortrait.banner(color(n));
        }
        return new FactionPortrait(true, ((n.leaderSeed >>> 1) & 1L) == 1L, (int) ((n.leaderSeed >>> 8) & 0xffL), color(n));
    }
}
