# Phase 2 report — citizen life paths

**Roadmap:** "Courtship, Wedding Ring, weddings, housing, separation, grief; events 1, 2, 4, 9, 13."
**Exit criterion:** "a 40-citizen test colony produces ≥ 1 marriage within 20 in-game days with no player input."

**Status: code complete, CI green, met in the rules model, not yet observed in a running game.**

## Exit criterion result

The citizen rules are one pure-Java class, `core/life/LifeEngine`, with no Minecraft types, so the same code the game runs
can be driven by a test fixture (`src/test/.../core/life/LifeSim.java`). The fixture stands in for everything outside the
rules and models "no player input" on purpose:

* 40 adults, 20 women and 20 men; 2 traits each, rolled with Phase 1's trait weights.
* About 15% jobless, the rest spread over 13 workplaces; 10 homes. Coworkers and housemates gain 2 to 5 Familiarity a day
  (a stand-in for Phase 1's scheduler).
* Record cap 24 per citizen (the game's default), applied the same way as `ColonyBook#enforceCap`.
* **No Wedding Ring is ever delivered**, so every proposal waits `ringWaitDays` (2) and goes ahead without one.
* **No event is answered**: the Wedding Blessing runs out after its 1-day window to its default (simple ceremony) and the
  wedding is the next day at noon, as in the game.

| Run | Colonies | Colonies with no marriage by day 20 | First marriage (day) | Married couples on day 20 (average) |
|---|---|---|---|---|
| JUnit `LifeEngineTest#fortyCitizensProduceAMarriageWithinTwentyDays`, seeds 1000–1049 (runs on every CI build) | 50 | **0** | 12 to 18 | n/a |
| JUnit `#marriagesAlsoHappenWhenTheColonyIsNotLoaded` (no Familiarity from working or living together), seeds 2000–2049 | 50 | **0** | n/a | n/a |
| Local run, seeds 1000–1199, defaults | 200 | **0** | min 11, median 15, max 19 | 6.94 |
| Same, record cap off | 200 | 0 | min 11, median 15, max 18 | 7.10 |
| Same, no Familiarity from working or living together | 200 | 0 | min 12, median 14, max 17 | 8.01 |
| Same, ring delivered the day after it is asked for | 200 | 0 | min 10, median 13.5, max 17 | 8.25 |

How the averages were made: each run counts the couples in state MARRIED on day 20; the table shows the sum over all runs
divided by the number of runs. "First marriage" is the in-game day (0-based) of the first wedding in each run.

**What is not proven:** that MineColonies, the event window, the ring request and housing behave in game as written. The
in-game check is:

1. Load a world with a colony (the leader must be online, or MineColonies treats the colony as inactive and nothing runs).
2. `/colonyrelations debug hours 480` (480 hours = 20 days; it runs 6 colony hours per second, so about 80 seconds).
3. `/colonyrelations debug life` prints couples courting, engaged, married, separated, and decisions waiting.

A colony with fewer than 40 adults finds partners more slowly; the criterion is stated for 40.

## What was built

| Spec item | Where |
|---|---|
| One weighted social action per adult per leisure hour: chat, favor, flirt, ask to court, date, argue, propose | `core/life/LifeEngine#hour` |
| Interest (Romance ≥ 20), court at Romance ≥ 40, dates (+4 Romance, +2 Trust if neither Tension > 50), proposal at Romance ≥ 70 and Trust ≥ 60 | `LifeEngine` (thresholds in `LifeTuning`) |
| Wedding Ring item, hand recipe (emerald over 3 gold) and Blacksmith recipe (3 gold + 1 emerald), original 16×16 texture | `ModItems`, `data/colonyrelations/recipe/`, `data/colonyrelations/crafterrecipes/blacksmith/`, `tools/art/wedding_ring.py` |
| Ring request at the Town Hall, ring taken from Town Hall or warehouse | `LifePaths#requestRing`, `LifePaths#rings`, `ColonyStorage` |
| Wedding at the Town Hall at noon: chat line, particles, state → Married | `LifePaths#wedding`, `#marry` |
| Shared household, Housing Petition, −2 happiness a day apart | `LifePaths#household`, `Housing` |
| `preferMarriedParents`: spouses become MineColonies partners | `LifePaths#marry` (ground truth #5) |
| New child: Familiarity 50, Affinity 60, Trust 70 with each parent both ways; parents +8 happiness for 7 days; New Arrival event | `LifePaths#births`, `#born` |
| Strain → Marital Dispute; ignored → Separated (split homes, −5 happiness, −10% work speed); after 7 days reconcile or divorce; children of divorce −6 | `LifeEngine#daily`, `#strain`, `#separation`, `LifePaths#setState`, `#afterDivorce` |
| Grief: −15 happiness tapering over `griefDays`, −20% work speed for 3 days, Grief event; children and close friends a smaller version | `LifePaths#onDeath` |
| Event system: datapack JSON, requirements, effects, response window, default, delayed effects, balance validator | `events/EventDef`, `EventLoader`, `EventService`, `Effects` |
| Events 1 Wedding Blessing, 2 Housing Petition, 4 Marital Dispute, 9 Grief, 13 New Arrival | `data/colonyrelations/relationship_events/*.json` |
| Effects `stat`, `happiness`, `work_speed`, `leave_day`, `consume`, `state`, `schedule`, `depart`, `reputation`, plus `chance`, `wedding`, `elope`, `rehouse`, `scale_mood`, `name_child`, `consume_social_actions` | `events/Effects` |
| Event window (BlockUI, MineColonies' paper style): portraits, text, timer, up to 4 choices with hints and locked reasons | `client/WindowRelationEvent`, `assets/colonyrelations/gui/relation_event.xml` |
| Chat alert with a clickable [Resolve], repeated at login | `EventService#alert`, `#remind` |
| Commands | `/colonyrelations event list`, `event <id> [colony dimension]`, `name <citizen> <name>`; ops: `debug life`, `debug hours <n>`, `debug fire <event> <a> [b]`, `debug bond <a> <b> <state>` |
| Server config `[life]`: `citizenPairing`, `leisureHours`, `ringWaitDays`, `ringRequests`, `weddingHour`, `autoHousing`, `announceLifeEvents` | `config/RelationsConfig` |
| Tests | 48 JUnit tests: Phase 1's 21, plus life rules and spec formulas (11), colony clock (4), shipped event files (5), save format (7) |

## How time works: the colony clock

Every colony keeps its own hour counter (`core/life/LifeClock`, saved as marks `clock`, `seen`, `hour`). Each second the
scheduler compares the world's hour (`dayTime / 1000`) with the last one seen and moves the colony clock by the
difference, then lives the new hours one at a time, at most 6 per second.

* The clock only moves while MineColonies counts the colony as active, so an unloaded colony doesn't age.
* A jump backwards, or of more than 60 days at once (`/time set`), is not counted; the colony keeps its own count and the
  log says so. Without this, `/time set day` would strand cooldowns, engagements and deadlines in the future.
* Event deadlines are colony-clock hours (24 × window days from when the event fires). While no leader is online they move
  back one hour per hour (spec 11, `ignoreWhenOffline = false`).
* `RelationsService#today()` is now the colony-clock day. It equals the world day until the first clock jump.

## Numbers and formulas used

Spec formulas (exact, and checked by unit tests with worked values):

* Flirt, from the target's side: P = clamp(0.20 + A/200 + R/250 + 0.10·h − T/200, 0.05, 0.90). Test: A 40, R 25, T 20,
  h 0 → 0.20 + 0.20 + 0.10 − 0.10 = 0.40.
* Ask to court: P = 30% + (target Affinity ÷ 2)% + 10% per harmonizing pair, cap 90%. Test: Affinity 40 → 50%; 100 → 80%.
* Proposal: P = clamp(0.30 + 0.5·(R − 70)/30 + 0.3·(Trust − 60)/40, 0.10, 0.95). Test: R 85, Trust 80 → 0.30 + 0.25 +
  0.15 = 0.70; without a ring 0.70 − 0.15 = 0.55.

Mine (the spec gives no number), all in `LifeTuning` unless noted:

| What | Value | Why |
|---|---|---|
| Leisure hours | 6, 7, 12, 13, 17, 18, 19, 20 (config `leisureHours`) | MineColonies has no "leisure started" event (ground truth). 8 actions per adult per day. Fewer hours = slower romances. |
| Action weights | chat 3, favor 2, "win them over" 4, flirt 5 (+2 Romantic, −1 Reserved), court 9, date 7 (2 once married), propose 9, argue 0.1 + 0.5 per clashing pair + 0.2 Jealous + 0.5 if Tension > 50 | Tuned so the model meets the exit criterion with margin and arguments stay rare between compatible partners. |
| Chat | +2 Familiarity both ways; +1 Affinity if harmonizing ≥ clashing (60% on a tie), −1 if clashing wins (50%); +1 Trust once both have Affinity ≥ 30 | Small steps that compound. |
| Favor | +3 Affinity, +1 Trust from the helped one; +1 Affinity back | |
| Flirt and court only when the odds are fair | flirt only at P ≥ 0.35, court only at P ≥ 0.50 | See D13. |
| Flirt outcome | success +4 Romance both ways; failure +10 Tension and −3 Affinity on the target's side | |
| Court refused | +15 Tension (spec), "turned down" memory, 3-day cooldown | |
| Proposal refused | +10 Tension, memory, 5-day cooldown | |
| Ringless proposal | chance −0.15 | See D11. |
| Breakup while courting | after an argument with Affinity < 0 or Tension > 80; 7-day cooldown both ways | |
| Divorced pair | may start over after 14 days | Spec 3. |
| Reconcile after 7 days separated | P = clamp(0.25 + avgAffinity/200 + avgTrust/200 − avgTension/100, 0.05, 0.90), averages over both sides. Test: 40, 60, 30 → 0.45 | The spec says "resolves to reconciliation or divorce in 7 days" without odds. |
| Reconciled | −30 Tension both ways; shared home again | |
| Grief for children and close friends (Affinity ≥ 60 and Trust ≥ 50 toward the dead) | −6 happiness tapering over 5 days | "Smaller versions" in the spec. |
| Children of divorce | −6 happiness for 5 days | "Temporarily" in the spec. |
| Native MineColonies partners | start as Courting with at least Familiarity 40, Affinity 30, Trust 40, Romance 50 | They are already a couple in MineColonies (ground truth #5). |

**Happiness points to MineColonies.** A `happiness` effect is an `ExpirationBasedHappinessModifier` with weight
|points| ÷ 3 (clamped 0.3 to 6) and factor 2 (good) or 0 (bad). MineColonies' happiness is
min(10, 10 × Σ(factor × weight) ÷ Σ(weight)) over the modifiers whose factor is not exactly 1.0, times its research bonus
(`CitizenHappinessHandler` lines 139–156). The size of our effect therefore depends on the citizen. Worked example with
14.5 weight of MineColonies' own factors averaging 0.7 (happiness 7.0):

* +8 points: weight 2.67 → 10 × (0.7 × 14.5 + 2 × 2.67) ÷ 17.17 = 9.0 (+2.0)
* −15 points: weight 5 → 10 × 10.15 ÷ 19.5 = 5.2 (−1.8)
* −2 points: weight 0.67 → 6.7 (−0.3)

If all of MineColonies' own factors are exactly 1.0, they are all left out and one of ours alone sets happiness to 10 or
0. How often that happens in play is **UNVERIFIED**.

## Deviations from the spec

| # | Spec | Done instead | Why |
|---|---|---|---|
| D10 | Leisure time | Fixed clock hours, configurable | No leisure hook in MineColonies 1.1.1420. |
| D11 | "Proposer files a colony request for a Wedding Ring. Proposal happens on delivery." | The **Town Hall** files the request (one open at a time); the ring is taken from the Town Hall or a warehouse. With no ring after `ringWaitDays` (2), the citizen proposes anyway at −0.15 chance. | A citizen can only file a request through their workplace (`CitizenData#createRequest` line 1775 uses `getWorkBuilding()`), and a suitor may have none. Without the fallback a colony with no Blacksmith could never marry. |
| D12 | Dates are shared meals at a Restaurant/Tavern and leisure walks | Dates are abstract: stats, a first-date memory and heart particles over both. Nobody walks anywhere. | Making citizens path to a building needs their AI; Colony Minds owns pathing and autonomy. Possible later via Colony Minds. |
| D13 | Weighted roll over allowed actions | Flirting and asking to court are only "allowed" when the odds are fair (P ≥ 0.35 and ≥ 0.50); otherwise the citizen spends the hour chatting or doing a favor for the one they like. | With the raw roll most early flirts failed, Tension piled up and courtships rarely started; the model missed the exit criterion. Refusals still happen at the spec's odds. |
| D14 | Wedding: "couple requests feast items and asks the leader to host" | The Wedding Blessing fires as soon as the couple is engaged, with a 1-day window. The feast items are what the Grand feast choice needs (2 cakes + 12 food from `#colonyrelations:feast_food`, taken from the Town Hall and warehouses). | One fewer step that can stall; the leader sees the event straight away. |
| D15 | Ceremony "with off-duty citizens" | Chat line, hearts over the couple, cherry petals over the Town Hall at `weddingHour`. Guests get their effects without gathering. | Same reason as D12. |
| D16 | Wedding effects "couple +10 happiness for 5 days; guests +3" | Set per choice: Grand feast couple +15 for 7 days, guests +4; Simple ceremony couple +8, guests +3 (guests 5 days). | Event 1 gives its own numbers per choice; the base +10 would have been counted twice. |
| D17 | Unanswered events resolve to Ignore/default | Defaults where the spec has no Ignore: Wedding Blessing → Simple ceremony; Grief → Keep working; New Arrival → Parents name it; Housing Petition → Wait | Each event needs one. |
| D18 | Wedding Blessing Refuse: "−20 Loyalty, 50% Elopement" | If they don't elope, they ask again in 10 days (Postpone: 5 days, as in the spec). | Otherwise the couple stays engaged forever. |
| D19 | Elopement (event 12) | Stand-in until Phase 4: a quiet marriage, no wedding bonuses, −10 Loyalty each. | Event 12 is Phase 4. |
| D20 | Housing Petition "Upgrade/build Residence" | +6 Loyalty each and a 5-day promise; if they are still apart after it, each loses 5 Trust in the leader. No build order is placed. | Placing a work order for the player's buildings is not something the mod should do on its own. |
| D21 | Marital Dispute "Side with A" | Also −20 Tension between them | Without it Tension stays above 70 and the dispute comes back as soon as its 5-day cooldown ends. |
| D22 | Strain trigger "a Jealous partner witnessing a rival bond" | Not yet | Needs rivals and Jealousy (Phase 3 and 4). Tension and Trust triggers are in. |
| D23 | Grief: "Funeral at Graveyard" | No graveyard needed. "Half a workday lost" is −10% work speed for a day; same for the Naming celebration and Grand feast guests. | No hook to dock half a day of work (ground truth #7). |
| D24 | `eventFrequency` | Read but not used yet | Every Phase 2 event is caused by something that happened, none is random. It will scale the random events of Phase 4. |
| D25 | `eventPreview` FULL vs HINTS | FULL and HINTS both show the hint line; HIDDEN hides it | The hints already describe the effects; exact numbers can come with Phase 5's balance pass. |
| D26 | Who citizens court | `citizenPairing` = OPPOSITE (a man and a woman) by default, ANY available | The spec only sets the player pool (adult_female). MineColonies' own births pair a man and a woman. Flagged as Q8. |

## UNVERIFIED in game (with fallback)

| Item | Fallback if it misbehaves |
|---|---|
| Ring request shows at the Town Hall and a Blacksmith or the player can fill it | Proposals go ahead without a ring after 2 days; `ringRequests = false` turns requests off. |
| Blacksmith knows the ring recipe from `crafterrecipes` (MineColonies loads that folder from every namespace, `CrafterRecipeListener` line 31) | Hand recipe. |
| Moving couples between homes (`LivingBuildingModule`) | `autoHousing = false`; the Housing Petition still works on Wait. |
| `work_speed` | It is walking speed only: Speed I (+20% walk) or Slowness I (−15% walk), whatever the percent says. MineColonies' block-break delay (`AbstractEntityAIInteract#getBlockMiningTime` line 312) does not read Haste or Mining Fatigue, so the dig half most likely does nothing. Effect on output not measured (R8). |
| `leave_day` (pause) keeps the citizen fed and safe | Effect ends by itself; pause is undone at the end and re-applied hourly, never left on. |
| `depart` (same calls as a death, without the death) | Only reachable from Grief → Keep working (25% after 10 days). |
| Event window layout and portraits | If the window fails, events still run out to their default, and the chat alert and `/colonyrelations event list` still show what is waiting. |
| Happiness size (see above) | Points can be lowered in the event JSON without a rebuild. |

## Correction to Phase 1 (0.1.1)

The 0.1.1 fix said deaths were still handled because "MineColonies removes the data before the entity". **That was wrong.**
In `EntityCitizen#die` (1.1.1420) the entity is removed first (`this.remove(RemovalReason.KILLED)`, line 1589, which posts
`CitizenRemovedModEvent` while the citizen's data still exists), then `removeCivilian` runs (line 1654) and only then
`CitizenDiedModEvent` is posted (line 1660). `removeCivilian` on the citizen manager is called from nowhere else. So under
0.1.1 a dead citizen's records stayed in the save.

0.2.0 handles deaths from `CitizenDiedModEvent` (grief first, then the records are dropped), and once per session per
colony drops the records of any citizen MineColonies no longer has, with a log line naming them
(`LifePaths#sweep`). Docs 00 and the Phase 1 report are corrected.

## Save format

Schema 2. Only optional fields were added (`marks`, `pending`, `scheduled`, `timed`), so a Phase 1 save loads unchanged
(tested: `LifeSaveTest`). Going back to 0.1.x after 0.2.0 has saved is not supported: 0.1.x would log that the save is
newer, load what it understands and drop the Phase 2 fields on its next save.

## Not in Phase 2 (by the roadmap)

Player romance, dialogue window, Date Bench, Journal (Phase 3); the other 10 events, adoption, Social tab, family tree,
Reputation profile, the `grant` and `reassign` effects (Phase 4, with the events that use them); balance pass and dialogue
library (Phase 5).
