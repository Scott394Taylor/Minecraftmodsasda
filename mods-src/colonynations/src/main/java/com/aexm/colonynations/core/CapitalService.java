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
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.network.OpenFactionPanelPayload;
import com.minecolonies.api.colony.IColony;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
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

    /** Phase 2 part 2: the mitma institution hears every cession (design 15.4); one per server. */
    private static com.aexm.colonynations.war.Cession.Listener mitma;

    static void applySettings()
    {
        Capitals.settings = NationsConfig.capitalSettings();
        com.aexm.colonynations.capital.Mitma.settings = NationsConfig.mitmaSettings();
        CapitalHutKeeper.applySettings();
        CoreBuildingKeeper.applySettings();
    }

    /** First tick of a world: the cost hook, the mitma listener and the records (silently: no event for existing factions). */
    static void start(final NationsService svc)
    {
        Capitals.costDistance = (from, to) -> cost(svc, from, to);
        if (mitma != null)
        {
            com.aexm.colonynations.war.Cession.LISTENERS.remove(mitma);
        }
        mitma = com.aexm.colonynations.capital.Mitma.listener(svc::content);
        com.aexm.colonynations.war.Cession.LISTENERS.add(mitma);
        CoreBuildingKeeper.start(svc);
        final Capitals.Refresh r = Capitals.refresh(svc.state(), svc.state().day, Capitals.settings);
        if (!r.created().isEmpty() || !r.closed().isEmpty() || !r.mismatched().isEmpty())
        {
            svc.markDirty();
        }
    }

    /** Server stop: the mitma listener goes, its settings return to the defaults. */
    static void stop()
    {
        if (mitma != null)
        {
            com.aexm.colonynations.war.Cession.LISTENERS.remove(mitma);
            mitma = null;
        }
        com.aexm.colonynations.capital.Mitma.settings = com.aexm.colonynations.capital.Mitma.Settings.defaults();
        CapitalHutKeeper.treasuryStorage(false);
        CoreBuildingKeeper.stop();
    }

    /** Dawn, before the faction day: player settlements read from their colonies, the records refreshed, the capital huts read. */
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
        // Phase 4 part 2 (design 6.1): what the capital huts give, before the government day reads it.
        CapitalHutDay.run(svc);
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
        if (Capitals.RESTORED.equals(t.cause()) && next != null)
        {
            // Spec 10 Liberate (design 15.29): an ended faction restored by a liberator
            news(svc, n, "colonynations.news.capital.restored", List.of(Ledger.nation(n.id), Ledger.town(next.id)),
                Component.translatable("colonynations.news.capital.restored", DiplomacyService.name(n), next.name), List.of());
            return;
        }
        if (Capitals.LIBERATED.equals(t.cause()) && next != null)
        {
            // Q-C6 (D-C81): the capital an enemy took was freed in the same war and is the capital again
            news(svc, n, "colonynations.news.capital.returned", List.of(Ledger.nation(n.id), Ledger.town(next.id), old != null ? Ledger.town(oldId) : oldName),
                Component.translatable("colonynations.news.capital.returned", DiplomacyService.name(n), next.name, oldName), extra);
            return;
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
        if (Capitals.wasMerged(r))
        {
            return; // spec 10 confederation: merged into another AI faction, not a loss of its capital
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
        // Design 9.4: a click opens the Faction panel on the faction's settlements, where the crown marks the capital.
        line = line.append(Component.literal(" ")).append(showLink(n));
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

    // ------------------------------------------------------------------------------------------------ UI (design 9)

    /** Font {@code colonynations:icons} (assets/colonynations/font/icons.json): U+E000 is the crown (tools/art/crown.py). */
    public static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "icons");

    /**
     * Design 9.1: the crown glyph, white so the texture keeps its gold whatever colour the row has. Only in short rows:
     * {@code WindowNations.fit} rewrites rows longer than three lines as plain text, which would drop the font.
     */
    public static MutableComponent crown()
    {
        return Component.literal("\uE000").withStyle(st -> st.withFont(ICONS).withColor(ChatFormatting.WHITE));
    }

    /** Design 9.4: "[Show]" that runs {@code /colonynations capital show <faction>}. */
    public static MutableComponent showLink(final Nation n)
    {
        final String command = "/colonynations capital show " + n.id;
        return Component.translatable("colonynations.capital.show").withStyle(st -> st.withColor(ChatFormatting.YELLOW)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("colonynations.capital.show.hover"))));
    }

    /** Design 9.4: opens the Faction panel of {@code player} on {@code n}'s settlements (only a faction they may view). */
    public static boolean show(final NationsService svc, final ServerPlayer player, final Nation n)
    {
        if (n == null || !FactionPanelService.enabled() || !FactionDirectory.mayView(svc.state(), n, player.getStringUUID()))
        {
            return false;
        }
        PacketDistributor.sendToPlayer(player, new OpenFactionPanelPayload(n.id, "settlements"));
        return true;
    }

    /** Design 9.1: the Faction panel overview's capital line (crown, name, designation day, the faction's founding day). */
    public static Component overviewLine(final NationsService svc, final Nation n)
    {
        final Settlement cap = svc.state().settlement(n.capital);
        final CapitalRecord r = Capitals.settings.enabled() ? svc.state().capitals.get(n.id) : null;
        if (cap == null || r == null || !cap.id.equals(r.settlement))
        {
            return Component.translatable("colonynations.panel.capital", cap == null ? Component.literal("-") : Component.literal(cap.name),
                String.valueOf(n.foundedDay));
        }
        return Component.translatable("colonynations.capital.panel.line", crown(), Component.literal(cap.name),
            String.valueOf(r.designatedDay), String.valueOf(n.foundedDay));
    }

    /**
     * Design 9.1, in the Faction panel's settlements tab: a short crown row after the capital's own row (a short row of its
     * own, so the glyph survives {@code WindowNations.fit}).
     */
    public static void settlementRows(final NationsService svc, final List<Row> rows, final Nation n, final Settlement s)
    {
        settlementRows(svc, rows, n, s, false);
    }

    /**
     * The crown row under the capital; on the viewer's own faction it carries the button to the capital page (design 9.2,
     * Phase 5 part 3) while core buildings are on.
     */
    public static void settlementRows(final NationsService svc, final List<Row> rows, final Nation n, final Settlement s, final boolean mine)
    {
        if (!Capitals.settings.enabled() || !s.id.equals(n.capital))
        {
            return;
        }
        final CapitalRecord r = svc.state().capitals.get(n.id);
        final Component text = r == null ? Component.translatable("colonynations.capital.panel.mark", crown())
            : Component.translatable("colonynations.capital.panel.mark_since", crown(), String.valueOf(r.designatedDay));
        rows.add(mine && com.aexm.colonynations.capital.CoreBuildings.settings.enabled()
            ? new Row(text, CoreViews.TAB, Component.translatable("colonynations.core.view.open"), NationsViewPayload.GOOD)
            : Row.line(text, NationsViewPayload.GOOD));
    }

    /** Design 9.2 (Phase 5 part 3): the own faction's capital page: the selection window while it is open, then the core buildings. */
    public static void capitalPage(final NationsService svc, final List<Row> rows, final String uuid, final Nation n)
    {
        selectionRows(svc, rows, uuid, n, true, ACTION + CoreViews.SUB);
        CoreViews.rows(svc, rows, uuid, n, true);
    }

    /** The selection rows (design 3.2) at the top of the viewer's own settlements tab; nothing once confirmed. */
    public static void selectionRows(final NationsService svc, final List<Row> rows, final String uuid, final Nation n, final boolean mine)
    {
        selectionRows(svc, rows, uuid, n, mine, ACTION);
    }

    /** The same with the buttons' action prefix ({@link #ACTION}, or {@code ACTION + core:} on the capital page). */
    static void selectionRows(final NationsService svc, final List<Row> rows, final String uuid, final Nation n, final boolean mine,
                              final String prefix)
    {
        final WorldState state = svc.state();
        final Capitals.Settings set = Capitals.settings;
        final CapitalRecord r = state.capitals.get(n.id);
        if (!mine || !set.enabled() || n.isAi() || r == null || !r.open())
        {
            return;
        }
        final long left = Math.max(0, r.selectionOpenedDay + set.selectionDays() - state.day);
        rows.add(Row.line(Component.translatable("colonynations.capital.panel.window_header"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.capital.panel.window", String.valueOf(r.changesLeft), String.valueOf(left))));
        if (!uuid.equals(Factions.sovereign(n)))
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.select.not_sovereign")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.capital.panel.footing"), NationsViewPayload.WARN));
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (Capitals.checkSelect(state, n, uuid, s, state.day, set) == Capitals.Select.OK)
            {
                rows.add(new Row(Component.translatable("colonynations.capital.panel.candidate", Component.literal(s.name),
                    Component.translatable("colonynations.tier." + s.tier.name().toLowerCase(Locale.ROOT)), String.valueOf(s.population)),
                    prefix + "select:" + s.id, Component.translatable("colonynations.capital.panel.select"), NationsViewPayload.PLAIN));
            }
        }
        final Settlement cap = state.settlement(n.capital);
        rows.add(new Row(Component.translatable("colonynations.capital.panel.keep", cap == null ? "-" : cap.name), prefix + "confirm",
            Component.translatable("colonynations.capital.panel.confirm"), NationsViewPayload.GOOD));
    }

    /** Faction panel action prefix (design 10.5); the rest is {@code select:<settlement>} or {@code confirm}. */
    public static final String ACTION = "cap:";

    /** The Faction panel tab an action returns to: the capital page for {@code core:} actions, else Settlements. */
    public static String panelTab(final String action)
    {
        return action != null && action.startsWith(CoreViews.SUB) ? CoreViews.TAB : "settlements";
    }

    /**
     * Runs a Faction panel action of {@code player}: {@code core:...} on the capital page (Phase 5 part 3: selection and
     * "Demolish", {@link CoreViews#action}), else {@link #panelAction(NationsService, String, String)}.
     */
    public static Component panelAction(final NationsService svc, final ServerPlayer player, final String uuid, final String action)
    {
        if (action.startsWith(CoreViews.SUB))
        {
            final String sub = action.substring(CoreViews.SUB.length());
            if (sub.startsWith("select:") || "confirm".equals(sub))
            {
                CoreViews.action(svc, player, uuid, Factions.factionOf(svc.state(), uuid), "cancel");
                return panelAction(svc, uuid, sub);
            }
            return CoreViews.action(svc, player, uuid, Factions.factionOf(svc.state(), uuid), sub);
        }
        return panelAction(svc, uuid, action);
    }

    /** Runs a Faction panel action of the viewer {@code uuid}; checked again on the server like the commands. */
    public static Component panelAction(final NationsService svc, final String uuid, final String action)
    {
        final WorldState state = svc.state();
        final Nation n = Factions.factionOf(state, uuid);
        if (action.startsWith("select:"))
        {
            final String id = action.substring("select:".length());
            final Capitals.Select r = select(svc, uuid, id);
            final Settlement s = state.settlement(id);
            return r == Capitals.Select.OK && s != null && n != null ? Component.translatable(r.key(), s.name, DiplomacyService.name(n))
                : Component.translatable(r.key());
        }
        if ("confirm".equals(action))
        {
            final Capitals.Select r = confirm(svc, uuid);
            final Settlement s = n == null ? null : state.settlement(n.capital);
            return r == Capitals.Select.OK && n != null ? Component.translatable("colonynations.capital.select.confirmed",
                s == null ? n.capital : s.name, DiplomacyService.name(n)) : Component.translatable(r.key());
        }
        return Component.translatable("colonynations.capital.select.unknown_settlement");
    }

    /** Design 9.1: the Town Hall Government page's row for a colony that is its faction's capital (null otherwise). */
    public static Component townHallRow(final NationsService svc, final IColony colony, final Nation self)
    {
        if (!Capitals.settings.enabled() || self == null || colony == null)
        {
            return null;
        }
        final Settlement s = PlayerNations.find(svc.state(), colony.getDimension().location().toString(), colony.getID());
        if (s == null || !s.id.equals(self.capital))
        {
            return null;
        }
        return Component.translatable("colonynations.capital.townhall", crown(), DiplomacyService.name(self));
    }
}
