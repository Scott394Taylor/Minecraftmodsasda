# Single-player mode for Factions core and specs 01 to 05

The Realm Ledger's single-player audit (spec 09; `docs/ledger/single-player-audit.md` section 4, code locations in
`docs/ledger/audit-code-evidence.md` section 5) asked the owner of Factions core and specs 01 to 05 to make six
changes (SP-1 to SP-4, SP-7 and SP-8). Scott said yes on 2026-12-08 at 17:35 UTC, tapping "Yes, apply them" on the
card "Let the other threads apply the single-player audit's fixes to their modules?". He also tapped "Yes, a slept
night is a day" on Q-L1. The pack is played single-player by Scott alone, and the integrated server runs on the same
PC as the game.

Built in one PR. Decisions D-F1 to D-F6 (the first D-F numbers) and risks R-F30 and R-F31, also listed in
`risks-and-questions.md`.

## SP-1 Features for several players sit behind `factions.multiplayer`

A new server config key `factions.multiplayer` defaults to false. Code reads it through `NationsConfig.multiplayer()`
and the pure flag `faction/Factions.multiplayer`, which `NationsService` sets every tick and `clear()` resets to false.
While the key is off:

- The `/colonynations faction invite|accept|leave|stay` subcommands are not offered (`requires`). Called directly,
  `FactionService.invite`, `accept` and `leave` answer `colonynations.faction.multiplayer_only`.
- The own faction's Members tab is not offered. `FactionPanelService.ownTabs()` drops "members", and a request for it
  falls back to the overview. The Ledger's Realm overview leaves out its link (`ledger/pages/FactionPages`).
- `/colonynations faction` shows no invitations.
- Colony ranks are written only for the faction's owner (`FactionService.ranked`). That keeps the owner's Officer
  rank in faction colonies that a Colony Nations FakePlayer owns: outposts and towns taken in war (D-F1). A rank
  written earlier for anyone else is taken back at the next sync.
- Player-vs-player war is off whatever `government.war.playerVsPlayer` says (`NationsConfig.warSettings`).

The capital cause LEFT (spec 08) belongs to the Capitals thread, which gates it behind this flag.

**D-F1.** With the flag off, the owner still gets a colony rank where a FakePlayer owns the colony. Otherwise the
player could not manage their own outposts or towns taken in war. "Other players" means other real accounts.

## SP-2 The one player counts as present

- Diplomatic events (`core/EventService.roll`). With the flag off, events roll for a player nation while any real
  player is in the world (`present`). With it on, they roll only while that nation's owner is online, as before. A
  world with no player, such as the GameTest server, still gets no events unless a test marks a player online
  (`treatAsOnline`) (D-F2).
- Delegation (`GovernmentService.playerContext`). With the flag off, the owner always counts as online, so Delegated
  ministries act. The Government page then shows `colonynations.gov.delegation.note_single`, which does not mention
  being online, and shows the Regent row only when a Regent sits. With the flag on, the old note and the "No Regent:
  ... while you are offline" warning stay.

**D-F2.** "Present" means "any player in the world", not "the owner online". In a single-player world the two are
the same. The new wording keeps the dedicated-server case working without the multiplayer flag.

## SP-3 A slept night is a day

Scott answered Q-L1 "Yes, a slept night is a day". `NationsService.advanceClock` already counts days from the
overworld's day time (`getDayTime() / 24000`, forward only), so sleeping through a night starts a new day, as in
MineColonies. No code change was needed (D-F3).

## SP-4 Short-lived actions are saved with the world

New `persist/PendingRecord` in `WorldState.pending`, record version 1. The schema stays 2. Older saves get an empty
record, and entries with missing ids are dropped (`normalize`). It holds three maps:

- `captures`: war captures under way (Government design 20.3), by town id, with the seconds held. These were
  `WarService.captures` in memory.
- `talks`: open conversations with AI townspeople, by player UUID. These were `TalkService.sessions`. They hold the
  token, town, start block, expiry in game time, encounter and quest on offer. The chat buttons keep working after a
  reload until the conversation expires.
- `abandons`: a pending outpost "Abandon", by player UUID. This was `GovernmentService.pendingAbandon`. "Confirm" is
  accepted until the saved game time. **R-O68 is resolved.**

**D-F4.** A capture now pauses while no player of the capturing faction is in the world, instead of failing. After a
reload the player is still joining when the first capture step runs. Leaving the Town Hall area while in the world
still ends the attempt, as before. All times are game time, which stands still while the game is closed.

## SP-7 A new day runs over several ticks

A new day that comes from the overworld clock runs as seven stages, one a tick (`NationsService.stages`). The order is
the same as before:

1. The economy dawn, the list of towns to catch up, and relations.
2. Talk, diplomacy and AI.
3. Wars, trade, projects and events.
4. Capitals' pre-faction step and the faction day.
5. The government day.
6. Religion, then the Balance of Power. The power run spreads over its own three ticks, as since PR #56.
7. Outposts and wall works. The towns' catch-up is queued here, after every dawn step, as before.

A stage runs after `power.tick()` and before the clock moves, so a power run that stage 6 schedules starts on the next
tick. `/colonynations advance`, GameTests (`advanceDays`), `runAllPending`, the next day and the server stopping
(`ServerStoppingEvent`) run any stages left at once (`finishDawn`). `TickStats` counts the whole dawn as one day. The
server config key `spreadNewDay` (default true) turns it off. GameTest `DawnGameTests` (batch `colonynations_dawn`)
checks that a clock day is pending over several ticks and finishes.

**D-F5.** Seven stages follow the existing order and module boundaries. Each module's own day stays in one tick.

**R-F30.** For up to six ticks after dawn, per-tick code in modules whose stage has not run yet sees the new day
number with yesterday's dawn results. No dependency like this was found. An autosave in those ticks saves the day
before every stage has run. If the game then crashes, those stages are skipped for that day. A normal shutdown
finishes them first.

## SP-8 The entering toast counts game ticks

`ui/TerritoryClient.onCrossing` measures the toast cooldown in the client level's game time, so it stands still while
the game is paused. It used to measure `System.currentTimeMillis`. The config key `enteringToastCooldownSeconds` keeps
its name: it now counts seconds of unpaused play (D-F6).

**R-F31.** None of this has been seen in the game yet. In-game checks for Scott:

1. `/colonynations faction` offers no invite.
2. The Faction panel has no Members tab.
3. A Delegated ministry acts.
4. A capture is half done, then save and quit, reload, and it continues.
5. "Abandon", save and quit, reload within 30 seconds, then "Confirm".
6. Sleep through a night: the new day's work causes no single long stutter.
