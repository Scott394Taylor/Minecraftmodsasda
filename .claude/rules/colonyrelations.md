---
paths:
  - "mods-src/colonyrelations/**"
  - ".github/workflows/colonyrelations.yml"
---

# Colony Relations (`colonyrelations`) notes, as of 2026-12-06

- Spec: `docs/specs/MineColonies_Relationship_System_Subagent_Prompt.md` (Scott's upload, 2026-12-05), phases 0 to 5.
- Source: `mods-src/colonyrelations`. `main` has 0.1.1-phase1 (PR #10, Phases 0+1). PR #20 (branch
  `claude/project-thread-k0jkts`, ready for review) adds Phases 2, 3 and 4 as 0.4.0-phase4; CI run 47614313586 on
  6b19fe3 was green (67 JUnit tests, GameTests "All 2 required tests passed"). Reports: `docs/phase-2-report.md` to
  `docs/phase-4-report.md` (decisions D10-D47, questions Q8-Q18). Phase 5 is not started.
- Scott's decisions: own mod (Colony Minds turns its relationship graph off when this mod is loaded). Phase 3:
  "Apply player romance rules to NPC's" = one shared rule set (`core/life/RomanceRules`); citizens need a real ring
  (`ringlessProposals=false`). Phase 4 defaults where the spec has no "Ignore" option are Q16, unanswered.
- Pinned to MineColonies 1.1.1420. Zero Mixins: tabs via `ScreenEvent` + BlockUI loader (citizen bookmark at y 8;
  the Town Hall "Social" bookmark is spaced to fit beside the Colony Trade and Nations bookmarks).
- Verified MineColonies facts:
  - Births: `ReproductionManager` takes `secondParent = firstParent.getPartner()`; `preferMarriedParents` writes
    `setPartner` for spouses.
  - `CitizenData#isRelatedTo` counts the PARTNER as related. Use `core/Kin#related` for family checks (before 0.4.0
    this made citizen marriages undo themselves after the wedding).
  - Death order: `CitizenRemovedModEvent` fires before `removeCivilian`, `CitizenDiedModEvent` after.
- GameTest gotchas: the QuietPlayer leader isn't in the player list, so set `ignoreWhenOffline=true` in tests or
  event windows never time out. `LifePaths.skip` adds a debt consumed a few hours per second (don't add it every
  tick). A couple with Trust < 30 gets a Marital Dispute, so use realistic stats. Romance >= 20 auto-sets
  Interested. The test server may lack mod translations: don't assert on Component text. MineColonies' child AI
  throws "bound must be positive" in a hut-less test colony (theirs, harmless).
- Data is generated: edit `tools/textgen/*.py` (`phase3.py`, `phase4.py`, `events.py`, `lines.py`,
  `gen_content.py`), not `en_us.json` or the event JSON.
- On the PC: 0.4.0-phase4 installed 2026-12-05 after Scott said "swap it" (jar from run 47614313586,
  `colonyrelations-1.21.1-0.4.0-phase4.jar`, 501,357 bytes). Backup `colonyrelations-0.4.0-install-20261205-2247`
  holds the 0.2.0 jar, the server config and the TEST world. Not played on 0.4.0 yet. Never downgrade after a newer
  version has saved the world.
