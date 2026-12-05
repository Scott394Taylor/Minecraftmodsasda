package com.aexm.colonyfreight.storage;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockAdviceTest
{
    private static final StockAdvice.Settings READY = new StockAdvice.Settings(0.85, true, 20);

    @Test
    void overflowMisplacedSlotAAndDeadStock()
    {
        final List<StockAdvice.RackView> racks = List.of(
            new StockAdvice.RackView(1L, Zone.PICK, Map.of("dirt", 64), 9, 10),
            new StockAdvice.RackView(2L, Zone.FOOD, Map.of("bread", 32), 9, 10),
            new StockAdvice.RackView(3L, null, Map.of("bread", 16, "torch", 64, "stone", 128), 9, 10));
        final Map<String, Integer> picks = Map.of("torch", 40, "dirt", 2, "bread", 5);
        final StockAdvice.Report r = StockAdvice.build(racks, item -> "bread".equals(item) ? Zone.FOOD : null, picks, picks, READY);

        assertEquals(90, r.fillPercent());
        assertEquals(StockAdvice.Type.OVERFLOW, r.advice().get(0).type());
        assertTrue(r.advice().contains(new StockAdvice.Advice(StockAdvice.Type.SLOT_A, "torch", 64, Zone.PICK)));
        assertTrue(r.advice().contains(new StockAdvice.Advice(StockAdvice.Type.MISPLACED, "bread", 16, Zone.FOOD)));
        assertTrue(r.advice().contains(new StockAdvice.Advice(StockAdvice.Type.DEAD_STOCK, "stone", 128, null)));
        assertEquals('A', r.abc().get("torch"));
    }

    @Test
    void noPickZoneMeansNoSlottingAdviceAndYoungLedgerMeansNoDeadStock()
    {
        final List<StockAdvice.RackView> racks = List.of(new StockAdvice.RackView(1L, null, Map.of("torch", 64), 1, 10));
        final StockAdvice.Report r = StockAdvice.build(racks, item -> null, Map.of("torch", 40), Map.of(),
            new StockAdvice.Settings(0.85, false, 20));
        assertTrue(r.advice().isEmpty());
    }
}
