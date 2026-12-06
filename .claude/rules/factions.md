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
- Government v2 replaces the 5 current governments (council, merchant_republic, monarchy, theocracy,
  tribal_chiefdom) with 13 historical types, including Sultanate.
- Work in progress: a cloud session ("Build faction government modules") started on 2026-12-06 and opened PR #21
  (Government v2 Phase 0 and 1) from branch `claude/project-thread-y3grm8`, based on `claude/project-thread-y09okx`
  (PR #19), not on `main`. Check PR #21's state before starting Factions work locally, so two sessions don't edit
  the same files. Never force-push or rebase `claude/project-thread-y09okx`.
