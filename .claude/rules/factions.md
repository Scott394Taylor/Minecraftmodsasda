---
paths:
  - "docs/specs/**"
  - "mods-src/colonynations/**"
---

# Factions modules (specs 00 to 10): rules and index

This file is attached to every session that opens a file under `mods-src/colonynations/` or `docs/specs/`, so keep it
short (under 8 KB). It holds only what every Factions module needs. The as-built notes of each module (phases,
versions, PRs, decisions, gotchas) are in `docs/claude/factions/`, one file per spec, and are not attached
automatically: read the file of the module you are about to change, and only that one unless your change crosses modules.

| Spec | As-built notes | Size | Entries |
|---|---|---|---|
| Government v2 (spec 01) | `docs/claude/factions/01-government.md` | 18 KB | 15 |
| Factions and Faction Panel (spec 02) | `docs/claude/factions/02-factions.md` | 4 KB | 5 |
| Territory and Borders on Xaero's map (spec 03) | `docs/claude/factions/03-territory.md` | 11 KB | 6 |
| Balance of Power (spec 04) | `docs/claude/factions/04-balance-of-power.md` | 15 KB | 8 |
| Outposts (spec 05), with the expansion border | `docs/claude/factions/05-outposts.md` | 80 KB | 22 |
| Emerald Economy (spec 06) | `docs/claude/factions/06-emerald-economy.md` | 12 KB | 17 |
| Religion (spec 07) | `docs/claude/factions/07-religion.md` | 14 KB | 15 |
| Capital Settlements (spec 08) | `docs/claude/factions/08-capitals.md` | 25 KB | 19 |
| Realm Ledger, the unified book UI (spec 09) | `docs/claude/factions/09-realm-ledger.md` | 15 KB | 16 |
| Settlement and Diplomacy Overhaul (spec 10) | `docs/claude/factions/10-overhaul.md` | 38 KB | 36 |

Where to write: new as-built notes go at the end of the matching file in `docs/claude/factions/`. Add a line here only
for a rule or decision that applies to every module.

Why the split (2026-12-10): this file had grown to 237 KB. A check on 2026-12-10 showed the harness attaching only its
first 1,320 lines (149 KB) when a Colony Nations file was read, so every such session carried the oldest notes
(Government to Religion Phase 2) and silently missed the newest ones (Religion Phase 3 onward, Capitals, Realm Ledger,
Overhaul). Nothing was deleted: every bullet is either below or in one of the files above.

## Rules and decisions for every module

- Scott sent the set on 2026-12-06: `docs/specs/factions/00_Shared_Project_Rules.md` plus 01 Government v2,
  02 Factions and Faction Panel, 03 Territory Borders on Xaero's map, 04 Balance of Power, 05 Outposts,
  06 Emerald Economy, 07 Religion, 08 Capital Settlements.
- Precedence: 00 wins over 01-08 when they disagree. Its Rule 1 (historical accuracy: cite sources, label
  `UNVERIFIED`, label simplifications) outranks everything. On its own topic a numbered spec overrides the older
  addon specs in `docs/specs/` (00 lists exactly how).
- Decision: "Factions core" = Colony Nations. The modules are packages inside `mods-src/colonynations`, each one
  switchable in the server config, not separate mods.
- Order: 01 first (Phase 0 historical research + code ground truth, then Phase 1), then 02 to 08 in order.
- 2026-12-06 09:48 UTC Scott granted full permission for 00 to 08 (all phases, no stop between phases, merge green
  PRs, install with a backup). Order chosen: spec 02 Factions next, then Government Phases 2 to 7, then 03 to 08.
- Versioning (agreed with the Capitals and Religion threads, 2026-12-07): from now on no thread reserves version
  numbers; each PR takes the next free minor on `main` when it merges `main` before its final CI.
- Thread split (Scott, 2026-12-07 02:14, 02:16 and 02:37 UTC): spec 06 (Emerald Economy) runs in its own cloud thread "Build
  Emerald Economy faction module" (branch `claude/project-thread-o6p7lf`, package `com.aexm.colonynations.economy`);
  spec 07 (Religion) in "Build Religion faction module" (branch `claude/project-thread-f56kkx`, package
  `com.aexm.colonynations.religion`); spec 08 (Capital Settlements) in "Build Capital Settlements faction module".
  This thread ("Build faction government modules") does spec 05 only. Outposts touch points for spec 08:
  `Factions.nextCapital` (two passes, D-O19) and the shared peace term `cede_settlement` (outposts design 10.4, 10.6).
  Agreed between threads: Historical Basis sections 18 Outposts, 19 Emerald Economy, 20 Religion, 21 Capitals (in
  `docs/government/historical-basis.md`); Phase 0 PRs are docs only with no version bump; for code PRs whoever merges
  second rebases on main and takes the next free minor; shared files are edited additively only; each thread edits
  only its own rows in shared docs; ask the owning thread before changing a signature (Outposts calls
  `Treasury.funds(state, n, day)` and `Treasury.spend(state, n, cost, day)`; spec 06 keeps both).
- The cloud project thread "Build faction government modules" works on Factions again (branch
  `claude/project-thread-y3grm8`). Never reuse `claude/project-thread-y09okx`.
- Single-player mode for Factions core and specs 01-05 (0.136.0-singleplayer provisional; Scott approved the Realm
  Ledger audit's fixes 2026-12-08 17:35 UTC): `docs/factions/single-player.md`. Server config `factions.multiplayer`
  (default false; pure flag `Factions.multiplayer`) hides invite/accept/leave/stay, the Members tab and other members'
  colony ranks (the owner keeps ranks in FakePlayer-owned faction colonies, D-F1) and turns player-vs-player war off;
  events roll while any player is in the world and Delegation counts the owner present (SP-2); captures, conversations
  and a pending outpost "Abandon" are saved in `WorldState.pending` (`persist/PendingRecord`, SP-4, R-O68 resolved); a
  clock-driven new day runs as seven stages over ticks (`NationsService.stages`, `spreadNewDay`, `finishDawn` on
  commands/stop, GameTest `DawnGameTests`); the entering toast counts game ticks. A slept night is a day already (Q-L1).
