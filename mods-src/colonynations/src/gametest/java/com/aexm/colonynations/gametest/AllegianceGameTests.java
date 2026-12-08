package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.server.OrderService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.IPermissions;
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
import java.util.Map;

/**
 * Spec 10 Phase 3 exit criterion "Allegiance collapse creates a Free City" (docs/overhaul/roadmap.md row 3; design 4.2
 * and 4.3) on a real server. An AI faction ("cna_ai", capital 4,000 blocks away) holds a REAL colony owned by its
 * FakePlayer; the town is cut off, unhappy, unguarded and was taken a moment ago, and another AI faction's city of 400
 * people stands two chunks away, so its Allegiance target is 0 and it starts at 0.
 * <ol>
 *   <li>One overhaul day ({@link OrderService#run}): the town breaks away as a Free City, a new minor AI faction whose
 *       capital it is; the colony is handed to the Free City's FakePlayer and the old faction's FakePlayer is no longer
 *       on it; Allegiance 60; the neighbour is the join candidate, day 1 of 20. Running the same day again changes
 *       nothing.</li>
 *   <li>With the 19 days before it counted, the next day the Free City joins the neighbour: the town and its colony go to
 *       that faction's FakePlayer, the minor faction ends, Allegiance 70.</li>
 * </ol>
 * The inputs of the REAL colony are pinned through {@link OrderService#testInputs} (happiness 0, no guards). Everything
 * added is removed again and the id counter restored. Lines starting {@code [colonynations-test] allegiance} tell what
 * happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AllegianceGameTests
{
    private static final int X = 850_000;
    private static final int Z = -60_000;
    private static final String AI = "cna_ai";
    private static final String ENEMY = "cna_enemy";
    private static final String REBEL = "cna_rebel";
    private static final int WAIT = 3;

    private AllegianceGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        FREED,
        JOINED,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        long day;
        Settlement rebel;
        IColony colony;
        String free;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] allegiance: {}", line);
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
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case FREED -> freed(svc);
                    case JOINED -> joined(svc);
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note("PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] allegiance threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        // -------------------------------------------------------------------------------------------- stages

        private void setup(final NationsService svc)
        {
            check(OverhaulConfig.allegianceSettings().enabled(), "Allegiance is off (overhaul.regions or overhaul.allegiance.enabled)");
            check(OverhaulClock.day() >= 0, "the overhaul clock has not started");
            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            day = OverhaulClock.day();
            forceLoad(X, Z, 3);
            final String dim = level.dimension().location().toString();

            final Nation ai = ai(state, content, AI, X + 4000, 10);
            final Nation enemy = ai(state, content, ENEMY, X + 32, 400);
            check(ai.isAi() && enemy.isAi() && !ai.minor, "the two factions are not plain AI factions");

            // The doomed town: a REAL colony of cna_ai, owned by its FakePlayer, as an AI town that materialized.
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, home, FakeOwners.get(level, ai), "Allegiance Rebel", "Caledonia");
            check(colony != null, "the colony was not created");
            rebel = new Settlement();
            rebel.id = REBEL;
            rebel.nation = AI;
            rebel.name = "Allegiance Rebel";
            rebel.leaderName = "Aldo Rebel";
            rebel.tier = SettlementTier.VILLAGE;
            rebel.dimension = dim;
            rebel.x = colony.getCenter().getX();
            rebel.y = colony.getCenter().getY();
            rebel.z = colony.getCenter().getZ();
            rebel.state = SettlementState.REAL;
            rebel.colonyId = colony.getID();
            rebel.population = 10;
            rebel.morale = 0;
            rebel.cutOff = true;
            rebel.buildings.add(new BuildingRecord("townhall", 1));
            state.settlements.put(rebel.id, rebel);
            ai.settlements.add(rebel.id);
            check(FakeOwners.uuid(AI).equals(colony.getPermissions().getOwner()), "the colony is not owned by cna_ai's FakePlayer");

            // Taken a moment ago and at 0: target = 50 - 10 (happiness 0) - 15 (cut off) - 30 (foreign, capped) - 25 (conquest)
            // plus at most 10 (religion) = 0 after the clamp.
            final OrderRecord rec = new OrderRecord(0);
            rec.captured = day;
            state.overhaul.orders.put(rebel.id, rec);
            OrderService.testInputs = Map.of(rebel.id, new Allegiance.Inputs(0, 0, false));

            final OrderDay.Result r = OrderService.run(svc, day);
            final Allegiance.Terms t = r.terms().get(rebel.id);
            check(t != null, "the town got no terms today");
            note("terms: foreign " + t.foreign() + ", conquest " + t.conq() + ", network " + t.conn() + ", happiness " + t.hap()
                + ", target " + t.target());
            check(t.target() == 0, "the town's target is " + t.target() + ", not 0");
            final OrderDay.Event e = r.events().stream().filter(x -> rebel.id.equals(x.settlement())).findFirst().orElse(null);
            check(e != null && e.kind() == OrderDay.Kind.FREE_CITY, "no Free City event: " + r.events());
            check(AI.equals(e.from()), "the Free City left " + e.from());
            free = e.to();
            stage = Stage.FREED;
            wait = WAIT;
        }

        private void freed(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Nation n = state.nation(free);
            check(n != null && n.minor && n.isAi() && !n.ended(), "the Free City " + free + " is not a living minor AI faction");
            check(free.equals(rebel.nation) && n.settlements.contains(rebel.id) && rebel.id.equals(n.capital),
                "the town is not the Free City's capital: nation " + rebel.nation + ", capital " + n.capital);
            check(!state.nation(AI).settlements.contains(rebel.id), "cna_ai still lists the town");
            check(state.nation(AI).history.stream().anyMatch(h -> FactionEvent.FREE_CITY.equals(h.type)), "no free_city line in cna_ai's history");
            final IPermissions p = colony.getPermissions();
            check(FakeOwners.uuid(free).equals(p.getOwner()), "the colony's owner is " + p.getOwner() + ", not the Free City's FakePlayer");
            check(!p.getPlayers().containsKey(FakeOwners.uuid(AI)), "cna_ai's FakePlayer is still on the colony");
            final OrderRecord rec = state.overhaul.orders.get(rebel.id);
            check(rec != null && rec.allegiance == Allegiance.START_FREE_CITY, "Allegiance " + (rec == null ? "none" : rec.allegiance) + ", not 60");
            final MinorRecord m = state.overhaul.minors.get(free);
            check(m != null && AI.equals(m.fromNation) && m.formedDay == day, "no minor record for " + free);
            check(ENEMY.equals(m.joinCandidate) && m.joinDays == 1, "join candidate " + m.joinCandidate + " for " + m.joinDays + " day(s)");
            // The same day again counts nothing (D-V15 days; MinorRecord.countedDay).
            final int events = OrderService.eventCount();
            OrderService.run(svc, day);
            check(m.joinDays == 1 && OrderService.eventCount() == events && free.equals(rebel.nation), "running the day again changed something");
            note("Free City " + n.name + " (" + free + ", " + n.government + ") formed, colony handed to its FakePlayer, Allegiance 60, "
                + ENEMY + " presses (day 1)");

            // 19 days counted; the next day is the 20th in a row.
            m.joinDays = OverhaulConfig.allegianceSettings().joinDays() - 1;
            final OrderDay.Result r = OrderService.run(svc, day + 1);
            final OrderDay.Event e = r.events().stream().filter(x -> rebel.id.equals(x.settlement())).findFirst().orElse(null);
            check(e != null && e.kind() == OrderDay.Kind.JOINED && ENEMY.equals(e.to()), "no join event: " + r.events());
            stage = Stage.JOINED;
            wait = WAIT;
        }

        private void joined(final NationsService svc)
        {
            final WorldState state = svc.state();
            check(ENEMY.equals(rebel.nation) && state.nation(ENEMY).settlements.contains(rebel.id), "the town is in " + rebel.nation + ", not " + ENEMY);
            final Nation n = state.nation(free);
            check(n == null || n.ended(), "the Free City's minor faction did not end");
            check(!state.overhaul.minors.containsKey(free), "the minor record is still there");
            check(FakeOwners.uuid(ENEMY).equals(colony.getPermissions().getOwner()), "the colony is not owned by " + ENEMY + "'s FakePlayer");
            check(!colony.getPermissions().getPlayers().containsKey(FakeOwners.uuid(free)), "the Free City's FakePlayer is still on the colony");
            final OrderRecord rec = state.overhaul.orders.get(rebel.id);
            check(rec != null && rec.allegiance == Allegiance.START, "Allegiance after the join is " + (rec == null ? "none" : rec.allegiance));
            note("the Free City joined " + ENEMY + ", colony handed over, Allegiance 70");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

        /** An AI monarchy with an abstract capital of {@code people} at ({@code x}, Z) (as {@code OutpostFateGameTests}). */
        private Nation ai(final WorldState state, final Content content, final String id, final int x, final int people)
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
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.population = people;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(id, n);
            state.settlements.put(s.id, s);
            return n;
        }

        private void cleanUp(final NationsService svc)
        {
            OrderService.testInputs = null;
            final WorldState state = svc.state();
            if (colony != null)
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
                    ColonyNations.LOGGER.warn("[colonynations-test] allegiance: could not delete colony {}: {}", colony.getID(), e.toString());
                }
            }
            final List<String> nations = new ArrayList<>(List.of(AI, ENEMY));
            if (free != null)
            {
                nations.add(free);
            }
            for (final String id : nations)
            {
                final Nation n = state.nation(id);
                if (n != null)
                {
                    for (final String sid : List.copyOf(n.settlements))
                    {
                        forget(state, sid);
                    }
                }
                state.nations.remove(id);
                state.relations.values().removeIf(r -> id.equals(r.a) || id.equals(r.b));
                state.treaties.removeIf(t -> id.equals(t.a) || id.equals(t.b));
                state.ledgers.remove(id);
                state.capitals.remove(id);
                state.religion.states.remove(id);
                state.overhaul.minors.remove(id);
                for (final Nation other : state.nations.values())
                {
                    other.knownBy.remove(id);
                }
            }
            for (final String sid : List.of(REBEL, AI + "_s", ENEMY + "_s"))
            {
                forget(state, sid);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            svc.markDirty();
            NationsGameTests.undrive(this);
        }

        private static void forget(final WorldState state, final String sid)
        {
            state.settlements.remove(sid);
            state.overhaul.orders.remove(sid);
            state.overhaul.borders.remove(sid);
            state.religion.towns.remove(sid);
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

    /** Spec 10 Phase 3: "Allegiance collapse creates a Free City" (roadmap row 3; design 4.3). */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "colonynations_allegiance")
    public static void allegianceCollapseCreatesAFreeCity(final GameTestHelper helper)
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
