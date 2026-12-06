# 12 Phase 3: diplomacy core

Scott, 2026-12-06: "go to phase 3". Roadmap scope ([08](08-roadmap.md)): meeting nations, envoys, treaties, proposal
composer, ledger, Town Hall Nations tab, network, native alliance mirroring. Exit: sign and break each treaty in
game; the AI's answers match the formulas. Version `0.3.0-phase3`.

Everything here is between **a player's colony** (a player nation) and **an AI nation**. AI nations dealing with each
other is Phase 6.

## 1. What a player sees

| Where | What |
|---|---|
| Walking near an AI town (within `wakeRadius`, 160 blocks) | Chat: "You have met Kingdom of Aldford (Valeborn)". The nation is now known. |
| Town Hall, new **Nations** bookmark | Left page: the nations your colony knows, with standing and opinion. Right page: the selected nation (who they are, standing and every reason for it, treaties, proposals with a hint, gifts), or the ledger. Owner and officers only. |
| Right-click a townsperson, **[Diplomacy]** | The same proposals, renewals and gifts in person. They answer at once; no envoy is needed. Needs a colony of your own and Unfriendly or better with that town. |
| Chat | Answers to envoys, lost envoys, treaties ending in 5 days, treaties ended, withdrawn or lapsed, embargo declared or lifted, rank given or taken back in their towns. |

## 2. Meeting and what you know

A nation is known once a player comes within `wakeRadius` of one of its towns, once their envoy has been received,
or by hearsay: when you sign a treaty with a nation, it tells you about the AI nations it knows (its neighbours).

Insight per player and nation decides how much the page shows (spec: "revealed gradually"):

| Insight | How | Shown |
|---|---|---|
| 0 heard of | told by a treaty partner | name only; an envoy can introduce you |
| 1 met | visited a town, or your envoy arrived | culture, government, leader, towns, standing with reasons, treaties, proposals with hints |
| 2 dealt with | signed a treaty, or finished a task for one of their towns | their two character traits; the full score with `proposalPreview = FULL` |
| 3 trusted | reached Friendly | (nothing more yet; reserved for Phase 4 trade details) |

Officers use the better of their own insight and the colony owner's.

## 3. Opinion toward a player nation (`diplomacy/Diplomacy`)

```
towns    = 0.5 x mean over the AI nation's towns of what the town thinks of the player   (Reputations.own, see 10)
opinion  = clamp(base + sum of modifiers + towns, -100, 100)
trust    = clamp(relation trust + 0.5 x (mean town trust - 50), 0, 100)    (relation trust alone if you never talked to a town)
standing = the 7 tiers of 03, from opinion and trust
```

`base` is 0 for a player nation (it has no culture, government or character). So quests, conversations and tribute at
a nation's towns raise the nation's opinion of your colony, at half weight, and treaties and gifts do the rest.

**Worked example** (`DiplomacyCoreTest#opinionBlendsWhatTheTownsThink`): base 0, open borders in force (+8), two towns
that think 30 and 10 of you. towns = 0.5 x 20 = 10, opinion 18 (Cordial). Town trust 60 and 55: trust = 50 + 0.5 x 7.5 = 53.75.

## 4. Treaties (`diplomacy/Treaties`)

The seven treaty types and the acceptance formula are in [03](03-workstream-b-diplomacy-trade.md) B2 and B3. The
formula is unchanged; toward a player nation it uses the blended opinion and trust above.

| Step | Rule |
|---|---|
| Sign | Runs `durationDays` (marriage alliance: permanent). Opinion `+signOpinion` for as long as it runs. Ledger entry. You learn their character and hear of their neighbours. |
| Renew | In the last 10 days. They evaluate again (the treaty itself does not count as "already in force"). Accepted: `+durationDays`, counts as a kept agreement. |
| Expire | On its last day. Kept agreement: trust `+5 x (1 - trust/100)`, both sides' `treatiesKept + 1`. A chat warning comes 5 days before. |
| Break | From the Town Hall only, after a confirmation that shows the cost. Opinion `breakOpinion`, fading to 0 over 60 days; trust `+breakTrust`; your `treatiesBroken + 1`. |
| Lapse | A treaty whose prerequisite ended, and is not included in another treaty still in force, ends without penalty (a defensive pact without non-aggression). |
| Withdraw | The AI nation ends a treaty without penalty when your standing is two or more tiers below what the treaty needs. |
| Cooldown | A refused proposal of a type cannot be made again for 3 days. |

"In force" counts treaties included in another: an alliance includes open borders, the trade agreement,
non-aggression and the defensive pact.

**Worked examples** (`DiplomacyCoreTest`): a council (threshold 8) offered open borders by a nation it rates 20:
terms 3 + 2 - 3 = 2, relation 5, risk 3 x 0.5 = 1.5, U = 2 + 5 - 1.5 - 8 = -2.5, refused "want better terms"; at 40:
U = +2.5, signed for 60 days. Breaking non-aggression at trust 50: trust 15, opinion -40 fading to -20 after 30 days,
and the defensive pact lapses.

### What a treaty does in the world (Phase 3)

| Treaty | Effect now | Later |
|---|---|---|
| Open borders | You get MineColonies' **Friend** rank in every colony of that nation (open huts, use blocks, pick up items, teleport), and are set back when it ends. Only ranks this mod gave are taken back; a rank set by anyone else is never touched. | |
| Alliance | Includes open borders. With `mirrorNativeAlliance`, MineColonies' own colony diplomacy shows your colony and theirs as Allies **where the two are connected by gate houses** (MineColonies ignores the call otherwise), and Neutral again when it ends. | joint fortress (Phase 5) |
| Non-aggression | Prerequisite of the pact and the alliance. Opinion bonus. | AI-to-AI stakes (Phase 6) |
| Trade agreement | Opinion bonus only. | price x 0.95 (Phase 4) |
| Research exchange | Opinion bonus only. | research progress (Phase 4/5) |
| Defensive pact | Opinion bonus only (there is no war). | hook for war addons |
| Marriage alliance | Needs Colony Relations and `marriageAlliances`; permanent opinion +20. No wedding happens (deviation D4). | Q4 |

## 5. Envoys (`diplomacy/Envoys`)

From the Town Hall every proposal, renewal, gift and introduction travels with an envoy:

```
travel days = ceil(max(1, distance / caravanBlocksPerDay))          distance: your colony to their capital
answer day  = arrival + floor(government.decisionIntervalDays / 2)   council 2, merchant republic 1, monarchy 1, theocracy 2, tribal chiefdom 1
lost        = chance Caravans.risk(distance, caravanRiskPer1000, no road, hostile land if Unfriendly or worse, no escort), rolled when it leaves
```

One envoy per pair of nations at a time. The answer reaches you on the answer day (no return trip is simulated). A
lost envoy is reported on its arrival day; a gift it carried is gone. A capital in another dimension counts as 5000 blocks.

**Worked example** (`DiplomacyCoreTest#envoysTravelAnswerAndGetLost`): 2600 blocks at 1000 blocks per day = 3 days; a
council answers on day 3 + 2 = 5; road risk 0.05.

## 6. Gifts, embargo

- Gifts of 8, 24 or 64 of the currency item: opinion `+clamp(5 x ln(1 + amount / 4), 0, 20)` = +5.5, +9.7, +14.2,
  fading over 30 days. A new gift replaces the old one's bonus (the larger of the two counts); gifts do not stack.
- When the standing is **Hostile**, the AI nation declares an embargo: no treaty is accepted. It is lifted at Cold or
  better. The step posts `HostilityEvent("embargo")` first; a war addon can cancel it. Nothing attacks.

## 7. Ledger (`diplomacy/Ledger`)

Every meeting, proposal answer, signature, renewal, break, expiry, lapse, withdrawal, envoy, gift and embargo is
logged per nation (`ledgerSize`, 200). Entries store a translation key and arguments (`nation:<id>`, `treaty:<type>`,
`key:<translation key>`), so the page shows them in the reader's language with current names.

## 8. UI and network

- `ui/ClientEvents` (`ScreenEvent.Init.Post`, `EventPriority.LOWEST`) and `ui/TownHallTabs`: the bookmark is added to
  every `AbstractWindowTownHall` page with BlockUI's `Loader`, then all bookmarks (MineColonies' seven, Colony Trade's
  if present, ours) are re-spaced. No Mixin.
- `ui/WindowNations` extends MineColonies' `AbstractWindowTownHall` (**core class**, like Colony Trade's page). Its
  layout is `assets/minecolonies/gui/townhall/colonynations_layoutnations.xml`, because the town hall window loads
  pages from that folder.
- Two payloads, registered `optional()`: `NationsRequestPayload(colony, dimension, action)` client to server and
  `NationsViewPayload(colony, left rows, right rows, status)` back. The server builds every row
  (`core/NationsViews`): text plus an optional button whose action string comes back unchanged. The server checks
  the sender's rank in that colony (`Rank#isColonyManager`: owner or officer) and every rule again.
- The client splits text longer than three lines over several rows, so nothing is cut off.

## 9. Commands (op level 2)

`/colonynations diplomacy` lists your colony's known nations, standings, treaties and envoys.
`diplomacy meet <nation>`, `diplomacy opinion <nation> <-100..100>`, `diplomacy trust <nation> <0..100>` (set for
testing), `diplomacy propose <nation> <treaty>` (answered at once, printing every part of the formula) and
`diplomacy break <treatyId>`.

## 10. Tests

- Unit (`DiplomacyCoreTest`, 10 tests): the worked examples above, breaking and lapsing, the alliance covering its
  prerequisite, renewal and expiry, withdrawal and embargo, envoys, gifts, hearsay, save and load of envoys.
- In game (`DiplomacyGameTests#diplomacyLifecycle`, CI job "In-game tests", log lines `[colonynations-test] diplomacy`):
  a real AI colony and a player colony 1000 blocks apart. The Nations page registers the colony and refuses a player
  without rank; every treaty type is proposed and the answer compared with `U` recomputed from the datapack; open
  borders gives and takes back the Friend rank; the page packet survives its codec; treaties are broken through the
  page; an envoy arrives on the computed day; a lost gift envoy; renewal and expiry; withdrawal and embargo.
- **Not tested by CI:** the client window (there is no client on the test server). It follows Colony Trade's page,
  which works in Scott's game, but its first real run is in game. Native alliance mirroring needs two colonies joined
  by gate houses and is also untested.

## 11. Deviations from the spec

| | Spec | Phase 3 | Why |
|---|---|---|---|
| D1 | The envoy is a citizen who walks to the target | An abstract envoy with travel time and road risk | A real citizen cannot path through unloaded chunks to a town thousands of blocks away; keeping chunks loaded for it would break the "never force-load" rule. |
| D2 | Letters through a Messenger building or Postbox | Not built | It would be a second channel with the same delay as the envoy. Needs a new block and model; open question Q7. |
| D3 | World map view | Not built in this phase | The page lists nations instead. MineColonies has its own colony map window (`WindowColonyMap`, a core class); a nations layer there, or Xaero waypoints for known towns (Xaero's maps are in the pack), is open question Q8. |
| D4 | Marriage alliance | Treaty and opinion bonus only | Cross-colony marriage needs support in Colony Relations (Q4). |
| D5 | Settlement leader dialogue window | Chat menu on any townsperson (as in Phase 1+) | Same reason as [10](10-player-relations.md): no Mixin, works with every other mod's citizen window. |

## 12. Known limits

- A player with several colonies (and `groupPlayerColonies` off) speaks for the first one when talking in person. At a
  Town Hall, that colony's own nation is used.
- The Friend rank is checked once a minute and when a treaty changes; a town founded later gets it within a minute.
- Research exchange and defensive pact have no effect beyond opinion yet.
