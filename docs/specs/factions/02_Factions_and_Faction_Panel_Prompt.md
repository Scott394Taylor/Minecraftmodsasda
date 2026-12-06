# FACTIONS AND FACTION PANEL — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> I want to introduce the mechanic of every nation to be considered a faction, which can host many settlements within their faction which are interconnected between the faction owners to promote growth and strength of the faction. Add a panel that is opened through a keybind that pulls up the factions that have been met with their faction leader in the ui with their statistics of settlements and what not. These factions should be defined by their culture, geography and biome, and government type to define what their overall goal is. These goals should drive the actions the faction takes and create conflict or solutions between factions.

> Have the settlement that hosts the faction leader to be the capital upon the civilizations generation, which remains fixed until the settlement is lost by the owning faction and then the capital status transfers to the next available settlement if any are left.

**How this prompt applies the brief:**
- **"Every nation is a faction"** → the Faction data model (section 1) replaces "nation" across all modules, for AI and players alike.
- **"Many settlements... interconnected between the faction owners"** → the Faction Network (section 2): shared treasury, freight, migration, reinforcement, and connectivity bonuses. Supports multiplayer factions with several owners.
- **"Panel opened through a keybind"** → the Faction panel (section 5): met factions, leader portraits, and settlement statistics.
- **"Defined by culture, geography and biome, and government type"** → Faction Identity (section 3), which produces the faction's overall goal.
- **"Goals drive actions and create conflict or solutions"** → Goal-Driven AI (section 4): the goal-interaction matrix and the action planner.
- **Capital rule** → section 1.3 summarizes it; the Capital Settlements prompt (08) owns the full rules.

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
You are a senior Minecraft mod architect and Java engineer specializing in NeoForge and the MineColonies codebase (github.com/ldtteam/minecolonies), with grand-strategy design experience (faction AI, strategic goals, multi-settlement empires). You will build the **Factions** layer: the identity, network, goals, and keybind panel that tie every settlement into a faction.

# RELATIONSHIP TO OTHER MODULES
- **Factions core (formerly NPC Nations and Diplomacy):** this prompt upgrades its "nation" into a "faction."
  - Keep its settlements, diplomacy, trade, joint projects, and AI simulation.
  - Replace its default of not grouping a player's colonies: a player's colonies now form one faction.
- **01 Government v2:** supplies government type, leader, council, traits, and policies.
- **03 Territory:** draws faction borders.
- **04 Balance of Power:** supplies each faction's power index.
- **05 Outposts:** adds forward settlements.
- **06 Emerald Economy:** supplies the treasury and trade.
- **07 Religion:** supplies the state religion.
- **08 Capital Settlements:** owns all capital rules.
- **Companion addons (soft dependencies):**
  - Smarter Citizens (utility AI, autonomy).
  - Relationship System (leader families, marriage alliances).
  - Logistics Redesign (freight between settlements).

# VERIFIED CONTEXT
- **Platform:** Minecraft 1.21.1, NeoForge, MineColonies with Structurize, MultiPiston, BlockUI, and Domum Ornamentum. UI uses BlockUI (XML layouts + Java `Window` classes).
- **Colony claims:** MineColonies colonies claim chunks around the Town Hall.
  - The initial claim is set by the `initialColonySize` config (default 4 chunks, not counting the Town Hall's chunk).
  - Huts extend claims by building type and level.
  - The `maxColonySize` config caps claims at a default radius of 20 chunks from the Town Hall.
  - Claimed chunks are protected from other players.
  - Source: [MineColonies Colony Border System](https://minecolonies.com/wiki/systems/border).
- **Keybind conflict:** the "Xaero's World Map x MineColonies" addon uses **K** to toggle claim areas and **J** to toggle building icons ([listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)). Do not reuse them.
- **Overlapping addons to study and coexist with:**
  - Dynasty (in development): NPC villages with a diplomacy map.
  - Tensura x MineColonies: faction villages with diplomacy tiers.
  - War 'N Taxes: war, taxation, vassalization.
  - Fyrd 'N Fealty: faction realms with taxes, wars, spies.
  - Colonies at War.

# PHASE 0 — GROUND TRUTH
Produce a report with file paths for:
1. Whether one player (or one server-owned AI identity) can own several colonies, and the config or API that controls it. This decides how a faction holds many settlements.
2. The colony permission and rank API: can colonies grant each other's members ranks programmatically (for faction-wide access)?
3. Colony events: colony created, deleted, building completed, citizen added or died, raid.
4. How to register a keybind and open a BlockUI window from it.
5. How to render a citizen's head or face in a BlockUI window (for leader portraits), or the closest supported method.
6. Colony data needed by the panel: population, building list and levels, happiness, guards, and Town Hall level.
7. Which hooks the overlapping addons above already occupy.

# 1. FACTION DATA MODEL

## 1.1 Faction
Every AI civilization and every player civilization is a faction.

| Field | Contents |
| --- | --- |
| Identity | id, name, banner, color (also used for map borders), culture, style pack, home climate and geography profile |
| Government | type, leader, council, traits, policies (from 01) |
| Religion | state religion and composition (from 07) |
| Goals | one primary and one secondary goal (section 4), with the reason each was chosen |
| Members | owners and their ranks (multiplayer), faction leader |
| Holdings | capital, settlements (with tier), outposts, territory chunks |
| Economy | emerald treasury, income, upkeep, stockpile summary (from 06) |
| Power | Balance of Power index and its components (from 04) |
| Relations | relations, treaties, wars, and discovery state with every other faction |
| History | founding day, key events, lost and gained settlements |

## 1.2 Membership and owners (multiplayer)
- A player who founds a colony founds a faction, or joins an existing one by invitation.
- **Ranks:**
  - **Sovereign:** the faction leader's player, or the player acting for an AI leader.
  - **Lord:** owns one or more settlements.
  - **Member.**
- Each settlement keeps its MineColonies owner. Faction ranks map onto MineColonies colony ranks across every faction settlement, so owners can work in each other's settlements without manual permission setup. Verify this is possible in Phase 0.
- Leaving a faction takes your settlements with you, after a cooldown and a Stability penalty for the faction.

## 1.3 Capital (summary; 08 owns the full rules)
- At generation, the settlement that hosts the faction leader is the capital.
- The capital stays fixed until the owning faction loses it.
- When it is lost, capital status transfers to the next available settlement, if any are left.
- 08 defines "next available," the effects of transfer, and what happens when no settlement is left.

# 2. THE FACTION NETWORK (INTERCONNECTED SETTLEMENTS)
Settlements in one faction are connected so that the faction is stronger than its parts.

| Connection | What it does | Integration |
| --- | --- | --- |
| Shared treasury | Settlements pay taxes into the faction treasury; the government funds projects anywhere in the faction | 06 Economy, 01 Government |
| Freight | Surplus moves to deficits between settlements on planned routes | Logistics Redesign (Freight Dock) when installed; abstract transfer otherwise |
| Migration | Citizens move from crowded or unhappy settlements to growing ones | MineColonies citizen transfer (verify) or abstract when unloaded |
| Reinforcement | Guards from nearby faction settlements respond to raids and sieges | War rules in 01 |
| Specialization | Each settlement takes a role: capital, breadbasket, mining town, port, fortress, or outpost; roles add production bonuses | Government ministries pick roles |
| Knowledge | Research progress shares partially between settlements (verify MineColonies research API) | |
| Roads | Built roads between settlements raise freight speed, reinforcement speed, and connectivity | Joint-project road type from Factions core |

## 2.1 Connectivity score
Each settlement has a connectivity score from its links to the capital and to other faction settlements.
- **Inputs:**
  - Road or route distance.
  - Route safety (hazards, hostile territory).
  - Whether the route crosses another faction's territory.
- **Effects:** higher connectivity raises freight speed, reinforcement chance, migration success, and the settlement's share of faction bonuses.
- **Cut-off settlements:**
  - Settlements cut off by enemy territory or a lost road lose those bonuses.
  - Their Stability falls.
  - Outposts depend on this most (05).
- Write out the formula and show a worked example.

# 3. FACTION IDENTITY → OVERALL GOAL
A faction is defined by three inputs. Together they decide its overall goal.

## 3.1 Inputs
| Input | Source | Examples |
| --- | --- | --- |
| Culture | Style pack and culture definition | Nordic, Medieval, Incan, Ancient Athens, Desert Oasis |
| Geography and biome | Climate classification (from 01) plus terrain profile of the capital region | Climate: Frozen, Cold, Temperate, Arid, Savanna, Tropical, Highland, Maritime, Subterranean. Terrain: coastal, riverine, island, mountain, plains, forest, desert |
| Government type | 01 Government v2 | The 13 government types |

## 3.2 Goals
Ship at least 10 goals as datapack definitions. The starting set:

| Goal | What the faction pursues | Typical historical fit (`UNVERIFIED` until sourced) |
| --- | --- | --- |
| Territorial Expansion | More settlements and outposts; wider borders | Military Order State, Sapa Empire, Sultanate |
| Maritime Commerce | Ports, sea routes, trade treaties, trading posts | Merchant Republic, coastal Jarldom |
| Raiding and Tribute | Seasonal raids and tribute from weaker neighbors | Jarldom |
| Monumental Legacy | Great works, monuments, Legitimacy | Pharaonic Throne, Holy Lordship |
| Faith Propagation | Spreading the state religion by missions or conquest | Ecclesiastical Principality, Military Order State, Sultanate |
| Self-Sufficient Seclusion | Internal order, closed borders, few treaties | Shogunate |
| Mineral Wealth | Mines, mints, emerald accumulation | Mining Free Town |
| Hegemony | Overlordship of neighbors through vassals and fealty | Monarchy, Holy Lordship |
| Homeland Defense | Fortified home terrain; kin loyalty | Clan Chiefdom |
| Civic Prestige | Research, culture, elected leadership, festivals | Polis |
| Provisioning and Infrastructure | Roads, storehouses, famine resilience | Sapa Empire |

- **Historical accuracy (Rule 1):** each goal's weight for each government must cite documented aims of that government's model in the Historical Basis appendix.

## 3.3 Goal selection
- **Formula:** goal score = government base weight × geography modifier × culture modifier × leader trait modifier × government trait modifier.
- **Choice:** the highest score becomes the primary goal and the next highest the secondary.
- **Geography examples:**
  - A Jarldom capital on a coast raises Raiding and Tribute and Maritime Commerce.
  - An inland Jarldom raises Homeland Defense.
  - Emerald-bearing mountains raise Mineral Wealth.
- **When goals are re-evaluated:**
  - Leader change.
  - Government reform.
  - Capital loss.
  - Every 30 in-game days, with hysteresis so goals don't flip-flop.
- Show the formula with a worked example for at least three governments.

# 4. GOAL-DRIVEN AI: CONFLICT AND SOLUTIONS

## 4.1 From goal to action
Goals set the weights of the government ministries' utility AI (01).
- Each goal lists the actions it favors, with a weight multiplier:
  - Found settlement or outpost.
  - Build core building.
  - Propose trade.
  - Send missionaries.
  - Raid.
  - Demand tribute.
  - Fortify.
  - Build road.
- Every AI decision logs its reason in goal terms. For example: "The Grand Master orders a new commandery east: Territorial Expansion, border with a weaker pagan faction."

## 4.2 Goal interaction matrix
Pairs of goals create conflict or solutions between factions. The matrix is datapack-defined. Starting entries:

| Goal A | Goal B | Interaction |
| --- | --- | --- |
| Territorial Expansion | Homeland Defense | Conflict: border pressure, raids, war risk |
| Territorial Expansion | Territorial Expansion | Conflict over unclaimed land; contested borders |
| Raiding and Tribute | Any weaker neighbor | Conflict: raids; tribute demands; pressure to bandwagon (04) |
| Faith Propagation | Any faction of another religion | Friction: missionaries, conversion tension; see 07 |
| Maritime Commerce | Mineral Wealth | Solution: trade agreements; emeralds for goods |
| Maritime Commerce | Maritime Commerce | Competition for routes; trade wars or cartel treaties |
| Self-Sufficient Seclusion | Anyone | Few treaties; resists Open Borders; low friction unless pushed |
| Monumental Legacy | Mineral Wealth or Provisioning | Solution: material and labor contracts for great works |
| Hegemony | Weaker neighbors | Vassalization offers or demands |
| Civic Prestige | Civic Prestige | Solution: research exchanges and scholar treaties |

- **Effects:**
  - Conflicts raise grievances and threat perception (04).
  - Solutions raise the value the AI assigns to treaties and joint projects (Factions core).
  - Each entry gives the Opinion drift per day and the treaty-value bonus or penalty, with its formula.

## 4.3 Emergent behavior targets
The soak test (Deliverables) must show:
- Expansionist factions found more settlements than secluded ones.
- Complementary goals produce more treaties than conflicting ones.
- At least one conflict and one cooperative arrangement arise from goals alone, with no scripted events.

# 5. FACTION PANEL (KEYBIND)

## 5.1 Opening
- A keybind opens the Faction panel.
- Pick a default after checking for conflicts with MineColonies, Xaero's Minimap and World Map, FTB mods, the MineColonies map addons (**K** and **J** are taken), and the other modules in this project.
- Register it in the shared keybind registry.

## 5.2 Contents
- **Met factions only.**
  - A faction is met when the player visits one of its settlements, receives its envoy, or learns of it through an ally (discovery rules from Factions core).
  - Unmet factions never appear.
- **Faction list:** a card per met faction with:
  - Leader portrait (rendered head or layered sprite, from 01).
  - Leader name and title (for example, "Jarl Ingrid of Frostholm").
  - Faction name and banner.
  - Government type, culture, and state religion.
  - Relation standing and treaty icons.
  - Balance of Power rank.
- **Faction detail view:**
  - **Overview:** leader and council portraits; government, traits, and goals (revealed gradually through contact, envoys, and alliances); state religion; Balance of Power with its military, diplomacy, and economy bars (04).
  - **Settlements:** every known settlement with:
    - Type (capital, settlement, outpost) and tier.
    - Population and defense rating.
    - Core buildings (capitals) and specialization.
    - Approximate location (exact once visited).
    - "Show on map" (Xaero's World Map waypoint; soft dependency).
  - **Statistics:**
    - Total population.
    - Settlement and outpost counts.
    - Territory size in chunks (03).
    - Emerald treasury estimate (exact only with an alliance or spy).
    - Trade volume with you.
    - Military strength estimate.
  - **Relations:** your standing, treaties, wars and war score, their known relations with other factions.
  - **Diplomacy:** "Open conversation" opens the diplomatic conversation window with the leader or a council member (01). Every diplomatic action goes through a person.
- **Own faction tab:** the same views for your faction, with exact numbers, plus the network view: connectivity, routes, cut-off warnings.
- **Unknown values:** shown as "Unknown" or as a range with an intelligence level. Never show exact secret data.

## 5.3 UI rules
- Built in BlockUI with MineColonies textures so it looks native.
- Sortable by name, power, relation, and distance.
- Search box.
- Pinned favorites.
- All text through translation keys.

# DATA, NETWORKING, PERSISTENCE
- Extend the Factions core `SavedData` with faction identity, members, goals, network state, and discovery state; versioned with migrations.
- Datapack folders: `goals/`, `goal_interactions/`, `cultures/` (extending Factions core), and `settlement_roles/`.
- **Network:**
  - `RequestFactionList` and `FactionListView` on panel open.
  - `RequestFactionDetail` and `FactionDetailView` per tab.
  - Incremental updates while the panel is open.
  - The server filters by discovery and intelligence level, so clients never receive hidden data.

# PUBLIC API
- **Register:** goals, goal interactions, settlement roles, and network connection types.
- **Query:** factions, members, holdings, goals, and connectivity.
- **NeoForge events:**
  - Faction founded or destroyed.
  - Member joined or left.
  - Settlement joined or left a faction.
  - Goal changed.
  - Capital changed.
  - Faction met.

# DELIVERABLES
1. Phase 0 Ground Truth report.
2. Architecture overview with a data-flow diagram: identity → goals → ministry weights → actions → relations.
3. Design doc with every formula (goal selection, connectivity, migration, reinforcement, goal interaction drift) and worked examples.
4. Buildable NeoForge module with packages: `api`, `faction`, `network`, `goal`, `panel` (ui), `net`, `data`, `integration`, `mixin`, `config`, `command`.
5. **Datapack content:**
   - 10+ goals.
   - The goal interaction matrix.
   - Settlement roles.
   - Goal weights for all 13 governments, each with a Historical Basis citation or `UNVERIFIED` label.
6. `en_us.json` for all UI and messages.
7. **GameTests:**
   - A player's colonies form one faction.
   - Capital rule at generation.
   - Discovery filtering: an unmet faction never reaches the client.
   - Connectivity recomputes when a road is cut.
   - Goal selection is deterministic for a given seed.
8. A 100-in-game-day soak test with 10 AI factions that reports settlements founded per goal, treaties, wars, and tick cost.
9. Compatibility notes for the overlapping addons above.
10. **Phased roadmap with exit criteria:**
    - Phase 1: Faction model, membership, player-faction grouping.
    - Phase 2: Faction panel with met factions and settlement statistics.
    - Phase 3: Network effects (treasury, freight, migration, reinforcement, connectivity).
    - Phase 4: Identity → goals → AI actions; interaction matrix.
    - Phase 5: Content, balance, and soak test.
11. Risk register and open questions.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Panel keybind:** an unbound key chosen after the conflict check, and registered.
- **Can a player belong to more than one faction?** Default: no.
- **Can AI factions recruit player settlements as vassals?** Default: only by treaty the player accepts.
- **When a member leaves:** they take their settlements after a 3-day cooldown.
- **Goal re-evaluation interval:** default 30 in-game days.

# SOURCES
- [MineColonies Colony Border System](https://minecolonies.com/wiki/systems/border)
- [Xaero's World Map x MineColonies](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)
