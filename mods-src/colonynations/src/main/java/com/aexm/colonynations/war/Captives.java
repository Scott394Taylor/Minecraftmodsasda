package com.aexm.colonynations.war;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.GovEvents;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.GovernmentDay;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Government Phase 7 part 1: war captives (spec 01 section 1.5 "Captive labor" and section 3.4 "Captives";
 * docs/government/design.md section 23). Pure: no Minecraft classes, unit-tested in {@code CaptivesTest}.
 * <ul>
 *   <li><b>Taking</b> (23.1): the winner of a battle, siege or raid takes part of the loser's casualties captive:
 *       {@code captives = min(lost, round(lost x 0.5 x (1 + lead / 100)))}, lead = the winner's war score, 0 to 100.
 *       Only towns Colony Nations simulates lose people, so a player's colony or a loaded town never loses a citizen.</li>
 *   <li><b>Holding</b> (23.2): an abstract count per holder, home and war ({@link CaptiveGroup}). The holder's Stability
 *       target falls by 40 x ratio (ratio = captives / its free population, capped at 0.375, so at most -15); each captive
 *       may flee home each day (0.003 + 0.02 x ratio); above ratio 0.25 they may revolt; the home faction and its allies
 *       think less of the holder while it holds them.</li>
 *   <li><b>Labour</b> (23.3): only where the government's model documents it ({@code captiveLabor} in the data: Jarldom
 *       farms, Polis state mines, Pharaonic Throne crown estates), and only in simulated towns: the capital's output of
 *       that resource rises by 0.5 x captives / capital population (they work at half a free citizen's rate).</li>
 *   <li><b>Exits</b> (23.4): ransom in emeralds through diplomacy, exchange at peace, manumission (Jarldom only),
 *       and release, which is always possible.</li>
 * </ul>
 * Rule 1 limits: captives are never items or trade listings, they are never shown, and an abstract count has no
 * children (a labeled departure: child citizens are never captive). Every number here is game balance.
 */
public final class Captives
{
    public static final double CAPTURE_SHARE = 0.5;
    /** Emeralds per captive. tools/textgen/gov_events.py writes the same number into the ransom effect's text. */
    public static final int RANSOM_PRICE = 12;
    public static final double LABOUR_EFFICIENCY = 0.5;
    public static final double STABILITY_WEIGHT = 40;
    public static final double RATIO_CAP = 0.375;
    public static final double FLIGHT_BASE = 0.003;
    public static final double FLIGHT_PER_RATIO = 0.02;
    public static final double REVOLT_RATIO = 0.25;
    public static final double REVOLT_SLOPE = 0.08;
    public static final double REVOLT_MAX = 0.05;
    public static final double REVOLT_STABILITY = -8;
    public static final double REVOLT_FLEE = 0.5;
    public static final double REVOLT_OUTPUT = -0.1;
    public static final int REVOLT_DAYS = 30;
    public static final double OPINION_BASE = -5;
    public static final double OPINION_PER_CAPTIVE = -2;
    public static final double OPINION_CAP = -25;
    public static final double ALLY_OPINION = -5;
    public static final double TAKE_TRUST = -2;
    public static final double KEEP_RATIO = 0.2;
    public static final int MANUMIT_DAYS = 120;
    public static final double MONUMENT_LEGITIMACY = 1;
    public static final String MONUMENT_POLICY = "monument_records";
    public static final String OPINION_REASON = "colonynations.modifier.captives";
    public static final String ALLY_REASON = "colonynations.modifier.captives_ally";
    public static final String RANSOM = "ransom";
    public static final String EXCHANGE = "exchange";
    public static final String MANUMISSION = "manumission";
    public static final String REVOLT_SOURCE = "captive_revolt";
    private static final long FLIGHT_SALT = 0xCA971EL;

    /** Server config {@code government.captives.enabled}, set each tick by the server (tests keep the default). */
    public static volatile boolean active = true;
    /** Server config {@code government.captives.enableCaptiveLabor} (spec 01 section 1.5: default on). */
    public static volatile boolean labourActive = true;

    public enum Kind
    {
        TAKEN,
        FLED,
        REVOLT,
        RANSOMED,
        EXCHANGED,
        RELEASED,
        FREED
    }

    /** Something that happened to captives: {@code holder} held them, {@code home} is their faction; emeralds paid for a ransom. */
    public record News(Kind kind, String holder, String home, int count, int emeralds)
    {
    }

    private Captives()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    /** {@code holder}'s groups, oldest first. */
    public static List<CaptiveGroup> heldBy(final WorldState state, final String holder)
    {
        final List<CaptiveGroup> out = new ArrayList<>();
        for (final CaptiveGroup g : state.captives)
        {
            if (g.count > 0 && g.holder.equals(holder))
            {
                out.add(g);
            }
        }
        return out;
    }

    public static int held(final WorldState state, final String holder)
    {
        int n = 0;
        for (final CaptiveGroup g : state.captives)
        {
            if (g.count > 0 && g.holder.equals(holder))
            {
                n += g.count;
            }
        }
        return n;
    }

    public static int held(final WorldState state, final String holder, final String home)
    {
        int n = 0;
        for (final CaptiveGroup g : state.captives)
        {
            if (g.count > 0 && g.holder.equals(holder) && g.home.equals(home))
            {
                n += g.count;
            }
        }
        return n;
    }

    /** People of {@code home} that other factions hold. */
    public static int heldFrom(final WorldState state, final String home)
    {
        int n = 0;
        for (final CaptiveGroup g : state.captives)
        {
            if (g.count > 0 && g.home.equals(home))
            {
                n += g.count;
            }
        }
        return n;
    }

    /** Home factions of {@code holder}'s captives, most captives first. */
    public static List<String> homes(final WorldState state, final String holder)
    {
        final Map<String, Integer> by = new LinkedHashMap<>();
        for (final CaptiveGroup g : heldBy(state, holder))
        {
            by.merge(g.home, g.count, Integer::sum);
        }
        final List<String> out = new ArrayList<>(by.keySet());
        out.sort(Comparator.comparing((String h) -> -by.get(h)).thenComparing(h -> h));
        return out;
    }

    /** The faction's free people: the population of its standing settlements (at least 1). */
    public static int free(final WorldState state, final Nation n)
    {
        int pop = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            pop += Math.max(0, s.population);
        }
        return Math.max(1, pop);
    }

    public static double ratio(final WorldState state, final Nation n)
    {
        return MathUtil.round2((double) held(state, n.id) / free(state, n));
    }

    public static GovernmentDef def(final Content content, final Nation n)
    {
        return n == null || n.government == null ? null : content.governments.get(n.government);
    }

    /** How the faction's captives may leave besides release (from its government's data). */
    public static List<String> exits(final Content content, final Nation n)
    {
        final GovernmentDef g = def(content, n);
        return g == null ? List.of() : g.exits();
    }

    /** Whether the faction puts captives to work: its model documents it and {@code enableCaptiveLabor} is on. */
    public static boolean labours(final Content content, final Nation n)
    {
        final GovernmentDef g = def(content, n);
        return labourActive && g != null && g.captiveLabor != null;
    }

    /** The resource the faction's captives produce: FOOD for farm work, ORE for mines; null when they do not work. */
    public static Resource work(final Content content, final Nation n)
    {
        if (!labours(content, n))
        {
            return null;
        }
        return switch (def(content, n).captiveLabor.work == null ? "" : def(content, n).captiveLabor.work)
        {
            case "farm" -> Resource.FOOD;
            case "mine" -> Resource.ORE;
            default -> null;
        };
    }

    /** Shift of the Stability target: -40 x min(ratio, 0.375). */
    public static double stability(final GovState st)
    {
        return st == null ? 0 : MathUtil.round2(-STABILITY_WEIGHT * Math.min(RATIO_CAP, Math.max(0, st.captiveRatio)));
    }

    /**
     * Design 23.3: the fraction added to the capital's output of {@link #work}: 0.5 x min(1, captives / capital population).
     * Zero for any other settlement, for governments without captive labour and with labour switched off.
     */
    public static double labourShare(final WorldState state, final Content content, final Nation n, final Settlement s)
    {
        if (n == null || s == null || !s.id.equals(n.capital) || work(content, n) == null)
        {
            return 0;
        }
        final int held = held(state, n.id);
        return held <= 0 ? 0 : LABOUR_EFFICIENCY * Math.min(1.0, (double) held / Math.max(1, s.population));
    }

    /** Emeralds the faction can pay now: its treasury's currency plus its capital's purse ({@link Treasury#funds}). */
    public static double funds(final WorldState state, final Nation n, final long day)
    {
        return com.aexm.colonynations.government.Treasury.funds(state, n, day);
    }

    /** Whether some captives {@code holder} holds belong to an AI faction that can pay a ransom for one of them. */
    public static boolean ransomable(final WorldState state, final Content content, final Nation holder, final long day)
    {
        if (!exits(content, holder).contains(RANSOM))
        {
            return false;
        }
        for (final String h : homes(state, holder.id))
        {
            final Nation home = state.nation(h);
            if (home != null && !home.ended() && home.isAi() && funds(state, home, day) >= RANSOM_PRICE)
            {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ taking

    /**
     * Design 23.1: {@code holder} won an engagement in which {@code home} lost {@code lost} people; part of them are
     * taken captive (formula above). Returns how many. Trust between the two falls by 2; a Holy Lordship with Monument
     * Records gains 1 Legitimacy (captures recorded on monuments, Holy Lordship S5).
     */
    public static int take(final WorldState state, final Content content, final War w, final Nation holder, final Nation home, final int lost,
                           final long day)
    {
        if (!active || lost <= 0 || holder == null || home == null || holder.id.equals(home.id))
        {
            return 0;
        }
        final double lead = MathUtil.clamp(w == null ? 0 : w.scoreFor(holder.id), 0, 100);
        final int n = (int) Math.min(lost, Math.round(lost * CAPTURE_SHARE * (1 + lead / 100.0)));
        if (n <= 0)
        {
            return 0;
        }
        // Phase 7 part 2 (design 24.4): a Sultanate's fifth goes to the Janissary corps instead of being held.
        final int fifth = com.aexm.colonynations.government.Sultanate.fifth(content, holder, n);
        add(state, holder.id, home.id, w == null ? null : w.id, n - fifth, day);
        Relations.agreementBroken(state.relationOrCreate(holder.id, home.id), TAKE_TRUST);
        if (holder.gov != null && holder.gov.policies.contains(MONUMENT_POLICY))
        {
            GovStats.shock(holder.gov, "legitimacy", MONUMENT_LEGITIMACY);
        }
        if (w != null)
        {
            if (holder.id.equals(w.attacker))
            {
                w.captivesAttacker += n;
            }
            else
            {
                w.captivesDefender += n;
            }
            Wars.log(w, day, "captives", home.id + "|" + n, 0);
            if (fifth > 0)
            {
                Wars.log(w, day, "fifth", String.valueOf(fifth), 0);
            }
        }
        return n;
    }

    /** Adds captives to the group of this holder, home and war (a new group when there is none). */
    public static void add(final WorldState state, final String holder, final String home, final String war, final int count, final long day)
    {
        if (count <= 0)
        {
            return;
        }
        for (final CaptiveGroup g : state.captives)
        {
            if (g.holder.equals(holder) && g.home.equals(home) && java.util.Objects.equals(g.war, war))
            {
                g.count += count;
                return;
            }
        }
        state.captives.add(new CaptiveGroup(holder, home, war, count, day));
    }

    /** Takes up to {@code count} of {@code home}'s people from {@code holder}'s groups, oldest first; returns how many. */
    static int remove(final WorldState state, final String holder, final String home, final int count)
    {
        int left = count;
        for (final CaptiveGroup g : state.captives)
        {
            if (left <= 0)
            {
                break;
            }
            if (g.count > 0 && g.holder.equals(holder) && g.home.equals(home))
            {
                final int n = Math.min(left, g.count);
                g.count -= n;
                left -= n;
            }
        }
        state.captives.removeIf(g -> g.count <= 0);
        return count - left;
    }

    /** Captives go back to their faction: its largest simulated town grows by {@code count} (none: they are home, uncounted). */
    static void returnHome(final WorldState state, final String home, final int count)
    {
        final Nation n = state.nation(home);
        final Settlement s = n == null || count <= 0 ? null : Wars.largest(state, n);
        if (s != null)
        {
            s.population += count;
        }
    }

    // ------------------------------------------------------------------------------------------------ exits

    /**
     * Design 23.4: {@code home} ransoms up to {@code want} of its people from {@code holder} at {@link #RANSOM_PRICE}
     * emeralds each, as far as its treasury and capital purse go. Only an AI faction pays (a player's people are never
     * captive). The holder's government must allow ransom. An AI holder's emeralds go to its treasury; a player's are
     * owed to it ({@code GovState.ransomDue}) and delivered to its capital by the server. Null when nothing happened.
     */
    public static News ransom(final WorldState state, final Content content, final Nation holder, final String homeId, final int want,
                              final long day)
    {
        final Nation home = state.nation(homeId);
        if (holder == null || home == null || home.ended() || !home.isAi() || !exits(content, holder).contains(RANSOM))
        {
            return null;
        }
        final int count = Math.min(want, held(state, holder.id, homeId));
        final int n = (int) Math.min(count, Math.floor(funds(state, home, day) / RANSOM_PRICE));
        if (n <= 0)
        {
            return null;
        }
        final int price = n * RANSOM_PRICE;
        // Emerald Economy: the ransom moves to an AI holder as a logged transfer; a player's is owed and paid as items.
        if (holder.isAi())
        {
            com.aexm.colonynations.government.Treasury.pay(state, home,
                com.aexm.colonynations.economy.treasury.Account.faction(holder.id), price, day,
                com.aexm.colonynations.economy.treasury.Category.RANSOM);
        }
        else
        {
            com.aexm.colonynations.government.Treasury.spend(state, home, price, day, com.aexm.colonynations.economy.treasury.Category.RANSOM);
            if (holder.gov != null)
            {
                holder.gov.ransomDue = MathUtil.round2(holder.gov.ransomDue + price);
            }
        }
        remove(state, holder.id, homeId, n);
        returnHome(state, homeId, n);
        Relations.agreementKept(state.relationOrCreate(holder.id, homeId));
        Factions.record(holder, day, FactionEvent.CAPTIVES, home.name, "ransomed:" + n);
        Factions.record(home, day, FactionEvent.CAPTIVES, holder.name, "ransomed:" + n);
        return new News(Kind.RANSOMED, holder.id, homeId, n, price);
    }

    /** The holder's largest group whose faction can pay is ransomed (ransom effect of the ransom offer event). */
    public static News ransomLargest(final WorldState state, final Content content, final Nation holder, final long day)
    {
        for (final String h : homes(state, holder.id))
        {
            final News r = ransom(state, content, holder, h, held(state, holder.id, h), day);
            if (r != null)
            {
                return r;
            }
        }
        return null;
    }

    /** {@code holder} lets {@code home}'s people go (always possible). */
    public static News release(final WorldState state, final Nation holder, final String homeId, final long day)
    {
        final int n = remove(state, holder.id, homeId, held(state, holder.id, homeId));
        if (n <= 0)
        {
            return null;
        }
        returnHome(state, homeId, n);
        final Nation home = state.nation(homeId);
        Factions.record(holder, day, FactionEvent.CAPTIVES, home == null ? "-" : home.name, "released:" + n);
        if (home != null)
        {
            Factions.record(home, day, FactionEvent.CAPTIVES, holder.name, "released:" + n);
        }
        return new News(Kind.RELEASED, holder.id, homeId, n, 0);
    }

    /**
     * {@code holder} frees {@code home}'s people: manumission where the government documents it (Jarldom S7: freed thralls
     * stayed bound to their former owners, so they join the holder's largest simulated town), else release.
     */
    public static News free(final WorldState state, final Content content, final Nation holder, final String homeId, final long day)
    {
        if (!exits(content, holder).contains(MANUMISSION))
        {
            return release(state, holder, homeId, day);
        }
        final int n = remove(state, holder.id, homeId, held(state, holder.id, homeId));
        if (n <= 0)
        {
            return null;
        }
        // Phase 7 part 3 (design 25.4): those living as citizens stay where they are, now free; the rest join a town.
        final int stay = CaptiveCitizens.freeInPlace(state, holder.id, homeId, n);
        joinHolder(state, holder, n - stay);
        final Nation home = state.nation(homeId);
        Factions.record(holder, day, FactionEvent.CAPTIVES, home == null ? "-" : home.name, "freed:" + n);
        return new News(Kind.FREED, holder.id, homeId, n, 0);
    }

    /** Frees every captive the holder has (the free_captives effect). */
    public static List<News> freeAll(final WorldState state, final Content content, final Nation holder, final long day)
    {
        final List<News> out = new ArrayList<>();
        for (final String h : homes(state, holder.id))
        {
            final News x = free(state, content, holder, h, day);
            if (x != null)
            {
                out.add(x);
            }
        }
        return out;
    }

    /** The captives_flee effect: {@code share} of each group flees home (at least one of a group that has any). */
    public static int flee(final WorldState state, final Nation holder, final double share, final long day)
    {
        int fled = 0;
        for (final String h : homes(state, holder.id))
        {
            final int have = held(state, holder.id, h);
            final int n = remove(state, holder.id, h, Math.min(have, Math.max(1, (int) Math.round(have * share))));
            returnHome(state, h, n);
            fled += n;
        }
        return fled;
    }

    /** Freed captives stay with the holder: its largest simulated town grows (a player's colony gets no new citizen). */
    private static void joinHolder(final WorldState state, final Nation holder, final int count)
    {
        final Settlement s = count <= 0 ? null : Wars.largest(state, holder);
        if (s != null)
        {
            s.population += count;
        }
    }

    // ------------------------------------------------------------------------------------------------ peace

    /**
     * Design 23.5, every peace between {@code w}'s sides: captives are exchanged one for one (prisoner exchange); after a
     * white peace the rest go home; otherwise the loser hands back what it holds, and the winner's government decides
     * about the rest: ransom (the loser pays as far as it can), keep for documented labour, or release.
     */
    public static List<News> atPeace(final WorldState state, final Content content, final War w, final Nation winner, final long day)
    {
        final List<News> out = new ArrayList<>();
        final Nation a = state.nation(w.attacker);
        final Nation d = state.nation(w.defender);
        if (a == null || d == null)
        {
            return out;
        }
        final int ex = Math.min(held(state, a.id, d.id), held(state, d.id, a.id));
        if (ex > 0)
        {
            remove(state, a.id, d.id, ex);
            returnHome(state, d.id, ex);
            remove(state, d.id, a.id, ex);
            returnHome(state, a.id, ex);
            Factions.record(a, day, FactionEvent.CAPTIVES, d.name, "exchanged:" + ex);
            Factions.record(d, day, FactionEvent.CAPTIVES, a.name, "exchanged:" + ex);
            out.add(new News(Kind.EXCHANGED, a.id, d.id, ex, 0));
            out.add(new News(Kind.EXCHANGED, d.id, a.id, ex, 0));
            Wars.log(w, day, "exchange", String.valueOf(ex), 0);
        }
        if (winner == null)
        {
            addIf(out, release(state, a, d.id, day));
            addIf(out, release(state, d, a.id, day));
            return out;
        }
        final Nation loser = winner == a ? d : a;
        addIf(out, release(state, loser, winner.id, day));
        if (held(state, winner.id, loser.id) > 0)
        {
            final News r = ransom(state, content, winner, loser.id, held(state, winner.id, loser.id), day);
            if (r != null)
            {
                out.add(r);
                Wars.log(w, day, "ransom", r.count() + "|" + r.emeralds(), 0);
            }
            if (!labours(content, winner) && !exits(content, winner).contains(RANSOM))
            {
                addIf(out, release(state, winner, loser.id, day));
            }
        }
        return out;
    }

    private static void addIf(final List<News> out, final News n)
    {
        if (n != null)
        {
            out.add(n);
        }
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * Design 23.2 and 23.4, once a day before the government day: captives of ended factions go; every faction's ratio is
     * stored for its Stability target; captives flee and may revolt; an AI holder decides on review days; the home
     * faction and its allies think less of a holder. With captives switched off, everyone held goes home.
     */
    public static List<News> day(final WorldState state, final Content content, final long day)
    {
        final List<News> out = new ArrayList<>();
        state.captives.removeIf(g -> g == null || g.holder == null || g.home == null || g.count <= 0);
        for (final CaptiveGroup g : List.copyOf(state.captives))
        {
            final Nation holder = state.nation(g.holder);
            final Nation home = state.nation(g.home);
            if (!active || holder == null || holder.ended())
            {
                state.captives.remove(g);
                returnHome(state, g.home, g.count);
                out.add(new News(Kind.RELEASED, g.holder, g.home, g.count, 0));
            }
            else if (home == null || home.ended())
            {
                state.captives.remove(g);
                if (exits(content, holder).contains(MANUMISSION))
                {
                    joinHolder(state, holder, g.count);
                    out.add(new News(Kind.FREED, g.holder, g.home, g.count, 0));
                }
                else
                {
                    out.add(new News(Kind.RELEASED, g.holder, g.home, g.count, 0));
                }
            }
        }
        updateRatios(state);
        final Set<String> holders = new LinkedHashSet<>();
        state.captives.forEach(g -> holders.add(g.holder));
        for (final String id : holders)
        {
            final Nation holder = state.nation(id);
            if (holder == null || holder.gov == null)
            {
                continue;
            }
            final SplittableRandom rng = GovernmentDay.rng(holder, day, FLIGHT_SALT);
            final double ratio = holder.gov.captiveRatio;
            final double p = FLIGHT_BASE + FLIGHT_PER_RATIO * ratio;
            for (final String h : homes(state, id))
            {
                final int have = held(state, id, h);
                int fled = 0;
                for (int i = 0; i < have; i++)
                {
                    if (rng.nextDouble() < p)
                    {
                        fled++;
                    }
                }
                if (fled > 0)
                {
                    remove(state, id, h, fled);
                    returnHome(state, h, fled);
                    out.add(new News(Kind.FLED, id, h, fled, 0));
                }
            }
            if (ratio > REVOLT_RATIO && rng.nextDouble() < Math.min(REVOLT_MAX, REVOLT_SLOPE * (ratio - REVOLT_RATIO)))
            {
                out.add(revolt(state, holder, day));
            }
            if (holder.isAi() && GovernmentDay.reviewDay(holder, day))
            {
                out.addAll(aiDecides(state, content, holder, day));
            }
        }
        opinions(state, content, day);
        updateRatios(state);
        return out;
    }

    /** Above ratio 0.25: Stability -8, town output -10% for 30 days, half of each group flees home. */
    static News revolt(final WorldState state, final Nation holder, final long day)
    {
        GovStats.shock(holder.gov, "stability", REVOLT_STABILITY);
        holder.gov.mods.add(new GovEvents.Mod("production", REVOLT_OUTPUT, day + REVOLT_DAYS, REVOLT_SOURCE));
        int fled = 0;
        for (final String h : homes(state, holder.id))
        {
            final int n = remove(state, holder.id, h, (int) Math.ceil(held(state, holder.id, h) * REVOLT_FLEE));
            returnHome(state, h, n);
            fled += n;
        }
        Factions.record(holder, day, FactionEvent.CAPTIVES, "-", "revolt:" + fled);
        return new News(Kind.REVOLT, holder.id, null, fled, 0);
    }

    /**
     * An AI holder's review day (design 23.4): manumission after 120 days where documented; a government with captive
     * labour keeps up to 0.2 x its free population; the rest is offered for ransom where its government ransoms, and
     * what is still left goes free unless the holder is at war with their faction (then it waits for the exchange at peace).
     */
    static List<News> aiDecides(final WorldState state, final Content content, final Nation holder, final long day)
    {
        final List<News> out = new ArrayList<>();
        final List<String> exits = exits(content, holder);
        if (exits.contains(MANUMISSION))
        {
            for (final CaptiveGroup g : List.copyOf(heldBy(state, holder.id)))
            {
                if (day - g.since >= MANUMIT_DAYS)
                {
                    state.captives.remove(g);
                    joinHolder(state, holder, g.count);
                    final Nation home = state.nation(g.home);
                    Factions.record(holder, day, FactionEvent.CAPTIVES, home == null ? "-" : home.name, "freed:" + g.count);
                    out.add(new News(Kind.FREED, holder.id, g.home, g.count, 0));
                }
            }
        }
        final int keep = labours(content, holder) ? (int) Math.floor(KEEP_RATIO * free(state, holder)) : 0;
        int excess = held(state, holder.id) - keep;
        if (excess <= 0)
        {
            return out;
        }
        if (exits.contains(RANSOM))
        {
            for (final String h : homes(state, holder.id))
            {
                if (excess <= 0)
                {
                    break;
                }
                final News r = ransom(state, content, holder, h, Math.min(excess, held(state, holder.id, h)), day);
                if (r != null)
                {
                    excess -= r.count();
                    out.add(r);
                }
            }
        }
        for (final String h : homes(state, holder.id))
        {
            if (excess <= 0)
            {
                break;
            }
            if (Wars.atWar(state, holder.id, h))
            {
                continue;
            }
            final int n = Math.min(excess, held(state, holder.id, h));
            remove(state, holder.id, h, n);
            returnHome(state, h, n);
            excess -= n;
            final Nation home = state.nation(h);
            Factions.record(holder, day, FactionEvent.CAPTIVES, home == null ? "-" : home.name, "released:" + n);
            out.add(new News(Kind.RELEASED, holder.id, h, n, 0));
        }
        return out;
    }

    /** While held: the home faction's opinion of the holder -5 - 2 per captive (at most -25), its allies' -5. */
    static void opinions(final WorldState state, final Content content, final long day)
    {
        final Map<String, Integer> pairs = new LinkedHashMap<>();
        for (final CaptiveGroup g : state.captives)
        {
            pairs.merge(g.holder + "\n" + g.home, g.count, Integer::sum);
        }
        for (final Map.Entry<String, Integer> e : pairs.entrySet())
        {
            final String[] k = e.getKey().split("\n", 2);
            final Nation holder = state.nation(k[0]);
            final Nation home = state.nation(k[1]);
            if (holder == null || home == null)
            {
                continue;
            }
            final double amount = Math.max(OPINION_CAP, OPINION_BASE + OPINION_PER_CAPTIVE * e.getValue());
            Relations.addModifier(state.relationOrCreate(holder.id, home.id),
                new OpinionModifier(OPINION_REASON, amount, day, day + 2, OpinionModifier.Mode.FIXED));
            for (final String ally : Wars.allies(state, content, home, holder, true, day))
            {
                final Relation r = state.relationOrCreate(ally, holder.id);
                Relations.addModifier(r, new OpinionModifier(ALLY_REASON, ALLY_OPINION, day, day + 2, OpinionModifier.Mode.FIXED));
            }
        }
    }

    private static void updateRatios(final WorldState state)
    {
        for (final Nation n : state.nations.values())
        {
            if (n.gov != null)
            {
                n.gov.captiveRatio = n.ended() ? 0 : ratio(state, n);
            }
        }
    }
}
