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
- **Visibility mode default:** known factions only (Phase 3).
- **Do borders restrict anything physically?** Default no: territory never touches MineColonies claims or protection
  (Phase 1 holds to it).
- **Faction colour:** factions already have a colour (`Factions.colorFor`, chosen at founding from the id). Collision
  avoidance against nearby factions is Phase 2.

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
| R-T10 | Pack's Xaero, FTB Chunks and claim-map addons and their versions are `UNVERIFIED` | Read the instance's `mods` folder before Phase 2 |
