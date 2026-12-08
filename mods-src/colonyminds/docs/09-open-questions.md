# 09. Open questions

Things I could not verify or that are Scott's decision. Nothing here was guessed into the code: where a choice was needed, the safest option is the default and the question stays open.

| # | Question | Why it matters | Current default |
|---|---|---|---|
| Q1 | Should we propose a small path-cost hook to MineColonies upstream (e.g. an `IPathCostModifier` registry called from `AbstractPathJob#computeCost`)? | It would replace our navigator subclass (core class) with API, the route MineColonies' `AGENTS.md` recommends. It is a public PR to their repo, so it needs your OK. | Not proposed |
| Q2 | Should Colony Minds ever write MineColonies' partner field (`relationships.writePartnerToMineColonies`)? | Writing it changes who MineColonies picks as parents for new children. | `false`: we only mirror it |
| Q3 | Will Pathfinding Edition ever be added to the pack? | With it present we defer to it (AUTO → DEFER). LAYER mode with it is untested. | DEFER when detected |
| Q4 | Autonomous upgrades: is a count/level budget enough, or do you want an item-value budget? | MineColonies doesn't expose a reliable "cost of this upgrade" before the builder resolves its requests, so an item budget can't be enforced up front. | 1 upgrade per 7 days, max level 3, REQUEST mode by default |
| Q5 | Is reading block light from MineColonies' path thread safe? | Needed for the "unlit at night" cost. Vanilla light reads off-thread are not documented as safe. | `darkPenalty = false` |
| Q6 | Does the Mind bookmark sit well under the citizen tabs (y = 222) in your GUI scale? | Position was derived from `nav.xml`, not checked in game. | As is; fix after your screenshot |
| Q7 | MindOfTheColony for 1.21.1: its source is not public, so its Mixin targets are UNVERIFIED. Is it something you might add? | Only matters if you install it. | No special handling |
| Q8 | Final mod name and id. "Colony Minds" / `colonyminds` is a working title. | Changing the id later renames the save file and lang keys. | `colonyminds` |
| Q9 | Text display defaults: bubbles + Mind-tab log, chat only for raids. OK? | Chat lines can feel spammy in a big colony. | As described |
| Q10 | Are you OK running an addon that MineColonies' team says they don't support (no Mixins, but core-class calls)? | It may affect support you get from them (Risk R0). | Built as design only until you say go |

## Single-player audit (Realm Ledger, 2026-12-08)

Scott approved applying the audit's fixes ("Yes, apply them", 2026-12-08 17:35Z) and answered Q-L1 "a slept night is a day". What changed in Colony Minds (source: `mods-src/colonynations/docs/ledger/single-player-audit.md` section 4, `audit-specs-evidence.md` 4.13):

| Item | Change | Where |
|---|---|---|
| SP-2 / CR-CM-1 | Autonomous upgrades no longer wait for an "online manager". The requester is the owner, else a MANAGE_HUTS player, else the single-player host (stand-in owners) | `ApprovalService#requester`, doc 03 B4, test plan G-B4 |
| CR-CM-2 | Timers written in ticks (they already were in code) | docs 02, 03, 04 |
| CR-CM-3 | Performance target stated for client + integrated server on one PC | doc 06 |
| CR-CM-4 | Settings described as world settings (per-world copy in `serverconfig/`); not editable in game yet, see Q11 | doc 01 |
| SP-3 / CR-CM-5 | Day rule: `floor(dayTime / 24000)`, so a slept night is a day (Q-L1). Daily decisions and the 7-day budget use it; save schema 2 stores the budget as day indices | `core/GameDays`, `CareerAndUpgradeAdvisor`, `ApprovalService`, doc 03 B3 |
| CR-CM-6 | spark report saved to file, not uploaded | doc 06 |
| CR-CM-7 | Chat lines go to the player by distance only; the MANAGE_HUTS guard on Approve stays (it keeps AI faction colonies read-only) | `TextDisplay`, docs 03, 04 |

**Q11.** Should Colony Minds' settings appear on the Realm Ledger's World Settings page? Today that page lists only Colony Nations' configs; it would need a small hook in the Ledger. Default: not listed, edit `colonyminds-server.toml` (or its copy in the world's `serverconfig/`).
