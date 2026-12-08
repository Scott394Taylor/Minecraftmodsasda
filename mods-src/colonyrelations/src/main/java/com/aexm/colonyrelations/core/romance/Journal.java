package com.aexm.colonyrelations.core.romance;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.RelationshipRecord;
import com.aexm.colonyrelations.core.SocialService;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.network.JournalPayload;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Relationship Journal (spec section 10): every citizen in every colony who has a record toward this player,
 * with their tier, romantic state, Romance (when romance applies), Loyalty, Affinity, days since the player last spent
 * time with them, and why they need attention. Read-only: it changes nothing. Since 0.7.0 it is the cover of the Realm
 * Ledger's People chapter ({@code integration/LedgerPages}); the old window opens with {@code /colonyrelations journal}.
 */
public final class Journal
{
    /** Tension at or above this is worth a look (the same line the citizen paths use for "strained", LifeTuning). */
    private static final float TENSION_ATTENTION = 50f;
    /** Happiness under this is "unhappy" (the Steward's line too). */
    private static final double UNHAPPY = 4.0;

    private Journal()
    {
    }

    public static void send(final ServerPlayer player)
    {
        try
        {
            PacketDistributor.sendToPlayer(player, new JournalPayload(build(player)));
        }
        catch (final RuntimeException e)
        {
            ColonyRelations.LOGGER.error("[colonyrelations] could not build the Relationship Journal for {}", player.getGameProfile().getName(), e);
        }
    }

    public static List<JournalPayload.Entry> build(final ServerPlayer player)
    {
        final List<JournalPayload.Entry> out = new ArrayList<>();
        for (final Row row : rows(player))
        {
            out.add(row.entry());
        }
        return out;
    }

    /** One Journal line with where it comes from, for the Realm Ledger's People pages (they link to the citizen). */
    public record Row(IColony colony, int citizenId, Tier tier, boolean attention, JournalPayload.Entry entry)
    {
    }

    public static List<Row> rows(final ServerPlayer player)
    {
        final List<Row> out = new ArrayList<>();
        final UUID uuid = player.getUUID();
        final PartyRef pp = PartyRef.player(uuid);
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                continue;
            }
            final RelationsService svc = RelationsService.of(colony);
            final long today = svc.today();
            for (final RelationshipRecord rec : svc.book().incoming(pp.key()))
            {
                final PartyRef from = rec.from();
                if (!from.isCitizen())
                {
                    continue;
                }
                final ICitizenData citizen = colony.getCitizenManager().getCivilian(from.citizenId());
                if (citizen == null)
                {
                    continue;
                }
                final Tier tier = rec.tier();
                final boolean romance = PlayerRomance.romanceShown(player, svc, citizen);
                final RomanticState state = rec.state();
                final Component why = attention(svc, colony, citizen, rec, uuid, today);
                out.add(new Row(colony, citizen.getId(), tier, !why.getString().isEmpty(), new JournalPayload.Entry(
                    Component.literal(citizen.getName()),
                    Component.literal(colony.getName()),
                    tier.id(),
                    rank(tier),
                    romance && state != RomanticState.NONE ? Component.translatable(state.translationKey()) : Component.empty(),
                    romance ? Math.round(rec.get(Stat.ROMANCE)) : -1,
                    Math.round(rec.get(Stat.LOYALTY)),
                    Math.round(rec.get(Stat.AFFINITY)),
                    (int) Math.max(0, today - rec.lastContactDay()),
                    why)));
            }
        }
        return out;
    }

    /** Friendly tiers count up from Stranger (0) to Confidant (4); Disliked, Rival and Enemy count down from -1. */
    public static int rank(final Tier tier)
    {
        return tier.negative() ? Tier.CONFIDANT.ordinal() - tier.ordinal() : tier.ordinal();
    }

    /** The first reason that applies, in order: neglected spouse, a decision waiting, unhappy, not seen for a while, tension. */
    private static Component attention(final RelationsService svc, final IColony colony, final ICitizenData citizen, final RelationshipRecord rec,
        final UUID player, final long today)
    {
        final String why = reason(svc, colony, citizen, rec, player, today);
        return why == null ? Component.empty() : Component.translatable("colonyrelations.journal.why." + why);
    }

    @Nullable
    private static String reason(final RelationsService svc, final IColony colony, final ICitizenData citizen, final RelationshipRecord rec,
        final UUID player, final long today)
    {
        final int id = citizen.getId();
        if (rec.state() == RomanticState.MARRIED)
        {
            final long last = svc.book().mark(SocialService.lastActionKey(player, id), -1);
            if (last >= 0 && today - last >= RelationsConfig.lifeTuning().neglectDays
                && svc.book().mark(PlayerMarriage.pauseKey(player, id), -1) < today)
            {
                return "neglect";
            }
        }
        final String citizenKey = PartyRef.citizen(colony.getID(), id).key();
        for (final ColonyBook.Pending pending : svc.book().pending())
        {
            if (player.equals(EventService.owner(pending)) && pending.roles().containsValue(citizenKey))
            {
                return "event";
            }
        }
        if (citizen.getCitizenHappinessHandler().getHappiness(colony, citizen) < UNHAPPY)
        {
            return "unhappy";
        }
        if (rec.tier().atLeast(Tier.FRIEND) && today - rec.lastContactDay() >= RelationsConfig.AWAY_DAYS.get())
        {
            return "away";
        }
        if (rec.get(Stat.TENSION) >= TENSION_ATTENTION)
        {
            return "tension";
        }
        return null;
    }
}
