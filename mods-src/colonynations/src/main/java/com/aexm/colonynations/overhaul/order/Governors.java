package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernorOfficeDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Governors (spec 10 section 4.3; docs/overhaul/design.md 6, 6.1 and 6.2). Pure.
 * <p>
 * A council member of the faction (01's council seats) governs one province from a capital the faction holds there, or
 * one settlement, with one of six specialisations. Its effect is full in every settlement of the faction in that
 * province and half in a single governed settlement (the larger applies where both reach a town):
 * <pre>
 *   economy   simulated output x (1 + 0.10)        order     O* + 15 (Public Order)
 *   military  Settlement.defense x (1 + 0.20)      faith     07 devotion target + 5; culture from religious buildings x 1.5
 *   growth    simulated growth x (1 + 0.15)        culture   culture a day x 1.25 (region_gen/culture.json governor)
 * </pre>
 * Every governor adds {@code Allegiance.GOVERNOR_TERM} (+10) where it governs. Each costs {@code Settings.cost} emeralds a
 * day ({@code Treasury.upkeep}, {@code Category.UPKEEP}: an AI faction's treasury, a player's dues) while the Emerald
 * Economy is on, and its seat counts as vacant ({@code Council.VACANT}) while it governs. The office name comes from the
 * government ({@code governor_offices/}, Historical Basis 22.1). All numbers are game balance.
 */
public final class Governors
{
    public static final String PROVINCE = "province:";
    public static final String SETTLEMENT = "settlement:";
    /** A single governed settlement gets half the effect (design 6). */
    public static final double HALF = 0.5;
    public static final double ECONOMY = 0.10;
    public static final double MILITARY = 0.20;
    public static final double FAITH_DEVOTION = 5;
    public static final double FAITH_TEMPLE = 0.5;
    public static final double GROWTH = 0.15;

    public enum Spec
    {
        ECONOMY,
        ORDER,
        MILITARY,
        FAITH,
        GROWTH,
        CULTURE;

        public String id()
        {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Spec byId(final String id)
        {
            for (final Spec s : values())
            {
                if (s.id().equals(id))
                {
                    return s;
                }
            }
            return null;
        }
    }

    /**
     * Server config {@code overhaul.governors}: {@code enabled} (and Allegiance and regions), AI appointments, the most an
     * AI faction keeps, the cost a day.
     */
    public record Settings(boolean enabled, boolean aiAppoints, int aiMax, double cost)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 2, 1.0);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** Why an appointment was refused; OK when it was made. */
    public enum Verdict
    {
        OK,
        OFF,
        NO_GOVERNMENT,
        BAD_SPEC,
        BAD_SEAT,
        SEAT_EMPTY,
        SEAT_BUSY,
        TAKEN,
        NOT_HELD,
        NO_SEAT,
        NO_PROVINCE;

        public String key()
        {
            return "colonynations.overhaul.governor.verdict." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Why a governorship ended. */
    public enum End
    {
        DISMISSED,
        LOST,
        VACANT,
        GONE;

        public String key()
        {
            return "colonynations.overhaul.governor.reason." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A governor appointed ({@code end} null) or ended. */
    public record News(GovernorRecord governor, End end)
    {
    }

    /** Who holds a governor's seat now, or null when it is empty. The server answers for players' factions. */
    public interface Holders
    {
        String holder(Nation n, GovernorRecord g);
    }

    /** An AI faction's councillor on the seat (01's {@code GovState.council}). */
    public static String aiHolder(final Nation n, final String seat)
    {
        return n == null || n.gov == null || seat == null ? null : n.gov.council.get(seat);
    }

    private Governors()
    {
    }

    /** Who may appoint and dismiss a player's faction's governors: its Sovereign or a Lord (an owner without members). */
    public static boolean mayAppoint(final Nation n, final String uuid)
    {
        if (n == null || uuid == null || n.isAi())
        {
            return false;
        }
        final FactionRank r = Factions.rankOf(n, uuid);
        return r == FactionRank.SOVEREIGN || r == FactionRank.LORD || r == null && n.members.isEmpty() && uuid.equals(n.ownerUuid);
    }

    // ------------------------------------------------------------------------------------------------ effects

    /**
     * The share of {@code spec} reaching {@code s}: 1 from a governor of its province with that specialisation, 0.5 from a
     * governor of the settlement itself, the larger where both; 0 with the module off or none.
     */
    public static double share(final WorldState state, final Settlement s, final Spec spec)
    {
        if (!settings.enabled() || state == null || state.overhaul == null || s == null || s.nation == null)
        {
            return 0;
        }
        double best = 0;
        final OrderRecord rec = state.overhaul.orders.get(s.id);
        if (rec != null && rec.province != null)
        {
            final GovernorRecord g = state.overhaul.governors.get(PROVINCE + rec.province);
            if (g != null && s.nation.equals(g.faction) && spec.id().equals(g.spec))
            {
                best = 1;
            }
        }
        final GovernorRecord g = state.overhaul.governors.get(SETTLEMENT + s.id);
        if (g != null && s.nation.equals(g.faction) && spec.id().equals(g.spec))
        {
            best = Math.max(best, HALF);
        }
        return best;
    }

    /** 1 + {@code effect} x {@link #share}: the factor a specialisation gives {@code s}. */
    public static double factor(final WorldState state, final Settlement s, final Spec spec, final double effect)
    {
        return 1 + effect * share(state, s, spec);
    }

    /** The governor whose rule reaches {@code s} (its province's, else its own), or null. */
    public static GovernorRecord of(final WorldState state, final Settlement s)
    {
        if (!settings.enabled() || state == null || state.overhaul == null || s == null || s.nation == null)
        {
            return null;
        }
        final OrderRecord rec = state.overhaul.orders.get(s.id);
        if (rec != null && rec.province != null)
        {
            final GovernorRecord g = state.overhaul.governors.get(PROVINCE + rec.province);
            if (g != null && s.nation.equals(g.faction))
            {
                return g;
            }
        }
        final GovernorRecord g = state.overhaul.governors.get(SETTLEMENT + s.id);
        return g != null && s.nation.equals(g.faction) ? g : null;
    }

    /** Whether any governor of its faction governs {@code s} (Allegiance +10). */
    public static boolean governed(final WorldState state, final Settlement s)
    {
        return of(state, s) != null;
    }

    /**
     * Design 6.2: a councillor away governing leaves the seat at the vacant 0.5 (01's seat effectiveness), for a seat the
     * Town Hall ({@code townHall}, -1 unknown: nothing changes) has opened. Call after 01 writes the day's E.
     */
    public static void seatsAway(final WorldState state, final Nation n, final int townHall)
    {
        if (!settings.enabled() || state == null || state.overhaul == null || n == null || n.gov == null || townHall < 0)
        {
            return;
        }
        for (final GovernorRecord g : state.overhaul.governors.values())
        {
            if (n.id.equals(g.faction) && Council.MINISTRIES.contains(g.seat) && Council.open(g.seat, townHall))
            {
                n.gov.effectiveness.put(g.seat, Council.VACANT);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * Whether {@code s}'s region lies by water (decrees' {@code _water} scope, design 7.2): an island region, or one with
     * any wet parcel (its fish sum above 0: a lake, a river or the sea, region generation 1.1).
     */
    public static boolean water(final RegionStore store, final Settlement s)
    {
        final com.aexm.colonynations.overhaul.region.RegionRecord r = store == null ? null : store.regionAt(s.x >> 4, s.z >> 4);
        if (r == null)
        {
            return false;
        }
        final int fish = java.util.Arrays.asList(com.aexm.colonynations.overhaul.region.CellResult.RESOURCES).indexOf("fish");
        return r.island || fish >= 0 && r.sums[fish] > 0;
    }

    /**
     * Writes each counted settlement's province key and whether it is a capital there ({@code OrderRecord.province},
     * {@code provinceSeat}, {@code water}) from the region stores; with none (regions off, pure tests) every key is null.
     */
    public static void keys(final WorldState state, final RegionRules.Stores stores)
    {
        for (final Settlement s : state.settlements.values())
        {
            if (!OrderDay.counts(state, s))
            {
                continue;
            }
            final OrderRecord rec = state.overhaul.orders.computeIfAbsent(s.id, k -> new OrderRecord());
            final RegionStore store = stores == null || s.dimension == null ? null : stores.store(s.dimension);
            final String key = PublicOrder.provinceKey(s, store);
            rec.province = key.startsWith("s|") ? null : key;
            final SiteTiers.Tier t = rec.province == null ? null : SiteTiers.of(state, s, store);
            rec.provinceSeat = t == SiteTiers.Tier.FACTION_CAPITAL || t == SiteTiers.Tier.PROVINCE_CAPITAL;
            rec.water = water(store, s);
        }
    }

    /**
     * One overhaul day (design 6.2): each governor whose faction is gone, whose target its faction no longer holds (for a
     * province: no capital of either kind there) or whose seat is empty ends; the others take the holder's name and are
     * paid; then AI factions on their council day appoint. {@code holders} null: an AI faction's council, and a player's
     * governor keeps its seat. {@code day} is Colony Nations' day (the treasury's), {@code overhaulDay} the overhaul day.
     */
    public static List<News> day(final WorldState state, final Content content, final Holders holders, final long day, final long overhaulDay)
    {
        final Settings set = settings;
        if (!set.enabled())
        {
            return List.of();
        }
        final List<News> news = new ArrayList<>();
        for (final String key : new java.util.TreeSet<>(state.overhaul.governors.keySet()))
        {
            final GovernorRecord g = state.overhaul.governors.get(key);
            final Nation n = state.nation(g.faction);
            End end = null;
            if (n == null || n.ended() || n.gov == null)
            {
                end = End.GONE;
            }
            else if (check(state, n, key) != Verdict.OK)
            {
                end = End.LOST;
            }
            else
            {
                final String h = holders != null ? holders.holder(n, g) : n.isAi() ? aiHolder(n, g.seat) : g.name;
                if (h == null)
                {
                    end = End.VACANT;
                }
                else
                {
                    g.name = h;
                }
            }
            if (end != null)
            {
                state.overhaul.governors.remove(key);
                news.add(new News(g, end));
                continue;
            }
            if (g.paid != overhaulDay)
            {
                g.paid = overhaulDay;
                if (EconomySettings.get().enabled() && set.cost() > 0)
                {
                    Treasury.upkeep(state, n, set.cost(), day, Category.UPKEEP);
                }
            }
        }
        if (set.aiAppoints() && set.aiMax() > 0)
        {
            for (final String id : new java.util.TreeSet<>(state.nations.keySet()))
            {
                final Nation n = state.nation(id);
                if (n != null && n.isAi() && !n.ended() && Ministries.councilDay(n, overhaulDay))
                {
                    final GovernorRecord g = aiAppoint(state, content, n, overhaulDay);
                    if (g != null)
                    {
                        news.add(new News(g, null));
                    }
                }
            }
        }
        return news;
    }

    /**
     * Appoints the holder {@code holder} of {@code seat} in faction {@code n} to {@code target} ({@code province:<key>} or
     * {@code settlement:<id>}) with specialisation {@code spec}. Any of the six may be chosen; the two the office's
     * documented powers support are only a label (design 6.1).
     */
    public static Verdict appoint(final WorldState state, final Nation n, final String target, final String seat, final String holder,
                                  final String spec, final long overhaulDay)
    {
        if (!settings.enabled())
        {
            return Verdict.OFF;
        }
        if (n == null || n.ended() || n.gov == null)
        {
            return Verdict.NO_GOVERNMENT;
        }
        if (Spec.byId(spec) == null)
        {
            return Verdict.BAD_SPEC;
        }
        if (seat == null || !Council.MINISTRIES.contains(seat))
        {
            return Verdict.BAD_SEAT;
        }
        if (holder == null || holder.isEmpty())
        {
            return Verdict.SEAT_EMPTY;
        }
        if (busy(state, n.id, seat))
        {
            return Verdict.SEAT_BUSY;
        }
        if (target == null || state.overhaul.governors.containsKey(target))
        {
            return target == null ? Verdict.NOT_HELD : Verdict.TAKEN;
        }
        final Verdict v = check(state, n, target);
        if (v != Verdict.OK)
        {
            return v;
        }
        final GovernorRecord g = new GovernorRecord();
        g.faction = n.id;
        g.target = target;
        g.seat = seat;
        g.name = holder;
        g.spec = spec;
        g.since = overhaulDay;
        state.overhaul.governors.put(target, g);
        return Verdict.OK;
    }

    /** Removes the governor of {@code target} if faction {@code n} appointed it; returns it, or null. */
    public static GovernorRecord dismiss(final WorldState state, final Nation n, final String target)
    {
        final GovernorRecord g = target == null ? null : state.overhaul.governors.get(target);
        if (g == null || n == null || !n.id.equals(g.faction))
        {
            return null;
        }
        state.overhaul.governors.remove(target);
        return g;
    }

    /** Whether faction {@code n} may hold a governor at {@code target}: OK, NOT_HELD or NO_SEAT (a province with no capital held). */
    public static Verdict check(final WorldState state, final Nation n, final String target)
    {
        if (target.startsWith(SETTLEMENT))
        {
            final Settlement s = state.settlement(target.substring(SETTLEMENT.length()));
            return s != null && OrderDay.counts(state, s) && n.id.equals(s.nation) ? Verdict.OK : Verdict.NOT_HELD;
        }
        if (!target.startsWith(PROVINCE))
        {
            return Verdict.NOT_HELD;
        }
        final String key = target.substring(PROVINCE.length());
        boolean held = false;
        for (final Settlement s : state.settlements.values())
        {
            final OrderRecord rec = state.overhaul.orders.get(s.id);
            if (rec == null || !key.equals(rec.province) || !n.id.equals(s.nation) || !OrderDay.counts(state, s))
            {
                continue;
            }
            if (rec.provinceSeat)
            {
                return Verdict.OK;
            }
            held = true;
        }
        return held ? Verdict.NO_SEAT : Verdict.NOT_HELD;
    }

    /** Whether the holder of {@code seat} in faction {@code faction} already governs somewhere. */
    public static boolean busy(final WorldState state, final String faction, final String seat)
    {
        for (final GovernorRecord g : state.overhaul.governors.values())
        {
            if (faction.equals(g.faction) && seat.equals(g.seat))
            {
                return true;
            }
        }
        return false;
    }

    /** Governors of faction {@code faction}, by target key. */
    public static Map<String, GovernorRecord> of(final WorldState state, final String faction)
    {
        final Map<String, GovernorRecord> out = new TreeMap<>();
        state.overhaul.governors.forEach((k, g) -> {
            if (faction.equals(g.faction))
            {
                out.put(k, g);
            }
        });
        return out;
    }

    /**
     * An AI faction's appointment on its council day (design 6.2): below {@code aiMax} governors, the most skilled
     * councillor not on the council's focus and not governing already goes to the held province (with a capital of
     * either kind there) without a governor and with the lowest Public Order (then the most people, then the key), with
     * Order when its PO is below 0 and the office supports Order, else the office's first documented specialisation.
     * Returns the new governor or null.
     */
    public static GovernorRecord aiAppoint(final WorldState state, final Content content, final Nation n, final long overhaulDay)
    {
        if (n.gov == null || n.government == null || n.minor || of(state, n.id).size() >= settings.aiMax())
        {
            return null;
        }
        String seat = null;
        double best = -1;
        for (final String m : Council.MINISTRIES)
        {
            final String name = n.gov.council.get(m);
            if (name == null || m.equals(n.gov.focus) || busy(state, n.id, m))
            {
                continue;
            }
            final double sk = skill(content, n, m, name);
            if (sk > best + 1e-9)
            {
                best = sk;
                seat = m;
            }
        }
        if (seat == null)
        {
            return null;
        }
        // province key -> {PO, people, holds a capital there}
        final Map<String, double[]> provinces = new TreeMap<>();
        for (final Settlement s : state.settlements.values())
        {
            final OrderRecord rec = state.overhaul.orders.get(s.id);
            if (rec == null || rec.province == null || !n.id.equals(s.nation) || !OrderDay.counts(state, s))
            {
                continue;
            }
            final double[] p = provinces.computeIfAbsent(rec.province, k -> new double[] {0, 0, 0});
            p[0] = rec.po;
            p[1] += Math.max(0, s.population);
            if (rec.provinceSeat)
            {
                p[2] = 1;
            }
        }
        String target = null;
        double[] chosen = null;
        for (final Map.Entry<String, double[]> e : provinces.entrySet())
        {
            final double[] p = e.getValue();
            if (p[2] == 0 || state.overhaul.governors.containsKey(PROVINCE + e.getKey()))
            {
                continue;
            }
            if (chosen == null || p[0] < chosen[0] - 1e-9 || Math.abs(p[0] - chosen[0]) <= 1e-9 && p[1] > chosen[1])
            {
                chosen = p;
                target = PROVINCE + e.getKey();
            }
        }
        if (target == null)
        {
            return null;
        }
        final GovernorOfficeDef office = content == null ? null : content.governorOffices.get(n.government);
        final List<String> docs = office == null || office.specialisations.isEmpty() ? List.of(Spec.ORDER.id()) : office.specialisations;
        final String spec = chosen[0] < 0 && docs.contains(Spec.ORDER.id()) ? Spec.ORDER.id() : docs.get(0);
        return appoint(state, n, target, seat, n.gov.council.get(seat), spec, overhaulDay) == Verdict.OK
            ? state.overhaul.governors.get(target) : null;
    }

    /** An AI councillor's skill for ranking: 01's E from the two rolled skills (sortition: drawn from 5..95). */
    public static double skill(final Content content, final Nation n, final String ministry, final String name)
    {
        final int[] s = content != null && Institutions.has(content, n, Institutions.SORTITION)
            ? Ministries.aiSkills(n.gov.seed, ministry, name, Institutions.MIN_SKILL_BY_LOT, Institutions.MAX_SKILL_BY_LOT)
            : Ministries.aiSkills(n.gov.seed, ministry, name);
        return Council.effectiveness(s[0], s[1]);
    }
}
