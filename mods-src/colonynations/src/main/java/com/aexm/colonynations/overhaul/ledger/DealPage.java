package com.aexm.colonynations.overhaul.ledger;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.diplomacy.Agendas;
import com.aexm.colonynations.overhaul.diplomacy.Deals;
import com.aexm.colonynations.overhaul.diplomacy.Pacts;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Realm Ledger's deal page, {@code diplomacy/deal/<faction id>[.<treaty>]} (spec 10 sections 6.5 and 8; design 8.7
 * and 8.11), Phase 5 part 3a: for each treaty the reader's faction could propose to an AI faction, the AI's willingness
 * as a bar with the reasons that weigh most; per treaty the whole breakdown and the payments that could go with it,
 * each sent by envoy from the capital (Sovereign or a Lord); the AI's counter-offers that still hold, to accept.
 * How much is shown follows 01's {@code proposalPreview} (FULL numbers from Dealt insight, HINTS a rounded bar and the
 * reasons' direction, HIDDEN nothing) and part 2a's visibility (grievances from a delegation, the hidden agenda once
 * known; otherwise their share is "reasons you cannot see").
 */
public final class DealPage
{
    public static final String PAGE = "deal";
    private static final String MODULE = "overhaul";
    private static final String KEY = "colonynations.overhaul.ledger.deal.";
    private static final String PROPOSE = "propose_";
    private static final String RECURRING = "r";
    private static final String ACCEPT = "accept_";

    private DealPage()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.DIPLOMACY, PAGE, LinkId.COVER, MODULE, DealPage::build));
    }

    /** The deal page with {@code factionId} (all treaties). */
    public static String link(final String factionId)
    {
        return new LinkId(Chapter.DIPLOMACY, PAGE, factionId).toString();
    }

    /** The deal page of one treaty with {@code factionId}. */
    public static String link(final String factionId, final String treaty)
    {
        return new LinkId(Chapter.DIPLOMACY, PAGE, factionId + "." + treaty).toString();
    }

    /** How much of the AI's judgement the reader sees. */
    enum Show
    {
        NOTHING,
        HINTS,
        FULL
    }

    static PageSnapshot build(final LedgerContext c)
    {
        final WorldState state = c.state();
        final Nation own = c.own();
        final List<LedgerBlock> out = new ArrayList<>();
        final Component title = Component.translatable(KEY + "title");
        if (!Deals.settings.any())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "off"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        if (own == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "no_faction"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        final String entity = c.link() == null ? "" : c.link().entity();
        final int dot = entity.lastIndexOf('.');
        final String fid = dot < 0 ? entity : entity.substring(0, dot);
        final String treaty = dot < 0 ? null : entity.substring(dot + 1);
        if (fid.isEmpty() || fid.equals(own.id))
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "choose"), LedgerBlock.MUTED));
            out.add(LedgerBlock.link(Component.translatable(KEY + "leader_own"), LeaderPage.link(own.id)));
            return new PageSnapshot(title, out);
        }
        final Nation other = state.nation(fid);
        if (other == null || other.ended() || state.relation(own.id, other.id) == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "unknown"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        if (!other.isAi())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "player", other.name), LedgerBlock.MUTED));
            out.add(LedgerBlock.link(Component.translatable(KEY + "leader", other.name), LeaderPage.link(other.id)));
            return new PageSnapshot(title, out);
        }
        final Content content = c.service().content();
        final long day = c.day();
        final boolean may = Outposts.mayCharter(own, c.uuid());
        Component status = Component.empty();
        if (c.acting() && may && c.action() != null)
        {
            status = act(c, own, other, content, c.action());
        }
        final Show show = show(other, own, c.uuid());
        final Envoy road = Envoys.onTheRoad(state, own.id, other.id);
        out.add(LedgerBlock.styled(Component.translatable(KEY + "header", DiplomacyService.name(other)), LedgerBlock.HEADER));
        if (road != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "envoy", String.valueOf(Math.max(0, road.answerDay - day))), LedgerBlock.GOOD));
        }
        for (final Deals.Counter k : Deals.counters(state, own.id, other.id, day))
        {
            if (treaty != null && !treaty.equals(k.treaty))
            {
                continue;
            }
            final Component line = Component.translatable(KEY + "counter", DiplomacyService.treatyName(k.treaty), String.valueOf(k.ask),
                String.valueOf(k.daysLeft(day) + 1));
            out.add(may ? new LedgerBlock(line, LedgerBlock.GOOD, ACCEPT + k.treaty, "", Component.translatable(KEY + "accept"))
                : LedgerBlock.styled(line, LedgerBlock.GOOD));
        }
        if (Deals.settings.payments())
        {
            out.add(LedgerBlock.styled(Component.translatable(Deals.canPay(own) ? KEY + "dues" : KEY + "no_economy"), LedgerBlock.MUTED));
        }
        if (!may)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "may_not"), LedgerBlock.MUTED));
        }
        final TreatyDef one = treaty == null ? null : content.treaties.get(treaty);
        if (treaty != null && one != null && offered(one))
        {
            detail(c, out, state, content, own, other, one, day, show, may && road == null);
            out.add(LedgerBlock.link(Component.translatable(KEY + "back", other.name), link(other.id)));
        }
        else
        {
            overview(c, out, state, content, own, other, day, show);
        }
        out.add(LedgerBlock.link(Component.translatable(KEY + "leader", other.name), LeaderPage.link(other.id)));
        return new PageSnapshot(title, out, status);
    }

    /** The treaties 01's composer offers (proposable, offered, tribute only while treaties of submission are on). */
    static boolean offered(final TreatyDef def)
    {
        return def.proposable && !(def.subordinate && !com.aexm.colonynations.diplomacy.Subordination.enabled) && Treaties.offered(def);
    }

    private static Component act(final LedgerContext c, final Nation own, final Nation other, final Content content, final String action)
    {
        if (action.startsWith(ACCEPT))
        {
            final TreatyDef def = content.treaties.get(action.substring(ACCEPT.length()));
            return def == null ? Component.translatable("colonynations.overhaul.deal.lapsed")
                : c.service().diplomacy().acceptCounter(own, other, def);
        }
        if (action.startsWith(PROPOSE))
        {
            final String rest = action.substring(PROPOSE.length());
            final int us = rest.lastIndexOf('_');
            final TreatyDef def = us < 0 ? null : content.treaties.get(rest.substring(0, us));
            final String amount = us < 0 ? "" : rest.substring(us + 1);
            // Part 3b2 (design 8.13): "<pay>r" pays <pay> emeralds Pacts.INSTALLMENTS times, one every Pacts.EVERY days.
            final boolean recurring = amount.endsWith(RECURRING);
            final int pay = us < 0 ? -1 : parse(recurring ? amount.substring(0, amount.length() - RECURRING.length()) : amount);
            if (def == null || !offered(def) || !(recurring ? payableRecurring(own, pay) : payable(own, pay)))
            {
                return Component.translatable("colonynations.diplomacy.not_now");
            }
            return c.service().diplomacy().proposeDeal(c.uuid(), c.player() == null ? null : c.player().getGameProfile().getName(), own,
                other, def, pay, recurring ? Pacts.INSTALLMENTS : 1);
        }
        return Component.empty();
    }

    /** 0, or one of {@link Deals#OFFERS} within the cap while the proposer can pay. */
    static boolean payable(final Nation own, final int pay)
    {
        if (pay == 0)
        {
            return true;
        }
        if (pay < 0 || !Deals.canPay(own) || pay > Deals.settings.maxPayment())
        {
            return false;
        }
        for (final int o : Deals.OFFERS)
        {
            if (o == pay)
            {
                return true;
            }
        }
        return false;
    }

    /** One of {@link Deals#OFFERS} paid {@link Pacts#INSTALLMENTS} times, the sum within the cap, while recurring payments are on. */
    static boolean payableRecurring(final Nation own, final int pay)
    {
        return pay > 0 && Pacts.recurring() && payable(own, pay) && Deals.installments(pay, Pacts.INSTALLMENTS) > 1;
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

    /** 01's proposalPreview with the reader's insight: FULL numbers need Dealt insight, anything needs Met. */
    static Show show(final Nation ai, final Nation own, final String uuid)
    {
        NationsConfig.Preview preview;
        try
        {
            preview = NationsConfig.PROPOSAL_PREVIEW.get();
        }
        catch (final RuntimeException e)
        {
            preview = NationsConfig.Preview.HINTS;
        }
        final int insight = Math.max(Diplomacy.insight(ai, uuid), Diplomacy.insight(ai, own.ownerUuid));
        if (preview == NationsConfig.Preview.HIDDEN || insight < Diplomacy.MET)
        {
            return Show.NOTHING;
        }
        return preview == NationsConfig.Preview.FULL && insight >= Diplomacy.DEALT ? Show.FULL : Show.HINTS;
    }

    private static void overview(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Content content, final Nation own,
                                 final Nation other, final long day, final Show show)
    {
        final Relation r = state.relation(own.id, other.id);
        for (final TreatyDef def : content.treaties.values())
        {
            if (!offered(def))
            {
                continue;
            }
            final ProposalEvaluator.Result res = evaluate(state, content, own, other, def, day);
            if (res.reason() == ProposalEvaluator.Reason.ALREADY_ACTIVE)
            {
                continue;
            }
            final Component name = DiplomacyService.treatyName(def.id);
            if (ProposalEvaluator.hard(res.reason()))
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "blocked", name, Component.translatable(res.reason().key)), LedgerBlock.MUTED));
                continue;
            }
            if (Treaties.onCooldown(r, def.id, day))
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "cooldown", name, String.valueOf(Treaties.cooldownLeft(r, def.id, day))),
                    LedgerBlock.MUTED));
                continue;
            }
            final Deals.Deal deal = Deals.judge(state, content, other, own, res, 0, day);
            out.add(LedgerBlock.link(willingLine(name, deal, show), link(other.id, def.id)));
            if (show != Show.NOTHING && deal != null)
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "reasons", reasons(visible(state, own, other, day, deal.parts()), show, 3)),
                    LedgerBlock.MUTED));
            }
        }
    }

    private static void detail(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Content content, final Nation own,
                               final Nation other, final TreatyDef def, final long day, final Show show, final boolean send)
    {
        final Component name = DiplomacyService.treatyName(def.id);
        out.add(LedgerBlock.styled(name, LedgerBlock.HEADER));
        final ProposalEvaluator.Result res = evaluate(state, content, own, other, def, day);
        if (res.reason() == ProposalEvaluator.Reason.ALREADY_ACTIVE || ProposalEvaluator.hard(res.reason()))
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "blocked", name, Component.translatable(res.reason().key)), LedgerBlock.MUTED));
            return;
        }
        final Relation r = state.relation(own.id, other.id);
        final boolean cooldown = Treaties.onCooldown(r, def.id, day);
        if (cooldown)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "cooldown", name, String.valueOf(Treaties.cooldownLeft(r, def.id, day))),
                LedgerBlock.MUTED));
        }
        final Deals.Deal deal = Deals.judge(state, content, other, own, res, 0, day);
        if (deal == null)
        {
            return;
        }
        out.add(LedgerBlock.styled(willingLine(Component.translatable(KEY + "willing"), deal, show), LedgerBlock.PLAIN));
        if (show != Show.NOTHING)
        {
            for (final Deals.Part p : visible(state, own, other, day, deal.parts()))
            {
                if (Math.abs(p.value()) >= 0.005)
                {
                    out.add(LedgerBlock.styled(Component.translatable(KEY + "part", Component.translatable(p.term().key()), amount(p.value(), show)),
                        p.value() > 0 ? LedgerBlock.GOOD : LedgerBlock.WARN));
                }
            }
        }
        if (show == Show.FULL)
        {
            out.add(LedgerBlock.styled(switch (deal.verdict())
            {
                case ACCEPT -> Component.translatable(KEY + "verdict_accept");
                case COUNTER -> Component.translatable(KEY + "verdict_counter", String.valueOf(deal.ask()));
                case REFUSE -> Component.translatable(KEY + "verdict_refuse", Component.translatable(
                    deal.worst() == null ? deal.reason().key : deal.worst().key()));
            }, LedgerBlock.MUTED));
        }
        final List<Integer> pays = new ArrayList<>();
        pays.add(0);
        if (Deals.canPay(own))
        {
            for (final int o : Deals.OFFERS)
            {
                if (o <= Deals.settings.maxPayment())
                {
                    pays.add(o);
                }
            }
        }
        for (final int pay : pays)
        {
            final Deals.Deal d = pay == 0 ? deal : Deals.judge(state, content, other, own, res, pay, day);
            final Component line = show == Show.NOTHING
                ? Component.translatable(pay == 0 ? KEY + "offer_none_hidden" : KEY + "offer_hidden", String.valueOf(pay))
                : pay == 0 ? Component.translatable(KEY + "offer_none", pct(d.willingness(), show))
                : Component.translatable(KEY + "offer", String.valueOf(pay), pct(d.willingness(), show));
            out.add(send && !cooldown ? new LedgerBlock(line, LedgerBlock.PLAIN, PROPOSE + def.id + "_" + pay, "", Component.translatable(KEY + "send"))
                : LedgerBlock.styled(line, LedgerBlock.PLAIN));
        }
        // Part 3b2 (design 8.13): the same offers paid in installments, valued at Pacts.RECURRING_WEIGHT of their sum.
        for (final int pay : pays)
        {
            if (!payableRecurring(own, pay))
            {
                continue;
            }
            final Deals.Deal d = Deals.judge(state, content, other, own, res, pay, Pacts.INSTALLMENTS, day);
            final String n = String.valueOf(Pacts.INSTALLMENTS);
            final String every = String.valueOf(Pacts.EVERY);
            final Component line = show == Show.NOTHING
                ? Component.translatable(KEY + "offer_recurring_hidden", String.valueOf(pay), n, every)
                : Component.translatable(KEY + "offer_recurring", String.valueOf(pay), n, every, pct(d.willingness(), show));
            out.add(send && !cooldown
                ? new LedgerBlock(line, LedgerBlock.PLAIN, PROPOSE + def.id + "_" + pay + RECURRING, "", Component.translatable(KEY + "send"))
                : LedgerBlock.styled(line, LedgerBlock.PLAIN));
        }
    }

    private static ProposalEvaluator.Result evaluate(final WorldState state, final Content content, final Nation own, final Nation other,
                                                     final TreatyDef def, final long day)
    {
        double aggressiveness;
        try
        {
            aggressiveness = NationsConfig.AGGRESSIVENESS.get();
        }
        catch (final RuntimeException e)
        {
            aggressiveness = 1.0;
        }
        return Diplomacy.evaluate(state, content, own, other, def, day, aggressiveness, DiplomacyService::modLoaded, null);
    }

    /** "Name ████░░░░░░ 42%" (FULL), "... about 40%" (HINTS), or "their answer cannot be read". */
    private static Component willingLine(final Component name, final Deals.Deal deal, final Show show)
    {
        if (show == Show.NOTHING || deal == null)
        {
            return Component.translatable(KEY + "line_hidden", name);
        }
        final int w = show == Show.FULL ? deal.willingness() : rounded(deal.willingness());
        return Component.translatable(show == Show.FULL ? KEY + "line_full" : KEY + "line_hint", name, Deals.bar(w), w + "%");
    }

    private static String pct(final int w, final Show show)
    {
        return (show == Show.FULL ? w : rounded(w)) + "%";
    }

    static int rounded(final int w)
    {
        return Math.round(w / 10f) * 10;
    }

    /**
     * The parts the reader may see: grievances only from a delegation (while part 2a's visibility rules run), the hidden
     * agenda only once known; their sum goes to {@link Deals.Term#OTHER}.
     */
    static List<Deals.Part> visible(final WorldState state, final Nation own, final Nation other, final long day, final List<Deals.Part> parts)
    {
        final boolean griev = !Visibility.settings.visibility() || Visibility.shows(state, own.id, other.id, day, Visibility.DELEGATION);
        final boolean secret = Agendas.knows(state, own.id, other.id, day);
        final List<Deals.Part> out = new ArrayList<>();
        double hidden = 0;
        for (final Deals.Part p : parts)
        {
            if (p.term() == Deals.Term.GRIEVANCE && !griev || p.term() == Deals.Term.SECRET && !secret)
            {
                hidden += p.value();
                continue;
            }
            out.add(p);
        }
        if (Math.abs(hidden) >= 0.005)
        {
            out.add(new Deals.Part(Deals.Term.OTHER, Math.round(hidden * 100) / 100.0));
        }
        return out;
    }

    private static Component reasons(final List<Deals.Part> parts, final Show show, final int n)
    {
        final List<Deals.Part> top = parts.stream().filter(p -> Math.abs(p.value()) >= 0.005)
            .sorted(java.util.Comparator.comparingDouble((Deals.Part p) -> -Math.abs(p.value()))).limit(n).toList();
        final MutableComponent out = Component.empty();
        for (int i = 0; i < top.size(); i++)
        {
            final Deals.Part p = top.get(i);
            out.append(i == 0 ? Component.empty() : Component.literal(", "))
                .append(Component.translatable(KEY + "reason", Component.translatable(p.term().key()), amount(p.value(), show)));
        }
        return out;
    }

    /** FULL: "+3.5"; HINTS: "+" or "-". */
    private static String amount(final double v, final Show show)
    {
        if (show != Show.FULL)
        {
            return v >= 0 ? "+" : "-";
        }
        return (v >= 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", v);
    }
}
