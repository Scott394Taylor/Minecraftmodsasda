# Territory and Borders (spec 03): risks, readings and open questions

## Decisions

- **D-T1 Xaero Mixins (decided by Scott, 2026-12-06).** Xaero's maps have no registration call for third-party
  overlays ([ground-truth.md](ground-truth.md) section 1); CLAUDE.md forbids Mixins unless Scott decides. Scott chose
  "Yes, Xaero overlay with 2 Mixins": one client-only Mixin per map (World Map and Minimap) at
  `HighlighterRegistry.end()` HEAD, gated by `requiredMods`, and no other Mixin. Phase 2 builds it.
- **D-T2 Capital as a multiplier (reading).** Spec 2.2 lists "Capital" as a fifth tier of the strength base. Here the
  tier base covers Hamlet to City and the capital multiplies by 1.5 (`territory.capitalBonus`), so a Hamlet capital is
  not stronger than any City. Change by config if Scott prefers a flat capital base.
- **D-T3 Maximum over sources (reading the spec's "maximum or soft sum; justify").** Chosen: maximum. Justification in
  [design.md](design.md) section 3.2 (exact reach bound, one search per faction, many hamlets do not outreach a city).
- **D-T4 Naval capacity sources.** Government expansion drive (Jarldom, Merchant Republic, Polis) or the Seafaring
  government trait. Spec 2.1 also names a port or harbour: waits for R-T7.
- **D-T5 Coasts.** A faction without naval capacity usually holds the first sea chunk off its coast (with S 20 at 11
  chunks, I = 1.36 there) and nothing beyond: a one-chunk coastal strip, not a line on the beach. Spec: "coasts become
  borders"; this is the reading.
- **D-T6 Hysteresis counts evaluations.** Evaluations run at dawn and after any field is recomputed, so on a day with
  many input changes a challenger can pass its 3 evaluations within one day. The spec says "several evaluations";
  counting days instead is a config-free change if play shows flicker.

Open decisions of the spec, defaults kept and flagged:
- **What adjacency also influences** (the author's unfinished sentence): default relations, conflict likelihood,
  trade and religious spread (Phase 4).
- **Visibility mode default:** known factions only (built in Phase 2 with `everything` for admins; `explored` built
  in Phase 3).
- **Do borders restrict anything physically?** Default no: territory never touches MineColonies claims or protection
  (Phase 1 holds to it).
- **Faction colour:** chosen at founding from the id, stepped away from factions within 2,000 blocks (Phase 2,
  [design.md](design.md) section 8.5); players can override colours for themselves.
- **D-T7 Bandwidth figure (spec 03 section 3.4 "state the figure").** 8 KB per second per player in steady state,
  64 KB burst; both are server config. Measured: see the PR and the GameTest log.
- **D-T8 Met, not heard of.** The layer shows factions the player has *met* (`insight` at least `MET`). A faction the
  player has only heard of stays off the map, as it has no card on the Faction panel either.
- **D-T9 Mode "explored" (spec 03 section 3.3 "territory only in chunks you have explored").** Reading: every chunk
  the player has not explored is blank, also for factions they know; a faction they have not met reaches their client
  (name, colour, markers) only once its land is on a chunk they explored. "Explored" = within `exploreRadius` (8)
  chunks of where the player has been, since the server has no record of what a client rendered; a simplification.
  Explored chunks are recorded in every mode ([design.md](design.md) section 9.3).
- **D-T10 Toast rules (spec 03 section 3.5 "toast on crossing a border (config)").** The toast shows on entering a
  faction's land, not on leaving it, and not again for the same faction within 30 seconds of leaving it (client config
  `enteringToastCooldownSeconds`; 0 = every crossing). It names only factions on the player's palette. The
  `FactionEnteredEvent` fires on every crossing for every faction.

- **D-T11 Readings of spec 03 section 4.1 (Phase 4).** (1) "Daily Opinion drift" is one opinion modifier per pair
  that moves each day towards +-20 x pressure, so it is bounded and fades when the border goes; a drift without a bound
  would make every pair of neighbours enemies in time. (2) "Contested chunks generate Border Dispute events" is the
  existing AI incident "border skirmish" between AI factions (which already gives the victim the casus belli
  `border_dispute`), and for a player the existing event "A Line in the Grass", which contested land now makes
  possible. (3) Allies have no disputes; neither do sides at war or in a truce. (4) The side contesting more of the
  other's land is the one pressing. (5) "Citizens crossing per day": no Colony Nations system moves citizens between
  factions, so traffic counts caravans and players; missionaries wait for module 07; traffic is kept in memory only.
  (6) Outpost pressure is in the proximity formula with weight 0.10 and is 0 until module 05.
- **D-T12 Phase 4 defaults (game balance).** Full border 64 chunk edges, fully contested 16 chunks, drift 0.5 a day
  at full pressure towards 20 x pressure, disputes 0.002 per contested chunk a day up to 0.025 (= the chance of any AI
  incident, 1/40), proximity weights 0.35 / 0.25 / 0.30 / 0.10 with capital scale 40, caravan risk cut 0.25, border
  project value 4. All server config ([design.md](design.md) section 10.4).
- **D-T13 Readings of spec 03 section 2.5 modifiers and tier effects (Phase 5).** (1) The goal modifier is the goals'
  own `expansion` factor (spec 02) weighted by 0.3; (2) leader traits: Ambitious +0.1, Cautious -0.1 (game balance,
  no historical claim); (3) Balance of Power is a hook at 1 until module 04; (4) the product is kept within 0.7 to 1.4;
  (5) "founding settlements more or less often" is read as the reach within which, and the number up to which, new
  settlements join the faction (Colony Nations founds where sites are found, not on a timer): high 1.25, moderate 1,
  low (trade) 0.8, low (consolidating) 0.75; (6) "a port or harbour" is the finished `bridge_harbor` joint project
  until a MineColonies building is known to mark one (R-T7). All config under `territory.drive`
  ([design.md](design.md) sections 11.1 and 11.2).
- **D-T14 Borders and war frequency (measured, defaults kept; optional for Scott).** In the 200-day soak (3 seeds, 10
  AI factions) borders raised wars declared from 3 to 5 and hostile pairs at day 200 from 2 to 5, with 26 Border
  Disputes ([design.md](design.md) section 11.5). That is the spec's intent (borders matter) at a modest rate. If play
  shows too many border wars, the levers are `territory.adjacency.disputeChanceMax` (0.025) and `driftCap` (20).
- **D-T15 to D-T19 Expansion border (Scott, 2026-12-08; readings ours).** Scott's rule that a faction settles only
  within 5 x its settlements' borders, at most 15 chunks (outposts 2 x that), growing with every holding. Readings: the border radius is
  the territory Dmax (D-T15); a union of straight-distance circles per dimension, first holding free (D-T16); AI joins
  and player Town Halls alike (D-T17); outposts keep `outposts.maxDistanceChunks` 30 and settlements are capped at 15
  chunks (D-T18, Scott); the faction soak runs with it off (D-T19). Details in [expansion-border.md](expansion-border.md).

## Risks

| Id | Risk | Mitigation / status |
|---|---|---|
| R-T1 | Xaero changes `HighlighterRegistry.end()` or the highlighter classes in a later version | Mixins fail loudly at client start only when that map is installed; re-verify on every Xaero update (Phase 2) |
| R-T2 | Terralith and other modded biomes may lack `c:` tags (`UNVERIFIED`) | Untagged biomes fall back to plains 1.0 plus slope bands, so relief still raises cost; `terrain_costs/` is data and can add tags |
| R-T3 | `ChunkGenerator#getBaseHeight` cost on the pack's real generator is unknown; the GameTest world is superflat | Measured in Phase 5 on the vanilla overworld noise generator: about 5.9 ms per estimate (two `getBaseHeight` calls and the biome), too slow for the server thread (design 11.7). Territory 5.1 estimates on a background thread (design 11.8, R-T25). Samples are cached for good; the pack's Terralith is R-T23 |
| R-T4 | Claims grow when huts are built; territory learns new claims at dawn or when a chunk loads | Up to one in-game day where a fresh claim lies outside its faction's land; dawn refresh forces it inside |
| R-T5 | The footprint cap (40 chunks) could cut a very strong source | Strongest possible source reaches 37.4 chunks (design 3.2); the cap only bounds work |
| R-T6 | Estimated and real heights differ (generator surface vs real ground) | Estimates are refined on load; a change of 4 blocks or more or of rule recomputes the factions covering it at dawn |
| R-T7 | MineColonies 1.1.1420 has no building that marks a port or harbour (`UNVERIFIED`: the MineColonies wiki's front page names none, which is not a full list; the source was not searched) | Naval capacity from drive and Seafaring trait (D-T4), and since Phase 5 from a finished `bridge_harbor` joint project (D-T13) |
| R-T8 | Tick cost with many factions | Measured in Phase 5 (design 11.3): 20 factions and 70 settlements with every field recomputed daily average under 20 us per tick (limit 1,000); cold start 8.3 us per tick; `TerritoryPerfTest` fails above 1 ms. Synthetic sampler; the real generator's sample cost is R-T3/R-T23 |
| R-T9 | Save grows with explored area (terrain cache per sampled chunk) | Only footprint chunks are sampled; GameTest logs the save size |
| R-T10 | Pack's Xaero, FTB Chunks and claim-map addons and their versions | Resolved in Phase 2 from the pack manifest (2026-12-02 snapshot): World Map 1.47.0, Minimap 26.6.0, FTB Chunks 2101.1.24, FTB Chunks x Xaero's Compat 1.4.0; no MineColonies map addon. Re-check after a pack update |
| R-T11 | Xaero's edge order of the five chunk colours (north, east, south, west) is read from one addon's source, not from Xaero | In-game check: a territory's outline must sit on its outer edge; if lines appear inside instead, swap the order in `TerritoryColors.DX/DZ` |
| R-T12 | On Xaero the outline width is Xaero's own and the fill cannot fade with zoom (the highlighter is not told the zoom); settlement markers would need a third Mixin | Both done on the schematic map; Xaero shows fill, outline, stripes and tooltip. Ask Scott before any further Xaero Mixin |
| R-T13 | Draw order against claim layers (FTB Chunks x Xaero's Compat, OPAC) is `UNVERIFIED` | Territory is translucent (30 percent) so claims stay readable either way; in-game check |
| R-T14 | `requiredMods` support in the pack's NeoForge 21.1.268 is `UNVERIFIED` (ground-truth section 1) | Mixin config is client-only and not required; without Xaero the target class never loads and Mixin only logs it |
| R-T15 | A palette change (meeting a faction, a relation step) resends every region in the radius | Bounded by the burst and budget; regions are small (3 to 300 bytes typically) |
| R-T16 | The Minimap's redraw path (`BuiltInHudModules` ... `requestRefresh`) is read from one addon's notes for Minimap 26.6.0, not from Xaero | CI compiles against 26.6.0, so the names exist there; every call is guarded and logged once. In-game check: territory appears on the Minimap within a second of joining and follows a border change |
| R-T17 | Xaero's Minimap "Fair-Play" edition has another mod id (`xaerominimapfair`, `UNVERIFIED`) | The Minimap Mixin applies only with `xaerominimap` (the pack's edition, ground-truth section 1); the World Map layer, toast and schematic map work either way |
| R-T18 | The crossing check runs every 10 ticks, so a player on a fast mount or elytra can skip a narrow strip of land without an event | Acceptable for a toast; mods needing every chunk should listen to their own movement events. The event says the chunk it saw |
| R-T19 | Mode "explored": when the player first comes near an unmet faction's land the palette changes, and every region in the radius is resent | Same bound as R-T15; happens once per newly found faction |
| R-T20 | How border drift and disputes change war frequency (R-G20) | Measured in Phase 5 (design 11.5): wars 3 to 5, hostile pairs 2 to 5 in 3 seeds x 200 days x 10 factions; defaults kept (D-T14); all numbers are config |
| R-T21 | Capital searches use the least chunk cost as A*'s estimate, so a search expands more chunks than needed | Phase 5: the estimate leaves roads out when neither faction has one (1.0 instead of 0.5, still a lower bound) and distances live in a primitive map: 256 to 74 ms a day for 50 searches on the same world; 55 searches 107 ms a day with 20 factions, run at 100 us a tick (design 11.3) |
| R-T23 | The pack's Terralith (with TerraBlender and Lithostitched) replaces the overworld's terrain and biomes; its cost per estimated sample is not measured (the GameTest has vanilla only) | Every sample is cached and saved, so the cost is paid once per chunk, on the terrain thread since 5.1 (design 11.8); a slower generator only makes the cold start take longer. `/colonynations territory stats` shows the terrain thread's chunks and mean time per chunk on Scott's world |
| R-T24 | About one slice in 300 takes over 2 ms in the benchmark; the slow step differs on every run, which fits pauses from outside the engine (garbage collection, JIT, a shared machine), not proven | 99th percentile 0.9 ms; the largest unsliced unit (building the ownership job) is about 0.7 ms; watch the GameTest's slice line |
| R-T25 | The terrain thread (5.1) calls the world generator off the server thread; that the pack's generators accept this is `UNVERIFIED` from source (vanilla does the same from its own worldgen threads) | GameTest: 400 worker estimates equal the server thread's while both run on the same generator at once (design 11.8). Any exception on the thread: that chunk is estimated on the server thread; 8 failures turn the thread off for the session; config `territory.estimateThread` turns it off for good |
| R-T22 | Region-by-region upkeep depends on the ownership pass reporting every region where an owner, contested flag or contested runner-up changed; another writer of the map would leave the counts stale | The map is written only by the ownership pass and the save loader (full count after loading); the GameTest compares the counts kept during a real run with a full count |
| R-T26 | The expansion border's build-tool path takes the Town Hall up after MineColonies placed it (the old block is not restored) | In-game check ([expansion-border.md](expansion-border.md) section 5) |
| R-T27 | With the expansion border's 240 blocks, world-generated AI towns (about one per 1,500-block region) almost never join a faction: nearly every AI town founds its own | Unmeasured in a soak; levers `factions.expansionBorderMaxChunks`, `expansionBorderMultiplier` |
| R-T28 | The Town Hall guard covers MineColonies' hand and build-tool placement only (read at tag v1.21.1-1.1.1420); colony founding itself has no event to refuse | Another mod's placer could bypass it; outposts are checked in `Outposts.check` |
| R-T29 | More, smaller AI factions (R-T27) cost more each day: the events GameTest soak (57 AI towns, 100 days) founded 61 factions with the expansion border against 45 without; on CI the mean day rose from 15.47 to 18.55 ms and the worst from 54.80 to 102.39 ms (6 days over 50 ms; run 47999002092 against main run 47998068913, different runners) | The GameTest soak keeps the world it was measured on (border off while it founds its towns, D-T19); in play the faction count grows with explored land. Levers `factions.expansionBorderMaxChunks`; worth measuring on Scott's world |
