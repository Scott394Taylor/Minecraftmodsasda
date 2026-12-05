# 09. Open questions

Things I could not verify or that are Scott's decision. Nothing here was guessed into the code: where a choice was needed, the safest option is the default and the question stays open.

| # | Question | Why it matters | Current default |
|---|---|---|---|
| Q1 | Should we propose a small path-cost hook to MineColonies upstream (e.g. an `IPathCostModifier` registry called from `AbstractPathJob#computeCost`)? | It would replace our navigator subclass (core class) with API, the route MineColonies' `AGENTS.md` recommends. It is a public PR to their repo, so it needs your OK. | Not proposed |
| Q2 | Should Colony Minds ever write MineColonies' partner field (`relationships.writePartnerToMineColonies`)? | Writing it changes who MineColonies picks as parents for new children. | `false`: we only mirror it |
| Q3 | Will Pathfinding Edition ever be added to the pack? | With it present we defer to it (AUTO → DEFER). LAYER mode with it is untested. | DEFER when detected |
| Q4 | Autonomous upgrades: is a count/level budget enough, or do you want an item-value budget? | MineColonies doesn't expose a reliable "cost of this upgrade" before the builder resolves its requests, so an item budget can't be enforced up front. | 1 upgrade per 7 days, max level 3, REQUEST mode by default |
| Q5 | Is reading block light from MineColonies' path thread safe? | Needed for the "unlit at night" cost. Vanilla light reads off-thread are not documented as safe. | `darkPenalty = false` |
| Q6 | Does the Mind bookmark sit well under the citizen tabs (y = 222) in your GUI scale? | Position was derived from `nav.xml`, not checked in game. | As is; fix after your screenshot |
| Q7 | MindOfTheColony for 1.21.1: its source is not public, so its Mixin targets are UNVERIFIED. Is it something you might add? | Only matters if you install it. | No special handling |
| Q8 | Final mod name and id. "Colony Minds" / `colonyminds` is a working title. | Changing the id later renames the save file and lang keys. | `colonyminds` |
| Q9 | Text display defaults: bubbles + Mind-tab log, chat only for raids. OK? | Chat lines can feel spammy in a big colony. | As described |
| Q10 | Are you OK running an addon that MineColonies' team says they don't support (no Mixins, but core-class calls)? | It may affect support you get from them (Risk R0). | Built as design only until you say go |
