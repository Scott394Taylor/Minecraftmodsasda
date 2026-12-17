# ADR 0001: Agent hierarchy, IDs, briefs and ledger (copied from PBIB)

- **Status:** Accepted
- **Date:** 2026-12-17
- **Decided by:** Scott ("I want this project to mirror what the PBIP project is doing with its agent hierarchy
  system to be replicated in this project", project thread, 2026-12-17 21:21 UTC); built by `2-WC-HARN`.

## Context
Work here runs as one project coordinator and many project threads, and since 2026-12-09 every thread fans out to
Haiku and Sonnet sub-agents (project memory, `working-preferences.md`). Who spawned which agent, why, at what cost
and with what result was not written down anywhere, so a later thread could not check a sub-agent's work or roll its
cost up. Scott's PBIP project (repository `Scott394Taylor/PBIB`) solved this with a four-tier hierarchy, lineage IDs,
written briefs and reports, and an agent ledger (PBIB directive 01, "Hierarchy, naming and model tiers" and
"Operating rules"; PBIB ADR 0001; ADR 0009 maps project threads to tier 2).

## Options considered
1. **Copy PBIB's system with its tooling**, mapped to this project (chosen).
2. Copy the prose only: no build cost, but PBIB's own record shows prose alone was not followed (its first research
   swarm skipped a tier, overran its fetch budget and typed ledger rows by hand; PBIB ADR 0015, "Context").
3. Keep the current informal habit: nothing to build; nothing to audit.

## Decision
Option 1, written out in `docs/claude/agent-hierarchy.md`:
- Tiers: `1-CC` the project coordinator; `2-WC-<DOMAIN>` each project thread; `3-AA-*` Sonnet 5.5 sub-agents;
  `4-WA-*` Haiku 5.5 sub-agents. Same ID grammar as PBIB; this project's domain codes (addons, Factions specs, PACK,
  QA, ASSET, RLSE, INFRA, HARN, KPI).
- Flat swarms in cloud threads (spawn depth 1, read from this thread's environment on 2026-12-17); caps 3 AAs per
  WC, 5 WAs per AA, up to 15 WAs directly under a WC in a flat swarm (PBIB ADR 0016).
- A brief before every spawn (`ops/briefs/`), a report after (`ops/reports/` or the brief's deliverable path), a row
  per run in `ops/agent_ledger.csv` with PBIB's 17 columns, so the KPI tooling of both projects can read it.
- Escalation one tier at a time; to Scott for everything on the `CLAUDE.md` approval list.

**Not copied:** PBIB ADR 0005 lets tier 2 merge its own PRs. Here Scott merges (except his standing Factions
permission), so merge authority stays as `CLAUDE.md` states it until Scott decides otherwise. PBIB's data-platform
rules (provenance on database rows, the `test` schema) have no counterpart here.

## Consequences
- Every thread writes a brief and ledger rows; a little overhead per spawn, in exchange for auditable work and cost
  by lineage.
- History before 2026-12-17 is not rewritten: earlier threads and their sub-agents have no IDs or ledger rows.
- The coordinator gives new threads an ID in their start note; a thread without one picks it from the domain table.

## Sources
- PBIB repository, `docs/directives/01-infrastructure-directive.md`, `docs/adr/0001-hierarchy-and-naming.md`,
  `docs/adr/0009-threads-are-workflow-coordinators.md`, `docs/adr/0015-agent-harness.md`,
  `docs/adr/0016-harness-upgrade-and-inspection.md` (commit 38ff19b, read 2026-12-17).
