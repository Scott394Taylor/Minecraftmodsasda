"""Capitals Phase 3 part 2, generator step 2 (docs/capitals/design.md 8.2): archetypes.

An archetype is the plan of a hut's five levels as grammar parts. It is keyed by government (D-C21) and used only
where Historical Basis section 21 ("Forms" paragraphs, docs/capitals/historical-basis.md) documents a form for that
building; every other government uses the hut's `default` archetype, and its codex note says so (no invented history).

What each form takes from its source, and what is a game choice, is in FORMS[...]["basis"] and ["note"]; sizes,
proportions in blocks, roofs where the source names none, and the order parts are added in are game choices
(design 15.6). Materials come from the style pack (palettes/), except a documented material named in "materials"
(used only when MineColonies' own blueprints attest it as a plain full block, blocks.py).
"""

from grammar import Part

GOVERNMENTS = ("monarchy", "jarldom", "shogunate", "pharaonic_throne", "sapa_empire", "polis", "merchant_republic",
               "clan_chiefdom", "holy_lordship", "ecclesiastical_principality", "mining_free_town",
               "military_order_state", "sultanate")


# Default (every hut; every government without a documented form) ---------------------------------------------------

def default(hut):
    big = hut == "palace"
    living = hut in ("palace", "envoy_hall")
    hw, hd = (13, 9) if big else (11, 7)
    sh = 5 if big else 4
    return [
        Part("hall", 1, 0, 0, hw, hd, storey_h=sh, roof="gable", door="south", living=living),
        Part("rear", 2, 0, -6, hw, 7, storey_h=sh, roof="gable", living=living),
        Part("east", 3, hw - 1, 0, 7, hd, storey_h=sh, roof="gable", living=living),
        Part("west", 4, -6, 0, 7, hd, storey_h=sh, roof="gable", living=living),
        Part("tower", 5, hw - 1, -6, 7, 7, storeys=3, storey_h=4, roof="hip"),
    ]


# Palaces (HB 21 "Forms" paragraph of each government) ---------------------------------------------------------------

def monarchy_palace(hut):
    # Great hall in the "double cube" proportion of Winchester's Great Hall (C18): 17 x 9 cells, walls 9 high.
    return [
        Part("hall", 1, 0, 0, 17, 9, storey_h=9, roof="gable", door="south", living=True),
        Part("chamber", 2, 0, -6, 9, 7, storeys=2, storey_h=4, roof="gable", living=True),
        Part("service", 3, 16, 0, 7, 9, storey_h=5, roof="gable"),
        # Keep after the White Tower (C9): a square tower of three storeys.
        Part("keep", 4, -8, -2, 9, 9, storeys=3, storey_h=5, roof="hip", living=True),
        Part("range", 5, -8, 6, 9, 7, storey_h=5, roof="gable", living=True),
    ]


def jarldom_palace(hut):
    # Longhouse after Borg (C70: 83 x 12 m, near 7:1): one hall 7 cells wide that each level lengthens by 8 cells.
    return [
        Part("longhouse", 1, 0, 0, 19, 7, roof="gable", door="south", living=True),
        Part("east1", 2, 18, 0, 9, 7, roof="gable", living=True),
        Part("west1", 3, -8, 0, 9, 7, roof="gable", living=True),
        Part("east2", 4, 26, 0, 9, 7, roof="gable", living=True),
        Part("west2", 5, -16, 0, 9, 7, roof="gable", living=True),
    ]


def shogunate_palace(hut):
    # Goten hall (Honmaru Goten, C166; its massing is not described: a hip-roofed hall is a game choice) and, at level 4,
    # a keep of five storeys with a roof at every storey (C166: "a five-story building").
    return [
        Part("goten", 1, 0, 0, 17, 11, storey_h=5, roof="hip", door="south", living=True),
        Part("rear", 2, 0, -8, 17, 9, storey_h=5, roof="hip", living=True),
        Part("east", 3, 16, -4, 9, 15, storey_h=5, roof="hip", living=True),
        Part("keep", 4, -8, -8, 9, 9, storeys=5, storey_h=4, roof="tiers"),
        Part("west", 5, -8, 0, 9, 11, storey_h=5, roof="hip", living=True),
    ]


def sapa_palace(hut):
    # Royal buildings with "multiple-jammed doors" in a compound of several buildings (C204) around a court (Coricancha,
    # C210); sizes and the order of the buildings are game choices.
    return [
        Part("hall", 1, 5, 0, 15, 7, roof="gable", door="south", jamb=True, living=True),
        Part("court", 2, 0, 6, 25, 17, kind="yard", gate="south"),
        Part("west", 3, 2, 10, 7, 9, roof="gable", door="east", jamb=True, living=True),
        Part("east", 4, 16, 10, 7, 9, roof="gable", door="west", jamb=True, living=True),
        Part("north", 5, 5, -6, 15, 7, roof="gable", living=True),
    ]


def polis_palace(hut):
    # No palace (HB 21.6): the civic seat is the Tholos, "Circular building", 18 m across, "one entrance, a cone-shaped
    # roof and an interior collonade" (C120): 17 cells across, one door. The Bouleuterion's form is UNVERIFIED, so the
    # buildings added later are neutral halls around an enclosure (game choices).
    return [
        Part("tholos", 1, 6, 3, 17, 17, kind="round", roof="cone", door="south", colonnade=True, living=True),
        Part("enclosure", 2, 0, 0, 29, 23, kind="yard", gate="south"),
        Part("hall", 3, 4, -8, 21, 9, roof="gable", door="south", living=True),
        Part("west", 4, -8, 4, 9, 17, roof="gable", door="east", living=True),
        Part("east", 5, 28, 4, 9, 17, roof="gable", door="west", living=True),
    ]


def merchant_palace(hut):
    # Doge's Palace (C96): a ground-floor arcade, a diamond pattern on the upper storey; the Great Council chamber in its
    # proportion (C95: 53 x 25 m, about 2:1) at level 5. Roofs and the other wings are game choices.
    return [
        Part("range", 1, 0, 0, 19, 11, storeys=2, storey_h=5, roof="hip", arcade="south", pattern="diamond",
             living=True),
        Part("east", 2, 18, 0, 9, 11, storeys=2, storey_h=5, roof="hip", living=True),
        Part("rear", 3, 0, -8, 19, 9, storey_h=5, roof="hip", living=True),
        Part("west", 4, -8, 0, 9, 11, storey_h=5, roof="hip", living=True),
        Part("council", 5, -2, -18, 23, 11, storey_h=7, roof="hip"),
    ]


def clan_palace(hut):
    # Tower house (C86): "a square tower with a vaulted ground floor and perhaps three upper floors" (four storeys here;
    # the vault is not modelled) and its bawn, an attached enclosure (C86). The hall and the houses are game choices.
    return [
        Part("tower", 1, 0, 0, 9, 9, storeys=4, storey_h=4, roof="gable", door="south", living=True),
        Part("bawn", 2, -6, 8, 21, 13, kind="yard", gate="south"),
        Part("hall", 3, 8, 1, 11, 7, roof="gable", living=True),
        Part("house", 4, 7, 12, 7, 7, roof="gable", door="west", living=True),
        Part("range", 5, -6, 0, 7, 9, roof="gable", living=True),
    ]


def holy_palace(hut):
    # Classic palace (S1): "a large upper frontal platform accessed by broad stairs", "small interior spaces"; roofs
    # "upon which pierced crestings emphasized its height" (C236). Flat roofs stand in for the vaults (game choice).
    return [
        Part("platform", 1, 0, 0, 23, 15, kind="platform", storey_h=3, door="south", windows=7),
        Part("b1", 1, 6, 1, 11, 7, y=2, roof="flat", crest=True, door="south", living=True),
        Part("b2", 2, 0, 1, 7, 7, y=2, roof="flat", door="south", living=True),
        Part("b3", 3, 16, 1, 7, 7, y=2, roof="flat", door="south", living=True),
        Part("b4", 4, 0, 9, 7, 5, y=2, roof="flat", door="east", living=True),
        Part("b5", 5, 16, 9, 7, 5, y=2, roof="flat", door="west", living=True),
    ]


def ecclesiastical_palace(hut):
    # Marienberg (C24): a hill castle with a tall keep, "the well house with a cistern" and the round Marienkapelle.
    # The hall, the court and the order of the parts are game choices.
    return [
        Part("hall", 1, 0, 0, 15, 9, storey_h=5, roof="gable", door="south", living=True),
        Part("court", 2, -2, 8, 19, 15, kind="yard", gate="south"),
        Part("wellhouse", 3, 1, 14, 7, 7, roof="gable", door="east", well=True),
        Part("keep", 4, 14, 0, 9, 9, storeys=4, storey_h=5, roof="hip", living=True),
        Part("chapel", 5, -10, 0, 9, 9, kind="round", roof="cone", door="south"),
    ]


def mining_palace(hut):
    # Italian Court (C35): "a two-storey, four-winged building with an elongated inner courtyard", an east wing with a
    # tower. The south side is the court wall with its gate (the grammar has no gate passage; game choice).
    return [
        Part("north", 1, 0, 0, 23, 9, storeys=2, storey_h=4, roof="gable", door="south", living=True),
        Part("court", 2, 0, 8, 23, 13, kind="yard", gate="south"),
        Part("west", 3, 0, 8, 7, 13, storeys=2, storey_h=4, roof="gable", door="east", living=True),
        Part("east", 4, 16, 8, 7, 13, storeys=2, storey_h=4, roof="gable", door="west", living=True),
        Part("tower", 5, 22, 8, 5, 5, storeys=4, storey_h=4, roof="hip"),
    ]


def military_palace(hut):
    # Marienburg (C41): a brick castle; the High Castle's quadrilateral of ranges round a court; the Grand Master's
    # Palace "modelled on a residential keep" (C40); the Dansker tower (C41; its bridge is not modelled).
    return [
        Part("north", 1, 0, 0, 23, 9, storeys=2, storey_h=4, roof="gable", door="south", living=True),
        Part("court", 2, 0, 8, 23, 15, kind="yard", gate="south"),
        Part("west", 3, 0, 8, 7, 15, roof="gable", door="east", living=True),
        Part("east", 3, 16, 8, 7, 15, roof="gable", door="west", living=True),
        Part("masters", 4, 22, 0, 9, 9, storeys=3, storey_h=5, roof="hip", living=True),
        Part("dansker", 5, -4, 2, 5, 5, storeys=4, storey_h=4, roof="hip"),
    ]


def sultanate_palace(hut):
    # Topkapi (C149, S7): the council chamber "under the dome" in the Second Court; buildings round two courts; the
    # First Court entered through the Imperial Gate. The ranges are game choices.
    return [
        Part("divan", 1, 0, 0, 11, 11, storey_h=5, roof="dome", door="south", living=True),
        Part("second", 2, -6, 10, 23, 17, kind="yard", gate="south"),
        Part("west", 3, -6, 10, 7, 17, roof="gable", door="east", living=True),
        Part("east", 4, 10, 10, 7, 17, roof="gable", door="west", living=True),
        Part("first", 5, -6, 26, 23, 15, kind="yard", gate="south"),
    ]


# Other huts with a documented form ---------------------------------------------------------------------------------

def sultanate_envoy(hut):
    # Envoys were received at the Divan (HB 21.13), whose chamber is "under the dome" (S7).
    return [
        Part("chamber", 1, 0, 0, 11, 11, storey_h=5, roof="dome", door="south", living=True),
        Part("rear", 2, 0, -6, 11, 7, roof="gable", living=True),
        Part("east", 3, 10, 0, 7, 11, roof="gable", living=True),
        Part("west", 4, -6, 0, 7, 11, roof="gable", living=True),
        Part("lodging", 5, 10, -6, 7, 7, storeys=2, storey_h=4, roof="hip", living=True),
    ]


def sapa_exchange(hut):
    # Qollqa (C197): walls of stones set in mud mortar, roofs of wood and straw, round and rectangular plans.
    return [
        Part("store", 1, 0, 0, 11, 7, roof="gable", door="south"),
        Part("yard", 2, -2, 6, 15, 13, kind="yard", gate="south"),
        Part("qollqa1", 3, 0, 9, 5, 5, kind="round", roof="cone", door="east", items=False),
        Part("qollqa2", 4, 8, 9, 5, 5, kind="round", roof="cone", door="west", items=False),
        Part("store2", 5, 0, -6, 11, 7, roof="gable"),
    ]


def pharaonic_exchange(hut):
    # Giza (C146): buildings of "timbers and mudbricks"; "ten massive Old Kingdom grain silos at the Royal Administrative
    # Building" (four round silos here; their domed tops are a game choice).
    return [
        Part("admin", 1, 0, 0, 13, 9, roof="flat", door="south"),
        Part("yard", 2, -2, 8, 17, 13, kind="yard", gate="south"),
        Part("silo1", 3, 0, 11, 5, 5, kind="round", roof="dome", door="east", items=False),
        Part("silo2", 3, 8, 11, 5, 5, kind="round", roof="dome", door="west", items=False),
        Part("silo3", 4, -8, 0, 5, 5, kind="round", roof="dome", door="south", items=False),
        Part("silo4", 5, 14, 0, 5, 5, kind="round", roof="dome", door="south", items=False),
    ]


def merchant_exchange(hut):
    # Fondaco dei Tedeschi before 1505 (C102): many rooms on two floors (56 in the source); ranges of two storeys round
    # a court here, the rooms undivided (game choice).
    return [
        Part("range", 1, 0, 0, 15, 9, storeys=2, storey_h=4, roof="hip", door="south"),
        Part("court", 2, 0, 8, 15, 15, kind="yard", gate="south"),
        Part("west", 3, 0, 8, 7, 15, storeys=2, storey_h=4, roof="hip", door="east"),
        Part("east", 4, 8, 8, 7, 15, storeys=2, storey_h=4, roof="hip", door="west"),
        Part("rear", 5, 0, -6, 15, 7, storeys=2, storey_h=4, roof="hip"),
    ]


def sultanate_exchange(hut):
    # Bedesten (C154): "a brick dome sitting on 8 pedestals". Shop rows round a court are a game choice.
    return [
        Part("bedesten", 1, 0, 0, 13, 13, storey_h=5, roof="dome", door="south", colonnade=True),
        Part("court", 2, -4, 12, 21, 11, kind="yard", gate="south"),
        Part("row_w", 3, -4, 12, 7, 11, roof="gable", door="east"),
        Part("row_e", 4, 10, 12, 7, 11, roof="gable", door="west"),
        Part("bay", 5, 12, 0, 9, 13, storey_h=5, roof="dome"),
    ]


def holy_exchange(hut):
    # Markets (C230): open plazas lined with "single-room arcade-like buildings".
    return [
        Part("hall1", 1, 0, 0, 11, 9, roof="flat", arcade="south"),
        Part("plaza", 2, -2, 8, 19, 13, kind="yard", wall_h=0),
        Part("hall2", 3, -10, 9, 9, 11, roof="flat", arcade="east"),
        Part("hall3", 4, 16, 9, 9, 11, roof="flat", arcade="west"),
        Part("hall4", 5, 12, 0, 9, 9, roof="flat", arcade="south"),
    ]


def clan_feast(hut):
    # Feast (C91): "a temporary town of wattled huts" beside the castle, one street per profession: a hall, a street
    # and small huts along it (sizes are game choices).
    return [
        Part("hall", 1, 0, 0, 13, 7, roof="gable", door="south"),
        Part("street", 2, -2, 6, 17, 9, kind="yard", wall_h=0),
        Part("hut1", 3, -2, 10, 5, 5, roof="gable", door="north"),
        Part("hut2", 3, 4, 10, 5, 5, roof="gable", door="north"),
        Part("hut3", 4, 10, 10, 5, 5, roof="gable", door="north"),
        Part("hut4", 5, 16, 10, 5, 5, roof="gable", door="north"),
    ]


def shogunate_feast(hut):
    # Hama Goten (C195): a villa where "a large pond was constructed"; the pavilions are game choices.
    return [
        Part("villa", 1, 0, 0, 13, 9, storey_h=4, roof="hip", door="south"),
        Part("garden", 2, -4, 8, 21, 17, kind="yard", gate="south"),
        Part("pond", 3, 0, 12, 9, 7, kind="pond"),
        Part("pavilion", 4, 10, 12, 7, 7, roof="hip", door="west"),
        Part("pond2", 5, 1, 19, 13, 5, kind="pond"),
    ]


# Core buildings (design 7.3): neutral plans --------------------------------------------------------------------------
#
# Phase 6 part 1 (design 15.17, D-C70): every core building has one `default` form, a neutral plan that follows from
# what the building is for (a market has an open square, a storehouse has stores round a court). None of them is a
# claim about any government's architecture; the forms Historical Basis 21 documents come in part 2. Sizes, roofs and
# the order of the parts are game choices.

def core_market(hut):
    return [
        Part("hall", 1, 0, 0, 11, 9, roof="gable", arcade="south"),
        Part("square", 2, -2, 8, 19, 13, kind="yard", wall_h=0),
        Part("west", 3, -10, 9, 9, 11, roof="gable", arcade="east"),
        Part("east", 4, 16, 9, 9, 11, roof="gable", arcade="west"),
        Part("hall2", 5, 12, 0, 9, 9, roof="gable", arcade="south"),
    ]


def core_strongroom(hut):
    # Treasury and Mint: a hall, a strongroom behind it, two workshops and a tower.
    return [
        Part("hall", 1, 0, 0, 11, 7, roof="gable", door="south"),
        Part("strongroom", 2, 0, -6, 11, 7, roof="gable"),
        Part("east", 3, 10, 0, 7, 7, roof="gable"),
        Part("west", 4, -6, 0, 7, 7, roof="gable"),
        Part("tower", 5, 10, -6, 7, 7, storeys=3, storey_h=4, roof="hip"),
    ]


def core_harbor(hut):
    # Merchant Harbor: an office, a walled quay with two basins and a warehouse. The basins hold their own water, so
    # the building does not need a shore.
    return [
        Part("office", 1, 0, 0, 13, 9, roof="gable", door="south"),
        Part("quay", 2, -4, 8, 21, 17, kind="yard", gate="south"),
        Part("basin", 3, 0, 12, 9, 7, kind="pond"),
        Part("warehouse", 4, 10, 12, 7, 7, roof="gable", door="west"),
        Part("basin2", 5, 1, 19, 13, 5, kind="pond"),
    ]


def core_storehouse(hut):
    # Royal Storehouse: stores round a court.
    return [
        Part("store", 1, 0, 0, 15, 9, roof="gable", door="south"),
        Part("court", 2, 0, 8, 15, 15, kind="yard", gate="south"),
        Part("west", 3, 0, 8, 7, 15, roof="gable", door="east"),
        Part("east", 4, 8, 8, 7, 15, roof="gable", door="west"),
        Part("rear", 5, 0, -6, 15, 7, roof="gable"),
    ]


def core_relay(hut):
    # Caravan and Relay Hub: a station house, a walled yard with a well house, a lodging and a stable.
    return [
        Part("station", 1, 0, 0, 15, 9, roof="gable", door="south"),
        Part("yard", 2, -2, 8, 19, 15, kind="yard", gate="south"),
        Part("wellhouse", 3, 1, 14, 7, 7, roof="gable", door="east", well=True),
        Part("lodging", 4, 14, 0, 9, 9, storeys=2, storey_h=4, roof="hip"),
        Part("stable", 5, -8, 0, 9, 9, roof="gable"),
    ]


def core_arsenal(hut):
    # Arsenal and Shipyard: an armoury, sheds on three sides and a walled yard in front.
    return [
        Part("armoury", 1, 0, 0, 15, 7, roof="gable", door="south"),
        Part("shed", 2, 0, -6, 15, 7, roof="gable"),
        Part("east", 3, 14, 0, 7, 7, roof="gable"),
        Part("west", 4, -6, 0, 7, 7, roof="gable"),
        Part("yard", 5, -6, 6, 27, 11, kind="yard", gate="south"),
    ]


def core_mine(hut):
    # Great Mine and Smelting Works: a two-storey head house, a works yard, a smelting hall and two sheds.
    return [
        Part("headhouse", 1, 0, 0, 9, 9, storeys=2, storey_h=4, roof="gable", door="south"),
        Part("yard", 2, -6, 8, 21, 13, kind="yard", gate="south"),
        Part("smelter", 3, 8, 1, 11, 7, roof="gable"),
        Part("shed", 4, 7, 12, 7, 7, roof="gable", door="west"),
        Part("store", 5, -6, 0, 7, 9, roof="gable"),
    ]


def core_farm(hut):
    # Agricultural Works: a barn, a yard and four round granaries.
    return [
        Part("barn", 1, 0, 0, 13, 9, roof="gable", door="south"),
        Part("yard", 2, -2, 8, 17, 13, kind="yard", gate="south"),
        Part("granary1", 3, 0, 11, 5, 5, kind="round", roof="cone", door="east", items=False),
        Part("granary2", 3, 8, 11, 5, 5, kind="round", roof="cone", door="west", items=False),
        Part("granary3", 4, -8, 0, 5, 5, kind="round", roof="cone", door="south", items=False),
        Part("granary4", 5, 14, 0, 5, 5, kind="round", roof="cone", door="south", items=False),
    ]


def core_crafts(hut):
    # Master Craft Quarter: a hall and a street of four workshops.
    return [
        Part("hall", 1, 0, 0, 13, 7, roof="gable", door="south"),
        Part("street", 2, -2, 6, 17, 9, kind="yard", wall_h=0),
        Part("shop1", 3, -2, 10, 5, 5, roof="gable", door="north"),
        Part("shop2", 3, 4, 10, 5, 5, roof="gable", door="north"),
        Part("shop3", 4, 10, 10, 5, 5, roof="gable", door="north"),
        Part("shop4", 5, 16, 10, 5, 5, roof="gable", door="north"),
    ]


def core_garrison(hut):
    # Garrison Fortress: a barracks, a walled drill yard with two ranges, a keep and a corner tower.
    return [
        Part("barracks", 1, 0, 0, 17, 7, storeys=2, storey_h=4, roof="gable", door="south"),
        Part("yard", 2, 0, 6, 17, 13, kind="yard", gate="south"),
        Part("west", 3, 0, 6, 7, 13, roof="gable", door="east"),
        Part("east", 3, 10, 6, 7, 13, roof="gable", door="west"),
        Part("keep", 4, 16, 0, 7, 7, storeys=3, storey_h=4, roof="hip"),
        Part("tower", 5, -4, 1, 5, 5, storeys=4, storey_h=4, roof="hip"),
    ]


def core_temple(hut):
    # Great Temple: a tall hall with an inner colonnade, a sanctuary behind it, a forecourt and two side halls.
    return [
        Part("hall", 1, 0, 0, 11, 13, storey_h=6, roof="gable", door="south", colonnade=True),
        Part("sanctuary", 2, 0, -6, 11, 7, storey_h=6, roof="gable"),
        Part("forecourt", 3, -4, 12, 19, 11, kind="yard", gate="south"),
        Part("east", 4, 10, 0, 7, 13, roof="gable"),
        Part("west", 5, -6, 0, 7, 13, roof="gable"),
    ]


def core_school(hut):
    # Monastery and School: a hall, a cloister with two ranges and a two-storey library.
    return [
        Part("hall", 1, 0, 0, 17, 7, storey_h=5, roof="gable", door="south"),
        Part("cloister", 2, 0, 6, 17, 13, kind="yard", gate="south"),
        Part("west", 3, 0, 6, 7, 13, roof="gable", door="east"),
        Part("east", 4, 10, 6, 7, 13, roof="gable", door="west"),
        Part("library", 5, 16, 0, 7, 7, storeys=2, storey_h=4, roof="hip"),
    ]


def core_ritual(hut):
    # Ritual Site: a raised platform with broad stairs and three small houses on it, an open ground in front and two
    # keepers' houses beside it.
    return [
        Part("platform", 1, 0, 0, 19, 11, kind="platform", storey_h=3, door="south", windows=5),
        Part("shrine", 1, 6, 1, 7, 7, y=2, roof="gable", door="south"),
        Part("ground", 2, 0, 10, 19, 9, kind="yard", wall_h=0),
        Part("west", 3, 0, 1, 7, 7, y=2, roof="gable", door="south"),
        Part("east", 4, 12, 1, 7, 7, y=2, roof="gable", door="south"),
        Part("house", 5, -8, 10, 9, 9, roof="gable", door="east"),
    ]


def core_monument(hut):
    # Monument Complex: a broad raised platform with stairs, a tall hall on it and four smaller buildings.
    return [
        Part("platform", 1, 0, 0, 23, 15, kind="platform", storey_h=3, door="south", windows=7),
        Part("hall", 1, 6, 1, 11, 7, y=2, storeys=2, storey_h=4, roof="hip", door="south"),
        Part("b2", 2, 0, 1, 7, 7, y=2, roof="hip", door="south"),
        Part("b3", 3, 16, 1, 7, 7, y=2, roof="hip", door="south"),
        Part("b4", 4, 0, 9, 7, 5, y=2, roof="hip", door="east"),
        Part("b5", 5, 16, 9, 7, 5, y=2, roof="hip", door="west"),
    ]


def core_observatory(hut):
    # Observatory and Academy: a hall, a round domed tower beside it, a study, a wing and a three-storey tower.
    return [
        Part("hall", 1, 0, 0, 11, 7, roof="gable", door="south"),
        Part("dome", 2, -10, -1, 9, 9, kind="round", storey_h=6, roof="dome", door="south", items=False),
        Part("study", 3, 0, -6, 11, 7, roof="gable"),
        Part("east", 4, 10, 0, 7, 7, roof="gable"),
        Part("tower", 5, 10, -6, 7, 7, storeys=3, storey_h=4, roof="hip"),
    ]


# Core buildings: documented forms (Phase 6 part 2, design 15.19) ----------------------------------------------------
#
# Only where Historical Basis 21 describes a core building's physical form for a government that unlocks it (D-C73);
# the quote and its source id are in each function's comment, sizes and everything else are game choices.

def jarldom_arsenal(hut):
    # "Boathouses up to 26 m long" (C69): long, narrow halls; the longest here is 25 cells.
    return [
        Part("boathouse", 1, 0, 0, 17, 7, roof="gable", door="south"),
        Part("yard", 2, -2, 6, 21, 9, kind="yard", wall_h=0),
        Part("boathouse2", 3, -4, 14, 25, 7, roof="gable", door="north"),
        Part("boathouse3", 4, -4, -6, 25, 7, roof="gable"),
        Part("store", 5, 16, 0, 7, 7, roof="gable"),
    ]


def shogunate_observatory(hut):
    # Asakusa observatory: an armillary sphere on a raised platform (C186, caption of a print). The platform with a small house on it; the
    # sphere is not modelled; the hall, study and wing are game choices.
    return [
        Part("hall", 1, 0, 0, 11, 7, roof="hip", door="south"),
        Part("platform", 2, -10, -2, 9, 9, kind="platform", storey_h=4, door="south", windows=3),
        Part("house", 2, -8, -1, 5, 5, y=3, roof="hip", door="south", items=False),
        Part("study", 3, 0, -6, 11, 7, roof="hip"),
        Part("east", 4, 10, 0, 7, 7, roof="hip"),
        Part("wing", 5, 10, -6, 7, 7, roof="hip"),
    ]


def pharaonic_storehouse(hut):
    # "ten massive Old Kingdom grain silos at the Royal Administrative Building" and buildings of "timbers and mudbricks"
    # (C146): an administrative building with round silos (six here) in a yard.
    return [
        Part("admin", 1, 0, 0, 13, 9, roof="flat", door="south"),
        Part("yard", 2, -2, 8, 17, 13, kind="yard", gate="south"),
        Part("silo1", 3, 0, 11, 5, 5, kind="round", roof="dome", door="east", items=False),
        Part("silo2", 3, 8, 11, 5, 5, kind="round", roof="dome", door="west", items=False),
        Part("store", 4, 12, 0, 9, 9, roof="flat"),
        Part("silo3", 5, -6, 0, 5, 5, kind="round", roof="dome", door="south", items=False),
        Part("silo4", 5, -6, 4, 5, 5, kind="round", roof="dome", door="south", items=False),
    ]


def pharaonic_crafts(hut):
    # Giza workers' town: "The town's streets and alleyways were lined with craft workshops" (C146), of "timbers and
    # mudbricks" (C146): a hall and a street with workshops on both sides.
    return [
        Part("hall", 1, 0, 0, 13, 7, roof="flat", door="south"),
        Part("street", 2, -2, 6, 17, 5, kind="yard", wall_h=0),
        Part("shop1", 3, -2, 10, 5, 5, roof="flat", door="north"),
        Part("shop2", 3, 4, 10, 5, 5, roof="flat", door="north"),
        Part("shop3", 4, 10, 10, 5, 5, roof="flat", door="north"),
        Part("shop4", 5, 12, 0, 5, 7, roof="flat", door="south"),
        Part("shop5", 5, -6, 0, 5, 7, roof="flat", door="south"),
    ]


def sapa_storehouse(hut):
    # Qollqa: "generally one-room structures ... erected in rows on hillsides" (C200), with stone walls, straw roofs and
    # "round and rectangular plans" (C197). Rows of small one-room stores on flat ground (the slope is not modelled).
    return [
        Part("store", 1, 0, 0, 11, 7, roof="gable", door="south"),
        Part("row1", 2, -2, 8, 15, 11, kind="yard", wall_h=0),
        Part("q1", 2, -2, 9, 5, 5, kind="round", roof="cone", door="south", items=False),
        Part("q2", 3, 4, 9, 5, 5, kind="round", roof="cone", door="south", items=False),
        Part("q3", 3, 10, 9, 5, 5, kind="round", roof="cone", door="south", items=False),
        Part("r1", 4, -8, 0, 7, 7, roof="gable", door="south"),
        Part("r2", 5, 10, 0, 7, 7, roof="gable", door="south"),
    ]


def sapa_relay(hut):
    # Tambo: "a rectangular enclosure with a door" (basis-outposts O5): a walled enclosure with its gate and buildings
    # inside it (sizes and the buildings are game choices).
    return [
        Part("house", 1, 0, 0, 15, 7, roof="gable", door="south", jamb=True),
        Part("enclosure", 2, -2, -1, 19, 19, kind="yard", gate="south"),
        Part("west", 3, 0, 8, 5, 9, roof="gable", door="east"),
        Part("east", 4, 10, 8, 5, 9, roof="gable", door="west"),
        Part("lodging", 5, 18, -1, 9, 9, roof="gable"),
    ]


def sapa_temple(hut):
    # Coricancha: "finely worked stone buildings around a courtyard" (C210).
    return [
        Part("hall", 1, 0, 0, 15, 7, roof="gable", door="south", jamb=True),
        Part("court", 2, 0, 6, 15, 15, kind="yard", gate="south"),
        Part("west", 3, 0, 6, 5, 15, roof="gable", door="east", jamb=True),
        Part("east", 4, 10, 6, 5, 15, roof="gable", door="west", jamb=True),
        Part("rear", 5, 0, -6, 15, 7, roof="gable", jamb=True),
    ]


def polis_arsenal(hut):
    # Shipsheds: "the sheds themselves were 7-8 metres tall and 50 metres long" (C121): long, tall sheds side by side;
    # the longest here is 31 cells (the plot), walls 7 high. The skeuotheke (C123) is not modelled.
    return [
        Part("shed1", 1, 0, 0, 7, 17, storey_h=7, roof="gable", door="south"),
        Part("shed2", 2, 6, 0, 7, 17, storey_h=7, roof="gable"),
        Part("shed3", 3, 12, -6, 7, 23, storey_h=7, roof="gable"),
        Part("shed4", 4, 18, -6, 7, 23, storey_h=7, roof="gable"),
        Part("shed5", 5, -6, -8, 7, 31, storey_h=7, roof="gable"),
    ]


def polis_temple(hut):
    # Parthenon: rectangular, "8 columns on the east and west and 17 on the north and south" (C126): a hall in that
    # 8:17 proportion (13 x 27 cells) with columns along its inside; the outer colonnade and the marble are not modelled.
    return [
        Part("cella", 1, 0, 0, 13, 17, storey_h=7, roof="gable", door="south", colonnade=True),
        Part("treasury", 2, 12, 0, 7, 9, roof="gable"),
        Part("rear", 3, 0, -10, 13, 11, storey_h=7, roof="gable", colonnade=True),
        Part("precinct", 4, -6, 16, 25, 11, kind="yard", gate="south"),
        Part("store", 5, -6, 0, 7, 9, roof="gable"),
    ]


def merchant_arsenal(hut):
    # Arsenale: "a row of 18 covered water slipways in two rows" (C98, translated): two rows of sheds along a walled
    # basin (the water under the roofs is not modelled; the basin holds its own water).
    return [
        Part("office", 1, 0, 0, 13, 9, roof="hip", door="south"),
        Part("basin", 2, -4, 8, 21, 13, kind="yard", gate="south"),
        Part("water", 2, 1, 12, 11, 5, kind="pond"),
        Part("slips_w", 3, -4, 8, 5, 13, roof="gable", door="east"),
        Part("slips_e", 4, 12, 8, 5, 13, roof="gable", door="west"),
        Part("slips_n", 5, 12, 0, 9, 9, roof="gable"),
    ]


def merchant_temple(hut):
    # San Marco: "The plan is a Greek cross" (C110): a square crossing with four equal arms (the domes are not in the
    # quote and are not modelled).
    return [
        Part("crossing", 1, 0, 0, 9, 9, storey_h=7, roof="hip", door="south"),
        Part("north", 2, 0, -6, 9, 7, storey_h=6, roof="gable"),
        Part("east", 3, 8, 0, 7, 9, storey_h=6, roof="gable"),
        Part("west", 4, -6, 0, 7, 9, storey_h=6, roof="gable"),
        Part("south", 5, 0, 8, 9, 7, storey_h=6, roof="gable", door="south"),
    ]


def holy_ritual(hut):
    # Ball court: "a narrow central playing aisle with an endzone at both extremes" (C237): two long platforms with the
    # aisle between them, the endzones as open ground; the keeper's house is a game choice.
    return [
        Part("house", 1, 0, 0, 11, 7, roof="flat", door="south", crest=True),
        Part("aisle", 2, 1, 8, 9, 15, kind="yard", wall_h=0),
        Part("bank_w", 3, -4, 10, 5, 11, kind="platform", storey_h=3, door="east", items=False),
        Part("bank_e", 3, 10, 10, 5, 11, kind="platform", storey_h=3, door="west", items=False),
        Part("endzone", 4, -4, 22, 19, 5, kind="yard", wall_h=0),
        Part("west", 5, -8, 0, 7, 7, roof="flat", door="south"),
    ]


def holy_observatory(hut):
    # E-Group: "a pyramid on the west side facing a flat range structure to the east that served as an artificial
    # horizon" (C239): a long flat-roofed range on the east, a plaza, and on the west a raised platform with a small
    # building (the pyramid's steps are not modelled).
    return [
        Part("range", 1, 0, 0, 7, 17, roof="flat", door="west"),
        Part("plaza", 2, -12, 0, 13, 17, kind="yard", wall_h=0),
        Part("pyramid", 3, -22, 3, 11, 11, kind="platform", storey_h=5, door="east", windows=3),
        Part("shrine", 3, -19, 6, 5, 5, y=4, roof="flat", door="east", items=False, crest=True),
        Part("north", 4, 6, 0, 7, 7, roof="flat"),
        Part("south", 5, 6, 10, 7, 7, roof="flat"),
    ]


def mining_mint(hut):
    # Italian Court, the royal mint (C35): "a two-storey, four-winged building with an elongated inner courtyard", an
    # east wing "with ... a tower". The south side is the court wall with its gate (game choice).
    return [
        Part("north", 1, 0, 0, 17, 7, storeys=2, storey_h=4, roof="gable", door="south"),
        Part("court", 2, 0, 6, 17, 13, kind="yard", gate="south"),
        Part("west", 3, 0, 6, 5, 13, storeys=2, storey_h=4, roof="gable", door="east"),
        Part("east", 4, 12, 6, 5, 13, storeys=2, storey_h=4, roof="gable", door="west"),
        Part("tower", 5, 16, 6, 5, 5, storeys=4, storey_h=4, roof="hip"),
    ]


def mining_market(hut):
    # Merchants' houses: "two-storeyed in their original form" with arcades (C34), round a square.
    return [
        Part("house1", 1, 0, 0, 11, 9, storeys=2, storey_h=4, roof="gable", arcade="south"),
        Part("square", 2, -2, 8, 19, 13, kind="yard", wall_h=0),
        Part("house2", 3, -10, 9, 9, 11, storeys=2, storey_h=4, roof="gable", arcade="east"),
        Part("house3", 4, 16, 9, 9, 11, storeys=2, storey_h=4, roof="gable", arcade="west"),
        Part("house4", 5, 10, 0, 9, 9, storeys=2, storey_h=4, roof="gable", arcade="south"),
    ]


def mining_monument(hut):
    # St Barbara: "a three-aisled basilica plan" (C34): a tall nave with a lower aisle on each side; the radial chapels and
    # flying buttresses are not modelled.
    return [
        Part("nave", 1, 0, 0, 9, 19, storey_h=9, roof="gable", door="south"),
        Part("aisle_w", 2, -6, 0, 7, 19, storey_h=5, roof="gable"),
        Part("aisle_e", 3, 8, 0, 7, 19, storey_h=5, roof="gable"),
        Part("choir", 4, 0, -8, 9, 9, storey_h=9, roof="hip"),
        Part("forecourt", 5, -6, 18, 21, 9, kind="yard", gate="south"),
    ]


def military_garrison(hut):
    # Marienburg (C41): "a fully evolved, quadrilateral Teutonic stronghold" of brick, with "the Dansker – a latrine
    # tower". Ranges round a court and the tower; sizes are game choices.
    return [
        Part("north", 1, 0, 0, 17, 7, storeys=2, storey_h=4, roof="gable", door="south"),
        Part("court", 2, 0, 6, 17, 13, kind="yard", gate="south"),
        Part("west", 3, 0, 6, 5, 13, roof="gable", door="east"),
        Part("east", 3, 12, 6, 5, 13, roof="gable", door="west"),
        Part("keep", 4, 16, 0, 7, 7, storeys=3, storey_h=4, roof="hip"),
        Part("dansker", 5, -4, 2, 5, 5, storeys=4, storey_h=4, roof="hip"),
    ]


def sultanate_temple(hut):
    # Suleymaniye: "a grand prayer hall in the form of a domed cube and a large open court that precedes the prayer hall"
    # (C158).
    return [
        Part("prayer", 1, 0, 0, 13, 13, storey_h=6, roof="dome", door="south"),
        Part("court", 2, -4, 12, 21, 13, kind="yard", gate="south"),
        Part("west", 3, -6, 0, 7, 13, roof="dome"),
        Part("east", 4, 12, 0, 7, 13, roof="dome"),
        Part("rear", 5, 0, -6, 13, 7, roof="gable"),
    ]


def sultanate_garrison(hut):
    # Janissary barracks: rooms "two, three or four storeys" around "a courtyard", "built of wood on a stone foundation"
    # (C157, translated).
    return [
        Part("north", 1, 0, 0, 17, 7, storeys=2, storey_h=4, roof="hip", door="south"),
        Part("court", 2, 0, 6, 17, 13, kind="yard", gate="south"),
        Part("west", 3, 0, 6, 5, 13, storeys=2, storey_h=4, roof="hip", door="east"),
        Part("east", 4, 12, 6, 5, 13, storeys=3, storey_h=4, roof="hip", door="west"),
        Part("tower", 5, 16, 0, 7, 7, storeys=4, storey_h=4, roof="hip"),
    ]


CORE_DEFAULTS = {
    "grand_market": (core_market, "A market hall with a covered walk on an open square, with halls added round it."),
    "treasury_mint": (core_strongroom, "A hall with a strongroom behind it, two workshops and a tower."),
    "merchant_harbor": (core_harbor, "An office and a walled quay with two basins and a warehouse; the basins hold "
                                     "their own water, so it needs no shore."),
    "royal_storehouse": (core_storehouse, "Stores round a court."),
    "relay_hub": (core_relay, "A station house and a walled yard with a well house, a lodging and a stable."),
    "arsenal": (core_arsenal, "An armoury with sheds on three sides and a walled yard."),
    "great_mine": (core_mine, "A two-storey head house, a works yard, a smelting hall and two sheds; the shaft "
                              "itself is not modelled."),
    "agricultural_works": (core_farm, "A barn, a yard and four round granaries."),
    "craft_quarter": (core_crafts, "A hall and a street of four workshops."),
    "garrison": (core_garrison, "A two-storey barracks, a walled drill yard with two ranges, a keep and a tower."),
    "great_temple": (core_temple, "A tall hall with an inner colonnade, a sanctuary, a forecourt and two side "
                                  "halls."),
    "monastery_school": (core_school, "A hall, a cloister with two ranges and a two-storey library."),
    "ritual_site": (core_ritual, "A raised platform with broad stairs and three small houses, an open ground in "
                                 "front and a keeper's house."),
    "monument": (core_monument, "A broad raised platform with stairs, a tall hall on it and four smaller "
                                "buildings."),
    "observatory": (core_observatory, "A hall, a round domed tower, a study, a wing and a three-storey tower."),
}


def _form(build, basis, note, materials=None):
    out = {"build": build, "basis": basis, "note": note}
    if materials:
        out["materials"] = materials
    return out


FORMS = {
    ("default", "palace"): _form(default, None, "No form documented for this government's seat; a neutral hall that "
                                                "grows by rooms and wings, with a tower at level 5 (game choices)."),
    ("monarchy", "palace"): _form(monarchy_palace, ["C18", "C9"],
                                  "Great hall in Winchester's double-cube proportion (C18); a square keep of three "
                                  "storeys after the White Tower (C9). Chamber, service wing and range: game choices."),
    ("jarldom", "palace"): _form(jarldom_palace, ["C70"],
                                 "Chieftain's longhouse after Borg (C70), lengthened at each level toward its 7:1 "
                                 "proportion; the outer turf wall (C69) is not modelled."),
    ("shogunate", "palace"): _form(shogunate_palace, ["C166"],
                                   "Goten hall (C166; massing not described, hip roofs a game choice) with a keep of "
                                   "five storeys (C166) at level 4."),
    ("sapa_empire", "palace"): _form(sapa_palace, ["C204", "C210"],
                                     "Compound of buildings with framed (multiple-jamb) doors (C204) round a court "
                                     "(C210). Sizes and order: game choices."),
    ("polis", "palace"): _form(polis_palace, ["C120", "C115"],
                               "The Tholos (C120): round, 17 cells across, one door, cone roof, inner colonnade. The "
                               "Bouleuterion's form is UNVERIFIED, so the later halls are neutral (game choices)."),
    ("merchant_republic", "palace"): _form(merchant_palace, ["C96", "C95"],
                                           "Doge's Palace: ground-floor arcade and diamond-patterned upper storey "
                                           "(C96); a council chamber in the Great Council hall's 2:1 proportion (C95). "
                                           "Other wings: game choices."),
    ("clan_chiefdom", "palace"): _form(clan_palace, ["C86"],
                                       "Tower house of four storeys (C86, 'perhaps three upper floors') with its bawn "
                                       "(C86). Hall, house and range: game choices."),
    ("holy_lordship", "palace"): _form(holy_palace, ["S1", "C236"],
                                       "Raised platform with broad stairs and small rooms (S1); pierced roof crest "
                                       "(C236). Flat roofs stand in for vaults (game choice)."),
    ("ecclesiastical_principality", "palace"): _form(ecclesiastical_palace, ["C24"],
                                                     "Marienberg (C24): well house, tall keep and a round chapel; hall "
                                                     "and court are game choices."),
    ("mining_free_town", "palace"): _form(mining_palace, ["C35"],
                                          "Italian Court (C35): two-storey wings round an elongated court, a tower by "
                                          "the east wing; the south side is a wall with a gate (game choice)."),
    ("military_order_state", "palace"): _form(military_palace, ["C41", "C40"],
                                              "Brick castle (C41): ranges round a court, the Grand Master's residential "
                                              "keep (C40), the Dansker tower (C41).",
                                              {"wall": "minecraft:bricks"}),
    ("sultanate", "palace"): _form(sultanate_palace, ["C149", "S7"],
                                   "Topkapi: the domed council chamber (S7), buildings round two courts, the First "
                                   "Court with its gate (C149). Ranges: game choices."),
    ("sultanate", "envoy_hall"): _form(sultanate_envoy, ["S7"],
                                       "Envoys were received at the Divan, whose chamber is under a dome (S7); the rest "
                                       "is the neutral growth."),
    ("sapa_empire", "exchange"): _form(sapa_exchange, ["C197"],
                                       "Qollqa storehouses (C197): stone walls, straw roofs (hay blocks stand in for "
                                       "thatch), round and rectangular plans.",
                                       {"wall": "minecraft:cobblestone", "roof": "minecraft:hay_block"}),
    ("pharaonic_throne", "exchange"): _form(pharaonic_exchange, ["C146"],
                                            "Administrative building of mud brick with round grain silos (C146; ten in "
                                            "the source, four here).", {"wall": "minecraft:mud_bricks"}),
    ("merchant_republic", "exchange"): _form(merchant_exchange, ["C102"],
                                             "Fondaco: many rooms on two floors (C102); the court and the undivided "
                                             "rooms are game choices."),
    ("sultanate", "exchange"): _form(sultanate_exchange, ["C154"],
                                     "Bedesten: a brick dome on eight piers (C154). Shop rows: game choices.",
                                     {"roof": "minecraft:bricks"}),
    ("holy_lordship", "exchange"): _form(holy_exchange, ["C230"],
                                         "Market plaza lined with single-room arcaded buildings (C230)."),
    ("clan_chiefdom", "feast_hall"): _form(clan_feast, ["C91"],
                                           "A hall with a street of small huts beside it, after the feast town of "
                                           "wattled huts (C91)."),
    ("shogunate", "feast_hall"): _form(shogunate_feast, ["C195"],
                                       "Hama Goten (C195): a villa by a large pond; the pavilion is a game choice."),
}
for _hut in ("envoy_hall", "treasury", "exchange", "luxury_workshop", "feast_hall"):
    FORMS[("default", _hut)] = _form(default, None, "Neutral hall that grows by rooms and wings (game choices).")
CORE_FORMS = {
    ("jarldom", "arsenal"): (jarldom_arsenal, ["C69"], "Boathouses 'up to 26 m long' (C69): long, narrow halls (the "
                                                        "longest 25 cells). Yard and store: game choices."),
    ("shogunate", "observatory"): (shogunate_observatory, ["C186"],
                                   "The Asakusa observatory, an armillary sphere on a raised platform (C186, a print's "
                                   "caption): the platform with a small house; the sphere is not modelled. Halls: game "
                                   "choices."),
    ("pharaonic_throne", "royal_storehouse"): (pharaonic_storehouse, ["C146"],
                                               "Round grain silos at the Royal Administrative Building (C146; ten in "
                                               "the source, four here), mud brick (C146).",
                                               {"wall": "minecraft:mud_bricks"}),
    ("pharaonic_throne", "craft_quarter"): (pharaonic_crafts, ["C146"],
                                            "Streets 'lined with craft workshops' (C146), mud brick (C146).",
                                            {"wall": "minecraft:mud_bricks"}),
    ("sapa_empire", "royal_storehouse"): (sapa_storehouse, ["C200", "C197"],
                                          "Qollqa: one-room stores in rows (C200), stone walls, straw roofs (hay "
                                          "blocks stand in for thatch), round and rectangular plans (C197); the "
                                          "hillside is not modelled.",
                                          {"wall": "minecraft:cobblestone", "roof": "minecraft:hay_block"}),
    ("sapa_empire", "relay_hub"): (sapa_relay, ["O5"], "Tambo: 'a rectangular enclosure with a door' (Outposts basis "
                                                       "O5) with buildings inside (game choices)."),
    ("sapa_empire", "great_temple"): (sapa_temple, ["C210"], "Coricancha: 'stone buildings around a courtyard' (C210), "
                                                             "framed doors as the palace's (C204)."),
    ("polis", "arsenal"): (polis_arsenal, ["C121"], "Shipsheds '7-8 metres tall and 50 metres long' (C121): tall, "
                                                    "long sheds side by side (31 cells at most here)."),
    ("polis", "great_temple"): (polis_temple, ["C126"], "Parthenon: rectangular, 8 by 17 columns (C126): a hall in "
                                                        "that proportion with columns inside; the outer colonnade and "
                                                        "the marble are not modelled."),
    ("merchant_republic", "arsenal"): (merchant_arsenal, ["C98"], "Arsenale: covered water slipways in two rows (C98): "
                                                                  "two rows of sheds along a walled basin."),
    ("merchant_republic", "great_temple"): (merchant_temple, ["C110"], "San Marco: 'The plan is a Greek cross' "
                                                                       "(C110); the domes are not modelled."),
    ("holy_lordship", "ritual_site"): (holy_ritual, ["C237"], "Ball court: 'a narrow central playing aisle with an "
                                                              "endzone at both extremes' (C237)."),
    ("holy_lordship", "observatory"): (holy_observatory, ["C239"], "E-Group: a raised platform on the west facing 'a "
                                                                   "flat range structure to the east' (C239); the "
                                                                   "pyramid's steps are not modelled."),
    ("holy_lordship", "grand_market"): (holy_exchange, ["C230"], "Market plaza lined with 'single-room arcade-like "
                                                                 "buildings' (C230)."),
    ("mining_free_town", "treasury_mint"): (mining_mint, ["C35"], "Italian Court, the royal mint (C35): two-storey "
                                                                  "wings round an elongated court, a tower by the east "
                                                                  "wing."),
    ("mining_free_town", "grand_market"): (mining_market, ["C34"], "Merchants' houses, 'two-storeyed' with arcades "
                                                                   "(C34), round a square."),
    ("mining_free_town", "monument"): (mining_monument, ["C34"], "St Barbara: 'a three-aisled basilica plan' (C34); "
                                                                 "the radial chapels and buttresses are not modelled."),
    ("military_order_state", "garrison"): (military_garrison, ["C41"], "Marienburg (C41): a brick stronghold, ranges "
                                                                       "round a court, the Dansker tower.",
                                           {"wall": "minecraft:bricks"}),
    ("sultanate", "great_temple"): (sultanate_temple, ["C158"], "Suleymaniye: a prayer hall 'in the form of a domed "
                                                                "cube' and the open court before it (C158)."),
    ("sultanate", "grand_market"): (sultanate_exchange, ["C154"], "Bedesten: 'a brick dome sitting on 8 pedestals' "
                                                                  "(C154). Shop rows: game choices.",
                                    {"roof": "minecraft:bricks"}),
    ("sultanate", "garrison"): (sultanate_garrison, ["C157"], "Janissary barracks: rooms of two to four storeys round "
                                                              "a courtyard (C157)."),
}
for (_gov, _hut), _f in CORE_FORMS.items():
    FORMS[(_gov, _hut)] = _form(_f[0], _f[1], _f[2], _f[3] if len(_f) > 3 else None)
for _hut, (_build, _what) in CORE_DEFAULTS.items():
    FORMS[("default", _hut)] = _form(_build, None, "Neutral plan from the building's use, no documented form "
                                                   "(game choices): " + _what)


def forms_of(hut):
    """Form ids with an archetype for this hut, default first."""
    out = ["default"] + sorted(f for (f, h) in FORMS if h == hut and f != "default")
    return out


def form_for(government, hut):
    return government if (government, hut) in FORMS else "default"


def parts(form, hut):
    return FORMS[(form, hut)]["build"](hut)


def materials(form, hut):
    return FORMS[(form, hut)].get("materials", {})


def main_part(parts_list):
    """The part that holds the hut: the first level-1 building with a door or an arcade."""
    for p in parts_list:
        if p.level == 1 and p.kind in ("box", "round") and (p.door or p.arcade):
            return p
    raise ValueError("no main part")
