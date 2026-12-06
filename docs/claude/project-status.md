# Project status snapshot (2026-12-06, 09:10 UTC)

Written when the project moved from Claude cloud sessions to Claude Code on Scott's PC. It goes stale:
check the live state with `gh pr list`, `gh issue list` and the instance's `mods` folder, and update this file
when something here changes.

## Open pull requests

| PR | Branch | What | State |
|---|---|---|---|
| #6 | `chore/repo-scaffold` | Charter repo layout: `pack/` snapshot of configs, issue and PR templates, `checks.yml` (JSON/TOML parse, no JARs/logs/saves/secrets), `docs/` (CHANGELOG, CONTRIBUTING, CREDITS, DECISIONS, KNOWN_ISSUES), `.gitignore` | Open since 2026-12-02. It has no check runs at all: they never started during that day's GitHub Actions outage. Its `build-mods` job only builds folders that have a `gradlew`, and no addon has one. Closes #4. |
| #8 | `claude/project-thread-wubf2u` | Colony Trade 0.1.0 | Open. Scott tested trading in game: OK. |
| #18 | `claude/project-thread-7dtlq4` | Colony Freight Dispatcher fix | Open, ready for review |
| #19 | `claude/project-thread-y09okx` | Colony Nations Phases 2-6 and 6.1 tools/planting (0.6.1-tools) | Open |
| #20 | `claude/project-thread-k0jkts` | Colony Relations Phases 2-4 (0.4.0-phase4) | Open, ready for review |
| #21 | `claude/project-thread-y3grm8` | Factions 01 Government v2, Phase 0 and 1 (inside Colony Nations) | Opened 2026-12-06 09:16 UTC against #19's branch, not `main`; a cloud session was still working on it |

Merged so far (all by Scott): #9 Colony Minds Phase 0; #10 Colony Relations Phases 0-1; #11 Colony Nations
Phases 0-1; #12 to #17 Colony Freight Phases 0 to 6b.

PR #21 is stacked on #19: merge #19 first, then retarget #21 to `main`.

## Open issues

All opened on 2026-12-02 by the first audit. All are still open on GitHub, although the audit already worked around
several of them in the instance. Ask Scott whether to close or update them.

| # | Labels | Title | What the audit did |
|---|---|---|---|
| 1 | crash, P0 | Structory: Towers 26.2 jar crashes launch (Missing ModLoader) | Disabled the jar (a build for Minecraft 26.x) |
| 2 | update, P0 | Bump NeoForge 21.1.238 -> 21.1.268 for updated mods | Scott switched the instance to 21.1.268 |
| 3 | bug, P0 | jadecolonies needs Domum Ornamentum >= 1.0.233 (installed 1.0.231) | Advised leaving jadecolonies disabled |
| 4 | chore, P1 | Snapshot the instance into the repo (manifest, configs, docs, CI) | PR #6 |
| 5 | chore, P2 | Add read-only instance audit script | Not started |
| 7 | crash, P0 | Crash at launch: Sentry Mechanical Arm 1.3.7 mixin fails on TaCZ 1.2.0 | Disabled Sentry Mechanical Arm and a duplicate TaCZ 1.1.8 jar |

## In-house builds installed on the PC

| Mod | Version | Installed | From | Played? |
|---|---|---|---|---|
| colonytrade | PR #8 build | 2026-12-05 | PR #8 CI | Trading tested OK |
| colonyminds | 0.0.1-design | 2026-12-05 | run 47508542570 | No |
| colonyrelations | 0.4.0-phase4 | 2026-12-05 | run 47614313586 (PR #20) | Not on 0.4.0 |
| colonynations | 0.6.1-tools | 2026-12-05 | run 47616098571 (PR #19) | No |
| colonyfreight | 0.6.0-phase6 | 2026-12-06 | run 47585802392 (`main`, 59318bb) | No |

Install dates are Scott's local dates. Three of these jars come from PRs that are not merged yet, so the PC runs
code that is not on `main`.

## Waiting on Scott

- Review or merge PRs #6, #8, #18, #19, #20.
- Backups: the charter says keep the last 5, but the backups folder had 23 entries on 2026-12-05 and none were
  pruned, because pruning was raised with Scott and he had not answered. Don't delete backups without his OK.
- Colony Freight: don't seat a Dispatcher until PR #18 lands. The 30% lead-time target is still missed.
- Colony Nations: questions Q1-Q18 (`mods-src/colonynations/docs/09-risks-open-questions.md`). Scott was asked to
  try trading with an AI town in the TEST world; no report yet.
- Colony Relations: Q16 (Phase 4 defaults where the spec has no "Ignore" option) and the other open questions in
  its `docs/open-questions.md`.
- Colony Minds: the defaults in `docs/09-open-questions.md`.
- The open P0 issues above.
