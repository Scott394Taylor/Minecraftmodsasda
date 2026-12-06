package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.network.CitizenSocialViewPayload;
import com.aexm.colonyrelations.network.DialogueLinePayload;
import com.aexm.colonyrelations.network.DialogueRequestPayload;
import com.aexm.colonyrelations.network.PerformSocialActionPayload;
import com.aexm.colonyrelations.network.SocialRequestPayload;
import com.aexm.colonyrelations.network.RequestCitizenSocialPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Gradient;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.controls.Tooltip;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.core.client.gui.citizen.AbstractWindowCitizen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Relationships tab (spec section 10): header, your tier and state, stat bars with last change on hover,
 * action buttons (locked ones explain why on hover), the citizen's circle and your shared memories.
 * All values come from the server ({@link CitizenSocialViewPayload}); this class only lays them out.
 */
public class WindowCitizenRelations extends AbstractWindowCitizen
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/citizen_relations.xml");
    private static final String[] BAR_SLOTS = {"bar0", "bar1", "bar2", "bar3"};
    private static final int BAR_WIDTH = 80;
    private static final String[] ACTIONS = {"talk", "ask_work", "compliment", "gift"};

    private final ICitizenDataView view;
    private final Map<String, Tooltip> barTips = new HashMap<>();
    private final Map<String, Tooltip> actionTips = new HashMap<>();
    private final List<CitizenSocialViewPayload.CircleLine> circle = new ArrayList<>();
    private final List<Component> memories = new ArrayList<>();

    public WindowCitizenRelations(final ICitizenDataView citizen)
    {
        super(citizen, LAYOUT);
        this.view = citizen;

        RelationsTab.install(this, citizen);
        registerButton(RelationsTab.TAB_ID, () -> { });
        registerButton(RelationsTab.ICON_ID, () -> { });

        for (final String action : ACTIONS)
        {
            final String id = "act_" + action;
            registerButton(id, () -> PacketDistributor.sendToServer(
                new PerformSocialActionPayload(colony.getID(), colony.getDimension().location(), view.getId(), action)));
            final Pane button = findPaneByID(id);
            if (button != null)
            {
                button.disable();
                actionTips.put(action, PaneBuilders.tooltipBuilder().hoverPane(button).build());
            }
        }
        // Phase 3: "Talk…" opens the dialogue window; the server answers with the first view of it.
        registerButton("open_dialogue", () -> PacketDistributor.sendToServer(
            new DialogueRequestPayload(-1, colony.getID(), colony.getDimension().location(), view.getId(), "")));
        final Pane talk = findPaneByID("open_dialogue");
        if (talk != null)
        {
            PaneBuilders.tooltipBuilder().hoverPane(talk).build().setText(Component.translatable("colonyrelations.action.dialogue.desc"));
        }
        // Phase 4: the family tree around this citizen (built by the server, core/SocialViews).
        registerButton("family_tree", () -> PacketDistributor.sendToServer(
            new SocialRequestPayload(colony.getID(), colony.getDimension().location(), "family:c:" + view.getId())));
        final Pane tree = findPaneByID("family_tree");
        if (tree != null)
        {
            PaneBuilders.tooltipBuilder().hoverPane(tree).build().setText(Component.translatable("colonyrelations.family.open.desc"));
        }
        for (final String slot : BAR_SLOTS)
        {
            final Pane bar = findPaneByID(slot + "_bg");
            if (bar != null)
            {
                barTips.put(slot, PaneBuilders.tooltipBuilder().hoverPane(bar).build());
            }
            setVisible(slot, false);
        }

        text("title", Component.literal(citizen.getName()));
        text("subtitle", Component.empty());
        text("tierline", Component.translatable("colonyrelations.gui.loading"));
        text("line", Component.empty());

        final ScrollingList circleList = findPaneOfTypeByID("circle", ScrollingList.class);
        circleList.setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return circle.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final CitizenSocialViewPayload.CircleLine c = circle.get(index);
                final Tier tier = Tier.byId(c.tier());
                final MutableComponent label = c.name().copy().append(" · ")
                    .append(Component.translatable(tier.translationKey()).withStyle(s -> s.withColor(TextColor.fromRgb(tier.color()))));
                if (!c.state().getString().isEmpty())
                {
                    label.append(" · ").append(c.state());
                }
                row.findPaneOfTypeByID("circletext", Text.class).setText(label);
                row.findPaneOfTypeByID("circlevalue", Text.class).setText(Component.literal(String.format(Locale.ROOT, "%+d", Math.round(c.affinity()))));
            }
        });
        final ScrollingList memoryList = findPaneOfTypeByID("memories", ScrollingList.class);
        memoryList.setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return memories.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                row.findPaneOfTypeByID("memorytext", Text.class).setText(memories.get(index));
            }
        });

        PacketDistributor.sendToServer(new RequestCitizenSocialPayload(colony.getID(), colony.getDimension().location(), citizen.getId()));
    }

    public ICitizenDataView citizenView()
    {
        return view;
    }

    public void onView(final CitizenSocialViewPayload p)
    {
        if (p.citizenId() != view.getId())
        {
            return;
        }
        final Tier tier = Tier.byId(p.tier());
        text("subtitle", p.subtitle());
        text("tierline", p.tierLine().copy().withStyle(s -> s.withColor(TextColor.fromRgb(tier.color()))));
        text("actionsleft", Component.translatable("colonyrelations.gui.actions_left", p.actionsLeft()));

        for (int i = 0; i < BAR_SLOTS.length; i++)
        {
            final String slot = BAR_SLOTS[i];
            if (i >= p.stats().size())
            {
                setVisible(slot, false);
                continue;
            }
            setVisible(slot, true);
            final CitizenSocialViewPayload.StatLine line = p.stats().get(i);
            final Stat stat = Stat.byId(line.stat());
            text(slot + "_label", Component.translatable(stat == null ? line.stat() : stat.translationKey()));
            text(slot + "_value", Component.literal(Integer.toString(Math.round(line.value()))));
            final float fraction = stat == null ? 0f : (line.value() - stat.min()) / (stat.max() - stat.min());
            final Pane fill = findPaneByID(slot + "_fill");
            if (fill instanceof Gradient g)
            {
                final int w = Math.max(0, Math.min(BAR_WIDTH, Math.round(BAR_WIDTH * fraction)));
                g.setSize(w, g.getHeight());
                final int rgb = barColor(stat, line.value());
                g.setGradientStart((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255);
                g.setGradientEnd((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255);
            }
            final Tooltip tip = barTips.get(slot);
            if (tip != null)
            {
                tip.setText(line.reason().getString().isEmpty() ? Component.translatable("colonyrelations.gui.no_change") : line.reason());
            }
        }

        for (final CitizenSocialViewPayload.ActionLine a : p.actions())
        {
            final Pane button = findPaneByID("act_" + a.id());
            if (button instanceof Button b)
            {
                b.setEnabled(a.enabled());
            }
            final Tooltip tip = actionTips.get(a.id());
            if (tip != null)
            {
                tip.setText(a.tooltip());
            }
        }

        circle.clear();
        circle.addAll(p.circle());
        memories.clear();
        memories.addAll(p.memories());
        findPaneOfTypeByID("circle", ScrollingList.class).refreshElementPanes();
        findPaneOfTypeByID("memories", ScrollingList.class).refreshElementPanes();
        setVisible("circle_empty", circle.isEmpty());
        setVisible("memories_empty", memories.isEmpty());
    }

    public void onLine(final DialogueLinePayload payload)
    {
        if (payload.citizenId() == view.getId())
        {
            text("line", Component.literal("“").append(payload.line()).append("”"));
        }
    }

    private static int barColor(final Stat stat, final float value)
    {
        if (stat == Stat.ROMANCE)
        {
            return 0xD04A7A;
        }
        if (stat == Stat.AFFINITY && value < 0)
        {
            return 0xB03030;
        }
        return stat == Stat.LOYALTY ? 0x3060C0 : 0x2E8B2E;
    }

    private void text(final String id, final Component value)
    {
        final Pane pane = findPaneByID(id);
        if (pane instanceof Text t)
        {
            t.setText(value);
        }
    }

    private void setVisible(final String idPrefix, final boolean visible)
    {
        for (final String suffix : new String[] {"", "_label", "_value", "_bg", "_fill"})
        {
            final Pane pane = findPaneByID(idPrefix + suffix);
            if (pane != null)
            {
                pane.setVisible(visible);
            }
        }
    }
}
