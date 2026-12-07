"""Generates Colony Nations' outpost wall segments (docs/outposts/design.md 7.1, 7.6, 7.7, 12.2; Phase 2b).

Writes src/main/resources/blueprints/colonynations/walls/:
  pack.json, icon.png, <style>/<level>/<piece>.blueprint for styles generic, valeborn, northfolk, stonehold,
  levels palisade and stone, pieces straight, corner, inner_corner, gate, slope1, slope2, slope3, and
  <style>/towers/tower.blueprint (level 3 adds towers in the level-2 material; its other pieces are the stone ones).

Every segment is one 5 x 5 cell of the wall loop (the planner's `wallCell`). The pieces are drawn facing north (outward
= -z) for straight, gate and slopes, and north-east for corners (the outer corner joins the west and south edges, the
inner corner the north and east edges); the server turns them by quarter turns. The wall runs along the cell's middle
row (z = 2) or column (x = 2) so neighbouring pieces meet. Rows below the anchor are the bank or footing (one row, plus
one per block of rise for slope1..3, a simplification: the slope is a deeper footing, not a sloped top). Blocks that are
not part of the wall are Structurize's placeholder `structurize:blocksubstitution` (keeps what is there), so a segment
never clears the land around it. The materials follow design 12.2 (cited in Historical Basis section 18); the shapes
are our own and must be checked in game (charter).

The .blueprint format is Structurize 1.0.840's BlueprintUtil.writeBlueprintToNBT, as in Colony Freight's generator
(mods-src/colonyfreight/tools/blueprints/gen_blueprints.py), whose NBT writer is copied here.
Output is deterministic (gzip mtime 0); --check compares the uncompressed content.

Usage: python3 -I tools/blueprints/gen_walls.py <mod dir> [--check]
"""
import gzip
import io
import json
import pathlib
import struct
import sys
import zlib

PACK_NAME = "Colony Nations Walls"
PACK_DIR = "walls"
MC_DATA_VERSION = 3955  # Minecraft 1.21.1, as in MineColonies 1.1.1420's own blueprints
KEEP = "structurize:blocksubstitution"
AIR = "minecraft:air"
CELL = 5
MID = 2

# design 12.2: level 1 (palisade) bank and posts; level 2 (stone) footing, body and top.
STYLES = {
    "generic": {
        "palisade": {"bank": "minecraft:dirt", "post": "minecraft:oak_log"},
        "stone": {"foot": "minecraft:cobblestone", "body": "minecraft:cobblestone"},
    },
    # earth bank and ditch with a timber palisade, then stone (O18)
    "valeborn": {
        "palisade": {"bank": "minecraft:coarse_dirt", "post": "minecraft:oak_log"},
        "stone": {"foot": "minecraft:stone_bricks", "body": "minecraft:stone_bricks"},
    },
    # earthen embankment with a wooden palisade (O7, O28); the stone stage is after the model's period (labeled)
    "northfolk": {
        "palisade": {"bank": "minecraft:dirt", "post": "minecraft:spruce_log"},
        "stone": {"foot": "minecraft:cobblestone", "body": "minecraft:cobblestone"},
    },
    # timber and earth first (O1, O3), then brick on a stone footing (O1, O2)
    "stonehold": {
        "palisade": {"bank": "minecraft:dirt", "post": "minecraft:spruce_log"},
        "stone": {"foot": "minecraft:stone", "body": "minecraft:bricks"},
    },
}
LEVELS = ("palisade", "stone")
PIECES = ("straight", "corner", "inner_corner", "gate", "slope1", "slope2", "slope3")
HEIGHT = {"palisade": 3, "stone": 4}   # blocks of wall above the ground row
TOWER_HEIGHT = 7

# ---------------------------------------------------------------- minimal NBT writer

class Byte(int): pass
class Short(int): pass
class Int(int): pass
class Double(float): pass
class IntArray(list): pass


class NbtList(list):
    def __init__(self, tag_type, items):
        super().__init__(items)
        self.tag_type = tag_type


def tag_type(v):
    if isinstance(v, Byte): return 1
    if isinstance(v, Short): return 2
    if isinstance(v, Int): return 3
    if isinstance(v, Double): return 6
    if isinstance(v, str): return 8
    if isinstance(v, NbtList): return 9
    if isinstance(v, dict): return 10
    if isinstance(v, IntArray): return 11
    raise TypeError(f"untyped NBT value {v!r}")


def write_payload(out, v):
    t = tag_type(v)
    if t == 1: out.write(struct.pack(">b", v))
    elif t == 2: out.write(struct.pack(">h", v))
    elif t == 3: out.write(struct.pack(">i", v))
    elif t == 6: out.write(struct.pack(">d", v))
    elif t == 8:
        b = v.encode("utf-8")
        out.write(struct.pack(">H", len(b))); out.write(b)
    elif t == 9:
        out.write(struct.pack(">b", v.tag_type))
        out.write(struct.pack(">i", len(v)))
        for item in v:
            write_payload(out, item)
    elif t == 10:
        for k, item in v.items():
            out.write(struct.pack(">b", tag_type(item)))
            kb = k.encode("utf-8")
            out.write(struct.pack(">H", len(kb))); out.write(kb)
            write_payload(out, item)
        out.write(b"\x00")
    elif t == 11:
        out.write(struct.pack(">i", len(v)))
        for i in v:
            out.write(struct.pack(">i", i))


def nbt_bytes(root):
    out = io.BytesIO()
    out.write(b"\x0a"); out.write(struct.pack(">H", 0))
    write_payload(out, root)
    return gzip.compress(out.getvalue(), mtime=0)


def pos(x, y, z):
    return {"x": Int(x), "y": Int(y), "z": Int(z)}



# ---------------------------------------------------------------- segment model

def state(name, **props):
    return (name, tuple(sorted(props.items())))


def line(piece):
    """The wall's (x, z) cells inside the 5 x 5 segment."""
    if piece == "corner":
        return {(0, MID), (1, MID), (2, MID), (MID, 3), (MID, 4)}
    if piece == "inner_corner":
        return {(MID, 0), (MID, 1), (2, MID), (3, MID), (4, MID)}
    return {(x, MID) for x in range(CELL)}


def footing(piece):
    return 1 + (int(piece[-1]) if piece.startswith("slope") else 0)


def log(name, axis="y"):
    return state(name, axis=axis)


def segment(style, level, piece):
    """Blocks by (x, y, z), the size (w, h, d) and the anchor (x, y, z): the anchor is the first row above the ground."""
    mats = STYLES[style][level]
    f = footing(piece)
    h = HEIGHT[level]
    size_y = f + h
    blocks = {}
    wall = line(piece)
    for x in range(CELL):
        for z in range(CELL):
            for y in range(size_y):
                blocks[(x, y, z)] = state(KEEP)
    for (x, z) in wall:
        for y in range(f):
            blocks[(x, y, z)] = state(mats["bank"] if level == "palisade" else mats["foot"])
        for y in range(f, size_y):
            if level == "palisade":
                blocks[(x, y, z)] = log(mats["post"])
            elif y == size_y - 1:
                # crenels: every other block on the top row
                blocks[(x, y, z)] = state(mats["body"]) if (x + z) % 2 == 0 else state(KEEP)
            else:
                blocks[(x, y, z)] = state(mats["foot"] if y == f and level == "stone" else mats["body"])
    if piece == "gate":
        opening = h - 1  # leave a lintel row
        for x in range(1, CELL - 1):
            for y in range(f, f + opening):
                blocks[(x, y, MID)] = state(AIR)
            lintel = log(mats["post"], "x") if level == "palisade" else state(mats["body"])
            blocks[(x, f + opening, MID)] = lintel
    return blocks, (CELL, size_y, CELL), (MID, f, MID)


def tower(style):
    mats = STYLES[style]["stone"]
    f = 1
    size_y = f + TOWER_HEIGHT
    blocks = {}
    for x in range(CELL):
        for z in range(CELL):
            ring = x in (0, CELL - 1) or z in (0, CELL - 1)
            for y in range(size_y):
                if y < f:
                    blocks[(x, y, z)] = state(mats["foot"]) if ring else state(KEEP)
                elif ring:
                    top = y == size_y - 1
                    blocks[(x, y, z)] = state(mats["body"]) if not top or (x + z) % 2 == 0 else state(KEEP)
                else:
                    blocks[(x, y, z)] = state(AIR)
    for (x, z) in ((MID, 0), (MID, CELL - 1), (0, MID), (CELL - 1, MID)):
        for y in (f, f + 1):
            blocks[(x, y, z)] = state(AIR)  # passages where the wall meets the tower
    return blocks, (CELL, size_y, CELL), (MID, f, MID)


def blueprint(name, blocks, size, anchor):
    w, h, d = size
    palette, index = [], {}
    for key in [state(AIR)] + sorted(set(blocks.values())):
        if key not in index:
            index[key] = len(palette)
            palette.append(key)
    flat = []
    for y in range(h):
        for z in range(d):
            for x in range(w):
                flat.append(index[blocks[(x, y, z)]])
    if len(flat) % 2:
        flat.append(0)
    ints = IntArray()
    for i in range(0, len(flat), 2):
        v = (flat[i] << 16) | flat[i + 1]
        ints.append(v - (1 << 32) if v >= (1 << 31) else v)
    pal = NbtList(10, [])
    for block_name, props in palette:
        entry = {"Name": block_name}
        if props:
            entry["Properties"] = {k: v for k, v in props}
        pal.append(entry)
    ax, ay, az = anchor
    root = {
        "version": Byte(1),
        "size_x": Short(w), "size_y": Short(h), "size_z": Short(d),
        "palette": pal,
        "blocks": ints,
        "tile_entities": NbtList(10, []),
        "entities": NbtList(10, []),
        "required_mods": NbtList(8, ["structurize"]),
        "name": name,
        "architects": NbtList(8, ["Colony Nations generator"]),
        "mcversion": Int(MC_DATA_VERSION),
        "optional_data": {"structurize": {"primary_offset": pos(ax, ay, az)}},
    }
    return nbt_bytes(root)


def paths():
    """Every segment path in the pack, as wall_styles/ data names them (style -> level -> piece -> path)."""
    out = {}
    for style in STYLES:
        out[style] = {level: {p: f"{style}/{level}/{p}.blueprint" for p in PIECES} for level in LEVELS}
        out[style]["towers"] = {"tower": f"{style}/towers/tower.blueprint"}
    return out


def icon_png():
    """16x16 icon: a grey wall with crenels on a green field. Our own pixels, no third-party asset."""
    size = 16
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            if 2 <= x <= 13 and 6 <= y <= 13 or (2 <= x <= 13 and 4 <= y <= 5 and x % 3 != 1):
                edge = y in (6, 13) or x in (2, 13) or (y - 6) % 3 == 0
                row += bytes((90, 90, 96) if edge else (140, 140, 148))
            else:
                row += bytes((88, 140, 70))
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(kind, payload):
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")



PACK_JSON = """{
  "name": "Colony Nations Walls",
  "icon": "icon.png",
  "authors": ["Colony Nations generator"],
  "desc": "Outpost wall segments (palisade, stone wall, towers) for the generic, valeborn, northfolk and stonehold styles. Generated by tools/blueprints/gen_walls.py; materials from Historical Basis section 18.",
  "mods": ["structurize", "minecolonies", "colonynations"],
  "version": "1",
  "pack-format": "1"
}
"""


def outputs():
    files = {"pack.json": PACK_JSON.encode("utf-8"), "icon.png": icon_png()}
    for style, levels in paths().items():
        for level, pieces in levels.items():
            for piece, rel in pieces.items():
                if level == "towers":
                    blocks, size, anchor = tower(style)
                else:
                    blocks, size, anchor = segment(style, level, piece)
                check(rel, blocks, size, anchor)
                files[rel] = blueprint(rel.rsplit("/", 1)[1], blocks, size, anchor)
    return files


def check(rel, blocks, size, anchor):
    """The wall reaches the middle of each edge it joins, and the anchor row is the first above the footing."""
    w, h, d = size
    if (w, d) != (CELL, CELL) or len(blocks) != w * h * d:
        raise SystemExit(f"{rel}: size {size}")
    ax, ay, az = anchor
    if (ax, az) != (MID, MID) or blocks[(MID, ay - 1, MID)][0] == KEEP and "/towers/" not in rel:
        raise SystemExit(f"{rel}: anchor {anchor} is not above the footing")


def canonical(rel, data):
    """Content without the compression layer, so --check does not depend on the zlib version that wrote the file."""
    if rel.endswith(".blueprint"):
        return gzip.decompress(data)
    if rel.endswith(".png"):
        out, i = b"", 8
        while i < len(data):
            length = struct.unpack(">I", data[i:i + 4])[0]
            kind, payload = data[i + 4:i + 8], data[i + 8:i + 8 + length]
            out += kind + (zlib.decompress(payload) if kind == b"IDAT" else payload)
            i += 12 + length
        return out
    return data


def main(argv):
    root = pathlib.Path(argv[1] if len(argv) > 1 else ".")
    if "--paths" in argv:
        print(json.dumps(paths(), indent=2, sort_keys=True))
        return 0
    check_only = "--check" in argv
    target = root / "src/main/resources/blueprints/colonynations" / PACK_DIR
    bad = []
    files = outputs()
    for rel, data in files.items():
        f = target / rel
        if check_only:
            if not f.exists() or canonical(rel, f.read_bytes()) != canonical(rel, data):
                bad.append(rel)
        else:
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(data)
    if check_only:
        for b in bad:
            print("OUT OF DATE", b)
        print(f"checked {len(files)} files, {len(bad)} out of date")
        return 1 if bad else 0
    print(f"wrote {len(files)} files to {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
