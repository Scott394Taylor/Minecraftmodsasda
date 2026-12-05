package com.aexm.colonynations.persist;

import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorldStateJsonTest
{
    @Test
    void roundTrip()
    {
        final WorldState w = new WorldState();
        w.day = 42;
        final Nation n = new Nation();
        n.id = w.newId("n");
        n.name = "Ashford";
        n.personalities = List.of("peaceful", "mercantile");
        n.knownBy.add("player-uuid");
        w.nations.put(n.id, n);
        final Settlement s = new Settlement();
        s.id = w.newId("s");
        s.nation = n.id;
        s.tier = SettlementTier.VILLAGE;
        s.state = SettlementState.REAL;
        s.colonyId = 7;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.setStock(Resource.FOOD, 12.5);
        w.settlements.put(s.id, s);
        final Relation r = w.relationOrCreate("n1", "n9");
        r.modifiers.add(new OpinionModifier("gift", 10, 1, 21, OpinionModifier.Mode.DECAY));
        w.plannedRegions.add("minecraft:overworld|1|2");

        final List<String> warnings = new ArrayList<>();
        final WorldState back = WorldStateJson.read(WorldStateJson.write(w), warnings::add);
        assertTrue(warnings.isEmpty());
        assertEquals(42, back.day);
        assertEquals(3, back.nextId);
        assertEquals("Ashford", back.nation("n1").name);
        assertTrue(back.nation("n1").knownBy.contains("player-uuid"));
        final Settlement s2 = back.settlement("s2");
        assertEquals(SettlementTier.VILLAGE, s2.tier);
        assertEquals(SettlementState.REAL, s2.state);
        assertEquals(7, s2.colonyId);
        assertEquals(12.5, s2.stock(Resource.FOOD), 1e-9);
        assertEquals(2, s2.buildings.get(0).level);
        assertEquals(OpinionModifier.Mode.DECAY, back.relation("n9", "n1").modifiers.get(0).mode);
        assertTrue(back.plannedRegions.contains("minecraft:overworld|1|2"));
    }

    @Test
    void newerSchemaLoadsWithAWarningAndGarbageGivesAnEmptyState()
    {
        final List<String> warnings = new ArrayList<>();
        final WorldState w = WorldStateJson.read("{\"schema\":99,\"day\":5,\"futureField\":true}", warnings::add);
        assertEquals(5, w.day);
        assertEquals(1, warnings.size());
        assertNotNull(w.nations);
        assertNotNull(w.relations);

        warnings.clear();
        final WorldState empty = WorldStateJson.read("{not json", warnings::add);
        assertEquals(0, empty.nations.size());
        assertEquals(1, warnings.size());
        assertEquals(0, WorldStateJson.read("", warnings::add).day);
    }
}
