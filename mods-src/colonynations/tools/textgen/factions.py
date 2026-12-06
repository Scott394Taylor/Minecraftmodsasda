"""Factions module 02, Phase 3 content (docs/factions/design.md section 12): settlement roles.

Spec 02 section 2 ("Specialization") names the roles: capital, breadbasket, mining town, port, fortress, outpost.
The numbers are game-balance values chosen for this mod, not historical claims (spec 00 Rule 1 covers history only).
"""

# match: building type -> weight (score = sum of weight x level); requires: building type -> minimum level;
# bonus: resource -> production multiplier at full connectivity; reinforcement: multiplier on the guards this
# settlement sends to its neighbours (design section 12.6).
ROLES = {
    "capital": dict(name="Capital", desc="Seat of the faction: +10% goods and luxuries.",
                    capitalOnly=True, match={}, requires={}, bonus={"goods": 1.10, "luxury": 1.10}),
    "breadbasket": dict(name="Breadbasket", desc="Farms and herds feed the faction: +15% food.",
                        match={"farmer": 1.0, "fisherman": 0.5, "cowboy": 0.5, "shepherd": 0.5, "chickenherder": 0.5,
                               "swineherder": 0.5},
                        requires={"farmer": 1}, bonus={"food": 1.15}),
    "mining_town": dict(name="Mining town", desc="Mines and masons: +15% stone and ore.",
                        match={"miner": 1.0, "stonemason": 0.5}, requires={"miner": 1}, bonus={"stone": 1.15, "ore": 1.15}),
    "port": dict(name="Port", desc="Fishing and trade by water: +5% food, +10% goods.",
                 match={"fisherman": 1.0, "warehouse": 0.5}, requires={"fisherman": 1}, bonus={"food": 1.05, "goods": 1.10}),
    "fortress": dict(name="Fortress", desc="Guard towers and barracks: sends half again as many guards to its neighbours.",
                     match={"guardtower": 1.0, "barracks": 1.5}, requires={"guardtower": 1}, bonus={}, reinforcement=1.5),
    "outpost": dict(name="Outpost", desc="A small holding far from home (assigned by the Outposts module, spec 05).",
                    assignable=False, match={}, requires={}, bonus={}),
}

LANG = {
    "colonynations.role.none": "No role",
    # Faction history (design section 12)
    "colonynations.faction.history.cut_off": "%1$s was cut off from the capital",
    "colonynations.faction.history.reconnected": "%1$s is connected to the capital again",
    "colonynations.faction.history.road_built": "The road from %1$s to %2$s was finished",
    "colonynations.faction.history.road_cut": "The road from %1$s to %2$s was cut",
    # Faction panel, own faction: the network view (spec 02 section 5.2)
    "colonynations.panel.network_row": "Connectivity %1$s of 100. Role: %2$s. Builds %3$s%% faster from shared knowledge. Reinforcement %4$s defence",
    "colonynations.panel.network_cut_off": "Cut off from the capital for %1$s day(s): no freight, migration, knowledge or role bonus, and the faction loses Stability",
    "colonynations.panel.network_unmeasured": "Connectivity not measured yet (the faction network updates at dawn)",
    "colonynations.panel.network_off": "The faction network is switched off in the server config.",
    "colonynations.panel.role_row": "Role: %1$s",
    "colonynations.panel.routes_header": "Routes",
    "colonynations.panel.route_open": "Road %1$s to %2$s, open since day %3$s",
    "colonynations.panel.route_building": "Road %1$s to %2$s, being built, done on day %3$s",
    "colonynations.panel.route_none": "No faction roads yet. AI factions build them from their capital; roads for player factions come with a later update.",
    "colonynations.panel.stat_network_header": "Faction network (yesterday)",
    "colonynations.panel.stat_roads": "Roads open: %1$s",
    "colonynations.panel.stat_freight": "Freight moved between your settlements: %1$s",
    "colonynations.panel.stat_migrants": "Citizens who moved to a settlement with room: %1$s",
    "colonynations.panel.stat_cut_off": "Settlements cut off from the capital: %1$s",
    "colonynations.panel.stat_knowledge": "Shared knowledge: level %1$s (library, school and university of the best connected settlement)",
    "colonynations.panel.stat_network_none": "The faction network has not run yet; it updates at dawn.",
    "colonynations.panel.stats_note_network": "Freight, migration and roles apply to towns Colony Nations simulates; MineColonies colonies are measured only. Treasury comes with the emerald economy module.",
}


def write(data, lang, write_json):
    import os
    for rid, r in ROLES.items():
        body = {
            "capitalOnly": r.get("capitalOnly", False),
            "assignable": r.get("assignable", True),
            "match": r["match"],
            "requires": r["requires"],
            "bonus": r["bonus"],
        }
        if "reinforcement" in r:
            body["reinforcement"] = r["reinforcement"]
        write_json(os.path.join(data, "settlement_roles", rid + ".json"), body)
        lang[f"colonynations.role.{rid}"] = r["name"]
        lang[f"colonynations.role.{rid}.desc"] = r["desc"]
    lang.update(LANG)
