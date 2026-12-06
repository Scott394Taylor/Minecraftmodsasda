# EMERALD ECONOMY AND CITIZEN TRADE — SUBAGENT PROMPT

# AUTHOR'S BRIEF (verbatim; every point is a requirement)
> I want to introduce Emeralds as the main form of currency between factions and should be treated as a key resource for governments and factions to consider. Add an economic function to the game where depending on government type, civilians can trade between each other or share resources using currencies or barter items.

**How this prompt applies the brief:**
- **"Emeralds as the main form of currency between factions"** → every inter-faction price, contract, tribute, ransom, and treaty payment settles in emeralds, or by barter where both sides allow it (section 1).
- **"A key resource for governments and factions to consider"** → emeralds drive the Treasury, upkeep, projects, and war (section 2), and emerald sources shape geography and conflict (section 2.3).
- **"Depending on government type, civilians can trade between each other or share resources using currencies or barter"** → each government has an internal exchange mode drawn from its historical model: coin market, barter and in-kind, or state redistribution (section 3). Citizen-level trade follows that mode (section 4).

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
You are a senior Minecraft mod engineer (NeoForge, MineColonies) and an economic-systems designer with economic-history grounding. You will build the **Emerald Economy**: emeralds as inter-faction currency and strategic resource, and a citizen-level economy whose exchange mode follows each government's historical model.

# RELATIONSHIP TO OTHER MODULES
- **01 Government v2:** the Treasury is held in emeralds. Policies (tax rate, rationing, open markets or protectionism) act through this module. The Mint (Mining Free Town) produces emerald coinage. Jizya and ransom are paid in emeralds.
- **Factions core:** spot trade, trade contracts, caravans, joint-project funding, and gifts all settle in emeralds. This replaces its earlier currency default.
- **02 Factions:** shared faction treasury and network freight.
- **04 Balance of Power:** the Economics pillar reads treasury, income, production, and trade.
- **05 Outposts:** founding costs and upkeep; Trading Post outposts.
- **07 Religion:** tithes, alms, and religious building costs flow through here.
- **08 Capitals:** Treasury, Mint, Grand Market, and other economic core buildings.
- **Logistics Redesign:** emeralds are stocked, reserved, and moved like other items.
- **Relationship System:** friends and family share and trade more readily.

# VERIFIED CONTEXT
- **Historical exchange modes** confirmed before writing this prompt (cite in the Historical Basis appendix):
  - **Inca (Sapa Empire):**
    - No internal markets or money.
    - Taxes were paid in labor (mit'a).
    - State storehouses (qollqa) redistributed food, cloth, and tools.
    - Sources: [Michigan Journal of Economics](https://sites.lsa.umich.edu/mje/2022/12/19/labor-and-power-in-the-incan-economy/); [Earle, "The Inca as a Nonmarket Economy"](https://www.academia.edu/885136).
  - **Old Kingdom Egypt (Pharaonic Throne):** state project workers were paid in provisions rather than coin ([Royal Ontario Museum](https://www.rom.on.ca/en/node/9047)).
  - **Classical Athens (Polis):** silver from the state's Laurion mines funded the fleet ([Livius](https://www.livius.org/articles/place/laurion/)).
  - **Kutná Hora (Mining Free Town):** a royal mint struck coinage from local silver (Government v2 sources).
- **Everything else in section 3 is `UNVERIFIED`** and must be confirmed before use.
- **Minecraft:** emeralds are the currency of vanilla villager trading. Confirm the current vanilla emerald ore generation rules (which biomes, which heights) for 1.21.1 before using them in the geography design.
- **MineColonies:** no native currency system was confirmed. Verify in Phase 0 whether MineColonies has any currency, market, or wage mechanic to integrate with or avoid conflicting with.

# PHASE 0 — GROUND TRUTH
1. MineColonies citizen inventories:
   - How items move between citizens.
   - Whether citizens can hold emeralds.
   - Whether MineColonies has any market, tavern trade, visitor-recruitment cost, or wage mechanic.
2. How the Warehouse and request system store and move emeralds, for the Logistics integration.
3. Vanilla emerald ore generation in 1.21.1 (biomes and heights) and villager trading rules.
4. Overlapping economy addons:
   - **Trade Post for MineColonies** (Trade Coins).
   - **War 'N Taxes** (colony treasury and taxation).
   - Any MineColonies currency addons.
   - Decide coexistence: detect each one and offer exchange rates or defer to it.
5. Where to read citizen happiness and add modifiers (purchasing power affects happiness).

# 1. EMERALDS BETWEEN FACTIONS
- **What settles in emeralds** between factions:
  - Spot prices.
  - Trade contracts.
  - Tribute.
  - Reparations.
  - Ransom.
  - Jizya (internal, Sultanate).
  - Gifts.
  - Joint-project shares.
  - Hiring mercenary companies.
  - Outpost charters.
- **Barter alternative:** two factions may barter goods for goods when both governments allow barter (section 3). Barter uses a shared valuation table in emerald-equivalent value.
- **Redistribution economies** (Sapa Empire) trade only state-to-state. Their citizens never trade with foreigners directly. This follows the documented absence of internal markets.
- **People are never priced or traded** (Rule 1). Ransom is a diplomatic payment, not a market listing.

# 2. EMERALDS AS A STRATEGIC RESOURCE

## 2.1 Treasury
- Each faction's Treasury (01) is an emerald balance plus a goods stockpile.
- **Player factions:** emeralds are physical items in the capital's Treasury building (08), which can be stolen or captured.
- **AI factions:** emeralds are an abstract ledger when not loaded, and physical when loaded.
- Write the hand-off rules between the two forms.

## 2.2 Sources and sinks
| Sources | Sinks |
| --- | --- |
| Mining emerald ore | Upkeep of guards, council, core buildings |
| Minting (Mining Free Town; section 2.4) | Wages in coin economies (section 3) |
| Taxes on citizens and settlements | Construction: core buildings, outposts, walls |
| Trade surplus; tariffs and tolls | Diplomacy: gifts, bribes, tribute paid |
| Tribute, reparations, ransom received | Hired companies (Merchant Republic) |
| Jizya (Sultanate) | Religious buildings, alms |
| Villager trading by players | Ransom paid |

- **Balance:** keep supply growth below sink growth in steady state, so emeralds stay valuable.
- **Measurement:** the soak test reports the total emerald supply and the average price level over time.
- Show the money-supply formula.

## 2.3 Geography
- Emerald deposits occur only where the game generates emerald ore. Verify where; it is expected to be mountainous terrain.
- **Emerald-rich regions** raise the Mineral Wealth goal weight (02) and become contested ground (03, 04).
- **Emerald-poor factions** must trade, raid, or conquer to stay solvent. This creates conflict and cooperation as the author intends.

## 2.4 Mint (Mining Free Town and any government whose model minted coin)
- The Mint converts mined ore into emerald coinage at a configurable rate. This gives ore-rich factions a second path to emeralds.
- **Labeled departure:** Minecraft has no silver. Emeralds stand in for the silver coinage of the historical model.

# 3. INTERNAL EXCHANGE MODE BY GOVERNMENT
Each government's internal economy follows its historical model (Rule 1).

| Government | Exchange mode | How citizens trade or share | Status |
| --- | --- | --- | --- |
| Sapa Empire | **State redistribution** | No internal market. Citizens owe labor turns; storehouses issue food, cloth, and tools by need; no wages | Verified |
| Pharaonic Throne | **Rations** | State workers paid in provisions; limited local barter of surplus (barter `UNVERIFIED`) | Rations verified |
| Polis | **Coin market** | Wages and market purchases in emeralds; state mines fund public works | Mine funding verified; coin market details `UNVERIFIED` |
| Mining Free Town | **Coin market** | Wages in minted coin; claims owe a royalty share | Mint verified; wages `UNVERIFIED` |
| Merchant Republic | **Coin market** | Strong market; state convoys; high trade volume | `UNVERIFIED` |
| Monarchy | **Mixed** | Coin markets in towns; labor and in-kind dues on estates | `UNVERIFIED` |
| Jarldom | **Barter and weighed silver** | Goods-for-goods; emeralds by weight | `UNVERIFIED` |
| Clan Chiefdom | **Barter and cattle wealth** | Goods-for-goods; cattle as the unit of value | `UNVERIFIED` |
| Holy Lordship | **Barter and tribute** | Goods-for-goods; tribute to lords | `UNVERIFIED` |
| Shogunate | **Mixed** | Taxes assessed in rice; coin in towns | `UNVERIFIED` |
| Ecclesiastical Principality | **Mixed** | Coin plus tithes in kind | `UNVERIFIED` |
| Military Order State | **Mixed** | Coin plus estate dues | `UNVERIFIED` |
| Sultanate | **Coin market** | Coin economy; jizya in coin | Jizya verified; coin market `UNVERIFIED` |

## 3.1 Mode rules
- **Coin market:**
  - Citizens earn wages in emeralds and buy goods at a Market building.
  - Prices follow local supply and demand.
  - Taxes come from wages and sales.
- **Barter:**
  - Citizens swap surplus goods directly, using a valuation table.
  - Exchange happens during leisure, at markets, or between friends (Relationship).
  - No wages; taxes are paid in kind.
- **Redistribution and rations:**
  - The state collects output into storehouses and issues goods by need and rank.
  - Citizens do not trade.
  - Happiness depends on storehouse adequacy.
- **Mixed:** both coin and in-kind channels exist, weighted by settlement type. Towns lean toward coin and rural estates toward in-kind dues.
- **Reform:** a government reform (01) can change the mode, with a transition period and a Stability cost.

# 4. CITIZEN-LEVEL TRADE AND SHARING
- **Market building:** a new hut with a Merchant worker, for coin and barter modes. It runs stalls, sets prices, and records transactions. It is built in the faction's style; capitals get the Grand Market core building (08).
- **What citizens trade:** surplus from their own production and personal needs:
  - Food variety.
  - Clothing.
  - Tools.
  - Luxury goods, which raise happiness.
- **Sharing:**
  - Family members and Close Friends share food and goods without payment (Relationship module).
  - Generous-trait citizens share more.
- **Price formula:** price = base value × (demand ÷ supply)^elasticity, clamped between a floor and a ceiling. Show it with a worked example.
- **Purchasing power and happiness:**
  - Citizens who can afford their needs gain happiness.
  - Citizens priced out lose it.
  - In redistribution economies, the equivalent is storehouse adequacy.
- **Taxes:** the tax rate policy (01) moves emeralds or goods into the Treasury. Higher taxes lower happiness.
- **Performance:**
  - Citizen trade resolves in batches during leisure periods.
  - Unloaded settlements are simulated in aggregate.

# 5. UI
- **Treasury window** (capital):
  - Balance.
  - Income and expense breakdown.
  - 30-day history.
  - Tax policy.
  - Mint output.
- **Market window:** stalls, prices and trends, recent trades, and exchange mode.
- **Faction panel (02) economy tab:**
  - Treasury estimate (exact for own faction and allies).
  - Income.
  - Trade with you.
  - Exchange mode.
- **Storehouse window** (redistribution and ration economies): stock, issue schedule, and adequacy.

# DATA, PERSISTENCE, NETWORKING
- Treasury ledgers, price histories, market state, and storehouse state, versioned.
- **Datapack:**
  - `exchange_modes/` (government → mode and rules).
  - `valuations/` (item → emerald-equivalent value).
  - `price_rules/`.
  - `tax_rules/`.
- Emerald transfers are always server-validated and logged in the ledger. No duplication paths: test them.

# PUBLIC API
- **Query:** treasury, prices, exchange mode, and trade volume.
- **Register:** valuations, exchange modes, and price modifiers.
- **Transfer:** a safe transfer method that checks balance and logs every move.
- **NeoForge events:**
  - Treasury changed.
  - Bankruptcy (treasury below zero with upkeep due).
  - Price spike.
  - Trade completed.

# DELIVERABLES
1. Phase 0 Ground Truth report, including the emerald ore facts and MineColonies citizen inventories.
2. Design doc with every formula and worked examples:
   - Price.
   - Money supply.
   - Tax.
   - Purchasing power.
   - Barter valuation.
   - Redistribution adequacy.
3. Buildable NeoForge module with packages: `api`, `currency`, `treasury`, `market`, `barter`, `redistribution`, `mint`, `ui`, `net`, `data`, `integration`, `config`, `command`.
4. Datapack: exchange modes for all 13 governments, each with a Historical Basis citation or `UNVERIFIED` label.
5. Market hut blueprints in at least three styles.
6. **GameTests:**
   - No emerald duplication across transfers, logout, and chunk unload.
   - The Sapa Empire never runs an internal market.
   - Barter valuation is symmetric.
   - Bankruptcy triggers its events.
7. **Soak test:** 200 in-game days. Report emerald supply, price level, treasury trends per government, and tick cost.
8. Compatibility notes: Trade Post, War 'N Taxes, vanilla villager trading.
9. **Phased roadmap with exit criteria:**
   - Phase 1: Treasury and inter-faction emerald settlement.
   - Phase 2: Exchange modes and the Market hut.
   - Phase 3: Citizen trade and sharing.
   - Phase 4: Mint, redistribution storehouses, taxes.
   - Phase 5: Balance and soak test.
10. Risk register and open questions.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- **Physical or abstract emeralds for player factions:** default physical, in the capital Treasury.
- **Trade Post coins:** if installed, offer a fixed exchange rate to emeralds rather than replacing them.
- **Can players sell to AI markets directly?** Default: yes at Friendly standing or better, at the AI market's prices.

# SOURCES
- [Labor and Power in the Incan Economy, Michigan Journal of Economics](https://sites.lsa.umich.edu/mje/2022/12/19/labor-and-power-in-the-incan-economy/)
- [Earle, The Inca as a Nonmarket Economy](https://www.academia.edu/885136)
- [Royal Ontario Museum on Egyptian labor](https://www.rom.on.ca/en/node/9047)
- [Laurion, Livius](https://www.livius.org/articles/place/laurion/)
- [Ius Regale Montanorum, Britannica](https://britannica.com/topic/Ius-Regale-Montanorum)
