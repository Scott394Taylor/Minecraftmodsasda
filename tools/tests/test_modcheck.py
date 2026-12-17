"""Tests for mch preflight (tools/mcharness/modcheck.py). Fixtures only, no network, no git changes."""
import json
import shutil
from pathlib import Path

import pytest

from mcharness import modcheck

GOOD = Path(__file__).parent / "fixtures" / "modcheck" / "good"


@pytest.fixture
def root(tmp_path):
    shutil.copytree(GOOD, tmp_path / "r")
    return tmp_path / "r"


def mod(root):
    return root / "mods-src" / "demo"


def run(root, only, **kw):
    return modcheck.run_checks(root, "demo", [only], **kw)


def levels(rows):
    return {r["level"] for r in rows}


def test_good_fixture_passes_every_check(root):
    rows = modcheck.run_checks(root, "demo")
    assert levels(rows) == {"OK"}, rows


def test_unknown_target_fails(root):
    assert levels(modcheck.run_checks(root, "nope")) == {"FAIL"}


def test_pins_fail_then_warn(root):
    p = mod(root) / "gradle.properties"
    p.write_text(p.read_text().replace("21.1.238", "21.1.268"))
    assert levels(run(root, "pins")) == {"FAIL"}
    assert levels(run(root, "pins", allow_pin_change=True)) == {"WARN"}


def test_version_bad_format_id_and_toml(root):
    p = mod(root) / "gradle.properties"
    p.write_text(p.read_text().replace("1.2.3-test", "1.2"))
    assert any("not MAJOR.MINOR.PATCH" in r["message"] for r in run(root, "version"))
    p.write_text(p.read_text().replace("mod_id=demo", "mod_id=other"))
    msgs = " ".join(r["message"] for r in run(root, "version") if r["level"] == "FAIL")
    assert "differs from folder" in msgs and "does not include" in msgs


def test_version_needs_minecolonies_dependency(root):
    t = mod(root) / "src/main/resources/META-INF/neoforge.mods.toml"
    t.write_text(t.read_text().replace('"minecolonies"', '"other"'))
    assert any("no minecolonies dependency" in r["message"] for r in run(root, "version"))


def test_jar_in_tree_fails_but_build_dir_is_ignored(root):
    (mod(root) / "build").mkdir()
    (mod(root) / "build" / "ok.jar").write_bytes(b"x")
    assert levels(run(root, "jars")) == {"OK"}
    (mod(root) / "libs").mkdir()
    (mod(root) / "libs" / "bad.jar").write_bytes(b"x")
    assert levels(run(root, "jars")) == {"FAIL"}


def test_new_mixin_config_and_class_fail(root):
    res = mod(root) / "src/main/resources"
    (res / "demo.mixins.json").write_text(json.dumps({"package": "com.aexm.demo.mixin", "mixins": ["XMixin"]}))
    rows = run(root, "mixins")
    assert levels(rows) == {"FAIL"} and "Scott's decision" in rows[1]["message"]


def test_mixin_annotation_without_config_fails(root):
    (mod(root) / "src/main/java/com/aexm/demo/Sneaky.java").write_text("@Mixin(Foo.class)\nclass Sneaky {}\n")
    assert levels(run(root, "mixins")) == {"FAIL"}


def test_real_colonynations_mixins_are_allowlisted():
    rows = modcheck.run_checks(Path(__file__).resolve().parents[2], "colonynations", ["mixins"])
    assert levels(rows) == {"OK"}


@pytest.mark.parametrize("tok", modcheck.REFLECTION_TOKENS)
def test_new_reflection_fails(root, tok):
    (mod(root) / "src/main/java/com/aexm/demo/R.java").write_text(f"class R {{ void f() {{ x.{tok}; }} }}\n")
    assert levels(run(root, "reflection")) == {"FAIL"}


def test_reflection_in_comment_is_ignored(root):
    assert levels(run(root, "reflection")) == {"OK"}


def test_json_syntax_and_duplicate_keys_fail(root):
    d = mod(root) / "src/main/resources/data/demo"
    d.mkdir(parents=True)
    (d / "broken.json").write_text("{")
    (d / "dupe.json").write_text('{"a": 1, "a": 2}')
    msgs = " ".join(r["message"] for r in run(root, "json"))
    assert "broken.json" in msgs and "duplicate key 'a'" in msgs


def test_resource_path_with_uppercase_fails(root):
    d = mod(root) / "src/main/resources/assets/demo/textures"
    d.mkdir(parents=True)
    (d / "Bad Name.png").write_bytes(b"x")
    assert levels(run(root, "paths")) == {"FAIL"}


def test_lang_missing_key_warns_then_fails_strict(root):
    j = mod(root) / "src/main/java/com/aexm/demo/Demo.java"
    j.write_text(j.read_text() + 'class M { Object e = Component.translatableWithFallback("demo.missing", "x"); }\n')
    rows = run(root, "lang")
    assert levels(rows) == {"WARN"} and "demo.missing" in " ".join(r["message"] for r in rows)
    assert levels(run(root, "lang", strict_lang=True)) == {"FAIL"}


def test_lang_ignores_dynamic_prefix_and_foreign_namespace(root):
    assert levels(run(root, "lang")) == {"OK"}


def test_docs_warn_without_version(root):
    (mod(root) / "docs" / "notes.md").write_text("nothing here")
    assert levels(run(root, "docs")) == {"WARN"}


def test_cli_exit_codes_json_and_only(root, capsys):
    import argparse
    ap = argparse.ArgumentParser()
    modcheck.register(ap.add_subparsers())
    a = ap.parse_args(["preflight", "demo", "--root", str(root), "--only", "pins", "--json"])
    assert a.mc_run(a) == 0
    assert json.loads(capsys.readouterr().out)[0]["check"] == "pins"
    p = mod(root) / "gradle.properties"
    p.write_text(p.read_text().replace("9624268", "1"))
    a = ap.parse_args(["preflight", "all", "--root", str(root), "--only", "pins"])
    assert a.mc_run(a) == 1
    assert "FAIL [demo] pins" in capsys.readouterr().out
