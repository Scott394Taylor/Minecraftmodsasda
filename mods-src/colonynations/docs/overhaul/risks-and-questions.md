# Settlement and Diplomacy Overhaul (spec 10): decisions, risks and questions

2026-12-08, Phase 0. D-V = a reading or decision taken (by Scott where it says so), R-V = a risk, Q-V = a question for
Scott. Sections refer to [design.md](design.md); ground truth items to [ground-truth.md](ground-truth.md).

## Decisions and readings

| Id | Decision | By | Design |
|---|---|---|---|
| D-V1 | Territory 03's influence code stays as the path used while `overhaul.regions` is off; nothing of 03 is deleted. | this thread | 0 |
| D-V2 | Region generation reads its own estimate-only parcel cache (never 03's cache, which real samples overwrite), uses fixed windows so exploration order does not matter, and saves every region; regions are never regenerated, even after a data or config change. | this thread | 1.1, 14.1 |
| D-V3 | One settlement per region. Two settlements that already share a region in an old world are both kept (the older owns the region). | this thread | 1.2, 15 |
| D-V4 | A colony claim outside its settlement's region is forced into the border as an *overflow chunk*; it is the only way a border leaves its region. Migration uses the same idea for 03 chunks outside a faction's regions. | this thread | 2.1, 15 |
| D-V5 | Chunks can be bought only in the settlement's own region, touching its border, within 6 chunks (Chebyshev) of the Town Hall; price ceil(2 (1 + d/4)^2 (1 + N/400)); AI buys at score > 0.5 and price < 10% of its treasury. | this thread | 2.3 |
| D-V6 | Spec 10's tier is a new field `siteTier` (faction capital, province capital, minor, outpost), next to today's size tiers (Hamlet to City), which stay. | this thread | 3.1 |
| D-V7 | `playerSettlementCaps` default true (spec default); Scott's first colony is his faction capital and has no cap; towns already over a cap keep every hut. | spec default, this thread's reading | 3.1 |
| D-V8 | A faction capital's Allegiance skips the same-faction and capital terms and never falls below 30. | this thread | 4.1 |
| D-V9 | Provincial Decrees are issued from the Ledger's province page, with no visit to the province capital. | this thread | 7 |
| D-V10 | The spec's three decree examples are kept in corrected form (storehouses as famine relief, corvée "probably after the harvest", ship levy probable from c. 950 and defensive). | Rule 1 | 7; Historical Basis 22.6 |
| D-V11 | Visibility levels 0 to 4 map onto 04's `Intel` bands (0.40, 0.20, 0.15, 0.05), so perception and visibility agree. | this thread | 8.1 |
| D-V12 | Envoy tokens: floor(Influence / 25) every 10 days; Influence itself is not spent, because 01 and 07 use it. | this thread (spec says "from Influence") | 9.2 |
| D-V13 | For the player, siege equipment is abstract: the capture clock is the assault and needs the equipment only against walled towns. | this thread | 11.1 |
| D-V14 | A ruin keeps its MineColonies claims (they protect its blocks), but spec 10 no longer counts it as the region's settlement, so the region is neutral. | this thread | 12 |
| D-V15 | Spec 10's timers count game time (`overhaulDay` = game time / 24,000; deadlines as game ticks), the spec's default, through one accessor that follows Scott's answer to Q-L1 / Q-V5. | spec default | 13.1 |
| D-V16 | Migration: every existing settlement becomes its cell's fixed region site; settlements closer than 16 chunks share a region. | this thread | 15 |
| D-V17 | **Scott, 2026-12-08 08:40Z ("Regions replace it").** While `overhaul.regions` is on, a faction may found a town in any neutral region that borders one it holds or holds its outpost; the expansion border's 15-chunk settlement limit (PR #126) does not apply. Outposts keep 05's 30-chunk `maxDistanceChunks`; the border's doubled outpost check is skipped too (this thread's reading, told to Scott). With `regions` off, PR #126 is unchanged. | Scott | 1.2, 17 |
| D-V18 | **Scott, 2026-12-08 08:40Z ("A is correct").** A faction's first settlement is its capital wherever it is founded (PRs #123 to #125 unchanged), and its region becomes its province's capital site. One faction capital per faction; province capitals are a lower rank. | Scott | 1.1, 3.1, 17 |
| D-V19 | Edge rules of generation that design 1.1 leaves open (as built, 1.4): an island is a 4-connected land group a site reached only across water, found in that site's window, region `r<cx>.<cz>.i<k>` with its own province; a lone site's province joins the edge neighbour (E, S, W, N) with 2 or 3 sites and the fewest, ties by x then z, while the target stays at 4 or fewer; a parcel's region is chosen among the sites of the cells within `cellReach` (3 x 3 cells with the defaults, not 5 x 5: the outer cells can never reach). | this thread (Phase 1) | 1.1, 1.4 |
| D-V20 | Spec 10's settings live in their own file `colonynations-overhaul-server.toml` (section `overhaul`), as the Ledger's do (D-L15), so the module never edits the shared `colonynations-server.toml` that every faction thread adds to. | this thread (Phase 1) | 0, 1.4 |
| D-V21 | Order of generation: cells a command or test asked for, then each player's own cell and the ring around it, then cells with settlements, then the rest of the `planRadiusCells` rings; at most 4 cells queued per dimension, so the order follows the player. | this thread (Phase 1) | 1.4 |

## Risks

| Id | Risk | Mitigation |
|---|---|---|
| R-V1 | Region density against today's AI town spacing: one region site per 48-chunk cell is denser than SitePlanner's one AI town per 1,500-block planning square, so most regions stay neutral for a long time. | Intended: regions are slots, not towns. AI town planning keeps SitePlanner's density, and a planned town takes its region's site (design 17). Phase 1 GameTest and the Phase 8 soak report how many regions are settled. |
| R-V2 | A pack update that changes world generation gives new regions a different shape from old ones next to them. | Regions are saved and never regenerated (D-V2); only cells generated after the change differ, and the log says so. |
| R-V3 | The real pack's generator (Terralith and others) may be slower per estimate than vanilla's 5.9 ms, so a region takes longer to appear. | Generation is lazy and nothing waits on it; `parcelChunks` 4 quarters the cost; measured on Scott's pack in an in-game check (ground truth 12.1). |
| R-V4 | More edge colours on Xaero's map (region, province and ownership lines on the same chunk edges) may be hard to read. | Colours and alphas are client config; province lines drawn on both sides; in-game check. |
| R-V5 | Xaero sets the line width itself, so "thicker" province lines are only colour, alpha and doubling (R-T12). | Accepted; a true thick line or names on Xaero would need a fourth Mixin (Q-V6). |
| R-V6 | Generator thread safety off the server thread is `UNVERIFIED` from source (R-T25). | Same pattern as 03's terrain thread: 8 errors turn the region thread off for the session. As built there is no server-thread fallback, since a cell takes seconds and cannot be split into small slices: regions simply stop appearing (nothing waits on them) and the log says so. GameTest "deterministic" runs two generators on two threads at once over the same vanilla generator and compares every cell. |
| R-V7 | Culture growth pacing: with the starting values a busy capital gains about 125 chunks in 30 days (design 2.2), which may be too fast or too slow for Scott. | Every number is config; the Phase 8 soak reports border sizes; Scott tunes after playing. |
| R-V8 | Which huts count as culture sources, and which Economy call debits a chunk purchase, are not settled until Phase 2 reads the Economy and Capitals code at that time. | Phase 2 asks the Economy and Capitals threads before using their classes. |
| R-V9 | The deal screen's value per emerald (v) comes from 06's valuation table; its scale is read in Phase 5. | Phase 5 measures it and adjusts the worked example. |
| R-V10 | The envoy steps 1, 3 and 6 and the "at least 3" suzerain rule are the spec's own numbers and also the series' (Rule 11 asks not to copy numbers). | Kept because spec 10 states them and its GameTest checks "at least 3"; flagged here for Scott; config keys. |
| R-V11 | AI deal counter-offers could be gamed (offer, refuse, re-offer) to shift willingness. | Planned for Phase 5: one counter-offer per pair a day, and a refusal adds nothing to willingness; a Phase 5 test checks it. |
| R-V12 | That a pausing screen freezes spec 10's timers is known from the code reading (ground truth item 8), but a GameTest server cannot pause. | GameTest checks game-time-only timers and save/reload; the pause is an in-game check for Scott. |
| R-V13 | `ISchematicProvider#setBuildingLevel` side effects (claims, workers, blueprint) are unknown, so Loot does not lower levels in real colonies yet. | Loot empties stores only in real colonies until an in-game test (ground truth 12.6). |
| R-V15 | A dimension's first cell costs far more than later ones: it estimates every parcel in the windows of the 3 x 3 sites around it (about 112 x 112 parcels with the defaults), later cells mostly reuse the cache (400,000 parcels, cleared when full). On vanilla's measured 5.9 ms an estimate, that is over a minute of region-thread time before the first region near a new player appears, then about 3.4 s a cell. | Nothing waits on regions; `/colonynations overhaul perf` shows the thread's time and estimates; measured on Scott's pack in the in-game check (R-V3). `parcelChunks` 4 quarters it. |
| R-V16 | The GameTests generate from the vanilla overworld noise generator through `RegionService.testSource`, because the GameTest world is superflat; the server's own sampler over a level's generator and random state is the same `RegionSampling` code, but CI never runs it on a level (automatic planning is off there and the tests bring their own sampler). | In-game check: `/colonynations overhaul region` and `perf` in Scott's MineColonies Addons Test world. |
| R-V14 | Mixed clocks until Q-L1 is settled: after a slept night Colony Nations' daily systems have advanced a day and spec 10's have not. | Spec 10 reads current values only, never per-day sums of the other clock; one accessor switches when Scott answers. |

## Questions for Scott

| Id | Question | Status |
|---|---|---|
| Q-V1 | Expansion border against regions (conflict 1). | **Answered 08:40Z: regions replace it** (D-V17). |
| Q-V2 | Where a faction capital stands (conflict 2). | **Answered 08:40Z: Scott's rule wins** (D-V18). Scott also asked whether only one capital is allowed per faction: told yes, one faction capital (08), province capitals are a lower rank. |
| Q-V3 | Does full permission for 00 to 09 cover spec 10? | **Answered 08:38Z: yes**, same as 00 to 09 (run all phases, self-merge green PRs; charter items still go to Scott). |
| Q-V4 | May Scott's own colonies be captured, become Free Cities or be razed? Defaults: no to all three (`playerColoniesCanBeCaptured`, `playerFreeCities`, `razePlayerColonies` false), because capture would take his rank away (ground truth item 5). | Default kept; Scott can change it in config. |
| Q-V5 | Does a slept night count as a day? Same as the Ledger's Q-L1 (spec 09), asked by that thread. | Open; spec 10 uses the spec default (game time) until answered (D-V15). |
| Q-V6 | Region names and resource icons on Xaero's map need a fourth Mixin. Default: no new Mixin; names and icons on the schematic map (F6) and in the Ledger. | Default kept; only if Scott asks. |
| Q-V7 | Confederation: same culture group (spec default) or same government type? | Default kept (same culture group). |

Spec 10's other open decisions use their defaults: region size 32 to 64 chunks, province size 2 to 4 regions (1 to 4
after the sea and island rules, design 1.1), minor settlement cap 15 huts, minor factions 1 per 6 regions, Grand
Council off, AI pace normal, multiplayer out of scope.
