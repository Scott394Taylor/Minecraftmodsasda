package com.aexm.colonyfreight.data;

import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.dispatch.Classification;
import com.aexm.colonyfreight.dispatch.KpiDays;
import com.aexm.colonyfreight.dispatch.KpiWindow;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.Pos;
import com.aexm.colonyfreight.dispatch.PriorityRules;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.dispatch.TaskKind;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.network.Box;
import com.aexm.colonyfreight.network.DistrictPlanner;
import com.aexm.colonyfreight.storage.Ledger;
import com.aexm.colonyfreight.storage.StockAdvice;
import com.aexm.colonyfreight.storage.Zone;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Everything Colony Freight keeps for one colony. Nothing here is needed for the colony to work:
 * MineColonies' request system still owns every request, so losing this data only resets aging and KPIs.
 */
public final class ColonyFreightData
{
    /** Per-colony "toggle to vanilla" (spec hard constraint). False = no reordering at all. */
    public boolean enabled = true;
    /** Citizen id holding the Dispatcher seat, -1 for none. */
    public int dispatcherId = -1;
    public final PriorityRules.Builder rules = new PriorityRules.Builder();
    public final TaskBoard board;
    /** Courier citizen id to specialization; missing = generalist. */
    public final Map<Integer, Specialization> specializations = new HashMap<>();

    // Phase 3: storage (saved)
    /** Warehouse rack position to the zone the player gave it. */
    public final Map<Long, Zone> rackZones = new HashMap<>();
    public final Ledger ledger = new Ledger(ledgerCapacity());
    /** Tick the ledger started logging in this colony (dead stock needs a full window first). */
    public long ledgerStartTick = -1;
    /** Last daily count: stock per item (racks plus items couriers were carrying out), null before the first count. */
    public Map<String, Integer> countBaseline;
    public long countBaselineTick;
    public int lastCountDay = -1;
    /** Recent cycle-count findings, newest last (bounded). */
    public final Deque<CountLine> countHistory = new ArrayDeque<>();

    /** One cycle-count finding: day (by the sun, {@code FreightClock}), item, unexplained change (negative = left without a courier task). */
    public record CountLine(int day, String item, int delta)
    {
    }

    /** A rack that couriers were already sent to for more than it holds (reported, never fixed). */
    public record ReservationIssue(long tick, long rack, String item, int shortBy)
    {
    }

    /** A finished delivery waiting to be logged: where from and to, what, and whether it left a Warehouse rack. */
    public record Move(long from, long to, String item, int qty, boolean fromWarehouse)
    {
    }

    // Phase 4: districts drawn by the player (name -> boxes) and the last automatic centroids (stable names).
    public final Map<String, List<Box>> manualDistricts = new TreeMap<>();
    public final Map<String, double[]> autoCentroids = new HashMap<>();

    // Phase 6: daily KPI counters and pinned tasks (saved).
    public final KpiDays kpiDays = new KpiDays();
    /** Task ids the player pinned (+pinBonus effective priority until the task leaves the board). */
    public final Set<String> pinned = new HashSet<>();

    public static final int MAX_COUNT_HISTORY = 40;
    public static final int MAX_RESERVATION_ISSUES = 20;

    // runtime only
    public long nextScanTick;
    public long lastPlanTick;
    public int lastReorders;
    public long lastScanNanos;
    public int lastAssignments;
    /** Tokens this mod put into couriers' queues, so vanilla mode can hand back the ones not started. */
    public final Set<String> assignedTokens = new HashSet<>();
    /** Why a task went to its courier: task id to "spec|stops|routeBlocks|preempt". */
    public final Map<String, String> assignNotes = new HashMap<>();
    /** Phase 3: deliveries whose rack is short, with the tick they were first found short. */
    public final Map<String, Long> shortSince = new HashMap<>();
    /** Phase 3: last observed source/target/item of every live delivery, logged to the ledger when it finishes. */
    public final Map<String, Move> moves = new HashMap<>();
    public final Deque<ReservationIssue> reservationIssues = new ArrayDeque<>();
    public StockAdvice.Report stockReport;
    public long nextStockTick;
    public long lastStockNanos;
    // Phase 4 runtime: the current district plan, rebuilt on a timer or when the player changes a district.
    public DistrictPlanner.Plan districtPlan = DistrictPlanner.Plan.empty();
    public long nextDistrictTick;
    public boolean districtsDirty = true;
    // Phase 6 runtime: courier position samples for the distance KPI, the last KPI sample tick, and the requests
    // already counted as stockouts (assigned to MineColonies' player resolver).
    public final Map<Integer, Pos> lastCourierPos = new HashMap<>();
    public long lastKpiTick = -1;
    public final Set<String> stockoutSeen = new HashSet<>();
    /** Per courier, today only (runtime, starts over after a restart): {day, awake ticks, busy ticks, blocks}. */
    public final Map<Integer, double[]> courierToday = new HashMap<>();

    private static int ledgerCapacity()
    {
        return FreightConfig.loaded() ? FreightConfig.LEDGER_MAX_ENTRIES.get() : 5000;
    }

    public void addReservationIssue(final ReservationIssue issue)
    {
        reservationIssues.addLast(issue);
        while (reservationIssues.size() > MAX_RESERVATION_ISSUES)
        {
            reservationIssues.removeFirst();
        }
    }

    public void addCountLine(final CountLine line)
    {
        countHistory.addLast(line);
        while (countHistory.size() > MAX_COUNT_HISTORY)
        {
            countHistory.removeFirst();
        }
    }

    public ColonyFreightData(final int kpiCapacity)
    {
        this.board = new TaskBoard(new KpiWindow(kpiCapacity));
    }

    public CompoundTag save()
    {
        final CompoundTag tag = new CompoundTag();
        tag.putBoolean("enabled", enabled);
        tag.putInt("dispatcher", dispatcherId);

        final CompoundTag rulesTag = new CompoundTag();
        final ListTag huts = new ListTag();
        for (final Map.Entry<Long, PriorityClass> e : rules.hutRules.entrySet())
        {
            final CompoundTag h = new CompoundTag();
            h.putLong("pos", e.getKey());
            h.putString("class", e.getValue().key());
            huts.add(h);
        }
        rulesTag.put("huts", huts);
        rulesTag.put("items", saveMap(rules.itemRules));
        rulesTag.put("buildings", saveMap(rules.buildingRules));
        tag.put("rules", rulesTag);

        final CompoundTag specs = new CompoundTag();
        specializations.forEach((id, sp) -> specs.putString(Integer.toString(id), sp.key()));
        tag.put("specializations", specs);

        final ListTag board = new ListTag();
        for (final TaskBoard.Record r : this.board.records())
        {
            final CompoundTag t = new CompoundTag();
            t.putString("id", r.id);
            t.putLong("seen", r.firstSeen);
            t.putString("kind", r.kind.name());
            t.putString("class", r.classification.priorityClass().key());
            t.putString("reason", r.classification.reason());
            board.add(t);
        }
        tag.put("board", board);

        final ListTag kpi = new ListTag();
        for (final KpiWindow.Sample s : this.board.kpis().samples())
        {
            final CompoundTag k = new CompoundTag();
            k.putLong("t", s.completedTick());
            k.putLong("lead", s.leadTicks());
            k.putString("class", s.priorityClass().key());
            k.putBoolean("failed", s.failed());
            if (s.hut() != 0L)
            {
                k.putLong("hut", s.hut());
            }
            kpi.add(k);
        }
        tag.put("kpi", kpi);

        final ListTag zones = new ListTag();
        rackZones.forEach((pos, z) -> {
            final CompoundTag t = new CompoundTag();
            t.putLong("pos", pos);
            t.putString("zone", z.key());
            zones.add(t);
        });
        tag.put("zones", zones);

        final ListTag ledgerTag = new ListTag();
        for (final Ledger.Entry e : ledger.entries())
        {
            final CompoundTag t = new CompoundTag();
            t.putLong("t", e.tick());
            t.putString("k", e.kind().name());
            t.putString("i", e.item());
            t.putInt("q", e.qty());
            t.putLong("f", e.from());
            t.putLong("to", e.to());
            t.putString("task", e.task());
            t.putInt("c", e.courier());
            ledgerTag.add(t);
        }
        tag.put("ledger", ledgerTag);
        tag.putLong("ledgerStart", ledgerStartTick);

        if (countBaseline != null)
        {
            final CompoundTag base = new CompoundTag();
            countBaseline.forEach(base::putInt);
            tag.put("countBaseline", base);
        }
        tag.putLong("countTick", countBaselineTick);
        tag.putInt("countDay", lastCountDay);
        final ListTag history = new ListTag();
        for (final CountLine l : countHistory)
        {
            final CompoundTag t = new CompoundTag();
            t.putInt("day", l.day());
            t.putString("item", l.item());
            t.putInt("delta", l.delta());
            history.add(t);
        }
        tag.put("countHistory", history);

        final ListTag districts = new ListTag();
        manualDistricts.forEach((name, boxes) -> {
            final CompoundTag t = new CompoundTag();
            t.putString("name", name);
            final ListTag bl = new ListTag();
            for (final Box b : boxes)
            {
                final CompoundTag bt = new CompoundTag();
                bt.putIntArray("b", new int[] {b.minX(), b.minZ(), b.maxX(), b.maxZ()});
                bl.add(bt);
            }
            t.put("boxes", bl);
            districts.add(t);
        });
        tag.put("districts", districts);
        final ListTag autos = new ListTag();
        autoCentroids.forEach((name, c) -> {
            final CompoundTag t = new CompoundTag();
            t.putString("name", name);
            t.putDouble("x", c[0]);
            t.putDouble("z", c[1]);
            autos.add(t);
        });
        tag.put("autoDistricts", autos);

        // Phase 6
        final ListTag kd = new ListTag();
        kpiDays.all().forEach((day, v) -> {
            final CompoundTag t = new CompoundTag();
            t.putLong("day", day);
            t.putLong("awake", v.awakeTicks);
            t.putLong("busy", v.busyTicks);
            t.putDouble("dist", v.distance);
            t.putInt("stacks", v.stacks);
            t.putInt("stockouts", v.stockouts);
            t.putInt("disc", v.discrepancy);
            t.putInt("fillUsed", v.fillUsed);
            t.putInt("fillTotal", v.fillTotal);
            t.putIntArray("backlog", v.backlog);
            t.putBoolean("backlogSeen", v.backlogSeen);
            kd.add(t);
        });
        tag.put("kpiDays", kd);
        final ListTag pins = new ListTag();
        for (final String id : pinned)
        {
            pins.add(StringTag.valueOf(id));
        }
        tag.put("pinned", pins);
        return tag;
    }

    public static ColonyFreightData load(final CompoundTag tag, final int kpiCapacity)
    {
        final ColonyFreightData d = new ColonyFreightData(kpiCapacity);
        d.enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        d.dispatcherId = tag.contains("dispatcher") ? tag.getInt("dispatcher") : -1;

        final CompoundTag rulesTag = tag.getCompound("rules");
        final ListTag huts = rulesTag.getList("huts", Tag.TAG_COMPOUND);
        for (int i = 0; i < huts.size(); i++)
        {
            final CompoundTag h = huts.getCompound(i);
            final PriorityClass c = PriorityClass.parse(h.getString("class"));
            if (c != null)
            {
                d.rules.hutRules.put(h.getLong("pos"), c);
            }
        }
        loadMap(rulesTag.getCompound("items"), d.rules.itemRules);
        loadMap(rulesTag.getCompound("buildings"), d.rules.buildingRules);

        final CompoundTag specs = tag.getCompound("specializations");
        for (final String k : specs.getAllKeys())
        {
            final Specialization sp = Specialization.parse(specs.getString(k));
            try
            {
                if (sp != null)
                {
                    d.specializations.put(Integer.parseInt(k), sp);
                }
            }
            catch (final NumberFormatException ignored)
            {
                // skip a damaged entry
            }
        }

        final ListTag board = tag.getList("board", Tag.TAG_COMPOUND);
        for (int i = 0; i < board.size(); i++)
        {
            final CompoundTag t = board.getCompound(i);
            final PriorityClass c = PriorityClass.parse(t.getString("class"));
            TaskKind kind;
            try
            {
                kind = TaskKind.valueOf(t.getString("kind"));
            }
            catch (final IllegalArgumentException e)
            {
                kind = TaskKind.DELIVERY;
            }
            d.board.restore(t.getString("id"), t.getLong("seen"), kind,
                new Classification(c == null ? PriorityClass.NORMAL : c, t.getString("reason")));
        }

        final ListTag kpi = tag.getList("kpi", Tag.TAG_COMPOUND);
        for (int i = 0; i < kpi.size(); i++)
        {
            final CompoundTag k = kpi.getCompound(i);
            final PriorityClass c = PriorityClass.parse(k.getString("class"));
            d.board.kpis().add(new KpiWindow.Sample(k.getLong("t"), k.getLong("lead"), c == null ? PriorityClass.NORMAL : c, k.getBoolean("failed"),
                k.getLong("hut")));
        }

        // Phase 3 keys; absent in older saves, which then start with empty storage data.
        final ListTag zones = tag.getList("zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < zones.size(); i++)
        {
            final CompoundTag t = zones.getCompound(i);
            final Zone z = Zone.parse(t.getString("zone"));
            if (z != null)
            {
                d.rackZones.put(t.getLong("pos"), z);
            }
        }
        final ListTag ledgerTag = tag.getList("ledger", Tag.TAG_COMPOUND);
        for (int i = 0; i < ledgerTag.size(); i++)
        {
            final CompoundTag t = ledgerTag.getCompound(i);
            Ledger.Kind kind;
            try
            {
                kind = Ledger.Kind.valueOf(t.getString("k"));
            }
            catch (final IllegalArgumentException e)
            {
                continue;
            }
            d.ledger.add(new Ledger.Entry(t.getLong("t"), kind, t.getString("i"), t.getInt("q"), t.getLong("f"), t.getLong("to"),
                t.getString("task"), t.getInt("c")));
        }
        d.ledgerStartTick = tag.contains("ledgerStart") ? tag.getLong("ledgerStart") : -1;
        if (tag.contains("countBaseline"))
        {
            final CompoundTag base = tag.getCompound("countBaseline");
            d.countBaseline = new HashMap<>();
            for (final String item : base.getAllKeys())
            {
                d.countBaseline.put(item, base.getInt(item));
            }
        }
        d.countBaselineTick = tag.getLong("countTick");
        d.lastCountDay = tag.contains("countDay") ? tag.getInt("countDay") : -1;
        final ListTag history = tag.getList("countHistory", Tag.TAG_COMPOUND);
        for (int i = 0; i < history.size(); i++)
        {
            final CompoundTag t = history.getCompound(i);
            d.addCountLine(new CountLine(t.getInt("day"), t.getString("item"), t.getInt("delta")));
        }

        // Phase 4 keys; absent in older saves.
        final ListTag districts = tag.getList("districts", Tag.TAG_COMPOUND);
        for (int i = 0; i < districts.size(); i++)
        {
            final CompoundTag t = districts.getCompound(i);
            final List<Box> boxes = new ArrayList<>();
            final ListTag bl = t.getList("boxes", Tag.TAG_COMPOUND);
            for (int j = 0; j < bl.size(); j++)
            {
                final int[] b = bl.getCompound(j).getIntArray("b");
                if (b.length == 4)
                {
                    boxes.add(Box.of(b[0], b[1], b[2], b[3]));
                }
            }
            if (!t.getString("name").isEmpty() && !boxes.isEmpty())
            {
                d.manualDistricts.put(t.getString("name"), boxes);
            }
        }
        final ListTag autos = tag.getList("autoDistricts", Tag.TAG_COMPOUND);
        for (int i = 0; i < autos.size(); i++)
        {
            final CompoundTag t = autos.getCompound(i);
            d.autoCentroids.put(t.getString("name"), new double[] {t.getDouble("x"), t.getDouble("z")});
        }

        // Phase 6 keys; absent in older saves.
        final ListTag kd = tag.getList("kpiDays", Tag.TAG_COMPOUND);
        for (int i = 0; i < kd.size(); i++)
        {
            final CompoundTag t = kd.getCompound(i);
            final KpiDays.Day v = new KpiDays.Day();
            v.awakeTicks = t.getLong("awake");
            v.busyTicks = t.getLong("busy");
            v.distance = t.getDouble("dist");
            v.stacks = t.getInt("stacks");
            v.stockouts = t.getInt("stockouts");
            v.discrepancy = t.getInt("disc");
            v.fillUsed = t.contains("fillUsed") ? t.getInt("fillUsed") : -1;
            v.fillTotal = t.contains("fillTotal") ? t.getInt("fillTotal") : -1;
            final int[] b = t.getIntArray("backlog");
            System.arraycopy(b, 0, v.backlog, 0, Math.min(b.length, v.backlog.length));
            v.backlogSeen = t.getBoolean("backlogSeen");
            d.kpiDays.put(t.getLong("day"), v);
        }
        final ListTag pins = tag.getList("pinned", Tag.TAG_STRING);
        for (int i = 0; i < pins.size(); i++)
        {
            d.pinned.add(pins.getString(i));
        }
        return d;
    }

    private static CompoundTag saveMap(final Map<String, PriorityClass> map)
    {
        final CompoundTag t = new CompoundTag();
        map.forEach((k, v) -> t.putString(k, v.key()));
        return t;
    }

    private static void loadMap(final CompoundTag t, final Map<String, PriorityClass> into)
    {
        for (final String k : t.getAllKeys())
        {
            final PriorityClass c = PriorityClass.parse(t.getString(k));
            if (c != null)
            {
                into.put(k, c);
            }
        }
    }
}
