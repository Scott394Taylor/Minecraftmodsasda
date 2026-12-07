package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.Grid;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Supply and isolation (docs/outposts/design.md 8.1 to 8.3; Phase 3a). */
public class SupplyTest
{
    private static final OutpostRulesDef.Supply RULES = new OutpostRulesDef.Supply();

    private static Settlement outpost()
    {
        final Settlement s = new Settlement();
        s.id = "o1";
        s.nation = "a";
        s.population = 4;
        s.x = 0;
        s.z = 0;
        return s;
    }

    /** The 8.3 table: F 6, morale 65, readiness 1, cut off from day 1 to day 10, restored with C 74 from day 11. */
    @Test
    public void workedExample()
    {
        final Settlement s = outpost();
        final OutpostRecord r = new OutpostRecord();
        r.supplyDays = 6;
        r.morale = 65;
        r.readiness = 1;
        final double[] f = {5, 4, 3, 2, 1, 0};
        for (int day = 1; day <= 6; day++)
        {
            final Supply.Day d = Supply.day(RULES, s, r, null, false, true, 100);
            assertFalse(d.starving(), "day " + day + " eats from store");
            assertEquals(f[day - 1], r.supplyDays, 1e-9, "F day " + day);
            assertEquals(65 - day, r.morale, 1e-9, "morale day " + day);
            assertEquals(1.0, r.readiness, 1e-9);
            assertEquals(day == 1, d.changed(), "cut-off flips on day 1 only");
        }
        Supply.day(RULES, s, r, null, false, true, 100);
        assertEquals(0, r.supplyDays, 1e-9);
        assertEquals(54, r.morale, 1e-9, "day 7 starves");
        assertEquals(0.9, r.readiness, 1e-9);
        for (int day = 8; day <= 10; day++)
        {
            Supply.day(RULES, s, r, null, false, true, 100);
        }
        assertEquals(39, r.morale, 1e-9);
        assertEquals(0.6, r.readiness, 1e-9);
        assertEquals(10, r.cutOffDays);

        // The restored branch: day 11 and 12 with C = 74 from a real parent (pays nothing).
        final Settlement parent = new Settlement();
        parent.id = "p";
        final OutpostRecord restored = copy(r);
        Supply.Day d = Supply.day(RULES, s, restored, parent, false, false, 74);
        assertTrue(d.changed(), "reconnected");
        assertFalse(d.starving(), "2.22 arriving is not a starving day");
        assertEquals(2.22, d.sent(), 1e-9);
        assertEquals(1.22, restored.supplyDays, 1e-9);
        assertEquals(41, restored.morale, 1e-9);
        assertEquals(0.7, restored.readiness, 1e-9);
        assertEquals(0, restored.cutOffDays);
        Supply.day(RULES, s, restored, parent, false, false, 74);
        assertEquals(2.44, restored.supplyDays, 1e-9);
        assertEquals(43, restored.morale, 1e-9);
        assertEquals(0.8, restored.readiness, 1e-9);
        Supply.day(RULES, s, restored, parent, false, false, 74);
        Supply.day(RULES, s, restored, parent, false, false, 74);
        assertEquals(1.0, restored.readiness, 1e-9, "full readiness on day 14");

        // The cut-off branch goes on: day 13 morale 24, day 14 first below 20, day 16 third day in a row.
        for (int day = 11; day <= 13; day++)
        {
            Supply.day(RULES, s, r, null, false, true, 100);
        }
        assertEquals(24, r.morale, 1e-9);
        assertEquals(0.3, r.readiness, 1e-9);
        assertEquals(0, r.lowMoraleDays);
        Supply.day(RULES, s, r, null, false, true, 100);
        assertEquals(19, r.morale, 1e-9);
        assertEquals(1, r.lowMoraleDays);
        Supply.day(RULES, s, r, null, false, true, 100);
        Supply.day(RULES, s, r, null, false, true, 100);
        assertEquals(9, r.morale, 1e-9);
        assertEquals(3, r.lowMoraleDays, "the garrison would give up (9.2, Phase 5a)");
        assertEquals(0.3, r.readiness, 1e-9, "readiness floor");
    }

    private static OutpostRecord copy(final OutpostRecord r)
    {
        final OutpostRecord c = new OutpostRecord();
        c.supplyDays = r.supplyDays;
        c.morale = r.morale;
        c.readiness = r.readiness;
        c.cutOff = r.cutOff;
        c.cutOffDays = r.cutOffDays;
        c.lowMoraleDays = r.lowMoraleDays;
        return c;
    }

    @Test
    public void aFedConnectedOutpostDriftsToRestAndCapsStores()
    {
        final Settlement s = outpost();
        final OutpostRecord r = new OutpostRecord();
        r.supplyDays = 9.5;
        r.morale = 63;
        r.readiness = 1;
        Supply.day(RULES, s, r, new Settlement(), false, false, 100);
        assertEquals(10, r.supplyDays, 1e-9, "Fmax");
        assertEquals(61, r.morale, 1e-9);
        Supply.day(RULES, s, r, new Settlement(), false, false, 100);
        assertEquals(60, r.morale, 1e-9, "never overshoots the resting value");
        Supply.day(RULES, s, r, new Settlement(), false, false, 20);
        assertEquals(9.6, r.supplyDays, 1e-9, "C 20: 0.6 arrives, one eaten");
    }

    @Test
    public void aNewRecordStartsWithTheSettlersFood()
    {
        final Settlement s = outpost();
        s.morale = 72;
        final OutpostRecord r = new OutpostRecord();
        Supply.start(RULES, s, r);
        assertEquals(RULES.start, r.supplyDays, 1e-9);
        assertEquals(72, r.morale, 1e-9);
        assertEquals(1, r.readiness, 1e-9);
    }

    @Test
    public void aSimulatedParentPaysWhatItCanSpare()
    {
        final Settlement s = outpost(); // 4 people: one day = 4 food
        final OutpostRecord r = new OutpostRecord();
        r.supplyDays = 0;
        r.morale = 60;
        r.readiness = 1;
        final Settlement parent = new Settlement();
        parent.id = "p";
        parent.population = 10;
        parent.setStock(Resource.FOOD, 18); // keeps 10, spares 8 = 2 days
        final Supply.Day d = Supply.day(RULES, s, r, parent, true, false, 100);
        assertEquals(2, d.sent(), 1e-9);
        assertEquals(10, parent.stock(Resource.FOOD), 1e-9);
        assertEquals(1, r.supplyDays, 1e-9);
        assertFalse(d.starving());

        parent.setStock(Resource.FOOD, 11); // spares 1 food = 0.25 days
        final Supply.Day e = Supply.day(RULES, s, r, parent, true, false, 100);
        assertEquals(0.25, e.sent(), 1e-9);
        assertEquals(10, parent.stock(Resource.FOOD), 1e-9);
        assertFalse(e.starving(), "F at dawn was 1");

        parent.setStock(Resource.FOOD, 5); // nothing to spare
        final Supply.Day g = Supply.day(RULES, s, r, parent, true, false, 100);
        assertEquals(0, g.sent(), 1e-9);
        assertEquals(5, parent.stock(Resource.FOOD), 1e-9);
        assertTrue(g.starving());
    }

    @Test
    public void unpaidUpkeepLowersMoraleAndCountsDays()
    {
        final OutpostRecord r = new OutpostRecord();
        r.morale = 60;
        Supply.upkeep(RULES, r, 0.5, 0.2);
        Supply.upkeep(RULES, r, 0.5, 0);
        assertEquals(58, r.morale, 1e-9, "-1 a day unpaid (design 3.4)");
        assertEquals(2, r.unpaidDays);
        Supply.upkeep(RULES, r, 0.5, 0.5);
        assertEquals(58, r.morale, 1e-9);
        assertEquals(0, r.unpaidDays, "a paid day resets the count");
        Supply.upkeep(RULES, r, 0, 0);
        assertEquals(0, r.unpaidDays, "no upkeep due, nothing unpaid");
    }

    @Test
    public void enemyChunksOnTheRoadCutTheOutpostOff()
    {
        final Settlement s = outpost();
        final Settlement parent = new Settlement();
        parent.x = 10 * 16;
        parent.z = 0;
        // Chunks 4, 5 and 6 on the road belong to "e", at war with "a"; chunk 7 belongs to "n", at peace.
        final Supply.Owners owners = (cx, cz) -> cz != 0 ? null : (cx >= 4 && cx <= 6 ? "e" : cx == 7 ? "n" : null);
        assertEquals(3, Supply.enemyChunks(s, parent, owners, "e"::equals));
        assertTrue(Supply.cutOff(RULES, false, 3));
        assertFalse(Supply.cutOff(RULES, false, 2));
        assertTrue(Supply.cutOff(RULES, true, 0), "the network's cut counts alone");
        assertEquals(0, Supply.enemyChunks(s, parent, owners, x -> false));
        assertEquals(Grid.key(-3, 5), Grid.key(Grid.x(Grid.key(-3, 5)), Grid.z(Grid.key(-3, 5))), "keys decode");
    }
}
