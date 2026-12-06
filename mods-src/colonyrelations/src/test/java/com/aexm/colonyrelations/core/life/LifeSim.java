package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.Compatibility;
import com.aexm.colonyrelations.core.StatMath;
import com.aexm.colonyrelations.core.life.LifeView.Person;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A stand-in colony for the life-path rules: no Minecraft, same maths (StatMath, Compatibility, the drift of
 * RelationshipRecord#catchUp) and the same adults-only gate. It plays the parts the game side plays in a real world:
 * familiarity from working and living together, the ring arriving (or not), the Wedding Blessing running out to its
 * default, and the wedding at noon.
 */
public class LifeSim implements Relations, LifeView
{
    private static final Trait[] TRAITS = Trait.values();
    /** Relative spawn weights from data/colonyrelations/traits (Phase 1 report). */
    private static final int[] WEIGHTS = {10, 10, 8, 10, 10, 6, 10, 9, 10, 8, 10, 9};

    private static final class Rec
    {
        final EnumMap<Stat, Float> stats = new EnumMap<>(Stat.class);
        RomanticState state = RomanticState.NONE;
        long lastContact;
        int memories;

        float get(final Stat s)
        {
            return stats.getOrDefault(s, 0f);
        }
    }

    public final List<Person> people = new ArrayList<>();
    public final Map<Integer, List<Trait>> traits = new HashMap<>();
    public final Map<Long, Rec> records = new HashMap<>();
    public final Map<String, Long> marks = new HashMap<>();
    public final Map<LifeSignal, Integer> signals = new EnumMap<>(LifeSignal.class);
    public final Map<LifeSignal, Long> firstDay = new EnumMap<>(LifeSignal.class);
    public final LifeTuning tuning = LifeTuning.defaults();
    public final Random rnd;
    /**
     * Days until a requested ring turns up (a Blacksmith with gold and a gem, or one put in the warehouse; one day is an
     * assumption for a colony that has a Blacksmith). With ringlessProposals on, the proposer goes ahead without one
     * after {@link #ringGiveUpDays}.
     */
    public int ringDeliveryDays = 1;
    public int ringGiveUpDays = 2;
    /** Wedding Blessing window (its JSON says 1 day) before the default "simple ceremony" applies. */
    public int blessingWindowDays = 1;
    /** The game's maxRecordsPerCitizen (spec default 24). */
    public int maxRecords = 24;
    /** False models a colony whose chunks are not loaded: no Familiarity from working, living or standing together. */
    public boolean ambientOn = true;
    /** Records dropped by the cap, for the report. */
    public int dropped;
    public long day;
    public long firstMarriageDay = -1;
    public int marriages;
    private final Map<String, Long> weddings = new HashMap<>();

    public LifeSim(final long seed, final int adults, final int children)
    {
        rnd = new Random(seed);
        final int total = adults + children;
        for (int i = 0; i < total; i++)
        {
            final boolean child = i >= adults;
            final String work = child || rnd.nextFloat() < 0.15f ? null : "w" + rnd.nextInt(Math.max(1, adults / 3));
            people.add(new Person(i, child, i % 2 == 0, work, "h" + rnd.nextInt(Math.max(1, total / 4))));
            final List<Trait> rolled = new ArrayList<>();
            while (rolled.size() < 2)
            {
                final Trait t = roll();
                if (!rolled.contains(t))
                {
                    rolled.add(t);
                }
            }
            traits.put(i, rolled);
        }
    }

    private Trait roll()
    {
        int total = 0;
        for (final int w : WEIGHTS)
        {
            total += w;
        }
        int r = rnd.nextInt(total);
        for (int i = 0; i < TRAITS.length; i++)
        {
            r -= WEIGHTS[i];
            if (r < 0)
            {
                return TRAITS[i];
            }
        }
        return TRAITS[0];
    }

    // ---- running -----------------------------------------------------------------------------------------------------

    public void runDays(final int days)
    {
        for (int d = 0; d < days; d++)
        {
            if (ambientOn)
            {
                ambient();
            }
            for (int hour = 0; hour < 24; hour++)
            {
                final LifeEngine engine = new LifeEngine(this, this, tuning, rnd, this::onSignal);
                if (hour == 0)
                {
                    engine.daily(day);
                    rings();
                    blessings();
                }
                if (hour == 12)
                {
                    weddings();
                }
                engine.hour(day, hour);
            }
            drift();
            day++;
        }
    }

    private void onSignal(final LifeSignal signal, final int a, final int b)
    {
        signals.merge(signal, 1, Integer::sum);
        firstDay.putIfAbsent(signal, day);
    }

    /** Phase 1's scheduler: +2 Familiarity a day for coworkers and housemates, plus time spent near each other. */
    private void ambient()
    {
        for (final Person a : people)
        {
            for (final Person b : people)
            {
                if (a.id() == b.id())
                {
                    continue;
                }
                final boolean work = a.work() != null && a.work().equals(b.work());
                final boolean home = a.home().equals(b.home());
                if (work || home)
                {
                    modify(a.id(), b.id(), Stat.FAMILIARITY, 2f + rnd.nextFloat() * 3f, "ambient");
                }
            }
        }
    }

    private void rings()
    {
        for (final Map.Entry<String, Long> e : new ArrayList<>(marks.entrySet()))
        {
            if (e.getKey().startsWith("ring|"))
            {
                final String ok = "ringok|" + e.getKey().substring(5);
                final long waited = day - e.getValue();
                if (!marks.containsKey(ok) && waited >= ringDeliveryDays)
                {
                    marks.put(ok, LifeEngine.RING_HELD);
                }
                else if (!marks.containsKey(ok) && tuning.ringlessProposals && waited >= ringGiveUpDays)
                {
                    marks.put(ok, LifeEngine.RING_WITHOUT);
                }
            }
        }
    }

    private void blessings()
    {
        for (final Map.Entry<String, Long> e : new ArrayList<>(marks.entrySet()))
        {
            if (e.getKey().startsWith("engaged|") && day - e.getValue() >= blessingWindowDays && !weddings.containsKey(e.getKey()))
            {
                weddings.put(e.getKey(), day + 1);
            }
        }
    }

    private void weddings()
    {
        for (final Map.Entry<String, Long> e : new ArrayList<>(weddings.entrySet()))
        {
            if (day >= e.getValue())
            {
                final String[] parts = e.getKey().split("\\|");
                final int a = Integer.parseInt(parts[1]);
                final int b = Integer.parseInt(parts[2]);
                weddings.remove(e.getKey());
                marks.remove(e.getKey());
                if (setBond(a, b, RomanticState.MARRIED))
                {
                    marriages++;
                    if (firstMarriageDay < 0)
                    {
                        firstMarriageDay = day;
                    }
                }
            }
        }
    }

    /** The same daily drift as RelationshipRecord#catchUp. */
    private void drift()
    {
        final long next = day + 1;
        for (final Map.Entry<Long, Rec> e : records.entrySet())
        {
            final Rec r = e.getValue();
            final int from = (int) (e.getKey() >> 32);
            final int to = (int) (long) e.getKey();
            final long apart = next - r.lastContact;
            if (apart > 0)
            {
                if (apart % 7 == 0)
                {
                    set(r, Stat.FAMILIARITY, r.get(Stat.FAMILIARITY) - 1);
                }
                final float base = Compatibility.baseline(traits.get(from), traits.get(to), false, false, 0);
                final float aff = r.get(Stat.AFFINITY);
                set(r, Stat.AFFINITY, Math.abs(aff - base) <= 1f ? base : aff + Math.signum(base - aff));
            }
            if (next % 5 == 0 && r.state != RomanticState.COURTING && r.state != RomanticState.ENGAGED && r.state != RomanticState.MARRIED)
            {
                set(r, Stat.ROMANCE, r.get(Stat.ROMANCE) - 1);
            }
            set(r, Stat.TENSION, r.get(Stat.TENSION) - (traits.get(from).contains(Trait.CHEERFUL) ? 10 : 5));
            interest(r);
        }
    }

    // ---- Relations ---------------------------------------------------------------------------------------------------

    private static long key(final int from, final int to)
    {
        return ((long) from << 32) | (to & 0xffffffffL);
    }

    private Rec rec(final int from, final int to)
    {
        final Rec existing = records.get(key(from, to));
        if (existing != null)
        {
            return existing;
        }
        final Rec created = new Rec();
        records.put(key(from, to), created);
        enforceCap(from, created);
        return created;
    }

    /** ColonyBook#enforceCap: past maxRecords, a citizen drops the least familiar record that is not family or a bond. */
    private void enforceCap(final int from, final Rec keep)
    {
        final List<Integer> own = known(from);
        while (own.size() > maxRecords)
        {
            int weakest = -1;
            for (final int to : own)
            {
                final Rec r = records.get(key(from, to));
                if (r == keep || r.state != RomanticState.NONE || related(from, to))
                {
                    continue;
                }
                if (weakest < 0 || r.get(Stat.FAMILIARITY) < records.get(key(from, weakest)).get(Stat.FAMILIARITY))
                {
                    weakest = to;
                }
            }
            if (weakest < 0)
            {
                return;
            }
            own.remove((Integer) weakest);
            records.remove(key(from, weakest));
            dropped++;
        }
    }

    /** Test helper (Phase 4 trigger tests): sets a stat directly, no trait multiplier or diminishing returns. */
    public void force(final int from, final int to, final Stat stat, final float value)
    {
        set(rec(from, to), stat, value);
    }

    private static void set(final Rec r, final Stat stat, final float value)
    {
        r.stats.put(stat, stat.clamp(value));
    }

    private void interest(final Rec r)
    {
        if (r.state == RomanticState.NONE && r.get(Stat.ROMANCE) >= 20)
        {
            r.state = RomanticState.INTERESTED;
        }
        else if (r.state == RomanticState.INTERESTED && r.get(Stat.ROMANCE) < 10)
        {
            r.state = RomanticState.NONE;
        }
    }

    private boolean gate(final int a, final int b)
    {
        return !people.get(a).child() && !people.get(b).child() && !related(a, b);
    }

    @Override
    public float get(final int from, final int to, final Stat stat)
    {
        final Rec r = records.get(key(from, to));
        return r == null ? 0f : r.get(stat);
    }

    @Override
    public float modify(final int from, final int to, final Stat stat, final float amount, final String reason)
    {
        if (stat == Stat.ROMANCE && !gate(from, to))
        {
            return 0f;
        }
        final Rec r = rec(from, to);
        final float before = r.get(stat);
        set(r, stat, before + StatMath.applied(amount, StatMath.traitMultiplier(traits.get(from), stat, amount), before, stat));
        r.lastContact = day;
        interest(r);
        return r.get(stat) - before;
    }

    @Override
    public RomanticState state(final int from, final int to)
    {
        final Rec r = records.get(key(from, to));
        return r == null ? RomanticState.NONE : r.state;
    }

    @Override
    public boolean setBond(final int a, final int b, final RomanticState state)
    {
        if (state.romantic() && !gate(a, b))
        {
            return false;
        }
        rec(a, b).state = state;
        rec(b, a).state = state;
        return true;
    }

    @Override
    public void remember(final int from, final int to, final String eventId, final int valence, final boolean permanent)
    {
        rec(from, to).memories++;
    }

    @Override
    public List<Integer> known(final int from)
    {
        final List<Integer> out = new ArrayList<>();
        for (final Long k : records.keySet())
        {
            if ((int) (k >> 32) == from)
            {
                out.add((int) (long) k);
            }
        }
        out.sort(null);
        return out;
    }

    @Override
    public List<Trait> traits(final int citizenId)
    {
        return traits.get(citizenId);
    }

    @Override
    public long mark(final String key, final long fallback)
    {
        return marks.getOrDefault(key, fallback);
    }

    @Override
    public void setMark(final String key, final long value)
    {
        marks.put(key, value);
    }

    @Override
    public void clearMark(final String key)
    {
        marks.remove(key);
    }

    @Override
    public List<String> markKeys(final String prefix)
    {
        final List<String> out = new ArrayList<>();
        for (final String key : marks.keySet())
        {
            if (key.startsWith(prefix))
            {
                out.add(key);
            }
        }
        return out;
    }

    // ---- LifeView ----------------------------------------------------------------------------------------------------

    @Override
    public List<Person> people()
    {
        return people;
    }

    /** Fixture families: citizens 0 and 1 are the parents of every child, so children are related to them. */
    @Override
    public boolean related(final int a, final int b)
    {
        final boolean aChild = people.get(a).child();
        final boolean bChild = people.get(b).child();
        return (aChild && (b <= 1 || bChild)) || (bChild && a <= 1);
    }

    /** Count of unordered pairs in a state. */
    public int pairsIn(final RomanticState state)
    {
        int n = 0;
        for (final Rec r : records.values())
        {
            n += r.state == state ? 1 : 0;
        }
        return state == RomanticState.INTERESTED ? n : n / 2;
    }

    public boolean anyChildRomance()
    {
        for (final Map.Entry<Long, Rec> e : records.entrySet())
        {
            final int from = (int) (e.getKey() >> 32);
            final int to = (int) (long) e.getKey();
            if ((people.get(from).child() || people.get(to).child())
                && (e.getValue().get(Stat.ROMANCE) > 0 || e.getValue().state.romantic()))
            {
                return true;
            }
        }
        return false;
    }
}
