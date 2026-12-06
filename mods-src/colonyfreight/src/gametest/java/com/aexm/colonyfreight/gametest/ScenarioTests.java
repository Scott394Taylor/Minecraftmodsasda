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
     * Reservations: the Warehouse holds exactly one stack of cobblestone and two huts each ask for a full stack at the
     * same tick. MineColonies creates a delivery for each order at once (both resolve against the same rack), so the
     * check is on what couriers are sent for: the cobblestone in couriers' queues that is not picked up yet must never
     * exceed what the Warehouse holds. Exactly one order is delivered, and not one item is created or lost.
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
            final List<IToken<?>> orders = new ArrayList<>();
            int worstExcess = Integer.MIN_VALUE;
            String worstAt = "";
            int worstCreated;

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
                tc.note("stocked " + put + " cobblestone");
                orders.add(order(tc.consumers.get(0), Items.COBBLESTONE, 64));
                orders.add(order(tc.consumers.get(1), Items.COBBLESTONE, 64));
            }

            @Override
            void step(final long now, final long t)
            {
                final int[] c = census(Items.COBBLESTONE);
                final int sent = courierQueuedQty(Items.COBBLESTONE);
                final int excess = sent - c[0];
                if (excess > worstExcess)
                {
                    worstExcess = excess;
                    worstAt = "t=" + t + " couriers sent for " + sent + ", warehouse " + c[0] + ", carried " + c[2];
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
                if (t < 6000)
                {
                    return;
                }
                final long done = orders.stream().filter(o -> Scenario.delivered(state(o))).count();
                tc.note("delivered " + done + "/2; MineColonies created deliveries for up to " + worstCreated
                    + "; worst courier allocation vs Warehouse stock " + worstExcess + " (" + worstAt + ")");
                if (worstExcess > 0)
                {
                    fail("double allocation: couriers sent for " + worstExcess + " more cobblestone than the Warehouse held (" + worstAt + ")");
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

            /** Cobblestone in couriers' queues that is not picked up yet (deliveries not ongoing). */
            private int courierQueuedQty(final Item item)
            {
                int n = 0;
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
                        if (store.getOngoingDeliveries().contains(tok))
                        {
                            continue;
                        }
                        try
                        {
                            final IRequest<?> r = tc.colony.getRequestManager().getRequestForToken(tok);
                            if (r != null && r.getRequest() instanceof Delivery d && d.getStack().is(item) && !Scenario.delivered(r.getState()))
                            {
                                n += d.getStack().getCount();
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
     * Preemption: both couriers are loaded with thirty normal orders, then a Critical order (bread, by a player item
     * rule) arrives. The Dispatcher should slot it into a busy courier's queue; every order is still delivered and no
     * item is lost or duplicated.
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
            final List<Item> items = List.of(Items.COBBLESTONE, Items.OAK_PLANKS, Items.BREAD);
            final List<IToken<?>> orders = new ArrayList<>();
            final Map<Item, Integer> before = new LinkedHashMap<>();
            final Set<String> preempted = new HashSet<>();
            IToken<?> critical;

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

            private void addStock(final Item item, final int count)
            {
                int left = count;
                for (final var rack : racks(tc.warehouse))
                {
                    while (left > 0)
                    {
                        final int n = Math.min(64, left);
                        final var rest = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(rack.getInventory(),
                            new net.minecraft.world.item.ItemStack(item, n), false);
                        if (rest.getCount() == n)
                        {
                            break;
                        }
                        left -= n - rest.getCount();
                    }
                }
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
                    critical = order(tc.consumers.get(2), Items.BREAD, 16);
                    orders.add(critical);
                    tc.note("critical order placed");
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
                    tc.note("delivered " + done + "/" + orders.size() + ", critical " + state(critical) + ", preemptions seen "
                        + preempted.size() + " " + preempted);
                    if (done != orders.size())
                    {
                        fail((orders.size() - done) + " orders not delivered");
                    }
                    else if (preempted.isEmpty())
                    {
                        fail("the Critical order was delivered but the Dispatcher never preempted (scenario did not test preemption)");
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
