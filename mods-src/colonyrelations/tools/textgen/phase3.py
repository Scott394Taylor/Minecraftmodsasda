"""Phase 3 content: player romance. Dialogue pools, the Neglect and Jealousy events (spec section 7, events 7 and 8),
happiness labels and every interface string. gen_content.py merges these into the generated files.

Dialogue placeholders as in lines.py: {player} {citizen} {job} {item} {time_of_day} {weather}.
Event texts: {a} is the spouse, {x} the third name (who you flirted with). All lines are original and suitable for a
general audience: romance here is warmth, courtship and companionship, nothing explicit.
"""

NS = "colonyrelations:"


def stat(stat_id, **kw):
    return {"type": "stat", "stat": stat_id, **kw}


SPOUSE = ["a"]

POOLS = [
    # ------------------------------------------------------------------ spouse and date openers
    ("spouse_morning", "body", {}, [
        "Morning, love. Did you sleep at all, or were you out saving the colony again?",
        "There you are. I kept some breakfast warm for you.",
        "Good morning, {player}. The day already looks better.",
        "You're up early. Come here, at least say good morning properly.",
        "I woke up and thought of you. Then of the chickens. Mostly you.",
    ]),
    ("spouse_day", "body", {}, [
        "Stealing me away from work? I'll allow it.",
        "Hello, you. Busy day?",
        "I was just telling everyone how lucky I am. They told me to get back to work.",
        "You always turn up when I need a break.",
    ]),
    ("spouse_evening", "body", {}, [
        "Home at last. Sit with me a while.",
        "The stars are out. Remember our first walk?",
        "Long day? Tell me about it. All of it.",
        "I saved you a seat by the fire, {player}.",
        "Good evening, love. The colony can spare you for a moment.",
    ]),
    ("date_chat", "body", {}, [
        "So. Here we are.",
        "I'm glad you asked me, {player}.",
        "What shall we talk about?",
        "This is nice. Just the two of us.",
    ]),

    # ------------------------------------------------------------------ flirting
    ("flirt_success", "body", {}, [
        "Oh, stop it. No, don't stop.",
        "You certainly know how to make someone blush, {player}.",
        "I'll pretend I didn't hear that. I'm smiling, though, aren't I?",
        "Careful, I might start believing you.",
        "Well. That was very sweet of you.",
        "Say that again. Slower.",
    ]),
    ("flirt_fail", "body", {}, [
        "Um. That's not really something I want to hear from you.",
        "Let's keep things as they are, please.",
        "I think you've misread something.",
        "That was awkward for both of us, wasn't it?",
        "I'd rather you didn't talk to me like that.",
    ]),

    # ------------------------------------------------------------------ dates
    ("date_yes", "body", {}, [
        "A date? With me? Yes. Yes, I'd like that.",
        "I was hoping you'd ask. Where shall we go?",
        "Oh! All right. Give me a moment to tidy up. Where to?",
        "I'd love to. You choose the place.",
    ]),
    ("date_no", "body", {}, [
        "That's kind of you, but not today.",
        "I don't think I'm ready for that. Ask me again some other time.",
        "Today's not a good day, {player}. Sorry.",
        "Maybe another time.",
    ]),
    ("date_walk", "body", {}, [
        "Lead the way. I'll meet you there.",
        "I know the place. See you there.",
        "I'm on my way. Don't be late.",
    ]),
    ("date_match", "body", {}, [
        "Oh, I love this. How did you know?",
        "Yes! Finally someone who gets it.",
        "I could talk about this all night.",
        "You really listen, don't you?",
        "That's exactly what I was thinking.",
    ]),
    ("date_neutral", "body", {}, [
        "Hm, I never thought about it that way.",
        "That's interesting. Tell me more.",
        "I suppose so. It's nice just talking, anyway.",
        "Fair enough.",
    ]),
    ("date_clash", "body", {}, [
        "Do we have to talk about that?",
        "That's not really my sort of thing.",
        "Hmm. Let's change the subject.",
        "I can't say I agree with you there.",
    ]),
    ("date_end", "body", {}, [
        "Thank you for today, {player}.",
        "Already? Well, it was lovely.",
        "Let's do this again soon.",
        "I'll be thinking about this one for a while.",
    ]),

    # ------------------------------------------------------------------ courting and proposals
    ("court_yes", "body", {}, [
        "Courting? I'd like that very much.",
        "I hoped you'd ask. Yes.",
        "Then it's settled. You and me.",
        "Yes. Don't make me regret it, {player}.",
    ]),
    ("refusal", "body", {}, [
        "I'm sorry. I don't feel the same way. Not yet, anyway.",
        "That's not something I can say yes to right now.",
        "Please don't take it badly, but no.",
        "I need more time, {player}.",
    ]),
    ("proposal_yes", "body", {}, [
        "Yes! A thousand times yes!",
        "I... yes. Of course yes.",
        "Is that a ring? Is that for me? Yes!",
        "I was beginning to wonder if you'd ever ask. Yes.",
    ]),
    ("proposal_no", "body", {}, [
        "Oh, {player}. Not yet. Keep the ring safe for me, will you?",
        "It's beautiful. But I'm not ready.",
        "I need a little more time. Please don't be hurt.",
    ]),
    ("breakup", "body", {}, [
        "I see. Then I suppose this is goodbye. As sweethearts, anyway.",
        "If that's what you want. I'll be all right.",
        "Oh. I thought we had something. Never mind.",
    ]),

    # ------------------------------------------------------------------ comfort and stewardship
    ("comfort", "body", {}, [
        "Thank you. I didn't know how much I needed someone to ask.",
        "It's been hard lately. It helps to say it out loud.",
        "You're kind to notice. I'll be all right.",
        "Just talking helps. Really.",
    ]),
    ("steward_yes", "body", {}, [
        "Your Steward? Then I'll keep an eye on things and tell you every morning.",
        "Consider it done. I'll report to you each morning.",
    ]),
    ("steward_no", "body", {}, [
        "All right. I'll leave the reports to you, then.",
        "Fine by me. One less thing to worry about.",
    ]),
]

EVENTS = {
    # 8 -------------------------------------------------------------------------------------------------------------
    "neglect": ({
        "window_days": 1,
        "personal": True,
        "choices": [
            {"id": "plan_date",
             "effects": [stat("romance", **{"from": SPOUSE, "to": "leader", "add": 10}),
                         {"type": "promise", "kind": "date", "with": "a", "days": 1, "broken": [
                             stat("trust", **{"from": SPOUSE, "to": "leader", "add": -15}),
                             {"type": "memory", "from": SPOUSE, "to": "leader", "id": "broken_promise", "valence": -1}]}]},
            {"id": "loved_gift",
             "requires": [{"type": "holding", "taste": "loved", "of": "a"}],
             "effects": [{"type": "consume_held"},
                         stat("romance", **{"from": SPOUSE, "to": "leader", "add": 5, "halve_within_days": 10, "memo": "neglect_gift"})]},
            {"id": "explain",
             "effects": [{"type": "pause", "with": "a", "days": 5, "if_trait": {"role": "a", "trait": "practical"}},
                         {"type": "pause", "with": "a", "days": 5, "if_trait": {"role": "a", "trait": "loyal"}},
                         stat("romance", **{"from": SPOUSE, "to": "leader", "add": -10, "if_trait": {"role": "a", "trait": "romantic"}})]},
            {"id": "say_nothing", "default": True, "implicit_upside": True,
             "effects": [stat("romance", **{"from": SPOUSE, "to": "leader", "add": -5})]},
        ]}, {
        "title": "Feeling neglected",
        "text": "{a} says you have hardly spent any time together lately, and it hurts.",
        "plan_date": ("Plan a date", "+10 Romance now. See a date with {a} through by the end of tomorrow, or lose 15 Trust."),
        "loved_gift": ("Give a gift they love", "Hold a gift {a} loves. +5 Romance (half if you used this in the last 10 days)."),
        "explain": ("Explain your duties", "A Practical or Loyal spouse understands: no neglect for 5 days. A Romantic spouse is hurt: -10 Romance."),
        "say_nothing": ("Say nothing", "Costs nothing now. -5 Romance, and they keep missing you."),
    }),
    # 7 -------------------------------------------------------------------------------------------------------------
    "jealousy": ({
        "window_days": 1,
        "personal": True,
        "choices": [
            {"id": "reassure",
             "requires": [{"type": "holding", "taste": "any", "of": "a"}],
             "effects": [stat("tension", **{"from": SPOUSE, "to": "leader", "add": -30}),
                         stat("trust", **{"from": SPOUSE, "to": "leader", "add": 5}),
                         {"type": "consume_held"},
                         {"type": "use_action", "targets": SPOUSE}]},
            {"id": "promise_distance", "implicit_downside": True,
             "effects": [stat("trust", **{"from": SPOUSE, "to": "leader", "add": 10}),
                         {"type": "promise", "kind": "distance", "days": 10}]},
            {"id": "dismiss", "default": True, "implicit_upside": True,
             "effects": [stat("trust", **{"from": SPOUSE, "to": "leader", "add": -15}),
                         stat("romance", **{"from": SPOUSE, "to": "leader", "add": -10})]},
        ]}, {
        "title": "Jealousy",
        "text": "{a} saw you flirting with {x} and is hurt.",
        "reassure": ("Reassure them with a talk and a gift", "Hold a gift. Tension -30, +5 Trust. Uses the gift and one social action with {a}."),
        "promise_distance": ("Promise to keep your distance", "+10 Trust. For 10 days, each flirt near {a} costs 20 Trust and a broken promise."),
        "dismiss": ("Dismiss it", "Costs nothing now. -15 Trust and -10 Romance."),
    }),
}

MOODS = {
    "settled_leader": ("Settled leader", "The colony's leader married one of their own."),
    "player_spouse": ("Married to the leader", "Happy in a marriage with someone they love."),
    "missing_you": ("Missing their spouse", "Their spouse has been away from the colony for a long time."),
    "leader_grief": ("The leader's loss", "The colony mourns with its leader."),
    "comforted": ("Comforted", "Someone noticed and listened."),
}

TOPICS = {
    "stars": "Talk about the stars",
    "shop": "Talk about work",
    "travel": "Tell a travel story",
    "joke": "Tell a joke",
    "future": "Talk about the future together",
    "praise": "Praise their skill",
    "quiet": "Sit in comfortable silence",
    "debate": "Start a friendly debate",
}

UI = {
    # Date Bench, keys
    "block.colonyrelations.date_bench": "Date Bench",
    "key.categories.colonyrelations": "Colony Relations",
    "key.colonyrelations.talk": "Talk to the citizen you look at",
    "key.colonyrelations.journal": "Relationship Journal",
    "colonyrelations.talk.no_target": "Look at a citizen to talk to them.",
    "colonyrelations.action.dialogue": "Talk…",
    "colonyrelations.action.dialogue.desc": "Open the conversation window: romance, dates, comfort and more.",

    # dialogue window
    "colonyrelations.dialogue.actions_left": "Social actions left today: %1$s",
    "colonyrelations.dialogue.heart_hint": "♥ uses a social action",
    "colonyrelations.dialogue.talk": "Chat", "colonyrelations.dialogue.talk.desc": "+2 Familiarity.",
    "colonyrelations.dialogue.ask_work": "How is work?", "colonyrelations.dialogue.ask_work.desc": "+2 Respect, and hear what is in their way.",
    "colonyrelations.dialogue.compliment": "Pay a compliment", "colonyrelations.dialogue.compliment.desc": "+3 Affinity (Reserved people may find it too soon).",
    "colonyrelations.dialogue.more": "More…", "colonyrelations.dialogue.more.desc": "Gifts, comfort and romance.",
    "colonyrelations.dialogue.gift": "Give: %1$s", "colonyrelations.dialogue.gift_none": "Give a gift (hold it in your hand)",
    "colonyrelations.dialogue.gift.desc": "Loved +8, liked +4, neutral +1, disliked -4 Affinity; double from Friend up.",
    "colonyrelations.dialogue.comfort": "Are you all right?",
    "colonyrelations.dialogue.comfort.desc": "When they are unhappy (under 5): +6 Trust and +2 happiness for a day.",
    "colonyrelations.dialogue.romance": "Romance…", "colonyrelations.dialogue.romance.desc": "Flirt, dates, courting and proposals.",
    "colonyrelations.dialogue.steward": "Will you be my Steward?",
    "colonyrelations.dialogue.steward.desc": "Each morning your spouse tells you the colony's most urgent problem.",
    "colonyrelations.dialogue.unsteward": "You can stop the morning reports",
    "colonyrelations.dialogue.unsteward.desc": "Your spouse stops being your Steward.",
    "colonyrelations.dialogue.back": "Back",
    "colonyrelations.dialogue.flirt": "Flirt",
    "colonyrelations.dialogue.flirt.desc": "Success: +4 Romance. Failure: +10 Tension and -3 Affinity. Needs them to see you as a Friend.",
    "colonyrelations.dialogue.date": "Ask on a date",
    "colonyrelations.dialogue.date.desc": "Needs them Interested. A no means you cannot ask again for 2 days.",
    "colonyrelations.dialogue.court": "Ask to court",
    "colonyrelations.dialogue.court.desc": "Needs Romance 40. Chance 30%% plus Affinity/2 points, at most 90%%. A no costs 5 Affinity and 3 days.",
    "colonyrelations.dialogue.propose": "Propose",
    "colonyrelations.dialogue.propose.desc": "Needs Romance 75, Trust 65 and a Wedding Ring in your hand. A no keeps the ring; ask again in 5 days.",
    "colonyrelations.dialogue.end_courtship": "I think we should part",
    "colonyrelations.dialogue.end_courtship.desc": "Ends the courtship or engagement: -10 Affinity, no new courtship for 7 days.",
    "colonyrelations.dialogue.end_date": "End the date",
    "colonyrelations.dialogue.end_date.desc": "They go back to their day.",
    "colonyrelations.dialogue.date_gift.desc": "A gift on a date: a loved one also adds 5 Romance. Once per date, no extra action.",

    # locks
    "colonyrelations.lock.not_romance": "Romance is not possible with them",
    "colonyrelations.lock.taken": "%1$s already has a partner",
    "colonyrelations.lock.cooldown": "Not yet: wait %1$s more days",
    "colonyrelations.lock.date_elsewhere": "You are already on a date with someone else",
    "colonyrelations.lock.you_are_taken": "You already have a partner",
    "colonyrelations.lock.no_marriage": "Marriage is switched off on this server",
    "colonyrelations.lock.hold_ring": "Hold a Wedding Ring in your main hand",
    "colonyrelations.lock.not_sad": "They seem fine (happiness 5 or more)",
    "colonyrelations.lock.need_friend": "They need to see you as a Friend first",
    "colonyrelations.lock.need_interested": "They need to be Interested in you (Romance %1$s)",
    "colonyrelations.lock.need_romance": "Needs Romance %1$s",
    "colonyrelations.lock.need_trust": "Needs Trust %1$s",
    "colonyrelations.lock.need_courting": "You need to be courting first",
    "colonyrelations.lock.already_courting": "Already courting",

    # next-step hints
    "colonyrelations.hint.befriend": "Next: become friends (Familiarity 30 and Affinity 30) before romance can start.",
    "colonyrelations.hint.engaged": "Engaged! The wedding is held at the Town Hall.",
    "colonyrelations.hint.married": "Married. Spend a social action on them at least every few days.",
    "colonyrelations.hint.ready.flirt": "Next: flirt with them.",
    "colonyrelations.hint.ready.date": "Next: ask them on a date.",
    "colonyrelations.hint.ready.court": "Next: ask to court them.",
    "colonyrelations.hint.ready.propose": "Next: propose.",
    "colonyrelations.hint.next.flirt": "Next: flirt. %1$s.",
    "colonyrelations.hint.next.date": "Next: a date. %1$s.",
    "colonyrelations.hint.next.court": "Next: ask to court. %1$s.",
    "colonyrelations.hint.next.propose": "Next: propose. %1$s.",

    # dates
    "colonyrelations.date.place.bench": "The Date Bench",
    "colonyrelations.date.place.bench.desc": "The nearest Date Bench in the colony.",
    "colonyrelations.date.place.tavern": "The tavern",
    "colonyrelations.date.place.tavern.desc": "The colony's tavern.",
    "colonyrelations.date.place.restaurant": "The restaurant",
    "colonyrelations.date.place.restaurant.desc": "The colony's restaurant.",
    "colonyrelations.date.place.townhall": "The Town Hall plaza",
    "colonyrelations.date.place.townhall.desc": "In front of the Town Hall.",
    "colonyrelations.date.place.here": "Right here",
    "colonyrelations.date.place.here.desc": "The colony has no tavern, restaurant, Town Hall or Date Bench yet.",
    "colonyrelations.date.going": "%1$s is heading to %2$s. Meet them there and talk to them.",
    "colonyrelations.date.topic_hint": "Suits: %1$s. Grates on: %2$s. Match +6 Romance, clash +1 and +5 Tension, otherwise +3.",
    "colonyrelations.date.ended.time": "The date is over.",
    "colonyrelations.date.ended.left": "You walked away, so the date ended.",
    "colonyrelations.date.ended.gone": "The date ended.",

    # marriage
    "colonyrelations.life.player_wedding": "%1$s and %2$s were married at the Town Hall today!",
    "colonyrelations.marriage.wedding_set": "%1$s said yes! Your wedding is tomorrow at %2$s:00, at the Town Hall.",
    "colonyrelations.marriage.settled_leader": "Settled Leader: the whole colony is a little happier (+1) for 30 days.",
    "colonyrelations.marriage.benefits": "While %1$s's Romance stays above 60 they are happier (+2) and work faster (+10%%). Ask them to be your Steward for morning reports.",
    "colonyrelations.marriage.they_ended_it": "%1$s has ended your courtship.",
    "colonyrelations.marriage.promise_broken": "You promised to keep your distance. %1$s trusts you less.",
    "colonyrelations.marriage.promise_kept": "You kept your promise to %1$s.",
    "colonyrelations.marriage.promise_missed": "You promised %1$s a date and did not keep it.",
    "colonyrelations.marriage.widowed": "%1$s has died. The colony mourns with you.",
    "colonyrelations.marriage.partner_died": "%1$s has died.",
    "colonyrelations.event.need_loved_gift": "hold a gift %1$s loves",
    "colonyrelations.steward.report": "%1$s, your Steward: \"%2$s\"",
    "colonyrelations.steward.raid": "We are being raided! Everyone needs you now.",
    "colonyrelations.steward.sick": "%1$s of our people are sick.",
    "colonyrelations.steward.homeless": "%1$s of our people have no home.",
    "colonyrelations.steward.unhappy": "%1$s of our people are unhappy.",
    "colonyrelations.steward.jobless": "%1$s adults have no job.",
    "colonyrelations.steward.fine": "All is well in the colony this morning.",

    # journal
    "colonyrelations.journal.title": "Relationship Journal",
    "colonyrelations.journal.empty": "Nobody knows you yet. Talk to your citizens.",
    "colonyrelations.journal.sort.tier": "Tier",
    "colonyrelations.journal.sort.romance": "Romance",
    "colonyrelations.journal.sort.loyalty": "Loyalty",
    "colonyrelations.journal.sort.visit": "Last visit",
    "colonyrelations.journal.attention": "Needs attention",
    "colonyrelations.journal.all": "Everyone",
    "colonyrelations.journal.row": "%1$s · %2$s",
    "colonyrelations.journal.stats": "Romance %1$s · Loyalty %2$s · Affinity %3$s · seen %4$s days ago",
    "colonyrelations.journal.stats_no_romance": "Loyalty %1$s · Affinity %2$s · seen %3$s days ago",
    "colonyrelations.journal.why.neglect": "Your spouse feels neglected",
    "colonyrelations.journal.why.event": "Waiting for your answer",
    "colonyrelations.journal.why.unhappy": "Unhappy",
    "colonyrelations.journal.why.away": "Not seen for a while",
    "colonyrelations.journal.why.tension": "Tension between you",

    # reasons and memories
    "reason.colonyrelations.court_refused": "Turned down a courtship",
    "reason.colonyrelations.date_match": "A date topic they loved",
    "reason.colonyrelations.date_neutral": "A pleasant date",
    "reason.colonyrelations.date_clash": "A date topic that grated",
    "reason.colonyrelations.date_gift": "A gift they loved, on a date",
    "reason.colonyrelations.neglected": "Feeling neglected",
    "reason.colonyrelations.comfort": "You comforted them",
    "reason.colonyrelations.broke_up": "A breakup",
    "reason.colonyrelations.player_wedding": "Your wedding",
    "reason.colonyrelations.broken_promise": "A broken promise",
    "reason.colonyrelations.jealous": "Jealousy",
    "memory.colonyrelations.broken_promise": "A broken promise",
}
for topic_id, text in TOPICS.items():
    UI["colonyrelations.date.topic." + topic_id] = text
