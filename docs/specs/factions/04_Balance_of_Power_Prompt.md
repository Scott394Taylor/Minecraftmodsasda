# BALANCE OF POWER — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> Each faction should have a calculated Balance of power that reflects the nations strength, diplomacy, and economics which influences how nations behave to each other. Depending on government type and the faction leaders and governments personal traits nations will respond to other nations' Balance of powers differently, which can create conflict or make factions more friendly to others.

**How this prompt applies the brief:**
- **"Calculated Balance of Power that reflects strength, diplomacy, and economics"** → the Power Index, with three pillars (section 1).
- **"Influences how nations behave to each other"** → perceived power and threat (section 2) feed every diplomatic and war decision.
- **"Depending on government type and the leader's and government's traits, nations respond differently"** → response strategies weighted by government and traits (section 3).
- **"Can create conflict or make factions more friendly"** → balancing coalitions, bandwagoning, opportunistic wars, and protective alliances (section 4).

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
You are a senior Minecraft mod engineer (NeoForge, MineColonies) and a game-AI designer grounded in international-relations theory. You will build the **Balance of Power (BoP)** system: a computed power index for every faction, the threat each faction perceives from others, and strategy responses that drive conflict and cooperation.

# RELATIONSHIP TO OTHER MODULES
- **Inputs:**
  - 01 Government v2: guards, war results, Stability, Legitimacy, Influence, traits.
  - 02 Factions: holdings, goals, connectivity.
  - 03 Territory: territory size, adjacency, proximity.
  - 05 Outposts: forward pressure.
  - 06 Economy: emerald treasury, income, production, trade.
  - 07 Religion: religious blocs.
  - Factions core: treaties and relations.
- **Outputs:**
  - Government ministries' utility AI: alliances, treaties, war declarations, armament.
  - The Faction panel (BoP bars and rank).
  - Diplomacy evaluation of proposals.

# VERIFIED CONTEXT (theory)
- **Walt's balance-of-threat theory** ([Balance of threat](https://en.wikipedia.org/wiki/Balance_of_threat)):
  - Stephen Walt proposed it in "Alliance Formation and the Balance of World Power" (*International Security*, 1985) and developed it in *The Origins of Alliances* (1987).
  - States judge threat by four criteria: aggregate strength or power, geographic proximity, offensive capability, and offensive or hostile intention. Aggregate power includes size, population, latent power, and economic capability.
  - States generally **balance** by allying against a perceived threat.
  - Very weak states are more likely to **bandwagon** with the rising threat.
- **`UNVERIFIED` (other IR literature):** confirm with sources before relying on these labels:
  - Buck-passing (letting others bear the cost of balancing), commonly attributed to John Mearsheimer.
  - Power-transition theory (rising challengers and declining leaders), commonly attributed to A. F. K. Organski.

# 1. POWER INDEX

## 1.1 Pillars
| Pillar | Inputs (each normalized 0–100 across all known factions) |
| --- | --- |
| **Military Strength** | Guards × equipment tier × training (skill); fortifications and walls; outposts; captured settlements; war record (recent victories and defeats); naval capacity |
| **Diplomacy** | Allies' power weighted by treaty strength (Alliance > Defensive Pact > Non-Aggression > Trade); Influence; Trust reputation (broken treaties lower it); vassals; marriage alliances (Relationship module); shared religion bloc (07) |
| **Economics** | Emerald treasury and income (06); production capacity; trade volume; population; territory and resource sites (03); connectivity of the faction network (02) |

- **Latent vs mobilized:**
  - Each pillar records a latent value (what the faction could field: population, wealth) and a mobilized value (what it fields now: guards, active alliances).
  - Walt's aggregate power uses both.

## 1.2 Composite
- **Formula:** BoP = w_m × Military + w_d × Diplomacy + w_e × Economics.
- **Weights:** defaults are 0.40, 0.25, and 0.35, configurable.
- **Output:** a 0–100 score per faction plus a world rank.
- **Trend:** each faction stores a 30-day history so trends (rising, stable, falling) are visible.
- Show a full worked example for two factions with different profiles (a trade republic versus a military order).

# 2. PERCEPTION AND THREAT

## 2.1 Perceived power (fog of war)
- **Estimates:** a faction sees others' power only as an estimate with an error band.
- **Intelligence level sets the band:**
  - No contact: ±40%.
  - Envoys: ±20%.
  - Trade agreement: ±15%.
  - Alliance or spy: ±5%.
- **Biased leaders:** traits skew estimates. Paranoid leaders overestimate rivals; Ambitious leaders underestimate them. State each bias size.

## 2.2 Threat score (Walt's four criteria)
Faction A's perceived threat from faction B:

| Component | Measured by |
| --- | --- |
| Aggregate power | B's perceived BoP relative to A's |
| Geographic proximity | Border adjacency from 03: shared border length, contested chunks, capital cost distance, outpost pressure |
| Offensive capability | B's mobilized military, siege capacity, and outposts near A's border |
| Hostile intention | B's goal (02) toward A's interests (for example, Territorial Expansion or Raiding); past aggression; broken treaties; ultimatums; religious friction (07) |

- **Formula:** Threat(A←B) = c1 × PowerRatio + c2 × Proximity + c3 × Offense + c4 × Intent.
- Write out how each term is normalized, and give a worked example where a strong but distant faction is less threatening than a weaker neighbor with expansionist intent.

# 3. RESPONSE STRATEGIES
Each faction picks a response toward every significant threat. The choice is weighted by government type, government traits, and leader traits.

| Strategy | What the faction does | Typical drivers |
| --- | --- | --- |
| **Balance** | Seeks alliances against the threat; arms up; signs Defensive Pacts | Most factions facing a strong, near, hostile threat; Cautious and Wise leaders |
| **Bandwagon** | Aligns with the threat: tribute, vassal treaty, favorable trade | Very weak factions (per Walt); Greedy or Cautious leaders with low BoP |
| **Buck-pass** (`UNVERIFIED` label) | Waits for a third faction to confront the threat; stays neutral | Isolationist governments; distant factions |
| **Opportunist** | Attacks or pressures a weakening or distracted neighbor | Ambitious or Cruel leaders; Expansionist trait; Raiding goal |
| **Hegemonic** | Uses superiority to demand vassalage or tribute from weaker neighbors | High-BoP factions with the Hegemony goal |
| **Seclusion** | Ignores the threat unless it is adjacent; fortifies | Shogunate (Closed Ports); Isolationist trait |
| **Accommodate** | Improves relations with a strong but non-hostile faction | Merchant Republic; Mercantile trait; low hostile intent |

## 3.1 Strategy weights
- Weight table: government type (13 rows) × strategy (7 columns), defined in datapack.
- **Historical accuracy (Rule 1):** each government's weights must cite documented foreign-policy behavior of its model, or be labeled `UNVERIFIED`. For example, a cite or label is needed for:
  - Venice's preference for commerce and hired armies.
  - The Teutonic Order's crusading expansion.
- **Modifiers:**
  - Government traits: Honor-bound cannot break a treaty to bandwagon; Militaristic favors Balance by arming and Opportunist.
  - Leader traits shift weights within bounds.
- **Hysteresis:** a faction keeps its chosen strategy for a minimum period unless the threat changes sharply.

# 4. EFFECTS: CONFLICT AND FRIENDSHIP
| BoP situation | Typical outcome |
| --- | --- |
| A runaway leader (BoP far above others) | Balancing coalition forms against it; more Defensive Pacts and Alliances among others |
| Two rising neighbors with expansionist goals | Rivalry; arms buildup; border disputes; higher war risk |
| A weak faction next to a strong hostile one | Bandwagoning through tribute or vassal treaty, or seeking a protector |
| A shared threat | Former rivals become friendlier: Opinion drift up, treaty value up |
| A declining former leader (`UNVERIFIED` power-transition label) | Higher war risk when a challenger approaches parity |

- **Feeds into:**
  - The war-declaration formula in 01 (the strength-gap term and opportunity term).
  - Treaty evaluation in Factions core (the value of allies against a common threat).
  - Daily Opinion drift.
  - Armament policy (guard targets).
- **Rule 9:** every strategy has costs:
  - Balancing costs upkeep.
  - Bandwagoning costs tribute and Legitimacy.
  - Opportunism risks coalitions against you.

# 5. UI
- **Faction panel (02):**
  - BoP score and world rank.
  - Three pillar bars with latent and mobilized values.
  - A 30-day trend arrow.
  - Error bands for foreign factions.
- **Own-faction view:** shows the threat list (which factions you perceive as threats and why, with the four components) and each faction's chosen strategy toward you, if known through intelligence.
- **World ranking screen:** all known factions sorted by BoP.

# DATA, NETWORKING, PERSISTENCE
- BoP snapshots per faction (daily) and pair-wise threat and strategy state, versioned.
- **Datapack:**
  - `bop_weights/` (pillar weights).
  - `threat_coefficients/`.
  - `strategy_weights/` (government × strategy).
  - `trait_modifiers/`.
- The server sends clients only estimates matching their intelligence level.

# PUBLIC API
- **Query:** BoP, pillars, threat between factions, chosen strategy.
- **Register:** pillar input providers (for example, another mod's military strength).
- **NeoForge events:**
  - BoP rank changed.
  - Threat threshold crossed.
  - Strategy changed.
  - Coalition formed.

# DELIVERABLES
1. Phase 0 report: which data sources exist in MineColonies (guards, equipment, research, happiness) and in the other modules, with file paths.
2. Design doc with every formula and worked examples:
   - Pillars.
   - Composite.
   - Perception error.
   - Threat.
   - Strategy choice.
   - Effect on war, treaty, and Opinion decisions.
3. Buildable NeoForge module with packages: `api`, `power`, `perception`, `threat`, `strategy`, `ui`, `net`, `data`, `config`, `command`.
4. Datapack: weights for all 13 governments with Historical Basis citations or `UNVERIFIED` labels.
5. **GameTests:**
   - Composite math.
   - Error bands narrow with intelligence.
   - A weak faction next to a strong hostile one chooses Bandwagon or seeks a protector.
   - Honor-bound factions never break treaties to change strategy.
6. **Soak test:** 200 in-game days, 10 factions. One faction is given a large economic head start. Report whether a balancing coalition forms against it, which strategies were chosen, wars, treaties, and tick cost.
7. Risk register and open questions.
8. **Phased roadmap with exit criteria:**
   - Phase 1: Power Index and UI bars.
   - Phase 2: Perception and threat.
   - Phase 3: Strategies wired into the government AI.
   - Phase 4: Balance and soak test.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Pillar weights:** 0.40 military, 0.25 diplomacy, 0.35 economics.
- **Should players see exact BoP for allies?** Default: yes, while an Alliance treaty is active.
- **Should the AI ever form coalitions against a player faction?** Default: yes, under the same rules as against AI factions.

# SOURCES
- [Balance of threat](https://en.wikipedia.org/wiki/Balance_of_threat)
- Walt, Stephen M. *The Origins of Alliances* (1987).
