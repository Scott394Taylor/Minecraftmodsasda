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
    public record Citizen(String uuid, String name, boolean child, String parentA, String parentB, boolean captive, String home,
                          String partner, String work)
    {
        public Citizen(final String uuid, final String name, final boolean child, final String parentA, final String parentB,
                       final boolean captive, final String home)
        {
            this(uuid, name, child, parentA, parentB, captive, home, null, null);
        }
    }

    /** Phase 3 (design 17): what one settlement's conversions need: the foreign pull, the policy and the day. */
    /**
     * {@code religion} and {@code policy}: the holder's (Phase 4b, design 19.2: an occupier's apply in a settlement it
     * occupies); {@code taken}: days since the holder took the settlement, or {@link Conquests#NOT_TAKEN}.
     */
    record Conversion(Content content, Spread.Settings settings, String settlement, Map<String, Double> pull, String religion,
                      String policy, long taken, long day)
    {
    }

    /** A faction's state religion changed (not on its first assignment). */
    public record Change(String faction, String from, String to)
    {
    }

    /**
     * {@code missions}: Phase 4a (design 18), what the missions step did today (sent, founded, ended, closed).
     * {@code risings}: Phase 4b (design 19.3), the risings rolled today in conquered settlements.
     * {@code incidents}: Phase 5a (design 8.4, 20), today's religious incidents (missions refused, congregations closed,
     * festival disputes). {@code departures}: Phase 5a part 3 (design 22), the pilgrimages that set out today.
     */
    public record Result(boolean ran, List<Change> changes, int towns, int citizens, int converts, Missions.Day missions,
                         List<Conquests.Rising> risings, List<ReligionRecord.Incident> incidents, List<Pilgrimages.Departure> departures)
    {
        public Result(final boolean ran, final List<Change> changes, final int towns, final int citizens, final int converts,
                      final Missions.Day missions, final List<Conquests.Rising> risings, final List<ReligionRecord.Incident> incidents)
        {
            this(ran, changes, towns, citizens, converts, missions, risings, incidents, List.of());
        }

        public Result(final boolean ran, final List<Change> changes, final int towns, final int citizens, final int converts,
                      final Missions.Day missions, final List<Conquests.Rising> risings)
        {
            this(ran, changes, towns, citizens, converts, missions, risings, List.of());
        }

        public Result(final boolean ran, final List<Change> changes, final int towns, final int citizens)
        {
            this(ran, changes, towns, citizens, 0, Missions.Day.NONE, List.of());
        }

        public Result(final boolean ran, final List<Change> changes, final int towns, final int citizens, final int converts)
        {
            this(ran, changes, towns, citizens, converts, Missions.Day.NONE, List.of());
        }

        public Result(final boolean ran, final List<Change> changes, final int towns, final int citizens, final int converts,
                      final Missions.Day missions)
        {
            this(ran, changes, towns, citizens, converts, missions, List.of());
        }
    }

    /** One built temple of a settlement (level 1-5) and the clergy working there (design 3.2, 4.1). */
    public record Temple(int level, int clergy)
    {
    }

    /** What a settlement's temples give its state religion's adherents: total capacity and the highest level. */
    /**
     * {@code autonomy}: Phase 4b (design 19.5), the protected communities of the settlement run their own worship
     * ({@link Conquests#minorityTarget}).
     */
    record Service(double capacity, int level, boolean autonomy)
    {
        static final Service NONE = new Service(0, 0);

        Service(final double capacity, final int level)
        {
            this(capacity, level, false);
        }

        Service withAutonomy(final boolean on)
        {
            return on == autonomy ? this : new Service(capacity, level, on);
        }

        /** Devotion target of a tradition outside the state religion with {@code share} of the settlement. */
        double minority(final double share)
        {
            return Conquests.minorityTarget(autonomy, share);
        }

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
        return run(state, content, set, real, temples, null, day);
    }

    /**
     * @param borders Phase 3: whether two factions share a border (Territory adjacency; null = none known), for the
     *                contact across borders (design 7.1).
     */
    public static Result run(final WorldState state, final Content content, final Religion.Settings set,
                             final Map<String, List<Citizen>> real, final Map<String, List<Temple>> temples,
                             final java.util.function.BiPredicate<String, String> borders, final long day)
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
            Pilgrimages.day(state, content, set, day, false);
            // Phase 5a: with religion off, shared faith and friction fade from every relation (no incident is rolled).
            FaithRelations.day(state, content, borders, day, false);
            return new Result(false, List.of(), 0, 0);
        }
        final List<Change> changes = new ArrayList<>();
        final Map<String, Integer> minor = new HashMap<>();
        final Set<String> standing = new HashSet<>();
        int towns = 0;
        int citizens = 0;
        int converts = 0;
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
        // Phase 5a part 2 (design 21.2): player reforms that end today, and the Jarldom's conversion on its review day.
        changes.addAll(StateReligions.day(state, content, day));
        // Phase 5a part 3 (design 22): the pilgrimage centres (from yesterday's temples) and who sets out today.
        final List<Pilgrimages.Departure> departures = Pilgrimages.day(state, content, set, day, true);
        // Phase 4b (design 19.1): today's occupations, and records of settlements no longer held dropped.
        Conquests.observe(state, day);
        // Phase 3 (design 17): the pull across borders comes from the shares of yesterday's run, before any town changes.
        final Spread.Settings spread = Spread.settings;
        final Map<String, Map<String, Double>> pulls = spread.enabled() ? Spread.borderPull(state, content, spread, borders) : Map.of();
        // Phase 4a (design 18): missions end, congregations close, AI factions send and found; then their channels join
        // the pull (K = contact + border + K_m + K_g, design 7.1) and missionaries out are missing from their temples.
        final Missions.Day mday = Missions.day(state, content, temples, day);
        final Map<String, Map<String, Double>> pull = spread.enabled() ? withChannels(pulls, Missions.channels(rec, day)) : pulls;
        final Map<String, Integer> away = Missions.away(rec, day);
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
            final Map<String, Integer> levels = new HashMap<>();
            for (final Settlement s : holdings)
            {
                final List<Temple> built = temples != null && temples.containsKey(s.id) ? temples.get(s.id) : recordedTemples(s);
                services.put(s.id, Service.of(Missions.lessAway(built, away.getOrDefault(s.id, 0))));
                levels.put(s.id, built.stream().mapToInt(Temple::level).max().orElse(0));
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
                town.temple = levels.getOrDefault(s.id, 0);
                final List<Citizen> list = real == null ? null : real.get(s.id);
                final Service service = services.get(s.id);
                final double customs = (keeps
                    ? Customs.today(content, religion, town.devotion.getOrDefault(religion, Devotion.START), day, set, st.paid)
                        .getOrDefault("devotion", 0.0)
                    : 0)
                    // Spec 10 governors (docs/overhaul/design.md 6.2): a Faith governor adds 5 to the state religion's
                    // devotion target (half from one governing the town alone); 0 with the overhaul module off.
                    + com.aexm.colonynations.overhaul.order.Governors.FAITH_DEVOTION
                        * com.aexm.colonynations.overhaul.order.Governors.share(state, s, com.aexm.colonynations.overhaul.order.Governors.Spec.FAITH);
                // Phase 4b (design 19.2): the holder (an occupier, else the faction) decides the policy and the religion
                // converts go to; its protected communities may run their own worship (19.5).
                final String holder = Conquests.holder(state, s);
                final Nation hn = holder == null || holder.equals(n.id) ? n : state.nation(holder);
                final ReligionRecord.State hst = hn == n ? st : rec.states.getOrDefault(holder, st);
                final Service served = service.withAutonomy(Conquests.autonomy(content, hn, hst));
                final Conversion conv = spread.enabled() ? new Conversion(content, spread, s.id, pull.get(s.id), hst.religion, hst.policy,
                    Conquests.taken(state, s.id, holder, day), day) : null;
                if (list != null)
                {
                    citizens += realTown(rec, set, n, s, town, list, religion, traits, customs, served, conv, day);
                }
                else
                {
                    simulatedTown(set, n, s, town, religion, traits, customs, served, conv);
                }
                converts += total(town.converts);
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
                // Phase 5a part 2 (design 21.2): a running state-religion reform adds its transition term (-20).
                putOrRemove(n.gov.religion, STABILITY, st.stability + st.customs.getOrDefault(STABILITY, 0.0)
                    + StateReligions.transitionStability(st, day));
                putOrRemove(n.gov.religion, LEGITIMACY, st.customs.getOrDefault(LEGITIMACY, 0.0));
            }
        }
        rec.towns.keySet().retainAll(standing);
        rec.faiths.values().removeIf(f -> day - f.seenDay > FORGET_DAYS);
        // Phase 4b (design 19.3): risings in settlements taken under conquest_conversion, from today's counts.
        final List<Conquests.Rising> risings = Conquests.risings(state, content, day);
        // Phase 5a (design 8, 20): shared faith, friction and festival disputes on every relation.
        final List<ReligionRecord.Incident> incidents = new ArrayList<>(mday.incidents());
        incidents.addAll(FaithRelations.day(state, content, borders, day, true));
        rec.day = day;
        Religion.publishMinorities(minor);
        return new Result(true, changes, towns, citizens, converts, mday, risings, incidents, departures);
    }

    /** The border pull with the missions' and congregations' channels added (sum per settlement and tradition). */
    static Map<String, Map<String, Double>> withChannels(final Map<String, Map<String, Double>> pulls, final Map<String, Map<String, Double>> channels)
    {
        if (channels.isEmpty())
        {
            return pulls;
        }
        final Map<String, Map<String, Double>> out = new HashMap<>();
        pulls.forEach((k, v) -> out.put(k, new LinkedHashMap<>(v)));
        channels.forEach((k, v) -> v.forEach((t, x) -> out.computeIfAbsent(k, y -> new LinkedHashMap<>()).merge(t, x, Double::sum)));
        return out;
    }

    private static int total(final Map<String, Integer> m)
    {
        int t = 0;
        if (m != null)
        {
            for (final int v : m.values())
            {
                t += v;
            }
        }
        return t;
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
        // Phase 4b (design 19.4): a government that may not hold the policy takes its own default.
        if (!ReligionPolicies.allowed(n.government, st.policy))
        {
            st.policy = Religion.defaultPolicy(n.government);
        }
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

    static void simulatedTown(final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                              final String religion, final double traits, final double customs, final Service service)
    {
        simulatedTown(set, n, s, town, religion, traits, customs, service, null);
    }

    /**
     * {@code customs}: B_customs of the state religion's adherents today (design 3.2, Phase 2b). {@code conv}: Phase 3
     * conversions (design 17), null when spread is off; a town counted for the first time converts nobody that day.
     */
    static void simulatedTown(final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                              final String religion, final double traits, final double customs, final Service service,
                              final Conversion conv)
    {
        final int people = Math.max(0, s.population);
        Map<String, Integer> counts = Composition.scale(town.counts, people);
        final boolean fresh = counts.isEmpty();
        if (counts.isEmpty() && people > 0)
        {
            counts = Composition.split(religion, startMinority(n), startMinorityShare(set, n), people);
        }
        town.counts = counts;
        town.converts = new LinkedHashMap<>();
        if (conv != null && !fresh)
        {
            town.converts = flatten(Spread.simulated(conv.content(), conv.settings(), conv.settlement(), town, conv.pull(), conv.religion(),
                conv.policy(), conv.taken(), conv.day()));
        }
        final Map<String, Double> dev = new LinkedHashMap<>();
        final int adherents = religion == null ? 0 : town.counts.getOrDefault(religion, 0);
        final int all = Composition.total(town.counts);
        for (final String t : town.counts.keySet())
        {
            final double d = town.devotion.getOrDefault(t, Devotion.START);
            final double target = t.equals(religion) ? service.target(adherents, customs, traits)
                : service.minority(all <= 0 ? 0 : town.counts.get(t) / (double) all);
            dev.put(t, Devotion.step(d, target, set.devotionRate()));
        }
        town.devotion = dev;
        town.people = people;
        town.real = false;
    }

    /** "from>to" -> people, for the record and the command. */
    static Map<String, Integer> flatten(final Spread.Moves m)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        m.moves().forEach((from, tos) -> tos.forEach((to, k) -> out.merge(from + ">" + to, k, Integer::sum)));
        return out;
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
        return realTown(rec, set, n, s, town, list, religion, traits, customs, service, null, day);
    }

    static int realTown(final ReligionRecord rec, final Religion.Settings set, final Nation n, final Settlement s, final ReligionRecord.Town town,
                        final List<Citizen> list, final String religion, final double traits, final double customs, final Service service,
                        final Conversion conv, final long day)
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
        town.converts = conv == null ? new LinkedHashMap<>() : convertReal(rec, list, religion, conv);
        int adherents = 0;
        int free = 0;
        final Map<String, Integer> tally = new HashMap<>();
        for (final Citizen c : list)
        {
            final ReligionRecord.Faith f = rec.faiths.get(c.uuid());
            if (f != null && !f.captive)
            {
                free++;
                tally.merge(f.tradition, 1, Integer::sum);
                if (f.tradition.equals(religion))
                {
                    adherents++;
                }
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
            final double target = served ? service.target(adherents, customs, traits)
                : f.captive ? Devotion.target(0, 0, 0, 0) : service.minority(free == 0 ? 0 : tally.getOrDefault(f.tradition, 0) / (double) free);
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

    /**
     * Phase 3 (design 7.1, 17): every free adult citizen who has held its faith since before today rolls once (a stable
     * draw of its UUID and the day) against p(a -> b) summed over the traditions it could take: the town's share (all
     * free citizens, before anyone converts today), the spouse and coworkers (D-R37) and the pull across borders. A
     * convert starts at {@link Spread#CONVERT_DEVOTION}. Children follow their parents at birth and captives keep their
     * home religion, so neither rolls.
     */
    static Map<String, Integer> convertReal(final ReligionRecord rec, final List<Citizen> list, final String religion, final Conversion conv)
    {
        final Map<String, Integer> counts = new LinkedHashMap<>();
        final Map<String, String> byUuid = new HashMap<>();
        final Map<String, List<String>> byWork = new HashMap<>();
        int people = 0;
        for (final Citizen c : list)
        {
            final ReligionRecord.Faith f = rec.faiths.get(c.uuid());
            if (f == null || f.captive)
            {
                continue;
            }
            people++;
            counts.merge(f.tradition, 1, Integer::sum);
            byUuid.put(c.uuid(), f.tradition);
            if (c.work() != null)
            {
                byWork.computeIfAbsent(c.work(), k -> new ArrayList<>()).add(c.uuid());
            }
        }
        final Map<String, Integer> out = new LinkedHashMap<>();
        if (people == 0)
        {
            return out;
        }
        final Map<String, Double> townShare = new LinkedHashMap<>();
        final int all = people;
        counts.forEach((k, v) -> townShare.put(k, v / (double) all));
        final List<String[]> moves = new ArrayList<>();
        for (final Citizen c : list)
        {
            final ReligionRecord.Faith f = rec.faiths.get(c.uuid());
            if (f == null || f.captive || c.child() || f.sinceDay >= conv.day())
            {
                continue;
            }
            final List<String> coworkers = new ArrayList<>();
            if (c.work() != null)
            {
                for (final String u : byWork.getOrDefault(c.work(), List.of()))
                {
                    if (!u.equals(c.uuid()))
                    {
                        coworkers.add(byUuid.get(u));
                    }
                }
            }
            final Map<String, Double> share = Spread.personalShare(townShare, c.partner() == null ? null : byUuid.get(c.partner()), coworkers);
            final Map<String, Double> ch = Spread.chances(conv.content(), conv.settings(), f.tradition, f.devotion, share, conv.pull(),
                conv.religion(), conv.policy(), conv.taken());
            final String to = Spread.pick(ch, Religion.unit(c.uuid() + "|convert|" + conv.day()));
            if (to != null)
            {
                moves.add(new String[] {c.uuid(), f.tradition, to});
            }
        }
        final Spread.Veto veto = Spread.veto;
        for (final String[] m : moves)
        {
            if (veto != null && veto.cancels(conv.settlement(), m[0], Map.of(m[1], Map.of(m[2], 1))))
            {
                continue;
            }
            final ReligionRecord.Faith f = rec.faiths.get(m[0]);
            f.tradition = m[2];
            f.devotion = Spread.CONVERT_DEVOTION;
            f.sinceDay = conv.day();
            out.merge(m[1] + ">" + m[2], 1, Integer::sum);
        }
        return out;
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
