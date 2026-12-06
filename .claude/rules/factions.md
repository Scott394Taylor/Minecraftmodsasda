---
paths:
  - "docs/specs/**"
  - "mods-src/colonynations/**"
---

# Factions modules (specs 00 to 08), as of 2026-12-06

- Scott sent the set on 2026-12-06: `docs/specs/factions/00_Shared_Project_Rules.md` plus 01 Government v2,
  02 Factions and Faction Panel, 03 Territory Borders on Xaero's map, 04 Balance of Power, 05 Outposts,
  06 Emerald Economy, 07 Religion, 08 Capital Settlements.
- Precedence: 00 wins over 01-08 when they disagree. Its Rule 1 (historical accuracy: cite sources, label
  `UNVERIFIED`, label simplifications) outranks everything. On its own topic a numbered spec overrides the older
  addon specs in `docs/specs/` (00 lists exactly how).
- Decision: "Factions core" = Colony Nations. The modules are packages inside `mods-src/colonynations`, each one
  switchable in the server config, not separate mods.
- Order: 01 first (Phase 0 historical research + code ground truth, then Phase 1), then 02 to 08 in order.
- Done: Government v2 Phase 0 and 1 (version 0.7.0-government1) is on `main` through PR #23 (merge f488a42). It
  replaced the 5 old governments (council, merchant_republic, monarchy, theocracy, tribal_chiefdom) with 13,
  including Sultanate (save schema 2, a one-way migration: council -> polis, theocracy ->
  ecclesiastical_principality, tribal_chiefdom -> clan_chiefdom), added 16 government traits, 12 leader traits,
  9 climates from NeoForge `c:` biome tags, six council seat jobs (`colonynations:council_<seat>`) as worker
  modules on the Town Hall, and a Government bookmark. Data comes from `tools/textgen/government.py`. Config section
  `government`: `enabled`, `councilJobs`, `councilAutoFill` (false), `playerAnyGovernment` (false).
- Docs: `mods-src/colonynations/docs/government/` (historical-basis, ground-truth, design with all formulas and
  worked examples, risks-and-questions R-G1..R-G11 and D-G1..D-G9, roadmap with phases 0 to 7).
- Next: Government Phase 2 (policies and decrees, Stability and Legitimacy change, succession per type, player
  delegation). R-G2 needs a cited source for Monarchy hereditary succession first. Fix issue #24 (failing
  `toolsandplanting` GameTest) before building on top. Then Government Phases 3-7, then specs 02 to 08.
- No cloud session works on Factions any more. Start new branches from `main`; never reuse
  `claude/project-thread-y09okx`.
