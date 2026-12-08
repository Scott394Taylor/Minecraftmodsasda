# FACTION SETTLEMENT AND DIPLOMACY OVERHAUL (CIVILIZATION AND TOTAL WAR MODEL) — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> I want to overhaul the faction settlement system so it is similar to two video game franchises Sid Meier's Civilization and Total War with the border system and how factions interact with each other.

**How this prompt applies the brief:**
- **From Total War** (map structure, settlement hierarchy, conquest):
  - The world is divided into **regions** (one settlement each), grouped into **provinces**.
  - Each province has a walled province capital and unwalled minor settlements.
  - Owning a whole province unlocks **Provincial Decrees**.
  - Public order, sieges, and post-capture choices (occupy, loot, raze, liberate, subjugate).
  - The Total War treaty set, plus a global **Reliability** rating.
- **From Civilization** (borders and diplomacy):
  - **Culture-driven border growth**, chunk by chunk, and buying chunks with emeralds.
  - **Allegiance** pressure that can turn a settlement into a **Free City**.
  - Governors.
  - Leader **agendas** (public and hidden).
  - **Grievances**, casus belli, promises, declared friendship, and denouncement.
  - **Minor factions** with envoys and suzerains.
  - **Coalition Crises.**

# AUTHOR'S NOTE (verbatim; a requirement)
> Note: Ensure that 09 and 10 are designed for a single player offline world, not a continous running server and add a rule to 09 to verify if the project is designed for this and if not how to be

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

## RULE 11 — BORROW GAME MECHANICS, NOT FRANCHISE MATERIAL
- Mechanics inspired by other games (for example, Civilization and Total War in prompt 10) are adapted, never copied.
- No franchise names, distinctive branded terms, art, icons, UI layouts, text, audio, or tuning numbers.
- Use generic political vocabulary or original names.

## RULE 12 — DON'T GUESS DECISIONS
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
| **Region** | A slice of the world with one settlement site, generated from terrain (10). |
| **Province** | A group of 2–4 regions with one province-capital site (10). Owning all of it unlocks Provincial Decrees. |
| **Province capital / Minor settlement** | Walled, uncapped settlement on a province-capital site / unwalled, capped settlement on another region site (10). |
| **Allegiance** | A settlement's loyalty to its faction; at 0 it becomes a Free City (10). |
| **Public Order** | Province-level order; low values bring rebels and rebellion (10). |
| **Minor faction / Free City** | A single-settlement faction that never expands; influenced with envoys (10). |
| **Realm Ledger** | The book-style interface that holds every feature's pages (09). |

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
| Unified Book UI (Realm Ledger) | 09_Unified_Book_UI_Prompt.md | Owns all faction-wide UI entry points |
| Faction Settlement and Diplomacy Overhaul | 10_Faction_Settlement_Overhaul_Prompt.md | Civilization and Total War model |

### Precedence between prompts
- Rule 1 overrides everything.
- On its own topic, a numbered prompt (01–10) overrides the older prompts, and a higher number overrides a lower one where they conflict. Specifically:
  - 01 supersedes the earlier Government prompt.
  - 02 renames "nation" to "faction" and replaces the Nations prompt's default of not grouping a player's colonies.
  - 06 replaces the Nations prompt's currency default with emeralds.
  - 07 replaces the earlier Government prompt's rule that faiths are fictional.
  - 08 owns all capital rules.
  - 09 owns all faction-wide UI. Modules register pages in the Realm Ledger instead of adding top-level windows; hut windows stay native.
  - 10 replaces 03's continuous influence ownership with regions, provinces, and culture-driven borders (03's terrain costs and Xaero rendering remain), adds settlement tiers to 02 and 05, and expands the diplomacy and war rules of the Factions core and 01.

## KEYBIND REGISTRY
Every module that adds a keybind must check for conflicts with MineColonies, Xaero's Minimap and World Map, FTB mods, and the existing map addons for MineColonies.
- Known conflict: the "Xaero's World Map x MineColonies" addon uses **K** (claims) and **J** (building icons).
- **One primary key opens the Realm Ledger (09).** It replaces the Faction panel key (02) and the Relationship Journal key (**J**, retired).
- Chapter hotkeys exist but are unbound by default. Map layer toggles stay with the map modules (03, 10).
- Pick defaults that are unbound in that set and list them in one shared registry, kept by the Realm Ledger module (09).

---

# TARGET ENVIRONMENT: SINGLE-PLAYER OFFLINE WORLD
This module is designed for a **single-player, offline world**, not a continuously running multiplayer server.

- **One human player.**
  - The player's faction is the only human faction; every other faction is AI.
  - This module has no player-versus-player features, no multi-owner factions, and no per-player permission logic.
- **No internet required.** No feature calls an online service. Everything works with the network disconnected.
- **The world runs only while the player is playing.**
  - Nothing happens while the game is closed, so there is no offline catch-up simulation.
  - Distant AI factions are simulated only while the world is loaded.
- **The integrated server is the "server."**
  - In single-player, the game starts a logical server inside the client and connects to it on the same machine, with no real sockets ([NeoForge: Sides](https://docs.neoforged.net/docs/concepts/sides/)).
  - "Server-authoritative" in the shared rules means this logical server.
  - Keep game logic there and send results to the logical client in packets, as NeoForge requires.
- **The game pauses.**
  - Single-player Minecraft pauses when the window loses focus. Opening the world to LAN prevents that pause ([Sportskeeda](https://www.sportskeeda.com/minecraft/how-stop-minecraft-pausing)).
  - Confirm in Phase 0 that the pause menu and this module's screens stop world ticks.
  - Every timer counts in-game ticks or in-game days, never real-world time, so pausing freezes every timer.
- **Time skips.**
  - Sleeping and the `/time` command move the time of day.
  - Confirm in Phase 0 how each affects the world's time-of-day and total-tick counters.
  - Decide explicitly whether a skipped night counts toward daily systems. Default: daily systems count elapsed total ticks, so a skipped night does not count.
- **One machine does everything.**
  - The integrated server and the renderer share one computer, so per-tick budgets are tighter than on a dedicated server.
  - No work may cause a visible frame hitch.
  - Heavy one-off jobs (generation, indexing, pathing searches) run on worker threads and hand results to the main thread.
- **Settings are per world.**
  - Options the shared rules call "server config" are world settings the player can change in game.
  - Confirm in Phase 0 where NeoForge stores server-type configs for a single-player world.
- **Saves are the world folder.**
  - All data saves with the world.
  - Quitting mid-siege or mid-decision is safe, and every timer resumes exactly on reload.
- **Side-safe code anyway.** Keep client-only classes out of common code so the mod does not crash if loaded on a dedicated server, but do not design or test multiplayer features.

# SINGLE-PLAYER NOTES FOR THIS MODULE
- **One human faction.** "Player factions" in this prompt means the player's one faction. All diplomacy, Coalition Crises, and capture rules are between the player and AI factions, or between AI factions.
- **All timers in in-game time:**
  - Siege timers.
  - Grievance decay.
  - Friendship and denouncement durations.
  - Decree upkeep.
  - Culture thresholds.
  - Envoy cooldowns.
  - Pausing freezes them; save and reload resumes them exactly.
- **Region generation:**
  - Regions generate lazily as the player explores.
  - Generation runs on worker threads, deterministic from the world seed, and hands results to the main thread.
  - It never loads or generates chunks.
- **AI simulation pacing:**
  - Distant AI factions run on a time-sliced scheduler.
  - Budget: average under 1.5 ms per tick on the integrated server with 12 AI factions and 6 minor factions, and no single tick over 5 ms from this module.
- **Pacing for one player:**
  - A world setting scales AI aggression and expansion speed (default: normal), so the player is not overwhelmed while away building.
  - The Ledger can pause the game while open (09).

# ROLE
You are a senior Minecraft mod architect (NeoForge, MineColonies, world generation) and a strategy-game systems designer fluent in the Civilization and Total War series. You will overhaul how factions hold land and deal with each other, combining Total War's region and province structure with Civilization's border growth and diplomacy, on top of this project's existing modules.

# LEGAL AND DESIGN RULE: BORROW MECHANICS, NOT IDENTITY
- **Adapt game mechanics, never franchise material.** Do not copy:
  - Franchise names or distinctive branded terms (for example, the name of either series' in-game encyclopedia).
  - Art, icons, UI layouts, text, audio, or numbers lifted from either game.
- **Wording:** use generic political vocabulary (province, region, edict, decree, envoy, suzerain, grievance, casus belli) or original names.
- **Tuning:** all numbers in this prompt are starting values for this project, not copies.

# RELATIONSHIP TO OTHER MODULES (precedence)
| Module | What changes |
| --- | --- |
| 03 Territory | **Overhauled.** Continuous influence ownership is replaced by regions and provinces (Total War) with culture-driven chunk borders inside regions (Civilization). 03's terrain cost model now generates region boundaries and scores chunk acquisition. 03's Xaero rendering stays, with region and province lines added. Its adjacency metrics remain. |
| 02 Factions | Settlement hierarchy expanded (section 3). Network, goals, and capital summary unchanged. |
| 05 Outposts | Outposts become the lowest tier. In unclaimed regions they create a provisional claim (section 3.2). |
| 08 Capitals | Unchanged. The faction capital must stand on a province-capital site. |
| Factions core and 01 Government v2 | Diplomacy expanded: treaties, agendas, grievances, promises, Reliability, minor factions, Coalition Crises (section 6). War gains sieges and capture choices (section 7). |
| 04 Balance of Power | Coalition Crises use BoP triggers. Grievances add to hostile intent. |
| 09 Realm Ledger | All UI here registers as book pages (Settlements and Provinces, Diplomacy, War, Territory). |

- **Rule 1 still applies.** Game mechanics borrowed from the two series need no historical citation. Anything presented as a historical institution does: governors' office names, decree contents, which governments may sack or take captives, and minor factions' institutions. It must follow each government's documented model.

# VERIFIED CONTEXT (game mechanics, for reference)

**Total War:**
- Rome II's manual ([provinces](https://r2enc.totalwar.com/en/manual/single-player/0044_enc_page_campaign_play_province_regions)):
  - A province has up to four regions, each with one settlement.
  - The provincial capital is "a major, walled settlement"; the rest are minor settlements without walls.
  - Controlling an entire province lets a faction issue provincial edicts from the capital. The number per turn depends on the faction's imperium.
  - Food shortages can lead to unrest and rebellion.
- Warhammer III ([provinces](https://www.gamepressure.com/total-war-warhammer-3/provinces/z3f724)):
  - Provinces usually have a capital and two or three smaller settlements.
  - Owning all settlements in a province unlocks commandments.
  - Owning the whole province helps control corruption and public order.
- Rome II's diplomacy options ([diplomacy](https://r2enc.totalwar.com/en/manual/single-player/0038_enc_page_campaign_play_faction_diplomacy)):
  - Trade agreement.
  - Military access.
  - Non-aggression pact (temporary).
  - Defensive alliance (support only after an official declaration of war on the ally).
  - Military alliance.
  - Client state.
  - War, peace, and payments.
  - Confederation, demands (join war, break pacts and alliances), and war coordination.
  - Breaking an agreement within ten turns carries penalties.
  - Counter-offers allow negotiation.
- Reliability in Warhammer ([Reliability](https://totalwarwarhammer.fandom.com/wiki/Reliability)):
  - A global trust rating with five levels.
  - Lowered by breaking agreements, declaring war soon after peace or after breaking pacts, and using threats.
  - Recovers over time.
  - Low reliability makes even friendly factions refuse deals.
- After capturing a settlement in Rome II ([sieges](https://r2enc.totalwar.com/en/manual/single-player/0021_enc_page_campaign_play_military_sieges)):
  - **Occupy:** public order penalty; captives released.
  - **Loot:** buildings damaged, populace robbed, public order penalty, relations damaged.
  - **Sack:** barbarian factions only.
  - **Raze:** settlement destroyed; relations severely damaged.
  - **Liberate:** only if the original owner was destroyed; relations become extremely friendly.
  - **Subjugate:** only if it is the owner's last possession; the owner becomes a client.
  - **Sieges:** defenders are starved toward surrender on a timer; a port doubles the time unless blockaded; siege engines take several turns to build on site.

**Civilization VI:**
- Borders ([City](https://civilization.fandom.com/wiki/City_(Civ6))):
  - A new city claims 6 tiles; further expansion is driven by the city's Culture.
  - Tiles bordering the city can be bought with Gold, at higher prices farther away, only within 3 tiles of the city center; farther tiles come only through cultural expansion.
  - If neighbors already own the starting tiles, the closest neutral tiles are claimed instead.
  - Razing invites a higher war penalty.
- Loyalty ([Rise and Fall](https://en.wikipedia.org/wiki/Civilization_VI:_Rise_and_Fall)):
  - Raised by happiness, edicts, and nearby loyal cities; lowered by unhappiness and nearby foreign cities.
  - At zero, a city becomes a Free City, which can later be taken by force or converted by nearby cities' loyalty.
  - Governors specialize and boost cities.
  - Emergencies trigger on specific events, others take sides, and the side that completes its goals first gains lasting rewards.
- Diplomacy ([Diplomacy](https://civilization.fandom.com/wiki/Diplomacy_(Civ6))):
  - Delegations and embassies each raise visibility one level; allies share visibility.
  - Each AI leader has an agenda based on the historical leader's trait, plus a randomly assigned hidden agenda revealed through gossip or espionage.
  - Grievances combine transgressions (denouncing, broken promises, war declarations) and can justify war.
  - Casus belli include formal war (after denouncing), joint war, and broken promises.
  - Declared friendship and denouncement each last a set time; denouncing expels delegations and embassies.
  - Alliances include open borders, shared visibility, and a defensive pact.
- City-states ([City-state](https://civilization.fandom.com/wiki/City-state_(Civ6))):
  - Minor civilizations that do not found new cities.
  - Envoys grant bonuses at 1, 3, and 6.
  - The civilization with the most envoys, and at least 3, becomes suzerain and gets a unique bonus and the city-state's resources.
  - A suzerain can levy the city-state's units for gold.
- **`UNVERIFIED`:** Civilization VI's alliance types and alliance levels. The source confirmed only that alliances were split into types. Design your own.

# PHASE 0 — GROUND TRUTH
1. **Region generation without loading chunks:** reuse 03's Phase 0 findings (biome source, generator height estimates).
2. **Persistent region and province data:** whether it can be computed lazily as the world is explored and stay stable across sessions.
3. **How to enforce a building cap per settlement tier,** reusing 05's approach.
4. **How to read MineColonies food, happiness, and guard data** for public order.
5. **How a settlement can change owner (capture)** without corrupting MineColonies data. This depends on colony ownership APIs.
6. **How a colony can be removed or left as ruins (raze)** safely, with every item and citizen accounted for.
7. **Which MineColonies raid hooks can drive siege pressure** on AI settlements.
8. **Time counters:** what sleeping and the `/time` command do to the time-of-day and total-tick counters, so daily systems count time correctly.
9. **Worker-thread safety:** which world and biome reads are safe off the main thread for region generation.

# 1. REGIONS AND PROVINCES (TOTAL WAR LAYER)

## 1.1 Generation
- **Partition the world into regions.**
  - Generate lazily as areas are first approached; deterministic from the world seed.
  - **Step 1:** place candidate settlement sites by suitability (flat ground, fresh water, biome, resources), spaced apart.
  - **Step 2:** grow each region from its site over 03's terrain cost surface. Boundaries settle on high-cost lines (ridges, rivers, coasts).
  - **Target size:** roughly 32–64 chunks across (configurable).
- **Group adjacent regions into provinces** of 2–4 regions.
  - One site per province, usually the most suitable, is the **province capital site**.
  - The other sites are minor settlement sites.
- **Region record:**
  - Name (from neutral name lists; renamed by the owning culture on settlement).
  - Site.
  - Resource profile: farmland, timber, stone, ore, fish, and emerald ore where present.
  - Climate (01).
  - Province.
- **Islands and oceans:**
  - An island becomes its own region or province.
  - Open ocean belongs to no region.

## 1.2 Ownership
- **A region is owned by whoever owns its settlement.**
- **Unsettled regions:** neutral until someone founds a settlement at the region's site.
  - Settling elsewhere in the region is allowed. That settlement becomes the region's settlement, and the site is relocated to it.
- **Provinces:** ownership of a whole province requires owning every region in it.

## 1.3 Map display (extends 03)
- **Region boundaries:** thin lines on Xaero's World Map.
- **Province boundaries:** thicker lines.
- **Ownership:** the faction-color fill and outline from 03 (FTB-style).
- **Unclaimed regions:** show their names and resource icons once explored.

# 2. BORDERS INSIDE REGIONS (CIVILIZATION LAYER)

## 2.1 Initial claim
- A new settlement claims the chunks around its Town Hall.
  - The default ring is at least as large as MineColonies' initial colony claim, so colony claims always sit inside the borders.
- If neighbors already own those chunks, the settlement claims the closest neutral chunks within its region instead.

## 2.2 Growth by culture
- **Culture points:** each settlement earns them from:
  - Religious buildings and festivals (07).
  - Monuments and core buildings (08).
  - Luxury workshops (08).
  - Happiness.
  - The Palace or Court in the capital.
- **Acquiring chunks:** when culture passes the next threshold, the settlement acquires one chunk. Each acquisition raises the next threshold.
- **Which chunk is next** is the highest score among neutral chunks touching the border:
  - Resource value.
  - Low terrain cost (03).
  - Closeness to the Town Hall.
  - Filling concave gaps.
  - Write out the formula and show a worked example.
- **Region limit:** borders grow only inside the settlement's own region. Once the region is fully claimed, extra culture becomes **cultural pressure** on neighboring regions (section 4).

## 2.3 Buying chunks
- Players and AI can buy any neutral chunk that touches their border with emeralds (06).
- **Price** rises with distance from the Town Hall and with the number of chunks owned.
- **Limit:** only within a set distance of the Town Hall (default 6 chunks). Farther chunks come only through culture.

# 3. SETTLEMENT HIERARCHY

## 3.1 Tiers
| Tier | Site | Walls | Building cap (defaults) | Special |
| --- | --- | --- | --- | --- |
| Faction Capital (08) | Province capital site | Yes | Uncapped, plus 3 core buildings | Leader, Palace, Embassy, Treasury |
| Province Capital | Province capital site | Yes (major, walled) | Uncapped | Issues Provincial Decrees when the whole province is owned; hosts the governor |
| Minor Settlement | Other region sites | No walls (wall building can be unlocked) | 15 huts | Feeds the province; lower defense |
| Outpost (05) | Anywhere | Yes (auto wall) | 3 huts | Forward base; provisional claim (section 3.2) |

- **Fairness:** caps apply to the player's faction and AI factions alike. A world setting can lift them for the player (see Open Decisions).
- **Upgrading:** a minor settlement cannot become a province capital. The site decides the tier, as in Total War. A new faction capital (after capital loss) must be a province capital if one is held; otherwise 08's transfer order applies.

## 3.2 Outposts in this model
- **In an unclaimed region,** an outpost creates a **provisional claim**:
  - Other factions see the region as claimed and suffer a grievance if they settle it (section 6.3).
  - The claim becomes ownership once a settlement is founded at the site.
- **In a foreign region,** an outpost projects only cultural pressure and staging (05).

# 4. ALLEGIANCE AND PUBLIC ORDER

## 4.1 Allegiance (Civilization layer)
- **Range:** 0–100 per settlement.
- **Raised by:**
  - Nearby settlements of the same faction (weighted by population and distance).
  - The faction or province capital's proximity.
  - A governor.
  - Happiness.
  - Garrison.
  - Shared religion (07).
  - Connectivity (02).
- **Lowered by:**
  - Cultural pressure from nearby foreign settlements.
  - Unhappiness.
  - Recent conquest.
  - Religious mismatch.
  - Being cut off.
- **When Allegiance reaches 0,** the settlement rebels and becomes a **Free City**: a minor faction (section 6.6).
  - A Free City can later be taken by force.
  - Or it can join the faction whose cultural pressure dominates it for a set period.

## 4.2 Public Order (Total War layer)
- **Range:** −100 to +100 per province (the average of its settlements, weighted by population).
- **Inputs:**
  - Happiness.
  - Food balance.
  - Taxes (06).
  - Garrison.
  - Provincial Decrees.
  - Recent conquest, loot, or raze nearby.
  - Captive ratio (01 section 1.5).
  - Religious unrest (07).
- **Effects:**
  - Below 0, output falls.
  - Below −50, rebel bands spawn and attack (through MineColonies raid hooks where possible).
  - At −100, a rebellion event occurs that can cost the settlement.

## 4.3 Governors
- **Appointment:** a governor is assigned to a province or settlement from the council or the citizenry, with a specialization:
  - Economy.
  - Order.
  - Military.
  - Faith.
  - Growth.
  - Culture.
- **Effects:** boosts Allegiance and its specialization.
- **Historical accuracy (Rule 1):** the office name and powers follow the government's documented model. Examples:
  - Nome governors (Pharaonic Throne).
  - Subordinate lords (Holy Lordship).
  - Commanders of commanderies (Military Order State).
  - Each must be cited or labeled `UNVERIFIED`.

# 5. PROVINCIAL DECREES
- **Unlock:** available only when a faction owns every region of a province.
- **Issued from:** the province capital.
- **Number active per province:** depends on the government's Authority (01).
- **Shared pool:**
  - Tax Collection.
  - Grain Distribution.
  - Keep the Peace (public order).
  - Muster (guard recruitment).
  - Encourage Faith.
  - Public Works.
- **Government-specific decrees:** drawn from that government's documented institutions (Rule 1). Examples:
  - The Sapa Empire's storehouse redistribution.
  - The Pharaonic Throne's inundation corvée.
  - The Jarldom's ship levy.
- **Costs:** every decree has an upkeep in emeralds or Influence and a drawback (Rule 9).

# 6. DIPLOMACY OVERHAUL

## 6.1 Visibility
- Each faction pair has a visibility level, raised by:
  - Exchanging delegations (an envoy, 01).
  - Exchanging embassies (requires an Embassy building, 08).
  - An alliance (shared visibility of territory and settlements).
- **Visibility sets:**
  - Intelligence error bands (04).
  - What the Ledger shows (09).
  - Whether hidden agendas are revealed.

## 6.2 Leader agendas
- **Public agenda:** each AI leader has one, derived from the government's documented aims and the faction's goal (02). For example, a Merchant Republic doge favors factions with trade agreements and dislikes embargoes.
- **Hidden agenda:**
  - Rolled from a pool and shaped by personal traits (01).
  - Revealed at higher visibility or through gossip from allies.
- **Effects:** the leader likes factions whose behavior fits their agendas and dislikes those that violate them. This shows as Opinion modifiers with reasons.

## 6.3 Grievances and casus belli
- **Grievances:** transgressions create grievances held by the victim against the transgressor:
  - Denouncement.
  - War declaration.
  - Broken promise.
  - Breaking a treaty.
  - Settling in a provisionally claimed region.
  - Occupying a capital.
  - Looting.
  - Razing.
  - Converting a settlement by force.
- **Decay:** grievances decay over time, slower while the transgression continues (for example, while you occupy their capital).
- **Third parties:** they see grievances and adjust their Opinion of the transgressor.
- **High enough grievances justify war** with a reduced penalty for the victim.
- **Casus belli** (feeds 01's war rules):
  - Formal war after a denouncement period.
  - Joint war with an ally that holds a casus belli.
  - Broken promise.
  - Reconquest of a lost settlement.
  - Liberation.
  - Protecting an ally or vassal.
  - Historical casus belli per Rule 1, for example the documented crusading wars of the Military Order State (`UNVERIFIED`; source it).
- **Surprise war:** allowed, at a large grievance and Reliability cost.

## 6.4 Friendship, denouncement, promises
- **Declared friendship:**
  - A timed pact (default 30 in-game days).
  - Friends cannot denounce or attack each other.
  - Friendship is required before an alliance.
- **Denouncement:**
  - A timed public condemnation.
  - Expels delegations and embassies, blocks open borders, and starts the formal-war clock.
- **Promises:** requests such as:
  - "Stop settling near our border."
  - "Stop sending missionaries to us" (07).
  - "Move your outpost."
  - Refusing creates a grievance. Breaking a promise gives the other side a casus belli.

## 6.5 Treaties
This list merges the Factions core list with the Total War set:

| Treaty | Effect |
| --- | --- |
| Trade Agreement | Recurring contracts and better prices (06) |
| Open Borders / Military Access | Caravans, citizens, and guards may cross and resupply (two separate treaties) |
| Non-Aggression Pact | Temporary; neither side attacks; breaking it early is heavily penalized |
| Defensive Alliance | Support owed only if the ally suffers a declaration of war |
| Military Alliance | Joins wars on request; includes defensive terms |
| Alliance types (economic, research, religious, military) | Gain levels over time; higher levels unlock stronger shared bonuses (`UNVERIFIED` against Civilization; this project's own design) |
| Client State / Vassal | Weaker faction pays tribute and grants access in exchange for protection; shares its master's relations |
| Confederation | Permanent merger of two factions (default: same culture group; Open Decisions); the larger leader rules |
| War Coordination | Allies and vassals receive target requests |
| Research Exchange, Marriage Alliance | Kept from the Factions core and Relationship modules |
| Payments | One-time or recurring emeralds, as part of any deal |

- **Deal screen:**
  - Shows the AI's willingness as a bar with the main reasons (`eventPreview` rules).
  - The AI makes counter-offers instead of a flat refusal.
- **Reliability:**
  - A global rating (five levels) in addition to per-pair Trust.
  - Lowered by breaking treaties (especially new ones), declaring war soon after peace, surprise war, and threats.
  - Recovers slowly over time.
  - Low Reliability makes every faction less willing to deal.

## 6.6 Minor factions and Free Cities
- **What they are:** single-settlement factions that never found new settlements.
- **Sources:**
  - Some spawn at world generation (configurable count).
  - Others arise when a settlement's Allegiance collapses (Free Cities).
- **Institutions:** each has a culture, government, and religion following Rule 1.
- **Envoys:**
  - Factions earn envoys from Influence (01) and send them to minor factions.
  - Bonuses at 1, 3, and 6 envoys (this project's own bonuses).
- **Suzerain:**
  - The faction with the most envoys, and at least 3, becomes suzerain.
  - It gains the minor faction's unique bonus and resource access.
  - It can levy the minor faction's guards for emeralds for a set period.
- **Conquest:** minor factions can be conquered or liberated.

## 6.7 Coalition Crises
- **Triggers:**
  - A faction captures another faction's capital.
  - A faction razes a settlement.
  - A faction captures a holy city (the capital's Great Temple, 07).
  - A faction's BoP passes a runaway threshold (04).
- **Joining:** other factions choose sides based on BoP strategy (04), agendas, and relations.
- **Resolution:**
  - Each side gets goals (for example, retake the capital, or hold it for N days).
  - The first side to complete its goals gains lasting rewards.
  - The losing side suffers penalties.

## 6.8 Grand Council (optional, late phase; default off)
- An assembly of all met factions that votes on resolutions, such as trade rules, embargoes, or recognizing a claim.
- Votes are bought with Influence.

# 7. WAR, SIEGES, AND CAPTURE

## 7.1 Sieges
- **Starting a siege:** an army camped around a settlement (AI simulated, or real NPC forces when loaded) starts a surrender timer.
- **Surrender timer:** set by food stores and garrison.
  - A harbor doubles it unless blockaded by a naval force.
  - Lifting the siege resets it.
- **Siege works:** siege camps build equipment over time before an assault is possible.
- **Assault:** an assault can capture the settlement early. Capture means holding the Town Hall area (01).
- **Player colonies:** block damage stays off by default (MineColonies protection; 01). Sieges against them use the timer, raids, and interdiction.

## 7.2 After capture
Choices are defined per government in datapack (Rule 1). Availability depends on the capturer's documented practice.

| Choice | Effect | Availability |
| --- | --- | --- |
| Occupy | Take the settlement intact; public order penalty; captives released | All |
| Loot and Occupy | Take emeralds and goods (06); buildings lose levels (AI) or stores are emptied (player colonies; no block damage by default); public order penalty; relations and grievance damage | All |
| Sack | Loot, then leave; buildings lose levels; the settlement stays with its owner, weakened | Only governments whose model documents raiding and sacking (for example, Jarldom; `UNVERIFIED` until sourced) |
| Raze | Settlement becomes ruins; the region becomes unclaimed; severe grievances and relations damage; may trigger a Coalition Crisis | All; off against player colonies by default |
| Liberate | Restore a destroyed original owner; relations with it become very friendly | Only if the original owner was destroyed |
| Subjugate | Owner becomes a client state | Only if this is the owner's last settlement |

- **Labeled departure (Rule 1 presentation limits):** in Total War, razing and sacking kill the population. Here, citizens of a razed or sacked settlement become refugees who migrate to the nearest settlements of any willing faction, raising those settlements' population and lowering their Public Order for a time.
- **Captives:** taken only under 01's captive rules, for governments whose model documents the practice.

# 8. UI (registered in the Realm Ledger, 09)
- **Settlements and Provinces chapter:**
  - Province pages: regions, ownership, Public Order, decrees, governor.
  - Settlement pages: tier, Allegiance with its pressure breakdown, culture progress to the next chunk, buy-chunk action, building cap usage.
- **Diplomacy chapter:**
  - Leader pages: agendas (hidden ones shown as "Unknown" until revealed), attitude breakdown, Reliability, grievances in both directions, promises, visibility level.
  - Deal screen with the willingness bar.
  - Minor factions page: envoys, suzerain race, bonuses.
  - Coalition Crises page.
- **War chapter:**
  - Siege timers (trackable on the HUD).
  - After-capture choice as a decision card with consequences previewed.
- **Map:** region, province, and border layers on Xaero's World Map (03); Allegiance pressure overlay (optional layer).

# DATA, PERSISTENCE, NETWORKING
- **Per-dimension region and province store** (deterministic generation, cached), versioned.
- **Per-settlement state:**
  - Culture.
  - Allegiance.
  - Claimed chunks.
  - Tier.
- **Per-province state:**
  - Public Order.
  - Decrees.
  - Governor.
- **Diplomacy state:**
  - Visibility.
  - Agendas.
  - Grievances.
  - Promises.
  - Reliability.
  - Treaties.
  - Envoys.
  - Crises.
- **Datapack:**
  - `region_gen/`.
  - `settlement_tiers/`.
  - `culture_sources/`.
  - `decrees/` (with Historical Basis ids for government-specific ones).
  - `agendas/`.
  - `grievance_rules/`.
  - `treaties/`.
  - `minor_factions/`.
  - `crises/`.
  - `capture_options/` (per government).

# PUBLIC API
- **Query:** region and province of a chunk; ownership; Allegiance; Public Order; grievances; Reliability; agendas (respecting visibility).
- **Register:** culture sources, decrees, agendas, treaty types, crisis types, and capture options.
- **NeoForge events:**
  - Region claimed.
  - Province completed.
  - Chunk acquired.
  - Allegiance collapsed (Free City).
  - Decree issued.
  - Grievance added.
  - Promise broken.
  - Crisis started or resolved.
  - Settlement captured, looted, sacked, or razed.

# DELIVERABLES
1. Phase 0 Ground Truth report.
2. **Design doc with every formula and worked examples:**
   - Region generation.
   - Chunk acquisition score.
   - Culture thresholds.
   - Chunk price.
   - Allegiance.
   - Public Order.
   - Grievance accrual and decay.
   - Reliability.
   - Deal willingness.
   - Envoy bonuses.
   - Siege timer.
   - Capture consequences.
3. **Migration plan from 03's continuous influence model** to regions and provinces, for worlds already using 03, with no lost claims.
4. Buildable NeoForge module with packages: `api`, `region` (generation, provinces), `border` (culture, purchase), `tier`, `allegiance`, `order`, `decree`, `diplomacy` (visibility, agenda, grievance, promise, reliability, treaty, envoy, crisis), `siege`, `capture`, `ui`, `net`, `data`, `config`, `command`.
5. **Datapack content:**
   - Decrees (shared pool plus government-specific ones with Historical Basis citations or `UNVERIFIED` labels).
   - Agendas.
   - Grievance rules.
   - Treaties.
   - Minor faction templates.
   - Crisis types.
   - Capture options per government.
6. **GameTests:**
   - Region generation is deterministic and loads no chunks.
   - Borders never leave their region.
   - Colony claims sit inside borders.
   - The building cap is enforced per tier.
   - Allegiance collapse creates a Free City.
   - Decrees unlock only with the whole province.
   - Reliability falls after breaking a pact.
   - The suzerain needs at least 3 envoys and the most envoys.
   - A harbor doubles the siege timer unless blockaded.
   - Raze is refused against player colonies by default.
   - Raze leaves refugees, not deaths.
   - Siege and grievance timers freeze while paused and resume exactly after save and reload.
   - Region generation runs off the main thread and gives identical results across reloads.
7. **Soak test:** 200 in-game days, 12 factions, 6 minor factions, run in a single-player world (integrated server with a client connected). Report regions settled, provinces completed, Free Cities formed, treaties, grievances, wars, crises, tick time, and frame time.
8. Risk register and open questions.
9. **Phased roadmap with exit criteria:**
   - Phase 0: Ground truth.
   - Phase 1: Regions and provinces, map lines, ownership.
   - Phase 2: Culture borders and chunk purchase; migration from 03.
   - Phase 3: Settlement tiers, caps, Allegiance, Public Order, governors.
   - Phase 4: Provincial Decrees.
   - Phase 5: Diplomacy overhaul (visibility, agendas, grievances, promises, Reliability, treaties, deal screen).
   - Phase 6: Minor factions, envoys, suzerains, Coalition Crises.
   - Phase 7: Sieges and capture choices.
   - Phase 8: Grand Council (optional), balance, soak test.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Region size:** default 32–64 chunks across.
- **Province size:** default 2–4 regions.
- **Minor settlement building cap:** default 15 huts, applied to the player too, with the world setting `playerSettlementCaps` to lift it.
- **Raze against player colonies:** default off.
- **Confederation requirement:** default same culture group; alternative is same government type.
- **Minor factions at world generation:** default 1 per 6 regions.
- **Grand Council:** default off.
- **AI aggression and expansion speed:** default normal, as a world setting.
- **Multiplayer:** out of scope. The code stays side-safe, but no feature is designed or tested for it.

# SOURCES
- [Provinces, Regions and Settlements (Total War: Rome II manual)](https://r2enc.totalwar.com/en/manual/single-player/0044_enc_page_campaign_play_province_regions)
- [Diplomacy (Total War: Rome II manual)](https://r2enc.totalwar.com/en/manual/single-player/0038_enc_page_campaign_play_faction_diplomacy)
- [Sieges (Total War: Rome II manual)](https://r2enc.totalwar.com/en/manual/single-player/0021_enc_page_campaign_play_military_sieges)
- [Provinces (Total War: Warhammer III guide, Gamepressure)](https://www.gamepressure.com/total-war-warhammer-3/provinces/z3f724)
- [Reliability (Total War: Warhammer wiki)](https://totalwarwarhammer.fandom.com/wiki/Reliability)
- [City (Civilization VI wiki)](https://civilization.fandom.com/wiki/City_(Civ6))
- [Civilization VI: Rise and Fall](https://en.wikipedia.org/wiki/Civilization_VI:_Rise_and_Fall)
- [Diplomacy (Civilization VI wiki)](https://civilization.fandom.com/wiki/Diplomacy_(Civ6))
- [City-state (Civilization VI wiki)](https://civilization.fandom.com/wiki/City-state_(Civ6))
