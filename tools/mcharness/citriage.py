"""`mch ci-triage`: classify the failed jobs of a GitHub Actions run (CLAUDE.md, Building and testing).

Sources: `--log FILE` (offline), or `gh api` REST calls (GraphQL and `gh pr` / `gh run` are refused in these sessions):
  repos/{o}/{r}/actions/runs/{id}/jobs, repos/{o}/{r}/actions/jobs/{id}/logs, repos/{o}/{r}/pulls/{n},
  repos/{o}/{r}/actions/runs?branch=B, repos/{o}/{r}/compare/{base}...{sha}.
Classes: javac compile error, unit (JUnit) failure, GameTest failure, Python data/generator check, no log, unknown.
Known flaky GameTests come from data/citriage/known_flaky.json. Classification is by log text patterns, so an
unfamiliar log format lands in "unknown" with the last error lines; it never guesses a pass.
Prints OK / WARN / FAIL lines; exits 1 when a failure needs action (anything but a flaky-only GameTest failure) or the
run could not be read.
"""
from __future__ import annotations

import json
import re
import subprocess
from pathlib import Path

DATA = Path(__file__).resolve().parent / "data" / "citriage" / "known_flaky.json"

_TS = re.compile(r"^\ufeff?\d{4}-\d\d-\d\dT[\d:.]+Z ?")
_ANSI = re.compile(r"\x1b\[[0-9;]*m")
_JAVAC = re.compile(r"^(?P<file>\S+\.java):(?P<line>\d+): error: (?P<msg>.*)$")
_JUNIT = re.compile(r"^(?P<cls>\w+) > (?P<name>[^\n]+?) FAILED$")
_GT_FAIL = re.compile(r"LogTestReporter\]: (?P<test>\w+) failed at [^!]*! ?(?P<msg>.*)$")
_GT_SUMMARY = re.compile(r"(\d+) required tests failed")
_GT_COMPLETE = re.compile(r"(\d+) GAME TESTS COMPLETE")
_GT_LIST = re.compile(r"GameTestServer\]:\s+- (\w+)\s*$")
_PY_RUN = re.compile(r"^##\[group\]Run (?:python3?|pip)\b.*$|^##\[group\]Run .*(?:validate_data|check_data|gen_blueprints|textgen)")
_PY_ERR = re.compile(r"^(?:ERROR|FAIL|Traceback|\w*Error:)")


def clean(line: str) -> str:
    return _ANSI.sub("", _TS.sub("", line.rstrip("\n")))


def load_flaky(path: Path = DATA) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))["tests"]


def classify(text: str) -> dict:
    """Classify one job log. Returns {"kind", "items": [...], "detail": [...]} where kind is one of
    compile, unit, gametest, data, none, unknown."""
    if not text.strip():
        return {"kind": "none", "items": [], "detail": []}
    lines = [clean(x) for x in text.splitlines()]
    compile_errs, seen = [], set()
    for ln in lines:
        m = _JAVAC.match(ln.strip())
        if m:
            key = (m["file"], m["line"], m["msg"])
            if key not in seen:  # gradle prints each error twice (task output and summary)
                seen.add(key)
                compile_errs.append(f"{_short(m['file'])}:{m['line']}: {m['msg']}")
    if compile_errs:
        return {"kind": "compile", "items": compile_errs, "detail": []}
    gt_names, gt_msgs = [], {}
    for ln in lines:
        m = _GT_FAIL.search(ln)
        if m:
            gt_msgs.setdefault(m["test"], m["msg"][:200])
        m = _GT_LIST.search(ln)
        if m and m[1] not in gt_names:
            gt_names.append(m[1])
    for n in gt_msgs:
        if n not in gt_names:
            gt_names.append(n)
    if gt_names or any(_GT_SUMMARY.search(ln) for ln in lines):
        return {"kind": "gametest", "items": gt_names, "detail": [f"{n}: {gt_msgs.get(n, '(no reason line)')}" for n in gt_names]}
    junit = [f"{m['cls']} > {m['name']}" for m in (_JUNIT.match(ln.strip()) for ln in lines) if m]
    if junit or any(re.search(r"\d+ tests completed, \d+ failed", ln) for ln in lines):
        reasons = []
        for i, ln in enumerate(lines):
            if _JUNIT.match(ln.strip()) and i + 1 < len(lines):
                reasons.append(lines[i + 1].strip()[:160])
        return {"kind": "unit", "items": junit, "detail": reasons}
    run_py = any(_PY_RUN.match(ln) for ln in lines)
    py_errs = [ln.strip() for ln in lines if _PY_ERR.match(ln.strip())]
    if run_py and py_errs:
        return {"kind": "data", "items": py_errs[:10], "detail": []}
    errs = [ln.strip() for ln in lines if "##[error]" in ln or "FAILURE:" in ln or "error:" in ln.lower()]
    return {"kind": "unknown", "items": errs[-5:], "detail": []}


def _short(path: str) -> str:
    return path.split("/mods-src/", 1)[1] if "/mods-src/" in path else path


def verdict(findings: list[dict], flaky: dict, touched: list[str] | None) -> tuple[str, bool]:
    """(verdict line, needs_action). `touched` is the changed file list or None when unknown."""
    if not findings:
        return "OK no failed job found", False
    other = [f for f in findings if f["kind"] != "gametest"]
    gt = [n for f in findings if f["kind"] == "gametest" for n in f["items"]]
    unknown_gt = [n for n in gt if n not in flaky]
    if other or unknown_gt:
        names = {"compile": "javac compile error", "unit": "unit test failure", "data": "Python data check",
                 "none": "job without a log", "unknown": "unclassified failure"}
        return ("FAIL fix the root cause: " + ", ".join(sorted({names.get(f["kind"], f["kind"]) for f in other})
                + ([f"GameTest {', '.join(unknown_gt)}"] if unknown_gt else []))
                + ". Never skip or disable a test to get green; re-run a failed job at most once."), True
    if not gt:
        return "WARN failed job with no classified failure", True
    touching = []
    for n in gt:
        for p in flaky[n].get("code_paths", []):
            if touched is not None and any(t.endswith(p) for t in touched):
                touching.append(n)
    if touching:
        return (f"FAIL known flaky GameTest {', '.join(touching)} failed on a change that touches its code: treat it as a "
                "real failure, read the reason line"), True
    scope = "on a change that does not touch its code" if touched is not None else "(changed files unknown: check that the change does not touch its code)"
    return (f"WARN only known flaky GameTest {', '.join(gt)} failed {scope}: say so in the PR, re-run the failed job once, "
            "do not change unrelated code; never skip or disable a test"), False


# ---------- gh api ----------
def _owner_repo(root: Path) -> str:
    out = subprocess.run(["git", "-C", str(root), "remote", "get-url", "origin"], capture_output=True, text=True, check=True).stdout.strip()
    m = re.search(r"github\.com[:/]([^/]+/[^/]+?)(?:\.git)?$", out)
    if not m:
        raise ValueError(f"cannot read owner/repo from origin URL {out!r}")
    return m[1]


def gh_api(path: str, raw: bool = False):
    p = subprocess.run(["gh", "api", path], capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError(f"gh api {path} failed: {(p.stderr or p.stdout).strip()[:200]}")
    return p.stdout if raw else json.loads(p.stdout)


def _run_for(args, repo: str) -> dict:
    if args.run_id:
        return gh_api(f"repos/{repo}/actions/runs/{args.run_id}")
    if args.pr:
        sha = gh_api(f"repos/{repo}/pulls/{args.pr}")["head"]["sha"]
        runs = gh_api(f"repos/{repo}/actions/runs?head_sha={sha}&per_page=30")["workflow_runs"]
    else:
        runs = gh_api(f"repos/{repo}/actions/runs?branch={args.branch}&per_page=30")["workflow_runs"]
    failed = [r for r in runs if r["conclusion"] == "failure"]
    if not failed:
        raise LookupError("no failed run found")
    return failed[0]


def run(args) -> int:
    root = Path(args.root)
    flaky = load_flaky()
    findings: list[dict] = []
    touched = None
    out: list[str] = []
    if args.log:
        for f in args.log:
            c = classify(Path(f).read_text(encoding="utf-8", errors="replace"))
            c["job"] = Path(f).name
            findings.append(c)
        touched = _touched_arg(args)
    else:
        try:
            repo = _owner_repo(root)
            r = _run_for(args, repo)
            out.append(f"OK run {r['id']} {r['name']} on {r['head_branch']} at {r['head_sha'][:7]}: {r['conclusion']}")
            jobs = gh_api(f"repos/{repo}/actions/runs/{r['id']}/jobs?per_page=100")["jobs"]
            for j in jobs:
                if j["conclusion"] != "failure":
                    continue
                try:
                    text = gh_api(f"repos/{repo}/actions/jobs/{j['id']}/logs", raw=True)
                except RuntimeError:
                    text = ""
                c = classify(text)
                c["job"] = f"{j['name']} ({j['id']})"
                c["step"] = next((s["name"] for s in j.get("steps", []) if s.get("conclusion") == "failure"), "")
                findings.append(c)
            touched = _touched_arg(args)
            if touched is None and r.get("head_sha"):
                try:
                    prs = r.get("pull_requests") or gh_api(f"repos/{repo}/commits/{r['head_sha']}/pulls")
                    base = prs[0]["base"]["sha"] if prs else "main"  # a merged PR's branch is empty against today's main
                    cmp = gh_api(f"repos/{repo}/compare/{base}...{r['head_sha']}")
                    touched = [f["filename"] for f in cmp.get("files", [])] or None
                    if touched is None:
                        out.append("WARN no changed files found against the PR base or main (already merged?); pass --touched")
                except RuntimeError:
                    out.append("WARN could not list the changed files; flaky verdict cannot say whether the change touches the test")
        except (RuntimeError, LookupError, ValueError, subprocess.CalledProcessError) as e:
            print(f"FAIL {e}")
            return 1
    for f in findings:
        step = f" [step {f['step']}]" if f.get("step") else ""
        k = f["kind"]
        if k == "none":
            out.append(f"FAIL {f['job']}{step}: no log (setup failure, cancelled or log expired): open the run page")
        elif k == "compile":
            out.append(f"FAIL {f['job']}{step}: javac compile error, {len(f['items'])} error(s)")
            out += [f"FAIL   {i}" for i in f["items"]]
        elif k == "unit":
            out.append(f"FAIL {f['job']}{step}: unit test failure, {len(f['items'])} test(s)")
            out += [f"FAIL   {i}" for i in f["items"]]
            out += [f"       {d}" for d in f["detail"][:3]]
        elif k == "gametest":
            allflaky = all(n in flaky for n in f["items"])
            out.append(f"{'WARN' if allflaky else 'FAIL'} {f['job']}{step}: GameTest failure, {len(f['items'])} test(s)")
            for n, d in zip(f["items"], f["detail"] + [""] * len(f["items"])):
                tag = " [KNOWN FLAKY: " + flaky[n]["status"] + "]" if n in flaky else ""
                out.append(f"{'WARN' if n in flaky else 'FAIL'}   {d or n}{tag}")
        elif k == "data":
            out.append(f"FAIL {f['job']}{step}: Python data/generator check")
            out += [f"FAIL   {i}" for i in f["items"]]
        else:
            out.append(f"WARN {f['job']}{step}: unclassified failure")
            out += [f"       {i}" for i in f["items"]]
    v, action = verdict(findings, flaky, touched)
    out.append(v)
    print("\n".join(out))
    return 1 if action else 0


def _touched_arg(args):
    t = getattr(args, "touched", None)
    return list(t) if t else None


def register(subparsers) -> None:
    from mcharness.ledger import REPO_ROOT
    p = subparsers.add_parser("ci-triage", help="classify the failed jobs of a CI run (compile, unit, GameTest, data) and mark known flaky tests")
    p.add_argument("run_id", nargs="?", help="workflow run id")
    p.add_argument("--pr", type=int, help="triage the newest failed run of this PR's head commit")
    p.add_argument("--branch", help="triage the newest failed run on this branch")
    p.add_argument("--log", nargs="+", metavar="FILE", help="classify saved job log(s) offline (no network)")
    p.add_argument("--touched", nargs="+", metavar="PATH", help="changed files, for the flaky verdict (default: compare main...run commit)")
    p.add_argument("--root", default=str(REPO_ROOT))
    p.set_defaults(mc_run=_dispatch)


def _dispatch(args) -> int:
    if not (args.run_id or args.pr or args.branch or args.log):
        print("FAIL give a run id, --pr N, --branch B or --log FILE")
        return 1
    return run(args)
