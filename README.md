# Arcanus Ex Machina (Scott's single-player build)

Personal, single-player maintenance of the **Arcanus Ex Machina** CurseForge modpack, plus any in-house mods and assets added on top.

| | |
|---|---|
| Base pack | Arcanus Ex Machina 0.9.5 (CurseForge) |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.238 (bump to >= 21.1.265 approved 2026-12-02, in progress) |
| Mods tracked | 390 CurseForge projects (see `pack/manifest.json`) |
| Played by | Scott, single player |

## Layout

- `pack/` – pack definition: `manifest.json` (CurseForge format, mods by project/file ID). The pack's configs, quests and KubeJS scripts are the pack author's work and stay in the instance.
- `mods-src/<modid>/` – in-house mods, one MDK project each
- `assets-src/` – editable sources for textures, models, sounds
- `docs/` – CONTRIBUTING, CHANGELOG, CREDITS, DECISIONS, KNOWN_ISSUES
- `scripts/` – repo checks and instance tooling
- `.github/` – issue/PR templates and CI

No mod JARs, logs, saves or launcher account files are ever committed; CI fails if one is.

## Health metrics

| Metric | Value |
|---|---|
| Crashes per 10 h of play | not yet measured (pack does not launch, see #1, #2, #3) |
| Launch time to main menu | not yet measured |
| Open issues (P0 / P1 / P2 / P3) | 3 / 1 / 1 / 0 |
| Median days to fix a P1 | n/a |
