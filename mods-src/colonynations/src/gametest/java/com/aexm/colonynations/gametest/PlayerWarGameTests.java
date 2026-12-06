package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.WarService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Demand;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Government Phase 5 in-game test (docs/government/roadmap.md, Phase 5 exit criteria; spec 01 deliverable 9 "No
 * player block damage with default config"). A real MineColonies colony is made for a {@link QuietPlayer}, whose
 * faction meets two AI factions (abstract settlements, nothing built). In one server tick:
 * <ol>
 *   <li>With the default config no war involves the player's faction, and the War Room says so.</li>
 *   <li>With {@code againstPlayers} on, the AI's war review sends an ultimatum, never a declaration; the War Room shows
 *       Meet and Refuse; a player who is not the Sovereign cannot answer; the Sovereign refuses and the AI declares.</li>
 *   <li>A war raid with MineColonies' default config (its raiders break blocks and doors) is settled without raiders:
 *       no MineColonies raid starts, not one block around the colony changes, no citizen is lost.</li>
 *   <li>The War Room offers the peace composer; a forged answer to an offer that does not exist is refused; the
 *       Sovereign's white peace is accepted by the AI.</li>
 *   <li>The Sovereign declares war on the second AI faction from the War Room; switching {@code againstPlayers} off
 *       ends that war in a white peace.</li>
 * </ol>
 * Everything added is removed again, the config value restored and the id counter restored. Lines starting with
 * {@code [colonynations-test] playerwar} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerWarGameTests
{
    private static final int X = 160_000;
    private static final int Z = 9000;

    private PlayerWarGameTests()
    {
    }

    private enum Stage
    {
        RUN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        final List<String> added = new ArrayList<>();
        IColony colony;
        Stage stage = Stage.RUN;
        String failure;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] playerwar: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            if (stage != Stage.RUN)
            {
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            final WorldState state = svc.state();
            final long nextId = state.nextId;
            final boolean was = NationsConfig.WAR_AGAINST_PLAYERS.get();
            String pf = null;
            try
            {
                pf = war(svc);
                stage = Stage.DONE;
                note("PASSED");
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] playerwar threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            finally
            {
                NationsConfig.WAR_AGAINST_PLAYERS.set(was);
                cleanUp(svc, state, nextId, pf);
            }
        }

        private Nation ai(final WorldState state, final Content content, final String id, final int x)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 7L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            n.gov.warSupport = 60;
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.population = 10;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(id, n);
            state.settlements.put(s.id, s);
            added.add(id);
            return n;
        }

        private static String key(final Component c)
        {
            return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
        }

        private static boolean hasAction(final FactionDetailViewPayload d, final String action)
        {
            return d.rows().stream().anyMatch(r -> r.action().equals(action));
        }

        private static boolean hasText(final FactionDetailViewPayload d, final String key)
        {
            return d.rows().stream().anyMatch(r -> key.equals(key(r.text())));
        }

        /** Every block state around the colony centre, as one number (block states are shared instances). */
        private long blocks(final BlockPos c)
        {
            long h = 17;
            for (final BlockPos p : BlockPos.betweenClosed(c.offset(-12, -3, -12), c.offset(12, 10, 12)))
            {
                h = h * 31 + System.identityHashCode(level.getBlockState(p));
            }
            return h;
        }

        private String war(final NationsService svc)
        {
            check(NationsConfig.government() && svc.wars().settings().enabled(), "the government module or war is off");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day = state.day;
            final ServerPlayer warlord = QuietPlayer.create(level, "CNWarlord");
            final ServerPlayer stranger = QuietPlayer.create(level, "CNStranger");
            final String uuid = warlord.getStringUUID();
            final String su = stranger.getStringUUID();

            forceLoad(X, Z, 2);
            colony = IColonyManager.getInstance().createColony(level, new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z), warlord, "Warhold",
                "Caledonia");
            check(colony != null, "the colony was not created");
            colony.getPackageManager().removeImportantColonyPlayer(warlord);
            colony.getPackageManager().removeCloseSubscriber(warlord);
            MineColoniesHooks.registerPlayerColony(svc, colony);
            final Settlement home = PlayerNations.find(state, level.dimension().location().toString(), colony.getID());
            check(home != null, "no settlement for the colony");
            final Nation pf = Factions.factionOf(state, uuid);
            check(pf != null && pf.id.equals(home.nation), "the player has no faction");
            final Nation ai = ai(state, content, "cnw_ai", X + 1000);
            final Nation ai2 = ai(state, content, "cnw_ai2", X - 1500);
            Diplomacy.learn(ai, uuid, Diplomacy.MET);
            Diplomacy.learn(ai2, uuid, Diplomacy.MET);
            Diplomacy.learn(ai, su, Diplomacy.MET);
            final var panel = svc.panel();

            // 1. Default config: off.
            check(!NationsConfig.WAR_AGAINST_PLAYERS.get(), "againstPlayers is on in the test server's config; its default must be off");
            final String off = Wars.check(state, content, ai, pf, null, "tribute", day, svc.wars().settings(), null);
            check("players_off".equals(off), "with the default config a war on a player's faction was allowed: " + off);
            check(hasText(panel.detail(uuid, warlord, ai.id, "diplomacy"), "colonynations.war_room.off"), "the War Room does not say war is off");
            note("default config: refused (" + off + "), War Room says so");

            // 2. Ultimatum, then refusal from the War Room.
            NationsConfig.WAR_AGAINST_PLAYERS.set(true);
            final Wars.Settings s = svc.wars().settings();
            check(s.againstPlayers(), "the switch did not reach the war settings");
            svc.wars().syncPlayerColonies();
            check(home.population == colony.getCitizenManager().getCurrentCitizenCount(), "the colony was not measured: " + home.population);
            state.relationOrCreate(ai.id, pf.id).base = -40;
            Wars.addGrievance(state, content, ai.id, pf.id, "broken_treaty", day);
            final Wars.News demanded = Wars.review(state, content, ai, day, s, (k, a, b) -> true);
            check(demanded != null && demanded.kind() == Wars.Kind.DEMANDED, "the review did not send an ultimatum: " + demanded);
            check(Wars.war(state, ai.id, pf.id) == null, "the AI declared without an ultimatum");
            final Demand x = Wars.demand(state, ai.id, pf.id);
            check(x != null, "no ultimatum recorded");
            final FactionDetailViewPayload room = panel.detail(uuid, warlord, ai.id, "diplomacy");
            check(hasAction(room, "war:meet:" + x.id) && hasAction(room, "war:refuse:" + x.id), "the War Room has no Meet/Refuse buttons");
            final String forged = key(panel.detail(su, stranger, ai.id, "war:refuse:" + x.id).status());
            check("colonynations.war.refused.sovereign".equals(forged) && Wars.demand(state, ai.id, pf.id) == x,
                "a player without a faction answered the ultimatum: " + forged);
            final String refused = key(panel.detail(uuid, warlord, ai.id, "war:refuse:" + x.id).status());
            final War w = Wars.war(state, ai.id, pf.id);
            check(w != null && w.attacker.equals(ai.id), "refusing did not lead to war: " + refused);
            note("ultimatum " + x.term + " until day " + x.until + "; stranger refused (" + forged + "); refused -> war " + w.id);

            // 3. A raid with MineColonies' default config never touches the colony.
            check(WarService.raidersMayBreakBlocks(), "MineColonies' raiders cannot break blocks or doors in the test server's config, so this "
                + "test cannot check the default case");
            final BlockPos centre = colony.getCenter();
            final long before = blocks(centre);
            final int citizens = colony.getCitizenManager().getCurrentCitizenCount();
            final Wars.News raid = svc.wars().engage(w);
            check(raid != null && raid.kind() == Wars.Kind.RAID, "the first engagement was not an abstract raid: " + (raid == null ? null : raid.kind()));
            check(w.raidSettlement == null && !colony.getRaiderManager().isRaided(), "a MineColonies raid was started");
            check(blocks(centre) == before, "blocks around the colony changed");
            check(colony.getCitizenManager().getCurrentCitizenCount() == citizens, "the colony lost citizens");
            note("raid " + raid.detail() + " (" + raid.delta() + "), settled without raiders; blocks and citizens unchanged");

            // 4. Peace from the War Room.
            final FactionDetailViewPayload during = panel.detail(uuid, warlord, ai.id, "diplomacy");
            check(hasAction(during, "war:propose:" + w.id + ":white_peace:none"), "the War Room has no peace composer");
            final String noOffer = key(panel.detail(uuid, warlord, ai.id, "war:accept:" + w.id).status());
            check("colonynations.war.refused.no_offer".equals(noOffer) && w.running(), "a forged acceptance ended the war: " + noOffer);
            final String peace = key(panel.detail(uuid, warlord, ai.id, "war:propose:" + w.id + ":white_peace:none").status());
            check(!w.running() && Wars.WHITE_PEACE.equals(w.term), "the AI did not accept a white peace at war score " + w.score + ": " + peace);
            note("forged accept refused; white peace accepted at war score " + w.score);

            // 5. The Sovereign declares (with a casus belli, in case their government is honor-bound); the switch ends it.
            Wars.addGrievance(state, content, pf.id, ai2.id, "raid", day);
            final List<Wars.Option> options = Wars.declarable(state, content, pf, ai2, day, svc.wars().settings(), 6);
            check(!options.isEmpty(), "the War Room offers no declaration: " + Wars.check(state, content, pf, ai2, "raid", "tribute", day,
                svc.wars().settings(), null));
            final Wars.Option o = options.get(0);
            final String action = "war:declare:" + (o.casusBelli() == null ? "none" : o.casusBelli()) + ":" + o.goal();
            check(hasAction(panel.detail(uuid, warlord, ai2.id, "diplomacy"), action), "the War Room has no button for " + action);
            final String declared = key(panel.detail(uuid, warlord, ai2.id, action).status());
            final War w2 = Wars.war(state, pf.id, ai2.id);
            check(w2 != null && w2.attacker.equals(pf.id), "the Sovereign could not declare: " + declared);
            NationsConfig.WAR_AGAINST_PLAYERS.set(false);
            final List<Wars.News> ended = Wars.endSwitchedOff(state, content, state.day, svc.wars().settings());
            check(!w2.running() && Wars.WHITE_PEACE.equals(w2.term) && ended.size() == 1, "switching off did not end the war: " + ended.size());
            note("declared " + w2.id + " from the War Room; switched off -> white peace");
            return pf.id;
        }

        private void cleanUp(final NationsService svc, final WorldState state, final long nextId, final String pf)
        {
            final List<String> gone = new ArrayList<>(added);
            if (pf != null)
            {
                gone.add(pf);
            }
            if (colony != null)
            {
                try
                {
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] playerwar: could not delete colony {}: {}", colony.getID(), e.toString());
                }
                final Nation own = pf == null ? null : state.nation(pf);
                if (own != null)
                {
                    state.settlements.keySet().removeAll(own.settlements);
                }
            }
            state.wars.removeIf(w -> gone.contains(w.attacker) || gone.contains(w.defender));
            state.demands.removeIf(d -> gone.contains(d.from) || gone.contains(d.to));
            state.grievances.removeIf(g -> gone.contains(g.holder) || gone.contains(g.target));
            state.treaties.removeIf(t -> gone.contains(t.a) || gone.contains(t.b));
            state.relations.values().removeIf(r -> gone.contains(r.a) || gone.contains(r.b));
            for (final String id : gone)
            {
                state.nations.remove(id);
                state.settlements.remove(id + "_s");
                state.ledgers.remove(id);
            }
            state.nextId = nextId;
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            svc.markDirty();
            NationsGameTests.undrive(this);
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }
    }

    /** Spec 01 Phase 5 exit criteria: ultimatum first, no block damage with the default config, the War Room, the switch. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "colonynations_playerwar")
    public static void aiWarOnAPlayerColony(final GameTestHelper helper)
    {
        final Scenario sc = new Scenario(helper.getLevel());
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
