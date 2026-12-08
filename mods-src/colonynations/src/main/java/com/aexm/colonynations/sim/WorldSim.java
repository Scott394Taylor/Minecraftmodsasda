package com.aexm.colonynations.sim;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.PersonalityDef;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.List;
import java.util.Objects;

/**
 * Pure simulation entry points used by the server scheduler and by the soak test. Catches up missed days
 * (server was off, or a settlement was skipped) up to {@code maxCatchUpDays} at once.
 */
public final class WorldSim
{
    private WorldSim()
    {
    }

    /** Settlements the abstract economy runs for: AI-owned, not ruins, not currently awake. */
    public static boolean simulated(final Settlement s, final boolean awake)
    {
        return !s.playerOwned && s.state != SettlementState.RUIN && s.state != SettlementState.MATERIALIZING && !awake;
    }

    /**
     * Simulates one settlement up to {@code state.day}. Returns the reports of the days run (possibly empty).
     */
    public static List<DayReport> catchUp(final WorldState state, final Content content, final Settlement s, final int maxCatchUpDays)
    {
        final Nation nation = state.nation(s.nation);
        final CultureDef culture = nation == null ? null : content.cultures.get(nation.culture);
        final List<PersonalityDef> traits = nation == null ? List.of()
            : nation.personalities.stream().map(content.personalities::get).filter(Objects::nonNull).toList();
        final java.util.Map<String, Double> needs = com.aexm.colonynations.faction.Goals.needWeights(content, nation);
        // Balance of Power Phase 3b (docs/power/design.md section 13.4): armament raises the defence need.
        needs.computeIfPresent("defense", (k, v) -> v * com.aexm.colonynations.power.strategy.StrategyEffects.needFactor(content, nation));
        final BuildPlanner planner = new BuildPlanner(content, traits, needs).government(nation == null ? null : nation.government)
            .firstHut(com.aexm.colonynations.outpost.Outposts.firstHut(state, content, s, nation == null ? null : nation.government))
            // Spec 10 site tiers (docs/overhaul/design.md 3.3): -1 while regions are off.
            .siteCap(com.aexm.colonynations.overhaul.tier.SiteTiers.capNow(content, state, s));
        final java.util.ArrayList<DayReport> reports = new java.util.ArrayList<>();
        if (s.lastSimDay < 0)
        {
            s.lastSimDay = state.day;
            return reports;
        }
        long days = state.day - s.lastSimDay;
        days = Math.min(days, maxCatchUpDays);
        // Finished joint projects built with this town (Phase 5, docs/14): morale on the morale target, defense on top.
        final GovState gov = nation == null ? null : nation.gov;
        // Government Phase 2: the faction's policies (docs/government/design.md section 11).
        // Government Phase 3: the ministers' effectiveness and the council's focus (design section 16).
        // Government Phase 6 part 2: lasting effects of government events (design section 22).
        // Religion Phase 2b (docs/religion/design.md section 15.3): the state religion's customs kept today (the day's
        // calendar stands for every day of a catch-up).
        final com.aexm.colonynations.religion.Customs.TownMods rites = com.aexm.colonynations.religion.Customs.townMods(state, content, nation, s, state.day);
        final double morale = com.aexm.colonynations.project.Projects.townBonus(state, content, s.id, "morale") + Policies.effect(content, gov, "morale")
            + Ministries.effect(gov, "morale") + com.aexm.colonynations.government.GovEvents.effect(gov, "morale")
            + Institutions.town(content, nation, s, "morale", state.day) + rites.morale()
            // Emerald Economy Phase 3a (docs/economy/design.md 10.3): purchasing power at the dawn's prices.
            + (com.aexm.colonynations.economy.EconomySettings.get().enabled() ? s.economyMorale : 0);
        // Government Phase 6 (design section 21): a revolution's disorder lowers output for 30 days.
        // Government Phase 7 part 3c (design section 27): the faction's institutions (estates, flood, mines, arsenal, ...).
        // Capitals (spec 08 section 2.1, docs/capitals/design.md 5.1): the capital grows faster (x capitalGrowthBonus);
        // other towns keep exactly the institutions' growth term.
        final double ownGrowth = Institutions.town(content, nation, s, "growth", state.day);
        final double capitalFactor = com.aexm.colonynations.capital.Capitals.growthFactor(nation, s, com.aexm.colonynations.capital.Capitals.settings);
        // Spec 10 governors (docs/overhaul/design.md 6.2): Growth x 1.15 in a governed province (half in one governed town).
        final double growthFactor = capitalFactor * com.aexm.colonynations.overhaul.order.Governors.factor(state, s,
            com.aexm.colonynations.overhaul.order.Governors.Spec.GROWTH, com.aexm.colonynations.overhaul.order.Governors.GROWTH)
            // Provincial Decrees (design 7.1): growth terms (Muster x 0.9, Settlers with Free Years x 1.3, ...).
            * com.aexm.colonynations.overhaul.decree.Decrees.factor(state, s, com.aexm.colonynations.overhaul.decree.Decrees.GROWTH);
        final double growth = growthFactor == 1.0 ? ownGrowth : (1 + ownGrowth) * growthFactor - 1;
        final double production = Policies.effect(content, gov, "production") + Ministries.effect(gov, "production")
            + com.aexm.colonynations.government.Reforms.output(gov, state.day) + com.aexm.colonynations.government.GovEvents.effect(gov, "production")
            + Institutions.town(content, nation, s, "production", state.day) + rites.production();
        // Spec 10 Public Order (docs/overhaul/design.md 5.3): output x m, m = 1 + min(0, PO) / 200, 0 while a rebellion
        // stops it; 1 with the module off.
        // Governors (design 6.2): Economy x 1.10 on the same output.
        final double orderFactor = com.aexm.colonynations.overhaul.order.PublicOrder.outputFactor(state, s)
            * com.aexm.colonynations.overhaul.order.Governors.factor(state, s, com.aexm.colonynations.overhaul.order.Governors.Spec.ECONOMY,
                com.aexm.colonynations.overhaul.order.Governors.ECONOMY)
            // Provincial Decrees (design 7.1): output terms (Keep the Peace x 0.95, ...).
            * com.aexm.colonynations.overhaul.decree.Decrees.factor(state, s, com.aexm.colonynations.overhaul.decree.Decrees.OUTPUT);
        final Economy.Mods mods = new Economy.Mods(orderFactor == 1.0 ? production : (1 + production) * orderFactor - 1,
            Policies.effect(content, gov, "build") + Ministries.effect(gov, "build") + Institutions.town(content, nation, s, "build", state.day)
                // Provincial Decrees (design 7.1): construction terms (Public Works +0.20, ...).
                + com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.BUILD),
            Policies.effect(content, gov, "consumption") + Ministries.effect(gov, "consumption")
                + Institutions.town(content, nation, s, "consumption", state.day) + rites.consumption(),
            growth);
        final double defense = com.aexm.colonynations.project.Projects.townBonus(state, content, s.id, "defense") + Ministries.effect(gov, "defense");
        // Commanderies: a share of the town's own building defence on top (design section 27).
        final double ownDefence = Institutions.town(content, nation, s, "defence", state.day)
            // Spec 10 governors (docs/overhaul/design.md 6.2): Military x 1.20 on the town's building defence.
            + com.aexm.colonynations.overhaul.order.Governors.MILITARY
                * com.aexm.colonynations.overhaul.order.Governors.share(state, s, com.aexm.colonynations.overhaul.order.Governors.Spec.MILITARY)
            // Provincial Decrees part 2 (design 7.2): defence terms (the Ship Levy +0.25 by water).
            + com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.DEFENCE);
        // Provincial Decrees part 2 (design 7.2): timber and ore output terms (Afforestation +0.20, Lease the Urbura -0.20).
        final double woodTerm = com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.OUTPUT_WOOD);
        final double oreTerm = com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.OUTPUT_ORE);
        // Government Phase 7 (design section 23.3): captives at documented work add to the capital's output of one resource.
        final com.aexm.colonynations.settlement.Resource work = com.aexm.colonynations.war.Captives.work(content, nation);
        final double labour = com.aexm.colonynations.war.Captives.labourShare(state, content, nation, s);
        // Capitals Phase 5 (docs/capitals/design.md 7.3): the core buildings standing here (mine, farms, craft, garrison, calendar).
        final java.util.Map<String, Double> core = com.aexm.colonynations.capital.CoreDay.town(state, content, s.id);
        // Spec 10 Phase 3 part 5 (docs/overhaul/design.md 3.4): a walled AI capital's site tier, read once a catch-up.
        final boolean outpostWall = s.kind != null || state.outposts.containsKey(s.id);
        final com.aexm.colonynations.overhaul.tier.SiteTiers.Tier wallTier = outpostWall
            || !com.aexm.colonynations.overhaul.tier.SiteTiers.settings.enabled() ? null
            : com.aexm.colonynations.overhaul.tier.SiteTiers.tierNow(state, s);
        final boolean capitalWall = !outpostWall && (wallTier != null || state.overhaul.walls.containsKey(s.id));
        for (long i = 0; i < days && s.state != SettlementState.RUIN; i++)
        {
            reports.add(Economy.simulateDay(s, content, culture, planner, morale, mods));
            // Provincial Decrees (design 7.1): food days added (Grain Distribution) or drawn (Veitsla, Mit'a Turn); part 2
            // (7.2): famine relief (Reserve Rice, Open the Storehouses).
            if (!state.overhaul.decrees.isEmpty())
            {
                com.aexm.colonynations.overhaul.decree.Decrees.feed(state, s, Economy.consumption(s).getOrDefault(
                    com.aexm.colonynations.settlement.Resource.FOOD, 0.0));
            }
            // Part 2 (design 7.2): the day's timber or ore output x (1 + term), added to or taken from the stock.
            if (woodTerm != 0 || oreTerm != 0)
            {
                final java.util.Map<com.aexm.colonynations.settlement.Resource, Double> made = Economy.production(s, content, culture);
                for (final com.aexm.colonynations.settlement.Resource r : java.util.List.of(com.aexm.colonynations.settlement.Resource.WOOD,
                    com.aexm.colonynations.settlement.Resource.ORE))
                {
                    final double term = r == com.aexm.colonynations.settlement.Resource.WOOD ? woodTerm : oreTerm;
                    if (term != 0)
                    {
                        final double add = made.getOrDefault(r, 0.0) * Economy.moraleFactor(s.morale) * orderFactor * term;
                        s.setStock(r, com.aexm.colonynations.util.MathUtil.round2(
                            Math.max(0, Math.min(Economy.storageCap(s), s.stock(r) + add))));
                    }
                }
            }
            s.defense = s.defense * (1 + ownDefence) + defense;
            // Outposts Phase 2b part 2 (docs/outposts/design.md 7.6 to 7.8): an AI outpost raises and builds its wall; its
            // defense rating adds to the settlement's defense, which Wars.power reads.
            // Phase 5a (design 9.4): a settlement chartered from an outpost keeps its record and its wall's term.
            if (outpostWall)
            {
                s.defense = com.aexm.colonynations.util.MathUtil.round2(s.defense
                    + com.aexm.colonynations.outpost.WallDay.day(state, content, nation, s, state.day - days + i + 1));
            }
            // Spec 10 Phase 3 part 5 (docs/overhaul/design.md 3.4): an AI capital of either kind raises and builds its wall
            // from Town size; a town that stops being one keeps the rating of what stands.
            else if (capitalWall)
            {
                s.defense = com.aexm.colonynations.util.MathUtil.round2(s.defense
                    + com.aexm.colonynations.overhaul.tier.CapitalWalls.day(state, content, nation, s, wallTier, state.day - days + i + 1,
                        com.aexm.colonynations.overhaul.OverhaulClock.day()));
            }
            if (!core.isEmpty())
            {
                coreDay(s, content, culture, core);
            }
            if (work != null && labour > 0)
            {
                final double add = Economy.production(s, content, culture).getOrDefault(work, 0.0) * Economy.moraleFactor(s.morale) * labour
                    * orderFactor;
                s.setStock(work, com.aexm.colonynations.util.MathUtil.round2(Math.min(Economy.storageCap(s), s.stock(work) + add)));
            }
        }
        s.lastSimDay = state.day;
        return reports;
    }

    /**
     * Capitals Phase 5 (docs/capitals/design.md 7.3): one day of the core buildings in a simulated town: the capital's
     * defence + k (Garrison Fortress), {@code out.<resource>} units into its stock (mine, agricultural works, craft
     * quarter) and the calendar's share of its food output (Observatory), within the storage cap.
     */
    public static void coreDay(final Settlement s, final Content content, final CultureDef culture, final java.util.Map<String, Double> core)
    {
        s.defense = com.aexm.colonynations.util.MathUtil.round2(s.defense + core.getOrDefault("defense", 0.0));
        final double cap = Economy.storageCap(s);
        for (final java.util.Map.Entry<String, Double> e : core.entrySet())
        {
            final com.aexm.colonynations.settlement.Resource r = e.getKey().startsWith("out.")
                ? com.aexm.colonynations.settlement.Resource.byId(e.getKey().substring(4)) : null;
            if (r != null)
            {
                s.setStock(r, com.aexm.colonynations.util.MathUtil.round2(Math.min(Math.max(cap, s.stock(r)), s.stock(r) + e.getValue())));
            }
        }
        final double calendar = core.getOrDefault("farmOut", 0.0);
        if (calendar > 0)
        {
            final com.aexm.colonynations.settlement.Resource food = com.aexm.colonynations.settlement.Resource.FOOD;
            final double add = Economy.production(s, content, culture).getOrDefault(food, 0.0) * Economy.moraleFactor(s.morale) * calendar;
            s.setStock(food, com.aexm.colonynations.util.MathUtil.round2(Math.min(Math.max(cap, s.stock(food)), s.stock(food) + add)));
        }
    }
}
