# Expansion border (Scott, 2026-12-08)

Scott's request, in his words:

> "A factions first settlement should limit a factions ability to settle a settlement around the world. This will be
> called the expansion border and is calculated by multiplying the settlement borders system by 5 and that is the
> limit within which the second settlement can be settled. A outpost can be placed in the border twice the size of the
> expansion border."
>
> "Every time a new settlement or outpost is settled, the expansion border increases with each settlements new borders"

Asked whether outposts should keep spec 05's 30-chunk limit, Scott answered (05:40Z, edited): "Outposts stay within 30
chunks (480 blocks) of a settlement and inside the outpost border, so they reach less far than new settlements. Reduce
the settlement range to within 15 chunks in response so outpost stay further than settlment".

Built in 0.104.0-border (PR #126, merge 8ce359c). Installed 2026-12-08 in the "MineColonies Addons Test" instance; not played yet. This is a game rule, not a historical claim (spec 00 Rule 1 does not apply; no source is cited).

## 1. The rule as built

For each standing holding H of a faction (a settlement or an outpost, not a ruin) in one dimension:

- r(H) = H's territory border radius in chunks: the largest cost distance its influence reaches,
  Dmax = lambda x ln(S / I_min), capped at `territory.maxRadius` (40 chunks), with S and lambda exactly as the
  Territory module computes them (design section 2: tier base x capital 1.5 x population x drive x Stability; an
  outpost's S = 0.8 x drive while the Outposts module is on). Code: `territory/TerritoryInputs.borderRadius`.
- The expansion border around H is a circle of radius min(5 x r(H), 15) chunks x 16 blocks
  (`factions.expansionBorderMultiplier` 5, `factions.expansionBorderMaxChunks` 15). Every holding's x5 radius is above
  15 chunks unless it is very weak (r below 3 chunks), so in play the circle is 15 chunks, 240 blocks.
- The outpost border around H is twice that (`factions.outpostBorderMultiplier` 2): 30 chunks, 480 blocks.
- Outposts also keep spec 05's limit, 30 chunks of cost distance from a parent settlement (`outposts.maxDistanceChunks`).
  So outposts reach twice as far as new settlements.

A new settlement must stand inside at least one holding's expansion border; a new outpost inside at least one outpost
border. The union of the circles is the faction's border, so each new settlement or outpost, and each holding that
grows (population, tier, capital), widens it. A faction with no standing holding in a dimension is not limited there:
its first settlement founds the border. Code: `territory/ExpansionBorder` (pure).

### Worked example

With the default cap (15 chunks): a faction with one capital at (0, 0) may settle within 240 blocks of it and found an
outpost within 480 blocks (and 30 chunks of cost distance). A second settlement 200 blocks east lets the next one go
to 440 blocks east. (`ExpansionBorderTest#theDefaultCapsSettlementsAtFifteenChunksAndOutpostsAtThirty`.)

Without the cap (`expansionBorderMaxChunks` 0), the x5 rule alone: an AI faction with no government (neutral drive: strength 1, reach 1), no government record (Stability 50), and one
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
| AI and players | `outpost/Outposts.check` (AI site search, admin command, player charter) | New failure `BORDER` ("Outside the faction's outpost border ..."), next to `TOO_FAR` (`outposts.maxDistanceChunks` 30, kept by Scott). With `outpostBorderReplacesMaxDistance` on, the outpost border replaces the 30 chunks and `TOO_FAR` means only that no parent settlement lies within the widest outpost border. |
| Players | `core/ExpansionBorderGuard`: placing a Town Hall that would start a new colony | Refused with a message naming the nearest holding, its limit and the distance. By hand: the right click is cancelled after MineColonies' own check. With the build tool: MineColonies places the hut and then posts `BlockEvent.EntityPlaceEvent` without reading its result (`SurvivalHandler.handle`, MineColonies tag v1.21.1-1.1.1420), so the guard takes the Town Hall up at the end of that tick and gives the item back (nothing back in creative). |

The player guard applies only to a real player (not a FakePlayer) whose faction already holds a settlement or outpost
in that dimension, at a spot no colony claims yet, and never while Colony Nations founds a town itself
(`Materializer.isCreating`, `OutpostService.isCreating`). Existing settlements outside the border are kept: the rule
only limits new settling. Captures and cessions in war are not limited.

**Under spec 10's regions (Scott, 2026-12-08 08:40Z, "Regions replace it"; overhaul D-V17, design 1.6).** While
`overhaul.regions` is on and a spot lies in a generated region, the three call sites above ask the region rules
(`overhaul/region/RegionRules`) instead of this border: one settlement per region, and a faction's next settlement in a
neutral region next to one it holds or holding its outpost. Outposts there skip the `BORDER` check and the
`outpostBorderReplacesMaxDistance` cap, so `outposts.maxDistanceChunks` (30) limits them. Where the cell is not
generated yet or no region covers the spot, this border applies as described here.

## 3. Config (section `factions`)

| Key | Default | Meaning |
|---|---|---|
| `expansionBorder` | true | The rule on or off (also off while `factions.enabled` is off) |
| `expansionBorderMultiplier` | 5.0 | Times a holding's border radius for a new settlement |
| `outpostBorderMultiplier` | 2.0 | Times the expansion border for a new outpost |
| `expansionBorderMaxChunks` | 15.0 | The largest expansion border around one holding, in chunks (Scott); 0 = no cap |
| `outpostBorderReplacesMaxDistance` | false | On: the outpost border replaces `outposts.maxDistanceChunks`. Off (Scott's choice): both apply |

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
- **D-T18 Outposts keep the 30-chunk limit; settlements are capped at 15 chunks (decided by Scott, 2026-12-08 05:40Z).**
  We had built the outpost border replacing the 30-chunk limit; Scott chose to keep it and to cap the settlement range
  at 15 chunks so outposts still reach further. Our reading: the cap is per holding, on the x5 circle, so the border
  still grows with each new holding, by 15 chunks around it.
- **D-T19 The faction soak (`FactionSoakTest`) runs with the border off** (soak choice): its baselines were measured with
  `joinDistance`. So does `FoundingTest#foundingMakesNationsWithTwoCompatiblePersonalities` (it needs joins);
  `CapitalsTest#foundingKeepsTheCapitalTheLargestSettlement` now places its joining site 200 blocks away (was 600), and
  the GameTest `CapitalGameTests#theCapitalIsTheLargestSettlementAtFounding` its joiners at most 175 blocks away (were
  600 to 3,000). The events GameTest soak founds its 57 towns with the border off (R-T29). The outpost soaks run with
  the border on.

## 5. Risks

- **R-T26** The build-tool path is undone after the fact (the Town Hall stands for the rest of that tick, and its old
  block is not restored). In-game check: place a Town Hall with the build tool outside the border.
- **R-T27** World-generated AI towns are planned about one per `regionSize` (1,500 blocks) square, so with a 240-block
  border they almost never join an existing faction: nearly every AI town founds its own faction, and AI factions grow
  only through outposts they later charter, and war. Before, a town joined within 3,000 x reach blocks with chance
  `joinChance` (0.35). Unmeasured in a soak; levers `expansionBorderMaxChunks` and `expansionBorderMultiplier`.
- **R-T29** More factions cost more per day. In the events GameTest soak (57 AI towns, 100 days) the border made 61
  factions instead of 45; the mean day went from 15.47 to 18.55 ms and the worst from 54.80 to 102.39 ms on CI (two
  runs on different runners: main 47998068913, PR 126 47999002092). That soak now founds its towns with the border off
  so it keeps measuring the world it was built for (D-T19).
- **R-T28** That `PlayerInteractEvent.RightClickBlock` and `EntityPlaceEvent` are the only Town Hall placement paths is
  read from MineColonies' `EventHandler` and `SurvivalHandler` at tag v1.21.1-1.1.1420; another mod's placer could
  bypass the guard. Founding itself (`CreateColonyMessage`) has no event to refuse it.
