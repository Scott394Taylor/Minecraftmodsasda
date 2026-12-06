package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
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
 * Government Phase 5 part 2 in-game test (design section 20): a {@link QuietPlayer}'s faction owns a real colony and
 * finished a Temple or Monument with an AI faction that has a real town (a MineColonies colony owned by the faction's
 * FakePlayer) and an abstract capital. In one server tick:
 * <ol>
 *   <li>Before the war the monument gives the player its prestige; once the player's Sovereign declares war it is a
 *       contested objective that nobody holds, so the prestige pauses.</li>
 *   <li>The player's faction gets MineColonies' Hostile rank in the AI's real town (its guards attack them).</li>
 *   <li>After the first raid, the second engagement is a siege of the monument by the side ahead.</li>
 *   <li>Standing in the town's Town Hall area starts a capture; leaving it ends the attempt; holding it for
 *       {@code captureSeconds} takes the town (occupied by the player's side, war score +15 for it). The War Room shows
 *       the objective and the towns held.</li>
 *   <li>A white peace gives the town and the monument back and takes the Hostile rank away again.</li>
 * </ol>
 * Everything added is removed again, the config value restored and the id counter restored. Lines starting with
 * {@code [colonynations-test] siege} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SiegeGameTests
{
    private static final int X = 168_000;
    private static final int Z = 9000;
    private static final int AI_X = X + 600;

    private SiegeGameTests()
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
        final List<IColony> made = new ArrayList<>();
        final List<String> added = new ArrayList<>();
        Stage stage = Stage.RUN;
        String failure;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] siege: {}", line);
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
                pf = siege(svc);
                stage = Stage.DONE;
                note("PASSED");
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] siege threw", e);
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

        private IColony colony(final ServerPlayer owner, final int x, final String name)
        {
            forceLoad(x, Z, 2);
            final IColony c = IColonyManager.getInstance().createColony(level, new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z), owner, name,
                "Caledonia");
            check(c != null, "colony " + name + " was not created");
            made.add(c);
            c.getPackageManager().removeImportantColonyPlayer(owner);
            c.getPackageManager().removeCloseSubscriber(owner);
            return c;
        }

        /** An AI monarchy with an abstract capital (its real town is added by the caller). */
        private Nation ai(final WorldState state, final Content content, final String id)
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
            s.x = AI_X + 300;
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

        private static boolean hasText(final FactionDetailViewPayload d, final String key)
        {
            return d.rows().stream().anyMatch(r -> key.equals(key(r.text())));
        }

        private String siege(final NationsService svc)
        {
            check(NationsConfig.government() && svc.wars().settings().enabled(), "the government module or war is off");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day = state.day;
            final ServerPlayer warlord = QuietPlayer.create(level, "CNSiegelord");
            final String uuid = warlord.getStringUUID();
            final IColony home = colony(warlord, X, "Siegehold");
            MineColoniesHooks.registerPlayerColony(svc, home);
            final Settlement homeS = PlayerNations.find(state, level.dimension().location().toString(), home.getID());
            check(homeS != null, "no settlement for the player's colony");
            final Nation pf = Factions.factionOf(state, uuid);
            check(pf != null && pf.id.equals(homeS.nation), "the player has no faction");
            final Nation ai = ai(state, content, "cns_ai");
            Diplomacy.learn(ai, uuid, Diplomacy.MET);
            // The AI's real town: a MineColonies colony owned by the faction's FakePlayer, as a founding makes it.
            final IColony town = colony(FakeOwners.get(level, ai), AI_X, "Holdfast");
            final Settlement townS = new Settlement();
            townS.id = ai.id + "_t";
            townS.nation = ai.id;
            townS.name = "Holdfast";
            townS.dimension = level.dimension().location().toString();
            townS.x = town.getCenter().getX();
            townS.y = town.getCenter().getY();
            townS.z = town.getCenter().getZ();
            townS.population = 4;
            townS.state = SettlementState.REAL;
            townS.colonyId = town.getID();
            state.settlements.put(townS.id, townS);
            ai.settlements.add(townS.id);

            // 1. The monument: prestige for the player before the war, paused while it is contested.
            final JointProject m = new JointProject();
            m.id = "cns_jp";
            m.type = "monument";
            m.a = pf.id;
            m.b = ai.id;
            m.stage = JointProject.Stage.COMPLETE;
            m.town = ai.capital;
            m.siteDimension = level.dimension().location().toString();
            m.siteX = (X + AI_X) / 2;
            m.siteZ = Z;
            m.completeDay = day - 20;
            state.projects.add(m);
            check(Projects.prestige(state, content, pf.id) == 5, "the monument gives no prestige before the war");
            NationsConfig.WAR_AGAINST_PLAYERS.set(true);
            svc.wars().syncPlayerColonies();
            Wars.addGrievance(state, content, pf.id, ai.id, "raid", day);
            final List<Wars.Option> options = Wars.declarable(state, content, pf, ai, day, svc.wars().settings(), 6);
            check(!options.isEmpty(), "no declaration possible: " + Wars.check(state, content, pf, ai, "raid", "tribute", day, svc.wars().settings(), null));
            final String refused = svc.wars().declare(pf, ai, options.get(0).casusBelli(), options.get(0).goal());
            final War w = Wars.war(state, pf.id, ai.id);
            check(refused == null && w != null, "the declaration was refused: " + refused);
            check(m.heldBy == null && Projects.prestige(state, content, pf.id) == 0, "the contested monument still gives prestige");
            note("war " + w.id + " declared; the monument is contested, prestige paused");

            // 2. The AI town's guards treat the player's faction as hostile.
            svc.wars().syncHostile();
            check(town.getPermissions().getRank(warlord.getUUID()).isHostile() && townS.hostileTo.contains(uuid),
                "the player did not get the Hostile rank in the enemy town");
            note("Hostile rank given in " + townS.name);

            // 3. Raid first, then a siege of the monument by the side ahead.
            final Wars.News first = svc.wars().engage(w);
            check(first != null && (first.kind() == Wars.Kind.RAID || first.kind() == Wars.Kind.RAID_STARTED),
                "the first engagement was not a raid: " + (first == null ? null : first.kind()));
            if (w.raidSettlement != null)
            {
                svc.wars().endRaid(w);
            }
            final Wars.News second = svc.wars().engage(w);
            check(second != null && (second.kind() == Wars.Kind.OBJECTIVE_TAKEN || second.kind() == Wars.Kind.OBJECTIVE_HELD) && m.id.equals(second.detail()),
                "the second engagement was not a siege of the monument: " + (second == null ? null : second.kind()));
            check(w.sieges == 1, "sieges " + w.sieges);
            check(second.kind() != Wars.Kind.OBJECTIVE_TAKEN || second.a().equals(m.heldBy), "the besieger does not hold the monument it took");
            note("siege of the monument by " + second.a() + ": " + second.kind() + " (" + second.delta() + "), held by " + m.heldBy);

            // 4. Taking Holdfast by holding its Town Hall area.
            final BlockPos hall = town.getServerBuildingManager().hasTownHall() && town.getServerBuildingManager().getTownHall() != null
                ? town.getServerBuildingManager().getTownHall().getPosition() : town.getCenter();
            final double need = NationsConfig.WAR_CAPTURE_SECONDS.get();
            final double before = w.score;
            final int sieges = w.sieges;
            warlord.setPos(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5);
            svc.wars().captureStep(List.of(warlord), 60);
            check(svc.wars().captureHeld(townS.id) == 60, "no capture started in the Town Hall area: " + svc.wars().captureHeld(townS.id));
            check(hasText(svc.panel().detail(uuid, warlord, ai.id, "diplomacy"), "colonynations.war_room.capture"), "the War Room does not show the capture");
            warlord.setPos(hall.getX() + 200.5, hall.getY(), hall.getZ() + 0.5);
            svc.wars().captureStep(List.of(warlord), 60);
            check(svc.wars().captureHeld(townS.id) < 0, "leaving the area did not end the attempt");
            warlord.setPos(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5);
            int steps = 0;
            while (!Wars.occupied(state, townS.id) && steps++ < 20)
            {
                svc.wars().captureStep(List.of(warlord), 60);
            }
            check(w.heldBy(pf.id).contains(townS.id), "the town was not taken after " + steps + " minute(s) (need " + need + " s)");
            check(Math.abs(w.score - before - Wars.SIEGE_WON) < 1e-6 && w.sieges == sieges + 1, "war score " + before + " -> " + w.score);
            final FactionDetailViewPayload room = svc.panel().detail(uuid, warlord, ai.id, "diplomacy");
            check(hasText(room, "colonynations.war_room.objective") && hasText(room, "colonynations.war_room.occupied"),
                "the War Room does not show the objective and the towns held");
            note("Holdfast taken after " + steps + " minute(s) in the Town Hall area (" + need + " s needed); war score " + before + " -> " + w.score);

            // 5. Peace gives everything back.
            svc.wars().whitePeace(w);
            check(!Wars.occupied(state, townS.id) && m.heldBy == null && Projects.prestige(state, content, pf.id) == 5,
                "peace did not give the town and the monument back");
            svc.wars().syncHostile();
            check(!town.getPermissions().getRank(warlord.getUUID()).isHostile() && townS.hostileTo.isEmpty(), "the Hostile rank stayed after peace");
            note("white peace: town and monument back, Hostile rank taken away");
            return pf.id;
        }

        private void cleanUp(final NationsService svc, final WorldState state, final long nextId, final String pf)
        {
            final List<String> gone = new ArrayList<>(added);
            if (pf != null)
            {
                gone.add(pf);
            }
            for (final IColony c : made)
            {
                try
                {
                    IColonyManager.getInstance().deleteColonyByDimension(c.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] siege: could not delete colony {}: {}", c.getID(), e.toString());
                }
            }
            final Nation own = pf == null ? null : state.nation(pf);
            if (own != null)
            {
                state.settlements.keySet().removeAll(own.settlements);
            }
            state.projects.removeIf(p -> gone.contains(p.a) || gone.contains(p.b));
            state.wars.removeIf(w -> gone.contains(w.attacker) || gone.contains(w.defender));
            state.demands.removeIf(d -> gone.contains(d.from) || gone.contains(d.to));
            state.grievances.removeIf(g -> gone.contains(g.holder) || gone.contains(g.target));
            state.treaties.removeIf(t -> gone.contains(t.a) || gone.contains(t.b));
            state.relations.values().removeIf(r -> gone.contains(r.a) || gone.contains(r.b));
            for (final String id : gone)
            {
                state.nations.remove(id);
                state.settlements.remove(id + "_s");
                state.settlements.remove(id + "_t");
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

    /** Design 20 exit criteria: objective sieges, the Hostile rank for guards, taking a town by its Town Hall area. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "colonynations_siege")
    public static void siegesAndCaptures(final GameTestHelper helper)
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
