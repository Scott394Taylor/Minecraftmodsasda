package com.aexm.colonyfreight.storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Storage advice for the Distribution Center (docs/02 sections 4, 5 and 7). Colony Freight cannot choose where
 * MineColonies' couriers put items away without patching the courier AI, so zones and slotting produce advice the
 * player acts on (or MineColonies' own "sort" button at Warehouse level 3), not automatic moves.
 */
public final class StockAdvice
{
    public enum Type
    {
        /** The Warehouse racks are fuller than the overflow threshold. qty = fill percent. */
        OVERFLOW,
        /** A fast-moving (class A) item has nothing in a Pick zone rack although Pick racks exist. */
        SLOT_A,
        /** An item whose category has its own zone is (partly) stored outside that zone. */
        MISPLACED,
        /** In stock, but not picked during the dead-stock window. */
        DEAD_STOCK
    }

    /** One rack: position, player zone (null = untagged), contents by item id, used and total slots. */
    public record RackView(long pos, Zone zone, Map<String, Integer> items, int usedSlots, int totalSlots)
    {
    }

    public record Advice(Type type, String item, int qty, Zone zone)
    {
    }

    public record Report(int racks, int usedSlots, int totalSlots, Map<String, Integer> totals, Map<String, Character> abc,
                         List<Advice> advice)
    {
        public int fillPercent()
        {
            return totalSlots == 0 ? 0 : (int) Math.round(100.0 * usedSlots / totalSlots);
        }
    }

    public record Settings(double overflowFill, boolean deadStockReady, int maxAdvice)
    {
    }

    private StockAdvice()
    {
    }

    /**
     * @param racks         every Warehouse rack that is loaded
     * @param category      item id to the zone its category belongs in (null when no category matches)
     * @param picksAbc      picks per item in the ABC window
     * @param picksDead     picks per item in the dead-stock window
     */
    public static Report build(final List<RackView> racks, final Function<String, Zone> category, final Map<String, Integer> picksAbc,
                               final Map<String, Integer> picksDead, final Settings s)
    {
        int used = 0;
        int total = 0;
        final Map<String, Integer> totals = new HashMap<>();
        final Set<Zone> zonesInUse = EnumSet.noneOf(Zone.class);
        final Map<String, Integer> inPick = new HashMap<>();
        // item -> zone -> qty, tagged racks only
        final Map<String, Map<Zone, Integer>> byZone = new HashMap<>();
        for (final RackView r : racks)
        {
            used += r.usedSlots();
            total += r.totalSlots();
            if (r.zone() != null)
            {
                zonesInUse.add(r.zone());
            }
            for (final Map.Entry<String, Integer> e : r.items().entrySet())
            {
                totals.merge(e.getKey(), e.getValue(), Integer::sum);
                if (r.zone() != null)
                {
                    byZone.computeIfAbsent(e.getKey(), k -> new HashMap<>()).merge(r.zone(), e.getValue(), Integer::sum);
                    if (r.zone() == Zone.PICK)
                    {
                        inPick.merge(e.getKey(), e.getValue(), Integer::sum);
                    }
                }
            }
        }

        final Map<String, Integer> abcInput = new HashMap<>();
        for (final String item : totals.keySet())
        {
            abcInput.put(item, picksAbc.getOrDefault(item, 0));
        }
        final Map<String, Character> abc = Abc.classify(abcInput);

        final List<Advice> slotA = new ArrayList<>();
        final List<Advice> misplaced = new ArrayList<>();
        final List<Advice> dead = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : totals.entrySet())
        {
            final String item = e.getKey();
            if (abc.get(item) == Character.valueOf('A') && zonesInUse.contains(Zone.PICK) && !inPick.containsKey(item))
            {
                slotA.add(new Advice(Type.SLOT_A, item, e.getValue(), Zone.PICK));
            }
            final Zone home = category.apply(item);
            if (home != null && zonesInUse.contains(home))
            {
                final int inHome = byZone.getOrDefault(item, Map.of()).getOrDefault(home, 0);
                final int outside = e.getValue() - inHome;
                if (outside > 0)
                {
                    misplaced.add(new Advice(Type.MISPLACED, item, outside, home));
                }
            }
            if (s.deadStockReady() && picksDead.getOrDefault(item, 0) == 0)
            {
                dead.add(new Advice(Type.DEAD_STOCK, item, e.getValue(), null));
            }
        }
        slotA.sort(Comparator.comparingInt((Advice a) -> -picksAbc.getOrDefault(a.item(), 0)).thenComparing(Advice::item));
        final Comparator<Advice> byQty = Comparator.comparingInt((Advice a) -> -a.qty()).thenComparing(Advice::item);
        misplaced.sort(byQty);
        dead.sort(byQty);

        final List<Advice> advice = new ArrayList<>();
        if (total > 0 && used > s.overflowFill() * total)
        {
            advice.add(new Advice(Type.OVERFLOW, null, (int) Math.round(100.0 * used / total), Zone.OVERFLOW));
        }
        advice.addAll(slotA);
        advice.addAll(misplaced);
        advice.addAll(dead);
        return new Report(racks.size(), used, total, totals, abc, advice.size() > s.maxAdvice() ? List.copyOf(advice.subList(0, s.maxAdvice())) : advice);
    }
}
