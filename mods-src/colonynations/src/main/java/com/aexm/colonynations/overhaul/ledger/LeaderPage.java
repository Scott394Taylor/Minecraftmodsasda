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
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.diplomacy.Relation;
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
 * Promises arrive with part 2b. Every number is shown with what it does (Rule 10).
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
        if (!DiplomacyRules.settings.any() && !Visibility.settings.any())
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
        if (c.acting() && may)
        {
            if (DENOUNCE.equals(c.action()))
            {
                asking = true;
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
        }
        out.add(LedgerBlock.styled(DiplomacyService.name(other), LedgerBlock.HEADER));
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
        denouncements(out, state, own, other, day);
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
