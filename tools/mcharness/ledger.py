"""Start, end, amend and check rows in ops/agent_ledger.csv (directive 01, "Usage budget"; ADR 0002).

`start` appends an open row (no ended_at, no outcome); `end` closes the newest open row for that agent;
`amend` corrects a closed row under the same lock; `check` validates the whole file (header, IDs, tiers, parents,
timestamps, open rows, attempts, tokens, models).
Token counts: the Agent tool's result reports one total per sub-agent run (`subagent_tokens`), which goes in
total_tokens; the split columns stay empty and estimated stays true, as the USE collector expects.
The file has 17 columns (model_reason last). A 16-column file is read as is and written back with 17.
"""
from __future__ import annotations

import csv
import os
import re
import time
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
LEDGER_PATH = REPO_ROOT / "ops" / "agent_ledger.csv"
OUTCOMES = ("accepted", "returned", "escalated", "abandoned")
# 17 columns, the same layout as the PBIB project's ledger so its KPI tooling can read this one.
BASE_COLUMNS = ["agent_id", "parent_id", "tier", "model", "brief_id", "task_type", "started_at", "ended_at", "input_tokens",
                "output_tokens", "cache_read_tokens", "outcome", "attempt", "gate_id", "estimated", "total_tokens"]
COLUMNS = BASE_COLUMNS + ["model_reason"]
from mcharness import briefs
from mcharness.ids import check_parent, parse

# One table: plan and brief model names to the full model IDs the ledger stores (ICODE-22).
MODEL_IDS = {"haiku": "claude-haiku-5-5", "sonnet": "claude-sonnet-5-5", "opus": "claude-opus-5-5"}
# Tier defaults of ADR 0001 (WC and AA on Sonnet, WA on Haiku); a different model needs a model_reason (LEDG-04).
DEFAULT_MODEL_BY_TIER = {2: "sonnet", 3: "sonnet", 4: "haiku"}
STALE_LOCK_SECONDS = 120
_MODEL_FAMILY = re.compile(r"^claude-([a-z]+)-")


class LedgerError(ValueError):
    pass


def resolve_model(model: str) -> str:
    """haiku/sonnet/opus -> full ID; a claude-* ID passes; anything else is an error (no empty model, no guessing)."""
    m = (model or "").strip()
    if m in MODEL_IDS:
        return MODEL_IDS[m]
    if re.fullmatch(r"claude-[a-z0-9.-]+", m):
        return m
    raise LedgerError(f"model {model!r} is not a full model ID (claude-...) or one of {sorted(MODEL_IDS)}")


def model_family(model: str) -> str | None:
    m = _MODEL_FAMILY.match(model or "")
    return m.group(1) if m else None


def model_needs_reason(tier: int, model: str) -> bool:
    default = DEFAULT_MODEL_BY_TIER.get(tier)
    return bool(default) and model_family(model) != default


def _pid_alive(pid: int) -> bool:
    if os.name == "nt":  # os.kill(pid, 0) would terminate the process on Windows
        import ctypes
        handle = ctypes.windll.kernel32.OpenProcess(0x1000, False, pid)  # PROCESS_QUERY_LIMITED_INFORMATION
        if handle:
            ctypes.windll.kernel32.CloseHandle(handle)
            return True
        return False
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def _lock_is_stale(lock: Path) -> bool:
    """A lock is stale when it is older than STALE_LOCK_SECONDS and its writer's pid is not running."""
    try:
        age = time.time() - lock.stat().st_mtime
        text = lock.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return False  # gone already
    if age < STALE_LOCK_SECONDS:
        return False
    try:
        pid = int(text.split()[0])
    except (IndexError, ValueError):
        return True  # unreadable owner and old
    return not _pid_alive(pid)


def _clear_stale(lock: Path) -> bool:
    """Remove a stale lock. FREV-17: two processes may both judge it stale; the slower one's `os.replace` would then
    take the lock the faster one just created. So the moved file is compared with what was judged stale and, when it
    differs, put back (a link fails if a third lock exists, which is fine)."""
    try:
        judged = lock.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return False
    if not _lock_is_stale(lock):
        return False
    aside = lock.with_name(f"{lock.name}.stale.{os.getpid()}")
    try:
        os.replace(lock, aside)
    except OSError:
        return False
    try:
        moved = aside.read_text(encoding="utf-8", errors="replace")
    except OSError:
        moved = judged
    if moved != judged:  # not the stale lock: a live process's fresh lock; give it back
        try:
            os.link(aside, lock)
        except OSError:
            pass
    try:
        os.unlink(aside)
    except OSError:
        pass
    return True


@contextmanager
def _locked(path: Path, timeout: float = 30.0):
    """Several leads may log at once: serialise read-modify-write with a lock file beside the ledger.

    The lock file holds `<pid> <UTC time>`; one older than STALE_LOCK_SECONDS whose pid is gone is removed.
    The lock covers this CLI only: a hand edit or git merge is not covered (run `ledger-check` after one).
    """
    lock = path.with_suffix(".csv.lock")
    deadline = time.monotonic() + timeout
    while True:
        try:
            fd = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
            os.write(fd, f"{os.getpid()} {_now()}\n".encode())
            break
        except FileExistsError:
            if _clear_stale(lock):
                continue
            if time.monotonic() > deadline:
                raise LedgerError(f"{lock} held for over {timeout:.0f}s by a running process or one younger than "
                                  f"{STALE_LOCK_SECONDS}s; if no agent is writing, remove it by hand")
            time.sleep(0.1)
    try:
        yield
    finally:
        os.close(fd)
        try:
            os.unlink(lock)
        except FileNotFoundError:
            pass


def _now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _read(path: Path) -> list[dict]:
    with open(path, newline="", encoding="utf-8") as fh:
        r = csv.DictReader(fh)
        if r.fieldnames not in (COLUMNS, BASE_COLUMNS):
            raise LedgerError(f"{path}: header differs from {COLUMNS} (or the same without model_reason)")
        rows = list(r)
    for row in rows:
        row.setdefault("model_reason", "")
        row["model_reason"] = row["model_reason"] or ""
    return rows


def _write(path: Path, rows: list[dict]) -> None:
    tmp = path.with_suffix(".csv.tmp")
    with open(tmp, "w", newline="", encoding="utf-8") as fh:
        w = csv.DictWriter(fh, fieldnames=COLUMNS, lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    tmp.replace(path)


def read_rows(path: Path = LEDGER_PATH) -> list[dict]:
    return _read(Path(path))


def parent_known(parent_id: str, path: Path = LEDGER_PATH) -> bool:
    """True when `parent_id` is `owner` or has a row. WCs are logged late by design, so callers only warn."""
    return parent_id == "owner" or any(r["agent_id"] == parent_id for r in _read(Path(path)))


def _brief_names(target: Path, agent_id: str) -> bool:
    if target.stem == agent_id:
        return True
    m = re.search(r"`([1-4]-(?:CC|WC|AA|WA)[A-Z0-9-]*)`", target.read_text(encoding="utf-8", errors="replace"))
    return bool(m and m.group(1) == agent_id)  # a shared brief that names this agent as its subject


def start(agent_id: str, parent_id: str, model: str, brief_id: str, task_type: str, gate_id: str = "",
          started_at: str | None = None, path: Path = LEDGER_PATH, allow_tier_skip: bool = False,
          model_reason: str = "", lenient_brief: bool = False) -> dict:
    aid = parse(agent_id)
    problems = check_parent(agent_id, parent_id, deviation=allow_tier_skip)
    if problems:
        raise LedgerError("; ".join(problems))
    model = resolve_model(model)
    if not (task_type or "").strip():
        raise LedgerError("task_type must not be empty")
    if brief_id.startswith("owner-"):  # the owner's own order, used only for 1-CC
        if aid.tier != 1:
            raise LedgerError("only 1-CC may cite an owner order instead of a brief file")
    else:
        path = Path(path)
        briefs_dir = (path.parent / "briefs").resolve()
        target = (path.parent.parent / brief_id).resolve()
        if not brief_id.startswith("ops/briefs/") or target.parent != briefs_dir or target.suffix != ".md":
            raise LedgerError("brief_id must be a .md file directly in ops/briefs/; no spawn without a brief")
        if not target.exists():
            raise LedgerError(f"brief {brief_id} not found; write it before the spawn")
        if not _brief_names(target, agent_id):
            raise LedgerError(f"brief {brief_id} is not {agent_id}'s brief (file name or named agent differs)")
        bad = briefs.check_file(target, strict=not lenient_brief)
        if bad:
            raise LedgerError(f"brief {brief_id} fails brief-check: " + "; ".join(bad))
    with _locked(path):
        rows = _read(path)
        mine = [r for r in rows if r["agent_id"] == agent_id]
        if any(not r["ended_at"] for r in mine):
            raise LedgerError(f"{agent_id} already has an open row; end it first")
        attempt = max((int(r["attempt"]) for r in mine if r["attempt"]), default=0) + 1
        row = {c: "" for c in COLUMNS}
        row.update(agent_id=agent_id, parent_id=parent_id, tier=str(aid.tier), model=model, brief_id=brief_id,
                   task_type=task_type, started_at=started_at or _now(), attempt=str(attempt), gate_id=gate_id,
                   estimated="true", model_reason=model_reason or "")
        rows.append(row)
        _write(path, rows)
    return row


def end(agent_id: str, outcome: str, total_tokens: int | None = None, ended_at: str | None = None,
        path: Path = LEDGER_PATH) -> dict:
    if outcome not in OUTCOMES:
        raise LedgerError(f"outcome must be one of {OUTCOMES}")
    if total_tokens is not None and total_tokens < 0:
        raise LedgerError("total_tokens must be >= 0")
    with _locked(path):
        rows = _read(path)
        open_rows = [r for r in rows if r["agent_id"] == agent_id and not r["ended_at"]]
        if not open_rows:
            raise LedgerError(f"{agent_id} has no open row")
        row = open_rows[-1]
        row.update(ended_at=ended_at or _now(), outcome=outcome)
        if total_tokens is not None:
            row["total_tokens"] = str(total_tokens)
        _write(path, rows)
    return row


def end_warnings(row: dict) -> list[str]:
    """Warnings for a just-closed row: a tier 3 or 4 row without a token total (LEDG-03)."""
    if int(row["tier"] or 0) >= 3 and not row["total_tokens"]:
        return [f"{row['agent_id']}: closed without --total-tokens; fix later with `ledger-amend`"]
    return []


def amend(agent_id: str, attempt: int | None = None, total_tokens: int | None = None, outcome: str | None = None,
          model_reason: str | None = None, path: Path = LEDGER_PATH) -> tuple[dict, dict]:
    """Edit the newest closed row of `agent_id` (or the given attempt) under the lock; returns (old, new)."""
    if outcome is not None and outcome not in OUTCOMES:
        raise LedgerError(f"outcome must be one of {OUTCOMES}")
    if total_tokens is not None and total_tokens < 0:
        raise LedgerError("total_tokens must be >= 0")
    if total_tokens is None and outcome is None and model_reason is None:
        raise LedgerError("nothing to amend: give --total-tokens, --outcome or --model-reason")
    with _locked(path):
        rows = _read(path)
        mine = [r for r in rows if r["agent_id"] == agent_id and r["ended_at"]
                and (attempt is None or r["attempt"] == str(attempt))]
        if not mine:
            raise LedgerError(f"{agent_id}: no closed row" + (f" for attempt {attempt}" if attempt else ""))
        row = mine[-1]
        old = dict(row)
        if total_tokens is not None:
            row["total_tokens"] = str(total_tokens)
        if outcome is not None:
            row["outcome"] = outcome
        if model_reason is not None:
            row["model_reason"] = model_reason
        _write(path, rows)
    return old, dict(row)


def _ts(text: str) -> datetime:
    t = datetime.fromisoformat(text.strip().replace("Z", "+00:00"))
    return t.astimezone(timezone.utc).replace(tzinfo=None) if t.tzinfo else t


def check(path: Path = LEDGER_PATH, max_open_minutes: float = 120.0, now: datetime | None = None
          ) -> tuple[list[str], list[str]]:
    """Validate the whole ledger. Returns (errors, warnings).

    Errors: header, ID grammar, tier column, parent line (a WC spawning a WA directly is accepted: spawn depth 1,
    ADR 0002), timestamps, ended before started, outcome, more than one open row per agent, attempts not 1..n,
    non-numeric tokens, empty model or task_type. Warnings: ended tier 3-4 row without tokens, open row older than
    `max_open_minutes`, model not the tier default without a model_reason, parent with no row of its own,
    a model that is not a claude-* ID.
    """
    path = Path(path)
    errors: list[str] = []
    warnings: list[str] = []
    try:
        with open(path, newline="", encoding="utf-8") as fh:
            r = csv.DictReader(fh)
            if r.fieldnames not in (COLUMNS, BASE_COLUMNS):
                return [f"{path}: header differs from {COLUMNS} (or the same without model_reason)"], []
            rows = [(n, {**row, "model_reason": row.get("model_reason") or ""}) for n, row in enumerate(r, start=2)]
    except OSError as exc:
        return [f"{path}: {exc}"], []
    now = now or datetime.now(timezone.utc).replace(tzinfo=None)
    known = {row["agent_id"] for _, row in rows}
    attempts: dict[str, list[int]] = {}
    open_by: dict[str, int] = {}
    for n, row in rows:
        aid_s, where = row["agent_id"], f"line {n} ({row['agent_id']})"
        try:
            aid = parse(aid_s)
        except ValueError as exc:
            errors.append(f"{where}: {exc}")
            continue
        if row["tier"] != str(aid.tier):
            errors.append(f"{where}: tier column {row['tier']!r} but the ID is tier {aid.tier}")
        parent = row["parent_id"]
        try:
            for p in check_parent(aid_s, parent, depth=1):
                errors.append(f"{where}: {p}")
            if parent != "owner" and parent not in known:
                warnings.append(f"{where}: parent {parent} has no ledger row")
        except ValueError as exc:
            errors.append(f"{where}: parent: {exc}")
        for col in ("model", "task_type", "brief_id"):
            if not row[col].strip():
                errors.append(f"{where}: {col} is empty")
        if row["model"].strip() and not row["model"].startswith("claude-"):
            warnings.append(f"{where}: model {row['model']!r} is not a full claude-* ID")
        elif row["model"].strip() and model_needs_reason(aid.tier, row["model"]) and not row["model_reason"].strip():
            warnings.append(f"{where}: model {row['model']} is not the tier {aid.tier} default "
                            f"({MODEL_IDS[DEFAULT_MODEL_BY_TIER[aid.tier]]}) and has no model_reason")
        started = ended = None
        for col in ("started_at", "ended_at"):
            if row[col].strip():
                try:
                    val = _ts(row[col])
                except ValueError:
                    errors.append(f"{where}: {col} {row[col]!r} is not an ISO timestamp")
                    continue
                if col == "started_at":
                    started = val
                else:
                    ended = val
        if not row["started_at"].strip():
            errors.append(f"{where}: started_at is empty")
        if started and ended and ended < started:
            errors.append(f"{where}: ended_at {row['ended_at']} is before started_at {row['started_at']}")
        if row["ended_at"].strip():
            if row["outcome"] not in OUTCOMES:
                errors.append(f"{where}: ended row has outcome {row['outcome']!r}, not one of {OUTCOMES}")
            if aid.tier >= 3 and not row["total_tokens"].strip():
                warnings.append(f"{where}: ended without total_tokens")
        else:
            if row["outcome"].strip():
                errors.append(f"{where}: open row has outcome {row['outcome']!r}")
            open_by[aid_s] = open_by.get(aid_s, 0) + 1
            if started and (now - started).total_seconds() > max_open_minutes * 60:
                warnings.append(f"{where}: open for {(now - started).total_seconds() / 60:.0f} minutes "
                                f"(over {max_open_minutes:g})")
        if row["total_tokens"].strip():
            if not re.fullmatch(r"\d+", row["total_tokens"].strip()):
                errors.append(f"{where}: total_tokens {row['total_tokens']!r} is not a non-negative integer")
        try:
            attempts.setdefault(aid_s, []).append(int(row["attempt"]))
        except ValueError:
            errors.append(f"{where}: attempt {row['attempt']!r} is not an integer")
    for aid_s, n in open_by.items():
        if n > 1:
            errors.append(f"{aid_s}: {n} open rows (at most one)")
    for aid_s, seq in attempts.items():
        if seq != list(range(1, len(seq) + 1)):
            errors.append(f"{aid_s}: attempts {seq} are not consecutive from 1")
    return errors, warnings
