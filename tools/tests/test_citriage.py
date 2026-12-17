"""ci-triage tests: real (trimmed) job logs from this repo's CI, classified offline. No network."""
import json
from pathlib import Path

import pytest

from mch import main
from mcharness import citriage

FX = Path(__file__).parent / "fixtures" / "citriage"


def log(name):
    return (FX / f"{name}.log").read_text(encoding="utf-8")


def test_compile_single():
    c = citriage.classify(log("compile_single"))
    assert c["kind"] == "compile"
    assert len(c["items"]) == 1
    assert "LedgerChaptersGameTests.java:306: variable seen is already defined" in c["items"][0]


def test_compile_dedupes_gradle_summary():
    c = citriage.classify(log("compile_multi"))
    assert c["kind"] == "compile"
    assert len(c["items"]) == 4
    assert any("TradeGameTests.java:540" in i and "not public" in i for i in c["items"])


def test_unit_assertion_and_noclass():
    c = citriage.classify(log("junit_assert"))
    assert c == {"kind": "unit", "items": ["FactionSoakTest > twoHundredDaysWithTenAiFactionsAndGovernmentEvents()"],
                 "detail": ["org.opentest4j.AssertionFailedError at FactionSoakTest.java:871"]}
    c = citriage.classify(log("junit_noclass"))
    assert c["kind"] == "unit" and "DateNoteTest > somethingElseIsNotADate()" in c["items"]
    assert "NoClassDefFoundError" in c["detail"][0]


def test_python_data_check():
    c = citriage.classify(log("python_data"))
    assert c["kind"] == "data"
    assert any("unknown effect type rite" in i for i in c["items"])


def test_gametest_names_and_reasons():
    c = citriage.classify(log("gametest_fail"))
    assert c["kind"] == "gametest"
    assert c["items"] == ["sackandrazeofarealcolony", "lootsackandsubjugatetakecaptivesliberatefreesthem"]
    assert "citizen 0 of cncr_d_town was not created" in c["detail"][0]


def test_empty_log_is_no_log():
    assert citriage.classify("")["kind"] == "none"


def test_unknown_is_never_a_pass():
    c = citriage.classify("2026-12-01T00:00:00Z ##[error]Process completed with exit code 137.\n")
    assert c["kind"] == "unknown" and c["items"]


def test_known_flaky_file_has_the_three_tests():
    flaky = citriage.load_flaky()
    assert {"toolsandplanting", "anaifactionfindsandfoundsanoutpostsite", "eventsandsoak"} <= set(flaky)
    assert flaky["toolsandplanting"]["failures_to_2026-12-09"] == 17
    json.loads((citriage.DATA).read_text(encoding="utf-8"))["guidance"]


def test_verdict_flaky_alone_unknown_change(capsys):
    assert main(["ci-triage", "--log", str(FX / "gametest_flaky_old.log")]) == 0
    out = capsys.readouterr().out
    assert "KNOWN FLAKY" in out and "only known flaky GameTest toolsandplanting failed" in out
    assert "never skip or disable a test" in out


def test_verdict_flaky_on_unrelated_change(capsys):
    assert main(["ci-triage", "--log", str(FX / "gametest_flaky_after_fix.log"), "--touched",
                 "mods-src/colonyrelations/src/main/java/A.java"]) == 0
    assert "on a change that does not touch its code" in capsys.readouterr().out


def test_verdict_flaky_on_change_touching_its_code(capsys):
    rc = main(["ci-triage", "--log", str(FX / "gametest_flaky_old.log"), "--touched",
               "mods-src/colonynations/src/gametest/java/com/aexm/colonynations/gametest/ProvisionGameTests.java"])
    assert rc == 1
    assert "touches its code" in capsys.readouterr().out


def test_flaky_plus_real_failure_fails(capsys):
    rc = main(["ci-triage", "--log", str(FX / "gametest_flaky_old.log"), str(FX / "gametest_fail.log")])
    assert rc == 1
    assert "FAIL fix the root cause" in capsys.readouterr().out


@pytest.mark.parametrize("name,word", [("compile_single", "javac"), ("junit_assert", "unit test"), ("python_data", "Python"),
                                       ("gametest_fail", "GameTest"), ("empty", "no log")])
def test_cli_exit_one_on_real_failures(name, word, capsys):
    assert main(["ci-triage", "--log", str(FX / f"{name}.log")]) == 1
    assert word in capsys.readouterr().out


def test_cli_needs_a_source(capsys):
    assert main(["ci-triage"]) == 1
    assert "FAIL" in capsys.readouterr().out
