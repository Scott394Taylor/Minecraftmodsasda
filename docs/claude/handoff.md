# Handoff: where each addon stands (2026-12-07, updated 02:45 UTC)

Written at 09:40 UTC for a move to local Claude Code; that move was reversed and the cloud project thread for the
Factions specs resumed (updated after PR #30 merged and the Factions 02 Phase 5 PR opened). A local session can pick up at any time. Read this with `project-status.md` (PRs, issues) and the addon's `.claude/rules/<modid>.md`.

## Summary

| Addon | On `main` | Installed on the PC | Open PR | Next step | Spec |
|---|---|---|---|---|---|
| Colony Trade | not on `main` | PR #8 build (trading tested OK) | #8 | Scott reviews and merges #8 | none (chat request) |
| Colony Minds | 0.0.1-design | 0.0.1-design, built before a later fix (see below) | none | Phase 1 MVP: safer citizens | `mods-src/colonyminds/docs/08-roadmap.md` |
| Colony Relations | 0.6.0-faith (faith factor, clergy at weddings and funerals, with Religion 5a, PR #89; before it 0.5.0-unfree, PR #43); 0.7.0-singleplayer open (Realm Ledger audit fixes, People pages) | 0.6.0-faith since 2026-12-07 (with Colony Nations 0.76.0) | none | Phase 5: content and balance | `docs/specs/MineColonies_Relationship_System_Subagent_Prompt.md` |
| Colony Nations | 0.75.0-capitals4d (merge 1fb3206, Capitals PR #92; Outposts Phase 3c part 2, 0.74.0-outposts3c2, PR #91, merge 6316c5a; Emerald Economy Phase 1b, 0.73.0-economy1b, PR #90, merge 3a8f15e; Religion Phase 5a, 0.72.0-religion5a, PR #89, merge fd88312; Capitals Phase 4 part 2, 0.71.0-capitals4b, PR #87, merge 5773094; Outposts Phase 3c part 1, 0.70.0-outposts3c1, PR #88, merge ac7874c; Religion Phase 4b, 0.68.0-religion4b, PR #85, merge 81c7f72; Outposts Phase 3b, 0.67.0-outposts3b, PR #86, merge 386e31e; Capitals Phase 4 part 1, 0.65.0-capitals4a, PR #84, merge 9adf627; Outposts Phase 3a, 0.64.0-outposts3a, PR #81, merge d98a5c2; Religion Phase 4a, 0.63.0-religion4a, PR #83, merge 636268b; Capitals Phase 3, 0.62.0-capitals3, PR #82, merge 6ce7f9d; Religion Phase 3, 0.61.0-religion3, PR #78, merge d8a0a9f; Capitals Phase 2 part 2, 0.60.0-capitals2b, PR #77, merge 3feaff5; Outposts Phase 2b part 3b, 0.59.0-outposts2b4, PR #80, merge 8368bfa; Outposts Phase 2b part 3a, PR #79, merge bfd3001; Outposts Phase 2b part 2, PR #75, merge d117b50; Outposts Phase 2b part 1, PR #71, merge 44bd3c7; Emerald Economy Phase 1a, PR #65; Outposts Phase 2a, PR #67, merge 5b2dbc1; Outposts Phase 1b part 1, PR #61, merge 77e67d2; Outposts Phase 1b part 2, PR #62, merge 9d88cee; Outposts Phase 1a, PR #60, merge 0993bcc; BoP Phase 4 soak plus D-P40 runaway-leader rule, PR #58; spec 04 complete; Outposts Phase 0 docs, PR #59) | 0.76.0-religion5b since 2026-12-07 18:21 UTC (main run 47888048147), not played yet | Spec 05 Outposts Phase 5b part 3 (0.97.0-outposts5b3, provisional; soak, D-O108, D-O109, completion report; PR #118; part 2, 0.96.0-outposts5b2, PR #114, merged 48ae282; part 1, 0.92.0-outposts5b1, PR #111, merged dc48b3a) | Spec 05 is complete once PR #118 merges, pending Scott's in-game checks (outposts design 18.1) and his answers in `mods-src/colonynations/docs/outposts/completion-report.md`; 06 and 07 run in their own threads, from their Phase 0 plans | `docs/specs/factions/05_...` to `08_...` + `notes/factions-plans/` (cloud project) |
| Colony Freight | 0.6.0-phase6 plus the Dispatcher fix (PR #18) | 0.6.0-phase6, before the fix | #100 (tick budget) | Scott reviews #100 | `docs/specs/MineColonies_Logistics_Redesign_Subagent_Prompt.md` (all phases done) |

In-game results Scott has reported: Colony Trade's trading works, and the Nations bookmark works. The builds now
installed of Minds, Relations, Nations and Freight have not been played yet. Playing them in the TEST world is the
check every addon still needs.

## Colony Trade (`colonytrade`)

- Code: branch `claude/project-thread-wubf2u`, PR #8 (open since 2026-12-05, no conflicts on 2026-12-06, CI builds
  the jar).
- Installed: a PR #8 build. Scott tested trading between colonies: OK.
- Next: merge #8 (Scott's call). No further phases were asked for.
- Open: the Freight Dock IMC link (`freight_dock`) has no Colony Trade side yet (Colony Freight D21).
  Colony Nations Q1 asks whether Trade's routes should stay separate from Nations' caravans (recommended: separate).

## Colony Minds (`colonyminds`)

- `main`: 0.0.2-design, Phase 0 (design docs and a compiling skeleton) plus the Realm Ledger single-player audit fixes
  (PR #161, 2026-12-08): no online-manager wait for autonomous upgrades, one day rule (`core/GameDays`: a slept night
  is a day, Scott's Q-L1 answer), chat by distance, save schema 2. Not playable.
- Installed: 0.0.1-design built from commit be9a265 (run 47508542570). `main` has a later change in the same version
  (from PR #10): Colony Minds turns its relationship graph off when Colony Relations is loaded. The PC's jar does
  not have it, and Colony Relations is installed. Rebuild from `main` before playing with both.
- Next: Phase 1 "MVP: safer citizens" (hazard-aware navigator, hazard memory, fire/water reactions, stuck tiers,
  GameTests G-A1 to G-A7), but only once Scott says go: Q10 below keeps the addon design-only until then. Exit: in
  30 minutes no citizen walks through fire/lava-adjacent nodes when a detour exists, under 0.5 ms/tick. Phase 2
  (autonomy) and Phase 3 (relationship hooks) follow; Phase 3 touches what Scott moved to Colony Relations on
  2026-12-05.
- Open questions (`docs/09-open-questions.md`, current default in brackets): Q1 propose a path-cost hook upstream
  (not proposed), Q2 write MineColonies' partner field (no, mirror only), Q3 Pathfinding Edition (defer when
  present), Q4 upgrade budget (1 upgrade per 7 days, max level 3, REQUEST mode), Q5 light reads off-thread
  (`darkPenalty` off), Q6 Mind bookmark position (fix after a screenshot), Q7 MindOfTheColony (no special handling),
  Q8 final name (`colonyminds`), Q9 text display (bubbles + Mind-tab log), Q10 running an addon MineColonies' team
  says it does not support (design only until Scott says go).

## Colony Relations (`colonyrelations`)

- `main`: 0.4.0-phase4 (PR #20 merged 2026-12-06): Phases 0 to 4 (social core, life paths, player romance, all
  events, Social tab, family tree, adoption, reputation).
- Installed: 0.6.0-faith since 2026-12-07 18:21 UTC (main run 47846860442, jar 513,094 bytes, SHA-256
  1C6D151D03B6127C7C0244277ACB9FD4AE7E4F34694FF7D92B07B686E3A709FB), installed with Colony Nations 0.76.0; the old
  0.4.0-phase4 jar and both configs are in backup `colonynations-update-20261207-1121`. Not played yet. Earlier backup
  with the 0.2.0 jar and the TEST world: `colonyrelations-0.4.0-install-20261205-2247`.
- 0.7.0-singleplayer (2026-12-08, branch `claude/project-thread-k0jkts`, after Scott's "Yes, apply them" to the Realm
  Ledger's single-player audit and "a slept night is a day" on Q-L1): `officersCanLead` and `ignoreWhenOffline` removed
  (windows count colony hours; owner or Officer rank leads), dates saved as colony notes, the Journal key retired and
  the Journal, Social page and family trees sent to the Ledger's People chapter over IMC `ledger_register`
  (`integration/LedgerPages`); `/colonyrelations journal` opens the old window. Report: `docs/single-player-report.md`
  (D48-D51). Colony Nations' `faction/KeybindRegistry` still lists `key.colonyrelations.journal`: the Ledger thread
  removes it.
- 0.5.0-unfree (PR #43, merged 8c75010 with Colony Nations 0.23.0): other mods may name unfree citizens over IMC
  (`romance_veto`, `integration/Vetoes`); RomanceGate rule 1b refuses them (Colony Nations' war captives). Ground
  truth correction: MineColonies reuses citizen ids (R25).
- 0.6.0-faith (built with Colony Nations' Religion 5a, same PR): `integration/Faiths` reads Colony Nations' IMC
  `citizen_faith`, `faith_affinity`, `rite_officiant`; the affinity baseline adds `faithAffinity` (5, config `faith`)
  x the faith factor (`Compatibility.withFaith`); weddings and the grief event's "Hold a funeral" name the clergy
  officiant where Colony Nations says that tradition's clergy officiated (`clergyRites`). `Vetoes` now reads only its
  own IMC method (FML's IMC stream removes every message it passes). Effect type `rite`; `Effects.Context` carries the
  event's data. `CompatibilityTest` (3).
- Next: Phase 5 "Content and balance": dialogue library to target, balance pass, complete translations,
  compatibility checks with popular MineColonies addons. Exit: no event fails the balance validator; tick cost
  < 0.5 ms. The spec expects play-testing before balancing (Q9 waits on play).
- Open questions (`docs/open-questions.md`, defaults in code), the ones from Phases 3 and 4 that need Scott:
  - Q12: a married player cannot divorce their spouse (the spec names a penalty but no way to do it).
  - Q13: citizens need a real Wedding Ring to propose (`ringlessProposals = false`, from Scott's "apply player
    romance rules to NPCs" note). Keep, or bring back Phase 2's proposal without a ring after 2 days?
  - Q14: default keys. Changed in 0.4.1-keys (Factions Phase 2 PR) to Scott's own bindings: Talk = mouse button 4,
    Journal = Shift + Left Alt (J clashed with Xaero's World Map x MineColonies, G with Fyrd 'N Fealty).
  - Q15: date-invitation odds `clamp(0.35 + R/100 + A/200 - T/100, 0.10, 0.95)` (the spec gives none).
  - Also unanswered: Q16 defaults for events without an "Ignore", Q17 reputation points and trait weights,
    Q18 leader's-children rules. Q1 to Q11 list the other defaults in use.

## Colony Nations (`colonynations`) and the Factions modules

The detail for this addon (what is on `main`, what is installed, each module's phases and open questions) is in
`docs/claude/handoff/colonynations.md`, moved there on 2026-12-10 so this file stays small enough to read at the start
of every session. Read that file when you work on Colony Nations. Per-module as-built notes are in
`docs/claude/factions/` (index: `.claude/rules/factions.md`).

## Colony Freight (`colonyfreight`)

- `main`: 0.6.0-phase6, all spec phases (0 to 6, with the 6b benchmark and GameTests) merged.
- Installed: 0.6.0-phase6 from run 47585802392 (59318bb), before the Dispatcher fix. Not played yet.
- PR #18 (the Dispatcher fix: `assignment.fillAhead` false, `waveStacks` 16, `[bench-xN]` repeats) merged by Scott
  2026-12-07 (57b79d6). Scott was told not to seat a Dispatcher until it lands; the installed jar predates it.
- PR #100 (0.6.1-tickbudget, branch `claude/project-thread-7dtlq4`): a Dispatcher pass is spread over ticks within
  the 1 ms budget; 94-99% of busy ticks stay within it, some single steps still take 5-15 ms (D33).
- Next after #100:
  GameTests for Dock put-away and KPI sampling (D31); the in-game checks listed as "Still open" per phase in
  `docs/08-roadmap.md`; companion IMC code in Colony Trade and Colony Nations (D21).
- Questions: Q1 to Q8 were all answered by Scott on 2026-12-05 (`docs/09-open-questions.md`). What is still open
  is the outcome, not a question: the spec's target (mean lead time at least 30% lower than plain MineColonies) is
  missed. After the fix, normal load is level (-1.0%, within run-to-run noise) and heavy load completes 5.4% more
  orders. Whether to keep chasing the target or accept this is Scott's call.

## Project-wide

- Backups: the charter says keep the last 5. The backups folder had 23 entries at the last count (after the Colony
  Nations 0.6.1 install, 2026-12-05 evening Denver time). Nobody pruned them, because pruning was raised with Scott
  and not answered. Ask him which to keep before deleting anything; never delete the newest.
- Issues #1, #2, #3, #7 (P0) and #4 (P1) are still open from the first audit, though the audit worked around most of
  them in the instance (`project-status.md`). The charter says P0 first; ask Scott whether to close them.
- PR #6 (repo scaffold) is still open and has never had a CI run.
- `CLAUDE.md` still says the addons compile against NeoForge 21.1.238 while the instance runs 21.1.268. Raising
  `neo_version` changes what every addon builds against; propose it as its own PR.
