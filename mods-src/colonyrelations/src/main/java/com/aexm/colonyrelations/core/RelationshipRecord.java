package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.Memory;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.StatChange;
import com.aexm.colonyrelations.api.Tier;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One directed relationship record (spec section 3). Pure data + drift arithmetic; no Minecraft classes, so the
 * maths and the save/load round trip are unit-tested.
 * <p>
 * Stored by party keys ("c:12", "p:&lt;uuid&gt;"), never by entity ids, so records survive restarts (citizen ids are
 * saved by MineColonies and restored as-is; Ground Truth §Q10).
 */
public final class RelationshipRecord implements IRelationship
{
    public static final int MAX_MEMORIES = 12;
    private static final int MAX_DRIFT_DAYS = 400;
    private static final int GIFT_HISTORY_DAYS = 10;

    final String fromKey;
    final String toKey;
    private final EnumMap<Stat, Float> stats = new EnumMap<>(Stat.class);
    private final EnumMap<Stat, StatChange> lastChanges = new EnumMap<>(Stat.class);
    private final List<Memory> memories = new ArrayList<>();
    private final Map<String, Long> giftDays = new HashMap<>();
    private RomanticState state = RomanticState.NONE;
    private long lastContactDay;
    private long lastDriftDay;

    /** Filled in by the service on every read; tiers depend on the owner's traits so they are never saved. */
    private transient Tier tier = Tier.STRANGER;
    private transient PartyRef from;
    private transient PartyRef to;

    public RelationshipRecord(final String fromKey, final String toKey, final long today)
    {
        this.fromKey = fromKey;
        this.toKey = toKey;
        this.lastContactDay = today;
        this.lastDriftDay = today;
    }

    // ---- codec ---------------------------------------------------------------------------------------------------

    private static final Codec<Map<String, Float>> STATS_CODEC = Codec.unboundedMap(Codec.STRING, Codec.FLOAT);
    private static final Codec<Map<String, StatChange>> CHANGES_CODEC = Codec.unboundedMap(Codec.STRING, StatChange.CODEC);
    private static final Codec<Map<String, Long>> GIFTS_CODEC = Codec.unboundedMap(Codec.STRING, Codec.LONG);

    public static final Codec<RelationshipRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("from").forGetter(r -> r.fromKey),
        Codec.STRING.fieldOf("to").forGetter(r -> r.toKey),
        STATS_CODEC.optionalFieldOf("stats", Map.of()).forGetter(RelationshipRecord::statsById),
        Codec.STRING.optionalFieldOf("state", "none").forGetter(r -> r.state.id()),
        CHANGES_CODEC.optionalFieldOf("last", Map.of()).forGetter(RelationshipRecord::changesById),
        Memory.CODEC.listOf().optionalFieldOf("memories", List.of()).forGetter(r -> r.memories),
        GIFTS_CODEC.optionalFieldOf("gifts", Map.of()).forGetter(r -> r.giftDays),
        Codec.LONG.optionalFieldOf("contact", 0L).forGetter(r -> r.lastContactDay),
        Codec.LONG.optionalFieldOf("drift", 0L).forGetter(r -> r.lastDriftDay)
    ).apply(i, RelationshipRecord::decode));

    private static RelationshipRecord decode(final String from, final String to, final Map<String, Float> stats, final String state,
        final Map<String, StatChange> last, final List<Memory> memories, final Map<String, Long> gifts, final long contact, final long drift)
    {
        final RelationshipRecord r = new RelationshipRecord(from, to, drift);
        stats.forEach((k, v) -> {
            final Stat s = Stat.byId(k);
            if (s != null)
            {
                r.stats.put(s, s.clamp(v));
            }
        });
        last.forEach((k, v) -> {
            final Stat s = Stat.byId(k);
            if (s != null)
            {
                r.lastChanges.put(s, v);
            }
        });
        r.state = RomanticState.byId(state);
        r.memories.addAll(memories);
        r.giftDays.putAll(gifts);
        r.lastContactDay = contact;
        return r;
    }

    private Map<String, Float> statsById()
    {
        final Map<String, Float> out = new HashMap<>();
        stats.forEach((k, v) -> {
            if (v != 0f)
            {
                out.put(k.id(), v);
            }
        });
        return out;
    }

    private Map<String, StatChange> changesById()
    {
        final Map<String, StatChange> out = new HashMap<>();
        lastChanges.forEach((k, v) -> out.put(k.id(), v));
        return out;
    }

    // ---- values --------------------------------------------------------------------------------------------------

    @Override
    public float get(final Stat stat)
    {
        return stats.getOrDefault(stat, 0f);
    }

    /** Sets a stat (clamped) without recording a reason; use {@link #change} for anything a player can see. */
    public void set(final Stat stat, final float value)
    {
        stats.put(stat, stat.clamp(value));
    }

    /**
     * Adds an already-computed delta, clamps, and records it as the stat's last change.
     *
     * @return the change that actually happened after clamping.
     */
    public float change(final Stat stat, final float delta, final String reason, final long day)
    {
        final float before = get(stat);
        final float after = stat.clamp(before + delta);
        stats.put(stat, after);
        final float real = after - before;
        if (real != 0f)
        {
            lastChanges.put(stat, new StatChange(real, reason, day));
        }
        return real;
    }

    @Override
    public @Nullable StatChange lastChange(final Stat stat)
    {
        return lastChanges.get(stat);
    }

    @Override
    public RomanticState state()
    {
        return state;
    }

    /** Raw setter; callers must go through the service, which applies RomanceGate. */
    void setStateUnchecked(final RomanticState state)
    {
        this.state = state;
    }

    @Override
    public List<Memory> memories()
    {
        return Collections.unmodifiableList(memories);
    }

    /** Adds a memory; when more than 12 non-permanent memories exist the oldest non-permanent one rolls off. */
    public void remember(final Memory memory)
    {
        memories.add(memory);
        long transientCount = memories.stream().filter(m -> !m.permanent()).count();
        for (int i = 0; i < memories.size() && transientCount > MAX_MEMORIES; )
        {
            if (!memories.get(i).permanent())
            {
                memories.remove(i);
                transientCount--;
            }
            else
            {
                i++;
            }
        }
    }

    /** Net valence count of memories (positive minus negative), for the compatibility baseline. */
    public int memoryNet()
    {
        int n = 0;
        for (final Memory m : memories)
        {
            n += Integer.signum(m.valence());
        }
        return n;
    }

    public void touch(final long today)
    {
        lastContactDay = Math.max(lastContactDay, today);
    }

    public long lastContactDay()
    {
        return lastContactDay;
    }

    /** Day the same item was last given, or −1. */
    public long lastGiftDay(final String itemId)
    {
        return giftDays.getOrDefault(itemId, -1L);
    }

    public void recordGift(final String itemId, final long today)
    {
        giftDays.put(itemId, today);
        giftDays.values().removeIf(d -> today - d > GIFT_HISTORY_DAYS);
    }

    // ---- drift (lazy catch-up, spec sections 3 and 11) ----------------------------------------------------------

    /**
     * Applies natural drift for every whole day since the last catch-up. Day d counts as "apart" when no contact
     * happened on or after it ({@code d > lastContactDay}).
     * <ul>
     *     <li>Familiarity −1 per 7 consecutive days apart.</li>
     *     <li>Affinity 1 per day apart toward {@code affinityBaseline} (deviation: the spec says per day; applying it only on
     *     days apart keeps active friendships from eroding while you interact daily; see docs/phase-1-report.md).</li>
     *     <li>Respect −1 every 14 days.</li>
     *     <li>Romance −1 every 5 days unless Courting, Engaged or Married.</li>
     *     <li>Tension −5 per day (−10 when the owner is Cheerful).</li>
     * </ul>
     *
     * @return true if anything changed.
     */
    public boolean catchUp(final long today, final float affinityBaseline, final boolean cheerful)
    {
        if (today <= lastDriftDay)
        {
            return false;
        }
        final long start = Math.max(lastDriftDay + 1, today - MAX_DRIFT_DAYS);
        final EnumMap<Stat, Float> before = new EnumMap<>(stats);
        for (long d = start; d <= today; d++)
        {
            final long apart = d - lastContactDay;
            if (apart > 0)
            {
                if (apart % 7 == 0)
                {
                    set(Stat.FAMILIARITY, get(Stat.FAMILIARITY) - 1);
                }
                final float aff = get(Stat.AFFINITY);
                if (Math.abs(aff - affinityBaseline) <= 1f)
                {
                    set(Stat.AFFINITY, affinityBaseline);
                }
                else
                {
                    set(Stat.AFFINITY, aff + Math.signum(affinityBaseline - aff));
                }
            }
            if (d % 14 == 0)
            {
                set(Stat.RESPECT, get(Stat.RESPECT) - 1);
            }
            if (d % 5 == 0 && state != RomanticState.COURTING && state != RomanticState.ENGAGED && state != RomanticState.MARRIED)
            {
                set(Stat.ROMANCE, get(Stat.ROMANCE) - 1);
            }
            set(Stat.TENSION, get(Stat.TENSION) - (cheerful ? 10 : 5));
        }
        lastDriftDay = today;
        return !before.equals(stats);
    }

    // ---- view ----------------------------------------------------------------------------------------------------

    void bind(final PartyRef from, final PartyRef to, final Tier tier)
    {
        this.from = from;
        this.to = to;
        this.tier = tier;
    }

    @Override
    public PartyRef from()
    {
        return from;
    }

    @Override
    public PartyRef to()
    {
        return to;
    }

    @Override
    public Tier tier()
    {
        return tier;
    }

    @Override
    public boolean exists()
    {
        return true;
    }

    public String fromKey()
    {
        return fromKey;
    }

    public String toKey()
    {
        return toKey;
    }
}
