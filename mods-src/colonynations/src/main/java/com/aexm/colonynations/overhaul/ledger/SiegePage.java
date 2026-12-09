package com.aexm.colonynations.overhaul.ledger;

import com.aexm.colonynations.ledger.LedgerTracking;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.api.TrackerSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.siege.SiegeCamps;
import com.aexm.colonynations.overhaul.siege.SiegeRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The Realm Ledger's siege page, {@code war/sieges}, and the siege tracker kind {@code siege} (spec 10 section 8 "siege
 * timers, trackable on the HUD"; docs/overhaul/design.md 11.4), Phase 7 part 3: every camp around the reader's faction's
 * settlements and every camp it keeps, with the days counted of today's timer and the works built of those needed; each
 * row can be pinned to the HUD. The tracker's bar is days over the timer.
 */
public final class SiegePage
{
    public static final String PAGE = "sieges";
    public static final String TRACKER = "siege";
    private static final String MODULE = "overhaul";
    private static final String KEY = "colonynations.overhaul.ledger.sieges.";

    private SiegePage()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.WAR, PAGE, LinkId.COVER, MODULE, SiegePage::build));
        LedgerApi.registerTracker(new LedgerApi.TrackerDef(TRACKER, MODULE, SiegePage::tracker));
    }

    public static String link()
    {
        return new LinkId(Chapter.WAR, PAGE, "").toString();
    }

    /** Extra lines for the War chapter's cover: links to this page and the capture choices, with counts. */
    public static void coverLines(final LedgerContext c, final List<LedgerBlock> out)
    {
        final Nation own = c.own();
        if (own == null)
        {
            return;
        }
        if (SiegeCamps.settings.enabled())
        {
            out.add(LedgerBlock.link(Component.translatable(KEY + "cover", String.valueOf(SiegeCamps.involving(c.state(), own.id).size())), link()));
        }
        if (com.aexm.colonynations.overhaul.capture.Captures.settings.enabled())
        {
            final int n = com.aexm.colonynations.overhaul.capture.Captures.waiting(c.state(), own.id).size();
            out.add(LedgerBlock.link(Component.translatable("colonynations.overhaul.ledger.captures.cover", String.valueOf(n)), CapturePage.link()));
        }
    }

    static PageSnapshot build(final LedgerContext c)
    {
        final WorldState state = c.state();
        final Nation own = c.own();
        final List<LedgerBlock> out = new ArrayList<>();
        final Component title = Component.translatable(KEY + "title");
        if (!SiegeCamps.settings.enabled())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "off"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        if (own == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "no_faction"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        final List<SiegeRecord> camps = SiegeCamps.involving(state, own.id);
        if (camps.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "none"), LedgerBlock.MUTED));
        }
        final var trackers = c.player() == null ? null : LedgerSavedData.get(c.player().server).of(c.uuid()).trackers();
        for (final SiegeRecord r : camps)
        {
            final Settlement s = state.settlement(r.settlement);
            if (s == null)
            {
                continue;
            }
            final boolean ours = own.id.equals(r.defender);
            final Component other = CrisisPage.shown(state, ours ? r.besieger : r.defender, own, c.uuid());
            out.add(LedgerBlock.styled(Component.translatable(ours ? KEY + "against_us" : KEY + "ours", s.name, other), ours ? LedgerBlock.WARN : LedgerBlock.HEADER));
            out.add(LedgerBlock.text(line(state, c.service().content(), r, s)));
            if (ours && SiegeCamps.playerColony(state, s))
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "term", pct(SiegeCamps.settings.indemnity())), LedgerBlock.MUTED));
            }
            if (trackers != null)
            {
                final String id = TRACKER + ":" + r.settlement;
                final boolean pinned = trackers.pinned(id);
                out.add(LedgerBlock.action(Component.empty(), (pinned ? LedgerTracking.UNPIN : LedgerTracking.PIN) + id,
                    Component.translatable(pinned ? "colonynations.ledger.trackers.unpin" : "colonynations.ledger.trackers.pin")));
            }
        }
        out.add(LedgerBlock.link(Component.translatable(KEY + "captures_link"), CapturePage.link()));
        return new PageSnapshot(title, out);
    }

    /** "Day d of T; works w of n" for a camp. */
    static Component line(final WorldState state, final com.aexm.colonynations.data.Content content, final SiegeRecord r, final Settlement s)
    {
        final double t = SiegeCamps.timerToday(state, content, r);
        return Component.translatable(KEY + "line", String.valueOf(r.days), n1(t), n1(r.works), n1(SiegeCamps.required(SiegeCamps.walled(state, s))),
            String.valueOf((long) Math.max(0, Math.ceil(t - r.days))));
    }

    /** The HUD tracker of the camp around settlement {@code entity}: null once the camp is gone or the reader is not a side. */
    static TrackerSnapshot tracker(final LedgerContext c, final String entity)
    {
        final Nation own = c.own();
        final SiegeRecord r = SiegeCamps.get(c.state(), entity);
        final Settlement s = r == null ? null : c.state().settlement(r.settlement);
        if (own == null || s == null || !(own.id.equals(r.defender) || own.id.equals(r.besieger)))
        {
            return null;
        }
        final double t = SiegeCamps.timerToday(c.state(), c.service().content(), r);
        return new TrackerSnapshot(Component.translatable(KEY + "tracker", s.name), t <= 0 ? -1 : (float) Math.min(1, r.days / t),
            Component.translatable(KEY + "countdown", String.valueOf((long) Math.max(0, Math.ceil(t - r.days)))), link());
    }

    private static String n1(final double v)
    {
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    private static String pct(final double v)
    {
        return Math.round(v * 100) + "%";
    }
}
