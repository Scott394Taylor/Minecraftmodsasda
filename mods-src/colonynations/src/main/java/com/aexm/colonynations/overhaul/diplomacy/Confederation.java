package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.CaptiveGroup;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Spec 10 Phase 5 part 3c (docs/overhaul/design.md 8.14): confederation, the permanent merger of two factions. Pure.
 * The larger faction (more people, then more settlements, then the lower id) rules; the smaller one's settlements,
 * treasury, captives and treaties with third factions join it, and the smaller faction ends. Only two AI factions that
 * are not minor factions, within one culture group (Q-V7 default; the alternative rule is the same government), long
 * allies or lord and vassal, at peace, with the smaller one at most half the larger. AI factions decide every
 * {@value #CHECK_DAYS} days with chance {@link Settings#chance()}.
 * <p>Part 3d (design 8.15, Scott's answer to Q-V8 on 2026-12-08): a player's faction may absorb a smaller allied AI
 * faction when its Sovereign asks ({@link #check} with the player's faction as {@code larger}); the kin rule does not
 * apply, the AI agrees whenever the other conditions hold, and its towns become the player's colonies: a real colony at
 * once (the server hands it to the faction's FakePlayer), a town without a colony once it materializes
 * ({@link #settle}). The AI never absorbs a player's faction.
 */
public final class Confederation
{
    /** Who may confederate (spec 10 Open Decisions: "default same culture group; alternative is same government type"). */
    public enum Rule
    {
        CULTURE, GOVERNMENT;

        public static Rule of(final String s)
        {
            return "government".equalsIgnoreCase(s == null ? "" : s.trim()) ? GOVERNMENT : CULTURE;
        }

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * {@code overhaul.diplomacy.confederation}, its rule, the AI's chance a check, and whether a player's faction may
     * absorb an AI faction ({@code confederationPlayer}, part 3d).
     */
    public record Settings(boolean enabled, Rule rule, double chance, boolean player)
    {
        public Settings(final boolean enabled, final Rule rule, final double chance)
        {
            this(enabled, rule, chance, true);
        }

        public static Settings off()
        {
            return new Settings(false, Rule.CULTURE, 0, false);
        }

        public static Settings defaults()
        {
            return new Settings(true, Rule.CULTURE, CHANCE, true);
        }
    }

    public static volatile Settings settings = Settings.off();

    /** Days between AI checks, and the days an alliance or vassal treaty must have run. */
    public static final int CHECK_DAYS = 30;
    public static final int BOND_DAYS = 90;
    /** The smaller faction has at most this share of the larger one's people. */
    public static final double MAX_SHARE = 0.5;
    public static final double CHANCE = 0.25;
    public static final String KEY = "colonynations.overhaul.confederation.";
    public static final String LOG = KEY + "log.merged";

    private static final List<Factions.Change> PENDING = new ArrayList<>();
    /**
     * Server hook (null in pure tests): the people of a player's real colony, counted from the colony (a player's
     * settlement record does not keep its population), or -1 when unknown (then the record's own number counts).
     */
    public static volatile java.util.function.ToIntFunction<Settlement> livePeople;

    private Confederation()
    {
    }

    /** People of the faction's standing settlements. */
    public static int people(final WorldState state, final Nation n)
    {
        int sum = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            sum += Math.max(0, count(s));
        }
        return sum;
    }

    private static int count(final Settlement s)
    {
        final java.util.function.ToIntFunction<Settlement> live = livePeople;
        final int n = live != null && s.playerOwned ? live.applyAsInt(s) : -1;
        return n >= 0 ? n : s.population;
    }

    /** The one that rules: more people, then more settlements, then the lower id. */
    public static Nation larger(final WorldState state, final Nation a, final Nation b)
    {
        final Comparator<Nation> order = Comparator.comparingInt((Nation n) -> people(state, n))
            .thenComparingInt(n -> Factions.holdings(state, n).size())
            .thenComparing((Nation n) -> n.id, Comparator.reverseOrder());
        return order.compare(a, b) >= 0 ? a : b;
    }

    /** The culture group: a culture's {@code group}, else the culture itself. */
    public static String group(final Content content, final String culture)
    {
        final com.aexm.colonynations.data.CultureDef c = culture == null || content == null ? null : content.cultures.get(culture);
        return c != null && c.group != null && !c.group.isBlank() ? c.group : culture;
    }

    /** Whether the two may merge by the rule (same culture group, or same government). */
    public static boolean kin(final Content content, final Nation a, final Nation b, final Rule rule)
    {
        return rule == Rule.GOVERNMENT ? a.government != null && a.government.equals(b.government)
            : group(content, a.culture) != null && Objects.equals(group(content, a.culture), group(content, b.culture));
    }

    /**
     * Null if {@code larger} and {@code smaller} may confederate today, else the refusal key: off, same, ended, player,
     * minor, kin, bond (no alliance or vassal treaty with the larger for {@value #BOND_DAYS} days), standing (Friendly or
     * better both ways), war (either at war), vassal (the smaller serves a third faction), size (more than half).
     * With a player's faction as {@code larger} and an AI faction as {@code smaller} the player rules of part 3d apply
     * ({@link #checkPlayer}); a player's faction is never the smaller one (player).
     */
    public static String check(final WorldState state, final Content content, final Nation larger, final Nation smaller, final long day)
    {
        if (!settings.enabled())
        {
            return KEY + "refuse.off";
        }
        if (larger == null || smaller == null || larger.id.equals(smaller.id))
        {
            return KEY + "refuse.same";
        }
        if (larger.ended() || smaller.ended())
        {
            return KEY + "refuse.ended";
        }
        if (!larger.isAi() && smaller.isAi())
        {
            return checkPlayer(state, larger, smaller, day);
        }
        if (!larger.isAi() || !smaller.isAi())
        {
            return KEY + "refuse.player";
        }
        if (larger.minor || smaller.minor)
        {
            return KEY + "refuse.minor";
        }
        if (!kin(content, larger, smaller, settings.rule()))
        {
            return KEY + "refuse.kin_" + settings.rule().id();
        }
        if (!bound(state, larger.id, smaller.id, day))
        {
            return KEY + "refuse.bond";
        }
        if (!friendly(state, larger.id, smaller.id, day) || !friendly(state, smaller.id, larger.id, day))
        {
            return KEY + "refuse.standing";
        }
        if (Wars.atWar(state, larger.id) || Wars.atWar(state, smaller.id))
        {
            return KEY + "refuse.war";
        }
        if (servesOther(state, smaller.id, larger.id, day) || servesOther(state, larger.id, null, day))
        {
            return KEY + "refuse.vassal";
        }
        if (larger(state, larger, smaller) != larger || people(state, smaller) > MAX_SHARE * people(state, larger))
        {
            return KEY + "refuse.size";
        }
        return null;
    }

    /**
     * Part 3d (D-V125): the player's faction {@code player} absorbing the AI faction {@code ai}. As between two AI
     * factions, except: no kin rule (a player's faction has no culture of its own), only the AI's standing toward the
     * player counts, and {@code confederationPlayer} must be on (else player_off).
     */
    static String checkPlayer(final WorldState state, final Nation player, final Nation ai, final long day)
    {
        if (!settings.player())
        {
            return KEY + "refuse.player_off";
        }
        if (ai.minor)
        {
            return KEY + "refuse.minor";
        }
        if (!bound(state, player.id, ai.id, day))
        {
            return KEY + "refuse.bond";
        }
        if (!friendly(state, ai.id, player.id, day))
        {
            return KEY + "refuse.player_standing";
        }
        if (Wars.atWar(state, player.id) || Wars.atWar(state, ai.id))
        {
            return KEY + "refuse.war";
        }
        if (servesOther(state, ai.id, player.id, day) || servesOther(state, player.id, null, day))
        {
            return KEY + "refuse.vassal";
        }
        if (people(state, ai) > MAX_SHARE * people(state, player))
        {
            return KEY + "refuse.size";
        }
        return null;
    }

    /** A running alliance, or a vassal treaty with {@code larger} as lord, signed {@value #BOND_DAYS} days ago or more. */
    static boolean bound(final WorldState state, final String larger, final String smaller, final long day)
    {
        for (final Treaty t : Treaties.between(state, larger, smaller, day))
        {
            if (day - t.signedDay < BOND_DAYS)
            {
                continue;
            }
            if ("alliance".equals(t.type) || "vassal_treaty".equals(t.type) && larger.equals(t.lord))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean friendly(final WorldState state, final String a, final String b, final long day)
    {
        final Relation r = state.relation(a, b);
        return r != null && Relations.standing(r, day).atLeast(Standing.FRIENDLY);
    }

    /** {@code id} is the vassal of a faction other than {@code except}. */
    private static boolean servesOther(final WorldState state, final String id, final String except, final long day)
    {
        for (final Treaty t : state.treaties)
        {
            if ("vassal_treaty".equals(t.type) && t.lord != null && Treaties.running(t, day) && t.involves(id) && !t.lord.equals(id)
                && !t.lord.equals(except))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Merges {@code smaller} into {@code larger} (call after {@link #check}): treaties between the two end; the smaller
     * one's treaties with third factions pass to the larger unless it already has that type with them (then they end);
     * settlements, captives and the treasury move; the smaller faction ends through {@link Factions#checkCapitals}.
     * Faction changes wait in {@link #drain()}. Returns the number of settlements that moved. Into a player's faction
     * (part 3d) each moved settlement becomes the player's ({@link #own}).
     */
    public static int merge(final WorldState state, final Nation larger, final Nation smaller, final long day, final int ledgerCap)
    {
        final List<Factions.Change> changes = new ArrayList<>();
        // 08's capital record notes a merger, not a capture (Capitals thread, PR 172): before the settlements move.
        com.aexm.colonynations.capital.Capitals.merged(state, smaller, larger, day);
        for (final Treaty t : state.treaties)
        {
            if (!Treaties.running(t, day) || !t.involves(smaller.id))
            {
                continue;
            }
            final String other = t.other(smaller.id);
            if (other.equals(larger.id) || hasType(state, larger.id, other, t.type, day))
            {
                t.expiresDay = day;
                continue;
            }
            if (smaller.id.equals(t.a))
            {
                t.a = larger.id;
            }
            else
            {
                t.b = larger.id;
            }
            if (smaller.id.equals(t.lord))
            {
                t.lord = larger.id;
            }
            state.relationOrCreate(larger.id, other);
        }
        int moved = 0;
        for (final String id : List.copyOf(smaller.settlements))
        {
            final Settlement s = state.settlement(id);
            Factions.moveSettlement(state, smaller, larger, id, day, changes);
            if (s != null && s.state != SettlementState.RUIN)
            {
                moved++;
                if (!larger.isAi())
                {
                    own(state, s, larger);
                }
            }
        }
        for (final CaptiveGroup g : state.captives)
        {
            if (smaller.id.equals(g.holder))
            {
                g.holder = larger.id;
            }
        }
        final double funds = MoneyLedger.balance(state, Account.faction(smaller.id), day);
        if (funds > 0)
        {
            MoneyLedger.transferUpTo(state, Account.faction(smaller.id), Account.faction(larger.id), funds, Category.OTHER, day, null);
        }
        changes.addAll(Factions.checkCapitals(state, day));
        // 05's outpost pressure table is keyed by faction (agreed with the Outposts thread).
        com.aexm.colonynations.outpost.Pressure.invalidate();
        state.log(new LedgerEntry(day, larger.id, smaller.id, LOG, List.of(Ledger.nation(smaller.id), Ledger.nation(larger.id),
            String.valueOf(moved))), ledgerCap);
        synchronized (PENDING)
        {
            PENDING.addAll(changes);
        }
        return moved;
    }

    /**
     * Part 3d (D-V126): a settlement that joined a player's faction becomes the player's. A real colony (and an outpost,
     * as 05's {@code Fates.transfer} does) at once: {@code playerOwned}, owner the faction's Sovereign; the server hands
     * the colony to the faction's FakePlayer. A town without a colony stays run by the AI town rules until it
     * materializes (only an AI-run town materializes), waiting in {@code DiplomacyRecord.absorbed} for {@link #settle}.
     */
    static void own(final WorldState state, final Settlement s, final Nation player)
    {
        if (com.aexm.colonynations.outpost.Outposts.isOutpost(s) || s.state == SettlementState.REAL && s.colonyId >= 0)
        {
            s.playerOwned = true;
            s.ownerUuid = player.ownerUuid;
            return;
        }
        final List<String> waiting = state.overhaul.diplomacy.absorbed;
        if (!waiting.contains(s.id))
        {
            waiting.add(s.id);
        }
    }

    /**
     * Part 3d: absorbed towns that now have a real colony become the player's (returned, for the server to hand the
     * colony over); a town that was razed, left the player's faction, or is no longer a player's faction's leaves the
     * list. Materializing towns wait.
     */
    public static List<Settlement> settle(final WorldState state)
    {
        final List<String> waiting = state.overhaul.diplomacy.absorbed;
        if (waiting.isEmpty())
        {
            return List.of();
        }
        final List<Settlement> out = new ArrayList<>();
        for (final java.util.Iterator<String> it = waiting.iterator(); it.hasNext(); )
        {
            final Settlement s = state.settlement(it.next());
            final Nation n = s == null || s.nation == null ? null : state.nation(s.nation);
            if (s == null || s.state == SettlementState.RUIN || n == null || n.isAi() || n.ended() || s.playerOwned)
            {
                it.remove();
                continue;
            }
            if (s.state == SettlementState.REAL && s.colonyId >= 0)
            {
                s.playerOwned = true;
                s.ownerUuid = n.ownerUuid;
                out.add(s);
                it.remove();
            }
        }
        return out;
    }

    private static boolean hasType(final WorldState state, final String a, final String b, final String type, final long day)
    {
        for (final Treaty t : Treaties.between(state, a, b, day))
        {
            if (type.equals(t.type))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Every {@value #CHECK_DAYS} days: each pair of AI factions that may confederate merges with chance
     * {@link Settings#chance()} (a roll fixed by the pair and the day). A faction merges at most once a day. Returns the
     * merges.
     */
    public static int day(final WorldState state, final Content content, final long day, final int ledgerCap)
    {
        if (!settings.enabled() || settings.chance() <= 0 || day <= 0 || day % CHECK_DAYS != 0)
        {
            return 0;
        }
        final List<Nation> ai = state.nations.values().stream().filter(n -> n.isAi() && !n.ended() && !n.minor)
            .sorted(Comparator.comparing(n -> n.id)).toList();
        int merges = 0;
        for (int i = 0; i < ai.size(); i++)
        {
            for (int j = i + 1; j < ai.size(); j++)
            {
                final Nation a = ai.get(i);
                final Nation b = ai.get(j);
                if (a.ended() || b.ended())
                {
                    continue;
                }
                final Nation big = larger(state, a, b);
                final Nation small = big == a ? b : a;
                if (check(state, content, big, small, day) == null && roll(big.id, small.id, day) < settings.chance())
                {
                    merge(state, big, small, day, ledgerCap);
                    merges++;
                }
            }
        }
        return merges;
    }

    /** A number in [0, 1) fixed by the pair and the day. */
    static double roll(final String a, final String b, final long day)
    {
        return new java.util.Random(Objects.hash(a, b, day) * 31L + 7).nextDouble();
    }

    /** Faction changes of the merges since the last call (the server posts them). */
    public static List<Factions.Change> drain()
    {
        synchronized (PENDING)
        {
            final List<Factions.Change> out = List.copyOf(PENDING);
            PENDING.clear();
            return out;
        }
    }
}
