# ADR 0002: The modding harness (`mch`, agent definitions, skills)

- **Status:** Accepted
- **Date:** 2026-12-17
- **Decided by:** Scott's order ("develop a full modding harness for the agents and yourself to operate under and to
  employ best effective modding practices", project thread, 2026-12-17 21:21 UTC); built by `2-WC-HARN`.

## Context
ADR 0001 sets the hierarchy. A harness turns its rules, and this project's modding rules, into commands that fail
loudly. The project's own record says where agents lose the most time: of 100 failed CI runs up to 2026-12-09, 12
were Java that did not compile and 77 failed in the GameTest step, 30 of those from three known flaky tests
(`CLAUDE.md`, "Building and testing"), and the cloud sandbox cannot compile because it cannot reach NeoForge's Maven.
Rules such as "never invent MineColonies names", "no Mixins or reflection without Scott", "never hand-edit generated
files" were enforced only by agents remembering them.

## Options considered
1. **Port PBIB's harness and add modding checks** (chosen): stdlib Python, offline, runs in every session and in CI.
2. Port PBIB's harness only: the hierarchy works, the modding failures above stay.
3. A programmatic orchestrator on the Claude Agent SDK: PBIB ADR 0015 rejected it because it needs an API key (a
   cost and an account decision); the same holds here.

## Decision
Option 1.

**Core, ported from PBIB `src/pbip/harness/` (commit 38ff19b) into `tools/mcharness/`**, run as
`python3 tools/mch.py <command>`: `env`, `id-check`, `next-id`, `brief-new`, `brief-check`, `plan-check`,
`swarm-init`, `swarm-status`, `swarm-close`, `findings-check`, `aggregate`, `scope-snapshot`, `scope-check`,
`ledger-start`, `ledger-end`, `ledger-amend`, `ledger-check`. Behaviour as in PBIB ADRs 0015 and 0016 (swarm plans
with roles and fetch budgets, briefs with seven sections, findings JSONL with independent verification, ledger with
a lock and union merge, scope snapshots). Plans may name an `agent_type` that fits the worker's role.

**Modding checks (new, built by `3-AA-HARN-MODCHK`, `-APICHK`, `-CIRISK`; reports in `ops/research/2-WC-HARN/`):**

| Command | What it enforces |
| --- | --- |
| `preflight <modid>\|all` | CurseMaven and NeoForge pins unchanged; `mod_version` format; `mod_id` matches folder and toml; no `.jar`; no Mixin outside the allowlist (D-T1, D-R1); no new reflection; every resource JSON parses without duplicate keys; resource names follow the ResourceLocation rule; literal translation keys exist in `en_us.json`; the version is named in the addon docs |
| `api-check <modid>\|all` | every `com.minecolonies` import resolves in the source at tag `v1.21.1-1.1.1420` (cloned with `--fetch` into `.mc-cache/`); member names checked as a heuristic; ldtteam imports reported as unchecked unless a source is given |
| `api-cite <Class> [member]` | prints the file and line at the pinned tag, for citing in docs |
| `java-risk` | before a push: stale callers of removed, renamed or re-typed methods in `src/main`, `src/test` and `src/gametest`, removed classes and fields still used, own-package imports with no file, `package` vs path, unbalanced brackets; a text heuristic, not javac |
| `ci-triage <run>\|--pr N\|--branch B\|--log F` | classifies a red run (javac error with file:line, JUnit, GameTest, data check, no log) through `gh api` REST, and marks known flaky tests with the rule "say so in the PR, re-run once, never skip" |

On this branch: `preflight all` 0 FAIL, 2 WARN (two addons' docs do not name their current version); `api-check all`
0 FAIL over 1,048 MineColonies imports in four addons. A planted import of a class that does not exist is caught.

**Agent definitions (`.claude/agents/`, no `hooks` frontmatter):** `mc-research-lead`, `mc-researcher`, `mc-verifier`
(ported), and the charter's sub-agent roles: `mc-mod-developer` (Sonnet, fixer), `mc-reviewer` (Sonnet),
`mc-qa-analyst` (Haiku), `mc-ground-truth` (Haiku), `mc-asset-artist` (Haiku), `mc-pack-maintainer` (Sonnet,
plans only), `mc-release-manager` (Haiku, never publishes).

**Skills (`.claude/skills/`):** `mc-mod-change` (the modding workflow: ground truth, implement, pre-push checks, CI
triage, PR), `mc-swarm` (ported swarm procedure), `mc-crash-triage` (the charter's crash workflow).

**CI:** `.github/workflows/harness.yml` runs the harness tests, `preflight all` and `ledger-check` on PRs that touch
`tools/`, `ops/`, `.claude/` or `mods-src/`.

**Guard hook:** `.claude/hooks/mc_swarm_guard.py`, wired in `.claude/settings.json`, ported unchanged. It does not run
in cloud project threads (PBIB ADR 0016 amendment 2, citing Claude Code Docs, "Let Claude coordinate ongoing work
with Projects", https://code.claude.com/docs/en/claude-projects.md, retrieved 2026-12-17 by that project; this
thread's environment shows `CLAUDE_CODE_PROJECTS_SESSION=1`). It is a no-op without an active swarm marker, so on the
PC it costs one short Python start per Read, Write, Edit or fetch call. In cloud threads `scope-check` and
`aggregate --strict` are the after-the-fact checks.

## Consequences
- Threads run the three pre-push checks before pushing Java; reviewers and developers are told to in their
  definitions. They catch only what text matching can: a pass does not prove the code compiles.
- A new Mixin or reflection use fails `preflight` until the allowlist is changed in a PR that cites Scott's decision.
- `ci-triage` found that `toolsandplanting` failed again on run 48444620367 (head dda999d) after PR 192's fix, so
  it stays on the known-flaky list with that note (report `3-AA-HARN-CIRISK.md`). I cannot confirm whether it still
  fails today; only one run after the merge was read.
- Not built: a Structurize, BlockUI or Domum source check matching the CurseForge pins (no git tag is known for those
  file IDs, and CurseMaven is not reachable from the sandbox); a compile in the sandbox; a ledger feed into the KPI
  dashboard.

## Sources
- PBIB repository (commit 38ff19b, read 2026-12-17): ADR 0015 and 0016, `src/pbip/harness/`, `.claude/`.
- NeoForge Docs 1.21.1, "Resource Locations", https://docs.neoforged.net/docs/1.21.1/misc/resourcelocation
  (retrieved 2026-12-17): valid characters for namespaces and paths.
- NeoForge Docs 1.21.1, "Game Tests", https://docs.neoforged.net/docs/1.21.1/misc/gametest (retrieved 2026-12-17).
- NeoForge Docs 1.21.1, "Data Generation", https://docs.neoforged.net/docs/1.21.1/resources/ (retrieved 2026-12-17).
- `git ls-remote https://github.com/ldtteam/minecolonies refs/tags/v1.21.1-1.1.1420` answered eb1f788 (2026-12-17).
