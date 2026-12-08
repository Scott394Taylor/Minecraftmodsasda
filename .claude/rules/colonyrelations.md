---
paths:
  - "mods-src/colonyrelations/**"
  - ".github/workflows/colonyrelations.yml"
---

# Colony Relations (`colonyrelations`) notes, as of 2026-12-06

- Spec: `docs/specs/MineColonies_Relationship_System_Subagent_Prompt.md` (Scott's upload, 2026-12-05), phases 0 to 5.
- Source: `mods-src/colonyrelations`, 0.5.0-unfree on `main` (2026-12-06): Phases 0+1 (PR #10) and 2, 3, 4 (PR #20, merged
  2026-12-06), 0.4.1 keys (PR #28), 0.5.0 romance veto over IMC `romance_veto` for Colony Nations' captives (PR #43, merge 8c75010). CI run 47614313586 on 6b19fe3 was green (67 JUnit tests, GameTests "All 2 required tests passed").
  Reports: `docs/phase-0-report.md` to `docs/phase-4-report.md` (decisions D10-D47, questions Q8-Q18).
- Next: Phase 5 "Content and balance" (dialogue library to target, balance pass, translations, compatibility checks;
  exit: no event fails the balance validator, tick cost < 0.5 ms). Open questions for Scott: `docs/open-questions.md`,
  summarized in `docs/claude/handoff.md`.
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
- GameTest gotchas: the QuietPlayer leader isn't in the player list (since 0.7.0 event windows run out anyway; the
  `ignoreWhenOffline` option is gone). `LifePaths.skip` adds a debt consumed a few hours per second (don't add it every
  tick). A couple with Trust < 30 gets a Marital Dispute, so use realistic stats. Romance >= 20 auto-sets
  Interested. The test server may lack mod translations: don't assert on Component text. MineColonies' child AI
  throws "bound must be positive" in a hut-less test colony (theirs, harmless).
- Data is generated: edit `tools/textgen/*.py` (`phase3.py`, `phase4.py`, `events.py`, `lines.py`,
  `gen_content.py`), not `en_us.json` or the event JSON.
- On the PC: 0.4.0-phase4 (same source as `main`) installed 2026-12-05 after Scott said "swap it" (jar from run 47614313586,
  `colonyrelations-1.21.1-0.4.0-phase4.jar`, 501,357 bytes). Backup `colonyrelations-0.4.0-install-20261205-2247`
  holds the 0.2.0 jar, the server config and the TEST world. Not played on 0.4.0 yet. Never downgrade after a newer
  version has saved the world.
- 0.6.0-faith (2026-12-07, with Colony Nations Religion 5a): `integration/Faiths` reads Colony Nations' IMC
  `citizen_faith`, `faith_affinity`, `rite_officiant` (one provider each, switched off on a throw). Config section
  `faith`: `faithAffinity` (5, 0..15) on the affinity baseline, `clergyRites` (weddings and the grief event's funeral
  name the officiant). IMC receivers must call `event.getIMCStream(Predicate)`: FML's stream removes every message it
  passes (FancyModLoader `InterModComms.QueueFilteringSpliterator#tryAdvance`), so `Vetoes` now filters by method.
  `Effects.Context` has `data` (5-arg constructor kept). Pure tests run locally with a copy of the Colony Nations
  harness that keeps `com.aexm.colonyrelations` imports and puts `src/main/resources` on the classpath (53 tests).
- 0.7.0-singleplayer (2026-12-08, Realm Ledger single-player audit, Scott's "Yes, apply them"; Q-L1 "a slept night is a
  day"): D48 no `officersCanLead`/`ignoreWhenOffline` (owner or Officer rank leads; Colony Nations gives the player
  Officer in faction-held colonies); D49 the colony clock already lives slept hours through (no change, unit test);
  D50 dates saved as colony notes `date|<player>`; D51 Journal key retired, People pages `people/cover`, `social`,
  `family` over IMC `ledger_register` (`integration/LedgerPages`, entities in `LedgerLinks`), `/colonyrelations journal`.
  Report `docs/single-player-report.md`.
