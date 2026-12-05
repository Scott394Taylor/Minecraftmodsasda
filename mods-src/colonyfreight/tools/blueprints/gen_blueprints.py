"""Generates Colony Freight's Structurize blueprints (docs/05-blueprints.md, "How blueprints are made").

Writes src/main/resources/blueprints/colonyfreight/freight/:
  pack.json, icon.png, logistics/depot1.blueprint .. depot5.blueprint (Phase 4),
  logistics/freightdock1.blueprint .. freightdock5.blueprint (Phase 5)

The .blueprint format is Structurize 1.0.840's BlueprintUtil.writeBlueprintToNBT: gzip-compressed NBT with
version 1, size_x/y/z, palette (block states), blocks (two palette indices per int, order y, z, x), tile_entities,
entities, required_mods, name, architects, mcversion and optional_data.structurize.primary_offset (the hut).
The hut block entity carries blueprintDataProvider (schematicName, corners relative to the hut, pack, path),
the same keys MineColonies' own hut blueprints use (checked against medievaloak warehouse1.blueprint).
Output is deterministic (gzip mtime 0); --check compares the uncompressed content, so CI can regenerate and
compare whatever zlib version it has.

Usage: python3 -I tools/blueprints/gen_blueprints.py <mod dir> [--check]
"""
import gzip
import io
import pathlib
import struct
import sys
import zlib

PACK_NAME = "Colony Freight"
PACK_DIR = "freight"
MC_DATA_VERSION = 3955  # Minecraft 1.21.1, as in MineColonies 1.1.1420's own blueprints
RACK = "minecolonies:blockminecoloniesrack"

# docs/05 Depot table: footprint (x, z, height) per level. Racks are added per level and never move.
LEVELS = {
    1: (7, 7, 5),
    2: (7, 9, 5),
    3: (9, 9, 6),
    4: (9, 11, 6),
    5: (11, 11, 7),
}
HUT_POS = (1, 1, 1)          # x, y, z inside every level; the building grows towards +x and +z only
DOOR_X = 3                   # door gap in the front wall (z = 0), two blocks high
RACKS = {                    # (x, z) at y = 1, added at that level
    1: [(5, 5), (4, 5)],
    2: [(1, 7), (2, 7)],
    3: [(7, 1), (7, 2)],
    4: [(4, 9), (5, 9), (6, 9), (7, 9)],
    5: [(9, 3), (9, 4), (9, 5), (9, 6)],
}
BARREL = (3, (1, 5))         # level 3 adds one barrel at (x, z)
RACK_COUNT = {1: 2, 2: 4, 3: 6, 4: 10, 5: 14}

# docs/05 Freight Dock table. The front wall (z = 0) has a 3-wide, 3-high loading bay instead of a door.
DOCK_LEVELS = {
    1: (9, 9, 6),
    2: (9, 13, 6),
    3: (11, 13, 7),
    4: (13, 15, 8),
    5: (15, 17, 9),
}
DOCK_BAY = (3, 5, 3)          # x from, x to, height of the loading bay opening in the front wall
DOCK_RACKS = {                # (x, z) at y = 1, added at that level, along the walls of that level
    1: [(7, 1), (7, 2), (7, 3), (7, 4)],
    2: [(1, 11), (2, 11), (3, 11), (4, 11)],
    3: [(9, 1), (9, 2), (9, 3), (9, 4)],
    4: [(1, 13), (2, 13), (3, 13), (4, 13), (5, 13), (6, 13)],
    5: [(13, 1), (13, 2), (13, 3), (13, 4), (13, 5), (13, 6), (13, 7), (13, 8)],
}
DOCK_RACK_COUNT = {1: 4, 2: 8, 3: 12, 4: 18, 5: 26}

# name -> hut block, block entity type, levels, racks, expected rack count, front opening (x from, x to, height),
# extra blocks (level, (x, z), block state).
BUILDINGS = {
    "depot": {
        "hut": "colonyfreight:blockhutdepot", "type": "colonyfreight:depot", "levels": LEVELS, "racks": RACKS,
        "rack_count": RACK_COUNT, "opening": (DOOR_X, DOOR_X, 2), "extra": [(BARREL[0], BARREL[1], ("minecraft:barrel", (("facing", "up"), ("open", "false"))))],
    },
    "freightdock": {
        "hut": "colonyfreight:blockhutfreightdock", "type": "colonyfreight:freightdock", "levels": DOCK_LEVELS, "racks": DOCK_RACKS,
        "rack_count": DOCK_RACK_COUNT, "opening": DOCK_BAY, "extra": [],
    },
}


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


# ---------------------------------------------------------------- building model

def state(name, **props):
    return (name, tuple(sorted(props.items())))


def building_blocks(name, level):
    spec = BUILDINGS[name]
    w, d, h = spec["levels"][level]
    blocks = {}
    for x in range(w):
        for z in range(d):
            blocks[(x, 0, z)] = state("minecraft:cobblestone")
            blocks[(x, h - 1, z)] = state("minecraft:spruce_planks")
            for y in range(1, h - 1):
                edge_x = x in (0, w - 1)
                edge_z = z in (0, d - 1)
                if edge_x and edge_z:
                    blocks[(x, y, z)] = state("minecraft:spruce_log", axis="y")
                elif edge_x or edge_z:
                    blocks[(x, y, z)] = state("minecraft:oak_planks")
                else:
                    blocks[(x, y, z)] = state("minecraft:air")
    # Door gap (Depot) or loading bay (Freight Dock) in the front wall, and side windows.
    x_from, x_to, opening_h = spec["opening"]
    for x in range(x_from, x_to + 1):
        for y in range(1, opening_h + 1):
            blocks[(x, y, 0)] = state("minecraft:air")
    for x in (0, w - 1):
        blocks[(x, 2, d // 2)] = state("minecraft:glass")
    blocks[(w // 2, h - 1, d // 2)] = state("minecraft:glowstone")
    # Hut, racks and barrel from this level and every level below.
    hx, hy, hz = HUT_POS
    blocks[(hx, hy, hz)] = state(spec["hut"], facing="north")
    for lv in range(1, level + 1):
        for (x, z) in spec["racks"][lv]:
            blocks[(x, 1, z)] = state(RACK, facing="north", variant="blockrackemptysingle")
    for (from_level, (bx, bz), block) in spec["extra"]:
        if level >= from_level:
            blocks[(bx, 1, bz)] = block
    return blocks


def blueprint(name, level):
    spec = BUILDINGS[name]
    w, d, h = spec["levels"][level]
    blocks = building_blocks(name, level)
    palette = []
    index = {}
    for key in [state("minecraft:air")] + sorted(set(blocks.values())):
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

    hx, hy, hz = HUT_POS
    path = f"logistics/{name}{level}.blueprint"
    data_provider = {
        "schematicName": f"{name}{level}",
        "corner1": pos(-hx, -hy, -hz),
        "corner2": pos(w - 1 - hx, h - 1 - hy, d - 1 - hz),
        "pack": PACK_NAME,
        "path": path,
        "posTagMap": NbtList(10, []),
    }
    hut_te = {
        "id": spec["type"],
        "x": Short(hx), "y": Short(hy), "z": Short(hz),
        "type": spec["type"],
        "pack": PACK_NAME,
        "path": path,
        "blueprintDataProvider": data_provider,
    }
    root = {
        "version": Byte(1),
        "size_x": Short(w), "size_y": Short(h), "size_z": Short(d),
        "palette": pal,
        "blocks": ints,
        "tile_entities": NbtList(10, [hut_te]),
        "entities": NbtList(10, []),
        "required_mods": NbtList(8, ["minecolonies", "colonyfreight"]),
        "name": f"{name}{level}.blueprint",
        "architects": NbtList(8, ["Colony Freight generator"]),
        "mcversion": Int(MC_DATA_VERSION),
        "optional_data": {"structurize": {"primary_offset": pos(hx, hy, hz)}},
    }
    return nbt_bytes(root), sum(1 for v in blocks.values() if v[0] == RACK)


def icon_png():
    """16x16 icon: a brown crate on a green field. Our own pixels, no third-party asset."""
    size = 16
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            if 3 <= x <= 12 and 4 <= y <= 13:
                edge = x in (3, 12) or y in (4, 13) or x == y or x + y == 16
                row += bytes((92, 60, 30) if edge else (160, 112, 60))
            else:
                row += bytes((88, 140, 70))
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(kind, payload):
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


PACK_JSON = """{
  "name": "Colony Freight",
  "icon": "icon.png",
  "authors": ["Colony Freight generator"],
  "desc": "Colony Freight buildings: the Depot (forward stock for a district) and the Freight Dock (receives caravan freight). Generated by tools/blueprints/gen_blueprints.py.",
  "mods": ["structurize", "minecolonies", "colonyfreight"],
  "version": "1",
  "pack-format": "1"
}
"""


def outputs():
    files = {"pack.json": PACK_JSON.encode("utf-8"), "icon.png": icon_png()}
    for name, spec in BUILDINGS.items():
        for level in spec["levels"]:
            check_containment(name, level)
            data, racks = blueprint(name, level)
            if racks != spec["rack_count"][level]:
                raise SystemExit(f"{name}{level}: {racks} racks, docs/05 says {spec['rack_count'][level]}")
            files[f"logistics/{name}{level}.blueprint"] = data
    return files


def check_containment(name, level):
    """Every rack, the hut and extra blocks of the level below stand at the same place, inside the walls."""
    spec = BUILDINGS[name]
    w, d, h = spec["levels"][level]
    blocks = building_blocks(name, level)
    for lv in range(1, level + 1):
        for (x, z) in spec["racks"][lv]:
            if not (1 <= x <= w - 2 and 1 <= z <= d - 2):
                raise SystemExit(f"{name}{level}: rack {(x, z)} from level {lv} is not inside the walls")
            if blocks[(x, 1, z)][0] != RACK:
                raise SystemExit(f"{name}{level}: rack {(x, z)} from level {lv} was overwritten")
    x_from, x_to, _ = spec["opening"]
    for lv in range(1, level + 1):
        for (x, z) in spec["racks"][lv]:
            if z == 1 and x_from <= x <= x_to:
                raise SystemExit(f"{name}{level}: rack {(x, z)} blocks the front opening")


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
    check = "--check" in argv
    target = root / "src/main/resources/blueprints/colonyfreight" / PACK_DIR
    bad = []
    for rel, data in outputs().items():
        f = target / rel
        if check:
            if not f.exists() or canonical(rel, f.read_bytes()) != canonical(rel, data):
                bad.append(rel)
        else:
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(data)
    if check:
        for b in bad:
            print("OUT OF DATE", b)
        print(f"checked {len(outputs())} files, {len(bad)} out of date")
        return 1 if bad else 0
    print(f"wrote {len(outputs())} files to {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
