package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Fates;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Removal;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.List;
import java.util.UUID;

/**
 * Outposts Phase 5a part 2 (docs/outposts/design.md 9.1 and 9.3): what a fate change does to an outpost's real
 * MineColonies colony. The pure rules ({@link Fates}) move the faction records; {@code OutpostService.postFates} calls
 * {@link #apply} for each change before it posts the events.
 * <ul>
 *   <li>captured, ceded, surrendered: {@link #handOver}: {@code IPermissions#setOwner} to the new faction's FakePlayer
 *       (ground-truth section 6; a player faction's outpost is owned by its faction's FakePlayer from the charter on,
 *       design 3.5), every other player's rank in the colony is taken away (D-O98) and
 *       {@code FactionService.syncRanks} gives the new faction's members theirs; the hut cap is applied again.</li>
 *   <li>abandoned: {@link #leave}: every citizen goes home to the parent's colony (the citizen-move fallback of
 *       ground-truth section 7, children and captives too, nobody dies); a simulated home counts them as people. Then
 *       {@code abandonMode} RUINS keeps the colony with its buildings and containers in place and protected, "move in"
 *       off, and the members keep their ranks to empty it; REMOVE deletes the colony with
 *       {@code deleteColonyByDimension(id, false, dim)} (buildings stay as plain blocks, hut inventories drop as items).</li>
 *   <li>chartered (part 3, D-O99): {@link #lift}: the colony leaves the outpost rules ({@code PLACE_HUTS} given back,
 *       "move in" on); its owner stays the faction's FakePlayer (D-O101).</li>
 * </ul>
 */
public final class OutpostFates
{
    private OutpostFates()
    {
    }

    /** The colony side of one change; a settlement without a real colony needs nothing. */
    static void apply(final NationsService svc, final Fates.Change c)
    {
        final Settlement s = svc.state().settlement(c.settlement());
        if (s == null || s.colonyId < 0)
        {
            return;
        }
        try
        {
            switch (c.kind())
            {
                case "captured", "ceded", "surrendered" -> handOver(svc, s, svc.state().nation(s.nation));
                case "abandoned" -> leave(svc, s, NationsConfig.OUTPOST_ABANDON_MODE.get());
                case "chartered" -> lift(svc, s);
                default -> {
                }
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] outpost {}: {} of its colony failed: {}", s.name, c.kind(), e.toString());
        }
    }

    /**
     * 9.1 "Transfer": the colony's owner becomes {@code to}'s FakePlayer and nobody else keeps a rank in it (D-O98: the
     * loser's members, the founder and anyone else); the rank sync then writes {@code to}'s members. Returns false when
     * the colony is not there.
     */
    public static boolean handOver(final NationsService svc, final Settlement s, final Nation to)
    {
        final IColony colony = RealColonies.colony(s);
        if (colony == null || to == null || !(colony.getWorld() instanceof ServerLevel level))
        {
            return false;
        }
        final IPermissions perms = colony.getPermissions();
        final FakePlayer owner = FakeOwners.get(level, to);
        if (!owner.getUUID().equals(perms.getOwner()))
        {
            perms.setOwner(owner);
        }
        colony.getPackageManager().removeImportantColonyPlayer(owner);
        colony.getPackageManager().removeCloseSubscriber(owner);
        int removed = 0;
        for (final UUID id : List.copyOf(perms.getPlayers().keySet()))
        {
            if (!id.equals(owner.getUUID()) && perms.removePlayer(id))
            {
                removed++;
            }
        }
        s.grantedRanks.clear();
        // The war's Hostile ranks went with the rest; WarService.syncHostile gives them again where the war still runs.
        s.hostileTo.clear();
        colony.markDirty();
        svc.factions().syncRanks();
        OutpostColonies.apply(svc, s, colony, false);
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost {}: colony {} handed to {} ({} rank(s) taken away)", s.name, colony.getID(), to.id, removed);
        return true;
    }

    /**
     * 9.4 for a real colony (part 3): the cap is lifted ({@link OutpostColonies#lift}). The owner stays the faction's
     * FakePlayer and the members keep their ranks (D-O101: MineColonies looks a player's colony up by owner and expects
     * one, {@code ColonyManager#getIColonyByOwner}, and {@code CreateColonyMessage} founds a colony only for a player who
     * owns none, tag v1.21.1-1.1.1420; so the colony is not handed to the Sovereign). Returns false when the colony is
     * not there.
     */
    public static boolean lift(final NationsService svc, final Settlement s)
    {
        final IColony colony = RealColonies.colony(s);
        if (colony == null)
        {
            return false;
        }
        final int given = OutpostColonies.lift(svc, s, colony);
        ColonyNations.LOGGER.info("[colonynations] settlement {}: colony {} chartered, the outpost cap lifted ({} rank(s) may place huts again, move in on)",
            s.name, colony.getID(), Math.max(0, given));
        return given >= 0;
    }

    /**
     * 9.3 for a real colony (the record is already a RUIN): everyone goes home, then RUINS or REMOVE. Returns an outcome
     * id for logs and tests: ruins, removed, no_colony.
     */
    public static String leave(final NationsService svc, final Settlement s, final NationsConfig.Removal mode)
    {
        final WorldState state = svc.state();
        final IColony colony = RealColonies.colony(s);
        if (colony == null)
        {
            s.colonyId = -1;
            return "no_colony";
        }
        final Settlement home = Fates.home(state, s);
        final IColony homeColony = home == null || home.state != SettlementState.REAL ? null : RealColonies.colony(home);
        final int people = colony.getCitizenManager().getCitizens().size();
        List<String> moved = List.of();
        if (homeColony != null)
        {
            moved = OutpostColonies.moveAll(state, colony, homeColony, WarService.hall(homeColony), home.id);
        }
        else if (home != null)
        {
            // A simulated home: the people are counted there (Fates.abandon does the same for a simulated outpost).
            home.population += people;
        }
        Removal.emptyOut(colony);
        s.population = 0;
        svc.markDirty();
        if (mode == NationsConfig.Removal.REMOVE)
        {
            final int id = colony.getID();
            s.colonyId = -1;
            IColonyManager.getInstance().deleteColonyByDimension(id, false, colony.getDimension());
            ColonyNations.LOGGER.info("[colonynations] outpost {}: {} citizen(s) went home to {}, colony {} deleted (abandonMode REMOVE)", s.name,
                people, home == null ? "nowhere" : home.name, id);
            return "removed";
        }
        ColonyNations.LOGGER.info("[colonynations] outpost {}: {} citizen(s) went home to {} ({} moved as citizens), colony {} kept as a ruin",
            s.name, people, home == null ? "nowhere" : home.name, moved.size(), colony.getID());
        return "ruins";
    }
}
