# Agent hierarchy (tiers, IDs, briefs, ledger, escalation)

Adopted 2026-12-17 at Scott's request ("mirror what the PBIP project is doing with its agent hierarchy system",
project thread "Replicate agent hierarchy and build modding harness", 21:21 UTC). It is a copy of the system in
Scott's PBIB repository (directive 01 "Hierarchy, naming and model tiers" and "Operating rules"; ADRs 0001, 0009,
0015, 0016 there), adapted to this project. Decision record: `docs/adr/0001-agent-hierarchy.md`. The tooling that
checks these rules is the harness: `docs/adr/0002-modding-harness.md`, `python3 tools/mch.py`.

Scott's charter (`docs/claude/charter.md`) and `CLAUDE.md` still win wherever they say more. Nothing here widens
what an agent may do: the "Stop and ask Scott" list in `CLAUDE.md` binds every tier.

## 1. Tiers

| Tier | Role | Who it is in this project | Model | Spawned by |
| --- | --- | --- | --- | --- |
| 1 | Central Coordinator, `1-CC` | The project coordinator (the project chat). Talks to Scott, starts threads, owns priorities | The project's model | Scott |
| 2 | Workflow Coordinator, `2-WC-<DOMAIN>` | Each project thread. Owns one piece of work end to end, plans it, spawns and checks agents, opens the PR | The thread's model (set by the project; record it with `model_reason`) | `1-CC` |
| 3 | Active Agent, `3-AA-<DOMAIN>-<FUNCTION>` | A Sonnet sub-agent for a mid-size job: a focused code change, a review, a research lead | Sonnet 5.5 (`sonnet`) | Its WC |
| 4 | Working Agent, `4-WA-<DOMAIN>-<FUNCTION>-<nn>` | A Haiku sub-agent for a small, bounded job: a lookup, a grep sweep, a log scan, a source check, verification | Haiku 5.5 (`haiku`) | Its AA, or its WC in a flat swarm |

This is the same split as the project's standing rule on subagent swarms (Haiku for cheap, narrow jobs, Sonnet for
mid-size ones, the thread's own model for planning, integration and final decisions).

**Flat swarms.** Cloud project threads run with `CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH=1` (read from this thread's
environment on 2026-12-17): a sub-agent there has no Agent tool. So the thread (the WC) spawns every agent itself,
AAs and WAs alike; a WA directly under a WC is an accepted, recorded tier skip. `python3 tools/mch.py env` prints the
depth of the session you are in. Where nesting is on (Claude Code on the PC), an AA may spawn its own WAs.

**Caps.** At most 3 AAs per WC and 5 WAs per AA; in a flat swarm up to 15 WAs directly under the WC. Prefer fewer,
longer-lived agents: each new agent starts without context and costs tokens to brief.

## 2. IDs

`<tier>-<role>-<DOMAIN>[-<FUNCTION>][-<seq>]`. Domain and function codes are 2 to 6 uppercase letters; sequence
numbers are two digits and never reused under a parent. Examples: `1-CC`, `2-WC-OUTP`, `3-AA-OUTP-DEV`,
`4-WA-OUTP-GT-01`. An agent's ID prefixes the files it writes (`ops/briefs/<id>.md`, `ops/reports/<id>.md`,
`ops/research/<wc-id>/<id>.*`). `python3 tools/mch.py id-check <id> --parent <parent>` checks one;
`python3 tools/mch.py next-id --parent <wc> --function DEV` issues the next free one.

A thread started without an ID picks one from the tables below, says so in its first brief, and tells the
coordinator in its first reply.

### Domain codes

| Code | Scope |
| --- | --- |
| `HARN` | The agent hierarchy and harness (this file, `tools/mcharness/`, `.claude/agents/`, `.claude/skills/`) |
| `INFRA` | Repository, CI workflows, branch and PR hygiene |
| `PACK` | The CurseForge instances: mod updates, configs, installs, backups (`docs/claude/pc-instance.md`) |
| `QA` | Cross-addon testing, crash and log triage, flaky tests |
| `ASSET` | Textures, models, sounds, language files |
| `RLSE` | Versions, changelogs, release packaging (publishing anything outside the repo is Scott's call) |
| `KPI` | The agent KPI dashboard (`/mnt/project-files/kpi/`) |
| `TRADE`, `MINDS`, `RELS`, `NATION`, `FRT` | The addons `colonytrade`, `colonyminds`, `colonyrelations`, `colonynations`, `colonyfreight` |
| `GOV`, `FACT`, `TERR`, `POWER`, `OUTP`, `ECON`, `RELIG`, `CAP`, `LEDGER`, `OVHL` | Factions specs 01 to 10 inside `colonynations` |

A new domain is added by a line here in the same PR that first uses it.

### Function codes (common ones)

`DEV` code change, `REV` review, `GT` ground truth (verify names against pinned sources), `RES` research, `VER`
verification, `CI` CI triage, `QA` test or log analysis, `LANG` language files, `TEX` textures, `DOCS` docs,
`INSP` inspection sweep.

## 3. Briefs, reports, ledger

- **Brief before every spawn**, at `ops/briefs/<agent-id>.md`, with seven numbered sections: Agent ID and parent;
  Objective (an outcome); Inputs (by path, not pasted); Deliverable (path and an "Output format:"); Acceptance
  criteria (as checks); Budget (model, sub-agents, fetch cap and a "Stop point:"); Escalate if. `mch brief-new`
  scaffolds one, `mch brief-check` checks it. A WC writes its own brief at `ops/briefs/2-WC-<DOMAIN>.md` first.
- **Report at the end**, at `ops/reports/<agent-id>.md` (a WC) or the deliverable path in the brief (AAs and WAs,
  usually `ops/research/<wc-id>/<agent-id>.md`): result in one sentence, deliverable paths, checks run and their
  outcomes, open issues, anything not confirmed ("I cannot confirm this."). A WC's report may cover its children
  when it names each one, its task and its outcome.
- **Ledger row for every agent run** in `ops/agent_ledger.csv` (17 columns, the PBIB layout): `mch ledger-start`
  before the spawn, `mch ledger-end --total-tokens <n>` after, with the figure the Agent tool reports. Token figures
  are harness-reported and marked `estimated = true`. `mch ledger-check` validates the file; run it after every
  merge. The file merges by union (`.gitattributes`), which is safe for appends only.
- A parent checks a child's deliverable against the acceptance criteria before accepting it; a failing one goes
  back once with the exact failure, then is marked `returned` and worked around or escalated.

## 4. Escalation

- **WA to AA (or WC):** the task is ambiguous, a check fails that it cannot fix, an input is missing.
- **AA to WC:** a design decision outside its workstream, a dependency on another workstream, a second failed attempt.
- **WC to CC:** a change to shared files another thread owns, a cross-addon conflict, a budget overrun, anything
  that needs a new thread.
- **To Scott (and wait for a clear yes):** everything on the "Stop and ask Scott" list in `CLAUDE.md`. Threads may
  talk to Scott directly in their own thread (the platform works that way, as PBIB ADR 0009 also records); sub-agents
  never do.

## 5. Merging

Every change reaches `main` through a PR. Since 2026-12-17 a WC (a project thread) merges its own PR once every check
on the PR's head is green and GitHub reports it mergeable, as PBIB's WCs do (Scott's decision; `docs/adr/0003-merge-authority.md`).
It still waits for Scott when the PR touches anything on the "Stop and ask Scott" list in `CLAUDE.md`, when he asked
to review it, or when green came only from a re-run with no stated cause. Tier 3 and 4 agents never commit, push or
merge: the WC does. `1-CC` may merge too.

## 6. Usage budget

Use the lowest tier that can do the job; reuse a live agent before spawning a new one; pass context by path; batch
small jobs into one WA. Research swarms cost far more tokens than one agent, so one fact or a few searches gets no
swarm. The habits in project memory (`working-preferences.md`: no waking idle threads, fresh threads for new work,
small auto-loaded files, CI is the only compiler) still apply. The KPI dashboard can roll the ledger up by WC, tier
and model; wiring it to `ops/agent_ledger.csv` is a follow-up for the `KPI` domain.
