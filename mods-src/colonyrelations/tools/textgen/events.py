"""Phase 2 content: the leader events (spec section 7, events 1, 2, 4, 9, 13) and the life-path strings.

Each event is (definition, strings). gen_content.py writes the definition to
data/colonyrelations/relationship_events/<name>.json and the strings to en_us.json.
In titles and texts, {a} and {b} are the two citizens and {x} is the third name (the one who died, the child).
Hints state the trade-off with its numbers; server config eventPreview = hidden hides them.
"""

NS = "colonyrelations:"
COUPLE = ["a", "b"]


def stat(stat_id, **kw):
    return {"type": "stat", "stat": stat_id, **kw}


def happy(targets, points, days, mood):
    return {"type": "happiness", "targets": targets, "points": points, "days": days, "id": mood}


EVENTS = {
    # 1 -------------------------------------------------------------------------------------------------------------
    "wedding_blessing": ({
        "window_days": 1,
        "choices": [
            {"id": "grand_feast",
             "requires": [{"type": "items", "item": "minecraft:cake", "count": 2},
                          {"type": "items", "tag": "colonyrelations:feast_food", "count": 12}],
             "effects": [{"type": "consume", "item": "minecraft:cake", "count": 2},
                         {"type": "consume", "tag": "colonyrelations:feast_food", "count": 12},
                         {"type": "wedding", "pair": COUPLE, "days": 1, "effects": [
                             happy(COUPLE, 15, 7, "wedding"), happy(["guests"], 4, 5, "wedding_guest"),
                             stat("loyalty", **{"from": COUPLE, "to": "leader", "add": 10}),
                             stat("affinity", **{"from": ["guests"], "to": COUPLE, "add": 5, "mutual": True}),
                             {"type": "work_speed", "targets": ["guests"], "percent": -10, "days": 1}]}]},
            {"id": "simple_ceremony", "default": True,
             "effects": [{"type": "wedding", "pair": COUPLE, "days": 1, "effects": [
                 happy(COUPLE, 8, 5, "wedding"), happy(["guests"], 3, 5, "wedding_guest"),
                 stat("affinity", **{"from": ["guests"], "to": COUPLE, "add": 5, "mutual": True}),
                 stat("affinity", **{"from": ["romantics"], "to": "leader", "add": -3})]}]},
            {"id": "postpone", "implicit_upside": True,
             "effects": [stat("tension", between=COUPLE, add=15),
                         {"type": "chance", "p": 0.2, "effects": [{"type": "elope", "pair": COUPLE}],
                          "else": [{"type": "schedule", "days": 5, "event": NS + "wedding_blessing"}]}]},
            {"id": "refuse", "implicit_upside": True,
             "effects": [stat("loyalty", **{"from": COUPLE, "to": "leader", "add": -20}),
                         {"type": "chance", "p": 0.5, "effects": [{"type": "elope", "pair": COUPLE}],
                          "else": [{"type": "schedule", "days": 10, "event": NS + "wedding_blessing"}]}]},
        ]}, {
        "title": "A wedding blessing",
        "text": "{a} and {b} are engaged and ask you, as leader, to host their wedding at the Town Hall.",
        "grand_feast": ("Hold a grand feast", "Couple +15 happiness for 7 days and +10 Loyalty, guests +4. Uses 2 cakes and 12 cooked food from the warehouse; guests work slower for a day."),
        "simple_ceremony": ("Hold a simple ceremony", "Couple +8 happiness for 5 days, guests +3. Romantic citizens think less of you (-3 Affinity)."),
        "postpone": ("Postpone it", "They ask again in 5 days. +15 Tension between them and a 20% chance they elope."),
        "refuse": ("Refuse", "Costs nothing now. -20 Loyalty from both and a 50% chance they elope. If they stay, they ask again in 10 days."),
    }),
    # 2 -------------------------------------------------------------------------------------------------------------
    "housing_petition": ({
        "window_days": 2,
        "choices": [
            {"id": "build", "implicit_downside": True,
             "effects": [stat("loyalty", **{"from": COUPLE, "to": "leader", "add": 6}),
                         {"type": "rehouse", "mode": "promise", "pair": COUPLE, "days": 5}]},
            {"id": "move_out", "implicit_upside": True,
             "effects": [{"type": "rehouse", "mode": "evict", "pair": COUPLE},
                         stat("affinity", **{"from": ["moved"], "to": "leader", "add": -10}),
                         happy(["moved"], -4, 5, "moved")]},
            {"id": "wait", "default": True, "implicit_upside": True,
             "effects": [stat("trust", **{"from": COUPLE, "to": "leader", "add": -5})]},
        ]}, {
        "title": "A housing petition",
        "text": "{a} and {b} are married but still live in separate homes. They ask you for a home they can share.",
        "build": ("Promise them a home", "+6 Loyalty from both. Build or upgrade a Residence with two free beds within 5 days, or they lose 5 Trust in you."),
        "move_out": ("Move someone else out", "A single housemate makes room so the couple can share. The one who moves: -10 Affinity toward you, -4 happiness for 5 days."),
        "wait": ("Tell them to wait", "Costs nothing. They keep losing 2 happiness a day while apart and lose 5 Trust in you."),
    }),
    # 4 -------------------------------------------------------------------------------------------------------------
    "marital_dispute": ({
        "window_days": 2,
        "choices": [
            {"id": "mediate",
             "requires": [stat("trust", **{"from": COUPLE, "to": "leader", "min": 40})],
             "effects": [stat("tension", between=COUPLE, set=20),
                         stat("trust", **{"from": COUPLE, "to": "leader", "add": 10}),
                         {"type": "consume_social_actions", "targets": COUPLE}]},
            {"id": "side_with_a",
             "effects": [stat("loyalty", **{"from": ["a"], "to": "leader", "add": 10}),
                         stat("loyalty", **{"from": ["b"], "to": "leader", "add": -15}),
                         stat("affinity", **{"from": ["b"], "to": ["a"], "add": -10}),
                         stat("tension", between=COUPLE, add=-20),
                         {"type": "schedule", "days": 5, "event": NS + "marital_dispute", "if_trait": {"role": "b", "trait": "stubborn"}}]},
            {"id": "leave_day",
             "effects": [stat("tension", between=COUPLE, add=-40), happy(COUPLE, 6, 3, "dispute_leave"),
                         {"type": "leave_day", "targets": COUPLE, "days": 1}]},
            {"id": "ignore", "default": True, "implicit_upside": True,
             "effects": [{"type": "schedule", "days": 2, "effects": [{"type": "state", "pair": COUPLE, "set": "separated"}]}]},
        ]}, {
        "title": "A marital dispute",
        "text": "{a} and {b} have been fighting for days. The neighbours have started to take sides, and now so must you.",
        "mediate": ("Mediate", "Needs 40 Trust from both. Tension drops to 20 and both gain 10 Trust in you. Uses all your social actions with them today."),
        "side_with_a": ("Side with {a}", "{a} +10 Loyalty. {b} -15 Loyalty and -10 Affinity toward {a}. A Stubborn spouse brings it up again in 5 days."),
        "leave_day": ("Give both a day off", "Tension -40 and +6 happiness for 3 days. Two workers idle for a day."),
        "ignore": ("Stay out of it", "Costs nothing now. They separate in 2 days."),
    }),
    # 9 -------------------------------------------------------------------------------------------------------------
    "grief": ({
        "window_days": 2,
        "choices": [
            {"id": "funeral",
             "effects": [{"type": "scale_mood", "id": "grief", "targets": ["a", "kin"], "scale": 0.5},
                         stat("loyalty", **{"from": ["a"], "to": "leader", "add": 8}),
                         happy(["colony"], 2, 3, "funeral"),
                         {"type": "work_speed", "targets": ["colony"], "percent": -10, "days": 1},
                         # Phase 5: clergy of the dead citizen's faith lead it where their tradition's sources say so.
                         {"type": "rite", "rite": "funeral"}]},
            {"id": "leave",
             "effects": [{"type": "scale_mood", "id": "grief", "targets": ["a"], "scale": 0.7},
                         {"type": "leave_day", "targets": ["a"], "days": 3}]},
            {"id": "confidant",
             "requires": [{"type": "role", "role": "confidant"}],
             "effects": [{"type": "scale_mood", "id": "grief", "targets": ["a"], "scale": 0.6},
                         stat("affinity", **{"from": ["confidant"], "to": ["a"], "add": 10, "mutual": True}),
                         {"type": "work_speed", "targets": ["confidant"], "percent": -15, "days": 3}]},
            {"id": "keep_working", "default": True, "implicit_upside": True,
             "effects": [stat("loyalty", **{"from": ["a"], "to": "leader", "add": -20}),
                         {"type": "chance", "p": 0.25, "effects": [
                             {"type": "schedule", "days": 10, "effects": [{"type": "depart", "targets": ["a"]}]}]}]},
        ]}, {
        "title": "A colony in mourning",
        "text": "{x} has died. {a} is grieving and the colony looks to you.",
        "funeral": ("Hold a funeral", "Grief is halved, {a} +8 Loyalty, colony +2 happiness for 3 days. Everyone works slower for a day. Clergy of {x}'s faith lead it where their tradition has that rite."),
        "leave": ("Grant 3 days of leave", "Grief eases by 30%. {a} does not work for 3 days."),
        "confidant": ("Ask a close friend to stay near", "Needs a close friend. Grief eases by 40% and the two grow closer (+10 Affinity). The friend works slower for 3 days."),
        "keep_working": ("Ask them to keep working", "No work is lost. {a} -20 Loyalty and a 25% chance of leaving the colony once the grief has passed."),
    }),
    # 13 ------------------------------------------------------------------------------------------------------------
    "new_arrival": ({
        "window_days": 2,
        "choices": [
            {"id": "name_it", "implicit_downside": True,
             "effects": [{"type": "name_child", "target": "child"},
                         stat("loyalty", **{"from": COUPLE, "to": "leader", "add": 5})]},
            {"id": "parents_name", "default": True, "implicit_downside": True,
             "effects": [happy(COUPLE, 8, 3, "naming")]},
            {"id": "celebration",
             "requires": [{"type": "items", "item": "minecraft:cake", "count": 1}],
             "effects": [{"type": "consume", "item": "minecraft:cake", "count": 1},
                         happy(["colony"], 3, 2, "celebration"),
                         {"type": "work_speed", "targets": ["colony"], "percent": -10, "days": 1}]},
        ]}, {
        "title": "A new arrival",
        "text": "{a} has a newborn, {x}. The family asks whether their leader has a wish for the naming.",
        "name_it": ("Name the child yourself", "Parents +5 Loyalty. You get a command to type the new name."),
        "parents_name": ("Let the parents choose", "Parents +8 happiness for 3 days. The name stays as it is."),
        "celebration": ("Hold a naming celebration", "Colony +3 happiness for 2 days. Uses 1 cake; everyone works slower for a day."),
    }),
}

FEAST_FOOD = ["minecraft:cooked_beef", "minecraft:cooked_porkchop", "minecraft:cooked_chicken", "minecraft:cooked_mutton",
              "minecraft:cooked_rabbit", "minecraft:cooked_cod", "minecraft:cooked_salmon", "minecraft:bread",
              "minecraft:baked_potato", "minecraft:pumpkin_pie", "minecraft:mushroom_stew", "minecraft:rabbit_stew",
              "minecraft:beetroot_soup"]

MOODS = {  # happiness modifier id -> (name, description) shown on MineColonies' own happiness page
    "wedding": ("Newly wed", "Still glowing from the wedding."),
    "wedding_guest": ("Wedding guest", "A good wedding lifts everyone who was there."),
    "eloped": ("Eloped", "Married without the leader's blessing."),
    "apart": ("Living apart", "Married, but not under one roof."),
    "separated": ("Separated", "The marriage is on hold."),
    "divorce_child": ("Parents divorced", "Hard on the children."),
    "new_child": ("New child", "A new child in the family."),
    "naming": ("Named the child", "The parents chose the name themselves."),
    "celebration": ("Naming celebration", "The whole colony celebrated a newborn."),
    "grief": ("Grieving", "Mourning someone close. It eases with time."),
    "funeral": ("Proper farewell", "The colony held a funeral."),
    "moved": ("Moved out", "Asked to leave home to make room for a couple."),
    "dispute_leave": ("Day off together", "Time to talk things through."),
    "event": ("A recent decision", "Something the colony's leader decided."),  # used when a datapack event gives no id
}

LIFE_UI = {
    "item.colonyrelations.wedding_ring": "Wedding Ring",
    "item.colonyrelations.wedding_ring.desc": "A citizen who wants to propose looks for one at the Town Hall or in the warehouse.",
    "colonyrelations.life.courting": "%1$s and %2$s are now courting.",
    "colonyrelations.life.ring_wanted": "%1$s wants to propose to %2$s and has asked for a Wedding Ring. A Blacksmith can make one, or put one in the warehouse.",
    "colonyrelations.life.engaged": "%1$s proposed and %2$s said yes. They are engaged!",
    "colonyrelations.life.engaged_no_ring": "%1$s proposed without a ring, and %2$s said yes anyway. They are engaged!",
    "colonyrelations.life.wedding": "%1$s and %2$s were married at the Town Hall today.",
    "colonyrelations.life.wedding_officiated": "%1$s and %2$s were married today. %3$s %4$s officiated.",
    "colonyrelations.life.funeral_officiated": "%1$s was laid to rest. %2$s %3$s led the funeral.",
    "colonyrelations.life.eloped": "%1$s and %2$s did not wait for a blessing. They married on their own.",
    "colonyrelations.life.moved_in": "%1$s and %2$s now share a home.",
    "colonyrelations.life.separated": "%1$s and %2$s have separated.",
    "colonyrelations.life.reconciled": "%1$s and %2$s have reconciled.",
    "colonyrelations.life.divorced": "%1$s and %2$s are divorced.",
    "colonyrelations.life.departed": "%1$s has left the colony.",
    "colonyrelations.life.promise_broken": "%1$s and %2$s still have no shared home. They trust you a little less.",
    "colonyrelations.event.alert": "%1$s needs your decision (%2$s left).",
    "colonyrelations.event.resolve": "[Resolve]",
    "colonyrelations.event.resolve.hover": "Open the decision",
    "colonyrelations.event.time_days": "%1$s days",
    "colonyrelations.event.time_hours": "%1$s hours",
    "colonyrelations.event.timer": "Time left: %1$s. If you do not answer: %2$s.",
    "colonyrelations.event.chosen": "%1$s: %2$s.",
    "colonyrelations.event.defaulted": "No answer on \"%1$s\": %2$s.",
    "colonyrelations.event.gone": "That decision is no longer open.",
    "colonyrelations.event.not_leader": "Only the colony's leader can decide this.",
    "colonyrelations.event.locked": "You cannot choose that right now: %1$s",
    "colonyrelations.event.need_items": "the warehouse needs %1$s x %2$s",
    "colonyrelations.event.need_stat": "needs %1$s %2$s from %3$s",
    "colonyrelations.event.need_role": "nobody fits",
    "colonyrelations.event.none": "No decisions are waiting.",
    "colonyrelations.event.list": "#%1$s %2$s (%3$s left)",
    "colonyrelations.event.name_child": "Click here, then type the name for %1$s.",
    "colonyrelations.event.close": "Decide later",
    "colonyrelations.command.named": "%1$s is now called %2$s.",
    "colonyrelations.command.bond": "%1$s and %2$s: %3$s.",
    "colonyrelations.command.life": "Couples: %1$s courting, %2$s engaged, %3$s married, %4$s separated. Waiting decisions: %5$s.",
    "colonyrelations.command.hours": "The colony will live %1$s extra hours over about the next %2$s seconds.",
    "colonyrelations.command.no_event": "No event with that id.",
    "colonyrelations.command.name_closed": "That citizen is not waiting for a name from you.",
    "colonyrelations.command.name_bad": "A name needs 1 to 40 characters.",
    "colonyrelations.command.fired": "Raised %1$s as decision #%2$s.",
    "colonyrelations.command.not_fired": "Could not raise %1$s. Check that it is defined and that the citizens are in this colony.",
    "colonyrelations.command.bond_refused": "That bond is not allowed. Children and family can never be paired.",
    "reason.colonyrelations.chat": "A good talk",
    "reason.colonyrelations.chat_clash": "They rub each other the wrong way",
    "reason.colonyrelations.confided": "Confided in each other",
    "reason.colonyrelations.favor": "A favor",
    "reason.colonyrelations.flirt": "Flirting",
    "reason.colonyrelations.flirt_failed": "A flirt that fell flat",
    "reason.colonyrelations.courting": "Started courting",
    "reason.colonyrelations.turned_down": "Was turned down",
    "reason.colonyrelations.date": "A date",
    "reason.colonyrelations.argument": "An argument",
    "reason.colonyrelations.proposal_refused": "The proposal was refused",
    "reason.colonyrelations.reconciled": "Reconciled",
    "reason.colonyrelations.native_partner": "Already a couple",
    "reason.colonyrelations.family": "Family",
    "reason.colonyrelations.promise_broken": "A promise of a home was not kept",
    "reason.colonyrelations.eloped": "Married without your blessing",
    "memory.colonyrelations.courting_began": "Started courting",
    "memory.colonyrelations.turned_down": "Was turned down",
    "memory.colonyrelations.first_date": "First date",
    "memory.colonyrelations.broke_up": "Broke up",
    "memory.colonyrelations.engaged": "Got engaged",
    "memory.colonyrelations.proposal_refused": "A proposal was refused",
    "memory.colonyrelations.wedding": "Wedding day",
    "memory.colonyrelations.eloped": "Eloped",
    "memory.colonyrelations.reconciled": "Reconciled",
    "memory.colonyrelations.divorced": "Divorced",
    "memory.colonyrelations.new_child": "A child was born",
    "memory.colonyrelations.separated": "Separated",
}


import phase3  # noqa: E402  Phase 3 (player romance): the Neglect and Jealousy events, moods and interface strings

EVENTS.update(phase3.EVENTS)
MOODS.update(phase3.MOODS)
LIFE_UI.update(phase3.UI)

import phase4  # noqa: E402  Phase 4: the remaining events, the household, reputation, Social tab and family tree strings

phase4.apply_extras(EVENTS)
EVENTS.update(phase4.EVENTS)
MOODS.update(phase4.MOODS)
LIFE_UI.update(phase4.UI)

import ledger  # noqa: E402  0.7.0: the Realm Ledger's People pages

LIFE_UI.update(ledger.UI)


def build(lang):
    """Returns {file name: event json} and fills lang with every event, mood and life string."""
    files = {}
    for name, (definition, strings) in EVENTS.items():
        base = "event.colonyrelations." + name
        doc = {"title": base + ".title", "text": base + ".text", **definition}
        lang[base + ".title"] = strings["title"]
        lang[base + ".text"] = fill(strings["text"])
        lang["reason.colonyrelations.event_" + name] = strings["title"]
        for choice in definition["choices"]:
            label, hint = strings[choice["id"]]
            lang[base + "." + choice["id"]] = fill(label)
            lang[base + "." + choice["id"] + ".hint"] = fill(hint)
        files[name] = doc
    for mood, (title, desc) in MOODS.items():
        lang["com.minecolonies.coremod.gui.townhall.happiness.cr_" + mood] = title
        lang["com.minecolonies.coremod.gui.townhall.happiness.desc.cr_" + mood] = desc
    lang.update(LIFE_UI)
    return files


def fill(text):
    return text.replace("%", "%%").replace("{a}", "%1$s").replace("{b}", "%2$s").replace("{x}", "%3$s")
