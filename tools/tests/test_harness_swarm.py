"""Tests for plan roles and budgets, flat-swarm caps (ADR 0002), env depth, swarm-init/status/close and scope checks.

Everything runs in temp directories (a throw-away git repo); the real ledger and working tree are never touched.
"""
import csv
import json
import subprocess

import pytest

from mch import main
from mcharness.ledger import COLUMNS
from mcharness import ledger, plan, swarm


@pytest.fixture(autouse=True)
def _no_env(monkeypatch):
    monkeypatch.delenv("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", raising=False)


def W(aid, parent="2-WC-AAA", role="researcher", cap=10, model="haiku", sq=None, **kw):
    w = {"agent_id": aid, "parent_id": parent, "model": model, "role": role, "subquestion": sq or f"question for {aid}",
         "fetch_cap": cap, "output": f"ops/research/2-WC-AAA/{aid}.jsonl"}
    w.update(kw)
    return w


def P(workers=None, **kw):
    p = {"plan_id": "2-WC-AAA-swarm-01", "owner": "2-WC-AAA", "question": "q", "complexity": "comparison",
         "spawn_depth": 1, "fetch_budget": 100,
         "workers": workers or [W("4-WA-AAA-RES-01"), W("4-WA-AAA-RES-02"), W("4-WA-AAA-VER-01", role="verifier", cap=15)]}
    p.update(kw)
    return p


# ---------- plan: flat cap (ICODE-12), roles and budget (ICODE-25), numbers (ICODE-18) ----------
def test_flat_cap_15_and_16():
    def ws(n):
        return [W(f"4-WA-AAA-RES-{i:02d}", cap=1) for i in range(1, n + 1)]

    v = W("4-WA-AAA-VER-01", role="verifier", cap=1)
    ok = plan.check(P(complexity="complex", workers=ws(14) + [v], fetch_budget=100))
    assert ok == []
    bad = plan.check(P(complexity="complex", workers=ws(15) + [v], fetch_budget=100))
    assert any("16 WAs (flat swarm) exceeds the cap of 15" in e and "ADR" in e for e in bad)


def test_mixed_aa_and_wa_caps_and_dead_branch():
    aas = [W(f"3-AA-AAA-F{c}", model="sonnet", cap=1) for c in ("AA", "BB", "CC", "DD")]
    errs = plan.check(P(complexity="complex", workers=aas + [W("4-WA-AAA-VER-01", role="verifier", cap=1)]))
    assert any("4 AAs exceeds the cap of 3" in e for e in errs)
    # a worker whose parent is itself a WA: the 'children' branch (cap 0)
    ws = [W("4-WA-AAA-RES-01", cap=1), W("4-WA-AAA-RES-02", parent="4-WA-AAA-RES-01", cap=1, deviation=True),
          W("4-WA-AAA-VER-01", role="verifier", cap=1)]
    assert any("exceeds the cap of 0" in e or "higher tier" in e for e in plan.check(P(workers=ws)))


def test_roles_default_and_validated():
    assert plan.check(P()) == []
    ws = P()["workers"]
    ws[0]["role"] = "wizard"
    assert any("role must be one of" in e for e in plan.check(P(workers=ws)))
    ws = P()["workers"]
    del ws[0]["role"]
    assert plan.worker_role(ws[0]) == "researcher" and plan.check(P(workers=ws)) == []


def test_budget_researchers_fit_budget_minus_reserve():
    ws = [W("4-WA-AAA-RES-01", cap=40), W("4-WA-AAA-RES-02", cap=41), W("4-WA-AAA-VER-01", role="verifier", cap=10)]
    assert any("exceed the budget 100 minus the verification reserve 20" in e for e in plan.check(P(workers=ws)))
    ws[1]["fetch_cap"] = 40  # exactly 80 = 100 - 20
    assert plan.check(P(workers=ws)) == []


def test_verifier_caps_within_reserve_and_not_double_counted():
    ws = [W("4-WA-AAA-RES-01", cap=40), W("4-WA-AAA-RES-02", cap=40), W("4-WA-AAA-VER-01", role="verifier", cap=21)]
    assert any("verifier fetch caps 21 exceed the verification reserve 20" in e for e in plan.check(P(workers=ws)))
    ws[2]["fetch_cap"] = 20  # 80 + 20 = 100: the old rule charged the verifier twice and refused this
    assert plan.check(P(workers=ws)) == []


def test_fetching_researchers_need_a_verifier_with_at_least_one_fetch():
    ws = [W("4-WA-AAA-RES-01"), W("4-WA-AAA-RES-02")]
    assert any("no verifier has fetch_cap >= 1" in e for e in plan.check(P(workers=ws)))
    ws.append(W("4-WA-AAA-VER-01", role="verifier", cap=0))
    assert any("no verifier has fetch_cap >= 1" in e for e in plan.check(P(workers=ws)))
    # nothing fetches: no verifier needed (the swarm-02 fixer plan shape)
    fixers = [W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet"), W("3-AA-AAA-FIXB", role="fixer", cap=0, model="sonnet")]
    assert plan.check(P(workers=fixers)) == []


@pytest.mark.parametrize("key,val", [("fetch_budget", "100"), ("fetch_budget", -5), ("fetch_budget", True),
                                     ("verification_reserve", "x"), ("verification_reserve", 1.5)])
def test_numeric_fields_validated_without_crash(key, val):
    errs = plan.check(P(**{key: val}))
    assert errs and any(key in e and "non-negative integer" in e for e in errs)


def test_reserve_above_budget_and_write_paths_and_schema():
    assert any("exceeds fetch_budget" in e for e in plan.check(P(fetch_budget=10, verification_reserve=11)))
    ws = P()["workers"]
    ws[0]["role"] = "fixer"
    ws[0]["model"] = "sonnet"
    ws[0]["write_paths"] = ["src/ok/", "../evil"]
    assert any("'..'" in e for e in plan.check(P(workers=ws)))
    ws[0]["write_paths"] = "src"
    assert any("list of repo path prefixes" in e for e in plan.check(P(workers=ws)))
    bad = {"keys": {"Bad Key": {"unit": "", "value_type": "float", "dims": ["Entity"]}}}
    errs = plan.check(P(schema=bad))
    assert sum("schema" in e for e in errs) >= 4
    good = {"keys": {"brent_price": {"unit": "USD/bbl", "value_type": "number", "dims": ["entity", "period"]}}}
    assert plan.check(P(schema=good)) == []


# ---------- spawn depth from the environment (ICODE-11) ----------
def test_plan_spawn_depth_cannot_exceed_session_depth():
    assert any("exceeds this session's CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH=1" in e for e in plan.check(P(spawn_depth=3), max_depth=1))
    assert plan.check(P(spawn_depth=1), max_depth=1) == []
    assert not any("CLAUDE_CODE" in e for e in plan.check(P(spawn_depth=3)))  # unknown depth: this rule does not apply


def test_env_max_depth_parsing():
    assert plan.env_max_depth({"CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH": "2"}) == 2
    assert plan.env_max_depth({"CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH": "0"}) is None  # FREV-12: 0 is unknown
    assert plan.env_max_depth({"CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH": "-1"}) is None
    assert plan.env_max_depth({"CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH": "many"}) is None
    assert plan.env_max_depth({}) is None


def test_cli_plan_check_reads_env(tmp_path, monkeypatch, capsys):
    pf = tmp_path / "plan.json"
    p = P(spawn_depth=3)
    for w in p["workers"]:
        w["deviation"] = True  # at depth 3 a WC spawning a WA directly is a documented deviation
    pf.write_text(json.dumps(p))
    monkeypatch.setenv("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", "1")
    assert main(["plan-check", str(pf)]) == 1
    assert "exceeds this session's" in capsys.readouterr().out
    monkeypatch.setenv("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", "3")
    assert main(["plan-check", str(pf)]) == 0


@pytest.mark.parametrize("value,expect", [("1", "plan spawn_depth: 1"), ("3", "plan spawn_depth: 3 at most"),
                                          ("0", "nesting: unknown"), ("abc", "nesting: unknown"),
                                          ("", "on by default")])
def test_env_command_prints_the_spawn_depth_to_use(monkeypatch, capsys, value, expect):
    if value:
        monkeypatch.setenv("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", value)
    assert main(["env"]) == 0
    assert expect in capsys.readouterr().out


# ---------- a throw-away repo for swarm-init, status, close, scope ----------
def git(root, *a):
    return subprocess.run(["git", *a], cwd=root, capture_output=True, text=True, check=True).stdout


@pytest.fixture
def repo(tmp_path):
    r = tmp_path / "repo"
    (r / "ops" / "briefs").mkdir(parents=True)
    (r / "ops" / "research" / "2-WC-AAA").mkdir(parents=True)
    (r / "ops" / "reports").mkdir()
    (r / "ops" / "agent_ledger.csv").write_text(",".join(COLUMNS) + "\n")
    (r / ".gitignore").write_text("data/\nlogs/\n.env\n.mc-swarm/\nops/*.csv.lock\nops/*.csv.tmp\n")
    git(r, "init", "-q", ".")
    git(r, "add", "-A")
    git(r, "-c", "user.name=t", "-c", "user.email=t@example.org", "commit", "-qm", "base")
    return r


def planfile(repo, plan_dict=None):
    p = repo / "ops" / "briefs" / "2-WC-AAA-swarm-01.json"
    p.write_text(json.dumps(plan_dict or P()))
    return p


def rows(repo):
    return list(csv.DictReader(open(repo / "ops" / "agent_ledger.csv", newline="")))


def test_swarm_init_dry_run_writes_nothing(repo, capsys):
    pf = planfile(repo)
    assert main(["swarm-init", str(pf), "--root", str(repo)]) == 0
    out = capsys.readouterr().out
    assert "DRY RUN" in out and "scaffold ops/briefs/4-WA-AAA-RES-01.md" in out
    assert not (repo / ".mc-swarm").exists() and rows(repo) == []
    assert not (repo / "ops" / "briefs" / "4-WA-AAA-RES-01.md").exists()


def test_swarm_init_write_makes_everything(repo, capsys):
    pf = planfile(repo)
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 0
    for aid in ("4-WA-AAA-RES-01", "4-WA-AAA-RES-02", "4-WA-AAA-VER-01"):
        assert (repo / "ops" / "briefs" / f"{aid}.md").exists()
    r = rows(repo)
    assert [x["agent_id"] for x in r] == ["4-WA-AAA-RES-01", "4-WA-AAA-RES-02", "4-WA-AAA-VER-01"]
    assert all(x["model"] == "claude-haiku-5-5" and not x["ended_at"] and x["parent_id"] == "2-WC-AAA" for x in r)
    assert r[0]["task_type"] == "source-research" and r[2]["task_type"] == "verification"
    # brief content: kind from role, fetch cap, deviation note, no sub-agents at depth 1
    ver = (repo / "ops" / "briefs" / "4-WA-AAA-VER-01.md").read_text()
    assert "verdicts JSONL" in ver and "fetch cap 15" in ver and "at most 0 sub-agents" in ver and "flat swarm" in ver
    res = (repo / "ops" / "briefs" / "4-WA-AAA-RES-01.md").read_text()
    assert "findings JSONL" in res and "fetch cap 10" in res and "TODO" not in res
    spawn = (repo / "ops" / "briefs" / "2-WC-AAA-swarm-01.spawn.md").read_text()
    assert spawn.count("subagent_type: `mc-researcher`") == 2 and spawn.count("subagent_type: `mc-verifier`") == 1
    assert "model: `haiku`" in spawn and "Output path: ops/research/2-WC-AAA/4-WA-AAA-RES-01.jsonl" in spawn
    marker = json.loads((repo / ".mc-swarm" / "active.json").read_text())
    assert marker["plan_id"] == "2-WC-AAA-swarm-01" and marker["owner"] == "2-WC-AAA" and marker["budget"] == 100
    assert marker["fetch"] == {"researcher": {"pool": 20, "max_cap": 10}, "verifier": {"pool": 15, "max_cap": 15}}
    import tempfile
    assert marker["tmp_dir"] == tempfile.gettempdir()
    assert marker["write_allow"] == {"researcher": ["ops/research/2-WC-AAA/4-WA-AAA-RES-01.jsonl", "ops/research/2-WC-AAA/4-WA-AAA-RES-02.jsonl"],
                                     "verifier": ["ops/research/2-WC-AAA/4-WA-AAA-VER-01.jsonl"]}  # FREV-04: no wildcard
    assert (repo / ".mc-swarm" / "2-WC-AAA-swarm-01.scope.json").exists()
    # a re-run opens no second row and keeps the briefs
    capsys.readouterr()
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 0
    assert "already has an open row" in capsys.readouterr().out and len(rows(repo)) == 3


def test_swarm_init_refuses_a_bad_plan_and_a_bad_existing_brief(repo, capsys):
    bad = P(fetch_budget="x")
    pf = planfile(repo, bad)
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 1
    assert rows(repo) == [] and not (repo / ".mc-swarm").exists()
    pf = planfile(repo)
    (repo / "ops" / "briefs" / "4-WA-AAA-RES-01.md").write_text("# nothing useful\n`4-WA-AAA-RES-01`\n")
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 1
    assert "missing section" in capsys.readouterr().out and rows(repo) == []


def test_swarm_init_refuses_when_another_swarm_is_active(repo):
    (repo / ".mc-swarm").mkdir()
    (repo / ".mc-swarm" / "active.json").write_text(json.dumps({"plan_id": "other"}))
    assert main(["swarm-init", str(planfile(repo)), "--root", str(repo), "--write"]) == 1


def test_swarm_status_and_close(repo, capsys):
    pf = planfile(repo)
    main(["swarm-init", str(pf), "--root", str(repo), "--write"])
    capsys.readouterr()
    assert main(["swarm-status", str(pf), "--root", str(repo)]) == 0
    out = capsys.readouterr().out
    assert "guard marker ON" in out and "| 4-WA-AAA-RES-01 | researcher | ok | open (attempt 1) | NO | - | - |" in out
    # close fails while rows are open and outputs missing
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 1
    out = capsys.readouterr().out
    assert "ledger row still open" in out and "is missing" in out
    assert (repo / ".mc-swarm" / "active.json").exists()
    f = {"finding_id": "4-WA-AAA-RES-01#1", "agent_id": "4-WA-AAA-RES-01", "subquestion": "s", "claim": "c",
         "status": "cannot_confirm"}
    (repo / "ops/research/2-WC-AAA/4-WA-AAA-RES-01.jsonl").write_text(json.dumps(f) + "\n")
    (repo / "ops/research/2-WC-AAA/4-WA-AAA-RES-02.jsonl").write_text("not json\n")
    (repo / "ops/research/2-WC-AAA/4-WA-AAA-VER-01.jsonl").write_text("")
    for aid, tok in (("4-WA-AAA-RES-01", 1000), ("4-WA-AAA-RES-02", 2000), ("4-WA-AAA-VER-01", 500)):
        main(["ledger-end", "--agent-id", aid, "--outcome", "accepted", "--total-tokens", str(tok),
              "--ledger-file", str(repo / "ops" / "agent_ledger.csv")])
    capsys.readouterr()
    main(["swarm-status", str(pf), "--root", str(repo)])
    out = capsys.readouterr().out
    assert "closed accepted | yes | ok | 1,000" in out and "| yes | FAIL(1) | 2,000" in out and "tokens so far: 3,500" in out
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 0
    out = capsys.readouterr().out
    assert "## Agents run" in out and "| `4-WA-AAA-RES-01` | Haiku 5.5 | source-research | 1,000 | accepted |" in out
    assert "Sub-agent total: 3,500 tokens" in out and "Guard marker removed." in out
    assert not (repo / ".mc-swarm" / "active.json").exists()


def test_swarm_close_needs_a_ledger_row_per_worker(repo, capsys):
    pf = planfile(repo)
    for w in P()["workers"]:
        (repo / w["output"]).write_text("")
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 1
    assert "no ledger row" in capsys.readouterr().out


# ---------- scope snapshot and check (ICODE-02, -04, -05) ----------
def test_scope_check_sees_ignored_paths_and_ignores_pre_existing_changes(repo, capsys):
    pf = planfile(repo)
    (repo / "preexisting.txt").write_text("dirty before the swarm")  # untracked before the swarm
    assert main(["scope-snapshot", str(pf), "--root", str(repo)]) == 0
    # inside the scope: an output, a worker's own report
    (repo / "ops/research/2-WC-AAA/4-WA-AAA-RES-01.jsonl").write_text("x")
    (repo / "ops/reports/4-WA-AAA-RES-01.md").write_text("r")
    capsys.readouterr()
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 0
    assert "2 changed path(s)" in capsys.readouterr().out
    # a git-ignored write (the ICODE-02 hole) and another agent's report are both caught
    (repo / "data").mkdir()
    (repo / "data" / "x.csv").write_text("1")
    (repo / ".env").write_text("SECRET=1")
    (repo / "ops/reports/4-WA-ZZZ-OTHER-01.md").write_text("r")
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1
    out = capsys.readouterr().out
    assert "git-ignored path changed outside the swarm's scope: data/x.csv" in out and ".env" in out
    assert "ops/reports/4-WA-ZZZ-OTHER-01.md" in out and "preexisting.txt" not in out


def test_scope_check_detects_a_changed_pre_existing_file_and_honours_allow(repo, capsys):
    pf = planfile(repo)
    (repo / "dirty.py").write_text("a")
    main(["scope-snapshot", str(pf), "--root", str(repo)])
    (repo / "dirty.py").write_text("b")  # same status, different content: a hash change
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1
    assert "dirty.py" in capsys.readouterr().out
    assert main(["scope-check", str(pf), "--root", str(repo), "--allow", "dirty"]) == 0


def test_scope_check_without_snapshot_counts_every_dirty_path(repo, capsys):
    pf = planfile(repo)
    (repo / "stray.txt").write_text("x")
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1
    out = capsys.readouterr().out
    assert "WARN no scope snapshot" in out and "stray.txt" in out


def test_env_zero_is_unknown_everywhere(monkeypatch, capsys, tmp_path):  # FREV-12
    monkeypatch.setenv("CLAUDE_CODE_MAX_SUBAGENT_SPAWN_DEPTH", "0")
    assert plan.check(P(spawn_depth=1), max_depth=0) == []
    assert not any("CLAUDE_CODE" in e for e in plan.check(P(spawn_depth=3), max_depth=0))
    pf = tmp_path / "plan.json"
    pf.write_text(json.dumps(P()))
    assert main(["plan-check", str(pf)]) == 0  # no longer "use spawn_depth 1" then refuse it
    assert main(["env"]) == 0
    out = capsys.readouterr().out
    assert "plan spawn_depth: 1" in out and "none" not in out


def test_write_paths_only_on_fixers_and_never_wide(repo):  # FREV-13
    fx = dict(role="fixer", cap=0, model="sonnet")
    def errs(role_kw, paths):
        ws = [W("3-AA-AAA-FIXA", write_paths=paths, **role_kw), W("3-AA-AAA-FIXB", role="reviewer", cap=0, model="sonnet")]
        return plan.check(P(workers=ws))
    assert errs(fx, ["tools/mcharness/", "tools/mcharness/ids.py", "CLAUDE.md"]) == []
    for bad in ("", ".", "/", "./", "src/", "src", "ops/", "tests", ".claude/"):
        assert any("write_paths" in e for e in errs(fx, [bad])), bad
    assert any("only on fixer" in e for e in errs(dict(role="reviewer", cap=0, model="sonnet"), ["src/a/"]))
    assert any("only on fixer" in e for e in plan.check(P(workers=[W("4-WA-AAA-RES-01", write_paths=["src/a/"]), W("4-WA-AAA-VER-01", role="verifier", cap=15)])))
    assert plan.norm_write_path("src\\a") == "src/a/" and plan.norm_write_path("./src/a.py") == "src/a.py"


def test_scope_uses_a_path_boundary_and_allows_logs(repo, capsys):  # FREV-05, FREV-13
    ws = [W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet", write_paths=["src/a"]),
          W("3-AA-AAA-FIXB", role="reviewer", cap=0, model="sonnet")]
    pf = planfile(repo, P(workers=ws))
    main(["scope-snapshot", str(pf), "--root", str(repo)])
    (repo / "logs" / "pbip-cli").mkdir(parents=True)
    (repo / "logs/pbip-cli/pbip-cli.log").write_text("line")  # git-ignored log: not work product
    (repo / "src" / "a").mkdir(parents=True)
    (repo / "src/a/ok.py").write_text("x")
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 0
    (repo / "src/ax").mkdir()
    (repo / "src/ax/bad.py").write_text("x")  # 'src/a' must not allow 'src/ax/...'
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1
    assert "src/ax/bad.py" in capsys.readouterr().out
    (repo / "data").mkdir()
    (repo / "data/raw.csv").write_text("1")
    (repo / "src/ax/bad.py").unlink()
    (repo / "src/ax").rmdir()
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1  # data/ stays flagged
    assert "data/raw.csv" in capsys.readouterr().out


def test_scope_check_sees_a_commit_made_after_the_snapshot(repo, capsys):  # FREV-06
    pf = planfile(repo)
    main(["scope-snapshot", str(pf), "--root", str(repo)])
    snap = json.loads((repo / ".mc-swarm" / "2-WC-AAA-swarm-01.scope.json").read_text())
    assert snap["head"] == git(repo, "rev-parse", "HEAD").strip()
    (repo / "sneaky.py").write_text("x")
    git(repo, "add", "sneaky.py")
    git(repo, "-c", "user.name=t", "-c", "user.email=t@example.org", "commit", "-qm", "worker commit")
    assert "sneaky.py" not in git(repo, "status", "--porcelain")  # the commit leaves nothing in the status
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1
    out = capsys.readouterr().out
    assert "WARN HEAD moved" in out and "outside the swarm's scope: sneaky.py" in out
    # a committed in-scope file is fine, but the WARN stays
    git(repo, "-c", "user.name=t", "-c", "user.email=t@example.org", "reset", "-q", "--hard", snap["head"])
    (repo / "ops/research/2-WC-AAA/x.jsonl").write_text("x")
    git(repo, "add", "-A")
    git(repo, "-c", "user.name=t", "-c", "user.email=t@example.org", "commit", "-qm", "in scope")
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 0
    assert "WARN HEAD moved" in capsys.readouterr().out


def test_scope_allows_fixer_write_paths(repo):
    ws = [W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet", write_paths=["tools/mcharness/"])]
    pf = planfile(repo, P(workers=ws + [W("3-AA-AAA-FIXB", role="fixer", cap=0, model="sonnet")]))
    main(["scope-snapshot", str(pf), "--root", str(repo)])
    (repo / "tools" / "mcharness").mkdir(parents=True)
    (repo / "tools/mcharness/new.py").write_text("x")
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 0
    (repo / "tools/other.py").write_text("x")
    assert main(["scope-check", str(pf), "--root", str(repo)]) == 1


def _two_logs(repo):
    d = repo / ".mc-swarm"
    return sorted(p.name for p in d.glob("*.toollog.jsonl"))


def test_swarm_init_moves_an_old_toollog_aside_but_not_on_a_rerun(repo):  # FREV-03
    pf = planfile(repo)
    d = repo / ".mc-swarm"
    d.mkdir()
    (d / "toollog.jsonl").write_text(json.dumps({"plan_id": "old-plan", "agent_id": "a"}) + "\n")
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 0
    assert not (d / "toollog.jsonl").exists()
    moved = _two_logs(repo)
    assert len(moved) == 1 and moved[0].startswith("old-plan-")
    (d / "toollog.jsonl").write_text(json.dumps({"plan_id": "2-WC-AAA-swarm-01", "agent_id": "a"}) + "\n")
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 0  # same swarm: log stays
    assert (d / "toollog.jsonl").exists() and _two_logs(repo) == moved


def test_swarm_init_archives_a_log_without_plan_id(repo):
    d = repo / ".mc-swarm"
    d.mkdir()
    (d / "toollog.jsonl").write_text("{}\n")
    assert main(["swarm-init", str(planfile(repo)), "--root", str(repo), "--write"]) == 0
    assert _two_logs(repo)[0].startswith("archive-")


def test_marker_pool_counts_only_guarded_roles(repo):  # FREV-02
    ws = [W("4-WA-AAA-RES-01", cap=4), W("4-WA-AAA-COL-01", role="collector", cap=6),
          W("4-WA-AAA-VER-01", role="verifier", cap=15),
          W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet", write_paths=["src/a/"])]
    m = swarm.marker_for(P(workers=ws, complexity="comparison"), repo)
    assert m["fetch"] == {"researcher": {"pool": 10, "max_cap": 6}, "verifier": {"pool": 15, "max_cap": 15}}
    assert all("src/a" not in x for x in m["write_allow"]["researcher"] + m["write_allow"]["verifier"])  # FREV-04
    assert plan.pools(P(workers=ws)) == m["fetch"]
    assert m["guard_types"] == ["mc-researcher", "mc-verifier"]  # a fixer runs as general-purpose: not guarded


def test_marker_guards_general_purpose_standins_only_in_pure_research_plans(repo):  # 2-WC-HARN-GRD
    ws = [W("4-WA-AAA-RES-01", cap=4), W("4-WA-AAA-VER-01", role="verifier", cap=2)]
    pl = P(workers=ws, complexity="comparison")
    assert swarm.marker_for(pl, repo)["guard_types"] == ["mc-researcher", "mc-verifier", "general-purpose"]
    assert "a `general-purpose` stand-in is guarded" in swarm.spawn_file(pl)


def _finish(repo, pf, fetches=None, abandon=()):
    for aid in ("4-WA-AAA-RES-01", "4-WA-AAA-RES-02", "4-WA-AAA-VER-01"):
        out = repo / "ops" / "research" / "2-WC-AAA" / (aid + ".jsonl")
        if aid in abandon:
            continue
        lines = []
        if fetches and aid in fetches:
            lines = [json.dumps({"type": "summary", "agent_id": aid, "fetches_used": fetches[aid]})]
        out.write_text("".join(x + "\n" for x in lines))
    for aid in ("4-WA-AAA-RES-01", "4-WA-AAA-RES-02", "4-WA-AAA-VER-01"):
        main(["ledger-end", "--agent-id", aid, "--outcome", "abandoned" if aid in abandon else "accepted",
              "--total-tokens", "10", "--ledger-file", str(repo / "ops" / "agent_ledger.csv")])


def test_canary_warns_when_workers_report_fetches_but_the_log_is_empty(repo, capsys):  # FREV-01
    pf = planfile(repo)
    main(["swarm-init", str(pf), "--root", str(repo), "--write"])
    _finish(repo, pf, fetches={"4-WA-AAA-RES-01": 2})
    capsys.readouterr()
    main(["swarm-status", str(pf), "--root", str(repo)])
    assert "WARN guard did not record: enforcement unproven" in capsys.readouterr().out
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 0  # a warning, not a failure
    out = capsys.readouterr().out
    assert "WARN guard did not record: enforcement unproven" in out and "4-WA-AAA-RES-01 reports 2 fetches" in out


def test_no_canary_when_the_log_has_this_plan_and_close_copies_it(repo, capsys):  # FREV-01, FREV-03
    pf = planfile(repo)
    main(["swarm-init", str(pf), "--root", str(repo), "--write"])
    other = {"plan_id": "other-plan", "agent_id": "z", "agent_type": "mc-researcher", "tool": "WebFetch"}
    mine = {"plan_id": "2-WC-AAA-swarm-01", "agent_id": "a1", "agent_type": "mc-researcher", "tool": "WebFetch"}
    (repo / ".mc-swarm" / "toollog.jsonl").write_text(json.dumps(other) + "\n" + json.dumps(mine) + "\n")
    _finish(repo, pf, fetches={"4-WA-AAA-RES-01": 1})
    capsys.readouterr()
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 0
    out = capsys.readouterr().out
    assert "did not record" not in out and "1 line(s) of 2-WC-AAA-swarm-01 copied" in out
    copy = repo / "ops/research/2-WC-AAA/2-WC-AAA-swarm-01.toollog.jsonl"
    assert [json.loads(x)["agent_id"] for x in copy.read_text().splitlines()] == ["a1"]


def test_close_accepts_a_missing_output_for_an_abandoned_worker_and_lists_it(repo, capsys):
    pf = planfile(repo)
    main(["swarm-init", str(pf), "--root", str(repo), "--write"])
    _finish(repo, pf, abandon=("4-WA-AAA-RES-02",))
    capsys.readouterr()
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 0
    assert "Abandoned with no output (accepted): 4-WA-AAA-RES-02" in capsys.readouterr().out
    # an accepted worker with a missing output still fails
    (repo / "ops/research/2-WC-AAA/4-WA-AAA-RES-01.jsonl").unlink()
    assert main(["swarm-close", str(pf), "--root", str(repo)]) == 1


def test_spawn_file_labels_unguarded_workers(repo):  # FREV-14
    ws = [W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet", write_paths=["src/a/"], subquestion="fix"),
          W("4-WA-AAA-RES-01"), W("4-WA-AAA-VER-01", role="verifier", cap=15)]
    text = swarm.spawn_file(P(workers=ws))
    assert text.count("UNGUARDED: this role has Bash") == 1
    assert text.count("a `general-purpose` stand-in is UNGUARDED") == 2


def test_swarm_init_fixer_briefs_pass_checks_and_spawn_mod_developer(repo):
    ws = [W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet", write_paths=["src/a/"], subquestion="fix the first thing"),
          W("3-AA-AAA-FIXB", role="reviewer", cap=0, model="sonnet", subquestion="review the second thing")]
    pf = planfile(repo, P(workers=ws))
    assert main(["swarm-init", str(pf), "--root", str(repo), "--write"]) == 0
    b = (repo / "ops/briefs/3-AA-AAA-FIXA.md").read_text()
    assert "Markdown report" in b and "`src/a/`" in b and "findings JSONL" not in b
    spawn = (repo / "ops/briefs/2-WC-AAA-swarm-01.spawn.md").read_text()
    assert spawn.count("subagent_type: `mc-mod-developer`") == 1 and spawn.count("subagent_type: `mc-reviewer`") == 1
    assert "You may edit only: src/a/" in spawn
    assert rows(repo)[0]["task_type"] == "fix" and rows(repo)[1]["task_type"] == "review"


# ---------- the skill text matches the commands (INSP02-15, ICODE-16) ----------
SKILL = __import__("pathlib").Path(__file__).resolve().parents[2] / ".claude" / "skills" / "mc-swarm" / "SKILL.md"
AGENTS = SKILL.parent.parent.parent / "agents"


def _harness_parsers():
    import argparse

    from mch import build_parser
    top = build_parser()
    return next(a for a in top._actions if isinstance(a, argparse._SubParsersAction)).choices


def test_skill_example_plan_passes_plan_check():
    import re
    text = SKILL.read_text()
    block = re.search(r"```json\n(.*?)\n```", text, re.S).group(1)
    pl = json.loads(block)
    assert plan.check(pl) == []
    assert len({w["subquestion"] for w in pl["workers"]}) == len(pl["workers"])  # INSP02-15: distinct sub-questions


def test_skill_and_agents_name_only_real_commands_and_flags():
    import re
    parsers = _harness_parsers()
    for f in [SKILL, *AGENTS.glob("*.md")]:
        text = f.read_text()
        for cmd in re.findall(r"mch ([a-z][a-z-]+)", text):
            assert cmd in parsers, f"{f.name}: mch {cmd} is not a command"
    flags = {o for p in parsers.values() for a in p._actions for o in a.option_strings}
    for flag in set(re.findall(r"(?<![\w-])(--[a-z][a-z-]+)", SKILL.read_text())):
        assert flag in flags or flag in ("--write",), f"{flag} is in the skill but no harness command has it"
    for cmd in ("swarm-init", "swarm-status", "swarm-close", "ledger-check", "ledger-amend", "scope-snapshot"):
        assert cmd in SKILL.read_text()


# ---------- 2-WC-HARN-GRD-02: cloud project threads do not run settings hooks ----------
@pytest.mark.parametrize("env,expect", [({}, True), ({"CLAUDE_CODE_PROJECTS_SESSION": "1"}, False),
                                        ({"CLAUDE_CODE_ENTRYPOINT": "remote_projects"}, False),
                                        ({"CLAUDE_CODE_ENTRYPOINT": "cli"}, True),
                                        ({"CLAUDE_CODE_PROJECTS_SESSION": "0"}, True)])
def test_hooks_run_here(env, expect):
    assert swarm.hooks_run_here(env) is expect


def test_spawn_file_says_guard_not_run_in_a_project_thread():
    pl = P()
    text = swarm.spawn_file(pl, hooks=False)
    assert "guard hook: NOT RUN in this session" in text
    assert "guard hook: ON" not in text
    assert "guard hook: ON" in swarm.spawn_file(pl, hooks=True)


def test_env_command_reports_guard_not_run(monkeypatch, capsys):
    monkeypatch.setenv("CLAUDE_CODE_PROJECTS_SESSION", "1")
    assert main(["env"]) == 0
    assert "guard hook: NOT RUN" in capsys.readouterr().out
    monkeypatch.delenv("CLAUDE_CODE_PROJECTS_SESSION")
    assert main(["env"]) == 0
    assert "guard hook: expected to run" in capsys.readouterr().out


# ---------- modding agent types (ADR 0002) ----------
def test_agent_type_defaults_and_override():
    assert swarm.agent_type({"role": "fixer"}) == "mc-mod-developer"
    assert swarm.agent_type({"role": "reviewer"}) == "mc-reviewer"
    assert swarm.agent_type({"role": "researcher"}) == "mc-researcher"
    assert swarm.agent_type({"role": "fixer", "agent_type": "mc-asset-artist"}) == "mc-asset-artist"


def test_plan_rejects_agent_type_that_does_not_fit_the_role():
    ws = [W("3-AA-AAA-FIXA", role="fixer", cap=0, model="sonnet")]
    pl = P(workers=ws)
    pl["workers"][0]["agent_type"] = "mc-verifier"
    assert any("does not fit role fixer" in e for e in plan.check(pl))
    pl["workers"][0]["agent_type"] = "mc-release-manager"
    assert not any("agent_type" in e for e in plan.check(pl))


def test_every_skill_agent_and_doc_names_only_real_commands_and_flags():
    """ADR 0002: the modding skills, the agent definitions and the hierarchy doc name only real mch commands, and
    every --flag on a line that runs mch belongs to some mch command."""
    import re
    parsers = _harness_parsers()
    flags = {o for p in parsers.values() for a in p._actions for o in a.option_strings} | {"--write"}
    root = SKILL.parent.parent.parent.parent
    files = [*SKILL.parent.parent.glob("*/SKILL.md"), *AGENTS.glob("*.md"), root / "docs/claude/agent-hierarchy.md",
             *(root / "docs/adr").glob("*.md")]
    for f in files:
        for line in f.read_text().splitlines():
            for cmd in re.findall(r"(?:\bmch|tools/mch\.py) ([a-z][a-z-]+)", line):
                assert cmd in parsers, f"{f}: mch {cmd} is not a command"
            if re.search(r"(?:\bmch|tools/mch\.py) [a-z]", line):
                for flag in re.findall(r"(?<![\w-])(--[a-z][a-z-]+)", line):
                    assert flag in flags, f"{f}: {flag} is not a flag of any mch command"
