package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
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

/**
 * Government Phase 4 in-game test (docs/government/roadmap.md, Phase 4 exit criterion "war declaration respects truces
 * and honour rules"). Four AI factions and one player faction are put into the live save (abstract settlements far
 * from everything, nothing is built). In one server tick, with the server config's war settings (steps 1 and 2 without
 * the world-wide war limit; step 3 through {@code WarService.declare} with the config as it is):
 * <ol>
 *   <li>An honor-bound government cannot declare without a casus belli, nor while a treaty binds it; with a casus
 *       belli and no treaty it can.</li>
 *   <li>After a white peace a truce runs: neither side can declare again until it ends.</li>
 *   <li>A government that is not honor-bound may declare through a treaty: the treaty is broken and the victim gains a
 *       casus belli.</li>
 *   <li>With the default config no war involves a player's faction (Phase 5: {@code againstPlayers} is off by
 *       default); the war state survives a save round trip.</li>
 * </ol>
 * Everything added is removed again and the id counter restored, so later tests see the world as before.
 * Lines starting with {@code [colonynations-test] war} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WarGameTests
{
    private WarGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] war: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static Nation ai(final WorldState state, final Content content, final String id, final int x, final List<String> added)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Ruler of " + id;
        final CultureDef c = content.cultures.get(n.culture);
        Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 7L, state.day, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        final Settlement s = new Settlement();
        s.id = id + "_s";
        s.nation = id;
        s.name = id + " Hall";
        s.x = x;
        s.z = 90_000;
        s.population = 10;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        state.settlements.put(s.id, s);
        added.add(id);
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_war")
    public static void warDeclarationRespectsTrucesAndHonour(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.government(), "the government module is off");
        final Wars.Settings cfg = NationsConfig.warSettings();
        check(cfg.enabled(), "war is off in the server config");
        // The server config's rules, without the world-wide war limit (other tests' AI factions may be at war).
        final Wars.Settings s = new Wars.Settings(cfg.enabled(), cfg.truceDays(), cfg.declareThreshold(), cfg.maxWarDays(), Integer.MAX_VALUE,
            cfg.warDistance(), cfg.battleInterval(), cfg.ledgerCap());
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long nextId = state.nextId;
        final long day = state.day;
        final List<String> added = new ArrayList<>();
        try
        {
            final Nation honour = ai(state, content, "cnwar_honour", 60_000, added);
            honour.gov.traits.add("honor_bound");
            final Nation target = ai(state, content, "cnwar_target", 61_000, added);
            final Nation plain = ai(state, content, "cnwar_plain", 62_000, added);
            final Nation victim = ai(state, content, "cnwar_victim", 63_000, added);
            final Nation player = ai(state, content, "cnwar_player", 64_000, added);
            player.kind = NationKind.PLAYER;
            check(Wars.honourBound(content, honour), "the honor_bound trait does not make the government honor-bound");

            // 1. Honour.
            String r = Wars.declare(state, content, honour, target, null, "tribute", day, s, (k, a, b) -> true).refused();
            check("honour_no_cb".equals(r), "an honor-bound government declared without a casus belli: " + r);
            Wars.addGrievance(state, content, honour.id, target.id, "raid", day);
            final Treaty pact = Treaties.sign(state, content, content.treaties.get("non_aggression"), honour.id, target.id, day, s.ledgerCap());
            r = Wars.declare(state, content, honour, target, "raid", "tribute", day, s, (k, a, b) -> true).refused();
            check("honour_treaty".equals(r), "an honor-bound government broke a treaty to go to war: " + r);
            check(state.treaties.contains(pact), "the treaty was broken although the war was refused");
            Treaties.withdraw(state, content, pact, target.id, day, s.ledgerCap());
            final Wars.Declaration ok = Wars.declare(state, content, honour, target, "raid", "tribute", day, s, (k, a, b) -> true);
            check(ok.refused() == null && ok.war() != null, "a justified war without a treaty was refused: " + ok.refused());
            check(Wars.atWar(state, honour.id, target.id), "no war recorded");
            note("honour: no casus belli -> honour_no_cb; treaty -> honour_treaty; casus belli and no treaty -> war " + ok.war().id);

            // 2. Truce after a white peace.
            Wars.makePeace(state, content, ok.war(), Wars.WHITE_PEACE, null, day, s);
            check(!Wars.atWar(state, honour.id, target.id), "the war did not end");
            Wars.addGrievance(state, content, honour.id, target.id, "raid", day);
            r = Wars.declare(state, content, honour, target, "raid", "tribute", day + 1, s, (k, a, b) -> true).refused();
            check("truce".equals(r), "a war was declared during the truce: " + r);
            r = Wars.declare(state, content, target, honour, null, "tribute", day + s.truceDays() - 1, s, (k, a, b) -> true).refused();
            check("truce".equals(r), "the truce does not bind the other side: " + r);
            r = Wars.check(state, content, honour, target, "raid", "tribute", day + s.truceDays(), s, (k, a, b) -> true);
            check(r == null, "the truce did not end after " + s.truceDays() + " days: " + r);
            note("truce: refused until day " + (day + s.truceDays()) + ", allowed after");

            // 3. A government that is not honor-bound breaks the treaty. This one goes through the server's own path
            // (WarService.declare: server config, HostilityEvent on the event bus, WarDeclaredEvent, news).
            Treaties.sign(state, content, content.treaties.get("trade_agreement"), plain.id, victim.id, day, s.ledgerCap());
            r = svc.wars().declare(plain, victim, null, "humiliation");
            check(r == null, "a plain government could not declare: " + r + " (running wars " + Wars.running(state).size() + ")");
            check(Wars.atWar(state, plain.id, victim.id), "WarService recorded no war");
            check(Treaties.between(state, plain.id, victim.id, day).isEmpty(), "the treaty survived the declaration");
            check(Wars.hasCasusBelli(state, victim.id, plain.id, "broken_treaty", day), "the victim holds no casus belli");
            note("plain: declared through a trade agreement by WarService, treaty broken, victim holds broken_treaty");

            // 4. Players, the hostility hook and the save.
            r = Wars.check(state, content, plain, player, null, "tribute", day, s, (k, a, b) -> true);
            check("players_off".equals(r), "with the default config a war on a player faction was allowed: " + r);
            r = Wars.check(state, content, target, victim, null, "tribute", day, s, (k, a, b) -> false);
            check("cancelled".equals(r), "the hostility hook could not stop a war: " + r);
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
            final War w = Wars.war(back, plain.id, victim.id);
            check(w != null && "humiliation".equals(w.goal), "the war did not survive a save round trip");
            check(back.relation(honour.id, target.id).truceUntil == day + s.truceDays(), "the truce did not survive a save round trip");
            note("players (default config): refused; hostility hook: refused; save round trip kept the war and the truce");
        }
        finally
        {
            state.wars.removeIf(w -> added.contains(w.attacker) || added.contains(w.defender));
            state.grievances.removeIf(g -> added.contains(g.holder) || added.contains(g.target));
            state.treaties.removeIf(t -> added.contains(t.a) || added.contains(t.b));
            state.relations.values().removeIf(x -> added.contains(x.a) || added.contains(x.b));
            for (final String id : added)
            {
                state.nations.remove(id);
                state.settlements.remove(id + "_s");
                state.ledgers.remove(id);
            }
            state.nextId = nextId;
            svc.markDirty();
        }
        helper.succeed();
    }
}
