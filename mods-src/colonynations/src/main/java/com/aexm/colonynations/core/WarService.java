package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BattleResolvedEvent;
import com.aexm.colonynations.api.event.HostilityEvent;
import com.aexm.colonynations.api.event.PeaceSignedEvent;
import com.aexm.colonynations.api.event.WarDeclaredEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.HandOff;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.war.Demand;
import com.aexm.colonynations.war.Sieges;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.WarAddons;
import com.aexm.colonynations.war.Wars;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.managers.interfaces.IRaiderManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesRaider;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Government Phases 4 and 5 in the world (design sections 18 and 19): runs {@link Wars#day} once a day after AI
 * diplomacy, tells every player who knows both sides what happened (chat when online, always their faction's ledger),
 * lets the leaders speak their war, threat, demand and peace lines, and posts the API events. Phase 5: wars that
 * involve a player's faction (config {@code government.war.againstPlayers}, off by default): ultimatums, raids through
 * MineColonies' raid manager (only while its raiders cannot break blocks or doors), caravan interdiction and the
 * War Room actions on the Faction panel. Phase 5 part 2 (design section 20): the enemy's guards defend its towns
 * against the player's faction (MineColonies' Hostile rank) and a member who holds a town's Town Hall area takes it.
 */
public final class WarService
{
    /** How often running war raids are checked (ticks). */
    private static final int RAID_POLL_TICKS = 100;
    /** A raid MineColonies never started counts as over after one Minecraft day (ticks). */
    private static final long RAID_GRACE_TICKS = 24000;
    /** Spawn points tried to find one on the enemy's side of the colony. */
    private static final int SPAWN_TRIES = 5;
    /** How often the capture clocks run (ticks): once a second. */
    private static final int CAPTURE_TICKS = 20;

    private final NationsService service;
    private final DiplomacyService diplomacy;
    private int errors;
    private List<String> addons;
    /** Wars whose MineColonies raid has been seen running (in memory; after a restart the grace time applies). */
    private final Set<String> raidSeen = new HashSet<>();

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

    /** The server config's war settings, with whether a war addon is loaded. */
    public Wars.Settings settings()
    {
        return NationsConfig.warSettings(!addons().isEmpty());
    }

    void onNewDay(final long day)
    {
        if (!DiplomacyService.enabled() || !NationsConfig.government())
        {
            return;
        }
        try
        {
            final Wars.Settings s = settings();
            if (s.againstPlayers())
            {
                syncPlayerColonies();
            }
            for (final Wars.News n : Wars.day(state(), content(), day, s, Rng.forKey(service.server().overworld().getSeed(), day, 0, "colonynations:war"),
                this::allow, this::launchRaid))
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
     * Phase 5: a player's colonies are measured (buildings, citizens, defence from the building profiles) before the
     * day's war, so strength estimates, raids and interdiction use what the colony really has. Read only: the colony is
     * never changed.
     */
    public void syncPlayerColonies()
    {
        for (final Settlement s : state().settlements.values())
        {
            if (!s.playerOwned || s.state != SettlementState.REAL || s.nation == null)
            {
                continue;
            }
            final IColony colony = RealColonies.colony(s);
            if (colony != null)
            {
                HandOff.sync(s, RealColonies.snapshot(state(), colony, s));
                // Outposts Phase 2b part 3: a player's outpost adds its wall's defense rating (design 7.8).
                s.defense = MathUtil.round2(Economy.defense(s, content()) + com.aexm.colonynations.outpost.WallDay.recorded(state(), s));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ raids (19.3)

    /** Whether MineColonies' raiders may break blocks or doors with its current server config. */
    public static boolean raidersMayBreakBlocks()
    {
        final var mc = IMinecoloniesAPI.getInstance().getConfig().getServer();
        return mc.raidersbreakblocks.get() || mc.raidersbreakdoors.get();
    }

    /**
     * Launches a war raid on {@code colonySettlement} through MineColonies' raid manager (design 19.3). Refuses (the raid
     * is then settled abstractly) while MineColonies' raiders may break blocks or doors and {@code raidsMayBreakBlocks}
     * is off, when the colony is not active or already raided, and when MineColonies refuses (raids off, peaceful,
     * colony too small, nobody important near, no spawn point). The raider type follows the AI's culture.
     */
    boolean launchRaid(final War w, final Nation ai, final Nation player, final Settlement colonySettlement)
    {
        try
        {
            if (!NationsConfig.WAR_RAIDS_MAY_BREAK_BLOCKS.get() && raidersMayBreakBlocks())
            {
                return false;
            }
            final IColony colony = RealColonies.colony(colonySettlement);
            if (colony == null || !colony.isActive() || colony.getRaiderManager().isRaided())
            {
                return false;
            }
            final CultureDef c = content().cultures.get(ai.culture);
            final String type = c == null ? null : c.raidType;
            final BlockPos at = spawnToward(colony, state().settlement(ai.capital));
            IRaiderManager.RaidSpawnResult r = colony.getRaiderManager().raiderEvent(new IRaiderManager.RaidSettings(false, type, false, null, at));
            if (r != IRaiderManager.RaidSpawnResult.SUCCESS && at != null)
            {
                r = colony.getRaiderManager().raiderEvent(new IRaiderManager.RaidSettings(false, type, false, null, null));
            }
            if (r != IRaiderManager.RaidSpawnResult.SUCCESS)
            {
                ColonyNations.LOGGER.debug("[colonynations] war raid on {} not started: {}", colonySettlement.name, r);
                return false;
            }
            w.raidTick = colony.getWorld().getGameTime();
            raidSeen.remove(w.id);
            return true;
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] war raid failed", e);
            }
            return false;
        }
    }

    /**
     * "Arriving from the enemy's direction" (spec 01 section 3.4), as far as MineColonies allows: of a few spawn points
     * its raid manager proposes, the one most toward the enemy's capital. Null when none fits (MineColonies then
     * chooses). A best effort, not a guarantee.
     */
    private static BlockPos spawnToward(final IColony colony, final Settlement enemyHome)
    {
        final BlockPos c = colony.getCenter();
        if (enemyHome == null || c == null || !enemyHome.dimension.equals(colony.getWorld().dimension().location().toString()))
        {
            return null;
        }
        final double dx = enemyHome.x - c.getX();
        final double dz = enemyHome.z - c.getZ();
        final double len = Math.hypot(dx, dz);
        if (len < 1)
        {
            return null;
        }
        BlockPos best = null;
        double bestCos = -2;
        for (int i = 0; i < SPAWN_TRIES; i++)
        {
            final BlockPos p = colony.getRaiderManager().calculateSpawnLocation();
            if (p == null || p.equals(c) || !colony.getWorld().getWorldBorder().isWithinBounds(p))
            {
                continue;
            }
            final double px = p.getX() - c.getX();
            final double pz = p.getZ() - c.getZ();
            final double plen = Math.hypot(px, pz);
            final double cos = plen < 1 ? -1 : (px * dx + pz * dz) / (plen * len);
            if (cos > bestCos)
            {
                bestCos = cos;
                best = p;
            }
        }
        return best;
    }

    /**
     * Every second the capture clocks (20.3); every 5 seconds the enemy guards' ranks (20.3) and running war raids (a raid
     * MineColonies finished, or never started, is scored).
     */
    void tick(final long ticks)
    {
        if (!DiplomacyService.enabled() || !NationsConfig.government())
        {
            return;
        }
        try
        {
            if (ticks % CAPTURE_TICKS == 0)
            {
                captureTick();
            }
            if (ticks % RAID_POLL_TICKS == 0)
            {
                syncHostile();
            }
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] war sieges failed", e);
            }
        }
        if (ticks % RAID_POLL_TICKS != 0 || state().wars.isEmpty())
        {
            return;
        }
        for (final War w : List.copyOf(state().wars))
        {
            if (!w.running() || w.raidSettlement == null)
            {
                continue;
            }
            final IColony colony = w.raidDimension == null ? null
                : IColonyManager.getInstance().getColonyByDimension(w.raidColonyId, RealColonies.dimension(w.raidDimension));
            boolean over = colony == null;
            if (colony != null)
            {
                if (colony.getRaiderManager().isRaided())
                {
                    raidSeen.add(w.id);
                }
                else
                {
                    over = raidSeen.contains(w.id) || w.raidTick < 0 || colony.getWorld().getGameTime() - w.raidTick > RAID_GRACE_TICKS;
                }
            }
            if (over)
            {
                endRaid(w);
            }
        }
    }

    /** Scores the raid of {@code w} now (also a GameTest hook). */
    public void endRaid(final War w)
    {
        raidSeen.remove(w.id);
        final Wars.News n = Wars.raidEnded(state(), w, state().day);
        if (n != null)
        {
            announce(n, state().day);
        }
        service.markDirty();
    }

    /** Raiders and citizens who die while a war raid runs on their colony are counted (any cause: an approximation). */
    public static void onDeath(final LivingDeathEvent event)
    {
        final LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || !NationsConfig.loaded() || !NationsConfig.ENABLED.get())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> svc.wars().death(e));
    }

    void death(final LivingEntity e)
    {
        if (state().wars.isEmpty())
        {
            return;
        }
        final int colonyId;
        final boolean raider;
        if (e instanceof AbstractEntityMinecoloniesRaider r)
        {
            final IColony c = r.getColony();
            if (c == null)
            {
                return;
            }
            colonyId = c.getID();
            raider = true;
        }
        else if (e instanceof AbstractEntityCitizen citizen)
        {
            colonyId = citizen.getCitizenColonyHandler().getColonyId();
            raider = false;
        }
        else
        {
            return;
        }
        final String dim = e.level().dimension().location().toString();
        for (final War w : state().wars)
        {
            if (w.running() && w.raidSettlement != null && w.raidColonyId == colonyId && dim.equals(w.raidDimension))
            {
                if (raider)
                {
                    w.raidKilled++;
                }
                else
                {
                    w.raidLost++;
                }
                service.markDirty();
                return;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ captures (20.3)

    /** The faction a player speaks for: the one they are a member of, or one they own without members. */
    static Nation factionOfPlayer(final WorldState state, final String uuid)
    {
        final Nation n = Factions.factionOf(state, uuid);
        if (n != null || uuid == null)
        {
            return n;
        }
        for (final Nation x : state.nations.values())
        {
            if (!x.isAi() && !x.ended() && x.members.isEmpty() && uuid.equals(x.ownerUuid))
            {
                return x;
            }
        }
        return null;
    }

    /** Where a real town's Town Hall stands: its Town Hall building, else the colony centre. */
    static BlockPos hall(final IColony colony)
    {
        if (colony.getServerBuildingManager().hasTownHall() && colony.getServerBuildingManager().getTownHall() != null)
        {
            return colony.getServerBuildingManager().getTownHall().getPosition();
        }
        return colony.getCenter();
    }

    static boolean inArea(final ServerPlayer p, final IColony colony, final BlockPos hall, final int r)
    {
        if (!p.level().dimension().equals(colony.getDimension()))
        {
            return false;
        }
        final BlockPos at = p.blockPosition();
        return Math.abs(at.getX() - hall.getX()) <= r && Math.abs(at.getY() - hall.getY()) <= r && Math.abs(at.getZ() - hall.getZ()) <= r;
    }

    /** Defenders in the Town Hall area: living guard citizens of that colony ({@code IJob#isGuard}, MineColonies API). */
    static int defenders(final IColony colony, final BlockPos hall, final int r)
    {
        final AABB box = new AABB(hall.getX() - r, hall.getY() - r, hall.getZ() - r, hall.getX() + r + 1, hall.getY() + r + 1, hall.getZ() + r + 1);
        return colony.getWorld().getEntitiesOfClass(AbstractEntityCitizen.class, box, c -> c.isAlive()
            && c.getCitizenColonyHandler().getColonyId() == colony.getID() && c.getCitizenData() != null && c.getCitizenData().getJob() != null
            && c.getCitizenData().getJob().isGuard()).size();
    }

    /**
     * Captures under way (design 20.3), by town id. Saved with the world (single-player audit SP-4,
     * {@link com.aexm.colonynations.persist.PendingRecord}): an attempt survives a save and reload.
     */
    private Map<String, com.aexm.colonynations.persist.PendingRecord.Capture> captures()
    {
        return state().pending.captures;
    }

    private void captureTick()
    {
        final Wars.Settings s = settings();
        if (!s.enabled() || !s.againstPlayers())
        {
            captures().clear();
            return;
        }
        if (state().wars.isEmpty() && captures().isEmpty())
        {
            return;
        }
        captureStep(service.server().getPlayerList().getPlayers(), CAPTURE_TICKS / 20.0);
    }

    /**
     * One step of every capture (design 20.3), {@code seconds} after the last one: who of {@code players} stands in an
     * enemy town's Town Hall area starts or keeps a capture; guards of that town in the area stop the clock; nobody of
     * the faction in it ends the attempt; a town held for {@code captureSeconds} is taken. GameTests pass their own players.
     */
    public void captureStep(final Collection<ServerPlayer> players, final double seconds)
    {
        final WorldState state = state();
        final Wars.Settings s = settings();
        final int r = NationsConfig.WAR_CAPTURE_RADIUS.get();
        final double need = NationsConfig.WAR_CAPTURE_SECONDS.get();
        final Map<String, List<ServerPlayer>> inside = new LinkedHashMap<>();
        final Map<String, IColony> colonies = new LinkedHashMap<>();
        // Factions with a player in the world: a capture of a faction with nobody in the world waits (single-player
        // audit SP-4: the game was closed and reopened, the player is still joining), it is not lost.
        final java.util.Set<String> present = new java.util.HashSet<>();
        for (final ServerPlayer pl : players)
        {
            final Nation own = factionOfPlayer(state, pl.getStringUUID());
            if (own != null)
            {
                present.add(own.id);
            }
            if (!pl.isAlive() || pl.isSpectator())
            {
                continue;
            }
            if (own == null || own.isAi())
            {
                continue;
            }
            for (final War w : state.wars)
            {
                final Nation enemy = w.running() && w.involves(own.id) ? state.nation(w.enemyOf(own.id)) : null;
                if (enemy == null || !enemy.isAi())
                {
                    continue;
                }
                for (final Settlement t : Factions.holdings(state, enemy))
                {
                    if (Sieges.capturable(state, own, t, s) != null)
                    {
                        continue;
                    }
                    final IColony colony = colonies.computeIfAbsent(t.id, k -> RealColonies.colony(t));
                    if (colony != null && inArea(pl, colony, hall(colony), r))
                    {
                        inside.computeIfAbsent(t.id, k -> new ArrayList<>()).add(pl);
                        if (!captures().containsKey(t.id))
                        {
                            captures().put(t.id, new com.aexm.colonynations.persist.PendingRecord.Capture(t.id, w.id, own.id));
                            diplomacy.tell(pl.getStringUUID(), Component.translatable("colonynations.war.capture.started", t.name,
                                time(need), String.valueOf(r)).withStyle(ChatFormatting.GOLD));
                        }
                    }
                }
            }
        }
        for (final com.aexm.colonynations.persist.PendingRecord.Capture c : List.copyOf(captures().values()))
        {
            final Settlement t = state.settlement(c.town);
            final Nation own = state.nation(c.faction);
            final Nation ai = t == null ? null : state.nation(t.nation);
            final War w = own == null || ai == null ? null : Wars.war(state, own.id, ai.id);
            if (w == null || !w.id.equals(c.war) || Sieges.capturable(state, own, t, s) != null)
            {
                captures().remove(c.town);
                continue;
            }
            if (!present.contains(own.id))
            {
                continue;
            }
            final List<ServerPlayer> attackers = new ArrayList<>();
            for (final ServerPlayer pl : inside.getOrDefault(c.town, List.of()))
            {
                if (factionOfPlayer(state, pl.getStringUUID()) == own)
                {
                    attackers.add(pl);
                }
            }
            final IColony colony = colonies.computeIfAbsent(t.id, k -> RealColonies.colony(t));
            final int guards = colony == null ? 0 : defenders(colony, hall(colony), r);
            final Sieges.Clock clock = Sieges.step(c.held, attackers.size(), guards, seconds, need);
            c.held = clock.seconds();
            service.markDirty();
            switch (clock.status())
            {
                case FAILED -> {
                    captures().remove(c.town);
                    for (final String uuid : hearers(own))
                    {
                        diplomacy.tell(uuid, Component.translatable("colonynations.war.capture.failed", t.name).withStyle(ChatFormatting.YELLOW));
                    }
                }
                case CAPTURED -> {
                    captures().remove(c.town);
                    final Wars.News news = Sieges.captured(state, w, own, ai, t, state.day);
                    // Outposts Phase 5a part 2 (docs/outposts/design.md 9.1): an outpost changes hands instead of staying occupied.
                    com.aexm.colonynations.outpost.Fates.capturedInWar(state, content(), w, own, ai, t, state.day);
                    // spec 10 Phase 7 part 3 (overhaul design 12.4): the player's faction picks its capture choice in the Ledger.
                    com.aexm.colonynations.overhaul.server.DiplomacyService.playerCaptured(service, w, own, ai, t);
                    announce(news, state.day);
                    service.markDirty();
                }
                case CONTESTED -> {
                    for (final ServerPlayer pl : attackers)
                    {
                        pl.displayClientMessage(Component.translatable("colonynations.war.capture.contested", t.name, String.valueOf(guards),
                            time(c.held), time(need)).withStyle(ChatFormatting.RED), true);
                    }
                }
                case RUNNING -> {
                    for (final ServerPlayer pl : attackers)
                    {
                        pl.displayClientMessage(Component.translatable("colonynations.war.capture.progress", t.name, time(c.held), time(need))
                            .withStyle(ChatFormatting.GOLD), true);
                    }
                }
            }
        }
    }

    /** Seconds held so far of a capture under way at {@code townId}, or -1 (GameTests, the War Room). */
    public double captureHeld(final String townId)
    {
        final com.aexm.colonynations.persist.PendingRecord.Capture c = captures().get(townId);
        return c == null ? -1 : c.held;
    }

    /** The town {@code faction} is taking from {@code enemy} now, or null. */
    String captureOf(final String faction, final String enemy)
    {
        for (final com.aexm.colonynations.persist.PendingRecord.Capture c : captures().values())
        {
            final Settlement t = state().settlement(c.town);
            if (c.faction.equals(faction) && t != null && enemy.equals(t.nation))
            {
                return c.town;
            }
        }
        return null;
    }

    static String time(final double seconds)
    {
        final int t = (int) Math.floor(seconds + 1e-9);
        return String.format(Locale.ROOT, "%d:%02d", t / 60, t % 60);
    }

    private static List<String> hearers(final Nation n)
    {
        final List<String> out = new ArrayList<>(n.members.keySet());
        if (n.ownerUuid != null && !out.contains(n.ownerUuid))
        {
            out.add(n.ownerUuid);
        }
        return out;
    }

    /**
     * Design 20.3: while an AI faction is at war with a player's faction (and {@code hostileGuards} is on), that faction's
     * members get MineColonies' Hostile rank in the AI faction's real towns, so their guards attack them
     * (AbstractEntityAIGuard: a player whose rank is hostile is a target) and the members may fight the guards back
     * (ColonyPermissionEventHandler). Only a Neutral rank is changed; only ranks given here are set back, at peace.
     */
    public void syncHostile()
    {
        final WorldState state = state();
        final Wars.Settings s = settings();
        final boolean on = s.enabled() && s.againstPlayers() && NationsConfig.WAR_HOSTILE_GUARDS.get();
        for (final Nation ai : state.nations.values())
        {
            if (!ai.isAi())
            {
                continue;
            }
            final Set<String> want = new LinkedHashSet<>();
            if (on && !ai.ended())
            {
                for (final War w : state.wars)
                {
                    final Nation other = w.running() && w.involves(ai.id) ? state.nation(w.enemyOf(ai.id)) : null;
                    if (other != null && !other.isAi())
                    {
                        want.addAll(hearers(other));
                    }
                }
            }
            for (final String sid : ai.settlements)
            {
                final Settlement t = state.settlement(sid);
                if (t == null || want.isEmpty() && t.hostileTo.isEmpty())
                {
                    continue;
                }
                final IColony colony = RealColonies.colony(t);
                if (colony == null)
                {
                    continue;
                }
                final IPermissions perms = colony.getPermissions();
                for (final String uuid : want)
                {
                    final UUID id = uuid(uuid);
                    if (t.hostileTo.contains(uuid) || id == null)
                    {
                        continue;
                    }
                    if (perms.getRank(id).getId() == perms.getRankNeutral().getId() && perms.addPlayer(id, diplomacy.playerName(uuid), perms.getRankHostile()))
                    {
                        t.hostileTo.add(uuid);
                        service.markDirty();
                        diplomacy.tell(uuid, Component.translatable("colonynations.war.hostile_town", t.name).withStyle(ChatFormatting.RED));
                    }
                }
                for (final String uuid : List.copyOf(t.hostileTo))
                {
                    if (want.contains(uuid))
                    {
                        continue;
                    }
                    final UUID id = uuid(uuid);
                    if (id != null && perms.getRank(id).getId() == perms.getRankHostile().getId())
                    {
                        perms.removePlayer(id);
                    }
                    t.hostileTo.remove(uuid);
                    service.markDirty();
                }
            }
        }
    }

    private static UUID uuid(final String s)
    {
        try
        {
            return s == null ? null : UUID.fromString(s);
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    // ------------------------------------------------------------------------------------------------ admin + GameTests

    /**
     * Declares a war now, by the same rules an AI faction follows (GameTests and admins). Returns the refusal reason
     * id, or null when the war began.
     */
    public String declare(final Nation attacker, final Nation defender, final String casusBelli, final String goal)
    {
        final long day = state().day;
        final Wars.Declaration d = Wars.declare(state(), content(), attacker, defender, casusBelli, goal, day, settings(), this::allow);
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
        announce(Wars.makePeace(state(), content(), w, Wars.WHITE_PEACE, null, state().day, settings()), state().day);
        service.markDirty();
    }

    /**
     * Ends {@code w} now with {@code term}, won by {@code winner} (null = white peace), as talks would (GameTests and
     * admins; Capitals Phase 2 cession goes through here like any peace).
     */
    public Wars.News peace(final War w, final String term, final Nation winner)
    {
        final Wars.News n = Wars.makePeace(state(), content(), w, term, winner, state().day, settings());
        announce(n, state().day);
        service.markDirty();
        return n;
    }

    /** Runs one engagement of {@code w} now, with the game's raider (GameTests and admins). */
    public Wars.News engage(final War w)
    {
        final Nation a = state().nation(w.attacker);
        final Nation d = state().nation(w.defender);
        if (a == null || d == null || !w.running())
        {
            return null;
        }
        final Wars.News n = Wars.engage(state(), content(), w, a, d, state().day,
            Rng.forKey(service.server().overworld().getSeed(), state().day, w.raids + w.battles, "colonynations:war_engage"), this::launchRaid);
        announce(n, state().day);
        service.markDirty();
        return n;
    }

    // ------------------------------------------------------------------------------------------------ War Room (19.6)

    /** Only a faction's Sovereign declares war and answers for it (spec 01 section 4: war always needs the player). */
    public static boolean maySpeakForWar(final Nation own, final String uuid)
    {
        return own != null && !own.isAi() && uuid != null && (Factions.rankOf(own, uuid) == FactionRank.SOVEREIGN
            || own.members.isEmpty() && uuid.equals(own.ownerUuid));
    }

    /**
     * A War Room action from the Faction panel (prefix {@code war:} removed), checked here on the server: the viewer
     * must be their faction's Sovereign and the action must name the faction whose card they are on.
     * {@code meet:<demand>}, {@code refuse:<demand>}, {@code accept:<war>}, {@code decline:<war>},
     * {@code propose:<war>:<term>:<us|them|none>}, {@code declare:<cb|none>:<goal>}. Returns the status line.
     */
    public Component act(final ServerPlayer player, final String uuid, final Nation own, final Nation other, final String action)
    {
        final Wars.Settings s = settings();
        if (player == null || own == null || other == null || own == other || !maySpeakForWar(own, uuid))
        {
            return Component.translatable("colonynations.war.refused.sovereign");
        }
        if (!s.enabled() || !s.againstPlayers())
        {
            return Component.translatable("colonynations.war.refused." + (s.enabled() ? "players_off" : "disabled"));
        }
        final String[] p = action.split(":");
        final long day = state().day;
        switch (p[0])
        {
            case "meet", "refuse" -> {
                final Demand x = p.length < 2 ? null : Wars.demandById(state(), p[1]);
                if (x == null || !x.to.equals(own.id) || !x.from.equals(other.id))
                {
                    return Component.translatable("colonynations.war.refused.no_demand");
                }
                if ("meet".equals(p[0]))
                {
                    announce(Wars.meetDemand(state(), content(), x, day, s), day);
                }
                else
                {
                    for (final Wars.News n : Wars.refuseDemand(state(), content(), x, day, s, this::allow))
                    {
                        announce(n, day);
                    }
                }
                service.markDirty();
                return Component.translatable("colonynations.war_room.done");
            }
            case "accept", "decline" -> {
                final War w = Wars.war(state(), own.id, other.id);
                if (w == null || p.length < 2 || !w.id.equals(p[1]))
                {
                    return Component.translatable("colonynations.war.refused.no_offer");
                }
                final Wars.News n = "accept".equals(p[0]) ? Wars.acceptOffer(state(), content(), w, own, day, s) : Wars.refuseOffer(w, own, day);
                if (n == null)
                {
                    return Component.translatable("colonynations.war.refused.no_offer");
                }
                announce(n, day);
                service.markDirty();
                return Component.translatable("colonynations.war_room.done");
            }
            case "propose" -> {
                final War w = Wars.war(state(), own.id, other.id);
                if (w == null || p.length < 4 || !w.id.equals(p[1]))
                {
                    return Component.translatable("colonynations.war.refused.invalid");
                }
                final String winner = switch (p[3])
                {
                    case "us" -> own.id;
                    case "them" -> other.id;
                    default -> null;
                };
                final Wars.Proposal r = Wars.propose(state(), content(), w, own, p[2], winner, day, s);
                service.markDirty();
                if (r.peace() != null)
                {
                    announce(r.peace(), day);
                    return Component.translatable("colonynations.war_room.done");
                }
                if (r.pending())
                {
                    announce(new Wars.News(Wars.Kind.OFFERED, w, own.id, other.id, p[2], 0), day);
                    return Component.translatable("colonynations.news.proposal_sent", DiplomacyService.name(other),
                        Component.translatable("colonynations.peace_term." + p[2]));
                }
                if ("refused".equals(r.refused()))
                {
                    final Component said = service.governments().leaderSays(other, "refuse", null, day * 31 + w.id.hashCode());
                    if (said != null)
                    {
                        diplomacy.tell(uuid, said);
                    }
                    return Component.translatable("colonynations.news.proposal_refused", DiplomacyService.name(other),
                        Component.translatable("colonynations.peace_term." + p[2]));
                }
                return Component.translatable("colonynations.war.refused.invalid");
            }
            case "declare" -> {
                if (p.length < 3)
                {
                    return Component.translatable("colonynations.war.refused.invalid");
                }
                final String cb = "none".equals(p[1]) ? null : p[1];
                final Wars.Declaration d = Wars.declare(state(), content(), own, other, cb, p[2], day, s, this::allow);
                if (d.war() == null)
                {
                    return Component.translatable("colonynations.war.refused." + d.refused());
                }
                announce(new Wars.News(Wars.Kind.DECLARED, d.war(), own.id, other.id, (cb == null ? "none" : cb) + "|" + p[2], 0, d.broken()), day);
                service.markDirty();
                return Component.translatable("colonynations.war_room.done");
            }
            default -> {
                return Component.translatable("colonynations.war.refused.invalid");
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ news

    /** Kinds only the two sides hear about (the rest is public knowledge for players who know both sides). */
    private static boolean privateKind(final Wars.Kind k)
    {
        return switch (k)
        {
            case DEMANDED, DEMAND_REFUSED, RAID_STARTED, RAID_ENDED, RAID, INTERCEPTED, OFFERED, OFFER_REFUSED -> true;
            default -> false;
        };
    }

    void announce(final Wars.News n, final long day)
    {
        if (n == null)
        {
            return;
        }
        // Capitals Phase 2 (docs/capitals/design.md 15.3): a ceded settlement and a capital an enemy now holds change
        // factions and capitals at once, not at the next dawn.
        service.factions().post(com.aexm.colonynations.war.Cession.drain());
        // spec 10 Phase 7 part 2b (overhaul design 12.2): a liberated faction restored with its town.
        com.aexm.colonynations.overhaul.server.DiplomacyService.postCaptures(service);
        // Outposts Phase 5a part 2: outposts that changed hands in the war rules (a player's capture, an AI's siege).
        service.factions().post(com.aexm.colonynations.outpost.Fates.drainFactions());
        if (NationsConfig.factions() && switch (n.kind())
        {
            case SIEGE_WON, CAPTURED, LIBERATED, PEACE, ULTIMATUM_ACCEPTED -> true;
            default -> false;
        })
        {
            service.factions().post(Factions.checkCapitals(state(), day));
        }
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
            case BATTLE, SIEGE_WON, SIEGE_LOST, LIBERATED, RAID, RAID_ENDED, OBJECTIVE_TAKEN, OBJECTIVE_HELD, CAPTURED -> NeoForge.EVENT_BUS.post(
                new BattleResolvedEvent(w.id,
                n.kind().name().toLowerCase(Locale.ROOT), n.kind() == Wars.Kind.BATTLE ? null : n.detail().split("\\|")[0], n.delta(), w.score));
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
            case ULTIMATUM_ACCEPTED, DEMAND_MET -> "colonynations.ledger.news.ultimatum_accepted";
            default -> null;
        };
        final ChatFormatting colour = switch (n.kind())
        {
            case PEACE, DEMAND_MET -> ChatFormatting.AQUA;
            case DEMANDED, RAID_STARTED, OFFERED -> ChatFormatting.RED;
            default -> ChatFormatting.GOLD;
        };
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final boolean party = p == a || p == b;
            if (!party && (privateKind(n.kind()) || p.ownerUuid == null || !Diplomacy.knows(a, p.ownerUuid) || !Diplomacy.knows(b, p.ownerUuid)))
            {
                continue;
            }
            if (ledgerKey != null && !party)
            {
                final List<String> args = new ArrayList<>(List.of(Ledger.nation(a.id), Ledger.nation(b.id)));
                if (n.kind() == Wars.Kind.PEACE)
                {
                    args.add(Ledger.key("colonynations.peace_term." + n.detail()));
                }
                state().log(new LedgerEntry(day, p.id, null, ledgerKey, args), DiplomacyService.cap());
            }
            final List<String> hearers = new ArrayList<>();
            if (party)
            {
                hearers.addAll(p.members.keySet());
            }
            if (p.ownerUuid != null && !hearers.contains(p.ownerUuid))
            {
                hearers.add(p.ownerUuid);
            }
            for (final String uuid : hearers)
            {
                diplomacy.tell(uuid, text.copy().withStyle(colour));
                if (said != null)
                {
                    diplomacy.tell(uuid, said);
                }
                if (party && n.kind() == Wars.Kind.RAID && raidersMayBreakBlocks() && !NationsConfig.WAR_RAIDS_MAY_BREAK_BLOCKS.get())
                {
                    diplomacy.tell(uuid, Component.translatable("colonynations.news.raid_abstract", town(n.detail().split("\\|")[0]))
                        .withStyle(ChatFormatting.GRAY));
                }
            }
        }
    }

    /** The AI side of a war with a player's faction (the attacker when both or neither are AI). */
    private Nation aiSide(final Nation a, final Nation b)
    {
        return a.isAi() || !b.isAi() ? a : b;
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
            case DEMANDED -> {
                final Demand x = Wars.demandById(state(), n.detail());
                yield x == null ? null : Component.translatable("colonynations.news.demand", an, bn, Component.translatable("colonynations.peace_term." + x.term),
                    cbName(x.casusBelli), String.valueOf(Math.max(0, x.until - state().day + 1)));
            }
            case DEMAND_MET -> Component.translatable("colonynations.news.demand_met", an, bn, Component.translatable("colonynations.peace_term." + n.detail()));
            case DEMAND_REFUSED -> Component.translatable("colonynations.news.demand_refused", an, bn);
            case RAID -> {
                final String[] parts = n.detail().split("\\|", 2);
                final Nation ai = aiSide(a, b);
                yield Component.translatable("won".equals(parts.length > 1 ? parts[1] : "") ? "colonynations.news.raid_won" : "colonynations.news.raid_lost",
                    DiplomacyService.name(ai), town(parts[0]));
            }
            case RAID_STARTED -> Component.translatable("colonynations.news.raid_started", DiplomacyService.name(aiSide(a, b)), town(n.detail()));
            case RAID_ENDED -> {
                final String[] parts = n.detail().split("\\|");
                yield Component.translatable("colonynations.news.raid_ended", DiplomacyService.name(aiSide(a, b)), town(parts[0]),
                    parts.length > 1 ? parts[1] : "0", parts.length > 2 ? parts[2] : "0");
            }
            case INTERCEPTED -> {
                final com.aexm.colonynations.trade.Caravan c = caravan(n.detail());
                yield Component.translatable("colonynations.news.intercepted", an, bn, c == null ? Component.literal("?") : town(c.town));
            }
            case OFFERED -> Component.translatable("colonynations.news.offered", an, bn, Component.translatable("colonynations.peace_term." + n.detail()));
            case OFFER_REFUSED -> Component.translatable("colonynations.news.offer_refused", an, bn,
                Component.translatable("colonynations.peace_term." + n.detail()));
            case OBJECTIVE_TAKEN, OBJECTIVE_HELD -> {
                final JointProject p = Projects.find(state(), n.detail());
                yield Component.translatable(n.kind() == Wars.Kind.OBJECTIVE_TAKEN ? "colonynations.news.objective_taken" : "colonynations.news.objective_held",
                    an, bn, p == null ? Component.literal("?") : ProjectService.name(p.type), p == null ? Component.literal("?") : town(p.town));
            }
            case CAPTURED -> Component.translatable("colonynations.news.captured", an, bn, town(n.detail()));
            case SURRENDERED -> {
                final String[] parts = n.detail().split("\\|", 2);
                yield Component.translatable("colonynations.overhaul.siege.news.surrendered", an, town(parts[0]), parts.length > 1 ? parts[1] : "0");
            }
        };
    }

    private com.aexm.colonynations.trade.Caravan caravan(final String id)
    {
        for (final com.aexm.colonynations.trade.Caravan c : state().caravans)
        {
            if (c.id.equals(id))
            {
                return c;
            }
        }
        return null;
    }

    /** The ruler's own words: war, threat (an ultimatum to a player), demand, peace lines. */
    private Component says(final Wars.News n, final Nation a, final Nation b, final long day)
    {
        final long salt = day * 31 + (n.war() == null ? n.a().hashCode() : n.war().id.hashCode());
        return switch (n.kind())
        {
            case DECLARED -> a.isAi() ? service.governments().leaderSays(a, "war", null, salt) : null;
            case ULTIMATUM_ACCEPTED -> service.governments().leaderSays(a, "demand", null, salt);
            case DEMANDED -> service.governments().leaderSays(a, "threaten", null, salt);
            case OFFERED -> a.isAi() ? service.governments().leaderSays(a, "peace", null, salt) : null;
            case PEACE -> {
                final Nation winner = n.war() == null || n.war().winner == null ? a : state().nation(n.war().winner);
                final Nation speaker = winner != null && winner.isAi() ? winner : a.isAi() ? a : b.isAi() ? b : null;
                yield speaker == null ? null : service.governments().leaderSays(speaker, "peace", null, salt);
            }
            default -> null;
        };
    }

    static Component cbName(final String cb)
    {
        return cb == null || "none".equals(cb) ? Component.translatable("colonynations.war.no_cb") : Component.translatable("colonynations.casus_belli." + cb);
    }

    Component town(final String id)
    {
        final Settlement s = state().settlement(id);
        return Component.literal(s == null || s.name == null ? String.valueOf(id) : s.name);
    }
}
