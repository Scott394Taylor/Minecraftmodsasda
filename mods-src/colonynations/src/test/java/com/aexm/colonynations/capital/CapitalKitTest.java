package com.aexm.colonynations.capital;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The AI capital kit (docs/capitals/design.md 15.25, Scott 2026-12-08). */
class CapitalKitTest
{
    @AfterEach
    void reset()
    {
        CapitalKit.enabled = true;
    }

    private static Nation faction(final NationKind kind, final String government)
    {
        final Nation n = new Nation();
        n.id = "n1";
        n.name = "n1";
        n.kind = kind;
        n.government = government;
        n.capital = "s1";
        n.settlements.add("s1");
        return n;
    }

    private static Settlement hamlet()
    {
        final Settlement s = new Settlement();
        s.id = "s1";
        s.name = "s1";
        s.nation = "n1";
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 1));
        s.buildings.add(new BuildingRecord("residence", 1));
        s.buildings.add(new BuildingRecord("residence", 2));
        s.buildings.add(new BuildingRecord("farmer", 1));
        s.buildings.add(new BuildingRecord("builder", 1));
        return s;
    }

    private static List<String> types(final Settlement s)
    {
        return s.buildings.stream().map(b -> b.type + b.level).toList();
    }

    @Test
    void anAiCapitalGetsThreeLevelThreeResidencesThenTheSixHutsAheadOfTheRest()
    {
        final Settlement s = hamlet();
        assertEquals(6 + 2 + 1, CapitalKit.apply(s, faction(NationKind.AI, "monarchy")));
        assertEquals(List.of("townhall1", "residence3", "residence3", "residence3", "cn_palace1", "cn_envoy_hall1", "cn_treasury1", "cn_exchange1",
            "cn_luxury_workshop1", "cn_feast_hall1", "farmer1", "builder1"), types(s));
        assertTrue(s.buildings.stream().noneMatch(b -> b.placed), "new records wait to be placed");
        assertEquals(0, CapitalKit.apply(s, faction(NationKind.AI, "monarchy")), "a second call changes nothing");
    }

    @Test
    void aTownTemplateKeepsItsResidencesAndRaisesTheHighestFirst()
    {
        final Settlement s = new Settlement();
        s.id = "s1";
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 3));
        for (final int l : new int[] {4, 1, 2, 3, 1})
        {
            s.buildings.add(new BuildingRecord("residence", l));
        }
        CapitalKit.apply(s, faction(NationKind.AI, "polis"));
        final List<Integer> levels = s.buildings.stream().filter(b -> "residence".equals(b.type)).map(b -> b.level).toList();
        assertEquals(List.of(4, 1, 3, 3, 1), levels, "two already at 3 or more, the level-2 one raised, the level-1 ones kept");
        assertEquals(6, s.buildings.stream().filter(b -> CapitalHuts.hutOfType(b.type) != null).count());
    }

    @Test
    void anExistingHutIsNotAddedTwice()
    {
        final Settlement s = hamlet();
        s.buildings.add(new BuildingRecord(CapitalHuts.type(CapitalHuts.PALACE), 2));
        CapitalKit.apply(s, faction(NationKind.AI, null));
        assertEquals(1, s.buildings.stream().filter(b -> "cn_palace".equals(b.type)).count());
        assertEquals(2, s.buildings.stream().filter(b -> "cn_palace".equals(b.type)).findFirst().orElseThrow().level);
    }

    @Test
    void onlyTheCapitalOfAStandingAiFactionGetsTheKit()
    {
        final Settlement s = hamlet();
        assertEquals(0, CapitalKit.apply(s, faction(NationKind.PLAYER, "monarchy")), "the player builds their own");
        final Nation other = faction(NationKind.AI, "monarchy");
        other.capital = "s2";
        assertEquals(0, CapitalKit.apply(s, other), "not the capital");
        final Nation ended = faction(NationKind.AI, "monarchy");
        ended.endedDay = 3;
        assertEquals(0, CapitalKit.apply(s, ended), "an ended faction");
        s.kind = Outposts.KIND;
        assertEquals(0, CapitalKit.apply(s, faction(NationKind.AI, "monarchy")), "an outpost capital keeps its outpost list");
        s.kind = null;
        CapitalKit.enabled = false;
        assertEquals(0, CapitalKit.apply(s, faction(NationKind.AI, "monarchy")), "kit off");
        assertEquals(5, s.buildings.size());
    }

    @Test
    void theBlueprintComesFromTheStylesCapitalPackInTheGovernmentsForm()
    {
        final Set<String> installed = Set.of(CapitalHuts.PACKS.get("nordic"), CapitalHuts.PACKS.get("original"),
            "Colony Nations Capitals: Caledonia");
        assertEquals(List.of(new CapitalKit.Candidate("Colony Nations Capitals: Nordic Spruce", "capitals/palace/jarldom/cn_palace1.blueprint"),
                new CapitalKit.Candidate("Colony Nations Capitals: Nordic Spruce", "capitals/palace/default/cn_palace1.blueprint"),
                new CapitalKit.Candidate("Colony Nations Capitals: Minecolonies Original", "capitals/palace/jarldom/cn_palace1.blueprint"),
                new CapitalKit.Candidate("Colony Nations Capitals: Minecolonies Original", "capitals/palace/default/cn_palace1.blueprint")),
            CapitalKit.candidates(CapitalHuts.PALACE, "jarldom", 1, "Nordic Spruce", installed::contains));
        assertEquals("Colony Nations Capitals: Caledonia",
            CapitalKit.candidates(CapitalHuts.TREASURY, "jarldom", 1, "Caledonia", installed::contains).get(0).pack(), "a generated pack");
        assertEquals("capitals/treasury/default/cn_treasury1.blueprint",
            CapitalKit.candidates(CapitalHuts.TREASURY, "jarldom", 1, "Caledonia", installed::contains).get(0).path(), "no jarldom treasury form");
        assertEquals(List.of("Colony Nations Capitals: Minecolonies Original"), CapitalKit.packs("Fortress", installed::contains),
            "no generated pack yet: the fallback theme");
        assertEquals(List.of("Colony Nations Capitals: Minecolonies Original"), CapitalKit.packs(null, installed::contains));
        assertEquals(List.of("Colony Nations Capitals: Minecolonies Original"), CapitalKit.packs("Medieval Oak", installed::contains),
            "a shipped theme that is not installed is skipped");
    }
}
