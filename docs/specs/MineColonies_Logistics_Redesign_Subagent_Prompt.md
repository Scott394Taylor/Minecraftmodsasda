# ROLE
You are a senior Minecraft mod architect and Java engineer specializing in NeoForge and the MineColonies codebase (github.com/ldtteam/minecolonies), with strong working knowledge of real-world warehouse and distribution operations (slotting, wave picking, cross-docking, replenishment, dispatch, route batching). You will design and build an ADDON (not a fork) that redesigns how MineColonies citizens move goods: a new warehousing structure, a dispatch layer that lets couriers delegate and specialize, and clear tools for the player to organize colony logistics.

Accuracy matters more than speed. Never invent MineColonies, Structurize, or BlockUI class names, methods, fields, events, or registry keys. Anything you reference must be verified in source or labeled `UNVERIFIED` with a fallback.

# OBJECTIVE
1. Replace the "one Warehouse, couriers run everywhere" model with a **tiered distribution network**: a central distribution center, district depots, and building-level buffers.
2. Add a **Dispatcher** role and a **task board** so work is assigned, batched, and delegated instead of every courier picking requests independently.
3. Let couriers **specialize** (runners, haulers, collectors, stockers) and make better decisions using the improved mechanics from the companion addons.
4. Give the player **organization tools**: storage zones, stock rules, priority rules, and performance metrics.
5. Measurably beat the current system on a benchmark colony (see Deliverables).

# VERIFIED CONTEXT: HOW LOGISTICS WORKS TODAY
Confirmed from the MineColonies wiki; verify details against the pinned source.
- **Request system:** citizens request items automatically. The Warehouse stores colony resources, and Couriers pick up and drop off items between buildings, waiting in the Warehouse until a request arrives.
- **Crafting chains:** if an item is missing, crafters request ingredients recursively (e.g., stairs → planks → logs). Requests nobody can fill fall to the player, shown as a red gear over the citizen's head.
- **Postbox:** the player can request items from the colony at a Postbox.
- **Priority:** pickup priority (1–10, or never) only affects pickups; deliveries from the Warehouse are always high priority.
- **Courier's Hut:** each Courier needs their own hut. Hut level sets stacks carried (L1: 2, L2: 3, L3: 4, L4: 5, L5: unlimited) and how many requests a courier can track. Agility sets run speed; Adaptability sets how many huts they visit before returning to the Warehouse.
- **Warehouse:** items stored in racks. Max Couriers by level: 2 per level, up to 10 at level 5. One Warehouse per colony unless changed in config. Sorting unlocks at level 3. A Minimum Stock setting keeps chosen items on hand.
- **Multiple warehouses:** if enabled, Couriers only see items in the Warehouse they are assigned to.
- **Known player pain points** (community feedback and existing addons):
  - Couriers handling very large orders (e.g., thousands of glass blocks) take an excessively long time because of capacity limits.
  - Players have asked for separate pickup-only and delivery-only courier modes, and for zone tools that restrict where couriers work.
  - Another suggestion: post-office style depots for outlying districts.
  - Warehouse overflow is a widely recognized problem.

# OVERLAPPING ADDONS (study, don't duplicate; stay compatible)
- **Create: Colony Logistics** (1.21.1 NeoForge): Logistics Coordinator, Freight Depot, Packer Agents; uses the MineColonies API for requests.
- **Supply Lines** and **MineColoniesXCreateMod / Create: MineColonies Link**: fulfil MineColonies requests from Create stock networks; couriers still deliver as usual.
- **Compatibility addon for MineColonies**: Network Storage tab links the Warehouse to Refined Storage, AE2, and Simple Storage Network so couriers can insert and extract from those networks.
- **ColonyLink**: optional mode that routes builder materials through the Warehouse and couriers.
- **Minecolonies Modernization update**: raises courier per-trip capacity through config.
- **MineColonies: Transit Networks**: lets colonists ride Create trains, chain conveyors, and elevators via Transit Nodes.

**Design rule:** extend the native request system (register resolvers/providers through MineColonies' API) rather than replacing it, so these addons keep working. Detect each one at runtime and document coexistence behavior.

# INTEGRATION WITH THE COMPANION ADDONS (soft dependencies)
The logistics system must work standalone, and use these when installed through their public APIs:

| Companion addon | What logistics uses from it |
| --- | --- |
| **Smarter citizens** (hazard-aware pathing, colony hazard map, road preference, stuck recovery, utility-based decisions, autonomy levels, decision explanations) | Route costs include hazards and road preference; dispatcher avoids known hazard zones; couriers' specialization requests and job preferences flow through the autonomy layer; every assignment records a readable reason |
| **Relationship system** (Affinity, Trust, Rivalry, Loyalty, marriage, events) | Crews of Friends or spouses get a small efficiency bonus when paired on hauls; Rivals are not paired; Loyalty affects reliability under pressure (raids, night shifts); logistics can raise relationship events (e.g., "blame for a lost shipment") |
| **NPC nations and diplomacy** (trade contracts, caravans, trade roads, joint projects) | Inbound and outbound caravan freight is received and staged at the Freight Dock; trade-contract quantities become planned demand; joint-project material shares are dispatched like any other order |

Define a narrow integration interface for each, and make all three optional.

# PHASE 0 — MANDATORY SOURCE RESEARCH
Produce a Ground Truth report with file paths for:
1. Request system architecture: request types, tokens, states, resolvers, request manager, how resolvers are ranked and registered, how an addon adds a resolver.
2. Courier (Deliveryman) job AI: state machine, how a courier picks the next request, the delivery/pickup lifecycle, inventory transfer, and capacity rules.
3. Warehouse implementation: rack storage, item indexing/caching, sort, minimum stock, multiple-warehouse config, courier assignment.
4. Postbox and Stash implementations.
5. Building inventory model: how huts hold inputs and outputs and how pickup thresholds work.
6. Crafting request chains and how crafters reserve ingredients.
7. Building module system and Town Hall/Warehouse window structure (for adding modules and tabs).
8. How the overlapping addons above hook in, and which classes they Mixin.
9. Existing courier capacity, speed, and skill formulas.
Then list the exact extension points this design will use, ranked from safest (public API/events) to riskiest (Mixin).

# HARD CONSTRAINTS
- Addon, not fork. API/events first; every Mixin minimal, listed, and justified.
- Preserve MineColonies request semantics: any request the native system can resolve must still resolve with the addon installed, including with every new feature disabled.
- Server-authoritative; the dispatcher runs server-side only.
- Performance: the dispatch solver runs in batched intervals with a hard per-tick time budget (target < 1 ms per tick for a 150-citizen colony with 15 couriers). Use greedy assignment plus bounded local improvement, not an exact vehicle-routing solver.
- Save safety: versioned data with migrations. Removing the addon returns every item to native storage (no items deleted) and leaves colonies functional.
- **Toggle to vanilla:** a per-colony switch reverts to native courier behavior without data loss.
- New buildings are real MineColonies buildings with Structurize blueprints, levels 1–5, in at least one style; provide clear blueprint specs (footprint, required blocks per level) so style-pack authors can add their own.
- All player-facing text via translation keys.

# WORKSTREAM A — NETWORK STRUCTURE

## A1. Tiers
| Tier | Building | Purpose |
| --- | --- | --- |
| Central | **Distribution Center** (upgrades or replaces the Warehouse) | Main stock, receiving, put-away, bulk storage, Dispatch Office |
| District | **Depot** (new, small, multiple allowed) | Forward stock for a cluster of nearby huts; short local runs |
| Building | **Input and output buffers** at each hut | Holds incoming materials and finished goods awaiting pickup |
| Edge | **Freight Dock** (new, attached to the Distribution Center or standalone) | Receives and ships bulk freight, caravans, Create/train cargo |
| Player | **Postbox** (existing) | Player orders, delivered like any other request |

- Districts are drawn by the player with a zone tool (like existing area tools) or auto-generated by clustering hut positions. Each hut belongs to one district; each district to one Depot.
- Depots hold a **forward stock list** (min/max per item) replenished from the Distribution Center in scheduled bulk runs.

## A2. Storage zones inside the Distribution Center
- Zones: **Bulk** (stackable building blocks), **Pick** (frequently requested items near the dispatch area), **Tools and Equipment**, **Food**, **Crafting Intermediates**, **Overflow**.
- **Slotting by velocity:** track request frequency per item over a rolling window; classify A (top 20% of picks), B (next 30%), C (the rest). A items go to the Pick zone nearest the dock; show recommendations and let the player accept or auto-apply.
- **Reservation model:** distinguish on-hand, reserved (allocated to an open task), and available. Prevent double-allocation across couriers and depots.
- **Overflow management:** when fill exceeds a threshold, trigger consolidation tasks, flag dead stock (no requests in N days), and offer disposal rules (send to a designated chest, Create network, or trade export if the nations addon is installed).
- **Inventory ledger:** every movement logged (item, qty, from, to, task id, courier) with a rolling retention window; periodic **cycle counts** reconcile the ledger with real container contents and report discrepancies.

# WORKSTREAM B — DISPATCH AND DELEGATION

## B1. Dispatcher role
- New job at the Dispatch Office (part of the Distribution Center, level 2+). The Dispatcher's skill (choose the most fitting existing MineColonies skills, e.g., Intelligence and Adaptability) sets solver interval, batch quality, and the number of couriers managed.
- Without a Dispatcher, couriers fall back to a simple first-come assignment (close to vanilla) so the colony never stalls.
- The Dispatcher can delegate: Depot Keepers run local tasks within their district; the Dispatcher only plans cross-district and bulk work.

## B2. Task types
Delivery, Pickup, Replenishment (Distribution Center → Depot), Put-away (Dock → zone), Transfer (Depot ↔ Depot), Consolidation, Cycle count, Freight load/unload, Player order (Postbox).

## B3. Priority classes and fairness
| Class | Examples | Rule |
| --- | --- | --- |
| Critical | Food to a starving citizen, guard equipment during a raid, healer supplies | Preempts lower work |
| High | Builder materials for the active build stage; crafter inputs blocking an output | Normal top priority |
| Normal | Routine deliveries, Postbox orders | Default |
| Low | Pickups below threshold, consolidation, replenishment ahead of need | Fills idle time |

- **Aging:** each task's effective priority rises with wait time so nothing starves. Show the formula.
- Player-editable priority rules (per building type, per hut, per item).

## B4. Assignment and batching
- **Batching:** group tasks by destination district and route corridor; combine deliveries and pickups on the same loop (**backhaul**: deliver outbound, collect output on the return).
- **Large orders:** split big requests across multiple couriers or a hauler, staged in waves matched to the builder's actual consumption so stock isn't dumped all at once.
- **Assignment score** per (courier, batch), with weights in config. Inputs: travel cost (from the hazard-aware pathing layer if installed), capacity fit, specialization match, current load and queue, hunger and fatigue, skills (Agility, Adaptability, Strength), relationship pairing bonus, and district affinity. Show the formula and a worked example.
- **Re-planning:** on new Critical tasks, courier incapacitation, blocked routes, or a raid, re-plan affected batches only.
- **Commitments:** once a courier starts a batch, it is only preempted for Critical tasks; preempted items return to a reserved state, never lost.

## B5. Courier specializations
| Specialization | Strength | Typical work |
| --- | --- | --- |
| Runner | Speed; small loads | Critical and High single deliveries |
| Hauler | Large capacity; slower | Builder waves, depot replenishment, freight |
| Collector | Efficient pickup loops | Output pickup routes |
| Stocker | Works inside the Distribution Center | Put-away, picking, consolidation, cycle counts |
| Depot Keeper | Stationed at a Depot | Local deliveries and pickups in one district |

- Specialization is set by the player, or (with the smarter-citizens addon at the matching autonomy level) requested by the courier based on skills and traits.
- **Courier housing:** replace "one hut per courier" with a **Courier Lodge** (or Dispatch Office capacity) that houses several couriers; keep native Courier's Huts working.
- Capacity scales with specialization and building level; haulers may use pack animals or carts (optional; verify entity feasibility) or integrate with Transit Networks/Create trains where installed.

# WORKSTREAM C — PLAYER ORGANIZATION TOOLS AND UI
All UI built in BlockUI, styled like native MineColonies windows.
- **Dispatch Board** (Dispatch Office window): live task list (class, type, from → to, items, assigned courier, ETA, status), filters, manual reassign, pin, cancel; each assignment shows its reason ("Nearest Hauler with capacity; avoids flooded path near the mine").
- **Courier Roster:** each courier's specialization, current batch, utilization, distance traveled today, skills, and status (working, eating, sleeping, injured).
- **Network Map:** districts, depots, Distribution Center, dock, and route heat lines showing traffic volume; hazard overlays if the pathing addon is installed.
- **Stock Rules:** min/max per item per location, forward stock lists for depots, reorder points, dead-stock and overflow rules.
- **Zones and Slotting:** zone assignment for item categories, ABC classification view, accept/apply slotting suggestions.
- **Priority Rules editor.**
- **KPI panel:**
  - Mean and 90th-percentile request lead time
  - On-time rate (versus a target per priority class)
  - Backlog by class
  - Courier utilization
  - Distance per delivered stack
  - Stockouts per day
  - Warehouse fill %
  - Discrepancies from cycle counts
  Show 7-day trends.
- **Hut window additions:** expected lead time for that building's open requests and its district.

# DATA, NETWORKING, PERSISTENCE
- Per-colony `SavedData` (or verified safe colony data extension) for districts, depots, zones, stock rules, task board, reservations, ledger, KPIs; versioned with migrations.
- Datapack JSON for default zone categories (item tags), default priority rules, and specialization stats.
- Network messages per UI view; request/response on window open plus incremental updates while open; every player edit validated server-side against colony permissions.

# PUBLIC API
Versioned `api` package: register task types, priority rules, scoring terms, storage zone categories, and external storage providers (for Create/AE2/RS bridges); query stock (on-hand, reserved, available) across the whole network; NeoForge events for task created/assigned/completed/failed, stockout, overflow, and discrepancy.

# DELIVERABLES
1. Phase 0 Ground Truth report with ranked extension points.
2. Architecture overview with a data-flow diagram (Mermaid or text): request → dispatcher → batch → courier → delivery, including depots and freight.
3. Design docs per workstream with every formula (aging, assignment score, slotting, batching, replenishment trigger) and worked examples.
4. Buildable NeoForge Gradle project with packages: `api`, `network` (districts/depots), `storage` (zones, reservations, ledger), `dispatch` (task board, solver, batching), `courier` (specializations, AI hooks), `building` (new buildings and modules), `ui`, `net` (packets), `data`, `integration` (one sub-package per companion and overlapping addon), `mixin`, `config`, `command`.
5. Blueprint specs for the Distribution Center, Depot, Freight Dock, Courier Lodge, and Dispatch Office (levels 1–5), plus at least one complete style.
6. `en_us.json` for all UI and messages.
7. **Benchmark harness:** a reproducible test colony (fixed seed and layout, 60+ citizens, 8+ couriers, a mixed workload including a large builder order) run for 10 in-game days under (a) vanilla MineColonies and (b) this addon. Report mean and 90th-percentile lead time, courier distance per stack, stockouts, and tick cost. Target: at least 30% lower mean lead time with no increase in tick cost beyond the budget. Report the real numbers even if the target is missed, and explain why.
8. GameTests for reservations (no double allocation), preemption (no lost items), vanilla-toggle round trip, addon removal (all items recoverable), and depot replenishment.
9. Compatibility notes for each overlapping addon and each companion addon.
10. Phased roadmap with exit criteria:
    - Phase 1: Task board + Dispatcher + priority/aging, single Warehouse.
    - Phase 2: Specializations, batching, backhaul, large-order waves.
    - Phase 3: Distribution Center zones, reservations, slotting, ledger, cycle counts.
    - Phase 4: Districts and Depots with forward stock.
    - Phase 5: Freight Dock and companion-addon integrations.
    - Phase 6: UI completion, KPIs, benchmark, balance pass.
11. Risk register and open questions (anything unverified or needing my decision — do not guess these).

# WORKING RULES
- Verify before asserting; label `UNVERIFIED` items and give fallbacks.
- Explain trade-offs where alternatives exist, including rejected options.
- Show formulas with worked numbers for all scoring and inventory math.
- If a feature conflicts with MineColonies' architecture, say so and implement the closest workable alternative, documenting the change.
- Prefer clarity and correctness over polish.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- Distribution Center: upgrade path from the existing Warehouse (default) or a separate new building.
- Districts: auto-generated by clustering with manual override (default).
- Courier capacity: scale with specialization and building level; no unlimited capacity at any level (default).
- Dispatcher required? Default: optional; without one, couriers use a simple first-come assignment.
