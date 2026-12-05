package com.aexm.colonyminds.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Draws short-lived speech bubbles above citizens, the same way vanilla draws name tags.
 * Client only; nothing is saved.
 */
public final class SpeechBubbles
{
    private static final int DURATION_TICKS = 100;
    private static final int MAX_WIDTH = 150;
    private static final double MAX_DISTANCE_SQ = 24 * 24;

    private record Bubble(List<FormattedCharSequence> lines, long until)
    {
    }

    private static final Map<Integer, Bubble> BUBBLES = new HashMap<>();

    private SpeechBubbles()
    {
    }

    static void show(final int entityId, final Component line)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
        {
            return;
        }
        BUBBLES.put(entityId, new Bubble(mc.font.split(line, MAX_WIDTH), mc.level.getGameTime() + DURATION_TICKS));
    }

    public static void onRenderLiving(final RenderLivingEvent.Post<?, ?> event)
    {
        if (BUBBLES.isEmpty())
        {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
        {
            BUBBLES.clear();
            return;
        }
        final long now = mc.level.getGameTime();
        for (final Iterator<Bubble> it = BUBBLES.values().iterator(); it.hasNext(); )
        {
            if (it.next().until() < now)
            {
                it.remove();
            }
        }

        final LivingEntity entity = event.getEntity();
        final Bubble bubble = BUBBLES.get(entity.getId());
        if (bubble == null || mc.getEntityRenderDispatcher().distanceToSqr(entity) > MAX_DISTANCE_SQ)
        {
            return;
        }

        final Font font = mc.font;
        final PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // Above the name tag.
        pose.translate(0.0, entity.getBbHeight() + 0.75, 0.0);
        pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(0.025f, -0.025f, 0.025f);
        final Matrix4f matrix = pose.last().pose();
        final int background = (int) (mc.options.getBackgroundOpacity(0.25f) * 255.0f) << 24;
        float y = -10f * bubble.lines().size();
        for (final FormattedCharSequence line : bubble.lines())
        {
            final float x = -font.width(line) / 2f;
            font.drawInBatch(line, x, y, 0xFFFFFFFF, false, matrix, event.getMultiBufferSource(), Font.DisplayMode.NORMAL,
                background, event.getPackedLight());
            y += 10f;
        }
        pose.popPose();
    }
}
