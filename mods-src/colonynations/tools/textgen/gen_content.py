"""Generates Colony Nations' datapack JSON and en_us.json from content.py, events.py and dialogue.py.

Run from anywhere:  python3 -I tools/textgen/gen_content.py <mod dir>
Hand edits to the generated files are overwritten; edit the .py tables instead.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import content as C  # noqa: E402
import dialogue as D  # noqa: E402
import events as E  # noqa: E402

STATIC_LANG = {
    # Standings and tiers
    **{f"colonynations.standing.{s}": s.capitalize() for s in C.STANDINGS},
    "colonynations.tier.hamlet": "Hamlet", "colonynations.tier.village": "Village",
    "colonynations.tier.town": "Town", "colonynations.tier.city": "City",
    "colonynations.state.abstract": "Unvisited", "colonynations.state.materializing": "Being founded",
    "colonynations.state.real": "Settled", "colonynations.state.ruin": "Ruins",
    # Proposal reasons (ProposalEvaluator.Reason)
    "colonynations.reason.accepted": "They accept.",
    "colonynations.reason.standing": "Our relations are not good enough for that yet.",
    "colonynations.reason.prerequisite": "They want other agreements in place first.",
    "colonynations.reason.government": "Their government does not make that kind of treaty.",
    "colonynations.reason.mod_missing": "That treaty is not available in this world.",
    "colonynations.reason.already_active": "That treaty is already in force.",
    "colonynations.reason.embargo": "They will not deal with us while the embargo stands.",
    "colonynations.reason.low_value": "They see little value in it for themselves.",
    "colonynations.reason.dislike": "They do not like us enough.",
    "colonynations.reason.distrust": "They do not trust us to keep our word.",
    "colonynations.reason.better_terms": "They want more favorable terms.",
    # Generic modifiers used by code
    "colonynations.modifier.none": "Nothing",
    "colonynations.modifier.treaty": "Treaty: %1$s",
    "colonynations.modifier.trade_partner": "Trade partner",
    "colonynations.modifier.gift": "Gift",
    "colonynations.modifier.broken_treaty": "Broke a treaty",
    "colonynations.modifier.shared_culture": "Shared culture",
    "colonynations.modifier.marriage": "Royal marriage",
    "colonynations.modifier.days_left": "%1$s (%2$s days left)",
    # Commands and messages
    "colonynations.command.disabled": "Colony Nations is turned off in the server config.",
    "colonynations.command.list.header": "%1$s nations, %2$s settlements (day %3$s)",
    "colonynations.command.list.nation": "%1$s [%2$s] %3$s, %4$s, %5$s settlement(s)",
    "colonynations.command.inspect.settlement": "%1$s (%2$s) at %3$s: %4$s, pop %5$s, morale %6$s, %7$s buildings, %8$s",
    "colonynations.command.inspect.building": "  %1$s level %2$s",
    "colonynations.command.inspect.stock": "  stock: %1$s",
    "colonynations.command.unknown": "Nothing found with id %1$s.",
    "colonynations.command.status": "Day %1$s: %2$s nations, %3$s settlements (%4$s planned, %5$s real, %6$s ruins, %7$s waiting for a better site). %8$s regions checked. Founding: %9$s.",
    "colonynations.command.found": "Founding %1$s: %2$s",
    "colonynations.command.nearest": "Nearest settlement: %1$s, %2$s blocks away (%3$s, %4$s).",
    "colonynations.command.none": "No settlements yet.",
    "colonynations.command.list.settlement": "%1$s %2$s [%3$s] %4$s, %5$s blocks away, %6$s",
    "colonynations.command.blocked": "  waiting: %1$s",
    "colonynations.command.advanced": "Advanced the simulation %1$s day(s) in %2$s ms (%3$s settlements).",
    "colonynations.command.spawned": "Planned settlement %1$s (%2$s) at %3$s; it is founded when a player comes near.",
    "colonynations.command.spawn_failed": "No settlement could be planned there: %1$s",
    "colonynations.command.relation": "%1$s and %2$s: opinion %3$s, trust %4$s, standing %5$s",
    "colonynations.command.relation_set": "Relation set: %1$s",
    "colonynations.command.materialize": "Founding %1$s now.",
    "colonynations.command.planned": "Planned %1$s new settlement(s) around you.",
    "colonynations.message.discovered": "You discovered %1$s, a %2$s of the %3$s.",
    "colonynations.message.founded": "The settlers of %1$s have raised their town hall.",
    "colonynations.message.tier_up": "%1$s has grown into a %2$s.",
    "colonynations.message.ruin": "%1$s has been abandoned.",
    "colonynations.message.materialize_failed": "%1$s could not be founded here (%2$s); the site is kept for later.",
    "colonynations.reject.explored": "the land has already been explored",
    "colonynations.reject.colony": "too close to a colony",
    "colonynations.reject.terrain": "the ground is too rough or too wet",
    "colonynations.reject.structure": "another structure is in the way",
    "colonynations.reject.biome": "no culture settles in this biome",
    "colonynations.reject.blueprint": "the town hall blueprint could not be loaded",
    "colonynations.reject.disabled": "spawning is turned off",
    "colonynations.reject.existing_world": "this world only gets settlements in new worlds (config)",
    "colonynations.owner": "%1$s",
}


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(obj, fh, indent=2, ensure_ascii=False)
        fh.write("\n")


def main(mod_dir):
    res = os.path.join(mod_dir, "src", "main", "resources")
    data = os.path.join(res, "data", "colonynations", "colonynations")
    lang = dict(STATIC_LANG)
    reasons = set()

    for cid, c in C.CULTURES.items():
        body = {k: v for k, v in c.items() if k not in ("name", "desc")}
        body["names"] = cid
        write_json(os.path.join(data, "cultures", cid + ".json"), body)
        lang[f"colonynations.culture.{cid}"] = c["name"]
        lang[f"colonynations.culture.{cid}.desc"] = c["desc"]
    for cid, n in C.NAMES.items():
        write_json(os.path.join(data, "name_lists", cid + ".json"), n)
    for key, text in C.NATION_FORMS.items():
        lang[f"colonynations.nationform.{key}"] = text.replace("%s", "%1$s")
    lang["colonynations.nationform.realm"] = "Realm of %1$s"
    for gid, g in C.GOVERNMENTS.items():
        write_json(os.path.join(data, "governments", gid + ".json"), {k: v for k, v in g.items() if k != "name"})
        lang[f"colonynations.government.{gid}"] = g["name"]
    for pid, p in C.PERSONALITIES.items():
        write_json(os.path.join(data, "personalities", pid + ".json"), {k: v for k, v in p.items() if k != "name"})
        lang[f"colonynations.personality.{pid}"] = p["name"]
    for tid, t in C.TREATIES.items():
        write_json(os.path.join(data, "treaties", tid + ".json"), {k: v for k, v in t.items() if k != "name"})
        lang[f"colonynations.treaty.{tid}"] = t["name"]
    for bid, b in C.BUILDINGS.items():
        body = {"type": bid, "blueprint": bid, **b}
        write_json(os.path.join(data, "building_profiles", bid + ".json"), body)
    for tier, t in C.TEMPLATES.items():
        write_json(os.path.join(data, "settlement_templates", tier + ".json"), {
            "tier": tier, "population": t["population"],
            "buildings": [{"type": ty, "level": lv, "count": n} for ty, lv, n in t["buildings"]]})
    for gid, (item, resource, price) in C.TRADE_GOODS.items():
        write_json(os.path.join(data, "trade_goods", gid + ".json"), {
            "item": item, "resource": resource, "basePrice": price, "elasticity": 0.6, "perUnit": 16})
    for pid, p in C.PROJECTS.items():
        body = {k: v for k, v in p.items() if k not in ("name", "desc")}
        write_json(os.path.join(data, "projects", pid + ".json"), body)
        lang[f"colonynations.project.{pid}"] = p["name"]
        lang[f"colonynations.project.{pid}.desc"] = p["desc"]
        for ben in p["benefits"]:
            if "reason" in ben:
                reasons.add(ben["reason"])

    for eid, e in E.EVENTS.items():
        choices = []
        for c in e["choices"]:
            choices.append({"id": c["id"], "effects": c["effects"]})
            lang[f"colonynations.event.{eid}.choice.{c['id']}"] = c["text"]
            for eff in c["effects"]:
                if eff.get("type") == "opinion":
                    reasons.add(eff["reason"])
        write_json(os.path.join(data, "events", eid + ".json"), {
            "trigger": e["trigger"], "weight": e["weight"], "responseDays": e["responseDays"],
            "defaultChoice": e["default"], "choices": choices})
        lang[f"colonynations.event.{eid}.title"] = e["title"]
        lang[f"colonynations.event.{eid}.text"] = e["text"]

    for r in sorted(reasons):
        if r not in lang:
            words = r.rsplit(".", 1)[1].replace("_", " ")
            lang[r] = words[0].upper() + words[1:]

    for culture, vocab in D.VOCAB.items():
        for standing in C.STANDINGS:
            lines = D.LINES[standing]
            assert len(lines) == 20, (standing, len(lines))
            for i, template in enumerate(lines, 1):
                text = template.format(**vocab)
                text = text[0].upper() + text[1:]
                lang[f"colonynations.dialogue.{culture}.{standing}.{i}"] = text

    write_json(os.path.join(res, "assets", "colonynations", "lang", "en_us.json"), dict(sorted(lang.items())))
    print(f"cultures={len(C.CULTURES)} governments={len(C.GOVERNMENTS)} personalities={len(C.PERSONALITIES)} "
          f"treaties={len(C.TREATIES)} events={len(E.EVENTS)} projects={len(C.PROJECTS)} goods={len(C.TRADE_GOODS)} "
          f"buildings={len(C.BUILDINGS)} lang_keys={len(lang)}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
