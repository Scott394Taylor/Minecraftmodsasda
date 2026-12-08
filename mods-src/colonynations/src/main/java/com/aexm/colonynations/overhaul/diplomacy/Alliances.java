package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Military Access and alliance types (spec 10 section 6.5; docs/overhaul/design.md 8.7 and 8.12), Phase 5 part 3b.
 * Pure; every query is neutral (factor 1, bonus 0, no access) while its switch is off.
 * <ul>
 *   <li><b>Military Access</b> (treaty {@value #ACCESS}, offered only while {@link Settings#access} is on): the two
 *       sides' guards and armies may cross and resupply. 05's outposts may be founded on the other's land (its
 *       {@code treatiesAllow}), and an AI's war reach measures from a partner's towns too ({@link #grantsAccess}).
 *       A Military Alliance (01's {@code alliance}) grants it as well; a vassal treaty grants it to the lord.</li>
 *   <li><b>Alliance types</b>: a Military Alliance carries one type ({@link Type}), kept per pair in
 *       {@code DiplomacyRecord.bonds} so a renewal keeps its level. Level 1 when signed, 2 after {@value #LEVEL2_DAYS}
 *       days, 3 after {@value #LEVEL3_DAYS}. Per level: economic trade prices -5 % between the two; research 02's
 *       knowledge bonus +10 %; religious 07 devotion +2; military each ally's share of a war's strength +5 % while
 *       fighting on the same side. A player's faction picks the type on the leader page (the level starts again);
 *       an AI faction's comes from its primary goal ({@link #aiType}). These are this project's own game rules.</li>
 * </ul>
 */
public final class Alliances
{
    /** Server config {@code overhaul.diplomacy}: the Military Access treaty and alliance types with levels. */
    public record Settings(boolean access, boolean types)
    {
        public static Settings off()
        {
            return new Settings(false, false);
        }

        public static Settings defaults()
        {
            return new Settings(true, true);
        }
    }

    public static volatile Settings settings = Settings.off();

    /** The Military Access treaty (data {@code treaties/military_access.json}, its {@code system} too). */
    public static final String ACCESS = "military_access";
    /** 01's alliance, called Military Alliance in spec 10's text. */
    public static final String ALLIANCE = "alliance";
    public static final int LEVEL2_DAYS = 30;
    public static final int LEVEL3_DAYS = 90;
    public static final double TRADE_PER_LEVEL = 0.05;
    public static final double RESEARCH_PER_LEVEL = 0.10;
    public static final double DEVOTION_PER_LEVEL = 2.0;
    public static final double WAR_PER_LEVEL = 0.05;

    public enum Type
    {
        ECONOMIC, RESEARCH, RELIGIOUS, MILITARY;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }

        public String key()
        {
            return "colonynations.overhaul.alliance." + id();
        }

        /** The type of an id, or null. */
        public static Type of(final String id)
        {
            for (final Type t : values())
            {
                if (t.id().equals(id))
                {
                    return t;
                }
            }
            return null;
        }
    }

    /** A Military Alliance's type and the day its level began (saved in {@code DiplomacyRecord.bonds}, key {@code Relation.key}). */
    public static final class Bond
    {
        public String a;
        public String b;
        public String type;
        public long since;

        public Bond()
        {
        }

        public Bond(final String a, final String b, final Type type, final long since)
        {
            this.a = a;
            this.b = b;
            this.type = type.id();
            this.since = since;
        }

        public Type type()
        {
            return Type.of(type);
        }

        public boolean valid()
        {
            return a != null && b != null && !a.equals(b) && Type.of(type) != null && since >= 0;
        }
    }

    private Alliances()
    {
    }

    /** {@code system} is this part's (DiplomacyRules.offers). */
    public static boolean offers(final String system)
    {
        return ACCESS.equals(system) && settings.access();
    }

    /** 1, 2 or 3 after {@code days} days of alliance. */
    public static int level(final long days)
    {
        return days >= LEVEL3_DAYS ? 3 : days >= LEVEL2_DAYS ? 2 : 1;
    }

    /** Days until the next level, or -1 at level 3. */
    public static long daysToNext(final long days)
    {
        return days >= LEVEL3_DAYS ? -1 : days >= LEVEL2_DAYS ? LEVEL3_DAYS - days : LEVEL2_DAYS - days;
    }

    /** True when an alliance treaty runs between the two today. */
    public static boolean allied(final WorldState state, final String a, final String b, final long day)
    {
        for (final Treaty t : Treaties.between(state, a, b, day))
        {
            if (ALLIANCE.equals(t.type))
            {
                return true;
            }
        }
        return false;
    }

    /** The running alliance's bond between the two, or null (no alliance, or types off). */
    public static Bond bond(final WorldState state, final String a, final String b, final long day)
    {
        if (!settings.types() || state == null || state.overhaul == null || a == null || b == null)
        {
            return null;
        }
        final Bond bond = state.overhaul.diplomacy.bonds.get(Relation.key(a, b));
        return bond != null && bond.valid() && allied(state, a, b, day) ? bond : null;
    }

    /** The alliance's level of {@code type} between the two, or 0. */
    public static int level(final WorldState state, final String a, final String b, final Type type, final long day)
    {
        final Bond bond = bond(state, a, b, day);
        return bond == null || bond.type() != type ? 0 : level(Math.max(0, day - bond.since));
    }

    /** The highest level of {@code type} {@code faction} holds with anyone, or 0. */
    public static int best(final WorldState state, final String faction, final Type type, final long day)
    {
        if (!settings.types() || state == null || state.overhaul == null || faction == null)
        {
            return 0;
        }
        int best = 0;
        for (final Bond bond : state.overhaul.diplomacy.bonds.values())
        {
            if (bond.valid() && bond.type() == type && (faction.equals(bond.a) || faction.equals(bond.b))
                && allied(state, bond.a, bond.b, day))
            {
                best = Math.max(best, level(Math.max(0, day - bond.since)));
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ effects

    /** Trade price factor between the two (economic alliance): 1 - 0.05 x level; 1 otherwise. */
    public static double tradeFactor(final WorldState state, final String a, final String b, final long day)
    {
        return 1.0 - TRADE_PER_LEVEL * level(state, a, b, Type.ECONOMIC, day);
    }

    /** 02's knowledge bonus factor for {@code faction}'s towns (research alliance): 1 + 0.10 x its best level. */
    public static double knowledgeFactor(final WorldState state, final String faction, final long day)
    {
        return 1.0 + RESEARCH_PER_LEVEL * best(state, faction, Type.RESEARCH, day);
    }

    /** 07 devotion added a day in {@code faction}'s towns (religious alliance): 2 x its best level. */
    public static double devotion(final WorldState state, final String faction, final long day)
    {
        return DEVOTION_PER_LEVEL * best(state, faction, Type.RELIGIOUS, day);
    }

    /** Factor on {@code ally}'s share of {@code n}'s war strength (military alliance): 1 + 0.05 x level. */
    public static double warFactor(final WorldState state, final String n, final String ally, final long day)
    {
        return 1.0 + WAR_PER_LEVEL * level(state, n, ally, Type.MILITARY, day);
    }

    /**
     * {@code host} lets {@code attacker}'s guards and armies cross and resupply: a Military Access treaty, a Military
     * Alliance, or a vassal treaty whose lord is {@code attacker}. False while access is off or the two are the same.
     */
    public static boolean grantsAccess(final WorldState state, final String attacker, final String host, final long day)
    {
        if (!settings.access() || state == null || attacker == null || host == null || attacker.equals(host))
        {
            return false;
        }
        for (final Treaty t : Treaties.between(state, attacker, host, day))
        {
            if (ACCESS.equals(t.type) || ALLIANCE.equals(t.type) || "vassal_treaty".equals(t.type) && attacker.equals(t.lord))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Blocks from the nearest standing town (not a ruin) of a faction that grants {@code attacker} Military Access to
     * {@code there}, in its dimension; the target's own towns never count. Infinity when none (or access is off).
     */
    public static double accessReach(final WorldState state, final Nation attacker, final com.aexm.colonynations.settlement.Settlement there)
    {
        if (!settings.access() || state == null || attacker == null || there == null || there.dimension == null)
        {
            return Double.POSITIVE_INFINITY;
        }
        final long day = state.day;
        double best = Double.POSITIVE_INFINITY;
        for (final Nation host : state.nations.values())
        {
            if (host.ended() || host.id.equals(attacker.id) || host.id.equals(there.nation) || !grantsAccess(state, attacker.id, host.id, day))
            {
                continue;
            }
            for (final com.aexm.colonynations.settlement.Settlement s : state.settlements.values())
            {
                if (host.id.equals(s.nation) && s.state != com.aexm.colonynations.settlement.SettlementState.RUIN
                    && there.dimension.equals(s.dimension))
                {
                    best = Math.min(best, Math.hypot(s.x - there.x, s.z - there.z));
                }
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ the day

    /** The type an AI faction gives its alliances, from its primary goal (02). */
    public static Type aiType(final Nation n)
    {
        final String goal = n == null || n.goal == null ? "" : n.goal;
        return switch (goal)
        {
            case "maritime_commerce", "mineral_wealth", "provisioning_and_infrastructure" -> Type.ECONOMIC;
            case "civic_prestige", "monumental_legacy", "self_sufficient_seclusion" -> Type.RESEARCH;
            case "faith_propagation" -> Type.RELIGIOUS;
            default -> Type.MILITARY;
        };
    }

    /**
     * Once a day: a bond for every running alliance (the type of the AI side, the first side's when both are AI; a new
     * alliance between a player's faction and an AI takes the AI's), and bonds without an alliance dropped.
     */
    public static void day(final WorldState state, final long day)
    {
        if (!settings.types() || state == null || state.overhaul == null)
        {
            return;
        }
        final Map<String, Bond> bonds = state.overhaul.diplomacy.bonds;
        final Set<String> live = new HashSet<>();
        for (final Treaty t : state.treaties)
        {
            if (!ALLIANCE.equals(t.type) || t.a == null || t.b == null || !Treaties.running(t, day))
            {
                continue;
            }
            final String key = Relation.key(t.a, t.b);
            live.add(key);
            if (!bonds.containsKey(key))
            {
                final Nation na = state.nation(t.a);
                final Nation nb = state.nation(t.b);
                final Nation pick = na != null && na.isAi() ? na : nb;
                bonds.put(key, new Bond(t.a, t.b, aiType(pick), Math.max(0, Math.min(day, t.signedDay))));
            }
        }
        bonds.keySet().removeIf(k -> !live.contains(k));
    }

    /** A side chooses the alliance's type; a change starts again at level 1. Null, or a refusal key. */
    public static String choose(final WorldState state, final String self, final String other, final Type type, final long day)
    {
        if (!settings.types())
        {
            return "colonynations.overhaul.alliance.off";
        }
        if (type == null || !allied(state, self, other, day))
        {
            return "colonynations.overhaul.alliance.none";
        }
        final String key = Relation.key(self, other);
        final Bond bond = state.overhaul.diplomacy.bonds.get(key);
        if (bond != null && bond.type() == type)
        {
            return "colonynations.overhaul.alliance.same";
        }
        state.overhaul.diplomacy.bonds.put(key, new Bond(self, other, type, day));
        return null;
    }
}
