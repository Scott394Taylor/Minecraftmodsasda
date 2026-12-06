package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.HostilityEvent;
import com.aexm.colonynations.api.event.TreatyBrokenEvent;
import com.aexm.colonynations.api.event.TreatySignedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.Rng;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

/**
 * AI-to-AI diplomacy and leader changes in the world (spec B6 and B5 #12, Phase 6; docs/15-phase-6.md). Runs the
 * pure rules of {@link AiDiplomacy} and {@link Succession} once a day, announces notable changes to players who
 * know both nations (chat when online, always the player nation's ledger), posts the API events, and starts the
 * leader_change event for players who have met a nation whose ruler changed.
 */
public final class AiService
{
    private final NationsService service;
    private final DiplomacyService diplomacy;
    private int errors;

    AiService(final NationsService service, final DiplomacyService diplomacy)
    {
        this.service = service;
        this.diplomacy = diplomacy;
    }

    public static boolean enabled()
    {
        return DiplomacyService.enabled() && NationsConfig.AI_DIPLOMACY.get();
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    static AiDiplomacy.Settings settings()
    {
        return new AiDiplomacy.Settings(DiplomacyService.aggressiveness(), NationsConfig.AI_DECISION_MULTIPLIER.get(), NationsConfig.AI_INCIDENTS.get(),
            DiplomacyService.cap(), DiplomacyService::modLoaded);
    }

    private SplittableRandom rng(final long day, final String salt)
    {
        return Rng.forKey(service.server().overworld().getSeed(), day, 0, salt);
    }

    void onNewDay(final long day)
    {
        if (!DiplomacyService.enabled())
        {
            return;
        }
        try
        {
            if (NationsConfig.AI_DIPLOMACY.get())
            {
                for (final AiDiplomacy.News n : AiDiplomacy.day(state(), content(), day, settings(), rng(day, "colonynations:ai"), this::allowHostility))
                {
                    announce(n);
                }
            }
            if (NationsConfig.LEADER_CHANGES.get())
            {
                for (final Succession.Change c : Succession.day(state(), content(), day, rng(day, "colonynations:succession"), settings(),
                    NationsConfig.governmentDay().electionDays()))
                {
                    succeeded(c, day);
                }
            }
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] AI diplomacy failed today", e);
            }
        }
        service.markDirty();
    }

    private boolean allowHostility(final String kind, final String nationId, final String targetId)
    {
        return !NeoForge.EVENT_BUS.post(new HostilityEvent(kind, nationId, targetId)).isCanceled();
    }

    /** Posts the API event and tells every player who knows both nations about a notable change. */
    void announce(final AiDiplomacy.News n)
    {
        switch (n.kind())
        {
            case SIGNED -> {
                final Treaty t = latest(n.a(), n.b(), n.treaty());
                NeoForge.EVENT_BUS.post(new TreatySignedEvent(t == null ? "" : t.id, n.treaty(), n.a(), n.b()));
            }
            case BROKEN, WITHDRAWN -> NeoForge.EVENT_BUS.post(new TreatyBrokenEvent("", n.treaty(), n.detail() == null ? n.a() : n.detail(),
                n.a().equals(n.detail()) ? n.b() : n.a()));
            default -> {
            }
        }
        if (!n.notable())
        {
            return;
        }
        final Nation a = state().nation(n.a());
        final Nation b = state().nation(n.b());
        if (a == null || b == null)
        {
            return;
        }
        final String key = "colonynations.ledger.news." + n.kind().name().toLowerCase(Locale.ROOT);
        final long day = state().day;
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended() || p.ownerUuid == null || !Diplomacy.knows(a, p.ownerUuid) || !Diplomacy.knows(b, p.ownerUuid))
            {
                continue;
            }
            final List<String> args = new ArrayList<>(List.of(Ledger.nation(a.id), Ledger.nation(b.id)));
            if (n.treaty() != null)
            {
                args.add(Ledger.treaty(n.treaty()));
            }
            state().log(new LedgerEntry(day, p.id, null, key, args), DiplomacyService.cap());
            diplomacy.tell(p.ownerUuid, Component.translatable("colonynations.news." + n.kind().name().toLowerCase(Locale.ROOT), DiplomacyService.name(a),
                DiplomacyService.name(b), n.treaty() == null ? "" : DiplomacyService.treatyName(n.treaty())).withStyle(ChatFormatting.AQUA));
        }
    }

    private Treaty latest(final String a, final String b, final String type)
    {
        Treaty out = null;
        for (final Treaty t : state().treaties)
        {
            if (t.between(a, b) && t.type.equals(type))
            {
                out = t;
            }
        }
        return out;
    }

    /** A nation has a new ruler: news, treaty changes with AI nations, and the event (or a direct review) for players. */
    void succeeded(final Succession.Change c, final long day)
    {
        final Nation n = c.nation();
        NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.LeaderChangedEvent(n.id, c.oldLeader(), n.leaderName));
        for (final Treaties.Change t : c.ended())
        {
            announce(AiDiplomacy.news(t));
        }
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended() || p.ownerUuid == null || !Diplomacy.knows(n, p.ownerUuid))
            {
                continue;
            }
            state().log(new LedgerEntry(day, p.id, null, "colonynations.ledger.news.leader", List.of(Ledger.nation(n.id),
                c.oldLeader() == null ? "-" : c.oldLeader(), n.leaderName == null ? "-" : n.leaderName)), DiplomacyService.cap());
            diplomacy.tell(p.ownerUuid, Component.translatable("colonynations.news.leader", DiplomacyService.name(n),
                c.oldLeader() == null ? "-" : c.oldLeader(), n.leaderName == null ? "-" : n.leaderName).withStyle(ChatFormatting.AQUA));
            if (Diplomacy.insight(n, p.ownerUuid) < Diplomacy.MET || state().relation(p.id, n.id) == null)
            {
                continue;
            }
            final Settlement home = service.events().home(p);
            if (EventService.enabled() && home != null)
            {
                final GameEvent e = Events.leaderChanged(state(), content(), n, p, home, day, DiplomacyService.cap());
                service.events().fire(e);
            }
            else
            {
                // No events: the new ruler reviews the treaties with this player at once.
                for (final Treaty t : Events.reviewing(state(), content(), p, n, day))
                {
                    for (final Treaties.Change ch : Treaties.withdraw(state(), content(), t, n.id, day, DiplomacyService.cap()))
                    {
                        diplomacy.announce(ch);
                    }
                }
            }
        }
        diplomacy.syncEffects();
    }

    /** Command: a new ruler for {@code n} now. */
    public Succession.Change forceSuccession(final Nation n)
    {
        final long day = state().day;
        final Succession.Change c = Succession.succeed(state(), content(), n, day, rng(day, "colonynations:succession-cmd:" + n.successions), settings());
        succeeded(c, day);
        service.markDirty();
        return c;
    }

    /** Command: every AI nation takes a decision today (ignores the schedule); returns the news. */
    public List<AiDiplomacy.News> decideAll()
    {
        final long day = state().day;
        final AiDiplomacy.Settings s = settings();
        final SplittableRandom rng = rng(day, "colonynations:ai-cmd");
        final List<AiDiplomacy.News> all = new ArrayList<>();
        for (final Nation n : List.copyOf(state().nations.values()))
        {
            if (n.isAi() && !n.ended())
            {
                all.addAll(AiDiplomacy.decideNow(state(), content(), n, day, s, rng));
            }
        }
        for (final AiDiplomacy.News n : all)
        {
            announce(n);
        }
        service.markDirty();
        return all;
    }

    // ------------------------------------------------------------------------------------------------ commands

    /** {@code /colonynations ai}: every treaty and embargo between two AI nations, with counts. */
    public List<Component> adminList()
    {
        final List<Component> out = new ArrayList<>();
        final long day = state().day;
        int treaties = 0;
        for (final Treaty t : state().treaties)
        {
            final Nation a = state().nation(t.a);
            final Nation b = state().nation(t.b);
            if (a == null || b == null || !a.isAi() || !b.isAi() || !Treaties.running(t, day))
            {
                continue;
            }
            treaties++;
            out.add(Component.translatable("colonynations.command.ai.treaty", t.id, DiplomacyService.treatyName(t.type), DiplomacyService.name(a),
                DiplomacyService.name(b), String.valueOf(t.expiresDay < 0 ? -1 : t.expiresDay - day)));
        }
        int embargoes = 0;
        for (final com.aexm.colonynations.diplomacy.Relation r : state().relations.values())
        {
            if (r.embargo && AiDiplomacy.bothAi(state(), r))
            {
                embargoes++;
                out.add(Component.translatable("colonynations.command.ai.embargo", DiplomacyService.name(state().nation(r.a)),
                    DiplomacyService.name(state().nation(r.b))));
            }
        }
        out.add(0, Component.translatable("colonynations.command.ai.summary", String.valueOf(treaties), String.valueOf(embargoes),
            String.valueOf(NationsConfig.AI_DECISION_MULTIPLIER.get()), enabled() ? "on" : "off"));
        return out;
    }

    /** One line of news for the command output. */
    public Component newsLine(final AiDiplomacy.News n)
    {
        final Nation a = state().nation(n.a());
        final Nation b = state().nation(n.b());
        return Component.translatable("colonynations.command.ai.news", n.kind().name().toLowerCase(Locale.ROOT),
            a == null ? Component.literal(String.valueOf(n.a())) : DiplomacyService.name(a),
            b == null ? Component.literal(String.valueOf(n.b())) : DiplomacyService.name(b),
            n.treaty() == null ? Component.literal("-") : DiplomacyService.treatyName(n.treaty()), n.detail() == null ? "-" : n.detail());
    }
}
