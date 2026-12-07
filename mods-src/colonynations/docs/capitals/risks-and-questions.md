# Capitals (spec 08): Risks, decisions and open questions

Phase 0, 2026-12-07. Spec 00 Rule 11: every `UNVERIFIED` item and open design question is listed here; open decisions
use the spec's stated default and are flagged. Scott granted full permission for specs 00-08 (2026-12-06), so the
defaults below are being built; each question for Scott says what changes if he answers otherwise.

Related: [design.md](design.md), [ground-truth.md](ground-truth.md) (GT), [historical-basis.md](historical-basis.md)
(HB 21), [roadmap.md](roadmap.md).

---

## Decisions (D-C)

"Default" = the spec's stated default, kept and flagged. "Reading" = how this design reads an unclear spec line.
"Correction" = Rule 1 or ground truth forced a change from the spec's wording.

| Id | Decision | Kind | Where |
|---|---|---|---|
| D-C1 | Core slots apply to capitals only; City-tier settlements get none (`capitals.citySlots` 0). Alternative: 1 slot per City (Q-C1) | Default | design 7.1 |
| D-C2 | No voluntary relocation. Labeled simplification: Ottoman, Teutonic and Kaanul seats moved without being lost (HB 21.13, 21.12, 21.9). Alternative: a costly reform (Q-C2) | Default | design 4.1 |
| D-C3 | Outposts become capitals only when no full settlement remains. Already built by Outposts (D-O19); spec 08 adds nothing | Default | design 4.3 |
| D-C4 | No settlements left destroys the faction (`Factions.end`). Alternative: a government in exile (Q-C3) | Default | design 4.6 |
| D-C5 | Captured core buildings: the captor uses them if its government unlocks the type; otherwise they are disabled. "Ruins" is read as disabled: no block is removed (Rule 6) | Default + reading | design 7.7 |
| D-C6 | A player colony never changes MineColonies ownership. Capture moves capital status and the faction record only; AI settlements change only their faction record. Owner change is invasive and `UNVERIFIED` | Reading | design 4.2 |
| D-C7 | The generator is built before the core-building content, because the spec's "pre-generated, hand-reviewed" blueprints need it. Reviews are batched per phase, using the preview command | Reading | roadmap |
| D-C8 | Transfer order: tier, population, `Settlement.connectivity` (last measured), `CapitalPath` cost among tied candidates (straight-line fallback), founding day, id. Player settlements' tier and population are synced daily from `IColony` | Reading | design 4.3 |
| D-C9 | Founding invariant: a joiner's tier, population and building count are capped at the capital's, at join time. "At world generation" is read as "when the faction is founded": there is no world-generation step (GT 10). Existing worlds are not changed (Q-C5) | Reading | design 3.1 |
| D-C10 | Capital-loss shock: L -15, S -10 times a band per government (low 0.5, normal 1, high 1.5, severe 2; game balance), the bands read from HB 21.14. The Sapa "severe" is a labeled partial reading (ruler's capture, civil war, epidemic) | Reading | design 4.4 |
| D-C11 | Embassy corrected to **Envoy Hall**: no model kept resident foreign embassies at its seat (Venice/Milan in the 1450s is a partial exception). The documented function, receiving envoys, is kept. Polis's Palace is the council's seat (no palace, no ruler) | Correction | design 6.1 |
| D-C12 | Exchange becomes storehouse administration for redistribution and ration economies (sapa_empire, pharaonic_throne). A no-coin model's Treasury is a treasure house or storehouse with no coin claim. Holy Lordship keeps a market Exchange (marketplaces without coin); Clan Chiefdom's Exchange is partial | Correction | design 6.1 |
| D-C13 | Final unlock table: 5-7 per government, corrected against HB 21 (3 dropped or replaced, 12 added, 4 forms or names corrected) | Correction | design 7.2 |
| D-C14 | Package mapping: spec `core` -> `capital/building/`; spec `gen` -> `capital/gen/` plus offline `tools/capitalgen/`; server `core/CapitalService`; `CapitalChangedEvent` kept | Reading | design 1.2 |
| D-C15 | Hut technology: own `AbstractBlockHut` subclasses with `canPlaceAt` (capital-only, slots, one of each), build-tool greying through `getRequirements`, `requestUpgrade` refusal, a take-down safety net, a minimal AI for every job, the `BED` module on housing huts, the addon's own uniquely named packs | Reading of GT | design 6.3, 8.2 |
| D-C16 | The higher player population cap is housing on the Palace and Envoy Hall (`LivingBuildingModule`), not a patch; the global 250 cap still applies | Reading of GT | design 5.2 |
| D-C17 | Offline generator first (Python, deterministic, CI-checked); runtime Java port last (Phase 7); fallback to the default theme's blueprint | Reading | design 8.1 |
| D-C18 | Mitma (the one institution in the audit waiting on 08) is built in Phase 2 with its documented costs and exits, citing `basis-sapa_empire` or HB 21 | Built (Phase 2 part 2): moves only, nobody returns (S4 3.1) | design 15.4 |
| D-C19 | `cede_settlement` and `capture_capital`: Capitals makes `capture_capital` available and extends `cede_settlement` to full AI settlements; Outposts Phase 5a uses `cede_settlement` for outposts. Whoever gets there first builds the shared part, after messaging the other thread | Agreed rule | design 13 |
| D-C20 | Where a model had no fixed capital (Angevin itinerant court; Viking-Age Norway; Iceland; Gaelic Ireland), the game's one capital is read as "the chief seat", a labeled departure | Correction (labeled) | design 4.1, HB 21 |
| D-C21 | Archetypes are keyed by government (the historical model), not by the five invented cultures; materials come from the style pack (the Outposts precedent, HB 18) | Reading | design 8.1 |
| D-C22 | The Great Temple's building class extends the Religion module's temple building and uses its clergy job, so its clergy count for devotion; Capitals reads religion only through `INationsApi` (agreed with the Religion thread, 2026-12-07) | Agreed | design 7.1, 13 |
| D-C23 | Leader capture is abstract: losing the capital by capture (or the leader leaving) counts as the leader captured and runs succession; destruction or abandonment moves the leader. No leader entity, no leader death | Reading | design 4.2, 4.4 |
| D-C24 | Capital status does not return by itself when a lost capital is liberated (`capitals.liberationReturns` false). Alternative in Q-C6 | Reading | design 4.2 |
| D-C25 | Loss cause `LEFT` (not `CAPTURED`) when the old capital is now held by a player faction its owner belongs to: leaving, joining another faction and grouping are membership moves, not captures, so they never run succession | Reading | design 15.1 |
| D-C26 | The shock band's citation anchor is `basis-capitals-shock` (HB 21.14) plus that government's C ids, or the government's own `basis-<gov> S<n>`; the validator checks the band against the HB 21.14 row | Reading | design 15.1 |
| D-C27 | The player's capital choice lives in the own faction's Settlements tab of the Faction panel until the Core Buildings window exists (Phase 5); the actions are the panel's `cap:` strings, checked again on the server | Reading | design 15.2 |
| D-C28 | What justifies `capture_capital`: the casus belli `claim` (source `settlement_lost`, Outposts Phase 5a) and also no casus belli at all, as a war of conquest at the usual price of a war without one (`Wars.NO_CB_GOALS`). Scott chose "Also as a war of conquest" on a decision card on 2026-12-07 (the other options were claim only, the built default, and also after a broken treaty). Consequence he accepted: wars between AI factions become more frequent and larger | Decided by Scott (2026-12-07) | design 15.3 |
| D-C29 | What a cession moves: only the faction record of one settlement, between AI factions, never a materialized or materializing colony, never the loser's last settlement, outposts only when Outposts allows it; the captured capital first, else the current one; an ultimatum for a capital cedes it at once | Reading | design 15.3 |
| D-C30 | How mitma reads S4 in the game: a quarter of a gained simulated town per conquest (S4 gives a quarter to a third of the Andean population in all), out to the same climate (any when none shares it), farthest first, as many in from the most populous towns, each donor keeping 5; the documented aims have no rule | Reading | design 15.4 |
| D-C31 | How a pack's blocks get their roles (palette step 1): by name for window, door and light; roof = top block of a column more than two layers above the lowest solid layer plus stairs and slabs up to two below it; foundation = lowest solid layer; shell = next to the outside air of its layer (frame, trim, wall); floor = inside solid block with space above; decoration the rest. A game reading of 8.2 step 1, not a MineColonies rule | Reading | design 15.5 |
| D-C32 | Palettes are committed data read once from the pinned packs (only block names and counts), checked in CI against the jar the build downloads; the generator never needs the jar | Reading | design 15.5 |
| D-C33 | Generated capital buildings use no Domum Ornamentum blocks for now: their `textureData` is not modelled, and a wrong one shows missing textures | Reading | design 15.6 |
| D-C34 | Every block state the generator writes uses a `minecraft:` or `minecolonies:` block that MineColonies 1.1.1420's own blueprints use, with the same property names (`palettes/attested.json`, checked against the jar in CI); no other block | Reading | design 15.6 |
| D-C35 | A government gets its own building form only where HB 21 describes the building (cited ids, checked by a self-test); otherwise the hut's neutral `default`, and its note says so | Reading | design 15.6 |
| D-C36 | Shipping the capital packs, the preview command and the paste GameTest move from Phase 3 to Phase 4, with the hut blocks they need; Phase 3 checks every blueprint offline in CI | Reading | design 15.6, roadmap |
| D-C37 | Phase 4 in three parts: 1 registration, placement rule, take-down net, packs, preview, GameTests; 2 effects of 6.1, housing (living and bed modules), per-government names, upkeep; 3 the player Treasury with spec 06. Housing waits for part 2 because a building that both employs and houses (a worker module and a living module) is not used by any MineColonies hut at 1.1.1420 and needs its own GameTest | Reading | design 15.7, roadmap |
| D-C38 | Who may place a capital hut: any member of the player faction, at any rank, in the faction's current capital, one of each; MineColonies' own `PLACE_HUTS` permission applies first. Upgrades need only the capital rule | Reading | design 15.7 |
| D-C39 | The take-down net judges a capital hut only when it is added; huts standing when a capital moves stay (design 4.5) and are refused upgrades there; with the huts switched off nothing is taken down | Reading | design 15.7 |
| D-C40 | The jobs' skills, stock models, hut block models, recipes and generic names are game choices with no historical claim | Reading | design 15.7 |
| D-C41 | Hand placement needs no `getStateForPlacement` override: a survival right-click placement goes through `canPlaceAt` (MineColonies `EventHandler.java:582`, `:638`); creative ones are caught by the net | Reading (answers GT 6's `UNVERIFIED` item) | design 6.3, 15.7 |
| D-C42 | Build-tool greying uses the capital colony the server last sent (every 200 ticks when it changed); until one arrives nothing is greyed, and the server decides in every case | Reading | design 15.7 |
| D-C43 | No capital hut in an outpost, even one that became the capital (R-C24): refused up front (`outpost`) and taken down by the net. The Outposts hut list has no capital hut, so its own take-down would remove one anyway; whichever take-down runs first removes the building (`AbstractBuilding#destroy` -> `RegisteredStructureManager#removeBuilding`, `AbstractBuilding.java:404`, `RegisteredStructureManager.java:618`), the other then finds no building, so one hut item comes back (raised by the Outposts thread) | Reading | design 15.7 |
| D-C44 | Phase 4 part 2 builds only the effects that act on the government (Palace, Envoy Hall, Luxury Workshop happiness, Feast Hall festival). Treasury and Exchange effects, luxury goods, the player Treasury (6.4) go to part 3 with spec 06; housing, per-government names and the review after. Treasury and Exchange have no upkeep until their effects exist | Reading (split) | design 15.9 |
| D-C45 | Staffing share s reads the hut's worker module (`getAssignedCitizen().size()`, MineColonies `AbstractAssignedCitizenModule.java:91`) over `CapitalHuts.workers(hut, level)` at dawn; a placed but unbuilt hut (level 0) gives nothing | Reading | design 6.2, 15.9 |
| D-C46 | Upkeep is shown on the Government page but not charged, and no day counts as unpaid, until spec 06 gives player factions an emerald treasury (Economy Phase 1b); charging then goes through `Treasury.upkeep`. Retired by D-C55 in Phase 4 part 3 | Reading (Rule 9 cost deferred, labeled) | design 15.9 |
| D-C47 | "Capital happiness + 0.1 x L x s" is a MineColonies happiness modifier on the capital's citizens, weight 1, factor 1 + 0.1 x L x s. MineColonies averages the factors of all non-neutral modifiers by weight and multiplies by 10 (`CitizenHappinessHandler.java:139-156`), so this is not a flat + 0.1 x L x s on the 0-10 score; its pull depends on the citizen's other modifiers | Reading | design 15.9 |
| D-C48 | The festival is held by a player (Sovereign or Lord) from the Government page, not automatically, and its food (10 x L items) comes from the capital's warehouses; refused when they hold less | Reading (spec gives the rhythm and cost, not the trigger) | design 15.9 |
| D-C49 | "Envoys arrive 10% x L x s sooner" = travel days x (1 - 0.1 x L x s), capped at half, rounded up, at least 1 day; only for envoys sent from the capital | Reading | design 15.9 |
| D-C50 | A level-5 Palace's extra policy slot belongs to the building, not to the day's staffing, so a policy is never dropped for one unstaffed day; it goes when the Palace or the module goes | Reading | design 15.9 |
| D-C51 | The Palace's and Envoy Hall's housing is MineColonies' living module (with `getModuleMax` = 2 x L or L) plus the `BED` module in the same building as the worker module, the living module listed first so the sleep AI finds residents' beds (`EntityAISleep.java:167`) | Reading (ground truth) | design 15.10 |
| D-C52 | Per-government hut names: a culture name only where the HB 21 capital-hut row names the institution, building type or office in a quote or bold term tied to a source; type terms before place names; nothing translated by us; otherwise the generic name (28 of 78 named). The generator checks each name's quoted text is still in the historical basis | Reading (Rule 1) | design 15.11 |
| D-C53 | Four supportable names left generic: Mining Free Town Palace ("town hall" clashes with MineColonies' Town Hall hut), Shogunate Feast Hall (Hama Goten not shown as a feasting place), Merchant Republic Treasury (offices undated), Holy Lordship Palace (popol nah contested) | Reading | design 15.11 |
| D-C54 | A player faction's emeralds are those in its capital Treasury's registered racks once the Treasury is at level 1 or more (never the hut block's own inventory); before that, the warehouse as in spec 06. The Treasury keeps emeralds against courier pickups | Reading of spec 06 2.5 and design 6.4 (agreed with the Economy thread) | design 15.12 |
| D-C55 | Capital hut upkeep is a due (`Treasury.upkeep`, category upkeep) charged once a day while the Emerald Economy is on; "an unpaid day counts s = 0" reads as: every hut works at s = 0 while the faction's upkeep due has been owed for more than `capitals.hutUpkeepGraceDays` (7) days, because a player pays dues by hand | Reading (player dues are paid by action; game balance for the grace) | design 6.2, 15.12 |
| D-C56 | The Treasury's tax and the Exchange's trade, price-drift and storehouse numbers go into `GovState.capital` for the Emerald Economy's taxes (4a), prices (2b) and storehouses (4b); until one is read the Exchange costs no upkeep and the Treasury's upkeep pays for holding the treasury | Reading (spec 06 mechanics not built yet) | design 15.12 |
| D-C57 | Luxury goods are units of Colony Nations' existing luxury trade goods (book, cake, honey bottle, pumpkin pie), taking turns, 16 items a unit, put in the workshop's racks only while loaded; units wait up to 7 days of output | Reading (labeled departure: generic goods, not the culture's crafts, R-C55) | design 15.12 |
| D-C58 | Phase 5 split: part 1 = data, rules, the AI side, effects, Balance of Power inputs, pilgrimage destination, event, command; part 2 = the player's 15 huts, the Core Buildings window and payload, demolition from it, the Great Temple's building on Religion's temple, GameTest 7 | Reading (scope) | design 15.13 |
| D-C59 | The unlocks are copied from HB 21's tables row by row and checked against them by the generator; ADDED rows keep their verdict, CORRECTED ones are `corrected`; the codex note is the row's "culture name and form" cell; culture display names for core buildings wait for Phase 6's codex text | Reading | design 15.13 |
| D-C60 | AI review: one action per review (build, else raise one level, else replace); an AI capital staffs its buildings fully (s = 1); levels limited by funds only | Reading (game balance) | design 15.13 |
| D-C61 | Effects that act now: Legitimacy and Stability targets, Influence, envoy haste, war strength (`Wars.factor`), council seat effectiveness (`Ministries.e`), the capital's upkeep cut, and in simulated towns defence, outputs and the calendar; the rest are `GovState.capital` keys for the Emerald Economy and later phases. Upkeep is charged for every building, since each one's Balance of Power input acts | Reading | design 15.13, R-C58 |
| D-C62 | A captor that unlocks a type pays the held building's upkeep and gets its effects; a builder whose government no longer unlocks a type keeps the building in its slot, disabled, until replaced | Reading | design 15.13 |
| D-C63 | The Great Temple's pilgrimage destination (weight 2) is registered in part 1 for every Great Temple at work, AI ones included | Agreed with Religion (2026-12-07) | design 15.13 |
| D-C64 | Phase 5 part 2 split: the huts, placement, slots, fees, removal and GameTest 7 now; the Core Buildings window, payload and "Demolish" button in part 3. A player's faction pays fees (f x L per level reached) and the replacement cost as dues, never from items, and its funds are not checked before placing (as the huts' upkeep, agreed with Economy) | Reading / agreement | design 15.14 |
| D-C65 | A core hut removed before it reached level 1 frees its slot at once, with no cooldown and no replacement cost (a misplaced hut block is not a demolition; Rule 9 applies to a building that gave benefits) | Reading | design 15.14 |
| D-C66 | The Core Buildings window of 9.2 is a page of the Faction panel (reached from the capital's crown row; no tab button, the bar has six tabs since Economy 2a) plus a read-only tab on the Palace and every core hut, both from server-built rows; no new payload or BlockUI window | Reading (UI) | design 15.15 |
| D-C67 | Only the Sovereign of a player faction may demolish a core building (as only the Sovereign chooses the capital, 3.2) | Reading | design 15.15 |
| D-C68 | "Demolish" takes two presses (ask, then Confirm on the next page) and names the building type, so a stale page or a stray click never takes a building down | Reading (UI safety) | design 15.15 |
| D-C69 | Demolishing removes the hut block and the building and gives the hut item back; the structure's other blocks stay (Rule 6: no block removed beyond the hut); its levels are lost | Reading | design 15.15 |

---

## Questions for Scott (defaults kept; flagged, not blocking)

| Id | Question | Default being built | If answered otherwise |
|---|---|---|---|
| Q-C1 | Should City-tier settlements also get 1 core slot? | No (capitals only) | config `capitals.citySlots` 1, and the slot rules apply per City |
| Q-C2 | Should a faction be able to move its capital voluntarily through a costly reform? | No | a reform with cost and cooldown, citing the documented seat moves |
| Q-C3 | When the last settlement is lost, destroy the faction or keep a government in exile that can retake a settlement? | Destroy | an exile state on the faction record and a retake war goal |
| Q-C4 | Which three style packs ship hand-reviewed capital blueprints? | Medieval Oak, Nordic Spruce, Minecolonies Original (the last is every culture's fallback) | the generator runs the chosen packs instead; the rest still generate at runtime |
| Q-C5 | Leave existing capitals in the TEST world as they are (no retroactive tier fix)? | Yes, new joiners only | a one-time `refresh` that lowers joiners above their capital |
| Q-C6 | Should a capital lost by capture regain its status if liberated in the same war? | No | config `capitals.liberationReturns` true |
| Q-C7 | Is "Envoy Hall" acceptable as the corrected Embassy (per-government names from HB 21)? | Yes | another name; the function stays |
| Q-C8 | About 315 blueprints (6 huts and 15 core buildings, 5 levels, 3 packs) need review. Review per phase in a test world with the preview command? | Yes, in batches per phase | a smaller first set (for example levels 1-3 first) |

---

## Risks (R-C)

### From the ground truth (MineColonies, Structurize, Domum Ornamentum)

| Id | Risk | Mitigation |
|---|---|---|
| R-C1 | Creative players bypass `canPlaceAt` (survival path with creative, and creative shift-click); MineColonies' own Town Hall rule has the same hole | `getStateForPlacement` refusal and the one-tick take-down after `BuildingAddedModEvent` |
| R-C2 | Huts nested inside a pasted or built blueprint register without `canPlaceAt` and become children sharing the parent's pack and level limits | each capital hut is its own blueprint; no nested capital huts |
| R-C3 | A living hut without the `BED` module crashes sleeping citizens (`EntityAISleep:166`) | Built in Phase 4 part 4: Palace and Envoy Hall carry `CapitalLivingModule` with `BED` (design 15.10); the GameTest checks both modules on a pasted Envoy Hall |
| R-C4 | Blueprint pitfalls: the level is the last character; all digits in the name join into the level; `primary_offset` needed for multi-anchor files; a missing `mcversion` runs the 1.12 fixers; a missing mandatory list throws. The 1.21.1 data version value is `UNVERIFIED` here | names without other digits; the generator always writes every list; read the data version from the pinned game jar in Phase 3. Phase 3 part 1: 3955, from MineColonies 1.1.1420's own blueprints (`mcversion`, tag `v1.21.1-1.1.1420`) and the Minecraft Wiki "Data version" list for 1.21.1; the game jar itself was not read (the sandbox cannot download it) |
| R-C5 | A pack named like an existing style replaces it entirely | unique names "Colony Nations Capitals: <Theme>" |
| R-C6 | A missing level file silently drops upgrades (button disappears, builder orders dropped) | CI check: levels 1-5 for every hut in every shipped pack |
| R-C7 | A level-N hut needs a builder of level N or higher (or 5); AI capitals need a level-5 builder for level 5 | AI build plan raises the builder first; documented for players |
| R-C8 | A hand-placed hut keeps an empty path and `WorkOrderBuilding.create` would throw on upgrade (`UNVERIFIED` in game); whether `getStateForPlacement` returning null refuses hand placement is `UNVERIFIED` | refuse hand placement; a GameTest in Phase 4 |
| R-C9 | Core MineColonies classes are used (`AbstractJob`, `AbstractEntityAIInteract`, `WorkerBuildingModule`, `LivingBuildingModule`, ...): a MineColonies bump breaks the build | CI compiles against the pinned jar, so it fails at build time, not in game |
| R-C10 | Jobs and buildings registries are synced: client and server need the same addon | single player; noted for any server |
| R-C11 | `getRequirements` names the hut with key `block.minecolonies.<hutName>` (cosmetic) | add those keys to the lang file |
| R-C12 | In-game listing and placing of a jar pack generated offline is `UNVERIFIED` (Colony Freight's generated packs were never checked in game either) | Phase 4 part 1: GameTests load all 390 and paste one whole (design 15.7); listing in the build tool still for Scott's check (15.8); fallback: Scott scans level 1 once and the generator adds the per-level differences |
| R-C13 | Removing the addon loses the huts' own inventories and hut blocks (vanilla handling of unknown blocks `UNVERIFIED`); MineColonies logs and skips unknown buildings and the colony loads | capital huts keep valuables (the Treasury's emeralds) in racks, which keep their items; uninstall notes |
| R-C14 | The build tool cannot hide a hut per colony; the spec wants capital-only huts to appear only inside the capital | greyed out with the reason outside the capital (labeled departure from spec 5) |
| R-C15 | Racks placed by hand later are never registered (only builder or paste placement registers containers) | the generator puts every rack in the blueprint; documented for players |
| R-C16 | Domum Ornamentum: whether tag `v1.21.1-1.0.231` is exactly CurseForge file 7789217, its component ids per block, and how the builder requests a DO item with matching `textureData` are `UNVERIFIED` | the generator uses no Domum Ornamentum blocks until checked; palettes keep them only for display in the extraction report |

### Colony Nations side

| Id | Risk | Mitigation |
|---|---|---|
| R-C17 | No public hook found for effects inside a real colony's MineColonies internals (guard training speed, crop yields) | core-building effects apply to faction values and simulated towns; real-colony effects only when a public hook is found |
| R-C18 | Player settlements are recorded as Hamlets and their population syncs only in war against players, so the transfer order ranks them by distance | Built in Phase 1 part 1: daily tier, population and building sync from `IColony` (D-C8; `capitals.syncPlayerSettlements`). Side effect: territory influence of player factions now follows their real colonies |
| R-C19 | No Xaero waypoint API is used, so "clickable to the new capital" opens the Faction panel, not a map waypoint | as built; a waypoint needs a new decision (Mixin rule) |
| R-C20 | Today capture never moves the capital; Phase 1 makes the capital lost on capture (spec 1.2). For a player faction that only happens in war against players, which is off by default (D-G15) | as specified; Q-C6 covers liberation |
| R-C21 | The spec's strict order means connectivity and cost distance decide only on exact ties of tier and population, which are rare | as specified (spec order); a banded comparison would be a new decision |
| R-C22 | Village and town templates start below their tier's minimum population (8 < 10, 18 < 25) and hold the tier only through hysteresis: a capital can drop a tier after one bad day, and a missing `city` template silently falls back to the hamlet one | `city` template guard built in Phase 1 part 1 (nearest lower tier's template, no new random draw); the capital tier floor is deferred |
| R-C23 | A player faction's government reads the capital colony's Town Hall level and council seats, so a capital change moves the government's footing | the selection window warns; transfer news says so |
| R-C24 | An outpost that becomes capital keeps role `outpost` and never gets the capital bonus | Resolved with the Outposts thread (2026-12-07): no capital-role guard, because `Outposts.refresh` rebuilds the role from the outpost record. An outpost capital stays an outpost and gets no growth bonus; a promotion rule may come later |
| R-C25 | Two different AI "Town Hall levels" exist (from the capital's tier, and from its Town Hall building on the government screen) | Phase 1 part 1: capital rules use the simulated tier (`Settlement.tier`); the government screen's Town Hall level is unchanged |
| R-C26 | `Settlement.buildQueue` and `Settlement.leaderName` are never read; the panel's "Founded on day N" is the faction's founding day | the growth priority is new code; the panel shows the capital's own designation day |
| R-C27 | CI validates the data but never reruns the generators, so generator drift is caught only by review | Capitals' generators get a CI `--check` like Colony Freight's blueprints |
| R-C51 | AI factions' capitals get no hut effects: they are simulated towns with no real buildings (and a materialized AI capital has no capital huts) | accepted for Phase 4; AI governments keep their own numbers. A simulated-hut rule for AI capitals would be a new decision |
| R-C52 | The festival reads only the capital's warehouses: food in racks elsewhere or in citizens' inventories does not count, and a capital without a warehouse cannot hold one | the refusal names the count wanted and the count found; documented on the check list (design 15.8) |
| R-C53 | No MineColonies hut both employs and houses; a later MineColonies version could read a building's FIRST assigned-citizen module somewhere new and pick the worker list for residents, or the reverse | design 15.10 lists every reader at 1.1.1420; the GameTest checks the order on a real building; recheck when the pack updates MineColonies |
| R-C54 | Per-government names show only on Colony Nations' pages: MineColonies' windows, the build tool and the hut items name a building by its type, and a custom name is the player's own rename field | labeled departure from design 6.1's wording; a name per government in MineColonies' windows would need the building's custom name, which the player owns |
| R-C55 | The Luxury Workshop's goods are Colony Nations' generic luxury trade goods, not the per-culture crafts the spec names (fine textiles, jewelry, glassware); mapping each government's documented crafts to Minecraft items would need sources and item choices per government | labeled departure (D-C57); the per-government workshop names (15.11) still name the crafts where HB 21 supports them; a later phase can map crafts to items with sources |
| R-C56 | The upkeep due is one per category, so unpaid upkeep of another kind (any other player upkeep booked as `upkeep`) also idles the capital huts after the grace days | agreed with the Economy thread (use `Category.UPKEEP`); the page names the day it was first owed and points to the Treasury page |
| R-C57 | The keep rule protects the Treasury's emeralds from MineColonies' couriers only; another mod's pipes or a player can still take them, and a Treasury with no registered rack counts 0 | spec 06 2.5 accepts theft ("can be stolen"); the page warns when no rack is registered; a builder registers racks as it builds |
| R-C58 | The Grand Market, Merchant Harbor and Royal Storehouse Complex (and the Treasury and Mint's mint cap, the Relay Hub's caravans, the Arsenal's naval reach, the Garrison's training) give only their Balance of Power input and `GovState.capital` keys until the Emerald Economy and later phases read those keys, but their upkeep is charged | listed on the command and in design 15.13; tell Economy which keys exist; AI scores do not yet see the difference |
| R-C59 | AI core buildings are a new emerald sink (fees, upkeep, replacement) whose balance is unmeasured: the faction soak does not run the capital day | Phase 7 balance soak (roadmap); fees and upkeep are data |
| R-C60 | Until part 2 a player's faction has no way to build core buildings; its records stay empty | Resolved in part 2 (design 15.14) |
| R-C61 | The 15 core huts have no blueprints until Phase 6: a hut can be placed and holds a slot at level 0, but the builder has nothing to build, so a player's core buildings give no effect yet | Phase 6 (roadmap); an unbuilt hut can be picked up for free (D-C65) |
| R-C62 | Placement, binding, the take-down net and removal are checked by GameTest 7 with hand and creative placements only; the build tool's own refusal for core huts and the window are unseen in game | In-game check list for Scott: design 15.16 (part 3) |
| R-C63 | The Core Buildings page and the huts' tab are checked on the server only (GameTest 7 reads the rows and presses the buttons through `FactionPanelService.detail`); how the rows lay out in the panel and the hut window, and the hut tab's button opening the panel, are unseen in game | In-game check list 15.16 steps 3-5 |

### Generator and content

| Id | Risk | Mitigation |
|---|---|---|
| R-C28 | Generated buildings may look plain next to hand-built packs | archetype data per government, Scott's review, the scan-tool fallback (R-C12) |
| R-C29 | The light rule (hostile spawns need block light 0 in 1.18+) is `UNVERIFIED` at 1.21.1 here | confirm in the pinned game source in Phase 3; the generator's light target is configurable. Phase 3 part 1: the Minecraft Wiki "Light" page (read 2026-12-07) says most hostile mobs need "a block light level of 0 to spawn"; the game source was still not read, so `LIGHT_TARGET` stays a parameter (1) |
| R-C30 | Runtime generation must match offline output (Java and Python ports) and stay within the tick budget | shared test vectors; pure steps on a worker thread; main-thread budget 1 ms; profiler numbers in Phase 7 |
| R-C31 | Review load: about 315 blueprints (390 for the six capital huts alone after Phase 3: 26 forms x 3 packs x 5 levels) | batches per phase; preview command; Q-C8 |
| R-C32 | Global `maxcitizenpercolony` (default 250) caps the capital's extra housing | documented |
| R-C46 | Without Domum Ornamentum (D-C33) and with simple shapes, generated huts may look plainer than the packs' own | Scott's review in Phase 4 (Q-C8); D-C33 can be lifted once texture data is modelled |
| R-C47 | Part 1's huts had workers but no effect and no upkeep | Part 2 (design 15.9) gives the Palace, Envoy Hall, Luxury Workshop and Feast Hall their government effects; part 3 (15.12) charges upkeep and gives the Treasury and Exchange their numbers, which wait for the Emerald Economy's taxes, prices and storehouses (D-C56) |
| R-C48 | The build tool's cost line looks up `block.minecolonies.<hut name>`; Colony Nations writes those six keys in its own lang file. A MineColonies hut of the same name would share the key (none at 1.1.1420) | checked names: no MineColonies hut is called palace, envoyhall, treasury, exchange, luxuryworkshop or feasthall at the tag |
| R-C49 | CI stands in for the build tool by calling `AbstractBlockHut#setup` and a creative paste; the survival build tool window and a real builder building a capital hut are not exercised in CI. A hut placed by hand has no blueprint path; how MineColonies upgrades such a hut is `UNVERIFIED` (its own huts share this). A creative paste stores the hut's path without `.blueprint` (MineColonies `HutPlacementHandler.java:73-74` takes the blueprint's file name, which Structurize keeps without the extension, `StructurePacks.java:432`), and MineColonies then logs a missing file while reading the rotation; seen in CI, the building still registers at level 1 with its pack (same for every MineColonies hut pasted that way) | Scott's check list (design 15.8) |
| R-C50 | The three packs add about 2 MB to the jar (390 gzip blueprints) | accepted; the runtime generator (Phase 7) could replace the shipped files later |

### Historical basis

| Id | Risk | Mitigation |
|---|---|---|
| R-C33 | Some HB 21 quotes came through a reader tool that can trim sentences (marked W); some sources are weaker (a master's thesis, the 1911 Britannica, Wikipedia, abstracts) | labeled in the source list; re-check before any quote enters game text |
| R-C34 | HB 21 cells still `UNVERIFIED` (envoy halls and feast halls for several models, some forms and names, the Polis mint building, the Ottoman observatory's 1577 date) | nothing `UNVERIFIED` is unlocked or named in game; the generic name is used |
| R-C35 | The spec's own qullqa source link is a broken domain (`en.wikipedia.com`) | replaced by C197, C199, C200 (HB 21.5) |
| R-C36 | Holy Lordship S3 in the Government appendix is C. D. Cheek (2003), not Fash et al. | flagged in the section 21 stub; corrected at the next edit of that section by its owner |
| R-C37 | Archetypes need a cited form for every government and building pair; HB 21 has forms for palaces and some buildings only | an uncited pair uses the neutral `default` archetype and says so in its codex note (design 8.2) |

### Coordination with other modules

| Id | Risk | Mitigation |
|---|---|---|
| R-C38 | Spec 06 (Treasury, mint, upkeep) and spec 07 (temple building, pilgrimage hook) are being built in parallel threads | touch points named in design 13; message the owning thread before a shared change; Phase 5 reads whatever is on `main` |
| R-C39 | `Factions.nextCapital` carries the Outposts rule (D-O19) | message the Outposts thread before changing it (agreed). Phase 1 part 1 changed it after the Outposts thread agreed (2026-12-07): same signature, outposts still last |
| R-C40 | The crown is a glyph of the addon's own font; `WindowNations.fit` turns a row longer than three lines into plain text, which drops the font and would show an empty box | the crown only in short rows of its own (design 15.2) |
| R-C41 | A clicked news line opens the Faction panel over the chat screen; another mod's screen open at that moment keeps it closed | the panel opens only from no screen or the chat screen; otherwise nothing happens and the player can press the panel key |
| R-C42 | A materialized AI colony's MineColonies owner is its faction's FakePlayer (`FakeOwners`); moving only the faction record would leave the colony owned by the old faction's FakePlayer | such a colony is never ceded (D-C29); a later phase may hand the colony to the new faction's FakePlayer through MineColonies' permissions API, checked in source first |
| R-C43 | An AI siege takes the defender's capital last (`Wars.siegeTarget`), so between AI factions a held capital usually has no free town left to pass to and stays; it passes on mostly after a player's capture or a liberation | accepted; the peace term still cedes the captured capital |
| R-C44 | Mitma can leave a destination with more people than its housing | growth stops there until it falls (`sim/Economy` grows a town only below its housing); nobody is lost. A donor keeps 5, above the abandon threshold of 2 |
| R-C45 | The committed palettes were read from the GitHub source tree at the pinned tag; if the CurseForge jar's blueprints differ, the CI palette step fails | the step prints the jar's palettes; commit those instead |
