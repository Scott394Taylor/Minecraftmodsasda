# Report: 2-WC-HARN (agent hierarchy and modding harness)

**Result:** PBIP's agent hierarchy is in force here (ADR 0001) and a modding harness runs under it (ADR 0002): PBIB's
harness core ported to `tools/mcharness/`, five new modding commands, ten agent definitions, three skills, a CI
workflow; 238 tests pass.

## Deliverables
- Hierarchy: `docs/claude/agent-hierarchy.md`, `docs/adr/0001-agent-hierarchy.md`, `ops/` (README, briefs, reports,
  research, `agent_ledger.csv`), pointer section in `CLAUDE.md`.
- Harness: `tools/mch.py`, `tools/mcharness/` (core from PBIB commit 38ff19b, renamed and re-pathed; plus
  `modcheck.py`, `apicheck.py`, `javarisk.py`, `citriage.py` and `data/`), `tools/tests/`,
  `.claude/agents/mc-*.md`, `.claude/skills/mc-mod-change/`, `mc-swarm/`, `mc-crash-triage/`,
  `.claude/hooks/mc_swarm_guard.py` with `.claude/settings.json`, `.github/workflows/harness.yml`,
  `docs/adr/0002-modding-harness.md`, `.gitignore`, `.gitattributes`.

## Agents run (swarm `2-WC-HARN-swarm-01`, flat, spawn depth 1)

| Agent | Model | Task | Tokens (Agent tool figure) | Outcome |
| --- | --- | --- | --- | --- |
| `3-AA-HARN-MODCHK` | Sonnet 5.5 | `mch preflight` | 93,783 | accepted |
| `3-AA-HARN-APICHK` | Sonnet 5.5 | `mch api-check`, `api-cite` | 96,389 | accepted |
| `3-AA-HARN-CIRISK` | Sonnet 5.5 | `mch java-risk`, `ci-triage` | 172,870 | accepted |

Sub-agent total 363,042 tokens (estimated). Their reports: `ops/research/2-WC-HARN/`. `scope-check`: every changed
path inside the swarm's scope. The guard hook did not run (cloud project thread), as `swarm-init` warned.

## Checks (2026-12-17, on this branch)
- `python3 -m pytest -q tools/tests`: 238 passed.
- `python3 tools/mch.py preflight all`: 0 FAIL, 2 WARN (`colonyfreight` 0.6.0-phase6 and `colonyminds` 0.0.2-design
  are not named in their docs).
- `python3 tools/mch.py api-check all --fetch`: 0 FAIL, 1,048 MineColonies imports resolved at v1.21.1-1.1.1420;
  211 ldtteam imports unchecked. A planted import of `com.minecolonies.api.colony.IColonyFrobnicator` FAILed as
  expected (reverted).
- `python3 tools/mch.py ledger-check`: no errors (1 WARN: `1-CC` has no row, by design).

## Open issues
- `toolsandplanting` failed on run 48444620367 (head dda999d) after PR 192's fix; `CLAUDE.md` and
  `docs/claude/ci-and-testing.md` still call it fixed. I cannot confirm whether it still fails now.
- Merge authority: put to Scott on a card; he chose "Let threads merge green PRs" (2026-12-17 22:00 UTC), recorded in ADR 0003, `CLAUDE.md` and `docs/claude/agent-hierarchy.md`. This thread merged PR 193 under it once CI was green.
- Not built: a source check for Structurize, BlockUI and Domum matching their CurseForge pins; feeding the ledger into
  the KPI dashboard; the guard hook in cloud threads (not possible there).
- `.gitignore` here holds only harness entries; PR 6 (repo scaffold) adds its own `.gitignore` and will need a merge.
