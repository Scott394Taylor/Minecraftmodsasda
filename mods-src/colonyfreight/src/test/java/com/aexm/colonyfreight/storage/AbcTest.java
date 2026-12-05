package com.aexm.colonyfreight.storage;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** docs/02 section 5 worked example. */
class AbcTest
{
    @Test
    void docsWorkedExample()
    {
        final int[] picks = {400, 250, 120, 80, 50, 40, 30, 15, 10, 5};
        final Map<String, Integer> in = new HashMap<>();
        for (int i = 0; i < picks.length; i++)
        {
            in.put("item" + (i + 1), picks[i]);
        }
        final Map<String, Character> c = Abc.classify(in);
        assertEquals('A', c.get("item1"));
        assertEquals('A', c.get("item2"));
        assertEquals('B', c.get("item3"));
        assertEquals('B', c.get("item5"));
        assertEquals('C', c.get("item6"));
        assertEquals('C', c.get("item10"));
    }

    @Test
    void singlePickedItemIsAAndUnpickedAreC()
    {
        final Map<String, Character> c = Abc.classify(Map.of("x", 3, "y", 0, "z", 0));
        assertEquals('A', c.get("x"));
        assertEquals('C', c.get("y"));
        assertEquals('C', c.get("z"));
    }
}
