# UNIFIED BOOK UI FRAMEWORK — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> Based on all previous prompts, I want to create a prompt that properly integrates each feature into UI frameworks that are easy to navigate through items like a book for each new feature to be tracked cleanly.

**How this prompt applies the brief:**
- **"Integrates each feature"** → every module in this project registers its screens as chapters and pages of one in-game book, the **Realm Ledger**, through a single page registry (section 6). Modules stop building their own top-level windows.
- **"Easy to navigate... like a book"** → table of contents, ribbon bookmarks per chapter, page turning, back and forward history, hyperlinks, search, and an index (section 3), with a three-click rule.
- **"For each new feature to be tracked cleanly"** → one alert system, one queue of decisions awaiting the player, pinned HUD trackers, unread markers, "Where you left off" and "Since you last looked" summaries, and a Chronicle timeline (section 4).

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

# PROJECT RULE: SINGLE-PLAYER VERIFICATION AUDIT
Before building anything, verify that the whole project (prompts 00–10 and any code already written) is designed for a single-player offline world. Where it is not, produce the plan that makes it so. This rule is owned by this module and applies project-wide.

## Checklist
Answer each question for every module, with evidence (prompt section or file path):
1. Does any feature require more than one human player?
2. Does any feature assume the world keeps running while the player is absent, or that a player can be "offline" while the world runs?
3. Does any timer use real-world time?
4. Does any feature call an online service?
5. Does any per-tick budget assume a dedicated server's CPU, rather than one PC running both the client and the integrated server?
6. Does any setting assume a server administrator rather than the player?
7. Does any data live outside the world save?
8. Does anything break when the game pauses, when the player sleeps, or when time is changed by command?
9. Does any client-only code sit in common code (it would crash if loaded on a dedicated server)?
10. Is any UI designed for several viewers, such as shared screens or per-player permissions?

## How to convert
| Finding | Fix |
| --- | --- |
| Multiplayer-only feature (player-versus-player war, multi-owner factions, ranks for other players, rival human suitors) | Remove from scope, or move behind a disabled `multiplayer` flag that is not designed or tested; use a single-owner model |
| Logic for an "offline" player (regency while offline, `ignoreWhenOffline`, "while you were away") | Re-express in in-game terms: "away from the settlement" (distance), "since you last looked," or "where you left off." No offline catch-up |
| Real-time timers | Convert to in-game ticks or days |
| Online calls | Remove, or make optional with a working offline fallback |
| Dedicated-server budgets | Restate against a mid-range PC running client and integrated server together; move heavy work off the main thread |
| Administrator-only settings | Expose as world settings in the Ledger's Settings chapter |
| Data outside the world save | Move into world saved data or world attachments |
| Pause or time-skip bugs | Key schedules to total ticks; handle time-of-day jumps explicitly; test pause, sleep, and `/time` |
| Client code in common code | Move it to client-only classes, following NeoForge's side rules |

## Known findings to verify and fix
The audit must confirm each item below and list its fix:
- **Relationship System:**
  - Multiplayer rules: one partner across players; rival human suitors.
  - `officersCanLead` and `ignoreWhenOffline`.
  - The spouse penalty for a player "away/offline 7 in-game days." Re-express it as days away from the colony.
- **Factions core (NPC Nations and Diplomacy):**
  - "No measurable TPS loss on a mid-range server."
  - Mapping diplomatic standing onto colony ranks for other players.
- **Logistics Redesign:** per-tick budgets stated for a server.
- **01 Government v2:**
  - Regency "when the player is offline."
  - Player-versus-player war.
  - Officers resolving colony events.
- **02 Factions:**
  - Multiplayer membership ranks.
  - Members leaving with their settlements.
  - "Can a player belong to more than one faction?"
- **03 Territory:**
  - Per-player sync bandwidth budget.
  - The server-side sharing parts of existing map addons.
- **06 Economy:** duplication tests "across logout" become tests across save and reload.
- **08 Capitals:** a capital lost because "its owner leaves a multiplayer faction."
- **00 Shared Rules:** Rule 5's "server" wording. Clarify it as the integrated server in single-player.

## Output
- A **Single-Player Audit Report** (Deliverables).
- This module applies the fixes it owns.
- Every other fix is written as a change request addressed to its module, with the exact prompt section to edit.

# ROLE
You are a senior Minecraft UI engineer (NeoForge, MineColonies' BlockUI) and an information architect who has shipped strategy-game interfaces. You will build the **Realm Ledger**: one book-style interface that integrates every feature of this project, is easy to navigate, and lets players track everything cleanly.

# RELATIONSHIP TO OTHER MODULES
This module owns all faction-wide UI entry points. Every other module registers chapters, pages, alerts, trackers, search entries, and Codex articles through the registry API in section 6.
- **Hut windows stay native:** building windows (a hut's own GUI) stay in MineColonies' normal UI and are cross-linked from the book.
- **Retired screens:** section 7 lists which earlier screens become book pages and which keybinds are retired.

# VERIFIED CONTEXT
- **BlockUI:** MineColonies' UI framework. Each screen is an XML layout plus a backing Java `Window` class for callbacks and data ([BlockUI on CurseForge](https://www.curseforge.com/minecraft/mc-mods/blockui)).
- **Patchouli** ([Modrinth](https://modrinth.com/mod/patchouli)):
  - Data-driven guidebooks ("no code required").
  - A template system for custom page types.
  - Bookmarkable entries.
  - Advancement-driven unlocking.
  - Lists Minecraft 1.21–1.21.1 and the NeoForge platform, but the page does not pair NeoForge with 1.21.1 explicitly. Verify.
  - The page does not mention search or live data.
- **Modonomicon** ([docs](https://klikli-dev.github.io/modonomicon/docs/intro)):
  - Datapack-defined books with two views: a quest-map style 2D category view and a Patchouli-style index view.
  - Mods can add custom page types.
  - Docs cover 1.21.1; the loader is not stated. Verify.
  - The docs do not mention live data, search, or bookmarks.
- **Conclusion:** neither guidebook mod is confirmed to display live server data (treasuries, war timers, relations). Live pages therefore need BlockUI or custom screens. A guidebook mod may still suit static Codex articles (Phase 0 decides).
- **Keybind conflicts:** the "Xaero's World Map x MineColonies" addon uses **K** and **J** ([listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)).

# PHASE 0 — GROUND TRUTH
1. **BlockUI capabilities**, with file paths:
   - Custom widgets.
   - Scroll views.
   - Rich text with clickable spans.
   - Item and entity rendering inside windows (for portraits).
   - Image textures.
   - Animations (page turns).
   - Keyboard input.
   - Behavior at GUI scales 1–4 and on small screens.
2. **Whether a MineColonies hut window can be opened remotely** (from the book, away from the building), and under what permissions. This decides which deep links open hut windows and which only locate the building.
3. **Patchouli and Modonomicon on 1.21.1 NeoForge:**
   - Confirm exact versions.
   - Check whether either can host custom page types fed by live, server-supplied data.
   - Check whether either can embed or deep-link to BlockUI screens.
   - Recommend one framework for the static Codex, or BlockUI throughout.
4. **NeoForge HUD overlay registration** for the tracker widget, and how to avoid overlapping MineColonies' and Xaero's HUD elements.
5. **How MineColonies' own windows look:** textures, fonts, colors, and widget styles, so the book matches them.
6. **Pause behavior:** whether BlockUI windows pause the single-player game, and how to make the Ledger pause it while open (a setting).
7. **Time counters:** what sleeping and the `/time` command do to the time-of-day and total-tick counters.
8. **Config storage:** where NeoForge stores server-type configs for a single-player world, and how to edit them from an in-game screen.

# DESIGN GOALS
- **One front door.** One key and one book reach every feature.
- **Book metaphor, not a spreadsheet.**
  - Two-page spreads.
  - Ribbon bookmarks along the edge, one per chapter.
  - Page numbers.
  - Each chapter opens on a cover page that summarizes its status in one line.
- **Three-click rule.** Any page is reachable within three clicks of the table of contents. Any pending decision is reachable within one click of the opening page.
- **Consistent everywhere.** The same components, colors, icons, and wording across all chapters.
- **Respect intelligence.** Pages show only what the player is entitled to know (discovery, intelligence levels, permissions). The server filters data before it reaches the client.

# 1. THE REALM LEDGER
- **Opening:** a primary keybind, plus an optional physical book item.
  - The item is given when the player founds their faction, and can be re-crafted.
  - The keybind is the default way in. Choose a key after the conflict check and register it.
- **Opening page:** opens to **Today** the first time each session. After that it opens to the last page viewed.
- **Visual style:**
  - MineColonies' textures and palette on a parchment book frame.
  - Faction banner and color on the cover.
  - The book's title shows the faction's name.
- **Scaling:** works at GUI scales 1–4. On narrow screens it collapses from two-page spreads to a single page.

# 2. INFORMATION ARCHITECTURE

| Chapter | Owner module | Pages |
| --- | --- | --- |
| **Today** (front page) | 09 | Decisions awaiting you; critical alerts; pinned trackers; latest Chronicle entries; "Where you left off" on world load; "Since you last looked" per chapter |
| **I. Realm** | 02, 04 | Faction overview: leader, government, religion, goals; Balance of Power with pillar bars and trend; faction network and connectivity; statistics |
| **II. Settlements and Provinces** | 02, 05, 08, 10 | Province list → province page (regions, Provincial Decrees, public order) → settlement page (tier, population, Allegiance, buildings, core buildings, governor, garrison) → outposts |
| **III. Government** | 01 | Stats (Stability, Legitimacy, Authority, Influence, War Support); council portraits and ministries; policies and decrees; succession; reforms; historical institutions (captives, levies, taxes) |
| **IV. Diplomacy** | Factions core, 01, 04, 10 | Met factions (cards with leader portraits); leader page (agendas, traits, attitude breakdown, Reliability); treaties; deals in progress; grievances; promises; minor factions and envoys; coalitions |
| **V. War** | 01, 10 | Active wars; war goals and war score; sieges and occupation timers; captives and ransom; allies' contributions; peace proposals |
| **VI. Territory** | 03, 10 | Schematic map with regions, provinces, borders, contested areas; adjacency report; "Open on Xaero's World Map" |
| **VII. Economy** | 06 | Treasury and history; income and expenses; markets and prices; trade contracts and caravans; exchange mode; storehouses |
| **VIII. Faith** | 07 | State religion; composition; devotion; customs calendar; clergy, missionaries, congregations abroad; policy toward minorities |
| **IX. Logistics** | Logistics Redesign | Dispatch summary; KPIs (lead time, backlog, stockouts); depot and stock alerts; link to the Dispatch Board hut window |
| **X. People** | Relationship System, Smarter Citizens | Relationship journal; family trees; notable citizens; marriages, births, grief; citizen decision explanations; hazard reports |
| **XI. Chronicle** | 09 (all modules write to it) | Filterable timeline of every notable event, by chapter, faction, settlement, and date |
| **XII. Codex** | 09 (all modules write to it) | Encyclopedia: mechanics glossary; Historical Basis articles with sources (Rule 1); every in-game term links here |
| **Index and Settings** | 09 | A–Z index of all pages and terms; keybinds; display options (scale, colorblind palette, text size); **World Settings** (every module's world options, editable in game); pause-while-open toggle |

- **Page templates every chapter must use:**
  - **Cover:** chapter status line and quick links.
  - **List:** sortable, filterable table.
  - **Detail:** one entity.
  - **Dashboard:** stat bars and sparklines.
  - **Timeline.**
  - **Map.**
  - **Codex article.**
  - **Decision card.**

# 3. NAVIGATION
| Feature | Behavior |
| --- | --- |
| Table of contents | First spread after Today; chapter names with page ranges and status badges |
| Ribbon bookmarks | One colored ribbon per chapter along the edge; click to jump; unread dot when something changed |
| Page turning | Arrows, mouse wheel, and arrow keys; short page-turn animation (skippable) |
| Breadcrumb | Top of each page, for example "Diplomacy › Frostholm › Treaties"; each part clickable |
| Back and forward | Browser-style history (mouse side buttons and keys) |
| Hyperlinks | Every faction, settlement, citizen, building, term, and event name is a link to its page or Codex article |
| Search | One search box across all pages, entities, and Codex articles; results grouped by chapter |
| Personal bookmarks | Pin any page; pinned pages appear on Today |
| In-world actions | "Show on map" (Xaero waypoint, soft dependency); "Locate building" (particle trail or waypoint); "Open hut window" where permitted (Phase 0) |
| Memory | Remembers the last page in each chapter and the scroll position |
| Keyboard | Every action reachable by keyboard; listed in Settings |

- **Measurable:** the three-click rule is tested with scripted UX tasks (Deliverables).

# 4. TRACKING

## 4.1 Alerts
- **One alert system for every module.** Each alert has:
  - A priority: **Critical** (red), **Decision** (gold), or **Info** (grey).
  - A one-line message.
  - A deep link.
  - An expiry.
  - The module that raised it.
- **Display:**
  - Critical alerts show a toast.
  - All alerts appear on Today and on their chapter's ribbon as an unread dot.
- **Grouping:** related alerts collapse into one line, for example "3 caravans delayed."
- **Player control:** mute alert types per chapter in Settings.

## 4.2 Decisions awaiting you
- **One queue for every player-resolved event** across all modules:
  - Relationship events.
  - Diplomatic proposals and events.
  - Government events.
  - Religion incidents.
  - Logistics escalations.
- **Decision card:**
  - Title.
  - Participant portraits.
  - Time left.
  - Description.
  - Choices with previews (per each module's `eventPreview` setting).
  - Link to the full context page.
- **Order:** by urgency (time left × priority).
- **Opening:** the earlier standalone event windows open as this same card.

## 4.3 Trackers (HUD)
- **Pinning:** pin up to 5 items to an on-screen tracker. Examples:
  - Siege or occupation timer.
  - Core building construction.
  - Ransom deadline.
  - Election or Thing date.
  - Festival.
  - Treaty expiry.
  - Caravan arrival.
  - Allegiance of a wavering settlement.
- **Each tracker shows:** an icon, a label, and a progress bar or countdown.
- **Interaction:** clicking a tracker (in the chat or inventory screen) opens its page.
- **Placement:** position, scale, and opacity are configurable, and the tracker avoids other HUD elements (Phase 0).

## 4.4 Chronicle
- **Contents:** every module writes notable events, each with:
  - Date (in-game day).
  - Chapter tag.
  - Entities involved (linked).
  - One-line summary.
- **Filters:** chapter, faction, settlement, entity, and date range.
- **Retention:** configurable. Older entries compress into monthly summaries.

## 4.5 Status at a glance
- **Chapter covers:** each cover shows a one-line status. For example:
  - "Economy: +142 emeralds per day; 2 markets short of bread."
  - "War: 1 active war; siege of Ravensholm, 2 days to surrender."
- **"Where you left off":** on loading the world, Today lists the open decisions, pinned trackers, and last Chronicle entries from the previous play session. Nothing happens while the game is closed, so there is nothing else to report.
- **"Since you last looked":** each chapter marks what changed since the player last opened it.

# 5. DESIGN SYSTEM

## 5.1 Components (shared library)
| Component | Use |
| --- | --- |
| Stat bar | Value, range, color by band; hover shows the last change and its reason (the Relationship prompt's rule) |
| Portrait card | Rendered head or layered sprite (01), name, title, banner |
| Faction chip | Banner, name, standing color |
| Treaty chip | Icon and remaining time |
| Table | Sortable columns, filter chips, pagination |
| Sparkline | 7- or 30-day trend inside a row or stat |
| Timeline | Chronicle and history pages |
| Decision card | Section 4.2 |
| Map panel | Schematic map with layers (03, 10); link to Xaero |
| Codex link | Dotted-underline term that opens its Codex article |

## 5.2 Visual language
- **One shared color set for meaning:**
  - Standing tiers.
  - Relationship tiers.
  - Alert priorities.
  - Positive and negative changes.
  - **Never color alone:** always pair color with an icon or text.
- **One icon set:** factions, settlement tiers (capital crown, province capital, minor settlement, walled outpost), treaties, religions, resources, alerts.
- **Text:** follows MineColonies' fonts and sizes. Long translations wrap rather than overflow.

## 5.3 Accessibility
- A colorblind-safe palette option.
- Text size option.
- All interactive elements reachable by keyboard.
- Tooltips on every icon.

# 6. INTEGRATION CONTRACT (REGISTRY API)
Modules integrate only through this API.

```java
LedgerAPI.registerChapter(ChapterDef chapter);      // id, title key, ribbon color, icon, order
LedgerAPI.registerPage(PageDef page);               // chapter, template, data provider, permissions
LedgerAPI.registerAlertSource(AlertSource source);  // raises alerts with priority and deep links
LedgerAPI.registerDecisionSource(DecisionSource s); // pushes player-resolved events into the queue
LedgerAPI.registerTrackable(TrackableType type);    // items players can pin to the HUD
LedgerAPI.registerSearchProvider(SearchProvider p); // entities and terms for search and the index
LedgerAPI.registerCodexEntry(CodexEntry entry);     // article text keys and Historical Basis sources
LedgerAPI.registerDeepLink(DeepLinkHandler h);      // resolves link ids to pages or in-world actions
LedgerAPI.chronicle(ChronicleEntry entry);          // writes to the Chronicle
```

- **Signatures above are illustrative.** Design the real API and version it.
- **Data providers:**
  - Run server-side.
  - Build a snapshot filtered by discovery, intelligence, and permissions.
  - Send it on page open.
  - Send incremental updates while the page stays open.
- **Client cache:** per page, with a size budget.
- **Ownership rule:** a module that needs a new kind of screen adds a page template to the shared library. It never adds its own top-level window.

# 7. MIGRATION OF EARLIER SCREENS
| Earlier screen (prompt) | In the Realm Ledger |
| --- | --- |
| Relationship Journal and its keybind J (Relationship) | People chapter; **J retired** |
| Citizen window Relationships tab (Relationship) | Stays in the citizen window; mirrored in People |
| Town Hall Social tab (Relationship) | Stays as a local view; links to People |
| Relationship event windows (Relationship) | Decision cards (section 4.2) |
| Town Hall Diplomacy module (Factions core) | Diplomacy chapter |
| World map view, Projects board, Trade board, Ledger (Factions core) | Territory, Economy, and Diplomacy chapters; Ledger → Chronicle |
| Dispatch Board, Courier Roster (Logistics) | Stay in the Dispatch Office hut window; summary and KPIs in Logistics chapter |
| KPI panel, Network map (Logistics) | Logistics chapter |
| Government tab, War Room (01) | Government and War chapters |
| Diplomatic conversation window (01) | Stays; opened from Diplomacy |
| Faction panel and its keybind (02) | Merged into the book; the book's key replaces it |
| Map layers (03) | Stay on Xaero's maps; schematic map in Territory |
| BoP screens, world ranking (04) | Realm and Diplomacy chapters |
| Outpost hub window (05) | Stays as a hut window; listed in Settlements |
| Treasury, Market, Storehouse windows (06) | Stay as hut windows; summaries in Economy |
| Religion tab, codex (07) | Faith chapter; Codex chapter |
| Core Buildings window (08) | Capital page in Settlements |
| Decision explanations, hazard reports (Smarter Citizens) | People chapter; hazard alerts |

- **Keybind registry:** one primary key opens the book. Chapter hotkeys exist but are unbound by default. Xaero layer toggles stay with the map modules.

# PERFORMANCE
- Pages load lazily.
- The server builds snapshots only for open pages.
- Updates are throttled (default at most 2 per second per open page).
- Search runs on the client over a compact index the server sends and updates.
- **Single-player budgets:** the client and the integrated server share one PC.
  - Snapshot building and search indexing never run on the render thread.
  - No Ledger action may cause a frame hitch over 5 ms.
- Budgets:
  - Book open time under 100 ms on a mid-range PC.
  - Snapshot under 32 KB per page.
  - State both figures and measure them.

# DELIVERABLES
1. Phase 0 Ground Truth report and the framework decision (BlockUI throughout, or BlockUI plus a static guidebook mod for the Codex), with reasons.
2. Information architecture document: final chapter and page tree, page templates, and the three-click path for every page.
3. Design system: component specs, color tokens, icon list, and mockups (XML layouts or screenshots) for every template at GUI scales 1–4.
4. Buildable NeoForge module with packages: `api` (registry), `book` (shell, navigation), `pages` (templates), `components`, `alerts`, `decisions`, `trackers` (HUD), `chronicle`, `codex`, `search`, `net`, `data`, `config`.
5. Integration adapters for every existing module, showing their screens registered as pages (section 7).
6. `en_us.json` for all UI text; a pseudo-locale for overflow testing.
7. **UX test plan with scripted tasks and pass criteria.** For example:
   - "Find Frostholm's leader's hidden agenda."
   - "Resolve the oldest pending decision."
   - "Pin the siege timer."
   - "Open the Historical Basis for the Jarldom."
   - Each must complete within three clicks of the table of contents.
8. **Tests:**
   - Server filtering (no hidden data reaches the client).
   - Deep links resolve.
   - Alerts expire.
   - Trackers, alerts, and pending decisions survive save and reload, mid-timer.
   - Timers freeze while the game is paused.
   - Book works without Xaero's maps.
9. Accessibility and localization check results.
10. **Single-Player Audit Report:** checklist answers for every module with evidence, findings, fixes applied by this module, and change requests for the others (see the Project Rule above).
11. Risk register and open questions.
12. **Phased roadmap with exit criteria:**
    - Phase 0: Ground truth, framework decision, and the Single-Player Audit Report.
    - Phase 1: Book shell, table of contents, ribbons, page turning, breadcrumb, history.
    - Phase 2: Registry API and the Today, Realm, and Diplomacy chapters.
    - Phase 3: Remaining chapters and the migration of earlier screens.
    - Phase 4: Alerts, decision queue, HUD trackers, Chronicle, "Where you left off," "Since you last looked."
    - Phase 5: Codex, search, index.
    - Phase 6: Accessibility, localization, performance, UX testing.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Physical book item and keybind:** default both, with the keybind as the main way in.
- **HUD tracker limit:** default 5 pinned items.
- **Codex framework:** BlockUI by default, unless Phase 0 shows a guidebook mod adds clear value without breaking live links.
- **Do the earlier standalone event windows still exist?** Default: they open as decision cards; no separate window.
- **Chronicle retention:** default 120 in-game days in full detail, then monthly summaries.
- **Pause the single-player game while the Ledger is open?** Default: yes, as a setting.
- **Multiplayer:** out of scope. The code stays side-safe, but no feature is designed or tested for it.

# SOURCES
- [BlockUI](https://www.curseforge.com/minecraft/mc-mods/blockui)
- [Patchouli](https://modrinth.com/mod/patchouli)
- [Modonomicon documentation](https://klikli-dev.github.io/modonomicon/docs/intro)
- [Xaero's World Map x MineColonies](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)
