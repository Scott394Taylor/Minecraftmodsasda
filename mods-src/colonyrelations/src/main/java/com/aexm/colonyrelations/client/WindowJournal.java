package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.network.JournalPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Relationship Journal (spec section 10; opened by {@code /colonyrelations journal} since the key was retired in 0.7.0, D51). Sort by tier, Romance, Loyalty or last visit (longest ago first);
 * "Needs attention" keeps only the rows with a reason. All values come from the server ({@link JournalPayload}).
 */
public class WindowJournal extends AbstractWindowSkeleton
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/journal.xml");
    private static final String[] SORTS = {"tier", "romance", "loyalty", "visit"};

    private final List<JournalPayload.Entry> all;
    private final List<JournalPayload.Entry> rows = new ArrayList<>();
    private String sort = "tier";
    private boolean attentionOnly;

    public WindowJournal(final JournalPayload payload)
    {
        super(LAYOUT);
        this.all = new ArrayList<>(payload.entries());
        registerButton("close", this::close);
        for (final String s : SORTS)
        {
            registerButton("sort_" + s, () -> {
                sort = s;
                refresh();
            });
        }
        registerButton("filter", () -> {
            attentionOnly = !attentionOnly;
            refresh();
        });
        text("title", Component.translatable("colonyrelations.journal.title").withStyle(ChatFormatting.BOLD));

        final ScrollingList list = findPaneOfTypeByID("entries", ScrollingList.class);
        list.setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rows.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final JournalPayload.Entry e = rows.get(index);
                final Tier tier = Tier.byId(e.tier());
                final MutableComponent head = e.name().copy().withStyle(ChatFormatting.BOLD).append(Component.literal(" · ")
                    .withStyle(s -> s.withBold(false))).append(e.colony().copy().withStyle(s -> s.withBold(false))).append(" · ")
                    .append(Component.translatable(tier.translationKey()).withStyle(s -> s.withBold(false).withColor(TextColor.fromRgb(tier.color()))));
                if (!e.state().getString().isEmpty())
                {
                    head.append(Component.literal(" · ").withStyle(s -> s.withBold(false))).append(e.state().copy().withStyle(s -> s.withBold(false)));
                }
                row.findPaneOfTypeByID("row", Text.class).setText(head);
                row.findPaneOfTypeByID("stats", Text.class).setText(e.romance() >= 0
                    ? Component.translatable("colonyrelations.journal.stats", e.romance(), e.loyalty(), e.affinity(), e.lastVisit())
                    : Component.translatable("colonyrelations.journal.stats_no_romance", e.loyalty(), e.affinity(), e.lastVisit()));
                row.findPaneOfTypeByID("why", Text.class).setText(e.attention());
            }
        });
        refresh();
    }

    private void refresh()
    {
        rows.clear();
        for (final JournalPayload.Entry e : all)
        {
            if (!attentionOnly || !e.attention().getString().isEmpty())
            {
                rows.add(e);
            }
        }
        final Comparator<JournalPayload.Entry> byName = Comparator.comparing(e -> e.name().getString());
        final Comparator<JournalPayload.Entry> order = switch (sort)
        {
            case "romance" -> Comparator.comparingInt(JournalPayload.Entry::romance).reversed();
            case "loyalty" -> Comparator.comparingInt(JournalPayload.Entry::loyalty).reversed();
            case "visit" -> Comparator.comparingInt(JournalPayload.Entry::lastVisit).reversed();
            default -> Comparator.comparingInt(JournalPayload.Entry::tierRank).reversed();
        };
        rows.sort(order.thenComparing(byName));

        for (final String s : SORTS)
        {
            final Pane pane = findPaneByID("sort_" + s);
            if (pane instanceof Button b)
            {
                final MutableComponent label = Component.translatable("colonyrelations.journal.sort." + s);
                b.setText(s.equals(sort) ? label.withStyle(ChatFormatting.UNDERLINE) : label);
            }
        }
        final Pane filter = findPaneByID("filter");
        if (filter instanceof Button b)
        {
            b.setText(Component.translatable(attentionOnly ? "colonyrelations.journal.all" : "colonyrelations.journal.attention"));
        }
        final Pane empty = findPaneByID("empty");
        if (empty instanceof Text t)
        {
            t.setText(Component.translatable("colonyrelations.journal.empty"));
            t.setVisible(rows.isEmpty());
        }
        findPaneOfTypeByID("entries", ScrollingList.class).refreshElementPanes();
    }

    private void text(final String id, final Component value)
    {
        final Pane pane = findPaneByID(id);
        if (pane instanceof Text t)
        {
            t.setText(value);
        }
    }
}
