package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.CaptureOptionDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Spec 10 Phase 7 part 2c on a real server (docs/overhaul/design.md 12.3): Sack and Raze of a REAL AI colony. An AI
 * faction ("cncr_d") holds a real colony with 10 citizens, owned by its FakePlayer; a neutral AI faction ("cncr_n") holds
 * a real colony 400 blocks away. The captor ("cncr_a", Raiding and Tribute) sacks the first: 3 citizens leave, 7 stay.
 * Then it razes it with {@code razeOutcome} refugees: the 7 move to the neutral colony as citizens, the razed colony
 * stays (as ruins) with no citizen and its settlement is a RUIN. Capture choices are off on the GameTest server; the
 * test turns them on through {@link DiplomacyService#testCapture}. Everything added is removed again. Lines starting
 * {@code [colonynations-test] real capture} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulRealCaptureGameTests
{
    private static final int X = 1_010_000;
    private static final int Z = 60_000;
    private static final int PEOPLE = 10;
    private static final String A = "cncr_a";
    private static final String D = "cncr_d";
    private static final String N = "cncr_n";
    private static final List<String> ALL = List.of(A, D, N);

    private OverhaulRealCaptureGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        RUN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        final List<IColony> colonies = new ArrayList<>();
        final List<long[]> forced = new ArrayList<>();

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] real capture: {}", line);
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
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            if (wait > 0)
            {
                wait--;
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                if (stage == Stage.SETUP)
                {
                    nextId = svc.state().nextId;
                    DiplomacyService.testCapture = new Captures.Settings(true, Captures.RazeOutcome.REFUGEES, false);
                    stage = Stage.RUN;
                    wait = 3;
                    return;
                }
                run(svc);
                note("PASSED");
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] real capture threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            cleanUp(svc);
        }

        private void run(final NationsService svc)
        {
            check(Captures.settings.enabled() && Captures.realHands, "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final Nation na = faction(state, content, A);
            final Nation nd = faction(state, content, D);
            final Nation nn = faction(state, content, N);
            na.goal = "raiding_and_tribute";
            final Settlement capital = simulated(state, nd, D + "_cap", X - 3000);
            final Settlement town = real(state, nd, D + "_town", X, PEOPLE);
            final Settlement refuge = real(state, nn, N + "_town", X + 400, 0);
            simulated(state, na, A + "_cap", X - 6000);
            nd.capital = capital.id;
            final IColony colony = colonies.get(0);
            final IColony refugeColony = colonies.get(1);
            check(colony.getCitizenManager().getCitizens().size() == PEOPLE, "citizens: " + colony.getCitizenManager().getCitizens().size());

            final Wars.Declaration dec = Wars.declare(state, content, na, nd, null, "tribute", state.day, Wars.Settings.defaults(), (k, p, q) -> true);
            check(dec.refused() == null, "no war: " + dec.refused());
            final War w = dec.war();

            final CaptureOptionDef sack = content.captureOptions.get("sack");
            final String whySack = Captures.refusal(state, content, na, nd, town, sack);
            check(whySack == null, "sack refused on a real colony: " + whySack);
            w.occupied.add(town.id);
            Captures.Result r = Captures.apply(state, content, w, na, nd, town, sack, state.day);
            DiplomacyService.postCaptures(svc);
            final int left = colony.getCitizenManager().getCitizens().size();
            check(r.killed() == 3 && left == PEOPLE - 3 && town.population == PEOPLE - 3, "sack: killed " + r.killed() + ", citizens " + left
                + ", record " + town.population);
            note("sack: 3 of 10 citizens gone, 7 left");

            final CaptureOptionDef raze = content.captureOptions.get("raze");
            final String whyRaze = Captures.refusal(state, content, na, nd, town, raze);
            check(whyRaze == null, "raze refused on a real colony: " + whyRaze);
            w.occupied.add(town.id);
            r = Captures.apply(state, content, w, na, nd, town, raze, state.day);
            check(Integer.valueOf(PEOPLE - 3).equals(r.refugees().get(refuge.id)), "refugees " + r.refugees());
            DiplomacyService.postCaptures(svc);
            check(colony.getCitizenManager().getCitizens().isEmpty(), "the razed colony still has " + colony.getCitizenManager().getCitizens().size());
            check(IColonyManager.getInstance().getColonyByDimension(colony.getID(), level.dimension()) != null, "the razed colony was deleted");
            check(town.state == SettlementState.RUIN, "the town is " + town.state);
            check(refugeColony.getCitizenManager().getCitizens().size() == PEOPLE - 3, "the refuge has "
                + refugeColony.getCitizenManager().getCitizens().size() + " citizens");
            check(A.equals(Captures.razedBy(state, town.id)), "razedBy " + Captures.razedBy(state, town.id));
            note("raze: the 7 moved to the neutral colony as citizens, the colony stays as ruins with nobody");
            stage = Stage.DONE;
        }

        private Nation faction(final WorldState state, final Content content, final String id)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 19L, state.day, true);
            n.personalities = new ArrayList<>();
            n.goal = null;
            n.goal2 = null;
            state.nations.put(id, n);
            return n;
        }

        private Settlement settlement(final WorldState state, final Nation n, final String id, final int x)
        {
            final Settlement s = new Settlement();
            s.id = id;
            s.nation = n.id;
            s.name = id;
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.tier = SettlementTier.VILLAGE;
            s.buildings.add(new BuildingRecord("townhall", 1));
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
            if (n.capital == null)
            {
                n.capital = s.id;
            }
            return s;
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

        private Settlement simulated(final WorldState state, final Nation n, final String id, final int x)
        {
            final Settlement s = settlement(state, n, id, x);
            s.state = SettlementState.ABSTRACT;
            s.population = 20;
            return s;
        }

        private Settlement real(final WorldState state, final Nation n, final String id, final int x, final int people)
        {
            // MineColonies spawns a citizen only where the chunk is loaded (CitizenManager#spawnOrCreateCivilian,
            // WorldUtil.isEntityBlockLoaded), so keep the colony's chunks loaded while the test runs.
            forceLoad(x, Z, 2);
            final BlockPos home = new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z);
            final IColony colony = IColonyManager.getInstance().createColony(level, home, FakeOwners.get(level, n), id, "Caledonia");
            check(colony != null, "colony " + id + " was not created");
            colonies.add(colony);
            final Settlement s = settlement(state, n, id, colony.getCenter().getX());
            s.y = colony.getCenter().getY();
            s.z = colony.getCenter().getZ();
            s.state = SettlementState.REAL;
            s.colonyId = colony.getID();
            s.population = people;
            for (int i = 0; i < people; i++)
            {
                final ICitizenData c = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level,
                    new ArrayList<>(List.of(home.above())), true);
                check(c != null, "citizen " + i + " of " + id + " was not created");
            }
            return s;
        }

        private void cleanUp(final NationsService svc)
        {
            DiplomacyService.testCapture = null;
            final WorldState state = svc.state();
            for (final IColony colony : colonies)
            {
                try
                {
                    for (final ICitizenData c : List.copyOf(colony.getCitizenManager().getCitizens()))
                    {
                        c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                        colony.getCitizenManager().removeCivilian(c);
                    }
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] real capture: could not delete colony {}: {}", colony.getID(), e.toString());
                }
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            state.wars.removeIf(w -> ALL.contains(w.attacker) || ALL.contains(w.defender));
            state.grievances.removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            state.overhaul.diplomacy.grievances.values().removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            state.overhaul.diplomacy.crises.removeIf(c -> ALL.contains(c.target));
            state.overhaul.diplomacy.crisisNews.clear();
            state.captives.removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.home));
            state.overhaul.origins.values().removeIf(ALL::contains);
            state.overhaul.razedBy.values().removeIf(ALL::contains);
            Captures.drain();
            Captures.drainReal();
            for (final String id : ALL)
            {
                final Nation nn = state.nations.remove(id);
                if (nn != null)
                {
                    for (final String s : nn.settlements)
                    {
                        state.settlements.remove(s);
                        state.religion.towns.remove(s);
                        state.overhaul.orders.remove(s);
                    }
                }
                state.ledgers.remove(id);
                state.capitals.remove(id);
                state.religion.states.remove(id);
            }
            state.relations.values().removeIf(r -> ALL.contains(r.a) || ALL.contains(r.b));
            for (final Nation other : state.nations.values())
            {
                other.knownBy.removeAll(ALL);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 10 part 2c: Sack and Raze of a real AI colony move or remove its citizens and keep the colony as ruins. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "colonynations_orealcapture")
    public static void sackAndRazeOfARealColony(final GameTestHelper helper)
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
                throw new GameTestAssertException("real capture test at stage " + sc.stage);
            }
        });
    }
}
