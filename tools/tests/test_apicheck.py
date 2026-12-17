"""Tests for mcharness.apicheck on a tiny fake MineColonies tree (no network, no real source)."""
import shutil
from pathlib import Path

import pytest

from mcharness import apicheck

FIX = Path(__file__).parent / "fixtures" / "apicheck"


@pytest.fixture
def root(tmp_path):
    shutil.copytree(FIX / "addon", tmp_path / "mods-src" / "demo")
    return tmp_path


def run(capsys, root, *extra, modid="demo"):
    import argparse
    p = argparse.ArgumentParser()
    sub = p.add_subparsers()
    apicheck.register(sub)
    args = p.parse_args(["api-check", modid, "--root", str(root), *extra])
    code = args.mc_run(args)
    return code, capsys.readouterr().out


def good_only(root):
    for f in ("BadClass", "BadMember"):
        for p in (root / "mods-src" / "demo").rglob(f"{f}.java"):
            p.unlink()


def test_good_addon_resolves_nested_and_static(capsys, root):
    good_only(root)
    code, out = run(capsys, root, "--source", f"minecolonies={FIX / 'mc'}")
    assert code == 0, out
    assert "4 imports checked, 4 resolved, 0 FAIL, 0 WARN" in out  # IFake, IFake.Inner, IFake.Kind, static TICKS


def test_missing_class_fails(capsys, root):
    code, out = run(capsys, root, "--source", f"minecolonies={FIX / 'mc'}")
    assert code == 1
    assert "FAIL" in out and "IMissing" in out
    assert "NoSuchInner" in out  # a missing nested class too


def test_static_wildcard_of_real_class_ok(capsys, root):
    code, out = run(capsys, root, "--source", f"minecolonies={FIX / 'mc'}")
    assert "Consts.*" not in out.replace("OK", "")  # resolved, so no FAIL line names it


def test_missing_member_warns_not_fails(capsys, root):
    for p in (root / "mods-src" / "demo").rglob("BadClass.java"):
        p.unlink()
    code, out = run(capsys, root, "--source", f"minecolonies={FIX / 'mc'}")
    assert code == 0
    assert "WARN" in out and "colony.inventedMethod" in out
    assert "getBaseId" not in out  # a supertype member is found
    assert "WARN UNCHECKED 1 com.ldtteam" in out


def test_no_checkout_fails_with_command(capsys, root):
    code, out = run(capsys, root)
    assert code == 1
    assert out.startswith("FAIL") and "git clone --depth 1 --branch v1.21.1-1.1.1420" in out


def test_cite_class_and_member(capsys):
    import argparse
    p = argparse.ArgumentParser()
    apicheck.register(p.add_subparsers())
    args = p.parse_args(["api-cite", "com.minecolonies.api.colony.IFake", "getName", "--source", f"minecolonies={FIX / 'mc'}"])
    assert args.mc_run(args) == 0
    assert capsys.readouterr().out.strip() == "OK src/main/java/com/minecolonies/api/colony/IFake.java:6"
    args = p.parse_args(["api-cite", "com.minecolonies.api.colony.IFake.Inner", "--source", f"minecolonies={FIX / 'mc'}"])
    assert args.mc_run(args) == 0
    assert capsys.readouterr().out.strip().endswith("IFake.java:10")


def test_pins_file_names_the_tag():
    assert apicheck.pins()["minecolonies"]["tag"] == "v1.21.1-1.1.1420"
