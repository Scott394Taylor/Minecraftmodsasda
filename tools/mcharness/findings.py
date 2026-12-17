"""Structured findings and verdicts, and their aggregation (ADR 0002).

Workers write one JSON object per line (JSONL) to the output path in their brief:

  finding: {"finding_id", "agent_id", "subquestion", "claim", "status": "supported" | "cannot_confirm",
            "source_title", "url", "retrieved_at" (YYYY-MM-DD), "quote" (< 25 words),
            optional "key" (snake_case), "value", "unit", "as_of" for a data point; with a plan schema also
            "dims": {"entity": ..., "period": ...} (strings); "value" is a string when the value_type is text or date;
            optional "license_note",
            optional "via": "webfetch" when the quote came through WebFetch's summariser rather than page text}
  summary: {"type": "summary", "agent_id", "fetches_used": n}, optionally the last line of a findings or verdicts file
  verdict: {"finding_id", "verifier_id", "verdict": "verified" | "refuted" | "quote_mismatch" | "unreachable",
            "checked_at" (YYYY-MM-DD), "note"}

`supported` findings must carry title, URL, retrieval date and a quote (directive 01, truth and evidence).
`cannot_confirm` findings record a gap; they need no source and render as "I cannot confirm this.".

Aggregation never votes: duplicates are merged and keep every reporting agent, and data points that share a key,
dims and as_of but disagree are reported side by side as a conflict (the research found majority vote brittle; see
ADR 0002). A fact two different agents found at two different URLs is marked corroborated; a refuted or
quote-mismatched data point takes no part in conflicts and is left out of the data CSV unless asked for.
"""
from __future__ import annotations

import csv
import io
import json
import re
from collections import defaultdict
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

from mcharness.ids import parse as parse_id

STATUSES = ("supported", "cannot_confirm")
VERDICTS = ("verified", "refuted", "quote_mismatch", "unreachable")
MAX_QUOTE_WORDS = 25
CANNOT_CONFIRM = "I cannot confirm this."
_TRACKING = re.compile(r"^(utm_.*|gclid|fbclid|mc_cid|mc_eid)$")
_KEY = re.compile(r"^[a-z][a-z0-9_]*$")
VALUE_TYPES = ("number", "text", "date")
SPAWNED_OUTCOMES = ("accepted", "returned")  # an abandoned or escalated row is no proof a verifier ran (ICODE-20)
NEGATIVE = ("refuted", "quote_mismatch")


_DATE = re.compile(r"^\d{4}-\d{2}-\d{2}(T\d{2}:\d{2}(:\d{2})?Z?)?$")


def _is_date(s) -> bool:
    if not _DATE.match(str(s)):
        return False
    try:
        date.fromisoformat(str(s)[:10])
        return True
    except ValueError:
        return False


def _one_line(s) -> str:
    """Page-derived text goes into Markdown: collapse newlines so it cannot forge lines, headings or verdicts."""
    return " ".join(str(s).split())


def _cell(s) -> str:
    """CSV cell safe to open in a spreadsheet (no formula injection)."""
    s = _one_line(s)
    return "'" + s if s[:1] in ("=", "+", "-", "@") and not re.fullmatch(r"-?\d+(\.\d+)?", s) else s


def normalize_url(url: str) -> str:
    """Same page, same key: lower-case scheme and host, no leading www., no default port, no fragment, no tracking
    parameters, query parameters sorted, no trailing slash."""
    p = urlsplit(url.strip())
    q = urlencode(sorted((k, v) for k, v in parse_qsl(p.query, keep_blank_values=True) if not _TRACKING.match(k)))
    path = p.path.rstrip("/") or "/"
    scheme = p.scheme.lower()
    try:
        host, port = (p.hostname or ""), p.port
        if host.startswith("www."):
            host = host[4:]
        if ":" in host:
            host = f"[{host}]"
        if port and port != {"http": 80, "https": 443}.get(scheme):
            host += f":{port}"
        user = p.netloc.rsplit("@", 1)[0] + "@" if "@" in p.netloc else ""
        netloc = user + host
    except ValueError:
        netloc = p.netloc.lower()
    return urlunsplit((scheme, netloc, path, q, ""))


def norm_key(key) -> str:
    """Grouping form of a data-point key: case, spaces and hyphens do not make a different key."""
    return re.sub(r"[\s-]+", "_", str(key).strip().lower())


def _dims_tuple(f: dict) -> tuple:
    d = f.get("dims") if isinstance(f.get("dims"), dict) else {}
    return tuple(sorted((norm_key(k), _norm_text(str(v))) for k, v in d.items()))


def _norm_text(s: str) -> str:
    return " ".join(re.sub(r"[^\w%.$-]+", " ", s.lower()).split())


def read_jsonl(path: Path) -> list[tuple[int, dict | None, str | None]]:
    rows = []
    for n, line in enumerate(Path(path).read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            obj = json.loads(line)
            rows.append((n, obj, None) if isinstance(obj, dict) else (n, None, "not a JSON object"))
        except json.JSONDecodeError as exc:
            rows.append((n, None, f"invalid JSON: {exc.msg}"))
    return rows


def _today() -> date:
    return datetime.now(timezone.utc).date()


def _is_summary(obj) -> bool:
    return isinstance(obj, dict) and obj.get("type") == "summary"


def check_summary(r: dict) -> list[str]:
    e = []
    try:
        parse_id(str(r.get("agent_id", "")))
    except ValueError as exc:
        e.append(str(exc))
    n = r.get("fetches_used")
    if not isinstance(n, int) or isinstance(n, bool) or n < 0:
        e.append("summary: fetches_used must be a non-negative integer")
    return e


def _check_value(value, vtype: str) -> list[str]:
    if vtype == "number":
        if not isinstance(value, (int, float)) or isinstance(value, bool) or value != value \
                or value in (float("inf"), float("-inf")):
            return ["value must be a finite number"]
    elif vtype == "text":
        if not isinstance(value, str) or not value.strip():
            return ["value must be a non-empty string (value_type text)"]
    elif vtype == "date":
        if not isinstance(value, str) or not _is_date(value):
            return ["value must be an ISO date string (value_type date)"]
    return []


def check_finding(f: dict, schema: dict | None = None) -> list[str]:
    """Problems with one finding. `schema` is the plan's {"keys": {...}}: a data point must use a schema key, the
    schema's unit and value type, and carry every dim the schema lists for that key."""
    e = []
    for k in ("finding_id", "agent_id", "subquestion", "claim", "status"):
        if not str(f.get(k, "")).strip():
            e.append(f"missing {k}")
    try:
        parse_id(str(f.get("agent_id", "")))
    except ValueError as exc:
        e.append(str(exc))
    if f.get("agent_id") and not str(f.get("finding_id", "")).startswith(f"{f['agent_id']}#"):
        e.append("finding_id must be '<agent_id>#<n>'")
    status = f.get("status")
    if status not in STATUSES:
        e.append(f"status must be one of {STATUSES}")
    if status == "supported":
        for k in ("source_title", "url", "retrieved_at", "quote"):
            if not str(f.get(k, "")).strip():
                e.append(f"supported finding needs {k}")
        url = str(f.get("url", ""))
        if url and urlsplit(url).scheme not in ("http", "https"):
            e.append("url must be http(s)")
        if f.get("retrieved_at"):
            if not _is_date(f["retrieved_at"]):
                e.append("retrieved_at must be an ISO date")
            elif date.fromisoformat(str(f["retrieved_at"])[:10]) > _today() + timedelta(days=1):
                e.append("retrieved_at is in the future")
    if len(str(f.get("quote", "")).split()) >= MAX_QUOTE_WORDS:
        e.append(f"quote must be under {MAX_QUOTE_WORDS} words")
    if f.get("via") not in (None, "webfetch"):
        e.append('via must be "webfetch" when present')
    for k in ("unit", "as_of", "license_note", "key"):
        if k in f and not isinstance(f[k], str):
            e.append(f"{k} must be a string")
    if "key" in f and isinstance(f["key"], str) and f["key"].strip() and not _KEY.match(f["key"]):
        e.append("key must be snake_case (^[a-z][a-z0-9_]*$)")
    if "dims" in f:
        d = f["dims"]
        if not isinstance(d, dict) or not all(isinstance(k, str) and _KEY.match(k) and isinstance(v, str) and v.strip()
                                              for k, v in d.items()):
            e.append("dims must be an object of snake_case names to non-empty strings")
    vtype = f.get("value_type", "number")
    if "value_type" in f and vtype not in VALUE_TYPES:
        e.append(f"value_type must be one of {VALUE_TYPES}")
        vtype = "number"
    spec = None
    if schema is not None and "value" in f and isinstance(f.get("key"), str):
        spec = schema.get("keys", {}).get(f["key"])
        if spec is None:
            e.append(f"key {f['key']} is not in the plan schema")
        else:
            vtype = spec.get("value_type", "number")
            if "value_type" in f and f["value_type"] != vtype:
                e.append(f"value_type {f['value_type']} differs from the schema's {vtype}")
            if f.get("unit") != spec["unit"]:
                e.append(f"unit {f.get('unit')!r} differs from the schema's {spec['unit']!r}")
            have = f.get("dims") if isinstance(f.get("dims"), dict) else {}
            e += [f"missing dim {d} (required by the schema for {f['key']})" for d in spec.get("dims", [])
                  if not str(have.get(d, "")).strip()]
    if "value" in f:
        if not str(f.get("key", "")).strip():
            e.append("a data point (value) needs a key")
        e += _check_value(f["value"], vtype)
    return e


def check_verdict(v: dict) -> list[str]:
    e = [f"missing {k}" for k in ("finding_id", "verifier_id", "verdict", "checked_at") if not str(v.get(k, "")).strip()]
    if v.get("verdict") not in VERDICTS:
        e.append(f"verdict must be one of {VERDICTS}")
    if v.get("checked_at") and not _is_date(v["checked_at"]):
        e.append("checked_at must be an ISO date")
    if str(v.get("verifier_id", "")).strip():
        try:
            if parse_id(str(v["verifier_id"])).tier < 3:
                e.append("verifier_id must be a tier 3 or 4 agent")
        except ValueError as exc:
            e.append(str(exc))
    return e


def check_file(path: Path, kind: str = "finding", schema: dict | None = None) -> list[str]:
    errors, seen = [], set()
    rows = read_jsonl(path)
    for i, (n, obj, err) in enumerate(rows):
        if err:
            errors.append(f"{path}:{n}: {err}")
            continue
        if _is_summary(obj):
            errors += [f"{path}:{n}: {m}" for m in check_summary(obj)]
            if i != len(rows) - 1:
                errors.append(f"{path}:{n}: the summary line must be the last line")
            continue
        errors += [f"{path}:{n}: {m}" for m in (check_finding(obj, schema) if kind == "finding" else check_verdict(obj))]
        if kind == "finding":
            if obj.get("finding_id") in seen:
                errors.append(f"{path}:{n}: duplicate finding_id {obj.get('finding_id')}")
            seen.add(obj.get("finding_id"))
    return errors


@dataclass
class Merged:
    finding: dict
    finding_ids: list[str] = field(default_factory=list)
    agents: list[str] = field(default_factory=list)
    verdicts: list[dict] = field(default_factory=list)
    corroborated: bool = False

    @property
    def verdict(self) -> str:
        if self.finding["status"] == "cannot_confirm":
            return "gap"
        kinds = {v["verdict"] for v in self.verdicts}
        for k in NEGATIVE:  # any negative verdict wins over a positive one
            if k in kinds:
                return k
        if "verified" in kinds:
            return "verified"
        return "unreachable" if kinds else "unverified"


@dataclass
class Aggregate:
    merged: list[Merged]
    conflicts: dict[tuple, list[Merged]]
    invalid: list[str]
    orphan_verdicts: list[str]
    fetches: dict[str, int] = field(default_factory=dict)       # project agent ID -> fetches_used from its summary line
    caps: dict[str, int] = field(default_factory=dict)          # project agent ID -> plan fetch_cap
    toollog: dict[tuple[str, str], int] = field(default_factory=dict)  # (hook agent_id, agent_type) -> allowed calls
    role_max: dict[str, int] = field(default_factory=dict)      # role -> largest per-worker cap (for the toollog)
    fetch_notes: list[str] = field(default_factory=list)
    verdicts_applied: int = 0

    def counts(self) -> dict[str, int]:
        c: dict[str, int] = defaultdict(int)
        for m in self.merged:
            c[m.verdict] += 1
        c["findings"] = len(self.merged)
        c["duplicates_merged"] = sum(len(m.finding_ids) - 1 for m in self.merged)
        c["conflicts"] = len(self.conflicts)
        c["invalid_rows"] = len(self.invalid)
        c["corroborated"] = sum(1 for m in self.merged if m.corroborated)
        c["over_cap"] = len(self.over_cap())
        return dict(c)

    def over_cap(self) -> list[str]:
        out = [f"{a}: {n} fetches reported, plan cap {self.caps[a]}" for a, n in sorted(self.fetches.items())
               if a in self.caps and n > self.caps[a]]
        for (aid, atype), n in sorted(self.toollog.items()):
            role = "verifier" if atype == "mc-verifier" else "researcher"
            if role in self.role_max and n > self.role_max[role]:
                out.append(f"hook agent {aid} ({atype}): {n} fetches logged, largest {role} cap {self.role_max[role]}")
        return out


def ledger_spawned(ledger_path: Path, since: str | None = None) -> set[str]:
    """Agent IDs with a closed ledger row, accepted or returned, with a token total: evidence they ran as their own
    agent. `since` (ISO time) additionally requires started_at at or after it."""
    cut = datetime.fromisoformat(since.replace("Z", "+00:00")).replace(tzinfo=None) if since else None
    with open(ledger_path, newline="", encoding="utf-8") as fh:
        out = set()
        for r in csv.DictReader(fh):
            if not (r.get("ended_at") and r.get("outcome") in SPAWNED_OUTCOMES and (r.get("total_tokens") or "0") != "0"):
                continue
            if cut and datetime.fromisoformat(r["started_at"].replace("Z", "+00:00")).replace(tzinfo=None) < cut:
                continue
            out.add(r["agent_id"])
        return out


def token_cost(agg: "Aggregate", ledger_path: Path) -> dict:
    """Tokens spent by the agents in this aggregate (authors and applied verifiers) per verified finding."""
    agents = {a for m in agg.merged for a in m.agents} | {v["verifier_id"] for m in agg.merged for v in m.verdicts}
    total = 0
    seen: set[str] = set()
    with open(ledger_path, newline="", encoding="utf-8") as fh:
        for r in csv.DictReader(fh):
            if r["agent_id"] in agents:
                seen.add(r["agent_id"])
                if r.get("total_tokens"):
                    total += int(r["total_tokens"])
    verified = sum(1 for m in agg.merged if m.verdict == "verified")
    return {"agents": len(agents), "tokens": total, "verified": verified,
            "tokens_per_verified": round(total / verified) if verified else None,
            "agents_without_row": sorted(agents - seen)}


def _bound_id(path: Path, bind: dict[str, str] | None) -> str | None:
    if bind is None:
        return None
    p = Path(path).as_posix()
    for out, agent in bind.items():
        if p == out or p.endswith("/" + out):
            return agent
    return ""


def read_toollog(path: Path, plan_ids: set[str] | None = None) -> dict[tuple[str, str], int]:
    """Allowed (not blocked) fetch calls per (hook agent_id, agent_type) from .mc-swarm/toollog.jsonl. With
    `plan_ids` only lines of those plans count (FREV-03: the log may hold an earlier swarm's lines)."""
    out: dict[tuple[str, str], int] = defaultdict(int)
    for _, obj, err in read_jsonl(path):
        if err or obj.get("blocked"):
            continue
        if plan_ids is not None and obj.get("plan_id") not in plan_ids:
            continue
        out[(str(obj.get("agent_id", "")), str(obj.get("agent_type", "")))] += 1
    return dict(out)


def aggregate(finding_files: list[Path], verdict_files: list[Path] = (), spawned: set[str] | None = None,
              bind: dict[str, str] | None = None, schema: dict | None = None, caps: dict[str, int] | None = None,
              role_max: dict[str, int] | None = None, toollog: Path | None = None,
              plan_ids: set[str] | None = None) -> Aggregate:
    """spawned: if given, verdicts count only from verifiers in this set (see ledger_spawned).
    bind: plan output path -> worker ID (plan.output_owners); if given, every row must carry the ID of the worker
    the plan assigned that file to, so an agent cannot write findings or verdicts under another agent's ID.
    schema: the plan's data-collection schema; data points outside it are rejected.
    caps, role_max, toollog: fetch accounting (summary lines, plan caps, the guard hook's log)."""
    invalid: list[str] = []
    fetches: dict[str, int] = {}
    by_key: dict[tuple, Merged] = {}
    by_id: dict[str, Merged] = {}

    def take_summary(path, n, obj, owner, who_field="agent_id"):
        problems = check_summary(obj)
        if not problems and owner and obj["agent_id"] != owner:
            problems = [f"agent_id {obj['agent_id']} but the plan assigns this file to {owner}"]
        if not problems and obj["agent_id"] in fetches:
            problems = [f"second summary line for {obj['agent_id']}"]
        if problems:
            invalid.extend(f"{path}:{n}: {p}" for p in problems)
        else:
            fetches[obj["agent_id"]] = obj["fetches_used"]

    for path in finding_files:
        owner = _bound_id(path, bind)
        if owner == "":
            invalid.append(f"{path}: not an output in the plan; file ignored")
            continue
        for n, f, err in read_jsonl(path):
            if f is not None and _is_summary(f):
                take_summary(path, n, f, owner)
                continue
            problems = [err] if err else check_finding(f, schema)
            if not problems and owner and f["agent_id"] != owner:
                problems = [f"agent_id {f['agent_id']} but the plan assigns this file to {owner}"]
            if not problems and f["finding_id"] in by_id:
                problems = [f"finding_id {f['finding_id']} already used"]
            if problems:
                invalid += [f"{path}:{n}: {p}" for p in problems]
                continue
            if f["status"] == "supported":
                key = ("s", _norm_text(f["claim"]), normalize_url(f["url"]), _norm_text(f["quote"]),
                       str(f.get("value", "")), norm_key(f.get("key", "")), str(f.get("unit", "")),
                       str(f.get("as_of", "")), _dims_tuple(f))
            else:
                key = ("g", _norm_text(f["subquestion"]), _norm_text(f["claim"]))
            m = by_key.setdefault(key, Merged(finding=f))
            m.finding_ids.append(f["finding_id"])
            if f["agent_id"] not in m.agents:
                m.agents.append(f["agent_id"])
            by_id[f["finding_id"]] = m
    orphans = []
    applied = 0
    for path in verdict_files:
        owner = _bound_id(path, bind)
        if owner == "":
            invalid.append(f"{path}: not an output in the plan; file ignored")
            continue
        for n, v, err in read_jsonl(path):
            if v is not None and _is_summary(v):
                take_summary(path, n, v, owner)
                continue
            problems = [err] if err else check_verdict(v)
            if not problems and owner and v["verifier_id"] != owner:
                problems = [f"verifier_id {v['verifier_id']} but the plan assigns this file to {owner}"]
            if problems:
                invalid += [f"{path}:{n}: {p}" for p in problems]
                continue
            m = by_id.get(v["finding_id"])
            if m is None:
                orphans.append(f"{path}:{n}: no finding {v['finding_id']}")
                continue
            if spawned is not None and v["verifier_id"] not in spawned:
                invalid.append(f"{path}:{n}: {v['verifier_id']} has no closed ledger row with tokens; verdict ignored")
                continue
            # a verdict from the finding's own author does not count (independent verification only)
            if v["verifier_id"] in m.agents:
                invalid.append(f"{path}:{n}: {v['verifier_id']} verified its own finding; ignored")
                continue
            m.verdicts.append(v)
            applied += 1
    merged = list(by_key.values())
    # corroboration: one fact, two different agents, two different normalised URLs
    facts: dict[tuple, list[Merged]] = defaultdict(list)
    for m in merged:
        f = m.finding
        if f["status"] != "supported":
            continue
        fid = ("d", norm_key(f["key"]), _dims_tuple(f), str(f.get("as_of", "")), str(f["value"])) if "value" in f \
            else ("t", _norm_text(f["claim"]))
        facts[fid].append(m)
    for ms in facts.values():
        if len({a for m in ms for a in m.agents}) >= 2 and len({normalize_url(m.finding["url"]) for m in ms}) >= 2:
            for m in ms:
                m.corroborated = True
    # conflicts: same key, dims and as_of, different value or unit; a refuted or mismatched point takes no part
    groups: dict[tuple, list[Merged]] = defaultdict(list)
    for m in merged:
        f = m.finding
        if f["status"] == "supported" and "value" in f and m.verdict not in NEGATIVE:
            groups[(norm_key(f["key"]), _dims_tuple(f), str(f.get("as_of", "")))].append(m)
    conflicts = {k: ms for k, ms in groups.items()
                 if len({(str(m.finding["value"]), m.finding.get("unit")) for m in ms}) > 1}
    agg = Aggregate(merged, conflicts, invalid, orphans, fetches=fetches, caps=dict(caps or {}),
                    role_max=dict(role_max or {}), verdicts_applied=applied)
    if toollog is not None and Path(toollog).exists():
        agg.toollog = read_toollog(Path(toollog), plan_ids)
    return agg


def _fmt_dims(f: dict) -> str:
    d = f.get("dims") if isinstance(f.get("dims"), dict) else {}
    return (" [" + ", ".join(f"{_one_line(k)}={_one_line(v)}" for k, v in sorted(d.items())) + "]") if d else ""


def render_markdown(agg: Aggregate, title: str, cost: dict | None = None) -> str:
    c = agg.counts()
    out = [f"# {title}", "",
           "Aggregated by `mch aggregate` (ADR 0002). Each line is one finding with its source; "
           "status in brackets. `unverified` means no independent verifier checked it yet. `corroborated` means two "
           "different agents cite two different pages for the same fact.", "",
           "Counts: " + ", ".join(f"{k} {v}" for k, v in sorted(c.items())), ""]
    if cost:
        per = f"{cost['tokens_per_verified']:,}" if cost["tokens_per_verified"] is not None else "cannot be computed (no verified finding)"
        out += [f"Cost: {cost['tokens']:,} tokens across {cost['agents']} agents (estimated, ledger totals); "
                f"{cost['verified']} verified findings; tokens per verified finding: {per}."
                + (f" No ledger row for: {', '.join(cost['agents_without_row'])}." if cost["agents_without_row"] else ""), ""]
    by_sq: dict[str, list[Merged]] = defaultdict(list)
    for m in agg.merged:
        by_sq[m.finding["subquestion"]].append(m)
    for sq in sorted(by_sq):
        out += [f"## {_one_line(sq)}", ""]
        for m in by_sq[sq]:
            f = {k: (_one_line(v) if isinstance(v, str) else v) for k, v in m.finding.items()}
            who = ", ".join(m.agents)
            if m.verdict == "gap":
                tail = "" if CANNOT_CONFIRM.lower() in f["claim"].lower() else f" {CANNOT_CONFIRM}"
                out.append(f"- {f['claim']}{tail} ({who})")
                continue
            dp = f" Data point: {f['key']}{_fmt_dims(m.finding)} = {f['value']}{(' ' + f['unit']) if f.get('unit') else ''}" \
                 f"{(' as of ' + str(f['as_of'])) if f.get('as_of') else ''}." if "value" in f else ""
            lic = f" Licence: {f['license_note']}." if f.get("license_note") else ""
            tag = f"[{m.verdict}{', corroborated' if m.corroborated else ''}]"
            out.append(f"- {tag} {f['claim']}{dp} Source: {f['source_title']}, {f['url']}, "
                       f"retrieved {str(f['retrieved_at'])[:10]}. Quote: \"{f['quote']}\""
                       f"{' (quote via WebFetch summary)' if f.get('via') == 'webfetch' else ''}{lic} ({who})")
        out.append("")
    if agg.conflicts:
        out += ["## Sources disagree", "", "Stated side by side; not resolved by vote.", ""]
        for (key, dims, as_of), ms in sorted(agg.conflicts.items()):
            dtxt = (" [" + ", ".join(f"{k}={v}" for k, v in dims) + "]") if dims else ""
            out.append(f"- {_one_line(key)}{dtxt}{(' as of ' + _one_line(as_of)) if as_of else ''}:")
            for m in ms:
                f = {k: (_one_line(v) if isinstance(v, str) else v) for k, v in m.finding.items()}
                out.append(f"  - {f['value']} {f.get('unit') or ''} per {f['source_title']}, {f['url']} [{m.verdict}]")
        out.append("")
    if agg.fetches or agg.toollog:
        out += ["## Fetch use", "", "From each worker's summary line and the guard hook's log (`.mc-swarm/toollog.jsonl`); "
                "a worker's own count is its report, the hook log is a count of calls the hook saw.", ""]
        for a, n in sorted(agg.fetches.items()):
            cap = agg.caps.get(a)
            out.append(f"- {a}: {n} fetches reported" + (f" of cap {cap}" + (" (OVER CAP)" if n > cap else "") if cap is not None else ""))
        for (aid, atype), n in sorted(agg.toollog.items()):
            role = "verifier" if atype == "mc-verifier" else "researcher"
            cap = agg.role_max.get(role)
            out.append(f"- hook agent {_one_line(aid)} ({_one_line(atype)}): {n} calls logged"
                       + (f", largest {role} cap {cap}" + (" (OVER CAP)" if n > cap else "") if cap is not None else ""))
        out.append(f"- total reported: {sum(agg.fetches.values())}; total logged: {sum(agg.toollog.values())}")
        out.append("")
    if agg.invalid or agg.orphan_verdicts:
        out += ["## Rows not used", ""] + [f"- {_one_line(x)}" for x in agg.invalid + agg.orphan_verdicts] + [""]
    return "\n".join(out)


DATA_COLUMNS_HEAD = ["key", "value", "unit", "as_of"]
DATA_COLUMNS_TAIL = ["claim", "source_title", "url", "retrieved_at", "license_note", "agent_ids", "finding_ids", "verdict",
                     "in_conflict", "corroborated"]
DATA_COLUMNS = DATA_COLUMNS_HEAD + DATA_COLUMNS_TAIL  # plus one column per dim, between as_of and claim


def data_dim_names(agg: Aggregate, schema: dict | None = None) -> list[str]:
    if schema:
        return sorted({d for spec in schema.get("keys", {}).values() for d in spec.get("dims", [])})
    return sorted({k for m in agg.merged if isinstance(m.finding.get("dims"), dict) for k in m.finding["dims"]})


def render_data_csv(agg: Aggregate, include_negative: bool = False, schema: dict | None = None) -> str:
    """Data points with their provenance, for a WC to review. Not a load into core tables (that is a collector's job).
    Refuted and quote-mismatched points are left out unless include_negative. One column per dim."""
    conflict_ids = {id(m) for ms in agg.conflicts.values() for m in ms}
    dims = data_dim_names(agg, schema)
    buf = io.StringIO()
    w = csv.writer(buf, lineterminator="\n")
    w.writerow(DATA_COLUMNS_HEAD + dims + DATA_COLUMNS_TAIL)
    for m in agg.merged:
        f = m.finding
        if f["status"] != "supported" or "value" not in f or (m.verdict in NEGATIVE and not include_negative):
            continue
        d = f.get("dims") if isinstance(f.get("dims"), dict) else {}
        w.writerow([_cell(x) for x in (f["key"], f["value"], f.get("unit", ""), f.get("as_of", ""),
                    *[d.get(k, "") for k in dims], f["claim"], f["source_title"], f["url"], str(f["retrieved_at"])[:10],
                    f.get("license_note", ""), ";".join(m.agents), ";".join(m.finding_ids), m.verdict,
                    "true" if id(m) in conflict_ids else "false", "true" if m.corroborated else "false")])
    return buf.getvalue()


def verification_queue(agg: Aggregate, limit: int | None = None) -> list[dict]:
    """Supported findings that still need an independent check, data points first, then those with one reporter."""
    todo = [m for m in agg.merged if m.verdict in ("unverified", "unreachable")]  # unreachable: retry once
    todo.sort(key=lambda m: ("value" not in m.finding, len(m.agents)))
    rows = [{"finding_id": m.finding_ids[0], "claim": m.finding["claim"], "url": m.finding["url"],
             "quote": m.finding["quote"], "authors": m.agents} for m in todo]
    return rows[:limit] if limit else rows


def split_queue(rows: list[dict], size: int = 30) -> list[list[dict]]:
    """Chunks of at most `size` rows: one verifier each (ADR 0002: at most 30 findings per verifier)."""
    if size < 1:
        raise ValueError("queue split size must be at least 1")
    return [rows[i:i + size] for i in range(0, len(rows), size)]
