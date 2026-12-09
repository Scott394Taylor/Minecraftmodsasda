package com.aexm.colonynations.overhaul.ledger;

import com.aexm.colonynations.data.CaptureOptionDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.capture.CaptureChoice;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The Realm Ledger's capture choices, {@code war/captures} (spec 10 sections 7.2 and 8; docs/overhaul/design.md 12.4),
 * Phase 7 part 3: each town the reader's faction took with 01's capture clock and has not yet decided about, with every
 * option of {@code capture_options/}, what it would do there (emeralds and goods taken, people killed, opinion), and
 * why an option is closed. The Sovereign or a Lord picks one; a choice not made by its last day is Occupy
 * ({@code Captures.expire}). The decision card of spec 10 section 8.
 */
public final class CapturePage
{
    public static final String PAGE = "captures";
    private static final String MODULE = "overhaul";
    private static final String KEY = "colonynations.overhaul.ledger.captures.";
    static final String PICK = "pick_";

    private CapturePage()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.WAR, PAGE, LinkId.COVER, MODULE, CapturePage::build));
    }

    public static String link()
    {
        return new LinkId(Chapter.WAR, PAGE, "").toString();
    }

    static PageSnapshot build(final LedgerContext c)
    {
        final WorldState state = c.state();
        final Nation own = c.own();
        final List<LedgerBlock> out = new java.util.ArrayList<>();
        final Component title = Component.translatable(KEY + "title");
        if (!Captures.settings.enabled())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "off"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        if (own == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "no_faction"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        final Content content = c.service().content();
        final boolean may = Outposts.mayCharter(own, c.uuid());
        Component status = Component.empty();
        if (c.acting() && may)
        {
            status = act(c, c.action());
        }
        final List<CaptureChoice> waiting = Captures.waiting(state, own.id);
        if (waiting.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "none"), LedgerBlock.MUTED));
        }
        else if (!may)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "not_yours"), LedgerBlock.MUTED));
        }
        for (final CaptureChoice ch : waiting)
        {
            final Settlement s = state.settlement(ch.settlement);
            final Nation owner = state.nation(ch.owner);
            out.add(LedgerBlock.styled(Component.translatable(KEY + "head", s.name, CrisisPage.shown(state, owner.id, own, c.uuid())), LedgerBlock.HEADER));
            out.add(LedgerBlock.styled(Component.translatable(KEY + "deadline", String.valueOf(Math.max(0, ch.until - c.day() + 1))), LedgerBlock.WARN));
            for (final CaptureOptionDef o : Captures.options(content))
            {
                final String refused = Captures.refusal(state, content, ch, o);
                final Component name = Component.translatable("colonynations.overhaul.capture.option." + o.id);
                if (refused != null)
                {
                    out.add(LedgerBlock.styled(Component.translatable(KEY + "closed", name,
                        Component.translatable("colonynations.overhaul.capture.refusal." + refused)), LedgerBlock.MUTED));
                    continue;
                }
                out.add(LedgerBlock.text(Component.translatable(KEY + "option", name,
                    Component.translatable("colonynations.overhaul.capture.effect." + o.id))));
                final Preview p = preview(s, o);
                out.add(LedgerBlock.styled(Component.translatable(KEY + "preview", n0(p.emeralds()), n0(p.goods()), String.valueOf(p.killed()),
                    String.format(java.util.Locale.ROOT, "%+.0f", o.opinion)), LedgerBlock.MUTED));
                if (may)
                {
                    out.add(LedgerBlock.action(Component.empty(), PICK + o.id + "|" + ch.settlement, Component.translatable(KEY + "choose", name)));
                }
            }
        }
        out.add(LedgerBlock.link(Component.translatable(KEY + "sieges_link"), SiegePage.link()));
        return new PageSnapshot(title, out, status);
    }

    /** What {@code o} would take from {@code s} now: emeralds from its purse, goods from its stock, people killed. */
    public record Preview(double emeralds, double goods, int killed)
    {
    }

    public static Preview preview(final Settlement s, final CaptureOptionDef o)
    {
        double goods = 0;
        if (o.lootShare > 0)
        {
            for (final Resource r : Resource.values())
            {
                goods += Math.max(0, s.stock(r)) * o.lootShare;
            }
        }
        final double emeralds = o.lootShare > 0 ? Math.max(0, s.purse) * o.lootShare : 0;
        final boolean ruin = "ruin".equals(o.holds);
        final int killed = o.killShare <= 0 ? 0
            : ruin && Captures.settings.razeOutcome() == Captures.RazeOutcome.REFUGEES ? 0
            : ruin ? s.population : (int) Math.min(Math.max(0, s.population - 1), Math.round(s.population * o.killShare));
        return new Preview(emeralds, goods, killed);
    }

    private static Component act(final LedgerContext c, final String action)
    {
        if (!action.startsWith(PICK))
        {
            return Component.empty();
        }
        final String[] p = action.substring(PICK.length()).split("\\|", 2);
        if (p.length < 2)
        {
            return Component.empty();
        }
        final Captures.Decision d = Captures.decide(c.state(), c.service().content(), p[1], p[0], c.day());
        if (d.refused() != null)
        {
            return Component.translatable("colonynations.overhaul.capture.refusal." + d.refused());
        }
        c.service().markDirty();
        // Liberate's faction changes and a real colony's jobs (part 2c) reach the server now.
        com.aexm.colonynations.overhaul.server.DiplomacyService.postCaptures(c.service());
        final Settlement s = c.state().settlement(p[1]);
        return Component.translatable(KEY + "done", Component.translatable("colonynations.overhaul.capture.option." + p[0]), s == null ? p[1] : s.name);
    }

    private static String n0(final double v)
    {
        return String.valueOf(Math.round(v));
    }
}
