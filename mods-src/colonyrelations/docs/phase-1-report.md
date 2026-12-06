# Phase 1 report — social core

**Exit criterion:** "two players build friendships that survive a restart."
**Status: code complete, CI green, not yet played.** Scott plays single player, so the in-game check is one player building
friendships with two or more citizens, quitting to the title screen, reloading, and seeing the same values. Records are keyed by
player UUID and citizen id (both stable across restarts, Ground Truth #10), and the save/load round trip is covered by
`RecordAndSaveTest.saveLoadRoundTripJsonAndNbt` (JSON and NBT). A second player is handled by the same code path (records are
per UUID), but **two-player play is UNVERIFIED**.

## What was built

| Spec item | Where |
|---|---|
| Stats (7, ranges per §3), directed records | `api/Stat.java`, `core/RelationshipRecord.java` |
| Tiers (8, computed) | `core/TierRules.java` |
| Traits (12), weighted roll, child inherits one | `api/Trait.java`, `core/TraitRoller.java`, `data/colonyrelations/traits/` |
| Compatibility baseline | `core/Compatibility.java` |
| Memories (12 + permanent) | `RelationshipRecord#remember` |
| Drift (lazy catch-up) | `RelationshipRecord#catchUp` |
| Diminishing gains + trait multipliers | `core/StatMath.java` |
| RomanceGate | `core/RomanceGate.java`, applied in `RelationsService` on every write and read |
| SavedData per colony, schemaVersion, record cap 24 | `data/ColonyRelationsSavedData.java`, `core/ColonyBook.java` |
| Talk, Ask about work, Compliment, Gift; 3/day; server validation | `core/SocialService.java` |
| Gift tastes (datapack) | `content/GiftTaste.java`, `data/colonyrelations/gift_tastes/` |
| Relationships tab: header, tier, bars with hover reasons, locked-action tooltips, circle, shared memories; romance hidden for ineligible citizens and children | `client/WindowCitizenRelations.java`, `assets/colonyrelations/gui/citizen_relations.xml` |
| Dialogue assembly (opener + body + closer, filters, weights 4/2/1, no-repeat 8, low-mood openers) + 185 starter fragments | `content/Dialogue.java`, `tools/textgen/lines.py` |
| Public API v1 (get, modify, state, tier, traits, recordsOf, canRomance) + 2 cancellable events | `api/` |
| Tests | 21 JUnit tests: RomanceGate (every settings combination), stat maths incl. the spec's worked example, tiers, compatibility, drift, memories, record cap, daily actions, save/load round trip |

## Numbers and formulas used

* Gift: base loved +8 / liked +4 / neutral +1 / disliked −4; ×2 for positive gifts at Friend tier or above; ×0.5 for the same item
  within 3 days; ×0.5 if Stubborn; then ×trait multiplier and ×(1 − |s|/100)^0.5. Example: a loved gift to a Warm Friend at
  Affinity 64, first time: 8 × 2 × 1.25 × 0.6 = 12.
* Compliment +3 Affinity, or −2 if Reserved and Familiarity < 30. Talk +2 Familiarity both ways. Ask about work +2 Respect.
* Citizen ↔ citizen (my addition so "their circle" has content in Phase 1): +0.5 Familiarity per minute within 6 blocks
  (0.75 for Adventurous toward guards/diggers), +2 per day for coworkers and housemates, then ×0.75 for Reserved and diminishing
  returns. At 0.5/min a pair standing together reaches Acquaintance (10) in about 20 real minutes, about one in-game day.
* Trait spawn weights (relative odds): Warm, Reserved, Romantic, Practical, Loyal, Cheerful, Gentle 10; Ambitious, Adventurous 9;
  Proud, Stubborn 8; Jealous 6 (total 115). P(Jealous as first trait) = 6/115 ≈ 5%.

## Deviations from the spec

| # | Spec | Done instead | Why |
|---|---|---|---|
| D3 | Affinity drifts 1/day toward baseline | Only on days without contact | Otherwise a friend you visit daily still loses Affinity every day; with 3 actions/day it made friendships feel like upkeep. Easy to switch back. |
| D4 | Loyalty on player→citizen records | Stored on the citizen→player record | Loyalty is the citizen's attitude, like the other stats on that direction. Same data, simpler code. |
| D5 | "Same workplace and both primary skills > 20: +10 baseline" | The skill half is not wired yet (always false) | Reading a job's primary skill needs a core-class call I haven't verified; Phase 2. |
| D6 | Romance gate: adults only | Adults only **and not related** (parents, children, siblings) | Stricter, never looser; MineColonies' own births already avoid related parents. |
| D7 | Records created only once Familiarity > 0 | Any API change on a new pair sets Familiarity to at least 1 | Keeps the rule true when other mods call `modify` first. |
| D8 | NeoForge GameTests | JUnit tests on the pure logic | GameTests would need a full MineColonies colony in the test world; the gate, maths and save format are pure code and fully covered. In-game checks are on Scott's instance. |
| D9 | Dialogue window, Talk via sneak + right-click | Lines appear in the tab and in chat | Dialogue window and keybind are Phase 3 in the roadmap. |

## Not in Phase 1 (by the roadmap)

Courtship, weddings, events, happiness/work-speed effects, Journal, Town Hall Social tab, family tree, player attachment for
the Journal and Reputation profile.

## Fixes after the first playtest

| Version | Problem found in game | Cause | Fix |
|---|---|---|---|
| 0.1.1 | Friendships (and citizens' traits) reset during play | MineColonies posts `CitizenRemovedModEvent` from `EntityCitizen#remove`, so it fires every time a citizen's entity unloads with its chunk, despawns or is replaced, not only when the citizen leaves. We dropped all of that citizen's records each time. Twice the event also came with no colony, which threw a NullPointerException in our handler (caught, logged). | Records are dropped only when MineColonies no longer holds the citizen's data (`getCivilian(id) == null`). Null colonies are ignored. Lost records cannot be recovered from the save. **Correction (Phase 2):** I also wrote here that deaths still counted because MineColonies removes the data before the entity. That was wrong; it removes the entity first, so under 0.1.1 dead citizens' records stayed in the save. 0.2.0 fixes it (see phase-2-report, "Correction to Phase 1"). |
