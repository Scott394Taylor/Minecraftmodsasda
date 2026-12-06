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
 * left with the default outcome, and two to four choices with their outcome hints. Everything shown comes from the
 * server ({@link EventOpenPayload}); picking a choice sends its id back and the server checks it again.
 */
public class WindowRelationEvent extends AbstractWindowSkeleton
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/relation_event.xml");
    private static final int MAX_CHOICES = 4;
    private static final int LOCKED_COLOR = 0xA02020;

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

        for (int i = 0; i < MAX_CHOICES; i++)
        {
            final Pane button = findPaneByID("choice" + i);
            final Pane hint = findPaneByID("hint" + i);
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
