# 04 Joint projects (Phase 5)

> Built in Phase 5: see [14-phase-5.md](14-phase-5.md) for the rules as built (proposal by envoy with a cost split,
> funding by value, upkeep, benefits, worked examples). Stages as built: NEGOTIATING, FUNDING, BUILDING, COMPLETE,
> DECAYING, ABANDONED. No structure is placed yet (14, D1). This page is the Phase 0 design.

8 datapack projects: trade road, bridge or harbor, market fair, watchtower line, shared granary, academy (needs a research exchange), temple or monument, joint fortress (needs an alliance). Each has a resource cost, build days, weekly upkeep, a site rule (midpoint, either, both) and benefits (caravan speed/risk, prices, defense, morale, research speed, opinion).

## Life cycle

`PROPOSED → FUNDING → BUILDING → ACTIVE → (PAUSED | CANCELLED)` (`project/JointProject.Stage`). A project is proposed like a treaty (B3, with the project's benefits as terms). During FUNDING both sides pay into it until the funding deadline.

## Funding (`project/Funding`)

- `owed(party, r) = cost_r × share(party) × (alliance ? 0.8 : 1)`; `share(a) = shareA`, `share(b) = 1 − shareA`
- `funded(party) = mean over resources of min(1, paid_r / owed_r)`
- fully funded when both are ≥ 0.999; then BUILDING for `buildDays`
- a party below 1 at the deadline reneged: a broken agreement with trust −15 and opinion −20

**Worked example** (`project/FundingTest`): trade road costs stone 120, wood 40; party A's share is 60%, so A owes stone 72, wood 24. A paid stone 72 and wood 12: funded = (1 + 0.5)/2 = 0.75. Between allies A owes stone 57.6 and wood 19.2: funded = (1 + 0.625)/2 = 0.8125. At the deadline A reneged; after A pays wood 24, B (nothing paid) reneged.

## Placement

The real structure is pasted with Structurize at the site (midpoint of the two settlements, or inside one) only when that spot is loaded and free; until then the project's effects apply abstractly. Upkeep is paid weekly; an unpaid week pauses the effects.
