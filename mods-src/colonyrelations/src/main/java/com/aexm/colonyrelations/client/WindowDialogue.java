package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.network.DialogueRequestPayload;
import com.aexm.colonyrelations.network.DialogueViewPayload;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.EntityIcon;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.controls.Tooltip;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The dialogue window (spec section 10): the citizen's portrait, name and subtitle (job, traits, tier, state), what
 * they say (shown letter by letter; a click shows it all), up to six answers, the next romance step and the social
 * actions left today. A heart marks answers that spend a social action; a locked answer says why on hover.
 * Everything shown comes from the server ({@link DialogueViewPayload}); an answer sends only its id back, and the
 * server checks it again (permission, range, daily actions, romance rules, RomanceGate).
 */
public class WindowDialogue extends AbstractWindowSkeleton
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/dialogue.xml");
    private static final int SLOTS = 6;
    private static final int LETTERS_PER_TICK = 2;
    private static final String HEART = "♥ ";

    private final Tooltip[] tips = new Tooltip[SLOTS];
    private DialogueViewPayload view;
    private String full = "";
    private int shown;
    private boolean waiting;

    public WindowDialogue(final DialogueViewPayload view)
    {
        super(LAYOUT);
        registerButton("close", this::close);
        for (int i = 0; i < SLOTS; i++)
        {
            final int slot = i;
            registerButton("r" + i, () -> answer(slot));
            final Pane button = findPaneByID("r" + i);
            if (button != null)
            {
                tips[i] = PaneBuilders.tooltipBuilder().hoverPane(button).build();
            }
        }
        update(view);
    }

    /** Shows the server's answer: in the open dialogue window when it is about the same citizen, else in a new one. */
    public static void show(final DialogueViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowDialogue open
            && open.view.colonyId() == payload.colonyId() && open.view.citizenId() == payload.citizenId()
            && open.view.dimension().equals(payload.dimension()))
        {
            open.update(payload);
            return;
        }
        new WindowDialogue(payload).open();
    }

    private void update(final DialogueViewPayload payload)
    {
        this.view = payload;
        this.waiting = false;
        text("name", payload.name().copy().withStyle(ChatFormatting.BOLD));
        text("subtitle", payload.subtitle());
        text("hint", payload.hint());
        text("actionsleft", Component.translatable("colonyrelations.dialogue.actions_left", payload.actionsLeft()));

        full = payload.line().getString();
        shown = 0;
        text("line", Component.empty());

        portrait(payload.entityId());

        for (int i = 0; i < SLOTS; i++)
        {
            final Pane pane = findPaneByID("r" + i);
            if (!(pane instanceof Button button))
            {
                continue;
            }
            if (i >= payload.responses().size())
            {
                button.hide();
                continue;
            }
            final DialogueViewPayload.Response r = payload.responses().get(i);
            final MutableComponent label = r.spendsAction() ? Component.literal(HEART).withStyle(ChatFormatting.DARK_RED).append(r.label().copy()
                .withStyle(ChatFormatting.BLACK)) : r.label().copy();
            button.setText(label);
            button.setEnabled(r.enabled());
            button.show();
            if (tips[i] != null)
            {
                tips[i].setText(r.tooltip().getString().isEmpty() ? r.label() : r.tooltip());
            }
        }
    }

    private void answer(final int slot)
    {
        if (waiting || view == null || slot >= view.responses().size() || !view.responses().get(slot).enabled())
        {
            return;
        }
        // One answer at a time: the buttons wake up again when the server's reply arrives.
        waiting = true;
        for (int i = 0; i < SLOTS; i++)
        {
            final Pane pane = findPaneByID("r" + i);
            if (pane != null)
            {
                pane.disable();
            }
        }
        PacketDistributor.sendToServer(new DialogueRequestPayload(-1, view.colonyId(), view.dimension(), view.citizenId(),
            view.responses().get(slot).id()));
    }

    private void portrait(final int entityId)
    {
        final Pane pane = findPaneByID("portrait");
        if (!(pane instanceof EntityIcon icon))
        {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        final Entity entity = entityId < 0 || mc.level == null ? null : mc.level.getEntity(entityId);
        if (entity == null)
        {
            icon.hide();
            return;
        }
        icon.setEntity(entity);
        icon.show();
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (shown < full.length())
        {
            shown = Math.min(full.length(), shown + LETTERS_PER_TICK);
            text("line", Component.literal(full.substring(0, shown)));
        }
    }

    @Override
    public boolean click(final double mx, final double my)
    {
        if (shown < full.length())
        {
            // The first click while the line is still appearing shows all of it.
            shown = full.length();
            text("line", Component.literal(full));
            return true;
        }
        return super.click(mx, my);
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
