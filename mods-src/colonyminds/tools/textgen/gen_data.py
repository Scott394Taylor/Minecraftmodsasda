"""Generates Colony Minds starter content: en_us.json sentence library + text pool JSON files.

Run:  python3 -I gen_data.py <mod resources dir>
Placeholders in the source lines ({citizen}, {other}, {job}, {building}, {colony}) are converted to
Minecraft positional arguments (%1$s .. %5$s) so translation happens on the client.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lines_jobs import JOB_LINES  # noqa: E402
from lines_general import GENERAL_LINES, GENDERED_LINES  # noqa: E402

ARGS = {"{citizen}": "%1$s", "{other}": "%2$s", "{job}": "%3$s", "{building}": "%4$s", "{colony}": "%5$s"}


def to_mc(text: str) -> str:
    out = text.replace("%", "%%")
    for k, v in ARGS.items():
        out = out.replace(k, v)
    if "{" in out or "}" in out:
        raise SystemExit("unknown placeholder in: " + text)
    return out


def main(res_dir: str) -> None:
    lang = {}
    pools = {}  # pool id -> list of entries
    seen = set()

    def add(key, text, pool_id, entry=None):
        if text in seen:
            raise SystemExit("duplicate sentence: " + text)
        seen.add(text)
        lang[key] = to_mc(text)
        if entry is not None:
            pools.setdefault(pool_id, []).append(entry)

    for group, cats in JOB_LINES.items():
        for cat, lines in cats.items():
            pool = f"{cat}/{group}"
            for i, line in enumerate(lines, 1):
                key = f"colonyminds.text.{cat}.{group}.{i}"
                add(key, line, pool, {"key": key})

    for cat, lines in GENERAL_LINES.items():
        pool = f"{cat}/general"
        for i, line in enumerate(lines, 1):
            key = f"colonyminds.text.{cat}.general.{i}"
            add(key, line, pool, {"key": key})

    for cat, triples in GENDERED_LINES.items():
        pool = f"{cat}/gendered"
        for i, (m, f, n) in enumerate(triples, 1):
            base = f"colonyminds.text.{cat}.gendered.{i}"
            add(base + ".male", m, pool)
            add(base + ".female", f, pool)
            add(base + ".neutral", n, pool)
            pools.setdefault(pool, []).append({"variants": {"male": base + ".male", "female": base + ".female", "neutral": base + ".neutral"}})

    sentences = len(seen)

    pool_dir = os.path.join(res_dir, "data", "colonyminds", "colonyminds", "text_pools")
    for pool_id, entries in sorted(pools.items()):
        path = os.path.join(pool_dir, pool_id + ".json")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        doc = {"format": 1}
        if pool_id.endswith("/gendered"):
            doc["gender_subject"] = "other"
        doc["entries"] = entries
        with open(path, "w", encoding="utf-8") as fh:
            json.dump(doc, fh, indent=2, ensure_ascii=False)
            fh.write("\n")

    lang_path = os.path.join(res_dir, "assets", "colonyminds", "lang", "en_us.json")
    ui_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "ui_lang.json")
    with open(ui_path, encoding="utf-8") as fh:
        ui = json.load(fh)
    merged = dict(ui)
    for k, v in lang.items():
        if k in merged:
            raise SystemExit("key clash " + k)
        merged[k] = v
    os.makedirs(os.path.dirname(lang_path), exist_ok=True)
    with open(lang_path, "w", encoding="utf-8") as fh:
        json.dump(merged, fh, indent=2, ensure_ascii=False)
        fh.write("\n")

    print(f"sentences={sentences} pools={len(pools)} lang_keys={len(merged)}")


if __name__ == "__main__":
    main(sys.argv[1])
