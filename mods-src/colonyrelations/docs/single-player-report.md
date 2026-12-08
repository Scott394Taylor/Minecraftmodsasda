# Single-player report (0.7.0-singleplayer, 2026-12-08)

Factions spec 09 (the Realm Ledger) audited every module against a single-player rule
(`mods-src/colonynations/docs/ledger/single-player-audit.md`, section 4, row "Colony Relations"; code evidence in
`audit-code-evidence.md` section 3.2; spec wording in `audit-specs-evidence.md` section 4.2). On 2026-12-08 Scott chose
"Yes, apply them" (each module applies its own fixes) and answered Q-L1 "Yes, a slept night is a day". This release
applies the Colony Relations items. It is not Phase 5 ("Content and balance"), which still waits on play.

## What changed

| Item | Change | Where |
|---|---|---|
| SP-2 | `officersCanLead` and `ignoreWhenOffline` are removed. Event response windows count colony-clock hours whoever is online: they stand while the game is paused (an integrated server does not tick) or the colony is inactive, and the deadline is saved with the colony. The player resolves every event (D48). | `events/EventService` (`canLead`; `extendWhileAway`, `deciderOnline`, `leaderOnline` deleted), `config/RelationsConfig` |
| SP-3 | No code change. The colony clock already follows day time hour by hour (`core/life/LifePaths#run`, `LifeClock`), so a slept night is lived through and its day starts at sunrise, the same day number Colony Nations counts (`dayTime / 24000`). A unit test pins it (D49). | `LifeClockTest#aSleptNightIsADayLikeColonyNations` |
| SP-4 | A date in progress is saved with the world as a colony note `date|<player>` and goes on after loading (D50). | `core/romance/Dates`, `DateNote`, `core/ColonyBook#notes` |
| Journal key | The Journal key (Shift + Left Alt) is retired. The Journal, each colony's Social page and the family trees are pages of the Realm Ledger's People chapter, sent over IMC; the Journal window opens with `/colonyrelations journal` (D51). | `integration/LedgerPages`, `integration/LedgerLinks`, `client/ClientKeys`, `command/RelationsCommands` |

## Decisions

- **D48 (SP-2).** Who leads: the colony's owner, or a player of Officer rank. Colony Nations gives the player the
  Officer rank in outposts and other colonies whose owner is the faction's stand-in player, so this is "the player who
  owns the colony or the faction that holds it" (CR-REL-1's wording) without a setting. Personal events stay with their
  own player. The two lines left in an existing `colonyrelations-server.toml` are no longer read by the mod; how NeoForge's
  config correction treats them (dropped or kept) is `UNVERIFIED` and to be checked in the log after install.
- **D49 (SP-3, Q-L1).** Hours skipped by sleep or `/time add` (up to 60 days) are lived through, six per pass, so the
  hourly rolls, daily drift and the noon wedding of those hours happen, a little late. This differs from the
  audit's proposal CR-REL-8 ("skipped, not replayed"), which was written for spec 09's default answer to Q-L1; with
  Scott's answer (a slept night counts) living the hours through is the matching behaviour. `/time set` backwards and
  jumps over 60 days still leave the colony clock standing.
- **D50 (SP-4).** A date is one note string (citizen; start hour; offered and picked topics; spot; place; gift) in its
  colony's save, written when the date starts, a spot or topic is picked or a gift given, and cleared when it ends.
  Sessions are read back the first time dates are used after loading. Whether the citizen was already walking is not
  saved: after a reload the citizen is sent to the spot again. A date whose colony or citizen is gone ends.
- **D51 (Journal key).** People pages: `people/cover` (the Journal, those who need attention first, each line linked
  to the citizen's family page; then the player's colonies, each linked to its Social page), `people/social/<colony>`
  (the Social page; Resolve and Adopt are actions, checked again exactly as the Social tab's buttons) and
  `people/family/<colony>~<ref>` (the family tree as a list, each relative linked). Entities are `<id>@<dimension>`
  with o, n and e for the vanilla dimensions (`LedgerLinks`). Without Colony Nations nothing is sent and the Social tab,
  family tree window and `/colonyrelations journal` remain.

## Spec wording (Scott's to decide)

The audit's proposals CR-REL-1 to CR-REL-9 change the text of Scott's spec, so they are not applied to
`docs/specs/`. Behaviour already matches CR-REL-1 (single leader), CR-REL-2 (away is measured by presence in the
colony, `PlayerMarriage`), CR-REL-3 (this release), CR-REL-4 (records survive save and reload), CR-REL-5 (every 20
ticks) and CR-REL-9 (client-only classes). CR-REL-8 would need rewording to D49 after Q-L1.

## Tests

- JUnit: `LedgerLinksTest` (3), `LifeClockTest` (5, one new) and `DateNoteTest` (3) run locally with a JUnit shim:
  11 of 11 pass. The note format lives in the pure class `DateNote`, because MineColonies is not on the JUnit
  classpath (a first version of the test, calling `Dates`, failed on CI with `NoClassDefFoundError`).
- GameTest `EventsGameTests`: no longer turns on `ignoreWhenOffline` (the windows now run out with the test leader
  offline, which is the new rule); builds the three People pages for the leader and checks their links.
- Not GameTested: a date across a real save and reload, and the pages inside Colony Nations' book (Colony Nations'
  `LedgerChaptersGameTests` covers its IMC side).

## Rollback

Install the 0.6.0-faith jar again. Notes `date|...` left in colony saves are ignored by 0.6.0, and the removed
options come back with their defaults.
