package com.aexm.colonynations.ledger;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BankruptcyEvent;
import com.aexm.colonynations.api.event.CapitalLostEvent;
import com.aexm.colonynations.api.event.FactionMetEvent;
import com.aexm.colonynations.api.event.GovernmentChangedEvent;
import com.aexm.colonynations.api.event.LeaderChangedEvent;
import com.aexm.colonynations.api.event.OutpostCapturedEvent;
import com.aexm.colonynations.api.event.PeaceSignedEvent;
import com.aexm.colonynations.api.event.ReligiousIncidentEvent;
import com.aexm.colonynations.api.event.SettlementFoundedEvent;
import com.aexm.colonynations.api.event.StateReligionChangedEvent;
import com.aexm.colonynations.api.event.TreatyBrokenEvent;
import com.aexm.colonynations.api.event.TreatySignedEvent;
import com.aexm.colonynations.api.event.WarDeclaredEvent;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.data.LedgerMemory;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.track.Alert;
import com.aexm.colonynations.ledger.track.Chronicle;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ledger Phase 4 part 1 (docs/ledger/design.md section 16): the server side of alerts and the Chronicle. Counts the
 * Ledger clock (one per server tick, plus the time of day's forward jumps such as a slept night,
 * {@link LedgerSavedData#tick(long)}), expires alerts every second of server time,
 * compresses the Chronicle once per realm day (retention {@link LedgerConfig#chronicleDays()}, D-L9), and turns Colony
 * Nations' own API events into Chronicle entries and alerts for the players of the factions involved. Other modules
 * call {@link #raise}, {@link #raiseFaction} and {@link #chronicle} (through {@code LedgerApi}, version 2).
 */
public final class LedgerTracking
{
    /** One realm day of Ledger ticks: the usual lifetime of an alert. */
    public static final long DAY_TICKS = 24000;
    static final long INFO_LIFE = DAY_TICKS;
    static final long DECISION_LIFE = 2 * DAY_TICKS;
    static final long CRITICAL_LIFE = 3 * DAY_TICKS;
    static final String MODULE = "factions";

    private static long compressedDay = Long.MIN_VALUE;

    private LedgerTracking()
    {
    }

    public static void register(final IEventBus bus)
    {
        bus.addListener(ServerTickEvent.Post.class, LedgerTracking::onServerTick);
        bus.addListener(WarDeclaredEvent.class, e -> safe(() -> war(e)));
        bus.addListener(PeaceSignedEvent.class, e -> safe(() -> peace(e)));
        bus.addListener(TreatySignedEvent.class, e -> safe(() -> treaty(e)));
        bus.addListener(TreatyBrokenEvent.class, e -> safe(() -> broken(e)));
        bus.addListener(FactionMetEvent.class, e -> safe(() -> met(e)));
        bus.addListener(GovernmentChangedEvent.class, e -> safe(() -> government(e)));
        bus.addListener(LeaderChangedEvent.class, e -> safe(() -> leader(e)));
        bus.addListener(CapitalLostEvent.class, e -> safe(() -> capitalLost(e)));
        bus.addListener(SettlementFoundedEvent.class, e -> safe(() -> founded(e)));
        bus.addListener(OutpostCapturedEvent.class, e -> safe(() -> outpost(e)));
        bus.addListener(BankruptcyEvent.class, e -> safe(() -> bankrupt(e)));
        bus.addListener(StateReligionChangedEvent.class, e -> safe(() -> religion(e)));
        bus.addListener(ReligiousIncidentEvent.class, e -> safe(() -> incident(e)));
    }

    // ------------------------------------------------------------------------------------------------ clock

    static void onServerTick(final ServerTickEvent.Post event)
    {
        if (!LedgerConfig.enabled())
        {
            return;
        }
        try
        {
            final LedgerSavedData data = LedgerSavedData.get(event.getServer());
            data.tick(event.getServer().overworld().getDayTime());
            if (event.getServer().getTickCount() % 20 == 0)
            {
                expire(data);
                sendTrackers(event.getServer(), data);
                sendUnread(event.getServer(), data);
            }
            NationsService.current().ifPresent(svc -> {
                final long day = svc.state().day;
                if (day != compressedDay)
                {
                    compressedDay = day;
                    if (data.chronicle().compress(day, LedgerConfig.chronicleDays()) > 0)
                    {
                        data.setDirty();
                    }
                }
            });
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] Realm Ledger tracking tick failed", e);
        }
    }

    /** Expires every player's alerts at the clock's time; true when something went. */
    public static boolean expire(final LedgerSavedData data)
    {
        boolean any = false;
        for (final LedgerMemory m : data.all().values())
        {
            any |= m.alerts().expire(data.ticks()) > 0;
        }
        if (any)
        {
            data.setDirty();
        }
        return any;
    }

    // ------------------------------------------------------------------------------------------------ trackers

    /** Players last sent a non-empty tracker list (they get one empty list after their last pin goes). */
    private static final Set<String> SHOWING = new java.util.HashSet<>();
    /** The unread counts last sent to each player (Phase 5 part 3), so only changes are sent. */
    private static final java.util.Map<String, int[]> UNREAD = new java.util.HashMap<>();

    /**
     * What is new in each chapter for {@code player} since they last left it (D-L41): alerts per chapter, and for the
     * Chronicle the entries since they last looked that they may see (D-L37, D-L39). Never creates a Ledger memory.
     */
    public static int[] unread(final net.minecraft.server.level.ServerPlayer player)
    {
        final LedgerSavedData data = LedgerSavedData.get(player.server);
        final LedgerMemory m = data.all().get(player.getStringUUID());
        if (m == null)
        {
            return new int[Chapter.values().length];
        }
        final int[] out = com.aexm.colonynations.ledger.track.Unread.counts(m.alerts().all(), m.alerts().muted(), m.looked());
        final com.aexm.colonynations.ledger.track.Chronicle chronicle = data.chronicle();
        final java.util.List<com.aexm.colonynations.ledger.track.Chronicle.Entry> all = chronicle.entries();
        final java.util.List<com.aexm.colonynations.ledger.track.Chronicle.Entry> fresh = new java.util.ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && chronicle.seq(i) >= m.chronicleSeen(); i--)
        {
            fresh.add(all.get(i));
        }
        if (!fresh.isEmpty())
        {
            final int seen = NationsService.current()
                .map(svc -> com.aexm.colonynations.ledger.pages.TrackPages.visible(svc.state(), player.getStringUUID(), fresh, null).size()).orElse(0);
            out[Chapter.CHRONICLE.ordinal()] = Math.min(com.aexm.colonynations.ledger.track.Unread.CAP, seen);
        }
        return out;
    }

    /** {@code player} left {@code chapter}: everything raised in it until now counts as seen. */
    public static void looked(final net.minecraft.server.level.ServerPlayer player, final Chapter chapter)
    {
        if (chapter == null || !LedgerConfig.enabled())
        {
            return;
        }
        final LedgerSavedData data = LedgerSavedData.get(player.server);
        data.of(player.getStringUUID()).looked(chapter, data.ticks());
        data.setDirty();
    }

    /** A player logged out: send their counts again when they come back. */
    public static void forget(final String uuid)
    {
        UNREAD.remove(uuid);
    }

    static void sendUnread(final MinecraftServer server, final LedgerSavedData data)
    {
        for (final net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers())
        {
            final int[] counts = unread(p);
            if (!java.util.Arrays.equals(counts, UNREAD.get(p.getStringUUID())))
            {
                UNREAD.put(p.getStringUUID(), counts);
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,
                    new com.aexm.colonynations.ledger.net.LedgerUnreadPayload(java.util.Arrays.stream(counts).boxed().toList()));
            }
        }
    }
    public static final String PIN = "track:pin:";
    public static final String UNPIN = "track:unpin:";

    /** Sends every online player with pins their trackers (once a second, from the tick). */
    static void sendTrackers(final MinecraftServer server, final LedgerSavedData data)
    {
        for (final net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            final LedgerMemory m = data.all().get(uuid);
            final boolean pins = m != null && !m.trackers().pins().isEmpty();
            if (!pins && !SHOWING.contains(uuid))
            {
                continue;
            }
            final List<com.aexm.colonynations.ledger.api.TrackerSnapshot> list = pins ? trackers(p) : List.of();
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new com.aexm.colonynations.ledger.net.LedgerTrackersPayload(list));
            if (list.isEmpty())
            {
                SHOWING.remove(uuid);
            }
            else
            {
                SHOWING.add(uuid);
            }
        }
    }

    /**
     * The player's pinned trackers as the HUD draws them, in pin order. A tracker whose provider says it is over (null)
     * is unpinned; one whose kind is not registered (its module is off) is kept but not shown.
     */
    public static List<com.aexm.colonynations.ledger.api.TrackerSnapshot> trackers(final net.minecraft.server.level.ServerPlayer player)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || !LedgerConfig.enabled())
        {
            return List.of();
        }
        final LedgerSavedData data = LedgerSavedData.get(player.server);
        final String uuid = player.getStringUUID();
        final LedgerMemory m = data.of(uuid);
        final com.aexm.colonynations.ledger.api.LedgerContext ctx = new com.aexm.colonynations.ledger.api.LedgerContext(player, uuid, svc, svc.state(),
            LedgerService.factionOf(svc.state(), uuid), svc.state().day, LinkId.cover(Chapter.TODAY), "");
        final List<com.aexm.colonynations.ledger.api.TrackerSnapshot> out = new ArrayList<>();
        for (final String id : m.trackers().pins())
        {
            final com.aexm.colonynations.ledger.api.LedgerApi.TrackerDef def =
                com.aexm.colonynations.ledger.api.LedgerApi.tracker(com.aexm.colonynations.ledger.track.Trackers.kind(id));
            if (def == null)
            {
                continue;
            }
            com.aexm.colonynations.ledger.api.TrackerSnapshot snap;
            try
            {
                snap = def.provider().build(ctx, com.aexm.colonynations.ledger.track.Trackers.entity(id));
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] Ledger tracker {} ({}) failed", id, def.module(), e);
                continue;
            }
            if (snap == null)
            {
                m.trackers().unpin(id);
                data.setDirty();
            }
            else
            {
                out.add(snap);
            }
        }
        return out;
    }

    /**
     * A page's pin or unpin action ({@code track:pin:<id>}, {@code track:unpin:<id>}); returns the status line key, or
     * null when {@code action} is not one. Only registered kinds can be pinned.
     */
    public static String pinAction(final MinecraftServer server, final String uuid, final String action)
    {
        if (action == null || !(action.startsWith(PIN) || action.startsWith(UNPIN)))
        {
            return null;
        }
        final boolean pin = action.startsWith(PIN);
        final String id = action.substring((pin ? PIN : UNPIN).length());
        final LedgerSavedData data = LedgerSavedData.get(server);
        final com.aexm.colonynations.ledger.track.Trackers t = data.of(uuid).trackers();
        if (!pin)
        {
            if (t.unpin(id))
            {
                data.setDirty();
            }
            return "colonynations.ledger.trackers.unpinned";
        }
        if (!com.aexm.colonynations.ledger.track.Trackers.valid(id) || com.aexm.colonynations.ledger.api.LedgerApi.tracker(com.aexm.colonynations.ledger.track.Trackers.kind(id)) == null)
        {
            return "colonynations.ledger.trackers.cannot";
        }
        if (t.pinned(id))
        {
            return "colonynations.ledger.trackers.pinned";
        }
        if (t.full())
        {
            return "colonynations.ledger.trackers.full";
        }
        t.pin(id);
        data.setDirty();
        return "colonynations.ledger.trackers.pinned";
    }

    /** Forget the per-server state (server stopped). */
    public static void clear()
    {
        SHOWING.clear();
        UNREAD.clear();
        compressedDay = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------------------------------------ API

    /**
     * Raises an alert for one player. Its lifetime is {@code expiresTick - raisedTick} of {@code a} (-1: until
     * dismissed); id and raise time are set here. Returns the stored alert, or null with the Ledger off.
     */
    public static Alert raise(final MinecraftServer server, final String uuid, final Alert a)
    {
        if (server == null || uuid == null || !LedgerConfig.enabled())
        {
            return null;
        }
        final LedgerSavedData data = LedgerSavedData.get(server);
        final Alert stored = data.of(uuid).alerts().add(a, data.ticks());
        data.setDirty();
        if (stored != null && stored.priority() == Alert.Priority.CRITICAL && !data.of(uuid).alerts().isMuted(stored.chapter()))
        {
            toastsWanted++;
            toast(server, uuid, stored);
        }
        return stored;
    }

    /** Sends a Critical alert's toast to the player when online (the client shows it if its option is on). */
    static void toast(final MinecraftServer server, final String uuid, final Alert a)
    {
        try
        {
            final net.minecraft.server.level.ServerPlayer p = server.getPlayerList().getPlayer(java.util.UUID.fromString(uuid));
            if (p != null)
            {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,
                    new com.aexm.colonynations.ledger.net.LedgerToastPayload(com.aexm.colonynations.ledger.pages.TrackPages.text(a.key(), a.args()), a.link()));
            }
        }
        catch (final IllegalArgumentException ignored)
        {
            // not a player UUID (GameTest fake ids): nobody to show it to
        }
    }

    /** Critical alerts that asked for a toast since the server started, online or not (GameTests read it). */
    public static int toastsWanted;

    /** Raises an alert for every player of a player's faction (owner and members); nothing for an AI faction. */
    public static int raiseFaction(final MinecraftServer server, final WorldState state, final String factionId, final Alert a)
    {
        final Nation n = state == null ? null : state.nation(factionId);
        if (n == null || n.isAi())
        {
            return 0;
        }
        int count = 0;
        for (final String uuid : players(n))
        {
            if (raise(server, uuid, a) != null)
            {
                count++;
            }
        }
        return count;
    }

    /** Writes a Chronicle entry. */
    public static void chronicle(final MinecraftServer server, final Chronicle.Entry entry)
    {
        if (server == null || entry == null || !LedgerConfig.enabled())
        {
            return;
        }
        final LedgerSavedData data = LedgerSavedData.get(server);
        data.chronicle().add(entry);
        data.setDirty();
    }

    /** A player's faction's players: the owner and every member. */
    static Set<String> players(final Nation n)
    {
        final Set<String> out = new LinkedHashSet<>();
        if (n.ownerUuid != null && !n.ownerUuid.isEmpty())
        {
            out.add(n.ownerUuid);
        }
        out.addAll(n.members.keySet());
        return out;
    }

    /** An alert template with the usual lifetime of its priority. */
    public static Alert alert(final Alert.Priority p, final Chapter c, final String group, final String key, final List<String> args, final String link, final long day)
    {
        final long life = switch (p)
        {
            case CRITICAL -> CRITICAL_LIFE;
            case DECISION -> DECISION_LIFE;
            case INFO -> INFO_LIFE;
        };
        return new Alert(0, p, c, MODULE, group, key, args, link, 0, life, day);
    }

    // ------------------------------------------------------------------------------------------------ events

    private record Ctx(MinecraftServer server, WorldState state)
    {
        String name(final String factionId)
        {
            final Nation n = state.nation(factionId);
            return n == null ? "?" : n.name;
        }

        String settlement(final String id)
        {
            final Settlement s = state.settlement(id);
            return s == null ? "?" : s.name;
        }

        long day()
        {
            return state.day;
        }

        void chronicle(final Chapter c, final String key, final List<String> args, final List<String> factions, final String link)
        {
            LedgerTracking.chronicle(server, new Chronicle.Entry(state.day, c, key, args, factions, link));
        }

        void alert(final String factionId, final Alert.Priority p, final Chapter c, final String group, final String key, final List<String> args, final String link)
        {
            raiseFaction(server, state, factionId, LedgerTracking.alert(p, c, group, key, args, link, state.day));
        }
    }

    private static void safe(final Runnable r)
    {
        try
        {
            r.run();
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] Realm Ledger could not record an event", e);
        }
    }

    private static Ctx ctx()
    {
        final MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !LedgerConfig.enabled())
        {
            return null;
        }
        return NationsService.current().map(svc -> new Ctx(server, svc.state())).orElse(null);
    }

    private static String cover(final Chapter c)
    {
        return LinkId.cover(c).toString();
    }

    private static String talks(final String factionId)
    {
        try
        {
            return new LinkId(Chapter.DIPLOMACY, "faction", factionId).toString();
        }
        catch (final IllegalArgumentException e)
        {
            return cover(Chapter.DIPLOMACY);
        }
    }

    static void war(final WarDeclaredEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final List<String> args = List.of(c.name(e.attackerId()), c.name(e.defenderId()));
        c.chronicle(Chapter.WAR, "colonynations.ledger.chron.war", args, List.of(e.attackerId(), e.defenderId()), cover(Chapter.WAR));
        c.alert(e.defenderId(), Alert.Priority.CRITICAL, Chapter.WAR, "", "colonynations.ledger.alert.war_on_you", List.of(c.name(e.attackerId())), cover(Chapter.WAR));
        c.alert(e.attackerId(), Alert.Priority.INFO, Chapter.WAR, "", "colonynations.ledger.alert.war_declared", List.of(c.name(e.defenderId())), cover(Chapter.WAR));
    }

    static void peace(final PeaceSignedEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final List<String> args = List.of(c.name(e.attackerId()), c.name(e.defenderId()));
        c.chronicle(Chapter.WAR, "colonynations.ledger.chron.peace", args, List.of(e.attackerId(), e.defenderId()), cover(Chapter.WAR));
        for (final String side : List.of(e.attackerId(), e.defenderId()))
        {
            final String other = side.equals(e.attackerId()) ? e.defenderId() : e.attackerId();
            c.alert(side, Alert.Priority.INFO, Chapter.WAR, "", "colonynations.ledger.alert.peace", List.of(c.name(other)), cover(Chapter.WAR));
        }
    }

    static void treaty(final TreatySignedEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final String type = Alert.KEY + "colonynations.treaty." + e.type();
        c.chronicle(Chapter.DIPLOMACY, "colonynations.ledger.chron.treaty", List.of(c.name(e.nationA()), c.name(e.nationB()), type),
            List.of(e.nationA(), e.nationB()), cover(Chapter.DIPLOMACY));
        c.alert(e.nationA(), Alert.Priority.INFO, Chapter.DIPLOMACY, "treaty", "colonynations.ledger.alert.treaty", List.of(c.name(e.nationB()), type), talks(e.nationB()));
        c.alert(e.nationB(), Alert.Priority.INFO, Chapter.DIPLOMACY, "treaty", "colonynations.ledger.alert.treaty", List.of(c.name(e.nationA()), type), talks(e.nationA()));
    }

    static void broken(final TreatyBrokenEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final String type = Alert.KEY + "colonynations.treaty." + e.type();
        c.chronicle(Chapter.DIPLOMACY, "colonynations.ledger.chron.treaty_broken", List.of(c.name(e.breakerId()), c.name(e.otherId()), type),
            List.of(e.breakerId(), e.otherId()), cover(Chapter.DIPLOMACY));
        c.alert(e.otherId(), Alert.Priority.CRITICAL, Chapter.DIPLOMACY, "", "colonynations.ledger.alert.treaty_broken", List.of(c.name(e.breakerId()), type), talks(e.breakerId()));
    }

    static void met(final FactionMetEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        // Only a player's first contact is worth the Chronicle; "who" is a player's UUID or a faction id.
        Nation who = c.state().nation(e.who());
        if (who == null)
        {
            who = Factions.factionOf(c.state(), e.who());
        }
        if (who == null || who.isAi())
        {
            return;
        }
        c.chronicle(Chapter.DIPLOMACY, "colonynations.ledger.chron.met", List.of(c.name(e.factionId())), List.of(e.factionId(), who.id), talks(e.factionId()));
        c.alert(who.id, Alert.Priority.INFO, Chapter.DIPLOMACY, "met", "colonynations.ledger.alert.met", List.of(c.name(e.factionId())), talks(e.factionId()));
    }

    static void government(final GovernmentChangedEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        c.chronicle(Chapter.GOVERNMENT, "colonynations.ledger.chron.government", List.of(c.name(e.nationId()), Alert.KEY + "colonynations.government." + e.newGovernment()),
            List.of(e.nationId()), cover(Chapter.GOVERNMENT));
    }

    static void leader(final LeaderChangedEvent e)
    {
        final Ctx c = ctx();
        if (c == null || e.newLeader() == null || e.newLeader().isEmpty())
        {
            return;
        }
        c.chronicle(Chapter.GOVERNMENT, "colonynations.ledger.chron.leader", List.of(c.name(e.nationId()), e.newLeader()), List.of(e.nationId()), talks(e.nationId()));
    }

    static void capitalLost(final CapitalLostEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final List<String> factions = new ArrayList<>(List.of(e.factionId()));
        if (e.captorId() != null && !e.captorId().isEmpty())
        {
            factions.add(e.captorId());
        }
        c.chronicle(Chapter.SETTLEMENTS, "colonynations.ledger.chron.capital_lost", List.of(c.name(e.factionId()), c.settlement(e.settlementId())), factions,
            cover(Chapter.SETTLEMENTS));
        c.alert(e.factionId(), Alert.Priority.CRITICAL, Chapter.SETTLEMENTS, "", "colonynations.ledger.alert.capital_lost", List.of(c.settlement(e.settlementId())),
            cover(Chapter.SETTLEMENTS));
    }

    static void founded(final SettlementFoundedEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        c.chronicle(Chapter.SETTLEMENTS, "colonynations.ledger.chron.founded", List.of(c.name(e.nationId()), c.settlement(e.settlementId())), List.of(e.nationId()),
            cover(Chapter.SETTLEMENTS));
    }

    static void outpost(final OutpostCapturedEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final List<String> args = List.of(c.settlement(e.settlementId()), c.name(e.fromFactionId()), c.name(e.toFactionId()));
        c.chronicle(Chapter.SETTLEMENTS, "colonynations.ledger.chron.outpost", args, List.of(e.fromFactionId(), e.toFactionId()), cover(Chapter.SETTLEMENTS));
        c.alert(e.fromFactionId(), Alert.Priority.CRITICAL, Chapter.SETTLEMENTS, "", "colonynations.ledger.alert.outpost_lost",
            List.of(c.settlement(e.settlementId()), c.name(e.toFactionId())), cover(Chapter.SETTLEMENTS));
        c.alert(e.toFactionId(), Alert.Priority.INFO, Chapter.SETTLEMENTS, "", "colonynations.ledger.alert.outpost_won",
            List.of(c.settlement(e.settlementId()), c.name(e.fromFactionId())), cover(Chapter.SETTLEMENTS));
    }

    static void bankrupt(final BankruptcyEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        c.chronicle(Chapter.ECONOMY, "colonynations.ledger.chron.bankrupt", List.of(c.name(e.factionId())), List.of(e.factionId()), cover(Chapter.ECONOMY));
        c.alert(e.factionId(), Alert.Priority.CRITICAL, Chapter.ECONOMY, "", "colonynations.ledger.alert.bankrupt",
            List.of(String.valueOf(Math.round(e.arrears()))), cover(Chapter.ECONOMY));
    }

    static void religion(final StateReligionChangedEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        c.chronicle(Chapter.FAITH, "colonynations.ledger.chron.religion", List.of(c.name(e.factionId()), Alert.KEY + "colonynations.religion." + e.newTradition()),
            List.of(e.factionId()), cover(Chapter.FAITH));
    }

    static void incident(final ReligiousIncidentEvent e)
    {
        final Ctx c = ctx();
        if (c == null)
        {
            return;
        }
        final List<String> factions = new ArrayList<>();
        for (final String f : new String[] {e.factionA(), e.factionB()})
        {
            if (f != null && !f.isEmpty())
            {
                factions.add(f);
            }
        }
        c.chronicle(Chapter.FAITH, "colonynations.ledger.chron.incident", List.of(c.settlement(e.settlementId()), Alert.KEY + "colonynations.religion.incident." + e.kind()),
            factions, cover(Chapter.FAITH));
        for (final String f : factions)
        {
            c.alert(f, Alert.Priority.INFO, Chapter.FAITH, "incident", "colonynations.ledger.alert.incident", List.of(c.settlement(e.settlementId())), cover(Chapter.FAITH));
        }
    }
}
