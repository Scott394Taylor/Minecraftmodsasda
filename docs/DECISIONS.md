# Decisions

## 2026-12-02 – Project scope
Arcanus Ex Machina is the project's pack; it is played single-player by Scott. No server pack is needed unless that changes.

## 2026-12-02 – Track mods by CurseForge manifest
`pack/manifest.json` lists every mod by CurseForge project and file ID instead of committing JARs, so each mod is downloaded from its official page and authors' distribution choices are respected.

## 2026-12-02 – Don't commit pack KubeJS textures
`kubejs/assets/**/*.png` (~29 MB) are the pack author's art. They stay in the instance and are excluded from the repo; scripts and data are tracked.

## 2026-12-02 – Disable Structory: Towers 26.2 v1.0.17
The jar is tagged for MC 26.x and NeoForge rejects it ("Missing ModLoader"), crashing on launch. Renamed to `.disabled` in the instance (backup kept) and marked `required: false` in the manifest until a 1.21.1 NeoForge build is chosen.

## 2026-12-02 – Bump NeoForge 21.1.238 → >= 21.1.265 (approved by Scott)
About 10 mods (curios, icarus, parcool, createaddition, aeronautics, simulated, offroad, extendedae) were updated past the pack's loader. Bumping the loader within 1.21.1 was chosen over rolling those mods back. Per versioning rules this is a MAJOR change for our build.

## 2026-12-07 – Keep the pack's configs and scripts out of the repo
Before the repository went public, `pack/config`, `pack/defaultconfigs` and `pack/kubejs` were removed from this branch. They are the Arcanus Ex Machina author's work (all rights reserved) and held two local web-editor tokens. Only `pack/manifest.json` (mods by CurseForge ID) stays. `.gitignore` now blocks those folders.
