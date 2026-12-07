# Religion soak report (Phase 5b part 3)

The roadmap's row 5b asks for "a 200-day soak with 10 factions" and a report on "composition changes, congregations,
incidents, tick cost". This is that report. Every number below was printed by a test; where it came from is named with
it. Nothing here changes a default: the findings that may call for tuning are listed as R-R55 and R-R56 for Scott.

## 1. What ran

`ReligionSoakTest` (pure JUnit, no Minecraft) runs the whole daily religion run, `ReligionDay.run`, for 200 days:
state religions, customs, spread inside towns and across borders, missions and congregations, pilgrimages, shared
faith, friction and incidents, the player reform and the Jarldom's conversion, all at their default settings.

- 10 factions of 10 governments, placed west to east so neighbours share a border: Jarldom (Norse), Monarchy and
  Military Order State (Latin Christianity), Sultanate (Islam), Polis (Greek), Mining Free Town (Latin Christianity
  with a Utraquist minority), Pharaonic Throne (Egyptian), Shogunate (Buddhism and Shinto), Sapa Empire (Inca), Holy
  Lordship (Classic Maya).
- 3 towns each (40, 50 and 60 people): the capital with a level 4 temple, the others with level 2 temples. Every pair
  of factions knows each other (the relations exist). No goals, no wars, no player.
- The same world twice: once with everything on, once with missions off (`religion.missions`), to measure what
  missionaries away cost the factions that send them.

The draws are keyed hashes of the faction, the subject and the day (`Religion.unit`), so the counts are the same on
every run; only the times vary with the machine. The sandbox run of 2026-12-07 printed:

| | All on | Missions off |
|---|---|---|
| Cost a day (mean, worst; days 11-200) | 1.139 ms, 14.768 ms | 0.394 ms, 8.118 ms |
| Converts (people) | 429 | 353 |
| Missions sent | 60 (Latin Christianity 40, Islam 20) | 0 |
| Congregations founded | 0 | 0 |
| Incidents | 0 | 0 |
| Pilgrim departures | 7 | 7 |
| State-religion changes | 1 (the Jarldom to Latin Christianity) | 0 |
| Opinion terms at the end | shared faith Monarchy-Military Order +10.0; friction Military Order-Sultanate (border) -12.0 | +10.0; -8.0; friction Jarldom-Monarchy -3.2 |

CI prints the same lines in the Colony Nations build log (`[soak] religion 200 days ...`).

### Composition (state religion's share of the faction's people, day 1 to day 200)

| Faction | Day 1 | Day 200, all on | Devotion, all on | Day 200, missions off | Devotion, missions off |
|---|---|---|---|---|---|
| Jarldom | Norse 1.000 | Latin Christianity 0.347 (converted) | 48.9 | Norse 0.887 | 46.0 |
| Monarchy | Latin 1.000 | 0.987 | 33.4 | 0.960 | 46.9 |
| Military Order State | Latin 1.000 | 0.980 | 38.5 | 0.987 | 50.0 |
| Sultanate | Islam 0.700 | 0.813 | 32.1 | 0.860 | 46.0 |
| Polis | Greek 1.000 | 0.780 | 47.6 | 0.780 | 47.6 |
| Mining Free Town | Latin 0.700 | 0.780 | 49.0 | 0.780 | 49.0 |
| Pharaonic Throne | Egyptian 1.000 | 0.847 | 46.0 | 0.847 | 46.0 |
| Shogunate | Buddhism and Shinto 1.000 | 0.927 | 48.4 | 0.927 | 48.4 |
| Sapa Empire | Inca 1.000 | 0.907 | 46.0 | 0.907 | 46.0 |
| Holy Lordship | Classic Maya 1.000 | 0.980 | 43.9 | 0.980 | 43.9 |

## 2. The in-game soak, before and after Phase 5a

The GameTest soak (`events` batch: 55 AI settlements, about 44 nations, 100 days, every module on) runs religion with
everything else. Design 23.6 holds the numbers: before 5a (PR 85) a day took 17.39 ms on average (median 13.59, worst
87.08); after 5a (PR 89, job 146708071465 on head 657aa50) 13.88 ms (median 11.70, worst 72.74), 51 events in 100 days
(50 expected), 124 AI-to-AI treaties signed, 47 factions ranked in 8.00 ms. CI runners differ by up to about 2.5x
(`gametest/RunnerSpeed`), so the two runs compare only roughly; neither shows a cost from 5a.

## 3. Findings

1. **Cost.** About 1 ms a day for 10 factions and 30 towns in the sandbox, against the design budget of 2 ms for 60
   factions and 3,000 citizens (design 10.4). The worst single day (14.8 ms) is one day of 190; the test fails above 10 ms on average.
2. **Missions cost their senders devotion.** The Monarchy and the Sultanate, which sent missions, end at devotion 33.4
   and 32.1; with missions off, 46.9 and 46.0. While a missionary is out, the home town's temples count one clergy worker fewer for
   coverage (design 18.2), and the test checks that the senders end lower. The AI sends whenever its rule allows, with no regard to its own devotion (R-R55).
3. **No congregations in 200 days.** The AI founds a congregation when `send_missionaries` x its free apostle places
   (summed over its temples) passes 1 (D-R38). Each faction here has one apostle place, from its level 4 temple, so
   1 x 1 never passes; it takes two places (a level 5 temple, or two level 4 temples) or a goal that weighs
   `send_missionaries` above 1. None of these factions has either (R-R56).
4. **No incidents.** A mission is refused only by a town that bans the religion or whose holder is Hostile, and no
   default policy here bans one; there are no congregations to close; a festival dispute needs a border between two
   universalizing religions (only Military Order State and Sultanate here) on a festival day, at 1% a day. The pure soak
   runs no diplomacy, so standings never reach Hostile. Incidents are covered by `FrictionTest` instead.
5. **Ethnic traditions lose ground at their borders.** With missions off, the Greek, Egyptian, Norse, Inca and Maya
   shares fall by 2 to 22 points in 200 days from contact across borders (design 7.1); the universalizing state
   religions with minorities gain (the Sultanate 0.70 to 0.86, the Mining Free Town 0.70 to 0.78 with missions off).
6. **The Jarldom's conversion leaves a Norse majority.** On a review day (chance 0.02, doubled by a Latin mission,
   design 21.2) the Jarldom took Latin Christianity as its state religion; 200 days on, Latin Christianity is 34.7% of
   its people, so its Stability pays the share term (design 3.3). That is the game's reading of the ruler-led
   conversion (F74, F87, F88); the people follow slowly through spread and missions.

## 4. Changes

None to the defaults. The two balance questions go to the risk register (R-R55, R-R56) with their options; the soak
test stays in the suite, so any later change shows in the printed line.
