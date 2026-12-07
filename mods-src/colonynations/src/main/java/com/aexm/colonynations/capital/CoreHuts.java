package com.aexm.colonynations.capital;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The 15 core buildings as huts for players (Capitals Phase 5 part 2, docs/capitals/design.md 7.1, 7.5 and 15.14): ids,
 * block and job names, the job slots per level and the stock citizen models. Pure, so the tables are tested without the
 * game.
 * <p>
 * The jobs are fixed here because MineColonies' job and building registries close at start-up, before the datapack's
 * {@code core_buildings/<id>.json} loads; {@code CoreHutsTest} fails when the two lists drift apart. The Great Temple's
 * worker is the Religion module's clergy (design 13, agreed with that thread), so it registers no job of its own.
 */
public final class CoreHuts
{
    public static final String GREAT_TEMPLE = "great_temple";

    /** Design 7.3's 15 types in table order, each with its jobs (the generator's {@code CORE[...]["jobs"]}). */
    public static final Map<String, List<String>> JOBS;

    /** The same 15 ids in table order. */
    public static final List<String> TYPES;

    /**
     * The forms each core building has shipped blueprints for ({@code tools/capitalgen/archetypes.py} FORMS): the neutral
     * {@code default} plan (Phase 6 part 1, design 15.17), then the government forms Historical Basis 21 documents
     * (part 2, design 15.19), in the generator's order. {@code CapitalHutsTest} compares them with the generator's
     * digests.
     */
    public static final Map<String, List<String>> FORMS;

    static
    {
        final Map<String, List<String>> j = new LinkedHashMap<>();
        j.put("grand_market", List.of("merchant"));
        j.put("treasury_mint", List.of("minter"));
        j.put("merchant_harbor", List.of("harbourmaster", "sailor"));
        j.put("royal_storehouse", List.of("storekeeper"));
        j.put("relay_hub", List.of("runner", "caravaneer"));
        j.put("arsenal", List.of("shipwright", "armourer"));
        j.put("great_mine", List.of("miner", "smelter"));
        j.put("agricultural_works", List.of("farmer", "herder"));
        j.put("craft_quarter", List.of("master_artisan"));
        j.put("garrison", List.of("drillmaster"));
        j.put(GREAT_TEMPLE, List.of("clergy"));
        j.put("monastery_school", List.of("teacher"));
        j.put("ritual_site", List.of("keeper"));
        j.put("monument", List.of("mason"));
        j.put("observatory", List.of("astronomer"));
        JOBS = Collections.unmodifiableMap(j);
        TYPES = List.copyOf(j.keySet());
        final Map<String, List<String>> f = new LinkedHashMap<>();
        for (final String type : TYPES)
        {
            f.put(type, List.of("default"));
        }
        f.put("grand_market", List.of("default", "holy_lordship", "mining_free_town", "sultanate"));
        f.put("treasury_mint", List.of("default", "mining_free_town"));
        f.put("royal_storehouse", List.of("default", "pharaonic_throne", "sapa_empire"));
        f.put("relay_hub", List.of("default", "sapa_empire"));
        f.put("arsenal", List.of("default", "jarldom", "merchant_republic", "polis"));
        f.put("craft_quarter", List.of("default", "pharaonic_throne"));
        f.put("garrison", List.of("default", "military_order_state", "sultanate"));
        f.put(GREAT_TEMPLE, List.of("default", "merchant_republic", "polis", "sapa_empire", "sultanate"));
        f.put("ritual_site", List.of("default", "holy_lordship"));
        f.put("monument", List.of("default", "mining_free_town"));
        f.put("observatory", List.of("default", "holy_lordship", "shogunate"));
        FORMS = Collections.unmodifiableMap(f);
    }

    /** Max level of every core building (design 7.1). */
    public static final int MAX_LEVEL = 5;

    /** Job slots W(L) at L = 1..5 (design 7.3; {@code CoreBuildingDef.slots}' default). */
    public static final int[] SLOTS = {1, 1, 2, 2, 3};

    private CoreHuts()
    {
    }

    /** Building and block-entity type, also the blueprint name stem: {@code cn_<type>}. */
    public static String type(final String core)
    {
        return "cn_" + core;
    }

    /** Hut block and item id: {@code blockhut<type without underscores>}. */
    public static String block(final String core)
    {
        return "blockhut" + core.replace("_", "");
    }

    /** The form a government's core building is drawn in: its own documented form, else {@code default}. */
    public static String form(final String core, final String government)
    {
        final List<String> forms = FORMS.get(core);
        return forms != null && government != null && forms.contains(government) ? government : "default";
    }

    /**
     * The served path of a core building's blueprint in a {@code CapitalHuts.PACKS} pack, as
     * {@code tools/capitalgen/generate.py} path_of writes it: {@code core/<type without underscores>/<form>/cn_<type><level>.blueprint}.
     */
    public static String path(final String core, final String form, final int level)
    {
        return "core/" + core.replace("_", "") + "/" + form + "/" + type(core) + level + ".blueprint";
    }

    /** The core type of a building registry path ({@code cn_<type>}), or null. */
    public static String ofType(final String path)
    {
        if (path == null || !path.startsWith("cn_"))
        {
            return null;
        }
        final String core = path.substring(3);
        return JOBS.containsKey(core) ? core : null;
    }

    /** True for the Great Temple, whose building is Religion's temple and whose job is Religion's clergy. */
    public static boolean temple(final String core)
    {
        return GREAT_TEMPLE.equals(core);
    }

    /** Registry path of a core job ({@code core_<job>}, spaces to underscores), so no name meets MineColonies' own jobs. */
    public static String jobId(final String job)
    {
        return "core_" + job.replace(' ', '_').toLowerCase(Locale.ROOT);
    }

    /** Every core job that registers its own job entry (all but the clergy), in table order, as {type, job}. */
    public static List<String[]> ownJobs()
    {
        final List<String[]> out = new ArrayList<>();
        for (final Map.Entry<String, List<String>> e : JOBS.entrySet())
        {
            if (!temple(e.getKey()))
            {
                for (final String job : e.getValue())
                {
                    out.add(new String[] {e.getKey(), job});
                }
            }
        }
        return out;
    }

    /** The type and job of a job registry path ({@link #jobId}), or null. */
    public static String[] ofJob(final String jobPath)
    {
        for (final String[] tj : ownJobs())
        {
            if (jobId(tj[1]).equals(jobPath))
            {
                return tj;
            }
        }
        return null;
    }

    /** W(L): the building's job slots at {@code level} (0 below level 1). */
    public static int slots(final int level)
    {
        return level <= 0 ? 0 : SLOTS[Math.min(level, MAX_LEVEL) - 1];
    }

    /**
     * The slots of the building's {@code index}-th job at {@code level}: W(L) shared out in table order, the first job
     * taking the odd one (so a two-job building has its first job alone at levels 1-2).
     */
    public static int workers(final String core, final int index, final int level)
    {
        final List<String> jobs = JOBS.get(core);
        if (jobs == null || index < 0 || index >= jobs.size())
        {
            return 0;
        }
        final int w = slots(level);
        final int n = jobs.size();
        return w / n + (index < w % n ? 1 : 0);
    }

    /**
     * The job's primary and secondary skill (MineColonies {@code api/entity/citizen/Skill.java}, 1.1.1420). Game choices,
     * no historical claim.
     */
    public static List<String> skills(final String job)
    {
        return switch (job)
        {
            case "merchant", "harbourmaster" -> List.of("Adaptability", "Knowledge");
            case "minter" -> List.of("Dexterity", "Focus");
            case "sailor" -> List.of("Athletics", "Stamina");
            case "storekeeper" -> List.of("Knowledge", "Focus");
            case "runner" -> List.of("Agility", "Stamina");
            case "caravaneer" -> List.of("Stamina", "Adaptability");
            case "shipwright" -> List.of("Dexterity", "Strength");
            case "armourer" -> List.of("Strength", "Focus");
            case "miner" -> List.of("Strength", "Stamina");
            case "smelter" -> List.of("Athletics", "Strength");
            case "farmer" -> List.of("Stamina", "Athletics");
            case "herder" -> List.of("Athletics", "Agility");
            case "master_artisan" -> List.of("Creativity", "Dexterity");
            case "drillmaster" -> List.of("Strength", "Adaptability");
            case "teacher" -> List.of("Knowledge", "Intelligence");
            case "keeper" -> List.of("Mana", "Focus");
            case "mason" -> List.of("Strength", "Creativity");
            case "astronomer" -> List.of("Intelligence", "Knowledge");
            default -> throw new IllegalArgumentException("unknown core job " + job);
        };
    }

    /**
     * The stock MineColonies citizen model the worker wears (names from MineColonies 1.1.1420
     * {@code api/client/render/modeltype/ModModelTypes.java}); no new textures.
     */
    public static String model(final String job)
    {
        return switch (job)
        {
            case "merchant", "harbourmaster" -> "citizen";
            case "minter", "armourer" -> "blacksmith";
            case "sailor" -> "fisherman";
            case "storekeeper", "runner", "caravaneer" -> "courier";
            case "shipwright" -> "carpenter";
            case "miner" -> "miner";
            case "smelter" -> "smelter";
            case "farmer" -> "farmer";
            case "herder" -> "cowfarmer";
            case "master_artisan" -> "crafter";
            case "drillmaster" -> "knight";
            case "teacher", "astronomer" -> "teacher";
            case "keeper" -> "druid";
            case "mason" -> "builder";
            default -> throw new IllegalArgumentException("unknown core job " + job);
        };
    }

    // ------------------------------------------------------------------------------------------------ player rules (7.1, 7.5)

    /**
     * Design 7.1 and 7.5 for a player's hut: may {@code uuid} place {@code core} in the colony? The capital rule of the
     * capital huts first (a member of the colony's player faction, its capital, not an outpost: {@link CapitalHuts#check}),
     * then {@link #admit}. Any capital-hut refusal reads as {@code NOT_CAPITAL}.
     */
    public static CoreBuildings.Check place(final WorldState state, final Content content, final String dimension, final int colonyId,
                                            final String uuid, final String core, final long day, final Set<String> modulesOff)
    {
        if (!CoreBuildings.settings.enabled())
        {
            return CoreBuildings.Check.DISABLED;
        }
        if (CapitalHuts.check(state, true, dimension, colonyId, uuid, "", null) != CapitalHuts.Refusal.OK)
        {
            return CoreBuildings.Check.NOT_CAPITAL;
        }
        return admit(state, content, dimension, colonyId, core, day, modulesOff);
    }

    /**
     * The same without the placing player (the take-down net one tick after a hut entered a colony): the colony is its
     * player faction's capital, then {@link CoreBuildings#check} (unlock, one of each, a free slot not cooling down, the
     * module). Funds are not checked: a player's faction pays its fees as dues (D-C64).
     */
    public static CoreBuildings.Check admit(final WorldState state, final Content content, final String dimension, final int colonyId,
                                            final String core, final long day, final Set<String> modulesOff)
    {
        if (!CoreBuildings.settings.enabled())
        {
            return CoreBuildings.Check.DISABLED;
        }
        if (CapitalHuts.standing(state, true, dimension, colonyId) != CapitalHuts.Refusal.OK)
        {
            return CoreBuildings.Check.NOT_CAPITAL;
        }
        final Settlement s = PlayerNations.find(state, dimension, colonyId);
        final Nation n = state.nations.get(s.nation);
        final CapitalRecord rec = state.capitals.get(n.id);
        return CoreBuildings.check(rec, n.capital, s.id, n.government == null ? null : content.coreUnlocks.get(n.government),
            content.coreBuildings.get(core), CoreBuildings.settings.slots(), day, 0, -1, modulesOff);
    }

    /**
     * Upgrades and a standing hut: the colony is still its player faction's capital and the government still unlocks the
     * type (a hut that stays after a capital move or a reform is idle or disabled, design 7.7, and is not upgraded).
     */
    public static CoreBuildings.Check standing(final WorldState state, final Content content, final String dimension, final int colonyId,
                                               final String core)
    {
        if (!CoreBuildings.settings.enabled())
        {
            return CoreBuildings.Check.DISABLED;
        }
        if (CapitalHuts.standing(state, true, dimension, colonyId) != CapitalHuts.Refusal.OK)
        {
            return CoreBuildings.Check.NOT_CAPITAL;
        }
        final Nation n = state.nations.get(PlayerNations.find(state, dimension, colonyId).nation);
        return CoreDay.unlock(content, n, core) == null ? CoreBuildings.Check.LOCKED : CoreBuildings.Check.OK;
    }

    /**
     * Binds an admitted hut: a {@link CapitalRecord.Core} in the lowest open slot at the hut's level (0 until the builder
     * finishes level 1), its position kept so removing the hut frees the slot. Null when no slot is open.
     */
    public static CapitalRecord.Core bind(final WorldState state, final String dimension, final int colonyId, final String core,
                                          final long pos, final int level, final long day)
    {
        final Settlement s = PlayerNations.find(state, dimension, colonyId);
        final Nation n = s == null || s.nation == null ? null : state.nations.get(s.nation);
        if (n == null)
        {
            return null;
        }
        final CapitalRecord rec = state.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
        final CapitalRecord.Core c = CoreBuildings.build(rec, n.capital, core, CoreBuildings.settings.slots(), day);
        if (c != null)
        {
            c.level = Math.max(0, Math.min(level, MAX_LEVEL));
            c.pos = pos;
        }
        return c;
    }

    /** The bound building of a player's hut at {@code pos} in settlement {@code settlementId}, or null. */
    public static CapitalRecord.Core at(final CapitalRecord rec, final String settlementId, final String core, final long pos)
    {
        if (rec == null)
        {
            return null;
        }
        for (final CapitalRecord.Core c : rec.core)
        {
            if (c.pos == pos && c.type.equals(core) && c.settlement.equals(settlementId))
            {
                return c;
            }
        }
        return null;
    }

    /**
     * Dawn sync of a player's real hut (design 7.3): level and workers from the colony. A level reached since the last sync
     * costs fee(L) = f x L as a due (the first level less the rebuild discount, design 4.5); a lower level (deconstruction)
     * gives nothing back. Returns the fee booked (0 when the economy module is off: no dues then).
     */
    public static double sync(final WorldState state, final Content content, final Nation n, final CapitalRecord rec,
                              final CapitalRecord.Core c, final int level, final int workers, final long day, final boolean economy)
    {
        final int l = Math.max(0, Math.min(level, MAX_LEVEL));
        double fee = 0;
        final CoreBuildingDef def = content.coreBuildings.get(c.type);
        if (def != null && l > c.level)
        {
            for (int x = c.level + 1; x <= l; x++)
            {
                double discount = 0;
                if (x == 1)
                {
                    discount = CoreBuildings.discount(rec, day, Capitals.settings.rebuildDiscount());
                    if (discount > 0)
                    {
                        rec.discountLeft--;
                    }
                }
                fee += CoreBuildings.fee(def, x, discount);
            }
            fee = MathUtil.round2(fee);
            if (economy && fee > 0)
            {
                Dues.add(state, n.id, Account.WORLD, fee, Category.CONSTRUCTION, day);
            }
            else
            {
                fee = 0;
            }
        }
        c.level = l;
        c.workers = Math.max(0, workers);
        return fee;
    }

    /**
     * Design 7.5: the hut is gone (removed or demolished): the slot shuts for {@code replaceCooldownDays} and the
     * replacement cost is owed. A hut that never reached level 1 frees its slot at once and costs nothing (D-C65).
     * Returns the cost booked.
     */
    public static double removed(final WorldState state, final Nation n, final CapitalRecord rec, final CapitalRecord.Core c,
                                 final long day, final boolean economy)
    {
        if (c.level <= 0)
        {
            rec.core.remove(c);
            return 0;
        }
        CoreBuildings.demolish(rec, c, day, CoreBuildings.settings.replaceCooldownDays());
        final double cost = MathUtil.round2(Math.max(0, CoreBuildings.settings.replaceCost()));
        if (economy && cost > 0 && n != null)
        {
            Dues.add(state, n.id, Account.WORLD, cost, Category.CONSTRUCTION, day);
            return cost;
        }
        return 0;
    }
}
