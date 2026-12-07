package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.PowerService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Subordination;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.strategy.Strategy;
import com.aexm.colonynations.power.strategy.StrategyEffects;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Balance of Power Phase 3c in-game test (docs/power/roadmap.md, Phase 3c exit criteria): spec 04's two strategy tests
 * on the GameTest server, with the server's data and config, through the real dawn pipeline
 * ({@code PowerService.computeNow}: index, threats, strategies, effects), then the treaties of submission. Five AI
 * factions are put into the live save (abstract settlements far from everything, nothing is built):
 * <ol>
 *   <li>A weak Clan Chiefdom next to a strong hostile Monarchy that wants land: the threat is significant and the weak
 *       one bandwagons or seeks a protector (spec 04: "A weak faction next to a strong hostile one chooses Bandwagon or
 *       seeks a protector").</li>
 *   <li>The same, Honor-bound, whose ally is at war with the strong one: it does not bandwagon (blocked "honour"), and
 *       its alliance survives an AI decision (spec 04: "Honor-bound factions never break treaties to change
 *       strategy").</li>
 *   <li>Tribute: the stronger side is the lord, the payer's terms are positive while it bandwagons, 5% of its funds
 *       (at most 20) is paid 30 days on.</li>
 *   <li>Vassalage: the Hegemon may demand it; the peace term makes the weak one a vassal (its tribute treaty ends), no
 *       war between them; a strong vassal revolts unless it keeps its word, and the lord gains a casus belli.</li>
 * </ol>
 * "Next to" is pinned at proximity 0.7 for these pairs through {@link PowerService#testProximity} (the worked example's
 * value, design 12.2), so the result does not hang on terrain sampling; the territory module's proximity has its own
 * GameTest. Everything added is removed again and the id counter restored. Lines starting with
 * {@code [colonynations-test] power} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerStrategyGameTests
{
    private static final int X = 72_000;
    private static final int Z = 95_000;
    private static final double NEXT_TO = 0.7;

    private PowerStrategyGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] power: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    /** An AI faction of {@code towns} abstract towns of {@code population}, no traits, a goal. */
    private static Nation ai(final WorldState state, final Content content, final String id, final String government, final int towns,
                             final int population, final int x, final List<String> added, final List<String> townIds)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler of " + id;
        final CultureDef c = content.cultures.get(n.culture);
        Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 11L, state.day, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.goal = "none";
        n.goal2 = null;
        final int level = population > 10 ? 3 : 1;
        for (int i = 0; i < towns; i++)
        {
            final Settlement s = new Settlement();
            s.id = id + "_s" + i;
            s.nation = id;
            s.name = id + " " + i;
            s.x = x + i * 64;
            s.z = Z;
            s.population = population;
            s.defense = population > 10 ? 5 : 1;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack", "guardtower", "barracks"))
            {
                s.buildings.add(new BuildingRecord(b, level));
            }
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
            townIds.add(s.id);
        }
        n.capital = n.settlements.get(0);
        state.nations.put(id, n);
        added.add(id);
        return n;
    }

    private static void hostile(final WorldState state, final String a, final String b)
    {
        final Relation r = state.relationOrCreate(a, b);
        r.base = -80;
        r.trust = 10;
    }

    private static String fmt(final double v)
    {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_power")
    public static void aWeakNeighbourBandwagonsAndTheHonourBoundKeepTheirWord(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.government() && NationsConfig.POWER.get() && NationsConfig.POWER_THREAT.get() && NationsConfig.POWER_STRATEGIES.get()
            && NationsConfig.POWER_STRATEGY_EFFECTS.get() && NationsConfig.POWER_VASSALS.get(), "a Balance of Power switch is off in the server config");
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long nextId = state.nextId;
        final long day = state.day;
        final int cap = NationsConfig.LEDGER_SIZE.get();
        final AiDiplomacy.Settings ai = new AiDiplomacy.Settings(NationsConfig.AGGRESSIVENESS.get(), NationsConfig.AI_DECISION_MULTIPLIER.get(), false,
            cap, DiplomacyService::modLoaded);
        final List<String> added = new ArrayList<>();
        final List<String> towns = new ArrayList<>();
        try
        {
            final Nation strong = ai(state, content, "cnpow_strong", "monarchy", 6, 80, X, added, towns);
            strong.goal = "territorial_expansion";
            final Nation weak = ai(state, content, "cnpow_weak", "clan_chiefdom", 1, 3, X + 400, added, towns);
            hostile(state, weak.id, strong.id);
            final Nation hegemon = ai(state, content, "cnpow_hegemon", "monarchy", 6, 80, X + 4_000, added, towns);
            hegemon.goal = "territorial_expansion";
            final Nation honour = ai(state, content, "cnpow_honour", "clan_chiefdom", 1, 3, X + 4_400, added, towns);
            honour.gov.traits.add("honor_bound");
            final Nation ally = ai(state, content, "cnpow_ally", "polis", 1, 20, X + 4_800, added, towns);
            check(Wars.keepsWord(content, honour) && !Wars.keepsWord(content, weak), "honor_bound does not make a government keep its word");
            hostile(state, honour.id, hegemon.id);
            hostile(state, ally.id, hegemon.id);
            state.relationOrCreate(honour.id, ally.id).base = 60;
            final Treaty alliance = Treaties.sign(state, content, content.treaties.get("alliance"), honour.id, ally.id, day, cap);
            final War war = new War();
            war.id = "cnpow_war";
            war.attacker = hegemon.id;
            war.defender = ally.id;
            war.startDay = day;
            state.wars.add(war);
            final Set<String> near = Set.of(strong.id + "|" + weak.id, hegemon.id + "|" + honour.id, hegemon.id + "|" + ally.id, honour.id + "|" + ally.id);
            PowerService.testProximity = (a, b) -> near.contains(a + "|" + b) || near.contains(b + "|" + a) ? NEXT_TO : null;

            // 1. The weak neighbour.
            final int ranked = svc.power().computeNow(day);
            check(ranked >= added.size(), "Balance of Power ranked " + ranked + " factions");
            final ThreatRecord t = state.threats.get(ThreatRecord.key(weak.id, strong.id));
            check(t != null && t.level >= 1, "the strong hostile neighbour is no significant threat to the weak one: " + (t == null ? "no record"
                : "threat " + t.threat + ", level " + t.level));
            final StrategyRecord rec = state.strategies.get(StrategyRecord.key(weak.id, strong.id));
            check(rec != null, "the weak faction chose no strategy toward its strong hostile neighbour");
            final boolean bandwagon = rec.strategy() == Strategy.BANDWAGON;
            check(bandwagon || rec.strategy() == Strategy.BALANCE && rec.protector, "the weak faction chose " + rec.strategy + " (protector "
                + rec.protector + "), scores " + rec.scores);
            note("weak next to strong: BoP " + fmt(state.power.get(weak.id).bop) + " vs " + fmt(state.power.get(strong.id).bop) + "; threat "
                + fmt(t.threat) + " (level " + t.level + ": power " + fmt(t.power) + ", proximity " + fmt(t.proximity) + ", offense " + fmt(t.offense)
                + ", intent " + fmt(t.intent) + " " + t.reasons + ") -> " + rec.strategy + (rec.protector ? " seeking a protector" : "") + ", scores "
                + rec.scores);

            // 2. The Honor-bound one.
            final StrategyRecord h = state.strategies.get(StrategyRecord.key(honour.id, hegemon.id));
            check(h != null && h.strategy() != Strategy.BANDWAGON && h.blocked.contains("bandwagon:honour"),
                "the Honor-bound faction: " + (h == null ? "no strategy" : h.strategy + ", blocked " + h.blocked));
            AiDiplomacy.decideNow(state, content, honour, day, ai, new SplittableRandom(7));
            check(state.treaties.contains(alliance) && Treaties.running(alliance, day) && honour.treatiesBroken == 0,
                "the Honor-bound faction broke its alliance to change strategy");
            note("honour-bound next to a hegemon at war with its ally: " + h.strategy + (h.protector ? " seeking a protector" : "") + ", blocked "
                + h.blocked + "; the alliance holds after an AI decision");

            // 3. Tribute (the server's treaty data).
            final TreatyDef tribute = content.treaties.get(Subordination.TRIBUTE);
            final TreatyDef vassal = content.treaties.get(Subordination.VASSAL);
            check(tribute != null && tribute.subordinate && vassal != null && vassal.subordinate && !vassal.proposable,
                "the treaties of submission are missing from the data");
            check(Subordination.enabled, "treaties of submission are off");
            final ProposalEvaluator.Result payer = AiDiplomacy.value(state, content, weak, strong, tribute, null, day, ai);
            final ProposalEvaluator.Result lord = AiDiplomacy.value(state, content, strong, weak, tribute, null, day, ai);
            check(lord.terms() > 0 && (!bandwagon || payer.terms() > 0), "tribute terms: payer " + payer.terms() + ", lord " + lord.terms());
            final Treaty paid = Treaties.sign(state, content, tribute, weak.id, strong.id, day, cap);
            check(strong.id.equals(paid.lord) && Subordination.pays(state, content, weak.id, strong.id, day), "the lord is " + paid.lord);
            Treasury.income(state, weak, 200, day, com.aexm.colonynations.economy.treasury.Category.ADMIN);
            final double before = strong.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
            final double funds = Treasury.funds(state, weak, day + 30);
            final List<Treaty> others = new ArrayList<>(state.treaties.stream().filter(x -> !added.contains(x.a) && !added.contains(x.b)).toList());
            state.treaties.removeAll(others); // other tests' treaties keep their own dawn
            Subordination.Day d;
            try
            {
                d = Subordination.day(state, content, day + 30, cap);
            }
            finally
            {
                state.treaties.addAll(others);
            }
            final double due = Math.round(Math.min(tribute.tributeMax, funds * tribute.tributeShare) * 100) / 100.0;
            check(d.payments().size() == 1 && d.payments().get(0).payer().equals(weak.id) && Math.abs(d.payments().get(0).paid() - due) < 0.011,
                "tribute after 30 days: " + d.payments() + ", expected " + due + " of " + funds);
            check(Math.abs(strong.treasury.getOrDefault(Treasury.CURRENCY, 0.0) - before - due) < 0.011, "the lord's treasury went from " + before
                + " to " + strong.treasury.get(Treasury.CURRENCY));
            note("tribute: payer terms " + fmt(payer.terms()) + " (bandwagons " + bandwagon + "), lord terms " + fmt(lord.terms()) + "; lord "
                + paid.lord + "; day 30 paid " + due + " of funds " + funds);

            // 4. Vassalage.
            check(StrategyEffects.hegemonicToward(state, strong.id, weak.id), "the strong faction is not Hegemonic toward the weak one: "
                + state.strategies.get(StrategyRecord.key(strong.id, weak.id)));
            check(Wars.goalsFor(content, null).contains(Wars.VASSALIZATION), "vassalization needs a casus belli");
            final String refused = Wars.submissionRefused(state, content, strong, weak, Wars.VASSALIZATION, day);
            check(refused == null, "the Hegemon may not demand vassalage: " + refused);
            Wars.applyTerm(state, content, Subordination.VASSAL, strong, weak, day + 31, cap);
            check(strong.id.equals(Subordination.lordOf(state, weak.id, day + 31)), "the peace term made no vassal: lord " + Subordination.lordOf(state,
                weak.id, day + 31));
            check(!state.treaties.contains(paid), "the tribute treaty runs beside the vassal treaty");
            final Wars.Settings cfg = NationsConfig.warSettings();
            final Wars.Settings ws = new Wars.Settings(true, cfg.truceDays(), cfg.declareThreshold(), cfg.maxWarDays(), Integer.MAX_VALUE,
                cfg.warDistance(), cfg.battleInterval(), cfg.ledgerCap());
            final String lordWar = Wars.check(state, content, strong, weak, null, "tribute", day + 31, ws, null);
            final String vassalWar = Wars.check(state, content, weak, strong, null, "tribute", day + 31, ws, null);
            check("vassal".equals(lordWar) && "vassal".equals(vassalWar), "war between lord and vassal: " + lordWar + " / " + vassalWar);
            // the Honor-bound faction swears fealty too; both vassals grow as strong as their lords
            Subordination.submit(state, content, vassal, hegemon, honour, day + 31, cap);
            state.power.get(weak.id).bop = state.power.get(strong.id).bop;
            state.power.get(honour.id).bop = state.power.get(hegemon.id).bop;
            others.clear();
            others.addAll(state.treaties.stream().filter(x -> !added.contains(x.a) && !added.contains(x.b)).toList());
            state.treaties.removeAll(others);
            try
            {
                d = Subordination.day(state, content, day + 32, cap);
            }
            finally
            {
                state.treaties.addAll(others);
            }
            check(d.revolts().equals(List.of(weak.id)), "revolts: " + d.revolts());
            check(Subordination.lordOf(state, weak.id, day + 32) == null && Wars.hasCasusBelli(state, strong.id, weak.id, "broken_treaty", day + 32),
                "the revolt did not end the vassal treaty or give the lord a casus belli");
            check(hegemon.id.equals(Subordination.lordOf(state, honour.id, day + 32)), "the Honor-bound vassal broke its oath");
            note("vassalage: Hegemonic -> demand allowed; peace term -> vassal, tribute treaty replaced, no war between them (" + lordWar
                + "); at equal strength the plain vassal revolts (lord gains broken_treaty), the Honor-bound one keeps its oath");
        }
        finally
        {
            PowerService.testProximity = null;
            state.wars.removeIf(w -> added.contains(w.attacker) || added.contains(w.defender));
            state.grievances.removeIf(g -> added.contains(g.holder) || added.contains(g.target));
            state.treaties.removeIf(x -> added.contains(x.a) || added.contains(x.b));
            state.relations.values().removeIf(x -> added.contains(x.a) || added.contains(x.b));
            state.threats.values().removeIf(x -> added.contains(x.observer) || added.contains(x.source));
            state.strategies.values().removeIf(x -> added.contains(x.observer) || added.contains(x.target));
            state.coalitions.removeIf(c -> added.contains(c.target) || c.members.stream().anyMatch(added::contains));
            for (final String id : added)
            {
                state.nations.remove(id);
                state.power.remove(id);
                state.ledgers.remove(id);
            }
            towns.forEach(state.settlements::remove);
            state.nextId = nextId;
            svc.markDirty();
        }
        helper.succeed();
    }
}
