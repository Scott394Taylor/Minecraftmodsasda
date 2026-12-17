"""The `mch` command line (ADR 0002): parser and command implementations.

`tools/mch.py` wires these to the command line. Every command prints
`FAIL ...` lines and exits 1 on a problem (a missing file or bad JSON is a FAIL line too, ICODE-19); `ledger-check`
and `swarm-init` also print `WARN` or `DRY RUN` lines.
"""
from __future__ import annotations

import json
import os
import re
import subprocess
from pathlib import Path

from mcharness import briefs, findings, ids, ledger, plan, swarm


def _root() -> Path:
    from mcharness.ledger import REPO_ROOT
    return REPO_ROOT


def known_ids(root: Path) -> list[str]:
    """Every ID already taken: ledger rows, brief files and plan workers, so a planned ID is never reissued (ICODE-23)."""
    import csv

    out: set[str] = set()
    led = root / "ops" / "agent_ledger.csv"
    if led.exists():
        with open(led, newline="", encoding="utf-8") as fh:
            out |= {r["agent_id"] for r in csv.DictReader(fh)}
    bdir = root / "ops" / "briefs"
    if bdir.exists():
        out |= {p.stem for p in bdir.glob("*.md") if ids_ok(p.stem)}
        for pf in bdir.glob("*.json"):
            try:
                out |= {w["agent_id"] for w in json.loads(pf.read_text(encoding="utf-8")).get("workers", [])}
            except (OSError, ValueError, KeyError, TypeError, AttributeError):
                continue
    return sorted(out)


def ids_ok(name: str) -> bool:
    try:
        ids.parse(name)
        return True
    except ValueError:
        return False


def _plans(files) -> list[dict]:
    return [plan.load(Path(f)) for f in files or []]


def add_parsers(hns) -> None:
    def a(parser, *flags, **kw):
        return parser.add_argument(*flags, **kw)

    x = hns.add_parser("id-check", help="validate agent IDs (and, with --parent, the reporting line)")
    a(x, "ids", nargs="+")
    a(x, "--parent")
    a(x, "--depth", type=int, help="the swarm's spawn depth: a WC spawning a WA directly is accepted below 2 (ADR 0002)")
    a(x, "--deviation", action="store_true", help="accept a tier skip as a documented deviation")
    hns.add_parser("env", help="show spawn depth, the spawn_depth to put in a plan, and the agent definitions")
    x = hns.add_parser("next-id", help="next free child ID under a WC (AA, or WA with --tier 4) or an AA (WA), from the ledger, "
                                       "briefs and plans")
    a(x, "--parent", required=True)
    a(x, "--function", default="", help="function code, e.g. FRT (required for an AA)")
    a(x, "--tier", type=int, choices=[3, 4], help="3 (default under a WC) or 4 (default under an AA; under a WC it is a flat swarm)")
    a(x, "--reserve", action="store_true", help="also create ops/briefs/<id>.md as a placeholder, so no one else takes the ID")
    x = hns.add_parser("brief-new", help="scaffold ops/briefs/<agent-id>.md (never overwrites, except a next-id reservation)")
    a(x, "--agent-id", "--target-id", dest="target_id", required=True)
    a(x, "--parent", required=True)
    a(x, "--title", required=True)
    a(x, "--objective", required=True)
    a(x, "--task-type", required=True)
    a(x, "--model")
    a(x, "--fetch-cap", type=int, default=None, help="required for --kind finding; use 0 for none")
    a(x, "--deviation", action="store_true", help="WC spawns a WA directly (flat swarm at spawn depth 1)")
    a(x, "--output", help="the agent's deliverable path (from the plan)")
    a(x, "--inputs", help="what it may use: files, prior findings, preferred sources")
    a(x, "--kind", choices=["finding", "verdict", "other"], default="finding")
    a(x, "--spawn-depth", type=int, help="the plan's spawn_depth; below 2 the agent has 0 sub-agents")
    a(x, "--write-path", action="append", help="a path the agent may edit besides its output (repeatable)")
    a(x, "--out", help="where to write the brief (default ops/briefs/<agent-id>.md)")
    x = hns.add_parser("brief-check", help="check briefs: seven sections with content, an Output format and a Stop point")
    a(x, "files", nargs="+")
    a(x, "--lenient", action="store_true", help="sections only (for briefs written before ADR 0002)")
    a(x, "--plan", help="swarm plan JSON: the brief's ID, parent, model, fetch cap and output must match its worker")
    x = hns.add_parser("plan-check", help="check a swarm plan JSON: IDs, roles, caps, sizing, fetch budget, spawn depth, schema")
    a(x, "file")
    x = hns.add_parser("findings-check", help="check findings (or verdicts) JSONL files")
    a(x, "files", nargs="+")
    a(x, "--kind", choices=["finding", "verdict"], default="finding")
    a(x, "--plan", help="swarm plan JSON whose schema the data points must follow")
    x = hns.add_parser("aggregate", help="merge findings and verdicts into a cited markdown report (+ .data.csv)")
    a(x, "--findings", nargs="+", required=True)
    a(x, "--verdicts", nargs="*")
    a(x, "--out", required=True)
    a(x, "--title", default="Aggregated findings")
    a(x, "--queue", help="write the verification queue (JSONL) here")
    a(x, "--queue-split", nargs="?", const=30, type=int, metavar="N",
      help="split the queue into <queue>.1.jsonl, .2.jsonl, ... of at most N findings (default 30), one verifier each")
    a(x, "--fail-on-gaps", action="store_true", help="with --strict: also exit 1 when any finding is a cannot_confirm gap")
    a(x, "--strict", action="store_true",
      help="exit 1 if any row is invalid, any finding is not verified, or verdicts were counted without --plan and --ledger")
    a(x, "--plan", nargs="*", help="swarm plan JSON(s): bind each file's rows to its worker; schema; fetch caps")
    a(x, "--ledger", help="count verdicts only from verifiers with a closed ledger row; report tokens per verified finding")
    a(x, "--ledger-since", metavar="ISO_TIME", help="with --ledger: only rows started at or after this time count")
    a(x, "--include-negative", action="store_true", help="keep refuted and quote_mismatch data points in the .data.csv")
    a(x, "--toollog", help="guard-hook fetch log (default .mc-swarm/toollog.jsonl when it exists)")
    x = hns.add_parser("scope-snapshot", help="before the first spawn: record the working tree so scope-check sees only the swarm's changes")
    a(x, "plan")
    a(x, "--root")
    x = hns.add_parser("scope-check", help="after a swarm: fail if git (ignored paths included) shows changes outside the plan's scope")
    a(x, "plan")
    a(x, "--since", help="scope snapshot (default .mc-swarm/<plan-id>.scope.json)")
    a(x, "--allow", nargs="*", help="extra path prefixes you changed yourself (e.g. tools/mcharness/)")
    a(x, "--root")
    x = hns.add_parser("ledger-start", help="append an open run row to ops/agent_ledger.csv (a checked brief must exist)")
    a(x, "--agent-id", "--target-id", dest="target_id", required=True)
    a(x, "--parent", required=True)
    a(x, "--model", required=True, help="haiku, sonnet, opus or a full model ID such as claude-haiku-5-5")
    a(x, "--model-reason", default="", help="why the model is not the tier default (tier 2-3 sonnet, tier 4 haiku)")
    a(x, "--brief", required=True, help="ops/briefs/<file>.md")
    a(x, "--task-type", required=True)
    a(x, "--gate")
    a(x, "--deviation", action="store_true", help="allow a tier skip (WC spawning a WA), noted in the report")
    a(x, "--lenient-brief", action="store_true", help="accept a brief written before ADR 0002 (sections only)")
    a(x, "--ledger-file", help="ledger path (default ops/agent_ledger.csv)")
    x = hns.add_parser("ledger-end", help="close the agent's open row with its outcome and token total")
    a(x, "--agent-id", "--target-id", dest="target_id", required=True)
    a(x, "--outcome", required=True, choices=["accepted", "returned", "escalated", "abandoned"])
    a(x, "--total-tokens", type=int)
    a(x, "--ledger-file")
    x = hns.add_parser("ledger-amend", help="correct a closed row's tokens, outcome or model_reason (under the lock)")
    a(x, "--agent-id", "--target-id", dest="target_id", required=True)
    a(x, "--attempt", type=int)
    a(x, "--total-tokens", type=int)
    a(x, "--outcome", choices=["accepted", "returned", "escalated", "abandoned"])
    a(x, "--model-reason")
    a(x, "--ledger-file")
    x = hns.add_parser("ledger-check", help="validate the whole ledger: header, IDs, tiers, parents, times, open rows, attempts, tokens")
    a(x, "file", nargs="?", help="ledger path (default ops/agent_ledger.csv)")
    a(x, "--max-open-minutes", type=float, default=120.0, help="warn about open rows older than this (default 120)")
    a(x, "--strict-warnings", action="store_true", help="exit 1 on warnings too")
    x = hns.add_parser("swarm-init", help="from a plan: briefs, ledger rows, spawn prompts, scope snapshot, guard marker (dry run without --write)")
    a(x, "plan")
    a(x, "--write", action="store_true")
    a(x, "--root")
    x = hns.add_parser("swarm-status", help="read-only table per worker: brief, ledger row, output, findings-check, tokens")
    a(x, "plan")
    a(x, "--root")
    x = hns.add_parser("swarm-close", help="fail while a ledger row is open or an output is missing; print the Agents run table; remove the marker")
    a(x, "plan")
    a(x, "--root")

    # Modding checks (ADR 0002): each module adds its own sub-commands and sets `mc_run` on them.
    import importlib
    for name in MOD_CHECK_MODULES:
        try:
            mod = importlib.import_module(f"mcharness.{name}")
        except ModuleNotFoundError as exc:
            if exc.name != f"mcharness.{name}":
                raise
            continue
        mod.register(hns)


MOD_CHECK_MODULES = ("modcheck", "apicheck", "javarisk", "citriage")


def run(args, log) -> int:
    if getattr(args, "mc_run", None):
        code = args.mc_run(args)
        log.info("mch %s exit=%s", args.harness_command, code)
        return code
    hc = args.harness_command

    def report(problems: list[str], ok: str) -> int:
        for m in problems:
            print(f"FAIL {m}")
        if not problems:
            print(ok)
        log.info("harness %s problems=%d", hc, len(problems))
        return 1 if problems else 0

    try:
        return _dispatch(args, log, hc, report)
    except KeyError as exc:
        return report([f"a required field or file entry is missing: {exc}"], "")
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:  # includes JSON, ID and ledger errors
        return report([f"{type(exc).__name__}: {exc}" if not isinstance(exc, (ids.AgentIdError, ledger.LedgerError,
                                                                               swarm.SwarmError)) else str(exc)], "")


def _dispatch(args, log, hc, report) -> int:
    root = Path(getattr(args, "root", None) or _root())
    if hc == "id-check":
        probs = []
        for i in args.ids:
            try:
                ids.parse(i)
            except ValueError as exc:
                probs.append(str(exc))
        if args.parent and not probs:
            for i in args.ids:
                probs += ids.check_parent(i, args.parent, depth=args.depth, deviation=args.deviation)
        return report(probs, f"ok: {len(args.ids)} id(s)")
    if hc == "env":
        raw = os.environ.get("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", "")
        n = plan.env_max_depth()
        agents = sorted(p.stem for p in (root / ".claude" / "agents").glob("*.md"))
        print(f"spawn depth variable: {raw or 'not set (Claude Code default: 3)'}")
        if n is None and not raw:
            print("nesting: on by default (3 layers); a flat swarm needs spawn_depth 1, a nested one up to spawn_depth 3")
            print("plan spawn_depth: 1 (flat, safe) or 3 (AAs spawn WAs; only if this session really allows it)")
        elif n is None:  # not an integer, or 0 (FREV-12): one answer for both
            print(f"nesting: unknown (the value {raw!r} is not a positive integer; I cannot confirm how Claude Code treats it); "
                  "plan with spawn_depth 1 (flat swarm)")
            print("plan spawn_depth: 1")
        elif n == 1:
            print("nesting: OFF - only this session can spawn; every worker's parent is the WC")
            print("plan spawn_depth: 1")
        else:
            print(f"nesting: on, up to {n} layers")
            print(f"plan spawn_depth: {n} at most (1 for a flat swarm)")
        print(f"agent definitions in repo: {', '.join(agents) or 'none'} (loaded only by sessions started after they exist)")
        if swarm.hooks_run_here():
            print("guard hook: expected to run (.claude/settings.json; swarm-close warns if it logged nothing)")
        else:
            print("guard hook: NOT RUN - cloud project thread (repository settings hooks do not run there); "
                  "caps are checked after the fact by aggregate --strict, writes by scope-check")
        return 0
    if hc == "next-id":
        taken = known_ids(root)
        cid = ids.next_child_id(args.parent, args.function, taken, args.tier)
        if args.reserve:
            ledger_lock = root / "ops" / "agent_ledger.csv"
            with ledger._locked(ledger_lock):
                taken = known_ids(root)  # re-read under the lock
                cid = ids.next_child_id(args.parent, args.function, taken, args.tier)
                path = root / "ops" / "briefs" / f"{cid}.md"
                with open(path, "x", encoding="utf-8") as fh:
                    fh.write(f"# RESERVED: {cid}\n\nReserved by `mch next-id --reserve`; `brief-new` replaces this file.\n")
            print(f"{cid} (reserved: {path.relative_to(root).as_posix()})")
        else:
            print(cid)
        return 0
    if hc == "brief-new":
        out = Path(args.out) if args.out else root / "ops" / "briefs" / f"{args.target_id}.md"
        if args.kind == "finding" and args.fetch_cap is None:
            return report(["--fetch-cap is required for --kind finding (use 0 if the agent may not fetch)"], "")
        if out.exists() and not out.read_text(encoding="utf-8", errors="replace").startswith("# RESERVED"):
            print(f"FAIL {out} exists; not overwritten")
            return 1
        text = briefs.scaffold(args.target_id, args.parent, args.title, args.objective, args.task_type, args.model,
                               args.fetch_cap or 0, args.deviation, args.output, args.inputs, args.kind,
                               args.spawn_depth, args.write_path)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text, encoding="utf-8")
        print(f"brief written to {out}; replace every TODO, then run `mch brief-check {out}`")
        return 0
    if hc == "brief-check":
        probs = []
        by_id = {w["agent_id"]: w for pl in _plans([args.plan] if args.plan else []) for w in pl["workers"]}
        for f in args.files:
            worker = by_id.get(Path(f).stem) if args.plan else None
            if args.plan and worker is None:
                probs.append(f"{f}: no worker {Path(f).stem} in the plan")
            probs += [f"{f}: {m}" for m in briefs.check_file(Path(f), strict=not args.lenient, worker=worker)]
        return report(probs, f"ok: {len(args.files)} brief(s)")
    if hc == "plan-check":
        pl = plan.load(Path(args.file))
        return report(plan.check(pl, plan.env_max_depth()), "ok: " + plan.summary(pl))
    if hc == "findings-check":
        schema = next((p["schema"] for p in _plans([args.plan] if args.plan else []) if "schema" in p), None)
        probs = []
        for f in args.files:
            probs += findings.check_file(Path(f), kind=args.kind, schema=schema)
        return report(probs, f"ok: {len(args.files)} file(s)")
    if hc == "aggregate":
        return _aggregate(args, log, root, report)
    if hc == "scope-snapshot":
        pl = plan.load(Path(args.plan))
        path = swarm.write_snapshot(root, pl["plan_id"])
        print(f"scope snapshot written to {path}")
        return 0
    if hc == "scope-check":
        probs, n = swarm.scope_check(root, Path(args.plan), Path(args.since) if args.since else None, args.allow)
        real = [p for p in probs if not p.startswith(("no scope snapshot", "HEAD moved"))]
        for p in probs:
            if p.startswith(("no scope snapshot", "HEAD moved")):
                print(f"WARN {p}")
        return report(real, f"ok: {n} changed path(s), all inside the swarm's scope")
    if hc == "ledger-start":
        path = Path(args.ledger_file) if args.ledger_file else ledger.LEDGER_PATH
        row = ledger.start(args.target_id, args.parent, args.model, args.brief, args.task_type, args.gate or "",
                           path=path, allow_tier_skip=args.deviation, model_reason=args.model_reason,
                           lenient_brief=args.lenient_brief)
        print(f"ledger: {row['agent_id']} attempt {row['attempt']} started {row['started_at']} ({row['model']})")
        if not ledger.parent_known(args.parent, path):
            print(f"WARN {args.parent} has no ledger row (WCs are logged late by design)")
        if ledger.model_needs_reason(int(row["tier"]), row["model"]) and not row["model_reason"]:
            print(f"WARN model {row['model']} is not the tier {row['tier']} default; give --model-reason")
        return 0
    if hc == "ledger-end":
        path = Path(args.ledger_file) if args.ledger_file else ledger.LEDGER_PATH
        row = ledger.end(args.target_id, args.outcome, args.total_tokens, path=path)
        print(f"ledger: {row['agent_id']} attempt {row['attempt']} {row['outcome']} {row['ended_at']}")
        for w in ledger.end_warnings(row):
            print(f"WARN {w}")
        return 0
    if hc == "ledger-amend":
        path = Path(args.ledger_file) if args.ledger_file else ledger.LEDGER_PATH
        old, new = ledger.amend(args.target_id, args.attempt, args.total_tokens, args.outcome, args.model_reason, path=path)
        for k in ("outcome", "total_tokens", "model_reason"):
            if old[k] != new[k]:
                print(f"ledger: {new['agent_id']} attempt {new['attempt']} {k}: {old[k]!r} -> {new[k]!r}")
        return 0
    if hc == "ledger-check":
        path = Path(args.file) if args.file else ledger.LEDGER_PATH
        errors, warnings = ledger.check(path, args.max_open_minutes)
        for w in warnings:
            print(f"WARN {w}")
        rc = report(errors, f"ok: {path} ({len(warnings)} warning(s))")
        return 1 if rc or (args.strict_warnings and warnings) else 0
    if hc == "swarm-init":
        actions, probs = swarm.init(Path(args.plan), root, write=args.write, max_depth=plan.env_max_depth())
        for line in actions:
            print(line)
        return report(probs, "ok: swarm-init " + ("wrote" if args.write else "dry run only"))
    if hc == "swarm-status":
        lines, _ = swarm.status_table(root, Path(args.plan))
        print("\n".join(lines))
        return 0
    if hc == "swarm-close":
        lines, probs = swarm.close(root, Path(args.plan))
        print("\n".join(lines))
        return report(probs, "ok: swarm closed")
    raise ValueError(hc)


def _aggregate(args, log, root: Path, report) -> int:
    plans = _plans(args.plan)
    spawned = findings.ledger_spawned(Path(args.ledger), args.ledger_since) if args.ledger else None
    bind = None
    caps: dict[str, int] = {}
    role_max = {"researcher": 0, "verifier": 0}
    schema = None
    for pl in plans:
        bind = (bind or {}) | plan.output_owners(pl)
        caps |= {w["agent_id"]: w["fetch_cap"] for w in pl.get("workers", []) if isinstance(w.get("fetch_cap"), int)}
        for role, v in plan.pools(pl).items():
            role_max[role] = max(role_max[role], v["max_cap"])
        schema = schema or pl.get("schema")
    toollog = Path(args.toollog) if args.toollog else root / swarm.ACTIVE_DIR / "toollog.jsonl"
    plan_ids = {pl["plan_id"] for pl in plans if pl.get("plan_id")} or None  # FREV-03: count only this plan's log lines
    agg = findings.aggregate([Path(f) for f in args.findings], [Path(f) for f in args.verdicts or []], spawned, bind,
                             schema, caps, role_max if plans else None, toollog, plan_ids)
    cost = findings.token_cost(agg, Path(args.ledger)) if args.ledger else None
    # render everything first, then write, so a bad path leaves no half-finished set of outputs
    out = Path(args.out)
    md = findings.render_markdown(agg, args.title, cost)
    data = findings.render_data_csv(agg, args.include_negative, schema)
    queue_rows = findings.verification_queue(agg)
    queue_files: list[tuple[Path, str]] = []
    if args.queue_split and not args.queue:
        return report(["--queue-split needs --queue <path> (the split files are named after it)"], "")
    stale: list[Path] = []
    if args.queue:
        q = Path(args.queue)
        if args.queue_split:
            # FREV-16: chunks of a larger earlier run (<stem>.<n>.jsonl) must not survive next to the new ones
            pat = re.compile(re.escape(q.stem) + r"\.\d+" + re.escape(q.suffix or ".jsonl") + "$")
            stale = [f for f in q.parent.iterdir() if pat.match(f.name)] if q.parent.is_dir() else []
            for i, chunk in enumerate(findings.split_queue(queue_rows, args.queue_split), 1):
                queue_files.append((q.with_name(f"{q.stem}.{i}{q.suffix or '.jsonl'}"), "".join(json.dumps(r) + "\n" for r in chunk)))
        else:
            queue_files.append((q, "".join(json.dumps(r) + "\n" for r in queue_rows)))
    out.parent.mkdir(parents=True, exist_ok=True)
    for path, _ in queue_files:
        path.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(md, encoding="utf-8")
    csv_path = out.with_suffix(".data.csv")
    if data.count("\n") > 1:
        csv_path.write_text(data, encoding="utf-8")
    else:
        csv_path.unlink(missing_ok=True)  # no stale data file from an earlier run
    for f in stale:
        f.unlink(missing_ok=True)
    for path, text in queue_files:
        path.write_text(text, encoding="utf-8")
    counts = agg.counts()
    print(f"report written to {out}; " + " ".join(f"{k}={v}" for k, v in sorted(counts.items())))
    if queue_files:
        print("queue files: " + ", ".join(str(p) for p, _ in queue_files))
    if cost:
        print(f"tokens per verified finding: {cost['tokens_per_verified'] if cost['tokens_per_verified'] is not None else 'n/a'} "
              f"({cost['tokens']:,} tokens, {cost['agents']} agents, {cost['verified']} verified)")
    for line in agg.over_cap():
        print(f"WARN over fetch cap: {line}")
    log.info("harness aggregate %s", counts)
    gaps = counts.get("gap", 0) + counts.get("cannot_confirm", 0)
    if args.strict:
        print(f"gaps (cannot_confirm findings): {gaps}" + (" (the swarm collected nothing)" if gaps and gaps == counts.get("findings", 0) else ""))
    not_ok = sum(counts.get(k, 0) for k in ("unverified", "unreachable", "refuted", "quote_mismatch"))
    unbound = bool(args.verdicts) and not (args.plan and args.ledger)
    if args.strict and unbound:
        print("FAIL --strict with verdicts needs both --plan and --ledger (otherwise any string counts as a verifier)")
    return 1 if args.strict and (agg.invalid or agg.orphan_verdicts or not_ok or unbound or agg.over_cap()
                                or (args.fail_on_gaps and gaps)) else 0
