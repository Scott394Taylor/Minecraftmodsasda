package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CapitalChangedEvent;
import com.aexm.colonynations.api.event.FactionEndedEvent;
import com.aexm.colonynations.api.event.FactionFoundedEvent;
import com.aexm.colonynations.api.event.FactionMemberEvent;
import com.aexm.colonynations.api.event.FactionMetEvent;
import com.aexm.colonynations.api.event.FactionRoadEvent;
import com.aexm.colonynations.api.event.GoalChangedEvent;
import com.aexm.colonynations.api.event.SettlementCutOffEvent;
import com.aexm.colonynations.api.event.SettlementFactionEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.faction.Network;
import com.aexm.colonynations.faction.Terrain;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.WorldSim;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Factions module 02, Phase 1 (docs/factions/design.md): runs {@link Factions} on the live world, posts the faction
 * events, writes faction members' MineColonies ranks into every faction colony, and answers the player commands
 * {@code /colonynations faction ...}.
 * <ul>
 *   <li>World load: older saves get their defaults, and a player's factions are grouped into one.</li>
 *   <li>Every day: leaves whose cooldown is over are completed, lost capitals pass on, ranks are written.</li>
 *   <li>Every minute: ranks are written (a member may have come online, or a colony loaded).</li>
 * </ul>
 * Ranks: only loaded colonies are touched; each grant is recorded on the settlement, so a rank the owner set by hand is
 * never changed and a grant is taken back only while it is still the rank Colony Nations wrote.
 */
public final class FactionService
{
    static final int RANK_SYNC_TICKS = 1200;

    private final NationsService service;
    private boolean started;

    FactionService(final NationsService service)
    {
        this.service = service;
    }

    private WorldState state()
    {
        return service.state();
    }

    void tick(final long ticks)
    {
        if (!started)
        {
            started = true;
            Diplomacy.onFirstContact = (n, who) -> NeoForge.EVENT_BUS.post(new FactionMetEvent(n.id, who));
            if (NationsConfig.factions())
            {
                Factions.ensureDefaults(state());
                if (NationsConfig.PLAYER_ONE_FACTION.get())
                {
                    post(Factions.groupPlayerFactions(state(), state().day));
                }
                post(Factions.checkCapitals(state(), state().day));
                service.markDirty();
            }
        }
        if (NationsConfig.factions() && ticks % RANK_SYNC_TICKS == 0)
        {
            syncRanks();
        }
    }

    void onNewDay(final long day)
    {
        if (!NationsConfig.goals())
        {
            clearGoals();
        }
        if (!NationsConfig.factions())
        {
            return;
        }
        final WorldState state = state();
        Factions.ensureDefaults(state);
        post(Factions.dailyLeaves(state, day, NationsConfig.LEAVE_COOLDOWN_DAYS.get(), NationsConfig.LEAVE_STABILITY_PENALTY.get()));
        post(Factions.checkCapitals(state, day));
        for (final Nation n : state.nations.values())
        {
            if (!n.ended() && !n.members.isEmpty())
            {
                Factions.refreshLords(state, n);
            }
        }
        runNetwork(day);
        runGoals(day);
        syncRanks();
        service.markDirty();
    }

    // ------------------------------------------------------------------------------------------------ goals (Phase 4)

    /**
     * Biome tags for each kind of ground of the terrain probe ({@link Terrain#GROUND}). Read from the tag constants
     * (vanilla {@code BiomeTags}, NeoForge {@code Tags.Biomes}), so a renamed tag fails the build instead of silently
     * never matching (docs/factions/design.md section 13.2).
     */
    private static final Map<String, Set<String>> GROUND = ground();

    private static Map<String, Set<String>> ground()
    {
        final Map<String, Set<String>> m = new LinkedHashMap<>();
        m.put("ocean", ids(BiomeTags.IS_OCEAN, BiomeTags.IS_DEEP_OCEAN));
        m.put("beach", ids(BiomeTags.IS_BEACH));
        m.put("river", ids(BiomeTags.IS_RIVER));
        final Set<String> mountain = ids(BiomeTags.IS_MOUNTAIN);
        mountain.add("c:is_mountain"); // NeoForge common tag, checked in Government Phase 0 (docs/government/ground-truth.md)
        m.put("mountain", mountain);
        m.put("plains", ids(Tags.Biomes.IS_PLAINS));
        m.put("forest", ids(BiomeTags.IS_FOREST, BiomeTags.IS_TAIGA, BiomeTags.IS_JUNGLE));
        m.put("desert", ids(Tags.Biomes.IS_DESERT, BiomeTags.IS_BADLANDS));
        return m;
    }

    @SafeVarargs
    private static Set<String> ids(final TagKey<Biome>... tags)
    {
        final Set<String> out = new java.util.HashSet<>();
        for (final TagKey<Biome> t : tags)
        {
            out.add(t.location().toString());
        }
        return out;
    }

    /** Terrain of a settlement's region, probed once from the generator's biome source (no chunk is loaded). */
    public List<String> terrainOf(final Settlement s)
    {
        if (s == null)
        {
            return List.of();
        }
        if (s.terrain == null)
        {
            final ServerLevel level = service.server().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dimension)));
            if (level == null)
            {
                return List.of();
            }
            final List<Set<String>> samples = new ArrayList<>();
            for (final int[] p : Terrain.points(s.x, s.z))
            {
                samples.add(com.aexm.colonynations.worldgen.TerrainProbe.biomeTags(level, p[0], s.y, p[1]));
            }
            s.terrain = Terrain.classify(samples, GROUND);
            service.markDirty();
        }
        return s.terrain;
    }

    /**
     * One day of faction goals (spec 02 Phase 4): every AI faction reviews its goals (a new leader, government or
     * capital forces a new choice; otherwise every reviewDays days with hysteresis), and every relation drifts by its
     * goal interactions. Public for the GameTests.
     */
    public void runGoals(final long day)
    {
        if (!NationsConfig.goals())
        {
            return;
        }
        final WorldState state = state();
        final Goals.Settings cfg = NationsConfig.goalSettings();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.isAi() && !n.ended())
            {
                reviewGoals(n, day, false);
            }
        }
        for (final Relation r : List.copyOf(state.relations.values()))
        {
            Goals.drift(state, service.content(), r, day, cfg);
        }
        service.markDirty();
    }

    /**
     * Reviews one AI faction's goals (a due review, or now when {@code now}: as a 30-day review, hysteresis applies),
     * logs and posts a change. Returns the change, or null. Public for the {@code /colonynations goals} command.
     */
    public Goals.Change reviewGoals(final Nation n, final long day, final boolean now)
    {
        if (!NationsConfig.goals() || !n.isAi() || n.ended())
        {
            return null;
        }
        if (now && n.goal != null)
        {
            n.goalDay = -1;
        }
        final Goals.Change c = Goals.review(service.content(), n, day, terrainOf(state().settlement(n.capital)), NationsConfig.goalSettings());
        if (c != null)
        {
            ColonyNations.LOGGER.info("Faction {} chose goals {} then {} ({})", n.name, c.primary(), c.secondary(), c.reason());
            NeoForge.EVENT_BUS.post(new GoalChangedEvent(n.id, c.oldPrimary(), c.oldSecondary(), c.primary(), c.secondary(), c.reason()));
            service.markDirty();
        }
        return c;
    }

    /** Goals switched off: forget every faction's goals and the Opinion they built up, so no goal effect remains. */
    private void clearGoals()
    {
        boolean changed = false;
        for (final Relation r : state().relations.values())
        {
            changed |= r.modifiers.removeIf(m -> Goals.MODIFIER.equals(m.reason));
        }
        for (final Nation n : state().nations.values())
        {
            if (n.goal != null || n.goal2 != null)
            {
                n.goal = null;
                n.goal2 = null;
                n.goalDay = -1;
                n.goalBasis = null;
                changed = true;
            }
        }
        if (changed)
        {
            service.markDirty();
        }
    }

    /**
     * One day of the faction network (spec 02 Phase 3) for every faction that has not ended. Settlements Colony Nations
     * simulates get the effects; MineColonies colonies and awake AI towns are only measured. Public for the GameTests.
     */
    public void runNetwork(final long day)
    {
        final WorldState state = state();
        Network.clearOrphans(state);
        if (!NationsConfig.network())
        {
            return;
        }
        final Network.Settings cfg = NationsConfig.networkSettings();
        final Predicate<Settlement> simulated = s -> WorldSim.simulated(s, service.isAwake(s.id));
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (!n.ended())
            {
                postNetwork(Network.day(state, service.content(), n, cfg, day, simulated));
            }
        }
        service.markDirty();
    }

    /** Cuts the road between two settlements of a faction (commands, events, war addons). Returns false if none. */
    public boolean cutRoad(final String factionId, final String a, final String b)
    {
        final WorldState state = state();
        final Nation n = state.nation(factionId);
        if (n == null || !NationsConfig.network())
        {
            return false;
        }
        final List<Network.Change> out = new ArrayList<>();
        final boolean cut = Network.cutRoad(state, n, a, b, NationsConfig.networkSettings(), state.day, out);
        postNetwork(out);
        return cut;
    }

    /** Posts the NeoForge events of the faction network. */
    public void postNetwork(final List<Network.Change> changes)
    {
        for (final Network.Change c : changes)
        {
            switch (c.type())
            {
                case CUT_OFF -> NeoForge.EVENT_BUS.post(new SettlementCutOffEvent(c.a(), c.faction(), true));
                case RECONNECTED -> NeoForge.EVENT_BUS.post(new SettlementCutOffEvent(c.a(), c.faction(), false));
                case ROAD_STARTED -> NeoForge.EVENT_BUS.post(new FactionRoadEvent(c.faction(), c.a(), c.b(), "started"));
                case ROAD_BUILT -> NeoForge.EVENT_BUS.post(new FactionRoadEvent(c.faction(), c.a(), c.b(), "built"));
                case ROAD_CUT -> NeoForge.EVENT_BUS.post(new FactionRoadEvent(c.faction(), c.a(), c.b(), "cut"));
                case MIGRATED -> ColonyNations.LOGGER.debug("Faction {}: one citizen moved from {} to {}", c.faction(), c.a(), c.b());
            }
        }
        if (!changes.isEmpty())
        {
            service.markDirty();
        }
    }

    /** Posts one NeoForge event per change (spec 02, "Public API: NeoForge events"). */
    public void post(final List<Factions.Change> changes)
    {
        for (final Factions.Change c : changes)
        {
            switch (c.type())
            {
                case FOUNDED -> NeoForge.EVENT_BUS.post(new FactionFoundedEvent(c.faction(), c.who()));
                case ENDED -> NeoForge.EVENT_BUS.post(new FactionEndedEvent(c.faction()));
                case MEMBER_JOINED -> NeoForge.EVENT_BUS.post(new FactionMemberEvent(c.faction(), c.who(), true));
                case MEMBER_LEFT -> NeoForge.EVENT_BUS.post(new FactionMemberEvent(c.faction(), c.who(), false));
                case SETTLEMENT_JOINED -> NeoForge.EVENT_BUS.post(new SettlementFactionEvent(c.other(), c.faction(), true));
                case SETTLEMENT_LEFT -> NeoForge.EVENT_BUS.post(new SettlementFactionEvent(c.other(), c.faction(), false));
                case CAPITAL_CHANGED -> NeoForge.EVENT_BUS.post(new CapitalChangedEvent(c.faction(), c.who(), c.other()));
            }
            // Capitals (spec 08): the record, loss cause, shock, succession and news of a capital change (design 4), after
            // the faction event, so CapitalChangedEvent comes before CapitalLostEvent and CapitalTransferredEvent.
            CapitalService.onChange(service, c);
        }
        if (!changes.isEmpty())
        {
            service.markDirty();
        }
    }

    // ------------------------------------------------------------------------------------------------ colony ranks

    /** Writes and takes back members' colony ranks in every loaded faction colony. Returns ranks changed. */
    public int syncRanks()
    {
        if (!NationsConfig.SYNC_COLONY_RANKS.get())
        {
            return 0;
        }
        int changed = 0;
        final WorldState state = state();
        for (final Nation n : state.nations.values())
        {
            for (final String id : n.settlements)
            {
                final Settlement s = state.settlement(id);
                if (s == null || s.colonyId < 0)
                {
                    continue;
                }
                if (s.grantedRanks.isEmpty() && (n.members.isEmpty() || n.ended()))
                {
                    continue;
                }
                final IColony colony = RealColonies.colony(s);
                if (colony == null)
                {
                    continue;
                }
                try
                {
                    changed += sync(s, n.ended() ? Map.of() : ranked(n), colony);
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations] faction ranks for {} failed: {}", s.name, e.toString());
                }
            }
        }
        if (changed > 0)
        {
            service.markDirty();
        }
        return changed;
    }

    /**
     * Who gets a colony rank in the faction's colonies: every member while {@code factions.multiplayer} is on; otherwise
     * the owner alone (single-player audit SP-1), which still gives the player a rank in faction colonies a Colony Nations
     * FakePlayer owns (outposts, captured towns), and takes back ranks written earlier for anyone else.
     */
    private static Map<String, FactionRank> ranked(final Nation n)
    {
        if (Factions.multiplayer)
        {
            return n.members;
        }
        final FactionRank r = n.ownerUuid == null ? null : n.members.get(n.ownerUuid);
        return r == null ? Map.of() : Map.of(n.ownerUuid, r);
    }

    private int sync(final Settlement s, final Map<String, FactionRank> members, final IColony colony)
    {
        final IPermissions perms = colony.getPermissions();
        final UUID owner = perms.getOwner();
        int changed = 0;
        for (final Map.Entry<String, FactionRank> m : members.entrySet())
        {
            final UUID id = uuid(m.getKey());
            if (id == null || id.equals(owner))
            {
                continue;
            }
            final FactionRank.ColonyRank wantName = m.getValue().colonyRank();
            final Rank want = rank(perms, wantName);
            final String granted = s.grantedRanks.get(m.getKey());
            if (!perms.getPlayers().containsKey(id))
            {
                // MineColonies stores a name with each player; one that never logged in has none known, so the UUID stands in.
                final String name = playerName(id);
                if (perms.addPlayer(id, name == null ? id.toString() : name, want))
                {
                    s.grantedRanks.put(m.getKey(), wantName.name());
                    changed++;
                }
            }
            else if (granted != null && !granted.equals(wantName.name())
                && perms.getRank(id).getId() == rank(perms, FactionRank.ColonyRank.valueOf(granted)).getId())
            {
                // Still the rank we wrote: move it to the new one (a Member became a Lord, or the other way).
                perms.setPlayerRank(id, want, colony.getWorld());
                s.grantedRanks.put(m.getKey(), wantName.name());
                changed++;
            }
        }
        for (final Map.Entry<String, String> g : List.copyOf(s.grantedRanks.entrySet()))
        {
            if (members.containsKey(g.getKey()))
            {
                continue;
            }
            final UUID id = uuid(g.getKey());
            s.grantedRanks.remove(g.getKey());
            if (id != null && !id.equals(owner) && perms.getPlayers().containsKey(id)
                && perms.getRank(id).getId() == rank(perms, FactionRank.ColonyRank.valueOf(g.getValue())).getId())
            {
                perms.removePlayer(id);
                changed++;
            }
        }
        return changed;
    }

    private static Rank rank(final IPermissions perms, final FactionRank.ColonyRank r)
    {
        return r == FactionRank.ColonyRank.OFFICER ? perms.getRankOfficer() : perms.getRankFriend();
    }

    String playerName(final UUID id)
    {
        final ServerPlayer online = service.server().getPlayerList().getPlayer(id);
        if (online != null)
        {
            return online.getGameProfile().getName();
        }
        final var cache = service.server().getProfileCache();
        return cache == null ? null : cache.get(id).map(GameProfile::getName).orElse(null);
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

    // ------------------------------------------------------------------------------------------------ commands

    /** {@code /colonynations faction}: the player's faction, members and holdings. */
    public List<Component> info(final ServerPlayer player)
    {
        final List<Component> out = new ArrayList<>();
        final Nation n = Factions.factionOf(state(), player.getStringUUID());
        if (n == null)
        {
            out.add(Component.translatable("colonynations.faction.none"));
            for (final Nation inv : state().nations.values())
            {
                if (Factions.multiplayer && !inv.ended() && inv.invites.containsKey(player.getStringUUID()))
                {
                    out.add(Component.translatable("colonynations.faction.invited", inv.name, inv.id));
                }
            }
            return out;
        }
        final Settlement cap = state().settlement(n.capital);
        out.add(Component.translatable("colonynations.faction.info", n.name, Component.translatable("colonynations.faction.rank."
            + Factions.rankOf(n, player.getStringUUID()).name().toLowerCase(java.util.Locale.ROOT)), cap == null ? "-" : cap.name,
            Factions.holdings(state(), n).size(), n.members.size()));
        for (final Map.Entry<String, FactionRank> m : n.members.entrySet())
        {
            final UUID id = uuid(m.getKey());
            final String name = id == null ? m.getKey() : playerName(id);
            out.add(Component.translatable("colonynations.faction.member", name == null ? m.getKey() : name,
                Component.translatable("colonynations.faction.rank." + m.getValue().name().toLowerCase(java.util.Locale.ROOT)),
                n.leaving.containsKey(m.getKey()) ? Component.translatable("colonynations.faction.member.leaving") : Component.empty()));
        }
        return out;
    }

    public Component invite(final ServerPlayer inviter, final ServerPlayer invitee)
    {
        if (!NationsConfig.factions())
        {
            return Component.translatable("colonynations.faction.off");
        }
        if (!Factions.multiplayer)
        {
            return Component.translatable("colonynations.faction.multiplayer_only");
        }
        final Nation n = Factions.factionOf(state(), inviter.getStringUUID());
        if (n == null)
        {
            return Component.translatable("colonynations.faction.outcome.not_a_member");
        }
        final Factions.Outcome o = Factions.invite(state(), n, inviter.getStringUUID(), invitee.getStringUUID(), state().day);
        if (o == Factions.Outcome.OK)
        {
            service.markDirty();
            invitee.sendSystemMessage(Component.translatable("colonynations.faction.invitation", inviter.getGameProfile().getName(), n.name, n.id));
            return Component.translatable("colonynations.faction.invite.sent", invitee.getGameProfile().getName(), n.name);
        }
        return outcome(o);
    }

    public Component accept(final ServerPlayer player, final String factionId)
    {
        if (!NationsConfig.factions())
        {
            return Component.translatable("colonynations.faction.off");
        }
        if (!Factions.multiplayer)
        {
            return Component.translatable("colonynations.faction.multiplayer_only");
        }
        final Nation n = state().nation(factionId);
        if (n == null || n.ended())
        {
            return Component.translatable("colonynations.faction.outcome.no_invite");
        }
        final List<Factions.Change> changes = new ArrayList<>();
        final Factions.Outcome o = Factions.accept(state(), n, player.getStringUUID(), state().day, NationsConfig.INVITE_DAYS.get(), changes);
        post(changes);
        if (o == Factions.Outcome.OK)
        {
            syncRanks();
            return Component.translatable("colonynations.faction.joined", n.name);
        }
        return outcome(o);
    }

    public Component leave(final ServerPlayer player)
    {
        if (!NationsConfig.factions())
        {
            return Component.translatable("colonynations.faction.off");
        }
        if (!Factions.multiplayer)
        {
            return Component.translatable("colonynations.faction.multiplayer_only");
        }
        final Factions.Outcome o = Factions.requestLeave(state(), player.getStringUUID(), state().day);
        if (o == Factions.Outcome.OK)
        {
            service.markDirty();
            return Component.translatable("colonynations.faction.leaving", NationsConfig.LEAVE_COOLDOWN_DAYS.get());
        }
        return outcome(o);
    }

    public Component stay(final ServerPlayer player)
    {
        final Factions.Outcome o = Factions.cancelLeave(state(), player.getStringUUID());
        if (o == Factions.Outcome.OK)
        {
            service.markDirty();
            return Component.translatable("colonynations.faction.staying");
        }
        return outcome(o);
    }

    /** Faction ids that invited this player (command suggestions). */
    public List<String> invitesFor(final String uuid)
    {
        final List<String> out = new ArrayList<>();
        for (final Nation n : state().nations.values())
        {
            if (!n.ended() && n.invites.containsKey(uuid))
            {
                out.add(n.id);
            }
        }
        return out;
    }

    private static Component outcome(final Factions.Outcome o)
    {
        return Component.translatable("colonynations.faction.outcome." + o.name().toLowerCase(java.util.Locale.ROOT));
    }
}
