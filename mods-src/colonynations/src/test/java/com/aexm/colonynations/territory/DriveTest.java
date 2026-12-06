package com.aexm.colonynations.territory;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Factions module 03 Phase 5: expansion drive modifiers, founding by drive tier, harbours (docs/territory/design.md section 11). */
class DriveTest
{
    private static final Content C = TestContent.get();
    private static final TerritoryInputs.DriveParams D = TerritoryInputs.DriveParams.defaults();
    private static final Influence.Params P = Influence.Params.defaults();

    @AfterEach
    void resetHook()
    {
        TerritoryInputs.balanceOfPower = id -> 1.0;
    }

    private static Nation faction(final String id, final String government, final String goal, final String... leaderTraits)
    {
        final Nation n = new Nation();
        n.id = id;
        n.government = government;
        n.goal = goal;
        n.gov = new GovState();
        n.gov.stability = 60;
        n.gov.leaderTraits.addAll(List.of(leaderTraits));
        return n;
    }

    @Test
    void goalsAndLeaderTraitsAdjustTheDrive()
    {
        // territorial expansion: goals' expansion factor 1.5 -> 1 + 0.3 x 0.5 = 1.15; Ambitious x 1.1 = 1.265
        assertEquals(1.15, TerritoryInputs.driveModifier(C, faction("a", "sultanate", "territorial_expansion"), D), 1e-12);
        assertEquals(1.265, TerritoryInputs.driveModifier(C, faction("a", "sultanate", "territorial_expansion", "ambitious"), D), 1e-12);
        // seclusion: 0.6 -> 1 - 0.3 x 0.4 = 0.88; Cautious x 0.9 = 0.792
        assertEquals(0.88, TerritoryInputs.driveModifier(C, faction("b", "shogunate", "self_sufficient_seclusion"), D), 1e-12);
        assertEquals(0.792, TerritoryInputs.driveModifier(C, faction("b", "shogunate", "self_sufficient_seclusion", "cautious"), D), 1e-12);
        // a trait without a drive effect, and no goal (a player's faction): 1
        assertEquals(1.0, TerritoryInputs.driveModifier(C, faction("c", "monarchy", null, "wise"), D), 1e-12);
        // Balance of Power (module 04) multiplies too, and the product stays within [0.7, 1.4]
        TerritoryInputs.balanceOfPower = id -> "a".equals(id) ? 2.0 : 0.1;
        assertEquals(1.4, TerritoryInputs.driveModifier(C, faction("a", "sultanate", "territorial_expansion"), D), 1e-12);
        assertEquals(0.7, TerritoryInputs.driveModifier(C, faction("b", "monarchy", null), D), 1e-12);
        assertEquals(1.0, TerritoryInputs.driveModifier(C, faction("a", "sultanate", "territorial_expansion", "ambitious"),
            TerritoryInputs.DriveParams.none()), 1e-12, "Phase 1 to 4 behaviour");
    }

    @Test
    void theWorkedExampleOfDesignSection11()
    {
        // design 3.1: a Sultanate capital town of 40 people at Stability 60 has S = 4.725 and reaches 10 ln(4.725/0.25) = 29.39 chunks
        final WorldState w = new WorldState();
        final Nation n = faction("s", "sultanate", "territorial_expansion", "ambitious");
        w.nations.put(n.id, n);
        final Settlement cap = new Settlement();
        cap.id = "cap";
        cap.nation = n.id;
        cap.tier = SettlementTier.TOWN;
        cap.population = 40;
        n.settlements.add(cap.id);
        n.capital = cap.id;
        w.settlements.put(cap.id, cap);
        final double before = TerritoryInputs.build(w, C, P, "minecraft:overworld", 0).get(0).sources.get(0).strength();
        assertEquals(4.725, before, 1e-9);
        final Influence.FactionInput f = TerritoryInputs.build(w, C, P, D, "minecraft:overworld", 0).get(0);
        assertEquals(4.725 * 1.265, f.sources.get(0).strength(), 1e-9, "5.977");
        assertEquals(10 * Math.log(4.725 / 0.25), Influence.maxDistance(before, f.lambda, 0.25), 1e-9);
        assertEquals(10 * Math.log(4.725 * 1.265 / 0.25), Influence.maxDistance(f.sources.get(0).strength(), f.lambda, 0.25), 1e-9);
        assertEquals(31.74, Influence.maxDistance(f.sources.get(0).strength(), f.lambda, 0.25), 0.005, "2.35 chunks further than 29.39");
    }

    @Test
    void theDriveTierSetsHowFarAndHowManySettlementsJoin()
    {
        final Founding.Settings s = Founding.Settings.defaults();
        assertTrue(s.tierFounding());
        assertEquals(1.25, Founding.foundingReach(C, faction("a", "sultanate", null), s), 1e-12, "high");
        assertEquals(1.0, Founding.foundingReach(C, faction("a", "monarchy", null), s), 1e-12, "moderate");
        assertEquals(0.8, Founding.foundingReach(C, faction("a", "polis", null), s), 1e-12, "low (trade)");
        assertEquals(0.75, Founding.foundingReach(C, faction("a", "shogunate", null), s), 1e-12, "low (consolidating)");
        // goals multiply (found_settlement 1.5 under territorial expansion), kept within 0.4 to 1.6
        assertEquals(1.6, Founding.foundingReach(C, faction("a", "sultanate", "territorial_expansion"), s), 1e-12, "1.5 x 1.25 = 1.875");
        final Founding.Settings off = new Founding.Settings(0.35, 3000, 4, 0.30, 0.10, 3500, false);
        assertEquals(1.0, Founding.foundingReach(C, faction("a", "shogunate", null), off), 1e-12, "config off: goals only");
        // what that means with 4 settlements and 3,000 blocks: Sultanate 5 within 3,750; Shogunate 3 within 2,250
        assertEquals(5, Math.round(4 * 1.25));
        assertEquals(3, Math.round(4 * 0.75));
    }

    @Test
    void aFinishedHarbourGivesNavalCapacity()
    {
        final WorldState w = new WorldState();
        for (final String id : List.of("a", "b"))
        {
            final Nation n = faction(id, "monarchy", null);
            final Settlement s = new Settlement();
            s.id = id + "0";
            s.nation = id;
            n.settlements.add(s.id);
            n.capital = s.id;
            w.settlements.put(s.id, s);
            w.nations.put(id, n);
        }
        final JointProject p = new JointProject();
        p.id = "p";
        p.type = TerritoryInputs.HARBOUR_PROJECT;
        p.a = "a";
        p.b = "b";
        p.stage = JointProject.Stage.BUILDING;
        w.projects.add(p);
        assertFalse(TerritoryInputs.build(w, C, P, D, "minecraft:overworld", 0).get(0).naval, "a harbour still being built");
        p.stage = JointProject.Stage.COMPLETE;
        for (final Influence.FactionInput f : TerritoryInputs.build(w, C, P, D, "minecraft:overworld", 0))
        {
            assertTrue(f.naval, f.id + ": a finished harbour gives both partners naval capacity");
        }
        assertFalse(TerritoryInputs.build(w, C, P, TerritoryInputs.DriveParams.none(), "minecraft:overworld", 0).get(0).naval, "config off");
        p.type = "trade_road";
        assertFalse(TerritoryInputs.build(w, C, P, D, "minecraft:overworld", 0).get(0).naval, "only a bridge or harbour");
    }
}
