# Colony Relations (`colonyrelations`)

Friendship, courtship, marriage and family for MineColonies citizens, with player relationships and
player-resolved colony events. Personal build for the Arcanus Ex Machina pack (MC 1.21.1, NeoForge, MineColonies 1.1.1420).

**Status: Phase 2 (citizen life paths), version 0.2.0.** Built from Scott's spec, phase by phase. See `docs/`.

| Doc | What |
|---|---|
| `docs/00-ground-truth.md` | Phase 0: every MineColonies/BlockUI hook, with file paths, verified in source |
| `docs/01-architecture.md` | Packages, data flow, the no-Mixin rule, how it sits next to Colony Minds |
| `docs/phase-0-report.md`, `docs/phase-1-report.md`, `docs/phase-2-report.md` | What was built, exit criterion, deviations from the spec |
| `docs/risk-register.md`, `docs/open-questions.md` | Risks and decisions for Scott |

## Playing it (Phase 1)

* Open any citizen's window: the new **heart bookmark** at the top left opens their Relationships tab.
* Stand within 16 blocks of the citizen. You get **3 social actions per citizen per in-game day**: Talk, Work? (ask about work),
  Praise (compliment) and Gift (gives the item in your main hand). Locked buttons explain why on hover; hovering a stat bar shows
  its last change and the reason.
* Citizens get to know coworkers, housemates and neighbours on their own; their strongest ties show under "Their circle".
* `/colonyrelations inspect <citizenId>` prints a citizen's traits and relationships (stand in the colony).
* Ops: `/colonyrelations set <citizenId> <stat> <value>`, `/colonyrelations debug events on|off`, `/colonyrelations debug perf`.

## Playing it (Phase 2)

* Citizens now court, date, get engaged, marry, move in together, quarrel, separate, reconcile or divorce, and grieve on
  their own. Courtships, engagements, weddings and separations are announced in chat (`announceLifeEvents`).
* **Wedding Ring**: emerald over three gold ingots in a crafting table, or ask a Blacksmith. A citizen who wants to propose
  asks the Town Hall for one; a ring in the Town Hall or a warehouse is used. After 2 days without one they propose anyway,
  with less chance of a yes.
* **Decisions for the leader** appear in chat with a clickable **[Resolve]** that opens the event window: Wedding Blessing,
  Housing Petition, Marital Dispute, Grief, New Arrival. Unanswered ones take their default when the time runs out; the
  clock pauses while no leader is online. `/colonyrelations event list` shows what is waiting.
* Ops: `/colonyrelations debug life` (couples and waiting decisions), `debug hours <n>` (the colony lives n hours fast),
  `debug fire <event> <a> [b]`, `debug bond <a> <b> <state>`.
* Server config section `[life]`: `citizenPairing` (OPPOSITE or ANY), `leisureHours`, `ringWaitDays`, `ringRequests`,
  `weddingHour`, `autoHousing`, `announceLifeEvents`.

## Safety rules (enforced in code)

* Romance only between two adults who aren't family, and never configurable (`core/RomanceGate.java`, unit-tested over every
  combination of settings). Re-checked on every read, so old saves or other mods can't leave a child in a romantic state.
* No Mixins. Its own save file per colony (`<world>/<dimension>/data/colonyrelations_<id>.dat`): removing the mod leaves
  MineColonies' colonies untouched.

## Building

CI only (`.github/workflows/colonyrelations.yml`): validates data, compiles against the pack's exact MineColonies jar via
CurseMaven, runs the unit tests and uploads the jar as the `colonyrelations-jar` artifact.

Dialogue and data files are generated: edit `tools/textgen/lines.py` (lines), `tools/textgen/events.py` (event and life
texts) or `tools/textgen/gen_content.py` (traits, gift tastes, job groups, UI strings), then run
`python3 -I tools/textgen/gen_content.py .` and `python3 -I tools/validate_data.py .`. Events themselves are JSON in
`src/main/resources/data/colonyrelations/relationship_events/`.
