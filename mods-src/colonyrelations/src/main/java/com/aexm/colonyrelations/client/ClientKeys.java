package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.network.DialogueRequestPayload;
import com.aexm.colonyrelations.network.JournalRequestPayload;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Phase 3 keys (spec section 10): Talk (default G) opens the dialogue window with the citizen under the crosshair;
 * Journal (default J) opens the Relationship Journal. Both can be changed under Options, Controls, "Colony Relations".
 * The spec's sneak + right-click is not used: in MineColonies 1.1.1420 right-click opens its interaction window and
 * sneak + right-click opens the citizen's inventory (EntityCitizen#checkAndHandleImportantInteractions); taking either
 * over would need a Mixin (docs/phase-3-report.md).
 */
public final class ClientKeys
{
    private static final String CATEGORY = "key.categories.colonyrelations";

    public static final KeyMapping TALK = new KeyMapping("key.colonyrelations.talk", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);
    public static final KeyMapping JOURNAL = new KeyMapping("key.colonyrelations.journal", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);

    private ClientKeys()
    {
    }

    /** Called from the mod constructor on the client only. */
    public static void init(final IEventBus modBus)
    {
        modBus.addListener(ClientKeys::register);
        NeoForge.EVENT_BUS.addListener(ClientKeys::onClientTick);
    }

    private static void register(final RegisterKeyMappingsEvent event)
    {
        event.register(TALK);
        event.register(JOURNAL);
    }

    private static void onClientTick(final ClientTickEvent.Post event)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null)
        {
            return;
        }
        while (TALK.consumeClick())
        {
            if (mc.crosshairPickEntity instanceof AbstractEntityCitizen citizen)
            {
                PacketDistributor.sendToServer(DialogueRequestPayload.byEntity(citizen.getId()));
            }
            else
            {
                mc.player.displayClientMessage(Component.translatable("colonyrelations.talk.no_target"), true);
            }
        }
        while (JOURNAL.consumeClick())
        {
            PacketDistributor.sendToServer(JournalRequestPayload.INSTANCE);
        }
    }
}
