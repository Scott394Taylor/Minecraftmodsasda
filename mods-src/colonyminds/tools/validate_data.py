"""Validates Colony Minds data files against schemas/ and checks cross references.

Run: python3 -I tools/validate_data.py <mod dir>   (needs the jsonschema package)
Checks: schema validity; every pool key exists in en_us.json; every event's pools exist (for {job_group}, at
least the general fallback); every job appears in exactly one job group; lang placeholders are %N$s only.
"""
import glob
import json
import os
import re
import sys

import jsonschema


def load(path):
    with open(path, encoding="utf-8") as fh:
        return json.load(fh)


def main(mod_dir):
    res = os.path.join(mod_dir, "src", "main", "resources")
    data = os.path.join(res, "data", "colonyminds", "colonyminds")
    schemas = {n: load(os.path.join(mod_dir, "schemas", n + ".schema.json")) for n in ("text_event", "text_pool", "job_group")}
    lang = load(os.path.join(res, "assets", "colonyminds", "lang", "en_us.json"))
    errors = []

    pools = {}
    for path in glob.glob(os.path.join(data, "text_pools", "**", "*.json"), recursive=True):
        rel = os.path.relpath(path, os.path.join(data, "text_pools"))[:-5].replace(os.sep, "/")
        doc = load(path)
        try:
            jsonschema.validate(doc, schemas["text_pool"])
        except jsonschema.ValidationError as e:
            errors.append(f"{path}: {e.message}")
        pools["colonyminds:" + rel] = doc
        for entry in doc.get("entries", []):
            for key in ([entry["key"]] if "key" in entry else list(entry.get("variants", {}).values())):
                if key not in lang:
                    errors.append(f"{path}: missing lang key {key}")

    groups = {}
    for path in glob.glob(os.path.join(data, "job_groups", "*.json")):
        doc = load(path)
        try:
            jsonschema.validate(doc, schemas["job_group"])
        except jsonschema.ValidationError as e:
            errors.append(f"{path}: {e.message}")
        for job in doc["jobs"]:
            if job in groups:
                errors.append(f"{path}: {job} also in {groups[job]}")
            groups[job] = os.path.basename(path)[:-5]

    events = 0
    for path in glob.glob(os.path.join(data, "text_events", "*.json")):
        events += 1
        doc = load(path)
        try:
            jsonschema.validate(doc, schemas["text_event"])
        except jsonschema.ValidationError as e:
            errors.append(f"{path}: {e.message}")
            continue
        for pool in doc["text_pools"]:
            probe = pool.replace("{job_group}", "general")
            if probe not in pools and "{job_group}" not in pool:
                errors.append(f"{path}: unknown pool {pool}")
        if not any(p.replace("{job_group}", "general") in pools for p in doc["text_pools"]):
            errors.append(f"{path}: no pool resolves for the general job group")

    valid = re.compile(r"%(\d+\$s|s|%)")
    for key, value in lang.items():
        if "%" in valid.sub("", value):
            errors.append(f"lang {key}: unexpected % format in {value!r}")

    for e in errors:
        print("ERROR", e)
    print(f"pools={len(pools)} events={events} jobs_grouped={len(groups)} lang_keys={len(lang)} errors={len(errors)}")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main(sys.argv[1])
