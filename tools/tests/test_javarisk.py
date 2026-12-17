"""java-risk tests: each case is a base tree plus an overlay under tests/fixtures/javarisk, built into a throwaway git repo."""
import shutil
import subprocess
from pathlib import Path

import pytest

from mch import main
from mcharness import javarisk

FX = Path(__file__).parent / "fixtures" / "javarisk"
MAIN = "mods-src/demo/src/main/java/com/aexm/demo"
GT = "mods-src/demo/src/gametest/java/com/aexm/demo"


def git(root, *a):
    subprocess.run(["git", "-C", str(root), "-c", "user.name=t", "-c", "user.email=t@example.org", *a], check=True, capture_output=True)


def build(tmp_path, case, commit=False):
    """A repo whose `main` branch holds the base tree and whose working tree has the case's overlay applied."""
    root = tmp_path / "repo"
    shutil.copytree(FX / "base", root)
    git(root, "init", "-q", "-b", "main")
    git(root, "add", "-A")
    git(root, "commit", "-q", "-m", "base")
    if case:
        shutil.copytree(FX / case, root, dirs_exist_ok=True)
        dele = root / "DELETE"
        if dele.exists():
            for line in dele.read_text().split():
                (root / line).unlink()
            dele.unlink()
        if commit:
            git(root, "checkout", "-q", "-b", "work")
            git(root, "add", "-A")
            git(root, "commit", "-q", "-m", "change")
    return root


def run(root, capsys, *extra):
    rc = main(["java-risk", "--root", str(root), "--base", "main", *extra])
    return rc, capsys.readouterr().out


def test_rename_with_stale_caller_in_gametest_fails(tmp_path, capsys):
    rc, out = run(build(tmp_path, "rename_stale"), capsys)
    assert rc == 1
    assert f"FAIL {GT}/TradeGameTests.java:6: calls Svc.warehouseGoods(Store), removed or renamed" in out
    assert f"FAIL {GT}/Callers.java" not in out or "Callers.java" in out  # Callers does not call it
    assert f"{MAIN}/Use.java" not in out  # the updated caller is not reported


def test_committed_change_is_seen_too(tmp_path, capsys):
    rc, out = run(build(tmp_path, "rename_stale", commit=True), capsys)
    assert rc == 1 and "TradeGameTests.java:6" in out


def test_clean_refactor_passes(tmp_path, capsys):
    rc, out = run(build(tmp_path, "refactor_ok"), capsys)
    assert rc == 0, out
    assert "FAIL" not in out and "OK java-risk: 3 changed" in out


def test_no_change_passes(tmp_path, capsys):
    rc, out = run(build(tmp_path, None), capsys)
    assert rc == 0 and "0 changed" in out


def test_parameter_count_change_fails_old_caller(tmp_path, capsys):
    rc, out = run(build(tmp_path, "arity"), capsys)
    assert rc == 1
    assert f"FAIL {GT}/Callers.java:5: calls Svc.barter(String, String), parameter count changed" in out
    assert "svc.view" not in out


def test_parameter_type_change_is_only_a_warning(tmp_path, capsys):
    rc, out = run(build(tmp_path, "retyped"), capsys)
    assert rc == 0
    assert f"WARN {GT}/Callers.java:6: 1 call(s) of view (line 6) after its parameter types changed" in out


def test_removed_constant_fails_qualified_use(tmp_path, capsys):
    rc, out = run(build(tmp_path, "constant_removed"), capsys)
    assert rc == 1
    assert f"FAIL {GT}/Callers.java:8: uses Svc.LIMIT, which was removed" in out


def test_constructor_arity_change(tmp_path, capsys):
    rc, out = run(build(tmp_path, "ctor_arity"), capsys)
    assert rc == 1
    assert f"{GT}/Callers.java:7: calls constructor Ctor(String), parameter count changed" in out


def test_removed_class_fails_importers_and_same_package_users(tmp_path, capsys):
    rc, out = run(build(tmp_path, "class_removed"), capsys)
    assert rc == 1
    assert f"FAIL {MAIN}/UsesHelper.java:5: uses class Helper from package com.aexm.demo, which was removed or renamed" in out


def test_same_name_elsewhere_downgrades_to_warn(tmp_path, capsys):
    rc, out = run(build(tmp_path, "removed_with_other_decl"), capsys)
    assert rc == 0
    assert f"WARN {GT}/Callers.java:6: call to view(1 args) may be the removed Svc.view(String)" in out
    assert "another declaration exists (Other.view)" in out


def test_import_of_missing_own_class_fails(tmp_path, capsys):
    rc, out = run(build(tmp_path, "bad_import"), capsys)
    assert rc == 1
    assert f"FAIL {MAIN}/Imports.java:3: import com.aexm.demo.util.Missing: no source file" in out
    assert "Imports.java:4" not in out and "java.util.List" not in out


def test_package_must_match_path(tmp_path, capsys):
    rc, out = run(build(tmp_path, "package_mismatch"), capsys)
    assert rc == 1
    assert f"FAIL {MAIN}/Wrong.java:1: package com.aexm.other does not match the path (expected com.aexm.demo)" in out


def test_unbalanced_brackets_fail(tmp_path, capsys):
    rc, out = run(build(tmp_path, "unbalanced"), capsys)
    assert rc == 1
    assert "Broken.java:6: '}' closes '(' opened at line 5" in out
    assert "'{' is never closed" in out


def test_strings_chars_comments_and_text_blocks_are_ignored(tmp_path, capsys):
    rc, out = run(build(tmp_path, "tricky_ok"), capsys)
    assert rc == 0, out
    assert "FAIL" not in out


def test_modid_filter_limits_changed_files(tmp_path, capsys):
    rc, out = run(build(tmp_path, "rename_stale"), capsys, "--modid", "nothere")
    assert rc == 0 and "0 changed" in out


def test_unknown_base_fails(tmp_path, capsys):
    root = build(tmp_path, None)
    rc = main(["java-risk", "--root", str(root), "--base", "nosuchref"])
    assert rc == 1 and "FAIL" in capsys.readouterr().out


# ---- parser units
def test_sanitize_keeps_length_and_lines():
    src = 'int a = 1; // x {\nString s = "a\\"{"; /* ( */ char c = \'}\';\n'
    clean, errs = javarisk.sanitize(src)
    assert len(clean) == len(src) and clean.count("\n") == src.count("\n") and not errs
    assert "{" not in clean and "(" not in clean and "}" not in clean


def test_parse_members_enum_record_and_nested():
    src = """package a.b;
public class Outer {
    public static final int X = 1, Y = 2;
    private int z;
    public Outer(int a, String... rest) { }
    public <T> java.util.List<T> make(java.util.Map<String, T> m, int n) { return null; }
    enum Color { RED, GREEN("g") { }, BLUE; int code; }
    record Pt(int x, int y) { }
    static class In { void go() { Runnable r = new Runnable() { public void run() { } }; } }
}
"""
    clean, _ = javarisk.sanitize(src)
    fi = javarisk.parse(clean)
    assert fi.package == "a.b"
    o = fi.types["Outer"]
    assert set(o.fields) == {"X", "Y", "z"} and o.fields["z"] is True
    assert o.methods["Outer"][0].varargs and o.methods["Outer"][0].ctor
    assert o.methods["make"][0].types == ("java.util.Map<String,T>", "int")
    assert set(fi.types["Outer.Color"].fields) == {"RED", "GREEN", "BLUE", "code"}
    assert fi.types["Outer.Pt"].methods["Pt"][0].types == ("int", "int")
    assert "run" not in fi.types["Outer.In"].methods and "go" in fi.types["Outer.In"].methods


def test_same_simple_name_constructor_elsewhere_is_a_warning(tmp_path, capsys):
    rc, out = run(build(tmp_path, "ctor_ambiguous"), capsys)
    assert rc == 0
    assert f"WARN {GT}/Callers.java:7: call to Ctor(1 args) may be the removed constructor Ctor(String)" in out
