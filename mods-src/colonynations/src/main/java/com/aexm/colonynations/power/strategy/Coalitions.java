package com.aexm.colonynations.power.strategy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.persist.WorldState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Finds balancing coalitions each dawn after the strategies (spec 04 section 4; docs/power/design.md section 13.9). For
 * every target, the factions following Balance toward it are grouped by alliances and defensive pacts among them; each
 * group of at least {@code minMembers} is a coalition. A coalition keeps its id while it shares a member with the
 * day before. Pure.
 */
public final class Coalitions
{
    private Coalitions()
    {
    }

    public enum Kind
    {
        FORMED, CHANGED, DISSOLVED
    }

    public record Change(Kind kind, Coalition coalition)
    {
    }

    /** Runs the day: rewrites {@code WorldState.coalitions} and returns the changes (none on the very first run). */
    public static List<Change> run(final WorldState state, final Content content, final long day)
    {
        final boolean first = state.coalitionsDay < 0;
        final int min = Math.max(2, content.threat().effects.coalition.minMembers);
        final Map<String, Set<String>> balancers = new LinkedHashMap<>();
        if (StrategyEffects.enabled)
        {
            for (final StrategyRecord r : state.strategies.values())
            {
                if (r != null && r.strategy() == Strategy.BALANCE)
                {
                    balancers.computeIfAbsent(r.target, k -> new TreeSet<>()).add(r.observer);
                }
            }
        }
        final Map<String, Set<String>> bound = new HashMap<>();
        for (final Treaty t : state.treaties)
        {
            if (t.a != null && t.b != null && StrategyDay.BINDING.contains(t.type) && Treaties.running(t, day))
            {
                bound.computeIfAbsent(t.a, k -> new HashSet<>()).add(t.b);
                bound.computeIfAbsent(t.b, k -> new HashSet<>()).add(t.a);
            }
        }
        final List<Coalition> before = new ArrayList<>(state.coalitions);
        final Set<Coalition> matched = new HashSet<>();
        final List<Coalition> next = new ArrayList<>();
        final List<Change> changes = new ArrayList<>();
        for (final Map.Entry<String, Set<String>> e : balancers.entrySet())
        {
            for (final List<String> group : groups(e.getValue(), bound))
            {
                if (group.size() < min)
                {
                    continue;
                }
                Coalition c = null;
                for (final Coalition old : before)
                {
                    if (!matched.contains(old) && e.getKey().equals(old.target) && shares(old.members, group))
                    {
                        c = old;
                        break;
                    }
                }
                if (c == null)
                {
                    c = new Coalition();
                    c.id = state.newId("coalition");
                    c.target = e.getKey();
                    c.formedDay = day;
                    c.members = new ArrayList<>(group);
                    if (!first)
                    {
                        changes.add(new Change(Kind.FORMED, c));
                    }
                }
                else
                {
                    matched.add(c);
                    if (!c.members.equals(group) && !first)
                    {
                        c.members = new ArrayList<>(group);
                        changes.add(new Change(Kind.CHANGED, c));
                    }
                    c.members = new ArrayList<>(group);
                }
                c.day = day;
                next.add(c);
            }
        }
        for (final Coalition old : before)
        {
            if (!matched.contains(old) && !first)
            {
                changes.add(new Change(Kind.DISSOLVED, old));
            }
        }
        state.coalitions.clear();
        state.coalitions.addAll(next);
        state.coalitionsDay = day;
        return changes;
    }

    /** Connected groups of {@code members} along {@code bound} edges between members, each sorted. */
    static List<List<String>> groups(final Set<String> members, final Map<String, Set<String>> bound)
    {
        final List<List<String>> out = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (final String start : members)
        {
            if (!seen.add(start))
            {
                continue;
            }
            final TreeSet<String> group = new TreeSet<>();
            final List<String> todo = new ArrayList<>(List.of(start));
            while (!todo.isEmpty())
            {
                final String x = todo.remove(todo.size() - 1);
                group.add(x);
                for (final String y : bound.getOrDefault(x, Set.of()))
                {
                    if (members.contains(y) && seen.add(y))
                    {
                        todo.add(y);
                    }
                }
            }
            out.add(new ArrayList<>(group));
        }
        return out;
    }

    private static boolean shares(final List<String> a, final List<String> b)
    {
        for (final String x : a)
        {
            if (b.contains(x))
            {
                return true;
            }
        }
        return false;
    }

    /** Coalitions against {@code target}. */
    public static List<Coalition> against(final WorldState state, final String target)
    {
        final List<Coalition> out = new ArrayList<>();
        for (final Coalition c : state.coalitions)
        {
            if (target.equals(c.target))
            {
                out.add(c);
            }
        }
        return out;
    }

    /** Coalitions {@code member} belongs to. */
    public static List<Coalition> of(final WorldState state, final String member)
    {
        final List<Coalition> out = new ArrayList<>();
        for (final Coalition c : state.coalitions)
        {
            if (c.members.contains(member))
            {
                out.add(c);
            }
        }
        return out;
    }
}
