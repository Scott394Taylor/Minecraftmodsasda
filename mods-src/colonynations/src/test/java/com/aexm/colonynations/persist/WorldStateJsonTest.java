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

    @Test
    void schema1GovernmentsMigrateToGovernmentV2()
    {
        final String old = "{\"schema\":1,\"day\":9,\"nations\":{"
            + "\"n1\":{\"id\":\"n1\",\"kind\":\"AI\",\"name\":\"Aldford\",\"nameForm\":\"colonynations.nationform.duchy\",\"government\":\"council\"},"
            + "\"n2\":{\"id\":\"n2\",\"kind\":\"AI\",\"name\":\"Brenwick\",\"nameForm\":\"colonynations.nationform.kingdom\",\"government\":\"theocracy\"},"
            + "\"n3\":{\"id\":\"n3\",\"kind\":\"AI\",\"name\":\"Skarvik\",\"nameForm\":\"colonynations.nationform.jarldom\",\"government\":\"monarchy\"},"
            + "\"n4\":{\"id\":\"n4\",\"kind\":\"AI\",\"name\":\"Durn\",\"nameForm\":\"colonynations.nationform.hold\",\"government\":\"tribal_chiefdom\"},"
            + "\"n5\":{\"id\":\"n5\",\"kind\":\"AI\",\"name\":\"Sahra\",\"nameForm\":\"colonynations.nationform.league\",\"government\":\"merchant_republic\"},"
            + "\"n6\":{\"id\":\"n6\",\"kind\":\"AI\",\"name\":\"Tessa\",\"nameForm\":\"colonynations.nationform.court\",\"government\":\"theocracy\"},"
            + "\"n7\":{\"id\":\"n7\",\"kind\":\"PLAYER\",\"name\":\"Hearthold\"}}}";
        final List<String> warnings = new ArrayList<>();
        final WorldState w = WorldStateJson.read(old, warnings::add);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(WorldState.SCHEMA_VERSION, w.schema);
        assertEquals("polis", w.nation("n1").government);
        assertEquals("monarchy", w.nation("n2").government, "a Kingdom is always a Monarchy");
        assertEquals("jarldom", w.nation("n3").government, "a Jarldom is always a Jarldom");
        assertEquals("clan_chiefdom", w.nation("n4").government);
        assertEquals("merchant_republic", w.nation("n5").government);
        assertEquals("ecclesiastical_principality", w.nation("n6").government);
        assertEquals(null, w.nation("n7").government, "a player nation chooses later");
        assertEquals("colonynations.nationform.duchy", w.nation("n1").nameForm, "names are kept");
        assertEquals(null, w.nation("n1").gov, "the government state is created when the world runs");

        // A schema-2 save is not migrated again, and the government state survives the round trip.
        final com.aexm.colonynations.nation.Nation n = w.nation("n2");
        com.aexm.colonynations.government.Governments.setUp(n, com.aexm.colonynations.TestContent.get(),
            com.aexm.colonynations.TestContent.get().cultures.get("valeborn"), "temperate",
            com.aexm.colonynations.TestContent.get().nameLists.get("valeborn"), 42L, 9, true);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(w), warnings::add);
        assertEquals("monarchy", back.nation("n2").government);
        assertEquals(n.gov.traits, back.nation("n2").gov.traits);
        assertEquals(n.gov.leaderTraits, back.nation("n2").gov.leaderTraits);
        assertEquals(n.gov.council, back.nation("n2").gov.council);
        assertEquals(n.gov.stability, back.nation("n2").gov.stability, 1e-9);
        assertEquals("temperate", back.nation("n2").gov.climate);
    }
}
