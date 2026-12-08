package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Contract;
import com.aexm.colonynations.trade.Contracts;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds what the Town Hall's Nations page shows (server side; the client only lays it out). Pages:
 * "open" (first known nation), "nation:&lt;id&gt;", "ledger", "ledger:&lt;id&gt;", "confirmbreak:&lt;treaty&gt;", and the Phase 4
 * trade pages of {@link TradeViews} ("market:&lt;town&gt;:&lt;lots&gt;", "contracts:&lt;town&gt;:&lt;lots&gt;", "board",
 * "confirmcancel:&lt;contract&gt;"), and the Phase 5 project pages of {@link ProjectViews} ("projects:&lt;nation&gt;:&lt;share&gt;",
 * "pview:&lt;project&gt;", "pconfirmleave:&lt;project&gt;", "pboard"), and the Phase 6 event pages of {@link EventViews} ("events",
 * "event:&lt;id&gt;").
 * How much is shown about a nation follows the player's insight (docs/12-phase-3.md, "What you know"):
 * heard of = name only; met = culture, government, leader, towns, standing and its reasons, treaties, proposals with
 * hints; dealt with (a treaty or a finished task) = their character traits and, with proposalPreview FULL, the score.
 */
final class NationsViews
{
    private static final int LEDGER_ROWS = 60;

    private final NationsService service;
    private final DiplomacyService diplomacy;
    /** The colony whose Town Hall shows the page (its warehouse is where caravans go); null outside a page view. */
    private IColony colony;

    NationsViews(final NationsService service, final DiplomacyService diplomacy)
    {
        this.service = service;
        this.diplomacy = diplomacy;
    }

    void colony(final IColony colony)
    {
        this.colony = colony;
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    NationsViewPayload message(final int colonyId, final Component text)
    {
        return new NationsViewPayload(colonyId, Component.translatable("colonynations.gui.tab"), List.of(Row.line(text)), Component.empty(),
            List.of(), text);
    }

    NationsViewPayload build(final ServerPlayer player, final int colonyId, final Nation self, final String page, final Component status)
    {
        final String uuid = player.getStringUUID();
        final List<Nation> known = known(uuid, self);
        final List<Row> left = new ArrayList<>();
        final long day = state().day;
        if (known.isEmpty())
        {
            left.add(Row.line(Component.translatable("colonynations.gui.none_known")));
        }
        for (final Nation ai : known)
        {
            final int insight = Diplomacy.insight(ai, diplomacy.insightHolder(uuid, self, ai));
            final Component line;
            if (insight < Diplomacy.MET)
            {
                line = Component.translatable("colonynations.gui.list_heard", DiplomacyService.name(ai));
            }
            else
            {
                final Diplomacy.View v = Diplomacy.view(state(), self, ai, day);
                line = Component.translatable("colonynations.gui.list_line", DiplomacyService.name(ai), standingText(v.standing()),
                    DiplomacyService.fmt(v.opinion()));
            }
            left.add(new Row(line, "nation:" + ai.id, Component.translatable("colonynations.gui.open"),
                insight < Diplomacy.MET ? NationsViewPayload.PLAIN : styleOf(Diplomacy.view(state(), self, ai, day).standing())));
        }
        if (EventViews.enabled())
        {
            final int open = EventViews.open(state(), self);
            left.add(new Row(Component.translatable("colonynations.gui.events_all", String.valueOf(open)), "events",
                Component.translatable("colonynations.gui.open"), open > 0 ? NationsViewPayload.WARN : NationsViewPayload.HEADER));
        }
        left.add(new Row(Component.translatable("colonynations.gui.ledger_all"), "ledger", Component.translatable("colonynations.gui.ledger"),
            NationsViewPayload.HEADER));
        if (TradeViews.enabled())
        {
            left.add(new Row(Component.translatable("colonynations.gui.board_all"), "board", Component.translatable("colonynations.gui.open"),
                NationsViewPayload.HEADER));
        }
        if (ProjectViews.enabled())
        {
            left.add(new Row(Component.translatable("colonynations.gui.projects_board_all"), "pboard", Component.translatable("colonynations.gui.open"),
                NationsViewPayload.HEADER));
        }

        String p = page == null || page.isEmpty() || page.equals("open") ? (known.isEmpty() ? "ledger" : "nation:" + known.get(0).id) : page;
        final List<Row> right = new ArrayList<>();
        Component rightTitle = Component.empty();
        if (p.startsWith("nation:"))
        {
            final Nation ai = state().nation(p.substring("nation:".length()));
            if (ai != null && known.contains(ai))
            {
                rightTitle = DiplomacyService.name(ai);
                nationPage(right, player, self, ai);
            }
            else
            {
                p = "ledger";
            }
        }
        if (p.startsWith("confirmbreak:"))
        {
            final Treaty t = Treaties.find(state(), p.substring("confirmbreak:".length()));
            if (t != null && t.involves(self.id))
            {
                rightTitle = Component.translatable("colonynations.gui.break_title");
                confirmBreak(right, self, t);
            }
            else
            {
                p = "ledger";
            }
        }
        if ((p.startsWith("market:") || p.startsWith("contracts:")) && TradeViews.enabled())
        {
            final String[] q = p.split(":");
            final Settlement town = q.length > 1 ? service.trade().marketTown(q[1], uuid, self) : null;
            if (town != null)
            {
                final TradeViews tv = new TradeViews(service);
                final int lots = TradeViews.lots(q, 2);
                if (p.startsWith("market:"))
                {
                    rightTitle = Component.translatable("colonynations.gui.market_title", town.name);
                    tv.market(right, player, self, colony, town, lots);
                }
                else
                {
                    rightTitle = Component.translatable("colonynations.gui.contracts_title", town.name);
                    tv.contracts(right, player, self, colony, town, lots);
                }
            }
            else
            {
                p = "ledger";
            }
        }
        if (p.equals("board") && TradeViews.enabled())
        {
            rightTitle = Component.translatable("colonynations.gui.board_title");
            new TradeViews(service).board(right, self);
        }
        if (p.startsWith("confirmcancel:"))
        {
            final Contract c = Contracts.find(state(), p.substring("confirmcancel:".length()));
            if (c != null && c.playerNation.equals(self.id))
            {
                rightTitle = Component.translatable("colonynations.gui.cancel_title");
                new TradeViews(service).confirmCancel(right, c);
            }
            else
            {
                rightTitle = Component.translatable("colonynations.gui.board_title");
                new TradeViews(service).board(right, self);
            }
        }
        if (EventViews.enabled() && EventViews.isPage(p))
        {
            final Component title = new EventViews(service).page(right, player, self, p);
            if (title != null)
            {
                rightTitle = title;
            }
        }
        if (ProjectViews.enabled() && ProjectViews.isPage(p))
        {
            final Component title = new ProjectViews(service, diplomacy).page(right, player, self, colony, p, known);
            if (title != null)
            {
                rightTitle = title;
            }
        }
        if (right.isEmpty() && !p.startsWith("ledger"))
        {
            p = "ledger";
        }
        if (p.startsWith("ledger"))
        {
            final String other = p.startsWith("ledger:") ? p.substring("ledger:".length()) : null;
            rightTitle = other == null ? Component.translatable("colonynations.gui.ledger_title")
                : Component.translatable("colonynations.gui.ledger_with", DiplomacyService.name(state().nation(other)));
            ledger(right, self, other);
        }
        return new NationsViewPayload(colonyId, Component.translatable("colonynations.gui.known", String.valueOf(known.size())), cut(left),
            rightTitle, cut(right), status);
    }

    private static List<Row> cut(final List<Row> rows)
    {
        return rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS);
    }

    /** AI nations the player or the nation's owner knows, friendliest first, heard-of ones last. */
    private List<Nation> known(final String uuid, final Nation self)
    {
        final long day = state().day;
        final List<Nation> out = new ArrayList<>();
        for (final Nation n : state().nations.values())
        {
            if (n.isAi() && !n.ended() && (Diplomacy.knows(n, uuid) || Diplomacy.knows(n, self.ownerUuid)))
            {
                out.add(n);
            }
        }
        out.sort(Comparator.comparingDouble((Nation n) -> Diplomacy.insight(n, diplomacy.insightHolder(uuid, self, n)) < Diplomacy.MET ? 1 : 0)
            .thenComparingDouble(n -> -Diplomacy.view(state(), self, n, day).opinion()));
        return out;
    }

    // ------------------------------------------------------------------------------------------------ nation page

    private void nationPage(final List<Row> rows, final ServerPlayer player, final Nation self, final Nation ai)
    {
        final WorldState state = state();
        final Content content = content();
        final long day = state.day;
        final int insight = Diplomacy.insight(ai, diplomacy.insightHolder(player.getStringUUID(), self, ai));
        final Envoy road = Envoys.onTheRoad(state, self.id, ai.id);

        if (insight < Diplomacy.MET)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.heard_only")));
            if (road != null)
            {
                rows.add(Row.line(envoyLine(road, day), NationsViewPayload.GOOD));
            }
            else
            {
                rows.add(Row.button(Component.translatable("colonynations.gui.introduce", days(self, ai)), "introduce:" + ai.id,
                    Component.translatable("colonynations.gui.send")));
            }
            return;
        }

        // Who they are.
        final Settlement capital = state.settlement(ai.capital);
        rows.add(Row.line(Component.translatable("colonynations.gui.about", DiplomacyService.culture(ai),
            ai.government == null ? Component.literal("-") : Component.translatable("colonynations.government." + ai.government),
            ai.leaderName == null ? "-" : ai.leaderName)));
        rows.add(Row.line(Component.translatable("colonynations.gui.towns", String.valueOf(ai.settlements.size()),
            capital == null ? "-" : capital.name, String.valueOf(Math.round(DiplomacyService.distance(home(self), capital))))));
        if (ai.successions > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.leader_since", String.valueOf(ai.leaderSince))));
        }
        // Government v2: the model and the ruler's title; traits and council once the player has dealt with them.
        service.governments().foreignRows(rows, ai, insight >= Diplomacy.DEALT);
        if (insight >= Diplomacy.DEALT && !ai.personalities.isEmpty())
        {
            final MutableComponent traits = Component.empty();
            for (int i = 0; i < ai.personalities.size(); i++)
            {
                traits.append(i == 0 ? Component.empty() : Component.literal(", "))
                    .append(Component.translatable("colonynations.personality." + ai.personalities.get(i)));
            }
            rows.add(Row.line(Component.translatable("colonynations.gui.traits", traits)));
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.traits_unknown")));
        }

        // Standing and its reasons.
        final Diplomacy.View v = Diplomacy.view(state, self, ai, day);
        rows.add(Row.line(Component.translatable("colonynations.gui.standing", standingText(v.standing()), DiplomacyService.fmt(v.opinion()),
            DiplomacyService.fmt(v.trust())), styleOf(v.standing())));
        if (v.standing() != Standing.ALLIED)
        {
            final Standing next = Standing.values()[v.standing().ordinal() + 1];
            rows.add(Row.line(Component.translatable("colonynations.gui.next_tier", standingText(next), String.valueOf(next.minOpinion),
                String.valueOf(next.minTrust))));
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.opinion_header"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.gui.base", DiplomacyService.signed(v.base()))));
        final Relation r = state.relation(self.id, ai.id);
        if (r != null)
        {
            for (final OpinionModifier m : r.modifiers)
            {
                final double value = m.valueAt(day);
                if (Math.abs(value) < 0.05)
                {
                    continue;
                }
                rows.add(Row.line(m.expiresDay < 0
                    ? Component.translatable("colonynations.gui.modifier", reason(m.reason), DiplomacyService.signed(value))
                    : Component.translatable("colonynations.gui.modifier_days", reason(m.reason), DiplomacyService.signed(value),
                        String.valueOf(m.daysLeft(day))), value >= 0 ? NationsViewPayload.GOOD : NationsViewPayload.WARN));
            }
        }
        if (v.townCount() > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.towns_term", DiplomacyService.signed(v.towns()),
                String.valueOf(v.townCount()))));
        }
        if (r != null && r.embargo)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.embargo"), NationsViewPayload.WARN));
        }

        // Treaties in force.
        rows.add(Row.line(Component.translatable("colonynations.gui.treaties_header"), NationsViewPayload.HEADER));
        final List<Treaty> treaties = Treaties.between(state, self.id, ai.id, day);
        if (treaties.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.no_treaties")));
        }
        for (final Treaty t : treaties)
        {
            final TreatyDef def = content.treaties.get(t.type);
            final Component line = t.expiresDay < 0
                ? Component.translatable("colonynations.gui.treaty_permanent", DiplomacyService.treatyName(t.type))
                : Component.translatable("colonynations.gui.treaty_line", DiplomacyService.treatyName(t.type), String.valueOf(t.expiresDay - day));
            rows.add(new Row(line, "confirmbreak:" + t.id, Component.translatable("colonynations.gui.break"), NationsViewPayload.GOOD));
            if (def != null && Treaties.canRenew(def, t, day) && road == null)
            {
                rows.add(Row.button(Component.translatable("colonynations.gui.renew_line", DiplomacyService.treatyName(t.type)), "renew:" + t.id,
                    Component.translatable("colonynations.gui.renew")));
            }
        }

        // Phase 6: their dealings with other nations the player knows (AI-to-AI treaties and embargoes).
        dealings(rows, player, self, ai, day);

        // Proposal composer.
        rows.add(Row.line(Component.translatable("colonynations.gui.propose_header", days(self, ai)), NationsViewPayload.HEADER));
        if (road != null)
        {
            rows.add(Row.line(envoyLine(road, day), NationsViewPayload.GOOD));
        }
        for (final TreatyDef def : content.treaties.values())
        {
            // Balance of Power Phase 3c: the vassal treaty is never proposed; tribute only while treaties of submission are on
            if (!def.proposable || def.subordinate && !com.aexm.colonynations.diplomacy.Subordination.enabled || !Treaties.offered(def))
            {
                continue;
            }
            final ProposalEvaluator.Result res = Diplomacy.evaluate(state, content, self, ai, def, day, NationsConfig.AGGRESSIVENESS.get(),
                DiplomacyService::modLoaded, null);
            if (res.reason() == ProposalEvaluator.Reason.ALREADY_ACTIVE)
            {
                continue;
            }
            if (def.subordinate)
            {
                // who would pay whom (design 14.1): the stronger side is the lord
                final boolean lord = self.id.equals(com.aexm.colonynations.diplomacy.Subordination.stronger(state, content, self.id, ai.id));
                rows.add(Row.line(Component.translatable(lord ? "colonynations.gui.tribute_receive" : "colonynations.gui.tribute_pay",
                    DiplomacyService.treatyName(def.id), DiplomacyService.fmt(def.tributeShare * 100), DiplomacyService.fmt(def.tributeMax),
                    String.valueOf(def.tributeDays))));
            }
            if (hardRefusal(res.reason()))
            {
                rows.add(Row.line(Component.translatable("colonynations.gui.blocked", DiplomacyService.treatyName(def.id),
                    requirement(def, res.reason()))));
                continue;
            }
            if (Treaties.onCooldown(r, def.id, day))
            {
                rows.add(Row.line(Component.translatable("colonynations.gui.cooldown", DiplomacyService.treatyName(def.id),
                    String.valueOf(Treaties.cooldownLeft(r, def.id, day)))));
                continue;
            }
            final Component hint = hint(def, res, insight);
            rows.add(road == null ? Row.button(hint, "propose:" + ai.id + ":" + def.id, Component.translatable("colonynations.gui.send"))
                : Row.line(hint));
        }

        // Gifts.
        rows.add(Row.line(Component.translatable("colonynations.gui.gift_header"), NationsViewPayload.HEADER));
        final ItemStack currency = new ItemStack(DiplomacyService.currencyItem());
        for (final int g : DiplomacyService.GIFTS)
        {
            final Component line = Component.translatable("colonynations.gui.gift", String.valueOf(g), currency.getHoverName(),
                DiplomacyService.fmt(Diplomacy.giftOpinion(g)));
            rows.add(road == null ? Row.button(line, "gift:" + ai.id + ":" + g, Component.translatable("colonynations.gui.send")) : Row.line(line));
        }
        new TradeViews(service).nationSection(rows, player, self, ai, colony);
        new ProjectViews(service, diplomacy).nationSection(rows, self, ai);
        rows.add(Row.button(Component.translatable("colonynations.gui.ledger_nation"), "ledger:" + ai.id, Component.translatable("colonynations.gui.ledger")));
    }

    /** The player nation's capital settlement (where envoys leave from). */
    private Settlement home(final Nation self)
    {
        return state().settlement(self.capital);
    }

    private String days(final Nation self, final Nation ai)
    {
        final Settlement capital = state().settlement(ai.capital);
        final GovernmentDef gov = content().governments.get(ai.government);
        return String.valueOf(Envoys.travelDays(DiplomacyService.distance(home(self), capital), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get())
            + Envoys.deliberation(gov));
    }

    private Component envoyLine(final Envoy e, final long day)
    {
        final Component what = switch (e.kind)
        {
            case PROPOSE -> Component.translatable("colonynations.gui.envoy.propose", DiplomacyService.treatyName(e.treaty));
            case RENEW -> {
                final Treaty t = Treaties.find(state(), e.treatyId);
                yield Component.translatable("colonynations.gui.envoy.renew", t == null ? Component.literal("?") : DiplomacyService.treatyName(t.type));
            }
            case GIFT -> Component.translatable("colonynations.gui.envoy.gift", String.valueOf(e.amount));
            case INTRODUCE -> Component.translatable("colonynations.gui.envoy.introduce");
            case PROJECT -> Component.translatable("colonynations.gui.envoy.project", Component.translatable("colonynations.project." + e.treaty),
                String.valueOf(e.amount));
        };
        return Component.translatable("colonynations.gui.envoy_road", what, String.valueOf(Math.max(0, e.answerDay - day)));
    }

    static boolean hardRefusal(final ProposalEvaluator.Reason reason)
    {
        return switch (reason)
        {
            case ALREADY_ACTIVE, STANDING_TOO_LOW, MISSING_PREREQUISITE, GOVERNMENT_FORBIDS, MOD_MISSING, EMBARGO, NOT_OFFERED,
                 UNRELIABLE, NEEDS_FRIENDSHIP, DENOUNCED -> true;
            default -> false;
        };
    }

    /** The visible rule behind a hard refusal (thresholds are always shown, spec B2). */
    private Component requirement(final TreatyDef def, final ProposalEvaluator.Reason reason)
    {
        return switch (reason)
        {
            case STANDING_TOO_LOW -> Component.translatable("colonynations.gui.needs_standing", standingText(Standing.byId(def.requiresStanding)));
            case MISSING_PREREQUISITE -> {
                final MutableComponent list = Component.empty();
                for (int i = 0; i < def.requiresTreaties.size(); i++)
                {
                    list.append(i == 0 ? Component.empty() : Component.literal(", ")).append(DiplomacyService.treatyName(def.requiresTreaties.get(i)));
                }
                yield Component.translatable("colonynations.gui.needs_treaty", list);
            }
            default -> Component.translatable(reason.key);
        };
    }

    /** The composer's hint for one proposal, as far as config proposalPreview and the player's insight allow. */
    Component hint(final TreatyDef def, final ProposalEvaluator.Result res, final int insight)
    {
        final Component name = DiplomacyService.treatyName(def.id);
        final NationsConfig.Preview preview = NationsConfig.PROPOSAL_PREVIEW.get();
        if (preview == NationsConfig.Preview.HIDDEN)
        {
            return Component.translatable("colonynations.gui.hint.hidden", name);
        }
        if (insight < Diplomacy.MET)
        {
            return Component.translatable("colonynations.gui.hint.unknown", name);
        }
        if (preview == NationsConfig.Preview.FULL && insight >= Diplomacy.DEALT)
        {
            return Component.translatable("colonynations.gui.hint.full", name, DiplomacyService.fmt(res.utility()), DiplomacyService.fmt(res.terms()),
                DiplomacyService.fmt(res.relation()), DiplomacyService.fmt(res.needs()), DiplomacyService.fmt(res.risk()),
                DiplomacyService.fmt(res.threshold()));
        }
        return switch (res.hint())
        {
            case 1 -> Component.translatable("colonynations.gui.hint.likely", name);
            case 0 -> Component.translatable("colonynations.gui.hint.undecided", name);
            default -> Component.translatable("colonynations.gui.hint.unlikely", name, Component.translatable(res.reason().key));
        };
    }

    // ------------------------------------------------------------------------------------------------ other pages

    private void confirmBreak(final List<Row> rows, final Nation self, final Treaty t)
    {
        final Nation ai = state().nation(t.a.equals(self.id) ? t.b : t.a);
        final TreatyDef def = content().treaties.get(t.type);
        rows.add(Row.line(Component.translatable("colonynations.gui.confirm_break", DiplomacyService.treatyName(t.type), DiplomacyService.name(ai),
            DiplomacyService.signed(def == null ? -30 : def.breakOpinion), String.valueOf(Treaties.BREAK_DECAY_DAYS),
            DiplomacyService.signed(def == null ? -25 : def.breakTrust)), NationsViewPayload.WARN));
        for (final Treaty other : Treaties.between(state(), t.a, t.b, state().day))
        {
            final TreatyDef od = content().treaties.get(other.type);
            if (other != t && od != null && od.requiresTreaties.contains(t.type) && (def == null || !def.includes.contains(other.type)))
            {
                rows.add(Row.line(Component.translatable("colonynations.gui.confirm_lapse", DiplomacyService.treatyName(other.type)),
                    NationsViewPayload.WARN));
            }
        }
        rows.add(Row.button(Component.translatable("colonynations.gui.break_question"), "break:" + t.id, Component.translatable("colonynations.gui.break_it")));
        rows.add(Row.button(Component.translatable("colonynations.gui.keep_question"), "nation:" + (ai == null ? "" : ai.id),
            Component.translatable("colonynations.gui.keep")));
    }

    private void ledger(final List<Row> rows, final Nation self, final String other)
    {
        final List<LedgerEntry> entries = Ledger.read(state(), self.id, other, LEDGER_ROWS);
        if (entries.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.ledger_empty")));
        }
        for (final LedgerEntry e : entries)
        {
            final Object[] args = new Object[e.args.size()];
            for (int i = 0; i < args.length; i++)
            {
                args[i] = arg(e.args.get(i));
            }
            rows.add(Row.line(Component.translatable("colonynations.gui.ledger_line", String.valueOf(e.day), Component.translatable(e.key, args))));
        }
    }

    Object arg(final String a)
    {
        if (a == null)
        {
            return "";
        }
        if (a.startsWith("res:"))
        {
            return EventService.resName(a.substring("res:".length()));
        }
        if (a.startsWith(Ledger.KEY))
        {
            return Component.translatable(a.substring(Ledger.KEY.length()));
        }
        if (a.startsWith(Ledger.NATION))
        {
            final Nation n = state().nation(a.substring(Ledger.NATION.length()));
            return n == null ? Component.literal(a.substring(Ledger.NATION.length())) : DiplomacyService.name(n);
        }
        if (a.startsWith(Ledger.TREATY))
        {
            return DiplomacyService.treatyName(a.substring(Ledger.TREATY.length()));
        }
        if (a.startsWith(Ledger.TOWN))
        {
            final Settlement t = state().settlement(a.substring(Ledger.TOWN.length()));
            return t == null ? "?" : t.name;
        }
        if (a.startsWith(Ledger.ITEM))
        {
            return TradeService.itemName(a.substring(Ledger.ITEM.length()));
        }
        if (a.startsWith(Ledger.CARGO))
        {
            return TradeService.cargoText(a);
        }
        if (a.startsWith(Ledger.PROJECT))
        {
            return Component.translatable("colonynations.project." + a.substring(Ledger.PROJECT.length()));
        }
        return a;
    }

    /** AI-to-AI treaties and embargoes of {@code ai} with nations this player knows (spec B6: the political map). */
    private void dealings(final List<Row> rows, final ServerPlayer player, final Nation self, final Nation ai, final long day)
    {
        final WorldState state = state();
        final String uuid = player.getStringUUID();
        final List<Row> lines = new ArrayList<>();
        for (final Relation r : state.relations.values())
        {
            if (!r.a.equals(ai.id) && !r.b.equals(ai.id))
            {
                continue;
            }
            final Nation other = state.nation(r.other(ai.id));
            if (other == null || !other.isAi() || !(Diplomacy.knows(other, uuid) || Diplomacy.knows(other, self.ownerUuid)))
            {
                continue;
            }
            final List<Treaty> ts = Treaties.between(state, ai.id, other.id, day);
            if (ts.isEmpty() && !r.embargo)
            {
                continue;
            }
            final MutableComponent names = Component.empty();
            for (int i = 0; i < ts.size(); i++)
            {
                names.append(i == 0 ? Component.empty() : Component.literal(", ")).append(DiplomacyService.treatyName(ts.get(i).type));
            }
            if (r.embargo)
            {
                names.append(ts.isEmpty() ? Component.empty() : Component.literal(", ")).append(Component.translatable("colonynations.gui.embargo_word"));
            }
            lines.add(Row.line(Component.translatable("colonynations.gui.dealing_line", DiplomacyService.name(other), names),
                r.embargo ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        }
        if (!lines.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.dealings_header"), NationsViewPayload.HEADER));
            rows.addAll(lines);
        }
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** A modifier reason: "key" or "key|treatyType". */
    static Component reason(final String reason)
    {
        final int bar = reason.indexOf('|');
        if (bar < 0)
        {
            return Component.translatable(reason);
        }
        final String key = reason.substring(0, bar);
        final String type = reason.substring(bar + 1);
        if (key.equals(Treaties.BREAK_REASON))
        {
            return Component.translatable(Treaties.BREAK_REASON + "_named", DiplomacyService.treatyName(type));
        }
        return Component.translatable(key, DiplomacyService.treatyName(type));
    }

    static Component standingText(final Standing s)
    {
        return Component.translatable(s.translationKey());
    }

    static int styleOf(final Standing s)
    {
        return s.level() > 0 ? NationsViewPayload.GOOD : s.level() < 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN;
    }
}
