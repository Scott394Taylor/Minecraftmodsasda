"""Generates Colony Relations' data files and en_us.json from lines.py and the tables below.

Run from anywhere:  python3 -I tools/textgen/gen_content.py <mod dir>
Writes: src/main/resources/data/colonyrelations/{traits,gift_tastes,job_groups,dialogue,relationship_events}/*.json,
        the feast_food item tag (events.py) and
        src/main/resources/assets/colonyrelations/lang/en_us.json (fully regenerated; edit text here, not there).
Fails on duplicate lines or unknown placeholders.
"""
import json
import os
import re
import shutil
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import lines  # noqa: E402
import events  # noqa: E402
import phase3  # noqa: E402

PLACEHOLDERS = ["player", "citizen", "job", "item", "time_of_day", "weather", "building", "spouse", "spouse_term", "memory"]

TRAITS = {  # spawn weights: relative odds, two distinct traits per citizen
    "warm": 10, "reserved": 10, "proud": 8, "romantic": 10, "practical": 10, "jealous": 6,
    "loyal": 10, "ambitious": 9, "cheerful": 10, "stubborn": 8, "gentle": 10, "adventurous": 9,
}
TRAIT_NAMES = {t: t.capitalize() for t in TRAITS}

GIFT_TASTES = {
    "default": {"disliked": ["minecraft:rotten_flesh", "minecraft:poisonous_potato", "minecraft:spider_eye", "minecraft:dirt", "minecraft:gravel"]},
    "warm": {"loved": ["#minecraft:flowers", "minecraft:cake"], "liked": ["#c:foods"]},
    "reserved": {"loved": ["minecraft:written_book", "minecraft:enchanted_book"], "liked": ["minecraft:book", "minecraft:writable_book"]},
    "proud": {"loved": ["minecraft:diamond_sword", "minecraft:netherite_sword", "minecraft:diamond_chestplate", "minecraft:netherite_chestplate"],
              "liked": ["#c:tools", "#c:armors"]},
    "romantic": {"loved": ["#minecraft:flowers", "minecraft:cake", "#c:gems"], "liked": ["minecraft:gold_ingot", "minecraft:cookie"]},
    "practical": {"loved": ["#c:tools"], "liked": ["#c:ingots", "#minecraft:logs", "#minecraft:planks"], "disliked": ["#minecraft:flowers"]},
    "jealous": {"loved": ["minecraft:diamond", "minecraft:emerald", "minecraft:amethyst_shard"], "liked": ["minecraft:name_tag"]},
    "loyal": {"liked": ["minecraft:bread", "minecraft:cooked_beef"]},
    "ambitious": {"loved": ["minecraft:diamond", "minecraft:netherite_ingot", "minecraft:emerald"], "liked": ["#c:gems", "#c:ingots"]},
    "cheerful": {"loved": ["minecraft:cake", "minecraft:cookie", "#c:music_discs"], "liked": ["minecraft:pumpkin_pie", "minecraft:honey_bottle", "minecraft:sweet_berries"]},
    "stubborn": {"liked": ["minecraft:iron_ingot"]},
    "gentle": {"loved": ["#minecraft:flowers"], "liked": ["#minecraft:wool"]},
    "adventurous": {"loved": ["minecraft:map", "minecraft:filled_map", "minecraft:compass"], "liked": ["minecraft:chorus_fruit", "minecraft:glow_berries", "minecraft:golden_carrot"]},
}

JOB_GROUPS = {  # all 50 MineColonies 1.1.1420 jobs (api/colony/jobs/ModJobs.java); pupil is a child job -> general
    "builders": ["builder"],
    "growers": ["farmer", "planter", "florist", "beekeeper", "composter"],
    "herders": ["shepherd", "cowboy", "swineherder", "chickenherder", "rabbitherder", "stablemaster"],
    "kitchen": ["baker", "cook", "chef", "cookassistant"],
    "sea": ["fisherman"],
    "diggers": ["miner", "quarrier", "netherworker"],
    "woods": ["lumberjack", "sawmill"],
    "forge": ["blacksmith", "smelter", "stonemason", "stonesmeltery", "crusher", "sifter", "concretemixer"],
    "artisans": ["glassblower", "dyer", "fletcher", "mechanic"],
    "guards": ["knight", "marksman", "ranger", "huscarl", "druid", "cavalry", "combattraining", "archertraining"],
    "scholars": ["researcher", "student", "teacher", "enchanter", "alchemist"],
    "care": ["healer", "undertaker"],
    "logistics": ["deliveryman"],
}

UI = {
    "colonyrelations.gui.tab": "Relationships",
    "colonyrelations.gui.loading": "Loading…",
    "colonyrelations.gui.familiarity": " · Familiarity %s",
    "colonyrelations.gui.last_change": "Last change %s: %s (day %s)",
    "colonyrelations.gui.no_change": "No changes yet",
    "colonyrelations.gui.actions_left": "Social actions left today: %s",
    "colonyrelations.gui.circle": "Their circle",
    "colonyrelations.gui.circle_empty": "Nobody close yet.",
    "colonyrelations.gui.memories": "Shared memories",
    "colonyrelations.gui.memories_empty": "No shared memories yet.",
    "colonyrelations.gui.memory": "Day %s: %s",
    "colonyrelations.lock.no_actions": "No social actions left with them today",
    "colonyrelations.lock.need_tier": "Requires: %s",
    "colonyrelations.lock.hold_gift": "Hold the gift in your main hand",
    "colonyrelations.lock.too_far": "Too far away. Stand closer to them.",
    "colonyrelations.chat.says": "%s: “%s”",
    "colonyrelations.work.no_job": "Has no job.",
    "colonyrelations.work.no_workplace": "Has no workplace.",
    "colonyrelations.work.no_home": "Has no home.",
    "colonyrelations.work.unhappy": "Is unhappy (%s/10).",
    "colonyrelations.work.fine": "%s has no complaints about work.",
    "colonyrelations.work.blockers": "%s mentions:",
    "colonyrelations.job.none": "Unemployed",
    "colonyrelations.time.morning": "morning", "colonyrelations.time.day": "afternoon",
    "colonyrelations.time.evening": "evening", "colonyrelations.time.night": "night",
    "colonyrelations.weather.clear": "clear sky", "colonyrelations.weather.rain": "rain", "colonyrelations.weather.thunder": "storm",
    "colonyrelations.dlg.fallback": "…",
    "colonyrelations.command.no_citizen": "No citizen with that id in this colony.",
    "colonyrelations.command.no_colony": "You are not inside a colony.",
    "colonyrelations.command.no_permission": "You don't have permission in this colony.",
    "colonyrelations.stat.familiarity": "Familiarity", "colonyrelations.stat.affinity": "Affinity",
    "colonyrelations.stat.trust": "Trust", "colonyrelations.stat.respect": "Respect", "colonyrelations.stat.romance": "Romance",
    "colonyrelations.stat.tension": "Tension", "colonyrelations.stat.loyalty": "Loyalty",
    "colonyrelations.tier.stranger": "Stranger", "colonyrelations.tier.acquaintance": "Acquaintance",
    "colonyrelations.tier.friend": "Friend", "colonyrelations.tier.close_friend": "Close Friend",
    "colonyrelations.tier.confidant": "Confidant", "colonyrelations.tier.disliked": "Disliked",
    "colonyrelations.tier.rival": "Rival", "colonyrelations.tier.enemy": "Enemy",
    "colonyrelations.state.none": "", "colonyrelations.state.interested": "Interested",
    "colonyrelations.state.courting": "Courting", "colonyrelations.state.engaged": "Engaged",
    "colonyrelations.state.married": "Married", "colonyrelations.state.separated": "Separated",
    "colonyrelations.state.divorced": "Divorced", "colonyrelations.state.widowed": "Widowed",
    "colonyrelations.action.talk": "Talk", "colonyrelations.action.talk.desc": "+2 Familiarity. Uses a social action.",
    "colonyrelations.action.ask_work": "Work?", "colonyrelations.action.ask_work.desc": "Ask about work: +2 Respect and hear what's in their way.",
    "colonyrelations.action.compliment": "Praise", "colonyrelations.action.compliment.desc": "Compliment: +3 Affinity (Reserved people may find it too soon).",
    "colonyrelations.action.gift": "Gift", "colonyrelations.action.gift.desc": "Give the item in your main hand. Loved gifts count most.",
    "reason.colonyrelations.talk": "a chat", "reason.colonyrelations.ask_work": "you asked about their work",
    "reason.colonyrelations.compliment": "a compliment", "reason.colonyrelations.compliment_too_soon": "a compliment that felt too forward",
    "reason.colonyrelations.loved_gift": "a gift they loved", "reason.colonyrelations.liked_gift": "a gift they liked",
    "reason.colonyrelations.neutral_gift": "a gift", "reason.colonyrelations.disliked_gift": "a gift they disliked",
    "reason.colonyrelations.proximity": "spending time near each other", "reason.colonyrelations.same_workplace": "working together",
    "reason.colonyrelations.same_home": "living together", "reason.colonyrelations.command": "an admin command",
    "memory.colonyrelations.first_meeting": "You first met",
    "memory.colonyrelations.gift_loved": "You gave them a gift they loved",
    "memory.colonyrelations.gift_disliked": "You gave them a gift they disliked",
}
for t, name in TRAIT_NAMES.items():
    UI["colonyrelations.trait." + t] = name


def convert(text):
    def sub(m):
        name = m.group(1)
        if name not in PLACEHOLDERS:
            raise SystemExit(f"unknown placeholder {{{name}}} in: {text}")
        return f"%{PLACEHOLDERS.index(name) + 1}$s"
    return re.sub(r"\{([a-z_]+)\}", sub, text.replace("%", "%%"))


def write(path, doc):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump(doc, fh, indent=2, ensure_ascii=False)
        fh.write("\n")


def main(mod_dir):
    res = os.path.join(mod_dir, "src", "main", "resources")
    data = os.path.join(res, "data", "colonyrelations")
    for sub in ("traits", "gift_tastes", "job_groups", "dialogue", "relationship_events"):
        shutil.rmtree(os.path.join(data, sub), ignore_errors=True)

    for t, w in TRAITS.items():
        write(os.path.join(data, "traits", t + ".json"), {"trait": t, "weight": w})
    for t, taste in GIFT_TASTES.items():
        write(os.path.join(data, "gift_tastes", t + ".json"), {"trait": t, **taste})
    for g, jobs in JOB_GROUPS.items():
        write(os.path.join(data, "job_groups", g + ".json"), {"jobs": ["minecolonies:" + j for j in jobs]})

    lang = dict(UI)
    for name, doc in events.build(lang).items():
        write(os.path.join(data, "relationship_events", name + ".json"), doc)
    write(os.path.join(data, "tags", "item", "feast_food.json"), {"replace": False, "values": events.FEAST_FOOD})
    seen = {}
    count = 0
    per_context = {}
    for i, (context, part, filters, texts) in enumerate(lines.POOLS + phase3.POOLS):
        tag = "_".join([context, part] + filters.get("jobs", []) + filters.get("moods", []) + (["t" + str(i)] if filters.get("tiers") else []))
        keys = []
        for n, text in enumerate(texts, 1):
            if text in seen:
                raise SystemExit(f"duplicate line '{text}' (also in {seen[text]})")
            seen[text] = tag
            key = f"colonyrelations.dlg.{context}.{part}.p{i}.{n}"
            lang[key] = convert(text)
            keys.append(key)
            count += 1
            per_context[context] = per_context.get(context, 0) + 1
        doc = {"context": context, "part": part}
        if filters.get("jobs"):
            doc["job_groups"] = filters["jobs"]
        if filters.get("tiers"):
            doc["tiers"] = filters["tiers"]
        if filters.get("moods"):
            doc["moods"] = filters["moods"]
        doc["lines"] = keys
        write(os.path.join(data, "dialogue", f"p{i:03d}_{tag}.json"), doc)

    write(os.path.join(res, "assets", "colonyrelations", "lang", "en_us.json"), dict(sorted(lang.items())))
    print(f"{count} dialogue fragments in {len(lines.POOLS) + len(phase3.POOLS)} pools; per context: {per_context}; {len(lang)} lang keys")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
