package com.aexm.colonynations.nation;

import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;

import java.util.ArrayList;
import java.util.List;

/**
 * Player colonies take part in diplomacy as factions (spec A1, spec 02 section 1.2). Spec 02 replaced the old default
 * of one nation per colony: with {@code factions.playerColoniesFormOneFaction} (default on) all colonies of a player
 * form one faction. Player colonies are only recorded here;
 * Colony Nations never changes them except through agreed mechanics (treaties, trades, projects).
 */
public final class PlayerNations
{
    private PlayerNations()
    {
    }

    public static Settlement find(final WorldState state, final String dimension, final int colonyId)
    {
        for (final Settlement s : state.settlements.values())
        {
            if (s.colonyId == colonyId && dimension.equals(s.dimension))
            {
                return s;
            }
        }
        return null;
    }

    /** Records a player colony (idempotent). Returns its settlement. */
    public static Settlement register(final WorldState state, final String dimension, final int colonyId, final String colonyName,
                                      final int x, final int y, final int z, final String ownerUuid, final boolean group)
    {
        return register(state, dimension, colonyId, colonyName, x, y, z, ownerUuid, group, new ArrayList<>());
    }

    /**
     * Records a player colony (idempotent). With {@code group} (spec 02: "a player's colonies now form one faction")
     * the colony joins the faction its owner belongs to, whatever their rank; otherwise, or if the owner has none, it
     * founds a new faction with the owner as Sovereign. Changes are added to {@code changes}.
     */
    public static Settlement register(final WorldState state, final String dimension, final int colonyId, final String colonyName,
                                      final int x, final int y, final int z, final String ownerUuid, final boolean group,
                                      final List<Factions.Change> changes)
    {
        final Settlement known = find(state, dimension, colonyId);
        if (known != null)
        {
            return known;
        }
        Nation nation = null;
        if (group && ownerUuid != null)
        {
            nation = Factions.factionOf(state, ownerUuid);
            if (nation == null)
            {
                for (final Nation n : state.nations.values())
                {
                    if (!n.isAi() && !n.ended() && ownerUuid.equals(n.ownerUuid))
                    {
                        nation = n;
                        break;
                    }
                }
            }
        }
        final Settlement s = new Settlement();
        s.id = state.newId("s");
        s.name = colonyName;
        s.dimension = dimension;
        s.x = x;
        s.y = y;
        s.z = z;
        s.colonyId = colonyId;
        s.playerOwned = true;
        s.ownerUuid = ownerUuid;
        s.state = SettlementState.REAL;
        s.tier = SettlementTier.HAMLET;
        s.foundedDay = state.day;
        s.lastSimDay = state.day;
        state.settlements.put(s.id, s);
        if (nation == null)
        {
            Factions.newPlayerFaction(state, s, ownerUuid, state.day, changes);
            return s;
        }
        s.nation = nation.id;
        nation.settlements.add(s.id);
        Factions.record(nation, state.day, FactionEvent.GAINED, s.name, null);
        Factions.refreshLords(state, nation);
        changes.add(new Factions.Change(Factions.Type.SETTLEMENT_JOINED, nation.id, s.id, ownerUuid));
        return s;
    }

    /**
     * A colony was deleted. AI settlements become ruins (their record stays for history and diplomacy); a player
     * settlement is removed from its nation, which is kept (with its relations) even when it has no colony left.
     */
    public static void colonyDeleted(final WorldState state, final String dimension, final int colonyId)
    {
        colonyDeleted(state, dimension, colonyId, false);
    }

    /**
     * A colony was deleted. AI settlements become ruins (the capital rule then runs in
     * {@link Factions#checkCapitals}). A player settlement is removed; with {@code factionRules} its faction follows
     * spec 08 section 1.3 (the capital moves to the next settlement, or the faction ends when none is left), otherwise
     * the old rule applies (first remaining settlement, the nation is kept without settlements).
     */
    public static List<Factions.Change> colonyDeleted(final WorldState state, final String dimension, final int colonyId, final boolean factionRules)
    {
        final List<Factions.Change> changes = new ArrayList<>();
        final Settlement s = find(state, dimension, colonyId);
        if (s == null)
        {
            return changes;
        }
        if (!s.playerOwned)
        {
            s.state = SettlementState.RUIN;
            s.colonyId = -1;
            return changes;
        }
        // Emerald Economy: whatever sat in the purse leaves with the colony, logged so the money supply stays explained
        if (s.purse > 0)
        {
            com.aexm.colonynations.economy.treasury.MoneyLedger.debit(state, com.aexm.colonynations.economy.treasury.Account.town(s.id),
                s.purse, com.aexm.colonynations.economy.treasury.Category.WRITTEN_OFF, state.day, "colony removed");
        }
        state.settlements.remove(s.id);
        final Nation n = state.nation(s.nation);
        if (n == null)
        {
            return changes;
        }
        if (factionRules)
        {
            Factions.loseSettlement(state, n, s, state.day, changes);
            return changes;
        }
        n.settlements.remove(s.id);
        if (s.id.equals(n.capital))
        {
            n.capital = n.settlements.isEmpty() ? null : n.settlements.get(0);
        }
        return changes;
    }
}
