"""Outposts (Factions module 05, spec 05): outpost_rules and outpost_buildings data and player-facing text.

Every number here is game balance (docs/outposts/design.md sections 3.1 and 3.4); the spec's own headline numbers (3 huts,
8 people, 30 and 12 chunks, one per settlement plus one) live in the server config section `outposts` (design section 14).
The allowed huts are MineColonies' own building ids (api/colony/buildings/ModBuildings.java at tag v1.21.1-1.1.1420,
docs/outposts/ground-truth.md section 8.4). Phase 5b: government forms (outpost_forms/, Historical Basis section 18) and
the government lists they extend.
"""
import os

# Phase 1a uses cost, settlers, materials and supply.start; later phases add their sections (design section 14).
OUTPOST_RULES = {
    "cost": {"base": 40, "perChunk": 1.0, "perOutpost": 20, "upkeep": 0.5},
    # Spec 05 section 4.1: "a garrison and a builder, at minimum". parentKeeps: a simulated parent keeps 5 people.
    "settlers": {"garrison": 2, "builder": 1, "parentKeeps": 5},
    "materials": {"wood": 30, "stone": 20},
    # Phase 3b (design 10.1 to 10.3), game balance.
    "effects": {"influence": 0.8, "fallbackChunks": 30, "stagingChunks": 30, "stagingFactor": 0.75},
    # Phase 3 (design 8.2, 8.3): the daily supply rule; game balance.
    "supply": {"start": 5, "sendCap": 3, "max": 10, "starveMorale": 5, "cutOffMorale": 1, "moraleRest": 60, "moraleStep": 2,
               "readinessStep": 0.1, "readinessMin": 0.3, "enemyChunks": 3, "lowMorale": 20},
    # Design 3.1 rule 4, D-O11: an alliance, or the founder is the lord of a vassal treaty with the territory's owner.
    "treatiesAllow": ["alliance", "vassal_treaty", "military_access"],
    # Phase 2a, design 7.1, 7.3, 7.4: wall cell in blocks, tower spacing in cells, blocks read as road for the gate.
    "wallCell": 5,
    "towerSpacing": 8,
    "roadBlocks": ["minecraft:dirt_path"],
    # Phase 2b, design 7.7 and 7.8: wall term W by level (0 none, 1 palisade, 2 stone, 3 towers), + per built tower,
    # + per guard; emerald fee to start levels 1 to 3. Game balance.
    "defense": {"wall": [0, 4, 8, 8], "tower": 1.5, "garrison": 0.5},
    "wallFees": [10, 25, 40],
    # Phase 2b, D-O52: an abstract AI outpost's builder raises this many pieces a day (game balance).
    "wallPiecesPerDay": 2,
    # Phase 2b part 2, D-O54: an AI faction starts the next wall level when its funds are at least reserve[level - 1] x the
    # fee, up to maxLevel by the outpost's purpose (spec 3.1 table: the wall is "always" there; game balance).
    "wallAi": {"reserve": [1, 2, 2], "maxLevel": {"resource": 2, "defense": 3}},
    # Phase 4 (design 11): AI site selection. Ring, grid, border reach, H, weights, threshold and chance are the design's
    # numbers (game balance); resources follow design 11.2's terrain list; first huts design 5.6 (stone: the miner, because
    # simulated towns have no quarry profile, D-O86).
    "sites": {"ringMin": 12, "ringMax": 30, "grid": 4, "window": 3, "minSampled": 0.5, "hillSlope": 0.3,
              "borderChunks": 24, "linkBlocks": 1000, "roadFactor": 0.5, "roadChunks": 2,
              "ringOut": 3, "riseBlocks": 16, "cliffBlocks": 4, "slopeBlocks": 8,
              "resource": 0.30, "link": 0.20, "border": 0.25, "defense": 0.25,
              "minScore": 0.40, "chance": 0.3, "chanceMax": 0.6, "fundsFactor": 1.5, "tries": 3,
              # Phase 5b (design 12.1): a coastal form's site with no water in its window scores this much (game balance).
              "inlandFactor": 0.5,
              "resources": {"mountain": ["ore", "stone"], "hills": ["ore", "stone"], "forest": ["wood"],
                            "river": ["food"], "lake": ["food"], "ocean": ["food"]},
              "firstHut": {"defense": "guardtower", "ore": "miner", "stone": "miner", "wood": "lumberjack",
                           "food": "fisherman"}},
    # Phase 5a (design 9.2 to 9.4): 3 days below morale 20, enemy territory within 16 chunks, 30 unpaid days, an AI
    # charters with 2 x the cost (design 11.4). Game balance.
    "fate": {"surrenderDays": 3, "surrenderChunks": 16, "abandonUnpaidDays": 30, "charterFunds": 2},
}

# Design 5.4 default list. Left out on purpose: tavern (recruits break the population cap) and gatehouse (claims chunks).
OUTPOST_BUILDINGS = {
    "default": {
        "allowed": [
            {"building": "guardtower", "role": "defense", "maxLevel": 3},
            {"building": "barracks", "role": "defense", "maxLevel": 3},
            {"building": "warehouse", "role": "supply", "maxLevel": 3},
            {"building": "cook", "role": "supply", "maxLevel": 3},
            {"building": "miner", "role": "resource", "maxLevel": 3},
            {"building": "simplequarry", "role": "resource", "maxLevel": 3},
            {"building": "mediumquarry", "role": "resource", "maxLevel": 3},
            {"building": "largequarry", "role": "resource", "maxLevel": 3},
            {"building": "lumberjack", "role": "resource", "maxLevel": 3},
            {"building": "fisherman", "role": "resource", "maxLevel": 3},
            {"building": "builder", "role": "construction", "maxLevel": 3},
        ],
    },
}

# Phase 2b (design 7.6, 7.7, 12.2): wall styles. Segment paths are those tools/blueprints/gen_walls.py writes into the
# jar's pack "Colony Nations Walls" (blueprints/colonynations/walls/). Materials per piece are what a simulated outpost
# spends (design 7.7); a real outpost's builder asks for what the blueprints hold. The materials of each culture's
# levels are historical claims and cite Historical Basis section 18 (design 12.2); the generic style claims nothing.
WALL_PACK = "Colony Nations Walls"
WALL_PIECES = ["straight", "corner", "inner_corner", "gate", "slope1", "slope2", "slope3"]
WALL_STYLE_BASIS = {
    "generic": {"generic": True, "basis": []},
    "valeborn": {"culture": "valeborn", "basis": ["basis-outposts O18"]},
    "northfolk": {"culture": "northfolk", "basis": ["basis-outposts O7", "basis-outposts O28"]},
    "stonehold": {"culture": "stonehold", "basis": ["basis-outposts O1", "basis-outposts O2", "basis-outposts O3"]},
    # Phase 5b part 2 (design 12.2, D-O13, D-O105): styles keyed by government for the two cultures that host several models
    # (sunreach, jadecourt). The Pharaonic Throne keeps the generic style (its wall material is UNVERIFIED, O21) and the
    # Merchant Republic its culture's style.
    "polis": {"government": "polis", "basis": ["basis-outposts O25"]},
    "sultanate": {"government": "sultanate", "basis": ["basis-outposts O26"]},
    "shogunate": {"government": "shogunate", "basis": ["basis-outposts O15", "basis-outposts O17"]},
    "holy_lordship": {"government": "holy_lordship", "basis": ["basis-outposts O29"]},
    "sapa_empire": {"government": "sapa_empire", "basis": ["basis-outposts O6"]},
}
# Materials per piece a simulated outpost spends (design 7.7; game balance): the generic split unless a style's blocks are
# another resource (a rubble or cut-block first level is stone, a palanka is wood). Each level keeps the generic total.
WALL_MATERIALS = {
    "default": {"palisade": {"wood": 6}, "stone": {"stone": 12}, "towers": {"stone": 30, "wood": 6}},
    "polis": {"palisade": {"stone": 6}, "stone": {"stone": 12}, "towers": {"stone": 36}},
    "sultanate": {"palisade": {"wood": 6}, "stone": {"wood": 12}, "towers": {"wood": 36}},
    "holy_lordship": {"palisade": {"wood": 6}, "stone": {"stone": 8, "wood": 4}, "towers": {"stone": 30, "wood": 6}},
    "sapa_empire": {"palisade": {"stone": 6}, "stone": {"stone": 12}, "towers": {"stone": 36}},
}
# Levels whose blocks the generic level names do not describe get a name of their own
# (colonynations.wall_style.<style>.level.<level>; WallStyleDef.Level.named).
WALL_LEVEL_OWN_NAMES = {
    "polis": {"palisade": "rubble enclosure", "stone": "limestone-faced wall", "towers": "limestone-faced wall with towers"},
    "sultanate": {"palisade": "palanka", "stone": "tall palanka", "towers": "tall palanka with watchtowers"},
    "shogunate": {"palisade": "wooden barrier", "stone": "granite wall", "towers": "granite wall with towers"},
    "holy_lordship": {"stone": "masonry wall with a palisade", "towers": "masonry wall with a palisade and towers"},
    "sapa_empire": {"palisade": "low cut-block wall", "stone": "cut-block wall", "towers": "cut-block wall with towers"},
}


def wall_style(sid, meta):
    seg = lambda level: {p: f"{sid}/{level}/{p}.blueprint" for p in WALL_PIECES}
    towers = dict(seg("stone"))
    towers["tower"] = f"{sid}/towers/tower.blueprint"
    mats = WALL_MATERIALS.get(sid, WALL_MATERIALS["default"])
    own = WALL_LEVEL_OWN_NAMES.get(sid, {})
    d = {"pack": WALL_PACK}
    d.update(meta)
    d["levels"] = []
    for lid, segments in (("palisade", seg("palisade")), ("stone", seg("stone")), ("towers", towers)):
        lv = {"id": lid, "segments": segments, "materials": dict(mats[lid])}
        if lid in own:
            lv["named"] = True
        d["levels"].append(lv)
    return d


WALL_STYLES = {sid: wall_style(sid, meta) for sid, meta in WALL_STYLE_BASIS.items()}

# Phase 5b (design 12.1, 14): one outpost form per government, from Historical Basis section 18 (basis-outposts). The form,
# its fit and its basis are historical claims: every label is in section 18's source list (validator), and the note says
# what the sources document and what is a reading or a departure. buildings and bonus are game effects, game balance
# (section 18 "Game, not history"); allowsOutposts is a game rule (D-O22: every government may hold outposts). A government
# with no documented form has the generic game form, available false, no bonus and no special building.
# Bonus keys (each optional; the default changes nothing): garrison = factor on the guards' term of the wall rating
# (design 7.8), sendCap = days of food the parent sends at full connectivity (design 8.2, default 3), link = weight
# factor on the road-link term of the AI's site score (design 11.3), coastal = the AI's site score is multiplied by
# sites.inlandFactor where no water lies in the site's window (design 11.2), staging = factor on the staging distance
# (design 10.3). buildings: huts added to the government's outpost_buildings list (counted toward the 3, maxLevel 3).
OB = "basis-outposts "
OUTPOST_FORMS = {
    "military_order_state": {"form": "convent_castle", "fit": "supported", "basis": [OB + "O1", OB + "O3", OB + "O4"],
                             "buildings": ["cn_temple"], "bonus": {"garrison": 1.5}},
    "sapa_empire": {"form": "tambo", "fit": "supported", "basis": [OB + "O5", OB + "O6"], "bonus": {"sendCap": 4}},
    "jarldom": {"form": "longphort", "fit": "partial", "basis": [OB + "O7", OB + "O8"],
                "bonus": {"coastal": True, "staging": 1.5}},
    "merchant_republic": {"form": "port_of_call", "fit": "corrected", "basis": [OB + "O10", OB + "O11", OB + "O12"],
                          "buildings": ["cn_market"], "bonus": {"coastal": True}},
    "shogunate": {"form": "sekisho", "fit": "departure",
                  "basis": [OB + "O13", OB + "O14", OB + "O15", OB + "O16", OB + "O17"], "bonus": {"link": 2.0}},
    "monarchy": {"form": "siege_castle", "fit": "partial", "basis": [OB + "O18", OB + "O19"]},
    "pharaonic_throne": {"form": "colonial_settlement", "fit": "supported", "basis": [OB + "O20", OB + "O21"]},
    "polis": {"form": "frontier_fort", "fit": "supported", "basis": [OB + "O23", OB + "O24", OB + "O25"]},
    "sultanate": {"form": "palanka", "fit": "supported", "basis": [OB + "O26", OB + "O27"], "bonus": {"link": 1.5}},
    "clan_chiefdom": {"form": "generic", "fit": "none"},
    "holy_lordship": {"form": "generic", "fit": "none"},
    "ecclesiastical_principality": {"form": "generic", "fit": "none"},
    "mining_free_town": {"form": "generic", "fit": "none"},
}


def outpost_form(gov, meta):
    d = {"form": meta["form"], "fit": meta["fit"], "basis": meta.get("basis", []), "buildings": meta.get("buildings", []),
         "bonus": meta.get("bonus", {}), "allowsOutposts": True, "available": meta["fit"] != "none"}
    return d


OUTPOST_FORM_FILES = {gov: outpost_form(gov, meta) for gov, meta in OUTPOST_FORMS.items()}

# Roles of the special buildings on a government's list (game rules).
FORM_BUILDING_ROLES = {"cn_temple": "influence", "cn_market": "trade"}

FORM_NAMES = {
    "convent_castle": "Convent castle",
    "tambo": "Tambo (waystation)",
    "longphort": "Longphort (defended ship base)",
    "port_of_call": "Fortified port of call",
    "sekisho": "Sekisho (barrier station)",
    "siege_castle": "Earthwork-and-timber castle",
    "colonial_settlement": "Walled colonial settlement",
    "frontier_fort": "Frontier fortress and watchpost",
    "palanka": "Palanka (palisade fort) and derbend",
    "generic": "Outpost (a game form)",
}

FIT_NAMES = {
    "supported": "documented",
    "partial": "partly documented (labeled)",
    "corrected": "corrected from the spec",
    "departure": "a departure from the documented form (labeled)",
    "none": "no documented form: a game form",
}

# What the sources document (Historical Basis section 18) and what is a reading, a departure or UNVERIFIED (Rule 1).
FORM_NOTES = {
    "military_order_state": "The Teutonic Order's convent castle was the seat of a commander and a convent, its main wing "
        "holding a refectory and a chapel (O1); its first forts were of timber and earth (O1, O3), and commanderies held "
        "anywhere from 10 to 80 members (O4, a popular summary of the Order as a whole). Its walls are corrected to brick on a stone footing (O1, O2). Matching it to a walled outpost of three huts is a reading, not the sources' "
        "words.",
    "sapa_empire": "A tambo was an enclosed waystation on the royal road where travelers and troops slept, supplied for "
        "travelers and llama caravans and run by managers (O5); forts with walls over 3 meters high stood on the "
        "empire's northern frontier at Pambamarca (O6). Matching it to a walled outpost is a reading.",
    "jarldom": "Longphorts were defended bases where the Vikings protected their warships and could overwinter, founded in "
        "Ireland from the 840s (O7, O8). Partial: documented in Ireland, not in Norway or Iceland, and neither source "
        "calls the founders Norwegian: a labeled transplant within the Norse world.",
    "merchant_republic": "Corrected: the spec's trading post becomes a fortified port of call, Venetian Modon (Methoni), "
        "a mandatory stop on the routes to the East, built up most in 1207-1500 (O10, O11). The fondaco, a lodging and "
        "warehouse in a foreign port, is 12th-century evidence and a right granted by the host city (O12): partial.",
    "shogunate": "A sekisho was a barrier station on a highway, a pair of wooden gates that controlled travel, such as "
        "Hakone (on its present site from 1619), run for the shogunate by a domain (O13, O14, O15, O16). The shogunate banned new castles "
        "(O17), so an outpost that walls itself in is a departure for this model, kept and labeled (D-O23).",
    "monarchy": "Earthwork-and-timber castles, mottes and ringworks; siege castles were the base for an attacking force, "
        "especially in the Anarchy of the mid-12th century (O18). Partial: that reading is from just before the model's "
        "period, and Irish mottes were mostly lords' seats, not isolated outposts (O19).",
    "pharaonic_throne": "A colonial settlement at Buhen in Lower Nubia, from the Fourth into the Fifth Dynasty, bounded on "
        "one side by a perimeter wall (O20). The wall's material is UNVERIFIED: only one Wikipedia sentence calls it "
        "crude stone (O21).",
    "polis": "After 404 BCE Athens defended its land frontier with fortresses, towers, watchposts and a barrier wall in "
        "Attica; most remains date from the first half of the fourth century BCE (O23, O24, O25).",
    "sultanate": "Palankas were palisade forts of timber and earth on the Ottoman-Hungarian frontier, 1541-1690 (O26); "
        "derbends were guard posts set up as a small castle to keep roads and passes safe, records of c. 1560-1595 (O27). "
        "Partial in period: the late end of the model's 15th-16th century.",
    "clan_chiefdom": "No forward post is documented: the fortified sites found, crannógs and tower houses, were lords' "
        "seats (O19, O28). An outpost of this faction is a game form with a generic wall.",
    "holy_lordship": "No forward post is documented: from about 760 CE fortified centres and hilltop villages were refuges "
        "at home (O29), and Becán's earthwork is disputed (O30). An outpost of this faction is a game form with a generic "
        "wall.",
    "ecclesiastical_principality": "No outpost is documented: the prince-bishop's castle, the Marienberg at Würzburg, was "
        "the ruling seat, not an outpost (O31). An outpost of this faction is a game form with a generic wall.",
    "mining_free_town": "No outlying post at the mines was found, only the town's own walls, wooden in 1304 and later "
        "ramparts (O32). An outpost of this faction is a game form with a generic wall.",
}

FORM_LANG = {
    "colonynations.outpost.form.header": "Outpost form of your government (Historical Basis section 18)",
    "colonynations.outpost.form.line": "%1$s: %2$s",
    "colonynations.outpost.form.sources": "Sources: %1$s",
    "colonynations.outpost.form.sources_none": "Sources: none (no form documented)",
    "colonynations.outpost.form.not_allowed": "This government's form does not allow outposts (allowsOutposts is false in the datapack).",
    "colonynations.outpost.form.effect.none": "Game effect: none beyond the generic outpost.",
    "colonynations.outpost.form.effect.garrison": "Game effect: each guard counts %1$s times in the wall's defense rating.",
    "colonynations.outpost.form.effect.sendCap": "Game effect: the parent sends up to %1$s days of food a day (otherwise %2$s).",
    "colonynations.outpost.form.effect.link": "Game effect: the road link weighs %1$s times in an AI faction's site score.",
    "colonynations.outpost.form.effect.coastal": "Game effect: an AI faction prefers sites by water; one with no water near scores %1$s times.",
    "colonynations.outpost.form.effect.staging": "Game effect: the outpost stages a war from %1$s chunks away (otherwise %2$s).",
    "colonynations.outpost.form.effect.building.cn_temple": "Game effect: may also hold a temple (one of the 3 huts, up to level 3).",
    "colonynations.outpost.form.effect.building.cn_market": "Game effect: may also hold a market (one of the 3 huts, up to level 3).",
    "colonynations.command.outpost.sites.why.skip_form": "its government's outpost form does not allow outposts",
}

# Outposts.Failure ids (design 3.1). Arguments: %1$s cost distance, %2$s cost in emeralds, %3$s outposts held, %4$s maximum.
FAILURES = {
    "disabled": "Outposts are switched off in the server config (outposts.enabled).",
    "ended": "That faction has ended.",
    "no_capital": "The faction has no capital.",
    "player_faction": "A player faction founds its outposts with the charter: the Outposts page of the Government bookmark.",
    "rank": "Only the faction's Sovereign or a Lord may found an outpost.",
    "no_parent": "The faction has no settlement in this dimension to found an outpost from.",
    "too_far": "Too far from the faction's own settlements: the nearest is %1$s chunks away by cost distance (outposts.maxDistanceChunks).",
    "too_close": "Too close to another faction's settlement or outpost (outposts.minForeignChunks).",
    "foreign_territory": "Inside another faction's territory, without a war or a treaty that allows it.",
    "limit": "The faction already holds %3$s of %4$s outposts.",
    "claimed": "A MineColonies colony already claims land within the new colony's claim square.",
    "parent_real": "The nearest settlement is a real colony; an AI faction's outpost leaves a simulated settlement only.",
    "parent_simulated": "The nearest own settlement is not a loaded colony, so no settlers can leave it.",
    "settlers": "The nearest settlement cannot spare the settlers and keep enough people (outpost_rules settlers).",
    "materials": "The nearest settlement lacks the wood, stone or food to send (outpost_rules materials and supply).",
    "hub_item": "Carry a Town Hall hut: it becomes the outpost's hub.",
    "form": "This faction's government does not hold outposts (its outpost form sets allowsOutposts to false).",
    "funds": "The cost is %2$s emeralds (a player pays emerald items from their inventory).",
    "border": "Outside the faction's outpost border: twice its expansion border around its settlements and outposts (factions.expansionBorder).",
    # Spec 10 promises (docs/overhaul/design.md 8.10): the AI path keeps a promise not to settle near another's border.
    "promise": "This faction promised another not to settle near its border.",
}

PURPOSES = {
    "player": "a player's charter",
    "resource": "a resource site",
    "defense": "defense",
    "unknown": "unknown (rebuilt from an older save)",
}

WALL_STYLE_NAMES = {
    "generic": "Generic wall (no historical claim)",
    "valeborn": "Valeborn wall: earth bank and timber palisade, then stone",
    "northfolk": "Northfolk wall: earthen embankment with a palisade, then stone (a later stage)",
    "stonehold": "Stonehold wall: timber and earth, then brick on a stone footing",
    "polis": "Polis wall: a rubble enclosure, then a gray limestone face over rubble fill (Attica, 4th century BCE)",
    "sultanate": "Sultanate wall: a palanka, two rows of logs with earth between (Ottoman Hungary, 1541 to 1690)",
    "shogunate": "Shogunate wall: a wooden barrier, then dry-laid granite (a walled outpost is a departure for this model)",
    "holy_lordship": "Holy Lordship wall: a wooden palisade, then masonry topped with a palisade (Maya home sites)",
    "sapa_empire": "Sapa wall: cut-block masonry, later bulky and over 3 meters high (Inca frontier forts)",
}
WALL_LEVEL_NAMES = {"none": "no wall", "palisade": "palisade", "stone": "stone wall", "towers": "wall with towers"}

LANG = {
    "colonynations.faction.history.outpost": "%1$s was founded as an outpost of %2$s",
    # Phase 5a (design 9.1 to 9.4): faction history and the lines a player faction's online members get.
    "colonynations.faction.history.outpost_abandoned": "%1$s was abandoned",
    "colonynations.faction.history.outpost_chartered": "%1$s was chartered as a settlement",
    "colonynations.outpost.fate.captured": "The outpost %1$s was taken in a siege.",
    "colonynations.outpost.fate.ceded": "The outpost %1$s changed hands by treaty.",
    "colonynations.outpost.fate.surrendered": "The garrison of %1$s surrendered the outpost.",
    "colonynations.outpost.fate.abandoned": "The outpost %1$s was abandoned; its people went home.",
    "colonynations.outpost.fate.chartered": "%1$s is chartered: it is a settlement now, no longer an outpost.",
    "colonynations.command.outpost.off": "Colony Nations is switched off.",
    "colonynations.command.outpost.list": "%1$s holds %2$s outposts (most %3$s):",
    "colonynations.command.outpost.row": "%1$s %2$s at %3$s, %4$s from %5$s: %6$s of %7$s huts, %8$s people",
    "colonynations.command.outpost.not": "%1$s is not an outpost.",
    "colonynations.command.outpost.info": "%1$s, outpost of %2$s from %3$s, founded on day %4$s for %5$s; cost distance %6$s, paid %7$s emeralds",
    "colonynations.command.outpost.huts": "Huts %1$s of %2$s (%3$s); people %4$s of %5$s; %6$s",
    # Phase 3 (design 8): supply and isolation.
    "colonynations.command.outpost.supply": "Supply: food for %1$s days, garrison morale %2$s, readiness %3$s; %4$s",
    "colonynations.gov.outposts.supply": "Supply: food for %1$s days, garrison morale %2$s, readiness %3$s; %4$s",
    "colonynations.outpost.supply.state_cut": "cut off for %1$s days, no supplies get through",
    "colonynations.outpost.supply.state_connected": "supplies get through (connectivity %1$s)",
    "colonynations.outpost.supply.cut_off": "%1$s is cut off: no supplies reach it. Its stores last %2$s days, then the garrison "
                                            "starves and its morale and readiness fall.",
    "colonynations.outpost.supply.reconnected": "%1$s is reconnected: supplies reach it again (stores %2$s days).",
    "colonynations.outpost.supply.low_morale": "The garrison of %1$s is losing heart: its morale fell to %2$s.",
    "colonynations.command.outpost.founded": "Founded outpost %1$s (%2$s) for %3$s from %4$s: cost distance %5$s (%6$s), %7$s emeralds; "
                                             "outposts %8$s of %9$s",
    "colonynations.command.outpost.straight": "straight line: the terrain on the way was never sampled",
    "colonynations.command.outpost.path": "over the terrain",
    # Phase 2a (design 7.1 to 7.4): /colonynations outpost wall <id> [replan]
    "colonynations.command.outpost.wall.none": "%1$s has no wall plan yet (planned once its footprint's terrain is known).",
    "colonynations.command.outpost.wall.planning": "%1$s's wall is being planned.",
    "colonynations.command.outpost.wall.queued": "%1$s's wall will be planned again.",
    "colonynations.command.outpost.wall.built": "%1$s's wall is partly built; its plan is kept.",
    "colonynations.command.outpost.wall.real": "real terrain",
    "colonynations.command.outpost.wall.estimate": "territory estimate",
    "colonynations.command.outpost.wall.plan": "%1$s wall plan: %2$s, %3$s, day %4$s; %5$s loop cells, %6$s pieces (%7$s); cost %8$s after %9$s changes",
    "colonynations.command.outpost.wall.gates": "Gates at %1$s (toward %2$s); %3$s tower slots; walled area %4$s x %5$s blocks",
    "colonynations.command.outpost.wall.level": "%1$s wall level: %2$s (style %3$s); defense rating %4$s with %7$s guards; towers built %5$s of %6$s",
    "colonynations.command.outpost.wall.raising": "Being raised to %1$s: %2$s of %3$s pieces built",
    "colonynations.command.outpost.wall.next": "Next level, %1$s: %2$s emeralds, and for a simulated outpost %3$s; %4$s of %5$s pieces to build, about %6$s days; defense rating then %7$s",
    # Phase 1b: real outpost colonies (design 5.2, 5.3, 6)
    "colonynations.outpost.status": "%1$s (outpost): %2$s of %3$s buildings, %4$s of %5$s people.",
    "colonynations.outpost.undo.over_cap": "%1$s is a full outpost (%2$s of %3$s buildings): the %4$s was taken down and its hut given back.",
    "colonynations.outpost.undo.not_allowed": "%1$s is an outpost and its government's list has no %2$s: it was taken down and its hut given back.",
    "colonynations.outpost.people_sent": "%1$s keeps at most %2$s people: %3$s went back to %4$s.",
    "colonynations.outpost.people_left": "%1$s keeps at most %2$s people: %3$s left.",
    # Phase 3c: one person from the parent per empty job (design 6 step 3); the Faction panel's outpost type and mark (design 13)
    "colonynations.outpost.staff_came": "%1$s came from %2$s to %3$s to take an empty job.",
    "colonynations.outpost.staff_came_ai": "One more person came from %2$s to %1$s to take an empty job.",
    "colonynations.panel.kind.outpost": "outpost",
    "colonynations.outpost.panel.mark": "%1$s Outpost of %2$s",
    # Phase 3c part 2: the Outpost page on the hub's Town Hall (design 13)
    "colonynations.outpost.window.tab": "Outpost",
    "colonynations.outpost.window.not_outpost": "This colony is not an outpost of your faction.",
    "colonynations.outpost.window.left_title": "Outpost",
    "colonynations.outpost.window.right_title": "%1$s",
    "colonynations.outpost.window.buildings": "Buildings: %1$s of %2$s",
    "colonynations.outpost.window.building": "%1$s: level %2$s of %3$s",
    "colonynations.outpost.window.garrison_header": "Garrison and people",
    "colonynations.outpost.window.garrison": "%1$s guards; %2$s of %3$s people",
    "colonynations.outpost.window.parent": "Supplied from %1$s",
    "colonynations.outpost.window.wall_header": "Wall",
    "colonynations.outpost.window.replan_line": "Plan %1$s's wall again (only while no piece of it is built)",
    "colonynations.outpost.window.replan": "Re-plan",
    "colonynations.outpost.window.replan_rank": "Only the Sovereign or a Lord may do this.",
    "colonynations.outpost.window.replan_refused": "%1$s's wall cannot be planned again: part of it is built.",
    "colonynations.outpost.window.replan_started": "%1$s's wall will be planned again when its chunks are loaded.",
    "colonynations.outpost.window.supply_header": "Supply",
    "colonynations.outpost.window.food": "Food sent from the parent: up to %1$s days a day (less if the parent is short)",
    "colonynations.outpost.window.supply_unknown": "Supply is worked out at the next dawn.",
    "colonynations.outpost.window.influence": "Influence reaches about %1$s chunks over open land, %2$s along roads",
    # Phase 1b part 2: the hub and building level caps (design 5.5) and the player's charter (design 3.5)
    "colonynations.outpost.level_refused": "%1$s is an outpost: the %2$s may reach level %3$s at most, so the work order for level %4$s "
                                           "was cancelled.",
    "colonynations.outpost.charter.no_space": "No room for the hub: stand facing open, level ground (2 to 4 blocks ahead, solid below).",
    "colonynations.outpost.charter.no_parent_colony": "The settlement the settlers would leave has no colony right now.",
    "colonynations.outpost.charter.no_blueprint": "The parent colony's style pack has no Town Hall blueprint (townhall1).",
    "colonynations.outpost.charter.no_colony": "MineColonies could not create the outpost's colony; nothing was taken.",
    "colonynations.gov.menu.outposts": "Outposts (%1$s of %2$s)",
    "colonynations.gov.title.outposts": "Outposts",
    "colonynations.gov.outposts.count": "The faction holds %1$s of %2$s outposts.",
    "colonynations.gov.outposts.note": "An outpost is a small colony (by default a Town Hall up to level 3, at most 3 buildings and 8 people). "
                                       "It takes 3 settlers from the nearest own colony, a Town Hall hut and emeralds.",
    "colonynations.gov.outposts.row": "%1$s (from %2$s): %3$s of %4$s buildings, %5$s of %6$s people",
    "colonynations.gov.outposts.here": "Here (hub at %1$s): from %2$s, cost distance %3$s chunks, %4$s emeralds",
    "colonynations.gov.outposts.ready": "This spot can take an outpost: %1$s emeralds, a Town Hall hut and %2$s settlers.",
    "colonynations.gov.outposts.found_line": "Found an outpost here, with its hub in front of you",
    "colonynations.gov.outposts.found": "Found outpost here",
    "colonynations.gov.outposts.founded": "Founded %1$s as an outpost of %2$s for %3$s emeralds. Settlers: %4$s. Build its Town Hall with "
                                          "a builder.",
    "colonynations.gov.outposts.refused": "Not founded: %1$s requirements are not met (listed below).",
    # Phase 2b part 3 (design 7.6, 7.7): the wall on the Outposts page.
    "colonynations.gov.outposts.wall.unplanned": "%1$s's wall is not planned yet (planned once its footprint's chunks are loaded).",
    "colonynations.gov.outposts.wall": "%1$s's wall: %2$s, %3$s of %4$s pieces built; defense rating %5$s",
    "colonynations.gov.outposts.wall.blocked": "The wall cannot be planned here (%1$s), so it cannot be raised.",
    "colonynations.gov.outposts.wall.raising": "Being raised to %1$s by the outpost's builder: %2$s of %3$s pieces built, one work order at a "
                                               "time from the gate.",
    "colonynations.gov.outposts.wall.no_builder": "%1$s has no Builder's Hut, so nobody builds its wall.",
    "colonynations.gov.outposts.wall.stop.removed": "Wall work stopped: the work order for a piece was removed before the piece was built.",
    "colonynations.gov.outposts.wall.stop.refused": "Wall work stopped: MineColonies refused the work order (the piece lies outside the "
                                                    "outpost's claim).",
    "colonynations.gov.outposts.wall.stop.blueprint": "Wall work stopped: the wall style's blueprint could not be read.",
    "colonynations.gov.outposts.wall.resume_line": "Resume work on %1$s's wall (nothing more to pay)",
    "colonynations.gov.outposts.wall.resume": "Resume",
    "colonynations.gov.outposts.wall.resumed": "Work on %1$s's wall goes on.",
    "colonynations.gov.outposts.wall.raise_line": "Raise %1$s's wall to %2$s: %3$s emeralds now, and the outpost's builder asks for the "
                                                  "blocks of %4$s pieces; defense rating then %5$s",
    "colonynations.gov.outposts.wall.raise": "Raise wall",
    "colonynations.gov.outposts.wall.raised": "%1$s's wall is being raised to %2$s; %3$s emeralds paid.",
    "colonynations.gov.outposts.wall.ok": "The wall can be raised.",
    "colonynations.gov.outposts.wall.rank": "Only the Sovereign or a Lord may do this.",
    "colonynations.gov.outposts.wall.ai": "AI factions raise their walls themselves.",
    "colonynations.gov.outposts.wall.no_plan": "The outpost has no wall plan that can be built.",
    "colonynations.gov.outposts.wall.cell": "The wall plan's cells are not 5 blocks wide (config wallCell), so the blueprints do not fit.",
    "colonynations.gov.outposts.wall.building": "A level is already being built.",
    "colonynations.gov.outposts.wall.top": "The wall is at its highest level.",
    "colonynations.gov.outposts.wall.funds": "The fee is %1$s emeralds; you carry %2$s.",
    # Phase 2b part 3b (design 7.9): wall checks and repairs.
    "colonynations.gov.outposts.wall.repairs": "%1$s's builder is putting back %2$s damaged wall pieces, one work order at a time.",
    "colonynations.gov.outposts.wall.checking": "%1$s's wall is being checked for damage.",
    # Phase 5b part 2 (design 12.2): the style the wall is built in (kept after a capture or a change of government, D-O105)
    "colonynations.gov.outposts.wall.style": "Wall style: %1$s",
    "colonynations.gov.outposts.wall.check_line": "Check %1$s's wall for damage (last check: %2$s damaged pieces); damaged pieces are put "
                                                  "back by the builder, no fee",
    "colonynations.gov.outposts.wall.check_line_never": "Check %1$s's wall for damage; damaged pieces are put back by the builder, no fee",
    "colonynations.gov.outposts.wall.check": "Check wall",
    "colonynations.gov.outposts.wall.check_started": "%1$s's wall is being checked; its builder will put back any damaged piece.",
    "colonynations.gov.outposts.wall.check_refused": "%1$s's wall cannot be checked now (a check is under way, or no piece stands).",
    # Phase 5a part 3 (design 9.3, 9.4, D-O99): the player's charter and abandon buttons (Government page, Outpost window).
    "colonynations.gov.outposts.charter_line": "Charter %1$s as a settlement for %2$s emeralds: no hut cap, no level cap on its Town Hall, "
                                               "new citizens may move in; it no longer counts as an outpost",
    "colonynations.gov.outposts.charter": "Charter",
    "colonynations.gov.outposts.chartered": "%1$s is chartered as a settlement; %2$s emeralds paid. Its outpost caps are lifted.",
    "colonynations.gov.outposts.charter_block.off": "%1$s cannot be chartered (charters are switched off, or it is not your faction's "
                                                    "outpost).",
    "colonynations.gov.outposts.charter_block.ruin": "%1$s is a ruin and cannot be chartered.",
    "colonynations.gov.outposts.charter_block.materializing": "%1$s cannot be chartered while its buildings are being placed.",
    "colonynations.gov.outposts.charter_block.real": "%1$s has a real colony, and charters of real colonies are off here.",
    "colonynations.gov.outposts.charter_block.road": "%1$s cannot be chartered while it is cut off from your faction.",
    "colonynations.gov.outposts.charter_block.days": "%1$s can be chartered once it has been held %3$s days (held %2$s so far).",
    "colonynations.gov.outposts.charter_block.emeralds": "Chartering %1$s costs %4$s emeralds; you carry %5$s.",
    "colonynations.gov.outposts.abandon_line": "Abandon %1$s: its people go home",
    "colonynations.gov.outposts.abandon": "Abandon",
    "colonynations.gov.outposts.abandon_asked": "Abandon %1$s? Press Confirm within 30 seconds.",
    "colonynations.gov.outposts.abandon_ask.ruins": "Abandoning %1$s sends every citizen home to %2$s. Its buildings and chests stay as a "
                                                    "ruin that your members can still empty; nothing is dropped.",
    "colonynations.gov.outposts.abandon_ask.remove": "Abandoning %1$s sends every citizen home to %2$s. The colony is deleted: its "
                                                     "buildings stay as plain blocks and the huts' inventories drop as items.",
    "colonynations.gov.outposts.abandon_confirm_line": "Confirm: abandon %1$s",
    "colonynations.gov.outposts.abandon_confirm": "Confirm",
    "colonynations.gov.outposts.abandon_expired": "The confirmation for %1$s ran out; press Abandon again.",
    "colonynations.gov.outposts.abandoned": "%1$s is abandoned; its people are going home.",
    "colonynations.gov.outposts.abandon_block.off": "%1$s cannot be abandoned (it is not your faction's outpost).",
    "colonynations.gov.outposts.abandon_block.ruin": "%1$s is already a ruin.",
    "colonynations.gov.outposts.abandon_block.materializing": "%1$s cannot be abandoned while its buildings are being placed.",
    "colonynations.gov.outposts.abandon_block.no_home": "%1$s cannot be abandoned: your faction has no settlement to take its people in.",
    "colonynations.outpost.window.fate_header": "Charter or abandon",
    "colonynations.command.outpost.wall.raised": "%1$s's wall is being raised to %2$s (no fee).",
    "colonynations.command.outpost.wall.refused": "%1$s's wall cannot be raised: %2$s",
    "colonynations.command.outpost.wall.check_started": "%1$s's wall is being checked; damaged pieces will be put back.",
    "colonynations.command.outpost.wall.check_refused": "%1$s's wall cannot be checked (not a real colony, a check is under way, or no "
                                                        "piece stands).",
    # Phase 4 (design 11): the AI site search, admin command `outpost sites <faction> [found]`.
    "colonynations.command.outpost.sites.head": "%1$s: %2$s sites in the rings, %3$s scored (%4$s ms). Best first:",
    "colonynations.command.outpost.sites.row": "chunk %1$s %2$s: score %3$s (resource %4$s %5$s, road link %6$s, border %7$s, "
                                               "defensibility %8$s), %9$s outpost",
    "colonynations.command.outpost.sites.founded": "Founded %1$s (%2$s).",
    "colonynations.command.outpost.sites.not_founded": "No outpost founded: %1$s",
    "colonynations.command.outpost.sites.none": "%1$s does not look for an outpost site: %2$s",
    "colonynations.command.outpost.sites.why.skip_off": "outposts are switched off",
    "colonynations.command.outpost.sites.why.skip_not_ai": "only AI factions choose sites themselves",
    "colonynations.command.outpost.sites.why.skip_ended": "the faction has ended",
    "colonynations.command.outpost.sites.why.skip_no_capital": "it has no capital",
    "colonynations.command.outpost.sites.why.skip_limit": "it holds as many outposts as it may",
    "colonynations.command.outpost.sites.why.skip_funds": "its funds are below 1.5 x the cost of an outpost",
    "colonynations.command.outpost.sites.why.skip_no_home": "none of its simulated settlements can spare 3 settlers",
    "colonynations.command.outpost.sites.why.skip_minor": "it is a minor faction (a Free City), which founds no outposts",
    "colonynations.command.outpost.sites.why.roll": "the day's roll failed",
    "colonynations.command.outpost.sites.why.no_territory": "the territory module has no terrain for its capital's dimension",
    "colonynations.command.outpost.sites.why.no_site": "no site in the rings had enough sampled terrain or passed the filter",
    "colonynations.command.outpost.sites.why.below_threshold": "no site scored 0.40 or more",
    "colonynations.command.outpost.sites.why.refused": "the best sites failed the founding checks (see /colonynations outpost found)",
    "colonynations.command.outpost.sites.why.founded": "an outpost was founded",
    "colonynations.command.outpost.sites.why.unknown": "no search has run",
    "colonynations.command.outpost.wall.damaged": "Last wall check: %1$s damaged pieces; %2$s pieces waiting to be put back.",
}


def form_buildings():
    """outpost_buildings files: the default list, and for a government whose form names special buildings, the default list
    plus those (design 12.1; game rules)."""
    out = dict(OUTPOST_BUILDINGS)
    for gov, f in OUTPOST_FORM_FILES.items():
        if f["buildings"]:
            allowed = [dict(e) for e in OUTPOST_BUILDINGS["default"]["allowed"]]
            allowed += [{"building": b, "role": FORM_BUILDING_ROLES[b], "maxLevel": 3} for b in f["buildings"]]
            out[gov] = {"allowed": allowed}
    return out


def write(data, lang, write_json):
    write_json(os.path.join(data, "outpost_rules", "default.json"), OUTPOST_RULES)
    for gov, d in form_buildings().items():
        write_json(os.path.join(data, "outpost_buildings", gov + ".json"), d)
    for gov, d in OUTPOST_FORM_FILES.items():
        write_json(os.path.join(data, "outpost_forms", gov + ".json"), d)
        lang[f"colonynations.outpost.form.{gov}.note"] = FORM_NOTES[gov]
    for fid, text in FORM_NAMES.items():
        lang[f"colonynations.outpost.form.{fid}"] = text
    for fid, text in FIT_NAMES.items():
        lang[f"colonynations.outpost.fit.{fid}"] = text
    lang.update(FORM_LANG)
    for sid, d in WALL_STYLES.items():
        write_json(os.path.join(data, "wall_styles", sid + ".json"), d)
        lang[f"colonynations.wall_style.{sid}"] = WALL_STYLE_NAMES[sid]
        for lid, name in WALL_LEVEL_OWN_NAMES.get(sid, {}).items():
            lang[f"colonynations.wall_style.{sid}.level.{lid}"] = name
    for lid, text in WALL_LEVEL_NAMES.items():
        lang[f"colonynations.wall.level.{lid}"] = text
    for fid, text in FAILURES.items():
        lang[f"colonynations.outpost.fail.{fid}"] = text
    for pid, text in PURPOSES.items():
        lang[f"colonynations.outpost.purpose.{pid}"] = text
    lang.update(LANG)
