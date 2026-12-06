package com.aexm.colonyfreight.gametest;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DispatchService;
import com.aexm.colonyfreight.core.FreightActions;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.courier.CourierQueues;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.data.IRequestSystemDeliveryManJobDataStore;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.core.colony.buildings.modules.WarehouseRequestQueueModule;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * One in-game test: builds a {@link TestColony}, then calls {@link #start} once and {@link #step} every tick until the
 * scenario calls {@link #pass} or {@link #fail}. Driven from a server tick listener (see {@link FreightGameTests}).
 */
abstract class Scenario
{
    private static final List<Scenario> RUNNING = new ArrayList<>();
    private static boolean listening;

    final TestColony tc;
    final ServerLevel level;
    long readyAt = -1;
    volatile String outcome;

    Scenario(final ServerLevel level, final TestColony.Spec spec)
    {
        this.level = level;
        this.tc = new TestColony(level, spec);
    }

    /** Called once, the tick the colony is ready. */
    abstract void start(long now);

    /** Called every tick after {@link #start}; {@code t} = ticks since start. */
    abstract void step(long now, long t);

    final void pass()
    {
        finish("ok");
    }

    final void fail(final String why)
    {
        finish(why);
    }

    private void finish(final String result)
    {
        if (outcome == null)
        {
            outcome = result;
            tc.note("result: " + result);
            tc.release();
            RUNNING.remove(this);
        }
    }

    private void tick()
    {
        final long now = level.getGameTime();
        try
        {
            if (!tc.ready())
            {
                tc.tick(now);
                if (tc.failed())
                {
                    finish("setup failed: " + tc.failure);
                }
                return;
            }
            if (readyAt < 0)
            {
                readyAt = now;
                // Start at dawn: couriers sleep at night, and a test that began late in the day would stall at dusk.
                level.setDayTime((level.getDayTime() / Workload.DAY + 1) * Workload.DAY);
                start(now);
                return;
            }
            step(now, now - readyAt);
        }
        catch (final RuntimeException e)
        {
            ColonyFreight.LOGGER.error("[colonyfreight-test] scenario {} threw", tc.spec.name(), e);
            finish("exception: " + e);
        }
    }

    /** Registers the scenario, sprints the server and makes the GameTest wait for the outcome. */
    static void run(final GameTestHelper helper, final Scenario s, final int timeout)
    {
        if (!listening)
        {
            listening = true;
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
                for (final Scenario r : List.copyOf(RUNNING))
                {
                    r.tick();
                }
            });
        }
        RUNNING.add(s);
        helper.getLevel().getServer().tickRateManager().requestGameToSprint(timeout);
        helper.succeedWhen(() -> {
            final String o = s.outcome;
            if (o == null)
            {
                throw new GameTestAssertException("waiting: " + s.tc.stage);
            }
            if (!"ok".equals(o))
            {
                // Full log is in latest.log; keep the message short (the GameTest reporter caps it at 1024 characters).
                final String log = String.join(" / ", s.tc.log);
                throw new GameTestAssertException(o + " | log tail: " + log.substring(Math.max(0, log.length() - 500)));
            }
        });
    }

    // ----------------------------------------------------------------------------------------------- shared helpers

    /** Seats the best-skilled non-courier as Dispatcher and switches dispatch mode on. */
    String dispatchOn()
    {
        FreightConfig.ENABLED.set(true);
        final ColonyFreightData data = FreightState.data(tc.colony);
        ICitizenData best = null;
        int bestScore = -1;
        for (final ICitizenData c : tc.others)
        {
            final int sc = c.getCitizenSkillHandler().getLevel(Skill.Intelligence) + c.getCitizenSkillHandler().getLevel(Skill.Adaptability);
            if (sc > bestScore)
            {
                bestScore = sc;
                best = c;
            }
        }
        if (best == null || data == null)
        {
            return "no dispatcher candidate";
        }
        FreightActions.setDispatcher(tc.colony, data, best.getId());
        FreightActions.setEnabled(data, true);
        return DispatchService.dispatchActive(tc.colony, data) ? null : "dispatch did not become active";
    }

    /** An order a courier must deliver (the hut's own inventory never answers it). */
    IToken<?> order(final IBuilding hut, final Item item, final int count)
    {
        return hut.createRequest(new Stack(new ItemStack(item), true, true, ItemStack.EMPTY, count, count, false), false);
    }

    RequestState state(final IToken<?> token)
    {
        try
        {
            final IRequest<?> r = tc.colony.getRequestManager().getRequestForToken(token);
            return r == null ? RequestState.RECEIVED : r.getState();
        }
        catch (final IllegalArgumentException e)
        {
            return RequestState.RECEIVED;
        }
    }

    static boolean delivered(final RequestState s)
    {
        return s == RequestState.COMPLETED || s == RequestState.RECEIVED;
    }

    List<AbstractTileEntityRack> racks(final IBuilding b)
    {
        final List<AbstractTileEntityRack> out = new ArrayList<>();
        for (final BlockPos pos : b.getContainers())
        {
            final BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof AbstractTileEntityRack rack)
            {
                out.add(rack);
            }
        }
        return out;
    }

    /** Empties every Warehouse rack, then puts {@code count} of {@code item} in; returns how many went in. */
    int stockOnly(final Item item, final int count)
    {
        for (final AbstractTileEntityRack rack : racks(tc.warehouse))
        {
            clear(rack.getInventory());
        }
        int left = count;
        for (final AbstractTileEntityRack rack : racks(tc.warehouse))
        {
            while (left > 0)
            {
                final ItemStack rest = ItemHandlerHelper.insertItemStacked(rack.getInventory(), new ItemStack(item, Math.min(64, left)), false);
                final int put = Math.min(64, left) - rest.getCount();
                if (put <= 0)
                {
                    break;
                }
                left -= put;
            }
        }
        return count - left;
    }

    /**
     * Where an order is stuck: its state, each child delivery's state and whether that child sits in the Warehouse
     * queue or a courier's queue (with the courier's AI state), and what Colony Freight noted when it assigned it.
     */
    String describe(final IToken<?> order)
    {
        final StringBuilder sb = new StringBuilder();
        try
        {
            final IRequest<?> r = tc.colony.getRequestManager().getRequestForToken(order);
            if (r == null)
            {
                return "gone";
            }
            sb.append(r.getState()).append(' ').append(r.getShortDisplayString().getString());
            final ColonyFreightData data = FreightState.data(tc.colony);
            final WarehouseRequestQueueModule wq = tc.warehouse.getModule(WarehouseRequestQueueModule.class);
            for (final IToken<?> c : r.getChildren())
            {
                final IRequest<?> cr = tc.colony.getRequestManager().getRequestForToken(c);
                sb.append(" | child ").append(cr == null ? "gone" : cr.getClass().getSimpleName() + " " + cr.getState());
                if (wq != null && wq.getMutableRequestList().contains(c))
                {
                    sb.append(" in warehouse queue #").append(wq.getMutableRequestList().indexOf(c));
                }
                for (final ICitizenData cd : tc.couriers)
                {
                    if (cd.getJob() instanceof JobDeliveryman job)
                    {
                        final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(tc.colony, cd.getId(), job);
                        if (store != null && store.getQueue().contains(c))
                        {
                            sb.append(" in courier ").append(cd.getId()).append(" queue #").append(store.getQueue().indexOf(c))
                                .append(store.getOngoingDeliveries().contains(c) ? " (in hand)" : "")
                                .append(", ai ").append(job.getWorkerAI() == null ? "-" : job.getWorkerAI().getState())
                                .append(", asleep ").append(cd.isAsleep());
                        }
                    }
                }
                if (data != null && data.assignNotes.containsKey(c.toString()))
                {
                    sb.append(", assigned by Colony Freight (").append(data.assignNotes.get(c.toString())).append(')');
                }
            }
        }
        catch (final RuntimeException e)
        {
            sb.append(" error ").append(e);
        }
        return sb.toString();
    }

    /** Each courier's queue length, for test notes. */
    String queueSizes()
    {
        final StringBuilder sb = new StringBuilder();
        for (final ICitizenData c : tc.couriers)
        {
            if (c.getJob() instanceof JobDeliveryman job)
            {
                final IRequestSystemDeliveryManJobDataStore store = CourierQueues.store(tc.colony, c.getId(), job);
                sb.append("courier ").append(c.getId()).append(": ").append(store == null ? "?" : store.getQueue().size()).append("; ");
            }
        }
        return sb.toString().trim();
    }

    /** Adds {@code count} of {@code item} to the Warehouse racks without clearing them. */
    void addStock(final Item item, final int count)
    {
        int left = count;
        for (final AbstractTileEntityRack rack : racks(tc.warehouse))
        {
            while (left > 0)
            {
                final int n = Math.min(64, left);
                final ItemStack rest = ItemHandlerHelper.insertItemStacked(rack.getInventory(), new ItemStack(item, n), false);
                if (rest.getCount() == n)
                {
                    break;
                }
                left -= n - rest.getCount();
            }
        }
    }

    static void clear(final IItemHandler inv)
    {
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

    static int count(final IItemHandler inv, final Item item)
    {
        if (inv == null)
        {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < inv.getSlots(); i++)
        {
            final ItemStack s = inv.getStackInSlot(i);
            if (s.is(item))
            {
                n += s.getCount();
            }
        }
        return n;
    }

    /** Where every unit of {@code item} is: Warehouse racks, consumer huts, couriers' inventories. */
    int[] census(final Item item)
    {
        int wh = 0;
        for (final AbstractTileEntityRack rack : racks(tc.warehouse))
        {
            wh += count(rack.getInventory(), item);
        }
        int huts = 0;
        for (final IBuilding b : tc.consumers)
        {
            huts += count(b.getItemHandlerCap(), item);
        }
        int carried = 0;
        for (final ICitizenData c : tc.couriers)
        {
            carried += count(c.getInventory(), item);
        }
        return new int[] {wh, huts, carried};
    }
}
