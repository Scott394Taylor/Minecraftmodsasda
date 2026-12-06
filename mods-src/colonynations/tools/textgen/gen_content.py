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
import encounters as X  # noqa: E402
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
    # Town strength (settlement/Strength)
    "colonynations.strength.weak": "Weak", "colonynations.strength.modest": "Modest",
    "colonynations.strength.strong": "Strong", "colonynations.strength.mighty": "Mighty",
    # Player reputation modifiers
    "colonynations.modifier.conversation": "Conversation",
    "colonynations.modifier.quest_done": "Finished a task for them",
    "colonynations.modifier.quest_failed": "Failed a task for them",
    "colonynations.modifier.tribute": "Paid tribute",
    "colonynations.modifier.attacked": "Hurt one of their people",
    "colonynations.modifier.killed": "Killed one of their people",
    # Talking to townsfolk (event/TalkService)
    "colonynations.talk.title": "--- %1$s ---",
    "colonynations.talk.about": "A %1$s %2$s of the %3$s. Strength: %4$s (%5$s): %6$s people, average building level %7$s.",
    "colonynations.talk.standing": "Your standing: %1$s (opinion %2$s, trust %3$s)",
    "colonynations.talk.says": "%1$s: \"%2$s\"",
    "colonynations.talk.townsfolk": "A townsperson",
    "colonynations.talk.option.talk": "[Talk]",
    "colonynations.talk.option.work": "[Ask for work]",
    "colonynations.talk.option.demand": "[Ask what they demand]",
    "colonynations.talk.option.deliver": "[Hand over %1$s x%2$s]",
    "colonynations.talk.option.accept": "[Accept]",
    "colonynations.talk.option.decline": "[Decline]",
    "colonynations.talk.option.leave": "[Leave]",
    "colonynations.talk.hover.talk": "Have a conversation. Each culture values different things, so think about who you are talking to.",
    "colonynations.talk.hover.work": "Ask if the town needs anything brought to it.",
    "colonynations.talk.hover.demand": "Ask what it would take to make peace.",
    "colonynations.talk.hover.deliver": "Hand over the items from your inventory.",
    "colonynations.talk.hover.answer": "Answer this way.",
    "colonynations.talk.busy": "They have talked with you enough today. Come back tomorrow.",
    "colonynations.talk.no_work": "They have nothing more for you today. Come back tomorrow.",
    "colonynations.talk.hostile": "The guards bar your way. Only tribute will soften %1$s.",
    "colonynations.talk.expired": "That conversation is over. Speak to someone in the town again.",
    "colonynations.talk.too_far": "You have walked too far away.",
    "colonynations.talk.leave": "You take your leave.",
    "colonynations.talk.reaction": "%1$s (opinion %2$s)",
    "colonynations.talk.lesson.likes": "The %1$s value %2$s.",
    "colonynations.talk.lesson.dislikes": "The %1$s frown on %2$s.",
    "colonynations.talk.standing_changed": "Your standing with %1$s is now %2$s.",
    "colonynations.quest.supply": "%1$s asks you to bring %2$s x%3$s within %4$s days. Reward: %5$s x%6$s and their gratitude.",
    "colonynations.quest.tribute": "%1$s demands tribute: %2$s x%3$s within %4$s days.",
    "colonynations.quest.active": "Your task: bring %1$s x%2$s to %3$s. %4$s day(s) left.",
    "colonynations.quest.accepted": "You agreed to bring %1$s x%2$s.",
    "colonynations.quest.missing": "You need %1$s x%2$s but only have %3$s.",
    "colonynations.quest.done": "%1$s thanks you. You receive %2$s x%3$s.",
    "colonynations.quest.tribute_paid": "%1$s accepts your tribute.",
    "colonynations.quest.failed": "You did not bring what %1$s asked for in time.",
    # Admin commands for reputations
    "colonynations.command.reputation": "%1$s and %2$s: opinion %3$s, trust %4$s, standing %5$s, tasks done %6$s, failed %7$s",
    "colonynations.command.reputation_none": "%1$s has no reputation with %2$s yet (Neutral).",
    "colonynations.command.inspect.strength": "  strength %1$s (%2$s), average building level %3$s, citizens trained to skill %4$s",
    "colonynations.command.inspect.reputation": "  %1$s: %2$s (opinion %3$s, trust %4$s)",
    "colonynations.command.only_player": "Only a player can do that.",
    # Phase 2: building on wake, removal
    "colonynations.command.status.construction": "Building on wake: %1$s",
    "colonynations.command.dissolved": "%1$s dissolved: %2$s",
    "colonynations.removal.ruin": "it is now a ruin (it had no colony)",
    "colonynations.removal.ruins": "everyone left; the colony stays as a protected ruin",
    "colonynations.removal.removed": "the colony was deleted; its buildings stay as plain blocks",
    "colonynations.removal.player": "player settlements cannot be dissolved",
    # Phase 3: diplomacy (modifiers, ledger, chat, Town Hall Nations page, in-person menu)
    "colonynations.modifier.broken_treaty_named": "Broke a treaty: %1$s",
    "colonynations.ledger.met": "%1$s met %2$s.",
    "colonynations.ledger.signed": "%2$s and %3$s signed %1$s (%4$s days).",
    "colonynations.ledger.refused": "%1$s refused %2$s: %3$s",
    "colonynations.ledger.renew_refused": "%1$s would not renew %2$s: %3$s",
    "colonynations.ledger.renewed": "%2$s and %3$s renewed %1$s for %4$s more days.",
    "colonynations.ledger.broken": "%2$s broke %1$s with %3$s.",
    "colonynations.ledger.expired": "%1$s between %2$s and %3$s ended on time.",
    "colonynations.ledger.lapsed": "%1$s ended because %2$s ended.",
    "colonynations.ledger.withdrawn": "%2$s withdrew from %1$s.",
    "colonynations.ledger.envoy_sent": "%1$s sent an envoy to %2$s (answer in %3$s days).",
    "colonynations.ledger.envoy_lost": "An envoy to %1$s never arrived.",
    "colonynations.ledger.gift": "%1$s sent %2$s a gift of %3$s (+%4$s opinion).",
    "colonynations.ledger.embargo": "%1$s declared an embargo.",
    "colonynations.ledger.embargo_lifted": "%1$s lifted its embargo.",
    "colonynations.diplomacy.met": "You have met %1$s (%2$s). Open your Town Hall's Nations tab to see them.",
    "colonynations.diplomacy.heard": "%1$s told you about: %2$s.",
    "colonynations.diplomacy.introduced": "%1$s received your envoy. You can now propose treaties.",
    "colonynations.diplomacy.envoy_sent": "Envoy sent to %1$s. Their answer comes in %2$s days.",
    "colonynations.diplomacy.envoy_busy": "An envoy is already on the road to %1$s.",
    "colonynations.diplomacy.envoy_lost": "Your envoy to %1$s never arrived.",
    "colonynations.diplomacy.accepted": "%1$s accepted %2$s.",
    "colonynations.diplomacy.refused": "%1$s refused %2$s: %3$s",
    "colonynations.diplomacy.renewed": "%1$s renewed %2$s.",
    "colonynations.diplomacy.renew_refused": "%1$s would not renew %2$s: %3$s",
    "colonynations.diplomacy.broken": "You broke %1$s with %2$s.",
    "colonynations.diplomacy.gift_given": "%1$s thanks you for the gift (+%2$s opinion).",
    "colonynations.diplomacy.no_currency": "You need %1$s %2$s in your inventory.",
    "colonynations.diplomacy.cooldown": "They refused %1$s recently. Ask again in %2$s days.",
    "colonynations.diplomacy.unknown_nation": "You don't know that nation well enough yet.",
    "colonynations.diplomacy.not_now": "That can't be done now.",
    "colonynations.diplomacy.treaty_gone": "That treaty has already ended.",
    "colonynations.diplomacy.no_nation": "Found a colony first: your colony speaks for you in diplomacy.",
    "colonynations.diplomacy.expires_soon": "Your %1$s with %2$s ends in %3$s days. Renew it from the Town Hall's Nations tab.",
    "colonynations.diplomacy.expired": "Your %1$s with %2$s has ended.",
    "colonynations.diplomacy.withdrawn": "%1$s withdrew from %2$s: relations have soured.",
    "colonynations.diplomacy.lapsed": "%1$s with %2$s ended because the treaty it needs ended.",
    "colonynations.diplomacy.embargo": "%1$s has placed an embargo on you.",
    "colonynations.diplomacy.embargo_lifted": "%1$s lifted its embargo on you.",
    "colonynations.diplomacy.borders_open": "%1$s now treats you as a friend (open borders): you can open its huts and use blocks in the town.",
    "colonynations.diplomacy.borders_closed": "%1$s no longer treats you as a friend.",
    "colonynations.gui.tab": "Nations",
    "colonynations.gui.loading": "Asking the town hall...",
    "colonynations.gui.disabled": "Diplomacy is turned off in this server's settings.",
    "colonynations.gui.no_rank": "Only the colony's owner and officers can conduct diplomacy.",
    "colonynations.gui.ai_colony": "This town belongs to %1$s.",
    "colonynations.gui.known": "Known nations (%1$s)",
    "colonynations.gui.none_known": "You have not met any nation yet. Visit one of their towns, or sign a treaty with a nation that knows others.",
    "colonynations.gui.list_line": "%1$s: %2$s (%3$s)",
    "colonynations.gui.list_heard": "%1$s: only heard of",
    "colonynations.gui.open": "Open",
    "colonynations.gui.send": "Send",
    "colonynations.gui.ledger": "Ledger",
    "colonynations.gui.ledger_all": "All diplomatic events",
    "colonynations.gui.ledger_nation": "Events with this nation",
    "colonynations.gui.ledger_title": "Diplomatic ledger",
    "colonynations.gui.ledger_with": "Ledger: %1$s",
    "colonynations.gui.ledger_empty": "Nothing has happened yet.",
    "colonynations.gui.ledger_line": "Day %1$s: %2$s",
    "colonynations.gui.heard_only": "You have only heard of them. Send an envoy to introduce yourself.",
    "colonynations.gui.introduce": "Introduce yourself (about %1$s days)",
    "colonynations.gui.about": "%1$s, %2$s. Leader: %3$s",
    "colonynations.gui.towns": "Towns: %1$s, capital %2$s (%3$s blocks away)",
    "colonynations.gui.traits": "Character: %1$s",
    "colonynations.gui.traits_unknown": "Character: not known yet (sign a treaty or finish a task for them)",
    "colonynations.gui.standing": "Standing: %1$s (opinion %2$s, trust %3$s)",
    "colonynations.gui.next_tier": "Next: %1$s at opinion %2$s and trust %3$s",
    "colonynations.gui.opinion_header": "Why they feel this way",
    "colonynations.gui.base": "Starting attitude: %1$s",
    "colonynations.gui.modifier": "%1$s: %2$s",
    "colonynations.gui.modifier_days": "%1$s: %2$s (%3$s days left)",
    "colonynations.gui.towns_term": "What their towns think of you: %1$s (%2$s towns)",
    "colonynations.gui.embargo": "Embargo: no treaties until your standing is Cold or better.",
    "colonynations.gui.treaties_header": "Treaties",
    "colonynations.gui.no_treaties": "No treaties yet.",
    "colonynations.gui.treaty_line": "%1$s, %2$s days left",
    "colonynations.gui.treaty_permanent": "%1$s, permanent",
    "colonynations.gui.break": "Break",
    "colonynations.gui.renew": "Renew",
    "colonynations.gui.renew_line": "Ask to renew %1$s",
    "colonynations.gui.envoy_road": "Envoy on the road: %1$s, answer in %2$s days",
    "colonynations.gui.envoy.propose": "proposing %1$s",
    "colonynations.gui.envoy.renew": "asking to renew %1$s",
    "colonynations.gui.envoy.gift": "carrying a gift of %1$s",
    "colonynations.gui.envoy.introduce": "introducing you",
    "colonynations.gui.propose_header": "Propose (an envoy's answer takes %1$s days)",
    "colonynations.gui.blocked": "%1$s: %2$s",
    "colonynations.gui.needs_standing": "needs %1$s standing",
    "colonynations.gui.needs_treaty": "needs %1$s first",
    "colonynations.gui.cooldown": "%1$s: refused recently, ask again in %2$s days",
    "colonynations.gui.hint.hidden": "%1$s: they decide when your envoy arrives",
    "colonynations.gui.hint.unknown": "%1$s: you don't know them well enough to guess",
    "colonynations.gui.hint.likely": "%1$s: likely to accept",
    "colonynations.gui.hint.undecided": "%1$s: could go either way",
    "colonynations.gui.hint.unlikely": "%1$s: likely to refuse. %2$s",
    "colonynations.gui.hint.full": "%1$s: score %2$s (terms %3$s, relation %4$s, needs %5$s, risk %6$s, bar %7$s)",
    "colonynations.gui.gift_header": "Gifts",
    "colonynations.gui.gift": "%1$s %2$s: about +%3$s opinion",
    "colonynations.gui.break_title": "Break a treaty",
    "colonynations.gui.confirm_break": "Break %1$s with %2$s? Opinion %3$s (fading over %4$s days), trust %5$s.",
    "colonynations.gui.confirm_lapse": "This also ends %1$s.",
    "colonynations.gui.break_question": "Break it now",
    "colonynations.gui.break_it": "Break",
    "colonynations.gui.keep_question": "Keep the treaty",
    "colonynations.gui.keep": "Keep",
    "colonynations.command.diplomacy.header": "%1$s, day %2$s: %3$s nations known, %4$s envoys on the road",
    "colonynations.command.diplomacy.nation": "%1$s [%2$s] %3$s: opinion %4$s, trust %5$s, treaties: %6$s, insight %7$s",
    "colonynations.command.diplomacy.envoy": "  envoy (%1$s) to %2$s: answer in %3$s days, lost: %4$s",
    "colonynations.command.diplomacy.met": "You now know %1$s.",
    "colonynations.command.diplomacy.set": "%1$s: opinion %2$s, trust %3$s, %4$s",
    "colonynations.command.diplomacy.answer": "%1$s on %2$s: %3$s Score %4$s = terms %5$s + relation %6$s + needs %7$s - risk %8$s - bar %9$s",
    "colonynations.talk.option.diplomacy": "[Diplomacy]",
    "colonynations.talk.hover.diplomacy": "Speak for your colony: treaties and gifts. They answer at once.",
    "colonynations.talk.diplomacy.header": "%1$s and %2$s: %3$s (opinion %4$s, trust %5$s)",
    "colonynations.talk.diplomacy.propose": "[Propose %1$s]",
    "colonynations.talk.diplomacy.renew": "[Renew %1$s]",
    "colonynations.talk.diplomacy.gift": "[Gift %1$s %2$s]",
    "colonynations.talk.diplomacy.none": "There is nothing to propose right now.",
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

    problems = X.check(C.CULTURES, C.VIRTUES)
    assert not problems, problems
    for eid, e in X.ENCOUNTERS.items():
        write_json(os.path.join(data, "encounters", eid + ".json"), {
            "weight": e.get("weight", 1.0), "minStanding": e["minStanding"],
            "options": [{"id": oid, "virtues": vs} for oid, _, vs in e["options"]]})
        for oid, text, _ in e["options"]:
            lang[f"colonynations.encounter.{eid}.option.{oid}"] = text
        for culture, vocab in D.VOCAB.items():
            lang[f"colonynations.encounter.{eid}.{culture}.text"] = e["text"].format(**vocab)
    for culture, vocab in D.VOCAB.items():
        for outcome, lines in X.REACTIONS.items():
            for i, template in enumerate(lines, 1):
                text = template.format(**vocab)
                lang[f"colonynations.reaction.{culture}.{outcome}.{i}"] = text[0].upper() + text[1:]
        lang[f"colonynations.talk.bye.{culture}"] = vocab["bye"] + "."
        lang[f"colonynations.culture.{culture}.people"] = vocab["people"]
    for v in C.VIRTUES:
        lang[f"colonynations.virtue.{v}"] = X.VIRTUE_NAMES[v]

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
          f"buildings={len(C.BUILDINGS)} encounters={len(X.ENCOUNTERS)} lang_keys={len(lang)}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
