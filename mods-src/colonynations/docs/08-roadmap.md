# 08 Roadmap

| Phase | Scope | Exit criteria |
|---|---|---|
| **0** (this PR) | Ground truth, architecture decision, design docs, data, skeleton | Docs reviewed; CI builds the jar |
| **1** (this PR) | Nations, abstract settlements and simulation, world placement with the unexplored-land rule, founding real colonies, player nations, admin commands, save data | In-game checks 1-5 of the test plan pass on a copy of Scott's world |
| **1+** (this PR, 2026-12-06) | Player relations: 7 standings per town and player, culture conversations, material quests and tribute, town strength, town life (citizens move in, are fed, trained to strength); [10](10-player-relations.md) | Talk to a town, finish a quest, see the standing change; a visited town fills up to its population |
| **2** (PR, 2026-12-06) | Hybrid hand-off: apply abstract growth on wake (place/upgrade buildings, citizens toward the abstract count), `onRemoval` ruins/remove, relocation of blocked sites, GameTests | A settlement grows while unvisited and the colony shows it on the next visit; removal leaves no broken colony |
| **3** (PR, 2026-12-06; [12](12-phase-3.md)) | Diplomacy core: meeting nations, envoys, treaties, proposal composer, ledger, Town Hall Nations tab, network, native alliance mirroring | Sign and break each treaty in game; the AI's answers match the formulas |
| **4** (PR, 2026-12-06; [13](13-phase-4.md)) | Trade: markets per settlement, contracts, caravans to the warehouse, Trade Post coins | Buy and sell with prices from B4; a caravan arrives after the computed days |
| **5** (PR, 2026-12-06; [14](14-phase-5.md)) | Joint projects: funding, building, upkeep, benefits | Fund and finish a trade road; reneging costs trust |
| **6** (PR, 2026-12-06; [15](15-phase-6.md)) | Events, AI-to-AI diplomacy, leader changes, balance, in-game 100-day soak | 30+ settlements, no TPS loss, events fire at the configured rate |
| **6.1** (same PR, 2026-12-06; [16](16-tools-and-planting.md)) | Scott's request: AI town workers always carry their vanilla tools; AI towns plant what they need with the right building (fields laid out, seeded, seeds and saplings handed out) | A forester has an axe and a miner a pickaxe; an AI farmer plants its field |

Each phase is its own PR, built by CI, installed on Scott's PC only after a backup and his go-ahead.
