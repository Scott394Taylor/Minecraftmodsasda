package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Religion Phase 5a part 3 (spec 07 section 3, spec 08 section 4.4; docs/religion/design.md sections 5.3 and 22):
 * pilgrimage centres and the pilgrimages that go to them. Pure Java (unit-tested in {@code PilgrimageTest}).
 * <ul>
 *   <li><b>Destinations</b> come from providers registered by id ({@link #registerDestinations}). Religion's own
 *       ({@link #CAPITAL_TEMPLE}) lists each standing faction's capital whose highest temple is at least level
 *       {@link #MIN_TEMPLE}, weight 1; Capital Settlements (spec 08) registers its Great Temples (weight 2). A destination
 *       counts only while its settlement stands, is held by the named faction and that faction's state religion is the
 *       tradition asked for.</li>
 *   <li><b>Pilgrimages</b> are the customs of kind {@link #KIND} (Latin pilgrimage, Ise, Eleusis, Hajj). A tradition's
 *       pilgrimage is kept only while it has a destination somewhere ({@link #reachable}); then every faction of that
 *       religion keeps it like its other customs (devotion, Legitimacy for the Hajj; 2% of adherents away for the working
 *       days, money for the Hajj). Each faction's pilgrims go to the destination with the highest weight, then the one
 *       nearest its capital ({@link #choose}).</li>
 * </ul>
 * The registry and the published reach are static (like {@code PowerService.register}); the chosen destination is saved
 * in {@code ReligionRecord.State.pilgrimageTo}.
 */
public final class Pilgrimages
{
    public static final String KIND = "pilgrimage";
    /** Religion's own provider: the capital's highest temple, from this level. */
    public static final String CAPITAL_TEMPLE = "colonynations:capital_temple";
    public static final int MIN_TEMPLE = 3;
    public static final double CAPITAL_TEMPLE_WEIGHT = 1;

    /** A pilgrimage centre: a settlement, the faction that holds it, and how strongly it draws pilgrims (more is first). */
    public record Destination(String settlementId, String factionId, double weight)
    {
    }

    /** Lists the pilgrimage centres a module knows for {@code tradition} (a tradition id). Server thread, once a day. */
    @FunctionalInterface
    public interface Provider
    {
        List<Destination> destinations(WorldState state, String tradition);
    }

    /** A faction's pilgrims set out today for {@code settlement} (held by {@code host}) to keep {@code custom}. */
    public record Departure(String faction, String settlement, String host, String custom)
    {
    }

    /** {@code enabled}: off, no tradition has a centre, so no pilgrimage is kept. */
    public record Settings(boolean enabled)
    {
        public static Settings defaults()
        {
            return new Settings(true);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    private static final Map<String, Provider> PROVIDERS = new ConcurrentHashMap<>();
    private static volatile Set<String> reachable = Set.of();

    static
    {
        PROVIDERS.put(CAPITAL_TEMPLE, Pilgrimages::capitalTemples);
    }

    private Pilgrimages()
    {
    }

    /** Settings and the published reach back to their defaults; the registered providers stay. */
    public static void reset()
    {
        settings = Settings.defaults();
        reachable = Set.of();
    }

    /**
     * Registers (or with a null provider removes) the destinations of a module, by id ({@code modid:name}); a provider with
     * the same id is replaced. Religion's own is {@link #CAPITAL_TEMPLE}.
     */
    public static void registerDestinations(final String id, final Provider provider)
    {
        if (id == null)
        {
            return;
        }
        if (provider == null)
        {
            PROVIDERS.remove(id);
        }
        else
        {
            PROVIDERS.put(id, provider);
        }
    }

    /** Whether {@code tradition} had a pilgrimage centre at the last religion day (its pilgrimages are kept). */
    public static boolean reachable(final String tradition)
    {
        return tradition != null && reachable.contains(tradition);
    }

    /** Whether {@code c} is a pilgrimage that cannot be kept today (no centre of its tradition). */
    public static boolean unreachable(final CustomDef c)
    {
        return c != null && KIND.equals(c.kind) && !reachable(c.tradition);
    }

    /** Religion's own provider: each standing faction of {@code tradition} whose capital has a temple of level 3 or more. */
    static List<Destination> capitalTemples(final WorldState state, final String tradition)
    {
        final List<Destination> out = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            final ReligionRecord.State st = n.ended() ? null : state.religion.state(n.id);
            final ReligionRecord.Town town = n.capital == null ? null : state.religion.towns.get(n.capital);
            if (st != null && tradition.equals(st.religion) && town != null && town.temple >= MIN_TEMPLE)
            {
                out.add(new Destination(n.capital, n.id, CAPITAL_TEMPLE_WEIGHT));
            }
        }
        return out;
    }

    /**
     * Every provider's destinations of {@code tradition}, one per settlement (the highest weight), kept where the settlement
     * stands, is held by the named faction and that faction's state religion is the tradition; by settlement id. A provider
     * that throws is skipped.
     */
    public static List<Destination> destinations(final WorldState state, final String tradition)
    {
        final Map<String, Destination> best = new TreeMap<>();
        if (tradition == null)
        {
            return List.of();
        }
        for (final Map.Entry<String, Provider> p : new TreeMap<>(PROVIDERS).entrySet())
        {
            final List<Destination> list;
            try
            {
                list = p.getValue().destinations(state, tradition);
            }
            catch (final RuntimeException e)
            {
                continue;
            }
            if (list == null)
            {
                continue;
            }
            for (final Destination d : list)
            {
                if (valid(state, tradition, d) && (!best.containsKey(d.settlementId()) || best.get(d.settlementId()).weight() < d.weight()))
                {
                    best.put(d.settlementId(), d);
                }
            }
        }
        return new ArrayList<>(best.values());
    }

    private static boolean valid(final WorldState state, final String tradition, final Destination d)
    {
        if (d == null || d.settlementId() == null || d.factionId() == null || !(d.weight() > 0) || !Double.isFinite(d.weight()))
        {
            return false;
        }
        final Settlement s = state.settlement(d.settlementId());
        final Nation n = state.nation(d.factionId());
        final ReligionRecord.State st = n == null || n.ended() ? null : state.religion.state(n.id);
        return s != null && s.state != SettlementState.RUIN && d.factionId().equals(s.nation) && st != null && tradition.equals(st.religion);
    }

    /** Where {@code n}'s pilgrims go: the highest weight, then the nearest to its capital (same dimension first), then id. */
    public static Destination choose(final WorldState state, final List<Destination> all, final Nation n)
    {
        final Settlement home = n == null || n.capital == null ? null : state.settlement(n.capital);
        Destination pick = null;
        double pickDist = 0;
        for (final Destination d : all)
        {
            final double dist = distance(home, state.settlement(d.settlementId()));
            if (pick == null || d.weight() > pick.weight() || d.weight() == pick.weight() && dist < pickDist)
            {
                pick = d;
                pickDist = dist;
            }
        }
        return pick;
    }

    private static double distance(final Settlement a, final Settlement b)
    {
        if (a == null || b == null)
        {
            return Double.MAX_VALUE / 4;
        }
        final double dx = a.x - b.x;
        final double dz = a.z - b.z;
        final double d = Math.sqrt(dx * dx + dz * dz);
        return java.util.Objects.equals(a.dimension, b.dimension) ? d : d + 1e9;
    }

    /**
     * One day, after the state religions are set and before the customs are paid: publishes the traditions with a centre,
     * records each faction's destination ({@code pilgrimageTo}, null without one) and returns the pilgrimages that start
     * today. {@code on}: whether the Religion module runs today (off: nothing is reachable).
     */
    public static List<Departure> day(final WorldState state, final Content content, final Religion.Settings set, final long day,
                                      final boolean on)
    {
        final ReligionRecord rec = state.religion;
        if (!on || !settings.enabled() || !Customs.on(set))
        {
            reachable = Set.of();
            rec.states.values().forEach(st -> st.pilgrimageTo = null);
            return List.of();
        }
        // The traditions that have a pilgrimage custom, and their centres today.
        final Map<String, List<CustomDef>> pilgrimages = new TreeMap<>();
        for (final CustomDef c : new TreeMap<>(content.customs).values())
        {
            if (KIND.equals(c.kind) && c.tradition != null && content.traditions.containsKey(c.tradition))
            {
                pilgrimages.computeIfAbsent(c.tradition, k -> new ArrayList<>()).add(c);
            }
        }
        final Map<String, List<Destination>> centres = new HashMap<>();
        final Set<String> reach = new HashSet<>();
        for (final String t : pilgrimages.keySet())
        {
            final List<Destination> list = destinations(state, t);
            if (!list.isEmpty())
            {
                centres.put(t, list);
                reach.add(t);
            }
        }
        reachable = Collections.unmodifiableSet(reach);
        final List<Departure> out = new ArrayList<>();
        final Map<String, Nation> sorted = new TreeMap<>(state.nations);
        for (final Nation n : sorted.values())
        {
            final ReligionRecord.State st = rec.state(n.id);
            if (st == null)
            {
                continue;
            }
            final List<Destination> list = n.ended() || st.religion == null ? null : centres.get(st.religion);
            final Destination d = list == null ? null : choose(state, list, n);
            st.pilgrimageTo = d == null ? null : d.settlementId();
            if (d == null)
            {
                continue;
            }
            for (final CustomDef c : pilgrimages.get(st.religion))
            {
                if (Customs.active(c, day, set.yearDays()) && !Customs.active(c, day - 1, set.yearDays()))
                {
                    out.add(new Departure(n.id, d.settlementId(), d.factionId(), c.id));
                }
            }
        }
        return out;
    }

    /** Factions whose pilgrims go to {@code settlement} (by id, sorted), from the last religion day. */
    public static List<String> visitors(final WorldState state, final String settlement)
    {
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<String, ReligionRecord.State> e : new TreeMap<>(state.religion.states).entrySet())
        {
            if (settlement != null && settlement.equals(e.getValue().pilgrimageTo))
            {
                out.add(e.getKey());
            }
        }
        return out;
    }

    /** The registered provider ids (for the command). */
    public static List<String> providers()
    {
        return new ArrayList<>(new TreeMap<>(PROVIDERS).keySet());
    }

    /** Test hook: publishes a reach directly (pure tests of the customs calendar). */
    static void publish(final Set<String> traditions)
    {
        reachable = traditions == null ? Set.of() : Set.copyOf(traditions);
    }
}
