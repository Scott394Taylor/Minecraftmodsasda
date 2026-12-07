# Faith link report (0.6.0-faith, 2026-12-07)

Built together with Colony Nations' Religion Phase 5a part 4 (`mods-src/colonynations/docs/religion/design.md`
section 23), which asks for faith as "one factor in compatibility" and for "clergy officiate weddings and funerals"
(Factions spec 07). This is not Colony Relations' own Phase 5 ("Content and balance"), which still waits on play.

## What changed

| Where | Change |
|---|---|
| `integration/Faiths` (new) | Reads three IMC methods from Colony Nations: `citizen_faith` (`Function<UUID, String>`), `faith_affinity` (`BiFunction<String, String, Double>`, -1..+1) and `rite_officiant` (`Function<Map<String, Object>, Map<String, Object>>`: request `colony`, `rite`, `tradition`; answer `citizen`, `name`, `title`, `pos`). One provider per method; one that throws is switched off until restart. |
| `integration/Vetoes` | Reads only `romance_veto` (`getIMCStream(Predicate)`). FML's IMC stream removes every message it passes (FancyModLoader `InterModComms.QueueFilteringSpliterator#tryAdvance`, read on its `main` branch), so the old unfiltered stream would have swallowed the faith messages. |
| `core/Compatibility.withFaith` | Baseline + `faithAffinity` x factor, clamped to -50..+50. Used by `RelationsService.affinityBaseline`. |
| `core/life/LifePaths` | A wedding ceremony of two citizens of one faith asks for an officiant; the chat line names them and the blossoms fall at their temple. A death stores the dead citizen's faith in the grief event's data. |
| `events/Effects` | Effect type `rite` (`{"type": "rite", "rite": "funeral"}`) on the grief event's "Hold a funeral": names the officiant and shows particles at the temple. `Effects.Context` carries the event's data (the 5-argument constructor is kept). |
| Config | New section `faith`: `faithAffinity` (5, 0..15; 0 off), `clergyRites` (true). |
| Data | `grief.json` funeral choice gains the `rite` effect; its hint and two chat lines are new (`tools/textgen/events.py`). |

Without Colony Nations, or with its `religion.relationsLink` off, nothing changes: no faith factor, ceremonies as in
0.5.0.

## Tests

`CompatibilityTest` (3): shared and different faith, close traditions, unknown faith and weight 0, clamping. The pure
suite (53 tests, run locally with `src/main/resources` on the classpath) passes; CI runs the rest and the GameTests.
No GameTest holds a wedding with an officiant (Colony Nations' R-R53); the check in game is a colony whose faction has a
state religion, a level 1 temple with a clergy worker, and two engaged adherents at the wedding hour.

## Rollback

Revert the PR, or set `faithAffinity = 0` and `clergyRites = false` (Colony Relations) or `religion.relationsLink =
false` (Colony Nations). Saves are unchanged except that a pending grief event may carry a `faith` entry in its data,
which 0.5.0 ignores.
