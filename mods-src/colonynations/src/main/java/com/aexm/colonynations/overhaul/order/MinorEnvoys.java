package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.MinorFactionDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.Strength;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Spec 10 Phase 6 part 2 (docs/overhaul/design.md 9.2, 9.3 and 9.6): envoy tokens, envoys placed with minor factions,
 * the suzerain and its levy. Pure.
 * <ul>
 *   <li>Every {@link #GRANT_DAYS} overhaul days a faction with a government gains floor(Influence / 25) tokens (0..4), at
 *       most {@link #TOKEN_CAP} unplaced; Influence itself is not spent (D-V12).</li>
 *   <li>A token placed with a minor faction stays there until war between them or a denouncement either way ends it; then
 *       all that faction's envoys there come back as tokens.</li>
 *   <li>One envoy gives +{@link #OPINION} opinion between the sender and the minor faction.</li>
 *   <li>The suzerain is the faction with the most envoys there and at least {@link #SUZERAIN_MIN}; on a tie the current
 *       suzerain keeps it, else no one is.</li>
 *   <li>The suzerain may levy up to {@link #LEVY_GUARDS} of the minor faction's guards for {@link #LEVY_DAYS} days at
 *       {@link #LEVY_COST} emeralds each, once per {@link #LEVY_COOLDOWN} days; they fight in its next engagement.</li>
 * </ul>
 * Part 3 (design 9.7): one envoy also lowers the minor faction's market prices for the sender by {@link #PRICE_ONE};
 * {@link #SMALL_AT} envoys give +{@link #CULTURE} culture a day in the sender's settlement nearest the town and the
 * template's small bonus; {@link #LARGE_AT} envoys, or being suzerain, the template's large bonus; the suzerain buys the
 * template's resource at the town's own price.
 */
public final class MinorEnvoys
{
    /** {@code overhaul.minors.envoys}, {@code aiEnvoys}, {@code levies}. */
    public record Settings(boolean enabled, boolean aiPlaces, boolean levies)
    {
        public static Settings off()
        {
            return new Settings(false, false, false);
        }

        public static Settings defaults()
        {
            return new Settings(true, true, true);
        }
    }

    public static final int GRANT_DAYS = 10;
    public static final double INFLUENCE_PER_TOKEN = 25;
    public static final int MAX_GRANT = 4;
    public static final int TOKEN_CAP = 8;
    public static final double OPINION = 5;
    public static final int SUZERAIN_MIN = 3;
    public static final int LEVY_GUARDS = 4;
    public static final int LEVY_DAYS = 10;
    public static final double LEVY_COST = 8;
    public static final int LEVY_COOLDOWN = 30;
    /** One levied guard per this many people of the minor town (at most {@link #LEVY_GUARDS}). */
    public static final int PEOPLE_PER_GUARD = 3;
    /** AI placement: a minor town within this many blocks of a settlement of a strategy target counts as near it. */
    public static final double NEAR = 1500;
    /** AI placement: closeness falls with distance over this many blocks. */
    public static final double REACH = 2000;
    public static final String MODIFIER = "colonynations.overhaul.envoy.modifier";
    /** Part 3 (design 9.7): one envoy lowers the minor faction's market prices for the sender by 5 %. */
    public static final double PRICE_ONE = 0.05;
    /** Prices never fall below half through envoys. */
    public static final double PRICE_FLOOR = 0.5;
    /** Envoys for the small bonus and the culture, and for the large bonus. */
    public static final int SMALL_AT = 3;
    public static final int LARGE_AT = 6;
    /** Culture a day in the sender's settlement nearest the town at {@link #SMALL_AT} envoys. */
    public static final double CULTURE = 1;
    /** Keys of {@code GovState.envoys}. */
    public static final String STABILITY = "stability";
    public static final String LEGITIMACY = "legitimacy";
    public static final String INFLUENCE = "influence";
    public static final String STRENGTH = "warStrength";
    public static final String DEFENSE = "defense";
    public static final String EMERALDS = "emeralds";
    private static final int AI_REVIEW_DAYS = 10;

    public static volatile Settings settings = Settings.off();

    private MinorEnvoys()
    {
    }

    /** Why a send or levy was refused; {@link #key()} is its lang key. */
    public enum Verdict
    {
        OK,
        OFF,
        NOT_MINOR,
        SELF,
        ENDED,
        NO_TOKEN,
        AT_WAR,
        DENOUNCED,
        NOT_SUZERAIN,
        LEVY_RUNNING,
        COOLDOWN,
        NO_GUARDS;

        public String key()
        {
            return "colonynations.overhaul.envoy.verdict." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** What one day did. */
    public record Day(int granted, int returned, int aiPlaced, List<String> suzeraintyChanged)
    {
        public static final Day NONE = new Day(0, 0, 0, List.of());
    }

    // ------------------------------------------------------------------------------------------------ queries

    /** Unplaced tokens of a faction. */
    public static int tokens(final WorldState state, final String faction)
    {
        return Math.max(0, state.overhaul.envoyTokens.getOrDefault(faction, 0));
    }

    /** Envoys a faction has placed, all minor factions together. */
    public static int placed(final WorldState state, final String faction)
    {
        int n = 0;
        for (final MinorRecord m : state.overhaul.minors.values())
        {
            n += m.envoys.getOrDefault(faction, 0);
        }
        return n;
    }

    /** Envoys of {@code faction} with the minor faction of {@code rec}. */
    public static int envoys(final MinorRecord rec, final String faction)
    {
        return rec == null || faction == null ? 0 : Math.max(0, rec.envoys.getOrDefault(faction, 0));
    }

    /** The tokens the next grant gives {@code n}: floor(Influence / 25), 0..4; 0 without a government. */
    public static int grant(final Nation n)
    {
        if (n == null || n.ended() || n.gov == null)
        {
            return 0;
        }
        return (int) Math.max(0, Math.min(MAX_GRANT, Math.floor(n.gov.influence / INFLUENCE_PER_TOKEN)));
    }

    /** Overhaul days until the next grant (0..9). */
    public static long daysToGrant(final WorldState state, final long overhaulDay)
    {
        final long last = state.overhaul.envoyDay;
        return last < 0 ? 0 : Math.max(0, last + GRANT_DAYS - overhaulDay);
    }

    /** The standing minor faction record of nation {@code minorId}, or null. */
    public static MinorRecord minor(final WorldState state, final String minorId)
    {
        final MinorRecord rec = minorId == null ? null : state.overhaul.minors.get(minorId);
        final Nation m = rec == null ? null : state.nation(rec.nation);
        final Settlement s = rec == null ? null : state.settlement(rec.settlement);
        return m == null || m.ended() || !m.minor || s == null || s.state == SettlementState.RUIN ? null : rec;
    }

    /**
     * The suzerain the counts give: the most envoys and at least {@link #SUZERAIN_MIN}; on a tie for the most the current
     * suzerain keeps it when it is one of those tied, else no one.
     */
    public static String suzerain(final Map<String, Integer> envoys, final String current)
    {
        int top = 0;
        final List<String> best = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : envoys.entrySet())
        {
            final int v = e.getValue() == null ? 0 : e.getValue();
            if (v > top)
            {
                top = v;
                best.clear();
                best.add(e.getKey());
            }
            else if (v == top && v > 0)
            {
                best.add(e.getKey());
            }
        }
        if (top < SUZERAIN_MIN || best.isEmpty())
        {
            return null;
        }
        if (best.size() == 1)
        {
            return best.get(0);
        }
        return current != null && best.contains(current) ? current : null;
    }

    // ------------------------------------------------------------------------------------------------ sending

    /** Whether {@code sender} may place an envoy with minor faction {@code minorId} today. */
    public static Verdict check(final WorldState state, final String sender, final String minorId, final long cnDay)
    {
        if (!settings.enabled())
        {
            return Verdict.OFF;
        }
        final Nation n = state.nation(sender);
        if (n == null || n.ended())
        {
            return Verdict.ENDED;
        }
        if (sender.equals(minorId))
        {
            return Verdict.SELF;
        }
        if (minor(state, minorId) == null)
        {
            return Verdict.NOT_MINOR;
        }
        if (Wars.atWar(state, sender, minorId))
        {
            return Verdict.AT_WAR;
        }
        if (Denouncements.between(state, sender, minorId, cnDay))
        {
            return Verdict.DENOUNCED;
        }
        return tokens(state, sender) <= 0 ? Verdict.NO_TOKEN : Verdict.OK;
    }

    /** Places one envoy (a token) of {@code sender} with {@code minorId}; the suzerain and the opinion follow at once. */
    public static Verdict send(final WorldState state, final String sender, final String minorId, final long cnDay)
    {
        final Verdict v = check(state, sender, minorId, cnDay);
        if (v != Verdict.OK)
        {
            return v;
        }
        state.overhaul.envoyTokens.merge(sender, -1, Integer::sum);
        final MinorRecord rec = state.overhaul.minors.get(minorId);
        rec.envoys.merge(sender, 1, Integer::sum);
        settle(state, rec, cnDay);
        return Verdict.OK;
    }

    /** All of {@code faction}'s envoys with {@code rec} come back as tokens (up to the cap). Returns how many. */
    public static int recall(final WorldState state, final MinorRecord rec, final String faction, final long cnDay)
    {
        final Integer had = rec.envoys.remove(faction);
        if (had == null || had <= 0)
        {
            return 0;
        }
        if (state.nation(faction) != null && !state.nation(faction).ended())
        {
            state.overhaul.envoyTokens.merge(faction, had, (a, b) -> Math.min(TOKEN_CAP, a + b));
        }
        settle(state, rec, cnDay);
        return had;
    }

    /** The suzerain and the envoy opinion of one minor faction after its counts changed. */
    static void settle(final WorldState state, final MinorRecord rec, final long cnDay)
    {
        rec.envoys.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= 0);
        final String now = suzerain(rec.envoys, rec.suzerain);
        if (now == null ? rec.suzerain != null : !now.equals(rec.suzerain))
        {
            rec.suzerain = now;
            rec.suzerainSince = now == null ? -1 : cnDay;
            if (rec.levyBy != null && !rec.levyBy.equals(now))
            {
                rec.levyBy = null; // a levy serves only the suzerain that raised it
                rec.levyGuards = 0;
            }
        }
        opinion(state, rec, cnDay);
    }

    /** +{@link #OPINION} between the minor faction and each faction with an envoy there; gone with the last envoy. */
    static void opinion(final WorldState state, final MinorRecord rec, final long cnDay)
    {
        for (final Relation r : state.relations.values())
        {
            final String other = rec.nation.equals(r.a) ? r.b : rec.nation.equals(r.b) ? r.a : null;
            if (other == null)
            {
                continue;
            }
            final boolean want = envoys(rec, other) > 0;
            final boolean has = r.modifiers.stream().anyMatch(m -> MODIFIER.equals(m.reason));
            if (want && !has)
            {
                Relations.addModifier(r, new OpinionModifier(MODIFIER, OPINION, cnDay, -1, OpinionModifier.Mode.FIXED));
            }
            else if (!want && has)
            {
                r.modifiers.removeIf(m -> MODIFIER.equals(m.reason));
            }
        }
        for (final String f : rec.envoys.keySet())
        {
            if (state.relation(rec.nation, f) == null && state.nation(f) != null)
            {
                final Relation r = state.relationOrCreate(rec.nation, f);
                Relations.addModifier(r, new OpinionModifier(MODIFIER, OPINION, cnDay, -1, OpinionModifier.Mode.FIXED));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ levy

    /** Guards the minor town can lend: one per {@link #PEOPLE_PER_GUARD} people, at most {@link #LEVY_GUARDS}. */
    public static int guards(final WorldState state, final MinorRecord rec)
    {
        final Settlement s = rec == null ? null : state.settlement(rec.settlement);
        return s == null ? 0 : Math.max(0, Math.min(LEVY_GUARDS, s.population / PEOPLE_PER_GUARD));
    }

    /** Whether {@code faction} may levy the guards of {@code minorId} today. */
    public static Verdict levyCheck(final WorldState state, final String faction, final String minorId, final long cnDay)
    {
        if (!settings.enabled() || !settings.levies())
        {
            return Verdict.OFF;
        }
        final MinorRecord rec = minor(state, minorId);
        if (rec == null)
        {
            return Verdict.NOT_MINOR;
        }
        if (faction == null || !faction.equals(rec.suzerain))
        {
            return Verdict.NOT_SUZERAIN;
        }
        if (levyActive(rec, cnDay))
        {
            return Verdict.LEVY_RUNNING;
        }
        if (rec.lastLevyDay >= 0 && cnDay - rec.lastLevyDay < LEVY_COOLDOWN)
        {
            return Verdict.COOLDOWN;
        }
        return guards(state, rec) <= 0 ? Verdict.NO_GUARDS : Verdict.OK;
    }

    /** The levy runs: raised, not yet used in an engagement, within {@link #LEVY_DAYS}. */
    public static boolean levyActive(final MinorRecord rec, final long cnDay)
    {
        return rec.levyBy != null && rec.levyGuards > 0 && rec.levyDay >= 0 && cnDay - rec.levyDay < LEVY_DAYS;
    }

    /** First day {@code minorId} may be levied again (-1: now). */
    public static long nextLevy(final MinorRecord rec)
    {
        return rec == null || rec.lastLevyDay < 0 ? -1 : rec.lastLevyDay + LEVY_COOLDOWN;
    }

    /**
     * The suzerain levies the guards: {@link #LEVY_COST} emeralds each to the minor faction (an AI pays now; a player's
     * faction owes it as a due, Emerald Economy design 2.5), and they stand ready for {@link #LEVY_DAYS} days.
     */
    public static Verdict levy(final WorldState state, final String faction, final String minorId, final long cnDay)
    {
        final Verdict v = levyCheck(state, faction, minorId, cnDay);
        if (v != Verdict.OK)
        {
            return v;
        }
        final MinorRecord rec = state.overhaul.minors.get(minorId);
        final int g = guards(state, rec);
        Treasury.pay(state, state.nation(faction), Account.faction(rec.nation), g * LEVY_COST, cnDay, Category.MERCENARIES);
        rec.levyBy = faction;
        rec.levyGuards = g;
        rec.levyDay = cnDay;
        rec.lastLevyDay = cnDay;
        return Verdict.OK;
    }

    /**
     * Strength the running levies add to {@code faction}'s side in an engagement today (01's war strength): each levied
     * guard counts as one person of the minor town ({@code 0.5 + 0.5 x} its average building level) times the minor
     * faction's own war factor.
     */
    public static double levyStrength(final WorldState state, final Content content, final String faction, final long cnDay)
    {
        if (!settings.enabled() || !settings.levies() || faction == null)
        {
            return 0;
        }
        double total = 0;
        for (final MinorRecord rec : state.overhaul.minors.values())
        {
            if (!faction.equals(rec.levyBy) || !levyActive(rec, cnDay))
            {
                continue;
            }
            final Settlement s = state.settlement(rec.settlement);
            final Nation m = state.nation(rec.nation);
            if (s == null || m == null)
            {
                continue;
            }
            total += rec.levyGuards * (0.5 + 0.5 * Strength.averageLevel(s)) * Wars.factor(content, m);
        }
        return total;
    }

    /** The levies of {@code faction} fought: they go home. */
    public static void levyUsed(final WorldState state, final String faction, final long cnDay)
    {
        for (final MinorRecord rec : state.overhaul.minors.values())
        {
            if (faction != null && faction.equals(rec.levyBy) && levyActive(rec, cnDay))
            {
                rec.levyBy = null;
                rec.levyGuards = 0;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * One overhaul day: the grant every {@link #GRANT_DAYS} days, envoys sent home by a war or a denouncement, ended
     * levies, suzerains, and AI factions placing their tokens on their review day. Each overhaul day runs once.
     */
    public static Day day(final WorldState state, final Content content, final long overhaulDay, final long cnDay)
    {
        if (!settings.enabled())
        {
            off(state);
            return Day.NONE;
        }
        if (overhaulDay < 0 || state.overhaul.envoyRunDay >= overhaulDay)
        {
            return Day.NONE;
        }
        state.overhaul.envoyRunDay = overhaulDay;
        int granted = 0;
        final boolean grantDay = state.overhaul.envoyDay < 0 || overhaulDay - state.overhaul.envoyDay >= GRANT_DAYS;
        if (grantDay)
        {
            state.overhaul.envoyDay = overhaulDay - Math.floorMod(overhaulDay, GRANT_DAYS);
            for (final Nation n : state.nations.values())
            {
                final int g = grant(n);
                if (g > 0 && !n.minor)
                {
                    final int before = tokens(state, n.id);
                    final int after = Math.min(TOKEN_CAP, before + g);
                    state.overhaul.envoyTokens.put(n.id, after);
                    granted += after - before;
                }
            }
        }
        state.overhaul.envoyTokens.entrySet().removeIf(e -> state.nation(e.getKey()) == null || state.nation(e.getKey()).ended());
        final Map<String, String> was = new java.util.HashMap<>();
        for (final MinorRecord rec : state.overhaul.minors.values())
        {
            was.put(rec.nation, rec.suzerain);
        }
        int returned = 0;
        for (final MinorRecord rec : List.copyOf(state.overhaul.minors.values()))
        {
            if (minor(state, rec.nation) == null)
            {
                for (final String f : List.copyOf(rec.envoys.keySet()))
                {
                    returned += recall(state, rec, f, cnDay);
                }
                continue;
            }
            for (final String f : List.copyOf(rec.envoys.keySet()))
            {
                final Nation n = state.nation(f);
                if (n == null || n.ended())
                {
                    rec.envoys.remove(f);
                }
                else if (Wars.atWar(state, f, rec.nation) || Denouncements.between(state, f, rec.nation, cnDay))
                {
                    returned += recall(state, rec, f, cnDay);
                }
            }
            if (rec.levyBy != null && !levyActive(rec, cnDay))
            {
                rec.levyBy = null;
                rec.levyGuards = 0;
            }
            settle(state, rec, cnDay);
        }
        int ai = 0;
        if (settings.aiPlaces())
        {
            for (final Nation n : List.copyOf(state.nations.values()))
            {
                if (n.isAi() && !n.ended() && !n.minor && tokens(state, n.id) > 0
                    && Math.floorMod(n.id.hashCode(), AI_REVIEW_DAYS) == Math.floorMod(overhaulDay, AI_REVIEW_DAYS))
                {
                    ai += aiPlace(state, n, cnDay);
                }
            }
        }
        apply(state, content, grantDay, cnDay);
        final List<String> changed = new ArrayList<>();
        for (final MinorRecord rec : state.overhaul.minors.values())
        {
            if (!java.util.Objects.equals(was.get(rec.nation), rec.suzerain))
            {
                changed.add(rec.nation);
            }
        }
        return new Day(granted, returned, ai, changed);
    }

    /** An AI faction places all its tokens, one at a time, each where {@link #aiScore} is highest. Returns how many. */
    public static int aiPlace(final WorldState state, final Nation n, final long cnDay)
    {
        int placed = 0;
        while (tokens(state, n.id) > 0)
        {
            String best = null;
            double top = 0;
            for (final MinorRecord rec : state.overhaul.minors.values())
            {
                if (check(state, n.id, rec.nation, cnDay) != Verdict.OK)
                {
                    continue;
                }
                final double s = aiScore(state, n, rec);
                if (s > top + 1e-12 || s > 0 && Math.abs(s - top) <= 1e-12 && (best == null || rec.nation.compareTo(best) < 0))
                {
                    top = s;
                    best = rec.nation;
                }
            }
            if (best == null || top < 0.05 || send(state, n.id, best, cnDay) != Verdict.OK)
            {
                break;
            }
            placed++;
        }
        return placed;
    }

    /**
     * How much an AI faction wants one more envoy with {@code rec}'s minor faction (design 9.6): closeness e^(-d / 2000)
     * from its capital to the minor town (0 in another dimension) times (1 + 1 for each Hegemonic or Opportunist target
     * (04) with a settlement within 1,500 blocks of the town + 1 when one is a runaway leader it Balances against + 0.5 when
     * this envoy makes it suzerain - 0.5 when it already leads there by 2 or more).
     */
    public static double aiScore(final WorldState state, final Nation n, final MinorRecord rec)
    {
        final Settlement town = state.settlement(rec.settlement);
        final Settlement cap = state.settlement(n.capital);
        if (town == null || cap == null || !town.dimension.equals(cap.dimension))
        {
            return 0;
        }
        final double closeness = Math.exp(-Math.hypot(town.x - cap.x, town.z - cap.z) / REACH);
        double weight = 1;
        for (final StrategyRecord r : state.strategies.values())
        {
            if (!n.id.equals(r.observer) || r.target == null || r.target.equals(rec.nation))
            {
                continue;
            }
            final boolean prey = "hegemonic".equals(r.strategy) || "opportunist".equals(r.strategy);
            final boolean runaway = "balance".equals(r.strategy) && r.runaway > 0;
            if ((prey || runaway) && near(state, r.target, town))
            {
                weight += 1;
            }
        }
        final int mine = envoys(rec, n.id);
        int others = 0;
        for (final Map.Entry<String, Integer> e : rec.envoys.entrySet())
        {
            if (!e.getKey().equals(n.id))
            {
                others = Math.max(others, e.getValue());
            }
        }
        if (!n.id.equals(rec.suzerain) && mine + 1 >= SUZERAIN_MIN && mine + 1 > others)
        {
            weight += 0.5;
        }
        else if (n.id.equals(rec.suzerain) && mine - others >= 2)
        {
            weight -= 0.5;
        }
        return closeness * Math.max(0, weight);
    }

    private static boolean near(final WorldState state, final String faction, final Settlement town)
    {
        final Nation t = state.nation(faction);
        if (t == null || t.ended())
        {
            return false;
        }
        for (final String id : t.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s != null && s.dimension.equals(town.dimension) && Math.hypot(s.x - town.x, s.z - town.z) <= NEAR)
            {
                return true;
            }
        }
        return false;
    }

    /** Switched off: every envoy and token is kept (they count again when it is on), the opinions go. */
    public static void off(final WorldState state)
    {
        for (final Relation r : state.relations.values())
        {
            r.modifiers.removeIf(m -> MODIFIER.equals(m.reason));
        }
        for (final Nation n : state.nations.values())
        {
            if (n.gov != null && n.gov.envoys != null)
            {
                n.gov.envoys.clear();
            }
        }
        state.overhaul.envoyCulture.clear();
    }

    // ------------------------------------------------------------------------------------------------ bonuses (part 3)

    /**
     * The template bonuses {@code faction} gets from {@code rec}'s minor faction (design 9.7): the small one at
     * {@link #SMALL_AT} envoys, the large one at {@link #LARGE_AT} envoys or as suzerain. Empty without a template.
     */
    public static List<MinorFactionDef.Bonus> bonuses(final WorldState state, final Content content, final MinorRecord rec, final String faction)
    {
        final List<MinorFactionDef.Bonus> out = new ArrayList<>(2);
        final Nation m = rec == null ? null : state.nation(rec.nation);
        final MinorFactionDef t = m == null || content == null ? null : MinorFactions.template(content, m.government);
        if (t == null || faction == null)
        {
            return out;
        }
        final int count = envoys(rec, faction);
        if (count >= SMALL_AT && t.small != null && t.small.valid())
        {
            out.add(t.small);
        }
        if ((count >= LARGE_AT || faction.equals(rec.suzerain)) && t.large != null && t.large.valid())
        {
            out.add(t.large);
        }
        return out;
    }

    /** The {@code GovState.envoys} key of a template bonus kind, or null for "prices" (applied at the town's market). */
    public static String key(final String kind)
    {
        return switch (kind)
        {
            case "influence" -> INFLUENCE;
            case "stability" -> STABILITY;
            case "legitimacy" -> LEGITIMACY;
            case "emeralds" -> EMERALDS;
            case "defense" -> DEFENSE;
            case "strength" -> STRENGTH;
            default -> null;
        };
    }

    /** What all of {@code faction}'s envoys give it (design 9.7), summed by {@code GovState.envoys} key. */
    public static Map<String, Double> effects(final WorldState state, final Content content, final String faction)
    {
        final Map<String, Double> out = new java.util.TreeMap<>();
        for (final MinorRecord rec : state.overhaul.minors.values())
        {
            if (minor(state, rec.nation) == null)
            {
                continue;
            }
            for (final MinorFactionDef.Bonus b : bonuses(state, content, rec, faction))
            {
                final String k = key(b.kind);
                if (k != null)
                {
                    out.merge(k, b.amount, Double::sum);
                }
            }
        }
        out.replaceAll((k, v) -> com.aexm.colonynations.util.MathUtil.round2(v));
        return out;
    }

    /**
     * Rewrites every faction's {@code GovState.envoys} and the culture map, and on a grant day pays the emerald bonuses
     * (trade income, made by the minor faction's trade and not taken from its treasury: design 9.7).
     */
    static void apply(final WorldState state, final Content content, final boolean grantDay, final long cnDay)
    {
        for (final Nation n : state.nations.values())
        {
            if (n.gov == null)
            {
                continue;
            }
            n.gov.envoys.clear();
            if (n.ended() || n.minor)
            {
                continue;
            }
            n.gov.envoys.putAll(effects(state, content, n.id));
            final double em = n.gov.envoys.getOrDefault(EMERALDS, 0.0);
            if (grantDay && em > 0)
            {
                Treasury.income(state, n, em, cnDay, Category.TRADE);
            }
        }
        state.overhaul.envoyCulture.clear();
        for (final MinorRecord rec : state.overhaul.minors.values())
        {
            final Settlement town = minor(state, rec.nation) == null ? null : state.settlement(rec.settlement);
            if (town == null)
            {
                continue;
            }
            for (final Map.Entry<String, Integer> e : rec.envoys.entrySet())
            {
                if (e.getValue() >= SMALL_AT)
                {
                    final Settlement home = nearest(state, e.getKey(), town);
                    if (home != null)
                    {
                        state.overhaul.envoyCulture.merge(home.id, CULTURE, Double::sum);
                    }
                }
            }
        }
    }

    /** {@code faction}'s settlement nearest {@code town} in its dimension (ties: the lower id), or null. */
    public static Settlement nearest(final WorldState state, final String faction, final Settlement town)
    {
        final Nation n = state.nation(faction);
        if (n == null || n.ended() || town == null)
        {
            return null;
        }
        Settlement best = null;
        double top = Double.MAX_VALUE;
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s == null || !s.dimension.equals(town.dimension))
            {
                continue;
            }
            final double d = Math.hypot(s.x - town.x, s.z - town.z);
            if (d < top - 1e-9 || Math.abs(d - top) <= 1e-9 && best != null && s.id.compareTo(best.id) < 0)
            {
                top = d;
                best = s;
            }
        }
        return best;
    }

    /** Culture a day the envoys add to settlement {@code id} (0 while envoys are off). */
    public static double culture(final WorldState state, final String id)
    {
        return !settings.enabled() || id == null ? 0 : state.overhaul.envoyCulture.getOrDefault(id, 0.0);
    }

    /** The defender's bonus (x (1 + v) of its side in an engagement), 0 while envoys are off. */
    public static double defense(final Nation n)
    {
        return !settings.enabled() || n == null || n.gov == null || n.gov.envoys == null ? 0 : Math.max(0, n.gov.envoys.getOrDefault(DEFENSE, 0.0));
    }

    /**
     * The price factor at the markets of minor faction {@code seller} for {@code buyer} (design 9.7): x (1 - 0.05) with
     * one envoy or more, x (1 - v) for each "prices" bonus, never below {@link #PRICE_FLOOR}; 1 otherwise or when off.
     * Used like the market fair's factor: buying costs x f, selling pays x (2 - f).
     */
    public static double tradeFactor(final WorldState state, final Content content, final String buyer, final String seller)
    {
        final MinorRecord rec = settings.enabled() ? minor(state, seller) : null;
        if (rec == null || buyer == null || envoys(rec, buyer) < 1)
        {
            return 1;
        }
        double f = 1 - PRICE_ONE;
        for (final MinorFactionDef.Bonus b : bonuses(state, content, rec, buyer))
        {
            if ("prices".equals(b.kind))
            {
                f *= 1 - Math.max(0, b.amount);
            }
        }
        return com.aexm.colonynations.util.MathUtil.round2(Math.max(PRICE_FLOOR, f));
    }

    /**
     * The resource {@code buyer} buys at the town's own price at minor faction {@code seller}'s markets (design 9.7: the
     * suzerain's resource access), or null.
     */
    public static String ownResource(final WorldState state, final Content content, final String buyer, final String seller)
    {
        final MinorRecord rec = settings.enabled() ? minor(state, seller) : null;
        if (rec == null || buyer == null || !buyer.equals(rec.suzerain) || content == null)
        {
            return null;
        }
        final MinorFactionDef t = MinorFactions.template(content, state.nation(seller).government);
        return t == null ? null : t.resource;
    }
}
