# Phase 0 report — hook verification

**Built:** `00-ground-truth.md` (all 11 hooks the roadmap lists, with file paths at MineColonies tag `v1.21.1-1.1.1420`),
`core/MineColoniesHooks.java` (subscribes to all 20 MineColonies event types and logs them with their payload), and the
Relationships bookmark on every citizen window (`client/ClientEvents.java`, `client/RelationsTab.java`). Phase 1 was built on
top in the same PR, so the "empty tab" of the exit criterion is already the real tab.

**Exit criterion:** "a test addon that adds an empty Relationships tab and logs every colony event."

| Part | Status |
|---|---|
| Compiles against the pack's exact MineColonies jar | **Met** (CI run 47513173797, green) |
| Tab appears on the citizen window | **Not yet confirmed in game.** Needs Scott's instance. Same technique as Colony Trade's town hall tab, which Scott confirmed works. |
| Every colony event logged | Code complete: `/colonyrelations debug events on`, then play; lines start with `[colonyrelations/events]` in `logs/latest.log`. **Not yet confirmed in game.** |

**Fallbacks documented** (Ground Truth): no tab API → ScreenEvent injection with self-disable on error; no Town Hall tab API →
bookmark injection (Phase 4); no birth event or parent hook → MineColonies' partner field + housing (Phase 2); no work-speed hook
→ vanilla speed/haste effects (Phase 2, effect size UNVERIFIED); job pause → `ICitizen#setPaused` (API).

**Deviations from the spec**

| # | Spec | Done instead | Why |
|---|---|---|---|
| D1 | Citizen tab via a minimal Mixin (MindOfTheColony pattern) | NeoForge `ScreenEvent.Init.Post` + BlockUI `Loader` | Zero Mixins: MineColonies' `AGENTS.md` doesn't support Mixin addons; this route is already proven by Colony Trade. |
| D2 | MindOfTheColony persists via citizen NBT Mixin | Own SavedData per colony | Spec's own section 11 asks for this; no Mixin needed. |
