# 03 Workstream B: diplomacy and trade

## B1. Opinion and standing

`opinion = base + Σ modifiers`, clamped to −100..100 (`diplomacy/Relations`).

- `base` = +10 same culture, +3 same government, and for every personality pair (each way) +2.5 if liked, −2.5 if disliked.
- Modifiers are FIXED (full value until they expire) or DECAY (linear to 0 at expiry); expired ones are pruned daily. Stacking modifiers have a max stack.
- Trust (0-100, starts 50): kept agreement `+5 × (1 − trust/100)`; broken agreement `−penalty`; below 50 it drifts +0.1 per day toward 50.

Seven tiers, three negative, Neutral, three positive (Scott, 2026-12-05). The same tiers are used between a town and
a player, see [10-player-relations.md](10-player-relations.md).

| Standing | Opinion from | Trust needed |
|---|---|---|
| Hostile | −100 | 0 |
| Unfriendly | −55 | 0 |
| Cold | −25 | 0 |
| Neutral | −10 | 0 |
| Cordial | 10 | 0 |
| Friendly | 35 | 40 |
| Allied | 65 | 60 |

Standing is the highest tier whose opinion **and** trust minimums are met (trust caps standing). Until 2026-12-06
there were six tiers (Hostile −100, Cold −49, Neutral −14, Cordial 15, Friendly 40, Allied 70); adding Unfriendly
moved the other thresholds so the seven bands are roughly even.

**Worked example** (`diplomacy/DiplomacyTest`): two Valeborn nations → base 25. Trust 50 → kept agreement → 52.5; a broken agreement (−25) → 27.5; one day of drift → 27.6.

## B2. Treaties

7 datapack treaties: trade agreement, open borders, non-aggression, research exchange, defensive pact, alliance, marriage alliance (needs Colony Relations). Each has a minimum standing, duration, `risk`, value `factors` (trade, peace, security, knowledge, prestige, independence), sign/break opinion and trust effects. Governments may forbid some (council and merchant republic: no marriage; theocracy and tribal chiefdom: no research exchange).

## B3. Will the AI accept? (`diplomacy/ProposalEvaluator`)

Hard refusals first: embargo, already active, required mod missing, government forbids, standing too low, missing prerequisite treaty.

`U = V_terms + V_relation + V_needs − V_risk − threshold`

- `V_terms = Σ factor_f × Π_personality values[f]`
- `V_relation = 0.25 × opinion + 0.15 × (trust − 50)`
- `V_needs = 8 × neediest resource need` if the treaty has a trade or aid factor
- `V_risk = treaty.risk × (100 − trust) / 100`
- `threshold = government.acceptanceThreshold × aggressiveness`

Accept if U ≥ 0. The refusal reason is the weakest component (shown as a hint with `proposalPreview = HINTS`).

**Worked examples** (`DiplomacyTest`): a mercantile + opportunistic Sunreach nation offered a trade agreement: terms 16.24, relation 5, needs 4, risk 2, U = 17.24, accepted. An isolationist + proud Stonehold council offered open borders: U = −10.26, refused with "want better terms".

### Built in Phase 3

Meeting and insight, the opinion an AI nation has of a player's colony (which adds what its towns think of the player), the treaty lifecycle (sign, renew, expire, break, lapse, withdraw, cooldown), envoys, gifts, embargo and the ledger are specified with worked examples in [12-phase-3.md](12-phase-3.md). The formula above is used unchanged.

## B4. Trade prices (`trade/Prices`)

- `market = clamp(1 + e × need − e × surplusShare, 0.5, 2)`, `surplusShare = min(1, surplus / (14·use + 1))`, `e` = the good's elasticity
- relation multiplier: Unfriendly 1.40, Cold 1.25, Neutral 1.10, Cordial 1.00, Friendly 0.95, Allied 0.90; no trade when Hostile or under embargo
- trade agreement × 0.95; dealing with a rival's partner × 1.15
- `buy = basePrice × market × relation × modifiers`, `sell = buy × 0.8`

**Worked example** (`trade/TradeTest`): bread (base 0.25 emerald) from a cordial settlement that needs food costs 0.33, sells back 0.26; from an allied settlement in surplus with a trade agreement 0.15.

## B5. Caravans (`trade/Caravans`)

`days = max(minDays, distance / (1000 × (road ? 1.5 : 1)))`, the same 1000 blocks per day as Colony Trade. `risk = 0.02 × distance/1000 × (road 0.25) × (hostile land 1.5) × (escort 0.7)`, capped at 0.5.

Worked example (`TradeTest`): 2500 blocks without a road = 2.5 days, risk 0.05; on a road 1.67 days, risk 0.01.

### Built in Phase 4

Markets per town (keep a week's use, sell the rest, buy into free storage, pay from a purse), caravans that carry goods to and from the player's warehouse after whole days on the road, weekly contracts under a Trade Agreement, and the opinion that trade earns are specified with worked examples in [13-phase-4.md](13-phase-4.md). The B4 prices and the B5 risk formula are used unchanged; caravans round days up to whole days (no roads before Phase 5).

## B6. Events

14 datapack events (aid request, border dispute, refugees, caravan attacked, envoy insulted, festival invitation, project overrun, take sides, smuggling, scholar exchange, treaty renewal, leader change, plague rumor, gift received), each with 3-4 choices that all have a cost and a benefit, and a default choice if the player does not answer within `responseDays`. Effect types are listed in `tools/textgen/events.py` and checked by `tools/validate_data.py`.

Built in Phase 6 ([15-phase-6.md](15-phase-6.md)): the daily roll (`eventFrequency` per week, only while the owner is online), triggers per event, the chat card and Town Hall pages, defaults that never take anything, effects on the real colony (warehouse, caravans, happiness, newcomers, research), AI-to-AI diplomacy (B6 of the spec: the same treaty rules among AI nations at a lower frequency, incidents, embargoes, trade, news to players who know both) and leader changes.

## B7. Hostility stops short of war

Hostile nations can embargo, close borders and protest; Colony Nations never attacks. Each hostile step posts `HostilityEvent` (cancellable) so a war addon can take over. `mapHostileRank` (off) would give hostile players MineColonies' Hostile rank in AI colonies; MineColonies guards attack Hostile-rank players (`core/colony/permissions/Permissions.java:233`, `core/colony/pvp/AttackingPlayer.java:63`), so it stays off by default.
