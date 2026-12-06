---
paths:
  - "mods-src/colonytrade/**"
  - ".github/workflows/colonytrade.yml"
---

# Colony Trade (`colonytrade`) notes, as of 2026-12-06

- Source: `mods-src/colonytrade`, package `com.aexm.colonytrade`, version 0.1.0. It is NOT on `main`: it lives on
  branch `claude/project-thread-wubf2u`, open as PR #8 (opened 2026-12-05). CI: `.github/workflows/colonytrade.yml`
  on that branch, artifact `colonytrade-jar`. Build only, no GameTests.
- Built from Scott's request in the project chat (no spec file): several colonies per player, trading between
  them through the Town Hall window.
- Features (all in PR #8): founding more colonies (`maxColoniesPerPlayer`, default 5), a Trade tab in the
  Town Hall (all-or-nothing warehouse-to-warehouse trades), passive supply routes with caravans, crafter huts that
  teach themselves recipes. Details and config keys: the mod's `README.md`.
- Scott's decisions: caravans travel 1 Minecraft day per 1000 blocks. For "any X" ingredients (e.g. any planks),
  use the option the colony warehouse holds most of. Self-taught recipes use only vanilla and MineColonies recipes.
- Design rule: no Mixins; public API, NeoForge events and BlockUI's loader only.
- On the PC: a PR #8 build was installed on 2026-12-05 and Scott tested trading (v1) in game: OK.
- Colony Freight's Freight Dock can receive caravan freight from companions over NeoForge IMC (method
  `freight_dock`), but Colony Trade has no IMC code for it yet (Colony Freight decision D21).
