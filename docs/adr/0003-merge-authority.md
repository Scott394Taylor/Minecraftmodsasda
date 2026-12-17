# ADR 0003: Threads merge their own green PRs

- **Status:** Accepted
- **Date:** 2026-12-17
- **Decided by:** Scott, on a decision card in the project thread "Replicate agent hierarchy and build modding
  harness" (2026-12-17 22:00 UTC): "Let threads merge green PRs", in answer to "Should threads merge their own green
  PRs, like PBIP's coordinators do?". Recorded by `2-WC-HARN`.

## Context
Until now Scott merged every addon PR himself, except the Factions specs, where he gave standing permission on
2026-12-06 to merge once every check is green. PBIB ADR 0005 lets its Workflow Coordinators merge. ADR 0001 left
this part of the PBIB system to Scott.

## Options considered
1. Keep Scott merging (recommended on the card, for the charter's stability-first rule).
2. Let threads merge green PRs, as PBIB does (chosen).

## Decision
- A Workflow Coordinator (a project thread) or `1-CC` merges its own PR when every check on the PR's head commit is
  green and GitHub reports it mergeable. It assigns `Scott394Taylor` first.
- It does not merge, and asks Scott, when the PR touches anything on the "Stop and ask Scott" list in `CLAUDE.md`
  (Minecraft or NeoForge version, worlds, publishing, unlicensed content, repository settings or secrets, money),
  when Scott asked to review it, or when green came only from a re-run with no stated cause.
- Active and Working Agents (tiers 3 and 4) never commit, push or merge.
- Every change still reaches `main` through a PR; no force-push or history rewrite of `main`.

## Consequences
- PRs stop waiting on Scott; he reviews through PR history and `ops/reports/`.
- A merging thread is accountable for its checks: it runs the harness's pre-push checks (ADR 0002) and reads its CI
  result before merging.
- Installing a build on the PC is unchanged (backup first, through Remote Control, `docs/claude/pc-instance.md`).

## Sources
- Scott's card answer above; PBIB `docs/adr/0005-merge-authority.md` (commit 38ff19b, read 2026-12-17).
