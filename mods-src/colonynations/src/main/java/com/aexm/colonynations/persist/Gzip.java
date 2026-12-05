package com.aexm.colonynations.persist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The save is JSON (readable, migratable) stored gzip-compressed as an NBT byte array: an NBT string is limited to
 * 65535 bytes of modified UTF-8, and the 100-day soak world (79 settlements) is about 204 KB of JSON.
 */
public final class Gzip
{
    private Gzip()
    {
    }

    public static byte[] pack(final String text)
    {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out))
        {
            gz.write(text.getBytes(StandardCharsets.UTF_8));
        }
        catch (final IOException e)
        {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    public static String unpack(final byte[] data) throws IOException
    {
        try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(data)))
        {
            return new String(gz.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
