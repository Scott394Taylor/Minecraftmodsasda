package com.aexm.colonynations.overhaul.decree;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.DecreeDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Conquests;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Provincial Decrees (spec 10 section 5; docs/overhaul/design.md 7 and 7.1). Pure.
 * <p>
 * A faction that owns every region of a province may issue decrees there: 1 + floor(Authority / 34) at a time, each for
 * {@code issueInfluence} (10) Influence. A decree runs until revoked (or for its {@code durationDays}); revoking is free,
 * but the same decree cannot be issued again in that province for {@code cooldownDays} (10). Each has an upkeep (emeralds
 * a day through {@code Treasury.upkeep}, {@code Category.UPKEEP}, while the Emerald Economy is on; Influence every so many
 * days, and the decree lapses when the faction has too little) and a drawback (Rule 9). It ends when the faction no longer
 * owns the whole province, changes government (a government decree) or ends.
 * <p>
 * Its terms ({@code decrees/}, {@link #KEYS}) are read by the systems they touch: {@code tax} by 06's taxes, {@code
 * food_price} by 06's market, {@code devotion} by 07 (through {@code OverhaulHooks}), {@code order}, {@code garrison},
 * {@code happiness}, {@code rebellion} and {@code food_days} by Public Order, {@code allegiance} and {@code happiness} by
 * Allegiance, {@code output}, {@code growth}, {@code build} and {@code food_days} by the simulated towns, {@code culture}
 * by the culture borders, {@code walls_minor} by the AI capitals' walls; {@code legitimacy}, {@code legitimacy_unstable}
 * and {@code dismiss_governor} act once, when issued. Part 2 (design 7.2): {@code output_wood}, {@code output_ore},
 * {@code defence} and {@code famine} by the simulated towns, {@code price} by 06's market, {@code levy} and {@code rent}
 * each day, {@code pledge}, {@code plunder} and {@code migrate} once, when issued. All sizes are game balance.
 */
public final class Decrees
{
    public static final String TAX = "tax";
    public static final String ORDER = "order";
    public static final String OUTPUT = "output";
    public static final String GROWTH = "growth";
    public static final String BUILD = "build";
    public static final String GARRISON = "garrison";
    public static final String FOOD_DAYS = "food_days";
    public static final String FOOD_PRICE = "food_price";
    public static final String DEVOTION = "devotion";
    public static final String CULTURE = "culture";
    public static final String ALLEGIANCE = "allegiance";
    public static final String HAPPINESS = "happiness";
    public static final String REBELLION = "rebellion";
    public static final String WALLS_MINOR = "walls_minor";
    public static final String LEGITIMACY = "legitimacy";
    public static final String LEGITIMACY_UNSTABLE = "legitimacy_unstable";
    public static final String DISMISS_GOVERNOR = "dismiss_governor";
    // Phase 4 part 2 (design 7.2)
    /** Simulated wood (timber) and ore output x (1 + term). */
    public static final String OUTPUT_WOOD = "output_wood";
    public static final String OUTPUT_ORE = "output_ore";
    /** Added to the town's own building defence in simulation (as the governors' Military term). */
    public static final String DEFENCE = "defence";
    /** Days of food need given to a simulated town in a famine (its stock below one day's need). */
    public static final String FAMINE = "famine";
    /** Above 0: that famine food is drawn from the faction capital's stock instead of a reserve. */
    public static final String FAMINE_FROM_CAPITAL = "famine_from_capital";
    /** Every resource's price x (1 + term) in 06's market (with {@code food_price} for food). */
    public static final String PRICE = "price";
    /** Emeralds a day per 10 people of each town in the province, from the town's purse to the faction (06's town line). */
    public static final String LEVY = "levy";
    /** Emeralds a day paid in from outside (a lease). */
    public static final String RENT = "rent";
    /** Emeralds per 10 people of the target paid in once when issued, paid back when revoked (a pledge). */
    public static final String PLEDGE = "pledge";
    /** Emeralds per 10 people of the province's towns paid in once when issued (plunder). */
    public static final String PLUNDER = "plunder";
    /** Share of each other simulated town's people of the province moved to the target once when issued. */
    public static final String MIGRATE = "migrate";
    public static final List<String> KEYS = List.of(TAX, ORDER, OUTPUT, GROWTH, BUILD, GARRISON, FOOD_DAYS, FOOD_PRICE, DEVOTION, CULTURE,
        ALLEGIANCE, HAPPINESS, REBELLION, WALLS_MINOR, LEGITIMACY, LEGITIMACY_UNSTABLE, DISMISS_GOVERNOR, OUTPUT_WOOD, OUTPUT_ORE, DEFENCE,
        FAMINE, FAMINE_FROM_CAPITAL, PRICE, LEVY, RENT, PLEDGE, PLUNDER, MIGRATE);
    /**
     * A term only for the decree's target settlement, for towns where the state religion is a minority, for villages, for
     * towns once captured (part 2), for towns by water (part 2).
     */
    public static final String TARGET = "_target";
    public static final String MINORITY = "_minority";
    public static final String VILLAGE = "_village";
    public static final String CONQUERED = "_conquered";
    public static final String WATER = "_water";
    public static final List<String> SCOPES = List.of(TARGET, MINORITY, VILLAGE, CONQUERED, WATER);
    public static final String SEAT = "seat";
    public static final String TEMPLE = "temple";
    /** The province's town of the faction with the most people that is not its faction capital (a pledged district). */
    public static final String LARGEST = "largest";
    /** The province's simulated town of the faction with the fewest people (a place to repopulate). */
    public static final String SMALLEST = "smallest";
    /** Design 7: one slot, plus one per 34 Authority. */
    public static final double AUTHORITY_PER_SLOT = 34;
    /** Food days a decree tops a town up to. */
    public static final double FOOD_DAYS_MAX = 10;
    /** {@code legitimacy_unstable} applies below this Stability (the estates' consent, Historical Basis 22.2). */
    public static final double UNSTABLE = 50;
    /** An AI faction issues a decree only when its score passes this (game balance). */
    public static final double AI_MIN_SCORE = 3;

    /**
     * Server config {@code overhaul.decrees}: {@code enabled} (needs regions and Allegiance), AI factions issue, the most an
     * AI faction keeps at a time, Influence to issue, days before a revoked decree may be issued again in that province.
     */
    public record Settings(boolean enabled, boolean aiIssues, int aiMax, double issueInfluence, int cooldownDays)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 2, 10, 10);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** Why an issue was refused; OK when it was issued. */
    public enum Verdict
    {
        OK,
        OFF,
        NO_GOVERNMENT,
        UNKNOWN,
        WRONG_GOVERNMENT,
        NO_PROVINCE,
        NOT_WHOLE,
        NO_SLOT,
        ACTIVE,
        COOLDOWN,
        NO_INFLUENCE;

        public String key()
        {
            return "colonynations.overhaul.decree.verdict." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Why a decree ended. */
    public enum End
    {
        REVOKED,
        LOST,
        INFLUENCE,
        EXPIRED,
        GOVERNMENT,
        GONE;

        public String key()
        {
            return "colonynations.overhaul.decree.reason." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A decree issued ({@code end} null) or ended. {@code dismissed}: the governor an issue dismissed, else null. */
    public record News(DecreeRecord decree, End end, GovernorRecord dismissed)
    {
    }

    /** The faction owning every region of {@code province} in {@code dimension}, or null (none, or not known). */
    public interface Owners
    {
        String owner(String dimension, String province);
    }

    private Decrees()
    {
    }

    // ------------------------------------------------------------------------------------------------ keys

    /** The save key of a decree in a province: "province key#decree". */
    public static String key(final String province, final String decree)
    {
        return province + "#" + decree;
    }

    /** The dimension of a province key ("dimension|province|faction"), or null. */
    public static String dimension(final String province)
    {
        final int a = province == null ? -1 : province.indexOf('|');
        return a <= 0 ? null : province.substring(0, a);
    }

    /** The province id of a province key, or null. */
    public static String provinceId(final String province)
    {
        final int a = province == null ? -1 : province.indexOf('|');
        final int b = province == null ? -1 : province.lastIndexOf('|');
        return a < 0 || b <= a + 1 ? null : province.substring(a + 1, b);
    }

    /** The faction of a province key, or null. */
    public static String faction(final String province)
    {
        final int a = province == null ? -1 : province.indexOf('|');
        final int b = province == null ? -1 : province.lastIndexOf('|');
        return b <= a || b + 1 >= province.length() ? null : province.substring(b + 1);
    }

    /** Province owners from the region stores ({@code RegionStore.provinceOwner}); null stores: none known. */
    public static Owners owners(final WorldState state, final RegionRules.Stores stores)
    {
        return (dimension, province) -> {
            final RegionStore store = stores == null || dimension == null ? null : stores.store(dimension);
            final ProvinceRecord p = store == null || province == null ? null : store.province(province);
            return p == null ? null : store.provinceOwner(p, id -> {
                final Settlement s = state.settlement(id);
                return s == null ? null : s.nation;
            });
        };
    }

    /** Whether faction {@code faction} owns every region of the province of key {@code province}. */
    public static boolean whole(final Owners owners, final String province, final String faction)
    {
        return owners != null && faction != null && faction.equals(faction(province))
            && faction.equals(owners.owner(dimension(province), provinceId(province)));
    }

    /** Decree slots of faction {@code n} in a province: 1 + floor(Authority / 34), Authority 0..100. */
    public static int slots(final Nation n)
    {
        final double a = n == null || n.gov == null ? 0 : MathUtil.clamp(n.gov.authority, 0, 100);
        return 1 + (int) Math.floor(a / AUTHORITY_PER_SLOT);
    }

    /** Decrees in force in the province of key {@code province}, sorted by decree id. */
    public static List<DecreeRecord> in(final WorldState state, final String province)
    {
        final List<DecreeRecord> out = new ArrayList<>();
        if (state == null || state.overhaul == null || province == null)
        {
            return out;
        }
        for (final DecreeRecord d : state.overhaul.decrees.values())
        {
            if (province.equals(d.province))
            {
                out.add(d);
            }
        }
        out.sort(java.util.Comparator.comparing(d -> d.decree));
        return out;
    }

    /** Decrees of faction {@code faction}, by save key. */
    public static Map<String, DecreeRecord> of(final WorldState state, final String faction)
    {
        final Map<String, DecreeRecord> out = new TreeMap<>();
        state.overhaul.decrees.forEach((k, d) -> {
            if (faction.equals(d.faction))
            {
                out.put(k, d);
            }
        });
        return out;
    }

    /** Province keys of faction {@code n}'s counted settlements (from {@code OrderRecord.province}), sorted. */
    public static TreeSet<String> provinces(final WorldState state, final Nation n)
    {
        final TreeSet<String> out = new TreeSet<>();
        for (final Settlement s : state.settlements.values())
        {
            final OrderRecord rec = state.overhaul.orders.get(s.id);
            if (rec != null && rec.province != null && n.id.equals(s.nation) && OrderDay.counts(state, s))
            {
                out.add(rec.province);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ effects

    /**
     * The sum of term {@code key} of every decree in force in {@code s}'s province for its faction, with the scoped terms
     * that reach it ({@code key_target} when it is the decree's target, {@code key_minority} where the state religion is
     * a minority, {@code key_village} below Town size, {@code key_conquered} in a town once captured, {@code key_water} in a
     * town whose region lies by water); 0 with decrees off or none.
     */
    public static double effect(final WorldState state, final Settlement s, final String key)
    {
        if (!settings.enabled() || state == null || state.overhaul == null || state.overhaul.decrees.isEmpty() || s == null || s.nation == null)
        {
            return 0;
        }
        final OrderRecord rec = state.overhaul.orders.get(s.id);
        if (rec == null || rec.province == null)
        {
            return 0;
        }
        double sum = 0;
        int minority = -1;
        for (final DecreeRecord d : state.overhaul.decrees.values())
        {
            if (!rec.province.equals(d.province) || !s.nation.equals(d.faction))
            {
                continue;
            }
            sum += d.terms.getOrDefault(key, 0.0);
            final Double t = d.terms.get(key + TARGET);
            if (t != null && s.id.equals(d.target))
            {
                sum += t;
            }
            final Double m = d.terms.get(key + MINORITY);
            if (m != null)
            {
                if (minority < 0)
                {
                    minority = minority(state, s) ? 1 : 0;
                }
                if (minority == 1)
                {
                    sum += m;
                }
            }
            final Double v = d.terms.get(key + VILLAGE);
            if (v != null && village(s))
            {
                sum += v;
            }
            final Double c = d.terms.get(key + CONQUERED);
            if (c != null && rec.captured >= 0)
            {
                sum += c;
            }
            final Double w = d.terms.get(key + WATER);
            if (w != null && rec.water)
            {
                sum += w;
            }
        }
        return sum;
    }

    /** max(0, 1 + {@link #effect}): what a factor term multiplies by. */
    public static double factor(final WorldState state, final Settlement s, final String key)
    {
        return Math.max(0, 1 + effect(state, s, key));
    }

    /** The sum of the unscoped term {@code key} of the decrees in force in the province of key {@code province}. */
    public static double provinceEffect(final WorldState state, final String province, final String key)
    {
        if (!settings.enabled() || state == null || state.overhaul == null || province == null)
        {
            return 0;
        }
        double sum = 0;
        for (final DecreeRecord d : state.overhaul.decrees.values())
        {
            if (province.equals(d.province))
            {
                sum += d.terms.getOrDefault(key, 0.0);
            }
        }
        return sum;
    }

    /** Whether the state religion of {@code s}'s faction is a minority there (07 on; more than half outside it). */
    public static boolean minority(final WorldState state, final Settlement s)
    {
        if (!Religion.settings.enabled() || state.religion == null || s.nation == null)
        {
            return false;
        }
        final ReligionRecord.State st = state.religion.state(s.nation);
        return st != null && st.religion != null && Conquests.minority(state.religion.town(s.id), st.religion) > 0.5;
    }

    /** Below Town size (hamlet, village). */
    public static boolean village(final Settlement s)
    {
        return s.tier == null || s.tier.ordinal() < SettlementTier.TOWN.ordinal();
    }

    /**
     * Design 7.1: a decree's food days in a simulated town, once a simulated day: up to {@link #FOOD_DAYS_MAX} days of its
     * food need added ({@code food_days} > 0), or drawn down to 0 (< 0). {@code need} is the town's food a day.
     */
    public static void feed(final WorldState state, final Settlement s, final double need)
    {
        final double fd = effect(state, s, FOOD_DAYS);
        final double famine = effect(state, s, FAMINE);
        if (fd == 0 && famine <= 0 || !(need > 0))
        {
            return;
        }
        final com.aexm.colonynations.settlement.Resource food = com.aexm.colonynations.settlement.Resource.FOOD;
        if (famine > 0 && s.stock(food) < need)
        {
            relieve(state, s, famine * need);
        }
        if (fd == 0)
        {
            return;
        }
        final double stock = Math.max(0, s.stock(food));
        if (fd > 0)
        {
            final double cap = FOOD_DAYS_MAX * need;
            if (stock < cap)
            {
                s.setStock(food, MathUtil.round2(Math.min(cap, stock + fd * need)));
            }
        }
        else
        {
            s.setStock(food, MathUtil.round2(Math.max(0, stock + fd * need)));
        }
    }

    /**
     * Part 2 (design 7.2): famine relief of {@code amount} food for a simulated town whose stock fell below one day's need:
     * from a reserve (Reserve Rice), or drawn from the faction capital's stock while a {@code famine_from_capital} term is in
     * force (Open the Storehouses; up to what the capital holds; the capital itself gets nothing from itself).
     */
    static void relieve(final WorldState state, final Settlement s, final double amount)
    {
        final com.aexm.colonynations.settlement.Resource food = com.aexm.colonynations.settlement.Resource.FOOD;
        double give = amount;
        if (effect(state, s, FAMINE_FROM_CAPITAL) > 0)
        {
            final Nation n = state.nation(s.nation);
            final Settlement cap = n == null || n.capital == null ? null : state.settlement(n.capital);
            if (cap == null || cap == s)
            {
                return;
            }
            give = Math.min(give, Math.max(0, cap.stock(food)));
            cap.setStock(food, MathUtil.round2(Math.max(0, cap.stock(food) - give)));
        }
        if (give > 0)
        {
            s.setStock(food, MathUtil.round2(Math.max(0, s.stock(food)) + give));
        }
    }

    // ------------------------------------------------------------------------------------------------ issue and revoke

    /** Whether faction {@code n} may issue {@code decree} in the province of key {@code province} now. */
    public static Verdict check(final WorldState state, final Content content, final Owners owners, final Nation n, final String province,
                                final String decree, final long overhaulDay)
    {
        final Settings set = settings;
        if (!set.enabled())
        {
            return Verdict.OFF;
        }
        if (n == null || n.ended() || n.gov == null)
        {
            return Verdict.NO_GOVERNMENT;
        }
        final DecreeDef def = content == null || decree == null ? null : content.decrees.get(decree);
        if (def == null)
        {
            return Verdict.UNKNOWN;
        }
        if (!def.shared() && !def.government.equals(n.government))
        {
            return Verdict.WRONG_GOVERNMENT;
        }
        if (province == null || provinceId(province) == null)
        {
            return Verdict.NO_PROVINCE;
        }
        if (!whole(owners, province, n.id))
        {
            return Verdict.NOT_WHOLE;
        }
        final String key = key(province, decree);
        if (state.overhaul.decrees.containsKey(key))
        {
            return Verdict.ACTIVE;
        }
        final Long cool = state.overhaul.decreeCooldowns.get(key);
        if (cool != null && overhaulDay < cool)
        {
            return Verdict.COOLDOWN;
        }
        if (in(state, province).size() >= slots(n))
        {
            return Verdict.NO_SLOT;
        }
        if (n.gov.influence + 1e-9 < set.issueInfluence())
        {
            return Verdict.NO_INFLUENCE;
        }
        return Verdict.OK;
    }

    /** What an issue did: its verdict, the decree (null unless OK), the governor it dismissed (or null). */
    public record Issued(Verdict verdict, DecreeRecord decree, GovernorRecord dismissed)
    {
    }

    /**
     * Issues {@code decree} for faction {@code n} in the province of key {@code province}: pays the Influence, records it,
     * picks its target and applies the one-time terms (Legitimacy; the province governor dismissed).
     */
    public static Issued issue(final WorldState state, final Content content, final Owners owners, final Nation n, final String province,
                               final String decree, final long overhaulDay)
    {
        final Verdict v = check(state, content, owners, n, province, decree, overhaulDay);
        if (v != Verdict.OK)
        {
            return new Issued(v, null, null);
        }
        final DecreeDef def = content.decrees.get(decree);
        n.gov.influence = MathUtil.round2(Math.max(0, n.gov.influence - settings.issueInfluence()));
        final DecreeRecord d = new DecreeRecord();
        d.faction = n.id;
        d.province = province;
        d.decree = decree;
        d.issued = overhaulDay;
        d.until = def.durationDays > 0 ? overhaulDay + def.durationDays : -1;
        d.influenceDue = def.upkeep.influence > 0 && def.upkeep.influenceEvery > 0 ? overhaulDay + def.upkeep.influenceEvery : -1;
        d.terms = new LinkedHashMap<>(def.terms());
        d.target = target(state, def, n, province);
        state.overhaul.decrees.put(key(province, decree), d);
        final double legit = d.terms.getOrDefault(LEGITIMACY, 0.0)
            + (n.gov.stability < UNSTABLE ? d.terms.getOrDefault(LEGITIMACY_UNSTABLE, 0.0) : 0);
        if (legit != 0)
        {
            n.gov.legitimacy = MathUtil.round2(MathUtil.clamp(n.gov.legitimacy + legit, 0, 100));
        }
        GovernorRecord dismissed = null;
        if (d.terms.getOrDefault(DISMISS_GOVERNOR, 0.0) > 0)
        {
            dismissed = Governors.dismiss(state, n, Governors.PROVINCE + province);
        }
        once(state, n, d);
        return new Issued(Verdict.OK, d, dismissed);
    }

    /** Revokes faction {@code n}'s {@code decree} in the province: no refund, not again there for {@code cooldownDays}. */
    public static DecreeRecord revoke(final WorldState state, final Nation n, final String province, final String decree, final long overhaulDay)
    {
        final String key = key(province, decree);
        final DecreeRecord d = state.overhaul.decrees.get(key);
        if (d == null || n == null || !n.id.equals(d.faction))
        {
            return null;
        }
        state.overhaul.decrees.remove(key);
        state.overhaul.decreeCooldowns.put(key, overhaulDay + Math.max(0, settings.cooldownDays()));
        repay(state, n, d, state.day);
        return d;
    }

    /**
     * Part 2 (design 7.2), the terms that act once when a decree is issued: a pledge's lump sum (per 10 people of its
     * target, from outside, {@code Category.OTHER}, kept in {@link DecreeRecord#lump} to be paid back), plunder (per 10
     * people of the faction's towns in the province, {@code Category.PLUNDER}), and a resettlement: {@code migrate} of each
     * other simulated town's people of the faction in the province (rounded down, at least one stays) moved to the target,
     * when the target is a simulated town too. Real colonies and player settlements are never moved.
     */
    static void once(final WorldState state, final Nation n, final DecreeRecord d)
    {
        final double pledge = d.terms.getOrDefault(PLEDGE, 0.0);
        final Settlement target = d.target == null ? null : state.settlement(d.target);
        if (pledge > 0 && target != null)
        {
            d.lump = MathUtil.round2(pledge * Math.max(0, target.population) / 10.0);
            Treasury.income(state, n, d.lump, state.day, Category.OTHER);
        }
        final double plunder = d.terms.getOrDefault(PLUNDER, 0.0);
        if (plunder > 0)
        {
            int people = 0;
            for (final Settlement s : towns(state, d))
            {
                people += Math.max(0, s.population);
            }
            Treasury.income(state, n, MathUtil.round2(plunder * people / 10.0), state.day, Category.PLUNDER);
        }
        final double migrate = d.terms.getOrDefault(MIGRATE, 0.0);
        if (migrate > 0 && simulated(target))
        {
            int moved = 0;
            for (final Settlement s : towns(state, d))
            {
                if (s == target || !simulated(s))
                {
                    continue;
                }
                final int m = Math.min((int) Math.floor(migrate * s.population), s.population - 1);
                if (m > 0)
                {
                    s.population -= m;
                    moved += m;
                }
            }
            target.population += moved;
        }
    }

    /** A town Colony Nations simulates for an AI faction: ABSTRACT and not a player's. */
    private static boolean simulated(final Settlement s)
    {
        return s != null && !s.playerOwned && s.state == com.aexm.colonynations.settlement.SettlementState.ABSTRACT;
    }

    /** The faction's counted towns in the decree's province, by id. */
    static List<Settlement> towns(final WorldState state, final DecreeRecord d)
    {
        final List<Settlement> out = new ArrayList<>();
        for (final String id : new TreeSet<>(state.settlements.keySet()))
        {
            final Settlement s = state.settlement(id);
            final OrderRecord rec = state.overhaul.orders.get(id);
            if (rec != null && d.province.equals(rec.province) && d.faction.equals(s.nation) && OrderDay.counts(state, s))
            {
                out.add(s);
            }
        }
        return out;
    }

    /** A pledge paid back (revoked, lapsed, its government changed or its time out): its lump through {@code Treasury.upkeep}. */
    private static void repay(final WorldState state, final Nation n, final DecreeRecord d, final long day)
    {
        if (d.lump > 0 && n != null)
        {
            Treasury.upkeep(state, n, d.lump, day, Category.OTHER);
            d.lump = 0;
        }
    }

    /**
     * The settlement a decree's {@code _target} terms reach: {@code seat} the faction's province capital there (a capital
     * of either kind, {@code OrderRecord.provinceSeat}); {@code temple} its town there with the highest temple (07's
     * {@code ReligionRecord.Town.temple}; ties: the seat, then the id); {@code largest} its town there with the most people
     * that is not its faction capital, {@code smallest} its simulated town there with the fewest (ties: the first id).
     * Null for none.
     */
    public static String target(final WorldState state, final DecreeDef def, final Nation n, final String province)
    {
        if (def.target == null)
        {
            return null;
        }
        String best = null;
        int bestTemple = -1;
        boolean bestSeat = false;
        for (final String id : new TreeSet<>(state.settlements.keySet()))
        {
            final Settlement s = state.settlement(id);
            final OrderRecord rec = state.overhaul.orders.get(id);
            if (rec == null || !province.equals(rec.province) || !n.id.equals(s.nation) || !OrderDay.counts(state, s))
            {
                continue;
            }
            if (SEAT.equals(def.target))
            {
                if (rec.provinceSeat)
                {
                    return id;
                }
                continue;
            }
            if (LARGEST.equals(def.target) || SMALLEST.equals(def.target))
            {
                final boolean largest = LARGEST.equals(def.target);
                if (largest ? id.equals(n.capital) : !simulated(s))
                {
                    continue;
                }
                // bestTemple holds the best population so far (ties: the first id)
                if (best == null || (largest ? s.population > bestTemple : s.population < bestTemple))
                {
                    best = id;
                    bestTemple = s.population;
                }
                continue;
            }
            final ReligionRecord.Town town = state.religion == null ? null : state.religion.town(id);
            final int temple = town == null ? 0 : town.temple;
            if (temple > bestTemple || temple == bestTemple && rec.provinceSeat && !bestSeat)
            {
                best = id;
                bestTemple = temple;
                bestSeat = rec.provinceSeat;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * One overhaul day (design 7.1): each decree whose faction is gone, whose government no longer has it, whose province
     * its faction no longer owns whole, or whose time ran out ends; the others refresh their terms and target and pay
     * their upkeep (emeralds while the Emerald Economy is on; Influence when due, else the decree lapses). Then AI factions
     * on their council day issue. {@code day} is Colony Nations' day (the treasury's).
     */
    public static List<News> day(final WorldState state, final Content content, final Owners owners, final long day, final long overhaulDay)
    {
        final Settings set = settings;
        if (!set.enabled())
        {
            return List.of();
        }
        final List<News> news = new ArrayList<>();
        state.overhaul.decreeCooldowns.values().removeIf(d -> d == null || d <= overhaulDay);
        for (final String key : new TreeSet<>(state.overhaul.decrees.keySet()))
        {
            final DecreeRecord d = state.overhaul.decrees.get(key);
            final Nation n = state.nation(d.faction);
            final DecreeDef def = content == null ? null : content.decrees.get(d.decree);
            End end = null;
            if (n == null || n.ended() || n.gov == null || def == null)
            {
                end = End.GONE;
            }
            else if (!def.shared() && !def.government.equals(n.government))
            {
                end = End.GOVERNMENT;
            }
            else if (!whole(owners, d.province, n.id))
            {
                end = End.LOST;
            }
            else if (d.until >= 0 && overhaulDay >= d.until)
            {
                end = End.EXPIRED;
            }
            else if (d.influenceDue >= 0 && overhaulDay >= d.influenceDue)
            {
                if (n.gov.influence + 1e-9 < def.upkeep.influence)
                {
                    end = End.INFLUENCE;
                }
                else
                {
                    n.gov.influence = MathUtil.round2(Math.max(0, n.gov.influence - def.upkeep.influence));
                    d.influenceDue = def.upkeep.influenceEvery > 0 ? overhaulDay + def.upkeep.influenceEvery : -1;
                }
            }
            if (end != null)
            {
                state.overhaul.decrees.remove(key);
                // A pledge is paid back unless the land itself went (lost, or the faction gone): part 2, D-V71.
                if (end != End.LOST && end != End.GONE)
                {
                    repay(state, n, d, day);
                }
                news.add(new News(d, end, null));
                continue;
            }
            d.terms = new LinkedHashMap<>(def.terms());
            d.target = target(state, def, n, d.province);
            if (d.paid != overhaulDay)
            {
                d.paid = overhaulDay;
                final double cost = upkeep(state, def, d.province, n.id);
                if (EconomySettings.get().enabled() && cost > 0)
                {
                    Treasury.upkeep(state, n, cost, day, Category.UPKEEP);
                }
                income(state, n, d, day);
            }
        }
        if (set.aiIssues() && set.aiMax() > 0)
        {
            for (final String id : new TreeSet<>(state.nations.keySet()))
            {
                final Nation n = state.nation(id);
                if (n != null && n.isAi() && !n.ended() && !n.minor && Ministries.councilDay(n, overhaulDay))
                {
                    final Issued is = aiIssue(state, content, owners, n, day, overhaulDay);
                    if (is != null)
                    {
                        news.add(new News(is.decree(), null, is.dismissed()));
                    }
                }
            }
        }
        return news;
    }

    /**
     * Part 2 (design 7.2), a decree's daily income: {@code levy} emeralds per 10 people of each of the faction's towns in
     * the province from the town's purse (06's {@code Taxes.townLine}: a move, up to what the purse holds; player
     * settlements pay nothing; with the economy off the treasury gains it as before 06), and {@code rent} emeralds from
     * outside ({@code Category.TAX}).
     */
    static void income(final WorldState state, final Nation n, final DecreeRecord d, final long day)
    {
        final double levy = d.terms.getOrDefault(LEVY, 0.0);
        if (levy > 0)
        {
            com.aexm.colonynations.economy.tax.Taxes.townLine(state, n, towns(state, d), s -> levy * Math.max(0, s.population) / 10.0, day);
        }
        final double rent = d.terms.getOrDefault(RENT, 0.0);
        if (rent > 0)
        {
            Treasury.income(state, n, MathUtil.round2(rent), day, Category.TAX);
        }
    }

    /** Emeralds a day: the fixed part plus one per {@code perPeople} people of the faction's towns in the province. */
    public static double upkeep(final WorldState state, final DecreeDef def, final String province, final String faction)
    {
        double cost = def.upkeep.emeralds;
        if (def.upkeep.perPeople > 0)
        {
            int people = 0;
            for (final Settlement s : state.settlements.values())
            {
                final OrderRecord rec = state.overhaul.orders.get(s.id);
                if (rec != null && province.equals(rec.province) && faction.equals(s.nation))
                {
                    people += Math.max(0, s.population);
                }
            }
            cost += people / (double) def.upkeep.perPeople;
        }
        return MathUtil.round2(cost);
    }

    // ------------------------------------------------------------------------------------------------ AI

    /**
     * An AI faction's issue on its council day (design 7.1): below {@code aiMax} decrees, with Influence for two issues and
     * a treasury for 20 days of the upkeep, it issues the best-scoring decree ({@link #score}) of its government and the
     * shared pool in a province it owns whole with a free slot, when the score passes {@link #AI_MIN_SCORE}; ties by the
     * province key, then the decree id. At most one a council day. Returns what was issued, or null.
     */
    public static Issued aiIssue(final WorldState state, final Content content, final Owners owners, final Nation n, final long day,
                                 final long overhaulDay)
    {
        final Settings set = settings;
        if (content == null || n.gov == null || n.government == null || of(state, n.id).size() >= set.aiMax()
            || n.gov.influence + 1e-9 < 2 * set.issueInfluence())
        {
            return null;
        }
        final double funds = EconomySettings.get().enabled() ? Treasury.funds(state, n, day) : Double.POSITIVE_INFINITY;
        String bestProvince = null;
        String bestDecree = null;
        double best = AI_MIN_SCORE;
        for (final String province : provinces(state, n))
        {
            if (!whole(owners, province, n.id) || in(state, province).size() >= slots(n))
            {
                continue;
            }
            for (final DecreeDef def : content.decrees.values())
            {
                if (!def.shared() && !def.government.equals(n.government)
                    || check(state, content, owners, n, province, def.id, overhaulDay) != Verdict.OK)
                {
                    continue;
                }
                if (funds < 20 * upkeep(state, def, province, n.id))
                {
                    continue;
                }
                final double sc = score(state, def, n, province);
                if (sc > best + 1e-9)
                {
                    best = sc;
                    bestProvince = province;
                    bestDecree = def.id;
                }
            }
        }
        return bestDecree == null ? null : issue(state, content, owners, n, bestProvince, bestDecree, overhaulDay);
    }

    /**
     * How much an AI faction wants {@code def} in a province (game balance, design 7.1): each term weighted by what the
     * province needs (order counts four times while its Public Order is below 0, rebellion five times below -25), scoped
     * terms at half, less its upkeep (2 per emerald a day, 5 per Influence a day).
     */
    public static double score(final WorldState state, final DecreeDef def, final Nation n, final String province)
    {
        double po = 0;
        double allegiance = 100;
        int people = 0;
        for (final Settlement s : state.settlements.values())
        {
            final OrderRecord rec = state.overhaul.orders.get(s.id);
            if (rec != null && province.equals(rec.province) && n.id.equals(s.nation))
            {
                po = rec.po;
                allegiance = Math.min(allegiance, rec.allegiance);
                people += Math.max(0, s.population);
            }
        }
        final boolean governor = state.overhaul.governors.containsKey(Governors.PROVINCE + province);
        double sc = 0;
        for (final Map.Entry<String, Double> e : def.terms().entrySet())
        {
            String k = e.getKey();
            double scope = 1;
            for (final String suffix : SCOPES)
            {
                if (k.endsWith(suffix))
                {
                    k = k.substring(0, k.length() - suffix.length());
                    scope = 0.5;
                }
            }
            final double v = e.getValue();
            final double w = switch (k)
            {
                case ORDER -> po < 0 ? 1.0 : 0.25;
                case ALLEGIANCE -> allegiance < 50 ? 1.0 : 0.5;
                case TAX -> 40;
                case OUTPUT -> 100;
                case GROWTH -> 50;
                case BUILD -> 30;
                case GARRISON -> po < 0 ? 20 : 10;
                case FOOD_DAYS -> 3;
                case FOOD_PRICE -> 30;
                case DEVOTION -> 0.5;
                case CULTURE -> 2;
                case HAPPINESS -> 6;
                case REBELLION -> po < -25 ? 25 : 5;
                case WALLS_MINOR -> 2;
                case LEGITIMACY -> 0.5;
                case LEGITIMACY_UNSTABLE -> n.gov.stability < UNSTABLE ? 0.5 : 0;
                case DISMISS_GOVERNOR -> governor ? 8 : 0;
                // part 2 (design 7.2)
                case OUTPUT_WOOD, OUTPUT_ORE -> 30;
                case DEFENCE -> po < 0 ? 20 : 10;
                case FAMINE -> 1;
                case FAMINE_FROM_CAPITAL -> 2;
                case PRICE -> 30;
                case LEVY -> 2 * people / 10.0;
                case RENT -> 2;
                case PLEDGE, PLUNDER -> 0.5;
                case MIGRATE -> 20;
                default -> 0;
            };
            // food price, any price, rebellion, a dismissed governor and famine food from the capital are costs when positive
            final boolean costWhenUp = FOOD_PRICE.equals(k) || PRICE.equals(k) || REBELLION.equals(k) || DISMISS_GOVERNOR.equals(k)
                || FAMINE_FROM_CAPITAL.equals(k);
            sc += (costWhenUp ? -1 : 1) * w * v * scope;
        }
        final double emeralds = def.upkeep.emeralds + (def.upkeep.perPeople > 0 ? people / (double) def.upkeep.perPeople : 0);
        final double influence = def.upkeep.influenceEvery > 0 ? def.upkeep.influence / def.upkeep.influenceEvery : 0;
        return sc - 2 * emeralds - 5 * influence;
    }
}
