#!/usr/bin/env python3
"""Generates the AI faction leaders' skins (capitals design 15.27; Scott 2026-12-08: "I want the faction leader of an AI
faction to have a unique skin that matches their factions settlement type and government type").

Original pixel art drawn by this script, no third-party asset. One look per culture and government (5 x 13 = 65), each a
male and a female skin in MineColonies' four citizen skin tones (suffixes _a, _b, _d, _w, CitizenData.SUFFIXES at tag
v1.21.1-1.1.1420): 520 PNGs, 64 x 64, the vanilla player skin layout, because the look draws MineColonies' plain
player-shaped citizen model (ModModelTypes.CUSTOM). Only the base layer and the hat layer render (CitizenModel extends
HumanoidModel); the jacket, sleeve and trouser layers stay empty.

The culture sets the colours (a game choice: the five cultures are invented). The government sets the dress, after the
real society it is modelled on (docs/government/historical-basis.md); the source of each piece is in DRESS below and in
capitals design 15.27. Pieces without a source are marked "game choice" there.

Usage (from the mod folder):
  python3 -I tools/art/gen_leader_skins.py .          write the skins
  python3 -I tools/art/gen_leader_skins.py . --check  fail when a written skin differs or one is missing or extra
"""
import os
import struct
import sys
import zlib

OUT = "src/main/resources/assets/colonynations/textures/entity/citizen/default/leader"

CULTURES = ["jadecourt", "northfolk", "stonehold", "sunreach", "valeborn"]
GOVERNMENTS = ["clan_chiefdom", "ecclesiastical_principality", "holy_lordship", "jarldom", "merchant_republic",
               "military_order_state", "mining_free_town", "monarchy", "pharaonic_throne", "polis", "sapa_empire",
               "shogunate", "sultanate"]

# Skin and hair per MineColonies tone suffix, matched by eye to MineColonies' own citizen textures of each suffix.
TONES = {
    "_a": dict(skin=(226, 190, 152), hair=(34, 30, 30), iris=(52, 36, 26)),
    "_b": dict(skin=(170, 116, 82), hair=(46, 34, 26), iris=(48, 32, 22)),
    "_d": dict(skin=(108, 74, 56), hair=(26, 20, 18), iris=(32, 22, 16)),
    "_w": dict(skin=(232, 188, 156), hair=(122, 82, 44), iris=(60, 100, 140)),
}

# Culture colours: main cloth, second cloth, accent, shoes (game choice; the cultures are invented).
PALETTES = {
    "jadecourt": dict(main=(52, 140, 104), second=(34, 34, 40), accent=(176, 44, 44), shoes=(30, 28, 30)),
    "northfolk": dict(main=(44, 70, 132), second=(150, 42, 38), accent=(206, 170, 70), shoes=(86, 60, 40)),
    "stonehold": dict(main=(86, 88, 100), second=(150, 150, 160), accent=(184, 115, 51), shoes=(60, 50, 44)),
    "sunreach": dict(main=(232, 218, 186), second=(190, 92, 52), accent=(60, 172, 164), shoes=(140, 96, 56)),
    "valeborn": dict(main=(56, 100, 54), second=(214, 200, 160), accent=(212, 175, 55), shoes=(70, 48, 32)),
}

GOLD = (214, 174, 56)
WHITE = (236, 234, 226)
BLACK = (28, 26, 26)
RED = (178, 34, 40)

# Boxes (u, v, w, h, d) of the 64 x 64 player layout.
HEAD = (0, 0, 8, 8, 8)
HAT = (32, 0, 8, 8, 8)
BODY = (16, 16, 8, 12, 4)
RARM = (40, 16, 4, 12, 4)
LARM = (32, 48, 4, 12, 4)
RLEG = (0, 16, 4, 12, 4)
LLEG = (16, 48, 4, 12, 4)
ARMS = (RARM, LARM)
LEGS = (RLEG, LLEG)
SIDES = ("right", "front", "left", "back")


def face(box, name):
    u, v, w, h, d = box
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h),
        "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h),
        "back": (u + 2 * d + w, v + d, w, h),
    }[name]


def noise(x, y, salt):
    n = (x * 374761393 + y * 668265263 + salt * 2246822519) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n >> 16) & 0xFF) / 255.0 - 0.5


def shade(col, k):
    return tuple(max(0, min(255, int(round(c * k)))) for c in col)


class Skin:
    def __init__(self, salt):
        self.px = [[None] * 64 for _ in range(64)]
        self.salt = salt

    def put(self, x, y, col, grain=10):
        if col is None:
            self.px[y][x] = None
            return
        g = int(round(noise(x, y, self.salt) * grain))
        self.px[y][x] = tuple(max(0, min(255, c + g)) for c in col)

    def fill(self, box, name, col, rows=None, cols=None, grain=10):
        x0, y0, w, h = face(box, name)
        for yy in range(h):
            if rows is not None and yy not in rows:
                continue
            for xx in range(w):
                if cols is not None and xx not in cols:
                    continue
                self.put(x0 + xx, y0 + yy, col, grain)

    def dot(self, box, name, xx, yy, col, grain=4):
        x0, y0, w, h = face(box, name)
        if 0 <= xx < w and 0 <= yy < h:
            self.put(x0 + xx, y0 + yy, col, grain)

    def ring(self, box, rows, col, sides=SIDES, grain=10):
        for s in sides:
            self.fill(box, s, col, rows=rows, grain=grain)

    def whole(self, box, col, grain=10):
        for s in ("top", "bottom") + SIDES:
            self.fill(box, s, col, grain=grain)

    def png(self):
        raw = bytearray()
        for row in self.px:
            raw.append(0)
            for p in row:
                raw += bytes((0, 0, 0, 0)) if p is None else bytes(p + (255,))
        header = struct.pack(">IIBBBBB", 64, 64, 8, 6, 0, 0, 0)

        def chunk(kind, payload):
            return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)

        return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")


R12 = range(12)


def base(sk, tone, female, pal):
    """Skin, face and hair; a plain tunic, trousers and shoes underneath every dress."""
    skin, hair = tone["skin"], tone["hair"]
    sk.whole(HEAD, skin, grain=6)
    for arm in ARMS:
        sk.whole(arm, skin, grain=6)
    sk.whole(BODY, pal["main"])
    for leg in LEGS:
        sk.whole(leg, shade(pal["second"], 0.8))
        sk.ring(leg, range(10, 12), pal["shoes"])
        sk.fill(leg, "bottom", pal["shoes"])
    # face: brows, eyes, nose, mouth
    for xx in (1, 2, 5, 6):
        sk.dot(HEAD, "front", xx, 3, shade(hair, 0.9))
    sk.dot(HEAD, "front", 1, 4, WHITE)
    sk.dot(HEAD, "front", 2, 4, tone["iris"])
    sk.dot(HEAD, "front", 5, 4, tone["iris"])
    sk.dot(HEAD, "front", 6, 4, WHITE)
    sk.dot(HEAD, "front", 3, 5, shade(skin, 0.9))
    sk.dot(HEAD, "front", 4, 5, shade(skin, 0.9))
    lip = (172, 82, 82) if female else shade(skin, 0.75)
    sk.dot(HEAD, "front", 3, 6, lip)
    sk.dot(HEAD, "front", 4, 6, lip)
    # hair
    sk.fill(HEAD, "top", hair)
    sk.fill(HEAD, "front", hair, rows=range(0, 2))
    if female:
        sk.fill(HEAD, "front", hair, rows=range(2, 8), cols=(0, 7))
        sk.ring(HEAD, range(0, 8), hair, sides=("right", "left", "back"))
    else:
        sk.ring(HEAD, range(0, 3), hair, sides=("right", "left"))
        sk.fill(HEAD, "back", hair, rows=range(0, 6))


def long_hair(sk, tone):
    sk.fill(BODY, "back", tone["hair"], rows=range(0, 5))


def gown(sk, col, trim=None):
    """A long garment from the shoulders to the feet (body and legs)."""
    sk.ring(BODY, R12, col)
    for leg in LEGS:
        sk.ring(leg, range(0, 11), col)
        if trim:
            sk.ring(leg, range(10, 11), trim)


def tunic(sk, col, rows=range(0, 6)):
    """A tunic to the knees: body and the top of the legs."""
    sk.ring(BODY, R12, col)
    for leg in LEGS:
        sk.ring(leg, rows, col)


def sleeves(sk, col, rows=range(0, 10)):
    for arm in ARMS:
        sk.ring(arm, rows, col)
        sk.fill(arm, "top", col)


def belt(sk, col, row=8):
    sk.ring(BODY, (row,), col, grain=4)


def cloak(sk, col):
    """A cloak on the back and over both shoulders."""
    sk.fill(BODY, "back", col)
    sk.fill(BODY, "top", col)
    for arm in ARMS:
        sk.fill(arm, "top", col)
        sk.ring(arm, range(0, 3), col)
        sk.fill(arm, "back", col, rows=range(0, 10))
    sk.fill(BODY, "right", col, rows=range(0, 12))
    sk.fill(BODY, "left", col, rows=range(0, 12))


def hat_band(sk, rows, col, sides=SIDES, grain=6):
    for s in sides:
        sk.fill(HAT, s, col, rows=rows, grain=grain)


# ---------------------------------------------------------------- dress per government

def monarchy(sk, pal, female, tone):
    # Crown: "A crown is a traditional form of head adornment, or hat, worn by monarchs as a symbol of their power and
    # dignity"; "Gold and precious jewels are common in western and oriental crowns" (Wikipedia, Crown (headgear)).
    (gown if female else tunic)(sk, pal["main"])
    sleeves(sk, pal["main"])
    cloak(sk, RED)  # mantle colour: game choice
    belt(sk, GOLD)
    hat_band(sk, range(1, 3), GOLD)
    for s in SIDES:
        for xx in (0, 3, 4, 7):
            sk.dot(HAT, s, xx, 0, GOLD)
    sk.dot(HAT, "front", 3, 2, RED)
    sk.dot(HAT, "front", 4, 2, RED)


def jarldom(sk, pal, female, tone):
    # "The Viking male often wore a tunic, trousers and a cloak"; "Over his shoulders the man wore a cloak, which was
    # fastened with a brooch"; "His red and blue clothes were those of a magnate" (National Museum of Denmark).
    (gown if female else tunic)(sk, (44, 70, 132))
    sleeves(sk, (44, 70, 132))
    cloak(sk, (150, 42, 38))
    belt(sk, pal["shoes"])
    for xx, yy in ((0, 0), (1, 0), (0, 1), (1, 1)):
        sk.dot(BODY, "front", xx, yy, GOLD)  # the brooch, on the right shoulder (side: game choice)
    sk.fill(BODY, "front", pal["accent"], rows=(0,), cols=range(2, 6))  # culture trim at the neck


def shogunate(sk, pal, female, tone):
    # Naga-hitatare: "Shogun, the lords of "Gosanke" ... wore it in ceremonial occasions"; the shogun's hitatare was
    # "purplish red containing gray in color"; the formal "eboshi" headgear (The Costume Museum, Kyoto).
    plum = (122, 70, 88)
    gown(sk, plum)  # long trousers to the feet (naga-bakama) under the robe
    sleeves(sk, plum, rows=range(0, 11))
    for arm in ARMS:
        sk.fill(arm, "bottom", plum)
    sk.fill(BODY, "front", WHITE, rows=range(0, 4), cols=(3, 4))  # inner collar: game choice
    sk.fill(BODY, "front", pal["main"], rows=range(4, 6), cols=(3, 4))  # culture colour: game choice
    belt(sk, plum, row=7)
    sk.fill(HAT, "top", BLACK, grain=4)
    hat_band(sk, range(0, 2), BLACK)
    sk.fill(HAT, "back", BLACK, rows=range(0, 3), grain=4)


def pharaonic_throne(sk, pal, female, tone):
    # Nemes: "striped head cloth worn by pharaohs"; "had lappets, two large flaps which hung down behind the ears and in
    # front of both shoulders" (Wikipedia, Nemes); "dates back to the Old Kingdom" (FIT, Hill 2011). Blue and gold: the
    # colours of Tutankhamun's mask (FIT), a later king: a game choice for the Old Kingdom.
    blue = (36, 64, 150)
    if female:
        gown(sk, WHITE)  # linen gown: game choice
    else:
        sk.ring(BODY, range(0, 12), tone["skin"], grain=6)  # bare chest: game choice (UNVERIFIED)
        for leg in LEGS:
            sk.ring(leg, range(0, 5), WHITE)  # linen kilt: game choice (UNVERIFIED)
            sk.ring(leg, range(5, 10), tone["skin"], grain=6)
        sk.ring(BODY, range(8, 12), WHITE)
        belt(sk, GOLD)
    sk.ring(BODY, range(0, 2), pal["accent"])  # broad collar in the culture colour: game choice
    sk.fill(BODY, "front", GOLD, rows=(2,), cols=range(1, 7))
    sk.fill(HAT, "top", blue, grain=4)
    for s in ("right", "left", "back"):
        for yy in range(0, 8):
            sk.fill(HAT, s, blue if yy % 2 == 0 else GOLD, rows=(yy,), grain=4)
    sk.fill(HAT, "front", GOLD, rows=(0,), grain=4)
    sk.fill(HAT, "front", blue, rows=(1,), grain=4)
    for yy in range(0, 5):  # the lappets in front of the shoulders
        for xx in (0, 7):
            sk.dot(BODY, "front", xx, yy, blue if yy % 2 == 0 else GOLD)


def sapa_empire(sk, pal, female, tone):
    # Mascapaicha: "a fringe of the finest red wool, with red tassels fixed to gold tubes", "worn only by the Sapa Inca"
    # (Wikipedia, Mascapaicha). Tunic with a band of squares: game choice (UNVERIFIED).
    (gown if female else tunic)(sk, pal["main"], *(() if female else (range(0, 5),)))
    sleeves(sk, pal["main"], rows=range(0, 3))
    for xx in range(8):
        sk.dot(BODY, "front", xx, 6, pal["accent"] if xx % 2 == 0 else pal["second"])
        sk.dot(BODY, "front", xx, 7, pal["second"] if xx % 2 == 0 else pal["accent"])
    hat_band(sk, (1,), pal["accent"])  # the headband under the fringe: game choice
    for xx in range(1, 7):
        sk.dot(HAT, "front", xx, 2, RED)
        if xx % 2 == 1:
            sk.dot(HAT, "front", xx, 3, GOLD)


def polis(sk, pal, female, tone):
    # Himation: "usually worn over a chiton"; "draped over the left shoulder"; "typically made out of wool and linen,
    # usually in the color white" (Wikipedia, Himation). Helmet: "the helmet was actually the symbol of his official rank
    # as strategos (general)" (Wikipedia, Pericles).
    bronze = (176, 136, 76)
    (gown if female else tunic)(sk, pal["main"], *(() if female else (range(0, 5),)))
    sleeves(sk, pal["main"], rows=range(0, 2))
    for yy in range(12):  # the himation's diagonal fold from the left shoulder
        for xx in range(8):
            if xx >= 7 - yy // 2 or yy >= 9:
                sk.dot(BODY, "front", xx, yy, WHITE, grain=8)
    sk.fill(BODY, "back", WHITE)
    sk.fill(BODY, "left", WHITE)
    sk.fill(LARM, "top", WHITE)
    sk.ring(LARM, range(0, 4), WHITE)
    for leg in LEGS:
        sk.ring(leg, range(0, 4), WHITE)
    # helmet pushed back on the head; crest in the culture colour (game choice)
    sk.fill(HAT, "top", bronze, grain=6)
    hat_band(sk, range(0, 3), bronze, sides=("right", "left"))
    sk.fill(HAT, "back", bronze, rows=range(0, 5), grain=6)
    sk.fill(HAT, "front", bronze, rows=(0,), grain=6)
    sk.fill(HAT, "top", pal["second"], cols=(3, 4), grain=4)
    sk.fill(HAT, "back", pal["second"], rows=range(0, 2), cols=(3, 4), grain=4)


def merchant_republic(sk, pal, female, tone):
    # Corno ducale: "a stiff horn-like bonnet ... worn over a camauro"; "made of crimson velvet, with a gold circlet
    # around its brim" (Wikipedia, Corno ducale). Long robe with gold buttons: game choice.
    crimson = (150, 24, 44)
    gown(sk, pal["main"], trim=GOLD)
    sleeves(sk, pal["main"])
    for yy in range(1, 11, 2):
        sk.dot(BODY, "front", 3, yy, GOLD)
    sk.fill(HAT, "top", crimson, grain=6)
    hat_band(sk, range(0, 2), crimson)
    sk.fill(HAT, "back", crimson, rows=range(0, 4), grain=6)  # the horn at the back
    hat_band(sk, (2,), GOLD)
    sk.fill(HAT, "front", WHITE, rows=(3,), cols=range(1, 7), grain=4)  # the linen camauro under it


def clan_chiefdom(sk, pal, female, tone):
    # "Léinte were saffron-yellow"; "long linen tunics that extended to the ground"; mantles "composed of wool"
    # (Wikipedia, Irish clothing). Mantle colour: the culture's (game choice).
    saffron = (226, 172, 44)
    gown(sk, saffron)
    sleeves(sk, saffron, rows=range(0, 11))
    cloak(sk, pal["main"])
    belt(sk, pal["shoes"])
    sk.dot(BODY, "front", 1, 1, (190, 190, 196))  # mantle pin: game choice
    sk.dot(BODY, "front", 6, 1, (190, 190, 196))


def holy_lordship(sk, pal, female, tone):
    # Stela 5 (Piedras Negras): "a headdress ... topped with a panache of quetzal feathers", "a mosaic pectoral likely
    # made of jade", "bracelets and anklets also made of jade" (The Met). Hip cloth and cape: game choice (UNVERIFIED).
    quetzal = (24, 128, 84)
    jade = (92, 176, 128)
    if female:
        gown(sk, WHITE)
    else:
        sk.ring(BODY, range(0, 7), tone["skin"], grain=6)
        sk.ring(BODY, range(7, 12), WHITE)
        for leg in LEGS:
            sk.ring(leg, range(0, 3), WHITE)
            sk.ring(leg, range(3, 9), tone["skin"], grain=6)
            sk.ring(leg, (9,), jade, grain=4)
    belt(sk, pal["accent"], row=7)
    sk.fill(BODY, "back", pal["main"], rows=range(0, 10))
    for xx in range(2, 6):
        for yy in range(1, 4):
            sk.dot(BODY, "front", xx, yy, jade)
    for arm in ARMS:
        sk.ring(arm, (9,), jade, grain=4)
    sk.fill(HAT, "top", quetzal, grain=12)
    hat_band(sk, (0,), quetzal, grain=12)
    hat_band(sk, (1,), pal["accent"])
    sk.fill(HAT, "back", quetzal, rows=range(0, 7), grain=12)
    sk.dot(HAT, "front", 3, 2, jade)
    sk.dot(HAT, "front", 4, 2, jade)


def ecclesiastical_principality(sk, pal, female, tone):
    # Mitre: "a tall folding cap, consisting of two similar parts (the front and back) rising to a peak"; "Two short
    # lappets always hang down from the back"; "headdress of bishops" (Wikipedia, Mitre). Vestment colours: game choice.
    gown(sk, WHITE, trim=GOLD)
    sleeves(sk, WHITE, rows=range(0, 11))
    sk.ring(BODY, R12, pal["main"], sides=("front", "back"))
    sk.fill(BODY, "front", GOLD, cols=(3, 4))
    sk.fill(BODY, "back", GOLD, cols=(3, 4))
    sk.fill(BODY, "front", GOLD, rows=(3,), cols=range(1, 7))
    sk.fill(HAT, "top", WHITE, grain=4)
    for s in ("front", "back"):
        sk.fill(HAT, s, WHITE, rows=range(0, 3), grain=4)
        sk.fill(HAT, s, GOLD, rows=range(0, 3), cols=(3, 4), grain=4)
        sk.fill(HAT, s, GOLD, rows=(2,), grain=4)
        sk.dot(HAT, s, 0, 0, None)
        sk.dot(HAT, s, 7, 0, None)
    hat_band(sk, (2,), GOLD, sides=("right", "left"))
    sk.fill(HAT, "back", GOLD, rows=range(3, 7), cols=(2, 5), grain=4)  # the lappets


def mining_free_town(sk, pal, female, tone):
    # Game choice (UNVERIFIED): no source read for the Kutna Hora mintmaster's dress. A burgher's gown with a chain of
    # office and a hammer-and-pick badge, the miners' sign, and a felt cap.
    gown(sk, pal["second"] if pal["second"] != WHITE else pal["main"])
    sleeves(sk, pal["second"])
    silver = (196, 198, 206)
    for xx, yy in ((1, 0), (2, 1), (3, 2), (4, 2), (5, 1), (6, 0)):
        sk.dot(BODY, "front", xx, yy, silver)
    sk.dot(BODY, "front", 3, 4, silver)
    sk.dot(BODY, "front", 4, 5, silver)
    sk.dot(BODY, "front", 4, 4, silver)
    sk.dot(BODY, "front", 3, 5, silver)
    belt(sk, BLACK)
    sk.fill(HAT, "top", BLACK, grain=4)
    hat_band(sk, range(0, 2), BLACK)


def military_order_state(sk, pal, female, tone):
    # "The Knights wore white surcoats with a black cross" (Wikipedia, Teutonic Order). Mail under it: game choice.
    mail = (130, 132, 140)
    sleeves(sk, mail, rows=range(0, 11))
    for leg in LEGS:
        sk.ring(leg, range(0, 10), mail)
    gown(sk, WHITE) if female else tunic(sk, WHITE)
    for s in ("front", "back"):
        sk.fill(BODY, s, BLACK, rows=range(2, 9), cols=(3, 4), grain=4)
        sk.fill(BODY, s, BLACK, rows=(4, 5), cols=range(1, 7), grain=4)
    belt(sk, pal["shoes"], row=9)
    sk.fill(BODY, "top", WHITE)


def sultanate(sk, pal, female, tone):
    # "Suleiman I ... wearing the Ottoman imperial turban, known as kavuk" (Wikipedia, Turban); robes of honour "made
    # from gold cloth (seraser)", ""Layering" was a main feature of Ottoman dress" (Smithsonian, Style and Status). The
    # turban's white and the inner robe's colour: game choice.
    gown(sk, pal["second"])
    sleeves(sk, GOLD, rows=range(0, 10))
    sk.ring(BODY, R12, GOLD, sides=("right", "left", "back"))
    sk.fill(BODY, "front", GOLD, cols=(0, 1, 6, 7))
    for leg in LEGS:
        sk.fill(leg, "right" if leg is RLEG else "left", GOLD, rows=range(0, 11))
        sk.fill(leg, "back", GOLD, rows=range(0, 11))
    belt(sk, pal["accent"])
    sk.fill(HAT, "top", WHITE, grain=8)
    hat_band(sk, range(0, 3), WHITE, grain=8)
    sk.fill(HAT, "top", RED, rows=(3, 4), cols=(3, 4), grain=4)
    sk.dot(HAT, "front", 3, 1, pal["accent"])


DRESS = {
    "clan_chiefdom": clan_chiefdom, "ecclesiastical_principality": ecclesiastical_principality,
    "holy_lordship": holy_lordship, "jarldom": jarldom, "merchant_republic": merchant_republic,
    "military_order_state": military_order_state, "mining_free_town": mining_free_town, "monarchy": monarchy,
    "pharaonic_throne": pharaonic_throne, "polis": polis, "sapa_empire": sapa_empire, "shogunate": shogunate,
    "sultanate": sultanate,
}


def skin(culture, government, female, tone_id):
    salt = (CULTURES.index(culture) * 31 + GOVERNMENTS.index(government)) * 7 + (1 if female else 0)
    sk = Skin(salt)
    tone = TONES[tone_id]
    pal = PALETTES[culture]
    base(sk, tone, female, pal)
    DRESS[government](sk, pal, female, tone)
    if female:
        long_hair(sk, tone)
    return sk.png()


def files():
    out = {}
    for c in CULTURES:
        for g in GOVERNMENTS:
            for female in (False, True):
                for t in TONES:
                    out[f"leader_{c}_{g}_{'f' if female else 'm'}{t}.png"] = skin(c, g, female, t)
    return out


def main(argv):
    mod = argv[1] if len(argv) > 1 else "."
    check = "--check" in argv
    folder = os.path.join(mod, OUT)
    want = files()
    if check:
        have = set(os.listdir(folder)) if os.path.isdir(folder) else set()
        bad = sorted(n for n in want if n not in have or open(os.path.join(folder, n), "rb").read() != want[n])
        extra = sorted(have - set(want))
        if bad or extra:
            raise SystemExit(f"leader skins out of date: {len(bad)} differ or missing {bad[:5]}, {len(extra)} extra {extra[:5]}")
        print(f"leader skins ok: {len(want)}")
        return
    os.makedirs(folder, exist_ok=True)
    for n in os.listdir(folder):
        if n not in want:
            os.remove(os.path.join(folder, n))
    for n, data in want.items():
        with open(os.path.join(folder, n), "wb") as f:
            f.write(data)
    print(f"wrote {len(want)} leader skins to {folder}")


if __name__ == "__main__":
    main(sys.argv)
