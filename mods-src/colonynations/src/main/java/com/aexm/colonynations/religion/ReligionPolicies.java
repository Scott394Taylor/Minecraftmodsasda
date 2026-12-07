package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.MathUtil;

import java.util.List;
import java.util.Locale;

/**
 * Religion Phase 4b (spec 07 section 4.3, "changing policy costs Influence and may require council approval"; design 6.3
 * and 19.4): which policies toward other religions a government may hold, and changing to one. Pure Java.
 * <ul>
 *   <li>Allowed: the "Allowed for" column of design 6.3; {@code toleration} for the governments with no sourced policy and
 *       for a faction without a government (D-R15).</li>
 *   <li>A change costs {@link Conquests.Settings#policyInfluence} Influence (25) and is put to the leader or council like a
 *       government policy ({@code Policies.approval(content, n, "religion_policy")}: a decree at Authority 60 unless a
 *       council forbids it, else the council's vote). Turned down: half the Influence comes back and no change is heard
 *       for {@link #REJECT_COOLDOWN} days (as {@code Policies.adopt}).</li>
 *   <li>A reform to a government that may not hold the policy resets it to the new government's default (design 9.4).</li>
 * </ul>
 * AI factions keep their government's documented policy (D-R39); the player changes it by command until the Religion tab
 * (Phase 5b).
 */
public final class ReligionPolicies
{
    /** The id put to {@code Policies.approval}. */
    public static final String APPROVAL_ID = "religion_policy";
    public static final int REJECT_COOLDOWN = Policies.REJECT_COOLDOWN;
    /** Faction history: {@code colonynations.policy.religion.<id>} with adopted or rejected. */
    public static final String HISTORY_PREFIX = "religion.";
    public static final List<String> ALL = List.of(Religion.PROTECTED_MINORITY_TAX, Religion.TOLERATION, Religion.CONVERSION_PRESSURE,
        Religion.CONQUEST_CONVERSION, Religion.REGISTRATION_BAN, Religion.INCORPORATION);

    public enum Failure
    {
        ENDED,
        NO_GOVERNMENT,
        UNKNOWN,
        NOT_ALLOWED,
        ALREADY,
        COOLDOWN,
        INFLUENCE;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Outcome
    {
        DECREED,
        ADOPTED,
        REJECTED;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** {@code failure} null when the change was put; then {@code outcome} says what the leader or council did. */
    public record Result(Failure failure, Outcome outcome, double approval)
    {
        static Result no(final Failure f)
        {
            return new Result(f, null, 0);
        }

        public boolean changed()
        {
            return outcome == Outcome.DECREED || outcome == Outcome.ADOPTED;
        }
    }

    private ReligionPolicies()
    {
    }

    /** Design 6.3 "Allowed for", in the table's order; {@code toleration} alone where nothing is sourced (D-R15). */
    public static List<String> allowed(final String government)
    {
        if (government == null)
        {
            return List.of(Religion.TOLERATION);
        }
        return switch (government)
        {
            case "sultanate" -> List.of(Religion.PROTECTED_MINORITY_TAX);
            case "monarchy" -> List.of(Religion.TOLERATION, Religion.CONVERSION_PRESSURE);
            case "ecclesiastical_principality" -> List.of(Religion.CONVERSION_PRESSURE, Religion.CONQUEST_CONVERSION);
            case "military_order_state" -> List.of(Religion.CONQUEST_CONVERSION);
            case "shogunate" -> List.of(Religion.REGISTRATION_BAN);
            case "sapa_empire" -> List.of(Religion.INCORPORATION);
            default -> List.of(Religion.TOLERATION);
        };
    }

    public static boolean allowed(final String government, final String policy)
    {
        return policy != null && allowed(government).contains(policy);
    }

    /** The leader's or council's chance to agree (1 = a decree). */
    public static double approval(final Content content, final Nation n)
    {
        return n == null || n.gov == null ? 0 : Policies.approval(content, n, APPROVAL_ID);
    }

    /** Why {@code n} may not put {@code policy} today, or null when it may. */
    public static Failure check(final Nation n, final ReligionRecord.State st, final String policy, final long day)
    {
        if (n == null || n.ended() || st == null)
        {
            return Failure.ENDED;
        }
        if (n.government == null || n.gov == null)
        {
            return Failure.NO_GOVERNMENT;
        }
        if (!ALL.contains(policy))
        {
            return Failure.UNKNOWN;
        }
        if (!allowed(n.government, policy))
        {
            return Failure.NOT_ALLOWED;
        }
        if (policy.equals(st.policy))
        {
            return Failure.ALREADY;
        }
        if (st.policyCooldown > day)
        {
            return Failure.COOLDOWN;
        }
        if (n.gov.influence < Conquests.settings.policyInfluence())
        {
            return Failure.INFLUENCE;
        }
        return null;
    }

    /**
     * Puts {@code policy} to the leader or council: pays, then {@code draw} (0..1) below the approval passes it. Turned
     * down, half the Influence comes back and a cooldown starts. Both outcomes go into the faction history.
     */
    public static Result change(final Content content, final Nation n, final ReligionRecord.State st, final String policy,
                                final long day, final double draw)
    {
        final Failure f = check(n, st, policy, day);
        if (f != null)
        {
            return Result.no(f);
        }
        final double cost = Conquests.settings.policyInfluence();
        final double approval = approval(content, n);
        n.gov.influence = MathUtil.round2(n.gov.influence - cost);
        if (approval < 1 && draw >= approval)
        {
            n.gov.influence = MathUtil.round2(n.gov.influence + cost / 2);
            st.policyCooldown = day + REJECT_COOLDOWN;
            Factions.record(n, day, FactionEvent.POLICY, HISTORY_PREFIX + policy, "rejected");
            return new Result(null, Outcome.REJECTED, approval);
        }
        st.policy = policy;
        st.policyCooldown = -1;
        Factions.record(n, day, FactionEvent.POLICY, HISTORY_PREFIX + policy, "adopted");
        return new Result(null, approval >= 1 ? Outcome.DECREED : Outcome.ADOPTED, approval);
    }
}
