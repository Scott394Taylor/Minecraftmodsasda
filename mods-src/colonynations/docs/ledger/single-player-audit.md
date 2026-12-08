# Single-Player Audit Report (spec 09, deliverable 10)

2026-12-08, Phase 0. Spec 09's project rule: verify that the whole project (prompts 00 to 10 and the code already
written) is designed for a single-player offline world, and where it is not, write the plan that makes it so. This
module applies the fixes it owns; every other fix is a change request to its module.

Evidence (every answer has a quote with its section, or a file and line):
- [audit-specs-evidence.md](audit-specs-evidence.md): the 10 questions for each spec, 317 verbatim quotes, the change
  requests CR-* with the exact section and proposed wording, the known findings and 23 missed items.
- [audit-code-evidence.md](audit-code-evidence.md): the 10 questions for each mod on `main` at `8f66bd6`, file and line
  for each, findings F1 to F13, and the inventory of every screen and key.
- [ground-truth.md](ground-truth.md) sections 6 to 8: how pause, sleep, `/time` and NeoForge configs really behave.

Scope: specs 00 to 09, the three older addon specs (Relationship = REL, Factions core = FC, Logistics = LOG), Colony
Minds' design docs (CM; "Smarter Citizens" has no spec file), and the code of Colony Nations, Colony Relations, Colony
Freight and Colony Minds. **Not audited here:** spec 10 (it arrived after this report; its own thread answered the checklist,
section 6) and Colony Trade (not on `main`, PR #8).

## 1. Checklist answers

Y = yes, the problem is there; P = partly; N = no. Questions (spec 09): 1 needs more than one human; 2 assumes the world
runs while the player is absent or "offline"; 3 real-world timer; 4 online service; 5 budget for a dedicated server;
6 setting for a server administrator; 7 data outside the world save; 8 breaks on pause, sleep or `/time`; 9 client code
in common code; 10 UI for several viewers or per-player permissions.

Specs:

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

Code on `main`:

| Mod | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| colonynations | Y | Y | P | N | Y | Y | Y | Y | N | P |
| colonyrelations | P | Y | N | N | P | Y | N | P | N | P |
| colonyfreight | N | N | N | N | Y | Y | N | P | N | P |
| colonyminds | N | P | N | N | P | Y | N | N | N | P |

No online calls and no client code in common code anywhere in the code (questions 4 and 9 all N): every client class is
reached through `Dist.CLIENT` subscribers, client-side packet handlers or module-view suppliers (code evidence F11,
F12).

## 2. Findings

| Id | Finding | Evidence | Fix (spec 09 table) | Owner |
|---|---|---|---|---|
| SP-1 | **Several human players.** Spec 02 section 1.2 (invitations, Lord and Member ranks, leaving with settlements, a second faction); 01's player-versus-player war; 08's capital lost when "its owner leaves a multiplayer faction"; REL's romance by other players and `officersCanLead`. In code: `/colonynations faction invite/accept/leave/stay`, the Members tab, colony ranks written for other players, `war.playerVsPlayer` (off), capital cause `LEFT`. | specs: known items 1a, 8, 10 to 12, 16; code: F1 (`core/FactionService.java:352-579`) | Single-owner model; remove from scope or put behind a disabled `multiplayer` flag that is not designed or tested | Government modules thread (02, 01, core), Capitals (08), Colony Relations |
| SP-2 | **"Offline" player logic.** REL `ignoreWhenOffline` and the spouse penalty "away/offline"; 01 Regency "when the player is offline"; Nations events roll only while the owner is online; Government delegation acts only "while online or a Regent"; Colony Minds' upgrades need an online manager. In single player these are always true or never reached, but the options and wording assume a server. | specs: items 2, 3, 7; code: F2 (`core/EventService.java:151`, `government/Delegation.java:213`, Relations `RelationsConfig.java:79`) | Re-express as "away from the settlement" (distance), "since you last looked", "where you left off" | Government modules thread, Colony Relations, Colony Minds; the Ledger adds "Where you left off" |
| SP-3 | **Days are counted four ways.** Nations counts a slept night as a day (`dayTime / 24000`); Relations runs its own hour clock on day time; Freight's KPIs and Minds count game time (a slept night does not count); Freight's daily count uses MineColonies' colony day. Specs other than 09 have no rule for sleep and `/time`. `doDaylightCycle false` stops Nations' days. | code F3, F4 (`core/NationsService.java:329`, `:369-388`); GT section 7 | One rule for all modules (question Q-L1), then key schedules to it, handle time-of-day jumps explicitly, test pause, sleep and `/time` | Every module; decision for Scott first |
| SP-4 | **Timers that do not survive save and reload:** war town-capture progress, player dates, AI-town talk sessions, Outposts' pending "Abandon" (R-O68) and site reports (R-O54). | code F6 (`core/WarService.java:84-86`, Relations `Dates.java:116`, `core/TalkService.java:71-73`) | Save them in world data, or record that they reset on reload | Government modules thread, Colony Relations |
| SP-5 | **Settings are for a server admin, shared by every world, and not editable in game.** All gameplay options are SERVER configs (about 290 in Nations, 59 Freight, 32 Relations, 22 Minds), read from the instance's `config/` folder unless a world has its own copy; no mod has a config screen; specs say "server config", "admin command", "for servers". | code F7; GT section 8; specs items M-5, M-8, M-10, M-14, M-17, M-18 | Expose as world settings in the Ledger's Settings chapter | **This module** (World Settings, Phase 3c); wording in each spec's owner |
| SP-6 | **Data outside the world save:** Capitals writes generated blueprint packs to `<game folder>/blueprints/`, shared by every world. | code F8 (`core/CapitalGenService.java:326-336`); spec item M-18 | Keep as a regenerable cache that holds nothing world-specific, or move it; record the exception | Capitals thread |
| SP-7 | **Budgets set for a server.** FC "no measurable TPS loss on a mid-range server"; Freight's 1 ms "hard" budget never splits one colony's scan (single passes of 13 to 19 ms measured); Nations runs a whole new day in one tick (worst 28 to 34 ms, on a CI runner). | spec item 4, 6; code F9 | Restate against a mid-range PC running client and integrated server; move heavy work off the main thread or split it | Government modules thread (core new day), Colony Freight |
| SP-8 | **Real-time timers and durations without a unit.** Code: the territory "entering" toast cooldown uses the wall clock (client display only). Specs: REL "once per second", FC envoy and letter delays, 01 siege "a set time", 08 cooldowns, CM timers in seconds and minutes. | code F10 (`ui/TerritoryClient.java:144`); spec items M-3, M-9, M-11 | Convert game-state timers to ticks or days; display-only timing may stay real time (S09-2) | Government modules thread, Colony Relations, Colony Minds |
| SP-9 | **No screen pauses the game.** Every BlockUI window defaults to `pause="false"`. | code F5; GT section 6 | The Ledger's pause-while-open world setting | **This module** (Phase 1) |
| SP-10 | **Things that may go online.** None in the code. spark uploads profiler reports by default and the player's skin comes from Mojang's servers (both general knowledge, `UNVERIFIED`). | code F11; spec item M-19 | Offline fallback | Colony Minds docs (spark), **this module** (portrait fallback) |
| SP-11 | **Rule wording in spec 00.** Rule 5 "runs server-side" and Rule 8 "server config" are repeated word for word in 01 to 09; 00 has no single-player rule. | spec item 17, M-20, M-21 | Clarify as the integrated server; add a single-player rule (CR-00-1 to CR-00-5) | Scott (owner of the spec texts) |
| SP-12 | **Operator-only commands.** Many controls exist only as op-level commands (`/colonynations ...` at level 2), which in single player need cheats on (`UNVERIFIED`, general knowledge). | code Q6; spec items M-8, M-14 | Every control the player needs also gets a Ledger control | Each module, through Ledger pages |

## 3. Fixes this module applies

Recorded in [design.md](design.md) now; built in the phase named.

| Fix | Where | Phase |
|---|---|---|
| S09-1: pages filtered by discovery and intelligence of the player's faction, no "permissions" | design 3 ("visibility rule") | 2 |
| S09-2: game-state timers in ticks; render timing may use real time | design 6 | 1, 4 |
| S09-3: "open time" = key press to first drawn page with asynchronous snapshots; under 5 ms of Ledger work a frame | design 8 | 6 |
| S09-4: one realm day number for every date the player sees (`WorldState.day`); time-of-day schedules follow Q-L1 | design 6 | 4 |
| S09-5: pins, bookmarks, last page, markers, Chronicle, alerts, decisions and trackers in the world save; display options in client config | design 6 | 1, 4 |
| S09-6: first page fetched before the pause, cached pages while paused; real behaviour tested | design 6, R-L3 | 1 |
| S09-8: the player's portrait falls back to a default or layered sprite when no skin is available | design 3 (portrait block) | 2 |
| S09-9: this report lists spec 10 and Smarter Citizens as not audited from a spec file | section above | 0 |
| SP-5: World Settings for every module, kept per world | design 6 | 3c |
| SP-9: pause-while-open setting | design 6 | 1 |
| SP-2 (part): "Where you left off" and the decision queue replace login reminders and chat cards | design 7 | 4 |
| SP-12 (part): Ledger controls for what is now command-only, as each chapter lands | each chapter | 2, 3 |

S09-7 (09's own copies of Rules 5 and 8) is spec text: the design states the clarified meaning; changing the prompt is
Scott's.

## 4. Change requests to other modules

The specs in `docs/specs/` are Scott's texts, copied unchanged, so a change request is a proposal: the owning thread
applies the behaviour change in code and records it as a decision in its module's design docs, and the wording change
goes to Scott. The exact sections and proposed wording are in [audit-specs-evidence.md](audit-specs-evidence.md)
section 4; code locations in [audit-code-evidence.md](audit-code-evidence.md) section 5.

| Owner | Spec change requests | Code changes |
|---|---|---|
| Scott (spec texts) | CR-00-1 to CR-00-5 (Rule 5 integrated server and PC budgets, Rule 8 world settings, Rule 6 data in the world, a new single-player rule, Rule 3 side rules) | none |
| Government modules thread (Factions core, 01, 02, 03, 04, 05) | CR-FC-1 to 6, CR-GOV-1 to 6, CR-FAC-1 to 6, CR-TER-1 to 6, CR-BOP-1 and 2, CR-OUT-1 and 2 | SP-1 membership commands, Members tab, ranks for other players, `playerVsPlayer` behind a `multiplayer` flag; SP-2 `EventService` online check and `Delegation.ownerOnline` with its text; SP-3 `NationsService.advanceClock` after Q-L1; SP-4 capture progress and talk sessions saved, R-O68; SP-7 the new day spread over ticks; SP-8 the toast cooldown in ticks |
| Emerald Economy thread (06) | CR-ECO-1 to 3 | none found |
| Religion thread (07) | CR-RLG-1 and 2 | services on day time: hours skipped by sleep are skipped, not replayed (confirm `ServiceKeeper`) |
| Capitals thread (08) | CR-CAP-1 to 6 | SP-1 capital cause `LEFT`; SP-6 generated packs as a documented cache |
| Colony Relations | CR-REL-1 to 9 | SP-2 `ignoreWhenOffline`, `officersCanLead`; SP-3 the hour clock after Q-L1; SP-4 date sessions saved; Journal key retired with the People chapter |
| Colony Freight | CR-LOG-1 to 4 | SP-7 split one colony's scan across ticks (its R4); SP-3 one day definition |
| Colony Minds | CR-CM-1 to 7 | SP-2 the online-manager rule |

## 5. What needs Scott

- **Q-L1**: should a slept night count as a day for the faction systems? (SP-3; spec 09's default is no: count elapsed
  game time.) **Answered 2026-12-08 17:35 UTC: yes, a slept night is a day** (D-L51). Every module's day counts follow
  the sun (`dayTime / 24000`).
- **Applying the fixes**: may the other threads apply this audit's fixes to their own modules? **Answered 2026-12-08
  17:35 UTC: yes.** The same hour each owning thread (Government modules, Capitals, Religion, Emerald Economy, spec 10,
  Colony Relations, Colony Freight, Colony Minds) was sent its items from section 4.
- The CR-00 wording for spec 00 (SP-11), when he next edits the prompts.
- Removing the multi-human faction features (SP-1) follows spec 09's own rule ("remove from scope, or move behind a
  disabled `multiplayer` flag"); no decision is needed unless Scott wants to keep them.

## 6. Owners' answers (2026-12-08, folded in with Phase 1)

Each module thread read its change requests on 2026-12-08 between 07:51 and 07:52 UTC. What they said:

| Owner | Answer |
|---|---|
| Government modules thread (Factions core, 01 to 05) | Spec wording CR-FC, CR-GOV, CR-FAC, CR-TER, CR-BOP, CR-OUT: Scott's to decide; no objection to sending them as proposals. Code SP-1, SP-2, SP-4 (with R-O68), SP-7, SP-8: one PR from that thread once Scott says spec 09's single-player rule applies to 01 to 05 (asked on a card on 2026-12-08). Readings: SP-1 keeps the ranks of the faction FakePlayer owners of AI and outpost colonies (not a second human); only grants to other real players go behind the flag. SP-7 extends Balance of Power's dawn-over-ticks pattern (PR #56). SP-3 follows Q-L1. The key move to the book is agreed: `faction/KeybindRegistry` stays additive and `docs/factions/keybinds.md` is updated (done in Phase 1). |
| Religion thread (07) | Services follow the time of day: the citizen AI Mixin asks `Services.Window.open(level.getDayTime())` (time of day modulo 24,000 within the custom's hours) about every 10 ticks, so hours slept or skipped with `/time` are skipped and nobody attends late (`core/ServiceKeeper.java`, `religion/Services.java`). The happiness refresh runs once a minute on server ticks keyed to the day, so sleeping neither loses nor doubles it. Nothing counts real time. `NationsService.advanceClock` adds every skipped day to the day count but runs the new day once, so the religion daily run, customs costs and devotion run once per jump, while day-based timers count the skipped days. No code change needed beyond Q-L1. |
| Emerald Economy thread (06) | Read on `main` at a6b4bad (0.99.0-economy5), not tested in game. Nothing keys to real time (`System.nanoTime` only measures cost). Nothing keys to a player being online except through MineColonies: citizen trade runs only while the colony is loaded; the player treasury is counted every 100 ticks where its chunks are loaded (`core/WarehouseTreasury`). CR-ECO-3: citizen trade batches run only while `colony.isDay()` (`core/CitizenTradeService`); a skipped day has no batches, no catch-up and no penalty. New finding: a multi-day jump (`/time add 72000`) advances the day count by every day but runs one economy day (mining, taxes, wages, Mint, attrition and upkeep once); `/time set` backwards only resets the clock day. No economy code change needed. |
| Capitals thread (08) | Agrees with CR-CAP-1 to 6. CAP-1: cession is already built (`capital/Cession`). CAP-3: `capital preview <hut> <form> <level> <pos> [theme]` pastes in the current world (an op-level command, so cheats on); only the spec text is out of date. CAP-4 corrected: the same style pack, pack version and generator version give the same buildings (the seed is a hash of pack, version, government, building, level and generator version, `capital/gen/GenRandom.java`; no world seed); the packs stay in the instance folder because Structurize registers packs per session and no unregister call was found (`UNVERIFIED`). CAP-5 is already built (daemon thread, at most 8 events a tick to the server, worst tick 0.126 ms). CAP-6: `capitals.replaceCooldownDays` (default 20) counts Colony Nations days, so it follows Q-L1. SP-1: the capital cause `LEFT` goes behind the `multiplayer` flag once it exists; `CapitalGameTests` and `FactionGameTests` use a second player and will turn the flag on. SP-6: done in PR #130 (capitals design 15.22). |
| Spec 10 thread | Answered on 2026-12-08 in `docs/overhaul/ground-truth.md` section 11 (folded in with Ledger Phase 2). Of the ten checklist questions spec 10 answers N to 1-5, 9 and 10, and P to three: 6 (its settings are a server config, a world setting under Rule 8, shared by every world until the per-world copy, D-L6), 7 (all its state saves with the world; only that settings file sits in the instance's `config/`) and 8 (its own timers count game time, D-V15, but Colony Nations' daily systems count day time until Q-L1 is settled, so the two clocks differ after a slept night, R-V14). No change requests beyond SP-3, which waits for Q-L1. Its screens are Ledger pages (overhaul design 16), reserved in Ledger design section 4 and listed in section 11; they register through the page API in spec 10's own phases. |
| Colony Relations, Colony Freight, Colony Minds | No thread works on them now; their change requests wait for an owner (the coordinator assigns them once Scott answers the card on applying the audit's fixes). |

The `multiplayer` flag: proposed name `factions.multiplayer` (server config, default false), built by the Government
modules thread with SP-1 after Scott's answer; the Capitals thread gates `LEFT` behind it and turns it on in the two
GameTests that use a second player.
