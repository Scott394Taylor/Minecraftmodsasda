package com.aexm.colonynations.war;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Government Phase 7 part 3 (spec 01 section 1.5 "Representation: real MineColonies citizens with a captive status when
 * loaded; an abstract count in the AI simulation"; docs/government/design.md section 25). Pure: the server's
 * {@code core/CaptiveKeeper} reads the colony, asks {@link #plan} what to change and applies it.
 * <ul>
 *   <li><b>Where</b> (25.1): a faction's captives live in its capital, while the capital is a real colony that is loaded
 *       (for an AI faction: awake). The abstract count ({@link CaptiveGroup}) stays the truth; the real citizens show it.</li>
 *   <li><b>How many</b> (25.1): an AI capital gives captives at most a quarter of its beds ({@link #BED_SHARE}), and its
 *       free people the rest; a player's colony only its free beds, so no citizen of the player's ever moves out.</li>
 *   <li><b>Status</b> (25.2): marked by UUID ({@link CaptiveMark}). Never a child: a new captive citizen is an adult, a
 *       child's mark is dropped, and children born in the colony are free.</li>
 *   <li><b>Work</b> (25.3): only the jobs the government's model documents ({@code captiveLabor.jobs}), never a guard,
 *       with skills held at half the free adults' average ({@link #skillCap}).</li>
 *   <li><b>Leaving</b> (25.4): when the count falls (ransom, exchange, release, flight), citizens leave the colony, newest
 *       first; manumitted ones stay where they are as free citizens ({@link #freeInPlace}). A captive citizen who is gone
 *       from the colony (died, removed) is gone from the count too: the real world wins.</li>
 * </ul>
 * Every number here is game balance.
 */
public final class CaptiveCitizens
{
    /** Share of an AI capital's beds captives may take. */
    public static final double BED_SHARE = 0.25;
    /** A captive's skills are held at this share of the colony's free adults' average (spec: "below free citizens' efficiency"). */
    public static final double SKILL_SHARE = Captives.LABOUR_EFFICIENCY;
    /** Server ticks between two checks of a colony that holds captives (2 seconds). */
    public static final int CHECK_TICKS = 40;

    /** Server config {@code government.captives.realCitizens}, set each tick by the server (tests keep the default). */
    public static volatile boolean active = true;

    /** One citizen of the colony, as the keeper sees it. */
    public record Citizen(int id, String uuid, boolean child)
    {
    }

    /**
     * What to change in one colony. {@code gone}: marks whose citizen no longer exists (each takes one from the count);
     * {@code drop}: marks removed, citizen stays (a child); {@code leave}: citizens who leave the colony with their mark;
     * {@code arrive}: one home faction id per new captive citizen.
     */
    public record Plan(List<CaptiveMark> gone, List<CaptiveMark> drop, List<CaptiveMark> leave, List<String> arrive)
    {
        public boolean empty()
        {
            return gone.isEmpty() && drop.isEmpty() && leave.isEmpty() && arrive.isEmpty();
        }
    }

    private CaptiveCitizens()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    public static boolean isCaptive(final WorldState state, final String uuid)
    {
        return mark(state, uuid) != null;
    }

    public static CaptiveMark mark(final WorldState state, final String uuid)
    {
        if (uuid == null)
        {
            return null;
        }
        for (final CaptiveMark m : state.captiveCitizens)
        {
            if (uuid.equals(m.uuid))
            {
                return m;
            }
        }
        return null;
    }

    /** Marks of citizens living in {@code settlement}. */
    public static List<CaptiveMark> in(final WorldState state, final String settlement)
    {
        final List<CaptiveMark> out = new ArrayList<>();
        for (final CaptiveMark m : state.captiveCitizens)
        {
            if (m.settlement.equals(settlement))
            {
                out.add(m);
            }
        }
        return out;
    }

    public static int count(final WorldState state, final String settlement)
    {
        int n = 0;
        for (final CaptiveMark m : state.captiveCitizens)
        {
            if (m.settlement.equals(settlement))
            {
                n++;
            }
        }
        return n;
    }

    /** {@code holder}'s captives who live as real citizens. */
    public static int living(final WorldState state, final String holder)
    {
        int n = 0;
        for (final CaptiveMark m : state.captiveCitizens)
        {
            if (m.holder.equals(holder))
            {
                n++;
            }
        }
        return n;
    }

    /** Where {@code holder}'s captives live as citizens: its capital, when that is a real colony; else null. */
    public static Settlement site(final WorldState state, final Nation holder)
    {
        if (holder == null || holder.capital == null)
        {
            return null;
        }
        final Settlement s = state.settlement(holder.capital);
        return s != null && s.state == SettlementState.REAL && s.colonyId >= 0 && holder.id.equals(s.nation) ? s : null;
    }

    /**
     * Captive citizens the colony takes now: an AI capital up to {@link #BED_SHARE} of its beds, a player's colony its
     * free beds ({@code beds - freeNow}); never more than are held.
     */
    public static int capacity(final boolean playerOwned, final int beds, final int freeNow, final int held)
    {
        final int room = playerOwned ? beds - freeNow : (int) Math.floor(beds * BED_SHARE + 1e-9);
        return Math.max(0, Math.min(held, room));
    }

    /** Captive citizens wanted in {@code s} now (0 when it is not its faction's site or the system is off). */
    public static int wanted(final WorldState state, final Settlement s, final int beds, final int freeNow)
    {
        final Nation n = s == null ? null : state.nation(s.nation);
        if (!active || !Captives.active || n == null || site(state, n) != s)
        {
            return 0;
        }
        return capacity(s.playerOwned, beds, freeNow, Captives.held(state, n.id));
    }

    // ------------------------------------------------------------------------------------------------ work

    /** Job ids (paths in the minecolonies namespace) {@code holder}'s captives may hold; empty when they may not work. */
    public static List<String> jobs(final Content content, final Nation holder)
    {
        if (!Captives.labours(content, holder))
        {
            return List.of();
        }
        final GovernmentDef.CaptiveLabor labour = Captives.def(content, holder).captiveLabor;
        return labour.jobs == null ? List.of() : labour.jobs;
    }

    /** Whether a captive may keep a job: never a guard, and only a documented one. */
    public static boolean jobAllowed(final List<String> jobs, final String jobPath, final boolean guard)
    {
        return !guard && jobPath != null && jobs.contains(jobPath);
    }

    /** Highest level a captive keeps in a skill whose average among the colony's free adults is {@code freeAverage}. */
    public static int skillCap(final double freeAverage)
    {
        return Math.max(1, (int) Math.floor(SKILL_SHARE * freeAverage + 1e-9));
    }

    // ------------------------------------------------------------------------------------------------ the plan

    /**
     * Design 25.1 to 25.4: what to change in {@code s}'s colony, given its citizens (by id), how many captive citizens it
     * should hold ({@link #wanted}) and how many may arrive in one check.
     */
    public static Plan plan(final WorldState state, final Settlement s, final Map<Integer, Citizen> citizens, final int wanted, final int perRun)
    {
        final List<CaptiveMark> gone = new ArrayList<>();
        final List<CaptiveMark> drop = new ArrayList<>();
        final List<CaptiveMark> leave = new ArrayList<>();
        final List<String> arrive = new ArrayList<>();
        final Nation n = state.nation(s.nation);
        final boolean site = wanted > 0 && n != null;

        // How many of each home faction the colony shows: homes with the most captives first, up to `wanted` in all.
        final Map<String, Integer> allot = new LinkedHashMap<>();
        if (site)
        {
            int left = wanted;
            for (final String h : Captives.homes(state, n.id))
            {
                final int take = Math.min(left, Captives.held(state, n.id, h));
                allot.put(h, take);
                left -= take;
            }
        }

        final Map<String, List<CaptiveMark>> kept = new LinkedHashMap<>();
        for (final CaptiveMark m : in(state, s.id))
        {
            final Citizen c = citizens.get(m.citizen);
            if (c == null || !m.uuid.equals(c.uuid()))
            {
                gone.add(m);
            }
            else if (c.child())
            {
                drop.add(m);
            }
            else if (!site || !m.holder.equals(n.id) || allot.getOrDefault(m.home, 0) <= 0)
            {
                leave.add(m);
            }
            else
            {
                kept.computeIfAbsent(m.home, k -> new ArrayList<>()).add(m);
            }
        }
        for (final Map.Entry<String, List<CaptiveMark>> e : kept.entrySet())
        {
            final List<CaptiveMark> marks = e.getValue();
            final int excess = marks.size() - allot.getOrDefault(e.getKey(), 0);
            if (excess > 0)
            {
                // Newest first: the latest to arrive leave first.
                marks.sort(Comparator.comparingLong((CaptiveMark m) -> -m.since).thenComparingInt(m -> -m.citizen));
                leave.addAll(marks.subList(0, excess));
            }
        }
        for (final Map.Entry<String, Integer> e : allot.entrySet())
        {
            final int have = Math.min(e.getValue(), kept.getOrDefault(e.getKey(), List.of()).size());
            for (int i = have; i < e.getValue() && arrive.size() < perRun; i++)
            {
                arrive.add(e.getKey());
            }
        }
        return new Plan(gone, drop, leave, arrive);
    }

    // ------------------------------------------------------------------------------------------------ changes

    public static void add(final WorldState state, final Settlement s, final int citizen, final String uuid, final String holder, final String home,
                           final long day)
    {
        if (!isCaptive(state, uuid))
        {
            state.captiveCitizens.add(new CaptiveMark(s.id, citizen, uuid, holder, home, day));
        }
    }

    public static void unmark(final WorldState state, final CaptiveMark m)
    {
        state.captiveCitizens.remove(m);
    }

    /** A captive citizen is gone from the colony (died, removed): the mark goes and the count falls by one (real wins). */
    public static void lost(final WorldState state, final CaptiveMark m)
    {
        state.captiveCitizens.remove(m);
        Captives.remove(state, m.holder, m.home, 1);
    }

    /**
     * Manumission (design 25.4): up to {@code count} of {@code home}'s people held by {@code holder} who live as citizens
     * are freed where they live: the mark goes, the citizen stays, and its settlement counts one more free person.
     * Returns how many were freed this way (the caller takes them off the abstract count).
     */
    public static int freeInPlace(final WorldState state, final String holder, final String home, final int count)
    {
        int freed = 0;
        for (final CaptiveMark m : List.copyOf(state.captiveCitizens))
        {
            if (freed >= count)
            {
                break;
            }
            if (m.holder.equals(holder) && m.home.equals(home))
            {
                state.captiveCitizens.remove(m);
                final Settlement s = state.settlement(m.settlement);
                if (s != null)
                {
                    s.population += 1;
                }
                freed++;
            }
        }
        return freed;
    }

    /** Marks in settlements that no longer have a colony (gone, a ruin): dropped, the count stays (they are held abstractly). */
    public static int dropOrphans(final WorldState state)
    {
        final int before = state.captiveCitizens.size();
        state.captiveCitizens.removeIf(m -> {
            final Settlement s = state.settlement(m.settlement);
            return s == null || s.state != SettlementState.REAL || s.colonyId < 0;
        });
        return before - state.captiveCitizens.size();
    }
}
