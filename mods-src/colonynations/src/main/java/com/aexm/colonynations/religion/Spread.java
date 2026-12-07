package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;

/**
 * Religion Phase 3 (spec 07 section 4.2; docs/religion/design.md sections 7 and 17): conversion inside settlements and
 * across borders, and migrants who carry their religion. Pure Java (unit-tested in {@code ConversionTest}).
 * <pre>
 *   p(a -> b) = base x K_b x (1 - d/100) x C(a, b) x H x P          (per person and day, at most 1)
 *   K_b       = contact inside + contact across borders (+ missions and congregations, Phase 4)
 *   inside    = x_b x u_b      x_b = share of b in the settlement (a real citizen: the town's share counts 1, a spouse 3,
 *                               each coworker 1, D-R37); u = 1 universalizing, 0.6 mixed, 0.2 ethnic
 *   borders   = max over foreign factions A whose state religion is b, that border the faction or have a settlement within
 *               borderRadius: 0.5 x u_b x sigma_A x e^(-dist / borderDecay), dist = blocks to A's nearest settlement
 *   H         = 0.5 when a is ethnic and is the state religion of the settlement's faction (resists at home), else 1
 *   P         = the faction's policy (design 6.3): P_to when b is its state religion, else P_from
 * </pre>
 * Phase 4a adds missions and congregations to K (design 18); Phase 4b the holder's conquest factors (design 19:
 * {@code conquest_conversion} 4.0 within 100 days of taking a settlement, {@code incorporation} 1.5, {@link Conquests}).
 */
public final class Spread
{
    /** Design 7.2: a convert starts at this devotion in the new tradition. */
    public static final double CONVERT_DEVOTION = 30;
    /** The registration ban's one banned tradition family: Christianity (design 6.3; Historical Basis F95, F96). */
    public static final Set<String> BANNED_UNDER_REGISTRATION = Set.of("latin_christianity", "utraquism");
    /** Weights of a real citizen's own contacts (design 7.1; D-R37): the rest of the town counts once. */
    public static final double SPOUSE_WEIGHT = 3;
    public static final double COWORKER_WEIGHT = 1;
    public static final double TOWN_WEIGHT = 1;

    /** Config {@code religion.conversion*} (design 9.5, 17). */
    public record Settings(boolean enabled, double base, double borderRadius, double borderDecay)
    {
        public static Settings defaults()
        {
            return new Settings(true, 0.01, 600, 300);
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, base, borderRadius, borderDecay);
        }

        public Settings withBase(final double b)
        {
            return new Settings(enabled, b, borderRadius, borderDecay);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** A foreign faction's pull across the border: its state religion, its share sigma and where its settlements are. */
    public record Source(String faction, String religion, double sigma, String dimension, double[] xs, double[] zs)
    {
    }

    /** One settlement's conversions at a run: from -> to -> people. */
    public record Moves(Map<String, Map<String, Integer>> moves)
    {
        public static final Moves NONE = new Moves(Map.of());

        public int total()
        {
            int t = 0;
            for (final Map<String, Integer> m : moves.values())
            {
                for (final int v : m.values())
                {
                    t += v;
                }
            }
            return t;
        }
    }

    private Spread()
    {
    }

    /**
     * Phase 4a (design 7.2, 18): the server's {@code ConversionEvent}, asked before conversions apply: once per real
     * citizen (its UUID and its one move) and once per simulated town and day (citizen null, all the town's moves:
     * from -> to -> people). True cancels them. Null (pure tests, no server) cancels nothing.
     */
    public interface Veto
    {
        boolean cancels(String settlement, String citizen, Map<String, Map<String, Integer>> moves);
    }

    public static volatile Veto veto;

    public static void reset()
    {
        settings = Settings.defaults();
        veto = null;
    }

    /** Contact strength u of a tradition (design 7.1): universalizing 1, mixed 0.6, ethnic 0.2. */
    public static double u(final TraditionDef t)
    {
        if (t == null)
        {
            return 0;
        }
        if (TraditionDef.UNIVERSALIZING.equals(t.type))
        {
            return 1.0;
        }
        return TraditionDef.MIXED.equals(t.type) ? 0.6 : 0.2;
    }

    /** H of design 7.1: an ethnic tradition that is the faction's own state religion resists conversion at home. */
    public static double home(final Content content, final String from, final String stateReligion)
    {
        final TraditionDef t = content == null || from == null ? null : content.traditions.get(from);
        return t != null && t.ethnic() && from.equals(stateReligion) ? 0.5 : 1.0;
    }

    /** C of design 7.1, from the source tradition's data (1 when it names none). */
    public static double compatibility(final Content content, final String from, final String to)
    {
        final TraditionDef t = content == null || from == null ? null : content.traditions.get(from);
        return t == null ? 1.0 : t.compatibilityWith(to);
    }

    /** P of design 6.3 for a settlement that was not conquered: P_to when {@code to} is the state religion, else P_from. */
    public static double policy(final String policy, final String from, final String to, final String stateReligion)
    {
        return policy(policy, from, to, stateReligion, Conquests.NOT_TAKEN);
    }

    /**
     * P of design 6.3 with the conquest factors (Phase 4b, design 19): {@code taken} days since the holder took the
     * settlement, or {@link Conquests#NOT_TAKEN}.
     */
    public static double policy(final String policy, final String from, final String to, final String stateReligion, final long taken)
    {
        final boolean toState = to != null && to.equals(stateReligion);
        if (policy == null)
        {
            return 1.0;
        }
        if (toState)
        {
            final double conquest = Conquests.pTo(policy, taken);
            if (!Double.isNaN(conquest))
            {
                return conquest;
            }
        }
        return switch (policy)
        {
            case Religion.PROTECTED_MINORITY_TAX -> toState ? 1.0 : 0.5;
            case Religion.CONVERSION_PRESSURE -> toState ? 2.0 : 0.5;
            case Religion.CONQUEST_CONVERSION -> toState ? 2.0 : 0.25;
            case Religion.REGISTRATION_BAN -> toState
                ? (BANNED_UNDER_REGISTRATION.contains(from) ? 3.0 : 1.0)
                : (BANNED_UNDER_REGISTRATION.contains(to) ? 0.0 : 1.0);
            default -> 1.0; // toleration, incorporation outside conquered settlements
        };
    }

    /** The formula of design 7.1, at most 1. */
    public static double p(final double base, final double k, final double devotion, final double c, final double h, final double policy)
    {
        if (k <= 0 || base <= 0)
        {
            return 0;
        }
        return MathUtil.clamp(base * k * (1 - MathUtil.clamp(devotion, 0, 100) / 100.0) * c * h * policy, 0, 1);
    }

    /** Contact across borders from one foreign settlement {@code dist} blocks away (design 7.1). */
    public static double border(final double uTo, final double sigma, final double dist, final Settings set)
    {
        return 0.5 * uTo * MathUtil.clamp(sigma, 0, 1) * Math.exp(-Math.max(0, dist) / Math.max(1, set.borderDecay()));
    }

    /**
     * Foreign pull per tradition for each settlement of the world (design 7.1 "contact across borders"): for a settlement
     * of faction F, tradition b -> the largest {@link #border} over foreign factions A with state religion b that border F
     * ({@code borders}) or have a settlement within {@code borderRadius}. Ended factions and factions without a state
     * religion pull nothing.
     */
    public static Map<String, Map<String, Double>> borderPull(final WorldState state, final Content content, final Settings set,
                                                              final BiPredicate<String, String> borders)
    {
        final List<Source> sources = new ArrayList<>();
        for (final Nation a : new TreeMap<>(state.nations).values())
        {
            final ReligionRecord.State st = state.religion.state(a.id);
            if (a.ended() || st == null || st.religion == null || !content.traditions.containsKey(st.religion))
            {
                continue;
            }
            final List<Settlement> own = com.aexm.colonynations.faction.Factions.holdings(state, a);
            final Map<String, List<Settlement>> byDim = new LinkedHashMap<>();
            for (final Settlement s : own)
            {
                byDim.computeIfAbsent(s.dimension, k -> new ArrayList<>()).add(s);
            }
            for (final Map.Entry<String, List<Settlement>> e : byDim.entrySet())
            {
                final double[] xs = new double[e.getValue().size()];
                final double[] zs = new double[xs.length];
                for (int i = 0; i < xs.length; i++)
                {
                    xs[i] = e.getValue().get(i).x;
                    zs[i] = e.getValue().get(i).z;
                }
                sources.add(new Source(a.id, st.religion, st.share, e.getKey(), xs, zs));
            }
        }
        final Map<String, Map<String, Double>> out = new HashMap<>();
        if (sources.isEmpty())
        {
            return out;
        }
        final double radius2 = set.borderRadius() * set.borderRadius();
        for (final Nation f : state.nations.values())
        {
            if (f.ended())
            {
                continue;
            }
            for (final Settlement s : com.aexm.colonynations.faction.Factions.holdings(state, f))
            {
                Map<String, Double> pull = null;
                for (final Source src : sources)
                {
                    if (src.faction().equals(f.id) || src.dimension() == null || !src.dimension().equals(s.dimension))
                    {
                        continue;
                    }
                    double best = Double.MAX_VALUE;
                    for (int i = 0; i < src.xs().length; i++)
                    {
                        final double dx = src.xs()[i] - s.x;
                        final double dz = src.zs()[i] - s.z;
                        best = Math.min(best, dx * dx + dz * dz);
                    }
                    if (best > radius2 && (borders == null || !borders.test(f.id, src.faction())))
                    {
                        continue;
                    }
                    final double k = border(u(content.traditions.get(src.religion())), src.sigma(), Math.sqrt(best), set);
                    if (pull == null)
                    {
                        pull = new LinkedHashMap<>();
                    }
                    pull.merge(src.religion(), k, Math::max);
                }
                if (pull != null)
                {
                    out.put(s.id, pull);
                }
            }
        }
        return out;
    }

    /**
     * Every tradition b != {@code from} that could take a person of {@code from}, with its chance (design 7.1): the
     * traditions present in the town (contact inside) and those pulling across the border. {@code share} gives x_b.
     */
    public static Map<String, Double> chances(final Content content, final Settings set, final String from, final double devotion,
                                              final Map<String, Double> share, final Map<String, Double> pull,
                                              final String stateReligion, final String policy)
    {
        return chances(content, set, from, devotion, share, pull, stateReligion, policy, Conquests.NOT_TAKEN);
    }

    /** As above, in a settlement the holder took {@code taken} days ago ({@link Conquests#NOT_TAKEN}: not taken). */
    public static Map<String, Double> chances(final Content content, final Settings set, final String from, final double devotion,
                                              final Map<String, Double> share, final Map<String, Double> pull,
                                              final String stateReligion, final String policy, final long taken)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        if (from == null || devotion >= 100 || set.base() <= 0)
        {
            return out;
        }
        // Traditions in id order (the data's ids, sorted once), so the draw never depends on a map's order; nobody
        // converts to "other" (the Sultanate's unmodelled religions) or to an unknown id.
        for (final String to : ids(content))
        {
            final boolean inside = share.containsKey(to);
            final boolean across = pull != null && pull.containsKey(to);
            if (to.equals(from) || !inside && !across)
            {
                continue;
            }
            final TraditionDef t = content.traditions.get(to);
            final double k = (inside ? share.get(to) * u(t) : 0) + (across ? pull.get(to) : 0);
            final double p = p(set.base(), k, devotion, compatibility(content, from, to), home(content, from, stateReligion),
                policy(policy, from, to, stateReligion, taken));
            if (p > 0)
            {
                out.put(to, p);
            }
        }
        return out;
    }

    private static Content idsFor;
    private static List<String> ids = List.of();

    /** The content's tradition ids, sorted (cached per content object). */
    static synchronized List<String> ids(final Content content)
    {
        if (content != idsFor)
        {
            ids = List.copyOf(new java.util.TreeSet<>(content.traditions.keySet()));
            idsFor = content;
        }
        return ids;
    }

    /** A stable number in [0, 1) from a few strings and the day, without building a string (Religion.unit's mixing). */
    static double unit(final String a, final String b, final String c, final long day)
    {
        int h = a == null ? 0 : a.hashCode();
        h = 31 * h + (b == null ? 0 : b.hashCode());
        h = 31 * h + (c == null ? 0 : c.hashCode());
        h = 31 * h + Long.hashCode(day);
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return (h & 0x7fffffff) / (double) 0x80000000L;
    }

    /**
     * Picks one tradition from {@code chances} with {@code roll} in [0, 1): converts when roll < the sum (at most 1), to
     * the tradition whose slice holds the roll. Null when the person stays.
     */
    public static String pick(final Map<String, Double> chances, final double roll)
    {
        double sum = 0;
        for (final double p : chances.values())
        {
            sum += p;
        }
        if (sum <= 0)
        {
            return null;
        }
        final double scale = sum > 1 ? 1 / sum : 1;
        double acc = 0;
        for (final Map.Entry<String, Double> e : chances.entrySet())
        {
            acc += e.getValue() * scale;
            if (roll < acc)
            {
                return e.getKey();
            }
        }
        return null;
    }

    /**
     * A simulated town's conversions (design 7.1): from each group a, n_a x p(a -> b) people to each b, stochastically
     * rounded with a draw of the town, the pair and the day; the sum per group never exceeds the group. Counts and
     * devotion change in place: converts leave a (its mean stays) and join b at {@link #CONVERT_DEVOTION}.
     */
    public static Moves simulated(final Content content, final Settings set, final String settlement, final ReligionRecord.Town town,
                                  final Map<String, Double> pull, final String stateReligion, final String policy, final long day)
    {
        return simulated(content, set, settlement, town, pull, stateReligion, policy, Conquests.NOT_TAKEN, day);
    }

    /** As above, in a settlement the holder took {@code taken} days ago ({@link Conquests#NOT_TAKEN}: not taken). */
    public static Moves simulated(final Content content, final Settings set, final String settlement, final ReligionRecord.Town town,
                                  final Map<String, Double> pull, final String stateReligion, final String policy, final long taken,
                                  final long day)
    {
        final int people = Composition.total(town.counts);
        if (people <= 0)
        {
            return Moves.NONE;
        }
        final Map<String, Double> share = new LinkedHashMap<>();
        town.counts.forEach((k, v) -> share.put(k, v / (double) people));
        final Map<String, Map<String, Integer>> moves = new TreeMap<>();
        for (final String from : new TreeMap<>(town.counts).keySet())
        {
            final int n = town.counts.getOrDefault(from, 0);
            final Map<String, Double> ch = chances(content, set, from, town.devotion.getOrDefault(from, Devotion.START), share, pull,
                stateReligion, policy, taken);
            int left = n;
            for (final Map.Entry<String, Double> e : ch.entrySet())
            {
                final double exact = n * e.getValue();
                int k = (int) Math.floor(exact);
                if (unit(settlement, from, e.getKey(), day) < exact - k)
                {
                    k++;
                }
                k = Math.min(k, left);
                if (k > 0)
                {
                    left -= k;
                    moves.computeIfAbsent(from, x -> new TreeMap<>()).put(e.getKey(), k);
                }
            }
        }
        final Veto v = veto;
        if (moves.isEmpty() || v != null && v.cancels(settlement, null, java.util.Collections.unmodifiableMap(moves)))
        {
            return Moves.NONE;
        }
        for (final Map.Entry<String, Map<String, Integer>> e : moves.entrySet())
        {
            for (final Map.Entry<String, Integer> m : e.getValue().entrySet())
            {
                move(town, e.getKey(), m.getKey(), m.getValue(), CONVERT_DEVOTION);
            }
        }
        return new Moves(moves);
    }

    /** Moves {@code k} people from group {@code from} to {@code to}, who arrive at {@code devotion} (mean of {@code to} updated). */
    static void move(final ReligionRecord.Town town, final String from, final String to, final int k, final double devotion)
    {
        final int have = town.counts.getOrDefault(from, 0);
        final int n = Math.min(k, have);
        if (n <= 0)
        {
            return;
        }
        if (have - n <= 0)
        {
            town.counts.remove(from);
            town.devotion.remove(from);
        }
        else
        {
            town.counts.put(from, have - n);
        }
        final int there = town.counts.getOrDefault(to, 0);
        final double d = town.devotion.getOrDefault(to, devotion);
        town.counts.put(to, there + n);
        town.devotion.put(to, MathUtil.round2((there * d + n * devotion) / (there + n)));
    }

    /**
     * x_b for one real citizen (design 7.1, D-R37): the town's share of each tradition counts {@link #TOWN_WEIGHT}, the
     * spouse's tradition {@link #SPOUSE_WEIGHT}, each coworker's {@link #COWORKER_WEIGHT}, divided by the weights used.
     */
    public static Map<String, Double> personalShare(final Map<String, Double> townShare, final String spouse, final List<String> coworkers)
    {
        double w = TOWN_WEIGHT;
        final Map<String, Double> out = new LinkedHashMap<>();
        townShare.forEach((k, v) -> out.put(k, v * TOWN_WEIGHT));
        if (spouse != null)
        {
            out.merge(spouse, SPOUSE_WEIGHT, Double::sum);
            w += SPOUSE_WEIGHT;
        }
        if (coworkers != null)
        {
            for (final String c : coworkers)
            {
                if (c != null)
                {
                    out.merge(c, COWORKER_WEIGHT, Double::sum);
                    w += COWORKER_WEIGHT;
                }
            }
        }
        final double total = w;
        out.replaceAll((k, v) -> v / total);
        return out;
    }

    /**
     * Migration (design 7.4): one person who moved between two simulated towns ({@code faction/Network} migration) takes a
     * tradition drawn from the source's make-up (seeded by the towns and the day) and its devotion there. Nothing happens
     * while Religion or spread is off, or before either town was counted.
     */
    public static String migrated(final WorldState state, final Settlement from, final Settlement to, final long day)
    {
        if (!Religion.settings.enabled() || !settings.enabled() || state == null || state.religion == null || from == null || to == null)
        {
            return null;
        }
        final ReligionRecord.Town a = state.religion.town(from.id);
        final ReligionRecord.Town b = state.religion.town(to.id);
        if (a == null || b == null || Composition.total(a.counts) <= 0 || b.real || a.real)
        {
            return null;
        }
        final int total = Composition.total(a.counts);
        final double roll = Religion.unit(from.id + ">" + to.id + "|migrant|" + day) * total;
        double acc = 0;
        String chosen = null;
        for (final Map.Entry<String, Integer> e : new TreeMap<>(a.counts).entrySet())
        {
            acc += e.getValue();
            if (roll < acc)
            {
                chosen = e.getKey();
                break;
            }
        }
        if (chosen == null)
        {
            return null;
        }
        final double d = a.devotion.getOrDefault(chosen, Devotion.START);
        final int have = a.counts.get(chosen);
        if (have <= 1)
        {
            a.counts.remove(chosen);
            a.devotion.remove(chosen);
        }
        else
        {
            a.counts.put(chosen, have - 1);
        }
        a.people = Math.max(0, a.people - 1);
        final int there = b.counts.getOrDefault(chosen, 0);
        final double bd = b.devotion.getOrDefault(chosen, d);
        b.counts.put(chosen, there + 1);
        b.devotion.put(chosen, MathUtil.round2((there * bd + d) / (there + 1)));
        b.people++;
        return chosen;
    }
}
