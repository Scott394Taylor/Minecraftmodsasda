"""Factions module 03 (Territory and Borders), Phase 1: terrain cost rules and expansion drives.

Writes data/colonynations/colonynations/terrain_costs/*.json and expansion_drive/<government>.json, and the lang keys
of the territory commands. Called by gen_content.py; never hand-edit the generated files.

Terrain costs are game balance (spec 03 section 2.1 starting values), not historical claims. Biome tags are NeoForge's
`c:` tags (net/neoforged/neoforge/common/Tags.java, checked in Government Phase 0) plus the matching vanilla
`minecraft:is_*` tags. Modded biomes without these tags fall back to plains (1.0) plus the slope bands.

Expansion drive tiers follow spec 03 section 2.5. Each government's tier cites the Historical Basis appendix
(docs/government/historical-basis.md): `basis-<gov> S<n>`, `basis-goals G<n>` or `basis-expansion E<n>` (section 15).
The strength and reach multipliers of each tier are game balance.
"""
import os

TERRAIN_COSTS = {
    # Water first: an ocean or river biome is water whatever its slope.
    "ocean": dict(type="biome", priority=10, tags=["c:is_ocean", "minecraft:is_ocean", "c:is_deep_ocean", "c:is_shallow_ocean"],
                  cost=20.0, navalCost=6.0, water="ocean"),
    "river": dict(type="biome", priority=20, tags=["c:is_river", "minecraft:is_river"], cost=3.0, water="river"),
    "lake": dict(type="depth", priority=30, minDepth=3, cost=3.0, water="river"),
    "mountain": dict(type="biome", priority=40,
                     tags=["c:is_mountain", "minecraft:is_mountain", "c:is_mountain/peak", "c:is_mountain/slope"],
                     cost=4.0, maxCost=8.0, slopeMin=0.0, slopeFull=1.5),
    "jungle_swamp": dict(type="biome", priority=50, tags=["c:is_jungle", "minecraft:is_jungle", "c:is_swamp"], cost=2.5),
    "desert_badlands": dict(type="biome", priority=60, tags=["c:is_desert", "c:is_badlands", "minecraft:is_badlands"], cost=2.0),
    "hills": dict(type="biome", priority=70, tags=["c:is_hill", "minecraft:is_hill", "c:is_windswept", "c:is_plateau"], cost=2.0),
    "forest": dict(type="biome", priority=80, tags=["c:is_forest", "minecraft:is_forest", "c:is_taiga", "minecraft:is_taiga"],
                   cost=1.5),
    "plains": dict(type="biome", priority=1000, tags=[], cost=1.0),
    # Relief on any land: hills from a rise of 0.3 block per block (about 5 blocks between chunk centres), mountains
    # from 0.6 (about 10 blocks), rising to 8 at 1.5 (24 blocks).
    "slope_hills": dict(type="slope", priority=500, slopeMin=0.3, cost=2.0),
    "slope_mountain": dict(type="slope", priority=510, slopeMin=0.6, cost=4.0, maxCost=8.0, slopeFull=1.5),
    "road": dict(type="road", priority=900, cost=0.5),
}

TERRAIN_NAMES = {
    "ocean": "Ocean", "river": "River", "lake": "Lake", "mountain": "Mountains", "jungle_swamp": "Jungle or swamp",
    "desert_badlands": "Desert or badlands", "hills": "Hills", "forest": "Forest", "plains": "Open land",
}

# Tier multipliers (game balance): strength x S, reach x lambda; founding x the reach within which a newly founded
# settlement joins the faction and the most settlements it holds (Phase 5, spec 03 section 2.5 "how many settlements
# it founds": high "founds settlements often", low tiers "few settlements" / "few new settlements").
TIERS = {
    "high": dict(strength=1.25, reach=1.25, founding=1.25),
    "moderate": dict(strength=1.0, reach=1.0, founding=1.0),
    "low_trade": dict(strength=0.9, reach=0.9, founding=0.8),
    "low_consolidating": dict(strength=1.1, reach=0.75, founding=0.75),
}

# Government -> tier, naval capacity, citations. The tiers are spec 03's table; `note` says what each source documents
# (copied into the Historical Basis appendix, section 15). `partial` marks a tier the sources support only in part.
DRIVES = {
    "military_order_state": dict(tier="high", naval=False, basis=["basis-military_order_state S1", "basis-military_order_state S2",
                                                                   "basis-military_order_state S3"],
                                 note="Conquest of Prussia from 1231-33 and campaigns to Christianize the Prussians"),
    "sapa_empire": dict(tier="high", naval=False, basis=["basis-goals G1", "basis-sapa_empire S4"],
                        note="Pachacuti began the swift, far-ranging expansion of the Inca state (G1); imperial resettlement "
                             "of communities (S4)"),
    "sultanate": dict(tier="high", naval=False, basis=["basis-goals G5", "basis-goals G4"],
                      note="Mehmed II's campaigns after 1453 (G5); vassal and tributary states (G4). Ottoman fleets existed "
                           "(Otranto 1480, G5), but naval capacity here comes only from ports (modules 05 and 08): a "
                           "simplification"),
    "monarchy": dict(tier="moderate", naval=False, basis=["basis-expansion E1", "basis-monarchy S4"],
                     note="Henry II extended Anglo-Norman supremacy in Ireland in 1171 and gained the west of France by "
                          "conquest, diplomacy and marriage, but took homage in Wales 'without conquest' (E1); knight "
                          "service of vassals (S4)"),
    "jarldom": dict(tier="moderate", naval=True, basis=["basis-jarldom S8", "basis-goals G2", "basis-expansion E2", "basis-jarldom S2"],
                    note="Raids (S8); wealth by plunder, tribute and conquest (G2); Norse settlement of Iceland c. 870-930, "
                         "mostly from Norway (E2); the leidang naval levy (S2) gives naval capacity"),
    "holy_lordship": dict(tier="moderate", naval=False, basis=["basis-goals G8", "basis-holy_lordship S5"],
                          note="A few Classic Maya states held sway over others (G8, debated); warfare and captives on Late "
                               "Classic monuments (S5)"),
    "merchant_republic": dict(tier="low_trade", naval=True, basis=["basis-expansion E4", "basis-merchant_republic S4",
                                                                    "basis-merchant_republic S5"], partial=True,
                              note="The Stato da Mar: maritime and overseas possessions (islands such as Crete and Corfu) "
                                   "that served Venice's commerce (E4); the Arsenale (S4) and state galley convoys (S5). "
                                   "Partial: Venice also held a mainland domain in northern Italy (E4)"),
    "polis": dict(tier="low_trade", naval=True, basis=["basis-expansion E3", "basis-polis S7", "basis-goals G7"], partial=True,
                  note="Athenian cleruchies on islands and sea routes (Salamis, Andros, Naxos, Samos, Sestos) (E3); "
                       "Laurion silver paid for 200 triremes (S7). Partial: cleruchies were also 'a regular part of "
                       "Athenian expansion' in the Delian League (E3, G7)"),
    "shogunate": dict(tier="low_consolidating", naval=False, basis=["basis-shogunate S5", "basis-shogunate S7"],
                      note="Seclusion (sakoku) closed the country (S5); Tokugawa mastery of Japan was domestic (S7)"),
    "clan_chiefdom": dict(tier="low_consolidating", naval=False, basis=["basis-goals G9"], partial=True,
                          note="Gaelic lords rebuilt power in forested regions and frontiers were stable by 1400 (G9). "
                               "Partial: the 14th-century Gaelic recovery itself retook land (G9)"),
    "ecclesiastical_principality": dict(tier="low_consolidating", naval=False, basis=["basis-ecclesiastical_principality S1"],
                                        partial=True,
                                        note="Prince-bishops held territory from imperial grants and privileges, 'relatively "
                                             "small' even for Mainz; no conquest described (S1). Partial: Albert of Riga "
                                             "(G6) led a conversion campaign in Livonia"),
    "pharaonic_throne": dict(tier="low_consolidating", naval=False, basis=["basis-pharaonic_throne S3"],
                             note="Old Kingdom: no significant 4th-dynasty sites away from the Memphite area; Nubian "
                                  "campaigns, a settlement at Buhen and expeditions for stone, timber and turquoise (S3)"),
    "mining_free_town": dict(tier="low_consolidating", naval=False, basis=["basis-mining_free_town S1", "basis-mining_free_town S4"],
                             note="One royal mining town (S1) under the royal mining law (S4); no founding of other "
                                  "settlements documented in these sources"),
}

LANG = {
    "colonynations.command.territory.off": "Territory is switched off in the server config (territory.enabled).",
    "colonynations.command.territory.here": "Chunk %1$s, %2$s: %3$s.",
    "colonynations.command.territory.held": "held by %1$s (influence %2$s)",
    "colonynations.command.territory.unheld": "held by nobody",
    "colonynations.command.territory.runner": "Runner-up: %1$s (influence %2$s)%3$s.",
    "colonynations.command.territory.contested": ", contested",
    "colonynations.command.territory.pending": "%1$s has led by the margin for %2$s of %3$s evaluations.",
    "colonynations.command.territory.terrain": "Terrain: %1$s, cost %2$s, slope %3$s (%4$s).",
    "colonynations.command.territory.unsampled": "Terrain: not sampled yet.",
    "colonynations.command.territory.estimated": "generator estimate",
    "colonynations.command.territory.real": "generated chunk",
    "colonynations.command.territory.claim": "Claimed by MineColonies colony %1$s.",
    "colonynations.command.territory.stats": "Territory in %1$s: %2$s factions, %3$s chunks held, %4$s contested. Terrain "
                                             "sampled %5$s (%6$s real). Queued %7$s. Work %8$s ms in all; sampling %9$s ms "
                                             "for %10$s samples; %11$s evaluations.",
    "colonynations.command.territory.thread": "Terrain thread: %1$s chunks estimated, %2$s ms each on average; %3$s waiting "
                                              "now, %4$s handed over in all, %5$s slices only waited; %6$s errors.",
    "colonynations.command.territory.thread_off": "Terrain thread: not running (config territory.estimateThread off, or it "
                                                  "failed); unloaded chunks are estimated inside the slice.",
    "colonynations.command.territory.faction": "%1$s: %2$s chunks, %3$s sources, strongest %4$s, reach %5$s, naval %6$s, "
                                               "drive %7$s (modifier %8$s, founding reach %9$s).",
    "colonynations.command.territory.recompute": "Recomputing all territory in %1$s, a slice per tick.",
    "colonynations.command.territory.unknown": "No territory for %1$s in this dimension.",
    # Phase 4: border adjacency (design section 10)
    "colonynations.command.territory.no_neighbours": "%1$s shares no border and no contested land with any faction.",
    "colonynations.command.territory.neighbour": "%1$s: border %2$s chunk edges; %1$s contests %3$s chunks of this faction, this "
                                                 "faction contests %4$s of theirs; capital distance %5$s; crossings %6$s a day; "
                                                 "proximity %7$s; border opinion %8$s.",
    "colonynations.command.territory.adjacency_stats": "Border disputes so far %1$s; capital searches %2$s (%3$s ms).",
    "colonynations.ledger.border_dispute": "Border dispute: %1$s pressed into land of %2$s (%3$s contested chunks)",
    "colonynations.modifier.border": "Shared border",
    # Phase 2: the layer on the maps (spec 03 section 3.2 hover tooltip), keys, the schematic map
    "colonynations.territory.tooltip.faction": "%1$s (%2$s)",
    "colonynations.territory.tooltip.relation": "Relation: %1$s",
    "colonynations.territory.tooltip.own": "your faction",
    "colonynations.territory.tooltip.no_faction": "you have no faction",
    "colonynations.territory.tooltip.nearest": "Nearest settlement: %1$s",
    "colonynations.territory.tooltip.nearest_approx": "Nearest settlement: %1$s (location approximate)",
    "colonynations.territory.tooltip.contested": "Contested with %1$s",
    "colonynations.territory.layer_on": "Territory layer shown",
    "colonynations.territory.layer_off": "Territory layer hidden",
    "colonynations.territory.map.title": "Territory",
    "colonynations.territory.map.hint": "Drag to move, mouse wheel to zoom, R to centre on you, %1$s or Esc to close",
    "colonynations.territory.map.empty": "No territory known here yet. The server decides whose land you see: by default your own "
                                         "faction's and that of factions you have met.",
    "colonynations.territory.map.approx": "~ marks a settlement whose location is approximate",
    "colonynations.territory.map.legend_more": "and %1$s more",
    # Phase 3: the "You are entering [Faction]" toast (spec 03 section 3.5)
    "colonynations.territory.toast.title": "You are entering",
    "colonynations.territory.toast.line": "%1$s (%2$s)",
    # Scott 2026-12-08: the expansion border (docs/territory/expansion-border.md)
    "colonynations.territory.border.refused": "Outside %1$s's expansion border: the nearest holding, %2$s, allows a new "
                                              "settlement within %3$s blocks; this spot is %4$s blocks away.",
    "colonynations.territory.border.returned": "The Town Hall was taken up again and given back to you.",
    "key.colonynations.territory_layer": "Territory layer on or off",
    "key.colonynations.territory_map": "Territory map",
    **{f"colonynations.terrain.{k}": v for k, v in TERRAIN_NAMES.items()},
    **{f"colonynations.expansion.{k}": v for k, v in {
        "high": "High", "moderate": "Moderate", "low_trade": "Low (trade)", "low_consolidating": "Low (consolidating)"}.items()},
}


def write(data, lang, write_json):
    for tid, t in TERRAIN_COSTS.items():
        body = {k: v for k, v in t.items()}
        body.setdefault("tags", [])
        write_json(os.path.join(data, "terrain_costs", tid + ".json"), body)
    for gov, d in DRIVES.items():
        tier = TIERS[d["tier"]]
        body = dict(tier=d["tier"], strength=tier["strength"], reach=tier["reach"], founding=tier["founding"], naval=d["naval"],
                    basis=d["basis"])
        if d.get("unverified"):
            body["unverified"] = True
        write_json(os.path.join(data, "expansion_drive", gov + ".json"), body)
    lang.update(LANG)
