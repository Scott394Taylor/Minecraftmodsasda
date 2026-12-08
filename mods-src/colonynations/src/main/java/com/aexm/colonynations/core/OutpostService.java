package com.aexm.colonynations.core;

import com.aexm.colonynations.api.event.OutpostCutOffEvent;
import com.aexm.colonynations.api.event.OutpostFoundedEvent;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Pressure;
import com.aexm.colonynations.outpost.Supply;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.WorldSim;
import com.aexm.colonynations.war.Wars;
import net.minecraft.network.chat.Component;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.CapitalPath;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.claim.IChunkClaimData;
import com.minecolonies.api.util.constant.ColonyManagerConstants;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.nio.file.Path;
import java.util.List;

/**
 * Outposts (Factions module 05; docs/outposts/design.md) on the server, Phase 1a: keeps {@link Outposts#settings} in step
 * with the config, keeps records in step at dawn, and founds a simulated outpost for an AI faction (admin command) with
 * what it reads from the world: the cost distance over the territory module's sampled terrain (design 3.2), territory
 * owners (spec 03), and MineColonies' claims ({@code IColonyManager#getClaimData}, ground-truth section 1; no chunk is
 * loaded).
 */
public final class OutpostService
{
    private OutpostService()
    {
    }

    /** Phase 3c (design 13): the walled-outpost glyph U+E001 of the font {@code colonynations:icons} (original art, tools/art/outpost.py). */
    public static net.minecraft.network.chat.MutableComponent mark()
    {
        return Component.literal("\uE001").withStyle(st -> st.withFont(CapitalService.ICONS).withColor(net.minecraft.ChatFormatting.WHITE));
    }

    /**
     * Phase 3c (design 13), in the Faction panel's settlements tab: a short row "<mark> Outpost of <parent>" after an
     * outpost's own row (a short row of its own, so the glyph survives {@code WindowNations.fit}, as the capital's crown).
     */
    public static void settlementRows(final NationsService svc, final List<com.aexm.colonynations.network.NationsViewPayload.Row> rows,
                                      final Settlement s)
    {
        if (!Outposts.settings.enabled() || !Outposts.isOutpost(s))
        {
            return;
        }
        final OutpostRecord r = Outposts.record(svc.state(), s);
        final Settlement parent = r == null || r.parent == null ? null : svc.state().settlement(r.parent);
        rows.add(com.aexm.colonynations.network.NationsViewPayload.Row.line(Component.translatable("colonynations.outpost.panel.mark", mark(),
            parent == null ? "?" : parent.name)));
    }

    /** Each tick: the config's settings for the pure rules (Economy, BuildPlanner, the checks). */
    /** The content the form predicate was made from (Phase 5b). */
    private static com.aexm.colonynations.data.Content formsFor;

    static void applySettings(final NationsService svc)
    {
        Outposts.settings = NationsConfig.outpostSettings();
        // Phase 5a (design 9, 10.4): capture and charter settings, the cession rule and listener, fate events.
        // Part 2: this server hands real outpost colonies over (OutpostFates), so real colonies may change hands.
        com.aexm.colonynations.outpost.Fates.settings = NationsConfig.fateSettings().withRealColonies(true);
        com.aexm.colonynations.war.Cession.outpostRule = Outposts.settings.enabled() ? com.aexm.colonynations.outpost.Fates.RULE
            : com.aexm.colonynations.war.Cession.NO_OUTPOSTS;
        if (fateListenerFor != svc)
        {
            clear();
            fateListener = com.aexm.colonynations.outpost.Fates.listener(svc::content);
            com.aexm.colonynations.war.Cession.LISTENERS.add(fateListener);
            fateListenerFor = svc;
        }
        // Phase 5b (design 9.1, 12.1): a captor whose government form does not allow outposts only occupies.
        if (formsFor != svc.content())
        {
            formsFor = svc.content();
            com.aexm.colonynations.outpost.Fates.formAllows = com.aexm.colonynations.outpost.Fates.formAllows(formsFor);
        }
        postFates(svc);
        // Phase 3b (design 10.2): territory owners for the outposts' pressure, while the territory module runs.
        final boolean territory = NationsConfig.territory();
        if (territory != (Pressure.owners != null) || territory && ownersFor != svc)
        {
            ownersFor = territory ? svc : null;
            Pressure.owners = territory ? (dim, x, z) -> {
                final TerritoryService.Dim d = svc.territory().dim(dim);
                return d == null || d.engine == null ? null : d.engine.map.ownerAt(x, z);
            } : null;
        }
    }

    private static NationsService ownersFor;
    private static NationsService fateListenerFor;
    private static com.aexm.colonynations.war.Cession.Listener fateListener;

    /** Server stop: the cession listener goes; {@code Cession.reset()} puts the rule back. */
    static void clear()
    {
        if (fateListener != null)
        {
            com.aexm.colonynations.war.Cession.LISTENERS.remove(fateListener);
        }
        fateListener = null;
        fateListenerFor = null;
        com.aexm.colonynations.outpost.Fates.drain();
        com.aexm.colonynations.outpost.Fates.drainFactions();
        com.aexm.colonynations.outpost.Fates.settings = com.aexm.colonynations.outpost.Fates.Settings.defaults();
        com.aexm.colonynations.outpost.Fates.formAllows = n -> true;
        formsFor = null;
    }

    /** Posts the fate changes (capture, cession, surrender, abandonment, charter) since the last tick: events, log, members told. */
    static void postFates(final NationsService svc)
    {
        final List<Factions.Change> factionChanges = com.aexm.colonynations.outpost.Fates.drainFactions();
        if (!factionChanges.isEmpty())
        {
            svc.factions().post(factionChanges);
        }
        for (final com.aexm.colonynations.outpost.Fates.Change c : com.aexm.colonynations.outpost.Fates.drain())
        {
            // Part 2 (design 9.1, 9.3): the colony side first (owner and ranks, or citizens home and ruins/removal).
            OutpostFates.apply(svc, c);
            final Settlement s = svc.state().settlement(c.settlement());
            final String name = s == null ? c.settlement() : s.name;
            switch (c.kind())
            {
                case "abandoned" -> NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.OutpostAbandonedEvent(c.settlement(), c.from(), c.reason()));
                case "chartered" -> NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.OutpostCharteredEvent(c.settlement(), c.from(), c.paid()));
                default -> NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.OutpostCapturedEvent(c.settlement(), c.from(), c.to(), c.kind()));
            }
            ColonyNations.LOGGER.info("[colonynations] outpost {}: {} (from {}, to {}{}{})", name, c.kind(), c.from(), c.to(),
                c.reason() == null ? "" : ", " + c.reason(), c.paid() > 0 ? ", paid " + c.paid() : "");
            for (final String id : new String[] {c.from(), c.to()})
            {
                final Nation n = id == null ? null : svc.state().nation(id);
                if (n != null)
                {
                    tellMembers(svc, n, Component.translatable("colonynations.outpost.fate." + c.kind(), name));
                }
            }
            svc.markDirty();
        }
    }

    /**
     * Phase 5a (design 9.2, 9.3, 11.4), each dawn after supply: an AI outpost unpaid for 30 days is abandoned; a garrison
     * below morale 20 for 3 days (AI, or a player's with {@code playerSurrender}) surrenders to a faction at war with its
     * owner whose territory lies within 16 chunks, else abandons the outpost; AI factions on their council day charter an
     * outpost whose conditions hold. Part 2: also outposts with a real colony (not while it is being pasted); the colony
     * is handed over or emptied when the changes are posted.
     */
    static void fateDay(final NationsService svc)
    {
        final WorldState state = svc.state();
        final OutpostRulesDef rules = svc.content().outpostRules();
        final long day = state.day;
        boolean ruined = false;
        for (final Settlement s : new java.util.ArrayList<>(state.settlements.values()))
        {
            if (!Outposts.isOutpost(s) || s.state == SettlementState.RUIN || s.state == SettlementState.MATERIALIZING)
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(state, s);
            final Nation n = state.nation(s.nation);
            // unpaid: AI factions only; givesUp: a player's faction only with playerSurrender (Fates).
            if (r == null || n == null || n.ended())
            {
                continue;
            }
            if (com.aexm.colonynations.outpost.Fates.unpaid(rules, n, r))
            {
                ruined |= com.aexm.colonynations.outpost.Fates.abandon(state, s, "unpaid", day);
            }
            else if (com.aexm.colonynations.outpost.Fates.givesUp(rules, n, r))
            {
                final Nation captor = com.aexm.colonynations.outpost.Fates.surrenderTo(state, s, n, nearChunks(svc, s, rules.fate.surrenderChunks));
                if (captor != null && Factions.holdings(state, n).size() > 1)
                {
                    final List<Factions.Change> changes = new java.util.ArrayList<>();
                    com.aexm.colonynations.outpost.Fates.surrender(state, svc.content(), s, n, captor, day, changes);
                    svc.factions().post(changes);
                }
                else
                {
                    ruined |= com.aexm.colonynations.outpost.Fates.abandon(state, s, "surrendered", day);
                }
            }
        }
        if (ruined)
        {
            // An outpost that was its faction's capital (D-O19) passes the capital on (spec 08 section 1.3).
            svc.factions().post(Factions.checkCapitals(state, day));
        }
        for (final Nation n : new java.util.ArrayList<>(state.nations.values()))
        {
            if (n.isAi() && !n.ended() && com.aexm.colonynations.government.Ministries.councilDay(n, day))
            {
                com.aexm.colonynations.outpost.Fates.aiCharter(state, rules, n, day);
            }
        }
        postFates(svc);
    }

    /**
     * Design 9.2: factions owning territory within {@code radius} chunks of the outpost (Euclidean circle), with their chunk
     * counts; without the territory module, factions with a standing settlement that close (1 each).
     */
    static java.util.Map<String, Integer> nearChunks(final NationsService svc, final Settlement s, final int radius)
    {
        final java.util.Map<String, Integer> out = new java.util.TreeMap<>();
        final TerritoryService.Dim d = NationsConfig.territory() ? svc.territory().dim(s.dimension) : null;
        final TerritoryEngine e = d == null ? null : d.engine;
        final int cx = s.x >> 4;
        final int cz = s.z >> 4;
        if (e != null)
        {
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    if (dx * dx + dz * dz > radius * radius)
                    {
                        continue;
                    }
                    final String owner = e.map.ownerAt(cx + dx, cz + dz);
                    if (owner != null && !owner.equals(s.nation))
                    {
                        out.merge(owner, 1, Integer::sum);
                    }
                }
            }
            return out;
        }
        for (final Settlement o : svc.state().settlements.values())
        {
            if (o.nation != null && !o.nation.equals(s.nation) && o.state != SettlementState.RUIN && s.dimension.equals(o.dimension)
                && Outposts.chunkDistance(s.x, s.z, o.x, o.z) <= radius)
            {
                out.merge(o.nation, 1, Integer::sum);
            }
        }
        return out;
    }

    /**
     * GameTest hook (Phase 3): outposts treated as cut off whatever the network and the road say. Null in play.
     */
    public static volatile java.util.Set<String> testCutOff;

    /** Each dawn: kind, role, record and parent in step (design 2.3), then supply and isolation (design 8). */
    static void onNewDay(final NationsService svc)
    {
        if (Outposts.refresh(svc.state()) > 0)
        {
            svc.markDirty();
        }
        if (Outposts.settings.enabled() && Outposts.settings.supply())
        {
            supplyDay(svc);
        }
        if (Outposts.settings.enabled())
        {
            fateDay(svc);
        }
        // Phase 4 (design 11): AI factions whose council sits today look for a site.
        OutpostSites.onNewDay(svc);
    }

    /**
     * Design 8.1 and 8.2 for every standing outpost, loaded or not, after the faction network set {@code cutOff} and
     * {@code connectivity}. Posts {@link OutpostCutOffEvent} and tells a player faction's online members when the state
     * flips.
     */
    static void supplyDay(final NationsService svc)
    {
        final WorldState state = svc.state();
        final OutpostRulesDef.Supply rules = svc.content().outpostRules().supply;
        final java.util.Set<String> forced = testCutOff;
        boolean any = false;
        for (final Settlement s : new java.util.ArrayList<>(state.settlements.values()))
        {
            if (!Outposts.isOutpost(s) || s.state == SettlementState.RUIN)
            {
                continue;
            }
            final OutpostRecord r = Outposts.record(state, s);
            final Nation n = state.nations.get(s.nation);
            if (r == null || n == null || n.ended())
            {
                continue;
            }
            final Settlement parent = r.parent == null ? null : state.settlements.get(r.parent);
            final int enemy = enemyChunks(svc, s, parent);
            final boolean cut = Supply.cutOff(rules, s.cutOff || (forced != null && forced.contains(s.id)), enemy);
            final boolean parentSimulated = parent != null && WorldSim.simulated(parent, svc.isAwake(parent.id));
            final Supply.Day d = Supply.day(rules, s, r, parent, parentSimulated, cut, s.connectivity,
                svc.content().outpostForm(n.government).sendCap(rules));
            if (n.isAi())
            {
                // Design 3.4: an AI outpost's upkeep through the logged treasury (arrears count toward bankruptcy).
                final double due = svc.content().outpostRules().cost.upkeep;
                Supply.upkeep(rules, r, due, due > 0 ? Treasury.upkeep(state, n, due, state.day, Category.OUTPOST) : 0);
            }
            any = true;
            if (d.changed())
            {
                NeoForge.EVENT_BUS.post(new OutpostCutOffEvent(s.id, n.id, cut, enemy));
                ColonyNations.LOGGER.info("[colonynations] outpost {}: {} (enemy chunks on the road {}, stores {} days)",
                    s.name, cut ? "cut off" : "reconnected", enemy, r.supplyDays);
                tellMembers(svc, n, Component.translatable(cut ? "colonynations.outpost.supply.cut_off" : "colonynations.outpost.supply.reconnected",
                    s.name, String.valueOf(r.supplyDays)));
            }
            else if (r.lowMoraleDays == 1)
            {
                tellMembers(svc, n, Component.translatable("colonynations.outpost.supply.low_morale", s.name, String.valueOf(r.morale)));
            }
        }
        if (any)
        {
            svc.markDirty();
        }
    }

    /** Design 8.1 rule 2: chunks on the straight line to the parent held by a faction at war with the owner. */
    static int enemyChunks(final NationsService svc, final Settlement s, final Settlement parent)
    {
        if (parent == null || !NationsConfig.territory() || !Wars.atWar(svc.state(), s.nation))
        {
            return 0;
        }
        final TerritoryService.Dim d = svc.territory().dim(s.dimension);
        final TerritoryEngine e = d == null ? null : d.engine;
        if (e == null || !s.dimension.equals(parent.dimension))
        {
            return 0;
        }
        return Supply.enemyChunks(s, parent, (x, z) -> e.map.ownerAt(x, z), owner -> !owner.equals(s.nation) && Wars.atWar(svc.state(), s.nation, owner));
    }

    private static void tellMembers(final NationsService svc, final Nation n, final Component line)
    {
        if (n.kind != NationKind.PLAYER || svc.server() == null)
        {
            return;
        }
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String id = p.getUUID().toString();
            if (id.equals(n.ownerUuid) || n.members.containsKey(id))
            {
                p.sendSystemMessage(line);
            }
        }
    }

    /** What the checks read from the world for one faction. */
    static Outposts.World world(final NationsService svc, final Nation n, final String dimension)
    {
        final TerritoryService.Dim d = NationsConfig.territory() ? svc.territory().dim(dimension) : null;
        final TerritoryEngine e = d == null ? null : d.engine;
        final int claimRadius = IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get();
        return new Outposts.World()
        {
            @Override
            public double costDistance(final Settlement from, final int chunkX, final int chunkZ)
            {
                if (e == null)
                {
                    return CapitalPath.INFINITY;
                }
                return Outposts.pathCost(from.x >> 4, from.z >> 4, chunkX, chunkZ, (x, z) -> e.cost(x, z, n.id), minCost());
            }

            @Override
            public double minCost()
            {
                return e == null ? 1.0 : e.rules().minCost();
            }

            @Override
            public String owner(final String dim, final int chunkX, final int chunkZ)
            {
                return e == null ? null : e.map.ownerAt(chunkX, chunkZ);
            }

            @Override
            public boolean contested(final String dim, final int chunkX, final int chunkZ)
            {
                return e != null && e.map.contested(chunkX, chunkZ);
            }

            @Override
            public boolean claimed(final String dim, final int chunkX, final int chunkZ)
            {
                return OutpostService.claimed(dim, chunkX, chunkZ);
            }

            @Override
            public int claimRadius()
            {
                return claimRadius;
            }

            @Override
            public int realPeople(final Settlement s)
            {
                final IColony colony = RealColonies.colony(s);
                return colony == null ? -1 : Math.max(0, colony.getCitizenManager().getCurrentCitizenCount() - CaptiveCitizens.count(svc.state(), s.id));
            }
        };
    }

    /** True when MineColonies records an owning colony for the chunk (in-memory claim data, no chunk is loaded). */
    static boolean claimed(final String dim, final int chunkX, final int chunkZ)
    {
        final IChunkClaimData c = IColonyManager.getInstance().getClaimData(RealColonies.dimension(dim), new ChunkPos(chunkX, chunkZ));
        return c != null && c.getOwningColony() != ColonyManagerConstants.NO_COLONY_ID;
    }

    /**
     * Phase 1b: MineColonies' claims only (design 3.1 rule 6), for the {@code Materializer} when it picks an AI outpost's
     * real centre: {@link Outposts#claimFree} over this replaces the 500-block {@code minColonyDistance} check there.
     */
    public static Outposts.World claims()
    {
        final int claimRadius = IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get();
        return new Outposts.World()
        {
            @Override
            public boolean claimed(final String dim, final int chunkX, final int chunkZ)
            {
                return OutpostService.claimed(dim, chunkX, chunkZ);
            }

            @Override
            public int claimRadius()
            {
                return claimRadius;
            }
        };
    }

    /** Result of {@link #found}: the checks and the outpost (null when refused). */
    public record Founded(Outposts.Check check, Settlement outpost)
    {
    }

    /** Checks the site and, when allowed, founds the outpost and posts {@link OutpostFoundedEvent}. */
    public static Founded found(final NationsService svc, final Nation n, final Outposts.Site site, final String purpose)
    {
        applySettings(svc);
        final long day = svc.state().day;
        final Outposts.Check c = Outposts.check(svc.state(), svc.content(), n, site, Outposts.settings, world(svc, n, site.dimension()), day);
        final Settlement s = c.ok() ? Outposts.found(svc.state(), svc.content(), n, c, site, purpose, day) : null;
        if (s != null)
        {
            svc.markDirty();
            NeoForge.EVENT_BUS.post(new OutpostFoundedEvent(s.id, n.id, c.parent().id));
        }
        return new Founded(c, s);
    }

    // ------------------------------------------------------------------------------------------------ the charter

    /** True while {@link #foundForPlayer} creates a colony, so MineColonies' "colony created" event does not record it again. */
    private static boolean creating;

    public static boolean isCreating()
    {
        return creating;
    }

    /**
     * Result of {@link #foundForPlayer}: the checks, the outpost (null when refused or when only checked), the hub's
     * position (null when there is no room in front of the player), the names of the settlers moved, and a problem's
     * lang key when the checks passed but the founding could not be done (null otherwise).
     */
    public record Charter(Outposts.Check check, Settlement outpost, BlockPos hub, List<String> settlers, String problem)
    {
    }

    /**
     * Design 3.5, the player's charter (Phase 1b part 2). Checks every requirement of 3.1 at the hub's spot in front of
     * the player (with {@code act} false only that), then: creates the record first ({@link Outposts#foundReal}), the
     * colony with the faction's FakePlayer as owner (taken off the subscribers, as the {@code Materializer} does), takes
     * the emerald items and the Town Hall hut item, places the Town Hall at level 0 as MineColonies' build tool does
     * ({@code AbstractBlockHut#onBlockPlacedByBuildTool} with the parent's style pack and its {@code townhall1}
     * blueprint, path (a) of design 3.5 step 3), grants the faction's ranks (the founder Officer at least), switches
     * "move in" off and counts the huts ({@link OutpostColonies#afterSettle}), moves the settlers from the parent and
     * posts {@link OutpostFoundedEvent}. The player's builder builds the Town Hall's level 1.
     */
    public static Charter foundForPlayer(final NationsService svc, final ServerPlayer player, final Nation n, final boolean act)
    {
        applySettings(svc);
        final ServerLevel level = player.serverLevel();
        final String dim = level.dimension().location().toString();
        final long day = svc.state().day;
        final BlockPos hub = hubSpot(level, player);
        final BlockPos at = hub == null ? player.blockPosition() : hub;
        final Outposts.Site site = new Outposts.Site(dim, at.getX(), at.getY(), at.getZ());
        final Outposts.Charter charter = new Outposts.Charter(player.getUUID().toString(), player.getInventory().countItem(Items.EMERALD),
            player.getInventory().countItem(ModBlocks.blockHutTownHall.asItem()) > 0);
        final Outposts.Check c = Outposts.check(svc.state(), svc.content(), n, site, Outposts.settings, world(svc, n, dim), day, charter);
        if (!c.ok())
        {
            return new Charter(c, null, hub, List.of(), null);
        }
        if (hub == null)
        {
            return new Charter(c, null, null, List.of(), "colonynations.outpost.charter.no_space");
        }
        final IColony from = RealColonies.colony(c.parent());
        if (from == null)
        {
            return new Charter(c, null, hub, List.of(), "colonynations.outpost.charter.no_parent_colony");
        }
        if (!act)
        {
            return new Charter(c, null, hub, List.of(), null);
        }
        // Read from the style pack's files only when founding, not for every look at the page.
        final String pack = from.getStructurePack();
        final Path found = pack == null || !StructurePacks.hasPack(pack) ? null : StructurePacks.findBlueprint(pack, Outposts.HUB + "1");
        if (found == null)
        {
            return new Charter(c, null, hub, List.of(), "colonynations.outpost.charter.no_blueprint");
        }
        final String blueprintPath = StructurePacks.getStructurePack(pack).getSubPath(found);

        final Settlement s = Outposts.foundReal(svc.state(), svc.content(), n, c, site, charter, day);
        final FakePlayer owner = FakeOwners.get(level, n);
        IColony colony = null;
        creating = true;
        try
        {
            colony = IColonyManager.getInstance().createColony(level, hub, owner, s.name, pack);
        }
        catch (final RuntimeException ex)
        {
            ColonyNations.LOGGER.error("[colonynations] outpost charter: createColony failed", ex);
        }
        finally
        {
            creating = false;
        }
        if (colony == null)
        {
            Outposts.unfound(svc.state(), n, s);
            return new Charter(c, null, hub, List.of(), "colonynations.outpost.charter.no_colony");
        }
        colony.getPackageManager().removeImportantColonyPlayer(owner);
        colony.getPackageManager().removeCloseSubscriber(owner);
        s.colonyId = colony.getID();
        s.name = colony.getName();
        svc.markDirty();

        // The cost: emerald items and the Town Hall hut item (design 3.4, D-O25).
        final int paid = Outposts.emeraldItems(c.cost());
        player.getInventory().clearOrCountMatchingItems(st -> st.is(Items.EMERALD), paid, player.inventoryMenu.getCraftSlots());
        player.getInventory().clearOrCountMatchingItems(st -> st.is(ModBlocks.blockHutTownHall.asItem()), 1, player.inventoryMenu.getCraftSlots());
        player.inventoryMenu.broadcastChanges();

        // The hub, level 0, as the build tool places it.
        final AbstractBlockHut<?> hall = ModBlocks.blockHutTownHall;
        final BlockState st = hall.defaultBlockState();
        level.setBlock(hub, st, 3);
        hall.onBlockPlacedByBuildTool(level, hub, st, player, new ItemStack(hall), RotationMirror.NONE, pack, blueprintPath);

        svc.factions().syncRanks();
        final IPermissions perms = colony.getPermissions();
        if (!perms.isColonyMember(player))
        {
            perms.addPlayer(player.getGameProfile(), perms.getRankOfficer());
        }
        OutpostColonies.afterSettle(svc, s, colony);
        final List<String> moved = OutpostColonies.moveSettlers(svc.state(), from, colony, hub, svc.content().outpostRules().settlers.total());
        s.population = moved.size();
        Factions.record(n, day, FactionEvent.OUTPOST, s.name, c.parent().name);
        Factions.refreshLords(svc.state(), n);
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost charter: {} founded {} (colony {}) from {} at {}: {} emeralds, settlers {}",
            player.getGameProfile().getName(), s.name, colony.getID(), c.parent().name, hub.toShortString(), paid, moved);
        NeoForge.EVENT_BUS.post(new OutpostFoundedEvent(s.id, n.id, c.parent().id));
        return new Charter(c, s, hub, moved, null);
    }

    /**
     * Where the hub goes: the first spot 2 to 4 blocks in front of the player (same height, one up, one down) that can
     * be replaced and stands on a solid top face; null when there is none.
     */
    static BlockPos hubSpot(final ServerLevel level, final ServerPlayer player)
    {
        final Direction d = player.getDirection();
        final BlockPos base = player.blockPosition();
        for (int dist = 2; dist <= 4; dist++)
        {
            for (final int dy : new int[] {0, 1, -1})
            {
                final BlockPos p = base.relative(d, dist).above(dy);
                if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.above()).canBeReplaced()
                    && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP))
                {
                    return p;
                }
            }
        }
        return null;
    }
}
