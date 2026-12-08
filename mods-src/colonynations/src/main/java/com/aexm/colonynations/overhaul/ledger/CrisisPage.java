package com.aexm.colonynations.overhaul.ledger;

import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CrisisDef;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.diplomacy.Crises;
import com.aexm.colonynations.overhaul.diplomacy.Crisis;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Realm Ledger's Coalition Crises page, {@code diplomacy/crises} (spec 10 section 6.7; design 10.3), Phase 6 part 4:
 * the crises running (type, goal, last day, coalition, the target's side) and the last ones with who won. The reader's
 * Sovereign or a Lord picks the faction's side once per crisis: join the coalition, take the target's side (only an ally
 * or client of the target), or stay out. Each side's reward is shown before choosing (Rule 10). Factions the reader has
 * not heard of are shown as "Unknown faction" (Ledger discovery rule).
 */
public final class CrisisPage
{
    public static final String PAGE = "crises";
    private static final String MODULE = "overhaul";
    private static final String KEY = "colonynations.overhaul.ledger.crises.";
    static final String JOIN = "join_";
    static final String SUPPORT = "support_";
    static final String OUT = "out_";

    private CrisisPage()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.DIPLOMACY, PAGE, LinkId.COVER, MODULE, CrisisPage::build));
    }

    public static String link()
    {
        return new LinkId(Chapter.DIPLOMACY, PAGE, "").toString();
    }

    static PageSnapshot build(final LedgerContext c)
    {
        final WorldState state = c.state();
        final Nation own = c.own();
        final List<LedgerBlock> out = new ArrayList<>();
        final Component title = Component.translatable(KEY + "title");
        if (!Crises.settings.enabled())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "off"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        final Content content = c.service().content();
        final long day = c.day();
        final boolean may = own != null && Outposts.mayCharter(own, c.uuid());
        Component status = Component.empty();
        if (c.acting() && may)
        {
            status = act(c, own, c.action(), day);
        }
        if (own == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "no_faction"), LedgerBlock.MUTED));
        }
        final List<Crisis> running = Crises.running(state);
        if (running.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "none"), LedgerBlock.MUTED));
        }
        for (final Crisis k : running)
        {
            final CrisisDef def = content.crises.get(k.type);
            final Component target = shown(state, k.target, own, c.uuid());
            out.add(LedgerBlock.styled(Component.translatable(KEY + "head", type(k), String.valueOf(k.startDay)), LedgerBlock.HEADER));
            out.add(LedgerBlock.text(Component.translatable(KEY + "goal",
                com.aexm.colonynations.overhaul.server.DiplomacyService.crisisGoal(state, content, k), String.valueOf(k.endDay), target)));
            out.add(LedgerBlock.text(Component.translatable(KEY + "coalition", names(state, k.coalition, own, c.uuid()))));
            out.add(LedgerBlock.text(Component.translatable(KEY + "supporters", target, names(state, k.supporters, own, c.uuid()))));
            if (own == null)
            {
                continue;
            }
            final Crises.Verdict join = Crises.check(state, own.id, k.id, Crisis.COALITION, day);
            if (join == Crises.Verdict.INVOLVED)
            {
                out.add(LedgerBlock.styled(Component.translatable(key(join)), LedgerBlock.MUTED));
                continue;
            }
            final String side = k.side(own.id);
            if (side != null)
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "yours", sideName(side, target)), LedgerBlock.GOOD));
                continue;
            }
            if (join == Crises.Verdict.CHOSEN)
            {
                out.add(LedgerBlock.styled(Component.translatable(key(join)), LedgerBlock.MUTED));
                continue;
            }
            out.add(LedgerBlock.styled(Component.translatable(KEY + "undecided"), LedgerBlock.MUTED));
            if (!may || def == null)
            {
                continue;
            }
            if (join == Crises.Verdict.OK)
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "join", n0(def.winInfluence), n0(def.winOpinion), n0(def.winReliability),
                    n0(def.loseInfluence), n0(Math.abs(def.loseOpinion))), JOIN + k.id, Component.translatable(KEY + "join_button")));
            }
            if (Crises.check(state, own.id, k.id, Crisis.TARGET, day) == Crises.Verdict.OK)
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "support", target), SUPPORT + k.id,
                    Component.translatable(KEY + "support_button")));
            }
            if (join == Crises.Verdict.OK)
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "out"), OUT + k.id, Component.translatable(KEY + "out_button")));
            }
        }
        final List<Crisis> past = new ArrayList<>();
        for (final Crisis k : state.overhaul.diplomacy.crises)
        {
            if (!k.running())
            {
                past.add(k);
            }
        }
        if (!past.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "past"), LedgerBlock.HEADER));
            for (int i = past.size() - 1; i >= 0; i--)
            {
                final Crisis k = past.get(i);
                final String won = Crisis.COALITION.equals(k.winner) ? "won_coalition" : "won_target";
                out.add(LedgerBlock.styled(Component.translatable(KEY + "past_line", type(k), shown(state, k.target, own, c.uuid()),
                    Component.translatable(KEY + won), String.valueOf(k.resolvedDay)), LedgerBlock.MUTED));
            }
        }
        if (own != null)
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.overhaul.ledger.leader.back"), LeaderPage.link(own.id)));
        }
        return new PageSnapshot(title, out, status);
    }

    private static Component act(final LedgerContext c, final Nation own, final String action, final long day)
    {
        final String side;
        final String id;
        if (action.startsWith(JOIN))
        {
            side = Crisis.COALITION;
            id = action.substring(JOIN.length());
        }
        else if (action.startsWith(SUPPORT))
        {
            side = Crisis.TARGET;
            id = action.substring(SUPPORT.length());
        }
        else if (action.startsWith(OUT))
        {
            side = Crisis.NONE;
            id = action.substring(OUT.length());
        }
        else
        {
            return Component.empty();
        }
        final Crises.Verdict v = Crises.choose(c.state(), own.id, id, side, day);
        if (v == Crises.Verdict.OK)
        {
            c.service().markDirty();
        }
        return Component.translatable(key(v));
    }

    static String key(final Crises.Verdict v)
    {
        return "colonynations.overhaul.crisis.verdict." + v.name().toLowerCase(Locale.ROOT);
    }

    private static Component type(final Crisis k)
    {
        return Component.translatable("colonynations.overhaul.crisis.type." + k.type);
    }

    private static Component sideName(final String side, final Component target)
    {
        return Component.translatable("colonynations.overhaul.crisis.side." + side, target);
    }

    /** A faction's name when the reader has heard of it (or it is the reader's), else "Unknown faction". */
    public static Component shown(final WorldState state, final String id, final Nation own, final String uuid)
    {
        if (own != null && own.id.equals(id))
        {
            return Component.translatable(KEY + "you");
        }
        final Nation n = state.nation(id);
        if (n != null && (own != null && state.relation(own.id, n.id) != null || FactionDirectory.mayView(state, n, uuid)))
        {
            return DiplomacyService.name(n);
        }
        return Component.translatable("colonynations.panel.unknown_faction");
    }

    private static Component names(final WorldState state, final List<String> ids, final Nation own, final String uuid)
    {
        if (ids.isEmpty())
        {
            return Component.translatable(KEY + "nobody");
        }
        final MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++)
        {
            if (i > 0)
            {
                out.append(", ");
            }
            out.append(shown(state, ids.get(i), own, uuid));
        }
        return out;
    }

    private static String n0(final double v)
    {
        return String.valueOf(Math.round(v));
    }
}
