package com.aexm.colonynations.nation;

import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;

/**
 * Player colonies take part in diplomacy as nations (spec A1). Spec default (open decision 2): one nation per colony;
 * with {@code groupPlayerColonies} all colonies of one owner form one nation. Player colonies are only recorded here;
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
        final Settlement known = find(state, dimension, colonyId);
        if (known != null)
        {
            return known;
        }
        Nation nation = null;
        if (group && ownerUuid != null)
        {
            for (final Nation n : state.nations.values())
            {
                if (!n.isAi() && ownerUuid.equals(n.ownerUuid))
                {
                    nation = n;
                    break;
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
        s.state = SettlementState.REAL;
        s.tier = SettlementTier.HAMLET;
        s.foundedDay = state.day;
        s.lastSimDay = state.day;
        if (nation == null)
        {
            nation = new Nation();
            nation.id = state.newId("n");
            nation.kind = NationKind.PLAYER;
            nation.name = colonyName;
            nation.ownerUuid = ownerUuid;
            nation.capital = s.id;
            nation.foundedDay = state.day;
            state.nations.put(nation.id, nation);
        }
        s.nation = nation.id;
        nation.settlements.add(s.id);
        state.settlements.put(s.id, s);
        return s;
    }

    /**
     * A colony was deleted. AI settlements become ruins (their record stays for history and diplomacy); a player
     * settlement is removed from its nation, which is kept (with its relations) even when it has no colony left.
     */
    public static void colonyDeleted(final WorldState state, final String dimension, final int colonyId)
    {
        final Settlement s = find(state, dimension, colonyId);
        if (s == null)
        {
            return;
        }
        if (!s.playerOwned)
        {
            s.state = SettlementState.RUIN;
            s.colonyId = -1;
            return;
        }
        final Nation n = state.nation(s.nation);
        if (n != null)
        {
            n.settlements.remove(s.id);
            if (s.id.equals(n.capital))
            {
                n.capital = n.settlements.isEmpty() ? null : n.settlements.get(0);
            }
        }
        state.settlements.remove(s.id);
    }
}
