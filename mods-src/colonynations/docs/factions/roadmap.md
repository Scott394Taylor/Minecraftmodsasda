# Factions (spec 02): roadmap

Phases are the spec's (deliverable 10). Each ends with a PR, green CI and a short report. "Exit" lists what must be
true before the next phase starts. GameTests named in the spec's deliverable 7 are placed in the phase that builds
the feature they test.

| Phase | Scope | Exit criteria | State |
|---|---|---|---|
| 0 | Code ground truth (spec questions 1 to 7) | Each question answered with file paths or labelled `UNVERIFIED` with a fallback | Done: [ground-truth.md](ground-truth.md) |
| 1 | Faction model, membership, player-faction grouping; capital transfer on loss (spec 08 section 1.3 order); colony ranks across the faction; faction events and API queries | A player's colonies form one faction (GameTest); capital at founding is the first settlement and moves by the spec order when lost (unit test + GameTest); invite, accept and leave with the 3-day cooldown work on a real server; written colony ranks are added and taken back, hand-set ranks are never touched (GameTest); older saves get defaults and are grouped; formulas in [design.md](design.md) with worked examples | Done: 0.8.0-factions1, PR #27 (merge 97202c1), CI run 47638108713 green |
| 2 | Faction panel on a keybind: met factions only, faction cards, detail tabs (overview, settlements, statistics, relations), own-faction tab; shared keybind registry; Colony Relations' Journal moves off J | Discovery filtering: an unmet faction never reaches the client (GameTest on the payload); panel key registered and logged if another mapping shares it; portraits render or fall back to the banner (R-F4); all text through translation keys | Done: 0.9.0-factions2, PR #28 (merge 6b9597c), CI run 47640130412 green (10/10 GameTests). Portrait rendering is checked in game only (R-F4) |
| 3 | Network effects: shared treasury hook (spec 06), freight, migration, reinforcement, specialisation roles, knowledge, roads; connectivity score | Connectivity formula with a worked example; connectivity recomputes when a road is cut (GameTest); cut-off settlements lose bonuses and Stability; migration and knowledge use the fallbacks unless R-F5 is resolved | Built in 0.10.0-factions3 ([design.md](design.md) section 12); CI result in the PR. Shared treasury waits for spec 06; reinforcement is a hook until war rules (Government Phases 4-5) |
| 4 | Identity to goals to AI actions: 11 goals, goal selection formula, re-evaluation every 30 days with hysteresis, goal interaction matrix | Goal selection deterministic for a seed (GameTest); worked examples for three governments; every goal weight per government cites the Historical Basis appendix or is `UNVERIFIED`; AI decisions log their goal reason; `GoalChangedEvent` | Not started |
| 5 | Content, balance, soak | 100-day soak with 10 AI factions reporting settlements founded per goal, treaties, wars and tick cost; expansionist factions found more than secluded ones; complementary goals sign more treaties than conflicting ones | Not started |

After spec 02 the order is Government v2 Phases 2 to 7, then specs 03 to 08 ([../government/roadmap.md](../government/roadmap.md)).
