package com.aexm.colonyfreight.data;

import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.dispatch.Classification;
import com.aexm.colonyfreight.dispatch.KpiWindow;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.PriorityRules;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.dispatch.TaskKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
            kpi.add(k);
        }
        tag.put("kpi", kpi);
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
            d.board.kpis().add(new KpiWindow.Sample(k.getLong("t"), k.getLong("lead"), c == null ? PriorityClass.NORMAL : c, k.getBoolean("failed")));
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
