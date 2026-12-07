# Religion (spec 07): risks, decisions and open questions

Rule 11: every `UNVERIFIED` item and every open design question is listed here; open decisions use the spec's default
and are flagged. D-R = decisions (Scott's, the spec's defaults, or ours), R-R = risks. Sections: [design.md](design.md),
history: [historical-basis.md](historical-basis.md) (F sources), code: [ground-truth.md](ground-truth.md) (GT).

## Scott's decisions

| Id | Question | Scott's answer |
|---|---|---|
| D-R1 | MineColonies has no API for a new citizen activity (GT Q2.7). Should citizens walk to services and festivals through a new Mixin into `CitizenAI#calculateNextState`? (decision card, 2026-12-07) | **Decided 2026-12-07 03:41 UTC: "Add one Mixin for services".** One Mixin into MineColonies' citizen AI makes citizens walk to the temple at service and festival times (the card said: looks stronger, more risk on updates). It is the only Mixin besides D-T1's two Xaero map Mixins; built in Phase 2b, listed in `docs/01-architecture.md` section 6 and `CLAUDE.md` when it lands. The fallback of design 5.4 (pause and leisure) stays as the path when the Mixin cannot apply. |

## The spec's open decisions (defaults kept, flagged)

| Id | Decision | Default and where it is built |
|---|---|---|
| D-R2 | Historical names or generic labels | Historical names; config `religion.genericLabels` shows invented generic labels (design 2.1). The codex always keeps the history. |
| D-R3 | Can a player faction change its state religion? | Yes, through a reform with a large cost: 60 Influence, 20 days of Stability −20, Legitimacy −10 (design 9.4). |
| D-R4 | Religion and marriage | A mild compatibility factor only, through a new Colony Relations IMC method (Phase 5a; needs a Colony Relations release). No rule forbids interfaith marriage. |

## Phase 0 decisions (no spec default, or Rule 1 overrides the spec; ours, flagged)

| Id | Decision | Why |
|---|---|---|
| D-R5 | Missionaries and apostles need the tradition's type **and** the government's documented practice (design 6.1). The Shogunate sends none (F93, F94: none sent, travel abroad banned); the Sultanate's dervishes and lodge founders work only in its own and newly conquered settlements (F194, F212, F214, game readings); Mining Free Town and Clan Chiefdom apostles stay off (`UNVERIFIED`). | Rule 1 outranks the spec's gate by type alone. |
| D-R6 | "Apostle" is kept as the spec's term for Latin Christian senior missionaries, labeled: in the sources it is an honorific given afterwards (Boniface "apostle of Germany", F5, F6), and the office that founded churches was the mission bishop (F8). The Ecclesiastical Principality shows "Mission bishop". | The spec asks for "apostle" where it is documented Christian usage; Rule 1 asks to label the departure. |
| D-R7 | The hut ships in Colony Nations' own style packs (one per culture theme), not inside other packs. | A jar cannot add to another pack; a same-name pack replaces the earlier one whole (GT Q4.7). |
| D-R8 | Congregations in a player's colony and in simulated towns are abstract and place no blocks. | No addon should build in another player's colony; simulated towns have no blocks. |
| D-R9 | Jarldom keeps pre-Christian Norse religion, with the documented ruler-led conversion (Norway from c. 995, Iceland c. 1000; F73, F74, F87, F88) as a rare AI event and a player reform. | The model's period (c. 900-1050) spans the conversion. |
| D-R10 | Clan Chiefdom: "Gaelic Christianity" is corrected to Latin Christianity (Gaelic Irish church), with erenagh families, termon land and friaries as institutions. | F44: "Celtic church" means the church before the 12th-century reform. |
| D-R11 | Mining Free Town: Latin Christianity as state religion with a Utraquist community (config `startUtraquistShare` 0.3, a game number) and `toleration`. | Two confessions (F53); the Compactata (F72) and the 1485 peace (F53) are documented; a Utraquist majority after 1421 is `UNVERIFIED`. |
| D-R12 | Inca: ethnic core with a state cult imposed on conquered peoples; policy `incorporation`. | Corrected from the spec's "ethnic" (F133, F134). |
| D-R13 | Monarchy: England only. | The government model is Angevin England; the spec said "England, France". |
| D-R14 | Two policies beyond the spec's four: `registration_ban` (Shogunate: Christianity banned, temple registration, exit by renunciation, F95, F96) and `incorporation` (Sapa: conquered peoples' huacas taken to Cusco, deities incorporated, some suppressed, F131, F134, F148). | Rule 1: each government's policy follows its documented practice. |
| D-R15 | Clan Chiefdom, Pharaonic Throne and Holy Lordship have no sourced policy toward other religions; they get `toleration` as a game default with no historical claim. | Nothing sourced; the codex says so. |
| D-R16 | `holy_war` casus belli only for monarchy, merchant_republic, ecclesiastical_principality, military_order_state and sultanate (design 8.3), and never by religion alone (an incident or co-religionists under the target's rule; the Sultanate also needs its Spiritual seat filled, standing for the chief mufti's ruling, F237, F242, F243). | Spec section 5; Inca holy war is a scholarly reading only (F131, F148), Maya Venus-timed war is refuted (F188), none for Norse and Tokugawa. |
| D-R17 | A game year of 120 days (`religion.yearDays`) carries the festival calendars. | Compression; labeled simplification. |
| D-R18 | The clergy worker reuses MineColonies models (`teacher`; `noble` for priest-brothers); no new textures. | MineColonies has no priest model (GT Q1.4); new art would need its own licence check. |
| D-R19 | Missions are abstract: the missionary is paused at home while the mission's pressure applies in the target. | Walking hundreds of blocks to another faction's town is not supported by MineColonies' AI without new code; labeled simplification. |
| D-R20 | Customs are kept by the settlement's state religion; minority traditions keep only regular observance (and only devotion from it). | Keeps one calendar per settlement; labeled simplification. |
| D-R21 | Save: one additive record `WorldState.religion` (version 1); schema stays 2 (as power, threats, strategies, coalitions). A downgrade drops the record (documented in the PR). | No migration, so no approval needed; anything needing schema 3 goes to Scott first. |
| D-R22 | The temple is its own building, not a subclass of the Mystical Site. | Extending `BuildingMysticalSite` is untested (GT unverified 3) and would double its happiness factor; the Mystical Site keeps its own effect. |
| D-R23 | (Phase 1) Default policies: Monarchy starts with `toleration`, the Ecclesiastical Principality with `conversion_pressure` (the first of their two rows in section 6.3); the others with their one row, or `toleration` (D-R15). | Section 6.3 allows two policies for both and names no starting one; the first row is a game choice, and Phase 1 reads a policy only for `k`. |
| D-R24 | (Phase 1) The Sultanate's non-Muslim subjects are one group, `other` ("Other faiths"), starting at `government.sultanate.protectedShare` (0.3), and everyone outside the state religion counts as protected for the jizya and the levy. | Jews and Christians paid jizya for protection and freedom of worship (F229); neither Orthodox Christianity nor Judaism is one of this module's traditions, so they are not modelled by name. The 0.3 start is the existing game number (Government Phase 7). Treating every non-Muslim as protected is a simplification. |
| D-R25 | (Phase 1) The "pious personality" of design 3.2 is the government trait `pious` (+3); the leader trait is `pious_leader` (+5). | No personality with that id exists in the data; the government trait does. |
| D-R26 | (Phase 2a) A temple serves the settlement's state religion: its clergy give `c` and `L` to that tradition's adherents only, whatever form the player built. Minority temples come with congregations (Phase 3). | Design 3.2 counts clergy "of the tradition"; until congregations exist, a settlement's only clergy are the state religion's. |
| D-R27 | (Phase 2a) The 55 blueprints follow the documented layouts of design 4.3, but sizes, materials and decoration are game choices (for example thatch as hay blocks on the Inca courtyard buildings, stone bricks for the Maya pyramid, sandstone for Venice's churches). The packs' descriptions say so. | Rule 1: label simplifications; vanilla blocks only (GT unverified 5). |
| D-R28 | (Phase 2a) The clergy job uses the teacher's model, the Military Order's priest-brothers the noble's (design 4.1, D-R18); the look follows the colony's faction at the last daily run and shows from the citizen's next job change or reload. | MineColonies reads the model when the job is set (`CitizenJobHandler`); no texture or Mixin needed. |
| D-R29 | (Phase 2a) Clergy titles (design 4.2) show on the faction panel and in `/colonynations religion town`; the hut window and the citizen window keep "Clergy", because MineColonies names a job by its job entry's one translation key (`CitizenData.java:1082`). One job per title would need 15 job entries. The Egyptian ḥm-nṯr and the Inca villac umu go to the temple's first-hired worker: a game reading of rank (F113, F135, F136). | Titles stay sourced; the job list stays one job; Scott can ask for per-title jobs later |
| D-R30 | (Phase 2a) AI towns plan the temple like the library (prestige 1 per level, 6 build points per level, village tier and up, one per town). | Game values; no source gives a build order. Tune in `tools/textgen/religion.py` |
| D-R31 | (Phase 2b part 1) Simulated towns turn custom effects into their own numbers: morale 40 per unit of happiness and 2.5 per unit of relief (relief only in famine or below morale 40, the almonry's condition), pause as production lost (pause x m x hours/10), output and food as fractions, all times the town's share of adherents. Where an institution or policy stands for the same practice (festival_calendar, almonry, church_estates) only the larger applies. | Game conversions, not historical claims; design 15.3 and 5.5 (R-R9). |
| D-R32 | (Phase 2b part 1) Only AI factions keep customs until part 2: a player's faction gets them together with the real-colony effects (walking to services, happiness, relief), so it never gets the Stability and Legitimacy without the lost work time. | Design 15.3; Scott may want them sooner. |
| D-R33 | (Phase 2b part 1) A custom whose money cost was not paid in full gives its benefits in proportion to the share paid, until it next falls due; costs that are not money stay. The capital paying itself counts as paid. | Rule 9 (no benefit without its cost) read for money; design 15.2. |

## Risks

| Id | Risk | Handling |
|---|---|---|
| R-R1 | `UNVERIFIED` history rows: Latin Christianity 27 (for example Friday and Advent fasts, monastic brewing, Venetian parish clergy, coarbs after 1250, Christburg's ban on pagan rites), Utraquism 3, Norse 3, Tokugawa 2, Egyptian 3 (including whether it proselytized and its policy toward others), Inca 4 (villac umu as title or name), Greek 1, Maya 3, Islam 3 (Ottoman missions abroad, founding abroad) | No mechanic is built on an `UNVERIFIED` row; data cites F ids and the validator checks them. Listed per tradition in section 20. |
| R-R2 | How often idle citizens visit a `leisure` controller (5% chance, then a 1-in-4 branch, GT Q2.5) | Measured in Phase 2b; the visible crowd is decoration, the effects do not depend on it. |
| R-R3 | A real "attend service" state needs a Mixin (D-R1) | Scott chose the Mixin (D-R1); built in Phase 2b with the pause-and-leisure fallback. |
| R-R4 | A style pack inside the jar being listed and placed in game is `UNVERIFIED` (Colony Freight's docs say the same) | Phase 2a checks it in a GameTest or lists it for Scott; fallback: Colony Freight's scan-tool plan. |
| R-R5 | Pauses can clash with a player's own pause or Colony Relations' leave days | Religion records whom it paused and never unpauses anyone else; it skips citizens already paused. |
| R-R6 | Removing the mod: the hut blocks vanish, MineColonies skips the unknown building and loads the clergy without a job (GT Q1.12) | Documented in the PR and the README; no items are deleted except the hut block itself (as Colony Freight's R19). |
| R-R7 | The building and job registries are synced (GT Q1.3) | The pack is single player; noted. |
| R-R8 | Unknown happiness ids are dropped on citizen load (GT Q3.5) | `colonynations_religion` is re-applied every minute like `colonynations_diplomacy`. |
| R-R9 | Double counting with Government policies `tithes`, `almonry`, `church_estates`, `festival_calendar` | The larger of a custom and a policy of the same institution applies (design 5.5). |
| R-R10 | The bloc and the threat term shift Balance of Power scores (as R-P4 foresaw) | Soak before and after in Phase 5a; coefficient in data. |
| R-R11 | Spec 06 (emeralds) is built in parallel; tithes and alms move to it when it lands | Treasury first; coordinate with the Emerald Economy thread before Phase 2b. |
| R-R12 | Spec 08's religious core buildings depend on this API | API stable from Phase 1; the Capital Settlements thread (spec 08) is told when it lands. |
| R-R13 | Colony Relations needs new IMC methods and a release (D-R4, life events) | Phase 5a, its own version bump of Colony Relations. |
| R-R14 | Sensitivity: four traditions are living religions (Latin Christianity, Islam, Buddhism and Shinto) | No deity entity, no scripture text, codex written as description with sources, no tradition ranked; mosque blueprints are aniconic; blueprint decoration reviewed before merge; generic labels available. |
| R-R15 | Persecution and conversion by force are documented (England 1290 expulsion, 1419-20 Kutná Hora, the Prussian crusade, Tokugawa ban) | Shown only as codex text and policy costs, never as violence on screen (Rule 1 presentation limits). |
| R-R16 | Wikipedia sources left in the government sections: Sultanate S2, S4, S7, S9 and Venice S7 | Section 20.10 records replacements found for Military Order S3 and Sultanate S3, S8; the rest stays for a later pass. |
| R-R17 | Performance of the daily run with many real citizens | Budget 2 ms per dawn for 60 factions; split over three ticks like `PowerService` if over. |
| R-R18 | The "no scripture" validator is a heuristic and cannot prove absence | It catches long quotations and verse references; the codex is written by us as description. |
| R-R19 | Another mod could use the building path `cn_temple` (Colony Nations' `Construction` matches by path only, GT unverified 9) | A prefixed path; noted. |
| R-R20 | Fasting cannot lower food use in real colonies (no verified API) | Applied to simulated towns only; real colonies get the happiness and output parts. |
| R-R21 | Children's parents in MineColonies citizen data are `UNVERIFIED` for the tradition of newborns | Resolved in Phase 1: MineColonies keeps the parents' names (`ICitizenData#getParents()`, `api/colony/ICitizenData.java:304`); the child takes the tradition of a parent found by name in the same colony, else the state religion (design 12). Two citizens with one name in a colony can mix up a parent. |
| R-R22 | A reform or revolution to a government of another religion moves the state religion at once while the people keep theirs (conversion is Phase 3), so the faction's share drops to the old minority and Stability loses up to 10 x k (7.5 under toleration). | Design 9.4 asks for this cost; Phase 3's conversion lets the share recover. Watch it in the Phase 5b soak. |
| R-R23 | A simulated town's groups grow and shrink in proportion, so deaths, births, the Sultanate's levy and migration take from every group alike. | Phase 3 (migration, conversion) moves people between groups on purpose; until then a levy does not single out the protected group (D-R24). |
| R-R24 | (Phase 2a) The temple blueprints are generated and checked only by rules (hut at (1, 1, 1), each level contains the one below, vanilla blocks) and by loading in the GameTest; nobody has looked at them in game yet. A builder may also find a level costly: level 5 is up to 29 blocks wide (Tokugawa temple and shrine) or 25 long (Egyptian precinct, Greek temenos). | Listed for Scott to look at in game; the generator can change sizes without touching code. |
| R-R25 | (Phase 2a) Two clergy look lookups use the colony id only, so a Military Order colony in another dimension with the same id as an overworld colony would give that colony's clergy the noble's look. | Cosmetic; Scott plays one dimension. |
| R-R26 | (Phase 2a) A temple planned in a simulated town is placed when the town becomes real; at level 5 its blueprint (up to 29 blocks wide) widens the Materializer's grid for the whole town, so more buildings may wait for the claim to grow (`placed = false`, placed later by `Construction`). | Only a town whose temple reached level 4-5 before the player came; the GameTest covers level 1-2. Watch in play |
| R-R27 | (Phase 2b part 1) `WorldSim.catchUp` computes a town's modifiers once per call, so a catch-up of several days uses the calendar of the day it runs; a missed feast day can be counted on every caught-up day or not at all. | Catch-ups are rare (server off, skipped town) and capped; the daily path runs one day at a time. |
| R-R28 | (Phase 2b part 1) The 120-day year compresses every yearly custom (a 40-day Lent lasts 13 days) and festival dates are spread evenly, not historical dates; weekly observance stays every 7 days, so it is relatively more frequent. | Labeled simplification (design 5.4, 15.2); `religion.yearDays` 365 keeps real lengths. |
| R-R29 | (Phase 2b part 1) The customs' sizes are section 5.3's game numbers and were not tuned in a soak; a Latin or Islamic AI faction pays a few emeralds a day to its own towns (zakat, alms, tithe, waqf) and loses some output on feast days. | Phase 5b soak; every size is data in `tools/textgen/religion.py`. |

## `UNVERIFIED` code items (from GT, with fallbacks)

1. A citizen state injected through `getCitizenAI()`: fallback design 5.4 (D-R1).
2. Frequency of `leisure` visits: measure (R-R2).
3. An addon class extending `BuildingMysticalSite`: not used (D-R22).
4. A jar style pack listed in game: R-R4.
5. Rewriting Domum Ornamentum materials per theme: not used; vanilla blocks per theme.
6. An addon function in `minecolonies:happinessfunction`: fallback static supplier re-applied every minute.
7. A clergy model: reuse (D-R18).
8. Service hours: the clergy AI checks the time itself.
9. Path collision: R-R19.
