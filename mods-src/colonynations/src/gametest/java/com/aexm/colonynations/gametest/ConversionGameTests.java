package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Missions;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Spread;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Religion (spec 07) Phase 3 in-game test (docs/religion/design.md section 17; batch {@code colonynations_conversion}):
 * contact conversion on a real MineColonies colony follows the formula of design 7.1 for every citizen, with the spouse
 * read from MineColonies ({@code ICitizenData#getPartner()}, {@code api/colony/ICitizenData.java:286} at tag
 * v1.21.1-1.1.1420).
 * <ol>
 *   <li>A Mining Free Town (Latin Christianity, toleration) with a real colony of 8 citizens is counted once. Then 4 are
 *       made Latin and 4 Norse, all at devotion 20 with a faith given yesterday, and one Norse citizen is married to a
 *       Latin one ({@code ICitizenData#setPartner(int)}, {@code :322}; {@code CitizenData#getPartner()} reads the partner
 *       by id, {@code core/colony/CitizenData.java:1975}).</li>
 *   <li>Round A: the base chance is chosen so that the married citizen converts only if the spouse counts: their roll lies
 *       between the chance without a spouse and the chance with one. Every citizen's outcome must equal
 *       {@code Spread.pick(Spread.chances(...), Religion.unit(uuid|convert|day))} with the personal share the test
 *       computes from the colony itself, and the town's converts line must match.</li>
 *   <li>Round B: a base of 1000 (every chance clamps at 1): every citizen not converted in round A and with any chance
 *       converts, a convert of round A does not convert again the same day (D-R37), and at least one person converted in
 *       all.</li>
 * </ol>
 * The test sets {@link Spread#settings} for its own synchronous tick only; the next server tick reads the config again.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConversionGameTests
{
    private static final int X = 289_000;
    private static final int Z = 50_000;
    private static final String AI = "cnv_ai";
    private static final String CAPITAL = AI + "_cap";
    private static final String TOWN = AI + "_real";
    private static final String LATIN = "latin_christianity";
    private static final String NORSE = "norse";
    private static final int PEOPLE = 8;

    private ConversionGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] conversion: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            note("FAILED " + what);
            throw new GameTestAssertException(what);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_conversion")
    public static void realCitizensConvertByTheFormula(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.loaded() && NationsConfig.ENABLED.get() && Religion.settings.enabled(), "Colony Nations or religion.enabled is off");
        check(Spread.settings.enabled(), "religion.conversion is off in the config");
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long nextId = state.nextId;
        final List<long[]> forced = new ArrayList<>();
        final Spread.Settings configured = Spread.settings;
        IColony colony = null;
        try
        {
            final Nation ai = new Nation();
            ai.id = AI;
            ai.name = "Conversion Test Town";
            ai.culture = "northfolk";
            ai.government = "mining_free_town";
            ai.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(ai.culture);
            Governments.setUp(ai, content, c, "temperate", content.nameLists.get(c.names), 17L, state.day, true);
            ai.personalities = new ArrayList<>();
            ai.gov.traits.clear();
            ai.gov.leaderTraits.clear();
            final Settlement cap = settlement(level, ai, CAPITAL, X + 400, 20, SettlementState.ABSTRACT);
            ai.capital = cap.id;
            state.nations.put(ai.id, ai);

            final int cx = X >> 4;
            final int cz = Z >> 4;
            for (int dx = -2; dx <= 2; dx++)
            {
                for (int dz = -2; dz <= 2; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
            final BlockPos centre = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, centre, FakeOwners.get(level, ai), "Conversion Test Colony", "Caledonia");
            check(colony != null, "the colony was not created");
            final Settlement real = settlement(level, ai, TOWN, X, PEOPLE, SettlementState.REAL);
            real.colonyId = colony.getID();
            final List<ICitizenData> people = new ArrayList<>();
            for (int i = 0; i < PEOPLE; i++)
            {
                final ICitizenData d = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(centre.above())), true);
                check(d != null, "citizen " + i + " was not created");
                people.add(d);
            }

            check(ReligionService.run(svc).ran(), "the first daily run did not run");
            final ReligionRecord rec = state.religion;
            final ReligionRecord.State st = rec.state(AI);
            check(st != null && LATIN.equals(st.religion) && Religion.TOLERATION.equals(st.policy),
                "state religion " + (st == null ? null : st.religion + " / " + st.policy));
            final ReligionRecord.Town town = rec.town(TOWN);
            check(town.real && town.people == PEOPLE, "real town " + town.people + " people, real " + town.real);
            check(town.converts.isEmpty(), "a town's first count converted " + town.converts);

            // Make the town half Latin, half Norse; everyone may convert today.
            final long day = state.day;
            ICitizenData norseSpouse = null;
            ICitizenData latinSpouse = null;
            int children = 0;
            for (int i = 0; i < people.size(); i++)
            {
                final ICitizenData d = people.get(i);
                final ReligionRecord.Faith f = rec.faiths.get(d.getUUID().toString());
                check(f != null, "no faith for " + d.getName());
                check(f.sinceDay == day, "a first count gives the faith today, not on day " + f.sinceDay);
                f.tradition = i % 2 == 0 ? NORSE : LATIN;
                f.devotion = 20;
                f.captive = false;
                f.sinceDay = day - 1;
                if (d.isChild())
                {
                    children++;
                    continue;
                }
                if (norseSpouse == null && NORSE.equals(f.tradition))
                {
                    norseSpouse = d;
                }
                else if (latinSpouse == null && LATIN.equals(f.tradition))
                {
                    latinSpouse = d;
                }
            }
            check(norseSpouse != null && latinSpouse != null, "no adult Norse and Latin citizen to marry");
            norseSpouse.setPartner(latinSpouse.getId());
            latinSpouse.setPartner(norseSpouse.getId());
            final ICitizenData readBack = norseSpouse.getPartner();
            check(readBack != null && readBack.getId() == latinSpouse.getId(), "MineColonies did not read the partner back: " + readBack);
            final Map<String, Double> pull = Spread.borderPull(state, content, configured, null).get(TOWN);
            check(pull == null || pull.isEmpty(), "another faction pulls on the test town: " + pull);
            check(!Missions.channels(rec, day).containsKey(TOWN), "a mission or congregation pulls on the test town (Phase 4a)");

            // Round A: the married citizen's roll sits between their chance without and with the spouse.
            final String key = norseSpouse.getUUID().toString();
            final double roll = Religion.unit(key + "|convert|" + day);
            final Map<String, Double> townShare = townShare(rec, people);
            final Spread.Settings one = configured.withBase(1.0);
            final double with = Spread.chances(content, one, NORSE, 20, Spread.personalShare(townShare, LATIN, List.of()), null, LATIN, st.policy)
                .getOrDefault(LATIN, 0.0);
            final double without = Spread.chances(content, one, NORSE, 20, townShare, null, LATIN, st.policy).getOrDefault(LATIN, 0.0);
            check(with > without && without > 0, "the spouse does not raise the chance: " + without + " -> " + with);
            check(roll > 1e-6, "the married citizen's roll is " + roll);
            final double base = 2 * roll / (with + without);
            Spread.settings = configured.withBase(base);
            final Map<String, String> wantA = expected(rec, people, content, st, day);
            check(LATIN.equals(wantA.get(key)), "the formula says the married citizen stays Norse at base " + base);
            final Map<String, String> before = traditions(rec, people);
            check(ReligionService.run(svc).ran(), "round A did not run");
            final Map<String, Integer> convertsA = compare(rec, people, before, wantA, day, "A");
            check(rec.town(TOWN).converts.equals(convertsA), "town converts " + rec.town(TOWN).converts + " vs " + convertsA);
            note(String.format(Locale.ROOT, "round A at base %.4f: married Norse citizen %s, roll %.4f, chance %.4f without the spouse and %.4f with: converted; "
                + "%d converts %s, %d children kept out; PASSED", base, norseSpouse.getName(), roll, without * base, Math.min(1, with * base),
                convertsA.values().stream().mapToInt(Integer::intValue).sum(), convertsA, children));

            // Round B: every chance clamps at 1; today's converts keep their new faith.
            Spread.settings = configured.withBase(1000);
            final Map<String, String> wantB = expected(rec, people, content, st, day);
            check(!wantB.containsKey(key), "a convert of today rolled again");
            final Map<String, String> beforeB = traditions(rec, people);
            check(ReligionService.run(svc).ran(), "round B did not run");
            final Map<String, Integer> convertsB = compare(rec, people, beforeB, wantB, day, "B");
            check(rec.town(TOWN).converts.equals(convertsB), "town converts " + rec.town(TOWN).converts + " vs " + convertsB);
            int stayed = 0;
            for (final ICitizenData d : people)
            {
                final ReligionRecord.Faith f = rec.faiths.get(d.getUUID().toString());
                if (!d.isChild() && f.sinceDay < day && !wantB.containsKey(d.getUUID().toString()))
                {
                    stayed++;
                }
            }
            final int all = convertsA.values().stream().mapToInt(Integer::intValue).sum() + convertsB.values().stream().mapToInt(Integer::intValue).sum();
            check(all >= 1, "nobody converted in either round");
            note("round B at base 1000: " + convertsB + ", " + stayed + " adults with no chance left; today's converts did not roll again; "
                + "town now " + rec.town(TOWN).counts + "; PASSED");
        }
        finally
        {
            Spread.settings = configured;
            if (colony != null)
            {
                try
                {
                    for (final ICitizenData d : List.copyOf(colony.getCitizenManager().getCitizens()))
                    {
                        d.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                        colony.getCitizenManager().removeCivilian(d);
                        state.religion.faiths.remove(d.getUUID().toString());
                    }
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] conversion: could not delete colony: {}", e.toString());
                }
            }
            state.settlements.remove(CAPITAL);
            state.settlements.remove(TOWN);
            state.nations.remove(AI);
            state.religion.states.remove(AI);
            state.religion.towns.remove(CAPITAL);
            state.religion.towns.remove(TOWN);
            state.ledgers.remove(AI);
            state.nextId = nextId;
            for (final long[] f : forced)
            {
                level.setChunkForced((int) f[0], (int) f[1], false);
            }
            svc.markDirty();
        }
        helper.succeed();
    }

    /** The town's share of each tradition among its free citizens with a faith, children included (as ReligionDay counts). */
    private static Map<String, Double> townShare(final ReligionRecord rec, final List<ICitizenData> people)
    {
        final Map<String, Integer> counts = new LinkedHashMap<>();
        int n = 0;
        for (final ICitizenData d : people)
        {
            final ReligionRecord.Faith f = rec.faiths.get(d.getUUID().toString());
            if (f != null && !f.captive)
            {
                counts.merge(f.tradition, 1, Integer::sum);
                n++;
            }
        }
        final Map<String, Double> out = new LinkedHashMap<>();
        final int all = n;
        counts.forEach((k, v) -> out.put(k, v / (double) all));
        return out;
    }

    private static Map<String, String> traditions(final ReligionRecord rec, final List<ICitizenData> people)
    {
        final Map<String, String> out = new HashMap<>();
        for (final ICitizenData d : people)
        {
            out.put(d.getUUID().toString(), rec.faiths.get(d.getUUID().toString()).tradition);
        }
        return out;
    }

    /**
     * Each citizen who converts today by design 7.1, computed here from the colony itself: the personal share from the
     * town, the spouse ({@code ICitizenData#getPartner()}) and the coworkers ({@code ICitizenData#getWorkBuilding()},
     * {@code api/colony/ICitizenData.java:60}), and the citizen's own draw.
     */
    private static Map<String, String> expected(final ReligionRecord rec, final List<ICitizenData> people, final Content content,
                                                final ReligionRecord.State st, final long day)
    {
        final Map<String, Double> townShare = townShare(rec, people);
        final Map<String, String> out = new LinkedHashMap<>();
        for (final ICitizenData d : people)
        {
            final String uuid = d.getUUID().toString();
            final ReligionRecord.Faith f = rec.faiths.get(uuid);
            if (f == null || f.captive || d.isChild() || f.sinceDay >= day)
            {
                continue;
            }
            final ICitizenData partner = d.getPartner();
            final ReligionRecord.Faith pf = partner == null ? null : rec.faiths.get(partner.getUUID().toString());
            final List<String> coworkers = new ArrayList<>();
            final IBuilding work = d.getWorkBuilding();
            if (work != null)
            {
                for (final ICitizenData o : people)
                {
                    final ReligionRecord.Faith of = rec.faiths.get(o.getUUID().toString());
                    if (o != d && of != null && !of.captive && o.getWorkBuilding() != null && o.getWorkBuilding().getPosition().equals(work.getPosition()))
                    {
                        coworkers.add(of.tradition);
                    }
                }
            }
            final Map<String, Double> share = Spread.personalShare(townShare, pf == null || pf.captive ? null : pf.tradition, coworkers);
            final String to = Spread.pick(Spread.chances(content, Spread.settings, f.tradition, f.devotion, share, null, st.religion, st.policy),
                Religion.unit(uuid + "|convert|" + day));
            if (to != null)
            {
                out.put(uuid, to);
            }
        }
        return out;
    }

    /** Checks every citizen against the expected outcome and returns the converts as "from>to" counts. */
    private static Map<String, Integer> compare(final ReligionRecord rec, final List<ICitizenData> people, final Map<String, String> before,
                                                final Map<String, String> want, final long day, final String round)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (final ICitizenData d : people)
        {
            final String uuid = d.getUUID().toString();
            final ReligionRecord.Faith f = rec.faiths.get(uuid);
            final String to = want.get(uuid);
            if (to == null)
            {
                check(f.tradition.equals(before.get(uuid)), "round " + round + ": " + d.getName() + " changed from " + before.get(uuid) + " to "
                    + f.tradition + " against the formula");
                continue;
            }
            check(to.equals(f.tradition) && f.sinceDay == day, "round " + round + ": " + d.getName() + " should be " + to + " since day " + day
                + ", is " + f.tradition + " since day " + f.sinceDay);
            out.merge(before.get(uuid) + ">" + to, 1, Integer::sum);
        }
        return out;
    }

    private static Settlement settlement(final ServerLevel level, final Nation n, final String id, final int x, final int population,
                                         final SettlementState st)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.dimension = level.dimension().location().toString();
        s.x = x;
        s.z = Z;
        s.population = population;
        s.state = st;
        s.buildings.add(new BuildingRecord("townhall", 1));
        n.settlements.add(s.id);
        NationsService.of(level.getServer()).state().settlements.put(s.id, s);
        return s;
    }
}
