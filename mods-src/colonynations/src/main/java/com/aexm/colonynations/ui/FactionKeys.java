package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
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

    /** Spec 03 section 3.1: the territory layer's own key (not K or J). Semicolon was free in Scott's options.txt. */
    public static final KeyMapping TERRITORY_LAYER = new KeyMapping("key.colonynations.territory_layer", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_SEMICOLON, CATEGORY);

    /** Spec 03 Phase 2: the schematic territory map, for players without Xaero's World Map. F6 was free there too. */
    public static final KeyMapping TERRITORY_MAP = new KeyMapping("key.colonynations.territory_map", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F6, CATEGORY);

    /**
     * Realm Ledger chapter keys (spec 09 section 7 "Keybind registry", Phase 3c): one per chapter, unbound by default;
     * a bound one opens the book at that chapter's cover. Ids {@code key.colonynations.ledger.<chapter>}.
     */
    public static final java.util.Map<com.aexm.colonynations.ledger.book.Chapter, KeyMapping> CHAPTERS = chapterKeys();

    private static boolean checked;

    private static java.util.Map<com.aexm.colonynations.ledger.book.Chapter, KeyMapping> chapterKeys()
    {
        final java.util.Map<com.aexm.colonynations.ledger.book.Chapter, KeyMapping> out =
            new java.util.EnumMap<>(com.aexm.colonynations.ledger.book.Chapter.class);
        for (final com.aexm.colonynations.ledger.book.Chapter c : com.aexm.colonynations.ledger.book.Chapter.values())
        {
            // GLFW_KEY_UNKNOWN (-1) is "not bound" (vanilla's InputConstants.UNKNOWN is KEYSYM -1).
            out.put(c, new KeyMapping("key.colonynations.ledger." + c.id(), KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN, CATEGORY));
        }
        return out;
    }

    private FactionKeys()
    {
    }

    /** Called from the mod constructor on the client only. */
    public static void init(final IEventBus modBus)
    {
        modBus.addListener(FactionKeys::register);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, FactionKeys::onClientTick);
        // Nothing of a world's territory stays on the client after leaving it.
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> TerritoryClient.clear());
    }

    private static void register(final RegisterKeyMappingsEvent event)
    {
        event.register(PANEL);
        event.register(TERRITORY_LAYER);
        event.register(TERRITORY_MAP);
        CHAPTERS.values().forEach(event::register);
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
        TerritoryClient.clientTick();
        while (PANEL.consumeClick())
        {
            // Realm Ledger (spec 09, D-L3): the key opens the book; the server answers with the Faction panel instead
            // while the world has the Ledger off (D-L14).
            com.aexm.colonynations.ledger.client.LedgerClient.keyPressed();
        }
        while (TERRITORY_LAYER.consumeClick())
        {
            final boolean on = TerritoryClient.toggleLayer();
            mc.player.displayClientMessage(Component.translatable(on ? "colonynations.territory.layer_on" : "colonynations.territory.layer_off"), true);
        }
        while (TERRITORY_MAP.consumeClick())
        {
            mc.setScreen(new ScreenTerritoryMap());
        }
        for (final java.util.Map.Entry<com.aexm.colonynations.ledger.book.Chapter, KeyMapping> e : CHAPTERS.entrySet())
        {
            while (e.getValue().consumeClick())
            {
                com.aexm.colonynations.ledger.client.LedgerClient.openAt(com.aexm.colonynations.ledger.book.LinkId.cover(e.getKey()));
            }
        }
    }

    private static void logConflicts(final Minecraft mc)
    {
        try
        {
            for (final KeyMapping other : mc.options.keyMappings)
            {
                for (final KeyMapping own : new KeyMapping[] {PANEL, TERRITORY_LAYER, TERRITORY_MAP})
                {
                    if (other != own && !own.isUnbound() && other.same(own))
                    {
                        ColonyNations.LOGGER.warn("[colonynations] the {} key ({}) is also bound to {} ({}); change one under Options, Controls",
                            own.getName(), own.getTranslatedKeyMessage().getString(), other.getName(), other.getCategory());
                    }
                }
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.debug("[colonynations] key conflict check skipped", e);
        }
    }
}
