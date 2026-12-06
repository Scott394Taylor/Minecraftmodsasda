"""Culture conversations (Scott, 2026-12-05: "a correct dialogue choice depending on culture of town").

Each encounter is a short scene with 4-5 answers. An answer shows one or more virtues (content.VIRTUES); each culture
weighs virtues from -1 to 1 (content.CULTURES[...]["virtues"]). The opinion change is
round(clamp(6 x sum of weights, -8, 8)), see event/Encounters.java. check() below, run by gen_content.py and by
tools/validate_data.py, makes sure every culture has at least one answer it likes (+2 or more) and one it dislikes
(-2 or less) in every encounter, so the right answer always depends on whose town you are in.

Scene text is a template filled with dialogue.VOCAB per culture; %1$s is the town's name.
"""
import math

ENCOUNTERS = {
    "arrival_custom": dict(minStanding="unfriendly", text=(
        "At the edge of %1$s a {people} gatekeeper pours you a cup of {drink} and watches to see what you do with it."),
        options=[
            ("follow_custom", "Drink it slowly, the way they do.", ["tradition", "humility"]),
            ("toast_boldly", "Raise the cup high and boast of your travels.", ["boasting", "courage"]),
            ("ask_meaning", "Ask what the custom means.", ["curiosity", "humility"]),
            ("decline_hurry", "Decline politely; you are in a hurry.", ["haste"]),
        ]),
    "elder_story": dict(minStanding="unfriendly", text=(
        "An old {people} elder in {hall} begins the long tale of how %1$s was founded, {oath}."),
        options=[
            ("listen_quietly", "Listen to the end without interrupting.", ["humility", "tradition"]),
            ("ask_questions", "Ask about the trade routes they mention.", ["curiosity"]),
            ("tell_own_story", "Tell a better story of your own.", ["boasting"]),
            ("correct_details", "Point out a mistake in the dates and laugh.", ["honesty", "mockery"]),
        ]),
    "market_haggle": dict(minStanding="unfriendly", text=(
        "In the market of %1$s a trader names a price for {food}. Townsfolk watch to see how you answer."),
        options=[
            ("haggle_hard", "Haggle the price down hard.", ["thrift"]),
            ("pay_full", "Pay the full price and thank them for it.", ["generosity", "humility"]),
            ("honest_price", "Say plainly what it is worth to you, no more.", ["honesty"]),
            ("mock_price", "Laugh at the price and walk off.", ["mockery", "haste"]),
        ]),
    "shrine": dict(minStanding="unfriendly", text=(
        "You pass a shrine to {god} near {place}. People of %1$s are leaving small offerings."),
        options=[
            ("leave_offering", "Leave an offering of your own.", ["piety", "generosity"]),
            ("bow_and_pass", "Bow your head as they do and pass on.", ["humility", "tradition"]),
            ("ask_plainly", "Admit you do not know their faith and ask about it.", ["honesty", "curiosity"]),
            ("walk_past", "Walk past; you have places to be.", ["haste"]),
        ]),
    "contest": dict(minStanding="cold", text=(
        "Young {people} are holding a contest of strength by {place}, and they wave you over to join."),
        options=[
            ("join_and_win", "Join, win, and let everyone know it.", ["courage", "boasting"]),
            ("join_and_lose", "Join, lose, and congratulate the winner.", ["courage", "humility"]),
            ("place_bet", "Stay out and place a shrewd bet instead.", ["thrift", "curiosity"]),
            ("flatter_champion", "Heap praise on the reigning champion.", ["flattery"]),
            ("decline_hurry", "Decline; you have no time for games.", ["haste"]),
        ]),
    "dispute": dict(minStanding="neutral", text=(
        "Two townsfolk of %1$s are arguing over a fence line, and they ask you, a {stranger}, to settle it."),
        options=[
            ("follow_custom", "Ask what the old custom says, and follow it.", ["tradition", "humility"]),
            ("plain_truth", "Tell them plainly that the one with the deed is right.", ["honesty", "courage"]),
            ("broker_deal", "Broker a deal where both of them profit.", ["thrift", "curiosity"]),
            ("settle_quickly", "Split it down the middle so you can move on.", ["haste"]),
        ]),
    "leader_praise": dict(minStanding="cold", text=(
        "The leader of %1$s shows you the newly finished {hall} and waits for your opinion."),
        options=[
            ("praise_lavishly", "Praise it lavishly.", ["flattery"]),
            ("honest_critique", "Point out one honest flaw in the work.", ["honesty", "courage"]),
            ("admire_tradition", "Admire how it honours the old ways and {god}.", ["tradition", "piety"]),
            ("ask_cost", "Ask what it cost to build.", ["thrift", "curiosity"]),
            ("scoff", "Scoff that your own hall is grander.", ["boasting", "mockery"]),
        ]),
    "lost_tool": dict(minStanding="unfriendly", text=(
        "One of {craft} has lost a good tool somewhere near {place} and looks at you hopefully."),
        options=[
            ("help_search", "Help search until it turns up.", ["generosity", "humility"]),
            ("sell_yours", "Offer to sell them one of yours at a fair price.", ["thrift", "honesty"]),
            ("scold", "Tell them they should have been more careful.", ["mockery", "honesty"]),
            ("hurry_on", "Promise to keep an eye out, and hurry on.", ["haste"]),
        ]),
    "feast_toast": dict(minStanding="cordial", text=(
        "At the {season} feast in %1$s the hosts hand you a cup of {drink} and ask you to give a toast."),
        options=[
            ("toast_ancestors", "Toast the founders and the old ways.", ["tradition", "piety"]),
            ("toast_host", "Toast your hosts with lavish praise and a gift.", ["flattery", "generosity"]),
            ("toast_deeds", "Toast the brave deeds of the town's guards.", ["courage"]),
            ("toast_profit", "Toast good trade and full purses.", ["thrift"]),
            ("joke_cooking", "Joke about the cooking.", ["mockery"]),
        ]),
    "danger_tale": dict(minStanding="cold", text=(
        "A guard of %1$s tells you a beast has been taking livestock near {place}."),
        options=[
            ("offer_hunt", "Offer to hunt it down yourself, for nothing.", ["courage", "generosity"]),
            ("ask_reward", "Ask what they would pay to have it dealt with.", ["thrift"]),
            ("advise_prayer", "Advise them to keep the herds close and pray.", ["piety", "humility"]),
            ("study_tracks", "Ask to see its tracks; you are curious what it is.", ["curiosity"]),
            ("laugh_fear", "Laugh at them for fearing an animal.", ["mockery", "boasting"]),
        ]),
    "new_idea": dict(minStanding="neutral", text=(
        "A young inventor of %1$s proudly shows you a strange new contraption."),
        options=[
            ("praise_invention", "Praise it and ask how it works.", ["flattery", "curiosity"]),
            ("warn_old_ways", "Warn that the old ways have served them well.", ["tradition"]),
            ("test_it", "Ask to test it yourself, risks and all.", ["courage", "curiosity"]),
            ("ask_price", "Ask what they would sell it for.", ["thrift"]),
            ("mock_it", "Laugh at it.", ["mockery"]),
        ]),
    "funeral": dict(minStanding="neutral", text=(
        "You arrive as %1$s mourns one of its elders. The {people} gather quietly in {hall}."),
        options=[
            ("pay_respects", "Join the mourners in silence.", ["humility", "piety"]),
            ("speak_honestly", "Speak honestly of what you knew of the elder.", ["honesty"]),
            ("give_gift", "Give a gift to the family.", ["generosity"]),
            ("keep_moving", "Pass by; you have business elsewhere.", ["haste"]),
        ]),
}

# Reactions, three per culture and outcome, filled with dialogue.VOCAB. One is picked at random.
REACTIONS = {
    "good": [
        "{hello}! You understand our ways, {friend}.",
        "Smiles spread through the crowd. The {people} will remember this.",
        "\"Well said, {oath},\" someone murmurs.",
    ],
    "neutral": [
        "They nod politely and turn back to their work.",
        "A few of the {people} shrug. It meant little to them.",
        "The elder only says, \"Hm.\"",
    ],
    "bad": [
        "Faces harden. That is not how the {people} do things.",
        "Someone mutters about {stranger}s who do not know their place.",
        "An uneasy silence falls over {hall}.",
    ],
}

VIRTUE_NAMES = {
    "generosity": "generosity", "thrift": "a hard bargain", "honesty": "plain honesty", "flattery": "flattery",
    "courage": "courage", "humility": "humility", "boasting": "boasting", "tradition": "the old ways",
    "curiosity": "curiosity", "piety": "piety", "haste": "haste", "mockery": "mockery",
}


def delta(weights, virtues):
    """Same rounding as Java's Math.round (half up)."""
    score = sum(weights.get(v, 0.0) for v in virtues)
    return int(math.floor(max(-8.0, min(8.0, 6 * score)) + 0.5))


def check(cultures, virtues):
    """Returns a list of problems: unknown virtues, or a culture with no liked or no disliked answer."""
    problems = []
    for cid, c in cultures.items():
        for v in c.get("virtues", {}):
            if v not in virtues:
                problems.append(f"culture {cid}: unknown virtue {v}")
    for eid, e in ENCOUNTERS.items():
        for _, _, vs in e["options"]:
            for v in vs:
                if v not in virtues:
                    problems.append(f"encounter {eid}: unknown virtue {v}")
        for cid, c in cultures.items():
            ds = [delta(c.get("virtues", {}), vs) for _, _, vs in e["options"]]
            if max(ds) < 2:
                problems.append(f"encounter {eid}: {cid} likes no answer {ds}")
            if min(ds) > -2:
                problems.append(f"encounter {eid}: {cid} dislikes no answer {ds}")
    return problems


def table(cultures):
    """Opinion change of every answer for every culture (for docs/10-player-relations.md)."""
    rows = []
    for eid, e in ENCOUNTERS.items():
        for oid, _, vs in e["options"]:
            rows.append((eid, oid, [delta(c.get("virtues", {}), vs) for c in cultures.values()]))
    return rows
