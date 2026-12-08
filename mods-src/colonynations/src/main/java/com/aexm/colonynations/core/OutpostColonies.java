package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.HutCap;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.aexm.colonynations.war.CaptiveMark;
import com.minecolonies.api.colony.ICitizen;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.buildings.modules.ICommonSettingsModule;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.minecolonies.api.colony.workorders.IServerWorkOrder;
import com.minecolonies.api.colony.workorders.IWorkManager;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Outposts Phase 1b on the server: holds a real outpost colony to its caps (docs/outposts/design.md sections 5.2, 5.3 and
 * 6), through MineColonies' public API only (ground-truth section 2; no Mixin).
 * <ul>
 *   <li>Hut cap (5.2): on every {@code BuildingAddedModEvent} / {@code BuildingRemovedModEvent} of an outpost colony,
 *       at server start and once a minute, the counted huts are counted ({@link Outposts#counts}) and
 *       {@link HutCap#permissions} switches MineColonies' {@code PLACE_HUTS} off for every rank at the cap and back on
 *       below it, so a fourth hut is refused before it is placed.</li>
 *   <li>Safety net (5.3, 5.4): one tick after a hut entered a REAL outpost, a hut over the cap or not on the
 *       government's list is taken down ({@code IBuilding#destroy()}, then the block removed) and a fresh hut item, with
 *       no colony id, goes to the nearest member within {@value #REFUND_RANGE} blocks or drops at the hut. One tick,
 *       because undoing inside the event loses the item (ground-truth section 2).</li>
 *   <li>Population (6): "move in" is switched off after the paste ({@code afterSettle}) and at every count; one tick
 *       after a citizen joins above the cap, the newest is removed and a simulated parent gets the person back.</li>
 *   <li>Status (5.2 step 3): members online get "n of 3" when the count changes and when they enter the outpost.</li>
 * </ul>
 * Config {@code outposts.capEnforcement} off: every {@code PLACE_HUTS} Colony Nations took is given back and nothing else
 * changes (the uninstall path). Huts pasted by Colony Nations itself while the outpost is MATERIALIZING are never undone
 * (the AI plans at most the cap, {@code BuildPlanner}).
 */
public final class OutpostColonies
{
    /** Ticks between counts of every real outpost (design 5.2: "once a minute"). */
    static final int RECOUNT_TICKS = 1200;
    /** Blocks within which the nearest member gets a refunded hut item. */
    static final int REFUND_RANGE = 64;
    /** Ticks between level-cap checks of the work orders of every real outpost (design 5.5; R-O11). */
    static final int LEVEL_TICKS = 200;

    private record PendingHut(ResourceKey<Level> dim, int colonyId, BlockPos pos, long due)
    {
    }

    private record PendingCitizen(ResourceKey<Level> dim, int colonyId, int citizenId, long due)
    {
    }

    private record ColonyKey(ResourceKey<Level> dim, int colonyId)
    {
    }

    private static final List<PendingHut> HUTS = new ArrayList<>();
    private static final List<PendingCitizen> PEOPLE = new ArrayList<>();
    private static final Set<ColonyKey> RECOUNT = new LinkedHashSet<>();
    private static boolean counted;
    /** Counters for the GameTest and the log. */
    private static int undone;
    private static int sentBack;
    private static int ordersRemoved;

    private OutpostColonies()
    {
    }

    /** Server stop ({@code NationsService.clear}). */
    static void clear()
    {
        HUTS.clear();
        SENT.clear();
        PEOPLE.clear();
        RECOUNT.clear();
        counted = false;
        undone = 0;
        sentBack = 0;
        ordersRemoved = 0;
    }

    /** Work orders removed for going past a level cap (GameTest). */
    public static int ordersRemovedCount()
    {
        return ordersRemoved;
    }

    public static int undoneCount()
    {
        return undone;
    }

    public static int sentBackCount()
    {
        return sentBack;
    }

    static boolean enforce()
    {
        return NationsConfig.OUTPOST_CAP_ENFORCEMENT.get();
    }

    /** The outpost settlement whose real colony this is, or null. */
    public static Settlement outpostOf(final WorldState state, final IColony colony)
    {
        if (colony == null)
        {
            return null;
        }
        final String dim = colony.getDimension().location().toString();
        for (final Settlement s : state.settlements.values())
        {
            if (s.colonyId == colony.getID() && dim.equals(s.dimension) && Outposts.isOutpost(s))
            {
                return s;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ events

    static void onBuildingAdded(final IColony colony, final IBuilding building)
    {
        if (colony == null || building == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            if (outpostOf(svc.state(), colony) != null)
            {
                HUTS.add(new PendingHut(colony.getDimension(), colony.getID(), building.getPosition().immutable(), svc.ticks() + 1));
            }
        });
    }

    static void onBuildingRemoved(final IColony colony)
    {
        if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            if (outpostOf(svc.state(), colony) != null)
            {
                RECOUNT.add(new ColonyKey(colony.getDimension(), colony.getID()));
            }
        });
    }

    static void onCitizenAdded(final IColony colony, final ICitizen citizen)
    {
        if (colony == null || citizen == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            if (outpostOf(svc.state(), colony) != null)
            {
                PEOPLE.add(new PendingCitizen(colony.getDimension(), colony.getID(), citizen.getId(), svc.ticks() + 1));
            }
        });
    }

    static void onPlayerEntering(final IColony colony, final Player player)
    {
        if (colony == null || !(player instanceof ServerPlayer sp) || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            final Settlement s = outpostOf(svc.state(), colony);
            if (s != null && s.state == SettlementState.REAL && colony.getPermissions().isColonyMember(sp))
            {
                sp.sendSystemMessage(status(svc.state(), s, colony));
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ tick

    /** Each server tick from {@code NationsService.tick}, after the settings were applied. */
    static void tick(final NationsService svc)
    {
        final long now = svc.ticks();
        if (!counted || now % RECOUNT_TICKS == 0)
        {
            counted = true; // server start, then once a minute
            recountAll(svc);
        }
        if (now % LEVEL_TICKS == 0)
        {
            levelsAll(svc);
            syncBookmarks(svc);
        }
        if (!HUTS.isEmpty())
        {
            final List<PendingHut> due = new ArrayList<>();
            for (final Iterator<PendingHut> it = HUTS.iterator(); it.hasNext(); )
            {
                final PendingHut h = it.next();
                if (h.due() <= now)
                {
                    it.remove();
                    due.add(h);
                }
            }
            // Newest first (design 5.3: "The newest hut is the one undone").
            for (int i = due.size() - 1; i >= 0; i--)
            {
                hut(svc, due.get(i));
            }
        }
        if (!PEOPLE.isEmpty())
        {
            final List<PendingCitizen> due = new ArrayList<>();
            for (final Iterator<PendingCitizen> it = PEOPLE.iterator(); it.hasNext(); )
            {
                final PendingCitizen p = it.next();
                if (p.due() <= now)
                {
                    it.remove();
                    due.add(p);
                }
            }
            // Newest first (design 6 step 4: "the newest citizen is sent to the parent").
            for (int i = due.size() - 1; i >= 0; i--)
            {
                citizen(svc, due.get(i));
            }
        }
        if (!RECOUNT.isEmpty())
        {
            final List<ColonyKey> keys = new ArrayList<>(RECOUNT);
            RECOUNT.clear();
            for (final ColonyKey k : keys)
            {
                final IColony colony = IColonyManager.getInstance().getColonyByDimension(k.colonyId(), k.dim());
                final Settlement s = outpostOf(svc.state(), colony);
                if (s != null)
                {
                    apply(svc, s, colony, true);
                }
            }
        }
    }

    /** Counts every real outpost and sets its permissions (server start and once a minute). */
    public static void recountAll(final NationsService svc)
    {
        for (final Settlement s : List.copyOf(svc.state().settlements.values()))
        {
            if (Outposts.isOutpost(s) && s.state == SettlementState.REAL)
            {
                final IColony colony = RealColonies.colony(s);
                if (colony != null)
                {
                    apply(svc, s, colony, false);
                    staff(svc, s, colony);
                }
            }
        }
    }

    /**
     * Design 6 step 3 (Phase 3c): once a minute, one person from the parent when a counted hut has an empty job
     * ({@link IAssignsJob} modules: {@code getModuleMax()} minus {@code getAssignedCitizen().size()}) that no idle free
     * adult of the outpost can take, below the population cap ({@link Outposts#wantsPerson}). The parent keeps
     * {@code settlers.parentKeeps}. An AI outpost changes the two settlements' numbers and {@code TownKeeper} brings or
     * takes the people; a player's outpost gets one citizen moved from its real parent colony ({@link #moveSettlers}).
     * MineColonies' hiring then gives the newcomer the empty job. Returns true when someone came.
     */
    static boolean staff(final NationsService svc, final Settlement s, final IColony colony)
    {
        final WorldState state = svc.state();
        final OutpostRecord r = Outposts.record(state, s);
        if (!Outposts.settings.enabled() || r == null || r.parent == null)
        {
            return false;
        }
        int empty = 0;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            final Outposts.Hut h = hut(b);
            if (!Outposts.counts(h.type(), h.child()))
            {
                continue;
            }
            for (final IAssignsJob m : b.getModulesByType(IAssignsJob.class))
            {
                empty += Math.max(0, m.getModuleMax() - m.getAssignedCitizen().size());
            }
        }
        int people = 0;
        int idle = 0;
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (CaptiveCitizens.isCaptive(state, c.getUUID().toString()))
            {
                continue;
            }
            people++;
            if (!c.isChild() && c.getJob() == null)
            {
                idle++;
            }
        }
        if (!Outposts.wantsPerson(people, Outposts.populationCap(s), empty, idle))
        {
            return false;
        }
        final Settlement parent = state.settlement(r.parent);
        if (parent == null || parent.state == SettlementState.RUIN)
        {
            return false;
        }
        final String name;
        if (!s.playerOwned)
        {
            // AI: the numbers move; TownKeeper spawns the newcomer here and takes one from a real parent.
            if (!Outposts.parentCanSend(svc.content(), parent.population))
            {
                return false;
            }
            parent.population--;
            s.population = Math.max(s.population, people) + 1;
            name = null;
        }
        else
        {
            final IColony from = parent.state == SettlementState.REAL ? RealColonies.colony(parent) : null;
            if (from == null || from == colony)
            {
                return false;
            }
            int free = 0;
            for (final ICitizenData c : from.getCitizenManager().getCitizens())
            {
                if (!c.isChild() && !CaptiveCitizens.isCaptive(state, c.getUUID().toString()))
                {
                    free++;
                }
            }
            if (!Outposts.parentCanSend(svc.content(), free))
            {
                return false;
            }
            final List<String> moved = moveSettlers(state, from, colony, colony.getCenter(), 1);
            if (moved.isEmpty())
            {
                return false;
            }
            name = moved.get(0);
            s.population = people + 1;
        }
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost {}: one person came from {} for an empty job ({} empty, {} idle, {} people)",
            s.name, parent.name, empty, idle, people);
        tellMembers(colony, name == null ? Component.translatable("colonynations.outpost.staff_came_ai", s.name, parent.name)
            : Component.translatable("colonynations.outpost.staff_came", name, parent.name, s.name));
        return true;
    }

    /** What each online player was last sent; the player object is kept so a player who logs in again is sent the list again. */
    private record Sent(ServerPlayer player, List<String> keys)
    {
    }

    private static final java.util.Map<String, Sent> SENT = new java.util.HashMap<>();

    /**
     * Phase 3c part 2 (design 13): sends each online player whose list changed the real outpost colonies of their own
     * faction ({@link Outposts#colonyKeys}), for the Outpost bookmark on the hub's Town Hall.
     */
    static void syncBookmarks(final NationsService svc)
    {
        final Set<String> online = new java.util.HashSet<>();
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            online.add(uuid);
            if (!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(p.connection,
                com.aexm.colonynations.network.OutpostColoniesPayload.TYPE.id()))
            {
                continue;
            }
            final List<String> keys = Outposts.colonyKeys(svc.state(), uuid);
            if (keys.size() > com.aexm.colonynations.network.OutpostColoniesPayload.MAX)
            {
                keys.subList(com.aexm.colonynations.network.OutpostColoniesPayload.MAX, keys.size()).clear();
            }
            final Sent before = SENT.get(uuid);
            if (before == null || before.player() != p || !keys.equals(before.keys()))
            {
                SENT.put(uuid, new Sent(p, keys));
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new com.aexm.colonynations.network.OutpostColoniesPayload(keys));
            }
        }
        SENT.keySet().retainAll(online);
    }

    /** Every real outpost's work orders against the level caps (every {@value #LEVEL_TICKS} ticks). */
    public static void levelsAll(final NationsService svc)
    {
        if (!enforce())
        {
            return;
        }
        for (final Settlement s : List.copyOf(svc.state().settlements.values()))
        {
            if (Outposts.isOutpost(s) && s.state == SettlementState.REAL)
            {
                final IColony colony = RealColonies.colony(s);
                if (colony != null)
                {
                    levels(svc, s, colony);
                }
            }
        }
    }

    /**
     * Design 5.5 (R-O11): MineColonies has no cancellable event for an upgrade, so a build or upgrade work order whose
     * target level ({@code IWorkOrder#getTargetLevel}) is above the building's outpost cap is removed
     * ({@code IWorkManager#removeWorkOrder}, which also releases a builder that claimed it) and the members are told.
     * Returns how many were removed.
     */
    public static int levels(final NationsService svc, final Settlement s, final IColony colony)
    {
        final Nation nation = svc.state().nation(s.nation);
        final String gov = nation == null ? null : nation.government;
        final IWorkManager work = colony.getWorkManager();
        int removed = 0;
        for (final IServerWorkOrder wo : List.copyOf(work.getWorkOrders().values()))
        {
            if (wo.getWorkOrderType() != WorkOrderType.BUILD && wo.getWorkOrderType() != WorkOrderType.UPGRADE)
            {
                continue;
            }
            final IBuilding b = colony.getServerBuildingManager().getBuilding(wo.getLocation());
            if (b == null)
            {
                continue; // a decoration, not a hut
            }
            final String type = hut(b).type();
            if (!HutCap.levelRefused(svc.content(), gov, type, wo.getTargetLevel(), Outposts.settings))
            {
                continue;
            }
            work.removeWorkOrder(wo);
            removed++;
            ordersRemoved++;
            final Block block = b.getBuildingType() == null ? null : b.getBuildingType().getBuildingBlock();
            tellMembers(colony, Component.translatable("colonynations.outpost.level_refused", s.name,
                block == null ? Component.literal(String.valueOf(type)) : block.getName(),
                String.valueOf(Outposts.levelCap(svc.content(), gov, type, Outposts.settings)), String.valueOf(wo.getTargetLevel())));
            ColonyNations.LOGGER.info("[colonynations] outpost {}: removed the work order for {} level {} (cap {})", s.name, type,
                wo.getTargetLevel(), Outposts.levelCap(svc.content(), gov, type, Outposts.settings));
        }
        return removed;
    }

    /**
     * Design 3.5 step 4: moves up to {@code count} people from the parent's colony to the outpost's, with the
     * citizen-move fallback of ground-truth section 7 (moving a citizen between colonies is {@code UNVERIFIED}): a new
     * citizen in the outpost with the same name, gender, skills, saturation and inventory, spawned at the hub, and the
     * old one removed from the parent (entity discarded, {@code removeCivilian}). Adults who are not captives are
     * chosen, those without a job first, then the newest. Items that do not fit drop at the hub. Returns the names
     * moved.
     */
    public static List<String> moveSettlers(final WorldState state, final IColony from, final IColony to, final BlockPos hub, final int count)
    {
        final List<ICitizenData> pick = new ArrayList<>();
        for (final ICitizenData c : from.getCitizenManager().getCitizens())
        {
            if (!c.isChild() && !CaptiveCitizens.isCaptive(state, c.getUUID().toString()))
            {
                pick.add(c);
            }
        }
        pick.sort(Comparator.comparing((ICitizenData c) -> c.getJob() != null).thenComparing(c -> -c.getId()));
        final List<String> moved = new ArrayList<>();
        for (final ICitizenData old : pick)
        {
            if (moved.size() >= count)
            {
                break;
            }
            moved.add(moveOne(state, old, from, to, hub, null));
        }
        from.markDirty();
        to.markDirty();
        return moved;
    }

    /**
     * Phase 5a part 2 (design 9.3 "its citizens go home"): every citizen of {@code from}, children and captives too, moves
     * to {@code to} (the settlement {@code toId}) with the same fallback as {@link #moveSettlers}; a child stays a child and a
     * captive keeps its mark, now in its new colony. Returns the names moved.
     */
    public static List<String> moveAll(final WorldState state, final IColony from, final IColony to, final BlockPos hub, final String toId)
    {
        final List<ICitizenData> all = new ArrayList<>(from.getCitizenManager().getCitizens());
        all.sort(Comparator.comparingInt(ICitizenData::getId));
        final List<String> moved = new ArrayList<>();
        for (final ICitizenData old : all)
        {
            moved.add(moveOne(state, old, from, to, hub, toId));
        }
        from.markDirty();
        to.markDirty();
        return moved;
    }

    /** One citizen moved (see {@link #moveSettlers}); with {@code toId} its child flag and captive mark go with it. */
    private static String moveOne(final WorldState state, final ICitizenData old, final IColony from, final IColony to, final BlockPos hub,
                                  final String toId)
    {
        final Level level = to.getWorld();
        final ICitizenData fresh = to.getCitizenManager().createAndRegisterCivilianData();
        fresh.setGender(old.isFemale());
        fresh.setName(old.getName());
        fresh.getCitizenSkillHandler().read(old.getCitizenSkillHandler().write());
        fresh.setSaturation(old.getSaturation());
        if (toId != null)
        {
            fresh.setIsChild(old.isChild());
            final CaptiveMark mark = CaptiveCitizens.mark(state, old.getUUID().toString());
            if (mark != null)
            {
                mark.settlement = toId;
                mark.citizen = fresh.getId();
                mark.uuid = fresh.getUUID().toString();
            }
        }
        final IItemHandlerModifiable inv = old.getInventory();
        final List<ItemStack> left = new ArrayList<>();
        for (int i = 0; i < inv.getSlots(); i++)
        {
            final ItemStack st = inv.getStackInSlot(i);
            if (st.isEmpty())
            {
                continue;
            }
            final ItemStack rest = ItemHandlerHelper.insertItemStacked(fresh.getInventory(), st.copy(), false);
            inv.setStackInSlot(i, ItemStack.EMPTY);
            if (!rest.isEmpty())
            {
                left.add(rest);
            }
        }
        old.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
        from.getCitizenManager().removeCivilian(old);
        to.getCitizenManager().spawnOrCreateCivilian(fresh, level, new ArrayList<>(List.of(hub)), true);
        for (final ItemStack st : left)
        {
            level.addFreshEntity(new ItemEntity(level, hub.getX() + 0.5, hub.getY() + 1.0, hub.getZ() + 0.5, st));
        }
        return fresh.getName();
    }

    /** Called by the {@code Materializer} once an AI outpost's paste is done (design 3.6 and 6 step 1). */
    public static void afterSettle(final NationsService svc, final Settlement s, final IColony colony)
    {
        if (colony == null)
        {
            return;
        }
        apply(svc, s, colony, false);
    }

    // ------------------------------------------------------------------------------------------------ the rules

    /** Counted huts of a real colony (design 5.1): level-0 huts included, children, hub and helpers not. */
    public static int countedHuts(final IColony colony)
    {
        final List<Outposts.Hut> huts = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            huts.add(hut(b));
        }
        return Outposts.countedHuts(huts);
    }

    static Outposts.Hut hut(final IBuilding b)
    {
        return new Outposts.Hut(b.getBuildingType() == null ? null : b.getBuildingType().getRegistryName().getPath(), b.hasParent());
    }

    /** Counts the huts, writes the count into the record and sets {@code PLACE_HUTS} and "move in". */
    static void apply(final NationsService svc, final Settlement s, final IColony colony, final boolean announce)
    {
        final OutpostRecord r = Outposts.record(svc.state(), s);
        if (r == null)
        {
            return;
        }
        final int n = countedHuts(colony);
        final boolean changed = r.realHuts != n;
        r.realHuts = n;
        final boolean enforce = enforce();
        final IPermissions p = colony.getPermissions();
        final List<HutCap.RankState> ranks = new ArrayList<>();
        for (final Rank rank : p.getRanks().values())
        {
            ranks.add(new HutCap.RankState(rank.getId(), p.hasPermission(rank, Action.PLACE_HUTS)));
        }
        final Rank officer = p.getRankOfficer();
        final HutCap.Plan plan = HutCap.permissions(enforce, HutCap.full(n, Outposts.settings), ranks, r.placeHutsOff,
            officer == null ? -1 : officer.getId());
        for (final int id : plan.switchOff())
        {
            final Rank rank = p.getRanks().get(id);
            if (rank != null)
            {
                p.setPermission(rank, Action.PLACE_HUTS, false);
            }
        }
        for (final int id : plan.switchOn())
        {
            final Rank rank = p.getRanks().get(id);
            if (rank != null)
            {
                p.setPermission(rank, Action.PLACE_HUTS, true);
            }
        }
        final boolean rememberedChanged = !r.placeHutsOff.equals(plan.remembered());
        r.placeHutsOff = new ArrayList<>(plan.remembered());
        if (enforce)
        {
            moveInOff(colony);
        }
        if (changed || plan.changes() || rememberedChanged)
        {
            svc.markDirty();
        }
        if (plan.changes())
        {
            ColonyNations.LOGGER.info("[colonynations] outpost {}: {} of {} huts, place huts off for ranks {}, on for {}", s.name, n,
                Outposts.settings.buildingCap(), plan.switchOff(), plan.switchOn());
        }
        if (announce && changed && s.state == SettlementState.REAL)
        {
            tellMembers(colony, status(svc.state(), s, colony));
        }
    }

    /** Design 6 step 1: no first citizens, no births (the same setting {@code Removal} switches off). */
    static void moveInOff(final IColony colony)
    {
        final ICommonSettingsModule settings = colony.getSettings();
        final BoolSetting moveIn = settings == null ? null : settings.getSetting(BuildingTownHall.MOVE_IN);
        if (moveIn != null && moveIn.getValue())
        {
            settings.updateSetting(BuildingTownHall.MOVE_IN, new BoolSetting(false, true), null);
            colony.markDirty();
        }
    }

    /**
     * Phase 5a part 3 (design 9.4, D-O99): a chartered outpost's colony leaves the outpost rules. Every {@code PLACE_HUTS}
     * Colony Nations took is given back ({@link HutCap#permissions} with enforcement off, the uninstall path's rule, so
     * the ranks are back to what they were before the cap: MineColonies' defaults unless someone changed them) and the
     * record forgets them; "move in" is switched back on (MineColonies' default, {@code BuildingModules} at tag
     * v1.21.1-1.1.1420 line 525: {@code new BoolSetting(true)}). The hub cap, the list of allowed huts, the level caps of
     * work orders and the population cap already stop applying, because the settlement is no longer an outpost
     * ({@link #outpostOf}, {@link Outposts#outposts}). Returns the number of ranks given {@code PLACE_HUTS} back, or -1
     * when the settlement has no kept record.
     */
    public static int lift(final NationsService svc, final Settlement s, final IColony colony)
    {
        final OutpostRecord r = Outposts.chartered(svc.state(), s);
        if (r == null || colony == null)
        {
            return -1;
        }
        final IPermissions p = colony.getPermissions();
        final List<HutCap.RankState> ranks = new ArrayList<>();
        for (final Rank rank : p.getRanks().values())
        {
            ranks.add(new HutCap.RankState(rank.getId(), p.hasPermission(rank, Action.PLACE_HUTS)));
        }
        final HutCap.Plan plan = HutCap.permissions(false, false, ranks, r.placeHutsOff, -1);
        for (final int id : plan.switchOn())
        {
            final Rank rank = p.getRanks().get(id);
            if (rank != null)
            {
                p.setPermission(rank, Action.PLACE_HUTS, true);
            }
        }
        r.placeHutsOff = new ArrayList<>();
        moveInOn(colony);
        colony.markDirty();
        svc.markDirty();
        return plan.switchOn().size();
    }

    /** "Move in" back on (a chartered outpost, {@link #lift}). */
    static void moveInOn(final IColony colony)
    {
        final ICommonSettingsModule settings = colony.getSettings();
        final BoolSetting moveIn = settings == null ? null : settings.getSetting(BuildingTownHall.MOVE_IN);
        if (moveIn != null && !moveIn.getValue())
        {
            settings.updateSetting(BuildingTownHall.MOVE_IN, new BoolSetting(true, true), null);
            colony.markDirty();
        }
    }

    /** True when "move in" is off in the colony (GameTest). */
    public static boolean moveInIsOff(final IColony colony)
    {
        final ICommonSettingsModule settings = colony.getSettings();
        final BoolSetting moveIn = settings == null ? null : settings.getSetting(BuildingTownHall.MOVE_IN);
        return moveIn != null && !moveIn.getValue();
    }

    private static void hut(final NationsService svc, final PendingHut h)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(h.colonyId(), h.dim());
        final Settlement s = outpostOf(svc.state(), colony);
        if (s == null)
        {
            return;
        }
        final IBuilding b = colony.getServerBuildingManager().getBuilding(h.pos());
        if (b != null && s.state == SettlementState.REAL && enforce() && NationsConfig.OUTPOST_UNDO_EXTRA_HUTS.get())
        {
            final Nation nation = svc.state().nation(s.nation);
            final int n = countedHuts(colony);
            final HutCap.Verdict v = HutCap.verdict(svc.content(), nation == null ? null : nation.government, hut(b), n, Outposts.settings);
            if (v != HutCap.Verdict.KEEP)
            {
                undo(s, colony, b, v, n);
            }
        }
        apply(svc, s, colony, true);
    }

    /** Design 5.3: destroy, remove the block, give back a fresh hut item. */
    private static void undo(final Settlement s, final IColony colony, final IBuilding b, final HutCap.Verdict v, final int n)
    {
        final Block block = b.getBuildingType() == null ? null : b.getBuildingType().getBuildingBlock();
        final BlockPos pos = b.getPosition().immutable();
        final Level level = colony.getWorld();
        b.destroy();
        if (block != null && level.getBlockState(pos).is(block))
        {
            level.removeBlock(pos, false);
        }
        undone++;
        final Component what = block == null ? Component.literal(String.valueOf(hut(b).type())) : block.getName();
        ServerPlayer to = null;
        if (level instanceof ServerLevel sl)
        {
            double best = (double) REFUND_RANGE * REFUND_RANGE;
            for (final ServerPlayer p : sl.players())
            {
                final double d = p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (d <= best && colony.getPermissions().isColonyMember(p))
                {
                    best = d;
                    to = p;
                }
            }
        }
        if (block != null)
        {
            final ItemStack stack = new ItemStack(block);
            if (to != null)
            {
                to.getInventory().add(stack);
                if (!stack.isEmpty())
                {
                    to.drop(stack, false);
                }
                to.inventoryMenu.broadcastChanges();
            }
            else
            {
                level.addFreshEntity(new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack));
            }
        }
        final Component line = v == HutCap.Verdict.NOT_ALLOWED
            ? Component.translatable("colonynations.outpost.undo.not_allowed", s.name, what)
            : Component.translatable("colonynations.outpost.undo.over_cap", s.name, String.valueOf(n - 1),
                String.valueOf(Outposts.settings.buildingCap()), what);
        if (to != null)
        {
            to.sendSystemMessage(line);
        }
        ColonyNations.LOGGER.info("[colonynations] outpost {}: took down {} at {} ({}), item {}", s.name, hut(b).type(), pos.toShortString(),
            v.name().toLowerCase(java.util.Locale.ROOT), to == null ? "dropped" : "given to " + to.getGameProfile().getName());
    }

    private static void citizen(final NationsService svc, final PendingCitizen p)
    {
        if (!enforce())
        {
            return;
        }
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(p.colonyId(), p.dim());
        final Settlement s = outpostOf(svc.state(), colony);
        if (s == null || s.state != SettlementState.REAL)
        {
            return;
        }
        final WorldState state = svc.state();
        final int free = colony.getCitizenManager().getCurrentCitizenCount() - CaptiveCitizens.count(state, s.id);
        if (HutCap.excess(free, Outposts.populationCap(s)) <= 0)
        {
            return;
        }
        final ICitizenData data = colony.getCitizenManager().getCivilian(p.citizenId());
        if (data == null || CaptiveCitizens.isCaptive(state, data.getUUID().toString()))
        {
            return;
        }
        final String name = data.getName();
        data.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
        colony.getCitizenManager().removeCivilian(data);
        sentBack++;
        final OutpostRecord r = Outposts.record(state, s);
        final Settlement parent = r == null || r.parent == null ? null : state.settlement(r.parent);
        // A simulated parent gets the person back; a real parent's people are its real citizens (moving a citizen between
        // colonies is UNVERIFIED, ground-truth section 7), so there the person is only removed.
        if (parent != null && parent.state == SettlementState.ABSTRACT)
        {
            parent.population++;
        }
        svc.markDirty();
        tellMembers(colony, parent == null
            ? Component.translatable("colonynations.outpost.people_left", s.name, String.valueOf(Outposts.populationCap(s)), name)
            : Component.translatable("colonynations.outpost.people_sent", s.name, String.valueOf(Outposts.populationCap(s)), name, parent.name));
        ColonyNations.LOGGER.info("[colonynations] outpost {}: above {} people, {} {}", s.name, Outposts.populationCap(s), name,
            parent == null ? "removed" : "sent to " + parent.name);
    }

    // ------------------------------------------------------------------------------------------------ text

    /** "Name (outpost): n of 3 buildings, p of 8 people." */
    public static Component status(final WorldState state, final Settlement s, final IColony colony)
    {
        final int people = colony.getCitizenManager().getCurrentCitizenCount() - CaptiveCitizens.count(state, s.id);
        return Component.translatable("colonynations.outpost.status", s.name, String.valueOf(countedHuts(colony)),
            String.valueOf(Outposts.settings.buildingCap()), String.valueOf(Math.max(0, people)), String.valueOf(Outposts.populationCap(s)));
    }

    private static void tellMembers(final IColony colony, final Component line)
    {
        if (!(colony.getWorld() instanceof ServerLevel sl))
        {
            return;
        }
        for (final ServerPlayer p : sl.getServer().getPlayerList().getPlayers())
        {
            if (colony.getPermissions().isColonyMember(p))
            {
                p.sendSystemMessage(line);
            }
        }
    }
}
