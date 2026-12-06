"""Checks Colony Relations' datapack files and translations (no third-party packages needed).

Run: python3 -I tools/validate_data.py <mod dir>
Checks: every JSON parses; every dialogue key exists in en_us.json; every trait file names a known trait; every
MineColonies job is in exactly one job group; lang placeholders are only %N$s (N 1..10) or %s; every translation key
used in the GUI layouts exists.
"""
import glob
import json
import os
import re
import sys

TRAITS = {"warm", "reserved", "proud", "romantic", "practical", "jealous", "loyal", "ambitious", "cheerful", "stubborn", "gentle", "adventurous"}
JOBS = ("builder deliveryman miner lumberjack farmer undertaker fisherman baker cook shepherd cowboy swineherder chickenherder smelter "
        "ranger knight marksman huscarl cavalry composter student archertraining combattraining sawmill blacksmith stonemason "
        "stonesmeltery crusher sifter florist enchanter researcher healer pupil teacher glassblower dyer fletcher mechanic planter "
        "rabbitherder concretemixer beekeeper netherworker quarrier druid alchemist chef stablemaster cookassistant").split()
CHILD_ONLY = {"pupil"}
PARTS = {"opener", "body", "closer", "line"}


def load(path):
    with open(path, encoding="utf-8") as fh:
        return json.load(fh)


def main(mod_dir):
    res = os.path.join(mod_dir, "src", "main", "resources")
    data = os.path.join(res, "data", "colonyrelations")
    lang = load(os.path.join(res, "assets", "colonyrelations", "lang", "en_us.json"))
    errors = []

    for path in glob.glob(os.path.join(data, "traits", "*.json")):
        doc = load(path)
        if doc.get("trait") not in TRAITS or not isinstance(doc.get("weight"), int):
            errors.append(f"{path}: bad trait file")
    for path in glob.glob(os.path.join(data, "gift_tastes", "*.json")):
        doc = load(path)
        if doc.get("trait") not in TRAITS | {"default"}:
            errors.append(f"{path}: unknown trait {doc.get('trait')}")

    seen = {}
    for path in glob.glob(os.path.join(data, "job_groups", "*.json")):
        for job in load(path)["jobs"]:
            name = job.split(":", 1)[1]
            if name in seen:
                errors.append(f"{job} is in two groups")
            seen[name] = path
    for job in JOBS:
        if job not in seen and job not in CHILD_ONLY:
            errors.append(f"job {job} is in no group")

    lines = 0
    for path in glob.glob(os.path.join(data, "dialogue", "*.json")):
        doc = load(path)
        if doc.get("part", "body") not in PARTS:
            errors.append(f"{path}: bad part")
        for key in doc["lines"]:
            lines += 1
            if key not in lang:
                errors.append(f"{path}: missing lang key {key}")

    for key, text in lang.items():
        for m in re.finditer(r"%(?!%)(\d+\$)?([a-z])?", text.replace("%%", "")):
            if m.group(2) != "s" or (m.group(1) and not 1 <= int(m.group(1)[:-1]) <= 10):
                errors.append(f"lang {key}: bad placeholder {m.group(0)!r}")

    for path in glob.glob(os.path.join(res, "assets", "colonyrelations", "gui", "*.xml")):
        with open(path, encoding="utf-8") as fh:
            for key in re.findall(r"\$\(([^)]+)\)", fh.read()):
                if key.startswith("colonyrelations.") and key not in lang:
                    errors.append(f"{path}: missing lang key {key}")

    for e in errors:
        print("ERROR", e)
    print(f"checked {lines} dialogue keys, {len(lang)} lang entries, {len(seen)} grouped jobs: {len(errors)} errors")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "."))
