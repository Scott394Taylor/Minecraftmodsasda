# GOVERNMENT SYSTEM — SUBAGENT PROMPT (v2)
This version supersedes the earlier MineColonies_Government_System_Subagent_Prompt.md.

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> For the MineColonies Government System Subagent Prompt I want all governments to include historical elements, such as labor captives from war or jizya for military religious factions. Historical accuracy is mandatory and is a major rule to prompt for.

**How this prompt applies the brief:**
- **"All governments include historical elements"** → section 1.5 lists each government's documented institutions, and they are mandatory mechanics, not flavor.
- **"Labor captives from war"** → the captive labor rules in section 1.5. They apply to every government whose historical model documents the practice, and only to those.
- **"Jizya for military religious factions"** → the jizya was an institution of Islamic states, so it is modeled on a new 13th government, the **Sultanate** (Ottoman model).
  - The Military Order State is also a military-religious government, but the Teutonic Order did not levy the jizya.
  - Rule 1 forbids transplanting it there.
- **"Historical accuracy is mandatory and is a major rule"** → Rule 1 below, which outranks everything else in this prompt.

---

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
You are a senior Minecraft mod architect and Java engineer specializing in NeoForge and the MineColonies codebase (github.com/ldtteam/minecolonies), with a strong grasp of grand-strategy game design (government types, stability, succession, diplomacy, war goals). You will design and build a **Government system** for MineColonies that runs every AI faction and gives players a way to govern their own settlements.

Accuracy matters more than speed. Never invent MineColonies, Structurize, or BlockUI class names, methods, fields, events, or registry keys. Anything you reference must be verified in source or labeled `UNVERIFIED` with a fallback.

# RELATIONSHIP TO THE OTHER MODULES IN THIS PROJECT
This is a module of the **Factions** mod (formerly the NPC Nations and Diplomacy addon). It requires the Factions core module: factions, settlements, relations, treaties, trade, and joint projects. It works alongside these sibling modules, each with its own prompt:
- **02 Factions and Faction Panel** — faction identity and goals; the Faction panel replaces the earlier "Factions tab."
- **03 Territory Borders** — border adjacency feeds grievances and war goals.
- **04 Balance of Power** — feeds the war-declaration and alliance decisions in section 3.
- **05 Outposts** — forward bases that sieges and war goals can target.
- **06 Emerald Economy** — the Treasury is held in emeralds.
- **07 Religion** — owns all faith content. This replaces the earlier rule that faiths are fictional.
- **08 Capital Settlements** — owns capital rules. The leader and council work from the capital's Town Hall.

It integrates with three companion addons when installed:
- **Smarter citizens** — utility AI, autonomy levels, decision explanations, hazard-aware pathing.
- **Relationship system** — family, marriage, Loyalty, Trust, dialogue framework.
- **Logistics redesign** — Dispatcher, stock rules, priority rules, freight.

**Scope:** war is in scope at the diplomatic and strategic level, with the combat mechanics defined below. Where this prompt conflicts with the older NPC Nations and Diplomacy prompt, this prompt wins.

# OBJECTIVE
1. Every faction, AI or player, has a **government** that operates out of its capital's Town Hall.
2. Government type follows the faction's **culture and climate**. A kingdom is a Monarchy, a Norse-style faction is a Jarldom, and so on. Each type has unique mechanics, strengths, and weaknesses.
3. Governments have **randomized institutional traits** and **leaders with personal traits**, each with benefits and drawbacks, weighted by culture and climate.
4. Governments **manage growth and resources** and **make diplomatic decisions**: trade, resource exchange, treaties, and war declarations.
5. All diplomacy happens **through a government leader or council member**. The Faction panel shows the leader's icon, and every diplomatic conversation is with a named person.
6. Players can govern their own settlements through the same system, delegating as much or as little as they want.
7. **Every government includes its documented historical institutions as mechanics**, harsh ones included (for example, war captives put to labor, or the jizya in an Islamic state). Section 1.5 defines them. Historical accuracy is mandatory (Rule 1).
8. A **Sultanate** (Ottoman model) is added as a 13th government, because the jizya can only be modeled accurately on an Islamic state.

# VERIFIED CONTEXT (checked before writing this prompt)
- **Target platform:** Minecraft 1.21.1, NeoForge. Pin the latest stable MineColonies release for 1.21.1. UI uses BlockUI (XML layout + Java `Window`).
- **Town Hall:** the central building of a colony. Its GUI has an Actions section and a Permissions section where owners assign other players' ranks.
- **Colony protection:** turns off explosions by default and only lets the owner break or place blocks. Covers the colony border from bedrock to sky.
- **Raids:**
  - Raider type depends on the biome where the raid spawns.
  - Pirates come from large bodies of water on ships with spawners.
  - Larger colonies can face multiple waves from several directions, even of different raider types.
  - Verify the current full raider roster in source.
  - The **MineColonies CustomRaids** addon allows configurable raids with any mob; consider it as an optional integration.
- **Building styles:** commonly available MineColonies style themes include Medieval Oak, Medieval Spruce, Medieval Dark Oak, Nordic Spruce, Colonial, Caledonia, Fortress, Shire, Pagoda, Incan, Ancient Athens, Desert Oasis, Lost Mesa City, Jungle Treehouse, Cavern, Stalactite Caves, Urban Birch, and Urban Savanna. Some are in MineColonies itself and some in style packs such as Stylecolonies and the Byzantine pack (which adds Shogun and Nile). **Read the installed style list at runtime**; never hard-code assumptions about which are present.
- **Overlapping addons:**
  - **War 'N Taxes** already offers player-vs-player war, taxation into a colony treasury (with a happiness multiplier), sieges, and vassalization. Detect it; when present, let it own player-vs-player war and taxation, and integrate rather than duplicate.
  - **Fyrd 'N Fealty** offers faction realms with taxes, wars, and spies; detect and coexist.

# PHASE 0 — MANDATORY SOURCE RESEARCH
Produce a Ground Truth report (file paths required) for:
1. Town Hall building class, modules, window structure, and how an addon adds a tab/module and new jobs that work in the Town Hall.
2. How to add a new job (citizen works in an existing building), and job/skill APIs.
3. Raid system: raider types, how a raid is scheduled and targeted, and whether an addon can trigger a themed raid against a specific colony from a specific direction.
4. Happiness API (reading per-citizen and colony happiness; adding modifiers).
5. Citizen face/skin rendering in BlockUI windows (for leader portraits), or the closest supported way to render an entity or head in a window.
6. Style pack registry and how a colony's chosen style is read.
7. Biome tags or climate data available for classifying a settlement's climate.
8. Hooks used by War 'N Taxes and Fyrd 'N Fealty, to avoid conflicts.
9. Whether a citizen can carry a custom status flag (for captive or protected status) through the citizen data API, or whether it must live in addon data keyed by citizen id.
10. How the child/adult flag is read, so captive status and levies can never apply to child citizens.

# HARD CONSTRAINTS
- API and events first; every Mixin minimal, listed, and justified.
- Server-authoritative. Government AI runs on a time-sliced scheduler within the Factions core module's performance budget.
- Save-safe, versioned data with migrations.
- Player colonies are never damaged by AI factions unless the player has enabled war against them in config **and** is at war with that faction.
- Respect MineColonies protection: no block damage to player colonies by default. War against the player is fought through raids, sieges of claimed objectives, trade interdiction, and diplomacy.
- **Historical accuracy is mandatory (Rule 1).** Factions, rulers, and places are fictional. Every government's institutions, offices, succession rules, laws, taxes, labor systems, economic habits, and trade-offs follow how its historical model actually operated in its stated period.
  - Section 1.5 lists the historical elements each government must include. They are not optional flavor.
  - Never transplant an institution to a government whose model did not have it.
  - Religious content (traditions, customs, clergy, spread) belongs to the Religion module (07) and follows its rules.
  - Where a historical franchise was restricted (for example, Athenian citizenship), document it in the Historical Basis appendix and make the in-game franchise configurable (default: all adult citizens).
- Every system toggleable; war can be fully disabled, AI-vs-AI only, or include the player.
- All player-facing text via translation keys.

# 1. CULTURE AND CLIMATE → GOVERNMENT

## 1.1 Climate classification
Classify each settlement from its biome (via tags):

| Climate | Example biome groups |
| --- | --- |
| Frozen | Snowy plains, ice spikes, frozen peaks |
| Cold | Taiga, snowy taiga, cold coasts |
| Temperate | Plains, forests, meadows, rivers |
| Arid | Desert, badlands |
| Savanna | Savanna, savanna plateau |
| Tropical | Jungle, bamboo, mangrove |
| Highland | Mountains, windswept hills, stony peaks |
| Maritime | Coasts, beaches, islands |
| Subterranean | Caves, settlements built mostly underground |

## 1.2 Government types
Each type is a datapack definition modeled on a real historical government. Ship these 13. Factions, rulers, and places are fictional; offices, procedures, laws, taxes, and habits follow the historical model below. Faith content comes from the Religion module (07).

**Verification status of the details below:**
- **Checked against sources before writing this prompt** (listed under Sources at the end):
  - Maya divine kingship, council houses (popol nah), and the Terminal Classic shift toward council rule.
  - Inca labor tax (mit'a), state storehouses (qollqa), the absence of internal markets, and relay runners (chasqui).
  - Teutonic Order offices and election by the general chapter.
  - Kutná Hora's royal mining code, royal mint, and decline from flooding and thinning ore.
  - Egypt's rotating inundation-season labor crews and payment in provisions.
  - The jizya's terms, the Ottoman devshirme, and the Janissary corps (Sultanate).
  - Viking thralls taken in raids or as prisoners of war, their farm labor, and manumission (Jarldom).
  - Enslaved workers in Athens' Laurion silver mines, whose silver funded the fleet (Polis).
  - The widespread ransoming of prisoners of all ranks in the Hundred Years' War (Monarchy).
- **Everything else is `UNVERIFIED`.** This covers all other details for the Monarchy, Jarldom, Shogunate, Polis, Merchant Republic, Clan Chiefdom, and Ecclesiastical Principality, plus any detail in the other six types not listed above. These come from general historical knowledge. Confirm each against a source before building a mechanic on it, and correct or remove anything that does not hold up.
- Expand every type with further documented practice, and cite all sources in the Historical Basis appendix.

| Government | Historical model | Typical style | Climate affinity | Ruler title |
| --- | --- | --- | --- | --- |
| **Monarchy** (Kingdom) | High-medieval feudal kingdoms (England, France) | Medieval Oak/Spruce/Dark Oak | Temperate | King / Queen |
| **Jarldom** | Viking-Age Scandinavian lordships and assemblies (Norway, Iceland) | Nordic Spruce | Cold, Frozen, Maritime | Jarl |
| **Shogunate** | Tokugawa Japan (1603–1868) | Pagoda, Shogun | Highland, Temperate | Shogun |
| **Pharaonic Throne** | Old Kingdom Egypt | Desert Oasis, Nile | Arid river valleys | Pharaoh |
| **Sapa Empire** | Inca Empire | Incan, Lost Mesa City | Highland | Sapa |
| **Polis** | Classical Athens (5th–4th c. BC) | Ancient Athens, Antique | Savanna, Maritime, Temperate | Leading Strategos (elected general) |
| **Merchant Republic** | Republic of Venice | Colonial, Urban Birch, Urban Savanna | Maritime | Doge |
| **Clan Chiefdom** | Gaelic Ireland and the Scottish Highlands | Caledonia | Highland, Cold | Chief |
| **Holy Lordship** | Classic-period Maya city-states | Jungle Treehouse, Tropical | Tropical | Holy Lord / Holy Lady |
| **Ecclesiastical Principality** | Prince-bishoprics of the Holy Roman Empire; the Papal States | Antique or Medieval styles with temples | Any | Prince-Bishop |
| **Mining Free Town** | Royal silver-mining towns of Bohemia (Kutná Hora) | Cavern, Stalactite Caves | Highland, Subterranean | Mintmaster |
| **Military Order State** | State of the Teutonic Order in Prussia | Fortress | Cold, frontier | Grand Master |
| **Sultanate** | Classical-period Ottoman Empire (15th–16th c.) | Closest installed match (for example, Desert Oasis or a Byzantine-pack style); verify at runtime | Arid, Temperate, Maritime | Sultan |

### Monarchy (Kingdom)
- **How it operated:**
  - The king governed through great officers of the household and realm: the chancellor (seal and writs), the steward or seneschal (estates and household), and the constable and marshal (army).
  - Land was granted to vassals in return for military service and counsel.
  - The court travelled between royal estates.
  - Legitimacy came from inheritance and coronation.
  - Great councils of barons could constrain the king; Magna Carta (1215) is the best-known example.
- **Mechanics:**
  - **Royal Decrees** issued under the Chancellor's seal.
  - **Fealty:** vassal settlements owe levies and counsel.
  - **Royal Progress:** the ruler visits a settlement to raise its Stability and Loyalty.
  - **Hereditary Succession.**
  - **Baronial Council:** can force concessions when Legitimacy is low.
- **Strengths:** high stability under a legitimate ruler; feudal levies; prestige from castles and cathedrals.
- **Weaknesses:** succession crises; vassals' service is limited and they can rebel; slow reform.

### Jarldom
- **How it operated:**
  - Free men met at the Thing to make law and settle disputes. In Iceland the Althing (founded 930) had a lawspeaker who recited the law.
  - Lords kept household warriors bound to them by gifts and feasting in the hall.
  - Skalds composed praise poetry that spread a ruler's fame.
  - Coastal districts owed ships and crews to a naval levy.
  - Summer was the season for trading and raiding voyages.
- **Mechanics:**
  - **The Thing:** a seasonal assembly that can approve laws, settle feuds with compensation, or reject the jarl.
  - **Lawspeaker** seat.
  - **Hall and Gift-giving:** household guards' Loyalty depends on feasts and gifts.
  - **Ship Levy:** coastal settlements supply ships and crews.
  - **Raiding and Trading Season** in summer.
  - **Skald:** raises Influence and Legitimacy.
- **Strengths:** strong guards; sea mobility; feuds settled by compensation.
- **Weaknesses:** authority depends on generosity and the Thing; winter scarcity; settled neighbors distrust raiders.
- **Simplification:** historically, jarls were usually earls beneath kings; here a jarl may head an independent faction.

### Shogunate
- **How it operated:**
  - The shogun held real power while an imperial court kept ceremonial legitimacy.
  - Regional lords (daimyo) governed domains assessed by rice yield.
  - **Alternate attendance** required daimyo to spend alternate years at the shogun's capital and leave their families there, draining their wealth and limiting rebellion.
  - Magistrates (bugyō) administered cities and finance.
  - A fixed status order ranked warriors, farmers, artisans, and merchants.
  - Foreign trade was restricted to designated ports.
- **Mechanics:**
  - **Alternate Attendance:** vassal settlement leaders periodically reside at the capital, which lowers rebellion risk and costs them resources.
  - **Rice Assessment:** taxes are set by farm output.
  - **Magistrate** seats.
  - **Closed Ports:** foreign trade only through designated partners or settlements.
  - **Ceremonial Throne:** a figurehead that supplies Legitimacy.
- **Strengths:** long internal peace; high craftsmanship; firm control of vassals.
- **Weaknesses:** rigid status limits job changes; low merchant status penalizes trade; isolation slows foreign research.

### Pharaonic Throne
- **How it operated:**
  - The vizier, the king's chief administrator, oversaw a scribal bureaucracy, with provinces (nomes) under governors.
  - During the Nile inundation, when fields were flooded, farmers were conscripted in rotating crews for state building projects alongside a permanent skilled workforce.
  - Workers were paid in provisions rather than coin.
  - Flood levels set the harvest.
- **Mechanics:**
  - **Inundation Corvée:** a seasonal window with a large labor bonus for Great Works, requiring large food stores.
  - **Vizier** seat.
  - **Nome Governors** for each settlement.
  - **Ration Economy:** wages paid in food.
  - **Flood Measure:** yearly harvest variance in river biomes.
- **Strengths:** enormous project capacity; efficient administration; lasting Legitimacy from monuments.
- **Weaknesses:** monuments consume vast food; a poor flood year causes unrest; heavy dependence on the vizier.

### Sapa Empire
- **How it operated:**
  - There were no internal markets or money. Subjects paid tax in labor (mit'a), which built and maintained roads, waystations (tambos), and storehouses (qollqa), farmed state lands, and supplied soldiers.
  - State storehouses redistributed food, cloth, and tools, and provided famine relief.
  - Elite relay runners (chasqui) carried messages along the roads.
  - Specialists kept accounts on knotted cords (quipu).
  - Trade happened only with outsiders.
- **Mechanics:**
  - **Labor Tribute:** citizens owe work turns to state projects.
  - **Storehouse Network:** famine relief and redistribution between settlements.
  - **Royal Roads and Relay Runners:** fast envoys and messages, plus courier and caravan speed bonuses (Logistics integration).
  - **Quipu-keeper** seat: accurate accounts mean fewer stockouts.
  - **No Internal Market:** trade is state-to-state only.
- **Strengths:** famine resilience; great infrastructure; fast communication.
- **Weaknesses:** cannot use market pricing; depends on central command; losing the capital is a severe shock.

### Polis
- **How it operated:**
  - The Assembly of citizens voted on war, peace, and treaties.
  - A Council of 500 chosen by lot prepared its business, and most magistrates were chosen by lot for one-year terms.
  - Ten generals (strategoi) were elected and could be re-elected, the main path to lasting influence.
  - Ostracism could exile a citizen for ten years.
  - Wealthy citizens funded warships and festivals (liturgies).
  - The Assembly elected ambassadors.
- **Mechanics:**
  - **Assembly Votes** on major decisions, weighted by citizen happiness.
  - **Sortition:** council seats are filled by lot, so skill varies.
  - **Elected Generals:** the leader is the most-elected strategos and faces yearly re-election.
  - **Ostracism:** exile a disruptive councilor or leader.
  - **Liturgies:** wealthy citizens fund projects for prestige.
  - **Elected Envoys** conduct diplomacy.
- **Strengths:** research and education; trade; high Legitimacy.
- **Weaknesses:** slow and volatile decisions; lot-chosen officials may be unskilled; demagogue events.
- **Historical note:** Athenian citizenship excluded women, foreigners, and enslaved people. Document this in the historical basis; the in-game franchise is configurable.

### Merchant Republic
- **How it operated:**
  - The Doge was elected for life through a multi-round mix of lot and voting designed to prevent factional capture.
  - Real power lay with the Great Council and smaller councils, including the Council of Ten for state security.
  - The state Arsenal built galleys.
  - Merchant galley convoys were organized by the state and auctioned to merchants.
  - Venice relied heavily on hired soldiers on land.
- **Mechanics:**
  - **Doge Election:** corruption-resistant but slow.
  - **Great Council** approvals.
  - **Council of Ten:** counter-espionage and Stability.
  - **Arsenal:** fast ship and caravan production.
  - **State Convoys:** trade routes auctioned to merchant citizens.
  - **Trading Posts** in partner factions by treaty.
  - **Hired Companies:** war armies cost treasury.
- **Strengths:** best trade and treasury income; durable institutions.
- **Weaknesses:** a weak Doge; oligarchy lowers Popular Support; costly land wars.

### Clan Chiefdom
- **How it operated:**
  - A chief's successor was chosen from a wider kin group (tanistry), not strictly the eldest son.
  - Hereditary jurists (brehons) settled disputes through compensation payments.
  - Poets kept genealogies and could praise or satirize chiefs.
  - Cattle were the main measure of wealth, and cattle raids were common.
  - Fostering children between families bound alliances.
  - Feuds between clans recurred.
- **Mechanics:**
  - **Tanistry:** an heir is designated from kin during the chief's life; contests are possible.
  - **Brehon Judges:** compensation lowers Tension.
  - **Bard:** praise or satire shifts Legitimacy, including a rival's.
  - **Cattle Wealth:** herds count as treasury; cattle raids are low-level hostility.
  - **Fosterage:** exchanging fosterlings with another faction raises Opinion (Relationship addon integration; platonic only).
- **Strengths:** strong Loyalty; home-terrain defense; cheap levies.
- **Weaknesses:** feuds; weak centralization; contested succession.

### Holy Lordship
- **How it operated:**
  - Classic-period Maya city-states were ruled by a holy lord (k'uhul ajaw) through divine kingship, with subordinate lords (sajal) governing secondary centers.
  - In council houses (popol nah), the ruler and lineage heads deliberated on accords, war, and crimes.
  - In the Terminal Classic, some centers shifted toward shared, council-based rule.
  - Scribes recorded reigns on monuments.
  - City-states warred and formed overlord–vassal hierarchies.
- **Mechanics:**
  - **Two modes:**
    - **Divine Kingship:** high Authority; Legitimacy tied to victories and monuments.
    - **Council Rule:** the popol nah; slower but more stable.
    - A severe crisis can shift the faction from Divine Kingship to Council Rule.
  - **Subordinate Lords** for secondary settlements.
  - **Monument Records** raise Legitimacy.
  - **Overlordship** among city-states.
- **Strengths:** strong Legitimacy in good times; a stabilizing council mode.
- **Weaknesses:** Legitimacy collapses when a divine king fails; frequent inter-city war; tropical disease strain.
- **Guardrail (Rule 1):** rites involving killing or bloodletting are recorded in the codex and Historical Basis appendix but are never performed by NPCs.

### Ecclesiastical Principality
- **How it operated:**
  - The ruler was a cleric elected by a chapter or college, not a hereditary dynast.
  - Revenue came from tithes and church estates.
  - Ecclesiastical courts operated alongside temporal rule.
  - The ruler was both spiritual and temporal lord.
- **Mechanics:**
  - **Chapter Election:** no dynasty, no succession crises from heirs.
  - **Tithes** fund the treasury.
  - **Church Estates** as land base.
  - **Almonry:** charity relieves unhappiness and famine.
  - **Holy Days** (festival calendar supplied by the Religion module).
- **Strengths:** high unity; orderly succession; charitable relief.
- **Weaknesses:** small military that relies on allied protectors; tension with neighbors of other faiths.

### Mining Free Town
- **How it operated:**
  - In the late 13th century, silver strikes made Kutná Hora rich.
  - The crown claimed mineral rights and, around 1300, issued the royal mining code *Ius regale montanorum*, which governed claims, contracts, and a mining court.
  - A royal mint struck coinage (the Prague groschen) from local silver.
  - Production later declined as deep mines flooded and ore thinned.
- **Mechanics:**
  - **Mining Freedom:** citizens or companies stake claims and owe a royalty share.
  - **Mining Court** resolves disputes.
  - **Mint:** converts mined ore into emerald coinage at a rate the Economy module (06) defines. Minecraft has no silver, so emeralds stand in for silver coinage; label this as a departure.
  - **Ore Depletion and Flooding:** deep mines decline over time unless pumping or research keeps them going.
- **Strengths:** wealth; minting; smelting.
- **Weaknesses:** depends on ore; must import food; boom-and-bust.
- **Fantasy departure:** historically the town, its mines, and its mint answered to the Bohemian crown. Here it is an independent chartered town whose burgher council chooses the Mintmaster.

### Military Order State
- **How it operated:**
  - The Grand Master was elected by the general chapter.
  - Senior officers, also elected, were:
    - The Grand Commander (deputy).
    - The Marshal (war).
    - The Hospitaller (hospitals).
    - The Drapier (clothing and equipment).
    - The Treasurer (finances).
  - Local houses (commanderies) under commanders were grouped into regional bailiwicks under land commanders.
  - Members took vows, so the order recruited from outside rather than by inheritance.
- **Mechanics:**
  - **Chapter Election:** no dynasty.
  - **Officer seats** mapped one-to-one to the council.
  - **Commanderies:** each settlement is a fortified house with a commander.
  - **Recruitment:** guard strength grows through recruits and immigration.
  - **Vowed Knights:** order guards do not marry; the general population can (Relationship addon integration).
- **Strengths:** elite guards; strong castles; orderly succession.
- **Weaknesses:** dependence on outside recruits; rigid hierarchy; hostile neighbors.
- **Not applicable:** the Order is a military-religious government, but the jizya was not one of its institutions. Do not transplant it (Rule 1).

### Sultanate
- **How it operated:**
  - **Jizya:** non-Muslim subjects (dhimmis) paid the jizya to their Muslim rulers. In return they received protection of life and property and the right to practice their religion.
    - Men of means paid. The poor, the elderly, women, serfs, religious functionaries, and the mentally ill generally did not.
    - Military service could earn exemption. Under the caliph ʿUmar, a group was excused after agreeing to serve in the army.
    - Source: Britannica. Note that this source describes the institution across Islamic history; confirm Ottoman-period specifics.
  - **Devshirme:** the forcible recruitment of soldiers and bureaucrats from among the children of Balkan Christian subjects.
    - Recruits were converted and trained for the Janissary infantry corps or for palace duties.
    - First recorded in 1438; formally ended in the 17th century and finally abolished in the early 18th.
  - **Janissaries:** a standing infantry corps filled through the devshirme.
  - `UNVERIFIED`, confirm before use:
    - The ruler's one-fifth share of war captives (pençik).
    - Timar land grants to cavalry (sipahis) in return for service.
    - The Grand Vizier and imperial council (Divan).
    - Confessional communities governing their own affairs (millet).
- **Mechanics:**
  - **Jizya:** citizens of a protected religion pay a per-head tax in emeralds into the Treasury.
    - They keep their religion and are exempt from the guard levy.
    - Exempt categories follow the documented list: poor, elderly, women, and religious functionaries.
    - Conversion to the state religion ends the payment, so conversion trades long-term revenue for unity.
  - **Devshirme Levy:** a periodic levy draws subject-faith citizens into training as Janissary guards or palace officials.
    - Costs: Opinion and Stability fall among subject-faith citizens, and relations fall with factions of their religion.
    - **Labeled simplification:** the documented levy took boys. In-game it applies only to citizens at the moment they come of age, so the mechanic never acts on child citizens.
  - **Janissary Corps:** elite salaried guards with emerald upkeep; their Loyalty depends on pay.
  - **Timar Grants** (`UNVERIFIED`): settlements granted to cavalry commanders in return for service.
- **Strengths:** elite standing infantry; steady revenue from protected communities; trained administrators.
- **Weaknesses:** the levy breeds resentment among subject communities; conversion erodes jizya revenue; the Janissaries' Loyalty must be paid for.

**Selection rule:**
- Culture defines a weighted list of eligible governments.
- Climate adjusts the weights.
- Personality from the Factions core module nudges them.
- Kingdom-named factions are always Monarchies, Norse-style factions are always Jarldoms, Sultan-led factions are always Sultanates, and other fixed name-to-government pairings come from datapack overrides.
- Show the formula and a worked example.

## 1.3 Government traits (institutional, randomized)
Roll 2 at founding, weighted by culture and climate. Each trait has at least one benefit and one drawback, defined in datapack JSON. Ship at least 16, for example:

| Trait | Benefit | Drawback | Weighted toward |
| --- | --- | --- | --- |
| Bureaucratic | Steady resource management; fewer stockouts | Slower decisions | Pharaonic Throne, Sapa Empire, Shogunate |
| Militaristic | Faster guard training, war support | Lower happiness, neighbors more wary | Military Order State, Jarldom |
| Mercantile | Better prices, more trade contracts | Unrest if trade drops | Merchant Republic, Maritime |
| Seafaring | Pirate-raid resistance, sea trade routes | Weaker inland | Jarldom, Merchant Republic |
| Agrarian | Food surplus | Slower industry | Pharaonic Throne, Temperate, Savanna |
| Industrious | Building and crafting speed | Higher fatigue | Mining Free Town, Shogunate |
| Enlightened | Research speed | Lower military | Polis |
| Pious | Unity, festival morale | Research penalty | Ecclesiastical Principality, Holy Lordship |
| Frugal | Low upkeep | Prestige penalty | Clan Chiefdom |
| Grandiose | Monument Legitimacy | High upkeep | Pharaonic Throne, Holy Lordship |
| Isolationist | Internal stability | Fewer treaties | Shogunate |
| Expansionist | New settlements founded faster | Border tensions | Military Order State, Sapa Empire |
| Corrupt | Leader's treasury skimming funds bribes | Lost income, Legitimacy decay | Any (rare) |
| Hardy | Climate strain halved | Slower population growth | Frozen, Highland |
| Tolerant | Refugees and immigrants integrate quickly | Conservative factions object | Polis, Merchant Republic |
| Honor-bound | Treaties rarely broken; Trust bonus | Cannot break treaties even when useful | Shogunate, Clan Chiefdom |

Where a trait is weighted toward a government because of a historical habit (e.g., Seafaring for the Jarldom), note the documented basis in the Historical Basis appendix.

**Climate strain:** each climate applies baseline pressures (e.g., Frozen: winter food demand; Arid: water/heat; Tropical: disease). Government traits and types can offset or worsen them.

## 1.4 Leaders and council members
- **Leaders and councilors are real citizens** who work in the Town Hall (new jobs, one per council seat). Town Hall level gates seats: L1 leader only; L2 +1; L3 +2; L4 +3; L5 full council.
- **Personal traits:** each rolls 2 (e.g., Wise, Brave, Greedy, Cruel, Charismatic, Paranoid, Honorable, Cunning, Pious, Ambitious, Cautious, Generous). These modify decision weights, dialogue tone, and how other factions' leaders regard them.
- **Skills:** each seat uses existing MineColonies skills (e.g., Steward → Intelligence; Marshal → Strength/Agility; Envoy → Mana or Knowledge — verify skill names). Higher skill means better outcomes in that ministry.
- **Succession and change by government:**

| Government | How leaders change (follows the historical model) |
| --- | --- |
| Monarchy, Pharaonic Throne, Sapa Empire | Heir from the ruler's family (uses the Relationship addon's family data; fallback: designated heir) |
| Jarldom | The Thing confirms a successor; challengers may contest |
| Shogunate | Hereditary within the ruling house, confirmed by the ceremonial throne |
| Polis | Yearly election of generals; the most-elected becomes leader |
| Merchant Republic | Doge elected for life by the multi-round lot-and-vote process |
| Clan Chiefdom | Tanistry: an heir chosen from the wider kin group during the chief's life |
| Holy Lordship | Royal heir in Divine Kingship mode; council choice in Council Rule mode |
| Ecclesiastical Principality | Election by the chapter |
| Mining Free Town | Election by the burgher council under the town charter |
| Military Order State | Election of the Grand Master by the general chapter |
| Sultanate | Dynastic, within the ruling house (`UNVERIFIED`: confirm the period's succession practice, and do not model any killing of rivals as an NPC action) |

- Succession crises, contested elections, and coups are events.
- With the Relationship addon, **royal and leader marriages** can seal alliances; a marriage alliance gives lasting Opinion and can create shared claims.

## 1.5 Historical elements (mandatory for every government)
Every government includes the documented institutions of its model as mechanics, harsh ones included. The table below lists the starting set.
- Expand each row with further documented practice.
- Confirm or remove every `UNVERIFIED` item in Phase 0.
- Never add an element to a government whose model lacks it.

| Government | Documented elements to model | Status |
| --- | --- | --- |
| Monarchy | Ransom of prisoners of war at all ranks, negotiated between captors and the captive's family or friends, or settled by exchange | Verified (Ambühl, *Prisoners of War in the Hundred Years War*) — late-medieval period; label it if the model's period is earlier |
| Monarchy | Military service owed by vassals; labor dues owed by unfree peasants | `UNVERIFIED` |
| Jarldom | Thralls taken in raids or as prisoners of war; farm labor (fences, fields, livestock, peat); manumission possible at any time; freed thralls remained obligated to former owners | Verified (Smithsonian) |
| Jarldom | Compensation payments to settle killings and feuds | `UNVERIFIED` |
| Shogunate | Hostage effect of daimyo families kept at the capital; status order; restricted foreign trade | `UNVERIFIED` |
| Shogunate | Captive labor | Research needed. Add only if documented for the Tokugawa period |
| Pharaonic Throne | Inundation-season corvée paid in provisions | Verified |
| Pharaonic Throne | War captives put to labor | `UNVERIFIED` for the Old Kingdom. Confirm the period before using it, and label any later-period practice |
| Sapa Empire | Labor tax (mit'a) | Verified |
| Sapa Empire | Resettlement of conquered communities (mitma) | `UNVERIFIED` |
| Polis | Enslaved workers in the state silver mines (Laurion); mine silver funded the fleet | Verified (Livius) |
| Polis | Resident foreigners (metics) without citizenship; liturgies | `UNVERIFIED` |
| Merchant Republic | Venetian participation in the slave trade; state galley convoys | `UNVERIFIED` |
| Clan Chiefdom | Cattle raiding; compensation payments; hostages and fosterage; slavery in early medieval Ireland (period-dependent) | `UNVERIFIED` |
| Holy Lordship | War captives taken between city-states and shown on monuments | `UNVERIFIED`. Any rite involving killing is codex-only (Rule 1) |
| Ecclesiastical Principality | Tithes; labor dues on church estates | `UNVERIFIED` |
| Mining Free Town | Royal mining code: claims, contracts, mining court, royalty share | Verified (Britannica) |
| Mining Free Town | Wage labor in the mines | `UNVERIFIED` |
| Military Order State | Conquest and conversion of the Prussian population | `UNVERIFIED` |
| Sultanate | Jizya; devshirme; Janissary corps | Verified (Britannica; devshirme sources) |
| Sultanate | The ruler's share of war captives | `UNVERIFIED` |

### Captive labor (applies only to governments whose model documents it)
- **Source:** captives come from battles, sieges, and raids won under the war rules in section 3.4. The count is set by casualties and war score (show the formula).
- **Representation:** real MineColonies citizens with a captive status when loaded; an abstract count in the AI simulation.
- **Work:** only the labor the model documents (for example, mines for the Polis, farm labor for the Jarldom). Captives cannot serve as guards and work below free citizens' efficiency.
- **Costs:**
  - Stability falls as the ratio of captives to free citizens rises.
  - Flight chance (escape toward the home faction).
  - Revolt risk above a threshold ratio.
  - Opinion and Trust penalties with the captives' home faction and its allies.
- **Exits (model-specific):**
  - Ransom through diplomacy, paid in emeralds.
  - Exchange in peace terms.
  - Manumission (documented for the Jarldom).
  - Integration into the citizenry where the model documents it (`UNVERIFIED` per model).
- **Limits (Rule 1):**
  - Captives are never items or trade listings.
  - No graphic depiction.
  - Captive status excludes courtship, romance, and marriage.
  - **Labeled departure:** child citizens are never given captive status.
- **Config:** `enableCaptiveLabor` (default on, because historical accuracy is mandatory); server owners can disable it.

### Taxes on religious minorities
- The jizya applies only to the Sultanate.
- Any other government's treatment of religious minorities (tolerance, special taxes, conversion pressure) must come from its own documented practice and is defined with the Religion module (07).

# 2. GOVERNMENT STATE

| Stat | Range | Meaning |
| --- | --- | --- |
| Stability | 0–100 | Internal order; low values trigger unrest, revolts, coups, reforms |
| Legitimacy | 0–100 | The ruler's right to rule; affected by honor, succession, elections, victories, broken promises |
| Treasury | Emeralds (Economy module 06) + resource stockpile | Funds upkeep, projects, bribes, ransom, war |
| Authority | 0–100 | How directly the leader can act vs needing council or assembly approval |
| Popular Support | Derived from MineColonies happiness | Feeds Stability and Polis/Jarldom votes |
| Influence | Accumulating points | Spent on diplomatic actions (proposals, demands, envoys) |
| War Support | 0–100 | Willingness to start or continue war; falls with war weariness |

## 2.1 Policies and decrees
- Each government has policy slots by Town Hall level. Policies come from a shared pool plus the type-unique mechanics in section 1.2:
  - Royal Decrees (Monarchy)
  - Raiding and Trading Season (Jarldom)
  - Alternate Attendance (Shogunate)
  - Inundation Corvée (Pharaonic Throne)
  - Labor Tribute (Sapa Empire)
  - Liturgies (Polis)
  - State Convoys (Merchant Republic)
  - Fosterage (Clan Chiefdom)
  - Monument Records (Holy Lordship)
  - Holy Days (Ecclesiastical Principality)
  - Mining Freedom (Mining Free Town)
  - Recruitment (Military Order State)
  - Jizya and Devshirme Levy (Sultanate)
- Examples: Tax Rate (income vs happiness), Rationing, Conscription, Open Markets vs Protectionism, Building Priorities, Festival Calendar, Border Policy.
- Changing policies costs Influence and may need council/assembly approval depending on Authority.

## 2.2 Reforms and revolutions
- Long low Stability can lead to **reform** (peaceful change of government type, chosen from culturally eligible types) or **revolution** (event chain; new government, Stability reset low, temporary output loss).
- Players can pursue reform deliberately through a multi-stage project.

# 3. GOVERNMENT AI: GROWTH, RESOURCES, DIPLOMACY, WAR

## 3.1 Ministries
Each council seat owns a planning domain. The leader arbitrates conflicts using personal and government traits.

| Ministry | Plans | Feeds |
| --- | --- | --- |
| Steward / Treasurer | Budget, stockpiles, production targets, upkeep | Factions growth simulation; Logistics stock rules if installed |
| Overseer of Works | Build queue, upgrades, joint and great projects | Factions build queue; MineColonies builders when loaded |
| Marshal | Guard levels, defenses, war plans | Raids, sieges, defense |
| Envoy / Chancellor | Relations, treaties, trade proposals, envoys | Factions diplomacy |
| Spiritual / Cultural seat | Festivals, morale, Legitimacy | Happiness modifiers |

Each government fills these five ministries with its own historical offices, so the council a player meets matches the model:

| Government | Steward / Treasurer | Overseer of Works | Marshal | Envoy / Chancellor | Spiritual / Cultural |
| --- | --- | --- | --- | --- | --- |
| Monarchy | Steward | Master of Works | Constable or Marshal | Chancellor | Court chaplain |
| Jarldom | Steward of the hall | Shipwright | Household-guard captain | Lawspeaker | Skald |
| Shogunate | Finance magistrate | Works magistrate | Senior retainer | Elder councilor | Temple official |
| Pharaonic Throne | Treasury overseer | Overseer of Works | General | Vizier | High priest |
| Sapa Empire | Quipu-keeper | Road warden | General | Royal envoy (relay-runner network) | High priest |
| Polis | Treasurers | Works commissioners | Generals (strategoi) | Elected envoys | Festival sponsors |
| Merchant Republic | Treasury officials | Arsenal master | Hired captain-general | Great Council envoys | Patriarch's office |
| Clan Chiefdom | Steward of herds | Master builder | War leader | Brehon | Poet |
| Holy Lordship | Treasurer of tribute | Master of works | War captain | Council of lineage heads | Scribe of records |
| Ecclesiastical Principality | Almoner and treasurer | Cathedral works master | Lay protector's captain | Chapter envoy | Chapter |
| Mining Free Town | Mint treasurer | Mine master | Town captain | Burgher council envoy | Guild chaplain |
| Military Order State | Treasurer | Drapier | Marshal | Grand Commander | Hospitaller |
| Sultanate | Chief treasurer | Chief architect | Commander of the Janissaries | Grand Vizier | Chief religious authority |

Every office name in this table is `UNVERIFIED` except the Military Order State row, which was checked against sources. Confirm each name, or replace it with the documented title.

## 3.2 Decision model
- **Utility AI:** each candidate action is scored as (benefit to needs) × (government trait weights) × (leader trait weights) − (cost and risk). Ties break by leader personality.
- Show every formula with worked examples.
- Decisions are logged with a readable reason the player can see when they have diplomatic insight into that faction (e.g., "The Jarl declined: winter stores are low and the Thing opposes a southern trade pact").

## 3.3 Diplomatic decisions
- Resource exchange and trade:
  - The Steward identifies surpluses and deficits.
  - The Envoy proposes trades or contracts to factions with good relations.
  - The leader approves.
- Treaties: use the Factions core module's treaty set; government type gates some (e.g., Isolationist and Shogunate rarely sign Open Borders; Merchant Republics favor Trade Agreements).
- Demands and ultimatums: tribute, resource concessions, border settlements, or ending a treaty with a rival.

## 3.4 War
- **Path to war:** Rivalry → Grievances (casus belli from border disputes, broken treaties, insults, raids, claims) → Ultimatum → Declaration → Active War → Peace or Truce.
- **War goals:** tribute, resource concession, border settlement or outpost transfer, capture of the enemy capital (capital transfer rules in 08), vassalization, humiliation (Legitimacy and Influence loss), release of a vassal.
- **Declaration decision:** expected value of the war goal × War Support × leader aggression − military strength gap − war weariness − treaty and honor penalties. Show the formula. Honor-bound governments need a valid casus belli.
- **AI vs AI:** resolved abstractly through campaigns:
  - Strength ratings from guards, defenses, terrain, climate, morale, and allies' contributions.
  - Battles and sieges are simulated and produce outcomes, casualties, and occupation.
  - Players who know both factions get reports.
- **AI vs player** (only when enabled):
  - **Themed raids** on the player colony through MineColonies' raid system, arriving from the enemy's direction, styled to the enemy culture where a matching raider type or CustomRaids definition exists.
  - **Caravan interdiction** on contested routes.
  - **Sieges of objectives:** contested outposts, border settlements, or joint projects. Never block damage to player colonies by default.
  - The player can attack enemy settlements: capturing a settlement means holding its Town Hall area against defenders for a set time.
- **Player vs player:** delegate to War 'N Taxes if installed; otherwise off by default.
- **Captives:** battles, sieges, and raids produce captives under the rules in section 1.5. Each captive is ransomed, exchanged, put to documented labor, or released.
- **Peace:** negotiated through leaders. War score from battles, sieges, occupation, and raids decides what terms are acceptable. Peace terms can include ransom payments and prisoner exchange. Truces block re-declaration for a configurable period.
- **Consequences:** Legitimacy and Stability shifts, War Support decay, casualties reduce population, reparations move resources, relations with third parties shift.

# 4. PLAYER GOVERNMENT
- Player colonies choose a government at founding from types eligible for their style and climate (all types allowed by config if preferred), or adopt one later through reform.
- **The player is the sovereign by default.** The council is staffed by the player's citizens and advises or acts based on a **delegation level** per ministry:

| Delegation level | What the council does |
| --- | --- |
| Advisory | Proposes actions with reasons; the player approves each |
| Delegated | Acts within limits the player sets (budget, treaty types, no war) |
| Autonomous | Acts fully, except war declarations and irreversible treaties, which always need the player |

  Uses the Smarter-Citizens autonomy model where installed.
- **Regency:** when the player is offline, a chosen citizen regent runs Delegated ministries so the colony stays coherent.
- The player's government type gives the same unique mechanics, strengths, and weaknesses as AI governments.

# 5. UI (BlockUI, native MineColonies styling)

## 5.1 Town Hall → Government tab (own faction)
- Government type with emblem, Stability, Legitimacy, Authority, Treasury, Influence, War Support.
- Leader and council portraits with names, titles, traits, skills, and seat effectiveness.
- Policies and decrees with slots, costs, and approval requirements.
- Ministry delegation settings.
- Advisor feed: recent proposals and decisions with reasons.
- Succession or election status.
- Reform path.

## 5.2 Faction panel → foreign faction card (panel defined in 02)
- **Leader portrait and title** prominently (e.g., "Jarl Ingrid of Frostholm"), government emblem, faction banner.
- Council members with portraits; known traits revealed gradually through contact, envoys, and alliances.
- Relations, treaties, trade, war status, and war score if at war.

## 5.3 Diplomatic conversation window
- **Every diplomatic action happens in conversation with a named leader or council member**, in person at their Town Hall or through an envoy/letter (with delay).
- Portrait, name, title, and a line of greeting whose tone depends on government type, culture, leader traits, and relations.
- Actions: propose trade, treaty, joint project; send gift; demand; ultimatum; declare war; negotiate peace.
- The AI responds in character with a reason.
- Leader dialogue lines: at least 30 per government type across relation tiers and contexts (greeting, accept, refuse, demand, threaten, war, peace), plus trait-flavored variants.
- Dialogue reflects each government's real institutions and forms of address. For example:
  - A Polis envoy says the Assembly must vote before a treaty is binding.
  - A Jarl refers the matter to the next Thing.
  - A Doge defers to the Great Council.
  - A Sapa offers goods from the storehouses rather than coin.
- Titles, honorifics, and office names in dialogue must match the Historical Basis appendix.

## 5.4 War Room
War goals, war score, armies and strength estimates, active raids and sieges, allies' contributions, peace proposal composer.

## 5.5 Portraits
- Render the citizen's face/head if BlockUI supports entity or skin rendering (verify).
- Otherwise use layered portrait sprites (base by gender, skin tone from citizen data, culture-specific headwear or crown or helm, government frame).
- Portraits must update when a leader changes.

# DATA, PERSISTENCE, NETWORKING
- Extend the Factions core module's `SavedData` with governments, councils, policies, stats, succession, wars, war scores, and decision logs; versioned with migrations.
- Datapack folders for governments, government traits, leader traits, policies, climate strains, casus belli, war goals, peace terms, government events, and dialogue.
- Network messages per UI view; every player action validated server-side against permissions, Influence cost, delegation rules, and treaty constraints.

# PUBLIC API
Register government types, traits, policies, casus belli, war goals, and ministries.

NeoForge events:
- Government changed
- Leader changed
- Policy enacted
- War declared
- Battle resolved
- Peace signed
- Stability threshold crossed

Hooks let War 'N Taxes, Fyrd 'N Fealty, or CustomRaids-based integrations participate.

# DELIVERABLES
1. Phase 0 Ground Truth report.
2. Architecture overview with a data-flow diagram: ministries → leader arbitration → actions in Factions, Logistics, and raids.
3. Design docs with every formula (government selection, trait weighting, utility scoring, war declaration, battle resolution, war score, peace acceptance, Stability and Legitimacy change) and worked examples.
4. Buildable NeoForge Gradle module with packages: `api`, `government` (types, traits, stats), `council` (jobs, seats, skills), `policy`, `ai` (ministries, utility), `war` (casus belli, campaigns, raids, sieges, peace), `succession`, `ui`, `net`, `data`, `integration`, `mixin`, `config`, `command`.
5. Datapack content:
   - 13 government types
   - 16+ government traits
   - 12+ leader traits
   - 20+ policies, including each type's unique mechanic
   - Climate strains
   - Casus belli, war goals, peace terms
   - 15+ government events, including:
     - Succession crisis (Monarchy, Pharaonic Throne, Sapa Empire)
     - Barons demand concessions (Monarchy)
     - Thing challenge (Jarldom)
     - Daimyo defies alternate attendance (Shogunate)
     - Poor flood year (Pharaonic Throne)
     - Storehouse shortfall (Sapa Empire)
     - Ostracism vote (Polis)
     - Deadlocked Doge election (Merchant Republic)
     - Contested tanistry (Clan Chiefdom)
     - Divine king fails; council rule rises (Holy Lordship)
     - Disputed chapter election (Ecclesiastical Principality, Military Order State)
     - Deep mines flood (Mining Free Town)
     - Jizya exemption dispute (Sultanate)
     - Resistance to the devshirme levy (Sultanate)
     - Captives flee or revolt (any government with captive labor)
     - Ransom offer for captured nobles (Monarchy)
     - Holy Day
     - Corruption scandal
6. `en_us.json` for all UI, events, and at least 30 leader lines per government type.
7. Portrait spec and assets plan.
8. **Historical Basis appendix:** for each of the 13 governments:
   - The historical model and period.
   - How it actually operated: offices, succession, economy, and habits.
   - How each in-game mechanic maps to that practice.
   - Every simplification or fantasy departure, labeled as such.
   - Sources (scholarly works, museum or university publications, or reputable encyclopedias), with links where available.
   - The status of each `UNVERIFIED` item from this prompt: confirmed (with source), corrected, or removed.
9. GameTests:
   - Government selection follows culture and climate rules.
   - Kingdom → Monarchy and Norse → Jarldom always hold.
   - Succession produces a valid leader.
   - War declaration respects truces and honor rules.
   - No player block damage with default config.
   - Save/load round trip.
   - Content validator:
     - Every institution in a government definition cites a Historical Basis entry for that government's model.
     - The jizya appears only on the Sultanate.
     - No NPC performs a rite involving killing.
     - No person appears as an item or trade listing.
     - Captive status never applies to child citizens and blocks romance mechanics.
     - Franchise defaults to all adult citizens.
10. A 200-in-game-day AI-vs-AI soak test with 10 factions, reporting wars declared, treaties formed, government changes, and tick cost.
11. Compatibility notes for War 'N Taxes, Fyrd 'N Fealty, CustomRaids, and the companion addons.
12. Phased roadmap with exit criteria:
    - Phase 0: Historical research pass. Complete the Historical Basis appendix and resolve every `UNVERIFIED` item before designing mechanics.
    - Phase 1: Government types, traits, Town Hall council jobs, Government tab, culture/climate selection.
    - Phase 2: Policies, Stability and Legitimacy, succession, player delegation.
    - Phase 3: Government AI ministries driving the Factions simulation; leader portraits and diplomatic conversation window.
    - Phase 4: Casus belli, declarations, AI-vs-AI war resolution, peace.
    - Phase 5: AI-vs-player war through raids, interdiction, and objective sieges; War Room UI.
    - Phase 6: Reforms, revolutions, events, content and balance pass.
    - Phase 7: Historical elements from section 1.5 (captive labor, ransom, jizya, devshirme, and each government's verified institutions).
13. Risk register and open questions (anything unverified or needing my decision — do not guess these).

# WORKING RULES
- Verify before asserting; label `UNVERIFIED` items and give fallbacks.
- Historical claims follow the same rule: every one is sourced in the Historical Basis appendix or labeled `UNVERIFIED`. Never present an invented practice as historical.
- Explain trade-offs where alternatives exist, including rejected options.
- Show formulas and worked numbers for all scoring, war, and stability math.
- If a feature conflicts with MineColonies' architecture, say so and implement the closest workable alternative, documenting the change.
- Prefer clarity and correctness over polish.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- Can AI factions declare war on the player? Default: yes, but the player can disable it in server config.
- Player vs player war: off by default; delegated to War 'N Taxes if installed.
- Can players pick any government, or only culturally eligible ones? Default: culturally eligible, with a config to allow all.
- Who rules a player colony by default: the player (default) or an elected or appointed citizen?
- Leader portraits: rendered citizen head if supported, otherwise layered sprites.
- Add the Sultanate as a 13th government so the jizya can be modeled accurately? Default: yes.
- Captive labor on by default? Default: yes (historical accuracy is mandatory), with `enableCaptiveLabor` to disable it.

# SOURCES (checked before writing this prompt; start the Historical Basis appendix from these)
- **Holy Lordship (Maya):**
  - [Halperin et al., Ucanal council house, *Antiquity* (Cambridge Core)](https://www.cambridge.org/core/product/262FF8752F379E82E1CC1F25A2083615)
  - [Antiquity news: public opinion and Maya divine kings](https://www.antiquity.ac.uk/news/2026/ancient-architecture-shows-public-opinion-influenced-maya-divine-kings)
  - [Fash et al., Copan council house (Ancient Mesoamerica)](https://www.cambridge.org/core/journals/ancient-mesoamerica/article/maya-community-buildings-two-late-classic-popal-nahs-at-copan-honduras/3A0BA709BEA205DFB54237252E499F79)
- **Sapa Empire (Inca):**
  - [Arp, "Labor and Power in the Incan Economy," Michigan Journal of Economics](https://sites.lsa.umich.edu/mje/2022/12/19/labor-and-power-in-the-incan-economy/)
  - [Earle, "The Inca as a Nonmarket Economy"](https://www.academia.edu/885136)
  - [Qullqa (storehouses)](https://en.wikipedia.com/wiki/Colca)
- **Military Order State (Teutonic Order):**
  - [Teutonic Knights, Encyclopedia.com](https://www.encyclopedia.com/religion/encyclopedias-almanacs-transcripts-and-maps/teutonic-knights)
  - [Grand Master of the Teutonic Order](https://en.wikipedia.org/wiki/Grand_Master_of_the_Teutonic_Order)
- **Mining Free Town (Kutná Hora):**
  - [Kutná Hora, Czech National Heritage Institute](https://npu.cz/en/heritage-conservation/the-heritage-fund/monuments-with-international-status/kutna-hora)
  - [Kutná Hora](https://www.wikiwand.com/en/Kutná_Hora)
  - [Ius Regale Montanorum, Britannica](https://britannica.com/topic/Ius-Regale-Montanorum)
- **Pharaonic Throne (Old Kingdom Egypt):**
  - [Royal Ontario Museum, Egyptian labor and the Inundation](https://www.rom.on.ca/en/node/9047)
  - [PBS NOVA interview with Mark Lehner, "Who Built the Pyramids?"](https://www.pbs.org/wgbh/nova/article/who-built-the-pyramids/)
  - [Britannica, How did the Egyptians build the pyramids?](https://WWW.Britannica.com/question/How-did-the-Egyptians-build-the-pyramids)
- **Sultanate (Ottoman Empire):**
  - [Jizya, Britannica](https://www.britannica.com/topic/jizya)
  - [Devshirme](https://en.wikipedia.org/wiki/Devshirme)
- **Jarldom (thralls):**
  - [The Little-Known Role of Slavery in Viking Society, Smithsonian](https://www.smithsonianmag.com/history/little-known-role-slavery-viking-society-180975597/)
- **Polis (Laurion mines):**
  - [Laurion, Livius](https://www.livius.org/articles/place/laurion/)
- **Monarchy (ransom culture):**
  - [University of Southampton on Ambühl, *Prisoners of War in the Hundred Years War*](https://www.southampton.ac.uk/news/2013/01/soliders-in-the-late-middle-ages.page)
  - [Ambühl, *Prisoners of War in the Hundred Years War*, Cambridge University Press](https://cambridge.org/core/books/prisoners-of-war-in-the-hundred-years-war/7D466A5A7A1DC3E985EFC89165BBDABE)
