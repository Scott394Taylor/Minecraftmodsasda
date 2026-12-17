"""Tests for ids (depth, tiers, reservation), the 17-column ledger (start, end, amend, check, lock) and briefs.

Temp ledgers only; the real ledger is read, never written, in `test_real_ledger_checks_pass`.
"""
import csv
import json
import os
import time
from concurrent.futures import ProcessPoolExecutor

import pytest

from mch import main
from mcharness.ledger import BASE_COLUMNS, COLUMNS, LEDGER_PATH
from mcharness import briefs, ids, ledger


def make_brief(root, aid="3-AA-MAR-XX", parent="2-WC-MAR", **kw):
    d = root / "ops" / "briefs"
    d.mkdir(parents=True, exist_ok=True)
    (d / f"{aid}.md").write_text(briefs.scaffold(aid, parent, "t", "an objective long enough", "t",
                                                 output="ops/research/x/a.jsonl", inputs="the swarm plan and pages",
                                                 fetch_cap=5, **kw))


@pytest.fixture
def led(tmp_path):
    make_brief(tmp_path)
    p = tmp_path / "ops" / "agent_ledger.csv"
    p.write_text(",".join(COLUMNS) + "\n")
    return p


def read(p):
    return list(csv.DictReader(open(p, newline="")))


# ---------- ids ----------
def test_check_parent_depth_and_deviation_rules():
    child, parent = "4-WA-SRC-VER-01", "2-WC-SRC"
    assert any("skips a tier" in p for p in ids.check_parent(child, parent))
    assert ids.check_parent(child, parent, depth=1) == []
    assert any("skips a tier" in p for p in ids.check_parent(child, parent, depth=2))
    assert ids.check_parent(child, parent, depth=2, deviation=True) == []
    assert any("domain" in p for p in ids.check_parent("4-WA-GEO-VER-01", parent, depth=1))  # other rules stay


def test_cli_id_check_depth_and_deviation(capsys):
    assert main(["id-check", "4-WA-HARN-INSP-01", "--parent", "2-WC-HARN-UPG"]) == 1
    assert main(["id-check", "4-WA-HARN-INSP-01", "--parent", "2-WC-HARN-UPG", "--depth", "1"]) == 0
    assert main(["id-check", "4-WA-HARN-INSP-01", "--parent", "2-WC-HARN-UPG", "--depth", "2"]) == 1
    assert main(["id-check", "4-WA-HARN-INSP-01", "--parent", "2-WC-HARN-UPG", "--depth", "2", "--deviation"]) == 0


def test_next_child_id_wa_under_wc_and_tier_rules():
    assert ids.next_child_id("2-WC-MAR", "RES", [], tier=4) == "4-WA-MAR-RES-01"
    assert ids.next_child_id("2-WC-MAR", "RES", ["4-WA-MAR-RES-01", "4-WA-MAR-RES-02"], tier=4) == "4-WA-MAR-RES-03"
    assert ids.next_child_id("2-WC-HARN-UPG", "INSP", ["4-WA-HARN-INSP-01"], tier=4) == "4-WA-HARN-INSP-02"  # WC function code is not part of a WA ID
    assert ids.next_child_id("2-WC-MAR", "", [], tier=4) == "4-WA-MAR-01"
    assert ids.next_child_id("2-WC-MAR", "", ["4-WA-MAR-RES-01"], tier=4) == "4-WA-MAR-01"  # another function's ID does not count
    assert ids.next_child_id("3-AA-MAR-AIS", "", ["4-WA-MAR-AIS-01"]) == "4-WA-MAR-AIS-02"
    for bad in (dict(function=""), dict(function="a1")):
        with pytest.raises(ids.AgentIdError, match="needs --function"):
            ids.next_child_id("2-WC-MAR", **bad, existing=[])
    with pytest.raises(ids.AgentIdError):
        ids.next_child_id("3-AA-MAR-AIS", "XX", [], tier=3)  # an AA cannot spawn a tier 3 agent


def test_cli_next_id_tier_and_reserve(tmp_path, monkeypatch, capsys):
    (tmp_path / "ops" / "briefs").mkdir(parents=True)
    (tmp_path / "ops" / "agent_ledger.csv").write_text(",".join(COLUMNS) + "\n")
    (tmp_path / "ops" / "briefs" / "plan.json").write_text(json.dumps({"workers": [{"agent_id": "4-WA-MAR-RES-01"}]}))
    monkeypatch.setattr("mcharness.commands._root", lambda: tmp_path)
    assert main(["next-id", "--parent", "2-WC-MAR", "--function", "RES", "--tier", "4"]) == 0
    assert capsys.readouterr().out.strip() == "4-WA-MAR-RES-02"  # the planned ID is not reissued
    assert main(["next-id", "--parent", "2-WC-MAR", "--function", "RES", "--tier", "4", "--reserve"]) == 0
    assert "4-WA-MAR-RES-02 (reserved" in capsys.readouterr().out
    assert main(["next-id", "--parent", "2-WC-MAR", "--function", "RES", "--tier", "4", "--reserve"]) == 0
    assert "4-WA-MAR-RES-03 (reserved" in capsys.readouterr().out  # two callers never get the same ID
    res = tmp_path / "ops" / "briefs" / "4-WA-MAR-RES-02.md"
    assert res.read_text().startswith("# RESERVED")
    # brief-new replaces a reservation but never a real brief
    args = ["brief-new", "--agent-id", "4-WA-MAR-RES-02", "--parent", "2-WC-MAR", "--title", "t", "--objective",
            "an objective long enough", "--task-type", "r", "--fetch-cap", "3", "--deviation", "--output", "ops/research/x/a.jsonl",
            "--inputs", "the swarm plan and pages"]
    assert main(args) == 0 and not res.read_text().startswith("# RESERVED")
    assert main(args) == 1
    assert main(["next-id", "--parent", "2-WC-MAR"]) == 1  # tier 3 without --function: a FAIL line, not a traceback


# ---------- ledger: header migration, start, end, amend ----------
def test_ledger_reads_16_columns_and_writes_17(tmp_path):
    make_brief(tmp_path)
    p = tmp_path / "ops" / "agent_ledger.csv"
    p.write_text(",".join(BASE_COLUMNS) + "\n" + "1-CC,owner,1,claude-opus-5-5,owner-order-x,t,2026-12-14T20:15:18Z,2026-12-14T20:30:00Z,,,,accepted,1,P1,true,\n")
    ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=p)
    text = p.read_text().splitlines()
    assert text[0].split(",") == COLUMNS and len(text) == 3 and text[1].endswith("true,,")  # old row got an empty model_reason


def test_start_validations(led):
    base = dict(parent_id="2-WC-MAR", brief_id="ops/briefs/3-AA-MAR-XX.md", task_type="t", path=led)
    with pytest.raises(ledger.LedgerError, match="not a full model ID"):
        ledger.start("3-AA-MAR-XX", model="", **base)
    with pytest.raises(ledger.LedgerError, match="not a full model ID"):
        ledger.start("3-AA-MAR-XX", model="gpt", **base)
    with pytest.raises(ledger.LedgerError, match="task_type"):
        ledger.start("3-AA-MAR-XX", model="sonnet", **{**base, "task_type": " "})
    assert ledger.resolve_model("haiku") == "claude-haiku-5-5" and ledger.resolve_model("claude-opus-5-5") == "claude-opus-5-5"
    r = ledger.start("3-AA-MAR-XX", model="opus", model_reason="needs judgement", **base)
    assert r["model"] == "claude-opus-5-5" and r["model_reason"] == "needs judgement"
    assert read(led)[0]["model_reason"] == "needs judgement"


def test_start_requires_the_agents_own_checked_brief(led, tmp_path):
    other = tmp_path / "ops" / "briefs" / "3-AA-MAR-YY.md"
    other.write_text("junk")
    with pytest.raises(ledger.LedgerError, match="not 3-AA-MAR-YY's brief|fails brief-check"):
        ledger.start("3-AA-MAR-YY", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-YY.md", "t", path=led)
    with pytest.raises(ledger.LedgerError, match="not 4-WA-MAR-ZZ-01's brief"):
        ledger.start("4-WA-MAR-ZZ-01", "3-AA-MAR-XX", "haiku", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)  # another agent's brief
    other.write_text("`3-AA-MAR-YY` objective inputs")  # right name, no sections
    with pytest.raises(ledger.LedgerError, match="fails brief-check"):
        ledger.start("3-AA-MAR-YY", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-YY.md", "t", path=led)
    other.write_text("# Brief\n1. **Agent ID and parent:** `3-AA-MAR-YY`, sonnet, reporting to `2-WC-MAR`\n"
                     "2. **Objective:** old style brief\n3. **Inputs:** things\n4. **Deliverable:** report\n"
                     "5. **Acceptance criteria:** ok\n6. **Budget:** small\n7. **Escalate if:** stuck\n")
    ledger.start("3-AA-MAR-YY", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-YY.md", "t", path=led, lenient_brief=True)


def test_end_warns_without_tokens_and_amend_corrects(led):
    ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    row = ledger.end("3-AA-MAR-XX", "accepted", path=led)
    assert "closed without --total-tokens" in ledger.end_warnings(row)[0]
    old, new = ledger.amend("3-AA-MAR-XX", total_tokens=4242, path=led)
    assert old["total_tokens"] == "" and new["total_tokens"] == "4242" and read(led)[0]["total_tokens"] == "4242"
    ledger.amend("3-AA-MAR-XX", outcome="returned", model_reason="why", path=led)
    assert read(led)[0]["outcome"] == "returned" and read(led)[0]["model_reason"] == "why"
    with pytest.raises(ledger.LedgerError, match="nothing to amend"):
        ledger.amend("3-AA-MAR-XX", path=led)
    with pytest.raises(ledger.LedgerError, match="no closed row"):
        ledger.amend("3-AA-MAR-QQ", total_tokens=1, path=led)
    with pytest.raises(ledger.LedgerError, match="outcome"):
        ledger.amend("3-AA-MAR-XX", outcome="done", path=led)


def test_amend_picks_the_attempt_and_leaves_open_rows(led):
    ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    ledger.end("3-AA-MAR-XX", "returned", 0, path=led)
    ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    ledger.amend("3-AA-MAR-XX", attempt=1, total_tokens=99, path=led)
    r = read(led)
    assert r[0]["total_tokens"] == "99" and r[1]["ended_at"] == "" and r[1]["total_tokens"] == ""


def test_cli_ledger_commands(led, capsys):
    f = ["--ledger-file", str(led)]
    assert main(["ledger-start", "--agent-id", "3-AA-MAR-XX", "--parent", "2-WC-MAR", "--model", "opus",
                 "--brief", "ops/briefs/3-AA-MAR-XX.md", "--task-type", "t", *f]) == 0
    out = capsys.readouterr().out
    assert "claude-opus-5-5" in out and "WARN 2-WC-MAR has no ledger row" in out and "give --model-reason" in out
    assert main(["ledger-end", "--agent-id", "3-AA-MAR-XX", "--outcome", "accepted", *f]) == 0
    assert "WARN 3-AA-MAR-XX: closed without --total-tokens" in capsys.readouterr().out
    assert main(["ledger-amend", "--agent-id", "3-AA-MAR-XX", "--total-tokens", "77", *f]) == 0
    assert "total_tokens: '' -> '77'" in capsys.readouterr().out
    assert main(["ledger-check", str(led)]) == 0
    out = capsys.readouterr().out
    assert "WARN" in out and "no model_reason" in out
    assert main(["ledger-check", str(led), "--strict-warnings"]) == 1
    assert main(["ledger-check", str(led.parent / "nope.csv")]) == 1  # missing file: a FAIL line


# ---------- ledger-check ----------
LINE = "{aid},{parent},{tier},{model},ops/briefs/{aid}.md,t,{start},{end},,,,{outcome},{attempt},,true,{tokens},{reason}\n"


def row(aid="3-AA-MAR-XX", parent="2-WC-MAR", tier="3", model="claude-sonnet-5-5", start="2026-12-17T10:00:00Z",
        end="2026-12-17T10:05:00Z", outcome="accepted", attempt="1", tokens="100", reason=""):
    return LINE.format(**locals())


def check(tmp_path, *lines, header=COLUMNS, **kw):
    p = tmp_path / "l.csv"
    p.write_text(",".join(header) + "\n" + "".join(lines))
    return ledger.check(p, **kw)


def test_check_clean_ledger(tmp_path):
    e, w = check(tmp_path, row(aid="2-WC-MAR", parent="1-CC", tier="2", tokens=""), row(aid="1-CC", parent="owner", tier="1", tokens=""),
                 row())
    assert e == [] and w == []


def test_check_errors(tmp_path):
    cases = {
        "header differs": dict(header=["agent_id"]),
        "does not match": [row(aid="banana")],
        "tier column": [row(tier="4")],
        "before started_at": [row(start="2026-12-17T10:05:00Z", end="2026-12-17T10:00:00Z")],
        "not an ISO timestamp": [row(start="yesterday")],
        "ended row has outcome": [row(outcome="")],
        "2 open rows": [row(end="", outcome="", attempt="1"), row(end="", outcome="", attempt="2")],
        "not consecutive": [row(attempt="2")],
        "not a non-negative integer": [row(tokens="12x")],
        "domain": [row(parent="2-WC-GEO")],
        "model is empty": [row(model="")],
        "open row has outcome": [row(end="", outcome="accepted")],
    }
    for needle, lines in cases.items():
        kw = lines if isinstance(lines, dict) else {}
        e, _ = check(tmp_path, *([] if kw else lines), **kw)
        assert any(needle in x for x in e), (needle, e)


def test_check_warnings(tmp_path):
    from datetime import datetime
    now = datetime(2026, 12, 17, 18, 0, 0)
    e, w = check(tmp_path, row(aid="4-WA-MAR-RES-01", parent="3-AA-MAR-XX", tier="4", model="claude-haiku-5-5", tokens=""),
                 row(aid="3-AA-MAR-YY", model="claude-opus-5-5"), row(aid="3-AA-MAR-ZZ", model="claude-opus-5-5", reason="hard"),
                 row(aid="3-AA-MAR-OO", start="2026-12-17T10:00:00Z", end="", outcome="", tokens=""),
                 row(aid="3-AA-MAR-PP", model="gpt-9"), now=now, max_open_minutes=120)
    assert e == []
    joined = "\n".join(w)
    assert "4-WA-MAR-RES-01): ended without total_tokens" in joined
    assert "3-AA-MAR-YY): model claude-opus-5-5 is not the tier 3 default" in joined
    assert not any("3-AA-MAR-ZZ" in x and "model_reason" in x for x in w)  # a model_reason silences the warning
    assert "3-AA-MAR-OO): open for 480 minutes" in joined
    assert "parent 3-AA-MAR-XX has no ledger row" in joined and "not a full claude-* ID" in joined
    # a WA directly under a WC (spawn depth 1, ADR 0002) is not an error
    e, _ = check(tmp_path, row(aid="4-WA-MAR-RES-01", parent="2-WC-MAR", tier="4", model="claude-haiku-5-5"))
    assert e == []


def test_check_accepts_16_column_header(tmp_path):
    p = tmp_path / "l.csv"
    p.write_text(",".join(BASE_COLUMNS) + "\n" + row().rsplit(",", 1)[0] + "\n")
    assert ledger.check(p)[0] == []


def test_real_ledger_checks_pass():
    errors, _warnings = ledger.check(LEDGER_PATH)
    assert errors == []
    assert main(["ledger-check"]) == 0
    assert read(LEDGER_PATH) and list(read(LEDGER_PATH)[0]) in (COLUMNS, BASE_COLUMNS)


# ---------- lock: pid, age, staleness (ICODE-24), and concurrency ----------
def test_lock_file_holds_pid_and_is_released(led):
    seen = {}
    with ledger._locked(led):
        seen["text"] = led.with_suffix(".csv.lock").read_text()
    assert seen["text"].split()[0] == str(os.getpid()) and not led.with_suffix(".csv.lock").exists()


def test_fresh_lock_is_respected_and_stale_lock_removed(led):
    lock = led.with_suffix(".csv.lock")
    lock.write_text(f"{os.getpid()} now\n")  # alive pid, fresh
    with pytest.raises(ledger.LedgerError, match="held for over"):
        with ledger._locked(led, timeout=0.3):
            pass
    old = time.time() - 3600
    os.utime(lock, (old, old))  # old but its pid (ours) is alive: still respected
    with pytest.raises(ledger.LedgerError, match="held for over"):
        with ledger._locked(led, timeout=0.3):
            pass
    lock.write_text("99999999 2026-01-01T00:00:00Z\n")  # old and the pid is not running: stale
    os.utime(lock, (old, old))
    ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    assert not lock.exists() and len(read(led)) == 1
    lock.write_text("garbage")  # unreadable owner and old
    os.utime(lock, (old, old))
    assert ledger._lock_is_stale(lock)
    lock.unlink()


def test_clear_stale_gives_back_a_lock_that_was_replaced_meanwhile(led, monkeypatch):  # FREV-17
    lock = led.with_suffix(".csv.lock")
    old = time.time() - 3600
    lock.write_text("99999999 2026-01-01T00:00:00Z\n")
    os.utime(lock, (old, old))
    real_replace = os.replace

    def racy(src, dst):  # between the judgement and the move another process swaps in its fresh lock
        lock.write_text(f"{os.getpid()} fresh\n")
        real_replace(src, dst)

    monkeypatch.setattr(os, "replace", racy)
    assert ledger._clear_stale(lock) is True
    monkeypatch.setattr(os, "replace", real_replace)
    assert lock.exists() and lock.read_text().startswith(str(os.getpid()))  # the fresh lock is back
    assert not list(led.parent.glob("*.stale.*"))
    lock.unlink()
    lock.write_text("99999999 x\n")
    os.utime(lock, (old, old))
    assert ledger._clear_stale(lock) is True and not lock.exists()


LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWX"


def _start_one(args):
    path, i = args
    aid = f"3-AA-MAR-CC{LETTERS[i]}"
    ledger.start(aid, "2-WC-MAR", "sonnet", f"ops/briefs/{aid}.md", "t", path=path)
    return i


def test_concurrent_starts_lose_no_rows(led):
    n = 12
    for i in range(n):
        make_brief(led.parent.parent, aid=f"3-AA-MAR-CC{LETTERS[i]}")
    with ProcessPoolExecutor(max_workers=6) as ex:
        list(ex.map(_start_one, [(led, i) for i in range(n)]))
    assert len(read(led)) == n


# ---------- briefs ----------
def test_brief_scaffold_per_kind_and_depth():
    v = briefs.scaffold("4-WA-MAR-VER-01", "2-WC-MAR", "t", "verify the queued findings", "verification",
                        output="ops/research/x/v.jsonl", inputs="the queue file and cited urls", kind="verdict", spawn_depth=1)
    assert "every supported line" not in v and "one verdict line per queued finding" in v
    assert "the parent runs `mch findings-check --kind verdict ops/research/x/v.jsonl`" in v
    assert "Edit no file except `ops/research/x/v.jsonl`" in v and "at most 0 sub-agents" in v and "flat swarm" in v
    assert briefs.check_text(v) == []
    o = briefs.scaffold("3-AA-MAR-FIX", "2-WC-MAR", "t", "fix the code in src", "fix", output="ops/research/x/r.md",
                        inputs="the plan and the files", kind="other", write_paths=["src/a/"], spawn_depth=3)
    assert "TODO" not in o and "Markdown report" in o and "`src/a/`" in o and "at most 5 sub-agents" in o
    assert briefs.check_text(o) == []
    f = briefs.scaffold("4-WA-MAR-RES-01", "3-AA-MAR-AIS", "t", "find the rate", "r", fetch_cap=7, output="ops/research/x/a.jsonl",
                        inputs="plan")
    assert "fetch cap 7" in f and "fetch cap 0" not in f


def test_brief_check_rejects_placeholders_and_needs_labels():
    text = "\n".join(f"{i}. **{h}:** x" for i, h in enumerate(
        ["Agent ID and parent", "Objective", "Inputs", "Deliverable", "Acceptance criteria", "Budget", "Escalate if"], 1))
    text += "\n`3-AA-MAR-XX` format stop\n"
    probs = briefs.check_text(text)
    assert sum("under 10 characters" in p for p in probs) >= 6
    assert 'deliverable has no "Output format:" label' in probs and 'budget has no "Stop point:" label' in probs
    assert not any("under 10" in p for p in briefs.check_text(text, strict=False))


def test_brief_check_against_plan(tmp_path):
    w = {"agent_id": "3-AA-MAR-XX", "parent_id": "2-WC-MAR", "model": "sonnet", "fetch_cap": 5, "output": "ops/research/x/a.jsonl"}
    text = briefs.scaffold("3-AA-MAR-XX", "2-WC-MAR", "t", "an objective long enough", "t", model="sonnet", fetch_cap=5,
                           output="ops/research/x/a.jsonl", inputs="the plan and pages")
    assert briefs.check_against_plan(text, w) == []
    bad = dict(w, parent_id="2-WC-GEO", model="opus", fetch_cap=9, output="ops/research/x/b.jsonl")
    probs = briefs.check_against_plan(text, bad)
    assert len(probs) == 4 and any("fetch cap 5 differs from the plan's 9" in p for p in probs)
    f = tmp_path / "3-AA-MAR-XX.md"
    f.write_text(text)
    pf = tmp_path / "plan.json"
    pf.write_text(json.dumps({"workers": [bad]}))
    assert main(["brief-check", str(f), "--plan", str(pf)]) == 1
    pf.write_text(json.dumps({"workers": [w]}))
    assert main(["brief-check", str(f), "--plan", str(pf)]) == 0


def test_cli_brief_new_needs_fetch_cap_for_findings(tmp_path, capsys):
    out = tmp_path / "b.md"
    base = ["brief-new", "--agent-id", "4-WA-MAR-RES-01", "--parent", "3-AA-MAR-AIS", "--title", "t", "--objective",
            "an objective long enough", "--task-type", "r", "--out", str(out)]
    assert main(base) == 1 and "--fetch-cap is required" in capsys.readouterr().out
    assert main(base + ["--fetch-cap", "0", "--output", "ops/research/x/a.jsonl", "--inputs", "the plan and pages"]) == 0
    assert "fetch cap 0" in out.read_text()


def test_real_briefs_still_pass():
    root = LEDGER_PATH.parent / "briefs"
    found = sorted(b for b in root.glob("*.md") if not b.name.endswith(".spawn.md"))
    assert found, "no briefs in ops/briefs"
    for b in found:
        assert briefs.check_file(b) == [], b.name
