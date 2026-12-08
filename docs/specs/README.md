# Specs

Scott's specs for the in-house addons, copied unchanged from his uploads so every session can read them.
The design docs each addon writes (`mods-src/<modid>/docs/`) record how a spec was built and every deviation.

| File | Addon | Received |
|---|---|---|
| `MineColonies_Relationship_System_Subagent_Prompt.md` | Colony Relations (`colonyrelations`) | 2026-12-05 |
| `MineColonies_NPC_Nations_and_Diplomacy_Subagent_Prompt.md` | Colony Nations (`colonynations`), now "Factions core" | 2026-12-05 |
| `MineColonies_Logistics_Redesign_Subagent_Prompt.md` | Colony Freight (`colonyfreight`) | 2026-12-05 |
| `factions/00_Shared_Project_Rules.md` | Rules shared by every spec; wins when a spec disagrees | 2026-12-06 |
| `factions/01` to `factions/08` | Factions modules, built inside `colonynations` in that order | 2026-12-06 |
| `factions/09_Unified_Book_UI_Prompt.md` | Realm Ledger: one book UI for every faction feature, plus the project-wide Single-Player Verification Audit rule; built inside `colonynations` (`docs/ledger/`). It refers to a spec 10 (Faction Settlement Overhaul) that has not been received | 2026-12-08 |

Colony Trade was built from a request in the project chat, and Colony Minds from the "Smarter Citizens" prompt
given in the chat; neither has a spec file here. `factions/00` names the three older files above in its module map.
