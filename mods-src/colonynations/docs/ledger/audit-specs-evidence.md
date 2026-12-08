# Single-Player Audit, spec half (spec 09 Realm Ledger, Phase 0)

Evidence appendix of [single-player-audit.md](single-player-audit.md). Two corrections were made after the audit,
once Phase 0 had checked NeoForge's config code (ground-truth section 8): CR-00-2 and CR-CM-4 no longer say that single
player keeps server configs per world (it does not, by default). Section 8's open facts are updated at the end.

Date: 2026-12-08. Read-only audit; nothing in the repo was changed.
Rule audited: `docs/specs/factions/09_Unified_Book_UI_Prompt.md`, sections "TARGET ENVIRONMENT: SINGLE-PLAYER OFFLINE WORLD" and
"PROJECT RULE: SINGLE-PLAYER VERIFICATION AUDIT" (10-question checklist, "How to convert" table, "Known findings to verify and fix").

Scope (paths from the repo root):

| Short name | File | Mod |
|---|---|---|
| 00 | `docs/specs/factions/00_Shared_Project_Rules.md` | all |
| REL | `docs/specs/MineColonies_Relationship_System_Subagent_Prompt.md` | colonyrelations |
| FC | `docs/specs/MineColonies_NPC_Nations_and_Diplomacy_Subagent_Prompt.md` ("Factions core") | colonynations |
| LOG | `docs/specs/MineColonies_Logistics_Redesign_Subagent_Prompt.md` | colonyfreight |
| 01 to 08 | `docs/specs/factions/01_...` to `08_...` | colonynations modules |
| 09 | `docs/specs/factions/09_Unified_Book_UI_Prompt.md` (self-consistency) | Realm Ledger |
| CM | `mods-src/colonyminds/docs/01-architecture.md` to `06-performance.md` (no spec file exists) | colonyminds |
| 10 | `10_Faction_Settlement_Overhaul_Prompt.md` | **not audited: the file does not exist** (09, section MODULE MAP, lists it) |

Method: every file above was read in full; then a keyword sweep (multiplayer, offline, online, restart, logout, admin, server,
second, minute, TPS, per second, permission) over all of them. Quotes are copied verbatim and shown between « and »
(each 25 words or fewer). Answers: **Yes** = the spec has the problem; **Partly** = partly, or the wording leaves it open;
**No** = not found. Facts from outside the specs that still need Phase 0 checks are marked `UNVERIFIED`.

Fix codes (from 09, "How to convert"):

| Code | Finding | Fix (09's wording) |
|---|---|---|
| F1 | Multiplayer-only feature | Remove from scope, or move behind a disabled `multiplayer` flag that is not designed or tested; use a single-owner model |
| F2 | Logic for an "offline" player | Re-express in in-game terms: "away from the settlement" (distance), "since you last looked," or "where you left off." No offline catch-up |
| F3 | Real-time timers | Convert to in-game ticks or days |
| F4 | Online calls | Remove, or make optional with a working offline fallback |
| F5 | Dedicated-server budgets | Restate against a mid-range PC running client and integrated server together; move heavy work off the main thread |
| F6 | Administrator-only settings | Expose as world settings in the Ledger's Settings chapter |
| F7 | Data outside the world save | Move into world saved data or world attachments |
| F8 | Pause or time-skip bugs | Key schedules to total ticks; handle time-of-day jumps explicitly; test pause, sleep, and `/time` |
| F9 | Client code in common code | Move it to client-only classes, following NeoForge's side rules |

---

## 1. Main findings

1. **Hard multiplayer features remain in four specs**: REL (other players romance citizens; a Phase 1 exit test needs two
   players), 01 (player-versus-player war), 02 (a whole section, "1.2 Membership and owners (multiplayer)": invitations, Lord and
   Member ranks, leaving with settlements, second faction), 08 (capital lost when "its owner leaves a multiplayer faction";
   generator determinism justified by "multiplayer clients"). Fix F1 everywhere; 02's section needs a rewrite to a single-owner model.
2. **Offline-player logic in three places**: REL (`ignoreWhenOffline`, spouse penalty "away/offline"), 01 (Regency "when the player
   is offline"), CM design docs (autonomous upgrades need "the colony owner or an officer ... online"). Fix F2.
3. **Every numbered spec (00 to 09) repeats Rule 5 ("server-side") and Rule 8 ("server config")** word for word, so the 00 fix must
   be mirrored into all ten copies, or 00 must say the copies defer to it on these two rules.
4. **No spec except 09 says how sleep, `/time` and pause affect "daily", "hourly" or time-of-day schedules.** The most exposed are
   07 (services and festivals at set times), REL (hourly social rolls, wedding at noon), 06 (citizen trade during leisure) and CM
   (rest need from `timeOfDay`). 09's own default ("daily systems count elapsed total ticks") does not yet cover schedules that
   are tied to the time of day.
5. **Unitless or real-time durations**: REL "once per second"; FC envoy "travel time" and letter "delivery delay"; LOG "wait
   time"/"lead time"/"batched intervals"; 01 siege "a set time" and truce "configurable period"; 08 "cooldown"; CM states several
   timers in seconds and minutes. Fix F3 (state them in ticks or in-game days).
6. **Budgets with no reference hardware**: FC says "mid-range server" (known item, confirmed). REL, LOG, 03 and CM state ms/tick
   targets without naming the machine; 03 adds a per-player bandwidth budget; 08 runs a building generator at runtime with no
   thread or budget. Fix F5.
7. **Admin wording**: 01 "server owners", 03 "admin command" and "for admins", 07 "for servers that prefer it", 08 "an admin
   command ... in a test world", FC "Commands for admins", CM `colonyminds-server.toml`. Fix F6. Note (general knowledge,
   `UNVERIFIED` here): op-level commands only work in a single-player world with cheats allowed, so nothing should be reachable
   only by command.
8. **Data outside the world save**: 08 exports generated blueprints into a style-pack folder and caches them "per pack version"
   (outside the world; acceptable only as a regenerable cache); 03 stores territory "in region files" (location unstated); 09 does
   not say where personal bookmarks, last page and "since you last looked" markers live. Fix F7.
9. **Spec 09 is mostly consistent with its own rule**, with five gaps it should fix itself: "permissions" in page filters (it
   also says "no per-player permission logic"), a real-time update throttle and animations against "never real-world time", a
   100 ms open time against a 5 ms frame-hitch limit, time-of-day schedules not covered by the total-ticks default, and the open
   question whether a paused integrated server still answers page requests.
10. Known list (17 items, 18 rows because the REL partner item is split into 1a and 1b): 14 confirmed, 3 different (1b: the
    rival-suitor event also fits a citizen rival; 5: FC rank mapping still makes sense with one player; 6: the LOG budget names
    no server, it names no machine at all), and 1 not found where listed (9: "officers resolving colony events" is in REL, not
    01). 23 further items found (section 6).

---

## 2. Overview matrix

Y = Yes, P = Partly, N = No. Questions: 1 more than one human; 2 world runs while absent / offline player; 3 real-world timer;
4 online service; 5 dedicated-server budget; 6 administrator setting; 7 data outside world save; 8 pause, sleep or `/time` breaks
it; 9 client code in common code; 10 UI for several viewers or per-player permissions.

| Spec | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| 00 | N | N | N | N | P | P | N | P | P | N |
| REL | Y | Y | P | N | P | Y | N | P | P | Y |
| FC | P | P | P | N | Y | Y | N | P | P | P |
| LOG | N | N | P | N | P | P | N | P | N | P |
| 01 | Y | Y | P | N | P | Y | N | P | P | P |
| 02 | Y | N | N | N | N | P | N | P | P | Y |
| 03 | N | N | N | N | P | Y | P | P | N | P |
| 04 | N | N | N | N | N | P | N | P | N | N |
| 05 | N | N | P | N | N | P | N | P | N | N |
| 06 | P | P | N | N | N | P | N | P | N | N |
| 07 | N | N | N | N | N | Y | N | P | N | N |
| 08 | Y | N | P | N | P | Y | P | N | N | N |
| 09 | N | N | P | N | P | N | P | P | N | P |
| CM | N | P | P | P | P | Y | N | P | N | P |

---

## 3. Per-spec answers

Evidence format: section heading, then the quote. "CR" points to section 4 (change requests).

### 3.1 00 Shared Project Rules (`factions/00_Shared_Project_Rules.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | SHARED TERMINOLOGY: «A political entity, AI or player, with a leader, government, culture, religion, capital, settlements, outposts, territory, emerald treasury, and Balance of Power.» | Nothing needs a second human. | |
| 2 | N | None found (sweep for offline, online, restart, logout). | | |
| 3 | N | No timers in the rules. | Rules are silent on time units (see Q8). | CR-00-4 |
| 4 | N | None found. | | |
| 5 | P | RULE 5: «Heavy work runs on time-sliced schedulers with stated per-tick budgets, measured with the NeoForge profiler.» | No reference machine, no worker-thread rule (F5). | CR-00-1 |
| 6 | P | RULE 8: «Every system can be disabled in server config, and its key numbers are configurable.» | "Server config" reads as an admin file (F6). Repeated verbatim in 01 to 09. | CR-00-2 |
| 7 | N | RULE 6: «All data is namespaced, versioned, and migratable.» | Nothing places data outside the world, but no rule says where data lives (F7, preventive). | CR-00-3 |
| 8 | P | None found. | No rule on pause, sleep, `/time`; 09's rule is not referenced (F8). | CR-00-4 |
| 9 | P | RULE 3: «Use public APIs and events first. Keep every Mixin minimal, listed, and justified.» | No side-safety rule for client code (F9). | CR-00-5 |
| 10 | N | None found. | | |

Also: RULE 5: «All simulation runs server-side. Clients receive only what UI needs.» (known item, confirmed; CR-00-1).
Intro: «Each numbered prompt (01–08) repeats the rules in full so it can be sent on its own.» so every fix to Rules 3, 5, 6, 8
must be mirrored in each copy. Precedence: «On its own topic, a numbered prompt (01–08) overrides the older prompts.» 00 does not
mention 09 or its project-wide single-player rule (CR-00-4).

### 3.2 REL Relationship System (`MineColonies_Relationship_System_Subagent_Prompt.md`, mod colonyrelations)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | Y | 6. Player and colony leader relationships: «Other players can befriend and romance, but leader actions/bonuses belong to the owner.» Also «a citizen can be Courting/Engaged/Married to only one party. Two parties courting one citizen → Rival Suitors event.» ROADMAP Phase 1: «Exit: two players build friendships that survive a restart.» 2. Hard guardrails: «One active marriage per citizen and per player.» | Multi-player romance rules and a two-player exit test (F1). Single-owner model: the player is the only human party. | CR-REL-1, CR-REL-4 |
| 2 | Y | 6.: «player away/offline 7 in-game days → spouse −1 happiness/day.» 11. Data, networking, persistence: «With `ignoreWhenOffline` off (default), event windows pause while no permitted player is online.» | Offline-player logic (F2). Distance-based "away"; event windows count in-game time and freeze on pause. | CR-REL-2, CR-REL-3 |
| 3 | P | 11.: «social scheduler runs once per second, evaluating 1/60 of a colony's citizens per run» | Interval in real seconds (F3): every 20 ticks. | CR-REL-5 |
| 4 | N | None found. | | |
| 5 | P | 11.: «Target < 0.5 ms/tick for 150 citizens, measured with the NeoForge profiler.» | No reference machine (F5). | CR-REL-6 |
| 6 | Y | 12. Formulas: «Server config keys and defaults:»; 2. Hard guardrails: «Separate toggles: `enableRomance`, `enablePlayerRomance`, `enableMarriage`, `enableBreakups`.» | Admin-file settings (F6): world settings in the Ledger. | CR-REL-7 |
| 7 | N | 11.: «World `SavedData` per colony: `colonyrelations_<colonyId>`»; «NeoForge data attachment on the player» | Both live in the world folder (the player attachment is saved with the player data in the world, general knowledge). | |
| 8 | P | 5. Citizen-to-citizen life paths: «Each citizen evaluates one social action per in-game hour during leisure time via weighted roll over allowed actions.» «Ceremony at Town Hall at noon with off-duty citizens»; 11.: «lazy stat drift (catch up on read); event condition checks every 6 in-game hours.» | Hourly rolls, a noon ceremony and catch-up drift with no rule for sleep or `/time` jumps (F8). | CR-REL-8 |
| 9 | P | 10. UI: «Minimal Mixin on citizen main window (MindOfTheColony pattern), unless a supported tab API exists»; «Keybind (default J) \| Relationship Journal \| NeoForge key mapping» | Client-only hooks named, no side rule (F9). J is retired by 09. | CR-REL-9 |
| 10 | Y | 11.: «Permissions: colony events resolved by owner (+ officers if `officersCanLead`); personal events only by the involved player.» 6.: «Officers can lead when `officersCanLead` is on.» | Per-player permission logic (F1). | CR-REL-3 |

### 3.3 FC Factions core (`MineColonies_NPC_Nations_and_Diplomacy_Subagent_Prompt.md`, mod colonynations)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | P | VERIFIED CONTEXT: «MineColonies colonies assign other players roles such as Officer, Friend, Neutral, or Hostile»; A1. Data model: «each player colony is automatically a nation (single-settlement by default; config to group a player's colonies into one nation).» | Framed for several players; 02 already replaced the per-colony nation with one player faction. Wording only (F1). | CR-FC-2 |
| 2 | P | PHASE 0 item 3: «Colony ticking behavior when chunks are unloaded; what MineColonies simulates offline.» | "Offline" means unloaded chunks; wording only (F2). | CR-FC-3 |
| 3 | P | B1. Discovery and communication: «Travel time scales with distance; envoys can be lost to hostile mobs.» «sends written proposals with a delivery delay.» | Units unstated (F3): in ticks or in-game days. | CR-FC-6 |
| 4 | N | None found (Trade Post coins are a mod, not a service). | | |
| 5 | Y | HARD CONSTRAINTS: «support at least 30 AI settlements in a world without measurable TPS loss on a mid-range server.» | Dedicated-server budget (F5). Known item. | CR-FC-1 |
| 6 | Y | DATA, PERSISTENCE, NETWORKING: «Commands for admins and testing: list/inspect nations, force-spawn a settlement, set relations, trigger events, advance simulation days.» HARD CONSTRAINTS: «Every system toggleable in config; spawn density and diplomacy AI aggressiveness tunable.» | Admin commands and config (F6). | CR-FC-4 |
| 7 | N | DATA, PERSISTENCE, NETWORKING: «World `SavedData` for nations, settlements, relations, treaties, projects, ledgers; versioned with migrations.» | | |
| 8 | P | A4. Growth simulation: «Abstract economy tick (e.g., once per in-game day per settlement)» | Daily tick with no rule for sleep or `/time` (F8). | CR-FC-5 |
| 9 | P | UI: «supported module API if available; otherwise a minimal Mixin with graceful fallback to a command/keybind»; «Optional JourneyMap/Xaero waypoints for known settlements (soft dependency).» | Client hooks, no side rule (F9; covered by CR-00-5). | CR-00-5 |
| 10 | P | A5. Interaction with players on the ground: «for the settlement's colony where possible: Hostile (no access) → Neutral (walk, no building) → Friend (trade, use public buildings)»; B6. AI-to-AI diplomacy: «Notable changes are announced to players who know both nations.» | Rank mapping still works with one player (it sets the player's rank in AI colonies). Keep it; drop multi-player wording. | CR-FC-2 |

### 3.4 LOG Logistics Redesign (`MineColonies_Logistics_Redesign_Subagent_Prompt.md`, mod colonyfreight)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | ROLE: «clear tools for the player to organize colony logistics.» | | |
| 2 | N | None found. | | |
| 3 | P | B3. Priority classes and fairness: «each task's effective priority rises with wait time so nothing starves.» HARD CONSTRAINTS: «the dispatch solver runs in batched intervals with a hard per-tick time budget» | Wait time, lead time, ETA and intervals have no unit (F3): game ticks. | CR-LOG-2 |
| 4 | N | None found. | | |
| 5 | P | HARD CONSTRAINTS: «target < 1 ms per tick for a 150-citizen colony with 15 couriers»; «Server-authoritative; the dispatcher runs server-side only.» | Budget has no reference machine (F5). Known item: different (it does not say "server", it names no machine). | CR-LOG-1 |
| 6 | P | B4. Assignment and batching: «per (courier, batch), with weights in config.» HARD CONSTRAINTS: «a per-colony switch reverts to native courier behavior without data loss.» | Weights' config location unstated (F6); the per-colony switch is already player-facing. | CR-LOG-3 |
| 7 | N | DATA, NETWORKING, PERSISTENCE: «Per-colony `SavedData` (or verified safe colony data extension) for districts, depots, zones, stock rules, task board, reservations, ledger, KPIs» | | |
| 8 | P | WORKSTREAM C: «Stockouts per day»; «Show 7-day trends.»; A2. Storage zones: «flag dead stock (no requests in N days)» | Daily KPIs and aging clocks with no pause or sleep rule (F8). | CR-LOG-2 |
| 9 | N | WORKSTREAM C: «expected lead time for that building's open requests and its district.» | Windows only; covered by CR-00-5. | |
| 10 | P | DATA, NETWORKING, PERSISTENCE: «every player edit validated server-side against colony permissions.» | Per-player permission check (harmless with one owner; restate). | CR-LOG-4 |

### 3.5 01 Government v2 (`factions/01_Government_System_Subagent_Prompt_v2.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | Y | 3.4 War: «delegate to War 'N Taxes if installed; otherwise off by default.» OPEN DECISIONS: «Player vs player war: off by default; delegated to War 'N Taxes if installed.» VERIFIED CONTEXT: «a Permissions section where owners assign other players' ranks.» | Player-versus-player war (F1). Known item. | CR-GOV-1 |
| 2 | Y | 4. PLAYER GOVERNMENT: «when the player is offline, a chosen citizen regent runs Delegated ministries so the colony stays coherent.» | Offline-player logic (F2). Known item. | CR-GOV-2 |
| 3 | P | 3.4 War: «capturing a settlement means holding its Town Hall area against defenders for a set time.» «Truces block re-declaration for a configurable period.» | Units unstated (F3). | CR-GOV-4 |
| 4 | N | None found (sources are research links). | | |
| 5 | P | HARD CONSTRAINTS: «Government AI runs on a time-sliced scheduler within the Factions core module's performance budget.» | Inherits FC's "mid-range server" budget (F5). | CR-GOV-5 |
| 6 | Y | Captive labor (under 1.5): «server owners can disable it.» OPEN DECISIONS: «Default: yes, but the player can disable it in server config.» | Admin wording (F6). | CR-GOV-3 |
| 7 | N | DATA, PERSISTENCE, NETWORKING: «Extend the Factions core module's `SavedData` with governments, councils, policies, stats, succession, wars, war scores, and decision logs» | | |
| 8 | P | 3.4 War: «capturing a settlement means holding its Town Hall area against defenders for a set time.» | Siege timer, truces and succession waits: no rule for pause, quit mid-siege, sleep (F8). | CR-GOV-4 |
| 9 | P | 5.5 Portraits: «Render the citizen's face/head if BlockUI supports entity or skin rendering (verify).» | Client rendering, no side rule (F9; covered by CR-00-5). | CR-00-5 |
| 10 | P | DATA, PERSISTENCE, NETWORKING: «every player action validated server-side against permissions, Influence cost, delegation rules, and treaty constraints.» 3.4 War: «Players who know both factions get reports.» | "Permissions" and plural recipients; restate for one player. | CR-GOV-6 |

### 3.6 02 Factions and Faction Panel (`factions/02_Factions_and_Faction_Panel_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | Y | 1.2 Membership and owners (multiplayer): «A player who founds a colony founds a faction, or joins an existing one by invitation.» «Leaving a faction takes your settlements with you, after a cooldown and a Stability penalty for the faction.» OPEN DECISIONS: «**Can a player belong to more than one faction?** Default: no.» AUTHOR'S BRIEF (how applied): «Supports multiplayer factions with several owners.» | Multi-owner factions (F1). Known items, all confirmed. Single-owner model. | CR-FAC-1 to CR-FAC-4 |
| 2 | N | None found. | | |
| 3 | N | OPEN DECISIONS: «they take their settlements after a 3-day cooldown.» | Days, read as in-game days. Removed anyway by CR-FAC-3. | |
| 4 | N | None found. | | |
| 5 | N | DELIVERABLES: «A 100-in-game-day soak test with 10 AI factions that reports settlements founded per goal, treaties, wars, and tick cost.» | No budget stated; Rule 5 applies. | |
| 6 | P | RULE 8 (repeated): «Every system can be disabled in server config, and its key numbers are configurable.» | Covered by CR-00-2. | CR-00-2 |
| 7 | N | DATA, NETWORKING, PERSISTENCE: «Extend the Factions core `SavedData` with faction identity, members, goals, network state, and discovery state; versioned with migrations.» | | |
| 8 | P | 3.3 Goal selection: «Every 30 in-game days, with hysteresis so goals don't flip-flop.» | Day counting under sleep or `/time` not stated (F8). | CR-FAC-6 |
| 9 | P | PHASE 0 item 4: «How to register a keybind and open a BlockUI window from it.» | Key mapping, no side rule (F9; covered by CR-00-5). The key itself is replaced by 09's one key. | CR-00-5 |
| 10 | Y | 1.2: «Faction ranks map onto MineColonies colony ranks across every faction settlement, so owners can work in each other's settlements without manual permission setup.» 1.1 Faction: «owners and their ranks (multiplayer), faction leader» | Per-player permission logic for co-owners (F1). | CR-FAC-1, CR-FAC-2 |

### 3.7 03 Territory Borders on Xaero's map (`factions/03_Territory_Borders_Xaero_Map_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | VERIFIED CONTEXT: «The server sends borders and buildings so all members see the same map.» | Context about another addon only. | CR-TER-5 |
| 2 | N | None found. | | |
| 3 | N | None found (the bandwidth "per second" is a network rate, see Q5). | | |
| 4 | N | None found. | | |
| 5 | P | HARD CONSTRAINTS: «Target under 1 ms per tick average with 20 factions and 60 settlements.» 3.4 Sync: «no more than X KB per second per player in steady state.» | No reference machine; a per-player network budget that means little over the in-memory single-player connection (F5). Known item confirmed. | CR-TER-1, CR-TER-2 |
| 6 | Y | HARD CONSTRAINTS: «Full recompute only on admin command.» 3.3 Visibility: «Full world (for admins and creative play)» | Admin-only action and mode (F6). | CR-TER-3 |
| 7 | P | DATA, NETWORKING, PERSISTENCE: «owner and influence per chunk in region files, versioned.» | Location of "region files" unstated (F7). | CR-TER-4 |
| 8 | P | 4. BORDER ADJACENCY: «Caravans, missionaries, and citizens crossing per day»; 4.1 Effects: «add daily Opinion drift» | Daily metrics, no sleep or `/time` rule (F8). | CR-TER-6 |
| 9 | N | DELIVERABLES: «`client/map` (Xaero integration)» | Client code already in its own package. | |
| 10 | P | 3.3 Visibility: «Territory of factions you have met; unmet territory is hidden»; 3.4 Sync (per player, above) | Per-viewer sync design; fine with one viewer, restate. | CR-TER-1 |

### 3.8 04 Balance of Power (`factions/04_Balance_of_Power_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | OPEN DECISIONS: «Default: yes, under the same rules as against AI factions.» (coalitions against a player faction) | | |
| 2 | N | None found. | | |
| 3 | N | 1.2 Composite: «each faction stores a 30-day history so trends (rising, stable, falling) are visible.» | Days, read as in-game days. | |
| 4 | N | None found. | | |
| 5 | N | DELIVERABLES: «Report whether a balancing coalition forms against it, which strategies were chosen, wars, treaties, and tick cost.» | No budget stated; Rule 5 applies. | |
| 6 | P | 1.2 Composite: «defaults are 0.40, 0.25, and 0.35, configurable.» | Config location unstated (F6). | CR-BOP-2 |
| 7 | N | DATA, NETWORKING, PERSISTENCE: «BoP snapshots per faction (daily) and pair-wise threat and strategy state, versioned.» | | |
| 8 | P | Same quote as Q7. | Daily snapshot; day counting not stated (F8). | CR-BOP-1 |
| 9 | N | 5. UI: «Three pillar bars with latent and mobilized values.» | Panel content only. | |
| 10 | N | DATA, NETWORKING, PERSISTENCE: «The server sends clients only estimates matching their intelligence level.» | Filtering by faction knowledge, not by viewer. | |

### 3.9 05 Outposts (`factions/05_Outposts_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | 4.1 Founding: «an Outpost Charter is issued from the Government tab (01), then placed with a dedicated hub item or block» | One player flow. | |
| 2 | N | 3.2 Construction: «For AI outposts that are not loaded, construction is simulated.» | Unloaded, not offline. | |
| 3 | P | 4.4 Capture, loss, abandonment: «holding the hub area against defenders for the time set in the war rules transfers the outpost to the captor» | Inherits 01's unitless capture time (F3). | CR-GOV-4, CR-OUT-1 |
| 4 | N | None found. | | |
| 5 | N | RULE 5 (repeated): «Heavy work runs on time-sliced schedulers with stated per-tick budgets, measured with the NeoForge profiler.» | No module budget; Rule 5 applies. | |
| 6 | P | 4.4: «its buildings become ruins or are removed (config).» | Config location unstated (F6). | CR-OUT-2 |
| 7 | N | DATA, PERSISTENCE, NETWORKING: «Outpost records (type flag, parent settlement, wall plan, supply state, charter progress), versioned.» | | |
| 8 | P | 4.3 Supply and isolation: «Morale and defense fall each day.» 4.4: «default: a connected road, 10 days held, emerald cost» | Daily decline and day counts, no sleep rule; capture clock vs pause (F8). | CR-OUT-1 |
| 9 | N | 5. UI: «Buildings used (n of 3).» | Window content only. | |
| 10 | N | None found. | | |

### 3.10 06 Emerald Economy (`factions/06_Emerald_Economy_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | P | 2.1 Treasury: «which can be stolen or captured.» | "Stolen" implies another player; with one human only capture in war applies (F1). | CR-ECO-2 |
| 2 | P | DELIVERABLES item 6: «No emerald duplication across transfers, logout, and chunk unload.» | "Logout" (F2): save and reload. Known item confirmed. | CR-ECO-1 |
| 3 | N | 5. UI: «30-day history.» | | |
| 4 | N | None found. | | |
| 5 | N | 4. CITIZEN-LEVEL TRADE AND SHARING: «Citizen trade resolves in batches during leisure periods.» | No budget stated; Rule 5 applies. | |
| 6 | P | 2.4 Mint: «The Mint converts mined ore into emerald coinage at a configurable rate.» | Config location unstated (F6). | CR-00-2 |
| 7 | N | DATA, PERSISTENCE, NETWORKING: «Treasury ledgers, price histories, market state, and storehouse state, versioned.» | | |
| 8 | P | 4.: «Citizen trade resolves in batches during leisure periods.» | Leisure is a time-of-day window; sleep or `/time` can skip it (F8). | CR-ECO-3 |
| 9 | N | 5. UI: «Income and expense breakdown.» | Window content only. | |
| 10 | N | 5. UI: «Treasury estimate (exact for own faction and allies).» | | |

### 3.11 07 Religion (`factions/07_Religion_System_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | None found. | | |
| 2 | N | None found. | | |
| 3 | N | 4.2 Spread channels: «conversion probability per day» | | |
| 4 | N | None found. | | |
| 5 | N | No module budget; Rule 5 applies. | | |
| 6 | Y | RESPECT RULES: «a server config can show generic labels instead of historical names (for example, "the Northern Faith"), for servers that prefer it.» | Server-operator framing (F6). | CR-RLG-1 |
| 7 | N | DATA, PERSISTENCE, NETWORKING: «Citizen religion and devotion; settlement composition; missions; congregations abroad; all versioned.» | | |
| 8 | P | 3.1 Custom types: «Attend the religious building on set days or times»; «customs slot into citizen schedules during leisure time or designated days»; DELIVERABLES: «Festival schedule integrates with work without deadlocks.» | Services and festivals tied to times of day; no rule for sleep or `/time` skipping them (F8). | CR-RLG-2 |
| 9 | N | 6. UI: «workers, missions in progress, congregation size, upgrade path.» | Window content only. | |
| 10 | N | 6. UI: «state religion and known composition.» | | |

### 3.12 08 Capital Settlements (`factions/08_Capital_Settlements_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | Y | 1.2 Fixed until lost: «Leaves the faction (for example, its owner leaves a multiplayer faction).» 4.2 Best practices: «so multiplayer clients and servers agree.» | Multi-owner capital loss (F1). Known item confirmed; the determinism line is a new one. | CR-CAP-1, CR-CAP-2 |
| 2 | N | None found. | | |
| 3 | P | 3.1 Rules: «a core building can be demolished to free its slot (cost and cooldown).» | Cooldown unit unstated (F3). | CR-CAP-6 |
| 4 | N | None found. | | |
| 5 | P | 4.2 Best practices: «only for packs without shipped blueprints. Cache the results per pack version.» | Runtime generation is a heavy one-off job with no thread or budget (F5). | CR-CAP-5 |
| 6 | Y | 4.2: «an admin command previews a generated building in a test world before it ships.» | Admin command, other world (F6). | CR-CAP-3 |
| 7 | P | 4.1 Pipeline step 7: «write Structurize blueprints into an addon style-pack folder that follows the `pack.json` conventions.» 4.2: «Cache the results per pack version.» | Output lives outside the world save (F7). Acceptable only as a regenerable, world-independent cache. | CR-CAP-4 |
| 8 | N | None found. | | |
| 9 | N | 5. UI: «appear in the build tool only inside the capital.» | | |
| 10 | N | None found. | | |

### 3.13 CM Smarter Citizens / colonyminds (design docs `mods-src/colonyminds/docs/01` to `06`; no spec file)

09, MODULE MAP: «First prompt in this project (delivered in chat)». The prompt is not in the repo, so its design docs were audited.

| Q | Ans | Evidence | Finding, fix | CR |
|---|---|---|---|---|
| 1 | N | None found. | | |
| 2 | P | 03-workstream-b-autonomy.md, B4. Upgrade decisions and autonomy levels: «the colony owner or an officer with `MANAGE_HUTS` must be online»; 05-test-plan.md, L2. GameTests (planned): «no manager online → refused» | Online-presence check (F2). Always true in single player while the world runs, except when the colony owner is a stand-in (see M-22). | CR-CM-1 |
| 3 | P | 02-workstream-a-pathing.md, A2. Colony hazard memory: «Snapshot: when dirty, at most every 5 seconds»; A5. Smarter stuck recovery: «mark the original destination as a "bad target" for 2 minutes in the citizen's mind»; HazardContext: «refreshed by the scheduler at most once per second per colony»; 03, Utility: «A chosen activity runs until its target is reached plus a dwell of 30–90 s»; 04-workstream-c-relationships.md, C3. Relationship drivers: «once per pair per 2 min» | Timers written in seconds and minutes (F3). 06 restates two of them in ticks (100 and 20), so the code may already use ticks; the rest is unconfirmed. | CR-CM-2 |
| 4 | P | 06-performance.md, How to measure: «Install [spark](https://spark.lucko.me/) on the instance»; «`/spark profiler stop`» | Not a mod feature; the test procedure only. spark uploads a report to its web viewer by default (general knowledge, `UNVERIFIED` here) (F4). | CR-CM-6 |
| 5 | P | 06-performance.md: «Target from the brief: 100+ citizens without TPS loss. A tick has 50 ms.» | TPS framing, no reference machine (F5). | CR-CM-3 |
| 6 | Y | 01-architecture.md, Design principles: «Server config (`colonyminds-server.toml`) for global switches and numbers»; «edited from the approval screen by players with `Action.MANAGE_HUTS`.» | Admin file and rank-gated settings (F6). | CR-CM-4 |
| 7 | N | 01-architecture.md, Design principles: «All data lives in `ColonyMindsSavedData` (overworld `DimensionDataStorage`, file `data/colonyminds.dat`), versioned, with migrations.» | In the world folder. | |
| 8 | P | 03, B2. Needs and daily life: «`clamp((timeOfDay − 11000) / 2000, 0, 1)`»; B3 heading: «evaluated once per Minecraft day per adult»; B4: «`maxAutoUpgradesPer7Days` (default 1)» | "Minecraft day" and 7-day budget not keyed to total ticks; time-of-day needs jump on sleep (F8). Hazard decay already uses game time (A2), which is right. | CR-CM-5 |
| 9 | N | 01-architecture.md, Modules and packages: «Mind tab on the citizen window, approvals window (BlockUI)» (in `client/`); 04, Display: «the client draws the text above the citizen for 5 s in `RenderLivingEvent.Post`» | Client code has its own package. | |
| 10 | P | 03, UI additions: «Players without `MANAGE_HUTS` see it read-only.»; 04, Display: «to players of that colony with `Action.RECEIVE_MESSAGES` within 32 blocks.» | Per-player permission logic (F1). | CR-CM-7 |

### 3.14 09 Realm Ledger, self-consistency (`factions/09_Unified_Book_UI_Prompt.md`)

| Q | Ans | Evidence | Finding, fix | Self-fix |
|---|---|---|---|---|
| 1 | N | TARGET ENVIRONMENT: «This module has no player-versus-player features, no multi-owner factions, and no per-player permission logic.» | | |
| 2 | N | TARGET ENVIRONMENT: «Nothing happens while the game is closed, so there is no offline catch-up simulation.» | | |
| 3 | P | PERFORMANCE: «Updates are throttled (default at most 2 per second per open page).» 3. NAVIGATION: «short page-turn animation (skippable)» against TARGET ENVIRONMENT: «Every timer counts in-game ticks or in-game days, never real-world time, so pausing freezes every timer.» 4.1 Alerts: «An expiry.» | Render and refresh timing is real time; the rule has no carve-out. Alert expiry has no unit. | S09-2 |
| 4 | N | TARGET ENVIRONMENT: «No feature calls an online service. Everything works with the network disconnected.» | Player-head portraits: see M-19. | S09-8 |
| 5 | P | PERFORMANCE: «Book open time under 100 ms on a mid-range PC.» against «No Ledger action may cause a frame hitch over 5 ms.» | The two budgets conflict unless "open time" is latency with async snapshots. | S09-3 |
| 6 | N | TARGET ENVIRONMENT: «Options the shared rules call "server config" are world settings the player can change in game.» | Its own copy of Rule 8 still says "server config" (S09-7). | S09-7 |
| 7 | P | 3. NAVIGATION: «Remembers the last page in each chapter and the scroll position»; «Pin any page; pinned pages appear on Today» | Where bookmarks, pins, last page and "since you last looked" markers live is not stated. | S09-5 |
| 8 | P | TARGET ENVIRONMENT: «Default: daily systems count elapsed total ticks, so a skipped night does not count.» | Does not cover time-of-day schedules (services, noon weddings, leisure), and the Chronicle «Date (in-game day).» can disagree with the clock's day after sleeping. Pause-while-open vs live data (S09-6). | S09-4, S09-6 |
| 9 | N | TARGET ENVIRONMENT: «Keep client-only classes out of common code so the mod does not crash if loaded on a dedicated server» | | |
| 10 | P | 6. INTEGRATION CONTRACT: «Build a snapshot filtered by discovery, intelligence, and permissions.» DESIGN GOALS: «Pages show only what the player is entitled to know (discovery, intelligence levels, permissions).» | "Permissions" contradicts "no per-player permission logic". | S09-1 |

---

## 4. Change requests

Each CR names the file, the section heading, the current text (quoted) and the replacement proposed. Wording is a proposal;
the owning thread adapts it. Rules 3, 5, 6 and 8 are repeated word for word in 01 to 09, so CR-00-1, CR-00-2, CR-00-3 and CR-00-5
also apply to each copy (or 00 adds one line saying the copies defer to 00 on these rules).

### 4.1 00 Shared Project Rules

- **CR-00-1 (F5; known item)** RULE 5 — SERVER AUTHORITY AND PERFORMANCE. Current: «All simulation runs server-side. Clients receive
  only what UI needs.» and «Heavy work runs on time-sliced schedulers with stated per-tick budgets, measured with the NeoForge
  profiler.» Proposed:
  "- All simulation runs on the logical server. In this single-player project that is the integrated server inside the game, on
  the same PC as the client (spec 09). Clients receive only what the UI needs.
  - Heavy work runs on time-sliced schedulers with stated per-tick budgets, measured with the NeoForge profiler on a mid-range PC
  that runs the client and the integrated server together. One-off heavy jobs run on worker threads and hand results to the
  server thread. No work may cause a visible frame hitch.
  - No chunk is force-loaded by default."
- **CR-00-2 (F6)** RULE 8 — EVERYTHING TOGGLEABLE. Current: «Every system can be disabled in server config, and its key numbers are
  configurable.» Proposed: "Every system can be switched off as a world setting, and its key numbers are configurable. 'Server
  config' in these prompts means NeoForge's server-type config. NeoForge 21.1 reads it from the instance's config folder for
  every world unless the world has its own copy; the Realm Ledger's World Settings edit it in game and keep a copy per world
  (spec 09). Nothing is reachable only through an operator command."
- **CR-00-3 (F7)** RULE 6 — SAVE SAFETY. Add after «All data is namespaced, versioned, and migratable.»: "All gameplay data lives in
  the world save (world saved data or attachments) and resumes exactly after save and reload. Only display preferences live in
  client config. A cache outside the world (for example generated blueprints) must be regenerable and hold nothing specific to a
  world."
- **CR-00-4 (F3, F8; new rule)** Add a rule after RULE 11 — DON'T GUESS DECISIONS (number it after aligning with 09, whose copy
  adds «RULE 11 — BORROW GAME MECHANICS, NOT FRANCHISE MATERIAL» and so numbers "don't guess" 12). Proposed:
  "## RULE — SINGLE-PLAYER OFFLINE WORLD
  - The project targets one human player in an offline single-player world. Spec 09, 'TARGET ENVIRONMENT: SINGLE-PLAYER OFFLINE
  WORLD', is the full text, and its audit rule applies to every prompt.
  - No feature needs a second human player, an internet connection, or a world that runs while the game is closed.
  - Every timer that changes game state counts game ticks or in-game days, never real-world time; pausing freezes it. Daily
  systems count total ticks. Schedules tied to the time of day follow the world clock and skip, not replay, hours skipped by
  sleep or `/time`.
  - 'Restart', 'logout' and 'offline' in older prompts mean save and reload, quitting to the title screen, or being away from a
  settlement.
  - Multiplayer is out of scope: code stays side-safe, but no multiplayer feature is designed or tested."
  Also in "Precedence between prompts", add: "09 owns the single-player target and its audit project-wide."
- **CR-00-5 (F9)** RULE 3 — ADDON ARCHITECTURE. Add: "Client-only code (screens, key mappings, renderers, client Mixins) lives in
  client-only classes and client-only Mixin configs, so the mod still loads on a dedicated server (side-safe, not tested)."

### 4.2 REL Relationship System (owner: colonyrelations)

- **CR-REL-1 (F1)** "6. Player and colony leader relationships". Current: «Other players can befriend and romance, but leader
  actions/bonuses belong to the owner.» and the bullet «a citizen can be Courting/Engaged/Married to only one party. Two parties
  courting one citizen → Rival Suitors event.» Proposed: "**Leader** = the player, who owns the colony or the faction that holds
  it. **Single player:** a citizen can be Courting, Engaged or Married to one party only (the player or one citizen). When the player
  and a citizen court the same citizen → Rival Suitors event; two citizens → Love Triangle. Other human players are out of scope
  (spec 09)." Keep the event; its rival is a citizen.
- **CR-REL-2 (F2; known item)** Same section, "Player marriage costs". Current: «player away/offline 7 in-game days → spouse −1
  happiness/day.» Proposed: "player away from the colony for 7 in-game days (more than `awayDistance` blocks from its Town Hall,
  default 256, or in another dimension; counted only while the world runs) → spouse −1 happiness/day."
- **CR-REL-3 (F1, F2; known item)** "11. Data, networking, persistence", Permissions bullet. Current: «Permissions: colony events
  resolved by owner (+ officers if `officersCanLead`); personal events only by the involved player.» and «With `ignoreWhenOffline`
  off (default), event windows pause while no permitted player is online.» Proposed: "Permissions: the player resolves every event.
  Response windows count in-game time; they freeze while the game is paused and resume exactly after save and reload." In
  "12. Formulas", drop «`officersCanLead` false» and «`ignoreWhenOffline` false» from the key list; in OPEN DECISIONS drop
  "Officers resolve colony events by default?"; in 6., drop «Officers can lead when `officersCanLead` is on.»
- **CR-REL-4 (F1)** ROADMAP. Current: «Exit: two players build friendships that survive a restart.» Proposed: "Exit: the player
  and two citizens build friendships that survive save and reload." Also replace "survive restarts" (table in 11.) and "citizen
  id stability across restarts" (Phase 0) with "save and reload".
- **CR-REL-5 (F3)** 11., Performance bullet. Current: «social scheduler runs once per second, evaluating 1/60 of a colony's citizens
  per run» Proposed: "social scheduler runs every 20 ticks, evaluating 1/60 of a colony's citizens per run".
- **CR-REL-6 (F5)** Same bullet. Current: «Target < 0.5 ms/tick for 150 citizens, measured with the NeoForge profiler.» Proposed:
  "Target < 0.5 ms per server tick for 150 citizens on a mid-range PC running client and integrated server together, measured with
  the NeoForge profiler."
- **CR-REL-7 (F6)** 12., «Server config keys and defaults:» → "World settings and defaults (editable in the Realm Ledger, spec 09):";
  2. Hard guardrails, row "Server control" → "World settings"; "server config `playerRomancePool`" → "world setting `playerRomancePool`".
- **CR-REL-8 (F8)** 5. Citizen-to-citizen life paths and 11. Add: "Hourly rolls, 6-hour checks and stat drift count game ticks. When
  sleep or `/time` skips hours, the rolls of those hours are skipped, not replayed, and catch-up drift is capped at the in-game days
  that really passed. A wedding whose noon is skipped takes place the next noon. GameTest: sleep and `/time set` during a pending
  event and a wedding."
- **CR-REL-9 (F9)** 10. UI (BlockUI, native MineColonies styling). Add: "The citizen-window Mixin, key mappings and windows live in
  client-only classes and a client-only Mixin config." Note for the owner: 09 retires the J key and moves the Journal to the People
  chapter (09, section 7).

### 4.3 FC Factions core (owner: colonynations)

- **CR-FC-1 (F5; known item)** HARD CONSTRAINTS. Current: «support at least 30 AI settlements in a world without measurable TPS loss
  on a mid-range server.» Proposed: "support at least 30 AI settlements in a world within a stated per-tick budget on a mid-range PC
  running the client and the integrated server together, with no frame hitch; world-gen placement and wake/sleep hand-off work in
  slices or on worker threads."
- **CR-FC-2 (F1; known item, different)** A5. Interaction with players on the ground, and VERIFIED CONTEXT. Keep the rank mapping;
  restate: "Map the player's faction's diplomatic standing onto the MineColonies rank the player holds in each AI settlement's
  colony: Hostile → Neutral → Friend; Officer-like privileges never granted automatically." VERIFIED CONTEXT: «MineColonies colonies
  assign other players roles such as Officer, Friend, Neutral, or Hostile» → add "(in this single-player project the only
  non-owner player is the player, visiting AI colonies)". A1. Data model "Player nations": "the player's colonies form one faction
  (spec 02)". B6: «Notable changes are announced to players who know both nations.» → "announced to the player when the player's
  faction knows both".
- **CR-FC-3 (F2)** PHASE 0 item 3. Current: «what MineColonies simulates offline.» Proposed: "what MineColonies simulates while
  chunks are unloaded (the world is loaded; nothing runs while the game is closed)."
- **CR-FC-4 (F6)** DATA, PERSISTENCE, NETWORKING. Current: «Commands for admins and testing» → "Commands for testing (they need
  cheats in a single-player world; every option a player needs is also a world setting in the Realm Ledger)". HARD CONSTRAINTS:
  «Every system toggleable in config» → "Every system toggleable as a world setting".
- **CR-FC-5 (F8)** A4. Growth simulation. Current: «Abstract economy tick (e.g., once per in-game day per settlement)» Proposed:
  "once per in-game day per settlement, counted from total ticks (spec 09); sleeping or `/time` does not add or skip days."
- **CR-FC-6 (F3)** B1. Discovery and communication. Add: "Envoy travel time and letter delays are counted in game ticks and freeze
  while the game is paused."

### 4.4 LOG Logistics Redesign (owner: colonyfreight)

- **CR-LOG-1 (F5; known item, different)** HARD CONSTRAINTS. Current: «target < 1 ms per tick for a 150-citizen colony with 15
  couriers» Proposed: "target < 1 ms per server tick for a 150-citizen colony with 15 couriers, on a mid-range PC running client
  and integrated server together; no solver run may cause a frame hitch."
- **CR-LOG-2 (F3, F8)** B3. Priority classes and fairness and WORKSTREAM C KPI panel. Add: "Wait time, lead time, ETA, solver
  intervals and the dead-stock window are counted in game ticks (total ticks), so pausing freezes them; per-day KPIs and 7-day
  trends use in-game days counted from total ticks."
- **CR-LOG-3 (F6)** B4. Assignment and batching. Current: «per (courier, batch), with weights in config.» Proposed: "with weights in
  the world settings (Realm Ledger, spec 09)."
- **CR-LOG-4 (F1)** DATA, NETWORKING, PERSISTENCE. Current: «every player edit validated server-side against colony permissions.»
  Proposed: "every edit validated on the integrated server: the colony belongs to the player (or the player's faction)."

### 4.5 01 Government v2 (owner: colonynations, government)

- **CR-GOV-1 (F1; known item)** 3.4 War. Current: «delegate to War 'N Taxes if installed; otherwise off by default.» Proposed:
  "**Player vs player:** out of scope (single player, spec 09). If War 'N Taxes is installed, its own player-versus-player war stays
  its own; this module neither builds nor tests it." OPEN DECISIONS: replace «Player vs player war: off by default; delegated to
  War 'N Taxes if installed.» with "Player vs player war: out of scope."
- **CR-GOV-2 (F2; known item)** 4. PLAYER GOVERNMENT. Current: «when the player is offline, a chosen citizen regent runs Delegated
  ministries so the colony stays coherent.» Proposed: "**Regency:** while the player is away from the capital (more than
  `regencyDistance` blocks, or in another dimension), or by the player's choice, a chosen citizen regent runs Delegated ministries.
  Nothing runs while the game is closed."
- **CR-GOV-3 (F6)** Captive labor (under 1.5). Current: «server owners can disable it.» → "the player can switch it off in World
  Settings." OPEN DECISIONS: «Default: yes, but the player can disable it in server config.» → "... in World Settings."
- **CR-GOV-4 (F3, F8)** 3.4 War. Current: «holding its Town Hall area against defenders for a set time.» and «Truces block
  re-declaration for a configurable period.» Proposed: "holding its Town Hall area for a set number of game ticks (the clock freezes
  while the game is paused and resumes exactly after save and reload)" and "Truces block re-declaration for a configurable number
  of in-game days."
- **CR-GOV-5 (F5)** HARD CONSTRAINTS. Current: «Government AI runs on a time-sliced scheduler within the Factions core module's
  performance budget.» Add: "(restated by CR-FC-1 for one PC running client and integrated server)."
- **CR-GOV-6 (F1)** DATA, PERSISTENCE, NETWORKING: «every player action validated server-side against permissions, Influence cost,
  delegation rules, and treaty constraints.» → "every action validated on the integrated server against the player's rank in their
  own faction, Influence cost, delegation rules and treaty constraints." 3.4: «Players who know both factions get reports.» → "The
  player gets reports when the player's faction knows both factions." VERIFIED CONTEXT: «a Permissions section where owners assign
  other players' ranks.» → add "(unused in single player)".

### 4.6 02 Factions and Faction Panel (owner: colonynations, factions)

- **CR-FAC-1 (F1; known items)** Replace section "1.2 Membership and owners (multiplayer)" with "1.2 Ownership (single player)":
  "- The player's faction has one human owner, the player, who is its Sovereign. Every colony the player founds joins it.
  - AI factions have no human members; their Sovereign is their AI leader.
  - Colonies the faction holds through a stand-in owner (for example outposts owned by the faction's FakePlayer) count as the
  player's.
  - Invitations, Lord and Member ranks for other players, faction ranks mapped onto other players' colony ranks, and leaving a
  faction with settlements are out of scope (spec 09). If ever wanted, they sit behind a disabled `multiplayer` flag that is not
  designed or tested."
- **CR-FAC-2 (F1)** 1.1 Faction, row "Members". Current: «owners and their ranks (multiplayer), faction leader» Proposed: "the
  player (Sovereign) for the player's faction, none for AI factions; faction leader".
- **CR-FAC-3 (F1; known item)** OPEN DECISIONS: remove «**Can a player belong to more than one faction?** Default: no.» and the
  "When a member leaves" line; add "**Multiplayer:** out of scope (spec 09)."
- **CR-FAC-4 (F1)** AUTHOR'S BRIEF, "How this prompt applies the brief". Keep the verbatim brief. Replace «Supports multiplayer
  factions with several owners.» with "In single player, 'the faction owners' are the player and the faction's own leaders; the
  network links the player's settlements (spec 09)." Also in 1.2 the Sovereign line «the faction leader's player, or the player
  acting for an AI leader.» goes with CR-FAC-1.
- **CR-FAC-5 (F1)** PUBLIC API: drop «Member joined or left.»; DELIVERABLES Phase 1 "membership" → "player-faction grouping".
- **CR-FAC-6 (F8)** 3.3 Goal selection. Current: «Every 30 in-game days, with hysteresis so goals don't flip-flop.» Add: "(in-game
  days counted from total ticks, spec 09)".

### 4.7 03 Territory (owner: colonynations, territory)

- **CR-TER-1 (F5, Q10; known item)** 3.4 Sync. Current: «no more than X KB per second per player in steady state. State the figure
  and measure it.» Proposed: "**Sync cost:** single player hands packets to the client in memory, so the budget is work, not bytes:
  encoding on the server thread and decoding on the client each stay under a stated number of microseconds per tick, and the full
  resync after world load causes no frame hitch. A byte cap per connection may stay as a guard for a dedicated server, untested."
- **CR-TER-2 (F5)** HARD CONSTRAINTS. Current: «Target under 1 ms per tick average with 20 factions and 60 settlements.» Add "on a
  mid-range PC running client and integrated server together; unloaded-chunk estimates off the server thread".
- **CR-TER-3 (F6)** HARD CONSTRAINTS: «Full recompute only on admin command.» → "Full recompute only on request: a World Settings
  button in the Realm Ledger, plus a cheat-level command for testing." 3.3 Visibility, mode "Everything": «Full world (for admins
  and creative play)» → "Full world (a world setting, for creative play and testing)".
- **CR-TER-4 (F7)** DATA, NETWORKING, PERSISTENCE. Current: «owner and influence per chunk in region files, versioned.» Proposed:
  "owner and influence per chunk in world saved data per dimension (inside the world folder), versioned."
- **CR-TER-5 (no change in behaviour; known item)** VERIFIED CONTEXT, the map addons' «An optional server part shares colonies you
  haven't visited.» and «The server sends borders and buildings so all members see the same map.» Add: "In single player these
  server parts run inside the integrated server; nothing here depends on several viewers." (Whether those addons' server parts work
  in single player is `UNVERIFIED`.)
- **CR-TER-6 (F8)** 4. BORDER ADJACENCY and 4.1: "per day" and "daily" → "per in-game day, counted from total ticks (spec 09)".

### 4.8 04 Balance of Power (owner: colonynations, power)

- **CR-BOP-1 (F8)** DATA, NETWORKING, PERSISTENCE: «BoP snapshots per faction (daily)» → "(once per in-game day, counted from total
  ticks)".
- **CR-BOP-2 (F6)** 1.2 Composite: «defaults are 0.40, 0.25, and 0.35, configurable.» → "configurable as world settings".

### 4.9 05 Outposts (owner: colonynations, outposts)

- **CR-OUT-1 (F3, F8)** 4.3 Supply and isolation and 4.4 Capture, loss, abandonment. Add: "Daily decline and the 'days held' count
  use in-game days counted from total ticks; the capture clock counts game ticks, freezes while paused and resumes exactly after
  save and reload."
- **CR-OUT-2 (F6)** 4.4: «its buildings become ruins or are removed (config).» → "(world setting)".

### 4.10 06 Emerald Economy (owner: colonynations, economy)

- **CR-ECO-1 (F2; known item)** DELIVERABLES item 6. Current: «No emerald duplication across transfers, logout, and chunk unload.»
  Proposed: "No emerald duplication across transfers, save and reload (including quitting to the title screen mid-transfer), and
  chunk unload."
- **CR-ECO-2 (F1)** 2.1 Treasury. Current: «which can be stolen or captured.» Proposed: "which can be captured with the capital in
  war."
- **CR-ECO-3 (F8)** 4. CITIZEN-LEVEL TRADE AND SHARING. Current: «Citizen trade resolves in batches during leisure periods.» Add: "A
  leisure period skipped by sleeping or `/time` is skipped, not replayed."

### 4.11 07 Religion (owner: colonynations, religion)

- **CR-RLG-1 (F6)** RESPECT RULES. Current: «a server config can show generic labels instead of historical names (for example, "the
  Northern Faith"), for servers that prefer it.» Proposed: "a world setting can show generic labels instead of historical names (for
  example, 'the Northern Faith'), for players who prefer them."
- **CR-RLG-2 (F8)** 3.1 Custom types. Add after the table: "Customs tied to the time of day (services, festival hours) follow the
  world clock: hours skipped by sleeping or `/time` are skipped, not replayed. Calendar days (the custom year) count from total
  ticks. GameTests: sleep through a service; `/time set` across a festival; pause during a festival."

### 4.12 08 Capital Settlements (owner: colonynations, capitals)

- **CR-CAP-1 (F1; known item)** 1.2 Fixed until lost. Current: «Leaves the faction (for example, its owner leaves a multiplayer
  faction).» Proposed: "Ceded by treaty or as a peace term."
- **CR-CAP-2 (F1)** 4.2 Best practices. Current: «so multiplayer clients and servers agree.» Proposed: "so a world reloaded, or
  moved to another PC with the same packs, regenerates identical buildings."
- **CR-CAP-3 (F6)** 4.2. Current: «an admin command previews a generated building in a test world before it ships.» Proposed: "a
  testing command (cheats on), or a World Settings button in the Realm Ledger, previews a generated building in the current world."
- **CR-CAP-4 (F7)** 4.1 Pipeline step 7 and 4.2. Add: "Generated packs are a regenerable, world-independent cache (same pack and
  seed give the same building). Nothing world-specific is written outside the world save; deleting the cache only costs regeneration
  time." (Whether MineColonies can load a style pack from inside a world folder is `UNVERIFIED`; if not, the instance folder stays.)
- **CR-CAP-5 (F5)** 4.2. Add: "Runtime generation runs on a worker thread and hands finished blueprints to the server thread; no
  frame hitch."
- **CR-CAP-6 (F3)** 3.1 Rules. Current: «a core building can be demolished to free its slot (cost and cooldown).» Add: "(cooldown in
  in-game days)".

### 4.13 CM Colony Minds design docs (owner: colonyminds; no spec file, so the CRs address the docs)

- **CR-CM-1 (F2)** 03-workstream-b-autonomy.md, B4 table row AUTONOMOUS. Current: «the colony owner or an officer with `MANAGE_HUTS`
  must be online» Proposed: "the player is passed to `IBuilding#requestUpgrade` (always present while the world runs; for a colony
  held through a stand-in owner, pass the player's `ServerPlayer`)." 05-test-plan.md G-B4: drop «no manager online → refused».
- **CR-CM-2 (F3)** 02 A2 «at most every 5 seconds» → "at most every 100 ticks"; A5 «for 2 minutes» → "for 2,400 ticks"; HazardContext
  «at most once per second per colony» → "at most once every 20 ticks"; 03 Utility «dwell of 30–90 s» → "dwell of 600 to 1,800
  ticks"; B2 «about every 30 s per citizen» → "about every 600 ticks"; 04 C3 «once per pair per 2 min» → "once per pair per 2,400
  ticks". The 5 s speech bubble is a client display time and may stay (see S09-2).
- **CR-CM-3 (F5)** 06-performance.md. Current: «Target from the brief: 100+ citizens without TPS loss. A tick has 50 ms.» Add: "Measured
  on a mid-range PC running client and integrated server together; average ≤ 0.5 ms and spikes ≤ 5 ms on the server thread, and
  no frame hitch."
- **CR-CM-4 (F6)** 01-architecture.md, Design principles item 6. Current: «Server config (`colonyminds-server.toml`) for global
  switches and numbers» and «edited from the approval screen by players with `Action.MANAGE_HUTS`.» Proposed: "World settings
  (NeoForge server config, edited in the Realm Ledger, which keeps a copy per world) for global switches and numbers;
  per-colony settings edited by the player from the approval screen."
- **CR-CM-5 (F8)** 03, B3 «evaluated once per Minecraft day per adult» and B4 «`maxAutoUpgradesPer7Days`»: "count in-game days from
  total ticks (spec 09)". Keep the `rest` need on `timeOfDay` (it follows the clock), and state that it jumps when the player sleeps.
- **CR-CM-6 (F4)** 06, How to measure: «`/spark profiler stop`» → "`/spark profiler stop` with spark's save-to-file option, so the
  report stays on the PC" (spark's flag name and default upload are `UNVERIFIED` here; check spark's docs).
- **CR-CM-7 (F1)** 03, UI additions: drop «Players without `MANAGE_HUTS` see it read-only.» 04, Display: «to players of that colony
  with `Action.RECEIVE_MESSAGES` within 32 blocks.» → "to the player when within 32 blocks".

### 4.14 Fixes 09 applies to itself (not change requests)

- **S09-1 (Q10)** DESIGN GOALS «Pages show only what the player is entitled to know (discovery, intelligence levels, permissions).»
  → "(discovery and intelligence levels of the player's faction)". 6. INTEGRATION CONTRACT: `registerPage` comment «chapter,
  template, data provider, permissions» → "chapter, template, data provider, visibility rule"; «Build a snapshot filtered by
  discovery, intelligence, and permissions.» → "filtered by discovery and intelligence."
- **S09-2 (Q3)** TARGET ENVIRONMENT, after «Every timer counts in-game ticks or in-game days, never real-world time, so pausing
  freezes every timer.» add: "Render-side timing (page-turn animation, toast display time, UI refresh throttle, frame budgets) may use
  real time, because it changes no game state." 4.1 Alerts «An expiry.» → "An expiry in game ticks."
- **S09-3 (Q5)** PERFORMANCE: clarify «Book open time under 100 ms on a mid-range PC.» as "time from key press to a fully drawn first
  page, with snapshot requests asynchronous; no single frame spends more than 5 ms on Ledger work."
- **S09-4 (Q8)** TARGET ENVIRONMENT, Time skips: add "Schedules tied to the time of day (services, noon weddings, leisure trade)
  follow the world clock and skip, not replay, hours skipped by sleep or `/time`. One 'realm day' number (total ticks / 24,000) is
  used for every 'in-game day' the player sees, including Chronicle dates." Check against the as-built "dawn" runs (code half).
- **S09-5 (Q7)** 3. NAVIGATION / Index and Settings: state "Pins, personal bookmarks, last page per chapter, 'since you last looked'
  markers, Chronicle and 'where you left off' are world data; display options (scale, palette, text size, HUD position) are client
  config."
- **S09-6 (Q8)** PHASE 0 item 6 and OPEN DECISIONS «Pause the single-player game while the Ledger is open?** Default: yes, as a
  setting.» Add to Phase 0: "Check whether a paused integrated server still answers page requests and sends «Send incremental updates
  while the page stays open.» (`UNVERIFIED`). If not, fetch the snapshot before pausing, or pause only once the page is loaded."
- **S09-7 (Q6)** 09's own copies of RULE 5 and RULE 8 still read «All simulation runs server-side. Clients receive only what UI
  needs.» and «Every system can be disabled in server config, and its key numbers are configurable.»: align with CR-00-1 and CR-00-2.
- **S09-8 (Q4)** 5.1 Components «Portrait card \| Rendered head or layered sprite (01), name, title, banner»: add "The player's own
  portrait uses a default or layered sprite when no skin is available offline." (General knowledge, `UNVERIFIED` here: the vanilla
  client fetches player skins from Mojang's servers and falls back to a default skin offline.)
- **S09-9** MODULE MAP: «10_Faction_Settlement_Overhaul_Prompt.md» does not exist yet, and Smarter Citizens has no prompt file
  («First prompt in this project (delivered in chat)»); the audit report should list both.

---

## 5. Known findings: verification

| # | Item (09, "Known findings to verify and fix") | Verdict | Evidence | Fix |
|---|---|---|---|---|
| 1a | REL: one partner across players | Confirmed | REL 6.: «a citizen can be Courting/Engaged/Married to only one party.»; 2.: «One active marriage per citizen and per player.» | CR-REL-1 |
| 1b | REL: rival human suitors | Different | REL 6.: «Two parties courting one citizen → Rival Suitors event.» Event 5 is "player involved" and its rival can be a citizen; only the two-human case is multiplayer. Keep the event. | CR-REL-1 |
| 2 | REL: `officersCanLead` and `ignoreWhenOffline` | Confirmed | REL 11.: «With `ignoreWhenOffline` off (default), event windows pause while no permitted player is online.»; 6.: «Officers can lead when `officersCanLead` is on.» | CR-REL-3 |
| 3 | REL: spouse penalty "away/offline 7 in-game days" | Confirmed | REL 6.: «player away/offline 7 in-game days → spouse −1 happiness/day.» | CR-REL-2 |
| 4 | FC: "No measurable TPS loss on a mid-range server" | Confirmed | FC HARD CONSTRAINTS: «support at least 30 AI settlements in a world without measurable TPS loss on a mid-range server.» | CR-FC-1 |
| 5 | FC: standing mapped onto colony ranks for other players | Different | FC A5: «for the settlement's colony where possible: Hostile (no access) → Neutral (walk, no building) → Friend (trade, use public buildings)». It maps the one player's rank in AI colonies; still valid in single player. Only the framing is multiplayer (VERIFIED CONTEXT «MineColonies colonies assign other players roles such as Officer, Friend, Neutral, or Hostile»). | CR-FC-2 (keep, reword) |
| 6 | LOG: per-tick budgets stated for a server | Different | LOG HARD CONSTRAINTS: «target < 1 ms per tick for a 150-citizen colony with 15 couriers». No "server" or machine is named; the only server words are «Server-authoritative; the dispatcher runs server-side only.» The fix is the same: name the reference PC. | CR-LOG-1 |
| 7 | 01: Regency "when the player is offline" | Confirmed | 01 4.: «when the player is offline, a chosen citizen regent runs Delegated ministries so the colony stays coherent.» | CR-GOV-2 |
| 8 | 01: player-versus-player war | Confirmed | 01 3.4: «delegate to War 'N Taxes if installed; otherwise off by default.»; OPEN DECISIONS «Player vs player war: off by default; delegated to War 'N Taxes if installed.» | CR-GOV-1 |
| 9 | 01: officers resolving colony events | Not found in 01 | 01 has no such rule (sweep for officer, event, resolve: only historical "officers" and event lists). The rule is in REL 11.: «Permissions: colony events resolved by owner (+ officers if `officersCanLead`); personal events only by the involved player.» | CR-REL-3 |
| 10 | 02: multiplayer membership ranks | Confirmed | 02 section heading "1.2 Membership and owners (multiplayer)"; 1.1: «owners and their ranks (multiplayer), faction leader» | CR-FAC-1, CR-FAC-2 |
| 11 | 02: members leaving with their settlements | Confirmed | 02 1.2: «Leaving a faction takes your settlements with you, after a cooldown and a Stability penalty for the faction.»; OPEN DECISIONS: «they take their settlements after a 3-day cooldown.» | CR-FAC-1, CR-FAC-3 |
| 12 | 02: "Can a player belong to more than one faction?" | Confirmed | 02 OPEN DECISIONS: «**Can a player belong to more than one faction?** Default: no.» | CR-FAC-3 |
| 13 | 03: per-player sync bandwidth budget | Confirmed | 03 3.4: «no more than X KB per second per player in steady state.» | CR-TER-1 |
| 14 | 03: server-side sharing parts of existing map addons | Confirmed (context only) | 03 VERIFIED CONTEXT: «An optional server part shares colonies you haven't visited.»; «The server sends borders and buildings so all members see the same map.» Nothing in 03 depends on it. | CR-TER-5 |
| 15 | 06: duplication tests "across logout" | Confirmed | 06 DELIVERABLES: «No emerald duplication across transfers, logout, and chunk unload.» | CR-ECO-1 |
| 16 | 08: capital lost because its owner leaves a multiplayer faction | Confirmed | 08 1.2: «Leaves the faction (for example, its owner leaves a multiplayer faction).» | CR-CAP-1 |
| 17 | 00: Rule 5's "server" wording | Confirmed, and repeated | 00 RULE 5: «All simulation runs server-side. Clients receive only what UI needs.» The same sentence is in 01 to 09 (each repeats the rules). | CR-00-1, S09-7 |

---

## 6. Items the known list missed

| # | Spec | Item and evidence | Code | Fix |
|---|---|---|---|---|
| M-1 | REL | ROADMAP Phase 1 exit needs two players: «Exit: two players build friendships that survive a restart.» Also "restart" wording in 11. and Phase 0. | F1 | CR-REL-4 |
| M-2 | REL | «Other players can befriend and romance, but leader actions/bonuses belong to the owner.» | F1 | CR-REL-1 |
| M-3 | REL | Real-time scheduler interval: «social scheduler runs once per second» | F3 | CR-REL-5 |
| M-4 | REL | Hourly rolls, noon ceremony, catch-up drift, with no sleep or `/time` rule (quotes in 3.2 Q8). | F8 | CR-REL-8 |
| M-5 | REL | Admin-file settings: «Server config keys and defaults:» | F6 | CR-REL-7 |
| M-6 | REL | Client-only hooks with no side rule: citizen-window Mixin, key J (retired by 09). | F9 | CR-REL-9 |
| M-7 | FC | «what MineColonies simulates offline.» (wording) | F2 | CR-FC-3 |
| M-8 | FC | «Commands for admins and testing» (in single player these need cheats). | F6 | CR-FC-4 |
| M-9 | FC | Unitless envoy and letter delays: «Travel time scales with distance»; «with a delivery delay.» | F3 | CR-FC-6 |
| M-10 | 01 | «server owners can disable it.»; «the player can disable it in server config.» | F6 | CR-GOV-3 |
| M-11 | 01, 05 | Siege and capture clocks unitless, with no rule for pause or quitting mid-siege: «for a set time.»; 05 «for the time set in the war rules». Truce «configurable period». | F3, F8 | CR-GOV-4, CR-OUT-1 |
| M-12 | 02 | The how-applied note turns the brief into multiplayer: «Supports multiplayer factions with several owners.»; Sovereign as «the faction leader's player, or the player acting for an AI leader.» | F1 | CR-FAC-1, CR-FAC-4 |
| M-13 | 02 | PUBLIC API event «Member joined or left.» | F1 | CR-FAC-5 |
| M-14 | 03 | «Full recompute only on admin command.»; «Full world (for admins and creative play)» | F6 | CR-TER-3 |
| M-15 | 03 | Territory «in region files» (location unstated). | F7 | CR-TER-4 |
| M-16 | 06 | Player treasury emeralds «which can be stolen or captured.» (theft needs another player). | F1 | CR-ECO-2 |
| M-17 | 07 | «for servers that prefer it.»; services and festivals at «set days or times» with no sleep rule. | F6, F8 | CR-RLG-1, CR-RLG-2 |
| M-18 | 08 | «so multiplayer clients and servers agree.»; «an admin command previews a generated building in a test world»; generated packs and cache outside the world save; runtime generation with no thread or budget. | F1, F6, F7, F5 | CR-CAP-2 to CR-CAP-5 |
| M-19 | 01, 02, 09 | Player-head portraits: 01 5.5 «Render the citizen's face/head if BlockUI supports entity or skin rendering (verify).»; 09 Portrait card. The player's own portrait (Sovereign) would use the player's skin, which vanilla downloads online (`UNVERIFIED` here; offline falls back to a default skin). | F4 | S09-8 |
| M-20 | 00 to 09 | Rule 8's «server config» and Rule 5's «server-side» repeated in every numbered spec. | F5, F6 | CR-00-1, CR-00-2 |
| M-21 | 00 | No single-player rule in 00, and 00 does not mention 09; 09's rule copy numbers differ (09 adds Rule 11 "Borrow game mechanics"). | F8 and others | CR-00-4 |
| M-22 | REL, CM (cross-module) | Owner-based checks vs stand-in owners. REL «**Leader** = colony owner» logic and CM's «the colony owner or an officer with `MANAGE_HUTS` must be online» assume the human owns each colony. In the as-built Colony Nations, faction-held outposts are owned by the faction's FakePlayer (source: `.claude/rules/factions.md`, D-O98 and D-O101; not a spec, not checked in code). In single player these checks must resolve to the player. | F1, F2 | CR-REL-1, CR-CM-1 |
| M-23 | LOG, 01, 02 | "Permissions" checks in data validation (LOG «against colony permissions», 01 «against permissions») are harmless with one owner but should be restated so no per-player permission matrix is designed. | F1 | CR-LOG-4, CR-GOV-6 |

---

## 7. Pointers for the code half (not audited here)

From `.claude/rules/factions.md` (a repo notes file, not a spec; none of this was checked in code):
- Config `government.war.playerVsPlayer` (off) exists: player-versus-player war has a switch in the build (F1).
- Siege capture uses `captureSeconds` 300, advanced "once a second" in `WarService.captureStep`: check whether it counts ticks or
  wall-clock time and whether it freezes on pause (F3, F8).
- Several states are memory only and lost on reload: outposts R-O68 (pending "Abandon" confirmation), R-O54 (site reports),
  territory `Traffic` (7-day mean). 09 asks that every timer resumes exactly on reload (F7, F8).
- Daily systems run "at dawn" (`NationsService.newDay`, factions, governments, religion, power, outposts): check how dawn is
  detected and whether sleep or `/time` skips or repeats a dawn (09's default counts total ticks) (F8).
- Many admin commands are op 2 (`/colonynations ...`): in a single-player world without cheats they are unreachable (F6).

## 8. Facts this audit relied on that Phase 0 must confirm

- `UNVERIFIED`: sleeping and `/time set` change the time of day but not the total-tick counter (vanilla behaviour from general
  knowledge; 09 Phase 0 item 7 checks it).
- `UNVERIFIED`: NeoForge keeps server-type configs per world in single player (09 Phase 0 item 8 checks it).
- `UNVERIFIED`: a paused integrated server still processes client packets (S09-6).
- `UNVERIFIED`: op-level commands need cheats allowed in single player.
- `UNVERIFIED`: spark uploads profiler reports online by default; vanilla fetches player skins online.
- Not audited: spec 10 (file missing); colonyminds docs 00, 07, 08, 09 (outside the requested range).

### 8.1 Status after Phase 0's ground truth

- Sleep and `/time` change the time of day but not the total-tick counter: **confirmed** (ground-truth section 7).
- NeoForge keeps server-type configs per world in single player: **false**. They are shared by every world unless the
  world has its own `serverconfig` copy (ground-truth section 8). CR-00-2 and CR-CM-4 were corrected for it.
- A paused integrated server still processes client packets: still `UNVERIFIED` (risk R-L3, tested in Phase 1).
- Op-level commands need cheats in single player; spark uploads by default; vanilla fetches skins online: still
  `UNVERIFIED` (general knowledge; risks R-L10 and R-L11).
