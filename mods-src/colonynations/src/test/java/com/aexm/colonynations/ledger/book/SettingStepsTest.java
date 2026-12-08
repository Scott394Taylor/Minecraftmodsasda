package com.aexm.colonynations.ledger.book;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Realm Ledger Phase 6 part 3 (docs/ledger/design.md section 24): how World Settings step numbers and choices. */
class SettingStepsTest
{
    @Test
    void stepsAreRoundNumbersOfAboutAFiftiethOfTheRange()
    {
        assertEquals(5.0, SettingSteps.nice(7.3));
        assertEquals(2.0, SettingSteps.nice(2.0));
        assertEquals(0.02, SettingSteps.nice(0.03), 1e-12);
        assertEquals(50.0, SettingSteps.nice(72.8));
        // chronicleDays 10..3650: a fiftieth is 72.8, so the step is 50.
        assertEquals(50.0, SettingSteps.step(120, 10.0, 3650.0, true));
        // a small whole range steps by 1, never less.
        assertEquals(1.0, SettingSteps.step(3, 0.0, 10.0, true));
        // hudOpacity-like 0.1..1: 0.018 -> 0.01.
        assertEquals(0.01, SettingSteps.step(0.8, 0.1, 1.0, false), 1e-12);
        // an open range (Integer.MAX_VALUE) follows the value: 600 / 10 = 60 -> 50.
        assertEquals(50.0, SettingSteps.step(600, 0.0, (double) Integer.MAX_VALUE, true));
    }

    @Test
    void movesStayInsideTheRangeAndRound()
    {
        assertEquals(170.0, SettingSteps.move(120, 10.0, 3650.0, true, 1));
        assertEquals(120.0, SettingSteps.move(170, 10.0, 3650.0, true, -1));
        assertEquals(3650.0, SettingSteps.move(3640, 10.0, 3650.0, true, 1));
        assertEquals(10.0, SettingSteps.move(30, 10.0, 3650.0, true, -1));
        assertEquals(0.81, SettingSteps.move(0.8, 0.1, 1.0, false, 1), 1e-12);
    }

    @Test
    void choicesWrapRoundAndCommentsAreShortened()
    {
        assertEquals("B", SettingSteps.next(List.of("A", "B", "C"), "A"));
        assertEquals("A", SettingSteps.next(List.of("A", "B", "C"), "C"));
        assertEquals("A", SettingSteps.next(List.of("A", "B"), "Z"));
        assertEquals("one two three", SettingSteps.shortComment(" one\n two\r\n  three ", 100));
        assertEquals("abcdefg...", SettingSteps.shortComment("abcdefghijklmnop", 10));
        assertEquals("", SettingSteps.shortComment(null, 10));
    }
}
