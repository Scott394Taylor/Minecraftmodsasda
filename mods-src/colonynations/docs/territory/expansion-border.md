# Expansion border (Scott, 2026-12-08)

Scott's request, in his words:

> "A factions first settlement should limit a factions ability to settle a settlement around the world. This will be
> called the expansion border and is calculated by multiplying the settlement borders system by 5 and that is the
> limit within which the second settlement can be settled. A outpost can be placed in the border twice the size of the
> expansion border."
>
> "Every time a new settlement or outpost is settled, the expansion border increases with each settlements new borders"

This is a game rule, not a historical claim (spec 00 Rule 1 does not apply; no source is cited).

## 1. The rule as built

For each standing holding H of a faction (a settlement or an outpost, not a ruin) in one dimension:

- r(H) = H's territory border radius in chunks: the largest cost distance its influence reaches,
  Dmax = lambda x ln(S / I_min), capped at `territory.maxRadius` (40 chunks), with S and lambda exactly as the
  Territory module computes them (design section 2: tier base x capital 1.5 x population x drive x Stability; an
  outpost's S = 0.8 x drive while the Outposts module is on). Code: `territory/TerritoryInputs.borderRadius`.
- The expansion border around H is a circle of radius 5 x r(H) x 16 blocks (`factions.expansionBorderMultiplier`).
- The outpost border around H is twice that, 10 x r(H) x 16 blocks (`factions.outpostBorderMultiplier` 2).

A new settlement must stand inside at least one holding's expansion border; a new outpost inside at least one outpost
border. The union of the circles is the faction's border, so each new settlement or outpost, and each holding that
grows (population, tier, capital), widens it. A faction with no standing holding in a dimension is not limited there:
its first settlement founds the border. Code: `territory/ExpansionBorder` (pure).

### Worked example

An AI faction with no government (neutral drive: strength 1, reach 1), no government record (Stability 50), and one
hamlet capital of 10 people:

- S = 1 x 1.5 x (1 + 0.5 x 10/100) x 1 x (0.75 + 0.5 x 50/100) = 1.575
- r = 8 x ln(1.575 / 0.25) = 14.7244 chunks
- Expansion border: 14.7244 x 5 x 16 = 1,177.95 blocks; outpost border 2,355.90 blocks.

A second hamlet of 10 people 1,100 blocks east (S = 1.05, r = 8 ln 4.2 = 11.48 chunks) adds a circle of 918.45 blocks
around itself, so a site 2,000 blocks east of the capital is now allowed. An outpost there (S = 0.8, r = 8 ln 3.2 =
9.305 chunks) adds 744.42 blocks more. With 100 people the capital's S is 2.25 and its circle 1,406.22 blocks.
(`ExpansionBorderTest`.)

## 2. Where it applies

| Who | Where | What happens outside the border |
|---|---|---|
| AI factions | `nation/Founding.joinable` (a world-generated town joining a faction of its culture) | The town does not join that faction; if no faction's border takes it, it founds a new faction. While the border is on it replaces `joinDistance` (2 x `regionSize` x reach); `maxSettlements` x reach still applies. Among factions whose border takes it, the one where it lies deepest (distance / limit) wins. |
| AI and players | `outpost/Outposts.check` (AI site search, admin command, player charter) | New failure `BORDER` ("Outside the faction's outpost border ..."). By default (`factions.outpostBorderReplacesMaxDistance` true) the outpost border replaces `outposts.maxDistanceChunks` (30) as the distance limit; `TOO_FAR` then means only that no parent settlement lies within the widest outpost border. |
| Players | `core/ExpansionBorderGuard`: placing a Town Hall that would start a new colony | Refused with a message naming the nearest holding, its limit and the distance. By hand: the right click is cancelled after MineColonies' own check. With the build tool: MineColonies places the hut and then posts `BlockEvent.EntityPlaceEvent` without reading its result (`SurvivalHandler.handle`, MineColonies tag v1.21.1-1.1.1420), so the guard takes the Town Hall up at the end of that tick and gives the item back (nothing back in creative). |

The player guard applies only to a real player (not a FakePlayer) whose faction already holds a settlement or outpost
in that dimension, at a spot no colony claims yet, and never while Colony Nations founds a town itself
(`Materializer.isCreating`, `OutpostService.isCreating`). Existing settlements outside the border are kept: the rule
only limits new settling. Captures and cessions in war are not limited.

## 3. Config (section `factions`)

| Key | Default | Meaning |
|---|---|---|
| `expansionBorder` | true | The rule on or off (also off while `factions.enabled` is off) |
| `expansionBorderMultiplier` | 5.0 | Times a holding's border radius for a new settlement |
| `outpostBorderMultiplier` | 2.0 | Times the expansion border for a new outpost |
| `outpostBorderReplacesMaxDistance` | true | The outpost border replaces `outposts.maxDistanceChunks` (a decision card for Scott) |

The territory numbers (`territory.lambda`, `minInfluence`, `maxRadius`, tier bases, drive modifiers) come from the
`territory` section, and the radius is computed even when the Territory module is off.

## 4. Readings (ours, flagged for Scott)

- **D-T15 "Settlement borders system" = the Territory module's border radius.** MineColonies' own claim (9 x 9 chunks by
  default) is the same for every colony, so x5 of it would not grow as Scott's second message asks; the territory
  radius grows with population, tier and capital status.
- **D-T16 The border is a union of circles around every standing holding, in each dimension.** Distance is straight
  (blocks), not cost distance over terrain; the first holding in a dimension is free.
- **D-T17 Players and AI alike; a player's Town Hall outside the border is refused.** MineColonies lets a player own one
  colony per world (`CreateColonyMessage`, `getIColonyByOwner`), so for a single player the guard matters mainly for
  other members of the faction; outposts are limited through `Outposts.check`.
- **D-T18 The outpost border replaces the 30-chunk outpost limit** (default; decision card to Scott). Without it the
  30-chunk cap (480 blocks) is shorter than the expansion border, so outposts would reach less far than settlements.
- **D-T19 The faction soak (`FactionSoakTest`) runs with the border off** (soak choice): its baselines were measured with
  `joinDistance`. The outpost soaks run with it on.

## 5. Risks

- **R-T26** The build-tool path is undone after the fact (the Town Hall stands for the rest of that tick, and its old
  block is not restored). In-game check: place a Town Hall with the build tool outside the border.
- **R-T27** AI joins are rarer than before (about 1,178 blocks for a small capital against 3,000 x reach), so worlds have
  more, smaller AI factions. Unmeasured in a soak; the lever is `expansionBorderMultiplier`.
- **R-T28** That `PlayerInteractEvent.RightClickBlock` and `EntityPlaceEvent` are the only Town Hall placement paths is
  read from MineColonies' `EventHandler` and `SurvivalHandler` at tag v1.21.1-1.1.1420; another mod's placer could
  bypass the guard. Founding itself (`CreateColonyMessage`) has no event to refuse it.
