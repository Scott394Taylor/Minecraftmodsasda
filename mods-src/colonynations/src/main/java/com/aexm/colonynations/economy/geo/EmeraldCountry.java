package com.aexm.colonynations.economy.geo;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Where emeralds come from (Emerald Economy Phase 4b part 1, docs/economy/design.md 5.1 and 5.2, spec 06 section 2.3),
 * pure. The server reads the set of "emerald" biomes at start (the biome tag {@code colonynations:emerald_biomes} and
 * every biome whose generation places an ore of {@code #c:ores/emerald}) and samples each town's surroundings once; this
 * class holds that set and does the counting and the daily mining.
 * <pre>
 *   R_s     = emerald chunks / sampled chunks, chunk centres within RADIUS chunks of the town (a (2 x RADIUS + 1)^2 square)
 *   mined_s = emeraldsPerMineLevel x R_s x sum of the town's miner levels      into the town purse (MINED), each dawn
 * </pre>
 * Only simulated AI towns mine this way; a real colony's miners mine real ore and the player decides what to do with it.
 */
public final class EmeraldCountry
{
    /** Design 5.2: without territory, the chunks within 4 of the town's centre. */
    public static final int RADIUS = 4;
    /** MineColonies' miner hut, the building type of a town's mines. */
    public static final String MINER = "miner";

    private static volatile Set<String> biomes = Set.of();
    /** Config {@code economy.geography.mining}, set by the server each dawn; off = no town mines. */
    public static volatile boolean mining = true;

    private EmeraldCountry()
    {
    }

    /** The emerald biomes read at server start (biome ids such as "minecraft:meadow"). */
    public static Set<String> biomes()
    {
        return biomes;
    }

    public static void setBiomes(final Set<String> ids)
    {
        biomes = ids == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(ids));
        scanned = ids != null;
    }

    private static volatile boolean scanned;

    /** Whether the server has read the set since it started (the first economy tick reads it). */
    public static boolean scanned()
    {
        return scanned;
    }

    /** Server stop: the set is read again by the next server (another world may have other biomes). */
    public static void reset()
    {
        biomes = Set.of();
        scanned = false;
        mining = true;
    }

    /** A short fingerprint of a biome set (sorted ids, hashed): saved with the economy record. */
    public static String fingerprint(final Set<String> ids)
    {
        final List<String> sorted = new ArrayList<>(ids == null ? Set.of() : ids);
        Collections.sort(sorted);
        return sorted.size() + ":" + Integer.toHexString(String.join(",", sorted).hashCode());
    }

    /**
     * The set read at start against the one the towns were sampled with: when it differs, every town's richness goes
     * back to unsampled (-1). Returns how many towns must sample again.
     */
    public static int applySet(final WorldState state, final Set<String> ids)
    {
        setBiomes(ids);
        final com.aexm.colonynations.economy.EconomyRecord rec = MoneyLedger.record(state);
        final String f = fingerprint(ids);
        if (f.equals(rec.emeraldSet))
        {
            return 0;
        }
        rec.emeraldSet = f;
        rec.near.clear();
        int n = 0;
        for (final Settlement s : state.settlements.values())
        {
            if (s.emeraldRichness >= 0)
            {
                s.emeraldRichness = -1;
                n++;
            }
        }
        return n;
    }

    /** The biome id at a chunk's centre; supplied by the server from the biome source, never by loading the chunk. */
    @FunctionalInterface
    public interface BiomeAt
    {
        String biome(int chunkX, int chunkZ);
    }

    /** R: the share of the (2r + 1)^2 chunks around (cx, cz) whose biome is in {@link #biomes()}. */
    public static double richness(final BiomeAt at, final int chunkX, final int chunkZ, final int radius)
    {
        final Set<String> set = biomes;
        int n = 0;
        int hit = 0;
        for (int dx = -radius; dx <= radius; dx++)
        {
            for (int dz = -radius; dz <= radius; dz++)
            {
                final String b = at.biome(chunkX + dx, chunkZ + dz);
                n++;
                if (b != null && set.contains(b))
                {
                    hit++;
                }
            }
        }
        return n == 0 ? 0 : Math.round((double) hit / n * 1000) / 1000.0;
    }

    /** The sum of a town's miner levels. */
    public static int mineLevels(final Settlement s)
    {
        int sum = 0;
        for (final BuildingRecord b : s.buildings)
        {
            if (b != null && MINER.equals(b.type))
            {
                sum += Math.max(0, b.level);
            }
        }
        return sum;
    }

    /** What a town mines a day: e x R x mine levels (0 until it is sampled). */
    public static double mined(final PriceRulesDef rules, final double richness, final int mineLevels)
    {
        return richness <= 0 || mineLevels <= 0 ? 0 : Math.max(0, rules.emeraldsPerMineLevel * richness * mineLevels);
    }

    /** Whether a town mines in the simulation: an AI town, simulated or materialized, sampled, not a ruin. */
    public static boolean mines(final WorldState state, final Settlement s)
    {
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        return n != null && n.isAi() && !n.ended() && !s.playerOwned && s.emeraldRichness > 0
            && (s.state == SettlementState.ABSTRACT || s.state == SettlementState.REAL);
    }

    /** One town's mining today. */
    public record Mined(String settlement, String faction, double amount)
    {
    }

    /** The dawn step: every mining town's emeralds into its purse (MINED, created). Returns what each town mined. */
    public static List<Mined> dawn(final WorldState state, final Content content, final long day)
    {
        final List<Mined> out = new ArrayList<>();
        if (!EconomySettings.get().enabled() || !mining)
        {
            return out;
        }
        for (final Settlement s : new ArrayList<>(state.settlements.values()))
        {
            if (!mines(state, s))
            {
                continue;
            }
            final Nation n = state.nation(s.nation);
            final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, n));
            final double m = MathUtil.round2(mined(rules, s.emeraldRichness, mineLevels(s)));
            if (m > 0 && MoneyLedger.credit(state, Account.town(s.id), m, Category.MINED, day, null) == MoneyLedger.Result.OK)
            {
                out.add(new Mined(s.id, n.id, m));
            }
        }
        return out;
    }
}
