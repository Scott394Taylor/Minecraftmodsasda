# OUTPOSTS — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> A new settlement type should be created called an outpost that can only place 3 buildings and surrounds itself in a wall to provide protection and are designed as forward expansion between factions

**How this prompt applies the brief:**
- **"A new settlement type called an outpost"** → a third settlement type beside Capital and Settlement (section 1).
- **"Can only place 3 buildings"** → a hard cap of three huts, enforced in code; the wall and gate do not count (section 2).
- **"Surrounds itself in a wall to provide protection"** → an automatically planned, terrain-following perimeter wall in the faction's style (section 3).
- **"Forward expansion between factions"** → territory projection, staging, supply, and border pressure (section 4), used by both players and the AI.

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
You are a senior Minecraft mod engineer (NeoForge, MineColonies, Structurize) and a strategy-game designer. You will build **Outposts**: small, walled, forward settlements limited to three buildings, which factions use to push borders and stage expansion and war.

# RELATIONSHIP TO OTHER MODULES
- **02 Factions:** outposts are faction holdings and part of the faction network.
- **03 Territory:** outposts project influence.
- **04 Balance of Power:** outposts add offensive capability and border pressure.
- **01 Government v2:**
  - Expansion drive and goals decide how often the AI founds outposts.
  - War rules decide sieges and capture.
- **06 Economy:** founding and upkeep cost emeralds.
- **07 Religion:** an outpost can host a missionary building.
- **Logistics Redesign:** supply runs from the parent settlement when installed.

# VERIFIED CONTEXT
- **MineColonies claims and protection:**
  - Colonies claim 16×16 chunks.
  - The initial claim is set by the `initialColonySize` config (default 4 chunks around the Town Hall's chunk).
  - Huts extend claims by type and level. The Guard Tower adds a radius of 2, 3, 3, 4, and 5 chunks at levels 1–5.
  - Claimed chunks are protected from other players.
  - Source: [Colony Border System](https://minecolonies.com/wiki/systems/border).
- **Blueprints:**
  - Hut blueprints use the hut block as their anchor.
  - Style packs are folders containing a `pack.json`, placed directly in the blueprints folder.
  - Source: [MineColonies schematics tutorial](https://minecolonies.com/wiki/tutorials/schematics/).
- **Palette Swap for MineColonies** (1.21.1 NeoForge and 1.20.1 Forge):
  - Changes block materials in any blueprint at placement time.
  - Uses datapack substitution rules in `data/<namespace>/block_substitutions/`.
  - Builders apply the swaps; blueprint files on disk are never changed.
  - This is a precedent for theming walls and buildings to a faction's style ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/palette-swap)).
- **Historical precedents for small fortified forward posts** (`UNVERIFIED` except where noted; confirm in Phase 0 and cite):
  - Teutonic commanderies: fortified houses under commanders, grouped into bailiwicks (verified in the Government v2 sources).
  - Inca waystations (tambos) along royal roads (verified as waystations).
  - Viking fortified ship camps.
  - Venetian trading posts.
  - Roman-style forts, which are not a model in this project; use only as general reference.

# PHASE 0 — GROUND TRUTH
1. **How a settlement can be both a separate MineColonies colony and limited to three huts.** Options, with feasibility:
   - A real colony with a hut cap enforced by blocking hut placement (event or hook).
   - A sub-claim attached to a parent colony.
   - Another verified approach.
   - Also confirm whether one owner can hold several colonies (Factions prompt 02, Phase 0).
2. **Where hut placement can be intercepted:** placement event, build-tool event, or work-order creation.
3. **How Structurize can place a generated wall:** composed from segment blueprints, or as one generated blueprint, and how builders build it as a work order.
4. **Whether a colony's claim radius can be set for a special colony type** without changing global config.
5. **Raid and siege targeting:** whether walls and gates can be given hit points for the war system.

# 1. OUTPOST AS A SETTLEMENT TYPE
| Property | Capital | Settlement | Outpost |
| --- | --- | --- | --- |
| Building cap | Unlimited (plus core buildings, 08) | Unlimited | **3 huts** |
| Perimeter wall | Optional | Optional | **Always, auto-planned** |
| Claim radius | Normal | Normal | Small fixed radius (default 2 chunks); does not grow with buildings |
| Territory influence | High | By tier | Fixed and modest, extended along roads |
| Population | Grows normally | Grows normally | Garrison and staff only (default max 8 citizens) |
| Growth path | — | Tiers | Can be chartered into a Settlement (open decision) |

# 2. THE THREE-BUILDING CAP
- **Counting:**
  - Exactly three huts may exist.
  - The outpost hub (a small Town Hall equivalent), the wall, the gates, and the towers built into the wall do not count.
  - The hub is required and gives the outpost its identity.
- **Enforcement:**
  - Placement of a fourth hut is refused, with a clear message.
  - The build tool shows "Outpost: 2 of 3 buildings."
- **Allowed buildings:** a whitelist per government in datapack. Defaults:

| Role | Example huts | Purpose |
| --- | --- | --- |
| Defense | Guard Tower, Barracks Tower (verify names) | Garrison; claim extension |
| Supply | Warehouse or Logistics Depot (Logistics module), Cookery | Holds and feeds the garrison |
| Resource | Mine, Quarry, Lumberjack, Fisher | Holds a resource site |
| Influence | Missionary building (07), Trading Post (06) | Spreads faith; border trade |

- **Government-specific outposts** (historical accuracy, Rule 1; `UNVERIFIED` until sourced):

| Government | Historical form | Special building or bonus |
| --- | --- | --- |
| Military Order State | Commandery (verified) | Commandery chapel; garrison bonus |
| Sapa Empire | Waystation on a royal road (verified as waystation) | Relay and storehouse; road connectivity bonus |
| Jarldom | Fortified ship camp (`UNVERIFIED`) | Naval landing; raid staging |
| Merchant Republic | Trading post (`UNVERIFIED`) | Market; trade income |
| Shogunate | Checkpoint barrier on roads (`UNVERIFIED`) | Controls crossings; seclusion bonus |
| Others | Sourced in Phase 0 | |

# 3. THE PERIMETER WALL

## 3.1 Planning
1. Compute the enclosure from the hub and the three building footprints, plus a margin.
2. Fit a closed wall path to the terrain:
   - Follow contours.
   - Avoid steep cliffs by using them as natural walls.
   - Route around water.
   - Never cut through a building.
3. Place at least one gate. Align gates with existing roads or the path to the parent settlement.
4. Place towers at corners and at long straight runs.

## 3.2 Construction
- The wall is assembled from segment blueprints (straight, corner, gate, tower, and slope pieces) in the faction's style pack.
- Missing pieces are themed through palette substitution, using the Palette Swap approach as precedent.
- **Historical accuracy (Rule 1):** wall materials and form follow the culture's documented fortification practice. For example: a timber palisade for an early-medieval Norse culture, or stone curtain walls for a high-medieval Military Order. Cite each in the Historical Basis appendix or label it `UNVERIFIED`.
- **Builders:** the wall is built as MineColonies work orders by the outpost's or parent settlement's builders. For AI outposts that are not loaded, construction is simulated.
- **Upgrade levels:** palisade, then stone wall, then wall with towers. Each level raises defense rating and costs materials and emeralds.

## 3.3 Protection
- **Defense rating:** from wall level, towers, and garrison. It feeds sieges (01) and Balance of Power (04).
- **Wall and gate hit points** for the war system, if Phase 0 shows they are feasible. Otherwise the wall contributes an abstract defense value.
- **Raids:** raiders path to gates rather than through walls, where MineColonies raid pathing allows (verify).

# 4. FORWARD EXPANSION

## 4.1 Founding
- **Requirements:**
  - The faction has a capital.
  - The site is within a maximum cost distance of an existing faction settlement (default 30 chunks).
  - The site is at least a minimum distance from any other faction's settlement (default 12 chunks).
  - The site is not inside another faction's uncontested territory unless the two are at war or a treaty allows it.
- **Cost:**
  - Emeralds and materials.
  - Settlers who leave the parent settlement: a garrison and a builder, at minimum.
- **Player flow:** an Outpost Charter is issued from the Government tab (01), then placed with a dedicated hub item or block (verify how MineColonies founds colonies).
- **AI flow:** the government's Overseer of Works and Marshal pick sites by goal and expansion drive.
  - Site scoring weighs resource value, border pressure, a road link, and defensibility.
  - Show the scoring formula with a worked example.

## 4.2 Effects
- **Territory:** projects influence (03), pushing borders forward.
- **Staging:** shortens war campaigns and raids launched from the outpost (01).
- **Pressure:** raises the outpost-pressure metric in neighbors' threat calculation (04), which can provoke Balancing.
- **Resource holding:** secures a mine, quarry, or fishery site.
- **Trade and faith:** a Trading Post enables border markets (06). A missionary building spreads religion (07).

## 4.3 Supply and isolation
- Outposts need regular supply (food, equipment) from the parent settlement, through Logistics freight or abstract transfer.
- **When cut off** (enemy territory, lost road, siege):
  - Morale and defense fall each day.
  - After a threshold, the garrison may surrender or abandon the outpost.
- Uses the connectivity score from 02.

## 4.4 Capture, loss, abandonment
- **Capture:** holding the hub area against defenders for the time set in the war rules transfers the outpost to the captor, if the captor's government allows outposts.
- **Abandonment:** the owner can abandon an outpost. Its citizens return home; its buildings become ruins or are removed (config).
- **Charter** (open decision): an outpost can be chartered into a full Settlement if conditions are met (default: a connected road, 10 days held, emerald cost). The building cap lifts.

# 5. UI
- **Outpost window** (hub):
  - Buildings used (n of 3).
  - Wall level and defense rating.
  - Garrison.
  - Supply status and days of food.
  - Connectivity.
  - Influence radius.
- **Faction panel (02):** outposts listed as their own type, with a walled-outpost icon.
- **Map (03):** walled-outpost marker; influence shown in the territory layer.

# DATA, PERSISTENCE, NETWORKING
- Outpost records (type flag, parent settlement, wall plan, supply state, charter progress), versioned.
- **Datapack:**
  - `outpost_buildings/` (whitelist per government).
  - `outpost_forms/` (government-specific forms).
  - `wall_styles/` (segment blueprints and palettes per culture).
  - `outpost_rules/`.

# PUBLIC API
- **Query:** outposts and their state.
- **Register:** outpost forms, wall styles, and allowed buildings.
- **NeoForge events:**
  - Outpost founded.
  - Outpost cut off.
  - Outpost captured.
  - Outpost abandoned.
  - Outpost chartered.

# DELIVERABLES
1. Phase 0 Ground Truth report and the chosen implementation approach for the cap and the colony type.
2. Design doc:
   - Founding rules.
   - Site scoring.
   - Wall planning algorithm.
   - Supply and isolation math.
   - Capture rules.
   - Every formula, with worked examples.
3. Buildable NeoForge module with packages: `api`, `outpost`, `wall` (planner, segments), `site` (AI scoring), `supply`, `ui`, `net`, `data`, `config`, `command`.
4. **Blueprints:**
   - Outpost hub (levels 1–3).
   - Wall segment sets for at least three cultures.
   - Government-specific outpost buildings.
5. Historical Basis entries for every outpost form and wall style.
6. **GameTests:**
   - A fourth hut is refused.
   - The wall closes around all buildings on rough terrain.
   - The gate aligns with the road.
   - The supply cut-off triggers decline.
   - Capture transfers ownership.
   - Abandonment returns citizens and loses no items.
7. Risk register and open questions.
8. **Phased roadmap with exit criteria:**
   - Phase 1: Outpost type, cap, hub.
   - Phase 2: Wall planner and construction.
   - Phase 3: Territory and BoP effects; supply.
   - Phase 4: AI site selection.
   - Phase 5: Capture, abandonment, charter; content.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Can an outpost be chartered into a full settlement?** Default: yes, with conditions (section 4.4).
- **Outpost population cap:** default 8.
- **Do the hub, wall, gates, and towers count toward the 3-building cap?** Default: no.
- **Maximum outposts per faction:** default scales with settlements (one per settlement plus one).

# SOURCES
- [MineColonies Colony Border System](https://minecolonies.com/wiki/systems/border)
- [MineColonies schematics tutorial](https://minecolonies.com/wiki/tutorials/schematics/)
- [Palette Swap for MineColonies](https://www.curseforge.com/minecraft/mc-mods/palette-swap)
