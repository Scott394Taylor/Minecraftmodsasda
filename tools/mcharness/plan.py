"""Swarm plans (ADR 0002): who is spawned, under whom, on which model, with what share of the fetch budget.

A plan is a JSON file written by the WC (or the research lead AA) before any spawn, saved beside the briefs as
`ops/briefs/<owner>-swarm-<nn>.json`. `mch plan-check` must pass before the first spawn.

Sizing comes from Anthropic's research-system write-up (simple fact-finding: 1 agent, 3-10 tool calls; direct
comparisons: 2-4 sub-agents; complex research: more), capped by ADR 0001 (3 AAs per WC, 5 WAs per AA).
The fetch budget default (100 per hour per session, shared by all agents) is what the 2-WC-SRC run observed on
2026-12-15 (ops/reports/2-WC-SRC.md); it is not a documented limit.
"""
from __future__ import annotations

import json
import os
import re
from collections import Counter
from pathlib import Path

from mcharness.ids import DEFAULT_MODEL_BY_TIER, check_parent, parse

SIZING = {"simple": (1, 1), "comparison": (2, 4), "complex": (5, 15)}  # (min, max) workers, all tiers 3-4 together
MAX_AA_PER_WC = 3
MAX_WA_PER_AA = 5
DEFAULT_FETCH_BUDGET = 100
# CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH: the cloud project threads set 1 (observed 2026-12-17, env of a 2-WC-HARN
# thread), so only the thread itself can spawn. Claude Code's documented default is 3 layers.
DEFAULT_SPAWN_DEPTH = 1
MODELS = {"haiku", "sonnet", "opus", "fable", "inherit"}
ROLES = ("researcher", "collector", "verifier", "inspector", "fixer", "reviewer")
# Agent definitions a worker of each role may be spawned as (plan field `agent_type`, ADR 0002).
AGENT_TYPES = {
    "researcher": ("mc-researcher", "mc-ground-truth"),
    "collector": ("mc-researcher",),
    "verifier": ("mc-verifier",),
    "inspector": ("mc-qa-analyst", "mc-reviewer"),
    "fixer": ("mc-mod-developer", "mc-asset-artist", "mc-pack-maintainer", "mc-release-manager"),
    "reviewer": ("mc-reviewer",),
}
DEFAULT_ROLE = "researcher"
FETCH_ROLES = ("researcher", "collector")  # roles whose findings a verifier checks
VALUE_TYPES = ("number", "text", "date")
_SNAKE = re.compile(r"^[a-z][a-z0-9_]*$")
REQUIRED = ("plan_id", "owner", "question", "complexity", "workers")
WORKER_REQUIRED = ("agent_id", "parent_id", "model", "subquestion", "fetch_cap", "output")


def load(path: Path) -> dict:
    return json.loads(Path(path).read_text(encoding="utf-8"))


def env_max_depth(environ=None) -> int | None:
    """CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH as a positive int, or None (unknown) when unset, 0 or not an integer.

    FREV-12: 0 is treated like "unknown" everywhere, because I cannot confirm how Claude Code treats it; nothing
    compares a plan's spawn_depth with it (plan with spawn_depth 1, the flat swarm).
    """
    raw = (environ if environ is not None else os.environ).get("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", "").strip()
    if not re.fullmatch(r"\d+", raw):
        return None
    n = int(raw)
    return n if n >= 1 else None


# FREV-13: write_paths belong to fixers only, and must name a sub-folder or a file, never a whole top-level folder.
def norm_write_path(x: str) -> str:
    """Normalised write path: forward slashes, no leading './', a trailing '/' on a folder (a last segment with a
    dot, e.g. tools/mcharness/ids.py, is a file and keeps no slash)."""
    p = x.strip().replace("\\", "/")
    while p.startswith("./"):
        p = p[2:]
    p = re.sub(r"/+", "/", p)
    if not p or p in (".", "/"):
        return p
    if p.endswith("/"):
        return p
    last = p.rsplit("/", 1)[-1]
    return p if "." in last.lstrip(".") else p + "/"


def write_path_problem(x) -> str | None:
    if not isinstance(x, str) or not x.strip():
        return "must be a non-empty string"
    n = norm_write_path(x)
    if n in ("", ".", "/") or x.startswith(("/", "~")) or re.match(r"^[A-Za-z]:", x.strip()):
        return f"{x!r} is not a repo sub-path"
    if ".." in n.split("/"):
        return "must not contain '..'"
    if n.endswith("/") and n.count("/") < 2:
        return f"{x!r} is a whole top-level folder; name a sub-folder or a file"
    return None


def worker_role(w: dict) -> str:
    return w.get("role", DEFAULT_ROLE) if isinstance(w, dict) else DEFAULT_ROLE


def _nonneg_int(v) -> bool:
    return isinstance(v, int) and not isinstance(v, bool) and v >= 0


def check_schema(schema) -> list[str]:
    """Plan-level data-collection schema: {"keys": {"<snake_key>": {"unit", "value_type", "dims": [...]}}}."""
    if not isinstance(schema, dict) or not isinstance(schema.get("keys"), dict) or not schema["keys"]:
        return ['schema: needs {"keys": {"<snake_key>": {...}}} with at least one key']
    errors = []
    for k, spec in schema["keys"].items():
        if not isinstance(k, str) or not _SNAKE.match(k):
            errors.append(f"schema: key {k!r} must be snake_case (^[a-z][a-z0-9_]*$)")
        if not isinstance(spec, dict):
            errors.append(f"schema: {k}: must be an object with unit, value_type, dims")
            continue
        if not isinstance(spec.get("unit"), str) or not spec["unit"].strip():
            errors.append(f"schema: {k}: unit must be a non-empty string")
        if spec.get("value_type", "number") not in VALUE_TYPES:
            errors.append(f"schema: {k}: value_type must be one of {VALUE_TYPES}")
        dims = spec.get("dims", [])
        if not isinstance(dims, list) or not all(isinstance(d, str) and _SNAKE.match(d) for d in dims):
            errors.append(f"schema: {k}: dims must be a list of snake_case names")
    return errors


def check(plan: dict, max_depth: int | None = None) -> list[str]:
    """Problems with a plan. `max_depth` is the session's CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH when known
    (the CLI passes env_max_depth()); a plan whose spawn_depth exceeds it assumes nesting the session lacks."""
    errors: list[str] = []
    depth = plan.get("spawn_depth", DEFAULT_SPAWN_DEPTH)
    if not isinstance(depth, int) or isinstance(depth, bool) or depth < 1:
        return ["spawn_depth must be a positive integer"]
    if max_depth is not None and max_depth >= 1 and depth > max_depth:  # 0 is unknown: no comparison (FREV-12)
        errors.append(f"spawn_depth {depth} exceeds this session's CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH={max_depth}; "
                      f"use spawn_depth {max_depth} (flat swarm: the WC spawns every worker)")
    for k in ("fetch_budget", "verification_reserve"):
        if k in plan and not _nonneg_int(plan[k]):
            return errors + [f"{k} must be a non-negative integer"]
    for k in REQUIRED:
        if k not in plan:
            errors.append(f"plan: missing {k}")
    if errors:
        return errors
    owner = plan["owner"]
    try:
        otier = parse(owner).tier
    except ValueError as exc:
        return [str(exc)]
    if otier not in (2, 3):
        errors.append(f"owner {owner}: a swarm is run by a WC (tier 2) or an AA (tier 3)")
    if otier == 3 and depth < 2:
        errors.append(f"owner {owner}: at spawn depth {depth} an AA has no Agent tool; the WC must own the plan")
    if plan["complexity"] not in SIZING:
        errors.append(f"complexity must be one of {sorted(SIZING)}")
    workers = plan["workers"]
    if not isinstance(workers, list) or not workers:
        return errors + ["workers: need at least one"]
    if not all(isinstance(w, dict) and isinstance(w.get("agent_id"), str) for w in workers):
        return errors + ["workers: each must be an object with a string agent_id"]
    ids = [w.get("agent_id") for w in workers]
    for dup in [i for i, n in Counter(ids).items() if n > 1]:
        errors.append(f"{dup}: listed twice")
    known = set(ids) | {owner}
    outputs, subqs = Counter(), Counter()
    for w in workers:
        wid = w.get("agent_id", "?")
        missing = [k for k in WORKER_REQUIRED if k not in w or w[k] in ("", None)]
        if missing:
            errors.append(f"{wid}: missing {', '.join(missing)}")
            continue
        try:
            t = parse(wid).tier
        except ValueError as exc:
            errors.append(str(exc))
            continue
        if t < 3:
            errors.append(f"{wid}: swarm workers are tier 3 or 4")
        if w["parent_id"] not in known:
            errors.append(f"{wid}: parent {w['parent_id']} is neither the owner nor a worker in this plan")
        if depth < 2 and w["parent_id"] != owner:
            errors.append(f"{wid}: spawn depth {depth} means only the owner {owner} can spawn; "
                          f"parent {w['parent_id']} cannot (set spawn_depth only if the session allows nesting)")
        if not isinstance(w["parent_id"], str):
            errors.append(f"{wid}: parent_id must be a string")
            continue
        # at spawn depth 1 a WC spawning WAs directly is the only way to use Haiku workers: allowed, recorded
        errors.extend(check_parent(wid, w["parent_id"], depth=depth, deviation=bool(w.get("deviation"))))
        role = w.get("role", DEFAULT_ROLE)
        if role not in ROLES:
            errors.append(f"{wid}: role must be one of {', '.join(ROLES)}")
        elif "agent_type" in w and w["agent_type"] not in AGENT_TYPES[role]:
            errors.append(f"{wid}: agent_type {w['agent_type']!r} does not fit role {role}; use one of "
                          f"{', '.join(AGENT_TYPES[role])}")
        wp = w.get("write_paths", [])
        if not isinstance(wp, list) or not all(isinstance(x, str) and x.strip() for x in wp):
            errors.append(f"{wid}: write_paths must be a list of repo path prefixes")
        elif wp and role != "fixer":
            errors.append(f"{wid}: write_paths are allowed only on fixer workers (role is {role})")
        else:
            for x in wp:
                bad = write_path_problem(x)
                if bad:
                    errors.append(f"{wid}: write_paths {bad}")
        if w["model"] not in MODELS and not str(w["model"]).startswith("claude-"):
            errors.append(f"{wid}: unknown model {w['model']}")
        default = DEFAULT_MODEL_BY_TIER.get(t)
        if default and w["model"] != default and not w.get("model_reason"):
            errors.append(f"{wid}: tier {t} defaults to {default}; give model_reason to use {w['model']}")
        if not isinstance(w["fetch_cap"], int) or isinstance(w["fetch_cap"], bool) or w["fetch_cap"] < 0:
            errors.append(f"{wid}: fetch_cap must be a non-negative integer")
        out = str(w["output"])
        if not out.startswith(f"ops/research/") or ".." in out:
            errors.append(f"{wid}: output must be a path under ops/research/")
        outputs[out] += 1
        subqs[" ".join(str(w["subquestion"]).lower().split())] += 1
    errors += [f"output {o} is shared by {n} workers" for o, n in outputs.items() if n > 1]
    errors += [f"sub-question given to {n} workers (duplicate work): {q[:60]}" for q, n in subqs.items() if n > 1]
    # concurrency caps
    # counted per parent and child tier: a WC may run 3 AAs; in a flat swarm (WAs directly under the WC) it may
    # also run the WAs those AAs would have run, 3 x 5 = 15 (ADR 0002, as amended by ADR 0002)
    kids: Counter = Counter()
    for w in workers:
        try:
            kids[(w.get("parent_id"), parse(w["agent_id"]).tier)] += 1
        except (ValueError, TypeError, KeyError):
            continue
    for (parent, ctier), n in kids.items():
        try:
            pt = parse(parent).tier
        except (ValueError, TypeError):
            continue
        if pt == 2 and ctier == 3:
            cap, what = MAX_AA_PER_WC, "AAs"
        elif pt == 2 and ctier == 4:
            cap, what = MAX_AA_PER_WC * MAX_WA_PER_AA, "WAs (flat swarm)"
        elif pt == 3:
            cap, what = MAX_WA_PER_AA, "WAs"
        else:
            cap, what = 0, "children"
        if n > cap:
            errors.append(f"{parent}: {n} {what} exceeds the cap of {cap} (ADR 0001)")
    lo, hi = SIZING.get(plan["complexity"], (1, 99))
    if not lo <= len(workers) <= hi:
        errors.append(f"{plan['complexity']} plan should have {lo}-{hi} workers, has {len(workers)}")
    if "schema" in plan:
        errors += check_schema(plan["schema"])
    errors += check_budget(plan, workers)
    return errors


def check_budget(plan: dict, workers: list) -> list[str]:
    """Fetch budget by role (ICODE-25): researcher/collector caps (and other non-verifier roles) fit in
    budget - reserve; verifier caps fit in the reserve, and at least 1 when anything fetches (so a plan whose
    researchers fetch needs a verifier). The reserve is no longer added on top of the verifier caps."""
    errors: list[str] = []
    budget = plan.get("fetch_budget", DEFAULT_FETCH_BUDGET)
    reserve = plan.get("verification_reserve", max(1, budget // 5))
    if reserve > budget:
        return [f"verification_reserve {reserve} exceeds fetch_budget {budget}"]
    pool = ver = fetching = 0
    for w in workers:
        cap = w.get("fetch_cap")
        if not _nonneg_int(cap):
            continue  # reported per worker above
        if worker_role(w) == "verifier":
            ver += cap
        else:
            pool += cap
            if worker_role(w) in FETCH_ROLES and cap > 0:
                fetching += 1
    if pool > budget - reserve:
        errors.append(f"researcher/collector fetch caps {pool} exceed the budget {budget} minus the verification "
                      f"reserve {reserve} = {budget - reserve}; lower caps or run a second wave after an hour")
    if ver > reserve:
        errors.append(f"verifier fetch caps {ver} exceed the verification reserve {reserve}")
    if fetching and ver < 1:
        errors.append("researchers or collectors fetch (fetch_cap > 0) but no verifier has fetch_cap >= 1; "
                      "add a role \"verifier\" worker (independent verification is required)")
    return errors


def pools(plan: dict) -> dict:
    """Fetch pools and the largest per-worker cap for the guard hook. The researcher slot counts researcher and
    collector workers only, the verifier slot verifier workers only: the roles the guard hook covers (FREV-02).
    The hook sees Claude Code's agent_id, not the project's agent ID, so it enforces max_cap per agent plus the pool per role."""
    out = {"researcher": {"pool": 0, "max_cap": 0}, "verifier": {"pool": 0, "max_cap": 0}}
    for w in plan.get("workers", []):
        cap = w.get("fetch_cap") if isinstance(w, dict) else None
        if not _nonneg_int(cap):
            continue
        role = worker_role(w)
        if role not in FETCH_ROLES and role != "verifier":
            continue
        slot = out["verifier" if role == "verifier" else "researcher"]
        slot["pool"] += cap
        slot["max_cap"] = max(slot["max_cap"], cap)
    return out


def output_owners(plan: dict) -> dict[str, str]:
    """Plan output path (repo-relative, forward slashes) -> the worker ID allowed to write it."""
    return {str(w["output"]).replace("\\", "/"): w["agent_id"] for w in plan.get("workers", [])
            if isinstance(w, dict) and w.get("output") and w.get("agent_id")}


def summary(plan: dict) -> str:
    ws = plan.get("workers", [])
    tiers = Counter(parse(w["agent_id"]).tier for w in ws if "agent_id" in w)
    total = sum(w.get("fetch_cap", 0) for w in ws)
    return (f"{plan.get('plan_id')}: spawn depth {plan.get('spawn_depth', DEFAULT_SPAWN_DEPTH)}, {len(ws)} workers ({tiers.get(3, 0)} AA, {tiers.get(4, 0)} WA), "
            f"fetch caps {total} of {plan.get('fetch_budget', DEFAULT_FETCH_BUDGET)}")
