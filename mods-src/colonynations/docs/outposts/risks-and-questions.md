# Outposts (spec 05): risks, readings and open decisions

Design: [design.md](design.md). Ground truth: [ground-truth.md](ground-truth.md). Roadmap: [roadmap.md](roadmap.md).
Spec 00 Rule 11: every open decision uses the stated default and is flagged here; where the spec states none, the default
chosen is said to be ours. Numbers are game balance unless marked as the spec's.

## Scott's decision

- **D-O1 The claim.** Scott's decision (decision card, 2026-12-07 01:19:03 UTC): question "How should an outpost's land
  claim work, given MineColonies can't fix it at 2 chunks?", chosen option "Keep MineColonies' normal claim" ("Outposts
  claim like a new colony (9 x 9 chunks by default); the 2-chunk size applies to the wall and influence only. Simple and
  reliable."). So outposts keep MineColonies' normal initial claim (`initialColonySize`, default 4 = 9 x 9 chunks), the
  spec's 2 chunks are Colony Nations' own footprint (wall, influence), and the hub is capped at Town Hall 3. Trimming
  claims to 2 chunks through the claim API (spec-faithful, fragile) is not built.
  - Spec: "Small fixed radius (default 2 chunks); does not grow with buildings" (section 1).
  - Why it is a decision: MineColonies has no per-colony claim setting; trimming must be repeated after every re-claim
    (upgrade completion, backup restore, `/mc colony reclaimchunks`, world load if the centre ring is lost), and the
    in-game effect of `removeColony` is `UNVERIFIED` (ground-truth section 3; R-O2).
  - In the design: section 4 (no config switch).

## The spec's open decisions (defaults kept, flagged)

- **D-O3 Charter into a full settlement.** Spec default: "yes, with conditions (section 4.4)", which are "a connected
  road, 10 days held, emerald cost". Kept. Readings (ours, flagged): the emerald cost is 100 (the spec gives no number);
  AI factions pay through `Treasury`, players with emerald items until spec 06 (D-O25); "a connected road" for a player
  faction is "not cut off", because player factions build no roads yet (Q-F13 in
  [../factions/risks-and-questions.md](../factions/risks-and-questions.md)); when Q-F13 gives players roads, the player
  condition becomes a finished road. Design 9.4.
- **D-O4 Population cap.** Spec default: "default 8". Kept, in config (`outposts.populationCap`). MineColonies cannot cap a
  colony's people as a number, so it is enforced indirectly (move-in off, no tavern, Colony Nations brings people, extras
  sent home); design section 6, R-O10.
- **D-O5 Do the hub, wall, gates and towers count toward the cap?** Spec default: "Default: no." Kept. Design 5.1.
- **D-O6 Maximum outposts per faction.** Spec default: "scales with settlements (one per settlement plus one)". Kept, with
  one reading: only non-outpost settlements count as "settlements" (the capital included), or each outpost would raise
  the limit for the next. Config `perSettlement` 1, `extra` 1. Design 3.3.
- **D-O7 Abandoned buildings: ruins or removed.** Spec: "its buildings become ruins or are removed (config)", no default.
  Ours: RUINS (`CN: settlement/Removal` RUINS mode: the colony, its blocks and containers stay; no item is lost, Rule 6).
  REMOVE deletes the colony with `canDestroy = false` (structures stay, hut blocks go, their contents drop). Design 9.3.

## Phase 0 decisions (no spec default; ours, flagged)

- **D-O2 Colony type.** A real MineColonies colony created with `createColony`, owned by the faction's FakePlayer (one per
  faction, `CN: core/FakeOwners`), with the faction's players as members (Sovereign and Lords Officer, Members Friend).
  No Mixin is needed (ground-truth sections 1, 2, 8.1): the plan's "ask Scott if a Mixin is the only way" does not arise.
  A sub-claim of the parent colony was rejected (one Town Hall per colony, `maxColonySize`, shared work orders, raids and
  citizens). Design 2.1.
- **D-O8 Does a Builder's Hut count toward the 3?** The wall's work orders need a builder of the outpost's own colony
  (ground-truth section 4), so an outpost that builds its wall needs a Builder's Hut. The spec exempts only the hub, wall,
  gates and towers ("Exactly three huts may exist"). Ours: it **counts** (literal reading), leaving two huts for the
  outpost's purpose. Alternative for Scott: exempt one Builder's Hut. AI outposts that materialize get their wall pasted,
  so only players pay this slot. Design 5.1, 7.6.
- **D-O9 Post box and stash.** Ours (proposed in ground truth): they do not count; they are request-system helpers, not
  functional huts. Design 5.1.
- **D-O10 How the fourth hut is refused.** `PLACE_HUTS` switched off for every rank of a full outpost (checked before
  placement on every player path), plus an undo one tick after `BuildingAddedModEvent` as the safety net. The refusal shows
  MineColonies' generic "no permission" message (its English text `UNVERIFIED`); "Outpost: n of 3 buildings" is shown in
  the Outpost window, on entering and after each change, because the build tool has no hook for Colony Nations' text.
  Showing it in the build tool would need a Mixin: not proposed. Design 5.2, 5.3.
- **D-O11 Founding distances and permissions.** Readings: the 30 chunks are a cost distance (spec: "maximum cost
  distance"), computed with `territory/CapitalPath` over sampled chunks, falling back to straight chunks when the corridor
  was never sampled or territory is off (a simplification); the 12 chunks are straight (spec: "minimum distance") and
  count foreign outposts as well as settlements; "a treaty allows it" = an alliance, or the founder is the lord of a
  vassal treaty with the land's owner (data `treatiesAllow`). Colony Nations' own `minColonyDistance` (500 blocks) is not
  applied to outposts (ground-truth section 1). Design 3.1, 3.2.
- **D-O12 Hub and charter.** The hub is MineColonies' Town Hall capped at level 3; there is no new hub block and no
  charter item (both would break on removal, Rule 6). The "Outpost Charter" is an action on the Government bookmark.
  Design 3.5, 5.5.
- **D-O13 Wall style keyed by culture or government.** The spec keys wall styles by culture; Historical Basis section 18
  notes that keying by government follows Rule 1 more closely where a culture hosts several models (sunreach, jadecourt).
  Ours: a government's form may name its own style, otherwise the culture's style, otherwise a generic labeled one. First
  content: valeborn, northfolk, stonehold. Design 12.2.
  2026-12-08, Phase 5b part 2: government styles added for five governments of sunreach and jadecourt (polis O25,
  sultanate O26, shogunate O15 and O17, holy_lordship O29, sapa_empire O6); the Pharaonic Throne keeps the generic style
  (O21 `UNVERIFIED`) and the Merchant Republic its culture's. A standing wall keeps the style it was built in (D-O105).
  Design 12.2.
- **D-O14 No palette swap.** Structurize 1.0.840 has none and Palette Swap is not in the pack (ground-truth section 4).
  Ours: one complete blueprint set per wall style, shipped in the jar. Runtime copies with other materials are possible
  but their client rendering is `UNVERIFIED`. Adding Palette Swap would be Scott's decision (a new mod). Design 7.6.
- **D-O15 Defense rating, no hit points.** MineColonies has no block hit points (ground-truth section 6). The wall gives an
  abstract value (spec 3.3 allows it): DR = (W + 1.5 x towers + 0.5 x garrison) x (0.5 + 0.5 x morale / 100) x readiness,
  added to `Settlement.defense`. Design 7.8.
- **D-O16 Supply model.** Readings: supply sent scales with connectivity (`sendCap` 3 x C / 100), so an outpost with C below
  33.3 slowly runs down its stores even when not cut off (a game rule beyond the spec's cut-off case); real parent colonies
  supply abstractly (no items taken) until Logistics freight can be called; for real outposts the supply days, morale and
  readiness are Colony Nations' numbers and MineColonies' happiness and food are untouched; a player's real outpost never
  surrenders or is abandoned by the supply rule (`playerSurrender` false), only its defense rating falls. Design 8.2.
- **D-O17 Towers.** Spec 3.1 places towers in the plan; spec 3.2 adds them at the third level. Reading: tower slots are
  planned from the start (outer corners and one every 8 cells on longer runs) and built at level 3. Design 7.4.
- **D-O18 `cede_settlement` scope.** Made available for outposts only; ceding a full settlement or a capital waits for spec
  08, which shares the term and owns capital rules. `capture_capital` stays unavailable. Design 10.4.
- **D-O19 Outposts as capitals.** Spec 08's default, which owns the rule: "Outposts as capitals: default only when no full
  settlement remains." The Phase 0 plan said outposts are never capitals; spec 08 wins on its topic. Design 10.5.
- **D-O20 Influence strength.** Spec 03: "fixed smaller strength with a long reach along roads". Ours: S = 0.8 x the
  government's drive strength, with no tier, population or Stability term; the long reach along roads comes from the road's
  terrain cost (0.5 against 1.0 for plains). Design 10.1.
- **D-O21 "Outposts near" for threat and proximity.** B's outposts within 16 chunks of a chunk A owns (within 30 chunks of
  one of A's settlements when territory is off). Counted in both proximity and offense, as spec 04 lists them under both
  and the existing formulas already do. No separate Balance of Power input: an outpost's people and defense reach the
  host through `Wars.strength`. Design 10.2, 10.5.
- **D-O22 Who may hold outposts.** All 13 governments may found and hold outposts (spec 05 makes outposts every faction's
  tool of forward expansion). Clan Chiefdom, Holy Lordship, Ecclesiastical Principality and Mining Free Town have no
  documented form (Historical Basis section 18): their outposts are a generic game form, labeled, with no special
  building. A datapack can set `allowsOutposts: false`; a capture by such a government only occupies. Design 9.1, 12.1.
  2026-12-08, Phase 5b part 1: built as the forms in `outpost_forms/` (D-O103, D-O104); every shipped form has
  `allowsOutposts: true`. A form with `false` refuses founding (`Outposts.Failure.FORM`), makes the AI site search skip
  the faction (`AiSites.Skip.FORM`) and makes a capture only occupy (`Fates.formAllows`). Design 9.1, 12.1.
- **D-O23 Shogunate walled outposts.** The shogunate banned new castles and limited daimyo to one (O17); its documented
  form is a sekisho, a pair of wooden gates on a highway (O15). A walled outpost is a departure for this model. Ours: kept,
  labeled as a departure in the data and codex. Question for Scott: limit Shogunate outposts (for example to the palisade
  level, or gates only)? The spec's "seclusion bonus" is a game link (Historical Basis section 18) and is not built.
  Design 12.3.
- **D-O24 Upgrade levels per culture.** Palisade, stone, towers is documented in that order only for valeborn and, with
  brick for stone, for stonehold (O18; O1, O3). Elsewhere the order is a game progression. Stonehold's second level is
  brick on a stone footing (the spec's "stone curtain walls" for a Military Order, corrected by O1 and O2). Design 12.2.
- **D-O25 Emeralds for players until spec 06.** Players pay founding and charter costs with `minecraft:emerald` items from
  their inventory; player outposts pay no emerald upkeep. Spec 06 replaces both with the player faction's treasury.
  Design 3.4.
- **D-O26 Staging.** Spec 4.2: "shortens war campaigns and raids launched from the outpost". Reading: the war review's
  `warDistance` is measured from the nearest of the capital and its outposts, and a war where the attacker holds an
  outpost within 30 chunks of the defender's nearest settlement has its engagement interval x 0.75 (5 days becomes 4).
  Design 10.3.
- **D-O27 AI captures of a player's outpost.** The spec says capture "transfers the outpost to the captor". Ours: on
  (`aiCapturesPlayerOutposts` true), as the spec says; AI wars against players are already off by default
  (`government.war.againstPlayers`). The player's members lose their granted ranks, so the outpost's containers are out of
  reach until it is retaken (R-O20). Design 9.1.
- **D-O28 Where the numbers live.** The plan put the spec's headline numbers (cap, claim, people, distances, per-faction
  maximum, charter) in `outpost_rules/default.json`. Ours: those are server config keys (Rule 8, "key numbers are
  configurable" in server config), and `outpost_rules/` keeps the balance coefficients (costs, supply, defense, site
  weights). Design 14, 16.

## Phase 1a readings and defaults (ours, flagged)

- **D-O29 Outposts with the module off.** Design 16 says that with `outposts.enabled` off "existing outposts are left as
  they are". Reading: they stay outposts and keep their hut and population caps in the simulation; only new foundings
  stop. Alternative for Scott: let them grow as settlements while the module is off. Design 16.
- **D-O30 Phase 1a scope.** Only AI factions found outposts, from a simulated parent, through the admin command
  (`/colonynations outpost found`); a player's faction is refused (`PLAYER_FACTION`) and so is a real parent
  (`PARENT_REAL`). Player charters, real parents and the materialization of outposts come in Phase 1b; the
  `Materializer` skips outposts until then. Design 3.4, 3.6, 17.
- **D-O31 A new simulated outpost (game balance).** A Hamlet with a level-1 Town Hall, the 3 settlers and the materials
  and food the parent sent (30 wood, 20 stone, 15 food), radius 40 blocks; its name comes from the faction's culture
  name list. An AI outpost's purpose defaults to `resource` until Phase 4's seats choose. Design 3.4, 11.3.
- **D-O32 A lost parent.** At load and each dawn, an outpost whose parent is no longer a standing non-outpost settlement
  of its faction gets the faction's nearest one (straight distance, same dimension), or none. A record rebuilt from the
  role (design 2.3) has purpose `unknown`. Design 2.2, 2.3.

## Phase 1b part 1 readings and defaults (ours, flagged)

- **D-O33 Homeless staff.** The allowed list (spec 05 section 2, design 5.4) has no residence, so staff (builder, miner,
  lumberjack and others) live in an outpost without a bed and get MineColonies' `homelessness` happiness modifier.
  Guards sleep in their Guard Tower or Barracks Tower. The spec's text for population is "Garrison and staff only
  (default max 8 citizens)". Alternative for Scott: allow one residence per outpost (it would count toward the 3-hut
  cap). Design 5.4, 6.
- **D-O34 Which ranks get `PLACE_HUTS` back.** Exactly the ones Colony Nations switched off (remembered in
  `OutpostRecord.placeHutsOff`), plus Officer below the cap (design 5.2: "back on for Officer (MineColonies'
  default)"). With `capEnforcement` off, only the remembered ones, so an admin's own Officer setting stays. Design 5.2.
- **D-O35 Real centre of an AI outpost.** At most 48 blocks per axis from the founded site (ordinary AI towns: up to
  144, then 288 after two failed days). The founding distances (design 3.1 rules 2 and 3) were checked at the founded
  site, so the real centre can be up to 3 chunks off them. The claim square is checked again at the real centre.
  Design 3.6.
- **D-O36 Extra people.** The newest citizen above the population cap is removed. A simulated parent gets +1
  population; a real parent gets nobody (the citizen-move fallback comes with Phase 1b part 2). Design 6.

## Phase 1b part 2 readings and defaults (ours, flagged)

- **D-O37 Hub spot.** The hub goes in front of the player, on the first suitable block 2 to 4 blocks away
  (`OutpostService.hubSpot`), and the charter's checks run there (at the player's position if there is no spot).
  Design 3.5.
- **D-O38 Which settlers move.** Adults who are not captives, without a job first, then the newest. The move copies
  gender, name, skills, saturation and the inventory; happiness, relationships, family, job, home and quest state are
  lost. Design 3.5.
- **D-O39 Emerald items rounded up.** A player pays the cost rounded up in emerald items (`Outposts.emeraldItems`). The
  cost is paid only after the colony exists (in the same tick), so a failed `createColony` takes nothing. Design 3.4, 3.5.
- **D-O40 A real parent for players.** The player path needs a REAL parent with a colony; a simulated parent of a player
  faction (for example a captured AI town) cannot send settlers yet (failure PARENT_SIMULATED). Design 3.5.

## Phase 2a readings and defaults (ours, flagged)

- **D-O41 Step cost and start rectangle.** The design charges each loop cell's step to "the previous loop cell";
  counting every 4-adjacent pair of non-cliff loop cells once is the same for a simple loop and needs no loop order.
  The start rectangle is the bounding box of the building cells including their 1-cell margin (7.1 says the margin is
  part of a building cell), which is how the 7.5 example reads; so margin cells are never removed and 7.5's "removing a
  corner cell" case cannot arise. Design 7.2, 7.5.
- **D-O42 Buildings without corners.** A building with no known corners (no blueprint yet, corners equal) reserves 7
  blocks each way; abstract outposts use the hub and their simulated building offsets the same way. Design 7.2.
- **D-O43 Forbidden cells cost 1000.** Forbidden cells cost 1000 instead of infinity so the climb can move off them; a
  plan that still holds a forbidden cell or a step of 4+ is saved with status "blocked" (reason "forbidden" or
  "building_edge") rather than dropped. Design 7.2.
- **D-O44 Gate targets from the hub.** Gate targets are chosen relative to the hub, not R's centre (R is not known
  before planning); road blocks only in loaded chunks within 3 chunks (48 blocks) of the footprint, every column; the
  second gate target is the nearest road block more than 90 degrees from the first. Design 7.3.
- **D-O45 Territory estimates.** One height per chunk with roughness 0; ocean chunks count as deep water, river chunks
  as dry (a river can be one block wide); an outpost is planned on estimates only once all its footprint chunks are
  sampled, and re-planned on real terrain when its colony's footprint is loaded and nothing is built. Design 7.2.
- **D-O46 `wall_styles/` moves to Phase 2b.** The roadmap's 2a deliverable `wall_styles/` moves to Phase 2b with the
  segment blueprints it points to; 2a stores only the plan. Design 14, roadmap.
- **D-O47 A whole forbidden patch in one change.** One cell at a time cannot cross a pond two cells wide or two chests one
  behind the other: each added cell puts the loop on the next forbidden cell, so no single change lowers the cost. The
  first CI run of the Phase 2a GameTest stopped in exactly that state (cost 3041.1, 0 changes, blocked). So besides the
  design's single-cell changes, the climb also tries, for each forbidden loop cell, taking in the whole patch of forbidden
  cells 4-connected to it (and any hole that leaves) as one change. This is an addition to design 7.2, not in the spec.

## Phase 2b part 1 readings and defaults (ours, flagged)

- **D-O48 Level 3 is the towers.** Level 3 means every tower slot holds a built tower; other cells stay at the stone
  level (2). The tower blueprint replaces the slot's corner or straight piece. Design 7.4, 7.7.
- **D-O49 One level at a time.** The wall rises one level at a time, and a level's fee is for the whole level. The fee
  is charged in part 2, when raising starts. Design 7.7.
- **D-O50 Build order.** Breadth-first from the first gate over touching loop cells (cliff cells bridge the gap), so a
  part-built wall is one arc, as design 7.6 asks ("gate first, then outward in both directions"). Design 7.6.
- **D-O51 Slopes are deeper footings.** A slope piece is a deeper footing (1 + N rows), not a stepped top. A
  simplification, to be checked in game. Design 7.6.
- **D-O52 Simulated building.** A simulated outpost builds `wallPiecesPerDay` (2) pieces a day, each paid from its
  stock with the style level's materials, and stops at the first piece it cannot pay for (game balance). Design 7.6.
- **D-O53 The command's rating.** The rating in `/colonynations outpost wall` counts no guards until part 2 and uses
  readiness 1 until Phase 3 (supply). Design 7.8, 17.

When an AI outpost raises its wall (its rule) is part 2's decision, under the next free number.

## Phase 2b part 2 readings and defaults (ours, flagged)

- **D-O54 The AI raising rule.** Only AI factions raise a wall. A level starts when the plan is ok, nothing is being
  built, the next level is at most `wallAi.maxLevel` for the purpose (resource 2, defense 3, any other 3), `canRaise`
  holds and the funds are at least `wallAi.reserve` x the fee (reserve 1, 2, 2); the fee is then paid. Spec 3.1's table
  says the wall is "Always" there, so the palisade needs only the fee. Game balance. Design 7.7.
- **D-O55 Materials from the parent.** A simulated outpost's builder takes materials from its own stock, then its
  parent's; the parent supplies until Phase 3's supply lines. A reading of design 7.6 "materials from stock". Design 7.6.
- **D-O56 Guards of a simulated outpost.** 1 per guard tower of level 1 or more (MineColonies: a guard tower hires one
  guard), plus a barracks' level (barracks towers hire their building level; the simulated list has no barracks towers,
  so the barracks' own level stands in: a reading), at most the outpost's people. Design 7.8.

The part 1 comment in `tools/textgen/outposts.py` labelled `wallPiecesPerDay` D-O48; corrected to D-O52. R-O35 and
R-O36 now wait for part 3, which holds the GameTest that pastes the blueprints.

## Phase 2b part 3a readings and defaults (ours, flagged)

- **D-O57 Who builds the wall.** A player's outpost builds its wall through its own builder, one decoration work order
  at a time in build order (gate first), so the builder requests the blueprint's blocks. An AI outpost's pieces are
  simulated (paid from stock) and pasted, as `Materializer` pastes AI buildings; no builder is needed. A reading.
  Design 7.6.
- **D-O58 When a vanished order counts as built.** A work order that is gone counts as built only when at least 90% of
  the blueprint's blocks (not air, not Structurize placeholders) stand. Otherwise raising stops ("removed"), and the
  Sovereign or a Lord can resume without paying again. An order refused (outside the claim) and an unreadable blueprint
  stop it too. A reading. Design 7.6, 7.7.
- **D-O59 The raise fee in emerald items.** The fee is paid in emerald items from the player's inventory on the
  Government page (like the charter, D-O25), by the Sovereign or a Lord only. Default kept; it changes when Emerald
  Economy ships a player treasury. Design 7.7.
- **D-O60 A simulated wall at materialization.** A simulated wall of an outpost that becomes a real colony is planned
  again on real ground and keeps its whole level. Pieces of a level under way are rebuilt. If no real plan holds the
  level, the simulated plan is kept and never pasted (reason "estimate_kept"). A reading. Design 7.6.

The repair action (design 7.9), the `outpost wall <id> raise|repair` admin lines and the in-game check list move to part
3b.

PR #79 merged 2026-12-07 (merge bfd3001), CI green, 36 of 36 GameTests, after fix commit b4154e7 (a blueprint dirt block
over any `#minecraft:dirt` block counts as standing; R-O41).

## Phase 2b part 3b readings and defaults (ours, flagged)

- **D-O61 Repair of a player's outpost.** The Sovereign or a Lord asks for a check on the Government page (no fee);
  damaged pieces (below the 90% rule) get builder work orders before any raise; the builder asks for the blocks. A
  reading of design 7.9 ("repair action that re-queues a damaged segment's work order").
- **D-O62 AI outposts repair themselves.** A check every dawn, at most `wallPiecesPerDay` (2) pieces re-pasted a day,
  free of stock or treasury cost. Simplification (labelled): the materials of a repair are not charged.
- **D-O63 A damaged piece keeps its level.** The wall level and defense rating do not drop while it waits (R-O6
  unchanged: damage is not read into the rating).

R-O39 (no real builder in CI) is still open: it is on the in-game check list (design 18.1). R-O35 and R-O36 stay
"partly" (GameTests load and paste; Scott has not seen them in game).

PR #80 merged 2026-12-07 (merge 8368bfa), CI green, 36 of 36 GameTests.

## Phase 3a readings and defaults (ours, flagged)

- **D-O64 Phase 3 split in three.** 3a: supply and isolation (design 8.1, 8.2, `OutpostCutOffEvent`, GameTest "the
  supply cut-off triggers decline", worked example 8.3 as a unit test). 3b: effects 10.1 to 10.3 and 10.5 (influence
  source, outposts in `ThreatDay` offense and `TerritoryAdjacency` proximity, staging, panel statistic; unit test of
  10.2). 3c: Outpost window, Faction panel type and icon, schematic map marker, payload GameTest, and the deferred "one
  person from the parent per empty job" (design 6 step 3). Siege objectives (8.1 rule 3) and surrender and abandonment
  (9.2) belong to Phase 5a. A reading. Roadmap.
- **D-O65 Enemy chunks on the road.** The count includes both end chunks (an enemy holding the outpost's or the
  parent's own chunk holds the road's ends). It is counted only while the owner is at war and the territory module is
  on, and only along the straight chunk line (no road following). A reading. Design 8.1, 8.4.
- **D-O66 A new record's supply.** A record that never ran starts with `supply.start` 5 days of food (the settlers'
  own), the settlement's morale (else 60) and full readiness. Default, game balance. Design 8.4.
- **D-O67 The garrison's own numbers.** The garrison's morale and readiness (`OutpostRecord`) are Colony Nations' own
  numbers, separate from `Settlement.morale`. The faction network no longer lowers an outpost's settlement morale; the
  defense rating reads the garrison's. MineColonies happiness and a real colony's food never change (D-O16 unchanged).
  Design 8.2, 8.4.
- **D-O68 Players are told.** Members of a player faction are told when an outpost is cut off or reconnected, and on
  the first day its garrison morale falls below 20. Player outposts never surrender (`playerSurrender` false, design
  8.2). Design 8.4.
- **D-O69 Upkeep with supply.** An AI outpost's upkeep (0.5 emeralds a day, design 3.4) is paid at dawn after the supply
  rule through `Treasury.upkeep` (`Category.OUTPOST`), so unpaid upkeep becomes arrears toward the faction's bankruptcy
  (spec 06) as well as -1 garrison morale a day; `unpaidDays` counts the days for Phase 5a's abandonment. Player outposts
  pay none until spec 06 gives player factions a treasury (as design 3.4 already flags). Design 3.4, 8.4.

PR #81 merged (merge d98a5c2), CI green, 41 of 41 GameTests.

## Phase 3b readings and defaults (ours, flagged)

- **D-O70 Influence from the modified drive.** An outpost's influence strength uses the faction's drive strength after
  the drive modifier (the same value every source of that faction uses), so the drive modifier scales outposts too.
  A reading. Design 10.1.
- **D-O71 Pressure distance.** Pressure distance is a Euclidean circle in chunks around the outpost's chunk
  (`outposts.pressureChunks`, 16); one outpost counts once per pressed faction however many of its chunks are near.
  A reading. Design 10.2.
- **D-O72 Pressure cached per day.** The pressure table is cached per day and per outpost count (and territory on/off);
  a border change within a day shows the next day. A reading. Design 10.2.
- **D-O73 Staging reach and dimensions.** Staging reach keeps the rule that the two capitals must be in the same
  dimension; only outposts in the defender capital's dimension shorten the reach. A reading. Design 10.3.
- **D-O74 Staging shortens engagements only.** Peace talks keep the base interval's half-way day (design 10.3 names
  campaigns and raids). A reading. Design 10.3.

PR #86 merged (merge 386e31e), CI green, 43 of 43 GameTests.

## Phase 3c part 1 readings and defaults (ours, flagged)

- **D-O75 Phase 3c split in two.** 3c part 1: Faction panel type and icon, schematic map marker, the payload GameTest,
  and one person from the parent per empty job (design 6 step 3). 3c part 2: the Outpost window (design 13 first
  bullet) and its payload `OutpostViewPayload`. A reading. Roadmap.
- **D-O76 Staffing waits for idle adults.** Staffing waits while an idle adult in the outpost could take the job, so a
  job MineColonies never fills (for example a guard without equipment) pulls one person at most. A reading. Design 6.
- **D-O77 A capital outpost keeps the capital's marker.** An outpost that is its faction's capital keeps the capital's
  map marker and kind; the outpost mark row still shows. A reading. Design 13.

PR #88 merged (merge ac7874c), CI green, 43 of 43 GameTests.

## Phase 3c part 2 readings and defaults (ours, flagged)

- **D-O78 No Outpost view payload.** There is no `OutpostViewPayload` or `RequestOutpostPayload`. The bookmark comes from
  a small list of the player's own faction's outpost colonies (`OutpostColoniesPayload`), and the page reuses the
  Nations window's request and `NationsViewPayload`, served only to colony managers of the owning faction (design 13's
  "payloads" bullet kept: no foreign outpost's numbers are sent). Every member of the faction gets the bookmark list;
  MineColonies' colony rank still decides who may open the page. A reading. Design 13.
- **D-O79 No charter or abandon on the page yet.** The page has no charter progress and no charter or abandon buttons;
  those come with Phase 5a (design 9). "Repair" is the existing "Check wall" button (design 7.9: the check finds
  damaged pieces, the builder puts them back). A reading. Design 13.
- **D-O80 Food sent shown as an upper bound.** Food sent a day is shown as sendCap x C / 100; a simulated parent short
  of food sends less (`Supply.day`), a real parent pays nothing (D-O16). A reading. Design 13.
- **D-O81 Influence line in cost units.** The influence line is Dmax in cost units (chunks over open land, twice that
  along roads), not a measured radius of the drawn territory. A reading. Design 10.1, 13.

PR #91 merged (merge 6316c5a), CI green, 43 of 43 GameTests (the territory timing GameTest failed once at p95 2302 us
against its 2184 us limit and passed on the one rerun at 661 us).

## Phase 4 part 1 readings and defaults (ours, flagged)

- **D-O82 Phase 4 split in two.** Part 1: score, search, AI founding and the first hut. Part 2: the soak (expansionist
  against secluded governments) and the tick cost measured on a real server (GameTest). AI charters (design 11.4 last
  line, 9.4) move to Phase 5a with the player charter work. A default. Roadmap.
- **D-O83 Founding roll before the search.** The founding roll (chance) is drawn before the search, not after a site
  of 0.40 or more is found. The odds of founding per council day are the same, but a faction that fails the roll costs
  no search time. The roll is seeded per faction and day (deterministic). A default. Design 11.4.
- **D-O84 Steep chunks count as hills.** A chunk whose terrain rule gives no resource but whose slope is 0.3 blocks per
  block or more gives ore and stone (the design lists only the mountain and hills rules). A default. Design 11.2.
- **D-O85 Slope and border sampling.** Slope = height difference in blocks between neighbouring chunk centres / 16 (the
  cache holds one height per chunk). Foreign territory is sampled every 2 chunks, so B can be under by up to about 1
  chunk. A default. Design 11.2.
- **D-O86 Stone gives a miner.** A stone site's first hut is a miner, not a quarry: simulated towns have no quarry
  building profile. A default. Design 5.6, 11.2.
- **D-O87 AI outposts need the Territory module.** With territory (03) off there is no terrain cache, so no AI site
  search and no AI outposts. Player outposts are unaffected. A default. Design 11.6.

## Phase 4 part 2 readings and defaults (ours, flagged)

- **D-O88 Homes need the means of a founding.** `AiSites.homes` requires the parent to hold the materials (30 wood, 20
  stone) and the food of a founding (`Outposts.food`) besides the settlers. A faction without them is skipped
  (`skip_no_home`) instead of searching and being refused (`refused_materials`). In the first soak run, 22 of 67
  searches ended refused_materials. A default. Design 11.6.
- **D-O89 Equal means in the soak.** In the soak's equal-means run each dawn the capital is topped up to the settlers,
  materials, food and 3 x the cost of a founding. This is a test choice to isolate the founding decision, not a game
  rule. Design 11.6.

## Phase 5a part 1 readings and defaults (ours, flagged)

- **D-O90 Phase 5a split.** Part 1: outposts without a real colony (never materialized): capture in a siege between AI
  factions, the war goal `border_settlement`, surrender, abandonment and AI charters, all on the faction records.
  Part 2: outposts with a real colony (`IPermissions#setOwner`, ranks, citizens home, `captureStep` for players,
  outposts as siege objectives, `abandonMode` RUINS / REMOVE, `aiCapturesPlayerOutposts`, `playerSurrender`), the
  player's charter and abandon buttons, and the GameTests "capture transfers ownership" and "abandonment returns
  citizens and loses no items". Design 9.5.
- **D-O91 Which governments may take an outpost.** Every government may hold outposts until Phase 5b's forms give a
  datapack `allowsOutposts: false` (D-O22), so "if the captor's government allows outposts" is, for now, the module and
  the new config switch `outposts.capture` (default true). Design 9.1, 9.5.
  2026-12-08, Phase 5b part 1: `Fates.mayTake` now also asks the captor's form (`Fates.formAllows`, D-O22); every
  shipped form allows outposts, so only a datapack form with `allowsOutposts: false` changes the result. Design 9.1.
- **D-O92 The captor's parent.** A taken outpost's parent is the captor's nearest standing non-outpost settlement by
  straight distance (as `Outposts.refresh` already does at dawn); design 9.1's "within 30 cost chunks, else cut off" is
  left to section 8: the faction network cuts off an outpost it cannot reach. Design 9.5.
- **D-O93 Abandoning an outpost without a colony.** Its people and stores go to its parent (else the owner's nearest
  standing non-outpost settlement; with none they stay in the ruin), it becomes a RUIN and leaves the count; the record
  stays. `abandonMode` matters only for a real colony (part 2). Abandoning a faction's last settlement ends the
  faction, as any lost last settlement does. Design 9.3, 9.5.
- **D-O94 Whom a garrison surrenders to.** Of the factions at war with the owner that own chunks within 16 chunks of the
  outpost, the one with the most chunks, then the smaller id; without the Territory module, factions with a standing
  settlement within 16 chunks (one each). A besieger (siege objectives) joins in part 2. A surrender also needs the
  owner to keep another settlement (as every cession, `Cession`); otherwise the garrison abandons the outpost.
  Design 9.2, 9.5.
- **D-O95 Charter readings.** An AI faction's road: any chain of finished faction roads from the outpost to one of its
  standing non-outpost settlements (also through its other outposts). Days held count from `heldSince`, so a captured
  outpost starts again. The cost is paid from the treasury as `Category.OUTPOST`. The chartered settlement's role is
  cleared (the ministries give it one), its record is kept with `charteredDay` (design 9.4: "The record is kept with
  the charter day for history"), so the wall keeps its term in `defense`, and the faction history keeps the day
  (`outpost_chartered`). An AI faction charters at most one outpost per council day, the lowest id first. Design 9.4,
  9.5.
- **D-O96 A siege takes an outpost at once.** Between AI factions a won siege of an outpost changes its faction then
  and there (`Cession.capture`, goal `siege`), instead of adding it to the war's occupied list: the war score gets the
  siege's +15 but no daily occupation points, and a lost battle cannot "liberate" it; taking it back needs another
  siege or a peace term. Design 9.1, 9.5.

## Phase 5a part 2 readings and defaults (ours, flagged)

- **D-O97 Who may take a real outpost.** `Fates.mayTake`: module on, `capture` on, captor standing, an outpost that is
  not a RUIN and not MATERIALIZING; a real colony only with `realColonies`; a player's faction takes only a real outpost
  (it holds no simulated settlements); an AI takes a player's outpost only with `aiTakesPlayers`. A colony still being
  pasted (MATERIALIZING) never changes hands. `realColonies` is not a config key: only the server turns it on, because
  it hands colonies over; pure tests and soaks keep part 1's rule. Design 9.6.
- **D-O98 Hand-over.** The colony's owner becomes the new faction's FakePlayer, also for a player's faction (as at the
  charter, design 3.5); every other player is removed from the colony, the rank sync gives the new faction's members
  their ranks again, and `WarService.syncHostile` gives the war's Hostile ranks again while it runs. Players a member
  added by hand lose their rank: a reading, since the spec says only that holding the hub "transfers the outpost to the
  captor". Design 9.1, 9.6.
- **D-O99 Phase 5a part 3.** Phase 5a is now three parts: part 1 is outposts without a real colony (PR #103, merged);
  part 2 is outposts with a real colony (PR #105, merged); part 3 is the player's charter and abandon buttons (Outpost window and
  Government page) and the charter of a real outpost (lifting the cap: `PLACE_HUTS` back to MineColonies' defaults,
  "move in" restored). Then 5b. Reason: part 2 already changes the war rules and the colony side, and the buttons need
  their own window rows and lang. Roadmap; design 9.6.
- **D-O100 AI sieges of a player's outpost.** Only when the AI is ahead and no joint project is left to besiege; the
  outpost nearest the AI; never the player's last settlement; the settlement siege numbers (government design 18.5); a
  won siege gives +15 (+25 for the player's capital) and the player's colony loses no people; a lost one gives -8, AI
  casualties and captives for the player. A player's faction takes an AI outpost only by holding its Town Hall area
  (`captureStep`, `captureSeconds` 300), never by an abstract siege. Design 9.1, 9.6.

## Phase 5a part 3 readings and defaults (ours, flagged)

- **D-O101 A chartered player outpost keeps its FakePlayer owner.** When a player's faction charters a real outpost,
  its colony stays owned by the faction's FakePlayer, and the Sovereign and Lords stay Officers through the rank sync.
  Reason: MineColonies looks a player's colony up by its owner and expects one (`ColonyManager#getIColonyByOwner`;
  `CreateColonyMessage` founds a colony only for a player who owns none, tag v1.21.1-1.1.1420,
  `CreateColonyMessage.java:157`), so handing the colony to the Sovereign would give them two owned colonies. A
  default, flagged for Scott (R-O67). Design 9.7.

## Phase 5b part 1 readings and defaults (ours, flagged)

- **D-O102 Phase 5b split.** Phase 5b is now three parts: part 1 is the government outpost forms (`outpost_forms/`),
  their game effects, `allowsOutposts`, the form huts on two governments' `outpost_buildings` lists, and the codex
  rows; part 2 is the government-keyed wall styles for sunreach and jadecourt (blueprints through
  `tools/blueprints/gen_walls.py`: polis limestone O25, sultanate palanka O26, shogunate wooden barrier O15; perhaps
  holy_lordship O29 and sapa_empire O6) and the optional compact hub style; part 3 is the soak (outposts founded,
  captured, abandoned, chartered; threat change; tick cost; R-O58), the risk register update and the spec 05
  completion report. Roadmap.
- **D-O103 The forms' game effects as built.** All are game balance, not history: convent castle garrison x 1.5 in
  the defense rating; tambo `sendCap` 4; longphort coastal and staging distance x 1.5; port of call coastal; sekisho
  road link x 2.0 and palanka x 1.5 in the AI's site score; the other forms none. Of design 12.1's proposals these are
  not built: the Sapa outpost-parent link as a road in the network, trade income for the Merchant Republic, and the
  Shogunate's "seclusion bonus" (a game link, not a documented one, design 12.3). Jarldom "staging also for raids" is
  built as the longer staging distance, since raids are already engagements. The Military Order's chapel is the
  Religion module's temple hut (`cn_temple`) and the Merchant Republic's trade is the Economy module's Market hut
  (`cn_market`), each on its government's outpost building list; they count toward the 3 huts. Design 7.8, 8.4,
  10.3, 11.3, 12.1.
- **D-O104 Fit values and the codex.** Five fit values: supported, partial, corrected, departure and none. The
  Shogunate's form is "departure" (Historical Basis section 18: "supported as a checkpoint; a walled outpost is a
  departure"); D-O23 is still open for Scott. The codex shows the form, fit, sources, note and game effects on the
  Government page and in the Outpost window, and every effect line starts "Game effect:". Design 12.1, 13.

## Phase 5b part 2 readings and defaults (ours, flagged)

- **D-O105 A standing wall keeps its style.** `OutpostRecord.wallStyle` holds the id of the style the wall is built in
  (an additive field: record version 1 and save schema 2 unchanged, design 2.3, so Scott's approval for a schema 3
  migration is not needed). `WallDay.pin(content, nation, record)` pins the faction's style when a level is started on a
  wall with no piece standing, and clears the pin while no piece stands and nothing is being raised. A standing wall with
  no pin was built before Phase 5b part 2 and is pinned to `content.wallStyle(culture, null)`, the culture lookup, the
  only one before this part (R-O72). `WallDay.day` (each dawn, before deciding), `WallDay.build`
  and `OutpostWallWorks.style` (every build, paste, repair and check) use it. So a capture (`Fates.taken` keeps the
  record) or a reform (`Governments.reform`) no longer makes the next wall check count every piece as damaged and
  rebuild it in another style; the captor or the reformed faction keeps building and repairing in the wall's style until
  no piece stands. Default kept; reversible by clearing `wallStyle`. Design 7.6, 7.9, 12.2.
- **D-O106 No compact hub style in Phase 5b.** The optional compact Colony Nations hub style (design 5.5, D-O102) is not
  built. The deliverable "Outpost hub (levels 1 to 3)" stays met by the faction style's Town Hall at levels 1 to 3 (Rule
  4). A hut style pack is a full MineColonies style (hut blocks, levels, schematics) and is left for later if Scott
  wants it. Design 5.5.
- **D-O107 Block stand-ins and materials are look choices and game balance.** Andesite for the gray limestone (polis),
  stone bricks for the cut blocks (sapa_empire), cobblestone for Maya masonry, granite blocks for granite (shogunate),
  dark oak and jungle logs, and oak logs for the palanka are look choices. The materials per piece for simulated
  building keep each level's generic total (game balance). Only the material named in the source is a claim. Design 7.7,
  12.2.

## Phase 5b part 3 readings and defaults (ours, flagged)

- **D-O108 No network migration out of or into outposts.** Faction-network migration (`Network.migrate`) no longer
  moves people out of or into an outpost (`Outposts.isOutpost`), as source or as destination. Reason: the first soak
  run saw an outpost lose a settler to migration (3 -> 2 people); an outpost's people are a garrison and staff, sent by
  the founding (3 settlers) and the staffing rule (one person per empty job, D-O76), not free colonists. Found by the
  soak. Design 9.8, 18.2.
- **D-O109 The economy's ruin rule skips outposts while the module is on.** The rule "population below 2 becomes a
  RUIN" in `sim/Economy` skips an outpost while `Outposts.settings.enabled()`; `Fates.dawn` abandons such an outpost
  with reason "depopulated" (people and stores home, history line, `OutpostAbandonedEvent`). Reason: the first soak run
  saw outpost s47 captured in a siege at population 2, drop to 1, and become a RUIN through `Economy` with no fate, no
  history line and no event (a "silent ruin"). With the module off the old rule holds. Design 9.3, 9.8, 18.2.

## Risks

- **R-O1 Claim overlap.** A new colony never takes a chunk another colony owns, and a hut joins the colony that owns its
  chunk (ground-truth section 1). If any chunk of the outpost's claim square is owned, the hub could join the neighbour.
  Mitigation: founding rule 6 checks every chunk of the square through `getClaimData` (no chunk loaded). Under the default
  claim this is a 9 x 9 square, so outposts need more room than the spec's 2 chunks suggest.
- **R-O2 Re-claims (closed by D-O1).** Trimming claims would have to be repeated whenever MineColonies claims again
  (upgrade completion, backup restore, `/mc colony reclaimchunks`, world load if the centre chunk lost its claim), and
  `removeColony` does not update the colony's loaded-chunk set (effect `UNVERIFIED`). Scott chose to keep MineColonies'
  normal claim (D-O1), so nothing is trimmed.
- **R-O3 The cap's undo.** The safety net must wait a tick (undoing inside `BuildingAddedModEvent` loses the item), finds no
  player in the event, and returns the item to the nearest permitted player or drops it. A hut placed by another mod or
  an op is undone; a hut reactivated from an old block (checks `MANAGE_HUTS`) is undone too. A full inventory means the
  item drops on the ground (not lost).
- **R-O4 `PLACE_HUTS` after removal of the addon.** The flag is stored in MineColonies' colony save and stays off in full
  outposts. Fix for an admin: MineColonies' change-owner command to a real player, who can switch it on. Goes in the
  uninstall notes.
- **R-O5 Players are Officers, not owners.** A player's outpost is owned by the faction's FakePlayer, so MineColonies'
  owner-only actions (permissions page, some settings) are not available to the player; `getColonyByOwner` returns the
  first colony found, which matters only for the FakePlayer. Officers have most rights, including `PLACE_HUTS` while the
  outpost is not full.
- **R-O6 Raids and walls.** With MineColonies' defaults (`raidersbreakblocks`, `raidersbreakdoors` true) raiders climb or
  break a wall without an open gate path. Wall damage is not read back into the defense rating; a repair action re-queues a
  segment's work order, and whether a decoration order skips blocks already in place is `UNVERIFIED`. Raids need an
  important player online, so outposts are not raided while their members are away.
  2026-12-07, Phase 2b part 3b: repair exists (design 7.9: "Check wall" and builder repair orders for a player's
  outpost, dawn checks and free re-pastes for an AI one), but damage is still not read into the rating (D-O63). Whether
  the builder skips blocks already in place: R-O42.
- **R-O7 Unloaded simulation.** A real outpost's builders work only while it is loaded, so its wall grows only then; supply
  and morale run on the records every dawn whether loaded or not. Unloaded AI outposts plan their wall on estimated heights
  and are re-planned with real terrain at materialization (nothing was built in the world before that). No chunk is
  loaded for any of it.
- **R-O8 Save downgrade.** An older build reads outposts as plain settlements and drops `WorldState.outposts` and
  `Settlement.kind` when it saves; it also lets a simulated outpost grow past 3 buildings. The role `outpost` survives, so
  the next new build rebuilds the record (design 2.3). Huts built meanwhile above the cap stay (the safety net does not
  remove existing buildings on load; the "n of 3" line shows the excess).
- **R-O9 Performance.** Planner and site search are time-sliced (300 and 200 microseconds a tick, config); the planner is
  bounded (16 x 16 cells, at most 200 changes); the site search reads only the territory cache; the daily supply run is
  one loop over outposts. Budgets are measured with the profiler in Phases 2a and 4 (Rule 5).
- **R-O10 Population cap leaks.** Citizens can still arrive through resurrection or commands, and moving a citizen between
  colonies is `UNVERIFIED` (ground-truth sections 5 and 7). Fallback: remove and re-create the citizen with the same name at
  the parent and move its inventory; the safety net on `CitizenAddedModEvent` sends extras home.
- **R-O11 Level caps.** Stopping a Town Hall upgrade past level 3 (and a Guard Tower past its whitelist cap) has no verified
  hook; the fallback removes the work order, and reading its target level is `UNVERIFIED`. If neither works, the cap is
  shown as advice only and the claim grows by at most the Town Hall's level-4 and level-5 radius (3 and 5).
  2026-12-07, Phase 1b part 2: resolved. The target level is read with `IWorkOrder#getTargetLevel`, and work orders above
  the cap are removed every 200 ticks (design 5.5; the remaining window is R-O29).
- **R-O12 Blueprints.** Segment blueprints must be original or licensed and checked in game (charter). Hub levels come from
  installed style packs, read at runtime (Rule 4); a style without a Town Hall blueprint cannot host an outpost hub.
  Packs generated at runtime may not reach clients (`UNVERIFIED`), so they are not used by default.
- **R-O13 Placing a player's hub.** How the Town Hall gets into a colony created in code for a player is `UNVERIFIED`
  (design 3.5: paste a level-0 hut, or the player's build tool inside the new claim). Phase 1b part 2's GameTest decides.
  2026-12-07, Phase 1b part 2: path (a) is built (the hut is placed with `AbstractBlockHut#onBlockPlacedByBuildTool`,
  verified in code); path (b) is not used. The GameTest `OutpostCharterGameTests#aPlayerFoundsAnOutpost` is the proof
  once CI passes (CI pending).
- **R-O14 No `ColonyCreatedModEvent`.** Colonies created in code do not post it, so other addons do not hear of outposts, and
  a player faction's FakePlayer-owned outpost needs its settlement record at founding or the next start registers it as a
  player colony (ground-truth section 8.3). The record is written before the colony is created.
- **R-O15 Long-inactive colonies.** Whether MineColonies removes or abandons colonies that stay inactive for long is
  `UNVERIFIED` (not in this module's or the earlier ground truth). It would affect ruins and outposts whose members are
  rarely near, as it would AI settlements.
- **R-O16 The wall's space.** Work orders must lie inside the colony's claim, and the loop must fit the 5 x 5-chunk footprint
  (80 x 80 blocks). Huts spread over more than that cannot be walled; the founding page and the "Plan wall" action say so
  and the planner leaves the outpost unwalled (DR wall term 0).
- **R-O17 Historical sources.** Several forms are partial or corrected and some materials are `UNVERIFIED` (design 12.3):
  the Jarldom ship camp for Norway and Iceland, the Old Kingdom wall material (sunreach), and the Military Order's
  "commandery" wording in section 12's S1, which the copy read for section 18 does not show. Every such row is labeled in
  the data and the codex; a form that cannot cite is `available: false`.
- **R-O18 Balance.** Four outposts near a neighbour add about 0.045 to its threat (design 10.2), which can tip it into
  Balancing; the founding chance (0.45 per council day for a Military Order) may found too many. The Phase 4 soak reports
  outposts per government and threat changes; tuning is listed there with before and after.
- **R-O19 Exempt buildings in a full outpost.** `PLACE_HUTS` covers every hut, so a full outpost cannot get a post box or
  stash placed by a player either. Mitigation: place them before the third counted hut; an admin can still place them.
- **R-O20 Loss of access after capture.** A captured player outpost keeps its containers, but the former owners lose their
  ranks; nothing is deleted, and retaking or a peace term (`cede_settlement`) can return it. The capture and the war rules
  say so in chat.
- **R-O21 Ruins stay claimed.** RUINS keeps the colony, its FakePlayer owner and its claim, so the land stays protected
  forever unless an admin deletes the colony. Re-founding an outpost on its own ruin is not designed yet.
- **R-O22 Territory forces claims.** The territory module forces every claimed chunk of a faction's colonies into its
  territory. With MineColonies' normal claim (D-O1) an outpost owns at least its 81 claimed chunks, which can push into contested land; its
  influence (Dmax about 14 chunks on plains) usually covers them anyway.
- **R-O23 Gates and real roads.** The gate looks for road blocks (`minecraft:dirt_path` by default); which blocks players
  use for roads is a guess, and AI roads are abstract (no blocks), so most gates aim at the abstract road or the parent.
- **R-O24 Shared terms and modules.** `cede_settlement` is shared with spec 08; the Trading Post (06), the missionary
  building (07) and Logistics freight are named but do not exist; their parts stay off until those modules provide them.
- **R-O25 Cost-distance search limit.** The cost-distance search (`CapitalPath`) stops after 20,000 chunks and then counts
  as unknown, which falls back to the straight distance, so a site behind a large unsampled or very costly area can be
  allowed by straight distance (design 3.2 simplification, D-O11).
- **R-O26 Simulated outposts look like Hamlets until Phase 3.** To other modules a simulated outpost is an ordinary
  Hamlet: a full-strength territory influence source (not design 10.1's fixed smaller strength), a holding in Balance of
  Power (people, defense) with no outpost count in threat or proximity, and role `outpost` gives no production bonus.
  Upkeep (design 3.4) waits for Phase 3 as well.
- **R-O27 The build tool's refusal is not tested in game.** The GameTest `OutpostGameTests#aFourthHutIsRefused`
  checks that `hasPermission(player, PLACE_HUTS)` is false in a full outpost. That the build tool then refuses before
  placement comes from source reading (ground-truth section 2, `core/event/EventHandler.java:630`). In-game check for
  Scott: as an Officer of a full outpost, try to place a 4th hut with the build tool; expect MineColonies' "no
  permission" message and the hut item still in the inventory. Design 5.2, 18.
- **R-O28 Uninstall.** `PLACE_HUTS` stays off in full outposts unless `capEnforcement` is switched off and the world
  loaded once before the addon is removed. "Move in" stays off in outposts in any case: the colony still works, but it
  gets no new citizens from MineColonies itself. The owner is the faction's FakePlayer, so a player cannot switch these
  back in the UI; an admin can use MineColonies' change-owner command (ground-truth section 2). The undo is
  event-driven: it happens only one tick after a `BuildingAddedModEvent`. The minute recount and the server-start
  count only set the count and the permissions and never take a hut down, so a hut over the cap that got in while
  Colony Nations was not installed stays, and `PLACE_HUTS` stays off until the count falls below the cap. Design 5.3, 16.
- **R-O29 Level-cap window.** A work order above a level cap can live up to 10 seconds before it is removed (the check
  runs every 200 ticks), and a builder could start it in that window. Risk low. Design 5.5.
- **R-O30 Water across the footprint.** A river or lake crossing the whole footprint makes every loop cross deep water,
  so the plan is "blocked"; Phase 2b needs an answer (water gate or bridge piece, or allow a palisade over shallow
  parts). Seen in a sandbox trial: a 1-cell-wide river along x = 3 gave cost 2040, blocked. Design 7.2.
- **R-O31 Cliffs one cell away.** One-cell growth adds two inner corners (+1.0), so the climb rarely grows R toward a
  cliff one cell away (local minimum; design 7.2 already labels hill climbing "good, not always the cheapest").
- **R-O32 Roughness reading.** Roughness = highest minus lowest ground; `groundTop` looks through trees but treats
  fences, walls and other motion-blocking blocks as ground, so a fenced field reads rough. Not tuned. Design 7.2.
- **R-O33 `LevelChunk#getBlockEntitiesPos`.** A vanilla name not verifiable from source in the sandbox; the CI compile
  checks it. Design 7.2.
- **R-O34 A capital that is an outpost.** It stays an outpost: `Outposts.refresh` rebuilds kind and record from the
  settlement role, so spec 08 (Capitals) must not change an outpost-capital's role (agreed with the Capitals thread).
  Design 2.2.
- **R-O35 Wall blueprints not seen in game.** The 62 segment blueprints are generated and not yet seen in game (shape,
  rotation, anchor). Part 2's GameTest pastes them; an in-game look is listed for Scott. Design 7.6.
  2026-12-07, Phase 2b part 3a: partly. A GameTest now loads and pastes the blueprints; Scott has not seen them in game.
- **R-O36 Pack discovery.** Whether Structurize discovers a jar pack whose folder is `walls/` under
  `blueprints/colonynations/`, next to Religion's `temples_<theme>/` packs, is checked only when part 2 pastes them (the
  same discovery as Colony Freight's pack). Design 7.6.
  2026-12-07, Phase 2b part 3a: partly. A GameTest now loads every segment and tower path from its pack and pastes the
  blueprints; Scott has not seen them in game.
- **R-O37 Built levels not pasted.** An abstract outpost that materializes keeps its built levels in the plan, but no
  wall blocks are pasted until part 3. Its rating counts only while it is abstract (a real outpost's rating is part 3).
  Design 7.6, 7.8.
  2026-12-07, Phase 2b part 3a: resolved by D-O60. The carried pieces are pasted by `OutpostWallWorks`; a real
  outpost's guards are counted at dawn, and a player's outpost is rated (design 7.8).
- **R-O38 WallDay not soaked.** AI outposts are founded only by the admin command until Phase 4 (site selection), so no
  soak exercises `WallDay` yet. Its cost is a loop over 31 to 50 loop cells per outpost-day. Design 7.6.
- **R-O39 No real builder in CI.** No GameTest runs a real builder. Whether a MineColonies builder takes, resources and
  finishes a Colony Nations wall decoration order (and how it handles the footing rows and
  `structurize:blocksubstitution`) is an in-game check for Scott. Design 7.6.
- **R-O40 Pastes in view.** A simulated piece is pasted while players may watch (blocks appear), as with `Materializer`.
  Design 7.6.
- **R-O41 Blocks only.** The 90% check compares blocks, not block states, so a player who rebuilt a piece by hand with
  the same blocks passes. Like Structurize's own placement (`BlockUtils.areBlockStatesEqual`, `BlockUtils.java:369`), a
  blueprint dirt block counts as standing over any `#minecraft:dirt` block (grass under the bank). Design 7.6.
- **R-O42 Repair may cost the whole piece.** Repair costs the whole piece if a MineColonies builder does not skip blocks
  already in place (`UNVERIFIED`; the in-game check list asks Scott to watch it, design 18.1 step 5). Design 7.9.
- **R-O43 Simulated pieces of a player's outpost.** Pieces of a player's outpost made by the simulation before 3b (none
  expected: player outposts never had simulated pieces) would now get builder orders instead of pastes. Design 7.6.
- **R-O44 Enemy-chunk path untested on a server.** The GameTest forces the cut through `OutpostService.testCutOff`; the
  enemy-chunk path (war plus territory owners on the road) is covered only by `SupplyTest`, not on a real server.
  Design 8.4.
- **R-O45 Free supplies from a real parent.** A real parent colony pays no food (D-O16), so a player's connected
  outpost gains stores for free while C > 33.3. Balance to review with the Logistics module. Design 8.2.
- **R-O46 Outpost pressure unmeasured.** More outposts near borders raise threat (at most +0.045 from 4) and make
  engagements every 4 days, but the soaks do not found outposts yet (Phase 4 AI site selection), so the balance effect
  is unmeasured until Phase 4. Design 10.2, 10.3.
- **R-O47 Pressure owners on the server thread.** `Pressure.owners` reads the territory engine's map from the server
  thread only (`ThreatDay` and adjacency run there); a call from another thread would read a map being written. None
  exists today. Design 10.2.
- **R-O48 Staffing unexercised on a server.** Staffing is only syntax-checked and unit-tested on the rule
  (`OutpostsTest#oneFromTheParentPerEmptyJob`); no GameTest fills a job, because CI's real outposts have their jobs
  filled by the settlers. In-game check for Scott: an outpost with an empty job gets one person a minute from its
  parent (design 18.1 step 8). Design 6.
- **R-O49 Marker and glyph unseen.** The walled map marker and the outpost glyph in the Faction panel are unseen in game
  (in-game check for Scott, design 18.1 step 9). Design 13.
- **R-O50 Outpost window unseen.** The bookmark and the page are unseen in game. CI compiles the client code and the
  GameTest builds the page rows on the server, but no test opens the window (in-game check for Scott, design 18.1 step
  10). Design 13.
- **R-O51 Bookmark delay and limit.** The bookmark appears up to 10 seconds (200 ticks) after founding an outpost or
  after logging in, and the list holds at most 256 outposts. Design 13.
- **R-O52 Flat featureless land scores low.** With no resource terrain, no foreign faction within 24 chunks and no
  relief, the score is about 0.30 x 0 + 0.20 x 0.8 + 0.25 x 0 + 0.25 x 0.3 = 0.24, below 0.40, so AI factions in empty
  flat country found no outposts. Intended (nothing worth holding), but watch it in the Phase 4 part 2 soak. Design 11.3.
- **R-O53 Server path untested in game.** The server path (`core/OutpostSites`) has no in-game test yet; it is covered
  in Phase 4 part 2. Kill switch: `outposts.aiFounding = false`. Design 11.6.
  2026-12-07, Phase 4 part 2: the server path now has a GameTest
  (`OutpostSiteGameTests#anAiFactionFindsAndFoundsAnOutpostSite`), first CI run (after the GitHub billing block ended)
  scored the best forest site 0.390 under minScore 0.40 because the capital's wood need was 0; the test now sets it to
  0.8. Design 18.
- **R-O54 Site reports in memory only.** The last 64 reports are not saved, so after a restart
  `/colonynations outpost sites <faction>` shows nothing until the faction's next council day. Design 11.6.
- **R-O55 Economies outweigh the founding drive.** In the full-economy soak secluded governments held more
  outpost-days than expansionist ones (1,054 against 693), because expansionist governments' capitals lacked materials
  or food more often (`skip_no_home` 65 against 40). Spec 05's "expansionist found more" holds only with equal means
  (D-O89). The cause per resource was not measured. A balance question, not changed; watch in play. Design 11.6.
- **R-O56 Soak purposes almost all food.** In the equal-means soak 42 of 43 outposts had the purpose resource:food: river chunks
  plus food need dominate R on its synthetic terrain. Real terrain is unmeasured. Design 11.2, 11.6.
- **R-O57 The search's first tick was not sliced (fixed).** CI run 47887681493 (2026-12-07, GameTest
  `anAiFactionFindsAndFoundsAnOutpostSite`, green, 44 of 44): 154 points scored, the sliced search founded after 22
  ticks, 5.09 ms in all, worst tick 1.591 ms against the 200 us slice budget (limit in the test 2 ms x runner speed,
  calibration 1473 us, x 1.00). The next run, on commit 3996dd1, failed the same check: worst tick 3.086 ms against a
  2.272 ms limit. The first tick also ran `start()` (gate, homes, needs and the foreign-territory scan every 2 chunks
  around each home) in one piece. Fix: `AiSites.ContextBuilder` builds the context one row of the scan at a time and
  checks the clock after each row; `core/OutpostSites` runs the builder and then the search in the same 200 us slices,
  so `start()` now does only the gate, the roll and the builder's constructor (rings, homes, roads). The soak slices
  the same way. Measured in the pure soak (this sandbox, one run): the first search of a cold JVM still has slices of
  about 2.6 ms (754 us of it the builder's constructor, the rest first-time class loading and compiling); after
  that, worst slice 0.39 ms in the second soak run. CI run 47896103969 on the fix (commit eb3f353, green, 44 of 44):
  154 points scored in 4.50 ms, the sliced search founded after 16 ticks, 3.47 ms in all, worst tick 1.611 ms against
  the 2 ms limit (calibration 1275 us, x 1.00). The worst tick is still 8 times the slice budget; the tick that
  founds the outpost (`finish`, which creates the settlement and its record) is counted in it, which most likely
  explains it, but the founding tick was not measured on its own. Design 11.6.

- **R-O58 Outposts as the first siege target.** `Wars.siegeTarget` picks the defender's weakest free settlement, which
  is usually an outpost, so AI wars may now trade outposts often. Unmeasured until the Phase 5b soak (part 3,
  D-O102). Design 9.5.
  2026-12-08, Phase 5b part 3: measured in the soak (design 18.2). With charters on (default), 3 sieges in 200 days,
  all 3 on outposts (1 won, 2 lost). With charters off, 11 sieges, 8 on outposts (7 won, 1 lost) and 3 on other
  settlements (2 won, 1 lost); 7 outposts captured. So `Wars.siegeTarget` does make outposts the usual siege target,
  as predicted. Kept as is (an outpost is a border garrison; being attacked first is its role), flagged.
- **R-O59 Part 1 runs on a server only through the CI build.** The dawn run (`OutpostService.fateDay`), the cession
  listener and the events are not exercised by a GameTest in part 1 (the GameTests of design 9 need real colonies,
  part 2); the pure rules are unit-tested (`OutpostFatesTest`). Design 9.5.
  2026-12-07, Phase 5a part 2: resolved by the two GameTests `OutpostFateGameTests#captureTransfersOwnership` and
  `#abandonmentReturnsCitizensAndLosesNoItems`, both passed in CI (PR #105 merged as 5e01593, run 47940814590, 49 of
  49 GameTests). Design 9.6, 18.
- **R-O60 The history line of an abandoned outpost does not say why.** The reason (abandoned, surrendered, unpaid) is in
  the event and the server log only. Design 9.5.
  2026-12-08, Phase 5b part 3: the reasons now include "depopulated" (D-O109); the history line still does not say
  why. Design 9.8.
- **R-O61 The founding was counted in the site search's worst tick (fixed).** After PR #103 merged, main's push run
  47934916108 (merge b064bbf) failed one GameTest, `anaifactionfindsandfoundsanoutpostsite`: "worst tick 2.811 ms is
  over 2.000 ms" (runner calibration x1.00 for that test, x2.30 for the events test in the same run); Capitals PR
  #102's run then passed it (45 of 45). The tick that finished the search also founded the outpost (R-O57). Fixed with
  Phase 5a part 2: `core/OutpostSites.tick` founds on the next tick, measured apart (`OutpostSites.worstFoundNanos()`),
  and the GameTest holds search ticks below 2 ms x `RunnerSpeed.factor` and the founding tick below 10 ms x factor.
  Earlier measurements with the founding counted in: 1.611 ms (PR #95, run 47896103969) and 1.493 ms (PR #103, run
  47903234232). With the fix, PR #105's run 47940814590 (green, 49 of 49 GameTests) measured a worst search tick of
  0.215 ms and a founding tick of 1.095 ms. Design 11.6.
- **R-O62 A moved citizen is a new citizen.** The citizen-move fallback of ground-truth section 7 makes a new citizen in
  the home colony: name, gender, skills, saturation, inventory, child flag and captive mark go with it; job, home,
  happiness history and Colony Relations' relationships (kept by citizen) do not. What else MineColonies would carry
  over is `UNVERIFIED`; an in-game check. Design 9.6.
- **R-O63 REMOVE mode is not GameTested.** In REMOVE mode the hut inventories drop as item entities, which vanilla
  removes after 6,000 ticks (5 minutes) unless picked up. Design 9.3, 9.6.
- **R-O64 The AI's choice to besiege is unit-tested only.** The GameTest fixes the AI's siege roll (u = 0) and calls
  `besiegeOutpost` directly; the choice inside `Wars.engage` (AI ahead, no joint project) is covered by the pure test
  only. Design 9.6.
- **R-O65 An AI faction runs a former player outpost.** An AI faction that holds a former player outpost runs it as one
  of its real towns (TownKeeper, Provisioner, build planner over huts a player built); behaviour beyond the hand-over is
  not tested in game. Design 9.6.
- **R-O66 The player's charter is paid in emerald items.** The "Charter" button takes 100 emerald items from the
  player's inventory, not from Economy's player treasury. When Economy offers player payments by treasury this may
  move, as the founding and wall fees may (D-O25). Design 9.7.
- **R-O67 MineColonies still shows the FakePlayer as owner.** MineColonies' own Town Hall still names the faction's
  FakePlayer as owner of a chartered player settlement (D-O101); the Sovereign manages it as an Officer. An in-game
  check (design 18.1). Design 9.7.
- **R-O68 A pending "Abandon" is forgotten at a restart.** The waits for "Confirm" are held in memory per player
  (`GovernmentService.pendingAbandon`), with no save data, so a server restart forgets a pending "Abandon" and the
  player presses it again. Design 9.7. **Resolved 2026-12-08** (single-player audit SP-4): the pending "Abandon" is saved
  in `WorldState.pending.abandons` (`docs/factions/single-player.md`).
- **R-O69 "By water" is a game simplification.** For a coastal form (longphort, port of call) "by water" is any sampled
  river, lake or ocean chunk within 3 chunks of the site (the terrain rules of the territory module), not the sea alone.
  The quotes read say longphorts were bases where warships were protected (O7, O8) and that Modon was a port on the
  routes to the East (O10); they do not say how far from water a post may stand, so "within 3 chunks" is a game
  number. Design 11.3.
- **R-O70 Codex rows and form huts unseen in game.** The codex rows and the form huts (a temple in a Military Order
  outpost, a market in a Merchant Republic outpost) are unseen in game; an in-game check for Scott (design 18.1, check
  13). The AI plans a temple in an outpost only where `Temples.plannable` allows it, and no AI building profile plans a
  market, so AI Merchant Republic outposts never build one (only players' do). Design 12.1, 13.
- **R-O71 The new wall shapes are unseen in game.** A three-block-thick wall (the palanka, the Inca wall) fills rows 1
  to 3 of its 5 x 5 cell, so each face is one block closer to the neighbouring cells than a one-block wall's; the
  planner's one-cell margin (design 7.2, D-O41) still lies between the wall's cells and the buildings. Gates are 3
  blocks wide and at least 2 high in every shape. An in-game check for Scott (design 18.1, check 14). Design 7.6, 12.2.
- **R-O72 A legacy record is assumed to be in its culture's style.** A standing wall saved before Phase 5b part 2 (no
  `wallStyle`) is pinned to its culture's style (D-O105); if its faction's culture changed since, the pin picks the new culture's
  style, and the next check then counts pieces as damaged. Unlikely: Scott's PC has 0.36.0 (no outposts), so no legacy
  outpost wall exists there. Design 7.6.
- **R-O73 AI factions charter most outposts within about 10 days.** In the default soak 27 outposts were founded and 17
  chartered (15 while the capitals were provisioned, days 1-90; 2 later); the days held before the charter sum 170 over
  17 charters = 10.0 days on average, right at `charterDays` 10. The AI charter rule (D-O95, Phase 5a part 1) charters
  as soon as the outpost has a road, 10 days held and 2 x 100 emeralds. So few AI outposts stay outposts (most standing
  at once: 6; 15 with charters off). Balance question for Scott: keep it (default kept), or make AI charters rarer (for
  example only when the outpost has grown, or a longer hold). Not changed in Phase 5b part 3. Design 9.4, 18.2.
- **R-O74 The outposts' threat term is small in play.** Measured for the offense half only (the soak runs `ThreatDay`
  without the territory proximity view, so the proximity half of design 10.2 is not in these numbers): with charters
  on, pressing pairs appear only on days 140-160 (2 pairs, +0.005 each; one pair a threat level higher on days 140 and
  150); with charters off, 1 to 5 pairs pressed from day 70 on, mean +0.005 to +0.007, max +0.01, and one pair a threat
  level higher on day 150. This matches design 10.2's worked example (4 outposts raise threat by 0.045 with both
  halves; the offense half per outpost is 0.20 x 0.10 x 1/4 = 0.005). Intended small; flagged. Design 10.2, 18.2.

## `UNVERIFIED` items

| Item | Fallback | Where |
|---|---|---|
| English text of MineColonies' "no permission" message | show "n of 3" in Colony Nations' own UI | design 5.2 |
| How a player's hub Town Hall gets into a colony created in code | paste a level-0 hut, or the player's build tool; Phase 1b part 2 GameTest | design 3.5, R-O13 (2026-12-07, Phase 1b part 2: path (a) built, GameTest CI pending) |
| Stopping an upgrade past a level cap; reading a work order's target level | remove the work order; else advice only | design 5.5, R-O11 (2026-12-07, Phase 1b part 2: resolved, `IWorkOrder#getTargetLevel`) |
| Moving a citizen between colonies | remove, re-create with the same name, move the inventory | design 3.5, 6, 9.3, 9.6, D-O36, R-O62 |
| In-game effect of trimming claims | not needed: claims are not trimmed (D-O1) | D-O1, R-O2 |
| Client rendering of a pack generated at runtime | one shipped blueprint set per style | D-O14, R-O12 |
| Palette Swap's data format | not used | D-O14 |
| Whether a decoration work order skips blocks already in place (repair) | re-queue the whole segment | R-O6, R-O42 (2026-12-07, Phase 2b part 3b: repair built; the in-game check list asks Scott to watch it, design 18.1) |
| `colonyfreight` API for cross-colony freight | abstract supply | D-O16 |
| MineColonies removing long-inactive colonies | none needed unless it exists | R-O15 |
| Whitelist ids for the Trading Post, missionary building, Logistics Depot | entries off until the modules exist | design 5.4 |
| Historical: Jarldom ship camp in Norway and Iceland; Old Kingdom wall material; S1 "commandery" wording | labeled transplant, generic style, form cites O1 | design 12.3, R-O17 |

## Questions for Scott

1. D-O8 whether a Builder's Hut is exempt from the 3-hut cap.
2. D-O23 whether Shogunate outposts should be limited because of the one-castle rule.
3. D-O29 whether existing outposts should keep their caps or grow as settlements while `outposts.enabled` is off
   (default kept: they stay outposts with their caps).
4. D-O33 whether to allow one residence per outpost, counting toward the 3-hut cap (default kept: no residence, staff
   live without a bed).
5. D-O101 whether a chartered player outpost's colony should stay owned by the faction's FakePlayer (default kept) or
   go to the Sovereign, who would then own two colonies.
6. R-O73 whether AI factions should keep chartering an outpost as soon as it has a road, 10 days held and 2 x 100
   emeralds (the AI charter rule D-O95, default kept), or charter more rarely (for example only when the outpost has
   grown, or after a longer hold).

None blocks the completion of spec 05.
