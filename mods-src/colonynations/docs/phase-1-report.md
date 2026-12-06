# Phase 1 report

## Done

- Nations, settlements, cultures, governments, personalities from datapacks.
- Region planning around players; existing-world rule `UNEXPLORED_ONLY` (Scott, 2026-12-05) via inhabited time read from region files.
- Abstract economy and build planner, time-sliced (2 settlement-days per tick).
- Founding: real MineColonies colony owned by the nation's FakePlayer, buildings pasted with MineColonies' creative handler, levels set like MineColonies' own creative paste.
- Player colonies registered as player nations (also colonies made before install).
- Sleep-side hand-off (real buildings copied back).
- Read-only API (`INationsApi`) and 10 NeoForge events, `HostilityEvent` cancellable.
- `/colonynations status | list [settlements] | inspect | nearest | found | plan | advance | relation`.
- Save: gzip JSON, versioned, unreadable saves kept aside.

## Deviations from the spec

| # | Spec | What was done | Why |
|---|---|---|---|
| D1 | Settlements placed at world generation | planned abstractly, founded when a player comes near | a colony cannot be created inside world generation (no colony manager on WorldGenRegion); avoids force loading |
| D2 | Hostile standing maps to MineColonies Hostile rank | off by default (`mapHostileRank`) | Hostile rank makes guards attack, which would be war |
| D3 | Full hand-off both ways | Phase 1 copies buildings only, population stays abstract | MineColonies spawns its own first citizens; copying that count would shrink towns |
| D4 | Rotation of buildings | all buildings face the same way (no rotation) | simplest correct layout; rotation toward the Town Hall in Phase 2 |
| D5 | All template buildings placed | only those inside the colony's initial claim (about 9 at default size); the rest stay unplaced | huts outside the claim do not register |
| D6 | Blocked sites | the planned spot and loaded spots up to 144 blocks away are tried; if none fits, the site waits a day and tries again (reason shown by `inspect`) | relocation further away is Phase 2 |

Phase 2 (2026-12-06, [11-phase-2.md](11-phase-2.md)) resolved D3 (population hand-off both ways), D5 (unplaced
buildings are placed on later visits as the claim grows) and D6 (after 2 failed days the search goes 144 to 288 blocks
out). D4 (rotation) is unchanged.

## Not yet verified

The Minecraft-side code compiles in CI; it has not been played. The first in-game run should follow the test plan's Phase 1 checks on a copy of the world.

## Added after Phase 1: player relations, quests and town life (2026-12-06)

At Scott's request: seven standings (Unfriendly added between Hostile and Cold), a reputation of every AI town with
every player, conversations whose right answer depends on the town's culture, material quests and tribute, town
strength from average building level and population, and town life (citizens move in, are fed, are trained to the
town's strength). Formulas and worked examples: [10-player-relations.md](10-player-relations.md). Tests:
`StrengthTest`, `ReputationTest`, `QuestTest`, `EncounterTest` (54 JUnit tests in total).

