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

## Risks

| Id | Risk | Mitigation / status |
|---|---|---|
| R-T1 | Xaero changes `HighlighterRegistry.end()` or the highlighter classes in a later version | Mixins fail loudly at client start only when that map is installed; re-verify on every Xaero update (Phase 2) |
| R-T2 | Terralith and other modded biomes may lack `c:` tags (`UNVERIFIED`) | Untagged biomes fall back to plains 1.0 plus slope bands, so relief still raises cost; `terrain_costs/` is data and can add tags |
| R-T3 | `ChunkGenerator#getBaseHeight` cost on the pack's real generator is unknown; the GameTest world is superflat | Sampling is time-sliced (16 chunks per check) and cached for good; Phase 5 measures it on a noise world |
| R-T4 | Claims grow when huts are built; territory learns new claims at dawn or when a chunk loads | Up to one in-game day where a fresh claim lies outside its faction's land; dawn refresh forces it inside |
| R-T5 | The footprint cap (40 chunks) could cut a very strong source | Strongest possible source reaches 37.4 chunks (design 3.2); the cap only bounds work |
| R-T6 | Estimated and real heights differ (generator surface vs real ground) | Estimates are refined on load; a change of 4 blocks or more or of rule recomputes the factions covering it at dawn |
| R-T7 | MineColonies 1.1.1420 has no building that marks a port or harbour (`UNVERIFIED`; not checked) | Naval capacity from drive and Seafaring trait (D-T4); Phase 5 revisits |
| R-T8 | Tick cost with many factions | 500 microsecond budget per tick shared by dimensions; GameTest logs slice times; Phase 5 report with 20 factions and 60 settlements |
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
