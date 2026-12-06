package com.aexm.colonyfreight.gametest;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.google.common.reflect.TypeToken;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Delivery;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The GameTests of deliverable 8 (docs/08-roadmap.md): reservations, preemption, addon removal and Depot
 * replenishment. The vanilla toggle round trip is {@link FreightGameTests#toggleRoundTrip}. Each test has its own
 * batch, so they run one after another and never share a colony or the global master switch.
 */
@GameTestHolder(ColonyFreight.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScenarioTests
{
    private ScenarioTests()
    {
    }

    private static boolean skip(final GameTestHelper helper)
    {
        if (FreightGameTests.benchMode() != null)
        {
            helper.succeed();
            return true;
        }
        return false;
    }

    /**
     * Reservations: the Warehouse holds exactly one stack of cobblestone. Both couriers are first kept busy with
     * plank orders, so neither has an empty queue and picks work by itself (MineColonies lets an idle courier take
     * any Warehouse task, which Colony Freight does not control: docs/02 section 6). Then two huts each ask for a
     * full stack of cobblestone at the same tick. MineColonies creates a delivery for each order at once, both
     * against the same rack, so the check is on what Colony Freight sends couriers for: whenever it puts a cobblestone
     * delivery in a courier's queue, the cobblestone waiting in all couriers' queues (not picked up yet, counting what
     * couriers took by themselves before that moment, as Colony Freight's reservation book does) must not exceed what
     * the Warehouse holds. Checking at every tick instead is wrong: an idle courier may take stock by itself after
     * Colony Freight's pass (second CI run on PR 17), which Colony Freight does not control. Colony Freight must have assigned at
     * least one of them, exactly one order is delivered, and not one item is created or lost.
     */
    @GameTest(template = "empty", timeoutTicks = 12000, batch = "colonyfreight_reservations")
    public static void reservations(final GameTestHelper helper)
    {
        if (skip(helper))
        {
            return;
        }
        Scenario.run(helper, new Scenario(helper.getLevel(), new TestColony.Spec("CF Reserve", -2000, -2000, 2, 2,
            List.of("bakery", "blacksmith"), 5))
        {
            static final int FILLER_ORDERS = 12;
            static final int COBBLE_AT = 400;
            static final int END_AT = 9000;
            final List<IToken<?>> orders = new ArrayList<>();
            int worstExcess = Integer.MIN_VALUE;
            String worstAt = "";
            int worstCreated;
            int worstNative;
            boolean addonAssigned;
            final Set<String> seen = new HashSet<>();
            final List<String> newAddon = new ArrayList<>();

            @Override
            void start(final long now)
            {
                final String err = dispatchOn();
                if (err != null)
                {
                    fail(err);
                    return;
                }
                final int put = stockOnly(Items.COBBLESTONE, 64);
                addStock(Items.OAK_PLANKS, FILLER_ORDERS * 64);
                for (int k = 0; k < FILLER_ORDERS; k++)
                {
                    order(tc.consumers.get(k % 2), Items.OAK_PLANKS, 64);
                }
                tc.note("stocked " + put + " cobblestone, " + FILLER_ORDERS + " plank orders placed to keep couriers busy");
            }

            @Override
            void step(final long now, final long t)
            {
                if (t == COBBLE_AT)
                {
                    tc.note("courier queues before the cobblestone orders: " + queueSizes());
                    orders.add(order(tc.consumers.get(0), Items.COBBLESTONE, 64));
                    orders.add(order(tc.consumers.get(1), Items.COBBLESTONE, 64));
                }
                final int[] c = census(Items.COBBLESTONE);
                newAddon.clear();
                final int[] sent = courierQueuedQty(Items.COBBLESTONE, t, c);
                worstNative = Math.max(worstNative, sent[1]);
                if (!newAddon.isEmpty())
                {
                    // Native picks first seen this very tick happened after Colony Freight's pass: not its decision.
                    final int queued = sent[0] + sent[1] - sent[2];
                    final int excess = queued - c[0];
                    if (excess > worstExcess)
                    {
                        worstExcess = excess;
                        worstAt = "t=" + t + " couriers queued for " + queued + " (Colony Freight " + sent[0] + "), warehouse " + c[0] + ", carried " + c[2];
                    }
                }
                int created = 0;
                for (final IToken<?> o : orders)
                {
                    created += childDeliveryQty(o);
                }
                worstCreated = Math.max(worstCreated, created);
                if (c[0] + c[1] + c[2] != 64)
                {
                    fail("cobblestone count changed: warehouse " + c[0] + ", huts " + c[1] + ", carried " + c[2]);
                    return;
                }
                if (t < END_AT)
                {
                    return;
                }
                final long done = orders.stream().filter(o -> Scenario.delivered(state(o))).count();
                tc.note("delivered " + done + "/2 (states " + orders.stream().map(o -> state(o).name()).toList()
                    + ", courier queues " + queueSizes() + "); MineColonies created deliveries for up to " + worstCreated
                    + "; Colony Freight assigned a cobblestone delivery: " + addonAssigned
                    + "; worst Colony Freight allocation vs Warehouse stock when it assigned " + worstExcess + " (" + worstAt + ")"
                    + "; most cobblestone couriers took by themselves (not Colony Freight) " + worstNative);
                if (worstExcess > 0)
                {
                    fail("double allocation: when Colony Freight assigned, couriers were sent for " + worstExcess + " more cobblestone than the Warehouse held (" + worstAt + ")");
                }
                else if (!addonAssigned)
                {
                    fail("Colony Freight never assigned a cobblestone delivery (couriers took them by themselves), so reservations were not tested");
                }
                else if (done != 1)
                {
                    fail("expected exactly 1 of 2 orders delivered, got " + done);
                }
                else
                {
                    pass();
                }
            }

            /**
             * Cobblestone in couriers' queues that is not picked up yet (deliveries not ongoing): {assigned by Colony
             * Freight, taken by couriers themselves, of which first seen this tick}.
             */
            private int[] courierQueuedQty(final Item item, final long t, final int[] census)
            {
                final int[] n = new int[3];
                final ColonyFreightData data = FreightState.data(tc.colony);
                for (final var c : tc.couriers)
                {
                    if (!(c.getJob() instanceof com.minecolonies.core.colony.jobs.JobDeliveryman job))
                    {
                        continue;
                    }
                    final var store = com.aexm.colonyfreight.courier.CourierQueues.store(tc.colony, c.getId(), job);
                    if (store == null)
                    {
                        continue;
                    }
                    for (final IToken<?> tok : store.getQueue())
                    {
                        try
                        {
                            final IRequest<?> r = tc.colony.getRequestManager().getRequestForToken(tok);
                            if (r == null || !(r.getRequest() instanceof Delivery d) || !d.getStack().is(item) || Scenario.delivered(r.getState()))
                            {
                                continue;
                            }
                            final boolean byAddon = data != null && data.assignedTokens.contains(tok.toString());
                            addonAssigned |= byAddon;
                            final boolean first = seen.add(tok.toString());
                            if (first)
                            {
                                if (byAddon)
                                {
                                    newAddon.add(tok.toString());
                                }
                                tc.note("t=" + t + " " + (byAddon ? "Colony Freight assigned " : "courier took by itself ") + d.getStack().getCount()
                                    + " cobblestone to courier " + c.getId() + " (warehouse " + census[0] + ", huts " + census[1] + ", carried " + census[2] + ")");
                            }
                            if (!store.getOngoingDeliveries().contains(tok))
                            {
                                n[byAddon ? 0 : 1] += d.getStack().getCount();
                                if (first && !byAddon)
                                {
                                    n[2] += d.getStack().getCount();
                                }
                            }
                        }
                        catch (final IllegalArgumentException ignored)
                        {
                            // gone
                        }
                    }
                }
                return n;
            }

            /** Quantity in this order's child deliveries that are not finished yet. */
            private int childDeliveryQty(final IToken<?> parent)
            {
                int n = 0;
                try
                {
                    final IRequest<?> r = tc.colony.getRequestManager().getRequestForToken(parent);
                    if (r == null)
                    {
                        return 0;
                    }
                    for (final IToken<?> child : r.getChildren())
                    {
                        final IRequest<?> cr = tc.colony.getRequestManager().getRequestForToken(child);
                        if (cr != null && cr.getRequest() instanceof Delivery d && !Scenario.delivered(cr.getState())
                            && cr.getState() != RequestState.CANCELLED && cr.getState() != RequestState.FAILED)
                        {
                            n += d.getStack().getCount();
                        }
                    }
                }
                catch (final IllegalArgumentException e)
                {
                    return 0;
                }
                return n;
            }
        }, 12000);
    }

    /**
     * Preemption: both couriers are loaded with thirty normal orders, then six Critical orders (bread, by a player
     * item rule) arrive at once. Critical work is planned first, so a single Critical order simply takes the next free
     * queue slot (first CI run: 31/31 delivered, no preemption needed). Six at once are more than the free slots, so
     * the Dispatcher must slot the rest into busy couriers' queues right after their current task (docs/03 section
     * 4). Every order is still delivered and no item is lost or duplicated.
     */
    @GameTest(template = "empty", timeoutTicks = 48000, batch = "colonyfreight_preemption")
    public static void preemption(final GameTestHelper helper)
    {
        if (skip(helper))
        {
            return;
        }
        Scenario.run(helper, new Scenario(helper.getLevel(), new TestColony.Spec("CF Preempt", 2000, -2000, 2, 2,
            List.of("bakery", "blacksmith", "sawmill"), 6))
        {
            static final int NORMAL_ORDERS = 30;
            static final int CRITICAL_AT = 1000;
            static final int CRITICAL_ORDERS = 6;
            final List<Item> items = List.of(Items.COBBLESTONE, Items.OAK_PLANKS, Items.BREAD);
            final List<IToken<?>> orders = new ArrayList<>();
            final Map<Item, Integer> before = new LinkedHashMap<>();
            final Set<String> preempted = new HashSet<>();
            final List<IToken<?>> critical = new ArrayList<>();

            @Override
            void start(final long now)
            {
                final String err = dispatchOn();
                if (err != null)
                {
                    fail(err);
                    return;
                }
                stockOnly(Items.COBBLESTONE, 640);
                addStock(Items.OAK_PLANKS, 640);
                addStock(Items.BREAD, 256);
                for (final Item i : items)
                {
                    final int[] c = census(i);
                    before.put(i, c[0] + c[1] + c[2]);
                }
                final ColonyFreightData data = FreightState.data(tc.colony);
                data.rules.itemRules.put("minecraft:bread", PriorityClass.CRITICAL);
                FreightState.markDirty();
                for (int k = 0; k < NORMAL_ORDERS; k++)
                {
                    orders.add(order(tc.consumers.get(k % 3), k % 2 == 0 ? Items.COBBLESTONE : Items.OAK_PLANKS, 32));
                }
                tc.note("stock " + before + ", " + NORMAL_ORDERS + " normal orders placed");
            }

            @Override
            void step(final long now, final long t)
            {
                final ColonyFreightData data = FreightState.data(tc.colony);
                if (data != null)
                {
                    data.assignNotes.forEach((id, note) -> {
                        if (note.endsWith("|true"))
                        {
                            preempted.add(id);
                        }
                    });
                }
                if (t == CRITICAL_AT)
                {
                    for (int k = 0; k < CRITICAL_ORDERS; k++)
                    {
                        final IToken<?> o = order(tc.consumers.get(k % 3), Items.BREAD, 16);
                        critical.add(o);
                        orders.add(o);
                    }
                    tc.note(CRITICAL_ORDERS + " critical orders placed; courier queues " + queueSizes());
                }
                if (t % 20 != 0 || t <= CRITICAL_AT)
                {
                    return;
                }
                for (final Item i : items)
                {
                    final int[] c = census(i);
                    if (c[0] + c[1] + c[2] != before.get(i))
                    {
                        fail(i + " count changed from " + before.get(i) + " to " + (c[0] + c[1] + c[2]) + " " + Arrays.toString(c));
                        return;
                    }
                }
                final long done = orders.stream().filter(o -> Scenario.delivered(state(o))).count();
                if (done == orders.size() || t >= 46000)
                {
                    final long criticalDone = critical.stream().filter(o -> Scenario.delivered(state(o))).count();
                    tc.note("delivered " + done + "/" + orders.size() + ", critical delivered " + criticalDone + "/" + critical.size() + ", preemptions seen "
                        + preempted.size() + " " + preempted);
                    if (done != orders.size())
                    {
                        orders.stream().filter(o -> !Scenario.delivered(state(o))).forEach(o -> tc.note("not delivered: " + describe(o)));
                        tc.note("courier queues at the end: " + queueSizes());
                        fail((orders.size() - done) + " orders not delivered");
                    }
                    else if (preempted.isEmpty())
                    {
                        fail("the Critical orders were delivered but the Dispatcher never preempted (scenario did not test preemption)");
                    }
                    else
                    {
                        pass();
                    }
                }
            }
        }, 48000);
    }

    /**
     * Addon removal, simulated in one run: Colony Freight assigns orders straight into couriers' queues, then its
     * master switch goes off, so none of its code runs any more (what removing the jar does to that work). MineColonies
     * alone must deliver everything, with no item lost. Limit: the jar stays loaded, so this does not cover a save
     * loaded without the mod (a Depot or Freight Dock building would then be unknown to MineColonies).
     */
    @GameTest(template = "empty", timeoutTicks = 30000, batch = "colonyfreight_removal")
    public static void addonRemoval(final GameTestHelper helper)
    {
        if (skip(helper))
        {
            return;
        }
        Scenario.run(helper, new Scenario(helper.getLevel(), new TestColony.Spec("CF Removal", 6000, 2000, 2, 2,
            List.of("bakery", "blacksmith", "sawmill"), 6))
        {
            final List<IToken<?>> orders = new ArrayList<>();
            int before;
            boolean off;

            @Override
            void start(final long now)
            {
                final String err = dispatchOn();
                if (err != null)
                {
                    fail(err);
                    return;
                }
                stockOnly(Items.COBBLESTONE, 640);
                final int[] c = census(Items.COBBLESTONE);
                before = c[0] + c[1] + c[2];
                for (int k = 0; k < 10; k++)
                {
                    orders.add(order(tc.consumers.get(k % 3), Items.COBBLESTONE, 48));
                }
            }

            @Override
            void step(final long now, final long t)
            {
                final ColonyFreightData data = FreightState.data(tc.colony);
                if (!off && data != null && (data.assignedTokens.size() >= 2 || t >= 2000))
                {
                    tc.note("switching Colony Freight off at t=" + t + " with " + data.assignedTokens.size() + " tasks it put in courier queues");
                    if (data.assignedTokens.isEmpty())
                    {
                        fail("Colony Freight never assigned a task, so removal was not exercised");
                        return;
                    }
                    FreightConfig.ENABLED.set(false);
                    off = true;
                }
                if (!off || t % 20 != 0)
                {
                    return;
                }
                final int[] c = census(Items.COBBLESTONE);
                if (c[0] + c[1] + c[2] != before)
                {
                    FreightConfig.ENABLED.set(true);
                    fail("cobblestone count changed from " + before + " to " + Arrays.toString(c));
                    return;
                }
                final long done = orders.stream().filter(o -> Scenario.delivered(state(o))).count();
                if (done == orders.size() || t >= 28000)
                {
                    FreightConfig.ENABLED.set(true);
                    tc.note("delivered " + done + "/" + orders.size() + " with Colony Freight off");
                    if (done == orders.size())
                    {
                        pass();
                    }
                    else
                    {
                        fail((orders.size() - done) + " orders never delivered after Colony Freight was switched off");
                    }
                }
            }
        }, 30000);
    }

    /**
     * Depot replenishment: a Depot with a manual rule (min 64, max 160 cobblestone) and an empty rack must place exactly
     * one replenishment order, of max - on hand rounded to whole stacks (192 with depotRoundUp, 128 without), and no
     * second order while the first is open.
     */
    @GameTest(template = "empty", timeoutTicks = 16000, batch = "colonyfreight_depot")
    public static void depotReplenishment(final GameTestHelper helper)
    {
        if (skip(helper))
        {
            return;
        }
        Scenario.run(helper, new Scenario(helper.getLevel(), new TestColony.Spec("CF Depot", 6000, 6000, 2, 2,
            List.of("bakery", "blacksmith"), 5, List.of("Colony Freight|depot|1")))
        {
            IBuilding depot;
            DepotModule module;
            int maxOpen;
            int firstQty = -1;
            long firstAt = -1;
            final Set<IToken<?>> seen = new HashSet<>();

            @Override
            void start(final long now)
            {
                final String err = dispatchOn();
                if (err != null)
                {
                    fail(err);
                    return;
                }
                stockOnly(Items.COBBLESTONE, 384);
                if (tc.extras.isEmpty())
                {
                    fail("the Depot did not register");
                    return;
                }
                depot = tc.extras.get(0);
                module = depot.getModule(DepotModule.class);
                if (module == null)
                {
                    fail("the Depot has no DepotModule (" + depot.getClass().getSimpleName() + ")");
                    return;
                }
                for (final var rack : racks(depot))
                {
                    Scenario.clear(rack.getInventory());
                }
                module.setRule("minecraft:cobblestone", 64, 160);
                tc.note("Depot at " + depot.getPosition().toShortString() + " with " + depot.getContainers().size() + " containers, rule 64..160");
            }

            @Override
            void step(final long now, final long t)
            {
                int open = 0;
                for (final IRequest<? extends Stack> r : depot.getOpenRequestsOfType(-1, TypeToken.of(Stack.class)))
                {
                    if (r.getRequest().getStack().is(Items.COBBLESTONE))
                    {
                        open++;
                        if (seen.add(r.getId()) && firstQty < 0)
                        {
                            firstQty = r.getRequest().getCount();
                            firstAt = t;
                        }
                    }
                }
                maxOpen = Math.max(maxOpen, open);
                final int expected = FreightConfig.DEPOT_ROUND_UP.get() ? 192 : 128;
                final long wait = 3L * FreightConfig.DEPOT_TICKS.get();
                if (firstAt >= 0 && t >= firstAt + wait)
                {
                    tc.note("orders seen " + seen.size() + ", most open at once " + maxOpen + ", first size " + firstQty + " (expected " + expected
                        + "), Depot active " + module.active() + ", district '" + module.district() + "'");
                    if (seen.size() != 1)
                    {
                        fail("expected exactly one replenishment order, saw " + seen.size());
                    }
                    else if (firstQty != expected)
                    {
                        fail("replenishment order of " + firstQty + ", expected " + expected);
                    }
                    else
                    {
                        pass();
                    }
                }
                else if (firstAt < 0 && t >= 12000)
                {
                    fail("no replenishment order after " + t + " ticks; Depot active " + module.active() + ", district '" + module.district()
                        + "', lines " + module.lines());
                }
            }
        }, 16000);
    }
}
