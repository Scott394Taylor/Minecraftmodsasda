# Colony Minds (working title)

A MineColonies addon for Arcanus Ex Machina (MC 1.21.1, NeoForge, MineColonies 1.1.1420) that makes citizens:

* **safer**: hazard-aware path costs (lava, fire, cactus, deep and flowing water, falls, suffocation, crops, storms, hostile mobs, remembered danger spots), reactions (escape fire, surface, retreat, shelter), hazard reports and smarter stuck recovery;
* **more autonomous, and explainable**: traits, needs and goals, leisure choices from a published utility formula, career and upgrade *requests* the player approves (Advisory / Request / Autonomous per colony), and a Mind tab that shows every decision with its reason and score;
* **social**: a per-colony relationship graph (familiarity, affinity, trust, rivalry, romance) with states from stranger to spouse, a hard age rule in the data layer, a versioned API with NeoForge events, and datapack-driven text events with a 494-sentence starter library.

**Status: design + compiling skeleton (Phase 0).** Not ready to play. See `docs/08-roadmap.md`.

**No Mixins.** MineColonies' `AGENTS.md` says it does not support addons that patch its internals. Colony Minds uses the public API, NeoForge events, BlockUI's loader, and a short list of public methods on core classes (all listed in `docs/00-ground-truth.md` §7). MineColonies' team may still treat any addon as unsupported (`docs/07-risk-register.md` R0).

## Docs

| File | Contents |
|---|---|
| `docs/00-ground-truth.md` | What MineColonies 1.1.1420 actually provides, with file paths and line numbers |
| `docs/01-architecture.md` | Architecture, data flow, package layout, lifecycle |
| `docs/02-workstream-a-pathing.md` | Hazard costs (formulas and weights), memory, reactions, reporting, stuck tiers |
| `docs/03-workstream-b-autonomy.md` | Traits, needs, utility model with a worked example, careers, upgrades, explainability |
| `docs/04-workstream-c-relationships.md` | Relationship model, age rule, drivers, API, text events, content |
| `docs/05-test-plan.md` | JUnit (written), GameTests and manual checklist (planned) |
| `docs/06-performance.md` | Tick cost estimates and how to profile |
| `docs/07-risk-register.md` | Compatibility and risk register |
| `docs/08-roadmap.md` | MVP → v1 → relationship hooks |
| `docs/09-open-questions.md` | Questions for Scott |

## Build

CI (`.github/workflows/colonyminds.yml`) builds the jar and runs the unit tests; the jar is the `colonyminds-jar` artifact. Locally: `gradle build` with JDK 21 (no wrapper jar is committed, the same as Colony Trade).

## Data and tools

* `src/main/resources/data/colonyminds/colonyminds/` — `text_events/`, `text_pools/`, `job_groups/` (datapacks can override or add any of them).
* `schemas/` — JSON Schemas for those three file types.
* `tools/textgen/` — source lines and the generator for pools + `en_us.json` (`python3 -I tools/textgen/gen_data.py src/main/resources`).
* `tools/validate_data.py` — schema + cross-reference check (`python3 -I tools/validate_data.py .`, needs `jsonschema`).

## Commands

Run inside a colony; they use MineColonies' own permissions (MANAGE_HUTS to change, ACCESS_HUTS to view).

* `/colonyminds autonomy advisory|request|autonomous`
* `/colonyminds requests`
* `/colonyminds approve <id>` / `/colonyminds deny <id>`
