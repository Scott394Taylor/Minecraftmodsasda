# Risk register

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| R1 | MineColonies changes `AbstractWindowCitizen` / `MainWindowCitizen#getCitizen()` (core classes) | Medium on MineColonies updates | Tab missing | Tab injection is try/catch: it disables itself and logs once; MineColonies' window still works. Re-check on every MineColonies bump. |
| R2 | Two mods' bookmarks overlap (Colony Minds y 222, ours y 8) or a GUI scale clips y 8 | Low | Cosmetic | Positions chosen from `nav.xml`; confirm with a screenshot. |
| R3 | Citizen ids change after a resurrection (`resurrectCivilianData(resetId=true)`) | Low | That citizen's records restart | Accepted; documented. |
| R4 | Scheduler cost in big colonies | Low | TPS | ⌈n/60⌉ citizens per second; `/colonyrelations debug perf` measures it. |
| R5 | Datapack typo (bad tag/item id) | Medium | That entry never matches | Loader skips bad files with a log line; `tools/validate_data.py` in CI. |
| R6 | Colony Minds and Colony Relations both talking in chat | Low | Spam | Colony Relations only talks when you use an action; Colony Minds' text events are separate and unchanged. |
| R7 | MineColonies' own partner field (set by births) disagrees with our marriages | Low | Odd family tree | Phase 2 writes the partner field for our married couples (`preferMarriedParents`), clears it on divorce and widowhood, and seeds MineColonies' existing partner pairs as courting couples once. |
| R8 | `work_speed` fallback (vanilla effects) barely changes output | **Likely** (Phase 2 finding) | Weak effect | MineColonies never reads Haste/Mining Fatigue (block-break delays use tool and skill), so only walking speed changes, at a fixed ±20%/−15%. Measure in play; Phase 5 decides whether to keep it, and the event texts don't promise exact numbers. |
| R9 | Addon unsupported by the MineColonies team (any addon touching core classes) | Certain | Their support | No Mixins; only two client-side core-class uses. |
| R10 | `LivingBuildingModule` (core class, Phase 2 housing) changes | Medium on MineColonies updates | Couples stop moving in together | All calls in `core/life/Housing`; failures are caught by the life-paths guard (5 failures in a row switch life paths off until restart, with a log line). `autoHousing = false` turns it off. Re-check on every MineColonies bump. |
| R11 | Our happiness modifiers swing happiness hard when most of MineColonies' own factors are neutral (factors of exactly 1.0 are left out of the average) | Medium | A wedding sets happiness to 10, grief to 0, for a few days | Effects are timed and taper; sizes are in the event JSON. Watch in play; Phase 5 balance pass. |
| R12 | The Wedding Ring request is never filled (no Blacksmith, request system quirks) | Medium | Couples wait 2 days, then propose without a ring at −0.15 | Fallback built in; `ringRequests = false` to stop the requests. |
| R13 | `depart` removes a citizen without the death path's full cleanup | Low (only from Grief, 25% after 10 days) | Leftover MineColonies state for that citizen | Same two calls MineColonies' death path makes (job `onRemoval`, `removeCivilian`); UNVERIFIED in game. |
| R14 | Colony clock and world clock disagree after `/time set` | Certain after a jump | Our day numbers differ from the world's | By design (cooldowns and deadlines would otherwise break); logged on each jump. |
| R15 | Going back to 0.1.x after 0.2.0 saved | Low | Phase 2 data (events, timers, marks) lost on 0.1.x's next save | Keep the backup made before installing; don't downgrade without restoring it. |
