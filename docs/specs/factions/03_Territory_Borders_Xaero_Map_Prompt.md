# TERRITORY BORDERS ON XAERO'S WORLD MAP — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> I want to add a feature that incorporates Xaeros World map to create borders surrounding settlements and land for a faction. These borders should be algorithmically calculated to simulate realistic border metrics with geographic features like mountains and oceans factoring into the size and expansion of borders. Depending on government type, some factions will seek to expand their factions' borders while others may not create many settlements. These borders should be visible on the map in a similar way the FTB's claimed chunks visually works.

> Border adjacency should influence faction relations and

**Note on the second line:** the source document ends mid-sentence here. This prompt reads it as "border adjacency should influence faction relations and the likelihood of conflict, trade, and religious spread" (section 4). The author should confirm or complete it.

**How this prompt applies the brief:**
- **"Xaero's World Map... borders surrounding settlements and land"** → Faction Territory drawn as a map layer (section 3).
- **"Algorithmically calculated... realistic... mountains and oceans"** → the cost-distance influence algorithm (section 2), with terrain costs that make borders follow coasts, rivers, and ridgelines.
- **"Some factions expand, others may not create many settlements"** → expansion drive by government (section 2.5).
- **"Similar to FTB's claimed chunks"** → a chunk-grid overlay with a translucent faction-colored fill and a solid outline on the territory edge (section 3.2).
- **"Border adjacency"** → adjacency metrics feeding relations, Balance of Power threat, trade, and religion (section 4).

# PROJECT-WIDE RULES
These rules are repeated from 00_Shared_Project_Rules.md so this prompt stands alone. If they ever disagree, 00 wins. Rule 1 outranks everything else in this prompt.

## RULE 1 — HISTORICAL ACCURACY IS MANDATORY

This is the top rule of the project. It outranks convenience, balance shortcuts, and content defaults.

### What is fictional and what is historical
- **Fictional:** faction names, rulers, settlements, and individual characters.
- **Historical:** every government, institution, office, title, law, tax, labor system, economic practice, religious tradition and custom, architectural form, and military practice. Each one is modeled on a documented historical society in a stated period.

### One model, one period
- Attach an institution only to a government whose historical model documents it in that period.
- Never transplant institutions between cultures or periods. Examples:
  - Jizya belongs only to Islamic states.
  - The ransom culture of the Hundred Years' War belongs to late-medieval Western Europe.
  - New Kingdom Egyptian practices do not belong to an Old Kingdom model unless the departure is labeled.

### Harsh institutions are included where documented
- This includes war captives put to labor, taxes on religious minorities, conversion through conquest, and forced levies.
- Model them as history, not endorsement:
  - Include their documented **costs**: unrest, flight, revolt, and diplomatic penalties.
  - Include their documented **exits**: ransom, prisoner exchange, manumission, and integration.

### Sources
- Cite every historical claim in a **Historical Basis appendix**. Use scholarly works, museum or university publications, or reputable encyclopedias.
- Anything not yet cited is labeled `UNVERIFIED` until checked. Correct or remove anything that fails verification.
- Label every simplification or fantasy departure as such. Never present an invention as history.

### Presentation limits
These govern how history is shown, not whether it is shown.
- No graphic depiction of violence, abuse, or punishment.
- **People are never items.** No captive or person appears as a trade good, item stack, or market listing. Ransom and prisoner exchange happen only through diplomacy.
- Captive or unfree status excludes a citizen from courtship, romance, and marriage mechanics.
- Rites that involve killing (for example, documented human sacrifice) are recorded in the in-game codex and the Historical Basis appendix, but NPCs never perform them.
- Real deities and holy figures never appear as in-game characters or entities. No scripture text is reproduced.
- No religious tradition is mocked or ranked as truer or better. Benefits and drawbacks come from documented institutions and practices, and every tradition gets both.
- The Relationship module's romance rules (adults only, non-explicit) apply in every module.

## RULE 2 — VERIFY THE CODE, TOO
- Never invent class names, methods, fields, events, registry keys, or config keys for MineColonies, Structurize, BlockUI, Domum Ornamentum, NeoForge, Xaero's maps, or any other mod.
- Anything you reference must be verified in source (with file path) or labeled `UNVERIFIED` with a fallback.

## RULE 3 — ADDON ARCHITECTURE
- Build addons, not forks.
- Use public APIs and events first. Keep every Mixin minimal, listed, and justified.
- If an injection fails, disable that feature, log once, and keep the game running.
- MineColonies' own CurseForge page names several addons as modifying it "recklessly." Never earn that label.

## RULE 4 — PLATFORM
- Minecraft 1.21.1, NeoForge, and one pinned MineColonies release (state the exact version).
- MineColonies requires Structurize, MultiPiston, BlockUI, and Domum Ornamentum.
- Read installed style packs at runtime. Never hard-code which style packs exist.

## RULE 5 — SERVER AUTHORITY AND PERFORMANCE
- All simulation runs server-side. Clients receive only what UI needs.
- Heavy work runs on time-sliced schedulers with stated per-tick budgets, measured with the NeoForge profiler.
- No chunk is force-loaded by default.

## RULE 6 — SAVE SAFETY
- All data is namespaced, versioned, and migratable.
- Removing an addon must not corrupt player colonies or delete items.

## RULE 7 — DATA-DRIVEN AND LOCALIZED
- Content (governments, religions, buildings, events, goals, dialogue) lives in datapack JSON.
- All player-facing text uses translation keys.

## RULE 8 — EVERYTHING TOGGLEABLE
- Every system can be disabled in server config, and its key numbers are configurable.

## RULE 9 — CHOICES HAVE WEIGHT
- Every player or AI decision carries at least one benefit and one cost.
- A datapack validator logs any choice that breaks this rule.

## RULE 10 — SHOW THE MATH
- Every formula is written out, explained, and shown with a worked example.

## RULE 11 — DON'T GUESS DECISIONS
- Report every `UNVERIFIED` item and every open design question in a risk register.
- Use the stated default for open decisions, and flag it.

---

## SHARED TERMINOLOGY

| Term | Meaning |
| --- | --- |
| **Faction** | A political entity, AI or player, with a leader, government, culture, religion, capital, settlements, outposts, territory, emerald treasury, and Balance of Power. Replaces "nation" in earlier prompts. |
| **Faction leader** | The ruler of the faction. Lives in and works from the capital's Town Hall. |
| **Settlement** | Any MineColonies colony belonging to a faction. Tiers: Hamlet → Village → Town → City. |
| **Capital** | The settlement that hosts the faction leader. Most advanced and most populous. Has core buildings. |
| **Outpost** | A walled forward settlement limited to 3 buildings. |
| **Territory** | A faction's political borders, computed from its settlements and geography. Separate from MineColonies' chunk-claim protection. |
| **Balance of Power (BoP)** | A faction's computed strength across military, diplomacy, and economics. |
| **Emeralds** | The main currency between factions. |

## MODULE MAP

| Module | Prompt file | Notes |
| --- | --- | --- |
| Smarter Citizens (pathing, hazards, decisions) | First prompt in this project (delivered in chat) | Utility AI and autonomy levels used by other modules |
| Relationship System | MineColonies_Relationship_System_Subagent_Prompt.md | Families, marriage, Loyalty, dialogue |
| Factions core (formerly NPC Nations and Diplomacy) | MineColonies_NPC_Nations_and_Diplomacy_Subagent_Prompt.md | AI settlements, diplomacy, trade, joint projects |
| Logistics Redesign | MineColonies_Logistics_Redesign_Subagent_Prompt.md | Dispatcher, freight, depots |
| Government v2 | 01_Government_System_Subagent_Prompt_v2.md | Supersedes the earlier Government prompt |
| Factions and Faction Panel | 02_Factions_and_Faction_Panel_Prompt.md | |
| Territory Borders on Xaero's World Map | 03_Territory_Borders_Xaero_Map_Prompt.md | |
| Balance of Power | 04_Balance_of_Power_Prompt.md | |
| Outposts | 05_Outposts_Prompt.md | |
| Emerald Economy and Citizen Trade | 06_Emerald_Economy_Prompt.md | |
| Religion | 07_Religion_System_Prompt.md | |
| Capital Settlements and Core Buildings | 08_Capital_Settlements_Prompt.md | |

### Precedence between prompts
- Rule 1 overrides everything.
- On its own topic, a numbered prompt (01–08) overrides the older prompts. Specifically:
  - 01 supersedes the earlier Government prompt.
  - 02 renames "nation" to "faction" and replaces the Nations prompt's default of not grouping a player's colonies.
  - 06 replaces the Nations prompt's currency default with emeralds.
  - 07 replaces the earlier Government prompt's rule that faiths are fictional.
  - 08 owns all capital rules.

## KEYBIND REGISTRY
Every module that adds a keybind must check for conflicts with MineColonies, Xaero's Minimap and World Map, FTB mods, and the existing map addons for MineColonies.
- Known conflict: the "Xaero's World Map x MineColonies" addon uses **K** (claims) and **J** (building icons). The Relationship prompt's Journal default of **J** must change.
- Pick defaults that are unbound in that set and list them in one shared registry in the Factions core module.

---

# ROLE
You are a senior Minecraft mod engineer (NeoForge, MineColonies, client map rendering) with experience in computational geography: cost-distance analysis, multi-source Dijkstra on grids, and Voronoi-style partitions. You will build **Faction Territory**: political borders computed from settlements and terrain, drawn on Xaero's World Map and Minimap.

# RELATIONSHIP TO OTHER MODULES
- **02 Factions:** owns factions and settlements. This module adds territory.
- **04 Balance of Power:** uses adjacency and proximity as threat inputs.
- **05 Outposts:** outposts project territory forward.
- **07 Religion:** spreads across shared borders.
- **01 Government v2:** border disputes become grievances and casus belli.
- **Factions core:** border-dispute events.

# VERIFIED CONTEXT
- **MineColonies claims are separate from political territory.**
  - Colonies claim 16×16 chunks around the Town Hall; huts extend claims by type and level.
  - The `maxColonySize` config caps claims at a default radius of 20 chunks.
  - Claimed chunks are protected from other players.
  - **This module never changes colony claims or protection.** Faction territory is a separate political layer.
  - Source: [Colony Border System](https://minecolonies.com/wiki/systems/border).
- **Proof that colony overlays on Xaero's maps work on 1.21.1 NeoForge:**
  - **"Xaero's World Map x MineColonies":**
    - Shades claimed chunks, with a thick border around each colony's outer edge.
    - Adds building icons and hover details.
    - Optional minimap support; toggle keys **K** (claims) and **J** (icons).
    - An optional server part shares colonies you haven't visited.
    - Tested with MineColonies 1.1.1403, Xaero's World Map 1.47.0, and Xaero's Minimap 26.6.0 ([listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)).
  - **"MapColonies":**
    - Draws colony claims on both Xaero maps in the colony's team color.
    - The server sends borders and buildings so all members see the same map.
    - Opacity, outline style, and colors are configurable ([listing](https://www.modpackindex.com/mod/232608/mapcolonies-minecolonies-addon-for-xaeros-minimap)).
  - **Open Parties and Claims:**
    - Integrates claims with Xaero's Minimap and World Map.
    - Its API lets other mods work with chunk claims on server and client.
    - If FTB Teams supplies party colors, a party's claims use the party color ([Modrinth](https://modrinth.com/mod/open-parties-and-claims)).
- **FTB Chunks:** claims chunks by clicking them on its map GUI ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/ftb-chunks-forge)). Its exact claim rendering was not confirmed from documentation. Study it in game and match the look the author references: tinted chunks in the team's color with a clear outline at the edge.

# PHASE 0 — GROUND TRUTH
1. **Xaero's World Map and Minimap APIs for drawing chunk overlays** (the highlighter mechanism the addons above use). Give versions, class paths, and whether the API is public and stable.
2. **How the two MineColonies map addons and Open Parties and Claims register their layers,** so faction territory can sit beneath colony claims without conflicts.
3. **How to read terrain for chunks that are not loaded,** without generating or loading them:
   - Biome lookup from the biome source.
   - Height estimates from the chunk generator.
   - Whether already-generated chunks expose heightmaps cheaply.
4. **Biome tags for water bodies, rivers, mountains, and forests.**
5. **The server-to-client sync patterns** the MineColonies map addons use.

# HARD CONSTRAINTS
- **Xaero's maps are soft dependencies.**
  - Without them, territory still computes and drives gameplay.
  - The Faction panel shows a built-in schematic map instead.
- **Never generate or force-load chunks to compute territory.**
  - Use generator estimates for unexplored chunks.
  - Refine them with real data once chunks are generated.
- **Performance:**
  - Incremental recomputation, time-sliced.
  - Target under 1 ms per tick average with 20 factions and 60 settlements.
  - Full recompute only on admin command.

# 1. TERRITORY MODEL
- **Grid:** territory is owned per chunk (16×16), matching MineColonies claims and FTB-style display.
- **Per-chunk state:**
  - Owner faction (or none).
  - Influence value of the owner and of the runner-up.
  - Contested flag.
  - Terrain cost.
- **Relation to colony claims:**
  - Colony-claimed chunks are always inside their faction's territory, so claims and territory never disagree.
  - Territory extends beyond claims to model political control of the surrounding land.

# 2. BORDER ALGORITHM

## 2.1 Terrain cost per chunk
| Terrain | Cost multiplier (starting values; tune in playtest) | Rationale |
| --- | --- | --- |
| Plains, savanna, meadow | 1.0 | Easy to travel and settle |
| Forest | 1.5 | Slower travel |
| Jungle, swamp | 2.5 | Hard travel |
| Desert, badlands | 2.0 | Sparse resources |
| Hills | 2.0 | Moderate relief |
| Mountains (high relief or steep slope) | 4.0 to 8.0, scaled by slope | Natural barrier; borders follow ridgelines |
| River | 3.0 to cross | Natural boundary |
| Ocean or deep water | 20.0, or impassable unless the faction has naval capacity | Coasts become borders |
| Road built by the faction | 0.5 | Roads extend control |

- **Slope:** computed from height differences between neighboring chunks (generator estimate, refined by real heightmaps).
- **Naval capacity:** factions with a port, harbor, or a Seafaring trait cross water at reduced cost (for example, 6.0). This lets coastal factions hold islands and opposite shores.

## 2.2 Influence sources
Every settlement and outpost projects influence.
- **Strength:** S = base by tier (Hamlet, Village, Town, City, Capital) × (1 + population factor) × government expansion drive (section 2.5) × Stability factor.
- **Outposts:** fixed smaller strength with a long reach along roads (05).
- **Core buildings:** some raise their capital's strength (08).

## 2.3 Propagation
- Run a **multi-source Dijkstra** over the chunk grid. Each faction's sources expand by accumulated terrain cost.
- **Influence at a chunk:** I = S × exp(−D / λ), where D is the accumulated cost distance from the source and λ is the reach scale. Take the maximum over a faction's sources, or a soft sum; justify the choice.
- **Ownership:** a chunk belongs to the faction with the highest influence, if it exceeds a minimum threshold.
- **Contested chunks:** if the top two factions are within a margin (for example, 15%), the chunk is contested.
- **Cap:** the search stops at a maximum radius per source, which bounds the work.
- **Worked example to include:** two settlements of equal strength separated by a mountain range. Show the border landing on the ridge, not at the geometric midpoint.

## 2.4 Realism passes
- **Smoothing:**
  - A majority filter removes single-chunk spikes and holes.
  - Natural barriers are never smoothed across.
- **Enclaves:** an enclave survives only if it holds a settlement or outpost. Otherwise it is absorbed.
- **Hysteresis:** a chunk changes owner only when the challenger exceeds the holder by a margin for several evaluations. This prevents border flicker.
- **Rivers and coasts:** where a border runs near one, snap it to the water line.

## 2.5 Expansion drive by government
Government type sets how hard a faction pushes its borders and how many settlements it founds.

| Expansion behavior | Governments (`UNVERIFIED` until each is sourced in the Historical Basis appendix) | Effect |
| --- | --- | --- |
| High | Military Order State, Sapa Empire, Sultanate | Higher influence multiplier; founds settlements and outposts often; claims contested land |
| Moderate | Monarchy, Jarldom (coastal raiding range), Holy Lordship | Grows steadily; contests borders when strong |
| Low (trade-focused) | Merchant Republic, Polis | Few settlements; ports and trading posts on coasts |
| Low (consolidating) | Shogunate, Clan Chiefdom, Ecclesiastical Principality, Pharaonic Throne, Mining Free Town | Few new settlements; dense home territory |

- **Modifiers:** the faction's goal (02), leader traits (for example, Ambitious), and Balance of Power (04) adjust the drive.
- **Historical accuracy (Rule 1):** each government's tier must cite documented expansion behavior of its model.

## 2.6 Recompute triggers
Recompute locally (only affected regions) when:
- A settlement is founded, upgraded, or lost.
- An outpost is founded or lost.
- A road is built or cut.
- Stability crosses a threshold.
- A war ends with a transfer.

# 3. MAP DISPLAY

## 3.1 Layers
| Layer | Shows | Toggle |
| --- | --- | --- |
| Faction territory | Translucent fill in the faction color; solid outline on the outer edge | Own keybind (not K or J); config |
| Contested chunks | Hatched or alternating stripes in both factions' colors | Config |
| Settlement and outpost markers | Icon by type (capital crown, settlement, walled outpost), labeled | Config |
| Colony claims | Left to existing addons if installed; otherwise optional basic claim layer | Config |

- **Draw order:** faction territory sits beneath colony claims so both stay readable.

## 3.2 FTB-style look
- **Fill:** each owned chunk is filled with the faction color at the configured opacity (default about 30%).
- **Outline:** a solid outline in the faction color (default 2 px at standard zoom) along every edge between this faction's chunk and a chunk it does not own.
- **Zoom:**
  - The outline stays visible when zoomed out.
  - Fill opacity fades at extreme zoom-out so terrain stays readable.
- **Hover tooltip:**
  - Faction name and government.
  - Nearest settlement.
  - "Contested with X" when contested.
  - Your relation with the faction.

## 3.3 Visibility (fog of war)
| Mode | What players see |
| --- | --- |
| Known factions only (default) | Territory of factions you have met; unmet territory is hidden |
| Explored only | Territory only in chunks you have explored |
| Everything | Full world (for admins and creative play) |

## 3.4 Sync
- **The server owns territory.** Clients receive compressed region snapshots (for example, run-length encoded per 32×32-chunk region), followed by deltas.
- **Bandwidth budget:** no more than X KB per second per player in steady state. State the figure and measure it.

## 3.5 Minimap
- When Xaero's Minimap is installed, show the same layer at minimap scale.
- Show a "You are entering [Faction]" toast on crossing a border (config).

# 4. BORDER ADJACENCY
Adjacency is measured between every pair of factions that share a border or are close.

| Metric | Definition |
| --- | --- |
| Shared border length | Number of chunk edges between the two territories |
| Contested area | Number of contested chunks between them |
| Capital proximity | Cost distance between their capitals |
| Outpost pressure | Enemy outposts within N chunks of your border |
| Crossing traffic | Caravans, missionaries, and citizens crossing per day |

## 4.1 Effects (completing the author's unfinished sentence; confirm)
- **Relations:**
  - Long shared borders and contested chunks add daily Opinion drift (negative by default, positive under Open Borders or Alliance).
  - Contested chunks generate Border Dispute events (Factions core).
- **Threat:** adjacency is the "geographic proximity" input to Balance of Power threat (04).
- **Conflict:** border disputes and outpost pressure create grievances and casus belli (01).
- **Cooperation:** adjacency makes trade cheaper and joint projects (roads, bridges, border markets) more valuable.
- **Religion:** the Religion module spreads faith across shared borders by contact (07).
- Write out the formula for adjacency's Opinion drift and threat contribution, with a worked example.

# DATA, NETWORKING, PERSISTENCE
- **Per-dimension territory store:** owner and influence per chunk in region files, versioned.
- **Terrain cost cache per chunk:** marks whether the value is estimated or real.
- **Datapack:** `terrain_costs/` (biome tags and slope bands to multipliers) and `expansion_drive/` (government to tier).

# PUBLIC API
- **Query:** owner of a chunk, a faction's territory, adjacency between factions, contested chunks.
- **Register:** terrain cost providers (for modded biomes) and influence sources.
- **NeoForge events:**
  - Territory changed (per region).
  - Border contested.
  - Chunk changed owner.
  - Faction entered (for toasts and other mods).

# DELIVERABLES
1. Phase 0 Ground Truth report, including Xaero's overlay API details.
2. Algorithm design doc with every formula and two worked examples: mountain range and ocean strait.
3. Buildable NeoForge module with packages: `api`, `territory` (grid, algorithm, cache), `terrain`, `adjacency`, `client/map` (Xaero integration), `net`, `data`, `config`, `command`.
4. Datapack: terrain costs and expansion drives for all 13 governments, each with a Historical Basis citation or `UNVERIFIED` label.
5. Client config for colors, opacity, outline width, layers, and visibility mode.
6. **GameTests and test worlds:**
   - Borders follow a mountain ridge.
   - An ocean blocks expansion without naval capacity.
   - Hysteresis prevents flicker.
   - Colony claims always sit inside their own territory.
   - No chunk is loaded or generated by the algorithm.
7. Performance report: tick cost and sync bandwidth with 20 factions and 60 settlements.
8. Compatibility notes: Xaero's World Map x MineColonies, MapColonies, Open Parties and Claims, FTB Chunks.
9. **Phased roadmap with exit criteria:**
   - Phase 1: Grid, terrain cost, algorithm, server data.
   - Phase 2: Xaero's World Map layer with the FTB-style look.
   - Phase 3: Minimap, toasts, fog of war.
   - Phase 4: Adjacency metrics and their effects.
   - Phase 5: Expansion drive tuning and performance.
10. Risk register and open questions.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **What adjacency also influences:** the source sentence is unfinished. Default: relations, conflict likelihood, trade, and religious spread (section 4.1).
- **Visibility mode default:** known factions only.
- **Do faction borders restrict anything physically** (entry, building)? Default: no. MineColonies colony protection is unchanged; borders are political.
- **Faction color:** chosen at founding, with collision avoidance against nearby factions.

# SOURCES
- [MineColonies Colony Border System](https://minecolonies.com/wiki/systems/border)
- [Xaero's World Map x MineColonies](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)
- [MapColonies](https://www.modpackindex.com/mod/232608/mapcolonies-minecolonies-addon-for-xaeros-minimap)
- [Open Parties and Claims](https://modrinth.com/mod/open-parties-and-claims)
- [FTB Chunks](https://www.curseforge.com/minecraft/mc-mods/ftb-chunks-forge)
