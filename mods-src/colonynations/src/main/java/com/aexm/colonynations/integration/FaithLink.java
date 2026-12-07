package com.aexm.colonynations.integration;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.clergy.BuildingTemple;
import com.aexm.colonynations.clergy.ClergyModules;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Rites;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Religion Phase 5a part 4 (docs/religion/design.md section 23; decision D-R4). Tells Colony Relations each citizen's
 * faith and which clergy officiate a rite, over NeoForge InterModComms like {@link RelationsLink}, so neither mod needs
 * the other on its classpath. Colony Relations 0.6.0-faith and later read three methods; older builds ignore them.
 * <ul>
 *   <li>{@value #METHOD_FAITH}: {@code Function<UUID, String>}, a citizen's tradition id, or null (unknown, Religion
 *       off, or config {@code religion.relationsLink} off).</li>
 *   <li>{@value #METHOD_AFFINITY}: {@code BiFunction<String, String, Double>}, the faith factor of two traditions in
 *       -1..+1 ({@link Rites#affinity}); Colony Relations weighs it with its own {@code faithAffinity}.</li>
 *   <li>{@value #METHOD_OFFICIANT}: {@code Function<Map<String, Object>, Map<String, Object>>}. Request keys
 *       {@code colony} (IColony), {@code rite} ({@code wedding} or {@code funeral}), {@code tradition} (the couple's
 *       shared faith, or the dead citizen's). Answer keys {@code citizen} (Integer id), {@code name} (String),
 *       {@code title} (lang key of the clergy title), {@code pos} (the temple's BlockPos); null when no clergy of that
 *       faith officiate it in this colony.</li>
 * </ul>
 * Server thread only, like every Colony Relations call into it.
 */
public final class FaithLink
{
    public static final String COLONY_RELATIONS = RelationsLink.COLONY_RELATIONS;
    public static final String METHOD_FAITH = "citizen_faith";
    public static final String METHOD_AFFINITY = "faith_affinity";
    public static final String METHOD_OFFICIANT = "rite_officiant";
    private static final String CLERGY_TITLE = "com.colonynations.job.clergy";

    private FaithLink()
    {
    }

    private static boolean on()
    {
        return Rites.settings.enabled() && Religion.settings.enabled();
    }

    /** The citizen's tradition id, or null. */
    public static String faith(final UUID citizen)
    {
        if (citizen == null || !on())
        {
            return null;
        }
        return NationsService.current().map(svc -> {
            final WorldState state = svc.state();
            final ReligionRecord.Faith f = state.religion == null ? null : state.religion.faiths.get(citizen.toString());
            return f == null ? null : f.tradition;
        }).orElse(null);
    }

    /** The faith factor of two traditions in -1..+1; 0 when off. */
    public static Double affinity(final String a, final String b)
    {
        if (!on())
        {
            return 0.0;
        }
        return NationsService.current().map(svc -> Rites.affinity(svc.content(), a, b)).orElse(0.0);
    }

    /** The officiant of a rite in a colony, or null (see the class comment for the keys). */
    public static Map<String, Object> officiant(final Map<String, Object> request)
    {
        if (request == null || !on() || !(request.get("colony") instanceof IColony colony)
            || !(request.get("rite") instanceof String rite) || !(request.get("tradition") instanceof String tradition))
        {
            return null;
        }
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return null;
        }
        final WorldState state = svc.state();
        final Settlement s = settlement(state, colony);
        final Nation n = s == null ? null : state.nation(s.nation);
        final ReligionRecord.State st = n == null || state.religion == null ? null : state.religion.state(n.id);
        final TraditionDef t = svc.content().traditions.get(tradition);
        if (st == null || !Rites.serves(st.religion, tradition) || !Rites.officiates(t, n.government, rite))
        {
            return null;
        }
        final boolean capital = s.id.equals(n.capital);
        final List<Rites.Candidate> candidates = new ArrayList<>();
        final Map<Integer, Object[]> found = new HashMap<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (!(b instanceof BuildingTemple) || b.getBuildingLevel() <= 0 || b.isDeconstructed())
            {
                continue;
            }
            final var work = b.getModule(ClergyModules.CLERGY_WORK);
            int i = 0;
            // The worker module's list keeps the order of hiring, as ReligionService's temple view reads it.
            for (final ICitizenData c : work != null ? work.getAssignedCitizen() : new ArrayList<>(b.getAllAssignedCitizen()))
            {
                final int index = i++;
                if (c == null || c.isChild())
                {
                    continue;
                }
                final TraditionDef.Role role = Temples.clergyTitle(t, n.government, b.getBuildingLevel(), capital, index, c.isFemale());
                if (role != null && role == t.clergy.get(Temples.SHRINE_ROLE))
                {
                    // Tokugawa: shrine priests officiated neither weddings (F107) nor death rites (the parish priest's, F95).
                    continue;
                }
                candidates.add(new Rites.Candidate(c.getId(), c.getName(), b.getBuildingLevel(), index));
                found.put(c.getId(), new Object[] {role == null || role.title == null ? CLERGY_TITLE : role.title, b.getPosition()});
            }
        }
        final Rites.Candidate pick = Rites.choose(candidates);
        if (pick == null)
        {
            return null;
        }
        final Object[] extra = found.get(pick.citizenId());
        final Map<String, Object> out = new HashMap<>();
        out.put("citizen", pick.citizenId());
        out.put("name", pick.name());
        out.put("title", extra[0]);
        out.put("pos", extra[1]);
        return out;
    }

    private static Settlement settlement(final WorldState state, final IColony colony)
    {
        final String dim = colony.getDimension().location().toString();
        for (final Settlement s : state.settlements.values())
        {
            if (s.colonyId == colony.getID() && dim.equals(s.dimension) && s.state == SettlementState.REAL)
            {
                return s;
            }
        }
        return null;
    }

    public static void enqueue(final InterModEnqueueEvent event)
    {
        if (!ModList.get().isLoaded(COLONY_RELATIONS))
        {
            return;
        }
        final Function<UUID, String> faith = FaithLink::faith;
        final BiFunction<String, String, Double> affinity = FaithLink::affinity;
        final Function<Map<String, Object>, Map<String, Object>> officiant = FaithLink::officiant;
        final boolean sent = InterModComms.sendTo(ColonyNations.MOD_ID, COLONY_RELATIONS, METHOD_FAITH, () -> faith)
            & InterModComms.sendTo(ColonyNations.MOD_ID, COLONY_RELATIONS, METHOD_AFFINITY, () -> affinity)
            & InterModComms.sendTo(ColonyNations.MOD_ID, COLONY_RELATIONS, METHOD_OFFICIANT, () -> officiant);
        if (sent)
        {
            ColonyNations.LOGGER.info("[colonynations] told Colony Relations citizens' faiths and the clergy who officiate rites (IMC {}, {}, {})",
                METHOD_FAITH, METHOD_AFFINITY, METHOD_OFFICIANT);
        }
    }
}
