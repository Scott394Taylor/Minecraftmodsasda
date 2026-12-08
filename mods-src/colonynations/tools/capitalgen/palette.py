"""Capitals Phase 3, generator step 1 (docs/capitals/design.md 8.2): a style pack's palette by building role.

Reads every hut blueprint of a MineColonies style pack (a folder, or the pinned MineColonies jar) and sorts each block
into one role: foundation, wall, frame, roof, floor, trim, window, door, light or decoration. For each role it keeps the
blocks used with their frequency f = count / role total, and the candidates are the top 3 with f >= 0.05.

Only block names and counts are read; nothing of the pack's blueprints is copied into Colony Nations.

The roles, read from the geometry of each blueprint (labeled game rules, not MineColonies facts):
- ignored: air, Structurize's substitution blocks, MineColonies blocks (huts, racks, beds of the colony), and blocks
  of other mods than Minecraft and Domum Ornamentum;
- by name, anywhere: window (glass and panes), door (doors and trapdoors), light (blocks that give light);
- roof: in each column (x, z) whose top solid block is above the lowest solid layer + 2, the top block and the stairs
  and slabs up to 2 below it;
- foundation: the lowest layer with a solid block;
- shell: a block next to (4 directions) a cell of its layer that open air reaches from the edge of the layer; in the
  shell, logs, wood and pillars are frame, slabs, stairs, walls and fences are trim, the rest is wall;
- floor: inside, a solid block with a non-solid block above it;
- decoration: the rest.
"""

import hashlib
import json
import os
import zipfile
from collections import Counter, deque

from nbt import read

ROLES = ("foundation", "wall", "frame", "roof", "floor", "trim", "window", "door", "light", "decoration")
TOP = 3
MIN_SHARE = 0.05

LIGHT_PARTS = ("torch", "lantern", "glowstone", "shroomlight", "froglight", "candle", "end_rod", "campfire",
               "sea_lantern", "redstone_lamp", "beacon", "jack_o_lantern", "magma_block")
NOT_SOLID_PARTS = ("torch", "lantern", "candle", "carpet", "button", "lever", "pressure_plate", "sign", "banner", "rail",
                   "flower", "sapling", "grass", "fern", "vine", "ladder", "_door", "trapdoor", "pane", "bars", "chain",
                   "end_rod", "flower_pot", "head", "skull", "snow", "water", "lava", "web", "tripwire", "redstone_wire",
                   "lily_pad", "bush", "mushroom", "sugar_cane", "kelp", "seagrass", "crop", "wheat", "carrots", "potatoes",
                   "beetroots", "torchflower", "dripleaf", "spore_blossom", "moss_carpet", "scaffolding", "item_frame")
FRAME_PARTS = ("_log", "_wood", "_stem", "_hyphae", "pillar", "basalt")
TRIM_PARTS = ("_slab", "_stairs", "_wall", "_fence", "fence_gate")


def name_of(entry):
    return entry["Name"]


def ignored(name):
    if name in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:structure_void"):
        return True
    ns = name.split(":", 1)[0]
    return ns not in ("minecraft", "domum_ornamentum")


def is_light(name):
    return any(p in name for p in LIGHT_PARTS)


def is_window(name):
    return "glass" in name


def is_door(name):
    return name.endswith("_door") or name.endswith("trapdoor")


def is_solid(name):
    return not ignored(name) and not any(p in name for p in NOT_SOLID_PARTS)


def is_stairs_or_slab(name):
    return name.endswith("_stairs") or name.endswith("_slab") or "stair" in name or "slab" in name


def decode_blocks(root):
    """The palette index of every cell, in Structurize's order y, z, x (two shorts per int)."""
    sx, sy, sz = int(root["size_x"]), int(root["size_y"]), int(root["size_z"])
    flat = []
    for v in root["blocks"]:
        u = v & 0xFFFFFFFF
        flat.append(u >> 16)
        flat.append(u & 0xFFFF)
    n = sx * sy * sz
    return sx, sy, sz, flat[:n]


def texture_keys(root):
    """Domum Ornamentum cells: position -> a stable string of their textureData."""
    out = {}
    for te in root.get("tile_entities", []):
        td = te.get("textureData")
        if isinstance(td, dict) and td:
            out[(int(te["x"]), int(te["y"]), int(te["z"]))] = json.dumps({k: td[k] for k in sorted(td)}, sort_keys=True)
    return out


def is_hut(root):
    return any(str(e.get("Name", "")).startswith("minecolonies:blockhut") for e in root.get("palette", []))


def classify(root):
    """Counter of (role, block key) for one blueprint."""
    sx, sy, sz, flat = decode_blocks(root)
    pal = [name_of(e) for e in root["palette"]]
    tex = texture_keys(root)

    def at(x, y, z):
        return pal[flat[(y * sz + z) * sx + x]]

    solid = {}
    for y in range(sy):
        for z in range(sz):
            for x in range(sx):
                solid[(x, y, z)] = is_solid(at(x, y, z))
    layers = [y for y in range(sy) if any(solid[(x, y, z)] for z in range(sz) for x in range(sx))]
    if not layers:
        return Counter()
    y0 = layers[0]

    roof = set()
    for z in range(sz):
        for x in range(sx):
            top = next((y for y in range(sy - 1, -1, -1) if solid[(x, y, z)]), None)
            if top is None or top <= y0 + 2:
                continue
            roof.add((x, top, z))
            for y in range(top - 1, max(-1, top - 3), -1):
                if solid[(x, y, z)] and is_stairs_or_slab(at(x, y, z)):
                    roof.add((x, y, z))

    shell = set()
    for y in range(sy):
        outside = set()
        queue = deque()
        for z in range(sz):
            for x in range(sx):
                if (x in (0, sx - 1) or z in (0, sz - 1)) and not solid[(x, y, z)]:
                    outside.add((x, z)); queue.append((x, z))
        while queue:
            x, z = queue.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, nz = x + dx, z + dz
                if 0 <= nx < sx and 0 <= nz < sz and (nx, nz) not in outside and not solid[(nx, y, nz)]:
                    outside.add((nx, nz)); queue.append((nx, nz))
        for z in range(sz):
            for x in range(sx):
                if not solid[(x, y, z)]:
                    continue
                edge = x in (0, sx - 1) or z in (0, sz - 1)
                if edge or any((x + dx, z + dz) in outside for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                    shell.add((x, y, z))

    counts = Counter()
    for y in range(sy):
        for z in range(sz):
            for x in range(sx):
                name = at(x, y, z)
                if ignored(name):
                    continue
                key = name + ("|" + tex[(x, y, z)] if (x, y, z) in tex else "")
                if is_window(name):
                    role = "window"
                elif is_door(name):
                    role = "door"
                elif is_light(name):
                    role = "light"
                elif (x, y, z) in roof:
                    role = "roof"
                elif not solid[(x, y, z)]:
                    role = "decoration"
                elif y == y0:
                    role = "foundation"
                elif (x, y, z) in shell:
                    if any(p in name for p in FRAME_PARTS):
                        role = "frame"
                    elif any(p in name for p in TRIM_PARTS):
                        role = "trim"
                    else:
                        role = "wall"
                elif y + 1 < sy and not solid[(x, y + 1, z)]:
                    role = "floor"
                else:
                    role = "decoration"
                counts[(role, key)] += 1
    return counts


def pack_files(source, folder):
    """(relative path, bytes) of every .blueprint of the pack folder, sorted; source is a directory or a jar."""
    out = []
    if os.path.isdir(source):
        base = os.path.join(source, folder)
        for root, _dirs, files in os.walk(base):
            for f in files:
                if f.endswith(".blueprint"):
                    p = os.path.join(root, f)
                    with open(p, "rb") as fh:
                        out.append((os.path.relpath(p, base).replace(os.sep, "/"), fh.read()))
    else:
        prefix = "blueprints/minecolonies/" + folder + "/"
        with zipfile.ZipFile(source) as z:
            for info in z.infolist():
                if info.filename.startswith(prefix) and info.filename.endswith(".blueprint"):
                    out.append((info.filename[len(prefix):], z.read(info)))
    out.sort()
    return out


def pack_name(source, folder):
    """The pack's display name from its pack.json."""
    if os.path.isdir(source):
        with open(os.path.join(source, folder, "pack.json"), "rb") as fh:
            data = fh.read()
    else:
        with zipfile.ZipFile(source) as z:
            data = z.read("blueprints/minecolonies/" + folder + "/pack.json")
    return json.loads(data.decode("utf-8"))["name"]


def extract(source, folder):
    files = pack_files(source, folder)
    if not files:
        raise SystemExit(f"no blueprints for {folder} in {source}")
    return extract_files(pack_name(source, folder), folder, files)


def extract_files(pack, folder, files):
    """The palette of a pack from its (relative path, bytes) files, sorted by path (capital/gen/GenPalette.extract does
    the same in Java; gen_capitals.py writes a shared test vector)."""
    files = sorted(files)
    total = Counter()
    digest = hashlib.sha256()
    huts = 0
    for rel, data in files:
        root = read(data)
        if not is_hut(root):
            continue
        huts += 1
        counts = classify(root)
        digest.update(rel.encode("utf-8"))
        digest.update(b"\0")
        for (role, key), n in sorted(counts.items()):
            digest.update(f"{role}|{key}|{n}\n".encode("utf-8"))
        total.update(counts)
    roles = {}
    for role in ROLES:
        row = Counter({k: n for (r, k), n in total.items() if r == role})
        size = sum(row.values())
        cands = []
        for key, n in sorted(row.items(), key=lambda kv: (-kv[1], kv[0]))[:TOP]:
            f = n / size
            if f < MIN_SHARE:
                break
            name, _, tex = key.partition("|")
            entry = {"block": name, "f": round(f, 3)}
            if tex:
                entry["textureData"] = json.loads(tex)
            cands.append(entry)
        roles[role] = {"blocks": size, "candidates": cands}
    return {"pack": pack, "folder": folder, "huts": huts, "digest": digest.hexdigest(), "roles": roles}


def all_files(source):
    """(relative path, bytes) of every .blueprint of every MineColonies style pack, sorted (folder or jar)."""
    out = []
    if os.path.isdir(source):
        for root, _dirs, files in os.walk(source):
            for f in files:
                if f.endswith(".blueprint"):
                    p = os.path.join(root, f)
                    with open(p, "rb") as fh:
                        out.append((os.path.relpath(p, source).replace(os.sep, "/"), fh.read()))
    else:
        prefix = "blueprints/minecolonies/"
        with zipfile.ZipFile(source) as z:
            for info in z.infolist():
                if info.filename.startswith(prefix) and info.filename.endswith(".blueprint"):
                    out.append((info.filename[len(prefix):], z.read(info)))
    out.sort()
    return out


def attested(source):
    """Block names of the minecraft and minecolonies namespaces used in any of MineColonies' style-pack blueprints,
    each with the property names it is written with (union over all uses). The generator writes only these (blocks.py)."""
    blocks = {}
    count = 0
    unreadable = 0
    for _rel, data in all_files(source):
        try:
            root = read(data)
        except Exception:  # noqa: BLE001 - a blueprint this reader cannot parse is counted and skipped
            unreadable += 1
            continue
        count += 1
        for entry in root.get("palette", []):
            name = entry["Name"]
            if name.split(":", 1)[0] not in ("minecraft", "minecolonies"):
                continue
            blocks.setdefault(name, set()).update(entry.get("Properties", {}).keys())
    return {"blueprints": count, "unreadable": unreadable,
            "blocks": {k: sorted(v) for k, v in sorted(blocks.items())}}
