package com.aexm.colonyfreight.gametest;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DispatchService;
import com.aexm.colonyfreight.core.FreightActions;
import com.aexm.colonyfreight.core.FreightScheduler;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.PassProfile;
import com.aexm.colonyfreight.courier.CourierQueues;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.colony.requestsystem.data.IRequestSystemDeliveryManJobDataStore;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.core.colony.buildings.modules.WarehouseRequestQueueModule;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Drives a {@link Workload} against a ready {@link TestColony} and measures what the benchmark spec asks for: mean and
 * 90th-percentile lead time, courier distance per stack, stockouts and tick cost. Everything is measured here,
 * independently of Colony Freight's own KPIs, so the vanilla run (addon master switch off) is measured the same way.
 * <p>
 * Lead time = ticks from {@code IBuilding#createRequest} to the request reaching COMPLETED (all deliveries done).
 */
final class Bench
{
    enum Mode
    {
        VANILLA,
        DISPATCH
    }

    /** What the warehouse stocks and the huts order. */
    static final List<Item> ITEMS = List.of(Items.COBBLESTONE, Items.OAK_PLANKS, Items.OAK_LOG, Items.STONE_BRICKS, Items.GLASS,
        Items.TORCH, Items.BREAD, Items.COAL, Items.IRON_INGOT, Items.WHEAT, Items.STRING, Items.LEATHER, Items.WHITE_WOOL, Items.SAND,
        Items.GRAVEL, Items.BRICKS);
    /** Stacks of each item the warehouse is topped up to at the start of every day. */
    static final int STOCK_STACKS = 6;
    private static final int POLL = 20;
    private static final double MAX_STEP = 40.0;

    private record Open(long created, int hut, int stacks, boolean builder)
    {
    }

    final TestColony tc;
    final Mode mode;
    final List<Workload.Order> orders;
    final int days;
    final long seed;
    final double perHutPerDay;
    long start = -1;
    int nextOrder;
    final Map<IToken<?>, Open> open = new LinkedHashMap<>();
    final List<Long> leads = new ArrayList<>();
    final List<Long> builderLeads = new ArrayList<>();
    final List<List<Long>> leadsByDay = new ArrayList<>();
    int created;
    int failed;
    int stacksDelivered;
    double courierDistance;
    final Set<IToken<?>> stockouts = new HashSet<>();
    final Map<Integer, Vec3> lastPos = new HashMap<>();
    String dispatcher = "none";
    boolean done;
    /** Extra ticks after the last day with no new orders, so late orders can finish instead of being dropped. */
    long drainTicks = Workload.DAY;
    long endTick = -1;
    /** Times a sick citizen was cured by the harness (see {@link #cureSick}). */
    int cured;
    /** A snapshot of the colony and every courier every {@link #SNAPSHOT} ticks, to see where a run stalls. */
    final JsonArray timeline = new JsonArray();
    private static final int SNAPSHOT = 6000;

    // Tick cost of the whole server tick while the run is active.
    private static Bench active;
    private static long tickStart;
    private static boolean listening;
    long tickTotal;
    long tickCount;
    final List<Long> tickSamples = new ArrayList<>();
    long wallStart;

    Bench(final TestColony tc, final Mode mode, final int days, final long seed, final double perHutPerDay)
    {
        this.tc = tc;
        this.mode = mode;
        this.days = days;
        this.seed = seed;
        this.perHutPerDay = perHutPerDay;
        this.orders = Workload.schedule(seed, days, tc.consumers.size(), ITEMS.size(), perHutPerDay);
        for (int d = 0; d < days; d++)
        {
            leadsByDay.add(new ArrayList<>());
        }
    }

    static void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, e -> tickStart = System.nanoTime());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
            final Bench b = active;
            if (b != null && !b.done)
            {
                final long dt = System.nanoTime() - tickStart;
                b.tickTotal += dt;
                b.tickCount++;
                b.tickSamples.add(dt);
            }
        });
    }

    /** Sets the addon mode, the dispatcher seat and stock; call once when the colony is ready. */
    void begin(final long now)
    {
        listen();
        final ColonyFreightData data = FreightState.data(tc.colony);
        if (mode == Mode.VANILLA)
        {
            FreightConfig.ENABLED.set(false);
        }
        else
        {
            FreightConfig.ENABLED.set(true);
            ICitizenData best = null;
            int bestScore = -1;
            for (final ICitizenData c : tc.others)
            {
                final int s = c.getCitizenSkillHandler().getLevel(Skill.Intelligence) + c.getCitizenSkillHandler().getLevel(Skill.Adaptability);
                if (s > bestScore)
                {
                    bestScore = s;
                    best = c;
                }
            }
            if (best != null && data != null)
            {
                FreightActions.setDispatcher(tc.colony, data, best.getId());
                FreightActions.setEnabled(data, true);
                final DispatcherProfile p = DispatchService.profile(tc.colony, data);
                dispatcher = "citizen " + best.getId() + (p == null ? "" : ", plan every " + p.intervalTicks() + " ticks");
            }
            tc.note("dispatcher: " + dispatcher + ", dispatch active " + (data != null && DispatchService.dispatchActive(tc.colony, data)));
        }
        // Start the clock at dawn so every run sees the same day/night pattern.
        tc.level.setDayTime((tc.level.getDayTime() / Workload.DAY + 1) * Workload.DAY);
        topUp();
        feed();
        start = now;
        wallStart = System.nanoTime();
        FreightScheduler.resetCost();
        PassProfile.reset();
        active = this;
        tc.note("run started: " + mode + ", " + days + " days, " + orders.size() + " orders, seed " + seed);
    }

    long elapsed(final long now)
    {
        return now - start;
    }

    void tick(final long now)
    {
        if (done || start < 0)
        {
            return;
        }
        final long t = elapsed(now);
        while (nextOrder < orders.size() && orders.get(nextOrder).tick() <= t)
        {
            place(orders.get(nextOrder++), now);
        }
        if (t > 0 && t % Workload.DAY == 0)
        {
            topUp();
        }
        if (t % 2400 == 0)
        {
            feed();
        }
        if (t % POLL == 0)
        {
            cureSick();
            poll(now);
            sampleCouriers();
        }
        if (t % SNAPSHOT == 0)
        {
            snapshot(t);
        }
        final long end = days * Workload.DAY;
        if (t >= end + drainTicks || (t >= end && open.isEmpty()))
        {
            done = true;
            endTick = now;
            active = null;
        }
    }

    private void place(final Workload.Order o, final long now)
    {
        if (o.hut() >= tc.consumers.size())
        {
            return;
        }
        final IBuilding hut = tc.consumers.get(o.hut());
        final ItemStack stack = new ItemStack(ITEMS.get(o.item()), 1);
        // canBeResolvedByBuilding = false: the hut's own inventory never satisfies the order, a courier always delivers.
        final Stack req = new Stack(stack, true, true, ItemStack.EMPTY, o.count(), o.count(), false);
        final IToken<?> token = hut.createRequest(req, false);
        created++;
        open.put(token, new Open(now, o.hut(), (o.count() + 63) / 64, o.builder()));
    }

    private void poll(final long now)
    {
        final IRequestManager rm = tc.colony.getRequestManager();
        try
        {
            stockouts.addAll(rm.getPlayerResolver().getAllAssignedRequests());
        }
        catch (final RuntimeException ignored)
        {
            // keep going: stockouts are a secondary measure
        }
        final Iterator<Map.Entry<IToken<?>, Open>> it = open.entrySet().iterator();
        while (it.hasNext())
        {
            final Map.Entry<IToken<?>, Open> e = it.next();
            IRequest<?> r;
            try
            {
                r = rm.getRequestForToken(e.getKey());
            }
            catch (final IllegalArgumentException ex)
            {
                r = null;
            }
            final RequestState state = r == null ? RequestState.RECEIVED : r.getState();
            if (state == RequestState.COMPLETED || state == RequestState.RECEIVED)
            {
                final Open o = e.getValue();
                final long lead = now - o.created();
                leads.add(lead);
                if (o.builder())
                {
                    builderLeads.add(lead);
                }
                final int day = (int) Math.min(days - 1, Math.max(0, (o.created() - start) / Workload.DAY));
                leadsByDay.get(day).add(lead);
                stacksDelivered += o.stacks();
                it.remove();
                if (r != null && state == RequestState.COMPLETED)
                {
                    try
                    {
                        rm.updateRequestState(e.getKey(), RequestState.RECEIVED);
                    }
                    catch (final RuntimeException ignored)
                    {
                        // the request may already be gone
                    }
                }
                consume(tc.consumers.get(o.hut()));
            }
            else if (state == RequestState.CANCELLED || state == RequestState.FAILED)
            {
                failed++;
                it.remove();
            }
        }
    }

    /** The hut "uses" what was delivered, so its inventory never fills up and never answers a later order. */
    private static void consume(final IBuilding hut)
    {
        final IItemHandler inv = hut.getItemHandlerCap();
        if (inv == null)
        {
            return;
        }
        for (int i = 0; i < inv.getSlots(); i++)
        {
            while (!inv.getStackInSlot(i).isEmpty())
            {
                if (inv.extractItem(i, 64, false).isEmpty())
                {
                    break;
                }
            }
        }
    }

    private void sampleCouriers()
    {
        for (final ICitizenData c : tc.couriers)
        {
            c.getEntity().ifPresent(e -> {
                final Vec3 p = e.position();
                final Vec3 last = lastPos.put(c.getId(), p);
                if (last != null)
                {
                    final double d = last.distanceTo(p);
                    if (d <= MAX_STEP)
                    {
                        courierDistance += d;
                    }
                }
            });
        }
    }

    /** Records the colony state and every courier's AI state, position, health and load (see {@link #timeline}). */
    private void snapshot(final long t)
    {
        final JsonObject s = new JsonObject();
        s.addProperty("t", t);
        try
        {
            s.addProperty("colony", String.valueOf(tc.colony.getState()));
            s.addProperty("dayTime", tc.level.getDayTime() % Workload.DAY);
            s.addProperty("completed", leads.size());
            s.addProperty("open", open.size());
            final WarehouseRequestQueueModule wq = tc.warehouse.getModule(WarehouseRequestQueueModule.class);
            s.addProperty("warehouseQueue", wq == null ? -1 : wq.getMutableRequestList().size());
            int free = 0;
            for (final BlockPos pos : tc.warehouse.getContainers())
            {
                if (tc.level.getBlockEntity(pos) instanceof AbstractTileEntityRack rack)
                {
                    free += rack.getFreeSlots();
                }
            }
            s.addProperty("rackFreeSlots", free);
            int sick = 0;
            for (final ICitizenData c : tc.colony.getCitizenManager().getCitizens())
            {
                if (c.getCitizenDiseaseHandler().isSick())
                {
                    sick++;
                }
            }
            s.addProperty("sickCitizens", sick);
            final BlockPos wh = tc.warehouse.getPosition();
            final JsonArray cs = new JsonArray();
            for (final ICitizenData c : tc.couriers)
            {
                final StringBuilder sb = new StringBuilder("c").append(c.getId());
                if (c.getJob() != null && c.getJob().getWorkerAI() != null)
                {
                    sb.append(" ai ").append(c.getJob().getWorkerAI().getState());
                }
                sb.append(" status ").append(c.getStatus() == null ? "-" : c.getStatus().getTranslationKey().replace("com.minecolonies.gui.visiblestatus.", ""));
                sb.append(" job ").append(c.getJobStatus());
                if (c.getCitizenDiseaseHandler().isSick())
                {
                    sb.append(" SICK");
                }
                sb.append(" happy ").append(Math.round(c.getCitizenHappinessHandler().getHappiness(tc.colony, c) * 10) / 10.0);
                sb.append(" sat ").append(Math.round(c.getSaturation()));
                c.getEntity().ifPresentOrElse(e -> {
                    final BlockPos p = e.blockPosition();
                    sb.append(" at ").append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
                    sb.append(" dist ").append(Math.round(Math.sqrt(p.distSqr(wh))));
                    sb.append(tc.level.isPositionEntityTicking(p) ? "" : " NOT-TICKING");
                }, () -> sb.append(" no entity"));
                int used = 0;
                final var inv = c.getInventory();
                final StringBuilder items = new StringBuilder();
                for (int i = 0; i < inv.getSlots(); i++)
                {
                    final ItemStack st = inv.getStackInSlot(i);
                    if (!st.isEmpty())
                    {
                        used++;
                        if (items.length() < 80)
                        {
                            items.append(st.getCount()).append('x').append(st.getItem()).append(' ');
                        }
                    }
                }
                sb.append(" inv ").append(used).append('/').append(inv.getSlots());
                if (used > 0)
                {
                    sb.append(" [").append(items.toString().trim()).append(']');
                }
                if (c.getJob() instanceof JobDeliveryman job)
                {
                    final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(tc.colony, c.getId(), job);
                    if (store != null)
                    {
                        sb.append(" queue ").append(store.getQueue().size()).append(" ongoing ").append(store.getOngoingDeliveries().size());
                    }
                    final IRequest<?> cur = job.getCurrentTask();
                    if (cur != null)
                    {
                        sb.append(" task ").append(cur.getClass().getSimpleName()).append(' ').append(cur.getState())
                            .append(' ').append(cur.getShortDisplayString().getString());
                    }
                }
                cs.add(sb.toString());
            }
            s.add("couriers", cs);
        }
        catch (final RuntimeException ex)
        {
            s.addProperty("error", ex.toString());
        }
        timeline.add(s);
        ColonyFreight.LOGGER.info("[colonyfreight-bench-snapshot] {}", s);
    }

    /** Tops the warehouse racks up to {@link #STOCK_STACKS} stacks of every item. */
    void topUp()
    {
        final Map<Item, Integer> have = new HashMap<>();
        final List<AbstractTileEntityRack> racks = new ArrayList<>();
        for (final BlockPos pos : tc.warehouse.getContainers())
        {
            final BlockEntity be = tc.level.getBlockEntity(pos);
            if (be instanceof AbstractTileEntityRack rack)
            {
                racks.add(rack);
                final IItemHandler inv = rack.getInventory();
                for (int i = 0; i < inv.getSlots(); i++)
                {
                    final ItemStack s = inv.getStackInSlot(i);
                    if (!s.isEmpty())
                    {
                        have.merge(s.getItem(), s.getCount(), Integer::sum);
                    }
                }
            }
        }
        int added = 0;
        for (final Item item : ITEMS)
        {
            int missing = STOCK_STACKS * 64 - have.getOrDefault(item, 0);
            while (missing > 0)
            {
                ItemStack rest = new ItemStack(item, Math.min(64, missing));
                final int before = rest.getCount();
                for (final AbstractTileEntityRack rack : racks)
                {
                    rest = ItemHandlerHelper.insertItemStacked(rack.getInventory(), rest, false);
                    if (rest.isEmpty())
                    {
                        break;
                    }
                }
                final int put = before - rest.getCount();
                if (put <= 0)
                {
                    break;
                }
                added += put;
                missing -= put;
            }
        }
        tc.note("stock top-up: " + added + " items into " + racks.size() + " racks");
    }

    /**
     * Cures every sick citizen. MineColonies lets citizens fall ill once a colony has more citizens than its initial
     * size; with no hospital they never recover, and in the first 10-day runs all eight couriers were sick by day 4
     * in both modes, so nothing was delivered after that. The benchmark measures logistics, not health care, so
     * disease is switched off the same way in both modes (counted in the report as sicknessCured).
     */
    private void cureSick()
    {
        for (final ICitizenData c : tc.colony.getCitizenManager().getCitizens())
        {
            if (c.getCitizenDiseaseHandler().isSick())
            {
                c.getCitizenDiseaseHandler().cure();
                cured++;
            }
        }
    }

    /** Keeps every citizen fed so hunger never decides a run (both modes get the same treatment). */
    private void feed()
    {
        for (final ICitizenData c : tc.colony.getCitizenManager().getCitizens())
        {
            c.setSaturation(20.0);
        }
    }

    static double mean(final List<Long> v)
    {
        return v.isEmpty() ? Double.NaN : v.stream().mapToLong(Long::longValue).average().orElse(Double.NaN);
    }

    static double percentile(final List<Long> v, final double q)
    {
        if (v.isEmpty())
        {
            return Double.NaN;
        }
        final long[] a = v.stream().mapToLong(Long::longValue).toArray();
        Arrays.sort(a);
        final int idx = (int) Math.ceil(q * a.length) - 1;
        return a[Math.max(0, Math.min(a.length - 1, idx))];
    }

    private static double sec(final double ticks)
    {
        if (Double.isNaN(ticks))
        {
            return Double.NaN;
        }
        return Math.round(ticks / 20.0 * 10.0) / 10.0;
    }

    private static double ms(final double nanos)
    {
        return Math.round(nanos / 1e6 * 1000.0) / 1000.0;
    }

    JsonObject report()
    {
        final JsonObject o = new JsonObject();
        o.addProperty("mode", mode.name().toLowerCase());
        o.addProperty("load", perHutPerDay == Workload.HEAVY_LOAD ? "heavy" : perHutPerDay == Workload.NORMAL_LOAD ? "normal" : "custom");
        o.addProperty("days", days);
        o.addProperty("seed", seed);
        o.addProperty("ordersPerHutPerDay", perHutPerDay);
        o.addProperty("citizens", tc.colony.getCitizenManager().getCitizens().size());
        o.addProperty("couriers", tc.couriers.size());
        o.addProperty("warehouseLevel", tc.warehouse.getBuildingLevel());
        o.addProperty("consumerHuts", tc.consumers.size());
        o.addProperty("dispatcher", dispatcher);
        o.addProperty("requestsCreated", created);
        o.addProperty("requestsCompleted", leads.size());
        o.addProperty("requestsOpenAtEnd", open.size());
        o.addProperty("requestsFailedOrCancelled", failed);
        o.addProperty("leadMeanSeconds", sec(mean(leads)));
        o.addProperty("leadMedianSeconds", sec(percentile(leads, 0.5)));
        o.addProperty("leadP90Seconds", sec(percentile(leads, 0.9)));
        o.addProperty("builderLeadMeanSeconds", sec(mean(builderLeads)));
        o.addProperty("stacksDelivered", stacksDelivered);
        o.addProperty("courierDistanceBlocks", Math.round(courierDistance));
        o.addProperty("distancePerStack", stacksDelivered == 0 ? Double.NaN : Math.round(courierDistance / stacksDelivered * 10.0) / 10.0);
        o.addProperty("stockoutRequests", stockouts.size());
        o.addProperty("sicknessCured", cured);
        o.addProperty("serverTicks", tickCount);
        o.addProperty("tickMeanMs", tickCount == 0 ? Double.NaN : ms((double) tickTotal / tickCount));
        o.addProperty("tickP99Ms", ms(percentile(tickSamples, 0.99)));
        final long[] cost = FreightScheduler.cost();
        o.addProperty("colonyFreightMeanMsPerTick", cost[1] == 0 ? 0.0 : ms((double) cost[0] / cost[1]));
        o.addProperty("colonyFreightMaxMs", ms(cost[2]));
        o.addProperty("colonyFreightTicksOverBudget", cost[3]);
        o.addProperty("colonyFreightBudgetMs", FreightConfig.TICK_BUDGET_MICROS.get() / 1000.0);
        // R4: where a colony visit's time goes (stock scan, districts, each step of a Dispatcher pass).
        o.add("colonyFreightProfile", new GsonBuilder().create().toJsonTree(PassProfile.summary(FreightConfig.TICK_BUDGET_MICROS.get() * 1000L)));
        o.addProperty("wallSeconds", Math.round((System.nanoTime() - wallStart) / 1e9));
        final JsonArray perDay = new JsonArray();
        for (final List<Long> d : leadsByDay)
        {
            final JsonObject day = new JsonObject();
            day.addProperty("completed", d.size());
            day.addProperty("leadMeanSeconds", sec(mean(d)));
            day.addProperty("leadP90Seconds", sec(percentile(d, 0.9)));
            perDay.add(day);
        }
        o.add("perDay", perDay);
        o.add("openAtEnd", openDetails());
        o.add("couriersAtEnd", courierDetails());
        o.add("timeline", timeline);
        final JsonArray log = new JsonArray();
        tc.log.forEach(log::add);
        o.add("setupLog", log);
        return o;
    }

    /** State of every order still open, with its children's states, to show where it is stuck. */
    private JsonArray openDetails()
    {
        final JsonArray out = new JsonArray();
        final IRequestManager rm = tc.colony.getRequestManager();
        final long now = endTick >= 0 ? endTick : tc.level.getGameTime();
        for (final Map.Entry<IToken<?>, Open> e : open.entrySet())
        {
            final JsonObject o = new JsonObject();
            o.addProperty("hut", tc.consumers.get(e.getValue().hut()).getBuildingDisplayName());
            o.addProperty("ageSeconds", sec(now - e.getValue().created()));
            o.addProperty("createdAtDayTick", (e.getValue().created() - start) % Workload.DAY);
            try
            {
                final IRequest<?> r = rm.getRequestForToken(e.getKey());
                if (r != null)
                {
                    o.addProperty("state", r.getState().name());
                    o.addProperty("request", r.getShortDisplayString().getString());
                    final JsonArray children = new JsonArray();
                    for (final IToken<?> c : r.getChildren())
                    {
                        final IRequest<?> cr = rm.getRequestForToken(c);
                        children.add(cr == null ? "gone" : cr.getClass().getSimpleName() + " " + cr.getState().name() + " "
                            + cr.getShortDisplayString().getString() + " | " + where(c));
                    }
                    o.add("children", children);
                }
            }
            catch (final RuntimeException ex)
            {
                o.addProperty("error", ex.toString());
            }
            out.add(o);
        }
        return out;
    }

    /** Where a delivery token sits: the Warehouse queue, a courier's queue (and whether it is ongoing), or nowhere. */
    private String where(final IToken<?> token)
    {
        final StringBuilder sb = new StringBuilder();
        final WarehouseRequestQueueModule wq = tc.warehouse.getModule(WarehouseRequestQueueModule.class);
        if (wq != null)
        {
            final int i = wq.getMutableRequestList().indexOf(token);
            if (i >= 0)
            {
                sb.append("warehouse queue #").append(i).append(" of ").append(wq.getMutableRequestList().size()).append("; ");
            }
        }
        for (final ICitizenData c : tc.couriers)
        {
            if (!(c.getJob() instanceof JobDeliveryman job))
            {
                continue;
            }
            final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(tc.colony, c.getId(), job);
            if (store == null)
            {
                continue;
            }
            final int i = store.getQueue().indexOf(token);
            if (i >= 0 || store.getOngoingDeliveries().contains(token))
            {
                sb.append("courier ").append(c.getId()).append(" queue #").append(i).append(" of ").append(store.getQueue().size())
                    .append(store.getOngoingDeliveries().contains(token) ? " (ongoing)" : "")
                    .append(", working ").append(c.isWorking()).append(", asleep ").append(c.isAsleep())
                    .append(", entity ").append(c.getEntity().isPresent())
                    .append(", ongoing ").append(store.getOngoingDeliveries().size()).append("; ");
            }
        }
        final ColonyFreightData data = FreightState.data(tc.colony);
        if (data != null && data.assignedTokens.contains(token.toString()))
        {
            sb.append("assigned by Colony Freight (").append(data.assignNotes.getOrDefault(token.toString(), "?")).append("); ");
        }
        return sb.length() == 0 ? "in no queue" : sb.toString();
    }

    /** Every courier's queue length, ongoing deliveries and state, for the report. */
    private JsonArray courierDetails()
    {
        final JsonArray out = new JsonArray();
        for (final ICitizenData c : tc.couriers)
        {
            final StringBuilder sb = new StringBuilder("citizen " + c.getId());
            if (c.getJob() instanceof JobDeliveryman job)
            {
                final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(tc.colony, c.getId(), job);
                if (store != null)
                {
                    sb.append(", queue ").append(store.getQueue().size()).append(", ongoing ").append(store.getOngoingDeliveries().size());
                }
            }
            else
            {
                sb.append(", job ").append(c.getJob() == null ? "none" : c.getJob().getClass().getSimpleName());
            }
            sb.append(", working ").append(c.isWorking()).append(", asleep ").append(c.isAsleep()).append(", entity ").append(c.getEntity().isPresent());
            out.add(sb.toString());
        }
        return out;
    }

    void write(final String name)
    {
        final JsonObject r = report();
        final String json = new GsonBuilder().setPrettyPrinting().serializeSpecialFloatingPointValues().create().toJson(r);
        ColonyFreight.LOGGER.info("[colonyfreight-bench] {}", json);
        try
        {
            final Path dir = Path.of("benchmark");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(name + ".json"), json, StandardCharsets.UTF_8);
        }
        catch (final IOException e)
        {
            ColonyFreight.LOGGER.error("[colonyfreight-bench] could not write the report", e);
        }
    }
}
