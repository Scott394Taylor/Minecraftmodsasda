package com.aexm.colonynations.capital;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Capitals Phase 4 (docs/capitals/design.md section 6): the six capital-only huts, pure data and the placement rule.
 * <p>
 * Names follow the Religion temple's pattern ({@code clergy/ClergyBuildings}): the building's registry path and schematic
 * name is {@code cn_<hut>} (blueprints {@code cn_<hut>1..5}, as {@code tools/capitalgen} writes them), the hut block is
 * {@code blockhut<hut without underscores>}. Worker counts per level are those the generated blueprints were laid out for
 * ({@code tools/capitalgen/huts.py}, design 6.1).
 */
public final class CapitalHuts
{
    public static final String PALACE = "palace";
    public static final String ENVOY_HALL = "envoy_hall";
    public static final String TREASURY = "treasury";
    public static final String EXCHANGE = "exchange";
    public static final String LUXURY_WORKSHOP = "luxury_workshop";
    public static final String FEAST_HALL = "feast_hall";

    /** The six huts, in design 6.1's order. */
    public static final List<String> HUTS = List.of(PALACE, ENVOY_HALL, TREASURY, EXCHANGE, LUXURY_WORKSHOP, FEAST_HALL);

    public static final int MAX_LEVEL = 5;

    /** The generated packs (design 15.6, D-C36): pack folder theme id to the Structurize pack name. */
    public static final Map<String, String> PACKS;

    /**
     * Forms per hut in the packs (tools/capitalgen/archetypes.py FORMS: 6 defaults and 20 government forms, each cited to
     * Historical Basis 21). Blueprint path: {@code capitals/<hut without _>/<form>/cn_<hut><level>.blueprint}.
     */
    public static final Map<String, List<String>> FORMS;

    static
    {
        final Map<String, String> packs = new LinkedHashMap<>();
        packs.put("medievaloak", "Colony Nations Capitals: Medieval Oak");
        packs.put("nordic", "Colony Nations Capitals: Nordic Spruce");
        packs.put("original", "Colony Nations Capitals: Minecolonies Original");
        PACKS = java.util.Collections.unmodifiableMap(packs);
        final Map<String, List<String>> forms = new LinkedHashMap<>();
        forms.put(PALACE, List.of("default", "clan_chiefdom", "ecclesiastical_principality", "holy_lordship", "jarldom", "merchant_republic",
            "military_order_state", "mining_free_town", "monarchy", "polis", "sapa_empire", "shogunate", "sultanate"));
        forms.put(ENVOY_HALL, List.of("default", "sultanate"));
        forms.put(TREASURY, List.of("default"));
        forms.put(EXCHANGE, List.of("default", "holy_lordship", "merchant_republic", "pharaonic_throne", "sapa_empire", "sultanate"));
        forms.put(LUXURY_WORKSHOP, List.of("default"));
        forms.put(FEAST_HALL, List.of("default", "clan_chiefdom", "shogunate"));
        FORMS = java.util.Collections.unmodifiableMap(forms);
    }

    /**
     * Set by the server each tick: Capitals on and {@code capitals.capitalHuts} on. Off: no new capital hut is placed and
     * none is upgraded, and the take-down net does nothing (Rule 6: huts already standing stay).
     */
    public static volatile boolean enabled = true;

    /**
     * Phase 4 part 3 (design 15.12, D-C55): days a player faction's upkeep due may stay unpaid before its capital huts work
     * at s = 0. Set by the server each tick from {@code capitals.hutUpkeepGraceDays}.
     */
    public static volatile int upkeepGraceDays = 7;

    /**
     * Governments whose Exchange is a storehouse administration (design 6.1: redistribution and rations, Historical Basis
     * 21.4 and 21.5), so it raises storehouse adequacy instead of trade income.
     */
    public static final Set<String> REDISTRIBUTION = Set.of("pharaonic_throne", "sapa_empire");

    private CapitalHuts()
    {
    }

    /** Building registry path and schematic name, e.g. {@code cn_envoy_hall}. */
    public static String type(final String hut)
    {
        return "cn_" + hut;
    }

    /** Hut block registry path, e.g. {@code blockhutenvoyhall}. */
    public static String block(final String hut)
    {
        return "blockhut" + hut.replace("_", "");
    }

    /** The hut's job (game names, design 6.1). */
    public static String job(final String hut)
    {
        return switch (hut)
        {
            case PALACE -> "steward";
            case ENVOY_HALL -> "herald";
            case TREASURY -> "treasurer";
            case EXCHANGE -> "factor";
            case LUXURY_WORKSHOP -> "artisan";
            case FEAST_HALL -> "host";
            default -> throw new IllegalArgumentException("unknown capital hut " + hut);
        };
    }

    /**
     * The job's skills, primary then secondary, as MineColonies {@code Skill} constant names (game choices, design 15.7):
     * steward Intelligence/Adaptability, herald Adaptability/Intelligence, treasurer Knowledge/Focus, factor
     * Adaptability/Knowledge, artisan Creativity/Dexterity, host Adaptability/Creativity.
     */
    public static List<String> skills(final String hut)
    {
        return switch (hut)
        {
            case PALACE -> List.of("Intelligence", "Adaptability");
            case ENVOY_HALL -> List.of("Adaptability", "Intelligence");
            case TREASURY -> List.of("Knowledge", "Focus");
            case EXCHANGE -> List.of("Adaptability", "Knowledge");
            case LUXURY_WORKSHOP -> List.of("Creativity", "Dexterity");
            case FEAST_HALL -> List.of("Adaptability", "Creativity");
            default -> throw new IllegalArgumentException("unknown capital hut " + hut);
        };
    }

    /**
     * The stock MineColonies citizen model the job wears (no new textures): path of {@code ModModelTypes} ids at tag
     * v1.21.1-1.1.1420 (api/client/render/modeltype/ModModelTypes.java): noble for steward and herald, teacher for the
     * treasurer, citizen for the factor, dyer for the artisan, cook for the host.
     */
    public static String model(final String hut)
    {
        return switch (hut)
        {
            case PALACE, ENVOY_HALL -> "noble";
            case TREASURY -> "teacher";
            case EXCHANGE -> "citizen";
            case LUXURY_WORKSHOP -> "dyer";
            case FEAST_HALL -> "cook";
            default -> throw new IllegalArgumentException("unknown capital hut " + hut);
        };
    }

    /** The served path of a blueprint in its pack (as tools/capitalgen/generate.py path_of writes it). */
    public static String path(final String hut, final String form, final int level)
    {
        return "capitals/" + hut.replace("_", "") + "/" + form + "/" + type(hut) + level + ".blueprint";
    }

    /** The hut whose job is {@code job}, or null. */
    public static String hutOfJob(final String job)
    {
        for (final String h : HUTS)
        {
            if (job(h).equals(job))
            {
                return h;
            }
        }
        return null;
    }

    /** Workers at a level (design 6.1): steward and artisan 1, 2 from level 3; the others 1. */
    public static int workers(final String hut, final int level)
    {
        if (level <= 0)
        {
            return 0;
        }
        return (PALACE.equals(hut) || LUXURY_WORKSHOP.equals(hut)) && level >= 3 ? 2 : 1;
    }

    /**
     * Lang key of a hut's name under a government (design 6.1, 15.11; written for every government by
     * {@code tools/textgen/capitals.py} from Historical Basis 21, the generic name where it names none), or the hut
     * block's generic name when the faction has no government yet.
     */
    public static String nameKey(final String hut, final String government)
    {
        return government == null || government.isBlank() ? "block.colonynations." + block(hut) : "colonynations.capital_hut." + hut + "." + government;
    }

    /** Huts with housing (design 6.1: beds in the Palace and the Envoy Hall). */
    public static boolean houses(final String hut)
    {
        return PALACE.equals(hut) || ENVOY_HALL.equals(hut);
    }

    /**
     * Residents a hut houses at a level (design 5.2, 6.1; game balance): Palace 2 x L, Envoy Hall L, the others none.
     * The generated blueprints carry the same number of beds ({@code tools/capitalgen/huts.py}).
     */
    public static int beds(final String hut, final int level)
    {
        final int l = Math.max(0, Math.min(level, MAX_LEVEL));
        return PALACE.equals(hut) ? 2 * l : ENVOY_HALL.equals(hut) ? l : 0;
    }

    /** The hut whose building type is {@code type}, or null. */
    public static String hutOfType(final String type)
    {
        for (final String h : HUTS)
        {
            if (type(h).equals(type))
            {
                return h;
            }
        }
        return null;
    }

    /** Why a capital hut may not stand at a colony (design 6.3); {@link #OK} when it may. */
    public enum Refusal
    {
        OK,
        DISABLED,
        NOT_SETTLEMENT,
        NOT_MEMBER,
        NOT_CAPITAL,
        OUTPOST,
        DUPLICATE;

        public String key()
        {
            return "colonynations.capital.place." + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Design 6.3: may player {@code uuid} have capital hut {@code hut} in the colony {@code colonyId} of {@code dimension}?
     * It must be a Colony Nations settlement of a player faction the player belongs to, that faction's capital but not an
     * outpost (an outpost capital keeps its role, R-C24, and the Outposts hut list has no capital hut), and have no
     * such hut yet ({@code existing} = the capital huts already in the colony, by hut id; one of each). Reads only.
     */
    public static Refusal check(final WorldState state, final boolean on, final String dimension, final int colonyId,
                                final String uuid, final String hut, final Set<String> existing)
    {
        if (!on)
        {
            return Refusal.DISABLED;
        }
        final Settlement s = state == null ? null : PlayerNations.find(state, dimension, colonyId);
        if (s == null || s.state == SettlementState.RUIN || s.nation == null)
        {
            return Refusal.NOT_SETTLEMENT;
        }
        final Nation n = state.nations.get(s.nation);
        if (n == null || n.ended() || n.isAi() || uuid == null || !n.members.containsKey(uuid))
        {
            return Refusal.NOT_MEMBER;
        }
        if (!s.id.equals(n.capital))
        {
            return Refusal.NOT_CAPITAL;
        }
        if (Outposts.isOutpost(s))
        {
            return Refusal.OUTPOST;
        }
        if (existing != null && existing.contains(hut))
        {
            return Refusal.DUPLICATE;
        }
        return Refusal.OK;
    }

    /**
     * Design 6.3, upgrades and the safety net: may an existing capital hut in this colony keep working (upgrade, stay)?
     * The same as {@link #check} without the duplicate rule and without a player: the colony must be its player
     * faction's capital.
     */
    public static Refusal standing(final WorldState state, final boolean on, final String dimension, final int colonyId)
    {
        return standing(state, on, dimension, colonyId, false);
    }

    /**
     * {@link #standing}, and with {@code aiCapitals} an AI faction's capital may keep its huts too (design 15.25: the AI
     * capital kit places them; the take-down net must leave them standing).
     */
    public static Refusal standing(final WorldState state, final boolean on, final String dimension, final int colonyId, final boolean aiCapitals)
    {
        if (!on)
        {
            return Refusal.DISABLED;
        }
        final Settlement s = state == null ? null : PlayerNations.find(state, dimension, colonyId);
        if (s == null || s.state == SettlementState.RUIN || s.nation == null)
        {
            return Refusal.NOT_SETTLEMENT;
        }
        final Nation n = state.nations.get(s.nation);
        if (n == null || n.ended() || n.isAi() && !aiCapitals)
        {
            return Refusal.NOT_MEMBER;
        }
        if (!s.id.equals(n.capital))
        {
            return Refusal.NOT_CAPITAL;
        }
        return Outposts.isOutpost(s) ? Refusal.OUTPOST : Refusal.OK;
    }
}
