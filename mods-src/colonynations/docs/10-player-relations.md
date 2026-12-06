# 10 Player relations, quests and town life

Added 2026-12-06 at Scott's request (2026-12-05): "the relation of the settlement to the player [should] range between
7 different states, 3 positive, 3 negative, and a neutral relation that the player can then have a event such as a
quest for a material, a correct dialogue choice depending on culture of town, etc. The towns should be fully
functional that spawn, with the strength of the town scaling with average town building tier and population size."

Everything here can be switched off: `player_relations.enablePlayerRelations` and `town_life.enableTownLife` in
`serverconfig/colonynations-server.toml`.

## 1. Standing of a town with a player (`diplomacy/Reputation`, `diplomacy/Reputations`)

Each AI town keeps one reputation per player: a lasting **base**, decaying **modifiers**, and **trust** (0-100,
starts at 50). The standing uses the same seven tiers as nations ([03](03-workstream-b-diplomacy-trade.md) B1):

| Standing | Opinion from | Trust needed | What the town does |
|---|---|---|---|
| Hostile | −100 | 0 | No conversation. Only tribute. |
| Unfriendly | −55 | 0 | Talks; asks for tribute instead of work. |
| Cold | −25 | 0 | Talks; gives material quests. |
| Neutral | −10 | 0 | as Cold (a new player starts here) |
| Cordial | 10 | 0 | as Cold; quest rewards +5 % per tier above Neutral |
| Friendly | 35 | 40 | as Cordial |
| Allied | 65 | 60 | as Cordial |

```
own(s, p)     = base + Σ modifiers at s
opinion(s, p) = clamp(own(s, p) + 0.25 × Σ modifiers at the nation's other towns, −100, 100)
```

Word travels: a quarter of what you did at one town counts at its sister towns (the base does not spread).

| Event | Modifier | Lasting base | Trust |
|---|---|---|---|
| First meeting | | ½ × the nation's opinion of your own colony, if they have a relation, else 0 | |
| Good conversation answer | +2..+8 for 30 days | | +1 |
| Bad conversation answer | −2..−8 for 30 days | | −1 |
| Quest finished | +10 for 60 days | +2 (up to +40) | +5 × (1 − trust/100) |
| Tribute paid | +15 for 60 days | +1 (only up to 0) | |
| Quest failed (deadline passed) | −6 for 30 days | −2 (down to −40) | −5 |
| Hurting a townsperson (at most once per 5 s) | −5 for 20 days | | |
| Killing a townsperson | −25 for 60 days | −5 (down to −40) | −10 |

Modifiers decay linearly to 0; at most 3 of the same kind count at once. Trust below 50 drifts back +0.1 a day.

**Worked example** (`ReputationTest`): a quest at Aldford (+10) and a good answer there (+6): Aldford opinion 16
(Cordial), its sister town Bramford 0.25 × 16 = 4 (Neutral). Killing one Aldford citizen and hurting another:
−25 − 5 − 5 (base) = −35, Unfriendly, trust 40.

How far it can go: trust passes 60 after 5 finished quests (50, 52.5, 54.9, 57.1, 59.3, 61.3). The lasting base
reaches +10 after 5 quests and the +40 cap after 20. One quest a day for three days gives about +29 from quest
modifiers, and a good conversation up to +8 more, so Friendly (35) is reachable in the first week and Allied (65)
once the base is above about 30 (15 or more quests). Hostile (below −55) takes killings or many failed quests.

## 2. Town strength (`settlement/Strength`)

```
averageLevel = total building levels / number of buildings
strength     = round(population × (0.5 + 0.5 × averageLevel))
rank         = Weak (0+), Modest (10+), Strong (30+), Mighty (70+)
skillTarget  = clamp(round(4 + 5 × averageLevel + strength / 20), 5, 40)
```

| Example (`StrengthTest`) | People | Avg level | Strength | Rank | Skill target |
|---|---|---|---|---|---|
| Hamlet | 3 | 1 | 3 | Weak | 9 |
| Village | 10 | 2 | 15 | Modest | 15 |
| Town | 25 | 3 | 50 | Strong | 22 |
| City | 50 | 4 | 125 | Mighty | 30 |

Strength sets quest size and tribute, the skill citizens are trained to, and is shown when you talk to the town.

## 3. Talking to a town (`core/TalkService`)

Right-click any citizen of an AI town (not sneaking; sneaking keeps MineColonies' own interaction). The chat shows
the town, culture, tier, nation, strength, your standing (opinion, trust), and a line from that citizen picked from
the 20 lines for its culture and your standing (`colonynations.dialogue.<culture>.<standing>.<n>`). Below are
clickable options:

- **[Talk]** (Unfriendly or better, once per in-game day per town): one of 12 conversations (section 4).
- **[Ask for work]** (Cold or better) or **[Ask what they demand]** (Unfriendly, Hostile): a quest offer with
  [Accept] / [Decline]. Declining means no new offer from that town until tomorrow.
- **[Hand over ...]** while a quest is open: takes the items from your inventory and pays the reward.
- **[Leave]**.

Clicks run `/colonynations talk <token> <action> [option]` (no permission needed). The token belongs to that one
conversation, expires after 5 minutes, and stops working if you walk more than 24 blocks away. All other
`/colonynations` subcommands still need op level 2. Admin helpers: `/colonynations reputation <town>` and
`/colonynations reputation <town> set <opinion>`; `/colonynations inspect <town>` lists strength and reputations.

## 4. Culture conversations (`event/Encounters`, data `encounters/*.json`)

Every answer shows one or more virtues. Each culture weighs virtues from −1 to 1 (`virtues` in the culture JSON):

| Culture | Likes | Dislikes |
|---|---|---|
| Valeborn | generosity 1, humility 0.8, the old ways 0.6, piety 0.4, honesty 0.3 | mockery −1, boasting −0.8, haste −0.6, hard bargaining −0.4 |
| Northfolk | courage 1, honesty 1, boasting 0.4, hard bargaining 0.2 | flattery −1, mockery −0.4, humility −0.3 |
| Sunreach | hard bargaining 1, curiosity 0.6, flattery 0.4, generosity 0.3, honesty 0.2 | mockery −1, haste −0.4, the old ways −0.2 |
| Jadecourt | the old ways 1, humility 1, piety 0.6, flattery 0.2 | haste −1, boasting −1, mockery −1 |
| Stonehold | the old ways 0.8, honesty 0.8, hard bargaining 0.6, courage 0.4 | flattery −0.8, haste −0.5, curiosity −0.4 |

```
delta    = round(clamp(6 × Σ culture weights of the answer's virtues, −8, 8))     opinion, decays over 30 days
reaction = good if delta ≥ 2 (trust +1), bad if delta ≤ −2 (trust −1), else indifferent
```

After a good or bad reaction the chat names the virtue that mattered most ("The Northfolk frown on flattery."), so
players learn each culture. `tools/validate_data.py` and `EncounterTest` check that in every conversation every
culture has at least one answer it likes and one it dislikes, so the right answer always depends on the town.
Conversations already used with you are avoided for the next 6.

**Worked example** (`EncounterTest`): in the market, haggling hard pleases a Sunreach trader (thrift 1.0 → +6) and
offends a Valeborn one (−0.4 → −2.4 → −2); paying in full and thanking them is +8 in Valeborn (1.8 × 6 = 10.8,
capped) but −2 with the Northfolk (humility −0.3 → −1.8 → −2).

Opinion change of every answer (generated from `tools/textgen/encounters.py`):

| Conversation | Answer | Valeborn | Northfolk | Sunreach | Jadecourt | Stonehold |
|---|---|---|---|---|---|---|
| arrival_custom | follow_custom | +8 | -2 | -1 | +8 | +5 |
| arrival_custom | toast_boldly | -5 | +8 | 0 | -6 | +2 |
| arrival_custom | ask_meaning | +5 | -2 | +4 | +6 | -2 |
| arrival_custom | decline_hurry | -4 | 0 | -2 | -6 | -3 |
| elder_story | listen_quietly | +8 | -2 | -1 | +8 | +5 |
| elder_story | ask_questions | 0 | 0 | +4 | 0 | -2 |
| elder_story | tell_own_story | -5 | +2 | 0 | -6 | 0 |
| elder_story | correct_details | -4 | +4 | -5 | -6 | +5 |
| market_haggle | haggle_hard | -2 | +1 | +6 | 0 | +4 |
| market_haggle | pay_full | +8 | -2 | +2 | +6 | 0 |
| market_haggle | honest_price | +2 | +6 | +1 | 0 | +5 |
| market_haggle | mock_price | -8 | -2 | -8 | -8 | -3 |
| shrine | leave_offering | +8 | 0 | +2 | +4 | 0 |
| shrine | bow_and_pass | +8 | -2 | -1 | +8 | +5 |
| shrine | ask_plainly | +2 | +6 | +5 | 0 | +2 |
| shrine | walk_past | -4 | 0 | -2 | -6 | -3 |
| contest | join_and_win | -5 | +8 | 0 | -6 | +2 |
| contest | join_and_lose | +5 | +4 | 0 | +6 | +2 |
| contest | place_bet | -2 | +1 | +8 | 0 | +1 |
| contest | flatter_champion | 0 | -6 | +2 | +1 | -5 |
| contest | decline_hurry | -4 | 0 | -2 | -6 | -3 |
| dispute | follow_custom | +8 | -2 | -1 | +8 | +5 |
| dispute | plain_truth | +2 | +8 | +1 | 0 | +7 |
| dispute | broker_deal | -2 | +1 | +8 | 0 | +1 |
| dispute | settle_quickly | -4 | 0 | -2 | -6 | -3 |
| leader_praise | praise_lavishly | 0 | -6 | +2 | +1 | -5 |
| leader_praise | honest_critique | +2 | +8 | +1 | 0 | +7 |
| leader_praise | admire_tradition | +6 | 0 | -1 | +8 | +5 |
| leader_praise | ask_cost | -2 | +1 | +8 | 0 | +1 |
| leader_praise | scoff | -8 | 0 | -6 | -8 | 0 |
| lost_tool | help_search | +8 | -2 | +2 | +6 | 0 |
| lost_tool | sell_yours | -1 | +7 | +7 | 0 | +8 |
| lost_tool | scold | -4 | +4 | -5 | -6 | +5 |
| lost_tool | hurry_on | -4 | 0 | -2 | -6 | -3 |
| feast_toast | toast_ancestors | +6 | 0 | -1 | +8 | +5 |
| feast_toast | toast_host | +6 | -6 | +4 | +1 | -5 |
| feast_toast | toast_deeds | 0 | +6 | 0 | 0 | +2 |
| feast_toast | toast_profit | -2 | +1 | +6 | 0 | +4 |
| feast_toast | joke_cooking | -6 | -2 | -6 | -6 | 0 |
| danger_tale | offer_hunt | +6 | +6 | +2 | 0 | +2 |
| danger_tale | ask_reward | -2 | +1 | +6 | 0 | +4 |
| danger_tale | advise_prayer | +7 | -2 | 0 | +8 | 0 |
| danger_tale | study_tracks | 0 | 0 | +4 | 0 | -2 |
| danger_tale | laugh_fear | -8 | 0 | -6 | -8 | 0 |
| new_idea | praise_invention | 0 | -6 | +6 | +1 | -7 |
| new_idea | warn_old_ways | +4 | 0 | -1 | +6 | +5 |
| new_idea | test_it | 0 | +6 | +4 | 0 | 0 |
| new_idea | ask_price | -2 | +1 | +6 | 0 | +4 |
| new_idea | mock_it | -6 | -2 | -6 | -6 | 0 |
| funeral | pay_respects | +7 | -2 | 0 | +8 | 0 |
| funeral | speak_honestly | +2 | +6 | +1 | 0 | +5 |
| funeral | give_gift | +6 | 0 | +2 | 0 | 0 |
| funeral | keep_moving | -4 | 0 | -2 | -6 | -3 |

## 5. Material quests and tribute (`quest/Quests`)

```
Supply (Cold and better):
  resource = the town's neediest resource if its need is above 0.2, else drawn with weight need + 0.1
  good     = one of that resource's trade goods
  amount   = perUnit × (1 + strength/20), rounded up to a multiple of 8, at most 8 × perUnit, at most 4 stacks
  reward   = ceil(basePrice × amount × (1.25 + 0.05 × standing level))      in the currency item (emerald)
  due      = 5 days
Tribute (Unfriendly, Hostile): pay min(64, 4 + strength/5) currency, due in 7 days.
One quest at a time per town; a new one the day after the last ended. The delivered goods go into the town's stock.
```

**Worked example** (`QuestTest`): a Neutral village of 10 people, average building level 2 (strength 15), short of
food: bread × ceil(16 × 1.75) = 28 → 32, reward ceil(0.25 × 32 × 1.25) = 10 emeralds, due in 5 days. Friendly:
ceil(0.25 × 32 × 1.35) = 11. The same village when Unfriendly demands 4 + 15/5 = 7 emeralds of tribute. A cake
quest (stack size 1) asks for at most 4 cakes.

## 6. Town life (`core/TownKeeper`)

MineColonies runs the citizens of a real AI town (jobs, building, sleep) while a player is near (the colony is
ACTIVE). Every `townLifeIntervalTicks` (default 1200 = 1 minute), and once when a town wakes:

- **Moving in**: citizens are added until the colony has min(abstract population, beds) of them, at most
  `newCitizensPerRun` (2) per update, using `ICitizenManager#spawnOrCreateCivilian(null, level, [town hall], force)`.
  MineColonies' own move-in needs an online owner, which an AI town never has.
- **Food**: a citizen below saturation 10 (of 20) with no food in its inventory gets up to 4 bread, paid from the
  town's abstract food stock (1 unit = 16 items). With an empty stock a starving citizen (below 4) still gets 1.
- **Skills** (`trainCitizens`): if a citizen's average skill is below the town's skill target, every skill is
  raised by the difference (`ICitizenSkillHandler#incrementLevel`), which keeps the citizen's strengths and
  weaknesses. Skills are never lowered.

The abstract population is not overwritten from the real colony (deviation D3 in [phase-1-report](phase-1-report.md)).

## 7. Not done (possible follow-ups)

- Hostile players are not added to MineColonies' Hostile rank, so guards do not attack on sight (`mapHostileRank`,
  open question Q5 in [09](09-risks-open-questions.md)).
- No Town Hall tab yet; everything is in chat.
- Quests only ask for the shipped trade goods (20 items); more come with Phase 4 trade data.
