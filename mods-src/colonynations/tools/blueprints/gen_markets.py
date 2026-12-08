"""Generates Colony Nations' Market hut blueprints (spec 06 Phase 2b part 2; docs/economy/design.md section 13).

Writes three Structurize style packs into src/main/resources/blueprints/colonynations/:
  markets_<theme>/pack.json, icon.png, economy/market/cn_market1.blueprint .. cn_market3.blueprint
for the themes valeborn (oak), northfolk (spruce) and sunreach (sandstone), whose materials are the temple
generator's (tools/blueprints/gen_temples.py THEMES). A jar cannot add blueprints to another pack (Religion
ground-truth Q4.7), so the Market ships its own packs; economy/market/MarketHut.java names the type.

The layout is a game choice, not a historical claim: an open market hall on posts with a gable roof, a back wall,
low side walls and racks (the stalls) along the back wall, 2 / 4 / 6 racks at levels 1 / 2 / 3 (MarketHut.stalls).
Every block is vanilla Minecraft except the hut (colonynations:blockhutmarket) and MineColonies' rack
(minecolonies:blockminecoloniesrack, variant blockrackemptysingle, as tools/capitalgen/layout.py places it).

Rules every blueprint keeps (checked by check_rules): the hut at HUT = (1, 1, 1) facing north at every level; each
level's footprint contains the level below (growth towards +x and +z only); the rack count is 2 x level; the hut is
not walled in above and does not float.

The .blueprint writer (format, NBT) is gen_temples.py's, imported. Output is deterministic; --check compares the
uncompressed content and reports stale files in the markets_* packs only.

Usage: python3 -I tools/blueprints/gen_markets.py <mod dir> [--check]
"""
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import gen_temples as T  # noqa: E402  (shared block-state helpers, Model, NBT writer, icon, canonical form)

HUT_BLOCK = "colonynations:blockhutmarket"
HUT_TE = "colonynations:cn_market"
SCHEMATIC = "cn_market"
RACK = "minecolonies:blockminecoloniesrack"
HUT = T.HUT
LEVELS = (1, 2, 3)
STYLES = {"valeborn": "Valeborn", "northfolk": "Northfolk", "sunreach": "Sunreach"}


def st(name, **props):
    return T.st(name, **props)


def size(level):
    w = 7 + 4 * (level - 1)          # 7, 11, 15
    d = 7 + 2 * (level - 1)          # 7, 9, 11
    h = 5 + (w + 1) // 2             # room for the gable roof
    return w, h, d


def market(th, level):
    w, h, d = size(level)
    m = T.Model(w, h, d)
    x1, z1 = w - 1, d - 1
    m.fill(0, x1, 0, 0, 0, z1, st(th["base"]))
    m.fill(1, x1 - 1, 0, 0, 1, z1 - 1, st(th["floor"]))
    post = T.frame_state(th)
    wall = st(th["wall"])
    # Back wall, full height; low side walls; posts at the corners and every 4 blocks along the front.
    m.walls(0, x1, z1, z1, 1, 3, wall)
    for z in range(0, z1):
        for x in (0, x1):
            m.set(x, 1, z, wall)
    for x in list(range(0, x1, 4)) + [x1]:
        for y in (1, 2, 3):
            m.set(x, y, 0, post)
            m.set(x, y, z1, post)
    for z in (0, z1):
        for x in (0, x1):
            for y in (1, 2, 3):
                m.set(x, y, z, post)
    # Roof beam course and the gable roof (ridge along z).
    for x in range(0, x1 + 1):
        m.set(x, 4, 0, wall)
        m.set(x, 4, z1, wall)
    for z in range(0, z1 + 1):
        m.set(0, 4, z, wall)
        m.set(x1, 4, z, wall)
    m.gable_z(0, x1, 0, z1, 5, th["roof"], wall)
    # The stalls: racks along the back wall, facing the hall.
    for i in range(2 * level):
        m.set(3 + 2 * i, 1, z1 - 1, st(RACK, facing="north", variant="blockrackemptysingle"))
    # Light at the far end of the front and in the middle of the hall.
    m.set(x1 - 1, 1, 1, T.lantern())
    m.set(w // 2, 1, d // 2, T.lantern())
    m.set(*HUT, st(HUT_BLOCK, facing="north"))
    return m


def pack_dir(theme):
    return "markets_" + theme


def pack_name(theme):
    return "Colony Nations Markets: " + STYLES[theme]


def path_of(level):
    return f"economy/market/{SCHEMATIC}{level}.blueprint"


def blueprint(theme, level, m):
    """The temple writer's format with the Market's names (gen_temples.blueprint reads module constants)."""
    saved = (T.HUT_TE, T.SCHEMATIC, T.pack_name, T.path_of)
    T.HUT_TE, T.SCHEMATIC = HUT_TE, SCHEMATIC
    T.pack_name = lambda _theme: pack_name(theme)
    T.path_of = lambda _form, lvl: path_of(lvl)
    try:
        return T.blueprint(theme, "market", level, m)
    finally:
        T.HUT_TE, T.SCHEMATIC, T.pack_name, T.path_of = saved


def check_rules(theme, models):
    prev = None
    for level in LEVELS:
        m = models[level]
        where = f"{theme}/{SCHEMATIC}{level}"
        if m.get(*HUT)[0] != HUT_BLOCK:
            raise SystemExit(f"{where}: no hut at {HUT}")
        if sum(1 for s in m.blocks.values() if s[0] == HUT_BLOCK) != 1:
            raise SystemExit(f"{where}: not exactly one hut")
        racks = sum(1 for s in m.blocks.values() if s[0] == RACK)
        if racks != 2 * level:
            raise SystemExit(f"{where}: {racks} racks, expected {2 * level}")
        for (name, _props) in m.blocks.values():
            if not (name.startswith("minecraft:") or name in (HUT_BLOCK, RACK)):
                raise SystemExit(f"{where}: block {name} is not vanilla")
        if prev is not None and (m.w < prev.w or m.d < prev.d or m.h < prev.h):
            raise SystemExit(f"{where}: smaller than level {level - 1}")
        if m.get(HUT[0], HUT[1] + 1, HUT[2]) != T.AIR or m.get(HUT[0], HUT[1] - 1, HUT[2]) == T.AIR:
            raise SystemExit(f"{where}: the hut is walled in or floats")
        prev = m


def pack_json(theme):
    desc = ("Colony Nations Market hut (Emerald Economy, spec 06), " + STYLES[theme] + " materials: an open market hall "
            "with 2, 4 and 6 stalls (racks) at levels 1 to 3. Layout and materials are game choices. "
            "Generated by tools/blueprints/gen_markets.py.")
    lines = [
        "{",
        f'  "name": "{pack_name(theme)}",',
        '  "icon": "icon.png",',
        '  "authors": ["Colony Nations generator"],',
        f'  "desc": "{desc}",',
        '  "mods": ["structurize", "minecolonies", "colonynations"],',
        '  "version": "1",',
        '  "pack-format": "1"',
        "}",
        "",
    ]
    return "\n".join(lines).encode("utf-8")


def outputs():
    files = {}
    for theme in STYLES:
        base = pack_dir(theme)
        files[f"{base}/pack.json"] = pack_json(theme)
        files[f"{base}/icon.png"] = T.icon_png(T.ICON_COLOURS[theme])
        models = {level: market(T.THEMES[theme], level) for level in LEVELS}
        check_rules(theme, models)
        for level in LEVELS:
            files[f"{base}/{path_of(level)}"] = blueprint(theme, level, models[level])
    return files


def main(argv):
    root = pathlib.Path(argv[1] if len(argv) > 1 else ".")
    check = "--check" in argv
    target = root / "src/main/resources/blueprints/colonynations"
    files = outputs()
    bad = []
    for rel, data in files.items():
        f = target / rel
        if check:
            if not f.exists() or T.canonical(rel, f.read_bytes()) != T.canonical(rel, data):
                bad.append(rel)
        else:
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(data)
    if check:
        if target.exists():
            for pack in target.glob("markets_*"):
                for f in pack.rglob("*"):
                    if f.is_file() and f.relative_to(target).as_posix() not in files:
                        bad.append(f.relative_to(target).as_posix())
        for b in bad:
            print("OUT OF DATE", b)
        print(f"checked {len(files)} files, {len(bad)} out of date")
        return 1 if bad else 0
    blueprints = sum(1 for r in files if r.endswith(".blueprint"))
    print(f"wrote {len(files)} files ({blueprints} blueprints) to {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
