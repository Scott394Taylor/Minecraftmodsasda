package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.BankruptcyEvent;
import com.aexm.colonynations.api.event.TreasuryChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Emerald Economy (Factions module 06) Phase 1a on a real server (docs/economy/design.md sections 2.7 and 18): an AI
 * faction that cannot pay its upkeep runs up arrears, goes bankrupt, loses Stability target, and the server posts
 * {@link BankruptcyEvent} and {@link TreasuryChangedEvent} on the NeoForge bus; the public API reports the same. Lines
 * starting with {@code [colonynations-test] economy} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EconomyGameTests
{
    private static final int X = 300_000;
    private static final int Z = -12_000;
    private static final String ID = "cneco_broke";

    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private EconomyGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(BankruptcyEvent.class, e -> SEEN.add("bankrupt:" + e.factionId() + ":" + fmt(e.shortfall()) + ":" + fmt(e.arrears())));
        NeoForge.EVENT_BUS.addListener(TreasuryChangedEvent.class, e -> SEEN.add("treasury:" + e.factionId() + ":" + fmt(e.change())));
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] economy: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static String fmt(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static Nation faction(final WorldState state, final Content content)
    {
        final Nation n = new Nation();
        n.id = ID;
        n.name = ID;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Ruler of " + ID;
        final CultureDef c = content.cultures.get(n.culture);
        Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 13L, state.day, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.goal = "none";
        final Settlement s = new Settlement();
        s.id = ID + "_s0";
        s.nation = ID;
        s.name = ID + " 0";
        s.x = X;
        s.z = Z;
        s.population = 4;
        s.state = SettlementState.ABSTRACT;
        for (final String b : List.of("townhall", "residence", "farmer", "builder"))
        {
            s.buildings.add(new BuildingRecord(b, 1));
        }
        // an empty purse that already refilled today, so the treasury is all the faction has
        s.purse = 0;
        s.purseDay = state.day;
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        n.treasury.put(Treasury.CURRENCY, 1.0);
        state.nations.put(n.id, n);
        return n;
    }

    private static void cleanUp(final WorldState state)
    {
        state.nations.remove(ID);
        state.settlements.remove(ID + "_s0");
        final EconomyRecord rec = state.economy;
        if (rec != null)
        {
            rec.arrears.remove(ID);
            rec.arrearsSince.remove(ID);
            rec.dueDay.remove(ID);
            rec.books.remove(ID);
            rec.bankruptEventDay.remove(ID);
            rec.lastBankruptDay.remove(ID);
            rec.purseLogged.remove(ID + "_s0");
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_economy")
    public static void bankruptcyTriggersItsEvents(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.government() && NationsConfig.ECONOMY.get(), "the government or economy switch is off in the server config");
        listen();
        SEEN.clear();
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long day = state.day;
        cleanUp(state);
        final Nation n = faction(state, content);
        n.gov.bankrupt = false;
        final double before = GovStats.target(content, n, "stability", 50);
        // upkeep 5 against funds 1: pays 1, arrears 4, bankrupt (design 2.7)
        final double paid = Treasury.upkeep(state, n, 5, day, Category.UPKEEP);
        check(Math.abs(paid - 1) < 0.011, "paid " + paid + " of 5 with 1 in the treasury");
        check(Math.abs(Bankruptcy.arrears(state, ID) - 4) < 0.011, "arrears " + Bankruptcy.arrears(state, ID));
        check(n.gov.bankrupt, "a faction short of its upkeep is not bankrupt");
        final double after = GovStats.target(content, n, "stability", 50);
        check(before - after > 4.99 || after <= 0, "Stability target " + fmt(before) + " -> " + fmt(after) + " while bankrupt");
        final var info = NationsApi.get().flatMap(api -> api.treasury(ID)).orElseThrow(() -> new GameTestAssertException("the API does not know the faction"));
        check(info.bankrupt() && Math.abs(info.arrears() - 4) < 0.011 && info.funds() < 0.011, "API treasury: " + info);
        svc.markDirty();
        note("upkeep 5 with funds 1: paid " + fmt(paid) + ", arrears " + fmt(Bankruptcy.arrears(state, ID)) + ", Stability target " + fmt(before)
            + " -> " + fmt(after) + "; API " + info);
        helper.succeedWhen(() -> {
            check(SEEN.contains("bankrupt:" + ID + ":4.00:4.00"), "no BankruptcyEvent yet: " + SEEN);
            check(SEEN.contains("treasury:" + ID + ":-1.00"), "no TreasuryChangedEvent yet: " + SEEN);
            note("events on the bus: " + SEEN);
            cleanUp(state);
            svc.markDirty();
        });
    }

    /**
     * Phase 4b part 1 (design 5.1, 5.2, 20.11): the server reads emerald country from the biome tag and from the biomes'
     * own ore features, and samples a town's richness from the biome source without loading a chunk.
     */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_economy")
    public static void emeraldCountryIsReadWithoutLoadingChunks(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final java.util.Set<String> set = com.aexm.colonynations.core.EmeraldCountryService.scan(level.getServer());
        final List<String> vanilla = List.of("minecraft:cherry_grove", "minecraft:frozen_peaks", "minecraft:grove",
            "minecraft:jagged_peaks", "minecraft:meadow", "minecraft:snowy_slopes", "minecraft:stony_peaks",
            "minecraft:windswept_forest", "minecraft:windswept_gravelly_hills", "minecraft:windswept_hills");
        for (final String b : vanilla)
        {
            check(set.contains(b), "emerald country lacks " + b + ": " + set);
        }
        check(!set.contains("minecraft:plains") && !set.contains("minecraft:desert"), "plains or desert counted as emerald country: " + set);
        // The ore scan alone (not the tag) finds the vanilla ten.
        final net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> reg =
            level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        int byOre = 0;
        for (final String b : vanilla)
        {
            final var biome = reg.get(net.minecraft.resources.ResourceLocation.parse(b));
            check(biome != null, "biome " + b + " is not registered");
            if (com.aexm.colonynations.core.EmeraldCountryService.placesEmerald(biome))
            {
                byOre++;
            }
        }
        final var plains = reg.get(net.minecraft.resources.ResourceLocation.parse("minecraft:plains"));
        check(plains != null && !com.aexm.colonynations.core.EmeraldCountryService.placesEmerald(plains), "plains place emerald ore");
        check(byOre == vanilla.size(), "the ore scan found " + byOre + " of the 10 vanilla emerald biomes");
        // Richness far from anything loaded: no chunk is loaded or generated for it.
        final int fx = X + 160_000;
        final int fz = Z + 160_000;
        check(!level.hasChunk(fx >> 4, fz >> 4), "the far chunk was loaded before the test");
        final long t0 = System.nanoTime();
        final double r = com.aexm.colonynations.core.EmeraldCountryService.richnessNow(level, fx, fz);
        final long nanos = System.nanoTime() - t0;
        check(r >= 0 && r <= 1, "richness " + r + " is outside 0..1");
        check(!level.hasChunk(fx >> 4, fz >> 4), "sampling richness loaded the chunk");
        note("emerald country: " + set.size() + " biomes, ore scan " + byOre + " of 10 vanilla, richness at " + fx + "," + fz + " = " + r
            + " (" + com.aexm.colonynations.core.EmeraldCountryService.biomeAt(level, fx >> 4, fz >> 4) + "), 81 lookups in "
            + (nanos / 1000) + " us");
        // Phase 4b part 3 (design 5.3): R_near around the same spot, also from the biome source only.
        final java.util.List<int[]> towns = List.of(new int[] {fx >> 4, fz >> 4});
        final int points = com.aexm.colonynations.economy.geo.EmeraldPolitics.points(towns,
            com.aexm.colonynations.economy.geo.EmeraldPolitics.NEAR_REACH, com.aexm.colonynations.economy.geo.EmeraldPolitics.NEAR_STEP).size();
        final long t1 = System.nanoTime();
        final double near = com.aexm.colonynations.core.EmeraldCountryService.nearNow(level, towns);
        final long nearNanos = System.nanoTime() - t1;
        check(near >= 0 && near <= 1, "R_near " + near + " is outside 0..1");
        check(!level.hasChunk(fx >> 4, fz >> 4) && !level.hasChunk((fx >> 4) + 24, fz >> 4), "sampling R_near loaded a chunk");
        note("R_near at " + fx + "," + fz + " = " + near + " over " + points + " points in " + (nearNanos / 1000) + " us");
        helper.succeed();
    }
}
