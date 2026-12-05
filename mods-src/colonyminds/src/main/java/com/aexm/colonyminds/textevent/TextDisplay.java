package com.aexm.colonyminds.textevent;

import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.network.SpeechBubblePayload;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Shows a chosen line as chat, bubble and/or Mind-tab log, per colony settings or the event's override.
 */
public final class TextDisplay
{
    private static final double CHAT_RANGE_SQ = 32 * 32;

    private TextDisplay()
    {
    }

    public static void show(final ICitizenData speaker, final Component line, final String key, final TextEventDefinition def, final ColonyData data)
    {
        final List<String> modes = def.display().orElse(data.settings.textDisplay());
        if (modes.contains("log"))
        {
            final CitizenMind mind = data.minds.get(speaker.getId());
            if (mind != null)
            {
                mind.recentLines.addLast(key);
                mind.recentLog.addLast(line);
                while (mind.recentLines.size() > CitizenMind.MAX_LOG_LINES)
                {
                    mind.recentLines.removeFirst();
                }
                while (mind.recentLog.size() > CitizenMind.MAX_LOG_LINES)
                {
                    mind.recentLog.removeFirst();
                }
            }
        }
        speaker.getEntity().ifPresent(entity -> {
            if (modes.contains("bubble"))
            {
                PacketDistributor.sendToPlayersTrackingEntity(entity, new SpeechBubblePayload(entity.getId(), line));
            }
            if (modes.contains("chat"))
            {
                for (final ServerPlayer player : entity.getServer().getPlayerList().getPlayers())
                {
                    if (player.level() == entity.level() && player.distanceToSqr(entity) <= CHAT_RANGE_SQ
                        && speaker.getColony().getPermissions().hasPermission(player, Action.RECEIVE_MESSAGES))
                    {
                        player.sendSystemMessage(Component.translatable("colonyminds.chat.says", speaker.getName(), line));
                    }
                }
            }
        });
    }
}
