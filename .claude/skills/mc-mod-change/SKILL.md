---
name: mc-mod-change
description: The modding workflow for any change to an in-house addon under mods-src/ (Java, data JSON, lang, GameTests) - brief, ground truth against the pinned MineColonies source, implement, pre-push checks (java-risk, preflight, api-check), push, CI triage, PR. Use for every feature, fix or phase in colonynations, colonyfreight, colonyminds, colonyrelations or colonytrade.
when_to_use: A thread or agent is about to change code or data in mods-src/, or to push such a change, or CI failed on one.
---

# Changing an addon (the modding harness)

Commands run from the repository root as `python3 tools/mch.py <command>` (`mch` below). Each prints `OK`, `WARN`
or `FAIL` lines and exits 1 on a FAIL. Hierarchy and IDs: `docs/claude/agent-hierarchy.md`. Rules this follows:
`CLAUDE.md` ("How the addons are built", "Building and testing") and the addon's `.claude/rules/<modid>.md`.

## 0. Before you start
- Read `docs/claude/handoff.md` (and `docs/claude/handoff/colonynations.md` for Colony Nations), the addon's rules
  file and the spec phase you are building (`docs/specs/`). Read only the Factions note in `docs/claude/factions/` you
  are changing.
- Check what is open: `gh api "repos/Scott394Taylor/Minecraftmodsasda/pulls?state=open&per_page=50"`. Never edit files
  another open PR or thread is changing in the same addon without asking that thread (coordinator first).
- Write your brief `ops/briefs/2-WC-<DOMAIN>.md` and open your ledger row (`mch ledger-start`).

## 1. Ground truth before code
Every MineColonies, Structurize, BlockUI, Domum Ornamentum or NeoForge name you have not seen working in this addon
is checked before it is used:
- MineColonies: `mch api-cite <fully.qualified.Class> [member]` prints the file and line at the pinned tag
  `v1.21.1-1.1.1420` (first run `mch api-check <modid> --fetch` to clone it into `.mc-cache/`). Cite that path in the
  addon docs (ground truth file), as the addon docs already do.
- Many names at once: a flat swarm of `mc-ground-truth` Haiku workers (`.claude/skills/mc-swarm/SKILL.md`), one
  per package or feature, then a `mc-verifier`.
- Structurize, BlockUI, Domum, NeoForge: no source checkout matches the CurseForge pins here. Use a name only if this
  repository already uses it, or label it `UNVERIFIED` in the docs and the PR.
- A feature that seems to need a Mixin or reflection into MineColonies is a Scott decision. Stop and ask.

## 2. Implement
- One addon, one PR, one branch. Keep the change inside the phase. Bump `mod_version` in `gradle.properties`
  (`MAJOR.MINOR.PATCH-label`) when behaviour changes, and name the version in the addon docs.
- Generated content: edit the generator (`mods-src/<modid>/tools/textgen/`, `tools/l10n/`, `tools/blueprints/`,
  `tools/art/`), rerun it, commit both. Never hand-edit generated JSON or `en_us.json`. Run the generator's `--check`
  (the exact commands are in `.github/workflows/<modid>.yml`).
- Data-driven where it can be (JSON recipes, tags, loot tables). Data generation exists to avoid "the tedious and
  error-prone process of writing them by hand" (NeoForge docs, "Data Generation",
  https://docs.neoforged.net/docs/1.21.1/resources/, retrieved 2026-12-17).
- Logic that can break gets a JUnit test (`src/test`) or a GameTest (`src/gametest`). GameTests are "a way to run
  in-game unit tests" and run with `gradlew runGameTestServer` (NeoForge docs, "Game Tests",
  https://docs.neoforged.net/docs/1.21.1/misc/gametest, retrieved 2026-12-17); here they run in CI. Prefer tick or
  colony-day budgets over wall-clock limits: two of the three known flaky tests failed on wall-clock checks.
- Resource names: lowercase letters, digits, `_`, `.`, `-`, and `/` in paths (NeoForge docs, "Resource Locations",
  https://docs.neoforged.net/docs/1.21.1/misc/resourcelocation, retrieved 2026-12-17). `mch preflight` checks it.
- Delegate bounded parts to `mc-mod-developer` (Sonnet) fixers with disjoint `write_paths`; never two agents on one
  file. You (the WC) integrate, commit and push.

## 3. Pre-push checks (CI is the only compiler)
The cloud sandbox cannot reach NeoForge's Maven, so nothing compiles before CI; a failed run costs about 8 minutes
and a turn (CLAUDE.md). Before every push of Java:
1. `mch java-risk --modid <modid>`: stale callers of renamed or re-typed methods (also in `src/test` and
   `src/gametest`), removed classes and fields still used, own-package imports with no file, `package` vs path,
   unbalanced brackets. It is a text heuristic: a pass does not prove it compiles.
2. `mch api-check <modid>`: every `com.minecolonies` import resolves at the pinned tag; member names are a heuristic.
3. `mch preflight <modid>`: pins unchanged, version format, no jars, no new Mixin or reflection, JSON parses without
   duplicate keys, resource names, translation keys present, version named in the docs.
4. For a larger change, a `mc-reviewer` (Sonnet) reads the whole diff for what the scripts cannot see (types,
   generics, access, duplicate variables, records and switch patterns).
5. Re-read your own diff once more for imports and callers. Then commit (Conventional Commits with the addon scope,
   e.g. `feat(colonynations): ...`) and push the branch.

## 4. CI
- After a red run: `mch ci-triage <run-id>` (or `--pr N`, `--branch B`). It names the compile error with file:line,
  the failing JUnit or GameTest, or the data check, and marks the known flaky tests
  (`tools/mcharness/data/citriage/known_flaky.json`).
- A known flaky test failing alone on a change that does not touch its code: say so in the PR and re-run the failed
  job once (`gh api -X POST repos/{owner}/{repo}/actions/runs/{run_id}/rerun-failed-jobs`). Do not change unrelated
  code. Never skip or disable a test to get green.
- Fix one cause per push; re-run only what failed while fixing.

## 5. PR and hand-off
- PR body: what changed, why, how it was tested (the check lines and the CI run), how to roll it back, and save
  compatibility. Assign Scott. Once every check on the head is green and the PR is mergeable, the thread merges it
  (ADR 0003), unless it touches the "Stop and ask Scott" list or Scott asked to review it.
- Close your ledger rows (`mch ledger-end ... --total-tokens N`), write `ops/reports/<your-id>.md`, and update the
  addon's handoff and rules notes in the same PR (CLAUDE.md, "Keeping this current").
- Installing a build on Scott's PC follows `docs/claude/pc-instance.md` (backup first, `saves/` before launching a new
  mod version), through Remote Control; a `mc-pack-maintainer` can prepare the step list.
