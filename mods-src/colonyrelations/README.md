# Colony Relations (`colonyrelations`)

Friendship, courtship, marriage and family for MineColonies citizens, with player relationships and
player-resolved colony events. Personal build for the Arcanus Ex Machina pack (MC 1.21.1, NeoForge, MineColonies 1.1.1420).

**Status: Phase 1 (social core).** Built from Scott's spec, phase by phase. See `docs/`.

| Doc | What |
|---|---|
| `docs/00-ground-truth.md` | Phase 0: every MineColonies/BlockUI hook, with file paths, verified in source |
| `docs/01-architecture.md` | Packages, data flow, the no-Mixin rule, how it sits next to Colony Minds |
| `docs/phase-0-report.md`, `docs/phase-1-report.md` | What was built, exit criterion, deviations from the spec |
| `docs/risk-register.md`, `docs/open-questions.md` | Risks and decisions for Scott |

## Playing it (Phase 1)

* Open any citizen's window: the new **heart bookmark** at the top left opens their Relationships tab.
* Stand within 16 blocks of the citizen. You get **3 social actions per citizen per in-game day**: Talk, Work? (ask about work),
  Praise (compliment) and Gift (gives the item in your main hand). Locked buttons explain why on hover; hovering a stat bar shows
  its last change and the reason.
* Citizens get to know coworkers, housemates and neighbours on their own; their strongest ties show under "Their circle".
* `/colonyrelations inspect <citizenId>` prints a citizen's traits and relationships (stand in the colony).
* Ops: `/colonyrelations set <citizenId> <stat> <value>`, `/colonyrelations debug events on|off`, `/colonyrelations debug perf`.

## Safety rules (enforced in code)

* Romance only between two adults who aren't family, and never configurable (`core/RomanceGate.java`, unit-tested over every
  combination of settings). Re-checked on every read, so old saves or other mods can't leave a child in a romantic state.
* No Mixins. Its own save file per colony (`<world>/<dimension>/data/colonyrelations_<id>.dat`): removing the mod leaves
  MineColonies' colonies untouched.

## Building

CI only (`.github/workflows/colonyrelations.yml`): validates data, compiles against the pack's exact MineColonies jar via
CurseMaven, runs the unit tests and uploads the jar as the `colonyrelations-jar` artifact.

Dialogue and data files are generated: edit `tools/textgen/lines.py` (lines) or `tools/textgen/gen_content.py` (traits,
gift tastes, job groups, UI strings), then run `python3 -I tools/textgen/gen_content.py .` and `python3 -I tools/validate_data.py .`.
