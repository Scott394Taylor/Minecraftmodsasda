package com.aexm.colonynations.persist;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GzipTest
{
    @Test
    void roundTripAndSmallerThanNbtStringLimit() throws Exception
    {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5000; i++)
        {
            sb.append("{\"id\":\"s").append(i).append("\",\"tier\":\"VILLAGE\",\"stock\":{\"food\":12.5}},");
        }
        final String text = sb.toString();
        assertTrue(text.length() > 65535, "test text must exceed the NBT string limit");
        final byte[] packed = Gzip.pack(text);
        assertEquals(text, Gzip.unpack(packed));
        assertTrue(packed.length < text.length() / 5, "repetitive JSON should compress well, got " + packed.length);
    }
}
