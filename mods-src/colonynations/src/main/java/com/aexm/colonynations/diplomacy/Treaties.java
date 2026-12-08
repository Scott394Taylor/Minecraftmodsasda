package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Treaty lifecycle (spec B3, Phase 3; docs/12-phase-3.md "Treaties"):
 * <pre>
 *   sign     : treaty runs durationDays (permanent: forever); FIXED opinion modifier +signOpinion while it runs
 *   expire   : on its last day it ends; trust += 5 x (1 - trust/100) (a kept agreement), both sides treatiesKept + 1
 *   renew    : within the last 10 days, if the AI accepts again: +durationDays, counts as a kept agreement
 *   break    : ends now; DECAY modifier breakOpinion over 60 days; trust += breakTrust; breaker treatiesBroken + 1
 *   withdraw : the AI ends it without penalty when the standing falls 2+ tiers below what the treaty needs
 *   lapse    : a treaty whose prerequisite ended (and no other treaty includes it) ends without penalty
 *   cooldown : a refused proposal of a type cannot be made again for 3 days
 * </pre>
 * "Covered" means an active treaty of that type or one that includes it (an alliance includes open borders, trade,
 * non-aggression and the defensive pact).
 */
public final class Treaties
{
    public static final int PROPOSAL_COOLDOWN_DAYS = 3;
    public static final int BREAK_DECAY_DAYS = 60;
    public static final int RENEW_WINDOW_DAYS = 10;
    public static final String SIGN_REASON = "colonynations.modifier.treaty";
    public static final String BREAK_REASON = "colonynations.modifier.broken_treaty";

    public enum Kind
    {
        SIGNED,
        RENEWED,
        BROKEN,
        EXPIRED,
        LAPSED,
        WITHDRAWN
    }

    /** One thing that happened to a treaty; {@code by} is the nation that acted (breaker, withdrawer), else null. */
    public record Change(Kind kind, Treaty treaty, String by)
    {
    }

    private Treaties()
    {
    }

    public static boolean running(final Treaty t, final long day)
    {
        return t.expiresDay < 0 || day < t.expiresDay;
    }

    public static List<Treaty> between(final WorldState state, final String x, final String y, final long day)
    {
        final List<Treaty> out = new ArrayList<>();
        for (final Treaty t : state.treaties)
        {
            if (t.between(x, y) && running(t, day))
            {
                out.add(t);
            }
        }
        return out;
    }

    public static Treaty find(final WorldState state, final String id)
    {
        for (final Treaty t : state.treaties)
        {
            if (t.id.equals(id))
            {
                return t;
            }
        }
        return null;
    }

    /** True when a running treaty between x and y is of {@code type} or includes it. */
    public static boolean covers(final WorldState state, final Content content, final String x, final String y, final String type,
                                 final long day)
    {
        for (final Treaty t : between(state, x, y, day))
        {
            if (t.type.equals(type))
            {
                return true;
            }
            final TreatyDef def = content.treaties.get(t.type);
            if (def != null && def.includes.contains(type))
            {
                return true;
            }
        }
        return false;
    }

    /** Modifier reason of a running treaty: "colonynations.modifier.treaty|&lt;type&gt;". */
    /**
     * Whether {@code def} may be put forward at all: 01's treaties always; a module's own treaty (spec 10's declared
     * friendship, {@code TreatyDef.system}) only while its system runs.
     */
    public static boolean offered(final TreatyDef def)
    {
        return def != null && (def.system == null || com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.offers(def.system));
    }

    public static String signReason(final String type)
    {
        return SIGN_REASON + "|" + type;
    }

    public static String breakReason(final String type)
    {
        return BREAK_REASON + "|" + type;
    }

    public static ProposalEvaluator.Context context(final WorldState state, final Content content, final String x, final String y,
                                                    final long day, final Predicate<String> modLoaded, final double neediest,
                                                    final String ignoreType)
    {
        return new ProposalEvaluator.Context()
        {
            @Override
            public boolean hasTreaty(final String type)
            {
                // When renewing, the treaty itself does not count as "already active"; what it includes still does.
                return !type.equals(ignoreType) && covers(state, content, x, y, type, day);
            }

            @Override
            public boolean modLoaded(final String modId)
            {
                return modLoaded.test(modId);
            }

            @Override
            public double neediest()
            {
                return neediest;
            }

            @Override
            public boolean commonBalance()
            {
                return com.aexm.colonynations.power.strategy.StrategyEffects.commonBalance(state, x, y);
            }
        };
    }

    public static boolean onCooldown(final Relation r, final String type, final long day)
    {
        final Long last = r == null ? null : r.proposals.get(type);
        return last != null && day < last + PROPOSAL_COOLDOWN_DAYS;
    }

    public static long cooldownLeft(final Relation r, final String type, final long day)
    {
        final Long last = r == null ? null : r.proposals.get(type);
        return last == null ? 0 : Math.max(0, last + PROPOSAL_COOLDOWN_DAYS - day);
    }

    public static void refused(final Relation r, final String type, final long day)
    {
        r.proposals.put(type, day);
    }

    public static boolean canRenew(final TreatyDef def, final Treaty t, final long day)
    {
        return def.renewable && !def.permanent && t.expiresDay >= 0 && running(t, day) && t.expiresDay - day <= RENEW_WINDOW_DAYS;
    }

    // ------------------------------------------------------------------------------------------------ changes

    public static Treaty sign(final WorldState state, final Content content, final TreatyDef def, final String proposer, final String acceptor,
                              final long day, final int ledgerCap)
    {
        final Treaty t = new Treaty();
        t.id = state.newId("t");
        t.type = def.id;
        t.a = proposer;
        t.b = acceptor;
        t.signedDay = day;
        t.expiresDay = def.permanent ? -1 : day + Math.max(1, def.durationDays);
        if (def.subordinate)
        {
            // Balance of Power Phase 3c (docs/power/design.md section 14.1): the stronger side is the lord
            t.lord = Subordination.stronger(state, content, proposer, acceptor);
        }
        state.treaties.add(t);
        final Relation r = state.relationOrCreate(proposer, acceptor);
        Relations.addModifier(r, new OpinionModifier(signReason(def.id), def.signOpinion, day, t.expiresDay, OpinionModifier.Mode.FIXED));
        r.proposals.remove(def.id);
        state.log(new LedgerEntry(day, proposer, acceptor, "colonynations.ledger.signed",
            List.of(Ledger.treaty(def.id), Ledger.nation(proposer), Ledger.nation(acceptor), days(t))), ledgerCap);
        return t;
    }

    public static void renew(final WorldState state, final Content content, final Treaty t, final long day, final int ledgerCap)
    {
        final TreatyDef def = content.treaties.get(t.type);
        final int duration = def == null ? 60 : Math.max(1, def.durationDays);
        t.expiresDay = Math.max(t.expiresDay, day) + duration;
        final Relation r = state.relationOrCreate(t.a, t.b);
        Relations.addModifier(r, new OpinionModifier(signReason(t.type), def == null ? 0 : def.signOpinion, day, t.expiresDay,
            OpinionModifier.Mode.FIXED));
        kept(state, r, t);
        state.log(new LedgerEntry(day, t.a, t.b, "colonynations.ledger.renewed",
            List.of(Ledger.treaty(t.type), Ledger.nation(t.a), Ledger.nation(t.b), String.valueOf(t.expiresDay - day))), ledgerCap);
    }

    /** {@code breaker} ends {@code t} early. Returns BROKEN plus any treaties that lapse with it. */
    public static List<Change> breakTreaty(final WorldState state, final Content content, final Treaty t, final String breaker, final long day,
                                           final int ledgerCap)
    {
        final List<Change> out = new ArrayList<>();
        if (!state.treaties.remove(t))
        {
            return out;
        }
        final TreatyDef def = content.treaties.get(t.type);
        final Relation r = state.relationOrCreate(t.a, t.b);
        r.modifiers.removeIf(m -> m.reason.equals(signReason(t.type)));
        final double opinion = def == null ? -30 : def.breakOpinion;
        final double trust = def == null ? -25 : def.breakTrust;
        Relations.addModifier(r, new OpinionModifier(breakReason(t.type), opinion, day, day + BREAK_DECAY_DAYS, OpinionModifier.Mode.DECAY));
        Relations.agreementBroken(r, trust);
        // Spec 10 Phase 5 (docs/overhaul/design.md 8.3, 8.4): Reliability and the victim's grievance; nothing while off.
        // Before the counter, so a faction first rated here migrates from the counters as they stood (D-V78).
        com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.treatyBroken(state, content, t, breaker, day);
        final Nation n = state.nation(breaker);
        if (n != null)
        {
            n.treatiesBroken++;
        }
        final String other = breaker.equals(t.a) ? t.b : t.a;
        // Government Phase 4 (design 18.1): the other side now holds a casus belli against the breaker.
        com.aexm.colonynations.war.Wars.onTreatyBroken(state, content, breaker, other, day);
        state.log(new LedgerEntry(day, breaker, other, "colonynations.ledger.broken",
            List.of(Ledger.treaty(t.type), Ledger.nation(breaker), Ledger.nation(other))), ledgerCap);
        out.add(new Change(Kind.BROKEN, t, breaker));
        out.addAll(lapse(state, content, t.a, t.b, day, ledgerCap));
        return out;
    }

    /** The AI side ends {@code t} without penalty (relations soured). Returns WITHDRAWN plus lapsed dependents. */
    public static List<Change> withdraw(final WorldState state, final Content content, final Treaty t, final String by, final long day,
                                        final int ledgerCap)
    {
        final List<Change> out = new ArrayList<>();
        if (!state.treaties.remove(t))
        {
            return out;
        }
        state.relationOrCreate(t.a, t.b).modifiers.removeIf(m -> m.reason.equals(signReason(t.type)));
        final String other = by.equals(t.a) ? t.b : t.a;
        state.log(new LedgerEntry(day, by, other, "colonynations.ledger.withdrawn", List.of(Ledger.treaty(t.type), Ledger.nation(by))),
            ledgerCap);
        out.add(new Change(Kind.WITHDRAWN, t, by));
        out.addAll(lapse(state, content, t.a, t.b, day, ledgerCap));
        return out;
    }

    /** Ends every treaty whose last day has come. Returns EXPIRED plus lapsed dependents. */
    public static List<Change> expire(final WorldState state, final Content content, final long day, final int ledgerCap)
    {
        final List<Change> out = new ArrayList<>();
        for (final Treaty t : List.copyOf(state.treaties))
        {
            if (running(t, day))
            {
                continue;
            }
            state.treaties.remove(t);
            final Relation r = state.relationOrCreate(t.a, t.b);
            r.modifiers.removeIf(m -> m.reason.equals(signReason(t.type)));
            kept(state, r, t);
            state.log(new LedgerEntry(day, t.a, t.b, "colonynations.ledger.expired",
                List.of(Ledger.treaty(t.type), Ledger.nation(t.a), Ledger.nation(t.b))), ledgerCap);
            out.add(new Change(Kind.EXPIRED, t, null));
            out.addAll(lapse(state, content, t.a, t.b, day, ledgerCap));
        }
        return out;
    }

    /** Ends running treaties between x and y whose prerequisites are no longer covered (repeats for chains). */
    static List<Change> lapse(final WorldState state, final Content content, final String x, final String y, final long day, final int ledgerCap)
    {
        final List<Change> out = new ArrayList<>();
        boolean again = true;
        while (again)
        {
            again = false;
            for (final Treaty t : between(state, x, y, day))
            {
                final TreatyDef def = content.treaties.get(t.type);
                if (def == null)
                {
                    continue;
                }
                for (final String req : def.requiresTreaties)
                {
                    if (!covers(state, content, x, y, req, day))
                    {
                        state.treaties.remove(t);
                        state.relationOrCreate(x, y).modifiers.removeIf(m -> m.reason.equals(signReason(t.type)));
                        state.log(new LedgerEntry(day, t.a, t.b, "colonynations.ledger.lapsed",
                            List.of(Ledger.treaty(t.type), Ledger.treaty(req))), ledgerCap);
                        out.add(new Change(Kind.LAPSED, t, null));
                        again = true;
                        break;
                    }
                }
                if (again)
                {
                    break;
                }
            }
        }
        return out;
    }

    private static void kept(final WorldState state, final Relation r, final Treaty t)
    {
        Relations.agreementKept(r);
        // Spec 10 Phase 5 (docs/overhaul/design.md 8.3): a treaty kept to its end or renewed, Reliability +2 each side.
        com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.treatyKept(state, t);
        for (final String id : new String[] {t.a, t.b})
        {
            final Nation n = state.nation(id);
            if (n != null)
            {
                n.treatiesKept++;
            }
        }
    }

    private static String days(final Treaty t)
    {
        return t.expiresDay < 0 ? "-" : String.valueOf(t.expiresDay - t.signedDay);
    }
}
