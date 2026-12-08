package com.aexm.colonynations.capital.gen;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Capitals Phase 7 (design 15.21): a small NBT writer and reader, the Java port of {@code tools/capitalgen/nbt.py}.
 * Compounds are {@link LinkedHashMap}s written in insertion order, so a blueprint built the same way as the Python
 * generator's has the same bytes. Values: {@link Byte}, {@link Short}, {@link Integer}, {@link Long}, {@link Float},
 * {@link Double}, {@code byte[]}, {@link String} (modified UTF-8, as Minecraft writes it; the same bytes as Python's
 * UTF-8 for every string the generator writes), {@link NbtList}, {@code Map<String, Object>}, {@code int[]},
 * {@code long[]}. No Minecraft classes, so the parity test runs without the game.
 */
public final class GenNbt
{
    private GenNbt()
    {
    }

    /** A list with its element type (Python's NbtList). */
    public record NbtList(int type, List<Object> items)
    {
        public static NbtList of(final int type, final Object... items)
        {
            return new NbtList(type, new ArrayList<>(List.of(items)));
        }
    }

    public static final int END = 0;
    public static final int BYTE = 1;
    public static final int SHORT = 2;
    public static final int INT = 3;
    public static final int LONG = 4;
    public static final int FLOAT = 5;
    public static final int DOUBLE = 6;
    public static final int BYTE_ARRAY = 7;
    public static final int STRING = 8;
    public static final int LIST = 9;
    public static final int COMPOUND = 10;
    public static final int INT_ARRAY = 11;
    public static final int LONG_ARRAY = 12;

    static int type(final Object v)
    {
        if (v instanceof Byte)
        {
            return BYTE;
        }
        if (v instanceof Short)
        {
            return SHORT;
        }
        if (v instanceof Integer)
        {
            return INT;
        }
        if (v instanceof Long)
        {
            return LONG;
        }
        if (v instanceof Float)
        {
            return FLOAT;
        }
        if (v instanceof Double)
        {
            return DOUBLE;
        }
        if (v instanceof byte[])
        {
            return BYTE_ARRAY;
        }
        if (v instanceof String)
        {
            return STRING;
        }
        if (v instanceof NbtList)
        {
            return LIST;
        }
        if (v instanceof Map)
        {
            return COMPOUND;
        }
        if (v instanceof int[])
        {
            return INT_ARRAY;
        }
        if (v instanceof long[])
        {
            return LONG_ARRAY;
        }
        throw new IllegalArgumentException("untyped NBT value " + v);
    }

    @SuppressWarnings("unchecked")
    private static void write(final DataOutputStream out, final Object v) throws IOException
    {
        switch (type(v))
        {
            case BYTE -> out.writeByte((Byte) v);
            case SHORT -> out.writeShort((Short) v);
            case INT -> out.writeInt((Integer) v);
            case LONG -> out.writeLong((Long) v);
            case FLOAT -> out.writeFloat((Float) v);
            case DOUBLE -> out.writeDouble((Double) v);
            case BYTE_ARRAY -> {
                out.writeInt(((byte[]) v).length);
                out.write((byte[]) v);
            }
            case STRING -> out.writeUTF((String) v);
            case LIST -> {
                final NbtList l = (NbtList) v;
                out.writeByte(l.type());
                out.writeInt(l.items().size());
                for (final Object item : l.items())
                {
                    write(out, item);
                }
            }
            case COMPOUND -> {
                for (final Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet())
                {
                    out.writeByte(type(e.getValue()));
                    out.writeUTF(e.getKey());
                    write(out, e.getValue());
                }
                out.writeByte(END);
            }
            case INT_ARRAY -> {
                final int[] a = (int[]) v;
                out.writeInt(a.length);
                for (final int i : a)
                {
                    out.writeInt(i);
                }
            }
            case LONG_ARRAY -> {
                final long[] a = (long[]) v;
                out.writeInt(a.length);
                for (final long i : a)
                {
                    out.writeLong(i);
                }
            }
            default -> throw new IllegalStateException();
        }
    }

    /** The uncompressed NBT of a root compound with an empty name (what digests.json hashes). */
    public static byte[] rawBytes(final Map<String, Object> root)
    {
        try
        {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(COMPOUND);
            out.writeUTF("");
            write(out, root);
            out.flush();
            return bytes.toByteArray();
        }
        catch (final IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /** Gzip NBT, as Structurize reads a .blueprint. */
    public static byte[] gzipBytes(final Map<String, Object> root)
    {
        try
        {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bytes))
            {
                gz.write(rawBytes(root));
            }
            return bytes.toByteArray();
        }
        catch (final IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------------------------------------ reader

    private static Object read(final DataInputStream in, final int t, final int depth) throws IOException
    {
        if (depth > 512)
        {
            throw new IOException("NBT nested too deep");
        }
        return switch (t)
        {
            case BYTE -> in.readByte();
            case SHORT -> in.readShort();
            case INT -> in.readInt();
            case LONG -> in.readLong();
            case FLOAT -> in.readFloat();
            case DOUBLE -> in.readDouble();
            case BYTE_ARRAY -> {
                final byte[] a = new byte[length(in)];
                in.readFully(a);
                yield a;
            }
            case STRING -> in.readUTF();
            case LIST -> {
                final int et = in.readByte();
                final int n = length(in);
                final List<Object> items = new ArrayList<>(Math.min(n, 4096));
                for (int i = 0; i < n; i++)
                {
                    items.add(read(in, et, depth + 1));
                }
                yield new NbtList(et, items);
            }
            case COMPOUND -> {
                final Map<String, Object> m = new LinkedHashMap<>();
                while (true)
                {
                    final int ct = in.readByte();
                    if (ct == END)
                    {
                        break;
                    }
                    final String name = in.readUTF();
                    m.put(name, read(in, ct, depth + 1));
                }
                yield m;
            }
            case INT_ARRAY -> {
                final int[] a = new int[length(in)];
                for (int i = 0; i < a.length; i++)
                {
                    a[i] = in.readInt();
                }
                yield a;
            }
            case LONG_ARRAY -> {
                final long[] a = new long[length(in)];
                for (int i = 0; i < a.length; i++)
                {
                    a[i] = in.readLong();
                }
                yield a;
            }
            default -> throw new IOException("unknown NBT tag " + t);
        };
    }

    private static int length(final DataInputStream in) throws IOException
    {
        final int n = in.readInt();
        if (n < 0 || n > 64 * 1024 * 1024)
        {
            throw new IOException("bad NBT length " + n);
        }
        return n;
    }

    /** Parses gzip or plain NBT bytes; returns the root compound. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> read(final byte[] data) throws IOException
    {
        InputStream raw = new ByteArrayInputStream(data);
        if (data.length >= 2 && (data[0] & 0xFF) == 0x1f && (data[1] & 0xFF) == 0x8b)
        {
            raw = new GZIPInputStream(raw);
        }
        try (DataInputStream in = new DataInputStream(raw))
        {
            if (in.readByte() != COMPOUND)
            {
                throw new IOException("root is not a compound");
            }
            in.readUTF();
            return (Map<String, Object>) read(in, COMPOUND, 0);
        }
    }
}
