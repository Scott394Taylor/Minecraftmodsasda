# 08. Phased roadmap

Each phase ships as its own PR, compiles in CI, and is tested on Scott's instance (after a backup) before the next starts. Every phase can be switched off in the server config.

## Phase 0. Design and skeleton (this PR)

Ground Truth, architecture, workstream docs, data files and the compiling skeleton. Nothing is expected to be "fun" yet.

Exit: CI green (compile + 21 unit tests), Scott has read the open questions.

## Phase 1. MVP: safer citizens (workstream A)

* Hazard-aware navigator in LAYER mode, the cost model wired, `dangerousblocks` tag entries.
* Hazard memory from damage and deaths, decay, clearing on block changes.
* Reactions: escape fire, surface from water.
* Stuck escalation tiers and the stuck report interaction.
* GameTests G-A1 to G-A7.

Exit: in a 30-minute session no citizen walks through fire/lava-adjacent nodes when a detour exists, no new "stuck" complaints, spark shows < 0.5 ms/tick.

## Phase 2. v1: citizens with a mind (workstream B, plus explainability)

* Traits and needs for every citizen (with inheritance), leisure activities via the utility model.
* Mind tab with traits, needs, decisions and reasons.
* Career and upgrade requests with REQUEST as default, approval from the Mind tab and commands. Career scoring (currently a stub) implemented.
* GameTests G-B1 to G-B4.

Exit: decisions in the Mind tab make sense to Scott in play; no work order is ever created without his approval in REQUEST mode.

## Phase 3. Relationship hooks (workstream C)

* Relationship graph, drivers, states, age rule, partner mirror.
* Text events with the 494-sentence library, bubbles/log/chat.
* Public API (version 1) and events documented for other mods.
* GameTests G-C1 to G-C5.

Exit: friendships form and show in the Mind tab; lines feel varied (no repeats within the memory window); age rule tests green.

## Later (not committed)

* Upstream proposal to MineColonies for a path-cost hook (Open Q1), which would remove our navigator subclass.
* Romance content mod on top of the API (only if Scott wants it; Open Q2).
* More text content and translations (datapack/resource pack only, no code).
