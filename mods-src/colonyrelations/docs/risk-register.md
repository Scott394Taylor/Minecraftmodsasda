# Risk register

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| R1 | MineColonies changes `AbstractWindowCitizen` / `MainWindowCitizen#getCitizen()` (core classes) | Medium on MineColonies updates | Tab missing | Tab injection is try/catch: it disables itself and logs once; MineColonies' window still works. Re-check on every MineColonies bump. |
| R2 | Two mods' bookmarks overlap (Colony Minds y 222, ours y 8) or a GUI scale clips y 8 | Low | Cosmetic | Positions chosen from `nav.xml`; confirm with a screenshot. |
| R3 | Citizen ids change after a resurrection (`resurrectCivilianData(resetId=true)`) | Low | That citizen's records restart | Accepted; documented. |
| R4 | Scheduler cost in big colonies | Low | TPS | ⌈n/60⌉ citizens per second; `/colonyrelations debug perf` measures it. |
| R5 | Datapack typo (bad tag/item id) | Medium | That entry never matches | Loader skips bad files with a log line; `tools/validate_data.py` in CI. |
| R6 | Colony Minds and Colony Relations both talking in chat | Low | Spam | Colony Relations only talks when you use an action; Colony Minds' text events are separate and unchanged. |
| R7 | MineColonies' own partner field (set by births) disagrees with our marriages | Phase 2 | Odd family tree | Phase 2 writes the partner field only for our married couples (`preferMarriedParents`); MineColonies' own pairs are read as Family/co-parents. |
| R8 | `work_speed` fallback (vanilla effects) barely changes output | Phase 2 | Weak effect | Measure in Phase 2; otherwise drop the effect and say so. |
| R9 | Addon unsupported by the MineColonies team (any addon touching core classes) | Certain | Their support | No Mixins; only two client-side core-class uses. |
