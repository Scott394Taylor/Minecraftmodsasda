package com.aexm.colonyminds.textevent;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class WeightedNoRepeatPickerTest
{
    private static final List<String> OPTIONS = List.of("a", "b", "c", "d", "e");

    @Test
    void noRepeatWithinMemory()
    {
        final WeightedNoRepeatPicker.Memory memory = new WeightedNoRepeatPicker.Memory(3);
        final Random random = new Random(3);
        String previous = null;
        for (int i = 0; i < 500; i++)
        {
            final String picked = WeightedNoRepeatPicker.pick(OPTIONS, s -> 1.0, Function.identity(), memory, random);
            assertNotNull(picked);
            assertNotEquals(previous, picked);
            previous = picked;
        }
    }

    @Test
    void stillPicksWhenEverythingWasUsedRecently()
    {
        final WeightedNoRepeatPicker.Memory memory = new WeightedNoRepeatPicker.Memory(10);
        final Random random = new Random(5);
        for (int i = 0; i < 20; i++)
        {
            assertNotNull(WeightedNoRepeatPicker.pick(OPTIONS, s -> 1.0, Function.identity(), memory, random));
        }
    }

    @Test
    void zeroWeightIsNeverPicked()
    {
        final WeightedNoRepeatPicker.Memory memory = new WeightedNoRepeatPicker.Memory(0);
        final Random random = new Random(9);
        for (int i = 0; i < 200; i++)
        {
            assertEquals("a", WeightedNoRepeatPicker.pick(OPTIONS, s -> s.equals("a") ? 1.0 : 0.0, Function.identity(), memory, random));
        }
        assertNull(WeightedNoRepeatPicker.pick(List.<String>of(), s -> 1.0, Function.identity(), memory, random));
    }
}
