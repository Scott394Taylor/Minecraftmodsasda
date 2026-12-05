package com.aexm.colonyfreight.dispatch;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The colony's task board (spec B1/C "Dispatch Board"): one record per courier task MineColonies currently
 * holds, either waiting in a Warehouse queue or in a courier's own queue.
 * <p>
 * The board is a mirror, never the owner: MineColonies' request system stays the source of truth. Each scan
 * the server passes everything it observed; records that disappeared are finished (lead time recorded) or
 * failed. Only {@code firstSeen} needs to survive a restart, so aging does not reset.
 */
public final class TaskBoard
{
    public enum Status
    {
        QUEUED,
        ASSIGNED
    }

    /** One observation from a scan. {@code courierId} is the citizen id, or -1 while queued. */
    public record Observed(String id, TaskKind kind, Classification classification, Status status, int courierId,
                           long hutPos, String item, int count)
    {
    }

    public static final class Record
    {
        public final String id;
        public final long firstSeen;
        public TaskKind kind;
        public Classification classification;
        public Status status;
        public int courierId;
        public long hutPos;
        public String item;
        public int count;
        /** Last computed effective priority; display only. */
        public int effective;

        public Record(final String id, final long firstSeen, final TaskKind kind, final Classification classification)
        {
            this.id = id;
            this.firstSeen = firstSeen;
            this.kind = kind;
            this.classification = classification;
            this.status = Status.QUEUED;
            this.courierId = -1;
        }
    }

    public enum EventType
    {
        CREATED,
        ASSIGNED,
        COMPLETED,
        FAILED
    }

    public record Event(EventType type, Record record, long leadTicks)
    {
    }

    private final Map<String, Record> records = new LinkedHashMap<>();
    private final KpiWindow kpis;

    public TaskBoard(final KpiWindow kpis)
    {
        this.kpis = kpis;
    }

    /**
     * Restores a record from the save. Only id, firstSeen, kind and class are saved; status is refreshed
     * by the next scan.
     */
    public void restore(final String id, final long firstSeen, final TaskKind kind, final Classification c)
    {
        records.putIfAbsent(id, new Record(id, firstSeen, kind, c));
    }

    /**
     * Applies one scan.
     *
     * @param observed  every task seen this scan
     * @param failedIds ids MineColonies reports as failed or cancelled (they are not counted as lead times)
     * @param now       game tick
     */
    public List<Event> update(final Collection<Observed> observed, final Set<String> failedIds, final long now)
    {
        final List<Event> events = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (final Observed o : observed)
        {
            seen.add(o.id());
            Record r = records.get(o.id());
            if (r == null)
            {
                r = new Record(o.id(), now, o.kind(), o.classification());
                records.put(o.id(), r);
                copy(o, r);
                events.add(new Event(EventType.CREATED, r, 0));
                if (r.status == Status.ASSIGNED)
                {
                    events.add(new Event(EventType.ASSIGNED, r, 0));
                }
                continue;
            }
            final boolean newlyAssigned = o.status() == Status.ASSIGNED
                && (r.status != Status.ASSIGNED || r.courierId != o.courierId());
            copy(o, r);
            if (newlyAssigned)
            {
                events.add(new Event(EventType.ASSIGNED, r, now - r.firstSeen));
            }
        }

        final Iterator<Record> it = records.values().iterator();
        while (it.hasNext())
        {
            final Record r = it.next();
            if (seen.contains(r.id))
            {
                continue;
            }
            it.remove();
            final long lead = Math.max(0, now - r.firstSeen);
            if (failedIds.contains(r.id))
            {
                kpis.recordFailure(now, r.classification.priorityClass(), r.hutPos);
                events.add(new Event(EventType.FAILED, r, lead));
            }
            else
            {
                kpis.recordCompletion(now, lead, r.classification.priorityClass(), r.hutPos);
                events.add(new Event(EventType.COMPLETED, r, lead));
            }
        }
        return events;
    }

    private static void copy(final Observed o, final Record r)
    {
        r.kind = o.kind();
        r.classification = o.classification();
        r.status = o.status();
        r.courierId = o.courierId();
        r.hutPos = o.hutPos();
        r.item = o.item();
        r.count = o.count();
    }

    @Nullable
    public Record get(final String id)
    {
        return records.get(id);
    }

    public Collection<Record> records()
    {
        return Collections.unmodifiableCollection(records.values());
    }

    public Map<PriorityClass, Integer> backlogByClass()
    {
        final Map<PriorityClass, Integer> out = new EnumMap<>(PriorityClass.class);
        for (final PriorityClass c : PriorityClass.values())
        {
            out.put(c, 0);
        }
        for (final Record r : records.values())
        {
            out.merge(r.classification.priorityClass(), 1, Integer::sum);
        }
        return out;
    }

    public KpiWindow kpis()
    {
        return kpis;
    }

    public void clear()
    {
        records.clear();
    }
}
