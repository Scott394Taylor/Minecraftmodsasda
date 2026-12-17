#!/usr/bin/env python3
"""project swarm guard: a PreToolUse hook that enforces fetch caps, write paths and a .env read ban for swarm workers (ADR 0002).

Wired project-wide in .claude/settings.json (ADR 0002 amendment, 2-WC-HARN-GRD): agent definitions that carry
`hooks` frontmatter were not offered to the Agent tool in cloud project threads, so the frontmatter route never ran.
It acts only while a swarm marker exists, only inside sub-agents, and only for the agent types the marker lists.
Stdlib only, no pbip import, Python 3.11+. It reads one JSON object on stdin (Claude Code hook input: hook_event_name,
tool_name, tool_input, agent_id, agent_type, cwd) and:

- does nothing (exit 0) unless the marker `.mc-swarm/active.json` exists under the project dir
  (CLAUDE_PROJECT_DIR, else the hook's cwd); `mch swarm-init --write` creates it, `swarm-close` removes it;
- does nothing for calls without an agent_id (the main session);
- does nothing for agent types not in the marker's `guard_types` (a marker without that key guards every sub-agent).
  `general-purpose` is listed only for plans with no inspector, fixer or reviewer, so it covers stand-ins for
  mc-researcher and mc-verifier; a stand-in gets the combined fetch pool, the larger per-agent cap and the union
  of both roles' write paths, because the hook cannot tell which worker it stands in for;
- for WebFetch, WebSearch and mcp__Exa__* it appends {ts, plan_id, agent_id, agent_type, tool} to
  `.mc-swarm/toollog.jsonl` and exits 2 with a one-line reason on stderr when the call would exceed the role's
  largest per-worker cap for this agent (counted per Claude Code agent_id) or the role's pool (mc-verifier ->
  verifier, anything else -> researcher). Only log lines of the marker's plan_id count. The hook input carries Claude
  Code's agent_id, not the project ID, so the ceiling per agent is the role's largest cap, not each worker's own cap;
- for Write, Edit, MultiEdit and NotebookEdit exits 2 when the absolute file path is outside the paths the marker
  lists for the agent's role (its role's outputs plus the temp dir);
- for Read exits 2 on `.env` and `.env.*` files (not `.env.example`) anywhere;
- fails open: any internal error exits 0. Messages hold paths and counts only, never file contents or secrets.
"""
from __future__ import annotations

import json
import os
import sys
import time

FETCH_PREFIXES = ("WebFetch", "WebSearch", "mcp__Exa__")
WRITE_TOOLS = ("Write", "Edit", "MultiEdit", "NotebookEdit")


def _lock(fh) -> None:
    """Exclusive lock on the log: fcntl on POSIX, msvcrt on Windows (untested there, ADR 0002); else none."""
    try:
        import fcntl
        fcntl.flock(fh, fcntl.LOCK_EX)
        return
    except (ImportError, OSError):
        pass
    try:
        import msvcrt
        fh.seek(0)
        msvcrt.locking(fh.fileno(), msvcrt.LK_LOCK, 1)
    except (ImportError, OSError):
        pass


def _norm(path: str) -> str:
    return os.path.normcase(path)


def _read_log(path: str) -> list[dict]:
    out = []
    try:
        with open(path, encoding="utf-8") as fh:
            for line in fh:
                try:
                    obj = json.loads(line)
                except ValueError:
                    continue
                if isinstance(obj, dict):
                    out.append(obj)
    except OSError:
        pass
    return out


STANDIN = "general-purpose"


def _role(agent_type) -> str:
    if agent_type == STANDIN:
        return "standin"
    return "verifier" if agent_type == "mc-verifier" else "researcher"


def _fetch_cfg(marker: dict, role: str) -> dict:
    fetch = marker.get("fetch") or {}
    if role != "standin":
        return fetch.get(role) or {}
    slots = [fetch.get(r) or {} for r in ("researcher", "verifier")]
    if not any(slots):
        return {}
    return {"pool": sum(int(s.get("pool", 0)) for s in slots), "max_cap": max(int(s.get("max_cap", 0)) for s in slots)}


def _check_fetch(marker: dict, project: str, data: dict) -> tuple[int, str]:
    agent_id, agent_type, tool = str(data["agent_id"]), data.get("agent_type"), str(data["tool_name"])
    role = _role(agent_type)
    plan_id = marker.get("plan_id")
    cfg = _fetch_cfg(marker, role)
    unlimited = not cfg  # a marker without this role's numbers limits nothing (fail open)
    max_cap, pool = int(cfg.get("max_cap", 0)), int(cfg.get("pool", 0))
    d = os.path.join(project, ".mc-swarm")
    os.makedirs(d, exist_ok=True)
    path = os.path.join(d, "toollog.jsonl")
    fh = open(path, "a+", encoding="utf-8")
    try:
        _lock(fh)
        fh.seek(0)
        allowed = []
        for line in fh:
            try:
                obj = json.loads(line)
            except ValueError:
                continue
            if isinstance(obj, dict) and not obj.get("blocked") and obj.get("plan_id") == plan_id:
                allowed.append(obj)
        mine = sum(1 for o in allowed if o.get("agent_id") == agent_id)
        pooled = sum(1 for o in allowed if role == "standin" or _role(o.get("agent_type")) == role)
        reason = ""
        if unlimited:
            pass
        elif mine >= max_cap:
            reason = f"mc swarm guard: {agent_type or 'agent'} {agent_id} reached its fetch cap ({mine} of {max_cap}); stop and record cannot_confirm"
        elif pooled >= pool:
            reason = f"mc swarm guard: the {role} fetch pool is used up ({pooled} of {pool}); stop and record cannot_confirm"
        entry = {"ts": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "plan_id": plan_id, "agent_id": agent_id,
                 "agent_type": agent_type, "tool": tool}
        if reason:
            entry["blocked"] = True
        fh.seek(0, 2)
        fh.write(json.dumps(entry) + "\n")
        fh.flush()
    finally:
        fh.close()
    return (2, reason) if reason else (0, "")


def _allowed(marker: dict, project: str, target: str, role: str) -> bool:
    real_project = os.path.realpath(project)
    allow = marker.get("write_allow") or []
    if isinstance(allow, dict):  # per role: researcher (and collector) outputs, verifier outputs
        if role == "standin":
            allow = [e for r in ("researcher", "verifier") for e in (allow.get(r) or [])]
        else:
            allow = allow.get(role) or []
    entries = list(allow)
    if marker.get("tmp_dir"):
        entries.append(str(marker["tmp_dir"]))
    target = _norm(target)
    for entry in entries:
        if not isinstance(entry, str) or not entry:
            continue
        base = _norm(os.path.realpath(entry if os.path.isabs(entry) else os.path.join(real_project, entry)))
        if target == base or target.startswith(base.rstrip(os.sep) + os.sep):
            return True
    return False


def _check_write(marker: dict, project: str, data: dict) -> tuple[int, str]:
    ti = data.get("tool_input") or {}
    raw = ti.get("file_path") or ti.get("notebook_path")
    if not isinstance(raw, str) or not raw:
        return 0, ""
    if not os.path.isabs(raw):
        raw = os.path.join(str(data.get("cwd") or project), raw)
    target = os.path.realpath(os.path.normpath(raw))
    if _allowed(marker, project, target, _role(data.get("agent_type"))):
        return 0, ""
    return 2, f"mc swarm guard: {target} is outside the paths this worker may write (its role's output files and the temp dir)"


def _is_env_file(name: str) -> bool:
    n = name.lower()
    return (n == ".env" or n.startswith(".env.")) and n != ".env.example"


def _check_read(data: dict) -> tuple[int, str]:
    raw = (data.get("tool_input") or {}).get("file_path")
    if isinstance(raw, str) and raw:
        name = os.path.basename(os.path.realpath(os.path.normpath(raw)))
        if _is_env_file(name) or _is_env_file(os.path.basename(os.path.normpath(raw))):
            return 2, f"mc swarm guard: workers may not read {os.path.basename(raw)} (secrets); ask your parent"
    return 0, ""


def decide(data: object) -> tuple[int, str]:
    if not isinstance(data, dict) or data.get("hook_event_name", "PreToolUse") != "PreToolUse":
        return 0, ""
    if not data.get("agent_id"):  # the main session is never limited
        return 0, ""
    project = os.environ.get("CLAUDE_PROJECT_DIR") or str(data.get("cwd") or os.getcwd())
    marker_path = os.path.join(project, ".mc-swarm", "active.json")
    if not os.path.isfile(marker_path):
        return 0, ""
    with open(marker_path, encoding="utf-8") as fh:
        marker = json.load(fh)
    types = marker.get("guard_types")
    if isinstance(types, list) and data.get("agent_type") not in types:
        return 0, ""
    tool = str(data.get("tool_name") or "")
    if tool.startswith(FETCH_PREFIXES):
        return _check_fetch(marker, project, data)
    if tool in WRITE_TOOLS:
        return _check_write(marker, project, data)
    if tool == "Read":
        return _check_read(data)
    return 0, ""


def main() -> int:
    try:
        code, reason = decide(json.load(sys.stdin))
    except Exception:  # fail open: a broken guard must never stop the work
        return 0
    if code:
        sys.stderr.write(reason.splitlines()[0] + "\n")
    return code


if __name__ == "__main__":
    sys.exit(main())
