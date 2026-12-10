# Contributing

1. **Issue first.** Every change starts as an issue with a type (bug, crash, update, new mod, asset, chore), a priority (P0–P3) and a definition of done. P0s go before anything else; no new features while a P0 or P1 is open.
2. **One branch, one PR per issue.** Branch names: `type/short-description` (e.g. `fix/create-ponder-crash`).
3. **Conventional Commits:** `fix:`, `feat:`, `chore:`, `docs:`.
4. **PR body** says what changed, why, how it was tested, and how to roll it back (template provided).
5. **Merging:** only when all checks pass. Changes to the MC/loader version, worlds, publishing, unlicensed content, repo settings or anything that costs money need Scott's approval first.

## Instance changes

- Back up every file you will touch to `%USERPROFILE%\curseforge\backups\Arcanus Ex Machina\<date>_<reason>\` first. Keep the last 5 backups.
- Back up `saves/` before every launch with a new mod version.
- Mod updates: at most 5 per PR, libraries before dependents, read changelogs, then the smoke test below.

## Smoke test

1. Launch to main menu.
2. Load the test world.
3. Open the recipe viewer (EMI).
4. Check one item from each changed mod.
5. Play 10 minutes with no ERROR/Exception spam in `logs/latest.log`.

## Updating `pack/`

`pack/manifest.json` is generated from the instance's `minecraftinstance.json`. Don't copy the instance's `config/`, `defaultconfigs/` or `kubejs/` folders into the repo: they are the pack author's work and can hold local tokens. Run `python scripts/check_repo.py` before pushing.
