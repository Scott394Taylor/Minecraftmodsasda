"""Outposts (Factions module 05, spec 05): outpost_rules and outpost_buildings data and player-facing text.

Every number here is game balance (docs/outposts/design.md sections 3.1 and 3.4); the spec's own headline numbers (3 huts,
8 people, 30 and 12 chunks, one per settlement plus one) live in the server config section `outposts` (design section 14).
The allowed huts are MineColonies' own building ids (api/colony/buildings/ModBuildings.java at tag v1.21.1-1.1.1420,
docs/outposts/ground-truth.md section 8.4). Government lists and forms come in Phase 5b with Historical Basis section 18.
"""
import os

# Phase 1a uses cost, settlers, materials and supply.start; later phases add their sections (design section 14).
OUTPOST_RULES = {
    "cost": {"base": 40, "perChunk": 1.0, "perOutpost": 20},
    # Spec 05 section 4.1: "a garrison and a builder, at minimum". parentKeeps: a simulated parent keeps 5 people.
    "settlers": {"garrison": 2, "builder": 1, "parentKeeps": 5},
    "materials": {"wood": 30, "stone": 20},
    "supply": {"start": 5},
    # Design 3.1 rule 4, D-O11: an alliance, or the founder is the lord of a vassal treaty with the territory's owner.
    "treatiesAllow": ["alliance", "vassal_treaty"],
    # Phase 2a, design 7.1, 7.3, 7.4: wall cell in blocks, tower spacing in cells, blocks read as road for the gate.
    "wallCell": 5,
    "towerSpacing": 8,
    "roadBlocks": ["minecraft:dirt_path"],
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
    "funds": "The cost is %2$s emeralds (a player pays emerald items from their inventory).",
}

PURPOSES = {
    "player": "a player's charter",
    "resource": "a resource site",
    "defense": "defense",
    "unknown": "unknown (rebuilt from an older save)",
}

LANG = {
    "colonynations.faction.history.outpost": "%1$s was founded as an outpost of %2$s",
    "colonynations.command.outpost.off": "Colony Nations is switched off.",
    "colonynations.command.outpost.list": "%1$s holds %2$s outposts (most %3$s):",
    "colonynations.command.outpost.row": "%1$s %2$s at %3$s, %4$s from %5$s: %6$s of %7$s huts, %8$s people",
    "colonynations.command.outpost.not": "%1$s is not an outpost.",
    "colonynations.command.outpost.info": "%1$s, outpost of %2$s from %3$s, founded on day %4$s for %5$s; cost distance %6$s, paid %7$s emeralds",
    "colonynations.command.outpost.huts": "Huts %1$s of %2$s (%3$s); people %4$s of %5$s; %6$s",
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
    # Phase 1b: real outpost colonies (design 5.2, 5.3, 6)
    "colonynations.outpost.status": "%1$s (outpost): %2$s of %3$s buildings, %4$s of %5$s people.",
    "colonynations.outpost.undo.over_cap": "%1$s is a full outpost (%2$s of %3$s buildings): the %4$s was taken down and its hut given back.",
    "colonynations.outpost.undo.not_allowed": "%1$s is an outpost and its government's list has no %2$s: it was taken down and its hut given back.",
    "colonynations.outpost.people_sent": "%1$s keeps at most %2$s people: %3$s went back to %4$s.",
    "colonynations.outpost.people_left": "%1$s keeps at most %2$s people: %3$s left.",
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
}


def write(data, lang, write_json):
    write_json(os.path.join(data, "outpost_rules", "default.json"), OUTPOST_RULES)
    for gov, d in OUTPOST_BUILDINGS.items():
        write_json(os.path.join(data, "outpost_buildings", gov + ".json"), d)
    for fid, text in FAILURES.items():
        lang[f"colonynations.outpost.fail.{fid}"] = text
    for pid, text in PURPOSES.items():
        lang[f"colonynations.outpost.purpose.{pid}"] = text
    lang.update(LANG)
