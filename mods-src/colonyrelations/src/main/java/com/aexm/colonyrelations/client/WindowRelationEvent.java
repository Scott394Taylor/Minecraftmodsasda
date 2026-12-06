package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.network.EventChoicePayload;
import com.aexm.colonyrelations.network.EventOpenPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.EntityIcon;
import com.ldtteam.blockui.controls.Text;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The decision window of a relationship event (spec section 10): title, the people involved, the situation, the time
 * left with the default outcome, and two to five choices with their outcome hints. Everything shown comes from the
 * server ({@link EventOpenPayload}); picking a choice sends its id back and the server checks it again.
 */
public class WindowRelationEvent extends AbstractWindowSkeleton
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/relation_event.xml");
    /** Spec 7 allows 2-4 choices; Love Triangle has 5 (phase-4 report, D40). Must match EventDef.MAX_CHOICES. */
    private static final int MAX_CHOICES = 5;
    private static final int LOCKED_COLOR = 0xA02020;
    /** The layout's spacing for four choices; five are packed into the same height (16 to 226). */
    private static final int FIRST_Y = 16;
    private static final int TIGHT_SPACING = 42;
    private static final int TIGHT_HINT_HEIGHT = 22;
    private static final double TIGHT_HINT_SCALE = 0.7;

    public WindowRelationEvent(final EventOpenPayload event)
    {
        super(LAYOUT);

        text("title", event.title().copy().withStyle(ChatFormatting.BOLD));
        text("text", event.text());
        text("timer", event.timer());

        registerButton("later", this::close);
        final Pane later = findPaneByID("later");
        if (later != null)
        {
            PaneBuilders.tooltipBuilder().hoverPane(later).build().setText(Component.translatable("colonyrelations.event.close"));
        }

        portraits(event);

        final boolean tight = event.choices().size() > 4;
        for (int i = 0; i < MAX_CHOICES; i++)
        {
            final Pane button = findPaneByID("choice" + i);
            final Pane hint = findPaneByID("hint" + i);
            if (tight && button != null && hint != null && i < event.choices().size())
            {
                final int y = FIRST_Y + i * TIGHT_SPACING;
                button.setPosition(button.getX(), y);
                hint.setPosition(hint.getX(), y + 19);
                hint.setSize(hint.getWidth(), TIGHT_HINT_HEIGHT);
                if (hint instanceof Text t)
                {
                    t.setTextScale(TIGHT_HINT_SCALE);
                }
                button.show();
                hint.show();
            }
            if (i >= event.choices().size())
            {
                if (button != null)
                {
                    button.hide();
                }
                if (hint != null)
                {
                    hint.hide();
                }
                continue;
            }
            final EventOpenPayload.ChoiceLine choice = event.choices().get(i);
            if (button instanceof Button b)
            {
                b.setText(choice.label());
                b.setEnabled(choice.enabled());
            }
            if (hint instanceof Text t)
            {
                if (choice.enabled())
                {
                    t.setText(choice.hint());
                }
                else
                {
                    // A locked choice says what is missing instead of its hint.
                    t.setText(Component.translatable("colonyrelations.event.locked", choice.lockReason()));
                    t.setColors(LOCKED_COLOR);
                }
            }
            registerButton("choice" + i, () -> {
                PacketDistributor.sendToServer(new EventChoicePayload(event.colonyId(), event.dimension(), event.uid(), choice.id()));
                close();
            });
        }
    }

    /** Draws the citizens the event is about, when the client currently has their entities loaded. */
    private void portraits(final EventOpenPayload event)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
        {
            return;
        }
        final IColonyView colony = IColonyManager.getInstance().getColonyView(event.colonyId(), ResourceKey.create(Registries.DIMENSION, event.dimension()));
        if (colony == null)
        {
            return;
        }
        int slot = 0;
        for (final int citizenId : event.portraits())
        {
            if (slot >= 2)
            {
                break;
            }
            final ICitizenDataView view = colony.getCitizen(citizenId);
            final Entity entity = view == null ? null : mc.level.getEntity(view.getEntityId());
            final Pane pane = findPaneByID("portrait" + slot);
            if (entity != null && pane instanceof EntityIcon icon)
            {
                icon.setEntity(entity);
                icon.show();
                slot++;
            }
        }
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
