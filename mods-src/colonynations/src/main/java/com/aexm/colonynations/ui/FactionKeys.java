package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.network.RequestFactionListPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The Faction panel key (spec 02 section 5.1). Default comma: every letter is already bound in Scott's pack, and K and
 * J are taken by Xaero's World Map x MineColonies (docs/factions/keybinds.md, faction/KeybindRegistry). It can be
 * changed under Options, Controls, "Colony Nations". On the first tick in a world, any other key mapping on the same
 * key is written to the log, so a conflict in another pack shows up without guessing.
 */
public final class FactionKeys
{
    private static final String CATEGORY = "key.categories.colonynations";

    public static final KeyMapping PANEL = new KeyMapping("key.colonynations.panel", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_COMMA, CATEGORY);

    private static boolean checked;

    private FactionKeys()
    {
    }

    /** Called from the mod constructor on the client only. */
    public static void init(final IEventBus modBus)
    {
        modBus.addListener(FactionKeys::register);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, FactionKeys::onClientTick);
    }

    private static void register(final RegisterKeyMappingsEvent event)
    {
        event.register(PANEL);
    }

    private static void onClientTick(final ClientTickEvent.Post event)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null)
        {
            return;
        }
        if (!checked)
        {
            checked = true;
            logConflicts(mc);
        }
        while (PANEL.consumeClick())
        {
            WindowFactions.requestOpen();
            PacketDistributor.sendToServer(RequestFactionListPayload.INSTANCE);
        }
    }

    private static void logConflicts(final Minecraft mc)
    {
        try
        {
            for (final KeyMapping other : mc.options.keyMappings)
            {
                if (other != PANEL && !PANEL.isUnbound() && other.same(PANEL))
                {
                    ColonyNations.LOGGER.warn("[colonynations] the Faction panel key ({}) is also bound to {} ({}); change one under Options, Controls",
                        PANEL.getTranslatedKeyMessage().getString(), other.getName(), other.getCategory());
                }
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.debug("[colonynations] key conflict check skipped", e);
        }
    }
}
