"""Tests for the swarm guard hook (.claude/hooks/mc_swarm_guard.py): run as a subprocess on JSON fixtures.

Cases (ADR 0002): allowed, over the per-worker cap, role pool exhausted, write outside the allowed paths, no
marker, main session, malformed input.
"""
import json
import os
import subprocess
import sys
from pathlib import Path

import pytest

GUARD = Path(__file__).resolve().parents[2] / ".claude" / "hooks" / "mc_swarm_guard.py"


@pytest.fixture
def proj(tmp_path):
    d = tmp_path / "proj"
    (d / ".mc-swarm").mkdir(parents=True)
    marker = {"plan_id": "p", "owner": "2-WC-AAA", "budget": 100, "project_dir": str(d), "tmp_dir": str(tmp_path / "scratch"),
              "fetch": {"researcher": {"pool": 3, "max_cap": 2}, "verifier": {"pool": 1, "max_cap": 1}},
              "write_allow": {"researcher": ["ops/research/2-WC-AAA/out.jsonl", "ops/research/2-WC-AAA/res2.jsonl"],
                              "verifier": ["ops/research/2-WC-AAA/ver.verdicts.jsonl"]}}
    (d / ".mc-swarm" / "active.json").write_text(json.dumps(marker))
    return d


def run(proj, payload, raw=None):
    env = {**os.environ, "CLAUDE_PROJECT_DIR": str(proj)}
    stdin = raw if raw is not None else json.dumps(payload)
    return subprocess.run([sys.executable, str(GUARD)], input=stdin, capture_output=True, text=True, env=env, timeout=30)


def fetch(agent="a1", atype="mc-researcher", tool="WebFetch"):
    return {"hook_event_name": "PreToolUse", "tool_name": tool, "tool_input": {"url": "https://example.org"},
            "agent_id": agent, "agent_type": atype}


def write(path, agent="a1", tool="Write", atype="mc-researcher"):
    return {"hook_event_name": "PreToolUse", "tool_name": tool, "tool_input": {"file_path": str(path)},
            "agent_id": agent, "agent_type": atype}


def log(proj):
    p = proj / ".mc-swarm" / "toollog.jsonl"
    return [json.loads(x) for x in p.read_text().splitlines()] if p.exists() else []


def test_fetch_allowed_and_logged(proj):
    r = run(proj, fetch())
    assert r.returncode == 0 and r.stderr == ""
    e = log(proj)
    assert e[0]["plan_id"] == "p"
    assert len(e) == 1 and e[0]["agent_id"] == "a1" and e[0]["agent_type"] == "mc-researcher" and e[0]["tool"] == "WebFetch" and e[0]["ts"]


def test_per_worker_cap_blocks_with_one_line(proj):
    assert run(proj, fetch()).returncode == 0
    assert run(proj, fetch(tool="mcp__Exa__web_fetch_exa")).returncode == 0
    r = run(proj, fetch())  # third call by the same agent, cap 2
    assert r.returncode == 2 and r.stderr.count("\n") == 1 and "fetch cap (2 of 2)" in r.stderr
    assert log(proj)[-1]["blocked"] is True
    # a blocked call does not use up the pool: another agent still has pool left (3 total, 2 used)
    assert run(proj, fetch(agent="a2")).returncode == 0


def test_role_pool_exhausted(proj):
    for agent in ("a1", "a2", "a3"):
        assert run(proj, fetch(agent=agent)).returncode == 0
    r = run(proj, fetch(agent="a4"))
    assert r.returncode == 2 and "researcher fetch pool is used up (3 of 3)" in r.stderr
    # the verifier pool is separate
    assert run(proj, fetch(agent="v1", atype="mc-verifier", tool="WebSearch")).returncode == 0
    assert run(proj, fetch(agent="v2", atype="mc-verifier")).returncode == 2


def test_cap_zero_blocks_every_fetch(proj):
    m = json.loads((proj / ".mc-swarm" / "active.json").read_text())
    m["fetch"]["researcher"] = {"pool": 0, "max_cap": 0}
    (proj / ".mc-swarm" / "active.json").write_text(json.dumps(m))
    assert run(proj, fetch()).returncode == 2


def test_write_inside_and_outside(proj):
    ok = proj / "ops" / "research" / "2-WC-AAA" / "out.jsonl"
    assert run(proj, write(ok)).returncode == 0
    assert run(proj, write(proj / "ops" / "research" / "2-WC-AAA" / "res2.jsonl", tool="Edit")).returncode == 0
    r = run(proj, write(proj / "src" / "pbip" / "cli.py"))
    assert r.returncode == 2 and "outside the paths this worker may write" in r.stderr
    assert run(proj, write(proj / "ops" / "research" / "2-WC-AAA" / ".." / ".." / ".." / "CLAUDE.md")).returncode == 2
    assert run(proj, write(proj / "ops" / "research" / "2-WC-AAA-EVIL" / "x.md")).returncode == 2  # prefix is a directory
    assert run(proj, write(proj / ".env")).returncode == 2


def test_tmp_dir_comes_from_the_marker(proj):
    scratch = proj.parent / "scratch"
    assert run(proj, write(scratch / "a.txt")).returncode == 0
    assert run(proj, write("/etc/passwd")).returncode == 2
    m = json.loads((proj / ".mc-swarm" / "active.json").read_text())
    del m["tmp_dir"]
    (proj / ".mc-swarm" / "active.json").write_text(json.dumps(m))
    assert run(proj, write(scratch / "a.txt")).returncode == 2  # nothing hard-coded


def test_write_paths_are_per_role_and_not_the_whole_owner_folder(proj):  # FREV-04
    d = proj / "ops" / "research" / "2-WC-AAA"
    # a researcher: its role's outputs, not the verifier's and not another file in the owner folder
    assert run(proj, write(d / "res2.jsonl")).returncode == 0
    assert run(proj, write(d / "ver.verdicts.jsonl")).returncode == 2
    assert run(proj, write(d / "other.md")).returncode == 2
    # a verifier: only verifier outputs
    assert run(proj, write(d / "ver.verdicts.jsonl", agent="v1", atype="mc-verifier")).returncode == 0
    assert run(proj, write(d / "out.jsonl", agent="v1", atype="mc-verifier")).returncode == 2
    assert run(proj, write(proj / "src" / "pbip" / "x.py", agent="v1", atype="mc-verifier")).returncode == 2


def test_log_lines_of_another_plan_do_not_count(proj):  # FREV-03
    old = {"ts": "t", "plan_id": "old-plan", "agent_id": "a1", "agent_type": "mc-researcher", "tool": "WebFetch"}
    (proj / ".mc-swarm" / "toollog.jsonl").write_text((json.dumps(old) + "\n") * 5 + json.dumps({k: v for k, v in old.items() if k != "plan_id"}) + "\n")
    assert run(proj, fetch()).returncode == 0  # five old lines for a1 and the pool of 3 would block it otherwise
    assert log(proj)[-1].get("plan_id") == "p"
    assert run(proj, fetch()).returncode == 0
    assert run(proj, fetch()).returncode == 2  # this plan's own cap of 2


def test_read_of_env_files_is_denied_for_workers_only(proj):  # FREV-14
    for name in (".env", ".env.local", ".ENV.production"):
        r = run(proj, {**fetch(tool="Read"), "tool_input": {"file_path": str(proj / name)}})
        assert r.returncode == 2 and r.stderr.count("\n") == 1 and "SECRET" not in r.stderr
    for name in (".env.example", "README.md", "environment.py", "src/.envrc"):
        assert run(proj, {**fetch(tool="Read"), "tool_input": {"file_path": str(proj / name)}}).returncode == 0
    main = {**fetch(tool="Read"), "tool_input": {"file_path": str(proj / ".env")}}
    del main["agent_id"]
    assert run(proj, main).returncode == 0
    (proj / ".mc-swarm" / "active.json").unlink()
    assert run(proj, {**fetch(tool="Read"), "tool_input": {"file_path": str(proj / ".env")}}).returncode == 0


def test_env_read_through_a_symlink_is_denied(proj):
    (proj / ".env").write_text("K=v")
    (proj / "notes.txt").symlink_to(proj / ".env")
    assert run(proj, {**fetch(tool="Read"), "tool_input": {"file_path": str(proj / "notes.txt")}}).returncode == 2


def test_notebook_edit_is_checked(proj):
    p = {"hook_event_name": "PreToolUse", "tool_name": "NotebookEdit", "tool_input": {"notebook_path": str(proj / "n.ipynb")},
         "agent_id": "a1", "agent_type": "mc-researcher"}
    assert run(proj, p).returncode == 2


def test_no_marker_is_a_noop(proj):
    (proj / ".mc-swarm" / "active.json").unlink()
    assert run(proj, write(proj / "src" / "x.py")).returncode == 0
    assert run(proj, fetch()).returncode == 0
    assert log(proj) == []


def test_main_session_is_never_limited(proj):
    p = write(proj / "src" / "x.py")
    del p["agent_id"]
    assert run(proj, p).returncode == 0
    f = fetch()
    del f["agent_id"]
    for _ in range(5):
        assert run(proj, f).returncode == 0


@pytest.mark.parametrize("raw", ["not json", "", "[]", '{"tool_name": 5, "agent_id": "a"}', "null"])
def test_malformed_input_fails_open(proj, raw):
    r = run(proj, None, raw=raw)
    assert r.returncode == 0 and r.stderr == ""


def test_broken_marker_fails_open(proj):
    (proj / ".mc-swarm" / "active.json").write_text("{broken")
    assert run(proj, write(proj / "src" / "x.py")).returncode == 0


def test_other_tools_and_events_pass(proj):
    p = fetch(tool="Grep")
    assert run(proj, p).returncode == 0
    p = fetch()
    p["hook_event_name"] = "PostToolUse"
    assert run(proj, p).returncode == 0


SETTINGS = GUARD.parent.parent / "settings.json"


def _settings_command():
    entries = json.loads(SETTINGS.read_text())["hooks"]["PreToolUse"]
    assert len(entries) == 1 and len(entries[0]["hooks"]) == 1
    return entries[0]["hooks"][0]["command"]


def test_guard_is_wired_project_wide_and_not_in_agent_frontmatter():  # 2-WC-HARN-GRD
    root = GUARD.parent.parent
    cfg = json.loads(SETTINGS.read_text())
    assert set(cfg) == {"hooks"} and set(cfg["hooks"]) == {"PreToolUse"}
    assert cfg["hooks"]["PreToolUse"][0]["matcher"] == "WebFetch|WebSearch|mcp__Exa__.*|Write|Edit|Read"
    cmd = _settings_command()
    assert "exec python3" in cmd and "exec python " in cmd and "/.claude/hooks/mc_swarm_guard.py" in cmd
    for name in ("mc-researcher", "mc-verifier", "mc-research-lead"):
        front = (root / "agents" / f"{name}.md").read_text().split("---")[1]
        assert "hooks:" not in front  # definitions with frontmatter hooks were not offered in cloud threads


def test_agent_types_outside_guard_types_pass(proj):
    m = json.loads((proj / ".mc-swarm" / "active.json").read_text())
    m["guard_types"] = ["mc-researcher", "mc-verifier"]
    (proj / ".mc-swarm" / "active.json").write_text(json.dumps(m))
    for _ in range(4):
        assert run(proj, fetch(atype="general-purpose")).returncode == 0
    assert run(proj, write(proj / "src" / "x.py", atype="Explore")).returncode == 0
    assert log(proj) == []
    assert run(proj, write(proj / "src" / "x.py")).returncode == 2


def test_standin_gets_combined_pool_and_union_of_write_paths(proj):
    m = json.loads((proj / ".mc-swarm" / "active.json").read_text())
    m["guard_types"] = ["mc-researcher", "mc-verifier", "general-purpose"]
    (proj / ".mc-swarm" / "active.json").write_text(json.dumps(m))
    gp = "general-purpose"
    assert run(proj, fetch(agent="s1", atype=gp)).returncode == 0
    assert run(proj, fetch(agent="s1", atype=gp)).returncode == 0
    r = run(proj, fetch(agent="s1", atype=gp))  # larger cap of the two roles is 2
    assert r.returncode == 2 and "reached its fetch cap (2 of 2)" in r.stderr
    assert run(proj, fetch(agent="s2", atype=gp)).returncode == 0
    assert run(proj, fetch(agent="s3", atype=gp)).returncode == 0
    r = run(proj, fetch(agent="s4", atype=gp))  # combined pool 3 + 1 = 4 used up
    assert r.returncode == 2 and "pool is used up (4 of 4)" in r.stderr
    assert run(proj, write(proj / "ops" / "research" / "2-WC-AAA" / "out.jsonl", atype=gp)).returncode == 0
    assert run(proj, write(proj / "ops" / "research" / "2-WC-AAA" / "ver.verdicts.jsonl", atype=gp)).returncode == 0
    assert run(proj, write(proj / "src" / "x.py", atype=gp)).returncode == 2


@pytest.mark.skipif(os.name == "nt", reason="the hook command needs a POSIX sh")
def test_hook_command_propagates_the_guard_exit_code(proj):  # FREV-09
    cmd = _settings_command()
    # the command, run as Claude Code runs it (a shell line), with CLAUDE_PROJECT_DIR set to a project holding GUARD
    (proj / ".claude" / "hooks").mkdir(parents=True)
    (proj / ".claude" / "hooks" / "mc_swarm_guard.py").write_text(GUARD.read_text())
    env = {**os.environ, "CLAUDE_PROJECT_DIR": str(proj)}
    blocked = subprocess.run(cmd, shell=True, input=json.dumps(write(proj / "src" / "x.py")), capture_output=True, text=True, env=env, timeout=30)
    assert blocked.returncode == 2 and "mc swarm guard" in blocked.stderr
    ok = subprocess.run(cmd, shell=True, input=json.dumps(write(proj / "ops" / "research" / "2-WC-AAA" / "out.jsonl")),
                        capture_output=True, text=True, env=env, timeout=30)
    assert ok.returncode == 0


@pytest.mark.skipif(os.name == "nt", reason="the hook command needs a POSIX sh")
def test_hook_command_falls_back_to_python_without_python3(proj, tmp_path):  # FREV-09
    import shutil
    bindir = tmp_path / "bin"
    bindir.mkdir()
    (bindir / "python").symlink_to(sys.executable)
    for tool in ("sh",):
        (bindir / tool).symlink_to(shutil.which(tool))
    (proj / ".claude" / "hooks").mkdir(parents=True)
    (proj / ".claude" / "hooks" / "mc_swarm_guard.py").write_text(GUARD.read_text())
    env = {"PATH": str(bindir), "CLAUDE_PROJECT_DIR": str(proj)}
    cmd = _settings_command()
    r = subprocess.run(cmd, shell=True, input=json.dumps(write(proj / "src" / "x.py")), capture_output=True, text=True, env=env, timeout=30)
    assert r.returncode == 2 and "mc swarm guard" in r.stderr
