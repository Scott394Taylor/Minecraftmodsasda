# CAPITAL SETTLEMENTS AND CORE BUILDINGS — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> The Capital is a new type of settlement that is the first settlement a player or AI founded and for the player manually selects. This settlement has unique buildings specifically designed around the government's culture and climate and is based on the pack type the faction is. These settlements should have historically inferred buildings generated based on the buildings associated in the pack in terms of building materials and use best generation practices to build functional buildings with their own unique hut for the kind of building. Each city gets 3 core major buildings they can build out of a pool of 15 types, with the kind of core building unlocked dictated by the faction government type. Each kind of core building is designed around a production the civilization has or needs such as a major economic hub to manage and grow wealth, an industrial hub that increases yields or mines/grows a resource extremely effectively, or a mystical site like a religious center or ritual site.

> Have the settlement that hosts the faction leader to be the capital upon the civilizations generation, which remains fixed until the settlement is lost by the owning faction and then the capital status transfers to the next available settlement if any are left.

> The capital should be the most advanced settlement of a faction and should include all major diplomatic, luxury, and economic huts and should be the most populous settlement of the start.

(The second paragraph appears twice in the source document. It is quoted once here.)

**How this prompt applies the brief:**
- **"First settlement a player or AI founded; for the player manually selects"** and **"hosts the faction leader... fixed until lost... transfers"** → designation and transfer rules (section 1).
- **"Most advanced... all major diplomatic, luxury, and economic huts... most populous at the start"** → capital properties and capital-only huts (section 2).
- **"Unique buildings designed around the government's culture and climate, based on the pack type"** and **"historically inferred buildings... best generation practices... functional... their own unique hut"** → the building generation pipeline (section 4).
- **"3 core major buildings out of a pool of 15, unlocked by government type... economic, industrial, mystical"** → core buildings (section 3).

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
You are a senior Minecraft mod engineer (NeoForge, MineColonies, Structurize, procedural building generation) working with an architectural historian. You will build **Capitals**:
- Their designation and transfer rules.
- Their capital-only huts.
- The pool of 15 core buildings.
- A pipeline that generates historically inferred, functional MineColonies buildings in each faction's style pack.

# RELATIONSHIP TO OTHER MODULES
- **02 Factions:** the faction leader lives in the capital; the Faction panel shows the capital and its core buildings.
- **01 Government v2:**
  - Government type decides core-building unlocks.
  - The leader and council work from the capital's Town Hall.
  - Capture of the capital is a war goal.
  - Capital loss triggers succession checks.
- **03 Territory:** the capital has the strongest influence source.
- **04 Balance of Power:** core buildings raise pillars.
- **06 Economy:**
  - Treasury, Mint, and Grand Market live here.
  - Construction and upkeep cost emeralds.
- **07 Religion:** religious core buildings are major centers and pilgrimage sites.
- **05 Outposts:** outposts cannot become capitals while a full settlement remains (section 1.3).
- **Factions core:** AI settlement generation places capitals at world generation.

# VERIFIED CONTEXT
- **Blueprints and style packs:**
  - Hut blueprints use the associated hut block as the anchor.
  - Style packs are folders containing a `pack.json`, placed directly in the blueprints folder.
  - Custom schematics live within a style pack.
  - Source: [MineColonies schematics tutorial](https://minecolonies.com/wiki/tutorials/schematics/).
- **Claims:**
  - The Town Hall claims an extra radius of 1, 1, 2, 3, and 5 chunks at levels 1–5.
  - Other huts claim 1, 1, 1, 2, and 2.
  - The `maxColonySize` config caps claims at a default radius of 20 chunks.
  - Source: [Colony Border System](https://minecolonies.com/wiki/systems/border).
- **Palette Swap for MineColonies:**
  - Swaps block materials in any blueprint at placement time.
  - Uses datapack rules in `data/<namespace>/block_substitutions/`, matched by block or tag.
  - Builders apply the swaps; files on disk are never changed.
  - Supports 1.21.1 NeoForge.
  - This is a proven precedent for re-materializing buildings to a style ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/palette-swap)).
- **Historical building forms confirmed before writing this prompt** (cite them):
  - Inca state storehouses (qollqa).
  - Maya council houses (popol nah).
  - Teutonic commanderies.
  - Athens' Laurion silver mines.
  - The Kutná Hora royal mint.
  - Everything else in section 3.3, including the Venetian state Arsenal, is `UNVERIFIED`.

# PHASE 0 — GROUND TRUTH
1. **How an addon registers new huts and jobs** and ships their blueprints for every installed style pack, including what happens when a pack lacks a blueprint for a hut.
2. **The blueprint format** (Structurize `.blueprint`):
   - Palette.
   - Block data.
   - Tile-entity data.
   - Anchor.
   - Required MineColonies blocks for a valid hut (racks, beds, work blocks).
   - How upgrade levels are stored.
3. **Structurize placeholder blocks,** if any, and how substitution works at build time (study Palette Swap's approach).
4. **How MineColonies validates a hut,** and what makes a building functional for citizens: pathing, lighting, required containers.
5. **How to block a hut from being placed outside the capital** (placement event or hook).
6. **How the Factions core places AI capitals at world generation**, and how to start them at a higher tier and population.

# 1. DESIGNATION AND TRANSFER

## 1.1 At generation and founding
- **AI factions:** at world generation, the faction's first settlement hosts the faction leader and is the capital.
- **Player factions:**
  - The player manually selects the capital.
  - **Default:** the first colony they found.
  - **Selection window:** the player may select a different settlement of their own once, while founding their faction or before confirming the capital.
- **Leader:** the capital is always the settlement that hosts the faction leader. The leader lives and works in its Town Hall (01).

## 1.2 Fixed until lost
- Capital status cannot be moved voluntarily (default; see Open Decisions).
- **Ways a capital is lost:**
  - Captured in war (holding the Town Hall area for the set time, per 01).
  - Destroyed.
  - Abandoned.
  - Leaves the faction (for example, its owner leaves a multiplayer faction).

## 1.3 Transfer to the next available settlement
When the capital is lost, capital status transfers immediately to the next available settlement, if any are left.
- **Order of choice:**
  1. Highest tier.
  2. Then highest population.
  3. Then highest connectivity (02).
  4. Then shortest cost distance to the old capital.
- **Outposts:** eligible only if no full settlement remains.
- **The leader moves to the new capital** if alive and free. If the leader was captured or killed, the government's succession rules run (01).
- **Effects of losing a capital:**
  - Legitimacy and Stability shock, scaled by government. The Sapa Empire's shock is severe, as its model depended on the capital (01).
  - Capital-only huts and core buildings stay with the captured city. They do not move.
  - The new capital must build its own; core buildings in it are rebuilt at a reduced cost.
- **No settlements left:** the faction is destroyed.

# 2. CAPITAL PROPERTIES

## 2.1 Most advanced and most populous
- **AI capitals** spawn at the faction's highest tier with the largest population and the most buildings. They grow fastest through priority in the government's build queue.
- **Player capitals:**
  - Higher population cap.
  - Exclusive access to capital-only huts (section 2.2).
  - The three core building slots (section 3).
- **Invariant:** at generation, no other settlement of the faction may exceed the capital's tier or population.

## 2.2 Capital-only huts (all major diplomatic, luxury, and economic huts)
| Category | Hut | Function | Historically inferred form |
| --- | --- | --- | --- |
| Diplomatic | **Palace or Court** | Seat of the leader and council; extends the Town Hall; raises Authority and Legitimacy | Per government: royal hall, jarl's hall, palace, council house (Maya popol nah, verified), and so on |
| Diplomatic | **Embassy** | Hosts foreign envoys; enables in-person diplomatic conversations and treaty ceremonies; raises Influence | Per culture |
| Economic | **Treasury** | Holds the faction's emeralds (06); counting house; tax collection | Per culture |
| Economic | **Exchange or Counting House** | Sets faction prices; manages trade contracts; raises trade income | Per culture |
| Luxury | **Luxury Workshop** | Produces luxury goods (fine textiles, jewelry, glassware, per culture) for happiness, gifts, and trade | Per culture's documented luxury crafts |
| Luxury | **Feast Hall or Gardens** | Festivals and receptions; Legitimacy; leader prestige | Per culture |

- **Restriction:** these huts can only be placed in the capital.
- **Redistribution economies:** for the Sapa Empire, the Exchange is replaced by the documented storehouse administration (06), so the capital never runs a market it historically lacked.

# 3. CORE BUILDINGS (3 OF 15)

## 3.1 Rules
- **Slots:** each capital gets 3 core building slots.
- **Unlocks:** government type decides which of the 15 are available (section 3.3). Normally 5–7 per government.
- **Each core building is:**
  - Large.
  - A unique hut with its own worker job or jobs.
  - Five levels.
  - Built around a production the civilization has or needs.
- **Choosing:**
  - AI factions choose by goal (02) and needs (01 ministries).
  - Players choose freely from their unlocks.
- **Replacing:** a core building can be demolished to free its slot (cost and cooldown).

## 3.2 The pool of 15
| # | Core building | Category | Production and effect |
| --- | --- | --- | --- |
| 1 | Grand Market | Economic hub | Large trade income; price stability; attracts foreign traders (coin and barter economies) |
| 2 | Treasury and Mint | Economic hub | Mints emerald coinage from ore (06); raises treasury capacity; lowers upkeep |
| 3 | Merchant Harbor | Economic hub | Sea trade routes; caravan and ship capacity; trading-post treaties |
| 4 | Royal Storehouse Complex | Economic hub | Famine reserve; redistribution across the faction; fewer stockouts (Logistics) |
| 5 | Caravan and Relay Hub | Economic hub | Road network speed; relay messengers for fast diplomacy; caravan safety |
| 6 | Arsenal and Shipyard | Industrial hub | Fast ship, weapon, and caravan production; naval capacity (03) |
| 7 | Great Mine and Smelting Works | Industrial hub | Very efficient mining and smelting of one chosen resource, including emerald ore where present |
| 8 | Agricultural Works | Industrial hub | Very efficient farming of one crop or herd: terraces, irrigated estates, or flood-basin fields per culture |
| 9 | Master Craft Quarter | Industrial hub | High-yield crafting of one product line (textiles, arms, tools, luxury goods) |
| 10 | Garrison Fortress | Industrial hub (military production) | Trains guards faster and better; defense rating; staging for war |
| 11 | Great Temple | Mystical site | Major religious center: devotion, festivals, pilgrimage destination, missionary capacity (07) |
| 12 | Monastery and School | Mystical site | Clergy training; research and literacy; specialty goods |
| 13 | Ritual Site | Mystical site | Ceremonial plaza or outdoor sacred site for the tradition's documented ceremonies; unity and Legitimacy (rites involving killing are codex-only, Rule 1) |
| 14 | Monument Complex | Mystical site | Great works that grant lasting Legitimacy and prestige; huge build cost |
| 15 | Observatory and Academy | Mystical site | Calendar, research, and education bonuses |

- **Write-up per building:** for each, document its jobs, production formula, level effects, upkeep in emeralds, and Balance of Power contribution.

## 3.3 Unlocks by government
All `UNVERIFIED` unless noted. Each unlock needs a Historical Basis citation showing the model had that kind of institution or building.

| Government | Unlocked core buildings |
| --- | --- |
| Monarchy | Grand Market, Treasury and Mint, Master Craft Quarter, Garrison Fortress, Great Temple, Monastery and School |
| Jarldom | Merchant Harbor, Arsenal and Shipyard, Garrison Fortress, Ritual Site, Grand Market |
| Shogunate | Master Craft Quarter, Agricultural Works, Garrison Fortress, Great Temple, Monastery and School |
| Pharaonic Throne | Royal Storehouse Complex, Agricultural Works, Monument Complex, Great Temple, Observatory and Academy |
| Sapa Empire | Royal Storehouse Complex (storehouses verified), Caravan and Relay Hub (roads and relay runners verified), Agricultural Works, Great Temple, Great Mine and Smelting Works |
| Polis | Grand Market, Treasury and Mint, Great Mine and Smelting Works (Laurion verified), Arsenal and Shipyard (mine-funded fleet verified), Great Temple, Observatory and Academy |
| Merchant Republic | Grand Market, Merchant Harbor, Arsenal and Shipyard, Treasury and Mint, Great Temple |
| Clan Chiefdom | Agricultural Works (herds), Garrison Fortress, Master Craft Quarter, Monastery and School, Ritual Site |
| Holy Lordship | Monument Complex, Great Temple, Ritual Site, Observatory and Academy, Agricultural Works |
| Ecclesiastical Principality | Great Temple, Monastery and School, Royal Storehouse Complex (almonry), Grand Market, Treasury and Mint |
| Mining Free Town | Great Mine and Smelting Works (verified), Treasury and Mint (verified), Grand Market, Master Craft Quarter, Great Temple |
| Military Order State | Garrison Fortress, Arsenal and Shipyard, Great Temple, Master Craft Quarter, Royal Storehouse Complex |
| Sultanate | Garrison Fortress (Janissary corps verified), Grand Market, Treasury and Mint, Great Temple, Arsenal and Shipyard, Observatory and Academy |

- **Culture-specific names:** each core building is shown by its culture-specific name and form, which must be sourced. For example, the Sapa Empire's storehouse complex (qollqa, verified) or the Military Order's convent-castle (`UNVERIFIED`).

# 4. BUILDING GENERATION PIPELINE
Goal: capital-only huts and core buildings in **every installed style pack** that are:
- Historically inferred in form.
- Built from the pack's own materials.
- Fully functional as MineColonies huts.

## 4.1 Pipeline
1. **Palette extraction:**
   - Scan the faction's style pack blueprints.
   - Classify the blocks they use by role: foundation, wall, frame, roof, floor, trim, window, door, light, and decoration.
   - Produce a role → block-candidates palette with usage frequencies.
2. **Historical archetype:** each building type has archetypes per culture, sourced in the Historical Basis appendix. Each archetype describes:
   - Footprint shape.
   - Massing (halls, courtyards, towers, terraces).
   - Roof type.
   - Openings.
   - Signature features.
   - Examples:
     - Inca storehouse rows on a hillside (qollqa, verified).
     - Maya council house on a platform (verified).
     - A colonnaded temple for the Polis.
     - A long hall for the Jarldom.
3. **Shape grammar:** generate the shell from the archetype within the plot size for each level (1–5). Each level extends the previous one so upgrades read as growth.
4. **Functional layout:** place every block MineColonies needs inside the shell:
   - Hut block anchor.
   - Racks and containers.
   - Work blocks.
   - Beds where required.
   - Lighting to prevent mob spawns.
   - Doors.
   - Walkable paths between every work point and every entrance.
5. **Materialization:** assign blocks from the extracted palette by role. Use Palette Swap-style substitution for gaps, with sensible fallbacks.
6. **Validation:** reject and regenerate any blueprint that fails:
   - No floating or unsupported blocks.
   - Required hut blocks present.
   - Interior light level safe.
   - Citizen pathfinding reaches every work point.
   - Footprint within the plot.
   - Upgrade levels compatible.
   - Build cost within budget.
7. **Export:** write Structurize blueprints into an addon style-pack folder that follows the `pack.json` conventions.

## 4.2 Best practices
- **Ship pre-generated, hand-reviewed blueprints** for common style packs. A human reviews each before release.
- **Run the generator at runtime** only for packs without shipped blueprints. Cache the results per pack version.
- **Fallback:** if generation fails validation after N attempts, use a shipped default-style blueprint and log it.
- **Determinism:** the same pack and seed always produce the same building, so multiplayer clients and servers agree.
- **Review mode:** an admin command previews a generated building in a test world before it ships.

# 5. UI
- **Capital indicator** in the Town Hall and the Faction panel (crown icon).
- **Core Buildings window:**
  - Three slots.
  - Unlock list for your government, with descriptions and costs.
  - Build or replace.
- **Capital-only huts:** appear in the build tool only inside the capital.
- **Transfer and loss notifications:** clickable to the new capital.

# DATA, PERSISTENCE, NETWORKING
- Capital record per faction, with designation history; core building slots; generated-blueprint cache index; all versioned.
- **Datapack:**
  - `core_buildings/` (definitions, production formulas).
  - `core_unlocks/` (government → list, with Historical Basis ids).
  - `archetypes/` (culture × building type).
  - `capital_huts/`.

# PUBLIC API
- **Query:** capital, core buildings.
- **Register:** core buildings, archetypes, and unlocks.
- **NeoForge events:**
  - Capital designated.
  - Capital lost.
  - Capital transferred.
  - Core building built or replaced.
  - Blueprint generated.

# DELIVERABLES
1. Phase 0 Ground Truth report, including the blueprint format and hut validity rules.
2. Design doc:
   - Designation and transfer rules.
   - Capital properties.
   - All 15 core buildings with formulas.
   - Unlock table with citations.
   - Full generation pipeline.
3. Buildable NeoForge module with packages: `api`, `capital`, `core` (buildings and jobs), `gen` (palette, archetype, grammar, layout, validate, export), `ui`, `net`, `data`, `config`, `command`.
4. **Blueprints:**
   - Capital-only huts and all 15 core buildings.
   - Levels 1–5.
   - At least three style packs shipped and reviewed.
   - Plus runtime generation.
5. Historical Basis entries for every archetype and unlock.
6. **GameTests:**
   - AI capital is the first settlement and hosts the leader.
   - Player selection window.
   - Capital is most populous and highest tier at generation.
   - Transfer order on loss.
   - No settlements left destroys the faction.
   - Capital-only huts refused elsewhere.
   - Fourth core building refused.
   - Every generated blueprint passes validation.
   - Generation is deterministic.
7. Risk register and open questions.
8. **Phased roadmap with exit criteria:**
   - Phase 1: Designation, transfer, capital properties.
   - Phase 2: Capital-only huts.
   - Phase 3: Core building system with shipped blueprints.
   - Phase 4: Generation pipeline and validation.
   - Phase 5: Runtime generation for unknown packs; content and balance.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **"Each city gets 3 core major buildings":** default applies this to capitals only. Alternative: City-tier settlements also get 1 slot.
- **Voluntary capital relocation:** default not allowed (the brief says fixed until lost). Alternative: allow it through a costly government reform.
- **Outposts as capitals:** default only when no full settlement remains.
- **No settlements left:** default destroys the faction. Alternative: a government in exile that can retake a settlement.
- **Core buildings in a captured capital:** default the captor may use them if its government unlocks that type; otherwise they become ruins.

# SOURCES
- [MineColonies schematics tutorial](https://minecolonies.com/wiki/tutorials/schematics/)
- [MineColonies Colony Border System](https://minecolonies.com/wiki/systems/border)
- [Palette Swap for MineColonies](https://www.curseforge.com/minecraft/mc-mods/palette-swap)
- [Qullqa storehouses](https://en.wikipedia.com/wiki/Colca)
- [Halperin et al., Ucanal council house, *Antiquity*](https://www.cambridge.org/core/product/262FF8752F379E82E1CC1F25A2083615)
- [Laurion, Livius](https://www.livius.org/articles/place/laurion/)
- [Devshirme (Janissary corps)](https://en.wikipedia.org/wiki/Devshirme)
