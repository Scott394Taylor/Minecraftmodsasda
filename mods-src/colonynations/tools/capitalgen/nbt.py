"""Minimal, deterministic NBT reader and writer for Structurize blueprints (Capitals Phase 3, design 8.2 step 7).

The writer is the same as tools/blueprints/gen_temples.py's (Religion) and gen_walls.py's (Outposts): typed wrappers,
keys written in the order given, gzip with modification time 0, so the same model gives the same bytes. The reader
turns a blueprint back into plain Python values (for palette extraction and the --check comparison).
"""

import gzip
import io
import struct


class Byte(int): pass
class Short(int): pass
class Int(int): pass
class Long(int): pass
class Float(float): pass
class Double(float): pass
class ByteArray(bytes): pass
class IntArray(list): pass
class LongArray(list): pass


class NbtList(list):
    def __init__(self, tag_type, items):
        super().__init__(items)
        self.tag_type = tag_type


def tag_type(v):
    if isinstance(v, Byte): return 1
    if isinstance(v, Short): return 2
    if isinstance(v, Int): return 3
    if isinstance(v, Long): return 4
    if isinstance(v, Float): return 5
    if isinstance(v, Double): return 6
    if isinstance(v, ByteArray): return 7
    if isinstance(v, str): return 8
    if isinstance(v, NbtList): return 9
    if isinstance(v, dict): return 10
    if isinstance(v, IntArray): return 11
    if isinstance(v, LongArray): return 12
    raise TypeError(f"untyped NBT value {v!r}")


def _write(out, v):
    t = tag_type(v)
    if t == 1: out.write(struct.pack(">b", v))
    elif t == 2: out.write(struct.pack(">h", v))
    elif t == 3: out.write(struct.pack(">i", v))
    elif t == 4: out.write(struct.pack(">q", v))
    elif t == 5: out.write(struct.pack(">f", v))
    elif t == 6: out.write(struct.pack(">d", v))
    elif t == 7:
        out.write(struct.pack(">i", len(v))); out.write(bytes(v))
    elif t == 8:
        b = v.encode("utf-8")
        out.write(struct.pack(">H", len(b))); out.write(b)
    elif t == 9:
        out.write(struct.pack(">b", v.tag_type)); out.write(struct.pack(">i", len(v)))
        for item in v:
            _write(out, item)
    elif t == 10:
        for k, item in v.items():
            out.write(struct.pack(">b", tag_type(item)))
            kb = k.encode("utf-8")
            out.write(struct.pack(">H", len(kb))); out.write(kb)
            _write(out, item)
        out.write(b"\x00")
    elif t == 11:
        out.write(struct.pack(">i", len(v)))
        for i in v:
            out.write(struct.pack(">i", i))
    elif t == 12:
        out.write(struct.pack(">i", len(v)))
        for i in v:
            out.write(struct.pack(">q", i))


def to_bytes(root):
    """Gzip NBT with an empty root name and modification time 0 (byte-identical per model)."""
    out = io.BytesIO()
    out.write(b"\x0a"); out.write(struct.pack(">H", 0))
    _write(out, root)
    return gzip.compress(out.getvalue(), mtime=0)


def raw_bytes(root):
    """The uncompressed NBT (what --check compares: gzip output may differ between zlib builds)."""
    out = io.BytesIO()
    out.write(b"\x0a"); out.write(struct.pack(">H", 0))
    _write(out, root)
    return out.getvalue()


class _Reader:
    def __init__(self, data):
        self.b = data
        self.i = 0

    def take(self, n):
        s = self.b[self.i:self.i + n]
        if len(s) != n:
            raise ValueError("truncated NBT")
        self.i += n
        return s

    def u(self, fmt):
        n = struct.calcsize(fmt)
        return struct.unpack(fmt, self.take(n))[0]

    def string(self):
        return self.take(self.u(">H")).decode("utf-8")

    def payload(self, t):
        if t == 1: return Byte(self.u(">b"))
        if t == 2: return Short(self.u(">h"))
        if t == 3: return Int(self.u(">i"))
        if t == 4: return Long(self.u(">q"))
        if t == 5: return Float(self.u(">f"))
        if t == 6: return Double(self.u(">d"))
        if t == 7: return ByteArray(self.take(self.u(">i")))
        if t == 8: return self.string()
        if t == 9:
            et = self.u(">b"); n = self.u(">i")
            return NbtList(et, [self.payload(et) for _ in range(n)])
        if t == 10:
            d = {}
            while True:
                ct = self.u(">b")
                if ct == 0:
                    return d
                name = self.string()
                d[name] = self.payload(ct)
        if t == 11:
            n = self.u(">i"); return IntArray(struct.unpack(f">{n}i", self.take(4 * n)))
        if t == 12:
            n = self.u(">i"); return LongArray(struct.unpack(f">{n}q", self.take(8 * n)))
        raise ValueError(f"unknown NBT tag {t}")


def read(data):
    """Parses gzip or plain NBT bytes; returns the root compound."""
    if data[:2] == b"\x1f\x8b":
        data = gzip.decompress(data)
    r = _Reader(data)
    t = r.u(">b")
    if t != 10:
        raise ValueError("root is not a compound")
    r.string()
    return r.payload(10)
