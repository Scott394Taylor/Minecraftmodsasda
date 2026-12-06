package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Names;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.Map;
import java.util.SplittableRandom;

/**
 * Succession per government type (spec 01 section 1.4, Phase 2; docs/government/design.md section 13). Pure.
 * <p>
 * Who rules next follows the government's historical model (the succession rule in its data, sourced in the
 * Historical Basis). How much a succession shakes Stability and Legitimacy is game balance, not a historical claim.
 * <pre>
 *   rule                    heir  contest  contested S / L   orderly S / L   no heir S / L   outcome when orderly
 *   hereditary              yes   10%      -10 / -10         -2 /  0         -15 / -15       heir
 *   hereditary_ceremonial   yes    5%      -10 / -10         -2 / +5         -15 / -10       heir_confirmed
 *   thing_confirmed         no    30%       -8 /  -5          0 / +5                          thing_confirmed
 *   elected_yearly          no     -                          0 / +5                          elected
 *   elected_life            no     -                         -3 / +5                          elected
 *   tanistry                yes   30%      -10 /  -5         -2 /  0         -15 / -10       heir
 *   dual_mode, Divine       yes   15%      -10 / -10         -2 /  0         -15 / -15       heir
 *   dual_mode, Council      no     -                          0 / -3                          council_choice
 *   chapter_election        no     -                          0 / +5                          elected
 *   council_election        no     -                          0 / +3                          elected
 *   open_dynastic           no    always   -10 /  0                                           (princes)
 * </pre>
 * A contested succession puts the heir on the throne half the time and a rival the other half. A Holy Lordship
 * under Divine Kingship that is in crisis (Stability below 25) when its ruler dies turns to Council Rule. An
 * open-dynastic contest is resolved without any killing: rival princes are set aside (spec 01: never an NPC action).
 */
public final class Successions
{
    public static final int HEIR_DAYS = 10;
    public static final double CRISIS_STABILITY = 25;
    public static final double REELECT_LEGITIMACY = 3;
    public static final String DIVINE = "divine_kingship";
    public static final String COUNCIL = "council_rule";

    /** One rule's numbers; see the table above. */
    public record Rule(boolean heir, double contest, double contestedS, double contestedL, double orderlyS, double orderlyL, double noHeirS,
                       double noHeirL, String orderly)
    {
    }

    public static final Map<String, Rule> RULES = Map.ofEntries(
        Map.entry("hereditary", new Rule(true, 0.10, -10, -10, -2, 0, -15, -15, "heir")),
        Map.entry("hereditary_ceremonial", new Rule(true, 0.05, -10, -10, -2, 5, -15, -10, "heir_confirmed")),
        Map.entry("thing_confirmed", new Rule(false, 0.30, -8, -5, 0, 5, 0, 0, "thing_confirmed")),
        Map.entry("elected_yearly", new Rule(false, 0, 0, 0, 0, 5, 0, 0, "elected")),
        Map.entry("elected_life", new Rule(false, 0, 0, 0, -3, 5, 0, 0, "elected")),
        Map.entry("tanistry", new Rule(true, 0.30, -10, -5, -2, 0, -15, -10, "heir")),
        Map.entry(DIVINE, new Rule(true, 0.15, -10, -10, -2, 0, -15, -15, "heir")),
        Map.entry(COUNCIL, new Rule(false, 0, 0, 0, 0, -3, 0, 0, "council_choice")),
        Map.entry("chapter_election", new Rule(false, 0, 0, 0, 0, 5, 0, 0, "elected")),
        Map.entry("council_election", new Rule(false, 0, 0, 0, 0, 3, 0, 0, "elected")),
        Map.entry("open_dynastic", new Rule(false, 1.0, -10, 0, 0, 0, 0, 0, "princes")));

    /** What a succession decided: outcome id, the new ruler's name when it is the heir (else null), the shocks. */
    public record Outcome(String id, String heirName, double stability, double legitimacy)
    {
    }

    private Successions()
    {
    }

    /** The government's succession rule id, with the Holy Lordship's current mode in place of "dual_mode". */
    public static String ruleId(final Content content, final Nation n)
    {
        final GovernmentDef def = content.governments.get(n.government);
        final String id = def == null || def.succession == null ? "hereditary" : def.succession;
        if ("dual_mode".equals(id))
        {
            return n.gov != null && COUNCIL.equals(n.gov.mode) ? COUNCIL : DIVINE;
        }
        return id;
    }

    public static Rule rule(final Content content, final Nation n)
    {
        return RULES.getOrDefault(ruleId(content, n), RULES.get("hereditary"));
    }

    /** Decides a succession (before the new ruler is made). Switches a Holy Lordship in crisis to Council Rule. */
    public static Outcome decide(final Content content, final Nation n, final long day, final SplittableRandom rng)
    {
        final GovState st = n.gov;
        if (st != null && DIVINE.equals(ruleId(content, n)) && "dual_mode".equals(content.governments.get(n.government).succession)
            && st.stability < CRISIS_STABILITY)
        {
            st.mode = COUNCIL;
        }
        final Rule r = rule(content, n);
        final String heir = st == null ? null : st.heir;
        if (r.heir() && heir == null)
        {
            return new Outcome("no_heir", null, r.noHeirS(), r.noHeirL());
        }
        if (r.contest() > 0 && rng.nextDouble() < r.contest())
        {
            final boolean heirWins = heir != null && rng.nextBoolean();
            return new Outcome("open_dynastic".equals(ruleId(content, n)) ? "princes" : "contested", heirWins ? heir : null, r.contestedS(),
                r.contestedL());
        }
        return new Outcome(r.orderly(), r.heir() ? heir : null, r.orderlyS(), r.orderlyL());
    }

    /** After the new ruler is in place: the shocks, a fresh heir slot, the record. */
    public static void apply(final Nation n, final Outcome o, final long day)
    {
        final GovState st = n.gov;
        if (st != null)
        {
            GovStats.shock(st, "stability", o.stability());
            GovStats.shock(st, "legitimacy", o.legitimacy());
            st.heir = null;
            st.heirSince = -1;
            st.lastSuccession = o.id();
            st.electedDay = day;
        }
        Factions.record(n, day, FactionEvent.SUCCESSION, n.leaderName, o.id());
    }

    /** Rulers of heir-based rules name an heir {@link #HEIR_DAYS} days into their reign. Returns true when one was named. */
    public static boolean designateHeir(final Content content, final Nation n, final long day, final SplittableRandom rng)
    {
        final GovState st = n.gov;
        if (st == null || st.heir != null || !rule(content, n).heir() || day - Math.max(0, n.leaderSince) < HEIR_DAYS)
        {
            return false;
        }
        final CultureDef culture = content.cultures.get(n.culture);
        final NameList names = culture == null ? null : content.nameLists.get(culture.names);
        String name = names == null ? null : Names.leader(names, rng);
        for (int i = 0; i < 4 && name != null && name.equals(n.leaderName); i++)
        {
            name = Names.leader(names, rng);
        }
        if (name == null)
        {
            return false;
        }
        st.heir = name;
        st.heirSince = day;
        Factions.record(n, day, FactionEvent.HEIR, name, null);
        return true;
    }

    /** Polis: the generals face election every {@code electionDays} days. */
    public static boolean electionDue(final Content content, final Nation n, final long day, final int electionDays)
    {
        if (n.gov == null || !"elected_yearly".equals(ruleId(content, n)))
        {
            return false;
        }
        final long last = Math.max(n.leaderSince, n.gov.electedDay);
        return day - Math.max(0, last) >= electionDays;
    }

    /** Chance the leading general is elected again: clamp(0.25 + support / 200 + (legitimacy - 50) / 200, 0.1, 0.9). */
    public static double reelection(final GovState st)
    {
        final double support = st.support < 0 ? 50 : st.support;
        return MathUtil.clamp(0.25 + support / 200.0 + (st.legitimacy - 50) / 200.0, 0.1, 0.9);
    }

    /** The incumbent is elected again: Legitimacy +3, recorded. */
    public static void reelected(final Nation n, final long day)
    {
        GovStats.shock(n.gov, "legitimacy", REELECT_LEGITIMACY);
        n.gov.electedDay = day;
        n.gov.lastSuccession = "reelected";
        Factions.record(n, day, FactionEvent.SUCCESSION, n.leaderName, "reelected");
    }

    /** Popular Support of an AI faction: population-weighted mean morale of its living settlements (50 without any). */
    public static double aiSupport(final WorldState state, final Nation n)
    {
        double sum = 0;
        double pop = 0;
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s == null)
            {
                continue;
            }
            final double w = Math.max(1, s.population);
            sum += s.morale * w;
            pop += w;
        }
        return pop == 0 ? 50 : sum / pop;
    }
}
