package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Government Phase 7 part 3c (spec 01 section 1.5; docs/government/design.md section 27): the 33 institutions the audit
 * of part 3b found without a rule of their own, and Divine Kingship's battles. Pure. Each rule belongs to an institution id in the government data, so
 * it acts for every government that lists it (a reform that changes the government changes the rules). Which
 * institutions a model had, and what they did, is in the Historical Basis; every number here is game balance.
 * <pre>
 *   stat targets (all factions)  skald, poet: Legitimacy +2 x E(spiritual seat); skald: Influence +0.1 x E a day
 *                                status order, Council of Ten: Stability +2; inspectors: Authority +2
 *                                subordinate lords: Authority -3; mining court: Stability +2 while Mining Freedom is adopted
 *   simulated towns (AI)         demesne labour, church estates: capital output +5%; timar: other towns' output -5%
 *                                flood measure: river towns' output + flood(year), flood in [-15%, +15%]
 *                                ore depletion: output -1% per 30 days since the government began or the last drainage
 *                                works, at most -15%; arsenal: building +10%; quipu-keeper: food use -5%
 *                                subordinate lords: other towns' morale +5; almonry: morale +5 in famine or below 40
 *                                metics: growth +10% and a residence tax of 0.002 emeralds a person a day (AI)
 *                                commanderies: defence x 1.25
 *   war strength                 retinue x 1.1 while the capital eats (x 0.9 in famine); ship levy +5% per coastal
 *                                settlement (at most +20%); status order x 1.05; hired companies x 1.2 on a day they are
 *                                paid (0.5 emeralds a day at war, AI); rice assessment: a town's levy x
 *                                clamp(0.5 + 0.5 x food produced / food needed, 0.75, 1.25); timar: other towns x 1.1
 *   council                      baronial council: heavy taxes and conscription never by decree; Great Council: no decree
 *                                at all (policies and reforms); sortition: AI ministers' skills 5..95 instead of 15..75
 *   AI days                      royal progress every 30 days: the lowest-morale simulated town +10 morale, Legitimacy +1
 *                                nome governors (from the capital) and storehouses (from the best-stocked town): a town
 *                                in famine gets min(25% of the donor's food, 3 days of its need)
 *                                feud compensation, brehon judges: on review days a grievance over a border clash, an
 *                                insult or a raid between AI factions is settled for 10 emeralds (opinion +5, 30 days)
 *                                cattle wealth: on review days, chance 0.25 per Unfriendly or Hostile AI neighbour at peace
 *                                of a cattle raid: min(20, 10% of their capital's food), opinion -5, a raid grievance
 *                                poet: each enemy at war has Legitimacy -2 (satire) while the war runs
 *   elsewhere                    assembly: an AI Polis with Popular Support below 40 declares no war and signs no treaty
 *                                Council of Ten: half of the risings against it are uncovered before they start
 *                                Divine Kingship: Legitimacy +3 per battle won, -3 per battle lost
 *                                inspectors: the corruption scandal event is half as likely
 *                                relay runners: envoys to the faction travel as on a trade road
 *                                closed ports: a Shogunate trades only with factions that hold a trade agreement with it
 * </pre>
 */
public final class Institutions
{
    // ---------------------------------------------------------------------------------------------- institution ids
    public static final String ROYAL_PROGRESS = "royal_progress";
    public static final String BARONIAL_COUNCIL = "baronial_council";
    public static final String DEMESNE_LABOUR = "demesne_labour";
    public static final String RETINUE = "retinue";
    public static final String SHIP_LEVY = "ship_levy";
    public static final String SKALD = "skald";
    public static final String FEUD_COMPENSATION = "feud_compensation";
    public static final String RICE_ASSESSMENT = "rice_assessment";
    public static final String CLOSED_PORTS = "closed_ports";
    public static final String STATUS_ORDER = "status_order";
    public static final String NOME_GOVERNORS = "nome_governors";
    public static final String FLOOD_MEASURE = "flood_measure";
    public static final String STOREHOUSE_NETWORK = "storehouse_network";
    public static final String RELAY_RUNNERS = "relay_runners";
    public static final String QUIPU_KEEPER = "quipu_keeper";
    public static final String INSPECTORS = "inspectors";
    public static final String ASSEMBLY = "assembly";
    public static final String SORTITION = "sortition";
    public static final String METICS = "metics";
    public static final String GREAT_COUNCIL = "great_council";
    public static final String COUNCIL_OF_TEN = "council_of_ten";
    public static final String ARSENAL = "arsenal";
    public static final String HIRED_COMPANIES = "hired_companies";
    public static final String BREHON_JUDGES = "brehon_judges";
    public static final String POET = "poet";
    public static final String CATTLE_WEALTH = "cattle_wealth";
    public static final String DIVINE_KINGSHIP = "divine_kingship";
    public static final String SUBORDINATE_LORDS = "subordinate_lords";
    public static final String CHURCH_ESTATES = "church_estates";
    public static final String ALMONRY = "almonry";
    public static final String MINING_COURT = "mining_court";
    public static final String ORE_DEPLETION = "ore_depletion";
    public static final String COMMANDERIES = "commanderies";
    public static final String TIMAR = "timar";

    /** Every institution with a rule here (33 new in part 3c, and Divine Kingship's battles); the UI explains each. */
    public static final List<String> RULES = List.of(ROYAL_PROGRESS, BARONIAL_COUNCIL, DEMESNE_LABOUR, RETINUE, SHIP_LEVY, SKALD,
        FEUD_COMPENSATION, RICE_ASSESSMENT, CLOSED_PORTS, STATUS_ORDER, NOME_GOVERNORS, FLOOD_MEASURE, STOREHOUSE_NETWORK, RELAY_RUNNERS,
        QUIPU_KEEPER, INSPECTORS, ASSEMBLY, SORTITION, METICS, GREAT_COUNCIL, COUNCIL_OF_TEN, ARSENAL, HIRED_COMPANIES, BREHON_JUDGES, POET,
        CATTLE_WEALTH, DIVINE_KINGSHIP, SUBORDINATE_LORDS, CHURCH_ESTATES, ALMONRY, MINING_COURT, ORE_DEPLETION, COMMANDERIES, TIMAR);

    // ---------------------------------------------------------------------------------------------- numbers (balance)
    public static final double PRAISE_LEGITIMACY = 2;
    public static final double SKALD_INFLUENCE = 0.1;
    public static final double ORDER_STABILITY = 2;
    public static final double INSPECTORS_AUTHORITY = 2;
    public static final double LORDS_AUTHORITY = -3;
    public static final double MINING_COURT_STABILITY = 2;
    public static final String MINING_FREEDOM_POLICY = "mining_freedom";
    public static final double ESTATE_OUTPUT = 0.05;
    public static final double TIMAR_OUTPUT = -0.05;
    public static final double FLOOD_RANGE = 0.15;
    public static final int YEAR_DAYS = 120;
    public static final double DEPLETION_STEP = 0.01;
    public static final int DEPLETION_DAYS = 30;
    public static final double DEPLETION_MAX = 0.15;
    public static final double ARSENAL_BUILD = 0.10;
    public static final double QUIPU_CONSUMPTION = -0.05;
    public static final double LORDS_MORALE = 5;
    public static final double ALMS_MORALE = 5;
    public static final double ALMS_BELOW = 40;
    public static final double METIC_GROWTH = 0.10;
    public static final double METIC_TAX = 0.002;
    public static final double COMMANDERY_DEFENCE = 0.25;
    public static final double RETINUE_FED = 1.1;
    public static final double RETINUE_HUNGRY = 0.9;
    public static final double SHIP_LEVY_PER_COAST = 0.05;
    public static final double SHIP_LEVY_MAX = 0.20;
    public static final double ORDER_WAR = 1.05;
    public static final double COMPANIES_WAR = 1.2;
    public static final double COMPANIES_PAY = 0.5;
    public static final double LEVY_MIN = 0.75;
    public static final double LEVY_MAX = 1.25;
    public static final double TIMAR_POWER = 1.1;
    public static final double RELAY_SPEED = 1.5;
    public static final double RELAY_RISK = 0.25;
    public static final int MIN_SKILL_BY_LOT = 5;
    public static final int MAX_SKILL_BY_LOT = 95;
    public static final Set<String> BARONS_CONSENT = Set.of("heavy_taxes", "conscription");
    public static final int PROGRESS_DAYS = 30;
    public static final double PROGRESS_MORALE = 10;
    public static final double PROGRESS_LEGITIMACY = 1;
    public static final double RELIEF_SHARE = 0.25;
    public static final double RELIEF_DAYS = 3;
    public static final double COMPENSATION = 10;
    public static final double COMPENSATION_OPINION = 5;
    public static final int OPINION_DAYS = 30;
    public static final Set<String> COMPENSABLE = Set.of("border_dispute", "insult", "raid");
    public static final double CATTLE_CHANCE = 0.25;
    public static final double CATTLE_SHARE = 0.10;
    public static final double CATTLE_MAX = 20;
    public static final double CATTLE_OPINION = -5;
    public static final double SATIRE = -2;
    public static final String SATIRE_SOURCE = "poet_satire";
    public static final double ASSEMBLY_SUPPORT = 40;
    public static final double PLOT_UNCOVERED = 0.5;
    public static final double VICTORY_LEGITIMACY = 3;
    public static final double CORRUPTION_WEIGHT = 0.5;
    public static final String CORRUPTION_EVENT = "corruption_scandal";
    /** History and news id shared by feud compensation and the brehon judges. */
    public static final String COMPENSATION_ID = "compensation";
    public static final String COMPENSATION_REASON = "colonynations.modifier.compensation";
    public static final String CATTLE_REASON = "colonynations.modifier.cattle_raid";
    private static final long CATTLE_SALT = 0xCA771EL;
    private static final long FLOOD_SALT = 0xF100DL;

    /** Config {@code government.institutions.enabled}: switches every rule in this class off. */
    public static volatile boolean active = true;

    private Institutions()
    {
    }

    /** Whether {@code n}'s government lists institution {@code id} (and the rules are switched on). */
    public static boolean has(final Content content, final Nation n, final String id)
    {
        if (!active || n == null || n.government == null || content == null)
        {
            return false;
        }
        final GovernmentDef g = content.governments.get(n.government);
        if (g == null || g.institutions == null)
        {
            return false;
        }
        for (final GovernmentDef.Institution i : g.institutions)
        {
            if (id.equals(i.id) && !"waits".equals(i.status))
            {
                return true;
            }
        }
        return false;
    }

    /** Same, for a government definition (envoys know the receiver's government only). */
    public static boolean has(final GovernmentDef g, final String id)
    {
        if (!active || g == null || g.institutions == null)
        {
            return false;
        }
        return g.institutions.stream().anyMatch(i -> id.equals(i.id) && !"waits".equals(i.status));
    }

    // ---------------------------------------------------------------------------------------------- stat targets

    /** What the institutions add to the target of {@code stat} (stability, legitimacy, authority, warSupport). */
    public static double stat(final Content content, final Nation n, final String stat)
    {
        final GovState st = n.gov;
        if (st == null)
        {
            return 0;
        }
        double v = 0;
        switch (stat)
        {
            case "legitimacy" -> {
                final double e = Ministries.e(st, Council.SPIRITUAL);
                if (has(content, n, SKALD))
                {
                    v += PRAISE_LEGITIMACY * e;
                }
                if (has(content, n, POET))
                {
                    v += PRAISE_LEGITIMACY * e;
                }
            }
            case "stability" -> {
                if (has(content, n, STATUS_ORDER))
                {
                    v += ORDER_STABILITY;
                }
                if (has(content, n, COUNCIL_OF_TEN))
                {
                    v += ORDER_STABILITY;
                }
                if (has(content, n, MINING_COURT) && st.policies.contains(MINING_FREEDOM_POLICY))
                {
                    v += MINING_COURT_STABILITY;
                }
            }
            case "authority" -> {
                if (has(content, n, INSPECTORS))
                {
                    v += INSPECTORS_AUTHORITY;
                }
                if (has(content, n, SUBORDINATE_LORDS))
                {
                    v += LORDS_AUTHORITY;
                }
            }
            default -> {
            }
        }
        return v;
    }

    /** Influence a day the institutions add (the skald's praise). */
    public static double influence(final Content content, final Nation n)
    {
        return n.gov != null && has(content, n, SKALD) ? SKALD_INFLUENCE * Ministries.e(n.gov, Council.SPIRITUAL) : 0;
    }

    // ---------------------------------------------------------------------------------------------- simulated towns

    /** This year's flood for the faction: uniform in [-0.15, 0.15], the same all year (a year is 120 days here). */
    public static double flood(final Nation n, final long day)
    {
        final long year = Math.floorDiv(day, YEAR_DAYS);
        final SplittableRandom r = new SplittableRandom(Rng.mix((n.id == null ? 0 : n.id.hashCode()) * 0x9E3779B97F4A7C15L ^ year * 131 ^ FLOOD_SALT));
        return MathUtil.round2(-FLOOD_RANGE + 2 * FLOOD_RANGE * r.nextDouble());
    }

    /** Output lost to flooded and thinning mines: 1% per 30 days since the government began or the last drainage. */
    public static double depletion(final GovState st, final long day)
    {
        final long start = Math.max(st.since, st.drainedDay);
        final long steps = Math.max(0, day - start) / DEPLETION_DAYS;
        return Math.min(DEPLETION_MAX, MathUtil.round2(steps * DEPLETION_STEP));
    }

    /**
     * What the institutions add to one simulated town of {@code n}: "production", "build", "consumption" and
     * "growth" are fractions added to 1; "morale" is points on the morale target; "defence" is the share of the
     * town's own building defence added on top.
     */
    public static double town(final Content content, final Nation n, final Settlement s, final String key, final long day)
    {
        if (n == null || n.gov == null || s == null)
        {
            return 0;
        }
        final boolean capital = s.id != null && s.id.equals(n.capital);
        double v = 0;
        switch (key)
        {
            case "production" -> {
                if (capital && has(content, n, DEMESNE_LABOUR))
                {
                    v += ESTATE_OUTPUT;
                }
                if (capital && has(content, n, CHURCH_ESTATES))
                {
                    v += ESTATE_OUTPUT;
                }
                if (!capital && has(content, n, TIMAR))
                {
                    v += TIMAR_OUTPUT;
                }
                if (has(content, n, FLOOD_MEASURE) && s.terrain != null && s.terrain.contains("riverine"))
                {
                    v += flood(n, day);
                }
                if (has(content, n, ORE_DEPLETION))
                {
                    v -= depletion(n.gov, day);
                }
            }
            case "build" -> v += has(content, n, ARSENAL) ? ARSENAL_BUILD : 0;
            case "consumption" -> v += has(content, n, QUIPU_KEEPER) ? QUIPU_CONSUMPTION : 0;
            case "growth" -> v += has(content, n, METICS) ? METIC_GROWTH : 0;
            case "defence" -> v += has(content, n, COMMANDERIES) ? COMMANDERY_DEFENCE : 0;
            case "morale" -> {
                if (!capital && has(content, n, SUBORDINATE_LORDS))
                {
                    v += LORDS_MORALE;
                }
                if (has(content, n, ALMONRY) && (s.famineDays > 0 || s.morale < ALMS_BELOW))
                {
                    v += ALMS_MORALE;
                }
            }
            default -> {
            }
        }
        return v;
    }

    // ---------------------------------------------------------------------------------------------- war

    /** A town's levy under the rice assessment: clamp(0.5 + 0.5 x food produced / food needed, 0.75, 1.25); 1 unknown. */
    public static double levy(final Settlement s)
    {
        final double need = s.lastNeed.getOrDefault(Resource.FOOD.id(), 0.0);
        if (need <= 0)
        {
            return 1;
        }
        final double produced = need + s.lastSurplus.getOrDefault(Resource.FOOD.id(), 0.0);
        return MathUtil.clamp(0.5 + 0.5 * Math.max(0, produced) / need, LEVY_MIN, LEVY_MAX);
    }

    /** What the institutions do to one settlement's power in war (rice assessment, timar, temple exemption). */
    public static double power(final Content content, final Nation n, final Settlement s)
    {
        double f = 1;
        if (has(content, n, RICE_ASSESSMENT))
        {
            f *= levy(s);
        }
        if (has(content, n, TIMAR) && !(s.id != null && s.id.equals(n.capital)))
        {
            f *= TIMAR_POWER;
        }
        // Religion Phase 2b part 2 (spec 07, docs/religion/design.md 16.5): the temple exemption keeps the clergy out of the levy.
        f *= com.aexm.colonynations.religion.Temples.levyFactor(content, n, s);
        return f;
    }

    /** What the institutions do to the faction's whole strength (retinue, ship levy, status order, hired companies). */
    public static double war(final WorldState state, final Content content, final Nation n, final long day)
    {
        double f = 1;
        if (has(content, n, RETINUE))
        {
            final Settlement cap = state.settlement(n.capital);
            f *= cap != null && cap.famineDays > 0 ? RETINUE_HUNGRY : RETINUE_FED;
        }
        if (has(content, n, SHIP_LEVY))
        {
            int coastal = 0;
            for (final Settlement s : Factions.holdings(state, n))
            {
                if (s.terrain != null && (s.terrain.contains("coastal") || s.terrain.contains("island")))
                {
                    coastal++;
                }
            }
            f *= 1 + Math.min(SHIP_LEVY_MAX, SHIP_LEVY_PER_COAST * coastal);
        }
        if (has(content, n, STATUS_ORDER))
        {
            f *= ORDER_WAR;
        }
        if (has(content, n, HIRED_COMPANIES) && n.gov != null && n.gov.companiesPaidDay >= day - 1 && n.gov.companiesPaidDay >= 0)
        {
            f *= COMPANIES_WAR;
        }
        return f;
    }

    /** Divine Kingship: a battle won or lost moves the ruler's Legitimacy (+3 / -3). */
    public static void battle(final Content content, final Nation winner, final Nation loser)
    {
        for (final Nation n : new Nation[] {winner, loser})
        {
            if (n != null && n.gov != null && has(content, n, DIVINE_KINGSHIP) && Successions.DIVINE.equals(Successions.ruleId(content, n)))
            {
                GovStats.shock(n.gov, "legitimacy", n == winner ? VICTORY_LEGITIMACY : -VICTORY_LEGITIMACY);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- council

    /** Whether the leader may decree {@code policy} (null = a reform): never under the Great Council, nor heavy taxes or
     * conscription under the baronial council. */
    public static boolean decreeAllowed(final Content content, final Nation n, final String policy)
    {
        if (has(content, n, GREAT_COUNCIL))
        {
            return false;
        }
        return policy == null || !BARONS_CONSENT.contains(policy) || !has(content, n, BARONIAL_COUNCIL);
    }

    /** An AI Polis whose Popular Support is below 40: the Assembly votes down war and treaties. */
    public static boolean assemblyRefuses(final Content content, final Nation n)
    {
        return n != null && n.isAi() && n.gov != null && has(content, n, ASSEMBLY) && n.gov.support < ASSEMBLY_SUPPORT;
    }

    /** Relay runners: an envoy's route at least as fast and safe as a trade road (speed x 1.5, risk x 0.25). */
    public static com.aexm.colonynations.trade.Caravans.Route relay(final com.aexm.colonynations.trade.Caravans.Route route)
    {
        return new com.aexm.colonynations.trade.Caravans.Route(Math.max(route.speed(), RELAY_SPEED), Math.min(route.risk(), RELAY_RISK),
            route.distance());
    }

    /** A Shogunate with closed ports trades only with a faction that holds a trade agreement with it. */
    public static boolean portsClosed(final Content content, final Nation n, final boolean tradeAgreement)
    {
        return !tradeAgreement && has(content, n, CLOSED_PORTS);
    }

    // ---------------------------------------------------------------------------------------------- AI days

    /** Something an institution did that the faction history keeps. */
    public record Done(Nation n, String institution, String other, double amount)
    {
    }

    /** One day of the institutions for one faction: the poet's satire for every faction, the rest for AI factions only. */
    public static List<Done> day(final WorldState state, final Content content, final Nation n, final long day)
    {
        final List<Done> out = new ArrayList<>();
        if (!active || n.gov == null || n.ended())
        {
            return out;
        }
        satire(state, content, n, day);
        if (!n.isAi())
        {
            return out;
        }
        if (has(content, n, ROYAL_PROGRESS) && Math.floorMod(day + (n.id == null ? 0 : n.id.hashCode()), PROGRESS_DAYS) == 0)
        {
            progress(state, n, day, out);
        }
        if (has(content, n, NOME_GOVERNORS) || has(content, n, STOREHOUSE_NETWORK))
        {
            relief(state, n, has(content, n, STOREHOUSE_NETWORK), out);
        }
        if (has(content, n, HIRED_COMPANIES) && Wars.atWar(state, n.id))
        {
            if (Treasury.upkeep(state, n, COMPANIES_PAY, day, com.aexm.colonynations.economy.treasury.Category.COMPANIES) >= COMPANIES_PAY - 1e-9)
            {
                n.gov.companiesPaidDay = day;
            }
        }
        if (has(content, n, METICS))
        {
            double people = 0;
            for (final Settlement s : Factions.holdings(state, n))
            {
                people += simulated(s) ? Math.max(0, s.population) : 0;
            }
            Treasury.income(state, n, MathUtil.round2(people * METIC_TAX), day, com.aexm.colonynations.economy.treasury.Category.TAX);
        }
        if (GovernmentDay.reviewDay(n, day))
        {
            if (has(content, n, FEUD_COMPENSATION) || has(content, n, BREHON_JUDGES))
            {
                compensation(state, n, day, out);
            }
            if (has(content, n, CATTLE_WEALTH))
            {
                cattle(state, content, n, day, out);
            }
        }
        return out;
    }

    /** Towns the abstract economy runs: AI-owned and standing (their stocks are the model's). */
    static boolean simulated(final Settlement s)
    {
        return !s.playerOwned && (s.state == SettlementState.ABSTRACT || s.state == SettlementState.REAL);
    }

    /** The poet's satire: while a faction with a poet is at war, each enemy's Legitimacy target is 2 lower. */
    static void satire(final WorldState state, final Content content, final Nation n, final long day)
    {
        if (!has(content, n, POET))
        {
            return;
        }
        for (final War w : Wars.wars(state, n.id))
        {
            if (!w.running())
            {
                continue;
            }
            final Nation enemy = state.nation(n.id.equals(w.attacker) ? w.defender : w.attacker);
            if (enemy == null || enemy.gov == null)
            {
                continue;
            }
            final String source = SATIRE_SOURCE + ":" + n.id;
            enemy.gov.mods.removeIf(m -> source.equals(m.source));
            enemy.gov.mods.add(new GovEvents.Mod("legitimacy", SATIRE, day + 2, source));
        }
    }

    static void progress(final WorldState state, final Nation n, final long day, final List<Done> out)
    {
        Settlement low = null;
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (simulated(s) && (low == null || s.morale < low.morale))
            {
                low = s;
            }
        }
        if (low == null)
        {
            return;
        }
        low.morale = MathUtil.round2(Math.min(100, low.morale + PROGRESS_MORALE));
        GovStats.shock(n.gov, "legitimacy", PROGRESS_LEGITIMACY);
        Factions.record(n, day, FactionEvent.INSTITUTION, ROYAL_PROGRESS, low.name);
        out.add(new Done(n, ROYAL_PROGRESS, low.name, PROGRESS_MORALE));
    }

    /** Famine relief: from the capital (nome governors) or from the best-stocked town (storehouses). */
    static void relief(final WorldState state, final Nation n, final boolean network, final List<Done> out)
    {
        final List<Settlement> towns = new ArrayList<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (simulated(s))
            {
                towns.add(s);
            }
        }
        for (final Settlement hungry : towns)
        {
            if (hungry.famineDays <= 0)
            {
                continue;
            }
            Settlement donor = null;
            for (final Settlement s : towns)
            {
                if (s == hungry || s.famineDays > 0 || !network && !s.id.equals(n.capital))
                {
                    continue;
                }
                if (donor == null || s.stock(Resource.FOOD) > donor.stock(Resource.FOOD))
                {
                    donor = s;
                }
            }
            if (donor == null)
            {
                continue;
            }
            final double need = hungry.lastNeed.getOrDefault(Resource.FOOD.id(), 1.0);
            final double moved = MathUtil.round2(Math.min(donor.stock(Resource.FOOD) * RELIEF_SHARE, Math.max(1, need) * RELIEF_DAYS));
            if (moved <= 0)
            {
                continue;
            }
            donor.setStock(Resource.FOOD, MathUtil.round2(donor.stock(Resource.FOOD) - moved));
            hungry.setStock(Resource.FOOD, MathUtil.round2(hungry.stock(Resource.FOOD) + moved));
            out.add(new Done(n, network ? STOREHOUSE_NETWORK : NOME_GOVERNORS, hungry.name, moved));
        }
    }

    /** Feud compensation and brehon judges: a border clash, insult or raid between AI factions settled by payment. */
    static void compensation(final WorldState state, final Nation n, final long day, final List<Done> out)
    {
        for (final Grievance g : List.copyOf(state.grievances))
        {
            if (!COMPENSABLE.contains(g.casusBelli) || g.until < day || !(n.id.equals(g.holder) || n.id.equals(g.target)))
            {
                continue;
            }
            final Nation holder = state.nation(g.holder);
            final Nation offender = state.nation(g.target);
            if (holder == null || offender == null || !holder.isAi() || !offender.isAi() || holder.ended() || offender.ended()
                || Wars.atWar(state, holder.id, offender.id) || Treasury.funds(state, offender, day) < COMPENSATION)
            {
                continue;
            }
            final double paid = Treasury.pay(state, offender, com.aexm.colonynations.economy.treasury.Account.faction(holder.id), COMPENSATION, day,
                com.aexm.colonynations.economy.treasury.Category.COMPENSATION);
            state.grievances.remove(g);
            Relations.addModifier(state.relationOrCreate(holder.id, offender.id),
                new OpinionModifier(COMPENSATION_REASON, COMPENSATION_OPINION, day, day + OPINION_DAYS, OpinionModifier.Mode.DECAY));
            final String other = n == holder ? offender.name : holder.name;
            Factions.record(n, day, FactionEvent.INSTITUTION, COMPENSATION_ID, other);
            out.add(new Done(n, COMPENSATION_ID, other, paid));
        }
    }

    /** Cattle raids: low-level hostility against an Unfriendly or Hostile AI neighbour at peace. */
    static void cattle(final WorldState state, final Content content, final Nation n, final long day, final List<Done> out)
    {
        final Settlement home = state.settlement(n.capital);
        if (home == null || !simulated(home))
        {
            return;
        }
        final SplittableRandom r = GovernmentDay.rng(n, day, CATTLE_SALT);
        for (final Relation rel : List.copyOf(state.relations.values()))
        {
            if (!n.id.equals(rel.a) && !n.id.equals(rel.b))
            {
                continue;
            }
            final Nation other = state.nation(rel.other(n.id));
            if (other == null || other.ended() || !other.isAi() || Wars.atWar(state, n.id, other.id)
                || Relations.standing(rel, day).ordinal() > Standing.UNFRIENDLY.ordinal())
            {
                continue;
            }
            final Settlement theirs = state.settlement(other.capital);
            if (theirs == null || !simulated(theirs) || r.nextDouble() >= CATTLE_CHANCE)
            {
                continue;
            }
            final double taken = MathUtil.round2(Math.min(CATTLE_MAX, theirs.stock(Resource.FOOD) * CATTLE_SHARE));
            if (taken <= 0)
            {
                continue;
            }
            theirs.setStock(Resource.FOOD, MathUtil.round2(theirs.stock(Resource.FOOD) - taken));
            home.setStock(Resource.FOOD, MathUtil.round2(home.stock(Resource.FOOD) + taken));
            Relations.addModifier(rel, new OpinionModifier(CATTLE_REASON, CATTLE_OPINION, day, day + OPINION_DAYS, OpinionModifier.Mode.DECAY));
            Wars.onIncident(state, content, n.id, other.id, "raid_blamed", day);
            Factions.record(n, day, FactionEvent.INSTITUTION, CATTLE_WEALTH, other.name);
            out.add(new Done(n, CATTLE_WEALTH, other.name, taken));
        }
    }
}
