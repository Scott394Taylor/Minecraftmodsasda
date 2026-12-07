package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Sultanate;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Religion's daily run (docs/religion/design.md sections 2.2, 3.2 to 3.4), pure: the server ({@code core/ReligionService})
 * passes the real colonies' citizens, tests pass none or their own. Order inside one run: each faction's state religion
 * (follows its government unless chosen), then each standing settlement's composition and devotion, then the faction's
 * share and Stability term (written to {@code GovState.religion}, read by {@code GovStats.target}).
 * <p>
 * Phase 2b (design section 15): an AI faction's customs are paid first (from the last run's composition), then their
 * devotion effect joins each town's target ({@code B_customs}), then their standing Stability and Legitimacy join
 * {@code GovState.religion}.
 * <p>
 * Off ({@code religion.enabled = false}): the Stability term is removed from every faction and the Sultanate hook goes
 * back to its stand-in; the record is kept as it is (design 9.5).
 */
public final class ReligionDay
{
    /** A real citizen's faith record is dropped after this many days unseen (moved away, dead, colony deleted). */
    public static final long FORGET_DAYS = 30;
    public static final String STABILITY = "stability";
    public static final String LEGITIMACY = "legitimacy";

    /** One real citizen as the server sees it. {@code home}: the faction a captive was taken from, else null. */
    public record Citizen(String uuid, String name, boolean child, String parentA, String parentB, boolean captive, String home)
    {
    }

    /** A faction's state religion changed (not on its first assignment). */
    public record Change(String faction, String from, String to)
    {
    }

    public record Result(boolean ran, List<Change> changes, int towns, int citizens)
    {
    }

    /** One built temple of a settlement (level 1-5) and the clergy working there (design 3.2, 4.1). */
    public record Temple(int level, int clergy)
    {
    }

    /** What a settlement's temples give its state religion's adherents: total capacity and the highest level. */
    record Service(double capacity, int level)
    {
        static final Service NONE = new Service(0, 0);

        static Service of(final List<Temple> temples)
        {
            if (temples == null || temples.isEmpty())
            {
                return NONE;
            }
            double cap = 0;
            int level = 0;
            for (final Temple t : temples)
            {
                if (t == null || t.level() <= 0)
                {
                    continue;
                }
                level = Math.max(level, Math.min(Temples.MAX_LEVEL, t.level()));
                cap += Devotion.capacity(t.clergy(), Math.min(Temples.MAX_LEVEL, t.level()));
            }
            return new Service(cap, level);
        }

        double target(final int adherents, final double traits)
        {
            return target(adherents, 0, traits);
        }

        double target(final int adherents, final double customs, final double traits)
        {
            return Devotion.target(Devotion.coverage(capacity, adherents), level, customs, traits);
        }
    }

    private ReligionDay()
    {
    }

    public static Result run(final WorldState state, final Content content, final Religion.Settings set,
                             final Map<String, List<Citizen>> real, final long day)
    {
        return run(state, content, set, real, null, day);
    }

    /**
     * @param temples built temples by settlement id (real colonies, read by the server); a settlement without an entry uses
     *                its building records ({@link #recordedTemples}), so simulated towns count the temples they planned.
     */
    public static Result run(final WorldState state, final Content content, final Religion.Settings set,
                             final Map<String, List<Citizen>> real, final Map<String, List<Temple>> temples, final long day)
    {
        final ReligionRecord rec = state.religion;
        if (!set.enabled())
        {
            for (final Nation n : state.nations.values())
            {
                if (n.gov != null && n.gov.religion != null)
                {
                    n.gov.religion.remove(STABILITY);
                    n.gov.religion.remove(LEGITIMACY);
                }
            }
            Religion.publishMinorities(Map.of());
            return new Result(false, List.of(), 0, 0);
        }
        final List<Change> changes = new ArrayList<>();
        final Map<String, Integer> minor = new HashMap<>();
        final Set<String> standing = new HashSet<>();
        int towns = 0;
        int citizens = 0;
        // States first, so a captive's home religion is known when its town is counted.
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                continue;
            }
            final Change c = stateReligion(rec, content, set, n, day);
            if (c != null)
            {
                changes.add(c);
            }
        }
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                if (n.gov != null && n.gov.religion != null)
                {
                    n.gov.religion.remove(STABILITY);
                    n.gov.religion.remove(LEGITIMACY);
                }
                continue;
            }
            final ReligionRecord.State st = rec.states.get(n.id);
            final String religion = st.religion;
            final double traits = Devotion.traits(n);
            final List<Settlement> holdings = Factions.holdings(state, n);
            final Map<String, Service> services = new HashMap<>();
            for (final Settlement s : holdings)
            {
                final List<Temple> built = temples != null && temples.containsKey(s.id) ? temples.get(s.id) : recordedTemples(s);
                services.put(s.id, Service.of(built));
            }
            final boolean keeps = keepsCustoms(set, n, religion);
            if (keeps)
            {
                money(state, content, set, n, st, holdings, services, day);
            }
            else
            {
                st.paid.clear();
            }
            int all = 0;
            int faithful = 0;
            double devSum = 0;
            for (final Settlement s : holdings)
            {
                standing.add(s.id);
                final ReligionRecord.Town town = rec.towns.computeIfAbsent(s.id, k -> new ReligionRecord.Town());
                final List<Citizen> list = real == null ? null : real.get(s.id);
                final Service service = services.get(s.id);
                final double customs = keeps
                    ? Customs.today(content, religion, town.devotion.getOrDefault(religion, Devotion.START), day, set, st.paid)
                        .getOrDefault("devotion", 0.0)
                    : 0;
                if (list != null)
                {
                    citizens += realTown(rec, set, n, s, town, list, religion, traits, customs, service, day);
                }
                else
                {
                    simulatedTown(set, n, s, town, religion, traits, customs, service);
                }
                towns++;
                final int inFaith = religion == null ? 0 : town.counts.getOrDefault(religion, 0);
                all += town.people;
                faithful += inFaith;
                devSum += inFaith * town.devotion.getOrDefault(religion, Devotion.START);
                minor.put(s.id, Math.max(0, town.people - inFaith));
            }
            st.share = all == 0 ? 1.0 : (double) faithful / all;
            st.stability = set.stability() && religion != null ? Religion.stabilityTerm(st.share, st.policy) : 0;
            st.devotion = faithful == 0 ? Devotion.START : MathUtil.round2(devSum / faithful);
            st.customs = keeps ? Customs.today(content, religion, st.devotion, day, set, st.paid) : new LinkedHashMap<>();
            st.today = keeps ? Customs.activeIds(content, religion, day, set.yearDays()) : new ArrayList<>();
            if (n.gov != null)
            {
                if (n.gov.religion == null)
                {
                    n.gov.religion = new LinkedHashMap<>();
                }
                putOrRemove(n.gov.religion, STABILITY, st.stability + st.customs.getOrDefault(STABILITY, 0.0));
                putOrRemove(n.gov.religion, LEGITIMACY, st.customs.getOrDefault(LEGITIMACY, 0.0));
            }
        }
        rec.towns.keySet().retainAll(standing);
        rec.faiths.values().removeIf(f -> day - f.seenDay > FORGET_DAYS);
        rec.day = day;
        Religion.publishMinorities(minor);
        return new Result(true, changes, towns, citizens);
    }

    private static void putOrRemove(final Map<String, Double> map, final String key, final double v)
    {
        final double r = Math.round(v * 10000) / 10000.0;
        if (r != 0)
        {
            map.put(key, r);
        }
        else
        {
            map.remove(key);
        }
    }

    /**
     * Design 15: whether faction {@code n} keeps its state religion's customs today (Religion and customs on, a state
     * religion). Since Phase 2b part 2 a player's faction keeps them too (D-R32 ended), now that its real colonies bear
     * their costs: citizens walk to services (D-R1).
     */
    static boolean keepsCustoms(final Religion.Settings set, final Nation n, final String religion)
    {
        return Customs.on(set) && religion != null && n != null;
    }

    /**
     * Design 15.2: the money costs of today's customs, from the last run's composition and devotion. {@code treasury}: a
     * sink ({@link Treasury#spend}); {@code treasury_per_50}: to each town's purse for its adherents ({@link Treasury#pay});
     * {@code income_share}: a share of the faction's daily income ({@link EconomyDay#income}, none on the first day) to the
     * purses of its towns with a temple (all towns when none has one), by adherents. All under {@link Category#RELIGION}.
     * Records the share paid of each custom that fell due ({@link ReligionRecord.State#paid}); its benefits follow it.
     */
    static void money(final WorldState state, final Content content, final Religion.Settings set, final Nation n,
                      final ReligionRecord.State st, final List<Settlement> holdings, final Map<String, Service> services, final long day)
    {
        final ReligionRecord rec = state.religion;
        final String religion = st.religion;
        final double m = Customs.multiplier(st.devotion);
        final Set<String> charged = new HashSet<>();
        double income = Double.NaN;
        boolean incomeRead = false;
        for (final CustomDef c : Customs.kept(content, religion))
        {
            final double flat = -c.costs.getOrDefault("treasury", 0.0);
            final double per50 = -c.costs.getOrDefault("treasury_per_50", 0.0);
            final double cut = -c.costs.getOrDefault("income_share", 0.0);
            if (flat <= 0 && per50 <= 0 && cut <= 0)
            {
                continue;
            }
            charged.add(c.id);
            if (!Customs.active(c, day, set.yearDays()))
            {
                continue;
            }
            double owed = 0;
            double paid = 0;
            if (flat > 0)
            {
                final double amt = MathUtil.round2(flat * m);
                owed += amt;
                paid += Treasury.spend(state, n, amt, day, Category.RELIGION);
            }
            if (per50 > 0)
            {
                for (final Settlement s : holdings)
                {
                    final ReligionRecord.Town t = rec.towns.get(s.id);
                    final int a = t == null || s.playerOwned ? 0 : t.counts.getOrDefault(religion, 0);
                    final double amt = MathUtil.round2(per50 * Customs.multiplier(t == null ? Devotion.START
                        : t.devotion.getOrDefault(religion, Devotion.START)) * a / 50.0);
                    if (amt >= 0.01)
                    {
                        owed += amt;
                        paid += payTown(state, n, s, amt, day);
                    }
                }
            }
            if (cut > 0)
            {
                if (!incomeRead)
                {
                    income = EconomyDay.income(state, n, day);
                    incomeRead = true;
                }
                if (income > 0)
                {
                    final List<Settlement> to = new ArrayList<>();
                    for (final Settlement s : holdings)
                    {
                        final Service sv = services.get(s.id);
                        if (!s.playerOwned && sv != null && sv.level() > 0)
                        {
                            to.add(s);
                        }
                    }
                    if (to.isEmpty())
                    {
                        holdings.stream().filter(s -> !s.playerOwned).forEach(to::add);
                    }
                    double weights = 0;
                    for (final Settlement s : to)
                    {
                        weights += weight(rec, s, religion);
                    }
                    final double total = cut * m * income;
                    for (final Settlement s : to)
                    {
                        final double amt = MathUtil.round2(total * weight(rec, s, religion) / weights);
                        if (amt >= 0.01)
                        {
                            owed += amt;
                            paid += payTown(state, n, s, amt, day);
                        }
                    }
                }
            }
            if (owed >= 0.01)
            {
                st.paid.put(c.id, MathUtil.round2(MathUtil.clamp(paid / owed, 0, 1)));
            }
            else if (!n.isAi() && (per50 > 0 || cut > 0))
            {
                // D-R35: a player's colonies have no purse to pay alms, tithes or temple dues into until spec 06's player
                // treasury, so such a custom is unpaid and gives no benefit (Rule 9), rather than a benefit for free.
                st.paid.put(c.id, 0.0);
            }
        }
        st.paid.keySet().retainAll(charged);
    }

    private static double weight(final ReligionRecord rec, final Settlement s, final String religion)
    {
        final ReligionRecord.Town t = rec.towns.get(s.id);
        return Math.max(1, t == null ? 0 : t.counts.getOrDefault(religion, 0));
    }

    /**
     * Pays a town's purse for a custom. The capital's own purse is the faction's last source of funds, so when the treasury
     * runs out the capital's purse simply keeps what it would pay itself: that counts as paid, and nothing moves.
     */
    static double payTown(final WorldState state, final Nation n, final Settlement s, final double amount, final long day)
    {
        double paid = Treasury.pay(state, n, Account.town(s.id), amount, day, Category.RELIGION);
        if (paid + 1e-9 < amount && s.id != null && s.id.equals(n.capital))
        {
            paid += Math.min(amount - paid, Math.max(0, Market.purse(s, day)));
        }
        return MathUtil.round2(paid);
    }

    /** Design 2.2 and 3.4: the state religion follows the government unless chosen; a player faction without one takes the default. */
    static Change stateReligion(final ReligionRecord rec, final Content content, final Religion.Settings set, final Nation n, final long day)
    {
        final ReligionRecord.State st = rec.states.computeIfAbsent(n.id, k -> new ReligionRecord.State());
        String want = Religion.stateReligionFor(content, n.government);
        if (want == null && !n.isAi() && content.traditions.containsKey(set.playerDefault()))
        {
            want = set.playerDefault();
        }
        if (st.religion != null && !content.traditions.containsKey(st.religion))
        {
            // A datapack removed the tradition: fall back to the government's.
            st.religion = null;
            st.chosen = false;
        }
        if (st.religion == null)
        {
            st.religion = want;
            st.government = n.government;
            st.policy = Religion.defaultPolicy(n.government);
            st.changedDay = day;
            return null;
        }
        if (Objects.equals(st.government, n.government))
        {
            return null;
        }
        st.government = n.government;
        if (st.chosen || want == null || want.equals(st.religion))
        {
            return null;
        }
        final String from = st.religion;
        st.religion = want;
        st.policy = Religion.defaultPolicy(n.government);
        st.changedDay = day;
        return new Change(n.id, from, want);
    }

    /** Design 3.4: who starts outside the state religion in a new town or as a new citizen of an AI faction. */
    static String startMinority(final Nation n)
    {
        if (n == null || !n.isAi() || n.government == null)
        {
            return null;
        }
        return switch (n.government)
        {
            case "mining_free_town" -> "utraquism";
            case "sultanate" -> Religion.OTHER;
            default -> null;
        };
    }

    static double startMinorityShare(final Religion.Settings set, final Nation n)
    {
        final String m = startMinority(n);
        if (m == null)
        {
            return 0;
        }
        // The Sultanate keeps its existing stand-in (government.sultanate.protectedShare) as the first run's protected share.
        return Religion.OTHER.equals(m) ? Sultanate.protectedShare : set.startUtraquistShare();
    }

    /** Temples in a settlement's building records (type {@link Temples#TYPE}); a simulated town staffs each fully. */
    static List<Temple> recordedTemples(final Settlement s)
    {
        if (s == null || s.buildings == null)
        {
            return List.of();
        }
        final List<Temple> out = new ArrayList<>();
        for (final BuildingRecord b : s.buildings)
        {
            if (b != null && Temples.TYPE.equals(b.type) && b.level > 0)
            {
                out.add(new Temple(b.level, Temples.workers(b.level)));
            }
        }
        return out;
    }

    static void simulatedTown(final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                              final String religion, final double traits)
    {
        simulatedTown(set, n, s, town, religion, traits, 0, Service.NONE);
    }

    static void simulatedTown(final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                              final String religion, final double traits, final Service service)
    {
        simulatedTown(set, n, s, town, religion, traits, 0, service);
    }

    /** {@code customs}: B_customs of the state religion's adherents today (design 3.2, Phase 2b). */
    static void simulatedTown(final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                              final String religion, final double traits, final double customs, final Service service)
    {
        final int people = Math.max(0, s.population);
        Map<String, Integer> counts = Composition.scale(town.counts, people);
        if (counts.isEmpty() && people > 0)
        {
            counts = Composition.split(religion, startMinority(n), startMinorityShare(set, n), people);
        }
        town.counts = counts;
        final Map<String, Double> dev = new LinkedHashMap<>();
        final int adherents = religion == null ? 0 : counts.getOrDefault(religion, 0);
        for (final String t : counts.keySet())
        {
            final double d = town.devotion.getOrDefault(t, Devotion.START);
            final double target = t.equals(religion) ? service.target(adherents, customs, traits) : Devotion.target(0, 0, 0, 0);
            dev.put(t, Devotion.step(d, target, set.devotionRate()));
        }
        town.devotion = dev;
        town.people = people;
        town.real = false;
    }

    static int realTown(final ReligionRecord rec, final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                        final List<Citizen> list, final String religion, final double traits, final long day)
    {
        return realTown(rec, set, n, s, town, list, religion, traits, 0, Service.NONE, day);
    }

    static int realTown(final ReligionRecord rec, final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                        final List<Citizen> list, final String religion, final double traits, final Service service, final long day)
    {
        return realTown(rec, set, n, s, town, list, religion, traits, 0, service, day);
    }

    static int realTown(final ReligionRecord rec, final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                        final List<Citizen> list, final String religion, final double traits, final double customs, final Service service,
                        final long day)
    {
        final Map<String, ReligionRecord.Faith> byName = new HashMap<>();
        final Map<String, Integer> existing = new LinkedHashMap<>();
        final List<Citizen> fresh = new ArrayList<>();
        for (final Citizen c : list)
        {
            final ReligionRecord.Faith f = rec.faiths.get(c.uuid());
            if (f == null)
            {
                fresh.add(c);
                continue;
            }
            f.seenDay = day;
            f.settlement = s.id;
            f.captive = c.captive();
            if (c.name() != null)
            {
                byName.put(c.name(), f);
            }
            if (!c.captive())
            {
                existing.merge(f.tradition, 1, Integer::sum);
            }
        }
        final String majority = existing.isEmpty() ? religion : Composition.majority(existing);
        final String minority = startMinority(n);
        final double minorityShare = startMinorityShare(set, n);
        fresh.sort(Comparator.comparing(Citizen::uuid));
        // Adults first, so a child born the same day as a parent arrived still finds the parent.
        fresh.sort(Comparator.comparing(Citizen::child));
        for (final Citizen c : fresh)
        {
            String tradition;
            double devotion = Devotion.START;
            final ReligionRecord.Faith parent = c.child() ? parent(byName, c) : null;
            if (c.captive())
            {
                final ReligionRecord.State home = rec.state(c.home());
                tradition = home != null && home.religion != null ? home.religion : majority;
            }
            else if (parent != null)
            {
                tradition = parent.tradition;
                devotion = Math.max(0, parent.devotion - Devotion.CHILD_DROP);
            }
            else if (minority != null && Religion.unit(c.uuid()) < minorityShare)
            {
                tradition = minority;
            }
            else
            {
                tradition = religion != null ? religion : majority;
            }
            if (tradition == null)
            {
                continue;
            }
            final ReligionRecord.Faith f = new ReligionRecord.Faith();
            f.tradition = tradition;
            f.devotion = devotion;
            f.sinceDay = day;
            f.seenDay = day;
            f.settlement = s.id;
            f.captive = c.captive();
            rec.faiths.put(c.uuid(), f);
            if (c.name() != null)
            {
                byName.put(c.name(), f);
            }
        }
        int adherents = 0;
        for (final Citizen c : list)
        {
            final ReligionRecord.Faith f = rec.faiths.get(c.uuid());
            if (f != null && !f.captive && f.tradition.equals(religion))
            {
                adherents++;
            }
        }
        final Map<String, Integer> counts = new LinkedHashMap<>();
        final Map<String, double[]> sums = new LinkedHashMap<>();
        int people = 0;
        for (final Citizen c : list)
        {
            final ReligionRecord.Faith f = rec.faiths.get(c.uuid());
            if (f == null)
            {
                continue;
            }
            final boolean served = !f.captive && f.tradition.equals(religion);
            final double target = served ? service.target(adherents, customs, traits) : Devotion.target(0, 0, 0, 0);
            f.devotion = Devotion.step(f.devotion, target, set.devotionRate());
            if (f.captive)
            {
                continue;
            }
            people++;
            counts.merge(f.tradition, 1, Integer::sum);
            final double[] sum = sums.computeIfAbsent(f.tradition, k -> new double[2]);
            sum[0] += f.devotion;
            sum[1]++;
        }
        town.counts = counts;
        final Map<String, Double> dev = new LinkedHashMap<>();
        sums.forEach((k, v) -> dev.put(k, v[0] / v[1]));
        town.devotion = dev;
        town.people = people;
        town.real = true;
        return list.size();
    }

    private static ReligionRecord.Faith parent(final Map<String, ReligionRecord.Faith> byName, final Citizen c)
    {
        ReligionRecord.Faith p = c.parentA() == null || c.parentA().isEmpty() ? null : byName.get(c.parentA());
        if (p == null && c.parentB() != null && !c.parentB().isEmpty())
        {
            p = byName.get(c.parentB());
        }
        return p;
    }
}
