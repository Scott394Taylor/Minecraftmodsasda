# ops: agent briefs, reports, research and the ledger

Rules: `docs/claude/agent-hierarchy.md`. Commands: `python3 tools/mch.py --help`.

- `briefs/<agent-id>.md`: the brief written before an agent is spawned (seven sections; `mch brief-check`).
  `briefs/<wc-id>-swarm-<nn>.json` is a swarm plan (`mch plan-check`), `<plan-id>.spawn.md` its spawn prompts.
- `reports/<agent-id>.md`: a Workflow Coordinator's end-of-work report.
- `research/<wc-id>/`: sub-agents' deliverables (reports, findings and verdicts JSONL, aggregated findings).
- `agent_ledger.csv`: one row per agent run (`mch ledger-start` / `ledger-end`; `mch ledger-check` validates it).
  Token totals are the Agent tool's figures, `estimated = true`.
