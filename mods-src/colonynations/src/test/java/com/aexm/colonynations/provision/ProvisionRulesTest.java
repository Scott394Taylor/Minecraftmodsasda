package com.aexm.colonynations.provision;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProvisionRulesTest
{
    // Levels as MineColonies gives them: wood 0, stone 1, iron 2, diamond 3, netherite 4.
    private static final int[] TIERS = {0, 1, 2, 3, 4};

    @Test
    void foresterMinerAndTheOthersCarryTheirTools()
    {
        assertEquals(List.of("axe"), JobKit.forJob("lumberjack"));
        assertTrue(JobKit.forJob("miner").contains("pickaxe"));
        assertTrue(JobKit.forJob("quarrier").contains("pickaxe"));
        assertEquals(List.of("hoe"), JobKit.forJob("farmer"));
        assertEquals(List.of("rod"), JobKit.forJob("fisherman"));
        assertEquals(List.of("sword"), JobKit.forJob("knight"));
        assertEquals(List.of("bow"), JobKit.forJob("ranger"));
        assertTrue(JobKit.forJob("builder").containsAll(List.of("pickaxe", "shovel", "axe")));
        assertTrue(JobKit.forJob("cook").isEmpty());
        assertTrue(JobKit.forJob(null).isEmpty());
        // Only MineColonies equipment type ids (ModEquipmentTypes, 1.1.1420).
        final Set<String> known = Set.of("pickaxe", "shovel", "axe", "hoe", "sword", "bow", "crossbow", "rod", "shears", "shield", "flintandsteel", "lead");
        JobKit.all().values().forEach(types -> assertTrue(known.containsAll(types), types.toString()));
    }

    @Test
    void toolTierFollowsHutLevelAndCap()
    {
        // Level-1 hut (max 1): stone even though the cap allows iron.
        assertEquals(1, TIERS[ToolChoice.pick(TIERS, 0, 1, 2)]);
        // Level-3 hut (max 3), cap 2: iron, not diamond.
        assertEquals(2, TIERS[ToolChoice.pick(TIERS, 0, 3, 2)]);
        // Max-level hut (Integer.MAX_VALUE), cap 4: netherite.
        assertEquals(4, TIERS[ToolChoice.pick(TIERS, 0, Integer.MAX_VALUE, 4)]);
        // Cap 0: wood.
        assertEquals(0, TIERS[ToolChoice.pick(TIERS, 0, 5, 0)]);
    }

    @Test
    void aTaskThatNeedsMoreThanTheCapStillGetsItsTool()
    {
        // Miner request min 3 (diamond) in a max-level hut, cap 2: diamond.
        assertEquals(3, TIERS[ToolChoice.pick(TIERS, 3, Integer.MAX_VALUE, 2)]);
        assertEquals(3, ToolChoice.ceiling(3, Integer.MAX_VALUE, 2));
        // Shears exist only at level 1; with the cap at wood they are still handed out.
        final int[] shears = {1};
        assertEquals(0, ToolChoice.pick(shears, 0, 1, 0));
        // Nothing fits the hut: none.
        assertEquals(-1, ToolChoice.pick(shears, 0, 0, 2));
        assertEquals(-1, ToolChoice.pick(TIERS, 3, 2, 2));
        assertEquals(-1, ToolChoice.pick(new int[0], 0, 5, 2));
    }

    @Test
    void growersGetWhatTheyPlantAndNothingElse()
    {
        assertTrue(GrowerRules.allows("farmer", GrowerRules.Kind.PLANT));
        assertTrue(GrowerRules.allows("lumberjack", GrowerRules.Kind.PLANT));
        assertTrue(GrowerRules.allows("plantation", GrowerRules.Kind.PLANT));
        assertTrue(GrowerRules.allows("plantation", GrowerRules.Kind.BONE_MEAL));
        assertTrue(GrowerRules.allows("florist", GrowerRules.Kind.COMPOST));
        assertFalse(GrowerRules.allows("farmer", GrowerRules.Kind.BONE_MEAL));
        assertFalse(GrowerRules.allows("farmer", GrowerRules.Kind.OTHER));
        assertFalse(GrowerRules.allows("cook", GrowerRules.Kind.PLANT));
        assertFalse(GrowerRules.allows("baker", GrowerRules.Kind.PLANT));
        assertFalse(GrowerRules.isGrower("warehouse"));
        assertEquals(64, GrowerRules.amount(64, 64));
        assertEquals(64, GrowerRules.amount(200, 64));
        assertEquals(16, GrowerRules.amount(64, 16));
        assertEquals(1, GrowerRules.amount(0, 64));
    }

    @Test
    void emptyFieldsGetStaplesInTurnWithoutDemand()
    {
        assertEquals("minecraft:wheat_seeds", CropPlan.choose(Map.of(), Map.of()));
        assertEquals("minecraft:potato", CropPlan.choose(Map.of(), Map.of("minecraft:wheat_seeds", 1)));
        assertEquals("minecraft:carrot", CropPlan.choose(Map.of(), Map.of("minecraft:wheat_seeds", 1, "minecraft:potato", 1)));
        assertEquals("minecraft:wheat_seeds", CropPlan.choose(Map.of("minecraft:cobblestone", 64), Map.of()));
    }

    @Test
    void demandPicksTheSeedThatGrowsWhatIsAskedFor()
    {
        // A cook asks for potatoes, a baker for wheat: more potatoes wanted.
        assertEquals("minecraft:potato", CropPlan.choose(Map.of("minecraft:potato", 32, "minecraft:wheat", 16), Map.of()));
        // Potatoes already grow on two fields: 32/3 < 16/1, so wheat.
        assertEquals("minecraft:wheat_seeds", CropPlan.choose(Map.of("minecraft:potato", 32, "minecraft:wheat", 16), Map.of("minecraft:potato", 2)));
        assertEquals("minecraft:pumpkin_seeds", CropPlan.choose(Map.of("minecraft:pumpkin_pie", 4), Map.of()));
    }

    @Test
    void fieldBlueprintsKeepTheTownsStyleAndPreferSmallFlatOnes()
    {
        final List<FieldPick.Candidate> c = List.of(
            new FieldPick.Candidate(0, "Caledonia", "field_big2", 39, 26),
            new FieldPick.Candidate(0, "Caledonia", "field_big1", 39, 26),
            new FieldPick.Candidate(2, "Minecolonies Original", "largefield", 13, 13),
            new FieldPick.Candidate(2, "Minecolonies Original", "basicfield", 11, 11),
            new FieldPick.Candidate(2, "Minecolonies Original", "fancyfield", 9, 9),
            new FieldPick.Candidate(1, "Desert Oasis", "sloped", 11, 13),
            new FieldPick.Candidate(1, "Desert Oasis", "flat", 11, 13));
        final List<FieldPick.Candidate> order = FieldPick.order(c);
        assertEquals(3, order.size());
        assertEquals("field_big1", order.get(0).name());
        assertEquals("flat", order.get(1).name());
        assertEquals("fancyfield", order.get(2).name());
        assertTrue(FieldPick.order(List.of()).isEmpty());
    }
}
