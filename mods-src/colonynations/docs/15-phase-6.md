# 15 Phase 6: events, AI-to-AI diplomacy, leader changes

Scott, 2026-12-06: "begin phase 6". Roadmap scope ([08](08-roadmap.md)): events, AI-to-AI diplomacy, leader
changes, balance, in-game 100-day soak. Exit: 30+ settlements, no TPS loss, events fire at the configured rate.
Version `0.6.0-phase6`.

## 1. What a player sees

| Where | What |
|---|---|
| Chat | An **event card**: title and nation, the situation, "answer within N days; if you do not, they take it as ...", one line per choice. Click a choice to answer it (it runs `/colonynations event <id> <choice>`); hover to see what it does (opinion, trust, goods, morale, treaty and project effects) and what you lack. After answering: the outcome lines. |
| Town Hall, **Nations** bookmark, left page | **Diplomatic events (N open)**, highlighted while one waits. |
| Events page | Open events with days left and **Open**; the 12 most recent closed ones with their outcome. |
| Event page | The text, days left and the default; per choice a **Choose** button with its preview below, or "not enough X: needs N, you have M". Closed events show the outcome lines. |
| A nation's page | "Ruling since day N" after a succession; **Their dealings with nations you know**: their treaties and embargoes with other AI nations you have heard of. |
| Chat and ledger | News from abroad (for nations you know both of): treaties signed, broken, withdrawn, alliances and defensive pacts ending, embargoes and their end, new rulers. |
| Colony | Event choices can change citizens' happiness for some days, bring newcomers (refugees), add research progress, and send or take goods. |

## 2. Events (data, `colonynations/events/*.json`; rules in `event/Events`, world in `core/EventService`)

**Roll.** Once a day, for each player nation whose owner is online and that has a colony: if it has fewer than
`maxOpenEvents` (2) open events, one random number decides whether an event comes, with
`chance = min(0.9, eventFrequency / 7)` (default `eventFrequency` 1 = one a week on average). A second random
number picks one of today's candidates by weight. Candidates are every event whose trigger fits, for every AI nation
the player has met (insight MET or more) and has no open event with, that has not had this event with the player in
the last 30 days. Leader changes are not rolled; they start when a ruler changes.

**Triggers** (`Events#fits`): aid and refugees need a town of that nation in famine, short of food (need >= 0.3) or
low in morale (refugees: 4+ people); a border dispute needs their nearest town within 2000 blocks and a standing
below Friendly; an ambush needs trade in the last 14 days (caravan or contract); an insult needs a standing below
Cordial; a festival or scholars need Cordial or better; an overrun needs a joint project being built with 2+ days
left; choosing a side needs a nation they are Unfriendly or worse with that the player has heard of; smuggling needs
a trade agreement; renewal terms need a treaty that can be renewed and has more days left than the answer window;
sickness needs a town of 8+; a gift needs their opinion of you at 0 or more. An event added by a datapack with an
unknown trigger may come with any met nation.

**Amounts.** Goods are counted in items of the resource's reference good by value: 16 = one unit (food 64 = four
units of food, about 13 bread at 0.25 each against wheat's 0.05). They are taken by value from the colony's
warehouse, all or nothing (Phase 5's picker). "currency" is coins: the answering player's inventory first, then the
warehouse. A choice the colony cannot pay is shown as not possible and refused when chosen. Goods received come by
caravan from the event's town (no risk) to the warehouse; coins come at once (a PAY caravan).

**Default.** On the due day an unanswered event takes its default choice. Every default takes nothing from the player
(checked by `tools/validate_data.py` and `ContentTest`), so it always works. An event whose subject is gone (the
treaty ended, the project finished, the nation is gone) is dropped instead.

| Event | Trigger | Weight | Days | Choices (default marked) |
|---|---|---|---|---|
| A Plea for Aid | aid_request | 1.0 | 3 | send_generous: give 64 food + 32 wood, opinion +25 (40 d), trust +8; send_some: give 24 food, +10 (30 d), trust +3; sell: get 8 coins, give 32 food, +2; **decline**: -10 (30 d) |
| A Line in the Grass | border_dispute | 0.8 | 4 | cede: +15 (60 d), your happiness -5 (10 d); split: +5, trust +4; hold: -15 (60 d), happiness +5 (10 d); **stall**: -5 |
| Refugees at the Gate | refugees | 0.7 | 3 | welcome: up to 3 newcomers, give 32 food, +10, happiness -3 (7 d); some: 1 newcomer, -5; send_back: give 24 food, +8, their town +2 people; **turn_away**: -8, reputation -3 |
| Ambush on the Road | caravan_attacked | 0.9 | 3 | patrol: give 6 coins, +8, trust +3; compensate: give 10 coins, +12; blame: get 5 coins, -12; **accept_loss**: nothing |
| Our Envoy Insulted | envoy_insulted | 0.6 | 3 | protest: -5, happiness +3 (7 d); demand_apology: get 6 luxury, -10; **ignore**: happiness -3 (7 d); send_gift: give 4 luxury, +10 |
| An Invitation to Celebrate | festival | 1.0 | 4 | attend_gift: give 8 luxury, +18 (45 d), insight; attend: +8, insight; send_envoy: +3; **decline**: -6 |
| The Project Runs Over | project_overrun | 0.8 | 4 | pay_share: you pay your share of 20% of the cost more, trust +4; pay_all: you pay all of it, +12, trust +6; **pause**: building takes 10 days longer, -4; cancel: the project is called off, -12 |
| Choose a Side | third_party_dispute | 0.7 | 4 | side_them: them +15, the other -20 (60 d); side_third: the reverse; mediate: both +5, give 4 coins; **neutral**: both -5 |
| Contraband in the Crates | smuggling | 0.6 | 3 | seize: get 16 goods, -10; report: trust +5, +4; **quiet**: trust -3, reputation -2; embargo: you embargo them 10 days, -15 |
| Scholars Abroad | scholar_exchange | 0.8 | 4 | accept: research +50, +8, insight; accept_pay: give 6 coins, research +80, +12; one_way: research +30, -4; **decline**: -3 |
| Renewal Terms | treaty_renewal | 1.0 | 5 | accept_terms: give 6 coins, renewed, +6, trust +3; counter: give 3 coins, renewed if they would sign again with a bonus of 4, +2; renew_as_is: renewed if they would sign again, -4; **let_lapse**: -6 |
| A New Ruler | leader_change | 0.5 | 4 | congratulate: give 4 luxury, +10, insight; envoy: treaty review, trust +2; **wait**: treaty review; pressure: get 6 coins, -12, trust -4 |
| Sickness on the Wind | plague | 0.4 | 3 | send_healers: give 12 goods, +15, happiness -2 (7 d); **close_gates**: you embargo them 5 days, -6; trade_on: happiness -4 (7 d), +4 |
| A Gift Arrives | gift | 0.6 | 3 | **accept**: get 6 luxury, +6; return_gift: get 6 luxury, give 8 goods, +14; refuse: -10 |

Numbers without a label are their opinion of you; "(N d)" is how long the opinion change lasts (it fades).

**Effects on the colony** (`EventService.EventWorld`):

- *Happiness* ("morale us"): kept in `WorldState.moods` and put on every citizen of the colony once a minute as a
  MineColonies happiness modifier `colonynations_diplomacy` (`ExpirationBasedHappinessModifier` with a
  `StaticHappinessSupplier`, weight 1), factor `clamp(1 + sum of the colony's moods / 10, 0, 2)`: -3 gives 0.7.
  It has to be re-applied because MineColonies drops modifier ids it does not know when it loads a citizen
  (`CitizenHappinessHandler#read`). When the moods end the factor goes back to 1. Config `eventColonyHappiness`.
- *Newcomers* ("population us"): up to the colony's free beds, spawned at the Town Hall; the AI town loses as many
  people. Config `eventRefugees`.
- *Research*: points banked per colony and added once a minute to research in progress, never finishing a step
  (same rule as the Phase 5 academy).
- *Treaty review* (leader change): the new ruler ends every treaty with you whose required standing is above your
  standing today, one tier stricter than the usual withdrawal rule (which needs two tiers).
- *Reputation*: an opinion change with every other nation that knows both of you (at most 3 stacked, 30 days).
- *Their morale/population*: on the event's AI town, at once.

## 3. AI-to-AI diplomacy (`diplomacy/AiDiplomacy`, `core/AiService`)

AI nations use the same proposal evaluator and treaty rules among themselves as with players (Phase 3), so a
treaty means the same between any two nations. Relations between AI nations exist for neighbours (capitals within
`regionSize x 2.33`, from founding) and nations that met later.

- **Decisions**: every `decisionIntervalDays x aiDecisionMultiplier` days (default multiplier 5: monarchy and
  tribal chiefdom every 10 days, merchant republic 15, theocracy 20, council 25). At most one decision a day per 6
  AI nations (at least 2), most overdue first. A decision: (1) withdraw from treaties whose required standing is 2+
  tiers above today's; (2) an opportunistic ruler breaks a treaty it now values below -10 (full break penalties);
  (3) renew treaties in their last 10 days when both sides would sign again; (4) with chance 0.5, propose the treaty
  it values most if its own utility is 8 or more; the partner accepts at utility 0 or more; a refused type waits 20
  days.
- **Incidents**: each day each AI pair has an incident with chance 1/40. Bad with chance `0.5 + 0.08 x restless
  traits - 0.08 x calm traits` of the two rulers, clamped 0.2 to 0.8 (restless: proud, expansionist, opportunistic,
  isolationist; calm: peaceful, mercantile, scholarly, pious). Bad: border skirmish -20, insult -10, trade quarrel
  -10, blamed for a raid -12. Good: royal visit +10, trade fair +8, cultural exchange +8, shared harvest +6. The
  change fades over 60 days; at most 2 of a kind at once. Config `enableAiIncidents`.
- **Embargoes**: Hostile pairs embargo each other (the `HostilityEvent` hook may cancel it); lifted at Cold or better.
- **Trade**: weekly, partners with a trade agreement or alliance move up to 4 units of each resource from the capital
  that can spare it to the one that needs it; its value counts as trade between them (Phase 4 opinion rule).
- **News**: the API events `TreatySignedEvent` / `TreatyBrokenEvent` fire for AI-to-AI treaties too. Players who know
  both nations get notable news in chat and in their ledger: signed, broken, withdrawn, embargo and its end, and the
  end of an alliance or defensive pact.

Worked example (`AiDiplomacyTest`): two Valeborn monarchies whose rulers are peaceful and mercantile start at base
28 (culture +10, government +3, traits +15), Cordial. A trade agreement is worth U = 14.56 to each (terms 8 x 1.6 +
1 x 1.76 = 14.56, relation 0.25 x 28 = 7, risk 4 x 0.5 = 2, threshold 5). With multiplier 3 a monarchy decides every
6 days: on day 6 n1 proposes the trade agreement and n2 accepts; n2, now Friendly at opinion 40, proposes
non-aggression (worth 17.16 to it) and n1 accepts.

## 4. Leader changes (`nation/Succession`)

Each day an AI nation's ruler changes with chance `successionChance / decisionIntervalDays` of its government:
monarchy 0.008 / 2 = 0.004 (about one change in 250 days), merchant republic 0.002, theocracy 0.00125, council
0.0008, tribal chiefdom 0.006. Config `enableLeaderChanges`; command `/colonynations leader <nation>`.

A new ruler: a new name (never the old one), two new personality traits rolled from the culture's weights, the base
of every relation of that nation worked out again from the new traits, players' insight above MET drops to MET (the
new ruler's character is unknown), and treaties with AI nations that it values below -3 are withdrawn. Players who
know the nation get the news; players who met it get the **A New Ruler** event (its treaty review is the default).
With events off, the review happens at once.

## 5. Save data, config, commands

`WorldState.events` (GameEvent: id, type, nation, third nation, player nation and player, colony, town, project,
treaty, start and due day, state OPEN / ANSWERED / DEFAULTED / CANCELLED, choice, closed day, outcome lines),
`moods`, `researchBank`; `Relation.embargoUntil`, `Relation.events` (last day per event type); `Nation.leaderSince`,
`successions`. Closed events are kept 30 days. Old saves load with none of these.

Config (server): `aiDecisionMultiplier` 5 (1-20), `enableAiIncidents`, `enableLeaderChanges`, `maxOpenEvents` 2
(1-10), `eventColonyHappiness`, `eventRefugees`; `eventFrequency` (now events per week) and `enableAiDiplomacy`
existed.

Commands: `/colonynations event <id> <choice>` (everyone; the chat card runs it). Op level 2: `events` (every event),
`events fire <type> <nation>` (start one now with a met AI nation, ignoring the roll, the 30-day wait and the open
limit; it still needs what it is about: a project being built, a treaty, another nation you know), `ai` (AI-to-AI
treaties and embargoes), `ai decide` (every AI nation decides now), `leader <nation>`, `perf [reset]` (Colony
Nations' tick and new-day cost since the start or the last reset).

## 6. Balance and the soak

`sim/WorldSoakTest` runs 100 days of a planned world (seed 12345, 80 settlements, 67 nations, 320 AI pairs) with
the economy, relations, treaty expiry, AI diplomacy, successions and events, and measures each day. Result
(multiplier 5): 162 treaties signed (101 trade agreements, 24 non-aggression, 16 open borders, 13 research
exchanges, 8 defensive pacts), 44 renewed, 5 broken, 1 withdrawn, 15 ended, 814 incidents, 390 trade runs, 23 new
rulers; standings of AI pairs on day 100: Unfriendly 4, Cold 32, Neutral 129, Cordial 118, Friendly 37; no embargo
(no pair reached Hostile in 100 days). The slowest day took 3.6 to 4.5 ms over runs (all of it, economy included;
AI politics alone up to 3.3 ms). The save was 670 KB of JSON.

Balance changes made while tuning: with multiplier 1 nearly every pair signed everything within a month, so AI
decisions are 5 times rarer than a player's envoy cadence, need a utility of 8 to propose and look for a treaty only
half the time; incidents are daily per pair (1/40) and stronger so rivalries form; decisions are capped per day so a
freshly founded world does not decide all at once (that made one day take 45 ms before the cap and a per-pair
treaty index).

**In game** (GameTest, section 7; CI runs of commits 2437bff and 8b86619, run 47612703179): 49 new settlements (55
AI settlements and 42 nations in the world), the player met 38 nations, 100 days with eventFrequency 3.5. Colony
Nations' own tick over 3939 ticks: mean 56 / 61.5 us, worst 2.28 / 5.11 ms, 0 / 1 tick over 5 ms. New days: mean
3.24 / 4.31 ms, median 2.25 / 3.10 ms, worst 27.94 / 33.91 ms, none over 50 ms. Events: 46 rolled in both runs
(expected 50, sd 5; the roll is seeded by the world seed and the day): gift 17, insult 14, sickness 12, ambush and
aid 3; every default applied. AI nations signed 98 treaties among themselves; the player's ledger got 104 news entries. The CI machine is
not Scott's PC and the test server runs nothing else, so these numbers show the mod's own cost, not the pack's TPS.

## 7. Tests

- Unit (110 in the module): `event/EventsTest` (16: the rate at frequency 1 and 2 over 700 days within 4 sd, the
  daily chance, generous aid, a choice the warehouse cannot pay, defaults on the due day, taking sides, the rival,
  reputation with witnesses, an event embargo that holds its days, renewal accepted and insisted on, an overrun's
  share and all, refugees up to the free beds, a leader change's review, the fire command's rules, save and load),
  `diplomacy/AiDiplomacyTest` (the worked example, embargo and its end, the hostility hook, withdrawal, incident
  odds and fading, AI trade), `nation/SuccessionTest`, `sim/WorldSoakTest` (above).
- In game (`EventGameTests#eventsAndSoak`, batch `colonynations_phase6`, log lines `[colonynations-test] events`): a
  village founded by the pipeline is handed to a player; an AI village 2000 blocks east. Checked: the Nations tab has
  the events row; an aid request's generous choice is not offered and is refused with an empty warehouse, then takes
  4 to 5 units of food and 2 to 3 of wood by value from the real warehouse, adds +25 opinion and +8 trust and is in
  the ledger; an accepted gift's caravan arrives on the computed day and unloads luxury goods into the warehouse;
  welcomed refugees become citizens (up to the free beds) and leave their town; an unanswered insult takes its default
  on the due day and every citizen gets the happiness modifier at factor 0.7; a
  forced succession names a new ruler, logs the news and opens A New Ruler. Then the **soak**: 49 sites 1500 blocks
  apart (at least 30 must found a settlement), the player meets every nation, eventFrequency 3.5, the test player
  counts as online, and 100 days pass with the mod's own tick simulating the towns between days. Events are answered
  at once with their default. Checked: events rolled within 4 sd of 100 x 0.5 = 50; every default could be applied;
  AI nations signed treaties among themselves and the player heard of it; a new day takes under 25 ms on average with
  at most 3 days over 50 ms; Colony Nations' tick averages under 2 ms. The numbers are printed to the log.
- **Not tested by CI:** the client window and chat card clicks, research progress (needs research in progress) and
  newcomers spawning (needs free beds).

## 8. Deviations from the spec

| | Spec | Phase 6 | Why |
|---|---|---|---|
| D1 | AI-to-AI joint projects (roadmap note in Phase 5) | Not built | Nothing for a player to see or use; the AI already trades and signs treaties. |
| D2 | Morale effects on both sides last some days | "Their morale/population" changes the AI town at once and stays; "our morale" lasts its days | AI town morale already recovers in the daily simulation. |
| D3 | `project_cost` effect | Replaced by `project_extra` (pay part or all of 20% more) and `project_delay` | The overrun needs a payment that can be refused when the warehouse is short, and a pause option. |
| D4 | Renewal through the event | New effect `treaty_renew` (renews at once, or only when they would sign again) | No such effect existed; the renewal event needs it. |
| D5 | A new ruler keeps what you know | Insight falls to MET | New traits are unknown until you learn them again. |
| D6 | Event happiness in MineColonies' list | The modifier works but MineColonies' happiness window does not list it | The client also drops modifier ids it does not know. |
| D7 | Events while offline | Events roll only while the nation's owner is online | A player who is away should not come back to defaults they never saw. |
| D8 | Amounts in resources | Items of the resource's reference good by value (16 = 1 unit) | Same reason as Phase 5 D3: abstract resources have no items. |

## 9. Known limits

- The academy's research boost (Phase 5) also multiplies an event's research progress.
- An event belongs to one colony (the nation's capital colony when it has one); goods come from that warehouse.
- Within 100 days of the soak no AI pair reached Hostile, so AI embargoes are covered by unit tests only.
