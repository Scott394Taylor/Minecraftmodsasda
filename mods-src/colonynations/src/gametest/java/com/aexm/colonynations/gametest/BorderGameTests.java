package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.TerritoryService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.OverhaulPerf;
import com.aexm.colonynations.overhaul.border.BorderMap;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.border.MigrationRecord;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.region.RegionParams;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.server.BorderService;
import com.aexm.colonynations.overhaul.server.RegionService;
import com.aexm.colonynations.overhaul.server.TerritoryBackupSavedData;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryMap;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Spec 10 Phase 2 part 2 exit criteria (docs/overhaul/roadmap.md row 2; design 2 and 15) on a real server, in the nether:
 * <ol>
 *   <li><b>Migration keeps every owned chunk</b>: two AI towns in neighbouring regions get their land from Territory 03's
 *       influence model first; then culture borders are switched on in that dimension, and every chunk 03 gave a faction
 *       is that faction's in the new borders and, once the territory engine has written them, in 03's owner map, which
 *       every other module reads. 03's save is copied first.</li>
 *   <li><b>Colony claims sit inside borders</b>: a town founded after the move gets its first claim, and two chunks
 *       claimed for it (one in its region beyond the ring, one in a neighbouring region) are its faction's; the second is
 *       an overflow chunk.</li>
 *   <li><b>Buying a chunk</b> (part 3, design 2.5): a Sovereign buys a chunk next to a town's border with emeralds from
 *       their inventory, which then lies inside the border and shows in the faction's books under "land"; a purchase
 *       they cannot pay in full changes nothing, a stranger and a chunk already held are refused.</li>
 *   <li><b>Borders never leave their region</b>: over three days of high culture, every chunk the three towns hold inside
 *       their borders lies in their own region; the only chunks outside are those 03 gave them and the colony claim.</li>
 * </ol>
 * The GameTest server runs with {@code -Dcolonynations.overhaul.cultureBorders=false} so no other test's territory changes;
 * this test switches borders on in the nether only ({@link BorderService#testDimension}), which no other test uses. Its
 * regions come from the vanilla overworld noise ({@link RegionService#testSource}, small geometry as in
 * {@link RegionGameTests}); 03 samples the nether's own generator. Lines starting {@code [colonynations-test] borders}
 * in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BorderGameTests
{
    /** Where the nether's test regions are generated (overworld noise coordinates, used as nether chunk coordinates). */
    private static final int X = 760_000;
    private static final int Z = 40_000;
    private static final String FA = "cnb_border_a";
    private static final String FB = "cnb_border_b";
    private static final String FC = "cnb_border_c";
    private static final String TA = "cnb_border_town_a";
    private static final String TB = "cnb_border_town_b";
    private static final String TC = "cnb_border_town_c";
    /** The Phase 1 exit criterion, kept for the daily border work: no update tick over 5 ms (times the runner factor). */
    private static final long TICK_LIMIT_NANOS = 5_000_000L;
    /** Server-thread time given to 03's engine per test tick while it builds the towns' land from the nether. */
    private static final long TERRITORY_NANOS_PER_TICK = 30_000_000L;
    private static final int DAYS = 3;
    /** Cells per side of the generated block (5 x 5, so a region away from both A and B lies inside it). */
    private static final int SIDE = 5;
    private static final double CULTURE = 100.0;

    private BorderGameTests()
    {
    }

    static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] borders: {}", line);
    }

    private enum Stage
    {
        SETUP,
        CELLS,
        TERRITORY,
        MIGRATE,
        WRITTEN,
        NEW_TOWN,
        BUY,
        DAYS,
        DONE,
        FAILED
    }

    private static final class Run implements Runnable
    {
        final ServerLevel over;
        ServerLevel nether;
        String dim;
        Stage stage = Stage.SETUP;
        String failure;
        int ticks;
        int stageTicks;
        double factor;
        Content content;
        RegionParams params;
        int cx0;
        int cz0;
        RegionRecord ra;
        RegionRecord rb;
        RegionRecord rc;
        /** What 03 gave each faction before the move (chunk key -> faction). */
        final Map<Long, String> owners03 = new HashMap<>();
        /** The overflow chunks each town had right after the move. */
        final Map<String, Set<Long>> movedOut = new HashMap<>();
        long claimIn = Long.MIN_VALUE;
        long claimOut = Long.MIN_VALUE;
        int days;
        boolean waiting;
        long dayTarget;

        Run(final ServerLevel over)
        {
            this.over = over;
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            try
            {
                ticks++;
                stageTicks++;
                step(NationsService.of(over.getServer()));
                if (stage != Stage.DONE && stage != Stage.FAILED)
                {
                    RegionGameTests.pace();
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] borders threw", e);
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
                note("FAILED " + failure);
                stage = Stage.FAILED;
                release();
            }
        }

        private void next(final Stage s)
        {
            stage = s;
            stageTicks = 0;
        }

        private void step(final NationsService svc)
        {
            switch (stage)
            {
                case SETUP -> setup(svc);
                case CELLS -> cells(svc);
                case TERRITORY -> territory(svc);
                case MIGRATE -> migrate(svc);
                case WRITTEN -> written(svc);
                case NEW_TOWN -> newTown(svc);
                case BUY -> buy(svc);
                case DAYS -> days(svc);
                default -> {
                }
            }
            if (stage != Stage.DONE && stage != Stage.FAILED)
            {
                final OverhaulPerf.Unit u = RegionService.perf().unit("border.update");
                if (u != null)
                {
                    RegionGameTests.check(u.worstNanos() < TICK_LIMIT_NANOS * factor, String.format(Locale.ROOT,
                        "a border update tick took %.3f ms, over %.3f ms", u.worstNanos() / 1e6, TICK_LIMIT_NANOS * factor / 1e6));
                }
                RegionGameTests.check(ticks < 11800, "still at stage " + stage + " after " + ticks + " ticks");
            }
        }

        // --------------------------------------------------------------------------------------------------- setup

        private void setup(final NationsService svc)
        {
            RegionGameTests.check(NationsConfig.territory(), "the Territory module (territory.enabled) is off");
            RegionGameTests.check(OverhaulConfig.regions(), "the overhaul's regions are off (overhaul.enabled, overhaul.regions)");
            RegionGameTests.check(OverhaulConfig.bordersConfigured(), "culture borders are off in the config (overhaul.borders.enabled)");
            nether = over.getServer().getLevel(Level.NETHER);
            RegionGameTests.check(nether != null, "the GameTest server has no nether");
            dim = nether.dimension().location().toString();
            RegionGameTests.check(!OverhaulConfig.borders(),
                "culture borders run everywhere (the GameTest server needs -Dcolonynations.overhaul.cultureBorders=false)");
            BorderService.testDimension = null;
            BorderService.testClaims = null;
            BorderService.testCulture = null;
            BorderService.forget(dim);
            final WorldState state = svc.state();
            state.overhaul.migrations.remove(dim);
            state.overhaul.borders.values().removeIf(b -> dim.equals(b.dimension));
            content = svc.content();
            params = RegionGameTests.params(content);
            final double micros = RunnerSpeed.micros();
            factor = RunnerSpeed.factor(micros);
            note(RunnerSpeed.describe(micros));
            final RegionGameTests.Vanilla v = RegionGameTests.Vanilla.of(over);
            final int[] land = v.land(over, X, Z);
            RegionService.testSource = new RegionService.TestSource(dim, params, v.sampler(over, content, params), over.getSeed());
            RegionService.forget(dim);
            RegionService.perf().reset();
            cx0 = Math.floorDiv(land[0], params.cellChunks()) - SIDE / 2;
            cz0 = Math.floorDiv(land[1], params.cellChunks()) - SIDE / 2;
            for (int i = 0; i < SIDE * SIDE; i++)
            {
                RegionGameTests.check(RegionService.request(nether, cx0 + i % SIDE, cz0 + i / SIDE), "the region service refused a cell");
            }
            note("asked for nether cells " + cx0 + ".." + (cx0 + SIDE - 1) + " x " + cz0 + ".." + (cz0 + SIDE - 1) + " (chunk " + land[0] + ","
                + land[1] + ")");
            next(Stage.CELLS);
        }

        private RegionStore store()
        {
            final RegionStore s = RegionService.store(dim);
            RegionGameTests.check(s != null, "no region store for " + dim);
            return s;
        }

        private boolean inBlock(final RegionStore s, final RegionRecord r)
        {
            final int cx = s.cellOf(r.genX);
            final int cz = s.cellOf(r.genZ);
            return cx >= cx0 && cx < cx0 + SIDE && cz >= cz0 && cz < cz0 + SIDE;
        }

        private static long dist2(final RegionRecord a, final int x, final int z)
        {
            final long dx = a.genX - x;
            final long dz = a.genZ - z;
            return dx * dx + dz * dz;
        }

        /** Three land regions with sites in the block: A near its middle, B next to A, C away from both (else from A). */
        private void cells(final NationsService svc)
        {
            final RegionStore s = store();
            for (int i = 0; i < SIDE * SIDE; i++)
            {
                if (!s.hasCell(cx0 + i % SIDE, cz0 + i / SIDE))
                {
                    RegionGameTests.check(stageTicks < 6000, "the nether cells were not generated after " + stageTicks + " ticks");
                    return;
                }
            }
            final int mid = (cx0 * params.cellChunks()) + params.cellChunks() * SIDE / 2;
            final int midZ = (cz0 * params.cellChunks()) + params.cellChunks() * SIDE / 2;
            final List<RegionRecord> land = new ArrayList<>();
            for (final RegionRecord r : s.regions())
            {
                final RegionRecord home = s.regionAt(r.genX, r.genZ);
                if (!r.island && inBlock(s, r) && home != null && home.id.equals(r.id))
                {
                    land.add(r);
                }
            }
            land.sort(Comparator.<RegionRecord>comparingLong(r -> dist2(r, mid, midZ)).thenComparing(r -> r.id));
            note(land.size() + " land regions of " + s.regions().size() + " in the store have their site in the block");
            RegionGameTests.check(land.size() >= 3, "only " + land.size() + " land regions have their site in the block");
            ra = land.get(0);
            final Set<String> nextToA = s.neighbours(ra.id);
            rb = land.stream().filter(r -> !r.id.equals(ra.id) && nextToA.contains(r.id)).findFirst().orElse(null);
            RegionGameTests.check(rb != null, "no land region next to " + ra.id + " has its site in the block");
            final Set<String> nextToB = s.neighbours(rb.id);
            final Comparator<RegionRecord> farFromA = Comparator.<RegionRecord>comparingLong(r -> dist2(r, ra.genX, ra.genZ))
                .thenComparing(r -> r.id, Comparator.reverseOrder());
            rc = land.stream().filter(r -> !r.id.equals(ra.id) && !r.id.equals(rb.id) && !nextToA.contains(r.id) && !nextToB.contains(r.id))
                .max(farFromA).orElse(null);
            if (rc == null)
            {
                // Coasts can leave no land region clear of both; one clear of A still keeps C's first claim off A's border.
                rc = land.stream().filter(r -> !r.id.equals(ra.id) && !r.id.equals(rb.id) && !nextToA.contains(r.id)).max(farFromA).orElse(null);
            }
            RegionGameTests.check(rc != null, "no third land region away from " + ra.id + " and " + rb.id);
            final WorldState state = svc.state();
            town(state, FA, "Borderfold Test A", TA, "Borderfold", ra);
            town(state, FB, "Borderfold Test B", TB, "Marchwick", rb);
            svc.territory().refreshNow();
            RegionService.markOwnershipDue(dim);
            note(String.format(Locale.ROOT, "%d land regions in the block; town A in %s, town B in %s next to it, region C %s for later",
                land.size(), ra.id, rb.id, rc.id));
            next(Stage.TERRITORY);
        }

        private void town(final WorldState state, final String faction, final String factionName, final String id, final String name,
                          final RegionRecord r)
        {
            final Nation n = new Nation();
            n.id = faction;
            n.name = factionName;
            n.leaderName = "Aldo";
            n.government = "monarchy";
            n.gov = new GovState();
            final Settlement t = new Settlement();
            t.id = id;
            t.nation = n.id;
            t.name = name;
            t.dimension = dim;
            t.x = (r.genX << 4) + 8;
            t.z = (r.genZ << 4) + 8;
            t.population = 10;
            t.morale = 60;
            t.state = SettlementState.ABSTRACT;
            t.foundedDay = state.day;
            n.settlements.add(t.id);
            n.capital = t.id;
            state.nations.put(n.id, n);
            state.settlements.put(t.id, t);
        }

        // ------------------------------------------------------------------------------------- 03 first, then the move

        private TerritoryEngine engine(final NationsService svc)
        {
            final TerritoryService.Dim t = svc.territory().dim(dim);
            RegionGameTests.check(t != null, "no territory engine for " + dim);
            return t.engine;
        }

        private void territory(final NationsService svc)
        {
            final TerritoryEngine e = engine(svc);
            RegionGameTests.check(e.ownerSource() == null, "the nether's territory already has an owner source before borders were switched on");
            final long end = System.nanoTime() + TERRITORY_NANOS_PER_TICK;
            final long budget = NationsConfig.TERRITORY_BUDGET_MICROS.get() * 1000L;
            while (!e.idle() && System.nanoTime() < end)
            {
                svc.territory().stepOnce(dim, budget);
            }
            if (!e.idle())
            {
                RegionGameTests.check(stageTicks < 4000, "03's engine was not idle after " + stageTicks + " ticks (" + e.queued() + " fields queued)");
                return;
            }
            owners03.clear();
            owners03.putAll(owned(e.map, Set.of(FA, FB)));
            final long a = owners03.values().stream().filter(FA::equals).count();
            final long b = owners03.values().stream().filter(FB::equals).count();
            RegionGameTests.check(a > 0 && b > 0, "03 gave the towns no land in the nether: " + a + " and " + b + " chunks");
            note(String.format(Locale.ROOT, "03's influence model gave %s %d chunks and %s %d; switching culture borders on in %s", FA, a, FB, b, dim));
            RegionService.perf().reset();
            BorderService.testDimension = dim;
            next(Stage.MIGRATE);
        }

        private static Map<Long, String> owned(final TerritoryMap m, final Set<String> factions)
        {
            final Map<Long, String> out = new HashMap<>();
            for (final long rk : m.regionKeys())
            {
                final int rx = Grid.x(rk);
                final int rz = Grid.z(rk);
                for (int i = 0; i < Grid.CELLS; i++)
                {
                    final int x = Grid.cellX(rx, i);
                    final int z = Grid.cellZ(rz, i);
                    final String f = m.ownerAt(x, z);
                    if (f != null && (factions == null || factions.contains(f)))
                    {
                        out.put(Grid.key(x, z), f);
                    }
                }
            }
            return out;
        }

        private void migrate(final NationsService svc)
        {
            final MigrationRecord rec = svc.state().overhaul.migrations.get(dim);
            if (rec != null && rec.failed())
            {
                throw new IllegalStateException("the move to culture borders would lose " + rec.missing + " chunk(s): " + rec.missingChunks);
            }
            if (rec == null || !rec.done())
            {
                if (stageTicks % 20 == 0)
                {
                    BorderService.tryNow(dim);
                }
                RegionGameTests.check(stageTicks < 4000, "the move to culture borders did not finish after " + stageTicks + " ticks ("
                    + (rec == null ? "not started" : rec.status) + ", " + RegionService.pending(dim) + " cells pending)");
                return;
            }
            final BorderMap map = BorderService.map(dim);
            RegionGameTests.check(map != null, "the move is done but the nether has no borders in memory");
            for (final Map.Entry<Long, String> e : owners03.entrySet())
            {
                final int x = Grid.x(e.getKey());
                final int z = Grid.z(e.getKey());
                RegionGameTests.check(e.getValue().equals(map.ownerAt(x, z)),
                    "chunk " + x + "," + z + " was " + e.getValue() + "'s under 03 and is " + map.ownerAt(x, z) + "'s after the move");
            }
            RegionGameTests.check(rec.missing == 0, rec.missing + " chunk(s) were lost by the move");
            for (final String f : List.of(FA, FB))
            {
                RegionGameTests.check(rec.before.getOrDefault(f, 0).equals(rec.after.getOrDefault(f, 0)),
                    f + ": " + rec.before.get(f) + " chunks before the move, " + rec.after.get(f) + " after");
            }
            RegionGameTests.check(TerritoryBackupSavedData.get(nether).has() && rec.backedUp, "03's territory was not copied before the move");
            for (final String id : List.of(TA, TB))
            {
                final BorderRecord r = map.record(id);
                RegionGameTests.check(r != null, "no border for " + id + " after the move");
                movedOut.put(id, new HashSet<>(r.outside()));
            }
            note(String.format(Locale.ROOT, "moved to culture borders: before %s, after %s, overflow %s; every one of the %d chunks kept, 03's save copied",
                rec.before, rec.after, rec.overflow, owners03.size()));
            next(Stage.WRITTEN);
        }

        /** The engine has written the borders: nothing queued, the source set, the engine idle. */
        private boolean settled(final NationsService svc, final BorderMap map)
        {
            final TerritoryEngine e = engine(svc);
            return BorderService.counts(dim)[2] == 0 && e.ownerSource() == map && e.idle();
        }

        /** 03's owner map (what every other module reads) equals the borders wherever either holds land. */
        private int agree(final NationsService svc, final BorderMap map)
        {
            final TerritoryEngine e = engine(svc);
            final Set<Long> regions = new TreeSet<>(map.regionKeys());
            regions.addAll(e.map.regionKeys());
            int held = 0;
            for (final long rk : regions)
            {
                final int rx = Grid.x(rk);
                final int rz = Grid.z(rk);
                for (int i = 0; i < Grid.CELLS; i++)
                {
                    final int x = Grid.cellX(rx, i);
                    final int z = Grid.cellZ(rz, i);
                    final String want = map.ownerAt(x, z);
                    final String got = e.map.ownerAt(x, z);
                    RegionGameTests.check(want == null ? got == null : want.equals(got),
                        "chunk " + x + "," + z + " is " + want + "'s in the borders but " + got + "'s in 03's owner map");
                    if (want != null)
                    {
                        held++;
                    }
                }
            }
            return held;
        }

        private void written(final NationsService svc)
        {
            final BorderMap map = BorderService.map(dim);
            RegionGameTests.check(map != null, "the nether's borders went away");
            if (!settled(svc, map))
            {
                RegionGameTests.check(stageTicks < 3000, "03's engine did not write the borders after " + stageTicks + " ticks");
                return;
            }
            final int held = agree(svc, map);
            for (final Map.Entry<Long, String> e : owners03.entrySet())
            {
                final String got = engine(svc).map.ownerAt(Grid.x(e.getKey()), Grid.z(e.getKey()));
                RegionGameTests.check(e.getValue().equals(got), "03's owner map lost chunk " + Grid.x(e.getKey()) + "," + Grid.z(e.getKey()));
            }
            note("03's owner map now comes from the borders: " + held + " chunks held, all of 03's kept");
            // Town C, founded after the move, with two colony claims: one in its region beyond the ring, one next door.
            final WorldState state = svc.state();
            town(state, FC, "Borderfold Test C", TC, "Fernhollow", rc);
            final RegionStore s = store();
            final int ring = OverhaulConfig.borderSettings(4).initialRing();
            final List<Long> mine = new ArrayList<>();
            final List<Long> nextDoor = new ArrayList<>();
            for (int dx = -ring - 8; dx <= ring + 8; dx++)
            {
                for (int dz = -ring - 8; dz <= ring + 8; dz++)
                {
                    final int x = rc.genX + dx;
                    final int z = rc.genZ + dz;
                    final int d = Math.max(Math.abs(dx), Math.abs(dz));
                    if (d <= ring || !s.generated(x, z) || map.ownerAt(x, z) != null)
                    {
                        continue;
                    }
                    final RegionRecord r = s.regionAt(x, z);
                    if (r != null && r.id.equals(rc.id))
                    {
                        mine.add(Grid.key(x, z));
                    }
                    else if (d <= ring + 4 && r != null)
                    {
                        nextDoor.add(Grid.key(x, z));
                    }
                }
            }
            final Comparator<Long> far = Comparator.<Long>comparingInt(k -> -Math.max(Math.abs(Grid.x(k) - rc.genX), Math.abs(Grid.z(k) - rc.genZ)))
                .thenComparing(k -> k);
            final Comparator<Long> near = Comparator.<Long>comparingInt(k -> Math.max(Math.abs(Grid.x(k) - rc.genX), Math.abs(Grid.z(k) - rc.genZ)))
                .thenComparing(k -> k);
            mine.sort(far);
            nextDoor.sort(near);
            RegionGameTests.check(!nextDoor.isEmpty(), "no neutral chunk of another region near " + rc.id);
            claimOut = nextDoor.get(0);
            final List<Long> claims = new ArrayList<>(List.of(claimOut));
            if (!mine.isEmpty())
            {
                claimIn = mine.get(0);
                claims.add(claimIn);
            }
            BorderService.testClaims = Map.of(TC, claims);
            final Map<String, Double> culture = new LinkedHashMap<>();
            culture.put(TA, CULTURE);
            culture.put(TB, CULTURE);
            culture.put(TC, CULTURE);
            BorderService.testCulture = culture;
            RegionService.markOwnershipDue(dim);
            BorderService.requeue(dim);
            note("town C placed in " + rc.id + " with colony claims " + describe(claims));
            next(Stage.NEW_TOWN);
        }

        private static String describe(final Iterable<Long> chunks)
        {
            final StringBuilder b = new StringBuilder();
            for (final long k : chunks)
            {
                b.append(b.isEmpty() ? "" : " ").append(Grid.x(k)).append(',').append(Grid.z(k));
            }
            return b.toString();
        }

        private void newTown(final NationsService svc)
        {
            final BorderMap map = BorderService.map(dim);
            final BorderRecord r = map.record(TC);
            if (r == null || !r.claimed || !settled(svc, map))
            {
                RegionGameTests.check(stageTicks < 4000, "town C's first claim was not written after " + stageTicks + " ticks ("
                    + (r == null ? "no border" : r.claimed ? "claimed" : "waiting for cells") + ")");
                return;
            }
            agree(svc, map);
            final Settlement t = svc.state().settlement(TC);
            RegionGameTests.check(FC.equals(map.ownerAt(t.x >> 4, t.z >> 4)), "town C's own chunk is not its faction's");
            RegionGameTests.check(FC.equals(map.ownerAt(Grid.x(claimOut), Grid.z(claimOut))) && r.outside().contains(claimOut),
                "the colony claim next door is not an overflow chunk of town C");
            if (claimIn != Long.MIN_VALUE)
            {
                RegionGameTests.check(FC.equals(map.ownerAt(Grid.x(claimIn), Grid.z(claimIn))) && r.inside().contains(claimIn),
                    "the colony claim in town C's region beyond its ring is not inside its border");
            }
            regionOnly(TC, rc, Set.of(claimOut));
            note(String.format(Locale.ROOT, "town C's first claim: %d chunks inside %s, %d overflow (its colony claim next door)",
                r.inside().size(), rc.id, r.outside().size()));
            next(Stage.BUY);
        }

        // --------------------------------------------------------------------------------------------- buying (part 3)

        private static String key(final Component c)
        {
            return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
        }

        /** The chunks within the radius of a town's chunk that it may buy now, sorted by chunk key. */
        private List<Long> forSale(final NationsService svc, final Nation n, final String town)
        {
            final Settlement t = svc.state().settlement(town);
            final List<Long> ok = new ArrayList<>();
            for (int dx = -6; dx <= 6; dx++)
            {
                for (int dz = -6; dz <= 6; dz++)
                {
                    if (BorderService.quote(svc, n, town, dim, (t.x >> 4) + dx, (t.z >> 4) + dz).ok())
                    {
                        ok.add(Grid.key((t.x >> 4) + dx, (t.z >> 4) + dz));
                    }
                }
            }
            ok.sort(Comparator.naturalOrder());
            return ok;
        }

        private void buy(final NationsService svc)
        {
            final WorldState state = svc.state();
            final BorderMap map = BorderService.map(dim);
            final ServerPlayer player = QuietPlayer.create(nether, "CNBorderBuyer");
            final String uuid = player.getStringUUID();
            RegionGameTests.check("colonynations.overhaul.buy.rank".equals(key(BorderService.buy(svc, player, state.nation(FA), TA, dim, 0, 0))),
                "a stranger was not refused for rank");
            String town = null;
            List<Long> ok = List.of();
            for (final String id : List.of(TC, TA, TB))
            {
                ok = forSale(svc, state.nation(state.settlement(id).nation), id);
                if (!ok.isEmpty())
                {
                    town = id;
                    break;
                }
            }
            if (town == null)
            {
                note("no chunk for sale within 6 chunks of any test town (their regions are full); purchase left to the unit tests");
                next(Stage.DAYS);
                return;
            }
            final Settlement t = state.settlement(town);
            final Nation n = state.nation(t.nation);
            // the town's faction becomes the buyer's for this stage only
            n.kind = NationKind.PLAYER;
            n.ownerUuid = uuid;
            n.members.put(uuid, FactionRank.SOVEREIGN);
            try
            {
                RegionGameTests.check("colonynations.overhaul.buy.no.held".equals(key(BorderService.buy(svc, player, n, town, dim, t.x >> 4, t.z >> 4))),
                    "the town's own chunk was not refused as held");
                final long k = ok.get(0);
                final BorderService.Quote q = BorderService.quote(svc, n, town, dim, Grid.x(k), Grid.z(k));
                final int price = q.price();
                RegionGameTests.check(price > 0, "a chunk for sale has no price");
                final double before = MoneyLedger.record(state).book(n.id).total(false, state.day, 30).getOrDefault("land", 0.0);
                player.getInventory().add(new ItemStack(Items.EMERALD, price + 5));
                final Component done = BorderService.buy(svc, player, n, town, dim, Grid.x(k), Grid.z(k));
                RegionGameTests.check("colonynations.overhaul.buy.done".equals(key(done)), "the purchase of " + Grid.x(k) + "," + Grid.z(k) + " failed: "
                    + done.getString());
                RegionGameTests.check(player.getInventory().countItem(Items.EMERALD) == 5, "the buyer has " + player.getInventory().countItem(Items.EMERALD)
                    + " emeralds left, not 5");
                RegionGameTests.check(n.id.equals(map.ownerAt(Grid.x(k), Grid.z(k))) && map.record(town).inside().contains(k),
                    "the bought chunk is not inside the town's border");
                RegionGameTests.check(map.record(town).bought == 1, "the town's border counts " + map.record(town).bought + " chunks bought");
                final double after = MoneyLedger.record(state).book(n.id).total(false, state.day, 30).getOrDefault("land", 0.0);
                RegionGameTests.check(Math.abs(after - before - price) < 1e-6, "the faction's books show " + (after - before) + " spent on land, not "
                    + price);
                note(String.format(Locale.ROOT, "%s bought chunk %d,%d for %s at %d emeralds", n.id, Grid.x(k), Grid.z(k), t.name, price));
                final List<Long> next = forSale(svc, n, town);
                if (!next.isEmpty())
                {
                    final long k2 = next.get(0);
                    final int price2 = BorderService.quote(svc, n, town, dim, Grid.x(k2), Grid.z(k2)).price();
                    player.getInventory().clearContent();
                    player.getInventory().add(new ItemStack(Items.EMERALD, price2 - 1));
                    final Component poor = BorderService.buy(svc, player, n, town, dim, Grid.x(k2), Grid.z(k2));
                    RegionGameTests.check("colonynations.overhaul.buy.too_poor".equals(key(poor)), "a purchase one emerald short was not refused: "
                        + poor.getString());
                    RegionGameTests.check(player.getInventory().countItem(Items.EMERALD) == price2 - 1, "a refused purchase took emeralds");
                    RegionGameTests.check(map.ownerAt(Grid.x(k2), Grid.z(k2)) == null && map.record(town).bought == 1, "a refused purchase changed the border");
                    note("a purchase one emerald short (" + (price2 - 1) + " of " + price2 + ") was refused and took nothing");
                }
            }
            finally
            {
                n.kind = NationKind.AI;
                n.ownerUuid = null;
                n.members.remove(uuid);
            }
            next(Stage.DAYS);
        }

        /** Every chunk inside the town's border lies in its region; the chunks outside are only those allowed. */
        private void regionOnly(final String id, final RegionRecord region, final Set<Long> allowedOutside)
        {
            final BorderMap map = BorderService.map(dim);
            final RegionStore s = store();
            final BorderRecord r = map.record(id);
            RegionGameTests.check(r != null, "no border for " + id);
            for (final long k : r.inside())
            {
                final RegionRecord at = s.regionAt(Grid.x(k), Grid.z(k));
                RegionGameTests.check(at != null && at.id.equals(region.id), id + " holds chunk " + Grid.x(k) + "," + Grid.z(k) + " of " + (at == null ? "no region" : at.id)
                    + " inside its border, not of its own region " + region.id);
            }
            for (final long k : r.outside())
            {
                RegionGameTests.check(allowedOutside.contains(k), id + "'s border left its region at " + Grid.x(k) + "," + Grid.z(k)
                    + " (neither 03's land nor a colony claim)");
            }
        }

        // --------------------------------------------------------------------------------------------- three days

        private void days(final NationsService svc)
        {
            final BorderMap map = BorderService.map(dim);
            if (!waiting)
            {
                if (days == DAYS)
                {
                    finish(svc, map);
                    return;
                }
                svc.advanceDays(1);
                days++;
                dayTarget = svc.state().day;
                waiting = true;
                stageTicks = 0;
                return;
            }
            for (final String id : List.of(TA, TB, TC))
            {
                final BorderRecord r = map.record(id);
                if (r == null || r.lastDay != dayTarget)
                {
                    RegionGameTests.check(stageTicks < 2000, id + " did not grow on day " + dayTarget + " after " + stageTicks + " ticks");
                    return;
                }
            }
            if (!settled(svc, map))
            {
                RegionGameTests.check(stageTicks < 2000, "03's engine did not write day " + dayTarget + "'s borders after " + stageTicks + " ticks");
                return;
            }
            final int held = agree(svc, map);
            regionOnly(TA, ra, movedOut.get(TA));
            regionOnly(TB, rb, movedOut.get(TB));
            regionOnly(TC, rc, Set.of(claimOut));
            int sum = 0;
            for (final BorderRecord r : map.records())
            {
                sum += r.size();
            }
            RegionGameTests.check(sum == map.size(), "the borders hold " + map.size() + " chunks but their records " + sum + " (a chunk in two borders)");
            note(String.format(Locale.ROOT, "day %d: %d chunks held; A %d (+%d), B %d (+%d), C %d (+%d); all inside their regions", dayTarget, held,
                map.record(TA).size(), map.record(TA).acquired, map.record(TB).size(), map.record(TB).acquired, map.record(TC).size(),
                map.record(TC).acquired));
            waiting = false;
        }

        private void finish(final NationsService svc, final BorderMap map)
        {
            for (final String id : List.of(TA, TB, TC))
            {
                final BorderRecord r = map.record(id);
                RegionGameTests.check(r.acquired > 0 || r.surplus > 0, id + " neither grew nor filled its region in " + DAYS + " days of culture "
                    + CULTURE);
            }
            final OverhaulPerf.Unit u = RegionService.perf().unit("border.update");
            final OverhaulPerf.Unit m = RegionService.perf().unit("border.migrate");
            note(String.format(Locale.ROOT, "worst border update tick %.3f ms (limit %.3f ms), worst migration tick %.3f ms over %d tries",
                u == null ? 0 : u.worstNanos() / 1e6, TICK_LIMIT_NANOS * factor / 1e6, m == null ? 0 : m.worstNanos() / 1e6, m == null ? 0 : m.count()));
            stage = Stage.DONE;
            release();
            note("PASSED");
        }

        void release()
        {
            BorderService.testDimension = null;
            BorderService.testClaims = null;
            BorderService.testCulture = null;
            final NationsService svc = NationsService.of(over.getServer());
            if (dim != null)
            {
                final TerritoryService.Dim t = svc.territory().dim(dim);
                if (t != null)
                {
                    t.engine.setOwnerSource(null);
                }
                BorderService.forget(dim);
                final WorldState state = svc.state();
                for (final String id : List.of(TA, TB, TC))
                {
                    state.settlements.remove(id);
                }
                for (final String id : List.of(FA, FB, FC))
                {
                    state.nations.remove(id);
                }
                state.overhaul.migrations.remove(dim);
                state.overhaul.borders.values().removeIf(b -> dim.equals(b.dimension));
                RegionService.testSource = null;
                RegionService.forget(dim);
            }
            NationsGameTests.undrive(this);
        }

        void succeed(final GameTestHelper helper)
        {
            helper.succeedWhen(() -> {
                if (stage == Stage.FAILED)
                {
                    throw new GameTestAssertException(failure);
                }
                if (stage != Stage.DONE)
                {
                    throw new GameTestAssertException("waiting: " + stage);
                }
            });
        }
    }

    @GameTest(template = "empty", timeoutTicks = 12000, batch = "colonynations_borders")
    public static void cultureBordersKeepEveryChunkAndNeverLeaveTheirRegion(final GameTestHelper helper)
    {
        final Run run = new Run(helper.getLevel());
        NationsGameTests.drive(run);
        run.succeed(helper);
    }
}
