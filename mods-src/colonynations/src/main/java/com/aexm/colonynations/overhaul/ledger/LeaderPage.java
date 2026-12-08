package com.aexm.colonynations.overhaul.ledger;

import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.diplomacy.Denouncement;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.GrievanceScore;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.diplomacy.Reliability;
import com.aexm.colonynations.overhaul.diplomacy.Agendas;
import com.aexm.colonynations.overhaul.diplomacy.Confederation;
import com.aexm.colonynations.overhaul.diplomacy.Pacts;
import com.aexm.colonynations.overhaul.order.MinorEnvoys;
import com.aexm.colonynations.overhaul.order.MinorFactions;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.overhaul.diplomacy.Promise;
import com.aexm.colonynations.overhaul.diplomacy.Promises;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.War;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The Realm Ledger's leader page, {@code diplomacy/leader[/<faction id>]} (spec 10 design 16 and 8.8), Phase 5 part 1:
 * Reliability (8.3), grievances both ways (8.4), declared friendship and denouncements (8.5), with the action to denounce
 * (asked twice; the reader's faction's Sovereign or a Lord). Without an entity it shows the reader's own faction and links
 * each faction it has met. A faction the reader's faction has not met gets a line that names nothing (spec 09 S09-1).
 * Part 2 (design 8.9) adds the visibility level with the delegation and embassy exchanges, hides the other faction's
 * Reliability and grievance below a delegation, and shows the other leader's agendas (the hidden one only when known).
 * Part 2b (design 8.10) adds promises: those running and ended between the two, a request to answer (Promise, Refuse),
 * and the three requests the reader's faction may make. Part 3a (design 8.11) links an AI faction's deal page
 * ({@link DealPage}). Every number is shown with what it does (Rule 10).
 */
public final class LeaderPage
{
    public static final String PAGE = "leader";
    private static final String MODULE = "overhaul";
    private static final String KEY = "colonynations.overhaul.ledger.leader.";
    private static final String DENOUNCE = "denounce";
    private static final String CONFIRM = "denounce_confirm";
    private static final String DELEGATE = "delegate";
    private static final String EMBASSY = "embassy";
    private static final String ASK = "ask_";
    private static final String YES = "promise_yes";
    private static final String NO = "promise_no";
    private static final String TYPE = "alliance_";
    private static final String HELP_WEAK = "help_weak_";
    private static final String HELP_CAPITAL = "help_capital_";
    private static final String ABSORB = "absorb";
    private static final String ABSORB_CONFIRM = "absorb_confirm";
    private static final String ENVOY = "envoy_send";
    private static final String LEVY = "envoy_levy";

    private LeaderPage()
    {
    }

    /** Registers the page (mod construction, after the Ledger's own pages). */
    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.DIPLOMACY, PAGE, LinkId.COVER, MODULE, LeaderPage::build));
    }

    /** The link of one faction's leader page. */
    public static String link(final String factionId)
    {
        return new LinkId(Chapter.DIPLOMACY, PAGE, factionId).toString();
    }

    static PageSnapshot build(final LedgerContext c)
    {
        final WorldState state = c.state();
        final Nation own = c.own();
        final List<LedgerBlock> out = new ArrayList<>();
        final Component title = Component.translatable(KEY + "title");
        if (!DiplomacyRules.settings.any() && !Visibility.settings.any() && !Promises.settings.any()
            && !com.aexm.colonynations.overhaul.diplomacy.Deals.settings.any() && !Pacts.settings.any() && !absorbing()
            && !MinorEnvoys.settings.enabled() && !com.aexm.colonynations.overhaul.diplomacy.Crises.settings.enabled())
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
        if (entity.isEmpty() || entity.equals(own.id))
        {
            overview(c, state, own, out);
            return new PageSnapshot(title, out);
        }
        final Nation other = state.nation(entity);
        if (other == null || other.ended() || state.relation(own.id, other.id) == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "unknown"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        final long day = c.day();
        Component status = Component.empty();
        final boolean may = Outposts.mayCharter(own, c.uuid());
        boolean asking = false;
        boolean absorbAsking = false;
        if (c.acting() && may)
        {
            if (DENOUNCE.equals(c.action()))
            {
                asking = true;
            }
            else if (ABSORB.equals(c.action()) && sovereign(own, c.uuid()))
            {
                absorbAsking = true;
            }
            else if (ABSORB_CONFIRM.equals(c.action()) && sovereign(own, c.uuid()) && absorbing())
            {
                // Part 3d (design 8.15): the Sovereign absorbs the allied AI faction for good.
                final String refused = Confederation.check(state, c.service().content(), own, other, day);
                if (refused == null)
                {
                    final int moved = Confederation.merge(state, own, other, day, com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
                    com.aexm.colonynations.overhaul.server.DiplomacyService.postMerged(c.service());
                    c.service().markDirty();
                    out.add(LedgerBlock.styled(Component.translatable(KEY + "absorbed", other.name, String.valueOf(moved)), LedgerBlock.GOOD));
                    out.add(LedgerBlock.link(Component.translatable(KEY + "back"), link(own.id)));
                    return new PageSnapshot(title, out, Component.translatable(KEY + "absorbed", other.name, String.valueOf(moved)));
                }
                status = Component.translatable(refused);
            }
            else if (CONFIRM.equals(c.action()))
            {
                final Denouncements.Verdict v = Denouncements.denounce(state, c.service().content(), own.id, other.id, day,
                    com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
                c.service().markDirty();
                status = v == Denouncements.Verdict.OK ? Component.translatable(KEY + "denounced", other.name)
                    : Component.translatable(v.key());
            }
            else if (DELEGATE.equals(c.action()) || EMBASSY.equals(c.action()))
            {
                final Visibility.Kind kind = DELEGATE.equals(c.action()) ? Visibility.Kind.DELEGATION : Visibility.Kind.EMBASSY;
                final Visibility.Verdict v = Visibility.exchange(state, c.service().content(), kind, own.id, other.id, day,
                    com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
                c.service().markDirty();
                status = v == Visibility.Verdict.OK ? Component.translatable(KEY + "exchanged_" + kind.id(), other.name)
                    : Component.translatable(v.key());
            }
            else if (c.action() != null && c.action().startsWith(ASK) && Promises.Kind.byId(c.action().substring(ASK.length())) != null)
            {
                final Promises.Kind kind = Promises.Kind.byId(c.action().substring(ASK.length()));
                final Settlement o = kind == Promises.Kind.OUTPOST ? Promises.nearestOutpost(state, own.id, other) : null;
                final Promises.Verdict v = Promises.ask(state, c.service().content(), kind, own.id, other.id, o == null ? null : o.id, day,
                    com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
                c.service().markDirty();
                status = Component.translatable(v.key());
            }
            else if (c.action() != null && c.action().startsWith(TYPE)
                && com.aexm.colonynations.overhaul.diplomacy.Alliances.Type.of(c.action().substring(TYPE.length())) != null)
            {
                final com.aexm.colonynations.overhaul.diplomacy.Alliances.Type type =
                    com.aexm.colonynations.overhaul.diplomacy.Alliances.Type.of(c.action().substring(TYPE.length()));
                final String refused = com.aexm.colonynations.overhaul.diplomacy.Alliances.choose(state, own.id, other.id, type, day);
                c.service().markDirty();
                status = refused == null ? Component.translatable(KEY + "alliance_chosen", other.name, Component.translatable(type.key()))
                    : Component.translatable(refused);
            }
            else if (c.action() != null && (c.action().startsWith(HELP_WEAK) || c.action().startsWith(HELP_CAPITAL)))
            {
                // Part 3b2 (design 8.13): ask our allies in a war for help against a town of the enemy.
                final boolean capital = c.action().startsWith(HELP_CAPITAL);
                final War w = war(state, c.action().substring(capital ? HELP_CAPITAL.length() : HELP_WEAK.length()));
                final Nation enemy = w == null ? null : state.nation(own.id.equals(w.attacker) ? w.defender : w.attacker);
                final Settlement target = enemy == null ? null : capital ? state.settlement(enemy.capital) : Pacts.weakest(state, w, enemy);
                final String refused = Pacts.ask(state, w, own.id, target == null ? null : target.id, day,
                    com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
                c.service().markDirty();
                status = refused == null ? Component.translatable(KEY + "help_asked", target.name == null ? target.id : target.name)
                    : Component.translatable(refused);
            }
            else if (ENVOY.equals(c.action()))
            {
                // Phase 6 part 2 (design 9.6): one envoy token placed with this minor faction.
                final MinorEnvoys.Verdict v = MinorEnvoys.send(state, own.id, other.id, day);
                c.service().markDirty();
                status = v == MinorEnvoys.Verdict.OK ? Component.translatable(KEY + "envoy_sent", other.name) : Component.translatable(v.key());
            }
            else if (LEVY.equals(c.action()))
            {
                final MinorEnvoys.Verdict v = MinorEnvoys.levy(state, own.id, other.id, day);
                c.service().markDirty();
                final MinorRecord rec = state.overhaul.minors.get(other.id);
                status = v == MinorEnvoys.Verdict.OK && rec != null
                    ? Component.translatable(KEY + "levied", String.valueOf(rec.levyGuards), other.name, n1(rec.levyGuards * MinorEnvoys.LEVY_COST))
                    : Component.translatable(v.key());
            }
            else if (YES.equals(c.action()) || NO.equals(c.action()))
            {
                final Promise req = request(state, other.id, own.id);
                final Promises.Verdict v = Promises.answer(state, c.service().content(), own.id, other.id, YES.equals(c.action()), day,
                    com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
                c.service().markDirty();
                status = v == Promises.Verdict.OK && req != null ? Component.translatable(KEY + "promised_you", other.name, what(state, req))
                    : v == Promises.Verdict.REFUSED ? Component.translatable(KEY + "refused_you", other.name) : Component.translatable(v.key());
            }
        }
        out.add(LedgerBlock.styled(DiplomacyService.name(other), LedgerBlock.HEADER));
        if (com.aexm.colonynations.overhaul.diplomacy.Deals.settings.any() && other.isAi())
        {
            // Part 3a (design 8.11): the deal page with the willingness bar.
            out.add(LedgerBlock.link(Component.translatable(KEY + "deals", other.name), DealPage.link(other.id)));
        }
        visibility(c, out, state, own, other, day, may);
        final boolean seen = Visibility.shows(state, own.id, other.id, day, Visibility.DELEGATION);
        if (seen)
        {
            reliability(out, state, other, "reliability_them");
        }
        reliability(out, state, own, "reliability_you");
        if (seen)
        {
            grievance(out, state, other.id, own.id, "grievance_them");
        }
        else if (DiplomacyRules.settings.reliability() || DiplomacyRules.settings.grievances())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "unseen"), LedgerBlock.MUTED));
        }
        grievance(out, state, own.id, other.id, "grievance_you");
        agendas(c, out, state, own, other, day);
        friendship(c, out, state, own, other, day);
        alliance(out, state, own, other, day, may);
        pacts(out, state, own, other, day, may);
        envoys(out, state, c.service().content(), own, other, day, may);
        absorb(c, out, state, own, other, day, absorbAsking);
        denouncements(out, state, own, other, day);
        promises(c, out, state, own, other, day, may);
        if (may)
        {
            final Denouncements.Verdict v = Denouncements.check(state, c.service().content(), own.id, other.id, day);
            if (v == Denouncements.Verdict.OK && asking)
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "denounce_warn", other.name,
                    String.valueOf(DiplomacyRules.settings.denounceDays()), n1(Grievances.value(state, other.id, own.id)
                        + c.service().content().grievanceRules.getOrDefault(Grievances.DENOUNCE, new com.aexm.colonynations.data.GrievanceRuleDef()).value),
                    String.valueOf(Denouncements.FORMAL_WAR_DAYS)), LedgerBlock.WARN));
                out.add(LedgerBlock.action(Component.translatable(KEY + "denounce_confirm"), CONFIRM, Component.translatable(KEY + "confirm")));
            }
            else if (v == Denouncements.Verdict.OK)
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "denounce_offer", other.name), DENOUNCE, Component.translatable(KEY + "denounce")));
            }
            else if (v != Denouncements.Verdict.OFF && v != Denouncements.Verdict.INVALID && v != Denouncements.Verdict.ALREADY)
            {
                out.add(LedgerBlock.styled(Component.translatable(v.key()), LedgerBlock.MUTED));
            }
        }
        out.add(LedgerBlock.link(Component.translatable(KEY + "back"), link(own.id)));
        return new PageSnapshot(title, out, status);
    }

    private static void overview(final LedgerContext c, final WorldState state, final Nation own, final List<LedgerBlock> out)
    {
        out.add(LedgerBlock.styled(DiplomacyService.name(own), LedgerBlock.HEADER));
        reliability(out, state, own, "reliability_you");
        if (com.aexm.colonynations.overhaul.diplomacy.Crises.settings.enabled())
        {
            // Phase 6 part 4 (design 10.3): the crises page, from the reader's own leader page.
            out.add(LedgerBlock.link(Component.translatable(KEY + "crises_link"), CrisisPage.link()));
        }
        final List<Nation> met = new ArrayList<>();
        for (final Relation r : state.relations.values())
        {
            if (r.a.equals(own.id) || r.b.equals(own.id))
            {
                final Nation n = state.nation(r.other(own.id));
                if (n != null && !n.ended())
                {
                    met.add(n);
                }
            }
        }
        met.sort(Comparator.comparing((Nation n) -> n.name == null ? "" : n.name).thenComparing(n -> n.id));
        if (met.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "none_met"), LedgerBlock.MUTED));
            return;
        }
        out.add(LedgerBlock.styled(Component.translatable(KEY + "known"), LedgerBlock.HEADER));
        final long day = c.day();
        for (final Nation n : met)
        {
            final double r = Reliability.of(state, n.id);
            final Component tags = tags(state, c, own, n, day);
            if (Visibility.shows(state, own.id, n.id, day, Visibility.DELEGATION))
            {
                out.add(LedgerBlock.link(Component.translatable(KEY + "row", n.name, n1(r), level(r), n1(Grievances.value(state, n.id, own.id)),
                    n1(Grievances.value(state, own.id, n.id)), tags), link(n.id)));
            }
            else
            {
                out.add(LedgerBlock.link(Component.translatable(KEY + "row_unseen", n.name,
                    Component.translatable(Visibility.levelKey(Visibility.level(state, own.id, n.id, day))),
                    n1(Grievances.value(state, own.id, n.id)), tags), link(n.id)));
            }
        }
    }

    private static Component tags(final WorldState state, final LedgerContext c, final Nation own, final Nation n, final long day)
    {
        if (DiplomacyRules.friends(state, c.service().content(), own.id, n.id, day))
        {
            return Component.translatable(KEY + "tag_friends");
        }
        if (Denouncements.running(state, own.id, n.id, day) != null)
        {
            return Component.translatable(KEY + "tag_denouncing");
        }
        if (Denouncements.running(state, n.id, own.id, day) != null)
        {
            return Component.translatable(KEY + "tag_denounced");
        }
        return Component.empty();
    }

    /** Part 2 (design 8.1, 8.9): the level, what it shows, and the exchange the reader's faction may ask for next. */
    private static void visibility(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Nation own,
                                   final Nation other, final long day, final boolean may)
    {
        if (!Visibility.settings.visibility())
        {
            return;
        }
        final int level = Visibility.level(state, own.id, other.id, day);
        out.add(LedgerBlock.text(Component.translatable(KEY + "visibility", Component.translatable(Visibility.levelKey(level)),
            String.valueOf(level), Component.translatable("colonynations.overhaul.visibility.shows." + level))));
        if (!may)
        {
            return;
        }
        for (final Visibility.Kind kind : List.of(Visibility.Kind.DELEGATION, Visibility.Kind.EMBASSY))
        {
            final Visibility.Verdict v = Visibility.check(state, kind, own.id, other.id, day);
            if (v == Visibility.Verdict.OK)
            {
                final String cost = n1(Visibility.cost(kind));
                out.add(LedgerBlock.action(Component.translatable(KEY + kind.id() + "_offer", other.name, cost),
                    kind == Visibility.Kind.DELEGATION ? DELEGATE : EMBASSY, Component.translatable(KEY + kind.id() + "_button")));
                return;
            }
            if (kind == Visibility.Kind.EMBASSY && v != Visibility.Verdict.ALREADY && v != Visibility.Verdict.NO_DELEGATION
                || kind == Visibility.Kind.DELEGATION && (v == Visibility.Verdict.AT_WAR || v == Visibility.Verdict.DENOUNCED))
            {
                out.add(LedgerBlock.styled(Component.translatable(v.key()), LedgerBlock.MUTED));
                return;
            }
        }
    }

    /** Part 2 (design 8.2): the other leader's agendas, each condition and whether it holds toward the reader's faction. */
    private static void agendas(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Nation own,
                                final Nation other, final long day)
    {
        if (!Visibility.settings.agendas() || !other.isAi())
        {
            return;
        }
        final com.aexm.colonynations.data.Content content = c.service().content();
        final Relation r = state.relation(own.id, other.id);
        final com.aexm.colonynations.data.AgendaDef pub = Agendas.publicOf(content, other);
        if (pub != null)
        {
            agenda(out, state, content, r, pub, own, other, day, "agenda_public");
        }
        final com.aexm.colonynations.data.AgendaDef hidden = Agendas.hiddenOf(content, other);
        if (hidden != null && Agendas.knows(state, own.id, other.id, day))
        {
            agenda(out, state, content, r, hidden, own, other, day, "agenda_hidden");
        }
        else if (hidden != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "agenda_hidden_unknown"), LedgerBlock.MUTED));
        }
    }

    private static void agenda(final List<LedgerBlock> out, final WorldState state, final com.aexm.colonynations.data.Content content,
                               final Relation r, final com.aexm.colonynations.data.AgendaDef a, final Nation own, final Nation other,
                               final long day, final String key)
    {
        final double v = Agendas.value(r, a.id, other.id);
        out.add(LedgerBlock.styled(Component.translatable(KEY + key, Component.translatable("colonynations.overhaul.agenda." + a.id), signed(v)),
            v > 0 ? LedgerBlock.GOOD : v < 0 ? LedgerBlock.WARN : LedgerBlock.PLAIN));
        for (final Agendas.Check ch : Agendas.checks(state, content, a, other, own, day))
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + (ch.like() ? "likes" : "dislikes") + (ch.holds() ? "_now" : ""),
                condition(ch.condition())), ch.holds() ? (ch.like() ? LedgerBlock.GOOD : LedgerBlock.WARN) : LedgerBlock.MUTED));
        }
    }

    /** A condition's text ("a trade agreement with them", "settlements near ours"). */
    public static Component condition(final String condition)
    {
        if (condition.startsWith(Agendas.TREATY))
        {
            return Component.translatable("colonynations.overhaul.agenda.cond.treaty",
                Component.translatable("colonynations.treaty." + condition.substring(Agendas.TREATY.length())));
        }
        return Component.translatable("colonynations.overhaul.agenda.cond." + condition);
    }

    /** Part 2b (design 8.6, 8.10): promises between the two, a request to answer, and the requests the reader may make. */
    private static void promises(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Nation own, final Nation other,
                                 final long day, final boolean may)
    {
        if (!Promises.settings.promises())
        {
            return;
        }
        final com.aexm.colonynations.data.Content content = c.service().content();
        final String broken = n1(rule(content, Grievances.BROKEN_PROMISE));
        final String reliability = n1(Reliability.BROKEN_PROMISE);
        boolean any = false;
        for (final Promise p : Promises.between(state, own.id, other.id))
        {
            any = true;
            final Component what = what(state, p);
            final boolean mine = own.id.equals(p.promiser);
            final String left = String.valueOf(Math.max(0, p.until - day));
            if (Promise.ASKED.equals(p.state))
            {
                if (!mine)
                {
                    out.add(LedgerBlock.text(Component.translatable(KEY + "promise_waiting", other.name, what, left)));
                    continue;
                }
                out.add(LedgerBlock.styled(Component.translatable(KEY + "promise_asked_you", other.name, what, left), LedgerBlock.WARN));
                if (may)
                {
                    out.add(LedgerBlock.action(p.kindOf() == Promises.Kind.OUTPOST
                            ? Component.translatable(KEY + "promise_yes_offer_outpost", String.valueOf(Promises.OUTPOST_DAYS), reliability, broken)
                            : Component.translatable(KEY + "promise_yes_offer", String.valueOf(Math.max(1, Promises.settings.days())), reliability, broken),
                        YES, Component.translatable(KEY + "promise_yes")));
                    out.add(LedgerBlock.action(Component.translatable(KEY + "promise_no_offer", n1(rule(content, Grievances.REFUSED_PROMISE))), NO,
                        Component.translatable(KEY + "promise_no")));
                }
            }
            else if (p.running())
            {
                out.add(mine ? LedgerBlock.text(Component.translatable(KEY + "promise_you", other.name, what, left, reliability, broken))
                    : LedgerBlock.text(Component.translatable(KEY + "promise_them", other.name, what, left, broken)));
            }
            else
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + (mine ? "promise_ended_you" : "promise_ended_them"), other.name, what,
                    Component.translatable("colonynations.overhaul.promise.state." + p.state), String.valueOf(p.ended)), LedgerBlock.MUTED));
            }
        }
        if (!any)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "promises_none"), LedgerBlock.MUTED));
        }
        if (!may)
        {
            return;
        }
        Promises.Verdict blocked = null;
        for (final Promises.Kind kind : Promises.Kind.values())
        {
            if (kind == Promises.Kind.MISSIONARIES && (!com.aexm.colonynations.religion.Religion.settings.enabled()
                || !com.aexm.colonynations.religion.Missions.settings.missions()))
            {
                continue;
            }
            final Settlement o = kind == Promises.Kind.OUTPOST ? Promises.nearestOutpost(state, own.id, other) : null;
            if (kind == Promises.Kind.OUTPOST && o == null)
            {
                continue;
            }
            final Promises.Verdict v = Promises.check(state, kind, own.id, other.id, o == null ? null : o.id, day);
            if (v == Promises.Verdict.OK)
            {
                final Component what = o == null ? Component.translatable("colonynations.overhaul.promise.kind." + kind.id())
                    : Component.translatable("colonynations.overhaul.promise.kind_outpost", o.name);
                final String days = String.valueOf(kind == Promises.Kind.OUTPOST ? Promises.OUTPOST_DAYS : Math.max(1, Promises.settings.days()));
                out.add(LedgerBlock.action(Component.translatable(KEY + "promise_ask_" + kind.id(), other.name, what, days), ASK + kind.id(),
                    Component.translatable(KEY + "promise_ask")));
            }
            else if (v == Promises.Verdict.COOLDOWN || v == Promises.Verdict.AT_WAR)
            {
                blocked = v;
            }
        }
        if (blocked != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(blocked.key()), LedgerBlock.MUTED));
        }
        else if (other.isAi())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "promise_rule", n1(Promises.AI_ACCEPTS), n1(Promises.AI_ACCEPTS_OUTPOST),
                n1(Promises.AI_FEARS), n1(Promises.AI_FEARS_OUTPOST), n1(Promises.AI_GRUDGE), n1(rule(content, Grievances.REFUSED_PROMISE)),
                String.valueOf(Promises.ASK_DAYS)), LedgerBlock.MUTED));
        }
    }

    /** The open request {@code asker} made of {@code promiser}, or null. */
    private static Promise request(final WorldState state, final String asker, final String promiser)
    {
        for (final Promise p : state.overhaul.diplomacy.requests)
        {
            if (asker.equals(p.asker) && promiser.equals(p.promiser))
            {
                return p;
            }
        }
        return null;
    }

    /** What was asked: the request's own words, an outpost by name. */
    public static Component what(final WorldState state, final Promise p)
    {
        if (p.kindOf() == Promises.Kind.OUTPOST)
        {
            final Settlement o = p.target == null ? null : state.settlement(p.target);
            return Component.translatable("colonynations.overhaul.promise.kind_outpost", o == null || o.name == null ? p.target : o.name);
        }
        return Component.translatable("colonynations.overhaul.promise.kind." + p.kind);
    }

    private static double rule(final com.aexm.colonynations.data.Content content, final String id)
    {
        return content.grievanceRules.getOrDefault(id, new com.aexm.colonynations.data.GrievanceRuleDef()).value;
    }

    private static void reliability(final List<LedgerBlock> out, final WorldState state, final Nation n, final String key)
    {
        if (!DiplomacyRules.settings.reliability())
        {
            return;
        }
        final double r = Reliability.of(state, n.id);
        final Reliability.Level l = Reliability.level(r);
        out.add(LedgerBlock.styled(Component.translatable(KEY + key, n.name, n1(r), level(r), signed(Reliability.value(r))),
            l == Reliability.Level.OATH_BREAKER || l == Reliability.Level.DOUBTFUL ? LedgerBlock.WARN : LedgerBlock.PLAIN));
        if (l == Reliability.Level.OATH_BREAKER)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "oath_breaker", n.name), LedgerBlock.WARN));
        }
    }

    private static void grievance(final List<LedgerBlock> out, final WorldState state, final String holder, final String target, final String key)
    {
        if (!DiplomacyRules.settings.grievances())
        {
            return;
        }
        final GrievanceScore g = state.overhaul.diplomacy.grievances.get(Grievances.key(holder, target));
        if (g == null || g.value < Grievances.FLOOR)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + key + "_none"), LedgerBlock.MUTED));
            return;
        }
        final Component rule = g.lastRule == null ? Component.literal("-") : Component.translatable("colonynations.overhaul.grievance." + g.lastRule);
        out.add(LedgerBlock.styled(Component.translatable(KEY + key, n1(g.value), rule, n1(Grievances.V_GRIEV * g.value)),
            g.value >= Grievances.CASUS_BELLI_AT ? LedgerBlock.WARN : LedgerBlock.PLAIN));
        if (!g.continuing.isEmpty())
        {
            final List<Component> parts = new ArrayList<>();
            for (final String c : g.continuing)
            {
                parts.add(Component.translatable("colonynations.overhaul.grievance." + c));
            }
            out.add(LedgerBlock.styled(Component.translatable(KEY + "continuing", join(parts)), LedgerBlock.MUTED));
        }
        if (g.value >= Grievances.CASUS_BELLI_AT)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + key + "_cb"), LedgerBlock.WARN));
        }
    }

    private static void friendship(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Nation own,
                                   final Nation other, final long day)
    {
        if (!DiplomacyRules.settings.friendship())
        {
            return;
        }
        for (final com.aexm.colonynations.diplomacy.Treaty t : com.aexm.colonynations.diplomacy.Treaties.between(state, own.id, other.id, day))
        {
            if (DiplomacyRules.FRIENDSHIP.equals(t.type))
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "friends", String.valueOf(Math.max(0, t.expiresDay - day))), LedgerBlock.GOOD));
                return;
            }
        }
        final Long last = state.overhaul.diplomacy.friendships.get(Relation.key(own.id, other.id));
        if (last != null && day - last <= DiplomacyRules.FRIENDSHIP_MEMORY_DAYS)
        {
            out.add(LedgerBlock.text(Component.translatable(KEY + "friends_held",
                String.valueOf(DiplomacyRules.FRIENDSHIP_MEMORY_DAYS - (day - last)))));
            return;
        }
        out.add(LedgerBlock.styled(Component.translatable(KEY + "friends_none"), LedgerBlock.MUTED));
    }

    /** Part 3b (design 8.12): the Military Alliance's type, level and bonus, and buttons to change the type. */
    private static void alliance(final List<LedgerBlock> out, final WorldState state, final Nation own, final Nation other, final long day,
                                 final boolean may)
    {
        final com.aexm.colonynations.overhaul.diplomacy.Alliances.Bond bond =
            com.aexm.colonynations.overhaul.diplomacy.Alliances.bond(state, own.id, other.id, day);
        if (bond == null)
        {
            return;
        }
        final long days = Math.max(0, day - bond.since);
        final int level = com.aexm.colonynations.overhaul.diplomacy.Alliances.level(days);
        final long next = com.aexm.colonynations.overhaul.diplomacy.Alliances.daysToNext(days);
        out.add(LedgerBlock.styled(next < 0
            ? Component.translatable(KEY + "alliance_top", Component.translatable(bond.type().key()), String.valueOf(level))
            : Component.translatable(KEY + "alliance_level", Component.translatable(bond.type().key()), String.valueOf(level), String.valueOf(next)),
            LedgerBlock.GOOD));
        out.add(LedgerBlock.styled(Component.translatable(bond.type().key() + ".bonus", String.valueOf(level)), LedgerBlock.MUTED));
        if (!may)
        {
            return;
        }
        for (final com.aexm.colonynations.overhaul.diplomacy.Alliances.Type t : com.aexm.colonynations.overhaul.diplomacy.Alliances.Type.values())
        {
            if (t != bond.type())
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "alliance_change", Component.translatable(t.key())), TYPE + t.id(),
                    Component.translatable(KEY + "alliance_choose")));
            }
        }
    }

    /**
     * Part 3b2 (design 8.13): recurring payments between the two, and for each war of ours in which {@code other} fights
     * on our side the open help request or buttons to ask for one.
     */
    private static void pacts(final List<LedgerBlock> out, final WorldState state, final Nation own, final Nation other, final long day,
                              final boolean may)
    {
        for (final Pacts.Plan p : Pacts.plans(state, own.id))
        {
            if (p.payer.equals(other.id) || p.payee.equals(other.id))
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + (p.payer.equals(own.id) ? "plan_you" : "plan_them"), other.name,
                    String.valueOf(p.amount), String.valueOf(p.left), String.valueOf(Math.max(0, p.next - day)),
                    DiplomacyService.treatyName(p.treaty)), LedgerBlock.MUTED));
            }
        }
        if (!Pacts.settings.coordination())
        {
            return;
        }
        for (final War w : com.aexm.colonynations.war.Wars.wars(state, own.id))
        {
            if (!Pacts.side(w, own.id).contains(other.id))
            {
                continue;
            }
            final Nation enemy = state.nation(own.id.equals(w.attacker) ? w.defender : w.attacker);
            if (enemy == null)
            {
                continue;
            }
            final Pacts.Request r = Pacts.request(state, w, own.id);
            if (r != null)
            {
                final Settlement t = state.settlements.get(r.target);
                out.add(LedgerBlock.styled(Component.translatable(KEY + (r.used ? "help_used" : "help_open"), enemy.name, t == null || t.name == null ? r.target : t.name,
                    Component.translatable(KEY + (r.accepted.contains(other.id) ? "help_yes" : r.refused.contains(other.id) ? "help_no" : "help_player"),
                        other.name), String.valueOf(Math.max(0, r.day + Pacts.REQUEST_DAYS - day))), LedgerBlock.GOOD));
                continue;
            }
            if (!may)
            {
                continue;
            }
            final Settlement weak = Pacts.weakest(state, w, enemy);
            if (weak != null)
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "help_weak", enemy.name, weak.name == null ? weak.id : weak.name),
                    HELP_WEAK + w.id, Component.translatable(KEY + "help_ask")));
            }
            final Settlement cap = state.settlement(enemy.capital);
            if (cap != null && cap.state != com.aexm.colonynations.settlement.SettlementState.RUIN && (weak == null || !cap.id.equals(weak.id)))
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "help_capital", enemy.name, cap.name == null ? cap.id : cap.name),
                    HELP_CAPITAL + w.id, Component.translatable(KEY + "help_ask")));
            }
        }
    }

    /**
     * Phase 6 part 2 (design 9.6): toward a minor faction, the envoys there (yours and the others' you know), its
     * suzerain and the rule, your tokens and the next grant, "Send an envoy" and, for the suzerain, "Levy guards".
     */
    private static void envoys(final List<LedgerBlock> out, final WorldState state, final com.aexm.colonynations.data.Content content,
                               final Nation own, final Nation other, final long day, final boolean may)
    {
        final MinorRecord rec = MinorEnvoys.settings.enabled() ? MinorEnvoys.minor(state, other.id) : null;
        if (rec == null)
        {
            return;
        }
        out.add(LedgerBlock.styled(Component.translatable(KEY + "envoys_head"), LedgerBlock.HEADER));
        final List<Component> parts = new ArrayList<>();
        for (final java.util.Map.Entry<String, Integer> e : rec.envoys.entrySet())
        {
            final Nation f = state.nation(e.getKey());
            if (f != null && (f == own || state.relation(own.id, f.id) != null))
            {
                parts.add(Component.translatable(KEY + "envoys_part", f == own ? Component.translatable(KEY + "envoys_you") : Component.literal(f.name),
                    String.valueOf(e.getValue())));
            }
        }
        out.add(LedgerBlock.text(parts.isEmpty() ? Component.translatable(KEY + "envoys_none")
            : Component.translatable(KEY + "envoys_here", join(parts))));
        final Nation suz = rec.suzerain == null ? null : state.nation(rec.suzerain);
        out.add(LedgerBlock.text(suz == null ? Component.translatable(KEY + "suzerain_none", String.valueOf(MinorEnvoys.SUZERAIN_MIN))
            : Component.translatable(KEY + "suzerain", suz == own ? Component.translatable(KEY + "envoys_you") : Component.literal(suz.name),
                String.valueOf(rec.suzerainSince))));
        if (MinorEnvoys.envoys(rec, own.id) > 0)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "envoy_opinion", n1(MinorEnvoys.OPINION)), LedgerBlock.GOOD));
        }
        // Part 3 (design 9.7): what envoys here give, and what the reader's give it now.
        final com.aexm.colonynations.data.MinorFactionDef t = MinorFactions.template(content, other.government);
        if (t != null)
        {
            out.add(LedgerBlock.text(Component.translatable(KEY + "envoy_offers", n1(MinorEnvoys.PRICE_ONE * 100),
                String.valueOf(MinorEnvoys.SMALL_AT), n1(MinorEnvoys.CULTURE), bonus(t.small), String.valueOf(MinorEnvoys.LARGE_AT), bonus(t.large),
                Component.translatable("colonynations.resource." + t.resource))));
        }
        final List<Component> mine = new ArrayList<>();
        if (MinorEnvoys.envoys(rec, own.id) > 0)
        {
            mine.add(Component.translatable("colonynations.overhaul.minor.bonus.prices",
                n1((1 - MinorEnvoys.tradeFactor(state, content, own.id, other.id)) * 100)));
        }
        if (MinorEnvoys.envoys(rec, own.id) >= MinorEnvoys.SMALL_AT)
        {
            final com.aexm.colonynations.settlement.Settlement home = MinorEnvoys.nearest(state, own.id, state.settlement(rec.settlement));
            if (home != null)
            {
                mine.add(Component.translatable(KEY + "envoy_culture", n1(MinorEnvoys.CULTURE), home.name));
            }
        }
        for (final com.aexm.colonynations.data.MinorFactionDef.Bonus b : MinorEnvoys.bonuses(state, content, rec, own.id))
        {
            if (!"prices".equals(b.kind))
            {
                mine.add(bonus(b));
            }
        }
        final String res = MinorEnvoys.ownResource(state, content, own.id, other.id);
        if (res != null)
        {
            mine.add(Component.translatable(KEY + "envoy_own", Component.translatable("colonynations.resource." + res)));
        }
        if (!mine.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "envoy_yours", join(mine)), LedgerBlock.GOOD));
        }
        out.add(LedgerBlock.text(Component.translatable(KEY + "envoy_tokens", String.valueOf(MinorEnvoys.tokens(state, own.id)),
            String.valueOf(MinorEnvoys.placed(state, own.id)), String.valueOf(MinorEnvoys.grant(own)),
            String.valueOf(MinorEnvoys.daysToGrant(state, com.aexm.colonynations.overhaul.OverhaulClock.day())))));
        if (!may)
        {
            return;
        }
        final MinorEnvoys.Verdict send = MinorEnvoys.check(state, own.id, other.id, day);
        if (send == MinorEnvoys.Verdict.OK)
        {
            out.add(LedgerBlock.action(Component.translatable(KEY + "envoy_offer", other.name), ENVOY, Component.translatable(KEY + "envoy_button")));
        }
        else if (send != MinorEnvoys.Verdict.OFF)
        {
            out.add(LedgerBlock.styled(Component.translatable(send.key()), LedgerBlock.MUTED));
        }
        if (!own.id.equals(rec.suzerain))
        {
            return;
        }
        final MinorEnvoys.Verdict levy = MinorEnvoys.levyCheck(state, own.id, other.id, day);
        final int g = MinorEnvoys.guards(state, rec);
        if (levy == MinorEnvoys.Verdict.OK)
        {
            out.add(LedgerBlock.action(Component.translatable(KEY + "levy_offer", String.valueOf(g), other.name, String.valueOf(MinorEnvoys.LEVY_DAYS),
                n1(g * MinorEnvoys.LEVY_COST)), LEVY, Component.translatable(KEY + "levy_button")));
        }
        else if (levy == MinorEnvoys.Verdict.LEVY_RUNNING)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "levy_running", String.valueOf(rec.levyGuards),
                String.valueOf(rec.levyDay + MinorEnvoys.LEVY_DAYS)), LedgerBlock.GOOD));
        }
        else if (levy == MinorEnvoys.Verdict.COOLDOWN)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "levy_wait", String.valueOf(MinorEnvoys.nextLevy(rec))), LedgerBlock.MUTED));
        }
        else if (levy != MinorEnvoys.Verdict.OFF)
        {
            out.add(LedgerBlock.styled(Component.translatable(levy.key()), LedgerBlock.MUTED));
        }
    }

    /** A template bonus as text: percentages for defense, strength and prices (design 9.7). */
    private static Component bonus(final com.aexm.colonynations.data.MinorFactionDef.Bonus b)
    {
        if (b == null || !b.valid())
        {
            return Component.translatable(KEY + "envoy_no_bonus");
        }
        final boolean pct = "defense".equals(b.kind) || "strength".equals(b.kind) || "prices".equals(b.kind);
        return Component.translatable("colonynations.overhaul.minor.bonus." + b.kind, n1(pct ? b.amount * 100 : b.amount));
    }

    private static boolean absorbing()
    {
        return Confederation.settings.enabled() && Confederation.settings.player();
    }

    /** Only the Sovereign absorbs a faction (it cannot be undone). */
    private static boolean sovereign(final Nation own, final String uuid)
    {
        if (own == null || uuid == null || own.isAi())
        {
            return false;
        }
        final com.aexm.colonynations.faction.FactionRank r = com.aexm.colonynations.faction.Factions.rankOf(own, uuid);
        return r == com.aexm.colonynations.faction.FactionRank.SOVEREIGN || r == null && own.members.isEmpty() && uuid.equals(own.ownerUuid);
    }

    /**
     * Part 3d (design 8.15): toward an AI faction the reader's faction is allied with (or lord of), whether it may be
     * absorbed, and for the Sovereign the button, then a warning with the confirm button.
     */
    private static void absorb(final LedgerContext c, final List<LedgerBlock> out, final WorldState state, final Nation own, final Nation other,
                               final long day, final boolean asking)
    {
        if (!absorbing() || own.isAi() || !other.isAi() || other.minor || !bonded(state, own.id, other.id, day))
        {
            return;
        }
        final String refused = Confederation.check(state, c.service().content(), own, other, day);
        if (refused != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "absorb_no", other.name, Component.translatable(refused)), LedgerBlock.MUTED));
            return;
        }
        final int towns = com.aexm.colonynations.faction.Factions.holdings(state, other).size();
        if (!sovereign(own, c.uuid()))
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "absorb_sovereign", other.name), LedgerBlock.MUTED));
            return;
        }
        if (asking)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "absorb_warn", other.name, String.valueOf(towns)), LedgerBlock.WARN));
            out.add(LedgerBlock.action(Component.translatable(KEY + "absorb_confirm", other.name), ABSORB_CONFIRM, Component.translatable(KEY + "absorb_confirm_button")));
            return;
        }
        out.add(LedgerBlock.action(Component.translatable(KEY + "absorb_offer", other.name, String.valueOf(towns),
            String.valueOf(Confederation.people(state, other))), ABSORB, Component.translatable(KEY + "absorb_button")));
    }

    /** A running alliance between the two, or a vassal treaty with {@code own} as lord. */
    private static boolean bonded(final WorldState state, final String own, final String other, final long day)
    {
        for (final com.aexm.colonynations.diplomacy.Treaty t : com.aexm.colonynations.diplomacy.Treaties.between(state, own, other, day))
        {
            if ("alliance".equals(t.type) || "vassal_treaty".equals(t.type) && own.equals(t.lord))
            {
                return true;
            }
        }
        return false;
    }

    private static War war(final WorldState state, final String id)
    {
        for (final War w : state.wars)
        {
            if (w.id.equals(id))
            {
                return w;
            }
        }
        return null;
    }

    private static void denouncements(final List<LedgerBlock> out, final WorldState state, final Nation own, final Nation other, final long day)
    {
        if (!DiplomacyRules.settings.friendship())
        {
            return;
        }
        final Denouncement mine = Denouncements.running(state, own.id, other.id, day);
        if (mine != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(mine.formalWar ? KEY + "denouncing_cb" : KEY + "denouncing",
                String.valueOf(mine.until - day), String.valueOf(Math.max(0, mine.day + Denouncements.FORMAL_WAR_DAYS - day))), LedgerBlock.WARN));
        }
        final Denouncement theirs = Denouncements.running(state, other.id, own.id, day);
        if (theirs != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(theirs.formalWar ? KEY + "denounced_by_cb" : KEY + "denounced_by",
                String.valueOf(theirs.until - day), String.valueOf(Math.max(0, theirs.day + Denouncements.FORMAL_WAR_DAYS - day))), LedgerBlock.WARN));
        }
    }

    private static Component level(final double r)
    {
        return Component.translatable(Reliability.level(r).key());
    }

    private static Component join(final List<Component> parts)
    {
        final net.minecraft.network.chat.MutableComponent out = Component.empty();
        for (int i = 0; i < parts.size(); i++)
        {
            out.append(i == 0 ? Component.empty() : Component.literal(", ")).append(parts.get(i));
        }
        return out;
    }

    private static String n1(final double v)
    {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String signed(final double v)
    {
        return (v >= 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", v);
    }
}
