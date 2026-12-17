"""Tests for findings: merge keys, verdict rules, summary lines, data-collection schema and dims, corroboration,
fetch accounting, queue splitting and the aggregate CLI. Fixtures are TEST DATA (example.org), never real research.
"""
import csv
import json
from datetime import date, timedelta

import pytest

from mch import main
from mcharness.ledger import COLUMNS
from mcharness import findings

A1, A2, V1 = "4-WA-MAR-RES-01", "4-WA-MAR-RES-02", "4-WA-MAR-VER-01"
SCHEMA = {"keys": {"brent_price": {"unit": "USD/bbl", "value_type": "number", "dims": ["entity", "period"]},
                   "regime": {"unit": "label", "value_type": "text", "dims": ["entity"]},
                   "as_at": {"unit": "date", "value_type": "date", "dims": []}}}


def F(n, agent=A1, **kw):
    f = {"finding_id": f"{agent}#{n}", "agent_id": agent, "subquestion": "prices", "claim": f"Test claim {n}",
         "status": "supported", "source_title": "Test page", "url": f"https://example.org/p{n}",
         "retrieved_at": "2026-12-17", "quote": f"quote {n}"}
    f.update(kw)
    return f


def V(fid, verdict="verified", by=V1):
    return {"finding_id": fid, "verifier_id": by, "verdict": verdict, "checked_at": "2026-12-17"}


def write(path, rows):
    path.write_text("".join(json.dumps(r) + "\n" for r in rows), encoding="utf-8")
    return path


# ---------- merge key (ICODE-03), keys (ICODE-08), optional fields (ICODE-21) ----------
def test_points_differing_in_key_unit_or_as_of_are_not_merged(tmp_path):
    same = dict(claim="c", url="https://example.org/a", quote="q", value=5)
    a = write(tmp_path / "a.jsonl", [F(1, key="k1", unit="pct", as_of="2026-01", **same),
                                     F(2, key="k2", unit="pct", as_of="2026-01", **same),
                                     F(3, key="k1", unit="usd", as_of="2026-01", **same),
                                     F(4, key="k1", unit="pct", as_of="2025-01", **same),
                                     F(5, key="k1", unit="pct", as_of="2026-01", dims={"entity": "x"}, **same),
                                     F(6, key="k1", unit="pct", as_of="2026-01", **same)])  # a true duplicate of #1
    c = findings.aggregate([a]).counts()
    assert c["findings"] == 5 and c["duplicates_merged"] == 1


def test_key_must_be_snake_case_and_conflicts_group_on_normalised_key():
    for bad in ("Rate", "my key", "1abc", "=cmd()"):
        assert any("snake_case" in e for e in findings.check_finding(F(1, key=bad, value=1)))
    assert findings.norm_key(" Rate ") == findings.norm_key("rate") == "rate"


def test_optional_fields_are_checked():
    today = date.today()
    assert findings.check_finding(F(1, retrieved_at=(today + timedelta(days=30)).isoformat())) == ["retrieved_at is in the future"]
    assert any("via" in e for e in findings.check_finding(F(1, via="bogus")))
    assert findings.check_finding(F(1, via="webfetch")) == []
    assert any("as_of must be a string" in e for e in findings.check_finding(F(1, as_of=["x"], key="k", value=1)))
    assert any("unit must be a string" in e for e in findings.check_finding(F(1, unit={"a": 1}, key="k", value=1)))
    assert any("dims must be" in e for e in findings.check_finding(F(1, dims={"Entity": "x"})))
    assert any("dims must be" in e for e in findings.check_finding(F(1, dims={"entity": ""})))
    assert any("value_type" in e for e in findings.check_finding(F(1, key="k", value=1, value_type="float")))
    assert any("license_note must be a string" in e for e in findings.check_finding(F(1, license_note=3)))


def test_normalize_url_sorts_query_drops_default_port_and_www():
    n = findings.normalize_url
    assert n("https://E.com:443/a/?b=1&a=2") == n("https://www.e.com/a?a=2&b=1") == "https://e.com/a?a=2&b=1"
    assert n("http://e.com:80/x") == "http://e.com/x" and n("http://e.com:8080/x") == "http://e.com:8080/x"
    assert n("https://e.com/a?utm_source=z") == "https://e.com/a"


# ---------- verdict rules (ICODE-06, -07, -20) ----------
def test_verifier_id_must_parse_and_be_tier_3_or_4():
    assert findings.check_verdict(V("x#1", by="banana"))
    assert any("tier 3 or 4" in e for e in findings.check_verdict(V("x#1", by="2-WC-MAR")))
    assert findings.check_verdict(V("x#1")) == []


def test_refuted_point_takes_no_part_in_conflicts_or_the_csv(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1, key="k", value=7, unit="u", claim="seven"), F(2, key="k", value=5, unit="u", claim="five")])
    v = write(tmp_path / "v.jsonl", [V(f"{A1}#1", "refuted"), V(f"{A1}#2", "verified")])
    agg = findings.aggregate([a], [v])
    assert agg.counts()["conflicts"] == 0
    assert [r["value"] for r in csv.DictReader(findings.render_data_csv(agg).splitlines())] == ["5"]
    rows = list(csv.DictReader(findings.render_data_csv(agg, include_negative=True).splitlines()))
    assert [(r["value"], r["verdict"]) for r in rows] == [("7", "refuted"), ("5", "verified")]
    # both unverified: they do conflict
    assert findings.aggregate([a]).counts()["conflicts"] == 1


def test_ledger_spawned_counts_only_accepted_or_returned_and_honours_since(tmp_path):
    led = tmp_path / "l.csv"
    hdr = ",".join(COLUMNS) + "\n"
    r = "{a},p,4,m,b,t,{s},2026-12-17T12:00:00Z,,,,{o},1,,true,{t},\n"
    led.write_text(hdr + r.format(a="4-WA-A-VER-01", s="2026-12-17T10:00:00Z", o="accepted", t="5")
                   + r.format(a="4-WA-A-VER-02", s="2026-12-17T10:00:00Z", o="abandoned", t="5")
                   + r.format(a="4-WA-A-VER-03", s="2026-12-17T10:00:00Z", o="returned", t="0")
                   + r.format(a="4-WA-A-VER-04", s="2026-12-17T09:00:00Z", o="returned", t="9"))
    assert findings.ledger_spawned(led) == {"4-WA-A-VER-01", "4-WA-A-VER-04"}
    assert findings.ledger_spawned(led, since="2026-12-17T09:30:00Z") == {"4-WA-A-VER-01"}


def test_cli_strict_with_verdicts_needs_plan_and_ledger(tmp_path, capsys):
    a = write(tmp_path / "a.jsonl", [F(1)])
    v = write(tmp_path / "v.jsonl", [V(f"{A1}#1")])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--findings", str(a), "--verdicts", str(v), "--out", str(out), "--strict"]) == 1
    assert "needs both --plan and --ledger" in capsys.readouterr().out
    assert main(["aggregate", "--findings", str(a), "--verdicts", str(v), "--out", str(out)]) == 0


# ---------- summary lines and fetch accounting (ICODE-27 step 1) ----------
def test_summary_line_accepted_last_and_summed(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1), {"type": "summary", "agent_id": A1, "fetches_used": 7}])
    assert findings.check_file(a) == []
    assert findings.aggregate([a]).fetches == {A1: 7}
    bad = write(tmp_path / "b.jsonl", [{"type": "summary", "agent_id": A1, "fetches_used": 7}, F(1)])
    assert any("must be the last line" in e for e in findings.check_file(bad))
    for s in ({"type": "summary", "agent_id": A1, "fetches_used": -1}, {"type": "summary", "agent_id": "x", "fetches_used": 1},
              {"type": "summary", "agent_id": A1, "fetches_used": True}):
        assert findings.check_file(write(tmp_path / "c.jsonl", [F(1), s]))
    v = write(tmp_path / "v.jsonl", [V(f"{A1}#1"), {"type": "summary", "agent_id": V1, "fetches_used": 3}])
    assert findings.check_file(v, kind="verdict") == [] and findings.aggregate([a], [v]).fetches == {A1: 7, V1: 3}


def test_summary_bound_to_plan_and_unique(tmp_path):
    (tmp_path / "ops").mkdir()
    a = write(tmp_path / "ops" / "x.jsonl", [F(1), {"type": "summary", "agent_id": A2, "fetches_used": 1}])
    agg = findings.aggregate([a], bind={"ops/x.jsonl": A1})
    assert any("plan assigns this file" in x for x in agg.invalid) and agg.fetches == {}
    twice = write(tmp_path / "t.jsonl", [F(1), {"type": "summary", "agent_id": A1, "fetches_used": 1}])
    other = write(tmp_path / "u.jsonl", [F(1, agent=A1, claim="x", url="https://example.org/zz") | {"finding_id": f"{A1}#9"},
                                         {"type": "summary", "agent_id": A1, "fetches_used": 2}])
    assert any("second summary line" in x for x in findings.aggregate([twice, other]).invalid)


def test_fetch_accounting_reports_over_cap_and_toollog(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1), {"type": "summary", "agent_id": A1, "fetches_used": 12}])
    log = write(tmp_path / "toollog.jsonl", [
        {"ts": "t", "agent_id": "h1", "agent_type": "mc-researcher", "tool": "WebFetch"},
        {"ts": "t", "agent_id": "h1", "agent_type": "mc-researcher", "tool": "WebFetch"},
        {"ts": "t", "agent_id": "h1", "agent_type": "mc-researcher", "tool": "WebFetch", "blocked": True},
        {"ts": "t", "agent_id": "h2", "agent_type": "mc-verifier", "tool": "WebFetch"}])
    agg = findings.aggregate([a], caps={A1: 10}, role_max={"researcher": 1, "verifier": 5}, toollog=log)
    assert agg.toollog == {("h1", "mc-researcher"): 2, ("h2", "mc-verifier"): 1}  # blocked calls are not counted
    over = agg.over_cap()
    assert len(over) == 2 and "plan cap 10" in over[0] and "hook agent h1" in over[1]
    md = findings.render_markdown(agg, "T")
    assert "## Fetch use" in md and "12 fetches reported of cap 10 (OVER CAP)" in md and "total logged: 3" in md
    assert agg.counts()["over_cap"] == 2


# ---------- data collection: schema, dims, value types ----------
def pt(n, key="brent_price", value=70, unit="USD/bbl", dims=None, **kw):
    d = {"entity": "Brent", "period": "2026-11"} if dims is None else dims
    return F(n, key=key, value=value, unit=unit, dims=d, as_of="2026-11-30", claim=f"point {n}", **kw)


def test_schema_accepts_and_rejects_data_points():
    ok = findings.check_finding
    assert ok(pt(1), SCHEMA) == []
    assert any("not in the plan schema" in e for e in ok(pt(1, key="wti_price"), SCHEMA))
    assert any("differs from the schema's 'USD/bbl'" in e for e in ok(pt(1, unit="EUR/bbl"), SCHEMA))
    assert any("missing dim period" in e for e in ok(pt(1, dims={"entity": "Brent"}), SCHEMA))
    assert any("missing dim entity" in e for e in ok(pt(1, dims={}), SCHEMA))
    assert any("finite number" in e for e in ok(pt(1, value="70"), SCHEMA))
    assert ok(pt(1, key="regime", value="backwardation", unit="label", dims={"entity": "Brent"}), SCHEMA) == []
    assert any("non-empty string" in e for e in ok(pt(1, key="regime", value="", unit="label", dims={"entity": "x"}), SCHEMA))
    assert ok(pt(1, key="as_at", value="2026-12-01", unit="date", dims={}), SCHEMA) == []
    assert any("ISO date" in e for e in ok(pt(1, key="as_at", value="soon", unit="date", dims={}), SCHEMA))
    assert any("value_type" in e for e in ok(pt(1, value_type="text"), SCHEMA))
    # a plain finding (no value) needs nothing from the schema
    assert ok(F(1), SCHEMA) == []


def test_value_types_without_a_schema():
    assert findings.check_finding(F(1, key="k", value="text value", value_type="text")) == []
    assert findings.check_finding(F(1, key="k", value="2026-01-02", value_type="date")) == []
    assert findings.check_finding(F(1, key="k", value="2026-13-45", value_type="date"))
    assert findings.check_finding(F(1, key="k", value="3"))  # a string needs value_type text or date


def test_aggregate_rejects_schema_violations_and_findings_check_uses_plan_schema(tmp_path, capsys):
    a = write(tmp_path / "a.jsonl", [pt(1), pt(2, key="wti_price"), pt(3, unit="x")])
    agg = findings.aggregate([a], schema=SCHEMA)
    assert agg.counts()["findings"] == 1 and len(agg.invalid) == 2
    pf = tmp_path / "plan.json"
    pf.write_text(json.dumps({"schema": SCHEMA, "workers": []}))
    assert main(["findings-check", str(a), "--plan", str(pf)]) == 1
    assert main(["findings-check", str(a)]) == 0


def test_conflicts_group_on_key_dims_and_as_of(tmp_path):
    a = write(tmp_path / "a.jsonl", [pt(1, value=70), pt(2, value=71, dims={"entity": "Brent", "period": "2026-11"}),
                                     pt(3, value=80, dims={"entity": "WTI", "period": "2026-11"}),  # other entity: no conflict
                                     pt(4, value=71, dims={"entity": "Brent", "period": "2026-11"}, key="brent_price")])
    agg = findings.aggregate([a])
    assert list(agg.conflicts) == [("brent_price", (("entity", "brent"), ("period", "2026-11")), "2026-11-30")]
    md = findings.render_markdown(agg, "T")
    assert "## Sources disagree" in md and "[entity=brent, period=2026-11]" in md


def test_csv_has_one_column_per_dim_and_license_note(tmp_path):
    a = write(tmp_path / "a.jsonl", [pt(1, license_note="CC-BY 4.0"), pt(2, dims={"entity": "WTI", "period": "2026-10"}, value=60)])
    agg = findings.aggregate([a])
    text = findings.render_data_csv(agg)
    head = text.splitlines()[0].split(",")
    assert head[:6] == ["key", "value", "unit", "as_of", "entity", "period"]
    rows = list(csv.DictReader(text.splitlines()))
    assert rows[0]["entity"] == "Brent" and rows[1]["period"] == "2026-10" and rows[0]["license_note"] == "CC-BY 4.0"
    assert findings.data_dim_names(agg, SCHEMA) == ["entity", "period"]
    md = findings.render_markdown(agg, "T")
    assert "[entity=Brent, period=2026-11]" in md and "Licence: CC-BY 4.0." in md


# ---------- corroboration ----------
def test_corroborated_needs_two_agents_and_two_urls(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1, claim="Same fact", url="https://example.org/one", quote="q1"),
                                     F(2, claim="Same fact on a mirror", key="k", value=3, unit="u", url="https://example.org/same", quote="q2"),
                                     F(3, claim="Lonely fact", url="https://example.org/lonely", quote="q3")])
    b = write(tmp_path / "b.jsonl", [F(1, agent=A2, claim="same   fact", url="https://www.example.org/two/", quote="q9"),
                                     F(2, agent=A2, claim="Same fact on a mirror", key="k", value=3, unit="u",
                                       url="https://example.org/same/?utm_source=x", quote="q2"),  # same page: merged, not corroborated
                                     F(3, agent=A2, claim="Lonely fact", url="https://example.org/lonely", quote="q3")])
    agg = findings.aggregate([a, b])
    flags = {m.finding["claim"].lower(): m.corroborated for m in agg.merged}
    assert flags["same fact"] is True and flags["same fact on a mirror"] is False and flags["lonely fact"] is False
    assert agg.counts()["corroborated"] == 2  # both entries of the corroborated fact
    assert "[unverified, corroborated] Same fact" in findings.render_markdown(agg, "T")
    # the same agent citing two URLs is not independent
    c = write(tmp_path / "c.jsonl", [F(1, claim="One agent", url="https://example.org/u1", quote="a"),
                                     F(2, claim="One agent", url="https://example.org/u2", quote="b")])
    assert findings.aggregate([c]).counts()["corroborated"] == 0


def test_data_points_corroborate_on_key_dims_as_of_and_value(tmp_path):
    a = write(tmp_path / "a.jsonl", [pt(1)])
    b = write(tmp_path / "b.jsonl", [pt(1, agent=A2, url="https://example.org/other", quote="another quote")])
    agg = findings.aggregate([a, b])
    assert agg.counts()["corroborated"] == 2 and agg.counts()["conflicts"] == 0
    assert [r["corroborated"] for r in csv.DictReader(findings.render_data_csv(agg).splitlines())] == ["true", "true"]


# ---------- cost per verified finding (capability gap 8) ----------
def test_token_cost_per_verified_finding(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1), F(2)])
    v = write(tmp_path / "v.jsonl", [V(f"{A1}#1"), V(f"{A1}#2", "refuted")])
    led = tmp_path / "l.csv"
    r = "{a},p,4,m,b,t,2026-12-17T10:00:00Z,2026-12-17T11:00:00Z,,,,accepted,1,,true,{t},\n"
    led.write_text(",".join(COLUMNS) + "\n" + r.format(a=A1, t=900) + r.format(a=V1, t=300))
    agg = findings.aggregate([a], [v], findings.ledger_spawned(led))
    cost = findings.token_cost(agg, led)
    assert cost == {"agents": 2, "tokens": 1200, "verified": 1, "tokens_per_verified": 1200, "agents_without_row": []}
    assert "tokens per verified finding: 1,200." in findings.render_markdown(agg, "T", cost)
    none = findings.token_cost(findings.aggregate([a]), led)
    assert none["tokens_per_verified"] is None and none["agents_without_row"] == []


# ---------- aggregate CLI: queue split, stale csv, bad paths, outputs written last ----------
def test_cli_queue_split_and_defaults(tmp_path, capsys):
    a = write(tmp_path / "a.jsonl", [F(i) for i in range(1, 8)])
    out, q = tmp_path / "o" / "r.md", tmp_path / "queues" / "q.jsonl"
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue", str(q), "--queue-split", "3"]) == 0
    files = sorted(p.name for p in (tmp_path / "queues").iterdir())
    assert files == ["q.1.jsonl", "q.2.jsonl", "q.3.jsonl"]
    assert [len((tmp_path / "queues" / f).read_text().splitlines()) for f in files] == [3, 3, 1]
    assert "queue files:" in capsys.readouterr().out
    q2 = tmp_path / "q2.jsonl"
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue", str(q2)]) == 0
    assert len(q2.read_text().splitlines()) == 7  # no split flag: one file, as before
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue", str(tmp_path / "q3.jsonl"),
                 "--queue-split"]) == 0  # bare flag: 30 per file
    assert (tmp_path / "q3.1.jsonl").exists()
    assert len(findings.split_queue([{}] * 61, 30)) == 3
    with pytest.raises(ValueError):
        findings.split_queue([{}], 0)


def test_cli_stale_data_csv_removed_and_missing_files_fail_cleanly(tmp_path, capsys):
    a = write(tmp_path / "a.jsonl", [F(1, key="k", value=1)])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--findings", str(a), "--out", str(out)]) == 0
    assert out.with_suffix(".data.csv").exists()
    b = write(tmp_path / "b.jsonl", [F(1)])  # no data points this time
    assert main(["aggregate", "--findings", str(b), "--out", str(out)]) == 0
    assert not out.with_suffix(".data.csv").exists()
    for cmd in (["plan-check", str(tmp_path / "nope.json")], ["findings-check", str(tmp_path / "nope.jsonl")],
                ["brief-check", str(tmp_path / "nope.md")], ["aggregate", "--findings", str(tmp_path / "nope.jsonl"), "--out", str(out)]):
        capsys.readouterr()
        assert main([*cmd]) == 1
        text = capsys.readouterr().out
        assert text.startswith("FAIL ") and "Traceback" not in text
    bad = tmp_path / "bad.json"
    bad.write_text("{not json")
    assert main(["plan-check", str(bad)]) == 1
    miss = tmp_path / "miss.json"
    miss.write_text("{}")
    assert main(["plan-check", str(miss)]) == 1  # a plan with no fields: FAIL, not a crash


def test_cli_aggregate_reports_tokens_and_toollog(tmp_path, capsys):
    a = write(tmp_path / "a.jsonl", [F(1), {"type": "summary", "agent_id": A1, "fetches_used": 4}])
    v = write(tmp_path / "v.jsonl", [V(f"{A1}#1")])
    led = tmp_path / "l.csv"
    r = "{a},p,4,m,b,t,2026-12-17T10:00:00Z,2026-12-17T11:00:00Z,,,,accepted,1,,true,{t},\n"
    led.write_text(",".join(COLUMNS) + "\n" + r.format(a=A1, t=900) + r.format(a=V1, t=300))
    log = write(tmp_path / "log.jsonl", [{"ts": "t", "agent_id": "h", "agent_type": "mc-researcher", "tool": "WebFetch"}])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--findings", str(a), "--verdicts", str(v), "--ledger", str(led), "--out", str(out),
                 "--toollog", str(log)]) == 0
    text = capsys.readouterr().out
    assert "tokens per verified finding: 1200" in text
    md = out.read_text()
    assert "Cost: 1,200 tokens" in md and "## Fetch use" in md


def test_cli_aggregate_with_several_plan_files(tmp_path):
    (tmp_path / "ops").mkdir()
    p1 = tmp_path / "p1.json"
    p2 = tmp_path / "p2.json"
    p1.write_text(json.dumps({"workers": [{"agent_id": A1, "output": "ops/a.jsonl", "fetch_cap": 5}]}))
    p2.write_text(json.dumps({"workers": [{"agent_id": A2, "output": "ops/b.jsonl", "fetch_cap": 5}]}))
    a = write(tmp_path / "ops" / "a.jsonl", [F(1)])
    b = write(tmp_path / "ops" / "b.jsonl", [F(1, agent=A2, url="https://example.org/other", quote="q2")])
    stray = write(tmp_path / "ops" / "c.jsonl", [F(1, agent="4-WA-MAR-RES-03")])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--plan", str(p1), str(p2), "--findings", str(a), str(b), "--out", str(out)]) == 0
    assert "findings 2" in out.read_text()
    assert main(["aggregate", "--plan", str(p1), str(p2), "--findings", str(a), str(b), str(stray), "--out", str(out),
                 "--strict"]) == 1
    assert "not an output in the plan" in out.read_text()


# ---------- FREV-16 and FREV-03: aggregate options, toollog by plan ----------
def test_strict_reports_gaps_and_fail_on_gaps(tmp_path, capsys):
    gap = {"finding_id": f"{A1}#1", "agent_id": A1, "subquestion": "prices", "claim": "could not find it", "status": "cannot_confirm"}
    a = write(tmp_path / "a.jsonl", [gap])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--strict"]) == 0
    assert "gaps (cannot_confirm findings): 1 (the swarm collected nothing)" in capsys.readouterr().out
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--strict", "--fail-on-gaps"]) == 1


def test_queue_split_needs_queue_and_removes_stale_chunks(tmp_path, capsys):
    a = write(tmp_path / "a.jsonl", [F(i) for i in range(1, 5)])
    out = tmp_path / "r.md"
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue-split", "2"]) == 1
    assert "--queue-split needs --queue" in capsys.readouterr().out
    q = tmp_path / "q" / "p.queue.jsonl"
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue", str(q), "--queue-split", "1"]) == 0
    assert sorted(x.name for x in q.parent.iterdir()) == ["p.queue.1.jsonl", "p.queue.2.jsonl", "p.queue.3.jsonl", "p.queue.4.jsonl"]
    (q.parent / "p.queue.notes.jsonl").write_text("keep")
    assert main(["aggregate", "--findings", str(a), "--out", str(out), "--queue", str(q), "--queue-split", "3"]) == 0
    assert sorted(x.name for x in q.parent.iterdir()) == ["p.queue.1.jsonl", "p.queue.2.jsonl", "p.queue.notes.jsonl"]


def test_aggregate_toollog_counts_only_the_given_plans_lines(tmp_path):
    a = write(tmp_path / "a.jsonl", [F(1)])
    log = tmp_path / "toollog.jsonl"
    lines = [{"plan_id": "p1", "agent_id": "h1", "agent_type": "mc-researcher", "tool": "WebFetch"}] * 3 \
        + [{"plan_id": "old", "agent_id": "h1", "agent_type": "mc-researcher", "tool": "WebFetch"}] * 4
    write(log, lines)
    assert findings.aggregate([a], toollog=log).toollog == {("h1", "mc-researcher"): 7}
    assert findings.aggregate([a], toollog=log, plan_ids={"p1"}).toollog == {("h1", "mc-researcher"): 3}
