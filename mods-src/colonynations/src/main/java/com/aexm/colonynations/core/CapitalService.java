package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CapitalChangedEvent;
import com.aexm.colonynations.api.event.CapitalDesignatedEvent;
import com.aexm.colonynations.api.event.CapitalLostEvent;
import com.aexm.colonynations.api.event.CapitalTransferredEvent;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.HandOff;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.util.Rng;
import com.minecolonies.api.colony.IColony;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Capitals (spec 08) on the server (docs/capitals/design.md sections 2 to 5, 10, 11): settings each tick, the cost-distance
 * hook of the transfer order, the record refresh at start and dawn, the daily read of player settlements from their
 * colonies (before the faction day, so the order sees today's numbers), the effects of a lost capital (events, shock,
 * succession, news), the selection window and the admin command. Colonies are only read, through MineColonies' public
 * API ({@link RealColonies#snapshot}); nothing in a colony changes.
 */
public final class CapitalService
{
    private CapitalService()
    {
    }

    static void applySettings()
    {
        Capitals.settings = NationsConfig.capitalSettings();
    }

    /** First tick of a world: the cost hook and the records (silently: no event for factions that already existed). */
    static void start(final NationsService svc)
    {
        Capitals.costDistance = (from, to) -> cost(svc, from, to);
        final Capitals.Refresh r = Capitals.refresh(svc.state(), svc.state().day, Capitals.settings);
        if (!r.created().isEmpty() || !r.closed().isEmpty() || !r.mismatched().isEmpty())
        {
            svc.markDirty();
        }
    }

    /** Dawn, before the faction day: player settlements read from their colonies, then the records refreshed. */
    static void beforeFactionDay(final NationsService svc)
    {
        final Capitals.Settings set = Capitals.settings;
        if (set.enabled() && set.syncPlayers())
        {
            syncPlayerSettlements(svc);
        }
        final Capitals.Refresh r = Capitals.refresh(svc.state(), svc.state().day, set);
        for (final String id : r.closed())
        {
            final Nation n = svc.state().nation(id);
            if (n != null && !n.isAi() && !n.ended())
            {
                ColonyNations.LOGGER.debug("[colonynations] capital of {} confirmed: the selection window closed", n.name);
            }
        }
        svc.markDirty();
    }

    /**
     * Design 4.3 step 4: cost distance from the old capital to a candidate over the candidate faction's territory engine
     * ({@code Outposts.pathCost}, at most 20,000 chunks); -1 (straight fallback) without territory or a path.
     */
    static double cost(final NationsService svc, final Settlement from, final Settlement to)
    {
        if (!NationsConfig.territory() || from == null || to == null || from.dimension == null)
        {
            return -1;
        }
        final TerritoryService.Dim d = svc.territory().dim(from.dimension);
        final TerritoryEngine e = d == null ? null : d.engine;
        if (e == null)
        {
            return -1;
        }
        final double min = e.rules().minCost();
        Capitals.minCost = min;
        final String faction = to.nation;
        return Outposts.pathCost(from.x >> 4, from.z >> 4, to.x >> 4, to.z >> 4, (x, z) -> e.cost(x, z, faction), min);
    }

    /**
     * Design 4.3 (D-C8, R-C18): each player settlement's buildings, population and tier from its colony, so the transfer
     * order ranks player settlements by what they have. Read only (the same read the war day makes).
     */
    static int syncPlayerSettlements(final NationsService svc)
    {
        int n = 0;
        final WorldState state = svc.state();
        for (final Settlement s : state.settlements.values())
        {
            if (!s.playerOwned || s.state != SettlementState.REAL || s.nation == null)
            {
                continue;
            }
            try
            {
                final IColony colony = RealColonies.colony(s);
                if (colony == null)
                {
                    continue;
                }
                HandOff.sync(s, RealColonies.snapshot(state, colony, s));
                s.tier = Capitals.playerTier(s);
                n++;
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] reading {} for capitals failed: {}", s.name, e.toString());
            }
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------------ faction changes

    /** Called by {@link FactionService#post} for each change, after the faction's own event is posted. */
    static void onChange(final NationsService svc, final Factions.Change c)
    {
        if (!Capitals.settings.enabled())
        {
            return; // module off: the capital rule from before spec 08, no cause, shock, events or news (design 10.3)
        }
        try
        {
            switch (c.type())
            {
                case FOUNDED -> founded(svc, svc.state().nation(c.faction()));
                case CAPITAL_CHANGED -> transferred(svc, c.faction(), c.who(), c.other());
                case ENDED -> ended(svc, c.faction());
                default -> {
                }
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] capital change {} failed", c, e);
        }
    }

    /** An AI settlement was founded ({@code SiteWatcher}): a new faction's first settlement is its capital (design 3.1). */
    public static void afterFounding(final NationsService svc, final Settlement s)
    {
        final Nation n = s == null ? null : svc.state().nation(s.nation);
        if (Capitals.settings.enabled() && n != null && s.id.equals(n.capital) && !svc.state().capitals.containsKey(n.id))
        {
            founded(svc, n);
        }
    }

    private static void founded(final NationsService svc, final Nation n)
    {
        if (n == null || n.capital == null)
        {
            return;
        }
        final WorldState state = svc.state();
        final boolean had = state.capitals.containsKey(n.id);
        final CapitalRecord r = Capitals.ensure(state, n, state.day);
        if (had || r == null)
        {
            return;
        }
        svc.markDirty();
        NeoForge.EVENT_BUS.post(new CapitalDesignatedEvent(n.id, n.capital, Capitals.FOUNDED));
        final String sov = Factions.sovereign(n);
        final Settlement cap = state.settlement(n.capital);
        if (!n.isAi() && sov != null && cap != null && r.open() && Capitals.settings.enabled())
        {
            svc.diplomacy().tell(sov, Component.translatable("colonynations.capital.window", cap.name,
                String.valueOf(Capitals.settings.selectionDays())).withStyle(ChatFormatting.GOLD));
        }
    }

    private static void transferred(final NationsService svc, final String faction, final String oldId, final String newId)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(faction);
        if (n == null)
        {
            return;
        }
        final Settlement old = state.settlement(oldId);
        final String oldName = old == null ? lastName(state, oldId) : old.name;
        final Capitals.Transfer t = Capitals.transferred(state, svc.content(), n, oldId, newId, state.day, Capitals.settings);
        svc.markDirty();
        if (Capitals.isLoss(t.cause()))
        {
            NeoForge.EVENT_BUS.post(new CapitalLostEvent(n.id, oldId, t.cause(), t.by()));
        }
        NeoForge.EVENT_BUS.post(new CapitalTransferredEvent(n.id, oldId, newId));
        if (t.succession())
        {
            final Succession.Change sc = Succession.succeed(state, svc.content(), n, state.day,
                Rng.forKey(svc.server().overworld().getSeed(), state.day, 0, "colonynations:capital-succession:" + n.id), AiService.settings());
            svc.ai().succeeded(sc, state.day);
        }
        final Settlement next = state.settlement(newId);
        final List<Component> extra = new ArrayList<>();
        if (t.legitimacy() != 0 || t.stability() != 0)
        {
            extra.add(Component.translatable("colonynations.news.capital.shock", signed(t.legitimacy()), signed(t.stability()),
                Component.translatable("colonynations.capital.band." + t.band())));
        }
        if (t.succession())
        {
            extra.add(Component.translatable("colonynations.news.capital.succession", DiplomacyService.name(n)));
        }
        if (!n.isAi() && next != null)
        {
            extra.add(Component.translatable("colonynations.news.capital.footing", next.name));
        }
        news(svc, n, "colonynations.news.capital.lost", List.of(Ledger.nation(n.id), old != null ? Ledger.town(oldId) : oldName,
                Ledger.key("colonynations.capital.cause." + t.cause()), next == null ? "-" : Ledger.town(next.id)),
            Component.translatable("colonynations.news.capital.lost", DiplomacyService.name(n), oldName,
                Component.translatable("colonynations.capital.cause." + t.cause()), next == null ? "-" : next.name), extra);
    }

    private static void ended(final NationsService svc, final String faction)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(faction);
        final CapitalRecord r = n == null ? null : state.capitals.get(n.id);
        if (n == null || r == null || n.capital == null)
        {
            return;
        }
        final Capitals.Loss loss = Capitals.lossOf(state, n, n.capital);
        // A faction merged into another (the same Sovereign) or emptied by its owners leaving did not lose its capital.
        if (!Capitals.isLoss(loss.cause()) || Capitals.LEFT.equals(loss.cause()))
        {
            return;
        }
        final CapitalRecord.Entry last = r.last();
        if (last != null && last.day == state.day && n.capital.equals(last.settlement) && loss.cause().equals(last.cause))
        {
            return;
        }
        r.add(new CapitalRecord.Entry(state.day, n.capital, loss.cause(), loss.by()));
        svc.markDirty();
        NeoForge.EVENT_BUS.post(new CapitalLostEvent(n.id, n.capital, loss.cause(), loss.by()));
        final String name = lastName(state, n.capital);
        final Settlement gone = state.settlement(n.capital);
        news(svc, n, "colonynations.news.capital.lost_last", List.of(Ledger.nation(n.id), gone != null ? Ledger.town(gone.id) : name, Ledger.key("colonynations.capital.cause." + loss.cause())),
            Component.translatable("colonynations.news.capital.lost_last", DiplomacyService.name(n), name,
                Component.translatable("colonynations.capital.cause." + loss.cause())), List.of());
    }

    /** A settlement's name, or its id when it is gone from the save. */
    private static String lastName(final WorldState state, final String id)
    {
        final Settlement s = id == null ? null : state.settlement(id);
        return s != null ? s.name : id == null ? "-" : id;
    }

    private static String signed(final double v)
    {
        return (v > 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", v);
    }

    /** A news line to every player faction that knows {@code n} (its owner) and to {@code n}'s own members (design 9.4). */
    private static void news(final NationsService svc, final Nation n, final String key, final List<String> args, final Component text,
                             final List<Component> extra)
    {
        final WorldState state = svc.state();
        MutableComponent line = text.copy().withStyle(ChatFormatting.AQUA);
        for (final Component e : extra)
        {
            line = line.append(Component.literal(" ")).append(e.copy().withStyle(ChatFormatting.GRAY));
        }
        for (final Nation p : List.copyOf(state.nations.values()))
        {
            if (p.isAi() || p.ended() && !p.id.equals(n.id))
            {
                continue;
            }
            final boolean own = p.id.equals(n.id);
            if (!own && (p.ownerUuid == null || !Diplomacy.knows(n, p.ownerUuid)))
            {
                continue;
            }
            state.log(new LedgerEntry(state.day, p.id, null, key, args), DiplomacyService.cap());
            final Set<String> to = new LinkedHashSet<>();
            if (p.ownerUuid != null)
            {
                to.add(p.ownerUuid);
            }
            if (own)
            {
                to.addAll(p.members.keySet());
            }
            for (final String uuid : to)
            {
                svc.diplomacy().tell(uuid, line);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ player and admin

    /** Design 3.2: the Sovereign {@code uuid} makes {@code settlementId} the capital of their faction. */
    public static Capitals.Select select(final NationsService svc, final String uuid, final String settlementId)
    {
        final WorldState state = svc.state();
        final Nation n = Factions.factionOf(state, uuid);
        final Settlement target = state.settlement(settlementId);
        final String old = n == null ? null : n.capital;
        final Capitals.Select r = Capitals.select(state, n, uuid, target, state.day, Capitals.settings);
        if (r == Capitals.Select.OK)
        {
            svc.markDirty();
            NeoForge.EVENT_BUS.post(new CapitalChangedEvent(n.id, old, target.id));
            NeoForge.EVENT_BUS.post(new CapitalDesignatedEvent(n.id, target.id, Capitals.SELECTED));
            news(svc, n, "colonynations.news.capital.selected", List.of(Ledger.nation(n.id), Ledger.town(target.id)),
                Component.translatable("colonynations.news.capital.selected", DiplomacyService.name(n), target.name),
                List.of(Component.translatable("colonynations.news.capital.footing", target.name)));
        }
        return r;
    }

    /** Design 3.2: the Sovereign {@code uuid} confirms the current capital. */
    public static Capitals.Select confirm(final NationsService svc, final String uuid)
    {
        final WorldState state = svc.state();
        final Capitals.Select r = Capitals.confirm(state, Factions.factionOf(state, uuid), uuid, state.day, Capitals.settings);
        if (r == Capitals.Select.OK)
        {
            svc.markDirty();
        }
        return r;
    }

    /** Admin: {@code settlementId} becomes the capital of {@code factionId} at once (no shock). */
    public static boolean set(final NationsService svc, final String factionId, final String settlementId)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(factionId);
        final String old = n == null ? null : n.capital;
        final Settlement target = state.settlement(settlementId);
        if (!Capitals.set(state, n, target, state.day))
        {
            return false;
        }
        svc.markDirty();
        NeoForge.EVENT_BUS.post(new CapitalChangedEvent(n.id, old, target.id));
        NeoForge.EVENT_BUS.post(new CapitalDesignatedEvent(n.id, target.id, Capitals.ADMIN));
        news(svc, n, "colonynations.news.capital.set", List.of(Ledger.nation(n.id), Ledger.town(target.id)),
            Component.translatable("colonynations.news.capital.set", DiplomacyService.name(n), target.name), List.of());
        return true;
    }

    /** Who would become capital if {@code n}'s capital were lost now (the command's "next in line"). */
    public static Settlement nextInLine(final NationsService svc, final Nation n)
    {
        return Factions.nextCapital(svc.state(), n, svc.state().settlement(n.capital));
    }
}
