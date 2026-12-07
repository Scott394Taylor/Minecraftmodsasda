"""Checks Colony Relations' datapack files and translations (no third-party packages needed).

Run: python3 -I tools/validate_data.py <mod dir>
Checks: every JSON parses; every dialogue key exists in en_us.json; every trait file names a known trait; every
MineColonies job is in exactly one job group; lang placeholders are only %N$s (N 1..10) or %s; every translation key
used in the GUI layouts exists; every relationship event follows the parser's rules and has its texts (Phase 2); every
translation key, reason, memory and happiness label named directly in the Java sources exists.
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

    events = check_events(data, lang, errors)
    literals = check_java(os.path.join(mod_dir, "src", "main", "java"), lang, errors)

    for e in errors:
        print("ERROR", e)
    print(f"checked {lines} dialogue keys, {len(lang)} lang entries, {len(seen)} grouped jobs, {events} events, "
          f"{literals} keys used from Java: {len(errors)} errors")
    return 1 if errors else 0


EFFECT_TYPES = {"stat", "happiness", "work_speed", "leave_day", "consume", "state", "wedding", "elope", "chance", "schedule",
                "scale_mood", "reputation", "depart", "rehouse", "name_child", "consume_social_actions",
                "promise", "pause", "consume_held", "use_action", "memory",
                "pick", "reassign", "adopt", "court", "grant", "player_state", "fight", "rite"}
REQUIREMENT_TYPES = {"stat", "items", "role", "holding", "free_bed", "owner"}
REPUTATION = {"just", "merciful", "strict", "generous", "romantic", "romantic_minded"}
MAX_CHOICES = 5  # EventDef.MAX_CHOICES: Love Triangle needs 5 (phase-4 report, D40)
MOOD = "com.minecolonies.coremod.gui.townhall.happiness."


def mood_keys(mood_id):
    return [MOOD + "cr_" + mood_id, MOOD + "desc.cr_" + mood_id]


def check_events(data, lang, errors):
    """Phase 2: relationship_events files (same rules as EventDef.parse) and every text they point to."""
    count = 0
    for path in sorted(glob.glob(os.path.join(data, "relationship_events", "*.json"))):
        count += 1
        name = os.path.splitext(os.path.basename(path))[0]
        base = "event.colonyrelations." + name
        doc = load(path)
        choices = doc.get("choices", [])
        if not 2 <= len(choices) <= MAX_CHOICES:
            errors.append(f"{path}: needs 2-{MAX_CHOICES} choices")
        if sum(1 for c in choices if c.get("default")) != 1:
            errors.append(f"{path}: exactly one choice must be the default")
        if not 1 <= doc.get("window_days", 2) <= 30:
            errors.append(f"{path}: window_days must be 1-30")
        wanted = [doc.get("title", base + ".title"), doc.get("text", base + ".text"), "reason.colonyrelations.event_" + name]
        for choice in choices:
            cid = choice.get("id", "?")
            wanted += [choice.get("label", f"{base}.{cid}"), choice.get("hint", f"{base}.{cid}.hint")]
            if choice.get("default") and choice.get("requires"):
                errors.append(f"{path}: default choice {cid} has requirements")
            for req in choice.get("requires", []):
                if req.get("type") not in REQUIREMENT_TYPES:
                    errors.append(f"{path}: choice {cid}: unknown requirement type {req.get('type')}")
                check_tag(data, path, req, errors)
            stack = list(choice.get("effects", []))
            while stack:
                effect = stack.pop()
                stack += effect.get("effects", []) + effect.get("else", []) + effect.get("broken", [])
                for nested in (effect.get("if") or {}).values():
                    stack += nested
                if effect.get("type") == "reputation" and effect.get("profile") not in REPUTATION:
                    errors.append(f"{path}: choice {cid}: unknown reputation profile {effect.get('profile')}")
                if effect.get("type") not in EFFECT_TYPES:
                    errors.append(f"{path}: choice {cid}: unknown effect type {effect.get('type')}")
                if effect.get("type") == "happiness":
                    wanted += mood_keys(effect.get("id", "event"))
                check_tag(data, path, effect, errors)
        for key in wanted:
            if key not in lang:
                errors.append(f"{path}: missing lang key {key}")
    return count


def check_tag(data, path, obj, errors):
    tag = obj.get("tag")
    if tag and tag.startswith("colonyrelations:"):
        tag_file = os.path.join(data, "tags", "item", tag.split(":", 1)[1] + ".json")
        if not os.path.isfile(tag_file):
            errors.append(f"{path}: item tag {tag} has no file {tag_file}")


def check_java(java_dir, lang, errors):
    """Texts named directly in the code: translation keys, reasons, memories and happiness labels must all exist."""
    wanted = {}
    for root, _dirs, files in os.walk(java_dir):
        for name in files:
            if not name.endswith(".java"):
                continue
            path = os.path.join(root, name)
            with open(path, encoding="utf-8") as fh:
                text = fh.read()
            for key in re.findall(r'translatable\(\s*"([a-z0-9_.]+)"', text):
                if not key.endswith(".") and not key.endswith("_"):  # a prefix completed at run time
                    wanted.setdefault(key, path)
            for reason in re.findall(r'"colonyrelations:([a-z_]+)"', text) if name == "LifeEngine.java" else []:
                wanted.setdefault("reason.colonyrelations." + reason, path)
            for reason in re.findall(r'Reason\.of\(\s*(?:"colonyrelations|ColonyRelations\.MOD_ID \+ "):([a-z_]+)"', text):
                if not reason.endswith("_"):  # a prefix completed at run time, such as event_<name>
                    wanted.setdefault("reason.colonyrelations." + reason, path)
            for memory in re.findall(r'remember\([^;"]*"(?:colonyrelations:)?([a-z_]+)"', text):
                wanted.setdefault("memory.colonyrelations." + memory, path)
            for memory in re.findall(r'ColonyRelations\.MOD_ID \+ ":([a-z_]+)", -?1, (?:true|false)\)', text):
                wanted.setdefault("memory.colonyrelations." + memory, path)
            for mood in re.findall(r'Moods\.happy\(\s*\w+,\s*[^,"]+,\s*"([a-z_]+)"', text) + re.findall(r'"id", "([a-z_]+)"\), \(float\)', text):
                for key in mood_keys(mood):
                    wanted.setdefault(key, path)
    for key, path in sorted(wanted.items()):
        if key not in lang:
            errors.append(f"{path}: missing lang key {key}")
    return len(wanted)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "."))
