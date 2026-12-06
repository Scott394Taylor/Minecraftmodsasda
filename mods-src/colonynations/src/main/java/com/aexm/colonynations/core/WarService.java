package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BattleResolvedEvent;
import com.aexm.colonynations.api.event.HostilityEvent;
import com.aexm.colonynations.api.event.PeaceSignedEvent;
import com.aexm.colonynations.api.event.WarDeclaredEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.WarAddons;
import com.aexm.colonynations.war.Wars;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Government Phase 4 in the world (design section 18): runs {@link Wars#day} once a day after AI diplomacy, tells
 * every player who knows both sides what happened (chat when online, always their faction's ledger), lets the leaders
 * speak their war, demand and peace lines, and posts the API events. Players are never at war in Phase 4.
 */
public final class WarService
{
    private final NationsService service;
    private final DiplomacyService diplomacy;
    private int errors;
    private List<String> addons;

    WarService(final NationsService service, final DiplomacyService diplomacy)
    {
        this.service = service;
        this.diplomacy = diplomacy;
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    /** War addons that are loaded (R-G6), looked up once. */
    public List<String> addons()
    {
        if (addons == null)
        {
            addons = WarAddons.loaded(id -> ModList.get().isLoaded(id), List.copyOf(NationsConfig.WAR_ADDON_IDS.get()));
            if (!addons.isEmpty())
            {
                ColonyNations.LOGGER.info("[colonynations] war addons found: {}; player-vs-player war is left to them", addons);
            }
        }
        return addons;
    }

    void onNewDay(final long day)
    {
        if (!DiplomacyService.enabled() || !NationsConfig.government())
        {
            return;
        }
        addons();
        try
        {
            final Wars.Settings s = NationsConfig.warSettings();
            for (final Wars.News n : Wars.day(state(), content(), day, s, Rng.forKey(service.server().overworld().getSeed(), day, 0, "colonynations:war"),
                this::allow))
            {
                announce(n, day);
            }
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] war failed today", e);
            }
        }
        service.markDirty();
    }

    private boolean allow(final String kind, final String nationId, final String targetId)
    {
        return !NeoForge.EVENT_BUS.post(new HostilityEvent(kind, nationId, targetId)).isCanceled();
    }

    /**
     * Declares a war now, by the same rules an AI faction follows (GameTests and admins). Returns the refusal reason
     * id, or null when the war began.
     */
    public String declare(final Nation attacker, final Nation defender, final String casusBelli, final String goal)
    {
        final long day = state().day;
        final Wars.Declaration d = Wars.declare(state(), content(), attacker, defender, casusBelli, goal, day, NationsConfig.warSettings(), this::allow);
        if (d.war() != null)
        {
            announce(new Wars.News(Wars.Kind.DECLARED, d.war(), attacker.id, defender.id, (casusBelli == null ? "none" : casusBelli) + "|" + goal, 0,
                d.broken()), day);
            service.markDirty();
        }
        return d.refused();
    }

    /** Ends {@code w} now with a white peace (GameTests and admins). */
    public void whitePeace(final War w)
    {
        announce(Wars.makePeace(state(), content(), w, Wars.WHITE_PEACE, null, state().day, NationsConfig.warSettings()), state().day);
        service.markDirty();
    }

    void announce(final Wars.News n, final long day)
    {
        final War w = n.war();
        switch (n.kind())
        {
            case DECLARED -> {
                for (final com.aexm.colonynations.diplomacy.Treaties.Change c : n.broken())
                {
                    service.ai().announce(com.aexm.colonynations.diplomacy.AiDiplomacy.news(c));
                }
                NeoForge.EVENT_BUS.post(new WarDeclaredEvent(w.id, w.attacker, w.defender, w.casusBelli, w.goal));
            }
            case BATTLE, SIEGE_WON, SIEGE_LOST, LIBERATED -> NeoForge.EVENT_BUS.post(new BattleResolvedEvent(w.id, n.kind().name().toLowerCase(Locale.ROOT),
                n.kind() == Wars.Kind.BATTLE ? null : n.detail(), n.delta(), w.score));
            case PEACE -> NeoForge.EVENT_BUS.post(new PeaceSignedEvent(w.id, w.attacker, w.defender, w.term, w.winner));
            default -> {
            }
        }
        final Nation a = state().nation(n.a());
        final Nation b = state().nation(n.b());
        if (a == null || b == null)
        {
            return;
        }
        final Component text = text(n, a, b);
        if (text == null)
        {
            return;
        }
        final Component said = says(n, a, b, day);
        final String ledgerKey = switch (n.kind())
        {
            case DECLARED -> "colonynations.ledger.news.war_declared";
            case PEACE -> "colonynations.ledger.news.peace";
            case ULTIMATUM_ACCEPTED -> "colonynations.ledger.news.ultimatum_accepted";
            default -> null;
        };
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended() || p.ownerUuid == null || !Diplomacy.knows(a, p.ownerUuid) || !Diplomacy.knows(b, p.ownerUuid))
            {
                continue;
            }
            if (ledgerKey != null)
            {
                final List<String> args = new ArrayList<>(List.of(Ledger.nation(a.id), Ledger.nation(b.id)));
                if (n.kind() == Wars.Kind.PEACE)
                {
                    args.add(Ledger.key("colonynations.peace_term." + n.detail()));
                }
                state().log(new LedgerEntry(day, p.id, null, ledgerKey, args), DiplomacyService.cap());
            }
            diplomacy.tell(p.ownerUuid, text.copy().withStyle(n.kind() == Wars.Kind.PEACE ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            if (said != null)
            {
                diplomacy.tell(p.ownerUuid, said);
            }
        }
    }

    private Component text(final Wars.News n, final Nation a, final Nation b)
    {
        final Component an = DiplomacyService.name(a);
        final Component bn = DiplomacyService.name(b);
        return switch (n.kind())
        {
            case DECLARED -> {
                final String[] parts = n.detail().split("\\|", 2);
                yield Component.translatable("colonynations.news.war_declared", an, bn, cbName(parts[0]),
                    Component.translatable("colonynations.war_goal." + (parts.length > 1 ? parts[1] : "tribute")));
            }
            case ULTIMATUM_ACCEPTED -> Component.translatable("colonynations.news.ultimatum_accepted", an, bn,
                Component.translatable("colonynations.peace_term." + n.detail()));
            case SIEGE_WON -> Component.translatable("colonynations.news.siege_won", an, bn, town(n.detail()));
            case SIEGE_LOST -> Component.translatable("colonynations.news.siege_lost", an, bn, town(n.detail()));
            case LIBERATED -> Component.translatable("colonynations.news.liberated", an, bn, town(n.detail()));
            case BATTLE -> Component.translatable("colonynations.news.battle", an, bn,
                DiplomacyService.name(state().nation(n.detail())));
            case PEACE -> Component.translatable("colonynations.news.peace", an, bn, Component.translatable("colonynations.peace_term." + n.detail()));
        };
    }

    /** The ruler's own words: the attacker's war (or demand) line, the winner's (else the attacker's) peace line. */
    private Component says(final Wars.News n, final Nation a, final Nation b, final long day)
    {
        final long salt = day * 31 + (n.war() == null ? 0 : n.war().id.hashCode());
        return switch (n.kind())
        {
            case DECLARED -> service.governments().leaderSays(a, "war", null, salt);
            case ULTIMATUM_ACCEPTED -> service.governments().leaderSays(a, "demand", null, salt);
            case PEACE -> {
                final Nation winner = n.war() == null || n.war().winner == null ? a : state().nation(n.war().winner);
                yield service.governments().leaderSays(winner == null ? a : winner, "peace", null, salt);
            }
            default -> null;
        };
    }

    static Component cbName(final String cb)
    {
        return cb == null || "none".equals(cb) ? Component.translatable("colonynations.war.no_cb") : Component.translatable("colonynations.casus_belli." + cb);
    }

    private Component town(final String id)
    {
        final Settlement s = state().settlement(id);
        return Component.literal(s == null || s.name == null ? String.valueOf(id) : s.name);
    }
}
