# Phase 3 report — player romance

**Roadmap:** "Player romance. Dialogue window, flirt, dates, Date Bench, proposal, leader marriage, Steward, Neglect and
Jealousy events, Journal."
**Exit criterion:** "full player courtship to marriage playable end to end."
**Scott's note (2026-12-06):** "Apply player romance rules to NPC's for their romance rules."

**Status: code complete, CI green (build, unit tests and the in-game test). Not yet played by Scott.**

## Exit criterion result

`src/gametest/.../PlayerRomanceGameTests#courtshipToMarriage` runs on CI in a GameTest server with the pack's MineColonies
1.1.1420, BlockUI, Structurize and Domum Ornamentum. It founds a real colony with 4 citizens far from spawn; the founder is
a server player that is never shown (`QuietPlayer`, as in Colony Freight's tests), so the colony is ACTIVE and its clock
runs. That player then courts a citizen through the same server entry point the dialogue window sends to
(`PlayerRomance#handle`), checking each step:

| Day | Step | Checked |
|---|---|---|
| 1 | Open the window, the "More…" and "Romance…" pages | No errors |
| 1 | Flirt (they see the player as a Friend) | Romance rises; one of 3 social actions used |
| 1 | Romance set to 30 | State becomes Interested |
| 1 | Ask on a date, pick the spot, pick 2 of the 4 topics | Date starts and has a spot; topics raise Romance; the finished date raises Trust, counts as "dated today", leaves a first-date memory; "End the date" ends it |
| 1 | Romance set to 45, ask to court | Courting, in both records; the day's 3 actions are spent, so a proposal does nothing |
| 2 | Romance 80, Trust 70, a Wedding Ring in hand, propose | 3 actions again; Engaged in both records; the ring is used up; the wedding is scheduled |
| 3 | The colony clock runs to the wedding hour | Married in both records; wedding memory; the colony knows the spouse; the Journal lists them with Romance |
| 3 | Flirt with another citizen next to the spouse | Spouse's Trust falls by at least 9 (10 before multipliers), Tension rises, a Jealousy decision waits for that player |
| 3–10 | 7 days with no social action toward the spouse | Neglect decision raised after 5 days; Romance lower than on the wedding day |

What the test does not do, on purpose: the dice behind flirts, dates, courting and proposals always say yes
(`PlayerRomance#useRandom`, test only), and stats are set directly where the step is not about earning them. The
chances themselves are unit-tested in `RomanceRulesTest`. It does not run the client: the dialogue window, the Journal
window, the keys and the Date Bench model are only checked by compiling. Those need Scott's eyes in game.

**How long a real courtship takes** with 3 actions a day is not measured. It depends on traits, gifts and luck; Phase 5's
balance pass should time it in play. A rough upper bound from the gates alone: Friend needs Familiarity 30 and Affinity
30 (Talk +2, Compliment +3, loved gift +8 or +16 from Friend up), then Romance 20 → 40 → 75 and Trust 65, at 3 actions a
day; an estimate is **UNVERIFIED** until someone plays it.

**In-game check for Scott** (creative or survival, any colony you own):

1. Look at an adult citizen (by default only women can be courted: server config `playerRomancePool`) and press **G**, or
   open their Relationships tab and click **Talk…**.
2. Use the dialogue's answers. To skip the grind: `/colonyrelations set <citizenId> familiarity 40`, then the same for
   `affinity 40`, `trust 70`, `romance 80` (ops only; repeat once if the value lands short).
3. Romance… → Ask on a date → pick a spot → pick two topics. Romance… → Ask to court. Next day (or
   `/colonyrelations debug hours 24`): hold a Wedding Ring, Romance… → Propose. The wedding is the day after at
   `weddingHour` (`debug hours 36` always gets there).
4. Press **J** for the Relationship Journal.

## Scott's note: one rule set for players and citizens

Read as: the romance rules a player follows (spec 6) are now the citizens' rules too. One pure class,
`core/life/RomanceRules`, holds the gates and chances; the player side (`core/romance/PlayerRomance`) and the citizen side
(`core/life/LifeEngine`) both call it with "the listener's feelings toward the one asking".

| Rule | Player (spec 6) | Citizens in Phase 2 | Citizens now |
|---|---|---|---|
| Flirt needs | the other sees you as a Friend | Familiarity 15, Affinity 10 (ours) | Friend |
| Flirt outcome | +4 Romance / fail +10 Tension, −3 Affinity | same | same |
| Date needs | the other is Interested (Romance 20); a no blocks asking for 2 days | only couples already courting, engaged or married; up to 5 a day | the other is Interested, so two singles can date before courting; a no blocks for 2 days |
| Date content | 2 of 4 topics: match +6 Romance, clash +1 and +5 Tension; loved gift +5 | +4 Romance, +2 Trust if calm | the same 2-topic date; the citizen picks topics, a better pick the better they know the other (Familiarity %); +3 Trust for coming through (ours) and +2 if calm |
| Court needs | Romance 40; a no costs 5 Affinity | Romance 40; a no added 15 Tension (spec 5) | Romance 40; a no costs 5 Affinity |
| Propose needs | Romance 75, Trust 65, holding a Wedding Ring; a no keeps the ring, 5-day wait | Romance 70, Trust 60; after 2 days without a ring, propose anyway at −0.15; a no added 10 Tension | Romance 75, Trust 65, a real ring; a no keeps the ring, 5-day wait, no Tension |
| Actions a day | 3 per citizen | unlimited (one per leisure hour) | 3 toward each other person (per asker) |
| Neglect | no action on the spouse for 5 days: −3 Romance a day | none | same, between citizen spouses |
| Chances | spec 12 formulas | spec 12 formulas | same formulas, from the listener's side |

Citizens still decide *when* to ask (they only flirt at a chance of 0.35 or more, ask for a date or to court at 0.50 or
more, `LifeTuning#flirtAskAt`, `dateAskAt`, `courtAskAt`). A player decides for themselves.

**Model check after the change** (`LifeSim`, the Phase 2 fixture; 200 colonies of 40 adults, 20 days, no player input):

| Run | Colonies with no marriage by day 20 | First marriage (day) | Married couples on day 20 (average) |
|---|---|---|---|
| Phase 2 rules, no ring ever (ringless after 2 days); from the Phase 2 report | 0 | min 11, median 15, max 19 | 6.94 |
| Phase 2 rules, ring the day after it is asked for; from the Phase 2 report | 0 | min 10, median 13.5, max 17 | 8.25 |
| **Shared rules**, ring the day after it is asked for (the fixture's default) | **0** | min 11, median 14, max 17 | 6.45 |
| Shared rules, no Familiarity from working or living together | 0 | min 13, median 15, max 19 | 5.75 |
| Shared rules, ring 2 days after it is asked for | 0 | min 12, median 15, max 18 | 5.57 |
| Shared rules, ring 3 days after it is asked for | 0 | min 13, median 16, max 19 | 4.43 |
| Shared rules, ring 3 days after, and no Familiarity from work or home | **4** | min 15, median 17, max 19 | 3.21 |

Seeds 1000–1199, 40 adults, 20 days; local runs of `LifeSim` through a small driver, same code as CI's `LifeEngineTest`.

The averages are the sum of married couples on day 20 over all runs, divided by 200; "first marriage" is the 0-based
day of the first wedding in each run that had one.
The fixture's ring delay is an assumption (`LifeSim#ringDeliveryDays`, default 1): how fast a colony really fills the
Town Hall's ring request depends on its Blacksmith and stock. **A colony that never gets a ring never marries now**; the
Phase 2 behaviour is one switch away (server config `ringlessProposals = true`). `LifeEngineTest` keeps the Phase 2 exit
criterion on every build (50 seeds, 0 without a marriage).

What changed per pair and why it did not slow marriages: with one action per leisure hour and no daily cap, citizens
spent most actions chatting; the per-asker cap of 3 a day (each citizen may spend 3 actions on each other person) only
caps the busiest pairs. A cap shared by the pair (3 between them) left 191 of 200 colonies without a marriage, so it
was dropped.

## What was built

| Spec item | Where |
|---|---|
| Shared romance rules (Scott's note) | `core/life/RomanceRules` (pure, unit-tested), used by `LifeEngine` and `PlayerRomance` |
| Dialogue window: portrait, name, job · traits · tier · state, the line typed out (2 letters a tick; a click shows it all), up to 6 answers, a heart (♥) on answers that spend a social action, locked answers say why on hover, the next romance step, actions left | `client/WindowDialogue`, `gui/dialogue.xml`; server side `core/romance/PlayerRomance#view` |
| Talk key (default **G**) on the citizen under the crosshair; "Talk…" button on the Relationships tab | `client/ClientKeys`, `client/WindowCitizenRelations` |
| Pages: everyday (Chat, How is work?, Compliment, More…), More (gift, "Are you all right?", Romance…, Steward), Romance (flirt, date, court or propose, part ways), date spot, date topics | `PlayerRomance#view` |
| Flirt, ask on a date, ask to court, propose, part ways; cooldowns; one partner per citizen across all players | `PlayerRomance`, `PlayerBonds` |
| Comfort ("Are you all right?") when happiness < 5: +6 Trust, +2 happiness for a day | `PlayerRomance#comfort` |
| Dates: places (nearest Date Bench, tavern, restaurant, Town Hall plaza, or "right here"), the citizen walks there, 2 of 4 topics, loved gift +5 once, ends after 3 colony hours, when either is gone, or when the player walks 48 blocks away | `core/romance/Dates`, `RelationsConfig.DATE_HOURS` |
| Date Bench block (oak planks and stripped oak; recipe: a small flower over 3 wooden slabs over 2 sticks) | `block/DateBenchBlock`, `ModBlocks`, `blockstates/`, `models/`, `recipe/date_bench.json`, `loot_table/` |
| Proposal with the Wedding Ring (used up unless in creative), wedding the next day at `weddingHour` at the Town Hall | `PlayerRomance#propose`, `PlayerMarriage#schedule`, `#wedding` |
| Marriage benefits: spouse +2 happiness and +10% work speed while Romance > 60; Settled Leader +1 for everyone, 30 days (colony owner only); +25% Loyalty gains from the spouse's family | `PlayerMarriage#daily`, `#wedding`, `RelationsService#modify` |
| Steward: each morning (colony hour 7) the spouse names the colony's most urgent problem (raid, sick, homeless, unhappy, jobless, or all is well) | `PlayerMarriage#morning`, `#urgent` |
| Costs: neglect (5 days, −3 Romance a day, Neglect event); jealousy (flirting within 16 blocks of the spouse: −10 Trust, Tension, Jealousy event); away 7 days (spouse unhappy); spouse's death | `PlayerMarriage#daily`, `#flirted`, `#onDeath` |
| Events 7 Jealousy and 8 Neglect, as personal events (only that player sees and answers them) | `data/colonyrelations/relationship_events/{jealousy,neglect}.json`, `EventDef#personal`, `EventService`, `Effects` (`promise`, `pause`, `consume_held`, `use_action`, `memory`, requirement `holding`) |
| Relationship Journal (default **J**): everyone who knows you in every colony; sort by tier, Romance, Loyalty, last visit; "needs attention" (neglected spouse, a decision waiting, unhappy, not seen for a while, tension) | `core/romance/Journal`, `client/WindowJournal`, `gui/journal.xml` |
| Heart particles on a successful flirt and a finished date | `PlayerRomance#flirt`, `Dates#completed` |
| Texts: 83 new dialogue lines in 21 contexts, both events, moods, every interface string | `tools/textgen/phase3.py` → `en_us.json`, `data/colonyrelations/dialogue/` |
| Network | `DialogueRequestPayload` / `DialogueViewPayload`, `JournalRequestPayload` / `JournalPayload` (protocol 2) |
| Tests | 54 JUnit (new: `RomanceRulesTest`, shared-rule checks in `LifeEngineTest`, personal events in `EventDefTest`) and 1 in-game test |

## Numbers and formulas

Spec formulas (unit-tested with worked values in `RomanceRulesTest`):

* Flirt: P = clamp(0.20 + A/200 + R/250 + 0.10·h − T/200, 0.05, 0.90). Example A 40, R 25, T 20, h 0 → 0.40.
* Court: P = clamp(0.30 + A/200 + 0.10·h, 0, 0.90). Example A 70, h 1 → 0.30 + 0.35 + 0.10 = 0.75.
* Proposal: P = clamp(0.30 + 0.5·(R − 70)/30 + 0.3·(T − 60)/40, 0.10, 0.95). Example R 75, Trust 65 →
  0.30 + 0.0833 + 0.0375 = 0.4208.

Ours (the spec gives no number):

| What | Value | Why |
|---|---|---|
| Date invitation | P = clamp(0.35 + R/100 + A/200 − T/100, 0.10, 0.95). Example R 30, A 40, T 5 → 0.35 + 0.30 + 0.20 − 0.05 = 0.80 | Spec 6 says a date can be refused but gives no odds. |
| Topic neither matching nor clashing | +3 Romance | Spec gives match and clash only. |
| Coming through a date | +3 Trust, +2 more if Tension ≤ 50 | Spec 5's citizen date gives +2 Trust when calm. |
| Court refused | 3-day wait before asking again | Kept from Phase 2. |
| Part ways (end a courtship or engagement) | −10 Affinity, no new courtship for 7 days, the wedding is called off | |
| Jealousy | +15 Tension (+30 for a Jealous spouse) | Spec 2 lists jealousy as a Tension source and the Jealous trait as "Tension spikes", no number. Reassure takes 30 off. |
| Promise distance | 10 days | Spec gives no length. |
| "Plan date within 1 day" | a date seen through by the end of the next colony day | |
| Away from the colony | from day 7: −1 happiness, growing by 1 a day to at most −5 | Spec: −1 a day, no cap. |
| Player's wedding | spouse +10 happiness 5 days; the spouse's family and friends +3 for 5 days and +5 Affinity toward the player | The spec gives wedding numbers for citizens only. |
| Spouse dies | the date ends, the wedding is called off; if they were married, colony −3 happiness for 5 days (spec) and a notice to the player | See D33. |

## Deviations from the spec

| # | Spec | Done instead | Why |
|---|---|---|---|
| D27 | "Talk button, or sneak + right-click citizen" | Talk key (G) and a "Talk…" button on the Relationships tab. Sneak + right-click is not used. | In 1.1.1420 right-click opens MineColonies' interaction window and sneak + right-click opens the citizen's inventory (`EntityCitizen#checkAndHandleImportantInteractions`, line 358). Taking either over needs a Mixin. |
| D28 | Dialogue: "2–4 filtered responses" | Up to 4 answers plus Back or End on a page (6 slots); answers are grouped on pages (everyday, More, Romance, date spot, topics). | Spec 6 lists 13 actions; four at a time did not fit them all. |
| D29 | Steward: "+5% builder delivery speed" | Not built. The morning report is. | MineColonies has no supported hook for builder or delivery speed (ground truth #7). |
| D30 | Spouse "+10% work speed" | Walking speed, as every `work_speed` in this mod (R8). | Ground truth #7. |
| D31 | "+2 permanent happiness while Romance > 60" | +2 renewed each colony day while Romance > 60. | Same effect; it ends by itself when the condition stops. |
| D32 | Jealousy "Promise distance: each breach −20 Trust + Broken Promise event" | −20 Trust, a "broken promise" memory and a chat notice. | No Broken Promise event exists among the spec's 15. |
| D33 | "Spouse death → leader Grief event" | A notice and the colony's −3 happiness for 5 days. | Event 9 (Grief) is written for a grieving citizen (leave, funeral, work); none of its choices fit a player. |
| D34 | Neglect: three choices | A fourth, "Say nothing" (−5 Romance), is the default. | Every event needs a default that costs something; "Explain duties" helps only Practical or Loyal spouses. |
| D35 | Player journal "NeoForge data attachment on the player"; network `JournalSync` | Built on request from the colonies' own records (`JournalRequest` → `Journal`); no data on the player. | Everything it shows is already in the colony files; nothing to keep in sync. |
| D36 | Dates: Restaurant, Tavern, Town Hall plaza or Date Bench | Plus "Right here" when a colony has none of them. | A new colony could not date at all otherwise. |
| D37 | Citizen romance rules (spec 5) | The player's rules (spec 6) for citizens too, per Scott's note; see the table above. Citizen proposals need a real ring by default. | Scott's note. `ringlessProposals = true` restores Phase 2's ringless fallback. |
| D38 | Leader divorce (spec 13: colony −2 happiness for 5 days) | Not in Phase 3: a player can part ways while courting or engaged, not once married. | Not on the Phase 3 roadmap; asked as Q12. |

## UNVERIFIED in game (with fallback)

| Item | Fallback if it misbehaves |
|---|---|
| The citizen walks to the date spot (`AIOneTimeEventTarget` added to `EntityCitizen#getCitizenAI()`, `EntityNavigationUtils#walkToPos`; jobless citizens use plain navigation) | Any error is caught and logged once; the date happens where the citizen stands. Topics work either way. |
| A walking citizen's work pauses only while the date lasts (the event is removed when the date ends) | The date ends after 3 colony hours, or when the player walks 48 blocks away. |
| Dialogue window layout, typing effect, tooltips; Journal window | Everything also works from the Relationships tab (Talk, Work?, Praise, Gift) and the commands. |
| Talk key G and Journal key J clash with another mod's keys | Change them under Options → Controls → Colony Relations (a clash shows in red there). |
| Date Bench model and recipe | It is still a block that can be placed and broken. |
| Steward report wording for sick or unhappy counts | Turn off with `stewardReports = false`. |

## Save format

No schema change. New data is stored as marks (cooldowns, last date, last action, steward, promises) and two new
scheduled kinds (`player_wedding`, `promise`). **Going back to 0.2.0 after 0.3.0 has saved is not supported**: 0.2.0
drops scheduled items it does not know (a planned wedding or promise is lost, with a log line) and has no Neglect or
Jealousy event files, so waiting personal decisions would never open. Keep the backup made before installing.

## Not in Phase 3 (by the roadmap)

The other 10 events (Love Triangle, Rival Suitors, ...), adoption, the household and leader's children, Town Hall Social
tab, family tree window, Reputation profile, leader divorce (Phase 4); balance pass and dialogue library (Phase 5).
