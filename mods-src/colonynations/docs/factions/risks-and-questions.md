# Factions (spec 02): risks and open questions

Spec 00 Rule 11: every `UNVERIFIED` item and open design question is listed here; the stated default is used and
flagged until Scott decides.

## Risks

| Id | Risk | Impact | Handling |
|---|---|---|---|
| R-F1 | MineColonies lets a player own one colony through its UI (`CreateColonyMessage.java:156-160`, ground truth section 1) | A player's faction grows past one colony only through other members, colonies made by commands or other mods, or later specs (outposts 05, capture) | Factions hold settlements by Colony Nations' record (`Settlement.nation`), not by MineColonies ownership |
| R-F2 | `allowinfinitecolonies` is called "buggy" in MineColonies' own config text | A player who abandons and refounds may leave a stale record | Deleted colonies are removed through `ColonyDeletedModEvent`; abandoning without deleting keeps the record (I cannot confirm what abandoning does to the colony's owner) |
| R-F3 | Panel key clash across the ~378-mod pack | Two actions on one key | Resolved for Scott's pack: `options.txt` showed O taken (Iris), so the default is comma ([keybinds.md](keybinds.md)). Any other mapping on the key is logged at the first tick |
| R-F4 | Leader portraits: the MineColonies citizen renderer for an entity with no client colony is `UNVERIFIED` (code reading: `RenderBipedCitizen` and `EntityCitizen#getCitizenDataView` handle a missing colony, but it is not seen in game yet) | Blank portraits | If the model cannot be made, the card shows a vanilla banner in the nearest dye colour (design section 11.5). A blank but created model is not detected; check it in game |
| R-F5 | Citizen migration and research sharing between colonies are `UNVERIFIED` | Spec 02 section 2 network effects | Phase 3 uses the fallbacks (design 12.7, 12.8): abstract migration and a building-speed bonus, both only in towns Colony Nations simulates; MineColonies colonies and research are never changed |
| R-F6 | The Nations page acts for the faction of the colony it is opened in. Any colony manager (Officer or owner) of that colony can propose treaties for the whole faction, and Lords are Officers in every faction colony (MineColonies makes Officer a colony manager: `core/colony/permissions/Permissions.java:189`) | A Lord can sign treaties for the faction | Unchanged in Phase 1. Who may conduct diplomacy is Q-F3 |
| R-F7 | Treaty-based colony ranks (open borders: Friend in the AI colony) still go to the faction's Sovereign only (`DiplomacyService#syncBorders` reads `ownerUuid`) | Lords and Members of a faction with open borders do not get the Friend rank in AI colonies | Resolved in Phase 3: every member gets it (design 12.11) |
| R-F8 | Grouping older saves ends the extra factions; their relations with AI factions are not merged into the kept one | A player with several old colony-nations keeps only the oldest one's relations | Accepted simplification (design section 2.2); the ended factions' records stay in the save |
| R-F9 | A member the server has never seen has no profile name; MineColonies stores a name with each permission entry | The colony's permission list shows the UUID instead of a name for that player | Cosmetic; the name is written as soon as one is known on the next grant |
| R-F10 | AI-to-AI introductions made when a settlement is founded (`Founding.java:231-232`) do not post `FactionMetEvent` | Listeners miss AI-to-AI first contact | Player first contact (the case the panel needs) does post it; AI-to-AI is added in Phase 4 if a goal needs it |
| R-F11 | Capital transfer: connectivity (step 3) is skipped and distance is straight-line, not "cost distance" (spec 08 section 1.3) | A different capital than the full rule would pick when tier and population tie | Connectivity exists since Phase 3 but is measured to the capital that was lost, so the rule still skips it; spec 08 defines the step. Cost distance with spec 03 territory or spec 08 |
| R-F12 | Capital-loss effects (Legitimacy and Stability shock, leader moving, outposts eligible last) are not built | Losing a capital has no cost yet | Spec 08 Phase 1 |
| R-F13 | The portrait's look (gender, face) comes from the leader's seed, not stored leader data, and the texture style stays "default" | A leader's portrait may not match their name or culture | Simplification (design section 11.5); stored leader looks can come with Government Phase 3 (leader portraits) |
| R-F14 | Religion, goals, Balance of Power bars, territory, treasury and outposts are not built | Those panel rows say "none yet" or "not measured yet" | Filled in by specs 07, 02 Phase 4, 04, 03, 06 and 05 |
| R-F15 | Faction members share all their knowledge of other factions at once (insight is the best of any member) | A new member learns everything the faction knows when they join | Simplification of spec 02 section 2 "Knowledge", which gives no rate |
| R-F16 | The panel refreshes every 5 seconds while open and sends up to 512 cards | Network cost on a server with very many factions | 512-card cap; the list is small in a single-player world |
| R-F17 | Network effects change only towns Colony Nations simulates (design 12.10) | Player colonies get connectivity and a role on paper but no freight, migration or bonus | MineColonies is the truth for real colonies; freight between real colonies belongs to Colony Freight (Logistics spec) |
| R-F18 | "Passes another faction's settlement" (radius + 200 blocks) stands in for territory and route safety | A route skirting a hostile town just outside 248 blocks is safe; hazards are ignored | Spec 03 borders and Colony Minds' hazard map replace it |
| R-F19 | Roads are abstract (no blocks placed) and only AI factions build them | A player sees no road in the world; player factions never get the road bonus | Q-F13 |
| R-F20 | Roles are picked from buildings, not by the Government's ministries | The faction cannot choose a role | Government Phase 3 (ministries) |
| R-F21 | Shared treasury is not built | Spec 02 section 2 lists it first | Needs spec 06 (emerald economy) |
| R-F22 | Spec 02 lists the Sultanate under Faith Propagation; no source read for this pass documents it (`UNVERIFIED`) | The Sultanate's faith weight stays 1, so Ottoman-styled factions rarely pick Faith Propagation | Raise it once a source is cited in Historical Basis section 14 |
| R-F23 | Not every AI decision logs a goal reason (spec 02 section 4.1 asks for every one) | Joins and raids are logged in goal terms; treaty, road and build choices are not | Treaty choices show the goal interaction in the panel; add history lines when Government ministries (Phase 3) make the choices |
| R-F24 | send_missionaries and demand_tribute are read by no AI yet; raids are abstract bad incidents (Opinion only) | Faith and Hegemony act through treaty values and Opinion only | Religions (spec 07), vassals (spec 04 / Government Phase 4) and war rules read them |
| R-F25 | Terrain comes from 17 biome samples; river, forest and beach tags (`BiomeTags.IS_RIVER`, `IS_FOREST`, `IS_BEACH`, `IS_DEEP_OCEAN`, `IS_BADLANDS`, `IS_MOUNTAIN`) are checked by the compiler only | A thin river or coast between samples is missed; a modded biome without vanilla tags counts as nothing | Cached per capital; the probe loads no chunk. A wrong tag name fails the CI build |
| R-F26 | Goal weights, interaction values and modifiers are first-pass balance numbers | Goals may over- or under-steer the AI | Phase 5 checked them without changes (design 14.2, 14.3): every goal is the primary goal of 5.8% to 13.3% of new factions, and the soak meets the spec's three checks. `GoalBalanceTest` and `FactionSoakTest` now guard this. Real play may still show other effects |
| R-F27 | The soak's tick cost is measured in a pure test (cloud sandbox and CI runner), without Minecraft or MineColonies loaded | The cost on Scott's PC with a real world is not measured | The steps run once per in-game day at dawn; mean day about 2.5 ms, worst warm day under 16 ms in five sandbox runs; `/colonynations perf` measures the live cost in game |
| R-F28 | Package names differ from spec 02 deliverable 4 (labelled simplification) | Someone looking for `goal` or `net` finds them under `faction` and `network` | Map in design section 14.5 |
| R-F29 | The soak reports wars as 0 because war is not built; goals alone cannot reach Hostile (Opinion cap 25) | Spec 02's "wars" count stays empty until war rules exist | Raids, embargoes and Hostile pairs are reported instead (design 14.3); war comes with Government Phases 4 and 5 and spec 04 |

## Open questions (defaults in use)

| Id | Question | Default used (flagged) |
|---|---|---|
| Q-F1 | Panel keybind | Comma (changed from O after reading Scott's `options.txt`: O is Iris' shader key, every letter is bound) |
| Q-F2 | How does the Sovereign's seat pass to another player? Can the Sovereign leave? | The Sovereign cannot leave while there are other members |
| Q-F3 | Which members may conduct diplomacy for a player faction? | Unchanged: any colony manager of the colony the Nations page is opened in |
| Q-F4 | How long does an invitation last? | 7 days (`factions.inviteDays`) |
| Q-F5 | How much Stability does a faction lose when a member leaves? | 5 points on the 0 to 100 scale (`factions.leaveStabilityPenalty`) |
| Q-F6 | Spec open decision: can a player belong to more than one faction? | No (spec default) |
| Q-F7 | Spec open decision: when a member leaves | They take their settlements after a 3-day cooldown (spec default) |
| Q-F8 | Spec open decision: can AI factions recruit player settlements as vassals? | Only by a treaty the player accepts (spec default; vassal treaties come with Government Phase 4 or spec 04) |
| Q-F9 | Spec 08 open decision: what happens with no settlements left? | The faction is destroyed (ends) (spec 08 default) |
| Q-F10 | Should a player faction choose its capital once (spec 08 section 1.1 selection window)? | First colony; the selection window comes with spec 08 |
| Q-F11 | How exact is a settlement's location before a visit? | Rounded to the nearest 250 blocks; exact once the player or a fellow member came within `simulation.wakeRadius` (160) blocks |
| Q-F12 | Can the player pin favourite factions? | Yes, per player, stored in the save (spec 02 does not ask; added for long lists) |
| Q-F13 | How do player factions build roads (spec 02 section 2 says "Joint-project road type from Factions core")? | Not yet: only AI factions build abstract roads. A player road project (cost, where, whether blocks are placed) needs a design choice |
| Q-F14 | Should a cut-off settlement cost Stability for player factions too? | Yes, 0.25 a day per cut-off settlement for every faction (`factions.network.cutOffStability`) |
| Q-F15 | Should a player faction have goals (shown, or steering its AI towns)? | No: only AI factions choose goals; a player faction's panel says it sets its own course |
| Q-F16 | How much of an AI faction's goals does a player see? | Nothing until dealings (DEALT), the primary goal after dealings, both goals and the reason once trusted |
| Q-F17 | How evenly should goals spread across new AI factions? | Every goal is the primary goal of at least 3% and at most 20% of new factions (`GoalBalanceTest`); spec 02 sets no target |

## Single-player mode (2026-12-08, `single-player.md`)

Scott approved the Realm Ledger audit's fixes for specs 01 to 05 on 2026-12-08 ("Yes, apply them"; Q-L1 "Yes, a
slept night is a day").

- **D-F1** With `factions.multiplayer` off, colony ranks go to the faction's owner alone, including in colonies a
  Colony Nations FakePlayer owns (outposts, towns taken in war).
- **D-F2** Events roll while any real player is in the world (multiplayer off); the owner online is required only with
  it on.
- **D-F3** A slept night is a day: `advanceClock` already counts the overworld day time; no change.
- **D-F4** Captures, conversations and a pending outpost "Abandon" are saved (`WorldState.pending`); a capture pauses
  while nobody of the capturing faction is in the world.
- **D-F5** A clock-driven new day runs as seven stages, one a tick, in the old order (`spreadNewDay`, default true).
- **D-F6** The entering toast's cooldown counts game ticks (seconds of unpaused play).
- **R-F30** Up to six ticks after dawn, modules whose stage has not run see the new day with yesterday's results; an
  autosave then a crash in those ticks skips the stages left for that day.
- **R-F31** Single-player mode is unseen in game; check list in `single-player.md`.

