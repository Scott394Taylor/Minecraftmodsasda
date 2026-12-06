# RELIGION SYSTEM — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> I want to introduce religion as a core gameplay mechanic depending on government type, with the spread of religion between factions and within settlements being led by a new hut and worker known as whatever religious figure that government would have. The building for the hut should be based on the pack type the faction is based on and use historical references as to what cultures religions practiced to simulate customs for the AI npcs to practice, which has benefits and defects for the faction that practices depending on the religion. This system should include a feature of the spread of religion across borders through conquest or missionaries and apostles dependent on religion type

**How this prompt applies the brief:**
- **"Religion as a core gameplay mechanic depending on government type"** → every government has a state religion drawn from its historical model and period (section 1).
- **"A new hut and worker known as whatever religious figure that government would have"** → a religious building and clergy worker named and shaped by each tradition (section 2).
- **"Based on the pack type... historical references"** → the hut is built in the faction's style pack, with architecture inferred from the tradition's documented sacred buildings (section 2.2).
- **"Customs for the AI NPCs to practice"** → documented observances, such as festivals, fasts, pilgrimages, alms, and services, that NPCs carry out (section 3).
- **"Benefits and defects... depending on the religion"** → each custom carries both a gain and a cost, tied to its documented institution (section 3.2).
- **"Spread across borders through conquest or missionaries and apostles dependent on religion type"** → spread channels gated by religion type (section 4):
  - Universalizing religions seek converts and send missionaries.
  - Ethnic religions do not proselytize.

# PROJECT-WIDE RULES
These rules are repeated from 00_Shared_Project_Rules.md so this prompt stands alone. If they ever disagree, 00 wins. Rule 1 outranks everything else in this prompt.

## RULE 1 — HISTORICAL ACCURACY IS MANDATORY

This is the top rule of the project. It outranks convenience, balance shortcuts, and content defaults.

### What is fictional and what is historical
- **Fictional:** faction names, rulers, settlements, and individual characters.
- **Historical:** every government, institution, office, title, law, tax, labor system, economic practice, religious tradition and custom, architectural form, and military practice. Each one is modeled on a documented historical society in a stated period.

### One model, one period
- Attach an institution only to a government whose historical model documents it in that period.
- Never transplant institutions between cultures or periods. Examples:
  - Jizya belongs only to Islamic states.
  - The ransom culture of the Hundred Years' War belongs to late-medieval Western Europe.
  - New Kingdom Egyptian practices do not belong to an Old Kingdom model unless the departure is labeled.

### Harsh institutions are included where documented
- This includes war captives put to labor, taxes on religious minorities, conversion through conquest, and forced levies.
- Model them as history, not endorsement:
  - Include their documented **costs**: unrest, flight, revolt, and diplomatic penalties.
  - Include their documented **exits**: ransom, prisoner exchange, manumission, and integration.

### Sources
- Cite every historical claim in a **Historical Basis appendix**. Use scholarly works, museum or university publications, or reputable encyclopedias.
- Anything not yet cited is labeled `UNVERIFIED` until checked. Correct or remove anything that fails verification.
- Label every simplification or fantasy departure as such. Never present an invention as history.

### Presentation limits
These govern how history is shown, not whether it is shown.
- No graphic depiction of violence, abuse, or punishment.
- **People are never items.** No captive or person appears as a trade good, item stack, or market listing. Ransom and prisoner exchange happen only through diplomacy.
- Captive or unfree status excludes a citizen from courtship, romance, and marriage mechanics.
- Rites that involve killing (for example, documented human sacrifice) are recorded in the in-game codex and the Historical Basis appendix, but NPCs never perform them.
- Real deities and holy figures never appear as in-game characters or entities. No scripture text is reproduced.
- No religious tradition is mocked or ranked as truer or better. Benefits and drawbacks come from documented institutions and practices, and every tradition gets both.
- The Relationship module's romance rules (adults only, non-explicit) apply in every module.

## RULE 2 — VERIFY THE CODE, TOO
- Never invent class names, methods, fields, events, registry keys, or config keys for MineColonies, Structurize, BlockUI, Domum Ornamentum, NeoForge, Xaero's maps, or any other mod.
- Anything you reference must be verified in source (with file path) or labeled `UNVERIFIED` with a fallback.

## RULE 3 — ADDON ARCHITECTURE
- Build addons, not forks.
- Use public APIs and events first. Keep every Mixin minimal, listed, and justified.
- If an injection fails, disable that feature, log once, and keep the game running.
- MineColonies' own CurseForge page names several addons as modifying it "recklessly." Never earn that label.

## RULE 4 — PLATFORM
- Minecraft 1.21.1, NeoForge, and one pinned MineColonies release (state the exact version).
- MineColonies requires Structurize, MultiPiston, BlockUI, and Domum Ornamentum.
- Read installed style packs at runtime. Never hard-code which style packs exist.

## RULE 5 — SERVER AUTHORITY AND PERFORMANCE
- All simulation runs server-side. Clients receive only what UI needs.
- Heavy work runs on time-sliced schedulers with stated per-tick budgets, measured with the NeoForge profiler.
- No chunk is force-loaded by default.

## RULE 6 — SAVE SAFETY
- All data is namespaced, versioned, and migratable.
- Removing an addon must not corrupt player colonies or delete items.

## RULE 7 — DATA-DRIVEN AND LOCALIZED
- Content (governments, religions, buildings, events, goals, dialogue) lives in datapack JSON.
- All player-facing text uses translation keys.

## RULE 8 — EVERYTHING TOGGLEABLE
- Every system can be disabled in server config, and its key numbers are configurable.

## RULE 9 — CHOICES HAVE WEIGHT
- Every player or AI decision carries at least one benefit and one cost.
- A datapack validator logs any choice that breaks this rule.

## RULE 10 — SHOW THE MATH
- Every formula is written out, explained, and shown with a worked example.

## RULE 11 — DON'T GUESS DECISIONS
- Report every `UNVERIFIED` item and every open design question in a risk register.
- Use the stated default for open decisions, and flag it.

---

## SHARED TERMINOLOGY

| Term | Meaning |
| --- | --- |
| **Faction** | A political entity, AI or player, with a leader, government, culture, religion, capital, settlements, outposts, territory, emerald treasury, and Balance of Power. Replaces "nation" in earlier prompts. |
| **Faction leader** | The ruler of the faction. Lives in and works from the capital's Town Hall. |
| **Settlement** | Any MineColonies colony belonging to a faction. Tiers: Hamlet → Village → Town → City. |
| **Capital** | The settlement that hosts the faction leader. Most advanced and most populous. Has core buildings. |
| **Outpost** | A walled forward settlement limited to 3 buildings. |
| **Territory** | A faction's political borders, computed from its settlements and geography. Separate from MineColonies' chunk-claim protection. |
| **Balance of Power (BoP)** | A faction's computed strength across military, diplomacy, and economics. |
| **Emeralds** | The main currency between factions. |

## MODULE MAP

| Module | Prompt file | Notes |
| --- | --- | --- |
| Smarter Citizens (pathing, hazards, decisions) | First prompt in this project (delivered in chat) | Utility AI and autonomy levels used by other modules |
| Relationship System | MineColonies_Relationship_System_Subagent_Prompt.md | Families, marriage, Loyalty, dialogue |
| Factions core (formerly NPC Nations and Diplomacy) | MineColonies_NPC_Nations_and_Diplomacy_Subagent_Prompt.md | AI settlements, diplomacy, trade, joint projects |
| Logistics Redesign | MineColonies_Logistics_Redesign_Subagent_Prompt.md | Dispatcher, freight, depots |
| Government v2 | 01_Government_System_Subagent_Prompt_v2.md | Supersedes the earlier Government prompt |
| Factions and Faction Panel | 02_Factions_and_Faction_Panel_Prompt.md | |
| Territory Borders on Xaero's World Map | 03_Territory_Borders_Xaero_Map_Prompt.md | |
| Balance of Power | 04_Balance_of_Power_Prompt.md | |
| Outposts | 05_Outposts_Prompt.md | |
| Emerald Economy and Citizen Trade | 06_Emerald_Economy_Prompt.md | |
| Religion | 07_Religion_System_Prompt.md | |
| Capital Settlements and Core Buildings | 08_Capital_Settlements_Prompt.md | |

### Precedence between prompts
- Rule 1 overrides everything.
- On its own topic, a numbered prompt (01–08) overrides the older prompts. Specifically:
  - 01 supersedes the earlier Government prompt.
  - 02 renames "nation" to "faction" and replaces the Nations prompt's default of not grouping a player's colonies.
  - 06 replaces the Nations prompt's currency default with emeralds.
  - 07 replaces the earlier Government prompt's rule that faiths are fictional.
  - 08 owns all capital rules.

## KEYBIND REGISTRY
Every module that adds a keybind must check for conflicts with MineColonies, Xaero's Minimap and World Map, FTB mods, and the existing map addons for MineColonies.
- Known conflict: the "Xaero's World Map x MineColonies" addon uses **K** (claims) and **J** (building icons). The Relationship prompt's Journal default of **J** must change.
- Pick defaults that are unbound in that set and list them in one shared registry in the Factions core module.

---

# ROLE
You are a senior Minecraft mod engineer (NeoForge, MineColonies, Structurize) working with a historian of religion. You will build the **Religion** system: historical religious traditions as state religions, clergy huts and workers, NPC customs with benefits and drawbacks, and the spread of religion within settlements and across borders.

# RESPECT RULES (part of Rule 1; repeated for emphasis)
- **Traditions are named and described as they existed** in each government's model and period, using scholarly sources.
- **Real deities and holy figures** never appear as in-game characters or entities.
- **Texts and portrayal:**
  - No scripture text is reproduced.
  - No tradition is mocked or caricatured.
- **No ranking:** no tradition is ranked as truer or better. Mechanics come from documented institutions and practices, and every tradition gets both benefits and drawbacks.
- **Rites involving killing** (for example, documented human sacrifice) are recorded in the codex and Historical Basis appendix and are never performed by NPCs.
- **Optional generic labels:** a server config can show generic labels instead of historical names (for example, "the Northern Faith"), for servers that prefer it. Default: historical names, because historical accuracy is mandatory.

# RELATIONSHIP TO OTHER MODULES
- **01 Government v2:**
  - Each government's Spiritual or Cultural seat works with this module.
  - The Ecclesiastical Principality's Holy Days and the Sultanate's jizya draw on it.
  - This module replaces v1's rule that faiths are fictional.
- **02 Factions:** state religion is part of faction identity; Faith Propagation is a goal.
- **03 Territory:** spread across shared borders.
- **04 Balance of Power:** religious blocs in the Diplomacy pillar; religious friction in hostile intent.
- **06 Economy:** tithes, alms, and religious building costs.
- **08 Capitals:** religious core buildings, such as a Great Temple or cathedral.
- **Relationship System:**
  - Religion is one factor in compatibility.
  - Clergy can officiate weddings.
  - Contact conversion spreads through friendships.

# VERIFIED CONTEXT
- **Universalizing and ethnic religions** ([Geography of Religion, VIVA Open Publishing](https://viva.pressbooks.pub/humangeog/chapter/geography-of-religion-sacred-spaces/)):
  - **Ethnic religions** "do not proselytize and are associated with a specific place or ethnic group."
  - **Universalizing religions** break from place and ethnicity "to seek converts"; the source names Buddhism, Christianity, and Islam.
  - **Three diffusion methods:** migration (adherents bring practices to new places); contact conversion (similar to expansion diffusion); and organized missions (similar to relocation diffusion).
  - The source does not cover conquest. Conquest-driven spread comes from the author's brief and must be grounded per government in the Historical Basis appendix.
- **Protected minorities:** under Islamic rule, dhimmis paid the jizya and in return received protection of life and property and the right to practice their religion ([Britannica](https://www.britannica.com/topic/jizya)). The Sultanate models this.
- **Everything else here is `UNVERIFIED`** and must be confirmed with sources:
  - The state religion for each government.
  - Clergy titles.
  - Sacred building forms.
  - Customs.

# PHASE 0 — GROUND TRUTH
1. How to add a new hut and job (worker) in MineColonies, including job AI, skills, and building modules.
2. How a citizen's daily schedule can be extended with a custom activity (attending services, observing festivals) without breaking the job state machine.
3. How MineColonies handles citizen happiness modifiers (customs affect happiness).
4. Style pack structure:
   - Style packs are folders with a `pack.json`, placed directly in the blueprints folder.
   - Hut blueprints use the hut block as their anchor.
   - Source: [MineColonies schematics tutorial](https://minecolonies.com/wiki/tutorials/schematics/).
   - Also report how an addon ships new hut blueprints per style.
5. Whether MineColonies already has a religious building (for example, a church or chapel in some style packs). Integrate with it or avoid conflicting with it.

# 1. STATE RELIGIONS BY GOVERNMENT
Each government's state religion is the tradition its historical model practiced in its period. All rows are `UNVERIFIED` until sourced.

| Government (model) | Tradition (period-specific) | Type |
| --- | --- | --- |
| Monarchy (high-medieval England, France) | Latin Christianity | Universalizing |
| Jarldom (Viking Age) | Pre-Christian Norse religion | Ethnic |
| Shogunate (Tokugawa Japan) | Buddhism and Shinto practiced together | Mixed: Buddhism universalizing; Shinto ethnic |
| Pharaonic Throne (Old Kingdom) | Ancient Egyptian religion | Ethnic |
| Sapa Empire (Inca) | Inca state religion | Ethnic, with conquered peoples' cults incorporated (`UNVERIFIED`) |
| Polis (Classical Athens) | Ancient Greek religion | Ethnic |
| Merchant Republic (Venice) | Latin Christianity | Universalizing |
| Clan Chiefdom (Gaelic Ireland, Highlands) | Gaelic Christianity, period-dependent | Universalizing |
| Holy Lordship (Classic Maya) | Classic Maya religion | Ethnic |
| Ecclesiastical Principality | Latin Christianity | Universalizing |
| Mining Free Town (Kutná Hora) | Latin Christianity, period-dependent | Universalizing |
| Military Order State (Teutonic Order) | Latin Christianity (crusading military order) | Universalizing |
| Sultanate (Ottoman) | Islam | Universalizing |

- **Shared traditions differ by institution.** Several governments share Latin Christianity. They differ through documented institutions: parish, cathedral chapter, monastery, or military-religious order. They are one tradition, not separate religions.
- **Additional traditions** (for conquered or migrant populations) are datapack-defined under the same rules.

# 2. CLERGY HUT AND WORKER

## 2.1 Worker
Each tradition defines its clergy roles. Titles are `UNVERIFIED` until sourced.

| Role | Function | Example titles to verify |
| --- | --- | --- |
| Clergy | Leads observances; raises devotion; officiates life events | Priest (Latin Christianity); goði (Norse); temple priest (Egyptian, Greek, Maya, Inca); imam (Islam); Buddhist monk or Shinto priest (Tokugawa Japan) |
| Missionary (universalizing traditions only) | Travels to other settlements and factions to spread the tradition | Missionary; monk; tradition-specific titles |
| **Apostle** (senior missionary; universalizing traditions only) | Founds a congregation in a foreign settlement by establishing a small religious building there | The author's term. Use it for Christian traditions, where "apostle" is documented usage. Use each other tradition's documented equivalent; never transplant the word |

- **Skills:** the worker uses existing MineColonies skills; verify which fit, for example Mana for devotion and Intelligence for teaching.
- **Hut levels** gate worker count and missionary capacity.

## 2.2 Building
- **Style:** the hut is built in the faction's style pack (pack type), using the pack's materials.
- **Historically inferred form** (Rule 1): its layout follows the tradition's documented sacred building in the model's period. Examples to verify:
  - Parish church or chapel.
  - Monastery.
  - Temple with an enclosed precinct (Egyptian, Greek).
  - Shrine or temple compound (Japan).
  - Mosque.
  - Temple-pyramid plaza (Maya).
  - Outdoor sacred site (Norse).
- **Functional requirements:** the hut block anchor, working interior, citizen pathing, and upgrade levels 1–5.
- **Palette substitution:** themes the building to any installed pack. Palette Swap for MineColonies is the precedent ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/palette-swap)).
- **Capital core buildings** (08) can be major religious centers, such as a Great Temple, Cathedral, or Grand Mosque, with larger effects.

# 3. CUSTOMS PRACTICED BY NPCs

## 3.1 Custom types
Each tradition defines its customs in datapack, each with a Historical Basis citation.

| Custom type | What NPCs do | Examples to verify per tradition |
| --- | --- | --- |
| Regular observance | Attend the religious building on set days or times | Weekly services; daily prayers |
| Festivals | Colony-wide celebration days on the tradition's calendar | Seasonal or calendar festivals |
| Fasting | Reduced food consumption during set periods | Lent; Ramadan |
| Pilgrimage | Citizens travel to a holy site (often the capital's core religious building) | Tradition-specific pilgrimage |
| Almsgiving and charity | Giving goods or emeralds to the poor | Alms; zakat |
| Monastic work | Clergy produce goods or knowledge | Copying, brewing, teaching |
| Temple economy | The religious building holds land and stores, and employs workers | Temple estates |
| Life events | Clergy officiate weddings and funerals (Relationship module) | Tradition-specific rites |
| Ancestor and memorial observance | Remembrance days and graveyard rites | Tradition-specific observance |

- **NPC schedules:** customs slot into citizen schedules during leisure time or designated days, through the Smarter Citizens decision layer when installed.

## 3.2 Benefits and drawbacks
Every custom carries both a benefit and a cost (Rule 9). Starting examples, to be tuned and sourced:

| Custom | Benefit | Cost |
| --- | --- | --- |
| Festivals | Happiness and unity; Legitimacy | Lost workdays; food and goods consumed |
| Fasting | Lower food consumption during the period; devotion | Lower work speed and happiness during the period |
| Regular observance | Stability; Trust between citizens | Time away from work |
| Pilgrimage | Devotion; trade along pilgrim routes | Citizens absent; travel risk |
| Tithes and temple economy | Treasury or temple income; famine stores | Lower citizen purchasing power |
| Almsgiving | Relief for unhappy and poor citizens | Goods or emeralds spent |
| Monastic work | Research and literacy; specialty goods | Labor diverted from production |
| Proselytizing obligation (universalizing traditions) | Missionaries and spread | Friction with factions of other religions |
| Non-proselytizing (ethnic traditions) | Internal cohesion; low friction abroad | Spreads only by migration and conquest |

- **Devotion:** each settlement tracks devotion (0–100), which scales these effects. Low devotion means lax observance; high devotion means strong effects, both good and bad.

# 4. SPREAD OF RELIGION

## 4.1 Composition
- **Citizens:** each citizen has a religion and a devotion value.
- **Settlements and factions:** each has a religious composition, as a percentage per tradition. The state religion's share affects Stability.

## 4.2 Spread channels
| Channel | How it works | Available to |
| --- | --- | --- |
| **Contact conversion** (expansion diffusion) | Within a settlement, citizens influence friends, spouses, and coworkers (Relationship module); across borders, daily pressure along shared borders (03) | All traditions, weak for ethnic ones |
| **Missionaries** (relocation diffusion) | Clergy travel to another settlement or faction and raise conversion pressure there | Universalizing traditions |
| **Apostles** | Senior missionaries who establish a small religious building in a foreign settlement, creating a lasting source of conversion | Universalizing traditions (title per tradition; section 2.1) |
| **Migration** | Citizens who move carry their religion; migrant communities can found congregations | All traditions |
| **Conquest** | Capturing a settlement brings the captor's religion in; the government's documented policy decides what follows (section 4.3) | All; policy per government |

- **Formula:** conversion probability per day = base × channel strength × (1 − target devotion ÷ 100) × compatibility modifier × policy modifier. Show a worked example.
- **Universalizing vs ethnic:**
  - Universalizing traditions get the missionary and apostle channels and higher contact strength.
  - Ethnic traditions spread mainly by migration and conquest and resist conversion strongly at home.

## 4.3 Policies toward other religions
Each government's policy follows its model's documented practice (Rule 1; `UNVERIFIED` until sourced).

| Policy | Effect | Example model |
| --- | --- | --- |
| Protected minority with a tax | Minority keeps its religion and pays a tax; exempt from levies | Sultanate (jizya, verified) |
| Toleration | Minority keeps its religion; small Stability cost if large | Per documented practice |
| Conversion pressure | Missionaries and incentives; friction | Per documented practice |
| Conversion by conquest | Captured populations face strong conversion pressure; Stability cost and unrest | Military Order State's crusading conversion (`UNVERIFIED`; source it) |

- **Cost:** changing policy costs Influence and may require council approval (01).

# 5. EFFECTS ON FACTION RELATIONS
- **Same religion:** positive Opinion drift; easier treaties; religious bloc in the Diplomacy pillar (04).
- **Different universalizing religions in contact:** friction drift; missionary incidents (events).
- **Religious casus belli:** available only where the model documents religiously sanctioned war in its period, such as the Teutonic Order's crusades (`UNVERIFIED`; source it). Never granted by religion alone.

# 6. UI
- **Town Hall → Religion tab:**
  - State religion and type.
  - Composition chart.
  - Devotion.
  - Active customs and upcoming festivals.
  - Clergy and missionaries.
  - Policy toward minorities.
  - Codex entry (historical description with sources).
- **Clergy hut window:** workers, missions in progress, congregation size, upgrade path.
- **Faction panel (02):** state religion and known composition.
- **Optional map layer (03):** majority religion per territory chunk, toggleable.

# DATA, PERSISTENCE, NETWORKING
- Citizen religion and devotion; settlement composition; missions; congregations abroad; all versioned.
- **Datapack:**
  - `traditions/` (name, type, clergy roles and titles, building forms, customs, calendar, codex text with sources).
  - `customs/`.
  - `spread_rules/`.
  - `religion_policies/`.
- **Codex text:** describes institutions and practices factually, with citations. No scripture text.

# PUBLIC API
- **Register:** traditions, customs, spread channels, and policies.
- **Query:** compositions and devotion.
- **NeoForge events:**
  - Conversion.
  - Congregation founded.
  - Festival started.
  - Religious incident.
  - State religion changed.

# DELIVERABLES
1. Phase 0 Ground Truth report.
2. **Historical Basis appendix for every tradition**, sourced from scholarly works, museum or university publications, or reputable encyclopedias:
   - Period.
   - Institutions.
   - Clergy titles.
   - Sacred buildings.
   - Customs.
   - Spread practice.
   - Policies toward others.
   - Every `UNVERIFIED` item resolved.
3. Design doc with every formula (conversion, devotion, custom effects, Opinion drift) and worked examples.
4. Buildable NeoForge module with packages: `api`, `religion`, `clergy` (hut, jobs), `custom`, `spread`, `policy`, `ui`, `net`, `data`, `integration`, `config`, `command`.
5. Clergy hut blueprints in at least five styles, levels 1–5, each with a historical-form note.
6. Datapack content for all 13 governments' traditions.
7. **GameTests:**
   - Ethnic traditions never send missionaries.
   - Apostles found congregations only for universalizing traditions.
   - Conversion math.
   - Festival schedule integrates with work without deadlocks.
   - No deity entity exists.
   - Codex contains no scripture text (content validator).
8. Soak test: 200 in-game days, 10 factions. Report composition changes, congregations, incidents, and tick cost.
9. Risk register and open questions.
10. **Phased roadmap with exit criteria:**
    - Phase 1: Traditions, state religion, citizen religion and devotion.
    - Phase 2: Clergy hut and worker; customs with benefits and costs.
    - Phase 3: Spread within settlements and across borders.
    - Phase 4: Missionaries, apostles, conquest policies.
    - Phase 5: Relations, UI, codex, balance.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Historical names or generic labels:** default historical names, with a config switch.
- **Can a player faction change its state religion?** Default: yes, through a reform event with a large Stability cost.
- **Religion and marriage (Relationship module):** default is a mild compatibility factor only. No rule forbids interfaith marriage unless a specific tradition's documented practice is modeled and sourced.

# SOURCES
- [Geography of Religion, VIVA Open Publishing](https://viva.pressbooks.pub/humangeog/chapter/geography-of-religion-sacred-spaces/)
- [Geography of World Religions, Oklahoma State University](https://open.library.okstate.edu/culturalgeography/chapter/geography-of-languages-2/)
- [Jizya, Britannica](https://www.britannica.com/topic/jizya)
- [MineColonies schematics tutorial](https://minecolonies.com/wiki/tutorials/schematics/)
- [Palette Swap for MineColonies](https://www.curseforge.com/minecraft/mc-mods/palette-swap)
