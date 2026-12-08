package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.data.LedgerMemory;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.track.Alert;
import com.aexm.colonynations.ledger.track.Alerts;
import com.aexm.colonynations.ledger.track.Chronicle;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Ledger Phase 4 part 1 (docs/ledger/design.md section 16): the alerts on Today, XI. Chronicle's cover (filtered by
 * chapter through the entity), and Settings, Alerts (mute per chapter). An entry of the Chronicle is shown only when the
 * player may see every faction it involves (the discovery rule of the Faction panel); its names are as they were that day.
 */
public final class TrackPages
{
    public static final String MODULE = "tracking";
    public static final String ALERTS = "alerts";
    static final String DISMISS = "alert:dismiss:";
    static final String MUTE = "alert:mute:";
    static final String UNMUTE = "alert:unmute:";
    /** Lines of alerts on Today; the rest are counted. */
    static final int TODAY_ALERTS = 8;
    static final int TODAY_CHRONICLE = 5;
    static final int CHRONICLE_ROWS = 150;

    private TrackPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.CHRONICLE, LinkId.COVER, null, MODULE, TrackPages::chronicle));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTINGS, ALERTS, null, MODULE, TrackPages::settings));
    }

    /** A message: the key with its arguments; an argument starting with {@link Alert#KEY} is itself translated. */
    public static MutableComponent text(final String key, final List<String> args)
    {
        final Object[] a = new Object[args.size()];
        for (int i = 0; i < a.length; i++)
        {
            final String s = args.get(i);
            a[i] = s.startsWith(Alert.KEY) ? Component.translatable(s.substring(Alert.KEY.length())) : Component.literal(s);
        }
        return Component.translatable(key, a);
    }

    private static LedgerSavedData data(final LedgerContext c)
    {
        return LedgerSavedData.get(c.player().server);
    }

    // ------------------------------------------------------------------------------------------------ Today

    /** Today's alert lines (runs a dismiss first when the page acts). Added after Today's day line. */
    static void today(final LedgerContext c, final List<LedgerBlock> out)
    {
        final LedgerSavedData data = data(c);
        final LedgerMemory m = data.of(c.uuid());
        if (c.acting() && c.action().startsWith(DISMISS))
        {
            try
            {
                if (m.alerts().dismissLine(Long.parseLong(c.action().substring(DISMISS.length()))) > 0)
                {
                    data.setDirty();
                }
            }
            catch (final NumberFormatException ignored)
            {
                // a forged id dismisses nothing
            }
        }
        m.alerts().expire(data.ticks());
        final List<Alerts.Line> lines = m.alerts().lines();
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.alerts.header", lines.size()),
            new LinkId(Chapter.SETTINGS, ALERTS, "").toString()));
        if (lines.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.alerts.none"), LedgerBlock.MUTED));
        }
        int shown = 0;
        for (final Alerts.Line l : lines)
        {
            if (shown++ >= TODAY_ALERTS)
            {
                out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.alerts.more", lines.size() - TODAY_ALERTS), LedgerBlock.MUTED));
                break;
            }
            out.addAll(line(l, data.ticks()));
        }
    }

    /** One alert line: the priority word, the message (with the count of a group), then a link and a dismiss button. */
    static List<LedgerBlock> line(final Alerts.Line l, final long now)
    {
        final Alert a = l.newest();
        MutableComponent msg = Component.translatable("colonynations.ledger.alert.priority." + l.priority().id()).append(": ").append(text(a.key(), a.args()));
        if (l.count() > 1)
        {
            msg = msg.append(Component.translatable("colonynations.ledger.alerts.grouped", l.count()));
        }
        final long left = a.left(now);
        if (left >= 0)
        {
            msg = msg.append(Component.translatable("colonynations.ledger.alerts.left", String.format(java.util.Locale.ROOT, "%.1f", left / 24000.0)));
        }
        final int style = switch (l.priority())
        {
            case CRITICAL -> LedgerBlock.WARN;
            case DECISION -> LedgerBlock.HEADER;
            case INFO -> LedgerBlock.PLAIN;
        };
        final List<LedgerBlock> out = new ArrayList<>(2);
        final LinkId to = LinkId.parse(a.link());
        out.add(to == null ? LedgerBlock.styled(msg, style) : new LedgerBlock(msg, style, "", to.toString(), Component.translatable("colonynations.ledger.alerts.open")));
        out.add(LedgerBlock.action(Component.empty(), DISMISS + a.id(), Component.translatable("colonynations.ledger.alerts.dismiss")));
        return out;
    }

    /** Today's last Chronicle lines and the link to the chapter. Added at the end of Today. */
    static void latest(final LedgerContext c, final List<LedgerBlock> out)
    {
        final List<Chronicle.Entry> seen = visible(c.state(), c.uuid(), data(c).chronicle().entries(), null);
        final int fresh = fresh(c).size();
        out.add(LedgerBlock.link(fresh == 0 ? Component.translatable("colonynations.ledger.chron.latest")
            : Component.translatable("colonynations.ledger.chron.latest_new", fresh), LinkId.cover(Chapter.CHRONICLE).toString()));
        for (int i = seen.size() - 1, n = 0; i >= 0 && n < TODAY_CHRONICLE; i--, n++)
        {
            out.add(entry(seen.get(i)));
        }
    }

    // ------------------------------------------------------------------------------------------------ Chronicle

    static PageSnapshot chronicle(final LedgerContext c)
    {
        final Chapter filter = c.link().entity().isEmpty() ? null : Chapter.byId(c.link().entity());
        final List<Chronicle.Entry> all = data(c).chronicle().entries();
        final List<Chronicle.Entry> seen = visible(c.state(), c.uuid(), all, null);
        // "Since you last looked": entries added after the player's marker are marked, then the marker moves on.
        final Set<Chronicle.Entry> fresh = fresh(c);
        final LedgerSavedData data = data(c);
        final LedgerMemory memory = data.of(c.uuid());
        if (memory.chronicleSeen() != data.chronicle().added())
        {
            memory.chronicleSeen(data.chronicle().added());
            data.setDirty();
        }
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.chron.intro", seen.size())));
        if (!fresh.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.chron.since", fresh.size()), LedgerBlock.GOOD));
        }
        // Filter links: every chapter that has a visible entry, and "all".
        final Set<Chapter> chapters = EnumSet.noneOf(Chapter.class);
        seen.forEach(e -> chapters.add(e.chapter()));
        if (filter != null)
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.chron.all"), LinkId.cover(Chapter.CHRONICLE).toString()));
        }
        for (final Chapter ch : chapters)
        {
            if (ch != filter)
            {
                out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.chron.only", Component.translatable("colonynations.ledger.chapter." + ch.id())),
                    new LinkId(Chapter.CHRONICLE, LinkId.COVER, ch.id()).toString()));
            }
        }
        final List<Chronicle.Entry> rows = filter == null ? seen : seen.stream().filter(e -> e.chapter() == filter).toList();
        if (rows.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.chron.empty"), LedgerBlock.MUTED));
        }
        long day = Long.MIN_VALUE;
        for (int i = rows.size() - 1, n = 0; i >= 0 && n < CHRONICLE_ROWS; i--, n++)
        {
            final Chronicle.Entry e = rows.get(i);
            if (e.day() != day)
            {
                day = e.day();
                out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.chron.day", String.valueOf(day)), LedgerBlock.HEADER));
            }
            out.add(fresh.contains(e) ? entry(e, true) : entry(e));
        }
        // Older months: counts only (the factions of a summary are not kept, so they count every entry of the world).
        for (final Chronicle.Summary s : data(c).chronicle().summaries())
        {
            if (filter == null || s.chapter() == filter)
            {
                out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.chron.month", String.valueOf(s.month() + 1),
                    Component.translatable("colonynations.ledger.chapter." + s.chapter().id()), s.count()), LedgerBlock.MUTED));
            }
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.chronicle"), out);
    }

    static LedgerBlock entry(final Chronicle.Entry e)
    {
        return entry(e, false);
    }

    /** One Chronicle line; {@code fresh}: added since the player last looked. */
    static LedgerBlock entry(final Chronicle.Entry e, final boolean fresh)
    {
        final Component t = Component.translatable(fresh ? "colonynations.ledger.chron.line_new" : "colonynations.ledger.chron.line",
            String.valueOf(e.day()), text(e.key(), e.args()));
        final LinkId to = LinkId.parse(e.link());
        return to == null ? LedgerBlock.text(t) : LedgerBlock.link(t, to.toString());
    }

    /** The visible entries added since the player's marker ("since you last looked"), by identity. */
    static Set<Chronicle.Entry> fresh(final LedgerContext c)
    {
        final LedgerSavedData data = data(c);
        final Chronicle chronicle = data.chronicle();
        final long since = data.of(c.uuid()).chronicleSeen();
        final List<Chronicle.Entry> all = chronicle.entries();
        final Set<Chronicle.Entry> out = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = all.size() - 1; i >= 0 && chronicle.seq(i) >= since; i--)
        {
            out.add(all.get(i));
        }
        out.retainAll(visible(c.state(), c.uuid(), List.copyOf(out), null));
        return out;
    }

    /**
     * The entries {@code viewer} may see, oldest first: every faction involved is the viewer's own or one their faction
     * has heard of. An entry of a faction that has since ended stays visible to those who knew it.
     */
    public static List<Chronicle.Entry> visible(final WorldState state, final String viewer, final List<Chronicle.Entry> entries, final Chapter only)
    {
        final List<Chronicle.Entry> out = new ArrayList<>();
        for (final Chronicle.Entry e : entries)
        {
            if (only != null && e.chapter() != only)
            {
                continue;
            }
            boolean ok = true;
            for (final String f : e.factions())
            {
                final Nation n = state.nation(f);
                if (n == null || FactionDirectory.insight(state, n, viewer) < com.aexm.colonynations.diplomacy.Diplomacy.HEARD)
                {
                    ok = false;
                    break;
                }
            }
            if (ok)
            {
                out.add(e);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ Settings

    static PageSnapshot settings(final LedgerContext c)
    {
        final LedgerSavedData data = data(c);
        final Alerts alerts = data.of(c.uuid()).alerts();
        if (c.acting())
        {
            final boolean mute = c.action().startsWith(MUTE);
            final String id = mute ? c.action().substring(MUTE.length()) : c.action().startsWith(UNMUTE) ? c.action().substring(UNMUTE.length()) : null;
            final Chapter ch = id == null ? null : Chapter.byId(id);
            if (ch != null)
            {
                alerts.mute(ch, mute);
                data.setDirty();
            }
        }
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.alerts.settings_intro")));
        for (final Chapter ch : Chapter.values())
        {
            if (ch == Chapter.SETTINGS || ch == Chapter.INDEX || ch == Chapter.CODEX)
            {
                continue;
            }
            final boolean muted = alerts.isMuted(ch);
            out.add(LedgerBlock.action(Component.translatable(muted ? "colonynations.ledger.alerts.muted" : "colonynations.ledger.alerts.shown",
                    Component.translatable("colonynations.ledger.chapter." + ch.id())), (muted ? UNMUTE : MUTE) + ch.id(),
                Component.translatable(muted ? "colonynations.ledger.alerts.unmute" : "colonynations.ledger.alerts.mute")));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.alerts.settings_title"), out);
    }
}
