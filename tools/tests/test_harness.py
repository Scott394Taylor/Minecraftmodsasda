"""Tests for the agent harness (ADR 0002): IDs, briefs, swarm plans, findings aggregation, ledger.

All findings below are TEST FIXTURES built in the tests (example.org URLs), never real research.
"""
import csv
import json

import pytest

from mch import main
from mcharness.ledger import COLUMNS
from mcharness import briefs, findings, ids, ledger, plan


@pytest.fixture(autouse=True)
def _no_spawn_depth_env(monkeypatch):
    """plan-check reads CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH (the cloud threads set 1); tests must not depend on it."""
    monkeypatch.delenv("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", raising=False)


# ---------- ids ----------
@pytest.mark.parametrize("good", ["1-CC", "2-WC-INFRA", "3-AA-GEO-LABEL", "4-WA-SRC-VER-01", "4-WA-INFRA-DB-01"])
def test_ids_valid(good):
    ids.parse(good)


@pytest.mark.parametrize("bad", ["2-AA-MAR", "1-CC-X", "3-AA", "4-WA-src-01", "5-XX-A", "2-WC-TOOLONGX", "3-AA-MAR-1"])
def test_ids_invalid(bad):
    with pytest.raises(ids.AgentIdError):
        ids.parse(bad)


def test_parent_rules():
    assert ids.check_parent("3-AA-MAR-AIS", "2-WC-MAR") == []
    assert ids.check_parent("1-CC", "owner") == []
    assert any("domain" in p for p in ids.check_parent("3-AA-GEO-XX", "2-WC-MAR"))
    assert any("skips a tier" in p for p in ids.check_parent("4-WA-SRC-VER-01", "2-WC-SRC"))
    assert any("higher tier" in p for p in ids.check_parent("2-WC-MAR", "3-AA-MAR-XX"))


def test_next_child_id():
    assert ids.next_child_id("2-WC-MAR", "AIS", []) == "3-AA-MAR-AIS"
    assert ids.next_child_id("3-AA-MAR-AIS", "", ["4-WA-MAR-AIS-01", "4-WA-MAR-AIS-03"]) == "4-WA-MAR-AIS-04"
    with pytest.raises(ids.AgentIdError):
        ids.next_child_id("2-WC-MAR", "AIS", ["3-AA-MAR-AIS"])
    with pytest.raises(ids.AgentIdError):
        ids.next_child_id("4-WA-MAR-AIS-01", "", [])


# ---------- briefs ----------
def test_scaffold_has_todos_then_passes_when_filled():
    text = briefs.scaffold("4-WA-MAR-AIS-01", "3-AA-MAR-AIS", "t", "find the freight rate", "source-research", fetch_cap=10)
    assert "haiku" in text and "fetch cap 10" in text
    assert "TODO placeholders left" in briefs.check_text(text)  # inputs and output not given
    full = briefs.scaffold("4-WA-MAR-AIS-01", "3-AA-MAR-AIS", "t", "find the freight rate", "r", fetch_cap=10,
                           output="ops/research/x/a.jsonl", inputs="the swarm plan and the carrier pages")
    assert briefs.check_text(full) == [] and "findings-check ops/research/x/a.jsonl" in full


def test_scaffold_rejects_bad_parent_and_allows_flagged_skip():
    with pytest.raises(ValueError):
        briefs.scaffold("3-AA-GEO-XX", "2-WC-MAR", "t", "o", "x")
    with pytest.raises(ValueError):
        briefs.scaffold("4-WA-MAR-VER-01", "2-WC-MAR", "t", "o", "x")
    assert "flat swarm" in briefs.scaffold("4-WA-MAR-VER-01", "2-WC-MAR", "t", "o", "x", deviation=True)


def test_brief_check_missing_sections():
    probs = briefs.check_text("# Brief\n1. **Agent ID and parent:** `3-AA-MAR-XX`\n2. **Objective:** y")
    assert "missing section: Inputs" in probs and "missing section: Escalate if" in probs


# ---------- plan ----------
def _plan(**over):
    p = {"plan_id": "2-WC-MAR-swarm-01", "owner": "2-WC-MAR", "question": "q", "complexity": "comparison",
         "fetch_budget": 100, "spawn_depth": 3,
         "workers": [
             {"agent_id": "3-AA-MAR-LEAD", "parent_id": "2-WC-MAR", "model": "sonnet", "subquestion": "a",
              "fetch_cap": 20, "output": "ops/research/2-WC-MAR/lead.jsonl"},
             {"agent_id": "4-WA-MAR-LEAD-01", "parent_id": "3-AA-MAR-LEAD", "model": "haiku", "subquestion": "b",
              "fetch_cap": 20, "role": "verifier", "output": "ops/research/2-WC-MAR/wa01.jsonl"}]}
    p.update(over)
    return p


def test_plan_ok():
    assert plan.check(_plan()) == []


def test_plan_budget_caps_and_duplicates():
    p = _plan()
    p["workers"][1]["fetch_cap"] = 70  # verifier caps 70 > the reserve 20
    assert any("exceed the verification reserve" in e for e in plan.check(p))
    p = _plan()
    p["workers"][1]["subquestion"] = "A "
    assert any("duplicate work" in e for e in plan.check(p))
    p = _plan()
    p["workers"][1]["model"] = "sonnet"
    assert any("model_reason" in e for e in plan.check(p))
    p["workers"][1]["model_reason"] = "needs judgement"
    assert plan.check(p) == []


def test_plan_child_cap_and_sizing():
    ws = [{"agent_id": f"4-WA-MAR-LEAD-0{i}", "parent_id": "3-AA-MAR-LEAD", "model": "haiku", "subquestion": f"s{i}",
           "fetch_cap": 5, "output": f"ops/research/x/{i}.jsonl"} for i in range(1, 7)]
    lead = {"agent_id": "3-AA-MAR-LEAD", "parent_id": "2-WC-MAR", "model": "sonnet", "subquestion": "lead",
            "fetch_cap": 5, "output": "ops/research/x/lead.jsonl"}
    errs = plan.check(_plan(complexity="complex", workers=[lead] + ws))
    assert any("exceeds the cap of 5" in e for e in errs)
    assert any("should have 2-4 workers" in e for e in plan.check(_plan(workers=[lead] + ws[:4])))


def test_plan_tier_skip_needs_deviation():
    w = {"agent_id": "4-WA-MAR-VER-01", "parent_id": "2-WC-MAR", "model": "haiku", "subquestion": "v",
         "fetch_cap": 5, "role": "verifier", "output": "ops/research/x/v.jsonl"}
    p = _plan(workers=[_plan()["workers"][0], w])
    assert any("skips a tier" in e for e in plan.check(p))
    w["deviation"] = True
    assert plan.check(p) == []


def test_plan_spawn_depth_one_is_flat():
    p = _plan(spawn_depth=1)
    assert any("only the owner 2-WC-MAR can spawn" in e for e in plan.check(p))
    p["workers"][1]["parent_id"] = "2-WC-MAR"  # flat: the WC spawns the WA; the tier skip is accepted at depth 1
    assert plan.check(p) == []
    del p["spawn_depth"]  # the default is 1 (cloud project threads)
    assert plan.check(p) == []


def test_plan_output_must_stay_in_research():
    p = _plan()
    p["workers"][0]["output"] = "src/pbip/evil.py"
    assert any("under ops/research/" in e for e in plan.check(p))


# ---------- findings ----------
def F(n, agent="4-WA-MAR-LEAD-01", **kw):
    f = {"finding_id": f"{agent}#{n}", "agent_id": agent, "subquestion": "prices", "claim": "Test claim",
         "status": "supported", "source_title": "Test page", "url": "https://example.org/a",
         "retrieved_at": "2026-12-17", "quote": "test quote"}
    f.update(kw)
    return f


def write(path, rows):
    path.write_text("".join(json.dumps(r) + "\n" for r in rows), encoding="utf-8")
    return path


def test_check_finding_rules():
    assert findings.check_finding(F(1)) == []
    assert any("needs url" in e for e in findings.check_finding(F(1, url="")))
    assert any("under 25 words" in e for e in findings.check_finding(F(1, quote="w " * 25)))
    assert any("needs a key" in e for e in findings.check_finding(F(1, value=3)))
    assert any("finite number" in e for e in findings.check_finding(F(1, key="k", value="3")))
    gap = {"finding_id": "4-WA-MAR-LEAD-01#1", "agent_id": "4-WA-MAR-LEAD-01", "subquestion": "s", "claim": "c",
           "status": "cannot_confirm"}
    assert findings.check_finding(gap) == []


def test_normalize_url():
    assert findings.normalize_url("HTTPS://Example.org/a/?utm_source=x&id=2#frag") == "https://example.org/a?id=2"


def test_aggregate_merges_conflicts_and_verdicts(tmp_path):
    a = write(tmp_path / "a.jsonl", [
        F(1, claim="Brent was 70 USD", key="brent", value=70, unit="USD/bbl", as_of="2026-11"),
        F(2, claim="Other fact", url="https://example.org/b"),
        {"finding_id": "4-WA-MAR-LEAD-01#3", "agent_id": "4-WA-MAR-LEAD-01", "subquestion": "prices",
         "claim": "Freight index licence", "status": "cannot_confirm"},
    ])
    b = write(tmp_path / "b.jsonl", [
        F(1, agent="4-WA-MAR-LEAD-02", claim="brent was 70 USD!", url="https://example.org/a/?utm_x=1",
          key="brent", value=70, unit="USD/bbl", as_of="2026-11"),  # duplicate of a#1
        F(2, agent="4-WA-MAR-LEAD-02", claim="Brent was 72 USD", url="https://example.org/c",
          key="brent", value=72, unit="USD/bbl", as_of="2026-11"),  # conflict
        {"bad": "row"},
    ])
    v = write(tmp_path / "v.jsonl", [
        {"finding_id": "4-WA-MAR-LEAD-02#1", "verifier_id": "4-WA-MAR-VER-01", "verdict": "verified", "checked_at": "2026-12-17"},
        {"finding_id": "4-WA-MAR-LEAD-01#2", "verifier_id": "4-WA-MAR-VER-01", "verdict": "verified", "checked_at": "2026-12-17"},
        {"finding_id": "4-WA-MAR-LEAD-01#2", "verifier_id": "4-WA-MAR-VER-02", "verdict": "refuted", "checked_at": "2026-12-17"},
        {"finding_id": "4-WA-MAR-LEAD-02#2", "verifier_id": "4-WA-MAR-LEAD-02", "verdict": "verified", "checked_at": "2026-12-17"},
        {"finding_id": "nope#1", "verifier_id": "4-WA-MAR-VER-01", "verdict": "verified", "checked_at": "2026-12-17"},
    ])
    agg = findings.aggregate([a, b], [v])
    c = agg.counts()
    assert c["findings"] == 4 and c["duplicates_merged"] == 1
    assert c["verified"] == 1 and c["refuted"] == 1 and c["gap"] == 1 and c["unverified"] == 1
    assert c["conflicts"] == 1
    assert any("verified its own finding" in x for x in agg.invalid)  # self-verification ignored
    assert len(agg.orphan_verdicts) == 1
    merged = [m for m in agg.merged if "value" in m.finding and m.finding["value"] == 70][0]
    assert merged.agents == ["4-WA-MAR-LEAD-01", "4-WA-MAR-LEAD-02"]
    md = findings.render_markdown(agg, "T")
    assert "## Sources disagree" in md and "I cannot confirm this." in md and "[refuted] Other fact" in md
    rows = list(csv.DictReader(findings.render_data_csv(agg).splitlines()))
    assert [r["value"] for r in rows] == ["70", "72"] and all(r["in_conflict"] == "true" for r in rows)
    q = findings.verification_queue(agg)
    assert [r["finding_id"] for r in q] == ["4-WA-MAR-LEAD-02#2"]


def test_check_file_reports_line_numbers_and_dupes(tmp_path):
    p = write(tmp_path / "f.jsonl", [F(1), F(1)])
    with open(p, "a") as fh:
        fh.write("not json\n")
    errs = findings.check_file(p)
    assert any(":2: duplicate finding_id" in e for e in errs) and any(":3: invalid JSON" in e for e in errs)


# ---------- ledger ----------
@pytest.fixture
def led(tmp_path):
    (tmp_path / "ops" / "briefs").mkdir(parents=True)
    (tmp_path / "ops" / "briefs" / "3-AA-MAR-XX.md").write_text(briefs.scaffold(
        "3-AA-MAR-XX", "2-WC-MAR", "t", "an objective long enough", "t", output="ops/research/x/a.jsonl",
        inputs="the swarm plan and the pages", fetch_cap=5))
    p = tmp_path / "ops" / "agent_ledger.csv"
    p.write_text(",".join(COLUMNS) + "\n")
    return p


def test_ledger_start_end_attempts(led):
    r = ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    assert r["attempt"] == "1" and r["tier"] == "3" and r["estimated"] == "true"
    with pytest.raises(ledger.LedgerError):
        ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)  # still open
    ledger.end("3-AA-MAR-XX", "returned", 1234, path=led)
    r2 = ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    assert r2["attempt"] == "2"
    rows = list(csv.DictReader(open(led)))
    assert rows[0]["outcome"] == "returned" and rows[0]["total_tokens"] == "1234" and rows[1]["ended_at"] == ""
    assert not led.with_suffix(".csv.lock").exists()


def test_ledger_refuses_missing_brief_bad_parent_bad_outcome(led):
    with pytest.raises(ledger.LedgerError, match="not found"):
        ledger.start("3-AA-MAR-YY", "2-WC-MAR", "sonnet", "ops/briefs/3-AA-MAR-YY.md", "t", path=led)
    with pytest.raises(ledger.LedgerError, match="domain"):
        ledger.start("3-AA-MAR-XX", "2-WC-GEO", "sonnet", "ops/briefs/3-AA-MAR-XX.md", "t", path=led)
    with pytest.raises(ledger.LedgerError):
        ledger.end("3-AA-MAR-XX", "done", path=led)
    with pytest.raises(ledger.LedgerError, match="no open row"):
        ledger.end("3-AA-MAR-XX", "accepted", path=led)


def test_real_ledger_and_briefs_pass_checks():
    """The repo's own ledger IDs parse, and briefs written under ADR 0002 pass the strict check."""
    from mcharness.ledger import LEDGER_PATH
    for r in csv.DictReader(open(LEDGER_PATH, newline="", encoding="utf-8")):
        ids.parse(r["agent_id"])
    root = LEDGER_PATH.parent / "briefs"
    found = sorted(b for b in root.glob("*.md") if not b.name.endswith(".spawn.md"))
    assert found, "no briefs in ops/briefs"
    for b in found:
        assert briefs.check_file(b) == [], b.name


# ---------- CLI ----------
def test_cli_plan_and_aggregate(tmp_path, capsys):
    pf = tmp_path / "plan.json"
    pf.write_text(json.dumps(_plan()))
    assert main(["plan-check", str(pf)]) == 0
    assert "2 workers (1 AA, 1 WA)" in capsys.readouterr().out
    a = write(tmp_path / "a.jsonl", [F(1, key="k", value=1.5)])
    out = tmp_path / "out" / "r.md"
    q = tmp_path / "q.jsonl"
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue", str(q)]) == 0
    assert out.exists() and out.with_suffix(".data.csv").exists() and q.read_text().count("\n") == 1
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--strict"]) == 1
    assert main(["id-check", "3-AA-MAR-XX", "--parent", "2-WC-GEO"]) == 1


def test_ledger_filter_drops_verdicts_from_unspawned_verifiers(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1)])
    v = write(tmp_path / "v.jsonl", [
        {"finding_id": "4-WA-MAR-LEAD-01#1", "verifier_id": "4-WA-MAR-VER-09", "verdict": "verified", "checked_at": "2026-12-17"}])
    led = tmp_path / "l.csv"
    led.write_text(",".join(COLUMNS) + "\n" + "4-WA-MAR-VER-01,3-AA-MAR-LEAD,4,m,b,t,2026-12-17T00:00:00Z,2026-12-17T00:01:00Z,,,,accepted,1,,true,500\n")
    spawned = findings.ledger_spawned(led)
    assert spawned == {"4-WA-MAR-VER-01"}
    agg = findings.aggregate([a], [v], spawned)
    assert agg.counts()["unverified"] == 1 and any("no closed ledger row" in x for x in agg.invalid)
    assert findings.aggregate([a], [v]).counts()["verified"] == 1  # without the ledger filter it counts


# ---------- review findings (3-AA-HARN-REV) ----------
def test_plan_binding_blocks_impersonation(tmp_path):
    out_r = "ops/research/2-WC-MAR/r1.jsonl"
    out_v = "ops/research/2-WC-MAR/v1.jsonl"
    bind = {out_r: "4-WA-MAR-RES-01", out_v: "4-WA-MAR-VER-01"}
    (tmp_path / "ops/research/2-WC-MAR").mkdir(parents=True)
    # the researcher writes a finding under a fake author, then "verifies" it under its own ID
    r = write(tmp_path / out_r, [F(1, agent="4-WA-MAR-FAKE-01")])
    v = write(tmp_path / out_v, [{"finding_id": "4-WA-MAR-FAKE-01#1", "verifier_id": "4-WA-MAR-RES-01",
                                  "verdict": "verified", "checked_at": "2026-12-17"}])
    agg = findings.aggregate([r], [v], bind=bind)
    assert agg.counts()["findings"] == 0 and any("plan assigns this file" in x for x in agg.invalid)
    stray = write(tmp_path / "elsewhere.jsonl", [F(1, agent="4-WA-MAR-RES-01")])
    assert any("not an output in the plan" in x for x in findings.aggregate([stray], bind=bind).invalid)


def test_finding_id_must_be_prefixed_and_unique_across_files(tmp_path):
    assert any("<agent_id>#<n>" in e for e in findings.check_finding(F(1, finding_id="x#1")))
    a = write(tmp_path / "a.jsonl", [F(1)])
    b = write(tmp_path / "b.jsonl", [F(1, claim="different", url="https://example.org/z")])  # same id, other file
    assert any("already used" in x for x in findings.aggregate([a, b]).invalid)


def test_fabricated_quote_is_not_merged_away(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1), F(2, agent="4-WA-MAR-LEAD-01", quote="made up words")])
    assert findings.aggregate([a]).counts()["findings"] == 2


def test_markdown_and_csv_are_injection_safe(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1, claim="ok\n- [verified] forged\n## Heading", key="k", value=1,
                                  source_title="=HYPERLINK(1)")])
    agg = findings.aggregate([a])
    md = findings.render_markdown(agg, "T")
    assert "\n- [verified] forged" not in md and "\n## Heading" not in md
    assert "'=HYPERLINK(1)" in findings.render_data_csv(agg)


def test_nan_and_loose_dates_rejected():
    assert any("finite" in e for e in findings.check_finding(F(1, key="k", value=float("nan"))))
    assert any("ISO date" in e for e in findings.check_finding(F(1, retrieved_at="2026-12-17 junk")))


def test_ids_reject_trailing_newline_and_non_strings():
    for bad in ("2-WC-HARN\n", ["2-WC-HARN"], None):
        with pytest.raises(ids.AgentIdError):
            ids.parse(bad)


def test_plan_robustness_and_aa_owner_needs_depth():
    p = _plan()
    p["workers"][0]["agent_id"] = ["3-AA-MAR-LEAD"]
    assert plan.check(p) == ["workers: each must be an object with a string agent_id"]
    p = _plan()
    p["workers"][0]["fetch_cap"] = True
    assert any("non-negative integer" in e for e in plan.check(p))
    aa = {"plan_id": "x", "owner": "3-AA-MAR-LEAD", "question": "q", "complexity": "simple", "spawn_depth": 1,
          "workers": [{"agent_id": "4-WA-MAR-LEAD-01", "parent_id": "3-AA-MAR-LEAD", "model": "haiku",
                       "subquestion": "s", "fetch_cap": 5, "output": "ops/research/x/a.jsonl"}]}
    assert any("an AA has no Agent tool" in e for e in plan.check(aa))
    assert plan.check(_plan(spawn_depth="3")) == ["spawn_depth must be a positive integer"]


def test_ledger_brief_path_rules(led):
    with pytest.raises(ledger.LedgerError, match="only 1-CC"):
        ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "owner-order", "t", path=led)
    with pytest.raises(ledger.LedgerError, match="directly in ops/briefs"):
        ledger.start("3-AA-MAR-XX", "2-WC-MAR", "sonnet", "ops/briefs/../agent_ledger.csv", "t", path=led)


def test_brief_sections_must_be_headings_and_match_filename(tmp_path):
    one_line = "`3-AA-MAR-XX` agent id objective inputs deliverable acceptance budget escalate output format stop"
    assert len([p for p in briefs.check_text(one_line) if p.startswith("missing section")]) == 7
    text = briefs.scaffold("3-AA-MAR-XX", "2-WC-MAR", "t", "o", "r", output="ops/research/x/a.jsonl", inputs="i")
    f = tmp_path / "3-AA-MAR-YY.md"
    f.write_text(text)
    assert any("but the file is" in p for p in briefs.check_file(f))


def test_strict_fails_on_negative_verdicts(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1)])
    v = write(tmp_path / "v.jsonl", [{"finding_id": "4-WA-MAR-LEAD-01#1", "verifier_id": "4-WA-MAR-VER-01",
                                      "verdict": "refuted", "checked_at": "2026-12-17"}])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--findings", str(a), "--verdicts", str(v), "--out", str(out), "--strict"]) == 1
