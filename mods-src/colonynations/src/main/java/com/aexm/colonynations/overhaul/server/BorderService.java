package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CoreBuildings;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.core.TerritoryService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.data.RegionGenDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.border.BorderMap;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.border.Culture;
import com.aexm.colonynations.overhaul.border.MigrationRecord;
import com.aexm.colonynations.overhaul.border.Purchase;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Customs;
import com.aexm.colonynations.religion.ReligionDay;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerritoryCodec;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryMap;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server side of spec 10's culture borders (docs/overhaul/design.md sections 2.1, 2.2 and 15), run from the region tick
 * within the overhaul's budget. Per dimension with regions and a territory engine:
 * <ol>
 *   <li>Migration from 03, once: the cells of every settlement and of every chunk 03 gives a faction are generated, 03's
 *       save is copied ({@link TerritoryBackupSavedData}), and {@link BorderMap#migrate} hands each chunk to a
 *       settlement of its faction. If any would be lost, 03's model keeps running and the migration is tried again the
 *       next day.</li>
 *   <li>Then the dimension's {@link BorderMap} is the territory engine's owner source, and every settlement's border
 *       is brought up to date once a day (and whenever a new settlement appears), a few per tick.</li>
 * </ol>
 * With {@code overhaul.borders} off (or regions off) the owner source is taken away and 03's influence model decides
 * again; the saved borders stay.
 */
public final class BorderService
{
    /** Ticks between looks for new or lost settlements between days. */
    public static final int SCAN_TICKS = 200;

    /** GameTest hook: the one dimension where borders run while the GameTest property turns them off (null in play). */
    public static volatile String testDimension;
    /** GameTest hook: extra chunks forced into a settlement's border, as if its colony claimed them (null in play). */
    public static volatile Map<String, Collection<Long>> testClaims;
    /** GameTest hook: culture per day for chosen settlements instead of the computed value (null in play). */
    public static volatile Map<String, Double> testCulture;

    private static final Map<String, State> STATES = new LinkedHashMap<>();
    private static int errors;

    /** One dimension's borders in memory. */
    static final class State
    {
        final String id;
        BorderMap map;
        final ArrayDeque<String> queue = new ArrayDeque<>();
        long queuedDay = Long.MIN_VALUE;
        long lastScan;
        long lastTry = -1_000_000L;
        boolean changed;
        Map<Integer, List<Long>> claims = Map.of();
        Map<String, List<ReligionDay.Temple>> temples = Map.of();
        int updates;
        int grown;
        int bought;

        State(final String id)
        {
            this.id = id;
        }
    }

    private BorderService()
    {
    }

    /** Borders run in this dimension: config on (or a GameTest's own dimension) and the territory module on. */
    public static boolean active(final String dimension)
    {
        if (!NationsConfig.territory())
        {
            return false;
        }
        return OverhaulConfig.borders() || OverhaulConfig.bordersConfigured() && dimension.equals(testDimension);
    }

    /** The borders of a dimension, or null while it is not migrated (or borders are off). */
    public static BorderMap map(final String dimension)
    {
        final State s = STATES.get(dimension);
        return s == null ? null : s.map;
    }

    static void clear()
    {
        STATES.clear();
        errors = 0;
    }

    /** Regions or borders went off: 03's influence model decides owners again everywhere. */
    static void off(final NationsService svc)
    {
        if (STATES.isEmpty())
        {
            return;
        }
        for (final String id : STATES.keySet())
        {
            final TerritoryService.Dim t = svc.territory().dim(id);
            if (t != null && t.engine.ownerSource() != null)
            {
                t.engine.setOwnerSource(null);
                ColonyNations.LOGGER.info("[colonynations] overhaul: culture borders off in {}; Territory 03's influence model decides again", id);
            }
        }
        STATES.clear();
    }

    /** One tick for every dimension the region service holds (server thread, within {@code deadline}). */
    static void tick(final NationsService svc, final Collection<RegionService.Dim> dims, final long deadline, final OverhaulPerfSink perf)
    {
        try
        {
            for (final RegionService.Dim d : dims)
            {
                final TerritoryService.Dim t = svc.territory().dim(d.id);
                if (!active(d.id))
                {
                    final State gone = STATES.remove(d.id);
                    if (gone != null && t != null && t.engine.ownerSource() != null)
                    {
                        t.engine.setOwnerSource(null);
                        ColonyNations.LOGGER.info("[colonynations] overhaul: culture borders off in {}; Territory 03's influence model decides again", d.id);
                    }
                    continue;
                }
                if (t == null || svc.content().regionGen.isEmpty())
                {
                    continue;
                }
                final State s = STATES.computeIfAbsent(d.id, State::new);
                final long t0 = System.nanoTime();
                if (s.map == null)
                {
                    final long ticks = svc.server().getTickCount();
                    if (ticks - s.lastTry < RegionService.PLAN_TICKS)
                    {
                        continue;
                    }
                    s.lastTry = ticks;
                    migrate(svc, d, t, s);
                    perf.add("border.migrate", System.nanoTime() - t0);
                    continue;
                }
                if (t.engine.ownerSource() != s.map)
                {
                    t.engine.setOwnerSource(s.map);
                }
                if (System.nanoTime() < deadline)
                {
                    update(svc, d, t, s, deadline);
                    perf.add("border.update", System.nanoTime() - t0);
                }
            }
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: border tick failed; skipping", e);
            }
        }
    }

    /** Lets {@link RegionService} keep its perf counters private. */
    interface OverhaulPerfSink
    {
        void add(String unit, long nanos);
    }

    // ------------------------------------------------------------------------------------------------ migration

    private static void migrate(final NationsService svc, final RegionService.Dim d, final TerritoryService.Dim t, final State s)
    {
        final WorldState state = svc.state();
        MigrationRecord rec = state.overhaul.migrations.get(d.id);
        if (rec != null && rec.done())
        {
            s.map = new BorderMap(d.id, state.overhaul.borders.values());
            t.engine.setOwnerSource(s.map);
            return;
        }
        if (rec == null)
        {
            rec = new MigrationRecord(d.id, state.day);
            state.overhaul.migrations.put(d.id, rec);
            svc.markDirty();
        }
        else if (rec.failed())
        {
            if (rec.day == state.day)
            {
                return; // tried today; 03 keeps running until tomorrow
            }
            rec.status = MigrationRecord.WAITING;
        }
        // Step 2's cells: every settlement and every chunk 03 gives a faction must have its region known.
        final TerritoryMap m = t.engine.map;
        final Map<Long, String> owners = new HashMap<>();
        for (final long rk : m.regionKeys())
        {
            final int rx = Grid.x(rk);
            final int rz = Grid.z(rk);
            for (int i = 0; i < Grid.CELLS; i++)
            {
                final int x = Grid.cellX(rx, i);
                final int z = Grid.cellZ(rz, i);
                final String f = m.ownerAt(x, z);
                if (f != null)
                {
                    owners.put(Grid.key(x, z), f);
                }
            }
        }
        final Set<Long> cells = new LinkedHashSet<>();
        for (final Settlement st : state.settlements.values())
        {
            if (standing(st, d.id))
            {
                cells.add(RegionGenerator.cellKey(d.store.cellOf(st.x >> 4), d.store.cellOf(st.z >> 4)));
            }
        }
        for (final long k : owners.keySet())
        {
            cells.add(RegionGenerator.cellKey(d.store.cellOf(Grid.x(k)), d.store.cellOf(Grid.z(k))));
        }
        int waiting = 0;
        for (final long c : cells)
        {
            if (!d.store.hasCell((int) (c >> 32), (int) c) && !d.failed.contains(c))
            {
                d.requested.add(c);
                waiting++;
            }
        }
        if (waiting > 0)
        {
            // D-V163: wait at most migrateWaitDays; then move with the cells generated so far (the rest become overflow).
            if (!rec.waitOver(state.day, OverhaulConfig.migrateWaitDays()))
            {
                return;
            }
            ColonyNations.LOGGER.info("[colonynations] overhaul: moving {} to culture borders with {} region cell(s) still generating; "
                + "their chunks are kept as overflow until the cells arrive", d.id, waiting);
        }
        if (!rec.backedUp)
        {
            try
            {
                TerritoryBackupSavedData.get(d.level).keep(TerritoryCodec.write(t.engine), state.day);
                rec.backedUp = true;
            }
            catch (final Exception e)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: 03's territory could not be copied before the move to culture borders in {}; "
                    + "trying again tomorrow", d.id, e);
                rec.status = MigrationRecord.FAILED;
                rec.day = state.day;
                return;
            }
        }
        final BorderMap map = new BorderMap(d.id, List.of());
        final Map<String, BorderRecord> scratch = new LinkedHashMap<>();
        final BorderMap.Migration out = map.migrate(owners, holdings(svc, d, t, s, state, false), regions(d), scratch);
        rec.before = new LinkedHashMap<>(out.before());
        rec.after = new LinkedHashMap<>(out.after());
        rec.overflow = new LinkedHashMap<>(out.overflow());
        rec.missing = out.missing().size();
        rec.missingChunks = new ArrayList<>();
        for (int i = 0; i < out.missing().size() && i < MigrationRecord.SAMPLE; i++)
        {
            final long k = out.missing().get(i);
            rec.missingChunks.add(Grid.x(k) + "," + Grid.z(k));
        }
        rec.day = state.day;
        svc.markDirty();
        if (!out.missing().isEmpty())
        {
            rec.status = MigrationRecord.FAILED;
            ColonyNations.LOGGER.warn("[colonynations] overhaul: moving {} to culture borders would lose {} chunk(s) 03 gives a faction (first: {}); "
                + "Territory 03's model keeps running there and the move is tried again tomorrow", d.id, out.missing().size(), rec.missingChunks);
            return;
        }
        state.overhaul.borders.values().removeIf(b -> d.id.equals(b.dimension));
        state.overhaul.borders.putAll(scratch);
        rec.status = MigrationRecord.DONE;
        s.map = map;
        t.engine.setOwnerSource(map);
        int total = 0;
        for (final int n : out.before().values())
        {
            total += n;
        }
        ColonyNations.LOGGER.info("[colonynations] overhaul: {} moved to culture borders; every one of the {} chunk(s) 03 gave a faction is kept "
            + "({} as overflow chunks outside the faction's regions); 03's save copied to {}", d.id, total,
            out.overflow().values().stream().mapToInt(Integer::intValue).sum(), TerritoryBackupSavedData.FILE);
    }

    // ------------------------------------------------------------------------------------------------ daily borders

    private static void update(final NationsService svc, final RegionService.Dim d, final TerritoryService.Dim t, final State s, final long deadline)
    {
        final WorldState state = svc.state();
        final long ticks = svc.server().getTickCount();
        if (state.day != s.queuedDay)
        {
            s.queuedDay = state.day;
            s.queue.clear();
            s.claims = claimsByColony(t.engine);
            s.temples = ReligionService.temples(state);
            final Set<String> standing = new LinkedHashSet<>();
            for (final Settlement st : state.settlements.values())
            {
                if (standing(st, d.id))
                {
                    standing.add(st.id);
                    s.queue.add(st.id);
                }
            }
            release(svc, s, standing);
            s.lastScan = ticks;
        }
        else if (ticks - s.lastScan >= SCAN_TICKS)
        {
            s.lastScan = ticks;
            final Set<String> standing = new LinkedHashSet<>();
            for (final Settlement st : state.settlements.values())
            {
                if (standing(st, d.id))
                {
                    standing.add(st.id);
                    final BorderRecord r = s.map.record(st.id);
                    if ((r == null || !r.claimed || !st.nation.equals(r.faction)) && !s.queue.contains(st.id))
                    {
                        s.queue.add(st.id);
                    }
                }
            }
            release(svc, s, standing);
            if (testClaims != null)
            {
                testClaims.keySet().stream().filter(standing::contains).filter(id -> !s.queue.contains(id)).forEach(s.queue::add);
            }
        }
        if (s.queue.isEmpty())
        {
            if (s.changed)
            {
                s.changed = false;
                t.engine.requestEvaluation();
            }
            return;
        }
        final Content content = svc.content();
        final Culture.Params params = RegionGenDef.culture(content.regionGen.values());
        final BorderMap.Settings settings = OverhaulConfig.borderSettings(initialColonySize());
        final BorderMap.Regions regions = regions(d);
        final BorderMap.Land land = land(t.engine, params);
        final Purchase.Params purchase = RegionGenDef.purchase(content.regionGen.values());
        while (!s.queue.isEmpty() && System.nanoTime() < deadline)
        {
            final Settlement st = state.settlement(s.queue.poll());
            if (!standing(st, d.id))
            {
                continue;
            }
            final BorderMap.Holding h = holding(d, t, s, state, st);
            final double c = culture(svc, s, state, content, params, st);
            final BorderRecord before = s.map.record(st.id);
            final long lastDay = before == null ? -1 : before.lastDay;
            final BorderMap.Result r = s.map.update(h, regions, land, params, c, settings, state.day, state.overhaul.borders);
            s.updates++;
            s.grown += s.map.lastTaken().size();
            if (r == BorderMap.Result.CHANGED)
            {
                s.changed = true;
                svc.markDirty();
            }
            final BorderRecord after = s.map.record(st.id);
            if (after != null && after.lastDay == state.day && lastDay != state.day && aiBuy(s, state, h, regions, land, params, purchase))
            {
                s.changed = true;
                svc.markDirty();
            }
        }
        if (s.queue.isEmpty() && s.changed)
        {
            s.changed = false;
            t.engine.requestEvaluation();
        }
    }

    // ------------------------------------------------------------------------------------------------ buying (design 2.3)

    /**
     * An AI faction's purchases for one settlement after its day's growth (design 2.3): up to {@code aiPerDay} chunks,
     * each the best offer whose score is above {@code aiScore} and whose price is under {@code aiFundsShare} of the
     * faction's funds, paid from its treasury (then its capital's purse) to the world under {@link Category#LAND}. True if
     * any chunk was bought.
     */
    private static boolean aiBuy(final State s, final WorldState state, final BorderMap.Holding h, final BorderMap.Regions regions,
                                 final BorderMap.Land land, final Culture.Params cp, final Purchase.Params pp)
    {
        final Nation n = h.faction() == null ? null : state.nation(h.faction());
        if (n == null || !n.isAi() || n.ended() || !OverhaulConfig.buying())
        {
            return false;
        }
        boolean any = false;
        for (int i = 0; i < pp.aiPerDay(); i++)
        {
            final double funds = Treasury.funds(state, n, state.day);
            final Purchase.Offer o = s.map.offer(h, regions, land, cp, pp, funds);
            if (o == null || funds + 1e-9 < o.price())
            {
                break;
            }
            final double paid = Treasury.spend(state, n, o.price(), state.day, Category.LAND);
            if (paid + 1e-9 < o.price())
            {
                ColonyNations.LOGGER.warn("[colonynations] overhaul: {} paid {} of {} for chunk {},{}; not bought", n.id, paid, o.price(),
                    Grid.x(o.chunk()), Grid.z(o.chunk()));
                break;
            }
            if (s.map.buy(h, regions, o.chunk(), pp))
            {
                s.bought++;
                any = true;
            }
        }
        return any;
    }

    /** What buying a chunk would be now: the settlement asked about, whether it may buy it and why not, and the price. */
    public record Quote(String settlement, String refusal, Purchase.Verdict verdict, int price)
    {
        public boolean ok()
        {
            return refusal == null && verdict == Purchase.Verdict.OK;
        }
    }

    /**
     * The settlement of {@code self} a chunk would be bought for: the one whose border inside its region touches the chunk
     * (the lowest id when several do), else the faction's settlement nearest to it in the dimension; null without one.
     */
    public static String buyerFor(final WorldState state, final Nation self, final String dimension, final int chunkX, final int chunkZ)
    {
        if (self == null)
        {
            return null;
        }
        final BorderMap map = map(dimension);
        if (map != null)
        {
            final Set<String> touching = new java.util.TreeSet<>();
            for (final int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            {
                final String sid = map.settlementAt(chunkX + side[0], chunkZ + side[1]);
                final BorderRecord r = sid == null ? null : map.record(sid);
                if (r != null && self.id.equals(r.faction) && r.inside().contains(Grid.key(chunkX + side[0], chunkZ + side[1])))
                {
                    touching.add(sid);
                }
            }
            if (!touching.isEmpty())
            {
                return touching.iterator().next();
            }
        }
        String best = null;
        long bestD = Long.MAX_VALUE;
        for (final Settlement st : state.settlements.values())
        {
            if (standing(st, dimension) && self.id.equals(st.nation))
            {
                final long dx = (st.x >> 4) - chunkX;
                final long dz = (st.z >> 4) - chunkZ;
                final long dd = dx * dx + dz * dz;
                if (dd < bestD || dd == bestD && best != null && st.id.compareTo(best) < 0)
                {
                    best = st.id;
                    bestD = dd;
                }
            }
        }
        return best;
    }

    /**
     * Whether {@code self}'s settlement may buy the chunk now and at what price (design 2.3). Refusals before the rule:
     * "off" (buying or borders off here), "not_yours" (no such standing settlement of the faction in that dimension),
     * "not_ready" (the move from 03 is not done in this dimension).
     */
    public static Quote quote(final NationsService svc, final Nation self, final String settlementId, final String dimension, final int chunkX,
                              final int chunkZ)
    {
        final WorldState state = svc.state();
        final Settlement st = settlementId == null ? null : state.settlement(settlementId);
        if (!OverhaulConfig.buying() || !active(dimension))
        {
            return new Quote(settlementId, "off", null, 0);
        }
        if (self == null || !standing(st, dimension) || !self.id.equals(st.nation))
        {
            return new Quote(settlementId, "not_yours", null, 0);
        }
        final State s = STATES.get(dimension);
        final RegionService.Dim d = RegionService.dimOf(dimension);
        final TerritoryService.Dim t = svc.territory().dim(dimension);
        if (s == null || s.map == null || d == null || t == null)
        {
            return new Quote(settlementId, "not_ready", null, 0);
        }
        final Purchase.Params pp = RegionGenDef.purchase(svc.content().regionGen.values());
        final BorderMap.Holding h = holding(d, t, s, state, st);
        final long k = Grid.key(chunkX, chunkZ);
        final Purchase.Verdict v = s.map.canBuy(h, regions(d), k, pp);
        return new Quote(st.id, null, v, v == Purchase.Verdict.OK ? s.map.price(h, k, pp) : 0);
    }

    /**
     * The player buys a chunk for one of their faction's settlements (design 2.3): Sovereign or Lord, the rule of
     * {@link #quote}, then the price in whole emeralds, from the inventory first and then from the faction's treasury
     * storage at its capital (this may load its chunks: it is a player action), all or nothing; emeralds taken from a
     * purchase that cannot be paid in full are put back in the player's inventory (or dropped at their feet). The money
     * is booked as {@link Category#LAND} (Emerald Economy's recipe, {@link MoneyLedger#playerSpent}). Returns the status.
     */
    public static Component buy(final NationsService svc, final ServerPlayer player, final Nation self, final String settlementId,
                                final String dimension, final int chunkX, final int chunkZ)
    {
        if (player == null || self == null || !com.aexm.colonynations.outpost.Outposts.mayCharter(self, player.getStringUUID()))
        {
            return Component.translatable("colonynations.overhaul.buy.rank").withStyle(ChatFormatting.RED);
        }
        final Quote q = quote(svc, self, settlementId, dimension, chunkX, chunkZ);
        if (!q.ok())
        {
            return refusal(q, chunkX, chunkZ).withStyle(ChatFormatting.RED);
        }
        final WorldState state = svc.state();
        final Settlement st = state.settlement(q.settlement());
        final int price = q.price();
        final Inventory inv = player.getInventory();
        final int carried = inv.countItem(Items.EMERALD);
        final Settlement cap = state.settlement(self.capital);
        final IColony colony = cap == null ? null : RealColonies.colony(cap);
        final ServerLevel level = colony != null && colony.getWorld() instanceof ServerLevel l ? l : null;
        final com.aexm.colonynations.core.TreasuryStorage storage = com.aexm.colonynations.core.EconomyService.treasuryStorage();
        if (carried < price)
        {
            final int counted = colony == null || level == null ? 0 : storage.count(level, colony);
            if (counted >= 0 && carried + counted < price)
            {
                return Component.translatable("colonynations.overhaul.buy.too_poor", String.valueOf(price), String.valueOf(carried + counted))
                    .withStyle(ChatFormatting.RED);
            }
        }
        int paid = takeEmeralds(inv, Math.min(carried, price));
        if (paid < price && colony != null && level != null)
        {
            paid += storage.take(level, colony, price - paid);
        }
        final State s = STATES.get(dimension);
        final RegionService.Dim d = RegionService.dimOf(dimension);
        final TerritoryService.Dim t = svc.territory().dim(dimension);
        final Purchase.Params pp = RegionGenDef.purchase(svc.content().regionGen.values());
        final long k = Grid.key(chunkX, chunkZ);
        if (paid < price || !s.map.buy(holding(d, t, s, state, st), regions(d), k, pp))
        {
            giveBack(player, paid);
            return Component.translatable("colonynations.overhaul.buy.too_poor", String.valueOf(price), String.valueOf(paid))
                .withStyle(ChatFormatting.RED);
        }
        MoneyLedger.playerSpent(state, self.id, price, Category.LAND, state.day, "chunk " + chunkX + "," + chunkZ + " for " + st.id);
        s.bought++;
        s.changed = true;
        t.engine.requestEvaluation();
        svc.markDirty();
        com.aexm.colonynations.core.EconomyService.countNow(svc);
        ColonyNations.LOGGER.info("[colonynations] overhaul: {} bought chunk {},{} for {} ({} emeralds)", self.id, chunkX, chunkZ, st.name, price);
        return Component.translatable("colonynations.overhaul.buy.done", String.valueOf(chunkX), String.valueOf(chunkZ), st.name,
            String.valueOf(price)).withStyle(ChatFormatting.GREEN);
    }

    /** The line that says why a chunk cannot be bought. */
    public static net.minecraft.network.chat.MutableComponent refusal(final Quote q, final int chunkX, final int chunkZ)
    {
        final String id = q.refusal() != null ? q.refusal() : q.verdict().id();
        return Component.translatable("colonynations.overhaul.buy.no." + id, String.valueOf(chunkX), String.valueOf(chunkZ));
    }

    private static int takeEmeralds(final Inventory inv, final int amount)
    {
        int left = amount;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++)
        {
            final ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(Items.EMERALD))
            {
                final int n = Math.min(left, st.getCount());
                st.shrink(n);
                left -= n;
            }
        }
        inv.setChanged();
        return amount - left;
    }

    private static void giveBack(final ServerPlayer player, final int count)
    {
        int left = count;
        while (left > 0)
        {
            final int n = Math.min(left, new ItemStack(Items.EMERALD).getMaxStackSize());
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, n));
            left -= n;
        }
    }

    private static void release(final NationsService svc, final State s, final Set<String> standing)
    {
        final List<String> gone = s.map.releaseAllBut(standing);
        if (!gone.isEmpty())
        {
            gone.forEach(id -> svc.state().overhaul.borders.remove(id));
            s.changed = true;
            svc.markDirty();
        }
    }

    static boolean standing(final Settlement s, final String dimension)
    {
        return s != null && dimension.equals(s.dimension) && s.state != SettlementState.RUIN && s.nation != null;
    }

    private static List<BorderMap.Holding> holdings(final NationsService svc, final RegionService.Dim d, final TerritoryService.Dim t, final State s,
                                                    final WorldState state, final boolean claims)
    {
        final List<BorderMap.Holding> out = new ArrayList<>();
        for (final Settlement st : state.settlements.values())
        {
            if (standing(st, d.id))
            {
                out.add(claims ? holding(d, t, s, state, st) : bare(d, state, st));
            }
        }
        return out;
    }

    private static BorderMap.Holding bare(final RegionService.Dim d, final WorldState state, final Settlement st)
    {
        final int cx = st.x >> 4;
        final int cz = st.z >> 4;
        final boolean outpost = Outposts.isOutpost(st);
        final RegionRecord region = d.store.regionAt(cx, cz);
        final Settlement holder = region == null ? null : RegionRules.holder(d.store, state, d.id, region, null);
        return new BorderMap.Holding(st.id, st.nation, cx, cz, outpost, region == null ? null : region.id,
            holder != null && holder.id.equals(st.id), List.of());
    }

    private static BorderMap.Holding holding(final RegionService.Dim d, final TerritoryService.Dim t, final State s, final WorldState state,
                                             final Settlement st)
    {
        final BorderMap.Holding b = bare(d, state, st);
        final List<Long> claims = new ArrayList<>();
        if (st.colonyId >= 0)
        {
            claims.addAll(s.claims.getOrDefault(st.colonyId, List.of()));
        }
        final Map<String, Collection<Long>> extra = testClaims;
        if (extra != null && extra.containsKey(st.id))
        {
            claims.addAll(extra.get(st.id));
        }
        return new BorderMap.Holding(b.id(), b.faction(), b.chunkX(), b.chunkZ(), b.outpost(), b.region(), b.holder(), claims);
    }

    /** Colony claims the territory engine has seen, by colony id (03 records them as chunks load and at dawn). */
    private static Map<Integer, List<Long>> claimsByColony(final TerritoryEngine e)
    {
        final Map<Integer, List<Long>> out = new HashMap<>();
        for (final long rk : e.claims.regionKeys())
        {
            final int[] cells = e.claims.region(rk);
            for (int i = 0; i < cells.length; i++)
            {
                if (cells[i] != 0)
                {
                    out.computeIfAbsent(cells[i], c -> new ArrayList<>()).add(Grid.key(Grid.cellX(Grid.x(rk), i), Grid.cellZ(Grid.z(rk), i)));
                }
            }
        }
        return out;
    }

    private static int initialColonySize()
    {
        try
        {
            return IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get();
        }
        catch (final RuntimeException e)
        {
            return 4;
        }
    }

    /** The region store as {@link BorderMap.Regions}: a cell whose generation failed counts as known, with no region. */
    static BorderMap.Regions regions(final RegionService.Dim d)
    {
        final RegionStore store = d.store;
        return new BorderMap.Regions()
        {
            @Override
            public boolean generated(final int chunkX, final int chunkZ)
            {
                return store.generated(chunkX, chunkZ) || d.failed.contains(RegionGenerator.cellKey(store.cellOf(chunkX), store.cellOf(chunkZ)));
            }

            @Override
            public String regionAt(final int chunkX, final int chunkZ)
            {
                final RegionRecord r = store.regionAt(chunkX, chunkZ);
                return r == null ? null : r.id;
            }

            @Override
            public void need(final int chunkX, final int chunkZ)
            {
                final long c = RegionGenerator.cellKey(store.cellOf(chunkX), store.cellOf(chunkZ));
                if (!d.failed.contains(c) && !store.hasCell((int) (c >> 32), (int) c))
                {
                    d.requested.add(c);
                }
            }
        };
    }

    /**
     * Terrain for the growth score from 03's terrain cache (design 2.2): R from the chunk's terrain rule
     * ({@code ruleResources}), K = its land cost / the highest land cost of terrain_costs, capped at 1. A chunk not sampled
     * counts as the fallback rule.
     */
    static BorderMap.Land land(final TerritoryEngine e, final Culture.Params p)
    {
        final TerrainRules rules = e.rules();
        double max = 1;
        for (int i = 0; i < rules.ruleCount(); i++)
        {
            if (rules.water(i) == TerrainRules.WATER_NONE)
            {
                max = Math.max(max, Math.max(rules.rule(i).cost, rules.rule(i).maxCost));
            }
        }
        final double maxLand = max;
        return new BorderMap.Land()
        {
            @Override
            public double resource(final int x, final int z)
            {
                final int rule = e.terrain.rule(x, z);
                return rule < 0 ? p.fallbackResource() : p.resource(rules.rule(rule).id);
            }

            @Override
            public double cost(final int x, final int z)
            {
                final int rule = e.terrain.rule(x, z);
                final double c = rules.cost(rule, rule < 0 ? 0 : e.terrain.slope(x, z), false, false);
                return Math.min(1, c / maxLand);
            }
        };
    }

    /** C(s) of design 2.2 from what the other modules know of the settlement. */
    static double culture(final NationsService svc, final State s, final WorldState state, final Content content, final Culture.Params p,
                          final Settlement st)
    {
        final Map<String, Double> fixed = testCulture;
        if (fixed != null && fixed.containsKey(st.id))
        {
            return fixed.get(st.id);
        }
        int templeLevels = 0;
        final List<ReligionDay.Temple> real = s.temples.get(st.id);
        if (real != null)
        {
            for (final ReligionDay.Temple tp : real)
            {
                templeLevels += tp.level();
            }
        }
        else if (st.buildings != null)
        {
            for (final BuildingRecord b : st.buildings)
            {
                if (b != null && Temples.TYPE.equals(b.type) && b.level > 0)
                {
                    templeLevels += b.level;
                }
            }
        }
        final Nation n = state.nation(st.nation);
        // Core buildings standing in this settlement, in any faction's capital record: a lost capital's cores stay where
        // they were built, and a captured one stays in its builder's record (Capitals thread, 2026-12-08). Disabled ones
        // still stand, so they count.
        int core = 0;
        boolean monument = false;
        for (final CapitalRecord rec : state.capitals.values())
        {
            for (final CapitalRecord.Core c : CoreBuildings.inCapital(rec, st.id))
            {
                if (c.level > 0)
                {
                    core++;
                    monument |= MONUMENT.equals(c.type);
                }
            }
        }
        return Culture.perDay(p, new Culture.Inputs(templeLevels, festival(content, state, st.nation), core, monument, luxuryWorkshops(st),
            happiness(st), n != null && st.id.equals(n.capital),
            // Governors (docs/overhaul/design.md 6.2): Culture x 1.25, Faith x 1.5 on religious buildings' culture.
            com.aexm.colonynations.overhaul.order.Governors.share(state, st, com.aexm.colonynations.overhaul.order.Governors.Spec.CULTURE),
            com.aexm.colonynations.overhaul.order.Governors.share(state, st, com.aexm.colonynations.overhaul.order.Governors.Spec.FAITH)))
            // Provincial Decrees (design 7.1): culture a day (Encourage Faith +1), never below 0 in all.
            + Math.max(0, com.aexm.colonynations.overhaul.decree.Decrees.effect(state, st, com.aexm.colonynations.overhaul.decree.Decrees.CULTURE))
            // Phase 6 part 3 (design 9.7): +1 a day per minor faction where the faction has 3 envoys, in its nearest settlement.
            + com.aexm.colonynations.overhaul.order.MinorEnvoys.culture(state, st.id);
    }

    /** The core building type that adds the Monument's +2 (08, {@code core_buildings/monument.json}). */
    private static final String MONUMENT = "monument";

    /**
     * Luxury workshops of 08 in the settlement: the capital hut {@code luxury_workshop} at level 1 or more, which stands only
     * in a real colony (as {@code CapitalHutDay#building} finds it); a simulated town has none.
     */
    private static int luxuryWorkshops(final Settlement st)
    {
        try
        {
            final IColony colony = RealColonies.colony(st);
            if (colony == null)
            {
                return 0;
            }
            int n = 0;
            for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
            {
                if (CapitalHuts.LUXURY_WORKSHOP.equals(CapitalHutBuildings.hutOf(b.getBuildingType())) && b.getBuildingLevel() >= 1)
                {
                    n++;
                }
            }
            return n;
        }
        catch (final RuntimeException e)
        {
            return 0;
        }
    }

    /** A festival of the faction's customs is kept today (religion design 15). */
    private static boolean festival(final Content content, final WorldState state, final String faction)
    {
        final ReligionRecord.State rs = state.religion.state(faction);
        if (rs == null || rs.today == null)
        {
            return false;
        }
        for (final String id : rs.today)
        {
            final CustomDef c = content.customs.get(id);
            if (c != null && Customs.FESTIVAL.equals(c.kind))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * H 0..10: a loaded real colony's mean citizen happiness ({@code ICitizenHappinessHandler#getHappiness}, as
     * GovernmentService#playerSupport reads it); otherwise the settlement's morale / 10.
     */
    private static double happiness(final Settlement st)
    {
        try
        {
            final IColony colony = RealColonies.colony(st);
            if (colony != null)
            {
                double sum = 0;
                int n = 0;
                for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                {
                    sum += c.getCitizenHappinessHandler().getHappiness(colony, c);
                    n++;
                }
                if (n > 0)
                {
                    return Math.max(0, Math.min(10, sum / n));
                }
            }
        }
        catch (final RuntimeException e)
        {
            // fall through to morale
        }
        return Math.max(0, Math.min(10, st.morale / 10.0));
    }

    // ------------------------------------------------------------------------------------------------ commands

    /** Settlements updated and chunks taken by culture this session in a dimension (command {@code overhaul perf}). */
    public static int[] counts(final String dimension)
    {
        final State s = STATES.get(dimension);
        return s == null ? new int[] {0, 0, 0, 0} : new int[] {s.updates, s.grown, s.queue.size(), s.bought};
    }

    /** GameTest and command: bring every settlement of the dimension up to date now (queue it again). */
    public static void requeue(final String dimension)
    {
        final State s = STATES.get(dimension);
        if (s != null)
        {
            s.queuedDay = Long.MIN_VALUE;
        }
    }

    /** GameTest and command: try the migration on the next tick instead of waiting for the next try. */
    public static void tryNow(final String dimension)
    {
        final State s = STATES.get(dimension);
        if (s != null)
        {
            s.lastTry = -1_000_000L;
        }
    }

    /** GameTest: forget the dimension's borders in memory (the save keeps them); the next tick loads them again. */
    public static void forget(final String dimension)
    {
        STATES.remove(dimension);
    }

    /** All dimensions with borders in memory. */
    public static Set<String> dimensions()
    {
        return new HashSet<>(STATES.keySet());
    }
}
