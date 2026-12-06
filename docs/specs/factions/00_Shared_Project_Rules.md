# 00 — SHARED PROJECT RULES FOR ALL MINECOLONIES SUBAGENT PROMPTS

This file is the canonical copy of the rules every subagent in this project follows. Each numbered prompt (01–08) repeats the rules in full so it can be sent on its own. If a prompt and this file ever disagree on a rule, this file wins.

---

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
