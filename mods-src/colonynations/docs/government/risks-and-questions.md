# Government (Factions module 01): risks and open questions

Nothing here was guessed into the game. Where a decision is open, the spec's default or the most cautious choice
is in place and can be changed in data or config.

## Risks

| Id | Risk | Status and fallback |
|---|---|---|
| R-G1 | Historical items still `UNVERIFIED` after Phase 0 (list below). | No game mechanic depends on any of them. Office titles are shown as descriptive English labels and marked as such in the appendix. The spec's Phase 0 exit criterion ("resolve every `UNVERIFIED` item") is therefore **not fully met**: 14 items remained after Phase 0; Phase 2 sourced the Shogunate's Ceremonial Throne (R-G2), so 13 remain, all listed. |
| R-G2 | **Resolved in Phase 2.** Monarchy "hereditary succession" and Shogunate "Ceremonial Throne" rested on general knowledge. | Now sourced in the Historical Basis: Monarchy S9 to S11 (S11 labeled: no inline citation), Shogunate S7 (the court's appointment of the shogun modelled as a Legitimacy gain, labeled simplification), and Pharaonic Throne S7 and S8 (labeled: they describe all periods, not only the Old Kingdom). Succession rules use them (design section 13). |
| R-G3 | The Mining Free Town's wage labour, mining court and mining freedom cite a student thesis (S3). | Labeled "secondary (thesis)" in the appendix. To be replaced by a published source or removed before Phase 7. |
| R-G4 | Six worker modules on the Town Hall is new ground: MineColonies ships the Town Hall with no workers. I verified in source that modules load by key, that unknown keys are skipped and that worker modules exist on other huts in multiples, and CI has now run it (two GameTests, two runs, both passed). It has not been played in the real pack with its 378 mods. |  Config `government.councilJobs = false` stops all appointments. If a future MineColonies makes the module list immutable, the mod logs a warning and runs without council jobs. |
| R-G5 | Most trait benefits and drawbacks in the data (for example `pirateResistance`, `treatyChance`, `upkeep`) have no effect yet; only stat effects apply in Phase 1. Phase 3 part 1 makes the Wise leader's `seatBonus` work (+0.1 E on every seat) and adds the leader traits' ministry weights. | The Government tab shows them as text. Each becomes active with its system (Phases 2 to 5); until then the tab is describing effects that do not exist yet. Say if you would rather hide them until they work. |
| R-G6 | War 'N Taxes and Fyrd 'N Fealty. **Phase 4:** War 'N Taxes has a NeoForge 1.21.1 build on CurseForge (project 1129258, file 8532793 `WarNTaxes-NeoForge-5.0.3.jar`, uploaded 2026-07-29, per its CurseForge file page). Its mod id is `minecolonytax`, read from that jar's `META-INF/neoforge.mods.toml` by the CI step "War 'N Taxes mod id" (run 47659708905; the first guess `warntaxes` was wrong and the step failed, as designed). `war/WarAddons` uses it and the step checks it on every run (the cloud sandbox cannot download the jar; CI can). The same file also names `minecolonies`, `sdmshop` and `ftbteams` (besides `neoforge` and `minecraft`) in its dependency entries; whether they are required was not read. Fyrd 'N Fealty: no download or mod id found (`UNVERIFIED`). | Neither is in the pack. Colony Nations detects the War 'N Taxes id and any id in config `government.war.addonModIds`, and logs what it finds. Phase 4 fights no player wars, so nothing is handed over yet; in Phase 5 player-vs-player war stays off while one is loaded. If the CI step shows another id, the constant is corrected in the same PR. |
| R-G7 | Save schema 2 is one-way. An older build of the mod does not know the eight new government ids. | The standing rule (back up before every install) covers it. Migration is unit-tested; an in-game load of an old save is **not** tested yet. |
| R-G8 | Biome tags were checked against a copy of NeoForge's `Tags.java` whose exact commit I cannot confirm. | A tag that does not exist never matches; the settlement falls through to the next climate, at worst Temperate. |
| R-G9 | The job registry is synced, so a multiplayer client needs the mod. | The pack is single player. Noted for the compatibility page. |
| R-G11 | The GameTest `toolsandplanting` failed twice: run 47632274642 (field hoed, nothing planted in 36000 ticks, before the dawn start) and `main` run 47633419377 (issue #24: the field was never hoed, with the dawn start). 14 runs with farmer diagnostics then passed (cbbf4d4 and a035391), first crop after 25649 to 26488 ticks, always: hoed on colony day 0, planted the next morning. **Most likely cause (not proven from the failing run, which had no diagnostics):** MineColonies makes a citizen sick at random (`CitizenDiseaseHandler#update` every 60 ticks, 10 in 166665 per check with default `diseasemodifier` 5; 13 in 166665 once a citizen has eaten only bread). In 36000 ticks that is 600 checks, so the farmer falls sick with probability 1 - (1 - 10/166665)^600 = 3.5%, up to 4.6% on bread. A sick citizen in a town without a hospital wanders until it carries its cure (`EntityAISickTask#searchHospital`), so it never hoes or plants. AI towns have no hospital. | Fixed in the mechanism: AI towns now hand a sick citizen its cure (`provisioning.cureSickCitizens`, docs/16 §2.7), and the test makes a citizen sick and checks it is cured. The test logs the farmer's state (sick, asleep, AI state, farmland count) every 1000 ticks, so a failure that has another cause shows it. The tick limit was not raised and no test was skipped. |
| R-G12 | A player's policies change the government's stats and Influence only. Their morale, output, building speed and food-use effects reach simulated AI towns only: MineColonies has no setting for those that this mod can change without Mixins or reflection. | The Policies page says so in a line under "Can be adopted". A later phase can map morale to a MineColonies happiness modifier (Colony Nations already re-applies event happiness that way), if wanted. |
| R-G13 | Phase 2 balance is untested in play. In the soak, Influence builds up faster than AI factions spend it (mean 67.5 of 100 at day 100) and one faction reached Stability 99; successions are rare (3 in 3,000 faction-days) because the governments' death chances are unchanged. | All numbers are named constants or data and labeled game balance. The Phase 6 balance pass is where they get tuned; the soak prints the figures each CI run. |
| R-G14 | The Polis elects its generals every 120 days (config `government.electionDays`), a compression of the yearly election (a Minecraft day is 20 minutes). | Configurable (10 to 3650). Labeled as a game compression in design section 13. |
| R-G15 | In the 100-day soak the capitals reach only Town Hall 2 or 3 (27 and 3 of 30), so only the Steward and the Envoy ever chose a course; Works, Marshal and Spiritual courses are tested by `MinistriesTest` only. | The Phase 6 200-day soak will show the later seats. If AI capitals grow too slowly for their councils to matter, the seat opening levels (D-G2) or the AI build planner are the levers. |
| R-G16 | The ministries' effect sizes (section 16) are game balance, untested in play. Production, building and morale effects reach only simulated towns (as R-G12). | Named constants in `Ministries`; config `government.ministries` switches them all off. Tuned in the Phase 6 balance pass. |
| R-G17 | Spec 01 section 5.1 asks for leader and council portraits on the own Government tab. Not built: the Government window draws server-built text rows and has no entity pane yet. Foreign leaders have a portrait in the Faction panel (spec 02: a citizen model from the leader's seed, so it changes with the leader; about 1 in 512 successors look the same). | Council seat holders are real citizens, so BlockUI's `EntityIcon` can show them (ground truth section 5). To be added with the next change to the Government window; it needs a client to check the layout. |
| R-G18 | The leader lines and the audience have not been seen in game: CI has no client, and the chat line (leader's words in italics, then the reason) is checked only as translation keys. | Lines are plain lang entries; any wording can be changed in `tools/textgen/leader_lines.py` without code changes. |
| R-G19 | Issue #35: in CI run 47656201067 a hamlet founded in the Colonial style placed only its town hall (1 of 6). Colonial is in the Valeborn culture's packs, and a Valeborn settlement of a Merchant Republic always plans it (`Governments.plannedStylePack`). The cause is not proven; the hypothesis (`Materializer.place` grid cell larger than the claim allows) is in the issue. | Found because PR #34's panel test takes an id from the counter settlements share, which moved the phase 2 test's hamlet to another pack. Every founding GameTest now pins its style; the bug itself is open in issue #35. |
| R-G20 | War frequency and the war numbers (section 18) are game balance, untested in play. In the 100-day soak (10 factions, 3 seeds) there was one war and one accepted ultimatum in 3,000 faction-days, because a rival must stand Unfriendly or worse and hold a grievance. Players never see an AI war unless they have met both sides. | Named constants in `Wars` and config `government.war` (`declareThreshold` lower means more wars; `enabled` off stops new wars). The Phase 6 balance pass and its 200-day soak, which must report wars, is where they get tuned. |
| R-G10 | Ten bookmarks now share the Town Hall's left edge (16 px apart). With more addons they would overlap. | `TownHallTabs.layout` re-spaces whatever is present; below about 12 px it should become a single "more" bookmark. Not built. |

### R-G1: items still `UNVERIFIED`

All are in [historical-basis.md](historical-basis.md) under their government.

1. Monarchy: "Steward" and "Master of Works" as exact office titles.
2. Jarldom: gift-giving as the bond of the retinue (the Hall mechanic uses provisions and pay instead).
3. Shogunate: "Senior retainer" as the marshal's title.
4. Pharaonic Throne: "Treasury overseer", "Overseer of Works", "High priest", "General" as exact titles.
5. Sapa Empire: "Royal envoy" and "High priest" as titles.
6. Polis: ambassadors elected by the Assembly (shown as a labeled simplification).
7. Merchant Republic: trading posts held by treaty (not built).
8. Clan Chiefdom: hostages given to overlords (not built).
9. Holy Lordship: details of overlordship among city-states.
10. Holy Lordship: "Scribe of records" and the other descriptive office labels.
11. Ecclesiastical Principality: "Cathedral works master" and "Chapter envoy" as titles.
12. Military Order State: membership by vow as stated in the spec (recruitment from Germany is confirmed).
13. Sultanate: "Chief architect" and "Chief religious authority" as titles.

## Decisions for Scott

Each has a default in place. Nothing is blocked on them.

| Id | Question | Default in place |
|---|---|---|
| D-G1 | Spec decision "who rules a player colony": the player, or an elected or appointed citizen? | The player (spec default). The citizen on the leader seat is the Regent. |
| D-G2 | In which order do the ministries open as the Town Hall grows? The spec fixes the count per level, not the order. | Steward (level 2), Envoy (3), Marshal (4), Works and Spiritual (5). |
| D-G3 | Spec decision "can players pick any government": the spec says "culturally eligible", but a player colony has no culture in Colony Nations. | Eligible by the colony's style pack **or** its climate; config `playerAnyGovernment` opens all 13. Nordic Spruce colonies get Jarldom only (the spec's fixed pairing). Alternative: let the player pick a culture first. |
| D-G4 | Should AI towns have real councillor citizens, or only named ministers? | Named ministers only (no citizens taken from AI work). Revisit in Phase 3. |
| D-G5 | The player chooses a government once. Changing it later is a "reform" (spec section 2.2, Phase 6). Until Phase 6 there is no way to change it in game. | One-time choice with a confirmation page. |
| D-G6 | Nations from older saves keep their names (for example a former "Council" keeps its name form and becomes a Polis). | Names kept; only Kingdom and Jarldom names force their government. |
| D-G7 | Spec decision "captive labour on by default". | Nothing built yet (Phase 7). The data records which three governments may use it. |
| D-G8 | Spec stats Treasury and Popular Support are not in Phase 1: Treasury belongs to the Economy module (06) and Popular Support derives from happiness (Phase 2). | Not shown on the tab yet. |
| D-G10 | Spec section 4 says delegation "uses the Smarter-Citizens autonomy model where installed". Colony Minds' autonomy levels govern citizens' work, not government decisions, so the government has its own three levels (Advisory, Delegated, Autonomous). Each shared policy belongs to a ministry by subject (Steward: taxes, rationing, trade; Envoy: borders; Marshal: conscription; Works: public works; Spiritual: festivals); unique policies stay with the player. | As described in design section 14. Ministries start Advisory. |
| D-G11 | What limits does a Delegated ministry respect? The spec names "budget, treaty types, no war". With policies the only action, the limit is an Influence reserve (0, 20, 40, 60 or 80; default 40). Treaty and war limits come with those actions. | Reserve 40. |
| D-G12 | Does a player faction's council choose a course of its own? The spec's ministries plan for "the faction", but the player is the sovereign (D-G1). | No: a player faction's ministers act only through delegation (section 14); their E still changes Legitimacy, War Support and Influence. A course for player factions can follow when delegation covers more than policies. |
| D-G13 | Spec 01 section 5.3 asks for a "diplomatic conversation window". Built as the Audience section of the Faction panel's Diplomacy tab (portrait at the top of the panel, title, name, greeting, proposals by envoy), not a separate window; answers arrive in chat in the leader's words. Demand, ultimatum, war and peace actions come with Phases 4 and 5. | Audience in the Faction panel. A separate window can follow once the panel has been played. |
| D-G14 | Spec 01 section 3.4 gives the declaration as "expected value of the war goal × War Support × leader aggression − strength gap − weariness − treaty and honor penalties". Two readings had to be chosen: (a) "expected value" is the goal's value × the chance of winning P × the casus belli's justification J (0.5 without one), so a weak cause is worth less; (b) "honor penalties" for governments that are not honor-bound are a flat 15 for a war without a casus belli, plus Legitimacy −5 and −10 opinion with everyone else once declared; honor-bound governments (and Honorable rulers, while a treaty binds) cannot declare at all. A target whose own chance is below 0.3 gives in to an ultimatum. | As built (design section 18.4). Say if you want honor to work differently. |
| D-G9 | Spec deliverable 4 names a separate Gradle module. Government v2 is built as packages inside Colony Nations instead (it replaces that mod's governments and shares its save). | Inside Colony Nations, behind `government.enabled`. |

## Not done yet (after Phase 4)

- Phase 2 built policies, the stats' daily change, succession per type and player delegation for policies. Delegation
  of diplomacy, trade and war waits for those actions (Phases 3 to 5).
- Phase 3 built the ministries (E, the AI council's course and its log), 30 leader lines per government, answers in
  character and the audience on the Faction panel. Council portraits on the Government tab are not built (R-G17).
- Phase 4 built war between AI factions: grievances, ultimatums, declarations under the truce and honour rules,
  abstract battles and sieges, war score, peace terms and their consequences (design section 18). No war involves a
  player's faction yet, there is no War Room, and goals that move settlements or make vassals wait for modules 03, 04,
  05 and 08 (Phase 5 and later).
- No reforms or government events (Phase 6), no captive labour, ransom, jizya or devshirme mechanics (Phase 7). The
  data only records which government has which institution and its source.
- Not played in the real pack. CI is the only place the Minecraft-dependent code has run, and CI has no client: the
  Government window and bookmark have never been drawn.
