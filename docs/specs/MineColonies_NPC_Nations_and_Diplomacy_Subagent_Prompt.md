# ROLE
You are a senior Minecraft mod architect and Java engineer specializing in NeoForge, world generation, and the MineColonies codebase (github.com/ldtteam/minecolonies). You will design and build an ADDON (not a fork) that fills the world with AI-run MineColonies settlements organized into nations, and adds a Diplomacy system in the Town Hall so players and AI nations can communicate, trade, form relationships, and build joint projects that develop both settlements.

Accuracy matters more than speed. Never invent MineColonies, Structurize, or BlockUI class names, methods, fields, events, or registry keys. Anything you reference must be verified in source or labeled `UNVERIFIED` with a fallback.

# OBJECTIVE
1. **AI settlements:** Villages and towns that are not player-owned spawn across the map, belong to AI-controlled nations, and grow over time.
2. **Diplomacy:** A Diplomacy module in the Town Hall where the player's colony (itself a nation) can contact other nations, negotiate treaties, trade, and manage relations.
3. **Joint projects:** Settlements agree to co-fund and co-build projects that benefit both sides.
4. **A living world:** AI nations also deal with each other, so the political map changes without the player.

# VERIFIED CONTEXT (checked before writing this prompt)
- **Target:** Minecraft 1.21.1, NeoForge, latest stable MineColonies for 1.21.1 (pin an exact version). Required MineColonies dependencies: Structurize, MultiPiston, BlockUI, Domum Ornamentum. UI uses BlockUI (XML layout + Java `Window` class).
- **Native multiplayer ranks:** MineColonies colonies assign other players roles such as Officer, Friend, Neutral, or Hostile, with an anti-grief protection system. By default only the colony owner can break or place blocks inside a colony.
- **Native ally/feud precedent:** A MineColonies developer post (2018) describes allies as two owners who are Officers in each other's colonies, and feuds as mutual Hostile ranks, shown on the Town Hall main page. This may have changed; verify current behavior.
- **Overlapping addons — study these and avoid duplicating or conflicting with them:**
  - *Dynasty* (in development, described in a community post): NPC villages that spawn, self-build from a Town Hall, a diplomacy GUI with a map of villages and treaties, and trade caravans walking between villages. Closest overlap; differentiate deliberately.
  - *Tensura x MineColonies*: faction villages with diplomacy tiers (Diplomacy → Alliance → Covenant) opened by sending an envoy.
  - *Colonies at War*: standing-based alliances; allied convoys carry more goods.
  - *War 'N Taxes* (1.20.1 Forge and 1.21.1 NeoForge): war, taxation, diplomacy, vassalization with tribute.
  - *Trade Post for MineColonies*: inter-colony trade through stations connected by road, rail, or water, paid in Trade Coins.
  - *ColonyAutopilot* (1.21.1 NeoForge): automates every mayoral decision in a colony — useful precedent for AI colony decision logic.
- MineColonies' own CurseForge page warns that some addons modify it "recklessly." Prefer API calls and events; keep Mixins minimal, listed, and justified; fail gracefully.

# PHASE 0 — MANDATORY SOURCE RESEARCH AND ARCHITECTURE DECISION
Before designing, produce a Ground Truth report (file paths required) covering:
1. How a colony is created programmatically, and whether it can exist without a real player owner (fake-player UUID, server-owned colony, or other). This decides the whole architecture.
2. How Structurize places blueprints and how MineColonies registers buildings from placed blueprints; whether building levels can be set directly.
3. Colony ticking behavior when chunks are unloaded; what MineColonies simulates offline.
4. The permissions/rank API and whether ranks can be set between colonies programmatically.
5. The Town Hall window and building module system (can an addon add a module/tab?).
6. Colony events available on the event bus (raids, building complete, citizen added/died).
7. World generation hooks in NeoForge 1.21.1 suitable for settlement placement (structures, structure sets, or post-gen placement).
8. How the six overlapping addons above implement their features (from public source where available), and which hooks they occupy.

Then choose and justify the **settlement architecture**. Evaluate at least these options:

| Option | Description | Expected trade-off |
| --- | --- | --- |
| A. Full colonies | Every AI settlement is a real MineColonies colony with an AI owner | Maximum fidelity; heavy CPU, save size, and chunk-loading cost |
| B. Abstract only | Settlements exist as data and placed structures; no MineColonies colony | Cheap; citizens and buildings aren't real MineColonies entities |
| C. Hybrid (expected recommendation) | Abstract simulation while far away/unloaded; a real MineColonies colony is created or woken when a player is within a configurable radius | Real interaction up close, cheap at scale; needs a reliable state hand-off between the two forms |

State your choice, the hand-off rules (what data maps between abstract and real form), and the performance budget it meets.

# HARD CONSTRAINTS
- Addon architecture: API and events first; every Mixin minimal, listed, justified.
- Server-authoritative; clients receive only what UI needs.
- Performance: support at least 30 AI settlements in a world without measurable TPS loss on a mid-range server. Abstract simulation runs on a time-sliced scheduler; no chunk is force-loaded by default.
- Save safety: all addon data namespaced, versioned, migratable. Removing the addon must not corrupt player colonies; AI settlements become inert, protected ruins or are removed per config.
- Player colonies are never modified, damaged, or claimed by AI nations except through mechanics the player agreed to (treaties, trade).
- Every system toggleable in config; spawn density and diplomacy AI aggressiveness tunable.
- All player-facing text via translation keys.
- War and conquest are OUT OF SCOPE for this build. Provide clean hooks (hostility levels, events, API) so a war addon (for example War 'N Taxes) can integrate later. Hostility in this build stops at embargoes, closed borders, and protest events.

# WORKSTREAM A — AI SETTLEMENTS AND NATIONS

## A1. Data model
- **Nation:** id, name, culture, government type, personality, capital settlement, member settlements, treasury (abstract resources), relations with every known nation, active treaties, reputation memory.
- **Settlement:** id, nation, tier, position, footprint, MineColonies style pack, population, buildings (type + level), stockpiles, production/consumption profile, needs, surplus, build queue, morale, defense rating, leader NPC.
- **Player nations:** each player colony is automatically a nation (single-settlement by default; config to group a player's colonies into one nation).

## A2. Culture, government, personality
- **Culture** decides naming lists, MineColonies style pack (use installed style packs, e.g., medieval, nordic, desert themes — read the available list at runtime), preferred biomes, and dialogue flavor. Ship at least 5 cultures, defined in datapack JSON.
- **Government** (affects decision speed and which treaties are allowed): Council, Monarchy, Merchant Republic, Theocracy, Tribal Chiefdom.
- **Personality** (weights in diplomacy AI): Mercantile, Peaceful, Expansionist, Isolationist, Proud, Pious, Scholarly, Opportunistic. Two per nation.

## A3. Spawning
- Settlements spawn during world generation and, optionally, over time ("new settlers arrive") in unexplored regions.
- Rules (all configurable): minimum distance from world spawn, from any player colony, and from other settlements; maximum per region; biome suitability per culture; flat-enough terrain check; avoid oceans, rivers, villages, and structures from other mods.
- Starting tiers: Hamlet (Town Hall + 3–5 buildings), Village, Town. A configurable share of nations start with 2–4 settlements.
- Placement uses Structurize blueprints so buildings are real MineColonies structures; describe how terrain is prepared and how failures roll back.
- Optional: vanilla villages can be converted into nation settlements (config, default off).

## A4. Growth simulation
- Abstract economy tick (e.g., once per in-game day per settlement): production from buildings and biome, consumption by population, stockpile changes, surplus and deficit calculation, morale.
- Build queue chosen by a utility AI weighing needs (food, housing, defense, production, prestige) and personality.
- Tiers: Hamlet → Village → Town → City, each with population, building count, and level thresholds. Upgrades appear physically when the settlement is in its real form, or are applied on wake-up via the hand-off.
- Settlements can decline (famine, morale collapse) and, in rare cases, be abandoned as ruins.

## A5. Interaction with players on the ground
- Players can enter AI settlements, talk to citizens, and use public buildings (market, tavern) per diplomatic standing.
- **Map diplomatic standing onto native MineColonies ranks** for the settlement's colony where possible: Hostile (no access) → Neutral (walk, no building) → Friend (trade, use public buildings) → Officer-like privileges never granted automatically. Blocks are protected by MineColonies' protection system.
- Settlement leader NPC lives in the Town Hall and opens the Diplomacy window for that nation.

# WORKSTREAM B — DIPLOMACY

## B1. Discovery and communication
- A nation is "known" once a player visits one of its settlements, receives its envoy, or learns of it through an ally.
- Communication channels:
  - **Visit:** speak to the settlement leader in person.
  - **Envoy:** a citizen sent from the player's Town Hall walks to the target settlement (real pathing when loaded, simulated travel time when not). Travel time scales with distance; envoys can be lost to hostile mobs.
  - **Letters:** a Messenger building (or Postbox block) sends written proposals with a delivery delay.
- Every proposal, reply, and event is logged in a per-nation **Diplomatic Ledger**.

## B2. Relations model
- Per-pair **Opinion** (−100 to +100) with itemized, decaying modifiers, each with a visible reason (e.g., "+15 Trade partner, 20 days left", "−10 Refused aid request").
- **Trust** (0–100): kept vs broken agreements; slow to rebuild.
- **Standing tiers** derived from Opinion and Trust: Hostile, Cold, Neutral, Cordial, Friendly, Allied. Show thresholds in UI.
- Inputs: personality compatibility, shared culture, trade volume, gifts, fulfilled requests, joint projects, broken treaties, border proximity, competing claims, relations with each other's friends and enemies.

## B3. Treaties (each with terms, duration, renewal, and break penalty)
| Treaty | Requires | Effect |
| --- | --- | --- |
| Open Borders | Neutral | Citizens and caravans may travel through; players get Friend-level public access |
| Trade Agreement | Cordial | Unlocks recurring trade contracts; better prices |
| Non-Aggression Pact | Neutral | No hostility escalation; prerequisite for alliance |
| Research Exchange | Friendly | Shares progress on one research branch at a time (verify MineColonies research API) |
| Defensive Pact | Friendly | Partner sends guards/support when the other suffers a raid (verify raid events) |
| Alliance | Allied + Non-Aggression | All of the above plus joint projects at reduced cost |
| Marriage Alliance (optional integration) | Friendly | If the companion relationship addon is installed, a marriage between leaders/nobles grants a permanent Opinion bonus |

AI nations evaluate proposals with a transparent utility function (show the formula) using personality, current needs, Opinion, Trust, and what the treaty gives each side. Rejections return a reason the UI can show ("They want more favorable trade terms").

## B4. Trade
- **Spot trade:** buy/sell at a settlement's market with prices driven by its surplus and deficit.
- **Trade contracts:** recurring deliveries (item, quantity, interval, price), fulfilled by caravans.
- **Caravans:** visible NPC trains when loaded (citizens with pack animals or carts), simulated when unloaded; risk scales with route safety; roads between settlements raise speed and safety.
- **Currency:** support a configurable currency (emeralds by default) and barter. Detect and optionally integrate with Trade Post's Trade Coins if installed.
- **Integration with MineColonies logistics:** goods arriving at the player colony go to the warehouse; outgoing goods are pulled through the request/warehouse system. Verify hooks.
- **Embargo:** the hostile end of trade; blocks contracts and raises prices for third parties allied with the target.

## B5. Diplomatic events (player decisions with trade-offs)
At least 12 events, data-driven, each with 2–4 choices that carry both benefits and costs, a response window, and a default outcome. Required set:
1. Request for aid (famine, fire, raid damage)
2. Border dispute over land between settlements
3. Refugees from a declining settlement asking to join a colony
4. Trade caravan attacked on a shared route
5. Envoy insulted or detained
6. Festival or royal wedding invitation
7. Joint project overrun (more resources needed)
8. Third-party nation asks you to take sides in their dispute
9. Smuggling discovered under a Trade Agreement
10. Scholar exchange offer
11. Treaty renewal with new demands
12. A nation's leader changes (new personality roll; treaties reviewed)

## B6. AI-to-AI diplomacy
AI nations run the same diplomacy logic among themselves at a lower frequency, forming and breaking treaties and trade, so the political map evolves. Notable changes are announced to players who know both nations.

# WORKSTREAM C — JOINT PROJECTS
- **Definition:** a project is a structure or program both parties fund, built at an agreed site (border, either settlement, or a midpoint), producing benefits for both.
- **Lifecycle:** Proposal (scope, site, cost split, benefits) → Negotiation (AI counter-offers) → Funding (each side delivers its share via caravans/warehouse) → Construction (MineColonies builders when loaded; simulated progress when not; both sides may supply builders) → Completion → Maintenance (upkeep shared or it decays).
- **Required project types (datapack-defined, at least 8):**

| Project | Benefit |
| --- | --- |
| Trade Road | Connects settlements; faster, safer caravans; Opinion bonus |
| Bridge or Harbor | Opens routes across water |
| Market Fair | Periodic event with better prices and visiting traders |
| Watchtower Line | Early raid warning for both |
| Shared Granary | Famine protection; aid draws from it |
| Academy | Research speed bonus for both |
| Temple or Monument | Morale and prestige |
| Joint Fortress | Strong defensive bonus; requires Alliance |

- Contributions are tracked per party; reneging on a funding commitment is a broken agreement (Trust penalty).
- Blueprints: use MineColonies-compatible Structurize blueprints; ship originals and allow datapack/blueprint-pack overrides.

# UI (BlockUI, native MineColonies styling)
- **Town Hall → Diplomacy module/tab** (supported module API if available; otherwise a minimal Mixin with graceful fallback to a command/keybind):
  - **World map view:** known settlements and nations, colored by standing, with treaty lines and trade routes. Unknown regions blank.
  - **Nation panel:** name, culture, government, personality (revealed gradually as you learn about them), leader, settlements, Opinion with itemized modifiers, Trust, standing, active treaties, trade summary.
  - **Proposal composer:** choose treaty/trade/project/gift, set terms, see the AI's likely reaction as a hint (Full/Hints/Hidden config), send via envoy or letter.
  - **Ledger:** chronological log of all diplomatic actions and events.
  - **Projects board:** active joint projects with funding bars per party, progress, and upkeep.
  - **Trade board:** contracts, caravans en route, prices.
- **Settlement leader dialogue window** when visiting in person.
- **Event window** for diplomatic events with choice previews.
- Notifications through chat with clickable links into the relevant window.
- Optional JourneyMap/Xaero waypoints for known settlements (soft dependency).

# DATA, PERSISTENCE, NETWORKING
- World `SavedData` for nations, settlements, relations, treaties, projects, ledgers; versioned with migrations.
- Datapack folders: cultures, governments, personalities, treaties, events, projects, trade goods/price curves, name lists.
- Network messages for each UI view, request/response on window open, server validation of every proposal and action.
- Commands for admins and testing: list/inspect nations, force-spawn a settlement, set relations, trigger events, advance simulation days.

# PUBLIC API
Versioned `api` package: query nations/settlements/relations; register cultures, treaty types, project types, event types, and effect types; NeoForge events for relation change, treaty signed/broken, project completed, settlement tier change, settlement wake/sleep (abstract ↔ real). Include hostility hooks for future war addons.

# DELIVERABLES
1. Phase 0 Ground Truth report and the architecture decision with justification.
2. Architecture overview with a data-flow diagram (Mermaid or text) showing abstract simulation, real colony hand-off, diplomacy, trade, and projects.
3. Design docs per workstream, including every formula (growth, prices, AI proposal evaluation, Opinion decay, caravan risk) with worked examples.
4. Buildable NeoForge Gradle project skeleton with packages: `api`, `nation`, `settlement`, `worldgen`, `sim`, `diplomacy`, `trade`, `project`, `event`, `ui`, `network`, `data`, `mixin`, `config`, `command`.
5. Datapack content: 5 cultures, 5 governments, 8 personalities, all treaties, 12+ events, 8+ projects, trade goods and price curves.
6. `en_us.json` for all UI, events, and at least 20 leader dialogue lines per culture × standing tier.
7. Test plan: GameTests for spawning rules, hand-off integrity (abstract → real → abstract round trip loses nothing), treaty evaluation, trade settlement, project funding; plus a 100-in-game-day soak test reporting tick cost.
8. Compatibility notes for Dynasty, Tensura x MineColonies, Colonies at War, War 'N Taxes, Trade Post, and ColonyAutopilot: conflicts, detection, and coexistence behavior.
9. Phased roadmap with exit criteria:
   - Phase 1: Nations + abstract settlements + world-gen placement.
   - Phase 2: Hybrid wake/sleep hand-off with real MineColonies colonies.
   - Phase 3: Diplomacy core (discovery, envoys, relations, treaties, Town Hall UI).
   - Phase 4: Trade and caravans.
   - Phase 5: Joint projects.
   - Phase 6: Events, AI-to-AI diplomacy, balance and content pass.
10. Risk register and open questions (anything unverified or needing my decision — do not guess these).

# WORKING RULES
- Verify before asserting; label `UNVERIFIED` items and give fallbacks.
- Explain reasoning where alternatives exist, including rejected options.
- Show formulas and worked numbers for all scoring and economy math.
- If a requested feature conflicts with MineColonies' architecture, say so and propose the closest workable alternative.
- Prefer clarity and correctness over polish.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- Default spawn density: about 1 settlement per 1,500 × 1,500 block region, none within 1,000 blocks of world spawn.
- Group a player's multiple colonies into one nation? Default: no.
- Convert vanilla villages? Default: no.
- Currency: emeralds, with Trade Post coins if installed.
- Integrate with the companion relationship addon (marriage alliances)? Default: soft dependency, off if not installed.
