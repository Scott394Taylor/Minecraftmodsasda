package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Funding;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.google.gson.JsonObject;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Phase 5 parts of the Town Hall's Nations page (docs/14-phase-5.md "What a player sees"): the joint projects
 * section of a nation, the proposal composer ("projects:&lt;nation&gt;:&lt;share&gt;"), a project's page
 * ("pview:&lt;project&gt;"), the leave confirmation ("pconfirmleave:&lt;project&gt;") and the projects board ("pboard").
 * Server side; the client only lays the rows out.
 */
final class ProjectViews
{
    private final NationsService service;
    private final DiplomacyService diplomacy;
    private final ProjectService projects;

    ProjectViews(final NationsService service, final DiplomacyService diplomacy)
    {
        this.service = service;
        this.diplomacy = diplomacy;
        this.projects = service.projects();
    }

    static boolean enabled()
    {
        return ProjectService.enabled();
    }

    static boolean isPage(final String page)
    {
        return page.startsWith("projects:") || page.startsWith("pview:") || page.startsWith("pconfirmleave:") || page.equals("pboard");
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    /** Fills a project page; returns its title, or null when the page is not this player's to see. */
    Component page(final List<Row> rows, final ServerPlayer player, final Nation self, final IColony colony, final String page,
                   final List<Nation> known)
    {
        if (page.equals("pboard"))
        {
            board(rows, self);
            return Component.translatable("colonynations.gui.projects_board_title");
        }
        final String[] p = page.split(":");
        if (p.length < 2)
        {
            return null;
        }
        if (p[0].equals("projects"))
        {
            final Nation ai = state().nation(p[1]);
            if (ai == null || !known.contains(ai)
                || Diplomacy.insight(ai, diplomacy.insightHolder(player.getStringUUID(), self, ai)) < Diplomacy.MET)
            {
                return null;
            }
            int share = 50;
            try
            {
                share = p.length > 2 ? Integer.parseInt(p[2]) : 50;
            }
            catch (final NumberFormatException e)
            {
                share = 50;
            }
            composer(rows, player, self, ai, ProjectService.validShare(share) ? share : 50);
            return Component.translatable("colonynations.gui.projects_title", DiplomacyService.name(ai));
        }
        final JointProject jp = Projects.find(state(), p[1]);
        if (jp == null || !jp.a.equals(self.id))
        {
            board(rows, self);
            return Component.translatable("colonynations.gui.projects_board_title");
        }
        if (p[0].equals("pconfirmleave"))
        {
            confirmLeave(rows, jp);
            return Component.translatable("colonynations.gui.project_leave_title");
        }
        detail(rows, self, colony, jp);
        return Component.translatable("colonynations.gui.project_title", ProjectService.name(jp.type), DiplomacyService.name(state().nation(jp.b)));
    }

    // ------------------------------------------------------------------------------------------------ nation page

    void nationSection(final List<Row> rows, final Nation self, final Nation ai)
    {
        if (!enabled())
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.projects_header"), NationsViewPayload.HEADER));
        final List<JointProject> pair = Projects.between(state(), self.id, ai.id);
        if (pair.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.projects_none")));
        }
        for (final JointProject p : pair)
        {
            rows.add(new Row(Component.translatable("colonynations.gui.project_line", ProjectService.name(p.type), stageText(p)), "pview:" + p.id,
                Component.translatable("colonynations.gui.open"), styleOf(p)));
        }
        rows.add(Row.button(Component.translatable("colonynations.gui.project_plan"), "projects:" + ai.id + ":50",
            Component.translatable("colonynations.gui.open")));
    }

    // ------------------------------------------------------------------------------------------------ composer

    private void composer(final List<Row> rows, final ServerPlayer player, final Nation self, final Nation ai, final int share)
    {
        final WorldState state = state();
        final Content content = content();
        final long day = state.day;
        final Envoy road = Envoys.onTheRoad(state, self.id, ai.id);
        final int insight = Diplomacy.insight(ai, diplomacy.insightHolder(player.getStringUUID(), self, ai));
        rows.add(Row.line(Component.translatable("colonynations.gui.project_intro")));
        for (final int s : Projects.SHARES)
        {
            rows.add(new Row(Component.translatable("colonynations.gui.project_share", String.valueOf(s), String.valueOf(100 - s)),
                s == share ? "" : "projects:" + ai.id + ":" + s, s == share ? Component.empty() : Component.translatable("colonynations.gui.project_pick"),
                s == share ? NationsViewPayload.GOOD : NationsViewPayload.PLAIN));
        }
        if (road != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.project_envoy_busy", String.valueOf(Math.max(0, road.answerDay - day))),
                NationsViewPayload.WARN));
        }
        final Diplomacy.View v = Diplomacy.view(state, self, ai, day);
        final Relation r = state.relation(self.id, ai.id);
        final Projects.Context ctx = Projects.context(state, content, self, ai, day);
        for (final ProjectDef def : content.projects.values())
        {
            final Projects.Evaluation ev = Projects.evaluate(ai, def, share, v.opinion(), v.trust(), r != null && r.embargo, content,
                NationsConfig.AGGRESSIVENESS.get(), ctx);
            rows.add(Row.line(ProjectService.name(def.id), NationsViewPayload.HEADER));
            rows.add(Row.line(Component.translatable("colonynations.project." + def.id + ".desc")));
            rows.add(Row.line(Component.translatable("colonynations.gui.project_cost", costText(def, share / 100.0, ctx.alliance()),
                costText(def, 1 - share / 100.0, ctx.alliance()), String.valueOf(def.fundingDays), String.valueOf(def.buildDays),
                upkeepText(def, share / 100.0))));
            rows.add(Row.line(Component.translatable("colonynations.gui.project_benefits", benefitsText(def))));
            if (hard(ev.reason()))
            {
                rows.add(Row.line(Component.translatable("colonynations.gui.project_blocked", requirement(def, ev.reason())), NationsViewPayload.WARN));
                continue;
            }
            final Component hint = hint(def, ev, insight);
            rows.add(road == null ? Row.button(hint, "project:" + ai.id + ":" + def.id + ":" + share, Component.translatable("colonynations.gui.send"))
                : Row.line(hint));
        }
        rows.add(Row.button(Component.translatable("colonynations.gui.project_back", DiplomacyService.name(ai)), "nation:" + ai.id,
            Component.translatable("colonynations.gui.open")));
    }

    private static boolean hard(final String reason)
    {
        return reason != null && (reason.equals(ProposalEvaluator.Reason.EMBARGO.key) || reason.equals(Projects.EXISTS)
            || reason.equals(Projects.TOO_MANY) || reason.equals(ProposalEvaluator.Reason.STANDING_TOO_LOW.key)
            || reason.equals(ProposalEvaluator.Reason.MISSING_PREREQUISITE.key) || reason.equals(Projects.CANNOT_AFFORD));
    }

    private static Component requirement(final ProjectDef def, final String reason)
    {
        if (reason.equals(ProposalEvaluator.Reason.STANDING_TOO_LOW.key))
        {
            return Component.translatable("colonynations.gui.needs_standing", NationsViews.standingText(Standing.byId(def.requiresStanding)));
        }
        if (reason.equals(ProposalEvaluator.Reason.MISSING_PREREQUISITE.key) && def.requiresTreaty != null)
        {
            return Component.translatable("colonynations.gui.needs_treaty", DiplomacyService.treatyName(def.requiresTreaty));
        }
        return Component.translatable(reason);
    }

    /** The composer's hint, as far as config proposalPreview and the player's insight allow (like treaty proposals). */
    private static Component hint(final ProjectDef def, final Projects.Evaluation ev, final int insight)
    {
        final Component name = ProjectService.name(def.id);
        final NationsConfig.Preview preview = NationsConfig.PROPOSAL_PREVIEW.get();
        if (preview == NationsConfig.Preview.HIDDEN)
        {
            return Component.translatable("colonynations.gui.hint.hidden", name);
        }
        if (preview == NationsConfig.Preview.FULL && insight >= Diplomacy.DEALT)
        {
            return Component.translatable("colonynations.gui.project_hint_full", name, DiplomacyService.fmt(ev.utility()), DiplomacyService.fmt(ev.terms()),
                DiplomacyService.fmt(ev.relation()), DiplomacyService.fmt(ev.needs()), DiplomacyService.fmt(ev.risk()), DiplomacyService.fmt(ev.burden()),
                DiplomacyService.fmt(ev.threshold()));
        }
        return switch (ev.hint())
        {
            case 1 -> Component.translatable("colonynations.gui.hint.likely", name);
            case 0 -> Component.translatable("colonynations.gui.hint.undecided", name);
            default -> ev.counterShare() > 0
                ? Component.translatable("colonynations.gui.project_hint_counter", name, String.valueOf(ev.counterShare()))
                : Component.translatable("colonynations.gui.hint.unlikely", name, Component.translatable(ev.reason()));
        };
    }

    // ------------------------------------------------------------------------------------------------ project page

    private void detail(final List<Row> rows, final Nation self, final IColony colony, final JointProject p)
    {
        final WorldState state = state();
        final long day = state.day;
        final ProjectDef def = content().projects.get(p.type);
        final Nation ai = state.nation(p.b);
        final Settlement town = state.settlement(p.town);
        if (def == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.project.not_found"), NationsViewPayload.WARN));
            return;
        }
        final boolean alliance = Projects.alliance(state, content(), p, day);
        rows.add(Row.line(Component.translatable("colonynations.gui.project_stage", stageText(p)), styleOf(p)));
        rows.add(Row.line(Component.translatable("colonynations.gui.project_split", String.valueOf(Math.round(p.shareA * 100)), DiplomacyService.name(ai),
            String.valueOf(Math.round((1 - p.shareA) * 100)))));
        rows.add(Row.line(Component.translatable("colonynations.gui.project_site", String.valueOf(p.siteX), String.valueOf(p.siteZ),
            town == null ? "?" : town.name)));
        rows.add(Row.line(Component.translatable("colonynations.gui.project_benefits", benefitsText(def))));
        switch (p.stage)
        {
            case NEGOTIATING -> {
                rows.add(Row.line(Component.translatable("colonynations.gui.project_offer", DiplomacyService.name(ai), String.valueOf(Math.round(p.shareA * 100)),
                    String.valueOf(Math.max(0, p.offerUntilDay - day))), NationsViewPayload.WARN));
                rows.add(Row.line(Component.translatable("colonynations.gui.project_cost", costText(def, p.shareA, alliance),
                    costText(def, 1 - p.shareA, alliance), String.valueOf(def.fundingDays), String.valueOf(def.buildDays), upkeepText(def, p.shareA))));
                rows.add(Row.button(Component.translatable("colonynations.gui.project_accept_line"), "paccept:" + p.id,
                    Component.translatable("colonynations.gui.project_accept")));
                rows.add(Row.button(Component.translatable("colonynations.gui.project_decline_line"), "pdecline:" + p.id,
                    Component.translatable("colonynations.gui.project_decline")));
                return;
            }
            case FUNDING -> funding(rows, colony, p, def, alliance, day);
            case BUILDING -> rows.add(Row.line(Component.translatable("colonynations.gui.project_building",
                String.valueOf(Math.round(p.buildProgress * 100)), String.valueOf(Math.max(0, p.buildStartDay + def.buildDays - day)))));
            case COMPLETE, DECAYING -> {
                rows.add(Row.line(Component.translatable("colonynations.gui.project_condition", String.valueOf(Math.round(p.condition * 100)),
                    String.valueOf(Math.max(0, p.nextUpkeepDay - day))), p.stage == JointProject.Stage.DECAYING ? NationsViewPayload.WARN : NationsViewPayload.GOOD));
                rows.add(Row.line(Component.translatable("colonynations.gui.project_upkeep", upkeepText(def, p.shareA))));
                if (p.stage == JointProject.Stage.DECAYING)
                {
                    rows.add(Row.line(Component.translatable("colonynations.gui.project_paused"), NationsViewPayload.WARN));
                }
                granary(rows, p, def);
            }
            default -> {
            }
        }
        rows.add(Row.button(Component.translatable("colonynations.gui.project_leave_line"), "pconfirmleave:" + p.id,
            Component.translatable("colonynations.gui.project_leave")));
        if (ai != null)
        {
            rows.add(Row.button(Component.translatable("colonynations.gui.project_back", DiplomacyService.name(ai)), "nation:" + ai.id,
                Component.translatable("colonynations.gui.open")));
        }
    }

    private void funding(final List<Row> rows, final IColony colony, final JointProject p, final ProjectDef def, final boolean alliance, final long day)
    {
        rows.add(Row.line(Component.translatable("colonynations.gui.project_deadline", String.valueOf(Math.max(0, p.fundingDeadlineDay - day)),
            String.valueOf(Math.round(Funding.funded(def, p, p.a, alliance) * 100)), String.valueOf(Math.round(Funding.funded(def, p, p.b, alliance) * 100)))));
        final WarehouseStore store = service.trade().warehouse(colony);
        if (store == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.trade.no_warehouse"), NationsViewPayload.WARN));
        }
        for (final String res : def.cost.keySet())
        {
            final Component resName = Component.translatable("colonynations.resource." + res);
            final double owed = Funding.owed(def, p, p.a, res, alliance);
            final double paid = Projects.paid(p, p.a, res);
            final double road = projects.onTheRoad(p, res);
            final double theirs = Funding.owed(def, p, p.b, res, alliance);
            rows.add(Row.line(Component.translatable("colonynations.gui.project_resource", resName, DiplomacyService.fmt(paid), DiplomacyService.fmt(owed),
                DiplomacyService.fmt(road), DiplomacyService.fmt(Projects.paid(p, p.b, res)), DiplomacyService.fmt(theirs)),
                paid + 1e-6 >= owed ? NationsViewPayload.GOOD : NationsViewPayload.PLAIN));
            final double toSend = projects.toSend(def, p, res);
            if (toSend <= 1e-6 || store == null)
            {
                continue;
            }
            final double have = projects.warehouseUnits(store, res);
            final String first = projects.goodsOf(res).isEmpty() ? null : projects.goodsOf(res).get(0);
            final TradeGoodDef cheapest = first == null ? null : content().tradeGoods.get(first);
            rows.add(Row.line(Component.translatable("colonynations.gui.project_have", DiplomacyService.fmt(have), resName,
                cheapest == null ? Component.literal("-") : Component.translatable("colonynations.trade.count_item",
                    String.valueOf(Projects.itemsFor(cheapest, toSend)), TradeService.itemName(cheapest.item)))));
            if (have > 1e-6)
            {
                rows.add(Row.button(Component.translatable("colonynations.gui.project_send_all", DiplomacyService.fmt(Math.min(have, toSend)), resName),
                    "pfund:" + p.id + ":" + res + ":0", Component.translatable("colonynations.gui.send")));
                if (toSend > 10 && have > 10)
                {
                    rows.add(Row.button(Component.translatable("colonynations.gui.project_send_some", "10", resName), "pfund:" + p.id + ":" + res + ":10",
                        Component.translatable("colonynations.gui.send")));
                }
            }
        }
    }

    private void granary(final List<Row> rows, final JointProject p, final ProjectDef def)
    {
        final JsonObject b = Projects.benefit(def, "famine_reserve");
        if (b == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.project_granary", DiplomacyService.fmt(p.reserve),
            DiplomacyService.fmt(Projects.number(b, "amount", 200))), NationsViewPayload.HEADER));
        if (!Projects.serves(state(), p, p.a) || p.reserve <= 1e-6)
        {
            return;
        }
        for (final String id : projects.goodsOf(Resource.FOOD.id()))
        {
            final TradeGoodDef good = content().tradeGoods.get(id);
            final double units = Projects.unitsOf(good, 16);
            if (units > p.reserve + 1e-9)
            {
                continue;
            }
            rows.add(Row.button(Component.translatable("colonynations.gui.project_draw", "16", TradeService.itemName(good.item), DiplomacyService.fmt(units)),
                "pdraw:" + p.id + ":" + id + ":1", Component.translatable("colonynations.gui.project_take")));
        }
    }

    private void confirmLeave(final List<Row> rows, final JointProject p)
    {
        final Nation ai = state().nation(p.b);
        final Component text = switch (p.stage)
        {
            case NEGOTIATING -> Component.translatable("colonynations.gui.project_leave_offer", ProjectService.name(p.type));
            case FUNDING -> Component.translatable("colonynations.gui.project_leave_funding", ProjectService.name(p.type), DiplomacyService.name(ai),
                DiplomacyService.signed(Funding.RENEGE_TRUST), DiplomacyService.signed(Funding.RENEGE_OPINION), String.valueOf(Projects.RENEGE_DAYS));
            default -> Component.translatable("colonynations.gui.project_leave_built", ProjectService.name(p.type), DiplomacyService.name(ai),
                DiplomacyService.signed(Projects.LEAVE_OPINION), String.valueOf(Projects.LEAVE_DAYS));
        };
        rows.add(Row.line(text, NationsViewPayload.WARN));
        rows.add(Row.button(Component.translatable("colonynations.gui.project_leave_question"), "pleave:" + p.id,
            Component.translatable("colonynations.gui.project_leave")));
        rows.add(Row.button(Component.translatable("colonynations.gui.project_stay_question"), "pview:" + p.id, Component.translatable("colonynations.gui.keep")));
    }

    private void board(final List<Row> rows, final Nation self)
    {
        final List<JointProject> mine = Projects.of(state(), self.id);
        if (mine.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.projects_board_none")));
        }
        for (final JointProject p : mine)
        {
            rows.add(new Row(Component.translatable("colonynations.gui.project_board_line", ProjectService.name(p.type), DiplomacyService.name(state().nation(p.b)),
                stageText(p)), "pview:" + p.id, Component.translatable("colonynations.gui.open"), styleOf(p)));
        }
    }

    // ------------------------------------------------------------------------------------------------ text

    private Component stageText(final JointProject p)
    {
        final long day = state().day;
        final String stage = p.stage.name().toLowerCase(Locale.ROOT);
        final ProjectDef def = content().projects.get(p.type);
        return switch (p.stage)
        {
            case NEGOTIATING -> Component.translatable("colonynations.project.stage." + stage, String.valueOf(Math.round(p.shareA * 100)),
                String.valueOf(Math.max(0, p.offerUntilDay - day)));
            case FUNDING -> Component.translatable("colonynations.project.stage." + stage, String.valueOf(def == null ? 0
                : Math.round(Funding.funded(def, p, p.a, Projects.alliance(state(), content(), p, day)) * 100)),
                String.valueOf(Math.max(0, p.fundingDeadlineDay - day)));
            case BUILDING -> Component.translatable("colonynations.project.stage." + stage, String.valueOf(Math.round(p.buildProgress * 100)));
            case COMPLETE, DECAYING -> Component.translatable("colonynations.project.stage." + stage, String.valueOf(Math.round(p.condition * 100)));
            default -> Component.translatable("colonynations.project.stage." + stage);
        };
    }

    private static int styleOf(final JointProject p)
    {
        return switch (p.stage)
        {
            case COMPLETE -> NationsViewPayload.GOOD;
            case DECAYING, NEGOTIATING -> NationsViewPayload.WARN;
            default -> NationsViewPayload.PLAIN;
        };
    }

    /** "60 Stone, 20 Wood" for a share of the cost. */
    static Component costText(final ProjectDef def, final double share, final boolean alliance)
    {
        final MutableComponent out = Component.empty();
        int n = 0;
        for (final Map.Entry<String, Double> e : def.cost.entrySet())
        {
            out.append(n++ == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable("colonynations.gui.project_units",
                DiplomacyService.fmt(e.getValue() * share * (alliance ? Funding.ALLIANCE_DISCOUNT : 1)),
                Component.translatable("colonynations.resource." + e.getKey())));
        }
        return out;
    }

    static Component upkeepText(final ProjectDef def, final double share)
    {
        if (def.upkeepPerWeek.isEmpty())
        {
            return Component.translatable("colonynations.gui.project_no_upkeep");
        }
        final MutableComponent out = Component.empty();
        int n = 0;
        for (final Map.Entry<String, Double> e : def.upkeepPerWeek.entrySet())
        {
            out.append(n++ == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable("colonynations.gui.project_units",
                DiplomacyService.fmt(e.getValue() * share), Component.translatable("colonynations.resource." + e.getKey())));
        }
        return out;
    }

    static Component benefitsText(final ProjectDef def)
    {
        final MutableComponent out = Component.empty();
        int n = 0;
        for (final JsonObject b : def.benefits)
        {
            final Component one = benefitText(b);
            if (one != null)
            {
                out.append(n++ == 0 ? Component.empty() : Component.literal("; ")).append(one);
            }
        }
        return out;
    }

    /** One benefit in words (docs/14 "Benefits"). */
    static Component benefitText(final JsonObject b)
    {
        final String type = b.has("type") ? b.get("type").getAsString() : "";
        final String key = "colonynations.project.benefit." + type;
        return switch (type)
        {
            case "caravan_speed" -> Component.translatable(key, DiplomacyService.fmt(Projects.number(b, "multiplier", 1)));
            case "caravan_risk", "price_multiplier", "route_water" -> {
                final long pct = Math.round((1 - Projects.number(b, "multiplier", type.equals("route_water") ? Projects.DEFAULT_CROSSING : 1)) * 100);
                yield type.equals("price_multiplier")
                    ? Component.translatable(key, String.valueOf((long) Projects.number(b, "periodDays", 14)),
                    String.valueOf((long) Projects.number(b, "durationDays", 3)), String.valueOf(pct), String.valueOf(pct))
                    : Component.translatable(key, String.valueOf(pct));
            }
            case "research_speed" -> Component.translatable(key, String.valueOf(Math.round((Projects.number(b, "multiplier", 1) - 1) * 100)));
            case "opinion", "morale", "defense", "prestige", "famine_reserve" -> Component.translatable(key,
                DiplomacyService.fmt(Projects.number(b, "amount", 0)));
            case "raid_warning" -> Component.translatable(key);
            default -> null;
        };
    }
}
