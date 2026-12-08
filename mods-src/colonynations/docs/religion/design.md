# Religion (spec 07): design

Spec: `docs/specs/factions/07_Religion_System_Prompt.md`, under `00_Shared_Project_Rules.md` (00 wins; Rule 1, historical
accuracy, outranks everything). Built inside Colony Nations as the package `religion` (plus `clergy`), switchable in
the server config like the other faction modules.

Inputs of this design:

- **History:** [`historical-basis.md`](historical-basis.md) (section 20 of the Historical Basis appendix; sources
  F1-F246). Every row below that names a title, a building form, a custom or a policy cites it as
  `basis-religion-<tradition> F<n>`. Nothing is built on an `UNVERIFIED` row (R-R1).
- **Code:** [`ground-truth.md`](ground-truth.md) (MineColonies 1.1.1420, Structurize 1.0.840, Colony Nations at
  `c4b405e`), cited as GT Q1.3 and so on.
- **Decisions and risks:** [`risks-and-questions.md`](risks-and-questions.md) (D-R*, R-R*). **Phases:**
  [`roadmap.md`](roadmap.md).

Every number in this file is a game number (balance), not a historical claim, unless a row cites an F source. Every
formula has a worked example (Rule 10).

---

## 1. What the module adds

| Part | What it is | Phase |
|---|---|---|
| Traditions | Nine datapack traditions, each with a type, clergy titles, building form, customs, codex text, all cited | 1 |
| State religion | Each faction's tradition, from its government (section 2) | 1 |
| Composition | Per settlement: people per tradition. Per citizen of a real colony: tradition and devotion | 1 |
| Devotion | 0-100 per citizen (real colonies) or per settlement (simulated towns); scales every custom | 1 |
| Stability term | The state religion's share of the faction's people moves Stability's target | 1 |
| Clergy hut and worker | `colonynations:cn_temple` hut (levels 1-5) and `colonynations:clergy` job, titles per tradition | 2a |
| Customs | Observance, festivals, fasting, pilgrimage, alms, monastic work, temple economy, life events, memorials; each with a benefit and a cost | 2b |
| Spread | Contact inside a settlement and across borders, migration | 3 |
| Missions, congregations, policies | Missionaries and apostles (only where the type and the government's documented practice allow), policies toward other religions, conquest | 4 |
| Relations | Shared-faith and friction opinion, a religious bloc in Balance of Power, threat intent, documented holy war, incidents | 5a |
| UI, codex, map layer, soak | Town Hall Religion tab, hut window, Faction panel row, optional map layer, codex, 200-day soak | 5b |

Package layout (spec deliverable 4, mapped to this mod's layout as spec 02 Phase 5 did): `religion/` (pure records and
rules: `Traditions`, `Composition`, `Devotion`, `Conversion`), `religion/custom/`, `religion/spread/`,
`religion/policy/`, `clergy/` (hut block, building, job, AI), `core/ReligionService` (server), `ui/WindowReligion`
and the hut window, payloads in `network/`, data classes in `data/`, `integration/` (Colony Relations), config section
`religion` in `config/NationsConfig`, `/colonynations religion` in the command class, API in `api/`.

## 2. Traditions and state religions

### 2.1 The nine traditions

| Tradition id | Name (historical label) | Type used in game | Basis | Generic label (`genericLabels`) |
|---|---|---|---|---|
| `latin_christianity` | Latin Christianity | universalizing | F1 (VIVA names Christianity) | the Western Church |
| `utraquism` | Utraquist (Hussite) confession | universalizing (labeled: same family as Latin Christianity) | F53, F72; its own spread practice `UNVERIFIED` | the Chalice Church |
| `norse` | Pre-Christian Norse religion | ethnic | F73, F75 (non-missionary; debated) | the Northern Faith |
| `shinbutsu` | Buddhism and Shinto practised together (Tokugawa Japan) | mixed (Buddhism universalizing, Shinto ethnic) | F1, F90-F92 | the Temple and Shrine Way |
| `egyptian` | Ancient Egyptian religion (Old Kingdom) | ethnic (labeled: non-proselytizing is `UNVERIFIED` for Egypt; no mechanic depends on it beyond having no missionaries) | section 20.5 | the Faith of the River |
| `inca` | Inca state religion | ethnic core with a state cult imposed on conquered peoples (**corrected** from the spec's "ethnic") | F133, F134 | the Sun Cult |
| `greek` | Greek religion (Classical Athens) | ethnic | F151 | the Civic Gods |
| `classic_maya` | Classic Maya religion | ethnic (in substance) | F176 | the Lords' Rites |
| `islam` | Islam (Ottoman practice) | universalizing | F1 | the Faith of the Crescent |

The generic labels are invented display names for servers that switch `religion.genericLabels` on (spec respect rules);
they are not historical. The codex always keeps the historical name and sources.

### 2.2 State religion per government

The state religion is set when a faction's government is set and follows it on reform, unless the faction changed it
(section 9.4).

| Government | State religion | Notes (all in section 20) |
|---|---|---|
| monarchy | latin_christianity | Model is Angevin England; the spec's "England, France" is **corrected** to England |
| merchant_republic | latin_christianity | Venice; Senate appointed bishops (F27) |
| ecclesiastical_principality | latin_christianity | Cathedral chapter (F39), prince-bishop (F38) |
| clan_chiefdom | latin_christianity | **Corrected** from "Gaelic Christianity": in 1250-1600 Gaelic Ireland was in the Latin church (F44); its own institutions (erenagh families, termon land, Observant friaries) are kept as institution rows |
| mining_free_town | latin_christianity, with a Utraquist community | Two confessions (F53); the town backed Sigismund in 1419-21 (F53); a Utraquist majority after 1421 is `UNVERIFIED`, so the starting Utraquist share is a game number (D-R11) |
| military_order_state | latin_christianity | Crusading order (F58-F62) |
| jarldom | norse | Pre-Christian only until about 995-1000 (F73, F74); the documented ruler-led conversion is an event (section 9.4, D-R9) |
| shogunate | shinbutsu | F90-F92 |
| pharaonic_throne | egyptian | Old Kingdom only; Opet (New Kingdom) excluded |
| sapa_empire | inca | |
| polis | greek | |
| holy_lordship | classic_maya | |
| sultanate | islam | |

Several governments share Latin Christianity: they are one tradition (spec section 1), and differ through
`institutions` in the tradition's data (parish, cathedral chapter, friary, convent chapel, erenagh family), each with its
own F citation and its own clergy title (section 4.2).

### 2.3 Data: `traditions/<id>.json`

Generated by `tools/textgen/religion.py` (never hand-edited) and checked by `religion_checks` in
`tools/validate_data.py`:

```json
{
  "id": "islam",
  "type": "universalizing",
  "basis": "basis-religion-islam",
  "governments": { "sultanate": "basis-religion-islam F229" },
  "clergy": { "default": { "title": "colonynations.religion.title.islam.imam", "basis": "basis-religion-islam F204 F207" } },
  "missionary": { "title": "colonynations.religion.title.islam.dervish", "scope": "own_and_conquered",
                  "basis": "basis-religion-islam F194", "reading": true },
  "apostle": { "title": "colonynations.religion.title.islam.lodge_founder", "scope": "own_and_conquered",
               "basis": "basis-religion-islam F212 F214", "reading": true },
  "buildingForm": "mosque",
  "customs": ["islam_prayer", "islam_ramadan", "islam_zakat", "islam_waqf", "islam_hajj", "islam_graves"],
  "compatibility": {},
  "codex": "colonynations.codex.religion.islam"
}
```

Rules the validator enforces:

1. Every `basis` string names an anchor that exists in `docs/religion/historical-basis.md` and F ids that exist in its
   source list (the Java content test repeats the check, like `GovernmentContentTest`).
2. `missionary` and `apostle` only on a tradition whose type is `universalizing` or `mixed` **and** with a basis
   (D-R5). `reading: true` marks a game reading of the source (the notes' "GR"), shown in the codex as such.
3. A government may list a missionary or apostle `scope` only if its own row allows it (`spreadPractice` in section 6.1).
4. Every custom listed exists and has at least one benefit and one cost (Rule 9, section 5.3).
5. No codex or lang value contains a scripture quotation (section 11.3) or a killing rite outside a `.note` key (the
   existing `content_rule_checks`, GT integration 12).

## 3. Composition and devotion

### 3.1 Records

`WorldState.religion` (one new field, `ReligionRecord`, version 1; schema stays 2, D-R21):

| Field | Key | Value |
|---|---|---|
| `faiths` | citizen UUID (as `WorldState.captiveCitizens`, GT integration 14) | tradition id, devotion (0-100), `sinceDay` |
| `towns` | settlement id | `Map<tradition, count>` for simulated towns, devotion, temple level, festival state |
| `states` | faction id | state religion, policy, `changedDay` |
| `missions`, `congregations` | id | Phase 4 (section 6) |
| `paused` | citizen UUID | why and until when Religion paused a citizen (section 5.4) |
| `effectsDay` | | last day the daily run applied money and opinion (as `WorldState.effectsDay`) |

Real colonies (AI or player) count their citizens from `faiths`; a citizen without a record gets one the first time
Religion sees it (section 3.4). Simulated towns keep counts only. A faction's composition is the sum over its
settlements. Captives (`WorldState.captiveCitizens`) keep their own tradition and are counted as a minority of the
holder.

### 3.2 Devotion

Per citizen (real colonies) or per town (simulated), once a day:

```
T = clamp(20 + 35·c + 3·L + B_customs + B_traits, 0, 100)
d ← d + clamp(0.05·(T − d), −2, +2)
c = min(1, Σ_clergy (8 + 4·L_hut) / A)
```

- `c` is clergy coverage: each clergy worker of the tradition in the settlement serves `8 + 4·L` adherents (12 at
  level 1, 28 at level 5); `A` is the number of adherents of that tradition in the settlement.
- `L` is the settlement's highest clergy hut level of that tradition (0 without one).
- `B_customs` is the sum of the active customs' devotion effects (section 5); `B_traits` is +5 for a pious leader
  (trait `pious_leader`) and +3 for the `pious` personality (existing trait keys).
- Spec 10 governors add to `B_customs` (inside the sum, before the clamp): +5 x share for the state religion in a town a
  Faith governor reaches (share 1 from its province's governor, 0.5 from one governing the town alone; overhaul design
  6.2 and 6.3). Exactly 0 while `overhaul.governors` is off or no Faith governor reaches the town.
- Spec 10 decrees add to `B_customs` the same way: the `devotion` terms of the decrees in force in the town's province
  for its faction (Encourage Faith +5, `temple_registers` +5, `temple_immunity` +5; overhaul design 7.1). Both terms come
  from one call, `overhaul/OverhaulHooks.devotion(state, s)`, pure, exactly 0 while the overhaul's governors and decrees
  are off or none reach the town.
- A minority tradition with no clergy in the settlement has `c = 0`, `L = 0`: its target is 20 plus customs it can
  still keep (observance only, D-R20).

**Worked example.** A town of 40: 30 follow its state religion, with one level-2 hut and one clergy worker. `c =
min(1, (8 + 8) / 30) = 0.533`; `T = 20 + 35·0.533 + 3·2 = 44.7`. A citizen at d = 30 gains `0.05·14.7 = 0.73` a day; after
30 days d ≈ 41.5. With a second clergy worker, `c = 1`, `T = 61`.

Converts start at d = 30. Children of a real colony take a parent's tradition (MineColonies' citizen data names
parents: `UNVERIFIED`, checked in Phase 1; fallback: the settlement's majority) at the parent's devotion − 10.

### 3.3 The state religion's share and Stability

```
σ = adherents of the state religion / all people of the faction (captives excluded)
ΔS = clamp(25·(σ − 0.8), −10, +5)     and, when ΔS < 0, ΔS ·= k_policy
```

`ΔS` is added to Stability's target in `GovStats.target` through a static hook (as `StrategyEffects` adds its stance,
`.claude/rules/factions.md` Phase 3b), so no government signature changes. `k_policy` (section 6.3): protected
minority 0.5, toleration 0.75, incorporation 0.75, conversion pressure 1.0, registration ban 1.25, conquest conversion
1.5.

**Worked example.** A Sultanate with 70% Muslims: `ΔS = 25·(−0.1) = −2.5`, times 0.5 (protected minority) = −1.25. A
Military Order State with 60% Latin Christians after a conquest: `25·(−0.2) = −5`, times 1.5 = −7.5. A Jarldom of only
Norse: `25·0.2 = +5`.

### 3.4 First run and new citizens

On the first day Religion is enabled in a save, and for every new citizen or simulated town after that:

- AI factions: all people take the state religion at d = 50, except Mining Free Town settlements, which start with
  `religion.startUtraquistShare` (0.3) Utraquists (D-R11, game number).
- Player colonies: citizens take the player faction's state religion if it has one; a player faction without a
  government takes `religion.playerDefault` (`latin_christianity`, game default; the player can change it once for free
  in the first 30 days, then only by reform).
- Citizens who arrive by migration or as visitors-turned-citizens keep the tradition of their origin if Colony
  Nations knows it (migration between simulated towns, section 7.4), else the settlement's majority.

## 4. Clergy hut and worker

### 4.1 Hut and job (GT Q1)

- Building `colonynations:cn_temple` (path `cn_temple`, unique among MineColonies paths, GT unverified 9) with its own
  `BlockHutTemple`, item, block-entity type (the shared type only accepts MineColonies' huts, GT Q1.9), a
  `BuildingTemple` (extends `AbstractBuilding`; not the Mystical Site, D-R22) and a `WorkerBuildingModule` for
  `colonynations:clergy`: primary skill Mana, secondary Knowledge (GT Q1.6). Max level 5.
- Workers per level (clergy): 1, 1, 2, 2, 3. Missionary slots (section 6): 0, 1, 1, 2, 2. Apostle slots: level 4+ one,
  level 5 two. Only where the tradition and government allow them (section 6.1).
- Job `colonynations:clergy`: AI extends `AbstractEntityAIInteract` like the researcher (GT Q1.5), states
  `IDLE → START_WORKING → PREPARE → SERVICE → TEACH`. The clergy worker is the only citizen whose own AI runs services
  (GT Q2.8 a): on observance and festival days it stands at the hut's work position during service hours (checked by
  the AI itself from `WorldUtil`, GT unverified 8); on other days it teaches (section 5, monastic work) where the
  tradition allows, else idles at the hut.
- Model: MineColonies has no priest model (GT Q1.4). The worker reuses an existing model id (`teacher` for most
  traditions, `noble` for the Military Order's priest-brothers); no new textures (D-R18).
- Removal of the mod: hut blocks vanish, MineColonies skips the unknown building and loads the citizen jobless (GT
  Q1.12), and Religion's save record is ignored by older builds (R-R6).

### 4.2 Titles

The worker's name in the hut window, the citizen window line and the Religion tab come from the tradition and the
faction's government:

| Government | Clergy title | Basis | Missionary title | Apostle title |
|---|---|---|---|---|
| monarchy | Parish priest | F18 | Friar (reading) | Apostle (labeled, D-R6) |
| merchant_republic | Parish priest (Venetian title `UNVERIFIED`, generic kept) | F18 | Friar (reading) | Apostle (labeled) |
| ecclesiastical_principality | Canon (level 5 hut in the capital), Parish priest elsewhere | F39, F18 | Friar (reading) | Mission bishop (F8) |
| clan_chiefdom | Parish priest (from an erenagh family) | F45 | Friar | none (`UNVERIFIED`) |
| mining_free_town | Parish priest; Utraquist priest for `utraquism` | F18, F53 | none | none |
| military_order_state | Priest-brother | F60 | Missionary bishop | none (`UNVERIFIED`) |
| jarldom | Goði | F76-F78 | none | none |
| shogunate | Buddhist parish priest; Shinto priest (negi) for a level-3+ hut's second worker | F95, F96 | none (F93, F94) | none |
| pharaonic_throne | wꜥb priest; ḥm-nṯr ("god's servant") at level 4+ | F111-F115 | none | none |
| sapa_empire | Priest of the Sun (generic; local title `UNVERIFIED`); villac umu for the capital's level-5 hut | F135, F136 | none | none |
| polis | Hiereus (priest) or hiereia (priestess), by the citizen's sex | F153, F154 | none | none |
| holy_lordship | Ajk'uhuun | F177 (**corrected** from "temple priest") | none | none |
| sultanate | Imam | F204, F207 | Dervish (reading; own and conquered settlements only) | Lodge founder (reading; own and conquered settlements only) |

"Reading" = the notes' game reading of a source (the source documents the people, not a game role); the codex says so.

### 4.3 Building forms and blueprints (GT Q4)

A jar cannot add blueprints to another style pack (GT Q4.7), so the module ships its own packs, one per culture
theme, generated by a script in `tools/blueprints/` like Colony Freight's (`"mods": ["minecolonies", "colonynations"]`):

| Form (tradition) | Documented layout used | Basis | Culture themes it appears in |
|---|---|---|---|
| Parish church (Latin) | Nave and chancel; level 5 cathedral-like for Ecclesiastical capitals; convent-castle chapel for the Military Order | F18, F20, F21, F40, F58 | northfolk, stonehold, sunreach (Venice), valeborn |
| Hall and cult house (Norse) | Hall with a small fenced cult house beside it (Danish parallel) | F77, F79, F82 | northfolk |
| Temple and shrine (Tokugawa) | Buddhist main hall (hondō) and priests' quarters (kuri); shrine honden, haiden, torii | F100-F104 | jadecourt |
| Mud-brick shrine to walled temple (Egyptian) | Small mud-brick shrine at levels 1-3; walled precinct only at level 4-5 (royal temples) | F116-F119 | sunreach |
| Sun temple (Inca) | Courtyard temple | F131, F132, F140 | jadecourt |
| Temenos (Greek) | Temple in a precinct, altar outside | F158 | sunreach |
| Pyramid and plaza (Maya) | Temple-pyramid, plaza, stelae | F178, F180 | jadecourt |
| Mosque (Ottoman) | Prayer hall with mihrab and minbar; külliye pieces at level 5 | F206, F216, F218 | sunreach |

11 form-and-theme pairs × 5 levels = 55 blueprints (spec deliverable 5 asks for at least five styles: the five
culture themes). Materials come from each culture's packs (northfolk spruce, stonehold stone, sunreach sandstone,
valeborn oak, jadecourt jungle wood), vanilla blocks only (GT unverified 5). Each blueprint carries a `leisure`
Decoration Controller so idle citizens visit it (GT Q2.6), and each pack's description names the historical form and
its F sources. Mosque decoration is aniconic (R-R14). AI towns build it through `BuildPlanner` and `Materializer`
(section 10.1).

## 5. Customs

### 5.1 Effects vocabulary

Every custom is data (`customs/<id>.json`) with `kind`, `schedule`, `benefits` and `costs` (both non-empty, Rule 9) and
a `basis`. Effects come from a fixed list; the module applies each where it can, and the table says where:

| Effect | Real colonies | Simulated towns | Faction |
|---|---|---|---|
| `happiness` | Modifier `colonynations_religion` (re-applied every minute, GT Q3.5), factor 1 + x | morale | |
| `devotion` | `B_customs` in section 3.2 | same | |
| `stability`, `legitimacy` | | | `GovStats.target` hook |
| `pause` | Share of adherents paused (section 5.4): real lost work time | output × (1 − x) | |
| `output` | | output × (1 + x) | |
| `food` | not applied (R-R20) | consumption × (1 + x) | |
| `treasury` | | | emeralds through `Treasury` (spec 06 when it lands) |
| `influence` | | | Influence |
| `relief` | Happiness floor raised for the least happy citizens | morale floor | |
| `knowledge` | Knowledge XP for citizens taught by clergy (`addXpToSkill`, GT Q1.5) | | |
| `trade` | | caravan value along routes to the pilgrimage centre | |

### 5.2 Devotion scales every custom

```
m = 0.5 + D/100            (0.5 at D = 0, 1.5 at D = 100)
effect = base × m          for every benefit and every cost of the custom
```

`D` is the mean devotion of the custom's adherents in the settlement. **Worked example:** a festival with happiness
+0.15 and pause 0.4 in a town at D = 70 gives happiness +0.18 and pauses 48% of adherents for the festival hours.

### 5.3 Customs per tradition (data in Phase 2b; each row cites section 20)

| Tradition | Custom (kind, schedule) | Benefit | Cost | Basis |
|---|---|---|---|---|
| latin | Mass (observance, every 7 days: Sundays and holy days of obligation) | stability +1, happiness +0.05 | pause 0.25 for 1 hour | F9, F10; yearly confession F3 |
| latin | Holy days (festival, 4 a year) | happiness +0.15, legitimacy +1 | pause 0.4 for the day, food +10% (simulated) | F9, F10; Ecclesiastical "Holy Days" (section 10 institution) |
| latin | Lent (fasting, 40 days) | devotion +5, food −15% (simulated) | happiness −0.05, output −3% | F11 |
| latin | Pilgrimage (Canterbury for monarchy; Jerusalem port for Venice) | devotion +3, trade +5% (Venice) | 1 adherent in 50 paused for 2 days | F22, F32 |
| latin | Tithe (temple economy) | treasury +2% of income to the temple's town, relief | output −2% | F13 |
| latin | Alms (scuole for Venice) | relief | treasury −1/day per 50 people | F13, F29-F31 |
| latin | All Souls, chantries (memorial, yearly) | happiness +0.05 | pause 0.2 for 1 hour | F16, F17 |
| norse | Blót feasts (festival, seasonal; the sacrifice is codex only) | happiness +0.2, legitimacy +1 (the goði is a chieftain) | food +20% for the day, pause 0.5 | F76, F77 |
| norse | Rune stones, mounds (memorial) | legitimacy +0.5 | treasury −2 per stone | F85, F86 |
| shinbutsu | Temple dues (temple economy, danka) | relief, devotion +3 | treasury −1% of income | F95 |
| shinbutsu | Obon (festival and memorial) | happiness +0.15 | pause 0.4, 3 days | F95, F105 |
| shinbutsu | Ise pilgrimage | devotion +3, trade +5% | pilgrims paused 3 days | F99 |
| egyptian | Wag, Sokar, Min festivals | happiness +0.15, legitimacy +1 | pause 0.4, food +10% | F120, F121 |
| egyptian | Offerings reversion (temple economy) | clergy fed; relief | food −5% of stores (simulated) | F112 |
| egyptian | Ka-servant mortuary cult (memorial) | legitimacy +0.5 | treasury −1/day | F115 |
| inca | Inti Raymi, Capac Raymi (festival) | legitimacy +2, happiness +0.1 | pause 0.4, food +15% | F143 |
| inca | Fasts | devotion +3 | happiness −0.05 | F144 |
| inca | Ceque shrines (observance) | stability +1 | pause 0.2 | F141, F142 |
| greek | Panathenaia, Dionysia (festival) | happiness +0.2 | treasury −3 (liturgies), pause 0.4 | F159-F162 |
| greek | Thesmophoria fast day | devotion +2 | output −2% | F163, F164 |
| greek | Mysteries at Eleusis (pilgrimage-like initiation) | devotion +4 | initiates paused 2 days | F157, F165 |
| classic_maya | Period endings (festival, every 20 days of the game year) | legitimacy +2 | treasury −2, pause 0.4 | F181-F184 |
| classic_maya | Ancestor rites (memorial) | stability +1 | pause 0.2 | F185-F187 |
| islam | Prayer, Friday prayer (observance) | stability +1, happiness +0.05 | pause 0.25 for 1 hour each 7 days | F205, F221 |
| islam | Ramadan (fasting, 30 days) | devotion +5, food −15% (simulated) | output −3%, happiness −0.05 | F204 |
| islam | Zakat (alms) | relief | treasury −1/day per 50 people | F223 |
| islam | Waqf (temple economy) | relief, output +2% in the capital | treasury −2% of income | F224 |
| islam | Hajj (pilgrimage) | devotion +5, legitimacy +1 | pilgrims paused 5 days, treasury −5 | F226, F227 |
| islam | Visiting graves (memorial) | happiness +0.05 | pause 0.1 | F228 |

The sizes are game numbers; Phase 2b may tune them, keeping every custom's benefit and cost. Monastic work (teaching,
`knowledge`) is given only to traditions where section 20 confirms schools or teaching by clergy; until a row confirms
it, no tradition has it (R-R1). Kurban Bayramı's sacrifice (F245), blót sacrifice (F77), capacocha (F149, F150),
Maya bloodletting and captive sacrifice (F180, F183, F190) are codex only: no custom, no NPC act, no item (spec respect
rules).

### 5.4 Schedules and the pause

MineColonies has no API for a new citizen activity (GT Q2.7). Without a Mixin (D-R1, Scott's card of 2026-12-07):

- **The clergy** run services through their own AI (section 4.1).
- **Other citizens** lose work time through MineColonies' own pause, `ICitizen#setPaused` (GT Q2.7, the switch Colony
  Relations uses for leave days): at the start of a service or festival, `round(x · m · A)` adherents of working age
  (not guards, not children, not already paused, not on a Colony Relations leave) are paused, and unpaused when it
  ends. `ReligionRecord.paused` remembers exactly whom Religion paused; Religion never unpauses anyone else (R-R5). A
  restart unpauses every recorded citizen whose time is over.
- **Visible crowds** come from the `leisure` controller in each temple blueprint (GT Q2.6); how often citizens visit is
  measured in Phase 2b (R-R2).
- **Calendar:** a game year of `religion.yearDays` (120) days. Each festival has `dayOfYear` and `days`; weekly
  observance runs every 7 days. Service hours: 1 hour (1,000 ticks) from the 2nd hour of the morning. This compression
  is a labeled simplification.
- **Festivals never block work:** guards, builders with an open work order, couriers and the clergy are never paused,
  and no request or work order is cancelled (the deadlock GameTest checks it).

### 5.5 Existing government policies and institutions

- Government policies `tithes`, `almonry`, `church_estates` and `festival_calendar` already pay or cost money and morale.
  When Religion is on, a custom and a policy of the same institution do not stack: the larger effect applies (R-R9).
- `temple_exemption` (Pharaonic, waits for 07): clergy and temple workers are exempt from levies and corvée (Pharaonic
  S5, F125, F127): they are skipped by `Wars.strength` levy counts and captive labour.
- Ecclesiastical "Holy Days" (owned by 07): the Latin holy-days festival above, with its pause.
- Trait keys without a reader today (GT integration): `festivalMorale` (pious) multiplies festival happiness,
  `researchSpeed` (pious) multiplies `knowledge`, `otherFaithOpinion` (pious_leader) multiplies friction (section 8.2).

## 6. Missions, congregations, policies

### 6.1 Who may send missionaries

The spec gates missionaries and apostles by type (universalizing). Rule 1 adds the government's documented practice
(D-R5):

| Government | Missionaries | Apostles (congregations abroad) | Basis |
|---|---|---|---|
| monarchy, merchant_republic, ecclesiastical_principality | yes (friars, church-wide) | yes | F7, F8 |
| clan_chiefdom | yes (friars) | no (`UNVERIFIED`) | F49 |
| military_order_state | yes (missionary bishops); conquest first | no | F58, F61, F62 |
| mining_free_town | no (missions abroad `UNVERIFIED`) | no | |
| sultanate | dervishes, own and newly conquered settlements only | lodge founding, own and conquered only | F194, F212, F214 (reading) |
| shogunate | no: none sent, travel abroad banned | no | F93, F94 |
| jarldom, pharaonic_throne, sapa_empire, polis, holy_lordship | no (ethnic) | no | F73, F75, F151, F176 |

Player factions follow their government's row; without a government, their state religion's type alone decides.

### 6.2 Missions and congregations

- **Mission:** a clergy worker in a missionary slot (or, for simulated towns, an abstract one) is sent to a settlement of
  another faction (or, for the Sultanate, one of its own or newly conquered settlements with a minority) for
  `religion.missionDays` (30). While away the worker is paused at home (missions are abstract, D-R19), the sender pays 5
  Influence, and the target gets channel strength `K_m` (section 7.1). Refused at war, toward a Hostile faction, or when
  the target's policy bans the tradition (an incident, section 8.4).
- **Congregation:** an apostle (level 4+ hut) founds one in a settlement where its tradition already has 10%, for 20
  Influence and 10 emeralds. It is a lasting source `K_g` until the host closes it (policy, incident) or the settlement
  ends. In an AI faction's real colony a small chapel decoration may be placed (Phase 4, `UNVERIFIED` placement path);
  in a player's colony and in simulated towns it is abstract and places no blocks (D-R8).
- **AI:** Goals' action `send_missionaries` (GT integration 4) is read: an AI faction with a missionary row sends one when
  its goal weight × free slots × (a target of another religion within 600 blocks with relation not Hostile) passes 1,
  once per review (10 days).

As built in Phase 4a: section 18 (readings D-R38).

### 6.3 Policies toward other religions

| Policy | Effect on minorities | Conversion boost P_to (to the state religion) | Minority growth P_from | k (section 3.3) | Allowed for | Basis |
|---|---|---|---|---|---|---|
| `protected_minority_tax` | Keep religion, pay jizya (now from real composition), exempt from levy, communal autonomy | 1.0 (conversion ends the tax: F230) | 0.5 | 0.5 | sultanate | F229-F231, Sultanate S1 |
| `toleration` | Keep religion | 1.0 | 1.0 | 0.75 | merchant_republic (charter, F33, F34), mining_free_town (F72, F53), polis (F167, F168), jarldom (F74), monarchy (protection with restrictions, F23) | as listed |
| `conversion_pressure` | Missions and incentives at home; friction | 2.0 | 0.5 | 1.0 | ecclesiastical_principality (against heresy: the inquisition and the bishops' unrest over it, F42), monarchy (incentive: the house for converts, F24) | |
| `conquest_conversion` | Conquered settlements face strong pressure; rights for converts | 4.0 in a settlement taken within 100 days, else 2.0 | 0.25 | 1.5 | military_order_state (F58, F63), ecclesiastical_principality (Riga, F8, F43) | |
| `registration_ban` | One named tradition banned (Christianity); all others registered with a temple | 3.0 for the banned tradition only | 0 for the banned tradition | 1.25 | shogunate | F95, F96 |
| `incorporation` | Conquered peoples keep their cults and add the state cult; some cults suppressed | 1.5 in conquered settlements | 1.0 | 0.75 | sapa_empire | F131, F134, F148 |

Governments with no sourced policy (clan_chiefdom, pharaonic_throne, holy_lordship) get `toleration` as a game
default with no historical claim (D-R15). Two policies are not in the spec's list (`registration_ban`,
`incorporation`): Rule 1 requires the documented practice (D-R14).

Every harsh policy carries its documented cost and exit: `conquest_conversion` has the Christburg exit (converts keep
their own law and personal freedom, F65) and its cost (the 1260 rising, F65: the revolt chance of section 6.4);
`registration_ban` has the exit of renunciation (F95) and its cost (unrest k = 1.25); `protected_minority_tax` has the
exit of conversion (F230).

Changing policy: 25 Influence and council approval through `Policies.approval(content, n, "religion_policy")` (spec:
"changing policy costs Influence and may require council approval"); only to a policy allowed for the government.
As built in Phase 4b: section 19.4 (readings D-R39).

### 6.4 Conquest

When a settlement is ceded (peace term `cede_settlement`) or occupied (`War.occupied`), its people keep their
traditions; the new holder's policy then applies with P_to above. Under `conquest_conversion` the conquered settlement
also rolls a revolt chance `0.002 · minority share` a day for 100 days (an existing rising or unrest event, Phase 4);
converts under it count as "rights kept" (the Christburg exit) and stop the revolt roll once the minority share falls
below 0.2. As built in Phase 4b: sections 19.1 to 19.3 (readings D-R39).

## 7. Spread

### 7.1 Conversion probability

For a person of tradition `a` in settlement `s`, the chance per day of converting to tradition `b ≠ a` (spec section
4.2 formula):

```
p(a→b) = β · K_b · (1 − d/100) · C(a→b) · H · P
```

| Symbol | Meaning | Value |
|---|---|---|
| β | `religion.conversion.base` | 0.01 |
| K_b | channel strength of `b` in `s` (sum of channels below) | |
| d | the person's devotion (simulated towns: the town's devotion of `a`) | |
| C | compatibility from the traditions' data | 1.0; 1.5 between `latin_christianity` and `utraquism` |
| H | home factor: 0.5 if `a` is ethnic and is the state religion of `s`'s faction ("resists strongly at home", spec 4.2) | else 1 |
| P | policy of `s`'s faction: P_to if `b` is its state religion, else P_from | section 6.3 |

Channels (spec section 4.2):

| Channel | K | Available to |
|---|---|---|
| Contact inside the settlement | `x_b · u_b`, x_b = share of `b` in the settlement (for a real citizen: spouse counts 3, coworkers in the same building 1 each, the rest by share; friendships from Colony Relations only if an API exists, `UNVERIFIED`) | all; u = 1 universalizing, 0.6 mixed, 0.2 ethnic |
| Contact across borders | `0.5 · u_b · σ_A · e^(−dist/300)`, dist = blocks to the nearest settlement of faction A (state religion `b`) that shares a border with `s`'s faction (Territory adjacency) or is within 600 blocks | all |
| Missionaries | `K_m = 1 − 0.5^n`, n = active missions in `s` | section 6.1 |
| Congregation | `K_g = 0.5` while it stands | section 6.1 |
| Migration | no probability: migrants carry their tradition (section 7.4) | all |
| Conquest | no probability: P_to of the new holder (section 6.4) | all, by policy |

Real colonies roll each eligible citizen once a day; simulated towns convert `n_a · p` people with stochastic rounding
(seeded by save seed, town and day, like other daily runs).

**Worked example 1 (contact).** A Venetian town (state religion Latin Christianity, `toleration`) of 40: 30 Latin
Christians at d = 60 and 10 Norse migrants at d = 40. For a Norse citizen: K = 0.75 · 1.0 = 0.75, H = 1 (Norse is not
Venice's state religion), P = P_to = 1.0: p = 0.01 · 0.75 · 0.6 · 1 · 1 · 1 = 0.0045 a day; the town expects
10 · 0.0045 = 0.045 converts a day, about one every 22 days. The reverse: K = 0.25 · 0.2 = 0.05, p = 0.01 · 0.05 · 0.4 ·
1 · 1 · 1.0 = 0.0002; 30 · 0.0002 = 0.006 a day, about one in 170 days.

**Worked example 2 (mission against an ethnic home).** A friar from a Monarchy in a Jarldom town of 30 Norse at d = 50:
K_m = 0.5 (one mission) plus contact 0 = 0.5, H = 0.5 (Norse at home), P = P_from of a Jarldom (`toleration`) = 1.0:
p = 0.01 · 0.5 · 0.5 · 1 · 0.5 · 1 = 0.00125; 30 people expect 0.0375 a day, about 1.1 converts in a 30-day mission.

**Worked example 3 (conquest).** A Military Order State takes a Norse town of 20 at d = 40. Contact from 3 garrison
Christians (x = 0.15): K = 0.15; P = P_to 4.0; H = 1 (Norse is no longer the holder's state religion): p = 0.01 · 0.15 ·
0.6 · 1 · 1 · 4 = 0.0036, 17 Norse · 0.0036 = 0.061 converts a day (corrected in Phase 4b: this line first said
20 · 0.0036 = 0.072, counting the garrison), and revolt chance 0.002 · 0.85 = 0.0017 a day. Tested in `ConquestTest`
(section 19.2).

### 7.2 Devotion after conversion

A convert starts at d = 30 in the new tradition; its old record is dropped. A conversion fires `ConversionEvent`
(cancellable) per real citizen and one aggregate per simulated town and day.

### 7.3 Ethnic traditions

Ethnic traditions spread through migration, conquest (their holder's policy) and weak contact (u = 0.2); they never get
missions or congregations (validator rule 2 and the GameTest of section 11).

### 7.4 Migration

Colony Nations' network migration and emigration (`faction/Network`, `sim/Economy`) move people between simulated
towns. Religion moves the same number of people from the source's composition (largest remainder) to the destination.
Real colonies' new citizens follow section 3.4. As built (section 17.4, D-R37): one migrant at a time, its tradition
drawn weighted by count, since largest remainder would always move the majority.

## 8. Relations

### 8.1 Same religion

- Opinion modifier "Shared faith" moving toward +10 by 0.5 a day between factions with the same state religion that
  have a relation; it fades by 0.5 a day otherwise.
- Treaty value: `AiDiplomacy.value` and `Diplomacy.evaluate` add +5 for the same state religion (additive hook).
- Religious bloc in the Diplomacy pillar (spec 04): a `PowerInputs.Provider` registered through
  `INationsApi.registerPowerInput` (no Balance of Power code change) giving `bloc_i = min(3, Σ_j BoP_j / 100)` over
  factions j with the same state religion and opinion ≥ 25. Its weight is data (`bop_weights`).

### 8.2 Friction

```
f = F_type · (1 + 0.5 · [missions or congregations between them]) · t_pious
```

- `F_type`: 1.0 if both state religions are universalizing and differ; 0.4 if one is universalizing and the other
  ethnic or mixed; 0 if both are ethnic (ethnic: "low friction abroad", spec 3.2).
- Applies only to factions in contact: a shared border or a mission between them.
- `t_pious`: the pious_leader trait's `otherFaithOpinion` multiplier (1 without it).
- Opinion modifier "Religious friction" moving toward −8 · f by 0.5 a day.
- Threat intent: `ThreatDay.facts` passes `min(1, f)` instead of the literal 0 (GT integration 2), and
  `threat_coefficients` `intent.religion` becomes 0.10 (from `tools/textgen/power.py`).
- Goals' `other_religion` target matches when the two state religions differ (GT integration 4).

**Worked example.** A Sultanate and a Monarchy share a border, and the Monarchy runs a mission in a Sultanate town: f =
1.0 · 1.5 = 1.5; opinion drifts toward −12; threat intent gets 0.10 · min(1, 1.5) = 0.10.

### 8.3 Religious casus belli

A casus belli `holy_war` (data in `tools/textgen/war.py`) only for governments whose model documents religiously
sanctioned war in the period, and never by religion alone (spec section 5): it also needs a religious incident with
the target in the last 120 days, or co-religionists (≥ 30% of a settlement) under the target's rule.

| Government | Documented | Basis | Extra condition |
|---|---|---|---|
| monarchy | crusade (Third Crusade, Saladin Tithe) | F25, F26 | target's state religion differs |
| merchant_republic | crusading fleets and holy leagues | F36, F37 | target's state religion differs |
| ecclesiastical_principality | Livonian crusade (Riga) | F8, F43 | target is not Latin Christian |
| military_order_state | crusading bulls | F59, F61, F62 | target is not Latin Christian |
| mining_free_town | papal crusades against the Hussites (it was a target) | F53 | no CB granted (it did not wage them) |
| sultanate | wars backed by a chief mufti's ruling (Safavids, Cyprus) | F237, F242, F243 | the Spiritual council seat is filled (a ruling) |
| others | none documented (Inca: scholarly reading only; Maya: refuted; Norse, Tokugawa: none) | F131, F148, F188, F189 | none |

The casus belli raises the war desire only like other casus belli in `Wars.plan`; AI-versus-player war stays governed
by `government.war.againstPlayers` (off by default).

### 8.4 Incidents

`ReligiousIncidentEvent` kinds: `mission_refused` (target bans the tradition or is Hostile), `congregation_closed` (host
switches to a pressure policy), `festival_dispute` (border settlements of two universalizing religions on festival
days, chance 0.01 a day). Each: opinion −10 both ways, a news line to players who met both, and it counts as the
incident for 8.3.

## 9. API, events, commands, config

### 9.1 API (`INationsApi`, additive)

- Register: `registerTradition`, `registerCustom`, `registerSpreadChannel(id, ChannelProvider)`, `registerReligionPolicy`.
- Query: `stateReligion(faction)`, `composition(settlement)`, `composition(faction)`, `devotion(settlement)`,
  `citizenFaith(colony, citizenId)`.

### 9.2 NeoForge events (`api/event/`, subclasses of `NationsEvent`)

`ConversionEvent` (cancellable), `CongregationFoundedEvent`, `FestivalStartedEvent`, `ReligiousIncidentEvent`,
`StateReligionChangedEvent`.

### 9.3 Commands

`/colonynations religion [faction <id>|town <id>|citizen <colony> <id>|now]`, `... religion festival <town> <custom>`
(admin start), `... religion convert <town> <tradition> <count>` (admin).

### 9.4 Changing a state religion

- Player faction: a reform (the `government/Reforms` flow): 60 Influence, 20-day transition with Stability target −20,
  Legitimacy −10, policy reset to the new tradition's default.
- AI: the Jarldom's documented ruler-led conversion (F74, F87, F88) as a government event when the Jarldom has a relation
  with a Latin Christian faction (chance on review days 0.02, × 2 with a mission from it); other AI factions do not
  change religion.
- Both fire `StateReligionChangedEvent`.

### 9.5 Config section `religion` (Rule 8)

`enabled` (true), `genericLabels` (false), `conversion.base` (0.01), `devotion.rate` (0.05), `stability.enabled`
(true), `customs.enabled` (true), `customs.pauseCitizens` (true), `yearDays` (120), `missions.enabled` (true),
`missionDays` (30), `congregations.enabled` (true), `relations.enabled` (true), `holyWar` (true), `startUtraquistShare`
(0.3), `playerDefault` (`latin_christianity`). Client: `religionLayer` (false). Turning `enabled` off stops the daily
run, removes the Stability term and the happiness modifier at the next re-application, unpauses every recorded
citizen and keeps the record.

## 10. Server, UI, network

### 10.1 Server

`core/ReligionService` runs in `NationsService.newDay()` after `governments` and before `power` (GT integration 10), so
threat reads the same day's friction. Order: devotion, customs schedule, conversion, missions, relations, Stability
hook. A keeper every 40 ticks applies pauses and the happiness modifier (like `CaptiveKeeper`). AI towns: a
`building_profiles/cn_temple.json` with need `faith` lets `BuildPlanner` plan the hut, and `Materializer` places it
from the culture theme pack (Phase 2a; agreed first with the Outposts and Capital Settlements threads, which also change these classes).

### 10.2 UI

- **Town Hall Religion tab:** a module view on the Town Hall (as the council modules, GT integration): state religion
  and type, composition chart (bars), devotion, active customs and the next festival, clergy and missionaries, policy,
  codex entry with sources.
- **Hut window:** workers with titles, missions in progress, congregation sizes, upgrade path (MineColonies' worker
  window plus one module tab, GT Q1.10).
- **Faction panel:** the existing religion row (GT integration 7) shows the state religion of any listed faction and,
  for met factions with trade intel or better, the composition rounded to 10%.
- **Map layer (optional, client toggle):** majority religion per territory chunk, sent with the territory palette's
  rules (only factions the player has met).

### 10.3 Network

Payloads sent only where the channel exists (`NetworkRegistry.hasChannel`, as Territory): `ReligionTabPayload` (on
opening the tab), `ReligionLayerPayload` (one byte per region cell, palette index; only with the layer on).

### 10.4 Performance (Rule 5)

The daily run is O(people + settlement pairs within 600 blocks). Budget: 2 ms per dawn for 60 factions and 3,000
citizens, measured by a unit perf test (Phase 3) and the soak; if over, the run splits over the three ticks after
dawn like `PowerService`. The keeper touches only citizens with a pending pause change.

## 11. Tests

### 11.1 Unit (pure, `src/test`)

`TraditionsTest` (data loads, every government has a state religion, anchors exist), `DevotionTest` (section 3.2
example), `ConversionTest` (examples 1-3 of section 7.1), `PoliciesTest` (6.3 table, k values), `FrictionTest`
(8.2 example), `CustomsTest` (Rule 9: every custom has benefit and cost; m(D)), `ReligionSaveTest` (round trip, old
save without the record).

### 11.2 GameTests (`src/gametest`, batch `colonynations_religion`), the spec's six

1. **Ethnic traditions never send missionaries:** 100 simulated days with AI factions of every ethnic tradition and the
   Shogunate next to towns of other religions: zero missions.
2. **Apostles found congregations only for universalizing traditions with a basis:** congregations exist only for rows
   of section 6.1.
3. **Conversion math:** the real server's daily run gives the worked example's expected counts within tolerance over a
   seeded 500-day run of a test town.
4. **Festival without deadlock:** a real colony with a temple and workers; a festival pauses then releases its share;
   no citizen stays paused, work orders and requests progress, no citizen Religion did not pause is touched.
5. **No deity entity:** Colony Nations registers no `EntityType`, and no entity in the world after a festival has a
   name or type from the deity word list.
6. **Codex has no scripture text:** the content validator (section 11.3) runs in CI; the GameTest repeats its Java
   twin on the loaded lang.

### 11.3 Content validator additions (`religion_checks`)

- Basis anchors and F ids exist (2.3 rule 1); missionary/apostle gate (rule 2, 3); Rule 9 for customs.
- **No scripture:** no codex or lang value contains a quotation of more than 12 words, a chapter-and-verse reference
  (`\b\d{1,3}:\d{1,3}\b`), or the name of a scripture followed by a quotation; this is a heuristic that cannot prove
  absence (R-R18), and the codex is written as description, never quotation of scripture.
- Killing rites only in `.note` keys (existing check; the RITE list already has `temple`, `priest`, `festival`, GT
  integration 12).

### 11.4 Soak (deliverable 8)

`FactionSoakTest#twoHundredDaysWithReligion`: 10 AI factions, 200 days, 3 seeds; reports composition changes per
faction, congregations, missions, incidents, holy wars, Stability range and the daily run's cost.

## 12. Phase 1 as built (0.42.0-religion1)

What Phase 1 built, and where it differs from sections 2 to 11 (each difference is a reading, flagged in
[risks-and-questions.md](risks-and-questions.md)).

- **Data.** `traditions/<id>.json` (nine files) from `tools/textgen/religion.py`, schema `schemas/tradition.schema.json`,
  `data/TraditionDef` in `Content.traditions`. `Content` drops a government row of a second tradition and compatibility
  with an unknown tradition. Clergy rows may carry variants that are not government ids (`senior`, `female`, `high`,
  `shrine`: titles for Phase 2a). The `customs` list and missionary `reading`/`scope` per row of section 2.3 come with
  Phases 2b and 4; the tradition-level `scope` (`own_and_conquered` for Islam) is in.
- **Validator** `religion_checks` (section 11.3): basis anchors, F ids in the source list and cited in the tradition's own
  subsection, one state religion per government, missionary and apostle rows only for universalizing or mixed traditions
  and only for their own governments, lang keys, and the scripture heuristic (chapter-and-verse, quotation over 12 words)
  on every `colonynations.religion.*` and `colonynations.codex.religion.*` value, with a self-test.
- **Record.** `religion/ReligionRecord` in `WorldState.religion` (version 1, schema stays 2): `faiths` by citizen UUID
  (tradition, devotion, `sinceDay`, settlement, `seenDay`, captive), `towns` by settlement id (counts, devotion per
  tradition, people, real), `states` by faction id (religion, policy, government it was set for, `chosen`, `changedDay`,
  share, Stability term), `day`. An older save gets an empty record (`WorldStateJson.repair`).
- **Daily run** `religion/ReligionDay` (pure), called by `core/ReligionService` between the government day and the
  Balance of Power: (1) each live faction's state religion: the tradition that lists its government; a player faction
  without a government takes `religion.playerDefault`; a new government moves it (a `StateReligionChangedEvent` and news
  to players who know the faction) unless it was `chosen` (admin command); the policy resets to the government's default.
  (2) Each standing settlement: a real colony (state REAL, colony found) counts its citizens' faiths; any other settlement
  keeps counts that scale with its population (largest remainder). (3) The faction's share and Stability term.
- **Who believes what at the start (section 3.4).** AI factions: the state religion at devotion 50, except the Mining
  Free Town (`religion.startUtraquistShare` 0.3 Utraquists) and the Sultanate (`government.sultanate.protectedShare` 0.3,
  the Government Phase 7 stand-in, in a group `other`, shown as "Other faiths"). Real citizens of those two take the
  minority when a stable number from their UUID is below the share, so a split never changes between runs. A child takes
  a parent's tradition at the parent's devotion - 10: MineColonies keeps the parents' names
  (`ICitizenData#getParents()`, `api/colony/ICitizenData.java:304`, `core/colony/CitizenData.java:1993`), matched to a
  citizen of the same colony; a parent elsewhere is not found, and the child follows the state religion. A captive
  (`WorldState.captiveCitizens`) takes its home faction's state religion and is left out of the holder's counts. A
  faith unseen for 30 days is dropped.
- **Devotion.** Section 3.2 as written; Phase 1 has no clergy hut (2a) and no customs (2b), so `c = L = B_customs = 0`
  and devotion moves from 50 toward 20 + traits. `B_traits`: leader trait `pious_leader` +5 and government trait `pious`
  +3 (the "pious personality" of 3.2: no personality of that id exists, the government trait does).
- **Stability.** Section 3.3 as written, in `GovState.religion` (`"stability"`) and added by `GovStats.target`.
  Policies are used only for `k` in Phase 1; their defaults are in `Religion.defaultPolicy` (D-R23).
- **Sultanate.** `Sultanate.protectedPeople` = the town's people outside the state religion at the last run (all of
  them, D-R24), else the stand-in share; so the jizya and the levy read the composition.
- **Config** `religion`: `enabled`, `genericLabels`, `stabilityEnabled` (section 9.5's `stability.enabled`, flat),
  `devotionRate`, `startUtraquistShare`, `playerDefault`. The other keys of 9.5 come with the phases that read them.
  Off: no run, the Stability term goes at the next dawn, the Sultanate goes back to its stand-in, the record is kept.
- **API** (section 9.1): `stateReligion(faction)`, `religiousComposition(settlement)`,
  `factionReligiousComposition(faction)`, `devotion(settlement)`, `citizenFaith(UUID)` (by UUID, since MineColonies
  reuses citizen ids). New traditions register as datapack files in `traditions/`, like all other content; the register
  calls for customs, spread channels and policies come with Phases 2b to 4. Event `StateReligionChangedEvent`.
- **Panel and commands.** The Faction panel's overview row reads "State religion: <name>" (generic name with
  `genericLabels`). Admin `/colonynations religion faction <id> | town <id> | citizens | now | set <faction> <tradition>`.
- **Tests.** `TraditionsContentTest` (4), `ReligionTest` (10: the worked examples of 3.2 and 3.3, scaling, first run,
  `GovStats.target`, reform and chosen religion, real citizens, the stable split, switched off, save and an old save).
  GameTests `ReligionGameTests` (batch `colonynations_religion`, X 280000, Z 50000): spec tests 5 (no deity entity) and 6
  (no scripture in the codex) and the daily run over an AI Mining Free Town with a real colony of six citizens.

## 13. Phase 2a part 1 as built (0.44.0-religion2a)

Phase 2a came in two parts in the same build: part 1 (this section) is the temple and the clergy; part 2 (section 14)
adds the titles of 4.2 and AI towns that plan, place and staff temples.

- **Hut and job** (section 4.1), package `clergy/`: `ClergyBuildings` registers block `colonynations:blockhuttemple`
  (`BlockHutTemple`, an `AbstractBlockHut`), its item, its own block-entity type `colonynations:cn_temple`, building
  `colonynations:cn_temple` (`BuildingTemple`, an `AbstractBuilding`, max level 5, schematic name `cn_temple`) in
  `minecolonies:buildings`, and job `colonynations:clergy` (`JobClergy`) in `minecolonies:jobs`. The worker module
  (`ClergyModules.CLERGY_WORK`, key `colonynations_clergy_work`; primary Mana, secondary Knowledge, not in rain,
  1, 1, 2, 2, 3 workers by level from `religion/Temples.workers`) is built when the building entry is, so its runtime id
  matches on both sides. Recipe: planks around a golden scepter and a book (like MineColonies' huts); the model is the
  Mystical Site's. The registries are fixed at start-up, so the hut exists with `religion.enabled = false`.
- **Clergy AI** `EntityAIClergy` (like the researcher and the councillors): walk to the temple, keep it once a minute
  (work experience 2, a little food). Services and teaching come with the customs (2b). Model: teacher, noble for a
  Military Order colony (`ClergyLook`, published by the daily run; D-R28).
- **Coverage** (section 3.2): `ReligionDay.Temple(level, clergy)` per settlement. Real colonies: `ReligionService.temples`
  reads each built `BuildingTemple` and `IBuilding#getAllAssignedCitizen()`; simulated towns: building records of type
  `cn_temple`, fully staffed. The temples serve the state religion's adherents (D-R26): `c = min(1, Σ clergy (8 + 4 L) /
  A)`, `L` = the highest temple level; other traditions keep `c = L = 0`. An unstaffed temple gives `L` only.
- **Blueprints** (section 4.3): `tools/blueprints/gen_temples.py` writes five packs, `blueprints/colonynations/
  temples_<theme>/` ("Colony Nations Temples: Valeborn", ... ), each with `religion/<form>/cn_temple1..5.blueprint` for
  its forms (11 form-and-theme pairs, 55 blueprints), `pack.json` (mods structurize, minecolonies, colonynations) and an
  icon of our own pixels. Every level keeps the hut at (1, 1, 1) and contains the level below, so MineColonies' upgrade of
  the same hut fits; vanilla blocks only; aniconic mosque decoration. Layouts per form: parish church (nave, chancel from
  level 2, bell tower from 4, aisle columns at 5); hall with a fenced cult house from level 2; Buddhist main hall on a
  podium, priests' quarters from 2, shrine with torii, worship hall and main hall from 3; mud-brick shrine (levels 1-3)
  then a walled precinct with a pylon gate, court, columned hall and sanctuary (4-5); courtyard temple (stone buildings
  round a court, thatch); temple in a precinct with the altar outside before its door (columns in antis, colonnade from
  4); stepped pyramid with a projecting stairway and a shrine room on a plaza with stelae; prayer hall with mihrab niche
  and minbar, dome from 2, minaret, portico from 3, medrese cells and a fountain at 5. Sizes and materials: D-R27.
  `Temples.blueprint(form, culture, level)` names the pack and path for part 2. CI checks the files match the generator
  (`gen_temples.py . --check`). The `leisure` decoration controller of 4.3 is left for Phase 2b, where the services
  Mixin (D-R1) decides how citizens reach the temple.
- **Tests.** `TemplesTest` (4: workers and paths, all 55 files present for every tradition's form, coverage in simulated
  and real towns with design 3.2's worked example, minorities without coverage). GameTests: `theDailyRunCountsARealColony`
  now places a temple as the build tool does, hires a clergy worker and checks the next run's devotion step;
  `templeBlueprintsLoadWithTheHut` loads all 55 blueprints through Structurize and finds the hut at each primary offset.

## 14. Phase 2a part 2 as built (0.44.0-religion2a)

- **AI towns plan a temple.** `building_profiles/cn_temple.json` (written by `tools/textgen/religion.py`): prestige 1 per
  level, 6 build points per level, from village tier, one per town (like the library; game values, D-R30). The build
  planner scores it like any other building (docs/02 "Build planner") but skips it while `religion.enabled` is false or
  the government has no state religion with a building form (`Temples.plannable`). Outposts never plan one: `cn_temple`
  is on no outpost hut list, so `Outposts.allowed` refuses it. Simulated towns count the record at once (section 13).
- **AI towns build it.** When a town becomes a real colony (`Materializer`) or catches up (`Construction`), a `cn_temple`
  record takes its blueprint from the temple packs, not from the culture's style pack by name: `Temples.formFor` gives the
  form of the faction's recorded state religion (else its government's, design 2.2), `Temples.blueprint` the pack of the
  culture's theme and the level's path, and Structurize's `getBlueprintFuture(pack, path, true, provider)` loads it.
  Upgrades reuse the building's own pack and path with the next level, as for every other hut. The pasted hut registers
  as `BuildingTemple` and MineColonies' own auto-hiring fills its clergy places from jobless citizens
  (`WorkerBuildingModule#onColonyTick`, `core/colony/buildings/modules/WorkerBuildingModule.java:165-176` at tag
  `v1.21.1-1.1.1420`). Agreed with the Outposts thread before the change; no signature changed.
- **Titles** (section 4.2, `Temples.clergyTitle`). MineColonies names a job in the hut window and the citizen window by
  the job entry's one translation key (`CitizenData.java:1082` sends `getJobRegistryEntry().getTranslationKey()`), so
  those show "Clergy" for every tradition (D-R29). The titles appear where Colony Nations draws the text: the faction
  panel row "Clergy: <title>" (an ordinary temple's first worker), and `/colonynations religion town <id>`, which lists
  each built temple of a real colony with every clergy worker as "Name (Title)". Rules: the Ecclesiastical
  Principality's Canon serves only in the capital's level-5 temple (F39), elsewhere the Parish priest (F18); a government
  the tradition lists by id takes its own title (Military Order: Priest-brother, F60); the second worker of a level-3+
  Tokugawa temple is the shrine priest (negi, F96); the first worker of a level-4+ Egyptian temple is the ḥm-nṯr, senior
  to the wꜥb priests (F113); the first worker of the Inca capital's level-5 temple is the villac umu (F135, F136); a
  woman in a Greek polis is hiereia, a man hiereus (F153, F154); "first" means first hired (the worker module's order).
  The Egyptian and Inca "first worker" placements are game readings (D-R29).
- **Tests.** `TemplesTest` +2 (the title table, the form from the state religion and `plannable`); `TemplePlanningTest`
  (4: the profile loads, a monarchy's village plans exactly one temple, none with Religion off or without a state
  religion, none in a hamlet). GameTest `anAiTownBuildsAndStaffsItsTemple` (X 283000, Z 50000): an AI town founded with a
  temple in its record pastes it from the expected temple pack and path, hires a clergy worker by auto-hiring, the town
  command names its title, and the record's growth to level 2 makes `Construction` upgrade the real temple from the
  level-2 blueprint.
- The `leisure` controller stays with Phase 2b (section 13).

## 15. Phase 2b part 1 as built (0.49.0-religion2b1)

Phase 2b is split in two. Part 1 (this section) gives the customs their data, calendar and effects on the faction and its
simulated towns. Part 2 brings the real-colony effects: citizens walking to services through the one Mixin Scott allowed
(D-R1), the happiness modifier `colonynations_religion`, relief for the least happy citizens, the `leisure` controller,
`temple_exemption` and the deadlock GameTest.

### 15.1 Data

`customs/<id>.json` (25 files, written by `tools/textgen/religion.py`, schema `custom.schema.json`, `data/CustomDef`,
`Content.customs`): `tradition`, `kind` (observance, festival, fasting, temple_economy, alms, memorial), `schedule`,
`hours` (attendance on an active day, 10 = the working day), `benefits` and `costs` (both non-empty, Rule 9),
`basis` (an anchor of section 20 with its F ids) and lang name and description. Effect keys: `happiness`, `devotion`,
`stability`, `legitimacy`, `pause`, `output`, `capital_output`, `food`, `relief`, `treasury` (flat emeralds),
`treasury_per_50` (emeralds per 50 adherents) and `income_share` (a share of the faction's daily income). Costs carry
their sign (output -0.03, treasury -2); a lower food use is a benefit (`food` -0.15 in Lent and Ramadan). The rows are
section 5.3's, with these differences:

- Pilgrimages (Latin, Ise, Eleusis, Hajj) wait for Phase 5a, which brings pilgrimage centres and the hook spec 08 asked for.
- Counts per year where 5.3 named none: holy days 4 (a game choice: the source gives "more than 100" days in some dioceses
  and 36 plus Sundays after 1642, F10), blót 4 (Natmus' hedged count; Snorri gives three, F76, F77), Egyptian festivals 3,
  Inca festivals 2 (F143), Greek festivals 2, rune stones and grave visits 2, All Souls, Obon, Thesmophoria and ancestor
  rites 1. Rune stones cost 2 emeralds each time (5.3: "per stone").
- The validator (`religion_checks`) and `Content` also require a known tradition, one schedule kind, a basis in the
  tradition's own subsection, lang text, and a `pause` cost wherever `hours` > 0. The killing-rite rule (design 26 of the
  government docs) made the blót description say "the rite itself is told in the codex only".

### 15.2 Calendar, sizes and money

```
year = religion.yearDays (120); weekly observance every 7 days, not scaled
an occurrence of "times" T a year starts on floor(k · year / T) + round(offset · year / 365), k = 0..T-1
its length = max(1, round(days · year / 365)), at most year / T
m = 0.5 + D/100; each effect = (benefit · paid share + cost) · m
stability, legitimacy: standing while the custom is kept (active or not); every other effect on active days only
work lost = pause · m · min(1, hours / 10)
```

- **Offsets** (sourced): Lent (40 days, offset -40) ends as the first holy day begins, because Lent prepares for Easter
  (F11, fetched 2026-12-07); the Inca fasts (3 days, offset -3) end as the festivals begin (F143, "three days" of fast).
  On a 120-day year: Lent days 107-119, holy days 0, 30, 60, 90, Inca fasts 59 and 119, festivals 0 and 60, Ramadan 0-9,
  Maya period endings every 20 days (compressed, said in the custom's text).
- **Worked example (design 5.2)**: on day 30 a Latin town at D = 70 (m = 1.2) keeps the holy day: happiness +0.18,
  festival happiness +0.18, work lost 0.48, food +0.12; the tithe and alms give relief 2.4 and output -0.024; Mass's
  Stability +1.2 and the holy days' Legitimacy +1.2 stand on every day (`CustomsTest`).
- **Money** (`ReligionDay.money`, AI factions only, from the previous run's composition and devotion, all under
  `Category.RELIGION`, added after OTHER as agreed with the Economy thread):
  `treasury` -> `Treasury.spend` (a sink: liturgies, rune stones, ka-servants, period endings);
  `treasury_per_50` -> `Treasury.pay` to each town's purse, `|x| · m_town · adherents / 50` (alms, zakat);
  `income_share` -> `|x| · m · EconomyDay.income` (the 30-day mean; none on the first day) to the purses of the
  faction's towns with a temple, by adherents, or to all its towns when none has one (tithe, temple dues, waqf).
  The capital's own purse is the faction's last source of funds, so a payment the capital would make to itself counts
  as paid. Nothing is created or lost: `CustomsTest` checks `MoneySupply.drift` = 0 every day.
- **Paid share** (`ReligionRecord.State.paid`): when a custom's money falls due, the share paid is recorded, and its
  benefits are multiplied by that share until it next falls due (D-R33). Costs that are not money stay.

### 15.3 Where the effects go

| Effect | As built in part 1 |
|---|---|
| `devotion` | `B_customs` of the state religion's adherents, real and simulated towns, at the town's devotion before the run (`ReligionDay`); minorities keep no custom with a devotion effect (no observance has one, D-R20) |
| `stability`, `legitimacy` | `GovState.religion` "stability" (the share term plus the customs) and "legitimacy", read by `GovStats.target`; at the faction's mean devotion |
| `happiness` | simulated towns: morale `40 x happiness x a` (D-R31); real colonies: part 2 |
| `relief` | simulated towns in famine or below morale 40 (the almonry's condition): morale `2.5 x relief x a` (D-R31); real colonies: part 2 |
| `pause` | simulated towns: production `- work lost x a`; real colonies: part 2 (walking to services) |
| `output`, `capital_output`, `food` | simulated towns: production and consumption fractions x a (`capital_output` in the capital only) |
| `treasury`, `treasury_per_50`, `income_share` | section 15.2 |

`a` is the town's share of state-religion adherents. `Customs.townMods` gives `WorldSim.catchUp` the three numbers; a
catch-up of several days uses the calendar of the day it runs (R-R27).

**No double counting (design 5.5, R-R9).** Where an existing institution or policy stands for the same practice, only
the larger applies: the `festival_calendar` policy's morale (+6) against the festivals' morale, the `almonry`
institution's +5 against relief, and the `church_estates` institution's capital output (+5%) against the waqf's. The
`tithes` policy (Influence, Legitimacy, morale -2) shares no effect with the tithe custom, so both apply. The pious
trait's `festivalMorale` (+0.2) now multiplies festival happiness in simulated towns. Ecclesiastical "Holy Days" is the
Latin `holy_days` custom (the Ecclesiastical Principality's state religion is Latin).

**Who keeps customs (D-R32).** In part 1 only AI factions with a state religion keep customs. A player's faction gets
them in part 2, together with the real-colony effects, so it never has a benefit without its cost.

### 15.4 Config, commands, save

- Config `religion.customs` (true; off: no effect of any custom, and the Legitimacy shift is removed) and
  `religion.yearDays` (120, 28-365).
- `/colonynations religion faction <id>` adds "Customs today: ...; standing Stability, Legitimacy; devotion".
- `ReligionRecord.State` gains `devotion`, `customs` (today's faction-wide effects), `today` (ids) and `paid`; an older
  save gets them from `repair()`. Record version 1, schema 2.

### 15.5 Tests

`CustomsTest` (9): the data (25 customs, Rule 9, sources, no pilgrimage yet), the calendar, the worked example, paid
shares, a simulated town's morale, output and food with the overlap rule, the daily run (B_customs, Stability and
Legitimacy, customs off, D-R32), money with conservation and an empty treasury, `townMods`, and the save. Phase 1 and
2a tests keep their numbers with `religion.customs` off. The GameTest `theDailyRunCountsARealColony` now expects the
share term plus the customs' Stability, and a devotion target with `B_customs`.

## 16. Phase 2b part 2 as built (0.52.0-religion2b2)

Part 2 brings the customs into real colonies: citizens walk to services and festivals through the one Mixin Scott
allowed (D-R1), adherents carry a happiness modifier, unhappy adherents get relief, player factions keep customs, and the
Pharaonic `temple_exemption` works. Section 5.4's pause and the temple blueprints' `leisure` controller are not built:
the Mixin replaces both (D-R36).

### 16.1 The Mixin (D-R1)

`mixin/citizen/CitizenAIServiceMixin` (config `colonynations.citizen.mixins.json`: one common `mixins` entry, `required`
false, `defaultRequire` 1; `requiredMods = ["minecolonies"]` in `neoforge.mods.toml`) targets MineColonies'
`core/entity/ai/workers/CitizenAI.java` at tag v1.21.1-1.1.1420 (`remap = false`):

- **Constructor, at RETURN**: `new EntityAIService(citizen)` adds two states of our own (`GO_TO_SERVICE`, walk check
  every 20 ticks; `AT_SERVICE`, every 40 ticks) to the citizen's state machine with `TickingTransition`, the way
  MineColonies' own minimal AIs (`EntityAICitizenWander`, `EntityAIEatTask`) add theirs in the same constructor.
- **`calculateNextState()`, at RETURN**: when MineColonies chose `WORK` or `IDLE`, `ServiceKeeper.decide` may return
  `GO_TO_SERVICE` instead. Every other choice (guard duty, hospital, raid, sleep, sickness, food, mourning) stays
  MineColonies'. Rain sends citizens idle in MineColonies; that idle is replaced too, so a service is kept in the rain.
- MineColonies' event transition `decideAiTask` runs every 10 ticks and only changes state when the answer differs from
  its last one, so a citizen stays at the service while the answer stays `GO_TO_SERVICE`, and leaves on the first
  decision after the service ends (work goes through MineColonies' own `WORK` -> `WORKING`, which resets the worker AI).
- **Where**: `EntityAIService.nearestTemple` (a `BuildingTemple` of level 1+, not deconstructed, nearest the citizen),
  else the Town Hall, re-read once a minute; walking and arriving through `EntityNavigationUtils#walkToBuilding`
  (`core/entity/pathfinding/navigation/EntityNavigationUtils.java:115`). With neither building, the citizen keeps the
  service where it stands (no work either). At the service the citizen looks at the hut.
- **If the Mixin does not apply** (a MineColonies update renamed a target, R-R30): the config is not required, so the
  game logs Mixin's error and runs. The Mixin adds the marker interface `ServiceKeeper.Hooked` to `CitizenAI`;
  `ServiceKeeper.hookActive()` checks it once, logs a warning, and then no real colony gets services or the service
  happiness (D-R36), and `religion town` says so.

### 16.2 Who attends, when (pure `religion/Services`)

```
service day:  a kept custom of the state religion with hours > 0 and a pause cost is active today (Customs.active)
window:       ticks [1000, 1000 + hours x 1000) of MineColonies' day (tick 0 = sunrise, 06:00); several customs: the longest
share:        max over today's customs of min(1, pause x m) x paid share; m = 0.5 + D/100 at the town's devotion
eligible:     adult adherent of the state religion, not a captive, not a guard, not builder, courier or clergy
              ("minecolonies:builder", "minecolonies:deliveryman", "colonynations:clergy"), job can be interrupted
attends:      Religion.unit(uuid + "|" + day) < share (the same citizen goes all day or not at all)
```

Customs with hours (design 15.1): Mass, Friday prayer and the Inca ceque visits 1 hour (06:00-07:00 on the clock of
`religion town`, ticks 1000-2000), All Souls 1 hour, the festivals 10 hours (ticks 1000-11000; MineColonies sends
citizens to bed from tick 10600, and sleep wins). Worked example (`ServicesTest`), a Latin town at D = 70 (m = 1.2):
day 30 is a holy day (pause 0.4, hours 10): window 1000-11000, share min(1, 0.4 x 1.2) = 0.48; day 7 is Mass only
(pause 0.25, hours 1): window 1000-2000, share 0.30; day 0 has both: the longer window and the larger share (0.48); a
Greek festival paid in half gives half its share. Of 10,000 drawn citizens 48% attend within two points.

### 16.3 Happiness and relief (`core/ServiceKeeper`)

Once a minute (and on a new day) `ServiceKeeper` reads every real colony's day (`Services.today`: the state religion,
the window, `happiness` = the customs' happiness + festival happiness x the pious trait's `festivalMorale`, `relief`)
and gives each adherent of the state religion the modifier `colonynations_religion`
(`ExpirationBasedHappinessModifier`, weight 2, `StaticHappinessSupplier`, 1 day; put back every minute because
MineColonies drops unknown ids when a citizen loads) with

```
factor = clamp(1 + 4 x happiness + (low ? 0.25 x max(0, relief) : 0), 0, 2)
low    = happiness < 4, and stays low until happiness >= 5 (hysteresis; memory only)
```

4 and 0.25 are the simulated towns' 40 morale per unit of happiness and 2.5 per unit of relief (D-R31) on
MineColonies' 0-10 scale, where a factor of 1 is neutral; 4 is the almonry's morale 40 (D-R34, a game conversion).
Others (minorities, captives) carry no modifier; a citizen whose factor returns to 1 gets 1 (neutral). MineColonies'
happiness is 10 x the weighted mean of its modifiers' factors that are not 1, with its own weights social 2, food 3,
security 4, mystical 1, so weight 2 makes religion count like social life.

### 16.4 Player factions keep customs (D-R32 ends, D-R35)

`ReligionDay.keepsCustoms` is now `customs on, a state religion and a faction`, player factions included: a player's
colonies walk to services and get the happiness, and the faction gets the customs' standing Stability and Legitimacy.
Money customs: a flat `treasury` cost is spent from the faction's treasury as before; `treasury_per_50` and
`income_share` pay into town purses, which a player's colonies do not have until spec 06's player treasury, so such a
custom is recorded unpaid (paid share 0) and gives no benefit (D-R35, Rule 9) instead of a benefit for free. Relief in
a player's colonies therefore comes only once that money can be paid.

### 16.5 `temple_exemption` (Pharaonic, F125, F127, Pharaonic S5)

The institution is now a mechanic (institution audit: 62 mechanic, 8 waits). Sources say temple personnel were exempt
from the corvée; the game has no corvée per person, so the exemption works on the levy: in `Institutions.power` each
town's war strength is multiplied by `Temples.levyFactor` = 1 - min(clergy, population) / population, clergy = the
workers of the town's recorded temples (`Temples.workers` by level: 1, 1, 2, 2, 3). 1 while Religion is off, without
the institution or without a temple. Example (`ServicesTest`): a Pharaonic town of 20 with a level-5 temple counts
1 - 3/20 = 0.85. The Government page's effect line is `colonynations.institution.effect.temple_exemption`.

### 16.6 Commands, config, save

- `/colonynations religion town <id>` adds for a real colony: "Service today from 06:00 to 07:00: 12% of adherents
  attend; happiness factor 1.08, 1.30 with relief" (or "No service today ..."), and "Now at the service or on the way:
  a of b adherents"; without the Mixin one line saying services are off.
- No new config key: `religion.customs` off ends services and the modifier (factor 1 at the next minute).
- Nothing new is saved: the window and the draw are recomputed, the relief hysteresis is memory only (a restart forgets
  it within a minute), and MineColonies saves the modifier with the citizen.

### 16.7 Tests

- `ServicesTest` (6): the window and share on days 0, 7, 30 and a Greek half-paid festival; the draw's share over 10,000
  citizens; eligibility; the factor and the hysteresis; a real colony's day with the pious bonus, a player faction with
  unpaid alms and tithe (relief 0) and a holy day on day 90; the temple exemption (0.85, war strength, Religion off,
  another government).
- `CustomsTest`: the D-R32 check now expects a player faction to keep customs.
- GameTest `ServiceGameTests#servicesTakeAdherentsAndGiveThemBack` (batch `colonynations_service`, X 286000, Z 50000,
  timeout 6000): a real colony of 8 citizens with a level-1 temple and its clergy, one Utraquist, today pinned through
  `ServiceKeeper.testToday` to an all-day service with happiness 0.15. Checks: the Mixin applied; factor 1.6 on
  adherents only; `decide` sends exactly the eligible adherents for `WORK` and `IDLE` and nobody for `SLEEP` or
  `EATING`; within 1200 ticks at least half of the eligible adherents are in a service state through MineColonies' own
  event transition, never the clergy, the Utraquist or a child; one reaches the temple (12 blocks); after the service
  ends nobody is left in a service state within 600 ticks, every factor is back to 1 and the clergy keeps the job.
  Only unemployed citizens walk in this test (R-R31).

## 17. Phase 3 as built (0.61.0-religion3)

Phase 3 makes people change religion: contact inside a town, the pull of a neighbouring faction across the border, and
migrants who take their religion with them (sections 7.1 and 7.4). Missions, congregations, the conquest factors of 6.4,
`ConversionEvent`, policy changes and their costs come in Phase 4; friendships from Colony Relations in Phase 5a.
Readings are D-R37.

### 17.1 The chance (pure `religion/Spread`)

```
p(a -> b) = min(1, base x K_b x (1 - d/100) x C(a -> b) x H x P)          base = religion.conversionBase, 0.01
K_b       = x_b x u_b  (+ pull_b across the border)                       u = 1 universalizing, 0.6 mixed, 0.2 ethnic
pull_b    = max over foreign factions A with state religion b of 0.5 x u_b x sigma_A x e^(-dist / decay)
            dist = blocks to A's nearest settlement in the same dimension; only within conversionBorderRadius (600)
            or at any distance when Territory says A and the town's faction share a border; decay 300
H         = 0.5 when a is ethnic and is the town's state religion, else 1
P         = P_to when b is the state religion, else P_from (table below; no conquest factors yet)
```

| Policy | P_to | P_from |
|---|---|---|
| `toleration` | 1 | 1 |
| `protected_minority_tax` | 1 | 0.5 |
| `conversion_pressure` | 2 | 0.5 |
| `conquest_conversion` | 2 (4 within 100 days of a conquest: Phase 4) | 0.25 |
| `registration_ban` | 3 from Latin Christianity or Utraquism, else 1 | 0 to Latin Christianity or Utraquism, else 1 |
| `incorporation` | 1 (1.5 in conquered towns: Phase 4) | 1 |

A person who could go to several traditions gets one chance each; one draw picks among them, and when the chances add up
to more than 1 they are scaled to 1 (`Spread.pick`). Traditions are taken in id order, so the draw never depends on a
map's order; nobody converts to "other" (the Sultanate's unmodelled religions) or to an unknown id; devotion 100 never
converts. The worked examples of 7.1 hold exactly (`ConversionTest`): 0.0045 and 0.0002 a day (example 1), 0.00125
(example 2, with a mission's K = 0.5 put in by hand until Phase 4).

### 17.2 Real colonies (`ReligionDay.convertReal`)

Before the day's devotion step, every free adult citizen whose faith is older than today rolls once:
`Religion.unit(uuid + "|convert|" + day)` against `Spread.pick` of its chances. The shares are taken from all free
citizens' faiths before anyone converts that day (children included, captives not). A citizen's own share x_b weighs
the town 1, the spouse 3 and each coworker 1, divided by the weights used (D-R37): spouse = `ICitizenData#getPartner()`
(`api/colony/ICitizenData.java:286` at tag v1.21.1-1.1.1420), coworkers = citizens whose `getWorkBuilding()` (`:60`) has
the same position. A convert takes the new tradition at devotion 30 with `sinceDay` = today, then moves with the day's
devotion step like everyone else. Children follow their parents at birth (3.4) and captives keep their home religion, so
neither rolls; a faith given today (a new citizen, today's convert) does not roll again until tomorrow.

Example (`ConversionTest`): in a town of 75% Latin and 25% Norse, a citizen with a Norse spouse and two Latin coworkers
has x_Latin = (0.75 + 2) / 6 = 0.458 and x_Norse = (0.25 + 3) / 6 = 0.542, against 0.75 and 0.25 alone.

### 17.3 Simulated towns (`Spread.simulated`)

Each group a of n people sends round(n x p(a -> b)) to each b, rounded up when a stable draw of the settlement, the pair
and the day is below the fraction; a group never sends more people than it has. Converts leave a (its mean devotion
stays) and join b at 30: b's mean becomes round2((n_b d_b + k x 30) / (n_b + k)). A town counted for the first time
that day converts nobody. Example 1 as a test: a town of 30 Latin (d 60) and 10 Norse (d 40), reset each day for 2,000
days, gives 60 to 120 Norse-to-Latin converts (90 expected) and at most 30 the other way (12 expected).

### 17.4 Migration (`Spread.migrated`, from `faction/Network`)

Colony Nations' network migration moves one person at a time between simulated towns. After the move,
`Network.migrate` calls `Spread.migrated` (one added line in a shared file): the migrant's tradition is drawn from the
source's make-up, weighted by count, with `Religion.unit(from > to | migrant | day)`; the person leaves that group and
joins the destination's at the source group's devotion. Section 7.4 said "largest remainder"; for one person that is
always the majority, so a minority would never move (D-R37). Nothing happens while Religion or `religion.conversion` is
off, before both towns were counted, or when either is a real colony (real citizens follow 3.4).

### 17.5 Config, commands, save

- Config `religion`: `conversion` (true), `conversionBase` (0.01, 0..1), `conversionBorderRadius` (600 blocks),
  `conversionBorderDecay` (300 blocks). Off: nobody converts and migrants join the destination's make-up as before.
  `core/ReligionService` passes Territory's border pairs only while Territory adjacency is on.
- `/colonynations religion town <id>` adds "Converts at the last dawn: ..." (for example "2 norse to latin_christianity").
- Save: `ReligionRecord.Town.converts` ("from>to" -> people at the last run), repaired to empty on load; record version 1,
  schema 2.

### 17.6 Performance (Rule 5)

`ConversionTest#sixtyFactionsCostLittleADay` (60 factions of 10 governments, 180 simulated towns of 30 to 50 people on a
400-block grid, so every faction has foreign towns within 600 blocks; after a 60-day warm-up, sandbox 2026-12-07): three runs measured the religion day at 1.419, 1.757 and
2.630 ms with spread against 0.351, 0.405 and 0.624 ms without, so spread costs 1.07, 1.35 and 2.01 ms (budget 2 ms,
read from the test's `[perf]` line; the test fails only above 10 ms because CI runners vary up to about 2.5x); worst
day 1.620, 2.554 and 3.571 ms; the border pull alone 0.340 to 0.456 ms. The shared sandbox's timings vary between
runs, so the budget is met in two runs and missed by 0.01 ms in the slowest. That dense grid converted 362 people in
30 days (R-R33).

### 17.7 Tests

- `ConversionTest` (8): worked examples 1 and 2 and the factors; the policy table; the simulated rate over 2,000 days with
  the devotion of converts; a real citizen's spouse and coworkers, a child that does not roll, spread off; the border
  pull (own faction never pulls, 2,000 blocks only with a shared border) and its converts over 400 days; migrants carry
  their religion (Utraquists in proportion over 200 moves); a first-day town and the save round trip; the cost.
- GameTest `ConversionGameTests#realCitizensConvertByTheFormula` (batch `colonynations_conversion`, X 289000, Z 50000):
  a real colony of 8 made 4 Latin and 4 Norse at devotion 20, one Norse married to a Latin citizen through
  `ICitizenData#setPartner(int)` (`:322`). Round A picks the base so that the married citizen's draw lies between the
  chance without and with the spouse, so they convert only if the spouse is read from MineColonies; every citizen's
  outcome must equal the formula computed by the test from the colony, and the town's converts line must match. Round B
  (base 1000, every chance 1): everyone with a chance converts, today's converts do not roll again. The test sets
  `Spread.settings` for its own tick only.

## 18. Phase 4a as built (0.63.0-religion4a)

Phase 4 is split in two. Phase 4a sends missionaries and apostles: missions and congregations (sections 6.1 and 6.2),
their channels in the conversion formula (7.1), the AI reading Goals' `send_missionaries`, `ConversionEvent` and
`CongregationFoundedEvent` (9.2), and spec 07's two GameTests. Phase 4b brings the policies' costs and exits, policy
changes, the conquest factors of 6.4, the institutions `conquest_conversion` and `communal_autonomy`, and worked
example 3. Readings are D-R38.

### 18.1 Who sends, and how many (pure `religion/Missions`)

- **Row:** the faction's state religion must have a missionary (or apostle) row for its government in the
  `traditions/` data (the table of 6.1). A faction without a government (a player's) uses the tradition's type: a
  universalizing or mixed tradition with at least one row gives its first row.
- **Ethnic traditions never send:** they have no rows (validator rule 2), and `Missions.row` returns none for them.
  Apostles also need a universalizing tradition in code (spec 07 section 4.2), so a mixed tradition never founds a
  congregation even if its data gained a row (D-R38). The Shogunate and the Mining Free Town have no rows (6.1). The
  Sultanate's dervishes and lodge founders (`scope` `own_and_conquered`) work only in its own towns until Phase 4b
  records conquests.
- **Slots:** each built temple gives missionary slots 0, 1, 1, 2, 2 and apostle slots 0, 0, 0, 1, 2 for levels 1 to 5
  (4.1); real colonies count their built temples, simulated towns their building records. A mission holds one
  missionary slot of the town that sent it until it ends. A faction keeps as many standing congregations as it has
  apostle slots in all its temples (D-R38).

### 18.2 Missions

A mission is refused, in this order, when: Religion, `religion.conversion` or `religion.missions` is off (`off`); the
sender has ended (`ended`); it has no state religion (`no_religion`) or no row (`no_row`); the target is not a standing
settlement of a standing faction (`unknown_target`); it is the sender's own town (`own_town`), or a foreign town for a
sender whose row works only at home (`scope`); the two factions are at war (`at_war`); the host's standing toward the
sender is Hostile (`hostile`); the host's policy gives the tradition P_from = 0, that is the Shogunate's
`registration_ban` (`banned`); nobody in the town could convert to it (`nothing_to_do`); the sender has no free
missionary slot (`no_slot`) or less than `missionInfluence` (5) Influence (`influence`). Each refusal has a lang line
`colonynations.religion.mission.fail.<id>`.

Otherwise the town with a free slot nearest the target sends a missionary for `missionDays` (30): the sender pays 5
Influence and the mission counts on days start to start + 29. The target gets channel strength `K_m = 1 - 0.5^n` for its
n missions of that tradition (7.1), added to the border pull, so `K_b = x_b u_b + pull_b + K_m + K_g`. While the
missionary is out, its home town's temples count one clergy worker fewer for devotion coverage (3.2), taken from the
highest level first. This replaces D-R19's pause of a real worker (D-R38).

**Worked example 2 with a real mission (`MissionsTest`).** A Monarchy with two towns, temples of level 2 and 3 (one
missionary slot each), sends a friar to a Jarldom town of 30 Norse at devotion 50, more than 600 blocks away (no border
pull): K = 0.5, H = 0.5, P_from (toleration) = 1, so p = 0.01 x 0.5 x 0.5 x 1 x 0.5 x 1 = 0.00125 a day, 0.0375 converts
a day. The other temple sends a second friar: K = 1 - 0.25 = 0.75; a third is refused `no_slot`. At a base so high that every chance is 1, the town with the
missions turns Latin on the next run and a Norse town without one converts nobody.

### 18.3 Congregations

A congregation passes the same checks (with the apostle row and `religion.congregations`), then is refused when the
tradition already has one in that town (`exists`); the host holds the tradition as its state religion and is not the
sender (`host_religion`: a congregation is founded among people of another state religion); the tradition has less
than 10% of the town (`share`); the sender has no free apostle slot (`no_slot`), less than `congregationInfluence` (20)
Influence (`influence`) or less than `congregationEmeralds` (10) in `Treasury.funds` (`funds`). Founding pays the
Influence and the emeralds (`Treasury.spend`, category `RELIGION`). It gives `K_g = 0.5` while it stands, and closes
when its town or founder ends, when the host's policy bans its tradition, or when the host takes its tradition as
state religion. Congregations are abstract everywhere: no chapel is placed (D-R38; 6.2's chapel in an AI real colony
had no verified placement path).

Example (`MissionsTest`): a Monarchy with a level-4 temple (one apostle slot) founds a Latin congregation in a Jarldom
town of 27 Norse and 3 Latin, paying 20 Influence and 10 emeralds; a second one there is refused `exists`, and one in
Venice (Latin state religion) is refused `host_religion`.

### 18.4 The AI (design 6.2)

On its review day (every `missionReviewDays`, 10, offset by its id's hash), an AI faction sends one mission when the goal
weight of `send_missionaries` times its free missionary slots is more than 1, to the nearest settlement within
`missionRadius` (600 blocks, same dimension) that passes the checks; it founds one congregation the same way with its
free apostle slots. Without a goal a faction needs two free slots; a faction whose goal is `faith_propagation` (weight
2.0) acts with one. The review runs once a day (`ReligionRecord.missionsDay`), so running the religion day again
(`religion now`) sends nobody twice. The missions step runs before conversion, so a mission counts from its first day
(section 10.1 listed missions after conversion; D-R38).

### 18.5 Events, news, API

- `ConversionEvent` (cancellable, `api/event`): asked through `Spread.Veto`, which `core/ReligionService` installs, before
  a conversion applies: once for each real citizen who converts (its UUID and one move) and once for each simulated town
  and day with all its moves (citizen null). Cancelled, none of the event's moves happen that day (7.2).
- `CongregationFoundedEvent` (`api/event`): after a congregation is recorded, by the AI or by command.
- News: the members of a player's faction hear when another faction's mission or congregation comes to one of their
  towns (also in their ledger).

### 18.6 Config, commands, save

- Config `religion`: `missions` (true), `missionDays` (30), `missionInfluence` (5), `congregations` (true),
  `congregationInfluence` (20), `congregationEmeralds` (10), `missionReviewDays` (10), `missionRadius` (600). Off: none
  is sent or founded and none counts (their channels and the missing clergy go too).
- Commands (admin): `/colonynations religion missions` lists missions and congregations; `religion mission <faction>
  <settlement>` and `religion congregation <faction> <settlement>` send or found one now and name the refusal; `religion
  town <id>` lists the missions and congregations there. Players get the window in Phase 5b.
- Save: `ReligionRecord.missions`, `congregations`, `nextId` and `missionsDay`, repaired on load (broken entries are
  dropped); record version 1, schema 2.

### 18.7 Performance (Rule 5)

`MissionsTest#sixtyFactionsReviewMissionsCheaply` (60 factions of 12 governments, 180 simulated towns on a 400-block
grid, temples of level 5 and 3, every faction with the faith goal; after a 60-day warm-up, sandbox 2026-12-07): three
runs measured the missions step alone at 0.258, 0.192 and 0.206 ms a day (budget 1 ms, a game choice); the whole
religion day at 3.197, 2.344 and 2.207 ms with missions and congregations against 1.801, 1.754 and 1.617 ms with both
off (the difference also holds the extra conversion chances the channels add). After 30 days 75 missions were out and
23 congregations stood. The test fails only above 10 ms because CI runners vary up to about 2.5x.

### 18.8 Tests

- `MissionsTest` (10): every refusal has a lang line; slots and rows by government (ethnic, Shogunate, Mining Free Town,
  player without government); worked example 2 with a real mission, two missions, and the run converting only where a
  mission is; the refusals of 18.2 (war, Hostile, ban, scope, influence, off, ended); congregations (share, cost, exists,
  host religion, closing on a ban and on adoption) and, for every tradition and government in the data, no apostle row
  outside universalizing traditions and no missionary row for ethnic ones; the AI's review (no goal and one slot: none;
  faith goal: one, nearest first, once a day; the Jarldom with a level 5 temple and the faith goal never sends);
  missionaries away lower devotion; the veto (per real citizen, per simulated town); the save; the cost.
- GameTests `MissionGameTests` (batch `colonynations_mission`, X 292000): `ethnicTraditionsNeverSendMissionaries` (one AI
  faction for each government with an ethnic state religion, each with a level 5 temple, the faith goal, Influence and
  emeralds, on its review day next to towns of other religions; a Latin Monarchy with one slot sends the only mission;
  every ethnic faction is refused `no_row`; a ConversionEvent listener cancels a test conversion) and
  `apostlesFoundCongregationsOnlyForUniversalizingTraditions` (one AI faction for each of the 13 governments around a host
  town where every tradition has 10%; every congregation founded is universalizing and posts `CongregationFoundedEvent`;
  every faction with an ethnic or mixed state religion is refused `no_row`). `ConversionGameTests` now also checks that
  no mission or congregation pulls on its town.

## 19. Phase 4b as built (0.68.0-religion4b)

Phase 4b finishes Phase 4: the conquest factors and the rising of 6.4, policy changes with their cost (6.3), the
institutions `conquest_conversion` (Military Order State, S3) and `communal_autonomy` (Sultanate, S8 corrected by F231),
the Sultanate's dervishes in towns it occupies (R-R40), and worked example 3. Readings are D-R39.

### 19.1 Taken settlements (pure `religion/Conquests`)

A settlement counts as **taken** by a faction (its holder) when a running war's side occupies it (`War.occupied` for
the attacker, `occupiedByDefender` for the defender; seen once a day) or when a peace term or ultimatum cedes it
(`war/Cession`'s listeners, which `core/ReligionService` joins). `ReligionRecord.conquests` keeps one record a
settlement: holder, former faction, the day, whether it is only occupied, and its risings. A cession to the faction that
already occupied the town keeps the occupation's day, so the 100 days count from the first taking (D-R39). A record is
dropped once its holder neither owns nor occupies the town (a war that ends without a cession), or the town or holder is
gone. Config `religion.conquest` off: nothing is recorded and nothing counts as taken.

### 19.2 The holder's policy

In a settlement occupied by another faction, the occupier's state religion and policy decide conversions (6.4: "the new
holder's policy then applies"); otherwise the settlement's own faction's do. Its temples, customs and the Stability term
stay with its own faction (D-R39). The factors of 6.3 that depend on a conquest:

| Policy | P_to in a taken settlement | P_to otherwise | P_from |
|---|---|---|---|
| `conquest_conversion` | 4.0 for `religion.conquestDays` (100) after the taking, then 2.0 | 2.0 | 0.25 |
| `incorporation` | 1.5 as long as the holder holds it | 1.0 | 1.0 |

**Worked example 3 (`ConquestTest`).** A Military Order State occupies a Jarldom town of 20: 17 Norse at devotion 40 and 3
garrison Christians (x = 0.15). For a Norse: K = 0.15 x 1.0 = 0.15, H = 1 (Norse is not the holder's religion), P_to =
4.0: p = 0.01 x 0.15 x 0.6 x 1 x 1 x 4 = 0.0036 a day. Only the 17 Norse can convert, so the town expects
17 x 0.0036 = 0.061 converts a day (section 7.1 said 20 x 0.0036 = 0.072, counting the garrison: corrected here). The
rising chance is 0.002 x 0.85 = 0.0017 a day. After 100 days P_to falls to 2.0 and p to 0.0018. In a run with two
Jarldom towns of 850 Norse and 150 Latin, the occupied one converts 3 or 4 Norse on the first day (850 x 0.0036 = 3.06)
and the free one at most 1 (H 0.5 and toleration: 0.38).

### 19.3 Risings (the cost of `conquest_conversion`) and the Christburg exit

For 100 days after the taking, a settlement whose holder holds `conquest_conversion` rolls a rising once a day, chance
`0.002 x minority share` (people outside the holder's state religion), with a stable draw of the town and the day. A
rising costs the holder 5 Stability (`Reforms.RISING_SHOCK`, the shock of a government rising), adds one to the
record and is written to the holder's history (`colonynations.institution.history.conquest_conversion`); a player holder
also hears it. No new rule was invented for the rising itself: it is a Stability shock, and low Stability leads to the
existing unrest and reform rules (Government design section 20). Once converts bring the minority below 20%, the
converts' rights hold (the Christburg treaty, F65) and no rising is rolled (6.4). Apostasy voiding the treaty (F65) is
not modelled (D-R39).

### 19.4 Changing the policy (pure `religion/ReligionPolicies`)

- **Allowed:** design 6.3's "Allowed for" column: Monarchy toleration or conversion pressure; Ecclesiastical
  Principality conversion pressure or conquest conversion; Military Order State conquest conversion; Sultanate protected
  minority tax; Shogunate registration ban; Sapa Empire incorporation; Merchant Republic, Mining Free Town, Polis and
  Jarldom toleration; Clan Chiefdom, Pharaonic Throne, Holy Lordship, an unknown government and a faction without one:
  toleration (D-R15). So only a Monarchy and an Ecclesiastical Principality have a choice.
- **Cost and approval:** `religion.policyChangeInfluence` (25) Influence, and the leader or council must agree through
  `Policies.approval(content, n, "religion_policy")`: a decree at Authority 60 unless a Great Council forbids decrees,
  else the council's vote (0.5 + (Legitimacy - 50) / 100 + (Stability - 50) / 200, within 0.2 to 0.95). Turned down, half
  the Influence comes back and no change is heard for 10 days, as for a government policy. Both outcomes go into the
  faction history. Refusals: `ended`, `no_government`, `unknown`, `not_allowed`, `already`, `cooldown`, `influence`.
- **A reform:** when the government changes to one that may not hold the policy, the policy becomes the new
  government's default (9.4's "policy reset", applied whenever the policy is not allowed).
- **Who changes it:** the player, by command until the Religion tab (5b). AI factions keep their government's documented
  policy (D-R39).

### 19.5 `communal_autonomy` (Sultanate)

Under `protected_minority_tax`, a faction with the institution lets each protected community of at least 10% of a
settlement keep its own worship: that tradition's devotion target counts as half served by clergy (T = 20 + 35 x 0.5 =
37.5 instead of 20). It weighs against conversion to Islam (a cost) beside the policy's low Stability weight (k 0.5) and
the jizya (benefits). Basis: F231 corrects the "millet system" to "a series of arrangements, varying in time and place,
that afforded each of the major religious communities a degree of legal autonomy"; F229: "the right to practice their
religion". Only worship is modelled (no courts); the 10% and the half are game numbers (D-R39). With the institutions
switched off in the config (`Institutions.active`), protected communities get no clergy of their own.

### 19.6 The Sultanate's dervishes, and missions into occupied towns

A settlement the sender occupies counts as its own for the scope check, so the Sultanate's dervishes and lodge founders
(`own_and_conquered`) now work in towns it occupies as well as its own (R-R40 closed), and for the war, standing and ban
checks, so any sender may preach in a town it holds ("conquest first" for the Military Order, F58). A town of another
faction that the sender does not hold is still refused at war.

### 19.7 Institutions, config, commands, save

- Institutions: `conquest_conversion` and `communal_autonomy` are `mechanic` (`tools/textgen/government.py`,
  `docs/government/institution-audit.md`: 65 mechanic, 7 office, 5 waits with Capitals' mitma), and the Government tab
  shows their rules (lang `colonynations.institution.effect.*`, from `tools/textgen/religion.py`), `conquest_conversion`
  as on or off by `religion.conquest`, `communal_autonomy` by the institutions' switch (R-R41).
- Config `religion`: `conquest` (true), `conquestDays` (100), `policyChangeInfluence` (25).
- Commands (admin): `/colonynations religion conquests` lists taken settlements; `religion policy <faction>` shows the
  policy, the cost, the approval and the allowed policies; `religion policy <faction> <policy>` puts one now; `religion
  town <id>` shows who took the town.
- Save: `ReligionRecord.conquests` and `State.policyCooldown`, repaired on load; record version 1, schema 2.

### 19.8 Performance (Rule 5)

The conquest step reads the running wars' occupied lists once a day and, for each settlement, which war side holds it.
`MissionsTest#sixtyFactionsReviewMissionsCheaply` after Phase 4b (sandbox 2026-12-07, two runs): the whole religion day
2.566 and 3.004 ms with missions against 1.757 and 1.789 ms without, in the range of Phase 4a's runs (18.7). That test has
no wars, so it shows only that nothing else got slower; a world with many occupations is measured in the Phase 5b soak.

### 19.9 Tests

`ConquestTest` (10): worked example 3 (p, the 17 converts, the rising chance, P_to after the window, incorporation, off);
an occupied town converting to the holder's religion while a free one does not; occupation and cession records (first
day kept, dropped after a war without cession and for a ruin, off); risings (Stability -5, history, the 20% exit, the
window, another policy); policy changes (refusals, decree, vote, refund, cooldown, lang lines); the allowed table; the
reset on a reform; communal autonomy (37.5 for a 25% community, 20 for 5%, 20 with the institutions off); dervishes in an
occupied town and missions into a held town at war; the save.

## 20. Phase 5a part 1 as built (0.72.0-religion5a)

Phase 5a part 1 builds section 8's relations except the casus belli: shared faith (8.1), friction (8.2), the religious
bloc (8.1), incidents (8.4) and Goals' `other_religion` (8.2). Part 2 adds `holy_war` (8.3), the Jarldom's conversion and
the player's reform (9.4), pilgrimages and the Colony Relations message. Readings are D-R40. Pure `religion/FaithRelations`
does the work once a day, after composition and conversion (`ReligionDay`); the other modules read it through one-line
additive hooks.

### 20.1 Shared faith (8.1)

- An opinion modifier "Shared faith" (`colonynations.modifier.shared_faith`, FIXED) moves toward +10 by 0.5 a day on
  every relation between two standing factions of one state religion, and toward 0 otherwise; it is removed at 0.
- Treaty value: `Diplomacy.evaluate` (how an AI judges a proposal from another faction) and `AiDiplomacy.value` (AI to
  AI) add +5 between
  factions of one state religion (`FaithRelations.treatyValue`), next to Goals, strategy and subordination values.

### 20.2 Friction (8.2)

```
f = F_type x (1 + 0.5 x [a mission or congregation between them])     for a pair in contact
target = -8 x f + otherFaithOpinion(leader A) + otherFaithOpinion(leader B)
```

- `F_type`: 1.0 for two different universalizing religions (Latin Christianity, Islam, Utraquism), 0.4 for a
  universalizing one and an ethnic or mixed one, 0 for two ethnic ones or when either has none.
- **Contact:** a shared Territory border (the same adjacency Phase 3 uses for contact across borders) or a mission or
  congregation of either faction in the other's settlements. Out of contact the target is 0.
- An opinion modifier "Religious friction" (`colonynations.modifier.religious_friction`, FIXED) moves toward the
  target by 0.5 a day.
- **The pious leader:** its data drawback is `otherFaithOpinion -5` (`tools/textgen/government.py`), a number of
  opinion points, not the multiplier design 8.2's `t_pious` describes, so it adds to the target of a pair in contact
  (-8 - 5 = -13 for F_type 1 without a mission) and does not change f (D-R40).
- Today's f of each pair in contact is kept in `ReligionRecord.friction` (relation key). `ThreatDay.facts` passes it as
  the `religion` fact instead of the literal 0, and `Threat.intent` adds `intent.religion x min(1, f)`;
  `threat_coefficients` `intent.religion` is 0.10 (from 0.0, `tools/textgen/power.py`).
- **Worked example (`FrictionTest`).** A Sultanate and a Monarchy share a border and the Monarchy runs a mission in a
  Sultanate town: f = 1.0 x 1.5 = 1.5; the modifier falls 0.5 a day to -12 (24 days) and the threat intent gets
  0.10 x min(1, 1.5) = 0.10. When the mission ends, f = 1.0 and the modifier rises back to -8.

### 20.3 The religious bloc (8.1)

`bloc_i = min(3, sum of BoP_j / 100)` over the other standing factions j of i's state religion whose relation with i has
an opinion of at least 25 (their last computed BoP, `PowerRecord.bop`). `core/ReligionService` registers it once through
`PowerService.register` as a latent Diplomacy input (key `diplomacy.latent.ext_religious_bloc`), so Balance of Power code
is unchanged. Spec 04's index takes the mean of a pillar's latent inputs, each normalized over all factions, so the bloc
weighs as one more latent Diplomacy input; 8.1's "its weight is data (`bop_weights`)" has no per-input weight to fill
(D-R40). An input that is 0 for every faction is left out of the index.

### 20.4 Incidents (8.4)

| Kind | When | Factions (a, b) |
|---|---|---|
| `mission_refused` | A missionary is turned away: the target's holder bans the religion (`registration_ban`) or is Hostile toward the sender. AI: the first refusal of a review; player: the `religion mission` command. At most one a pair in 60 days. | sender, holder |
| `congregation_closed` | The host's policy no longer allows the congregation's religion (a registration ban). | founder, host |
| `festival_dispute` | Two bordering factions of two different universalizing religions, one of them keeping a festival today: chance 0.01 a day (stable draw of the pair and the day). | the pair |

Each incident adds an opinion modifier "Religious incident" (-10 both ways, fading to 0 over 60 days, at most 3 at
once), is kept 120 days in `ReligionRecord.incidents` for the casus belli of part 2 (`FaithRelations.recentIncident`),
fires `ReligiousIncidentEvent` (kind, factionA, factionB, settlementId) and writes a news line to the ledger of every
player faction that is one of the two or whose owner met both (`colonynations.news.religion.incident.<kind>`).

### 20.5 Goals' `other_religion`

`Goals.interactions` matches the target `other_religion` (data `faith_other_religion`: faith_propagation toward a
faction of another state religion, opinion -0.2 a day, treaty value -1) when both state religions are known and differ.
Before this phase it never matched.

### 20.6 Config, commands, save, API

- Config `religion.relations` (true). Off: no modifier moves up, every Shared faith and Religious friction modifier
  fades by 0.5 a day, f is 0, and there is no treaty value, bloc or incident. With `religion.enabled` off the same
  fading happens on the religion day.
- Command (admin): `/colonynations religion relations [<faction>]` lists the pairs in friction with their modifiers, the
  incidents remembered, and with a faction its bloc.
- Save: `ReligionRecord.friction` and `ReligionRecord.incidents`, repaired on load; record version 1, schema 2.
- Event: `api/event/ReligiousIncidentEvent` (9.2).

### 20.7 Performance (Rule 5)

`FrictionTest#sixtyFactionsInContactCostLittle` (sandbox 2026-12-07): 60 factions, all 1,770 pairs related and
bordering (the worst case), 75 missions: 0.656, 0.684 and 0.785 ms a day in three runs, under the 1 ms budget (hard limit
10 ms in CI). The pairs with a mission or congregation are collected once a day; a first version that searched the
missions for every pair cost about 3 ms.

### 20.8 Tests

`FrictionTest` (14): F_type; the worked example (f, the modifier, threat intent 0.10, the end of the mission); contact
(none, a mission alone, two ethnic religions, 0.4 for a mixed pair); shared faith up to +10, the treaty value, the fade
after a conversion, off and religion off; the pious leader (-13, -5 for an ethnic pair, nothing out of contact); the bloc
(opinion 25, the cap of 3, ended factions, another faith, off); incidents (the stack of 3, the 60-day fade, 120-day
memory, one refusal a pair in 60 days, off); a congregation closed by a registration ban; an AI missionary turned away by
the Shogunate who then goes on to the next town; a festival dispute; Goals' `other_religion`; cost; lang lines; save and
repair. `ThreatTest` now expects intent 0.10 for the religion fact.

## 21. Phase 5a part 2 as built (0.72.0-religion5a)

Phase 5a part 2 builds the religious casus belli (8.3) and the two ways a state religion changes besides the government
(9.4): the player's reform and the Jarldom's conversion. Pilgrimages and the Colony Relations message are part 3.
Readings are D-R41. Pure `religion/HolyWars` and `religion/StateReligions` do the work; `ReligionDay` runs the state
religion changes, `core/ReligionService` runs the holy wars after the day's incidents.

### 21.1 Holy war (8.3, pure `religion/HolyWars`)

The casus belli `holy_war` (`tools/textgen/war.py`: 30 days, justification 0.8, goals humiliation, tribute and
border_settlement, no source) is granted only by `HolyWars`. The tradition data carries the rows, each with its basis
(`holyWar` in `tools/textgen/religion.py`, checked by `tools/validate_data.py` against the historical basis):

| Tradition | Government | Needs | Basis |
|---|---|---|---|
| latin_christianity | monarchy | - | F25, F26 |
| latin_christianity | merchant_republic | - | F36, F37 |
| latin_christianity | ecclesiastical_principality | - | F8, F43 |
| latin_christianity | military_order_state | - | F59, F61, F62 |
| islam | sultanate | the Spiritual council seat filled | F237, F242, F243 |

No other tradition or government has a row (design 8.3: the mining free town was a target, F53; Inca, Maya, Norse and
Tokugawa have none documented). A faction holds `holy_war` against another while all of these hold:

1. its state religion and government have a row;
2. the two have a relation, and the target's state religion is known and differs from the holder's (D-R41 (1));
3. a `spiritual_seat` row: the Spiritual seat is filled (AI: a councillor named for it; player: a citizen in the
   capital's Spiritual seat, read by the server from the council building, D-R41 (2));
4. a religious incident between the two in the last 120 days (either way, D-R41 (3)), or at least 30% of the people of a
   settlement the target holds follow the holder's state religion.

The grievance is renewed each day while the grounds hold (`until` = today + 30) and removed the day they lapse; switched
off (`religion.holyWar`) or with Religion off, every `holy_war` grievance is removed (other casus belli stay). Declaring
war with it spends it like any other; the next day it comes back while the grounds hold. It raises war desire only like
any casus belli in `Wars.plan`, and AI war on players stays behind `government.war.againstPlayers` (off by default).
A new holy war writes a news line to the holder's and the target's players (`colonynations.news.religion.holy_war.*`).

### 21.2 Changing the state religion (9.4, pure `religion/StateReligions`)

**Player reform.** `/colonynations religion reform <faction> <tradition>` (admin until the Phase 5b tab) puts the change
to the leader or council: the reform approval of Government v2 (`Policies.approval(content, n, null)`: a decree at
Authority 60 or more, else the council's vote 0.5 + (L - 50)/100 + (S - 50)/200 within 0.2..0.95). It costs
`religion.reformInfluence` (60). Turned down: half comes back and no reform is heard for 30 days. Passed: a 20-day
transition with -20 on the Stability target (it joins the religion Stability term in `GovState.religion`), then the
new state religion, Legitimacy -10, the policy reset to the government's default (D-R41 (4)), and the faction no longer
follows its government's religion (`chosen`). The people do not convert with the ruler: they convert over time
(section 7), and the share term of 3.3 falls with the share that follows the new religion. A reform switched off
(`religion.reform`) or whose tradition left the data is dropped. Checks: off, ended, not a player faction, no
government, unknown tradition, already held, one running, the cooldown, the Influence.

**The Jarldom's conversion.** An AI Jarldom whose state religion is still Norse (not chosen) and that has a relation
with a standing Latin Christian faction converts on its review day (the missions review, every 10 days, offset by id)
with chance 0.02, 0.04 while such a faction has a mission or congregation in its towns (stable draw of the faction and the
day; D-R41 (5)). The ruler leads it (F74, F87, F88); the policy becomes the Jarldom's default (toleration: private old
rites stay tolerated, F74). Other AI factions do not change religion. Switch `religion.jarldomConversion`.

Both changes fire `StateReligionChangedEvent` and the news line of section 9, and go into the faction's history
(`colonynations.faction.history.religion`: proposed, rejected, reformed, converted, abandoned).

### 21.3 Config, commands, save

- Config (section `religion`): `holyWar` (true), `reform` (true), `reformInfluence` (60), `jarldomConversion` (true).
- Commands (admin): `/colonynations religion holywar [<faction>]` lists the holy wars held (holder, target, until);
  `/colonynations religion reform <faction>` shows the state religion, the cost, the chance and a running reform;
  `/colonynations religion reform <faction> <tradition>` puts a reform.
- Save: `ReligionRecord.State.reformTo`, `reformStart`, `reformEnd`, `reformCooldown`; a reform with broken days is
  dropped on load. The holy wars are ordinary `WorldState.grievances`.

### 21.4 Performance (Rule 5)

`HolyWarTest#sixtyFactionsCostLittle` (sandbox 2026-12-07): 60 factions (30 Latin monarchies, 30 Sultanates), all 1,770
pairs related, 300 incidents, every Sultanate town 30% Latin, 960 holy wars held: 0.749, 0.913 and 0.967 ms a day in three
runs, under the 1 ms budget (hard limit 10 ms in CI). The pass goes once over the relations (not every pair of factions),
and the holders, state religions, holy wars held, incident pairs and each target's strong faiths are collected once a
day; the Spiritual seat is read once a holder. A first version that checked every ordered pair of factions cost 1.4 to
2.1 ms.

### 21.5 Tests

`HolyWarTest` (15): the data rows; never by religion alone; an incident both ways, daily renewal without a new grant, the
120-day lapse and removal; co-religionists from 30%; the Sultanate's Spiritual seat (AI and player); one faith, no row,
no relation; off and Religion off (other casus belli stay); a decreed reform (cost, transition term in the religion day,
the change, Legitimacy -10, the policy, chosen); a rejected reform (half back, 30-day cooldown, then adopted); the
checks; a reform switched off; the Jarldom's chance (0.02, 0.04 with a mission, 0 without a Latin relation); its
conversion on a review day and its choice kept; cost; save and repair.

## 22. Phase 5a part 3 as built (0.72.0-religion5a)

Phase 5a part 3 brings pilgrimage centres, the hook spec 08 asked for (its Great Temple is "a pilgrimage destination",
`docs/capitals/design.md` 13), and the four pilgrimages of 5.3. Readings are D-R42. Pure `religion/Pilgrimages` does the
work in the religion day, after the state religions are set and before the customs are paid. The Colony Relations
message (faith as a compatibility factor, clergy officiate weddings) is part 4 (section 23).

### 22.1 Centres (the registry)

```java
Pilgrimages.registerDestinations(String id, Provider provider)      // null provider removes; same id replaces
interface Provider { List<Destination> destinations(WorldState state, String tradition); }
record Destination(String settlementId, String factionId, double weight)
```

- Religion's own provider `colonynations:capital_temple`: each standing faction of the tradition whose capital's highest
  built temple is level 3 or more (`ReligionRecord.Town.temple`, written by the religion day), weight 1.
- Capital Settlements registers `great_temple` (weight 2) in its Phase 5 (agreed with that thread 2026-12-07).
- A destination counts while its settlement stands (not a ruin), is held by the named faction, and that faction's state
  religion is the tradition asked for (D-R42 (1)); weight above 0. One per settlement, the highest weight. A provider
  that throws is skipped.
- A tradition with at least one centre is **reachable**; the reach is published once a day (static, like
  `Religion.publishMinorities`).

### 22.2 The pilgrimages (customs of kind `pilgrimage`)

| Custom | Tradition | Game days (year 120) | Benefit | Cost | Basis |
|---|---|---|---|---|---|
| `pilgrimage` | latin_christianity | day 39 | devotion +3 | 2% of adherents away for the working day | F22, F32 |
| `ise_pilgrimage` | shinbutsu | day 59 | devotion +3 | 2% away | F99 |
| `eleusis` | greek | day 30 | devotion +4 | 2% away | F157, F165 |
| `hajj` | islam | days 29-30 | devotion +5, Legitimacy +1 (standing) | 2% away, treasury -5 | F223, F226, F227 |

- They are customs like the others (section 15): devotion scales them, money goes through the treasury, the D-R1 Mixin
  takes the 2% to the temple for the working day (the pilgrims' absence; the game has no travel to a far centre, D-R42
  (2)). The days are game placement chosen to miss each tradition's festivals and fasts (`PilgrimageTest`).
- `Customs.kept` lists a pilgrimage only while its tradition is reachable, so without a centre nothing of it applies,
  benefit or cost. Every faction of a reachable tradition keeps it, wherever the centre is.
- Each faction's pilgrims go to one centre: the highest weight, then the nearest to its capital (same dimension first),
  then the settlement id. It is saved as `ReligionRecord.State.pilgrimageTo`; `Pilgrimages.visitors(state, settlement)`
  lists the factions whose pilgrims go there (for the Great Temple and the Phase 5b tab).
- On a pilgrimage's first day the pilgrims' player faction gets a news line, and so does the centre's holder when it is
  another player faction (`colonynations.news.religion.pilgrims_out` / `pilgrims_in`). Religion gives the centre itself
  no effect of its own (D-R42 (4)).
- The design's "trade +5%" (Venice's pilgrim port, Ise) is not built: it needs a caravan value hook (R-R50).

### 22.3 Config, commands, save

- Config `religion.pilgrimages` (true). Off, or with customs or Religion off: no tradition is reachable, no pilgrimage
  is kept and every `pilgrimageTo` is cleared.
- Command (admin): `/colonynations religion pilgrimages` lists the providers, then each tradition's centres with their
  holder, weight and the factions whose pilgrims go there.
- Save: `ReligionRecord.Town.temple` and `ReligionRecord.State.pilgrimageTo` (older saves load 0 and null; the first day
  fills them, so centres appear from the second day).

### 22.4 Performance (Rule 5)

`PilgrimageTest#sixtyFactionsCostLittle` (sandbox 2026-12-07): 60 factions of four religions, each capital a centre:
0.095, 0.088 and 0.113 ms a day in three runs (budget 1 ms). Each tradition with a pilgrimage asks the providers once a
day; each faction then picks among its religion's centres.

### 22.5 Tests

`PilgrimageTest` (9): the four pilgrimages, their days and that none falls on another paused custom of its tradition;
kept only while reachable; the capital-temple provider (level 3, the capital only, published the next day,
`pilgrimageTo`, visitors); a registered provider of weight 2 wins, bad entries are dropped, a throwing provider is
skipped, removal; nearest of equal weight, not a ruin; the Hajj's departures on its first day only, its devotion, work
lost and standing Legitimacy, and their end when the centre's temple goes; off (switch, customs, Religion); cost; save.
`CustomsTest` now counts 29 customs.

## 23. Phase 5a part 4 as built (0.72.0-religion5a): the Colony Relations link

Spec 07 asks, under "Relationship to other modules", that "Religion is one factor in compatibility" and "Clergy can
officiate weddings"; its life-events row asks "Clergy officiate weddings and funerals (Relationship module)" with
"Tradition-specific rites"; and D-R4 keeps marriage to "a mild compatibility factor only ... No rule forbids interfaith
marriage". Part 4 does this over NeoForge InterModComms, like Government's captive veto (`integration/RelationsLink`),
so neither mod needs the other on its classpath. It needs Colony Relations 0.6.0-faith (R-R13: its own release, built
in the same PR). Readings are D-R43.

### 23.1 The messages (`integration/FaithLink`, sent at `InterModEnqueueEvent` when Colony Relations is loaded)

| Method | Payload | Answer |
|---|---|---|
| `citizen_faith` | `Function<UUID, String>` | The citizen's tradition id from `ReligionRecord.faiths`, or null |
| `faith_affinity` | `BiFunction<String, String, Double>` | `Rites.affinity`: +1 same tradition, -1 / C for two others (C the conversion compatibility of 7.1, so -0.67 between Latin Christianity and Utraquism), 0 when either is unknown |
| `rite_officiant` | `Function<Map<String, Object>, Map<String, Object>>` | Request `colony`, `rite` (`wedding`, `funeral`), `tradition`; answer `citizen`, `name`, `title` (lang key), `pos` (the temple), or null |

Every answer is null or 0 when Religion is off or config `religion.relationsLink` is off. Colony Relations reads them in
`integration/Faiths` (one provider per method; a provider that throws is switched off until restart).

### 23.2 Who officiates (pure `religion/Rites`, tradition data `rites`)

The officiant is a clergy worker of a level 1+ temple in the colony (`clergy/BuildingTemple`): the highest temple first,
then the first hired, then the lowest citizen id. Temple clergy serve their faction's state religion, so they officiate
only when the couple's shared faith, or the dead citizen's, is that religion; a mixed couple marries at the Town Hall
as before. Tokugawa shrine priests never officiate (they did not at weddings, F107; death rites were the Buddhist parish
priest's, F95). The tradition data carries a rite only where a source read says the clergy officiated it
(`historical-basis.md`, each tradition's "life events" rows):

| Tradition | Wedding | Funeral |
|---|---|---|
| Latin Christianity | Yes: banns by the priest, clandestine marriage forbidden (F3 c.51), matrimony a sacrament (F12). Not the Clan Chiefdom: secular marriage (F47; game reading) | Yes: parish burial (F18; a shared Latin reading of the English parish) |
| Utraquism | Yes: the seven sacraments kept (F248), matrimony among them (F12) | No: `UNVERIFIED` |
| Norse | No: `UNVERIFIED` (a goði officiating not found) | No: `UNVERIFIED` |
| Buddhism and Shinto (Tokugawa) | No: **corrected** for shrine priests (F107); Buddhist clergy at Edo weddings `UNVERIFIED` | Yes: Buddhist parish priests performed death rites (F95) |
| Egyptian (Old Kingdom) | No: `UNVERIFIED` | No: `UNVERIFIED` |
| Inca | No: `UNVERIFIED` | No: `UNVERIFIED` |
| Greek (Classical Athens) | No: `UNVERIFIED` | No: **corrected**, relatives ran funerals (F166) |
| Classic Maya | No: `UNVERIFIED` | No: `UNVERIFIED` |
| Islam (Ottoman) | Yes: imams concluded the nikâh on a kadı's permission in early Ottoman times (F247); imams handled marriage contracts (F207) | Yes, a **labelled simplification**: imams and burials (F207, F208) is 17th-19th-century evidence |

`tools/validate_data.py` and `TraditionsContentTest` check every rite's and exception's basis like the other rows.

### 23.3 In Colony Relations (0.6.0-faith)

- **Compatibility**: the affinity baseline (the value affinity drifts toward, -50..+50) adds `faithAffinity` x the
  factor (`Compatibility.withFaith`; default 5, so +5 for a shared faith, -5 or -3.3 for another). Nothing is forbidden:
  courtship, romance and marriage rules are unchanged.
- **Weddings**: at the ceremony (`LifePaths.marry`), when both share a faith whose clergy officiate weddings in this
  colony, the chat says "A and B were married today. Parish priest C officiated." and the blossoms fall at the temple
  instead of the Town Hall. Otherwise the old line and the Town Hall.
- **Funerals**: the grief event keeps the dead citizen's faith in its data at the death; "Hold a funeral" gains the
  effect `rite` (funeral), which names the officiant and shows soul particles at the temple. The choice's benefits and
  costs are unchanged.
- Config (`faith` section): `faithAffinity` (5, 0..15; 0 off) and `clergyRites` (true).
- Colony Relations' romance veto now reads only its own IMC method: FML's IMC stream removes every message it passes
  (FancyModLoader `InterModComms.QueueFilteringSpliterator#tryAdvance`), so the old unfiltered stream would have
  swallowed the faith messages (R-R52).

### 23.4 Not built

Tradition-specific rite names in chat (the officiant's title is the tradition's own; the rite itself is called a wedding
or a funeral); clergy at baptisms or other life events (Colony Relations has no such event); an officiant from another
colony; a GameTest with a real wedding (Colony Relations' weddings need an engaged couple and the wedding hour; the IMC
wiring is checked by the logs of both mods' GameTest servers instead, R-R53).

### 23.5 Tests

`RitesTest` (7): the faith factor (same, different, close traditions, unknown); the rites table above, tradition by
tradition; the Clan Chiefdom's exception; a row without a basis dropped; the shared wedding faith and the state religion
check; the officiant's order; the settings reset. `TraditionsContentTest` now checks the rites' sources (F1-F248).
Colony Relations: `CompatibilityTest` (3).

### 23.6 Balance of Power soak, before and after Phase 5a

The roadmap asks for the soak before and after 5a. The GameTest soak (`events` batch: 55 AI settlements, 43 nations,
100 days) and the Balance of Power panel test, as CI printed them:

| Run | Day cost (mean, median, worst) | AI-to-AI treaties signed / running | Events in 100 days | BoP ranking |
|---|---|---|---|---|
| Before: 4b, PR 85 (job 146683708823, 2026-12-07) | 17.39, 13.59, 87.08 ms; 3 days over 55 ms | 123 / 117 | 50 (expected 50.0) | 46 factions in 12.81 ms; largest pillar gap 0.0075 |
| After: 5a, PR 89 (job 146708071465 on head 657aa50, 2026-12-07) | 13.88, 11.70, 72.74 ms; 1 day over 50 ms | 124 / 122 | 51 (expected 50.0) | 47 factions in 8.00 ms; largest pillar gap 0.0090 |

CI runners differ by up to about 2.5x in speed (`gametest/RunnerSpeed`), so the costs compare only roughly.


## 24. Phase 5b part 1 as built (0.76.0-religion5b): the Town Hall's Religion page

Spec 07 section 6 asks for a "Town Hall -> Religion tab" with the state religion and type, a composition chart,
devotion, active customs and upcoming festivals, clergy and missionaries, the policy toward minorities, and the codex
entry with its sources. Part 1 builds it as a third Colony Nations bookmark on every MineColonies town hall page, below
Nations and Government, shown while `religion.enabled` is on. It works like the Government page: the server builds
every row (`core/ReligionViews`), the client window (`ui/WindowReligion`, a `WindowNations` with its own layout
`colonynations_layoutreligion.xml`) only lays them out, continues long text on the next rows, and sends back the action
of a clicked button. Requests go through `DiplomacyService#view`, which checks that the player manages the colony, and
also work when diplomacy is off (as the Government page does). Readings are D-R44.

### 24.1 The pages (left: the menu; right: the page)

| Page | Rows |
|---|---|
| State religion (`rel:overview`) | The state religion and its type; the share of the faction's people and their devotion; the policy toward other religions; the customs kept today; the Stability term from religion; a change of state religion under way and when it ends; where the faction's pilgrims are going; the number of holy wars held or faced |
| Composition (`rel:composition`) | Each holding of the faction with its people, then one bar per faith, largest first: share, people and devotion (the counts of the last daily run) |
| Customs (`rel:customs`) | Every custom the state religion keeps, marked "kept today" or "in N days" (the first day within a year that `Customs.active` is true), with its description; "Customs are off" when `religion.customs` is off |
| Temples and clergy (`rel:clergy`) | This colony's temples by level, each clergy worker as "Name (Title)" (`ReligionService.templeViews`); which rites the clergy lead (weddings, funerals; design 23.2); the faction's missions under way with target and end day; its congregations abroad with their adherents |
| Policy toward other religions (`rel:policy`) | The current policy, its Influence cost and who decides (decree, or the council's chance from `Policies.approval`), the cooldown after a refusal, and a button per policy the government may hold (design 6.3, 19.4) |
| Change of state religion (`rel:reform`) | The cost (`religion.reformInfluence`), who decides and the transition days (design 21.2); a change under way; the cooldown; a "Propose" button per other tradition |
| Codex (`rel:codex`) | The tradition's name, its clergy title for the faction's government, the codex text (the same lang text the content validator checks for scripture), and the Historical Basis anchor of its sources |

The buttons call the same services as the admin commands (`ReligionService.policy`, `ReligionService.reform`), which
re-check everything (government, Influence, cooldown, the draw); the result is the page's status line, in the commands'
own words.

### 24.2 Bookmark layout

`ui/TownHallTabs` adds the bookmark from `assets/colonynations/gui/townhall_religion_tab.xml` (stock MineColonies ribbon
05 and red wax seal textures, `minecolonies:textures/gui/bookmark_short_ribbon_05.png`, `bookmark_medium_ribbon_05.png`,
`bookmark_ribbon_05.png`, `red_wax_blank.png`, all at tag v1.21.1-1.1.1420) and re-spaces every bookmark between y 73
and y 225. With MineColonies' seven (`actions`, `infopage`, `permissions`, `citizens`, `happiness`, `alliances`, `settings`
in `assets/minecolonies/gui/townhall/windowtownhall.xml` at that tag), Colony Trade's and Colony Nations' three that is
11 bookmarks 15 pixels apart, so the 17-pixel seals overlap by 2 pixels (R-R54). On an outpost's Town Hall the
Outposts module's bookmark (Phase 3c part 2, PR #91) comes after Religion's: 12 bookmarks 13 pixels apart, a 4-pixel overlap.

### 24.3 Not built in part 1

The clergy hut's own window tab is part 2 (section 25). The optional map layer and the 200-day soak with 10 factions
are later parts. The page shows no history of past changes (the faction's news log has them).

### 24.4 Tests

The daily-run GameTest (`theDailyRunCountsARealColony`) now builds all eight requests against its real colony with a
level 1 temple, checks the clergy page names the hired priest, checks an unknown policy is refused with a status line
and no change, and asks `FaithLink` for a wedding officiant (the priest; none for a faith the state does not hold) and a
citizen's faith (R-R53).

## 25. Phase 5b part 2 as built (0.76.0-religion5b): the temple's own window tab

Spec 07 section 6 asks for a "Clergy hut window: workers, missions in progress, congregation size, upgrade path". The
temple hut gets a second MineColonies module tab, "Clergy and congregation", next to its workers tab. It follows the
pattern of Colony Freight's Freight Dock tab: a module (`clergy/TempleInfoModule`, MineColonies'
`AbstractBuildingModule`) writes rows when MineColonies serializes the building's view, the client view
(`ui/TempleInfoModuleView`, `AbstractBuildingModuleView`) reads them, and the window (`ui/WindowTemple`,
`AbstractModuleWindow`, layout `assets/colonynations/gui/temple_info.xml`) lays them out. On opening, the window asks
the server for a fresh view with MineColonies' own `MarkBuildingDirtyMessage`
(`core/network/messages/server/colony/building/MarkBuildingDirtyMessage.java` at tag v1.21.1-1.1.1420, as its
expedition log window does). The module stores nothing, so existing temples get the tab on load. The rows come from
`core/TempleViews`:

| Section | Rows |
|---|---|
| Header | "Temple of <state religion>, level L"; clergy places filled of `Temples.workers(L)`; each clergy worker as "Name (Title)" (`ReligionService.clergyLines`, the same lines as the Town Hall's clergy page) |
| Congregation | The state religion's people in this town and their devotion (last daily run); the people this temple's clergy can serve, `Devotion.capacity` (8 + 4 L each, design 3.2) |
| Missions and congregations | Missions out from this town with target and end day, and missionary places from this temple's level (`Missions.missionarySlots`); the faction's congregations abroad with their adherents and apostle places (`Missions.apostleSlots`). The tradition's own titles name the places (Friar, Dervish, Mission bishop and so on; spec 07 section 2.1, never "apostle" transplanted); a state religion with no missionary row for the government says so |
| Upgrade path | Levels 1 to 5: clergy places, people served when fully staffed, and the missionary and apostle places, the current level highlighted |

The tab's icon is MineColonies' `textures/gui/modules/info.png` (stock texture). Readings: D-R45.

### 25.1 Tests

The daily-run GameTest checks the temple has the module, that its rows name the hired priest, and that the upgrade path
has five levels.

## 26. Phase 5b part 3 (0.76.0-religion5b): the 200-day soak

`ReligionSoakTest` runs the whole daily religion run for 200 days with 10 factions of 10 governments and 3 towns each,
once with everything on and once with missions off, checks what must hold every day (people conserved, devotion
0..100, shares 0..1, ethnic traditions never send, under 10 ms a day) and prints the numbers. The report, with the
in-game soak before and after Phase 5a (23.6), is `docs/religion/soak-report.md`. It changes no default; its two
balance questions are R-R55 (missions cost the sender devotion) and R-R56 (the AI founds no congregation with one
apostle place).
