"""Factions module 02 content: settlement roles (Phase 3, docs/factions/design.md section 12) and faction goals with
the goal interaction matrix (Phase 4, design section 13).

Spec 02 section 2 ("Specialization") names the roles: capital, breadbasket, mining town, port, fortress, outpost.
Role numbers are game-balance values chosen for this mod, not historical claims (spec 00 Rule 1 covers history only).

Goals (spec 02 sections 3.2, 3.3, 4.1): a government weight other than 1 is a historical claim ("this model pursued
this aim") and cites its source in BASIS: an anchor of docs/government/historical-basis.md and a source label of that
section (S1, G2, ...). 2.0 = a documented main aim; 1.5 = a documented secondary or partial aim; 0.5 = documented
opposition; 1 (unlisted) = no documented aim found, so the goal is neutral for that government. Every other multiplier
(climate, terrain, culture, traits, personalities, actions, factors, needs) is a game-balance value.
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

G = "basis-goals"
GOALS = {
    "territorial_expansion": dict(
        name="Territorial Expansion", desc="More settlements and wider borders.",
        governments={"military_order_state": 2.0, "sapa_empire": 2.0, "sultanate": 2.0},
        basis={"military_order_state": "basis-military_order_state S1; basis-military_order_state S2",
               "sapa_empire": f"{G} G1", "sultanate": f"{G} G5"},
        climates={"temperate": 1.1, "savanna": 1.1, "frozen": 0.85, "subterranean": 0.85},
        terrain={"plains": 1.2, "mountain": 0.9, "island": 0.8},
        cultures={"valeborn": 1.1},
        govTraits={"expansionist": 1.4, "militaristic": 1.2, "isolationist": 0.6},
        leaderTraits={"ambitious": 1.3, "brave": 1.1, "cautious": 0.85},
        personalities={"expansionist": 1.4, "proud": 1.1, "peaceful": 0.8, "isolationist": 0.6},
        actions={"found_settlement": 1.5, "build_road": 1.2},
        factors={"expansion": 1.5, "peace": 0.8},
        needs={"housing": 1.3, "defense": 1.1}),
    "maritime_commerce": dict(
        name="Maritime Commerce", desc="Ports, sea routes and trade treaties.",
        governments={"merchant_republic": 2.0, "jarldom": 1.5, "shogunate": 0.5},
        basis={"merchant_republic": "basis-merchant_republic S5", "jarldom": f"{G} G2",
               "shogunate": "basis-shogunate S5"},
        climates={"maritime": 1.3, "tropical": 1.05, "arid": 0.9, "frozen": 0.85, "subterranean": 0.7},
        terrain={"coastal": 1.5, "island": 1.4, "riverine": 1.15, "inland": 0.75},
        cultures={"sunreach": 1.15, "jadecourt": 1.1},
        govTraits={"mercantile": 1.4, "seafaring": 1.4, "isolationist": 0.5},
        leaderTraits={"greedy": 1.15, "cunning": 1.1, "paranoid": 0.85},
        personalities={"mercantile": 1.4, "opportunistic": 1.1, "isolationist": 0.6},
        actions={"propose_trade": 1.6, "build_road": 1.1, "found_settlement": 1.1},
        factors={"trade": 1.6},
        needs={"production": 1.2}),
    "raiding_and_tribute": dict(
        name="Raiding and Tribute", desc="Raids and tribute from weaker neighbours.",
        governments={"jarldom": 2.0, "clan_chiefdom": 1.5},
        basis={"jarldom": f"basis-jarldom S7; {G} G2", "clan_chiefdom": "basis-clan_chiefdom S4"},
        climates={"cold": 1.1, "frozen": 1.1},
        terrain={"coastal": 1.15, "plains": 0.9},
        cultures={"northfolk": 1.15},
        govTraits={"militaristic": 1.3, "hardy": 1.1, "honor_bound": 0.85, "tolerant": 0.8},
        leaderTraits={"cruel": 1.25, "brave": 1.15, "greedy": 1.15, "generous": 0.85, "honorable": 0.8},
        personalities={"opportunistic": 1.25, "proud": 1.1, "peaceful": 0.5},
        actions={"raid": 2.0, "demand_tribute": 1.5, "propose_trade": 0.8},
        factors={"security": 1.1, "peace": 0.7},
        needs={"defense": 1.3}),
    "monumental_legacy": dict(
        name="Monumental Legacy", desc="Great works and monuments that raise Legitimacy.",
        governments={"pharaonic_throne": 2.0, "holy_lordship": 1.5},
        basis={"pharaonic_throne": "basis-pharaonic_throne S1; basis-pharaonic_throne S2",
               "holy_lordship": "basis-holy_lordship S5"},
        climates={"arid": 1.1},
        terrain={"desert": 1.1, "riverine": 1.1},
        cultures={"stonehold": 1.1, "sunreach": 1.1},
        govTraits={"grandiose": 1.5, "pious": 1.15, "frugal": 0.7},
        leaderTraits={"ambitious": 1.2, "pious_leader": 1.1},
        personalities={"proud": 1.3, "pious": 1.1},
        actions={"found_settlement": 0.85},
        factors={"prestige": 1.5},
        needs={"prestige": 1.6, "production": 1.1}),
    "faith_propagation": dict(
        name="Faith Propagation", desc="Spreading the faith by missions or conquest.",
        governments={"military_order_state": 2.0, "ecclesiastical_principality": 1.5},
        basis={"military_order_state": "basis-military_order_state S3", "ecclesiastical_principality": f"{G} G6"},
        climates={},
        terrain={},
        cultures={},
        govTraits={"pious": 1.5, "tolerant": 0.6},
        leaderTraits={"pious_leader": 1.4, "charismatic": 1.1},
        personalities={"pious": 1.4, "scholarly": 0.9},
        actions={"send_missionaries": 2.0, "found_settlement": 1.1},
        factors={"faith": 1.6},
        needs={"prestige": 1.2}),
    "self_sufficient_seclusion": dict(
        name="Self-Sufficient Seclusion", desc="Internal order, closed borders and few treaties.",
        governments={"shogunate": 2.0},
        basis={"shogunate": "basis-shogunate S5"},
        climates={"subterranean": 1.2, "highland": 1.1},
        terrain={"island": 1.3, "mountain": 1.15, "inland": 1.05},
        cultures={"jadecourt": 1.1, "stonehold": 1.1},
        govTraits={"isolationist": 1.6, "bureaucratic": 1.1, "mercantile": 0.6, "expansionist": 0.6},
        leaderTraits={"paranoid": 1.3, "cautious": 1.2, "ambitious": 0.85},
        personalities={"isolationist": 1.6, "mercantile": 0.6, "expansionist": 0.6},
        actions={"propose_trade": 0.4, "found_settlement": 0.7},
        factors={"independence": 1.6, "trade": 0.6, "expansion": 0.6},
        needs={"food": 1.2, "production": 1.1, "defense": 1.2}),
    "mineral_wealth": dict(
        name="Mineral Wealth", desc="Mines, mints and a full treasury.",
        governments={"mining_free_town": 2.0, "polis": 1.5},
        basis={"mining_free_town": "basis-mining_free_town S1; basis-mining_free_town S3", "polis": "basis-polis S7"},
        climates={"highland": 1.25, "subterranean": 1.25},
        terrain={"mountain": 1.4},
        cultures={"stonehold": 1.3},
        govTraits={"industrious": 1.3, "mercantile": 1.1},
        leaderTraits={"greedy": 1.2},
        personalities={"mercantile": 1.1},
        actions={"propose_trade": 1.2, "found_settlement": 1.1},
        factors={"trade": 1.3},
        needs={"production": 1.5}),
    "hegemony": dict(
        name="Hegemony", desc="Overlordship of neighbours through vassals and fealty.",
        governments={"monarchy": 2.0, "holy_lordship": 1.5, "sultanate": 1.5, "polis": 1.5},
        basis={"monarchy": f"basis-monarchy S4; {G} G3", "holy_lordship": f"{G} G8", "sultanate": f"{G} G4",
               "polis": f"{G} G7"},
        climates={},
        terrain={"plains": 1.1},
        cultures={"valeborn": 1.1},
        govTraits={"militaristic": 1.15, "bureaucratic": 1.1, "expansionist": 1.1, "isolationist": 0.6},
        leaderTraits={"ambitious": 1.3, "charismatic": 1.15, "cunning": 1.1, "cautious": 0.85},
        personalities={"proud": 1.3, "expansionist": 1.1, "peaceful": 0.85, "isolationist": 0.6},
        actions={"demand_tribute": 1.6, "found_settlement": 1.1},
        factors={"security": 1.3, "prestige": 1.2, "independence": 0.8},
        needs={"defense": 1.2, "prestige": 1.1}),
    "homeland_defense": dict(
        name="Homeland Defense", desc="Fortified home ground and loyal kin.",
        governments={"clan_chiefdom": 2.0},
        basis={"clan_chiefdom": f"{G} G9; basis-clan_chiefdom S4"},
        climates={"highland": 1.15, "cold": 1.1},
        terrain={"forest": 1.2, "mountain": 1.2, "inland": 1.2},
        cultures={"northfolk": 1.1, "stonehold": 1.1},
        govTraits={"hardy": 1.3, "honor_bound": 1.15, "militaristic": 1.1, "expansionist": 0.7},
        leaderTraits={"cautious": 1.25, "paranoid": 1.15, "brave": 1.1, "ambitious": 0.85},
        personalities={"isolationist": 1.2, "peaceful": 1.15, "expansionist": 0.7},
        actions={"found_settlement": 0.8, "raid": 0.8},
        factors={"security": 1.5, "peace": 1.2, "expansion": 0.6},
        needs={"defense": 1.8}),
    "civic_prestige": dict(
        name="Civic Prestige", desc="Learning, culture, festivals and elected leaders.",
        governments={"polis": 2.0, "merchant_republic": 1.5},
        basis={"polis": "basis-polis S1; basis-polis S2; basis-polis S4", "merchant_republic": "basis-merchant_republic S1"},
        climates={"temperate": 1.05, "maritime": 1.05},
        terrain={},
        cultures={"jadecourt": 1.1},
        govTraits={"enlightened": 1.5, "tolerant": 1.2, "militaristic": 0.9, "corrupt": 0.8},
        leaderTraits={"wise": 1.3, "charismatic": 1.15, "cruel": 0.8},
        personalities={"scholarly": 1.5, "peaceful": 1.1},
        actions={"propose_trade": 1.1, "raid": 0.6},
        factors={"knowledge": 1.6, "prestige": 1.2},
        needs={"prestige": 1.3, "housing": 1.1}),
    "provisioning_and_infrastructure": dict(
        name="Provisioning and Infrastructure", desc="Roads, storehouses and famine relief.",
        governments={"sapa_empire": 2.0, "pharaonic_throne": 1.5},
        basis={"sapa_empire": "basis-sapa_empire S1", "pharaonic_throne": "basis-pharaonic_throne S1; basis-pharaonic_throne S3"},
        climates={"highland": 1.15, "arid": 1.1, "savanna": 1.05},
        terrain={"riverine": 1.15, "mountain": 1.1, "plains": 1.1},
        cultures={"valeborn": 1.15},
        govTraits={"agrarian": 1.4, "bureaucratic": 1.3, "frugal": 1.1, "corrupt": 0.8},
        leaderTraits={"wise": 1.15, "cautious": 1.1, "greedy": 0.85},
        personalities={"peaceful": 1.1},
        actions={"build_road": 1.8},
        factors={"trade": 1.1, "security": 1.1},
        needs={"food": 1.6, "housing": 1.1}),
}

# Goal interaction matrix (spec 02 section 4.2). opinionPerDay and treatyValue are game-balance values; the weight of
# a match is primary 1 x secondary 0.5 (design section 13.5).
INTERACTIONS = {
    "expansion_vs_defense": dict(a="territorial_expansion", b="homeland_defense", kind="conflict", opinionPerDay=-0.3,
                                 treatyValue=-2, desc="Border pressure and war risk"),
    "expansion_vs_expansion": dict(a="territorial_expansion", b="territorial_expansion", kind="conflict",
                                   opinionPerDay=-0.2, treatyValue=-1.5, desc="Both want the same unclaimed land"),
    "raiding_weaker": dict(a="raiding_and_tribute", target="weaker", kind="conflict", opinionPerDay=-0.3,
                           treatyValue=-2, desc="Raids and tribute demands on a weaker neighbour"),
    "faith_other_religion": dict(a="faith_propagation", target="other_religion", kind="friction", opinionPerDay=-0.2,
                                 treatyValue=-1, desc="Missionaries and conversion tension (comes with religions)"),
    "commerce_mineral": dict(a="maritime_commerce", b="mineral_wealth", kind="solution", opinionPerDay=0.25,
                             treatyValue=3, desc="Trade agreements: ore and emeralds for goods"),
    "commerce_vs_commerce": dict(a="maritime_commerce", b="maritime_commerce", kind="competition", opinionPerDay=-0.1,
                                 treatyValue=1, desc="Rivals for the same routes, or partners in a cartel"),
    "seclusion_any": dict(a="self_sufficient_seclusion", target="any", kind="friction", opinionPerDay=0,
                          treatyValue=-3, desc="Few treaties; resists open borders"),
    "monumental_mineral": dict(a="monumental_legacy", b="mineral_wealth", kind="solution", opinionPerDay=0.2,
                               treatyValue=2.5, desc="Stone and ore contracts for great works"),
    "monumental_provisioning": dict(a="monumental_legacy", b="provisioning_and_infrastructure", kind="solution",
                                    opinionPerDay=0.2, treatyValue=2.5, desc="Food and labour contracts for great works"),
    "hegemony_weaker": dict(a="hegemony", target="weaker", kind="conflict", opinionPerDay=-0.15, treatyValue=-1,
                            desc="Demands of fealty from a weaker neighbour"),
    "civic_civic": dict(a="civic_prestige", b="civic_prestige", kind="solution", opinionPerDay=0.25, treatyValue=3,
                        desc="Research exchanges and scholar treaties"),
}

GOAL_LANG = {
    "colonynations.modifier.goals": "Goals",
    "colonynations.goal.none": "None",
    "colonynations.goal_kind.conflict": "Conflict",
    "colonynations.goal_kind.competition": "Competition",
    "colonynations.goal_kind.friction": "Friction",
    "colonynations.goal_kind.solution": "Solution",
    "colonynations.goal_reason.founded": "chosen when the faction was founded",
    "colonynations.goal_reason.review": "chosen at a review of the faction's aims",
    "colonynations.goal_reason.leader": "chosen by a new leader",
    "colonynations.goal_reason.government": "chosen after a change of government",
    "colonynations.goal_reason.capital": "chosen after the capital moved",
    "colonynations.faction.history.goal": "New goals: %1$s, then %2$s",
    "colonynations.faction.history.expanded": "%1$s joined the faction (%2$s)",
    "colonynations.faction.history.raided": "Raided %1$s (%2$s)",
    # Faction panel (spec 02 section 5: goals are revealed gradually through contact)
    "colonynations.panel.goals_both": "Goals: %1$s, then %2$s (%3$s)",
    "colonynations.panel.goals_primary": "Goal: %1$s. Their second goal is not known yet (trust reveals it)",
    "colonynations.panel.goals_hidden": "Goals: not known yet (deal with them to learn more)",
    "colonynations.panel.goals_player": "Goals: a player faction sets its own course",
    "colonynations.panel.goals_none": "Goals: not chosen yet (AI factions choose them at dawn)",
    "colonynations.panel.goals_off": "Goals are switched off in the server config.",
    "colonynations.panel.goal_relation": "Between our goals: %1$s (%2$s)",
    # Admin command /colonynations goals <faction> [review] (design section 13)
    "colonynations.command.goals.header": "%1$s: goals %2$s, then %3$s (%4$s, day %5$s). Capital terrain: %6$s",
    "colonynations.command.goals.score": "  %1$s %2$s = %3$s",
    "colonynations.command.goals.reviewed": "%1$s reviewed its goals: %2$s, then %3$s",
    "colonynations.command.goals.unchanged": "%1$s reviewed its goals and kept them",
    "colonynations.command.goals.off": "Faction goals are switched off in the server config.",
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
    for gid, g in GOALS.items():
        body = {k: g[k] for k in ("governments", "basis", "climates", "terrain", "cultures", "govTraits", "leaderTraits",
                                  "personalities", "actions", "factors", "needs")}
        write_json(os.path.join(data, "goals", gid + ".json"), body)
        lang[f"colonynations.goal.{gid}"] = g["name"]
        lang[f"colonynations.goal.{gid}.desc"] = g["desc"]
    for iid, i in INTERACTIONS.items():
        body = {"a": i["a"], "target": i.get("target", "goal"), "kind": i["kind"], "opinionPerDay": i["opinionPerDay"],
                "treatyValue": i["treatyValue"]}
        if "b" in i:
            body["b"] = i["b"]
        write_json(os.path.join(data, "goal_interactions", iid + ".json"), body)
        lang[f"colonynations.goal_interaction.{iid}"] = i["desc"]
    lang.update(GOAL_LANG)
