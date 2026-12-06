# Government (Factions module 01): roadmap

Phases are the spec's (deliverable 12). Each ends with a PR, green CI and a short report. "Exit" lists what must be
true before the next phase starts.

| Phase | Scope | Exit criteria | State |
|---|---|---|---|
| 0 | Historical research; Historical Basis appendix; code ground truth | Appendix has all 13 governments with sources; every institution in the data cites a source in its section (enforced by a test and the CI validator); ground truth answers the ten questions with file paths; every remaining `UNVERIFIED` item is listed and unused | Done, with 14 `UNVERIFIED` items left ([risks-and-questions.md](risks-and-questions.md) R-G1), none used by a mechanic |
| 1 | 13 government types, traits, Town Hall council jobs, Government tab, culture and climate selection | Data validates; selection, trait and stat formulas unit-tested with the worked examples; Kingdom is always a Monarchy and Nordic Spruce always a Jarldom; old saves migrate; council jobs register and a citizen can hold a seat in a GameTest; Town Hall gets no request resolvers | Built; CI green on PR 21 (run 47632859269: build, unit tests, 8 of 8 GameTests). Not yet played in the pack; the tab's layout is unchecked |
| 2 | Policies and decrees (20+, including each type's unique mechanic), Stability and Legitimacy change, succession per type, player delegation | Formulas for stat change documented with worked examples; succession produces a valid leader for all 13 types (GameTest); R-G2 sources found; policy slots by Town Hall level | Built (0.13.0-government2): design sections 11 to 15; 30 unit tests and the 13-type succession GameTest; CI run in the PR. Delegation covers policies (the only government action so far); its levels extend to diplomacy, trade and war in Phases 3 to 5 |
| 3 | Ministries drive the simulation; leader portraits; diplomatic conversation window; 30 leader lines per type | Utility scoring documented; seat effectiveness E changes outcomes; AI tick cost stays within Colony Nations' budget (soak test); portraits per ground truth question 5 | Part 1 built (0.14.0-government3, design section 16): E changes outcomes, the AI council scores and logs its course, 16 unit tests, soak tick cost reported (mean day about 2 ms). Part 2 (portraits, conversation window, 30 leader lines per type) not started |
| 4 | Casus belli, declarations, AI-versus-AI war resolution, peace | War declaration respects truces and honour rules (GameTest); battle, war score and peace formulas with worked examples; War 'N Taxes and Fyrd 'N Fealty detection (R-G6) | Not started |
| 5 | AI-versus-player war through raids, interdiction and objective sieges; War Room | No player block damage with default config (GameTest); war against the player can be switched off; raids use MineColonies' raid manager only | Not started |
| 6 | Reforms, revolutions, 15+ government events, balance pass | 200-day soak with 10 factions reporting wars, treaties, government changes and tick cost | Not started |
| 7 | Historical elements of section 1.5 (captive labour, ransom, jizya, devshirme, verified institutions) | Content validator rules of deliverable 9 all enforced; captive status never on children and blocks romance; `enableCaptiveLabor` works; R-G3 resolved | Not started |

After Government, the remaining Factions specs follow in order: 02 Factions and Faction Panel, 03 Territory borders
on Xaero's map, 04 Balance of Power, 05 Outposts, 06 Emerald Economy, 07 Religion, 08 Capital Settlements.
