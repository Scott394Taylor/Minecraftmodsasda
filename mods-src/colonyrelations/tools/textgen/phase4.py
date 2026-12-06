"""Phase 4 content: the eight remaining leader events (spec section 7, events 3, 5, 6, 10, 11, 12, 14, 15), the
Leader's Household arrival, the Reputation profile names, the Social tab, the family tree and the new commands.
events.py merges EVENTS, MOODS and UI into the generated files.

Event texts: {a} and {b} are the two citizens, {x} the third name (the one both suitors want, the child, the one who
died). Numbers in hints are the ones in the definitions; "ours" marks numbers the spec does not give (phase-4 report).
"""

NS = "colonyrelations:"
COUPLE = ["a", "b"]


def stat(stat_id, **kw):
    return {"type": "stat", "stat": stat_id, **kw}


def happy(targets, points, days, mood):
    return {"type": "happiness", "targets": targets, "points": points, "days": days, "id": mood}


def rep(profile, add):
    return {"type": "reputation", "profile": profile, "add": add}


def rivals(loser, winner):
    """Spec 3 tiers: Rival = Affinity -40 or lower with Respect 30 or more (TierRules). Both ways."""
    return [stat("affinity", **{"from": [loser], "to": [winner], "lower_to": -40, "mutual": True}),
            stat("respect", **{"from": [loser], "to": [winner], "raise_to": 30, "mutual": True})]


def split(pair, mend_days=7):
    return {"type": "state", "pair": pair, "set": "none", "mend_days": mend_days}


RING = {"type": "grant", "item": "colonyrelations:wedding_ring", "count": 1}

EVENTS = {
    # 3 -------------------------------------------------------------------------------------------------------------
    "love_triangle": ({
        "window_days": 2,
        "third_role": "target",
        "needs": ["a", "b", "target"],
        "choices": [
            {"id": "let_choose",
             "effects": [{"type": "pick", "among": COUPLE, "by": "stat:romance:from:target", "effects": [
                 stat("romance", between=["target", "winner"], add=10),
                 {"type": "court", "pair": ["target", "winner"], "mode": "force"},
                 happy(["loser"], -15, 3, "heartbroken"),
                 *rivals("loser", "winner")]},
                 rep("just", 2)]},
            {"id": "back_a",
             "effects": [{"type": "court", "pair": ["target", "a"], "mode": "force"},
                         stat("loyalty", **{"from": ["b"], "to": "leader", "add": -25}),
                         stat("trust", **{"from": ["witnesses"], "with_trait": ["warm", "gentle"], "to": "leader", "add": -10})]},
            {"id": "back_b",
             "effects": [{"type": "court", "pair": ["target", "b"], "mode": "force"},
                         stat("loyalty", **{"from": ["a"], "to": "leader", "add": -25}),
                         stat("trust", **{"from": ["witnesses"], "with_trait": ["warm", "gentle"], "to": "leader", "add": -10})]},
            {"id": "contest",
             "effects": [{"type": "work_speed", "targets": COUPLE, "percent": 15, "days": 3, "id": "contest"},
                         {"type": "schedule", "days": 3, "effects": [
                             {"type": "pick", "among": COUPLE, "by": "random", "effects": [
                                 {"type": "court", "pair": ["target", "winner"], "mode": "roll"},
                                 happy(["loser"], -10, 3, "contest_lost")]},
                             {"type": "chance", "p": 0.2, "effects": [{"type": "schedule", "days": 1, "event": NS + "workplace_feud"}]}]}]},
            {"id": "ignore", "default": True, "implicit_upside": True,
             "effects": [{"type": "chance", "p": 0.4, "effects": [
                 {"type": "fight", "pair": COUPLE, "damage": 4},
                 happy(["witnesses"], -5, 2, "fight_seen")]}]},
        ]}, {
        "title": "A love triangle",
        "text": "{a} and {b} both want to court {x}. The whole colony is watching how their leader handles it.",
        "let_choose": ("Let {x} choose", "{x} courts the one they like more; the two gain 10 Romance. The other: -15 happiness for 3 days and becomes a Rival. Just +2."),
        "back_a": ("Back {a}", "{x} and {a} start courting. {b} -25 Loyalty; Warm and Gentle witnesses -10 Trust in you."),
        "back_b": ("Back {b}", "{x} and {b} start courting. {a} -25 Loyalty; Warm and Gentle witnesses -10 Trust in you."),
        "contest": ("A contest of skill", "Both work 15% faster for 3 days. Then the winner may ask {x}; the loser -10 happiness, and a 20% chance of a workplace feud."),
        "ignore": ("Stay out of it", "Costs nothing now. A 40% chance of a public fight: both hurt, witnesses -5 happiness for 2 days."),
    }),
    # 5 -------------------------------------------------------------------------------------------------------------
    "rival_suitors": ({
        "window_days": 2,
        "personal": True,
        "needs": ["a", "b", "player"],
        "choices": [
            {"id": "step_aside",
             "effects": [{"type": "player_state", "with": "a", "set": "none"},
                         stat("romance", **{"from": ["a"], "to": "leader", "set": 20}),
                         stat("loyalty", **{"from": ["b"], "to": "leader", "add": 20}),
                         {"type": "court", "pair": ["a", "b"], "mode": "roll"},
                         rep("merciful", 3)]},
            {"id": "compete", "default": True,
             "effects": [{"type": "schedule", "days": 5, "effects": [
                 {"type": "pick", "among": ["leader", "b"], "by": "stat:romance:from:a", "if": {
                     "leader": [happy(["b"], -10, 5, "rival_lost")],
                     "b": [{"type": "player_state", "with": "a", "set": "none"},
                           {"type": "court", "pair": ["a", "b"], "mode": "force"}]}}]}]},
            {"id": "authority", "implicit_upside": True,
             "requires": [{"type": "owner"}],
             "effects": [{"type": "reassign", "targets": ["b"], "what": "work"},
                         stat("loyalty", **{"from": ["b"], "to": "leader", "add": -30}),
                         stat("trust", **{"from": ["a"], "to": "leader", "add": -15}),
                         rep("strict", 3)]},
        ]}, {
        "title": "Rival suitors",
        "text": "{b} also has feelings for {a}, whom you are courting. Two suitors, one heart.",
        "step_aside": ("Step aside", "Your courtship ends and {a}'s Romance for you drops to 20. {b} +20 Loyalty and may ask {a}. Merciful +3."),
        "compete": ("Compete for {a}", "In 5 days, whoever {a} has more Romance for wins. If it is you, {b} -10 happiness; if not, {a} courts {b}."),
        "authority": ("Use your authority", "Colony owner only. {b} is moved to other work: -30 Loyalty. {a} -15 Trust in you. Strict +3."),
    }),
    # 6 -------------------------------------------------------------------------------------------------------------
    "workplace_feud": ({
        "window_days": 2,
        "needs": ["a", "b"],
        "choices": [
            {"id": "reassign", "implicit_upside": True,
             "effects": [{"type": "pick", "among": COUPLE, "by": "loyalty", "winner": "stays", "loser": "moved", "effects": [
                 {"type": "reassign", "targets": ["moved"], "what": "work"},
                 stat("loyalty", **{"from": ["moved"], "to": "leader", "add": -8})]}]},
            {"id": "hearing",
             "effects": [{"type": "pick", "among": COUPLE, "by": "random", "effects": [
                 stat("respect", **{"from": ["coworkers"], "to": ["winner"], "add": 10}),
                 stat("loyalty", **{"from": ["loser"], "to": "leader", "add": -15}),
                 stat("loyalty", **{"from": ["loser"], "to": "leader", "add": -15, "if_trait": {"role": "loser", "trait": "proud"}})]},
                 rep("just", 2)]},
            {"id": "cooperate",
             "effects": [{"type": "chance", "p": 0.5, "effects": [
                 stat("affinity", between=COUPLE, raise_to=0),
                 stat("affinity", between=COUPLE, add=20),
                 stat("tension", between=COUPLE, set=20)],
                 "else": [{"type": "fight", "pair": COUPLE, "damage": 4},
                          happy(COUPLE, -10, 3, "feud")]}]},
            {"id": "ignore", "default": True, "implicit_upside": True,
             "effects": [{"type": "work_speed", "targets": ["coworkers"], "percent": -15, "days": 3, "id": "feud"}]},
        ]}, {
        "title": "A workplace feud",
        "text": "{a} and {b} work in the same place and cannot stand each other. The work is suffering.",
        "reassign": ("Reassign one of them", "The one less loyal to you leaves that job (-8 Loyalty) and MineColonies finds them other work, maybe one they are worse at."),
        "hearing": ("Hold a public hearing", "The hearing finds for one of them: coworkers +10 Respect for the winner. The loser -15 Loyalty (a Proud loser -30). Just +2."),
        "cooperate": ("Order them to cooperate", "50%: they make peace (+20 Affinity, Tension 20). 50%: they come to blows, both -10 happiness for 3 days."),
        "ignore": ("Ignore it", "Costs nothing now. Everyone in that building works 15% slower for 3 days."),
    }),
    # 10 ------------------------------------------------------------------------------------------------------------
    "adoption_request": ({
        "window_days": 2,
        "third_role": "child",
        "needs": ["a", "b", "child"],
        "choices": [
            {"id": "approve", "implicit_downside": True,
             "requires": [{"type": "free_bed", "home_of": "a"}],
             "effects": [{"type": "adopt", "child": "child", "parents": COUPLE},
                         happy(COUPLE, 12, 7, "adopted"), happy(["child"], 5, 7, "adopted"),
                         rep("merciful", 1)]},
            {"id": "place_other", "implicit_upside": True,
             "effects": [{"type": "adopt", "child": "child", "parents": ["other_family"]},
                         stat("loyalty", **{"from": COUPLE, "to": "leader", "add": -10})]},
            {"id": "deny", "default": True, "implicit_upside": True,
             "effects": [happy(COUPLE, -8, 5, "adoption_denied")]},
        ]}, {
        "title": "An adoption request",
        "text": "{a} and {b} would like to give {x} a home and raise them as their own.",
        "approve": ("Approve the adoption", "Needs a free bed in their home. {x} joins the family: couple +12 happiness, {x} +5, for 7 days. Merciful +1."),
        "place_other": ("Place {x} with another family", "Another married couple with a free bed adopts {x}. {a} and {b}: -10 Loyalty."),
        "deny": ("Deny it", "Nothing changes for {x}. The couple: -8 happiness for 5 days."),
    }),
    # 11 ------------------------------------------------------------------------------------------------------------
    "broken_engagement": ({
        "window_days": 2,
        "needs": ["a", "b"],
        "choices": [
            {"id": "encourage",
             "effects": [{"type": "chance", "p": 0.6, "effects": [stat("trust", between=COUPLE, add=20)],
                          "else": [split(COUPLE), stat("loyalty", **{"from": COUPLE, "to": "leader", "add": -10}), RING]}]},
            {"id": "accept_split", "default": True,
             "effects": [split(COUPLE), happy(COUPLE, -10, 4, "engagement_ended"), RING]},
            {"id": "compensate",
             "requires": [{"type": "items", "item": "minecraft:emerald", "count": 10}],
             "effects": [{"type": "consume", "item": "minecraft:emerald", "count": 10},
                         split(COUPLE),
                         stat("loyalty", **{"from": ["b"], "to": "leader", "add": 15}),
                         happy(["a"], -10, 4, "engagement_ended"), happy(["b"], -5, 4, "engagement_ended"),
                         RING, rep("generous", 2)]},
        ]}, {
        "title": "A broken engagement",
        "text": "{a} no longer trusts {b} enough to marry. The engagement is about to fall apart.",
        "encourage": ("Encourage them to make up", "60%: they stay engaged and trust each other more (+20 Trust). 40%: it ends anyway and both lose 10 Loyalty."),
        "accept_split": ("Accept the split", "The engagement ends: both -10 happiness for 4 days, free to court again after 7. The ring goes back to the warehouse."),
        "compensate": ("Compensate {b}", "Uses 10 emeralds. The engagement ends; {b} +15 Loyalty and only -5 happiness. The ring goes back. Generous +2."),
    }),
    # 12 ------------------------------------------------------------------------------------------------------------
    "elopement": ({
        "window_days": 1,
        "needs": ["a", "b"],
        "choices": [
            {"id": "bless", "default": True,
             "effects": [{"type": "state", "pair": COUPLE, "set": "married"},
                         stat("loyalty", **{"from": COUPLE, "to": "leader", "add": 5}),
                         stat("respect", **{"from": ["witnesses"], "with_trait": ["loyal", "proud"], "to": "leader", "add": -3}),
                         rep("merciful", 1)]},
            {"id": "let_leave",
             "effects": [{"type": "depart", "targets": COUPLE},
                         stat("affinity", **{"from": ["romantics"], "to": "leader", "add": 2})]},
            {"id": "order_back", "implicit_upside": True,
             "effects": [stat("loyalty", **{"from": COUPLE, "to": "leader", "add": -25}),
                         stat("affinity", **{"from": ["romantics"], "to": "leader", "add": -5}),
                         {"type": "schedule", "days": 5, "event": NS + "wedding_blessing"},
                         rep("strict", 2)]},
        ]}, {
        "title": "An elopement",
        "text": "{a} and {b} have run off to marry without a blessing. They are waiting to hear what you say.",
        "bless": ("Bless it after the fact", "They stay and are married: +5 Loyalty each. Loyal and Proud witnesses -3 Respect for you. Merciful +1."),
        "let_leave": ("Let them leave", "Both leave the colony for good. Romantic citizens +2 Affinity toward you."),
        "order_back": ("Order them back", "They stay engaged and ask for a wedding again in 5 days. -25 Loyalty each; Romantic citizens -5 Affinity. Strict +2."),
    }),
    # 14 ------------------------------------------------------------------------------------------------------------
    "secret_admirer": ({
        "window_days": 2,
        "needs": ["a", "b"],
        "choices": [
            {"id": "matchmake",
             "effects": [{"type": "chance", "p": 0.6, "effects": [{"type": "court", "pair": COUPLE, "mode": "force"}],
                          "else": [happy(["a"], -10, 5, "admirer_refused"),
                                   stat("trust", **{"from": ["a"], "to": "leader", "add": -5})]},
                         rep("romantic", 2)]},
            {"id": "encourage", "default": True, "implicit_downside": True,
             "effects": [stat("trust", **{"from": ["a"], "to": "leader", "add": 6}),
                         {"type": "court", "pair": COUPLE, "mode": "roll"}]},
            {"id": "move_on", "implicit_upside": True,
             "effects": [stat("romance", **{"from": ["a"], "to": ["b"], "set": 0}),
                         happy(["a"], -5, 3, "moved_on"),
                         rep("romantic", -2)]},
        ]}, {
        "title": "A secret admirer",
        "text": "{a} quietly tells you they have feelings for {b}, but is too shy to say so.",
        "matchmake": ("Play matchmaker", "60%: {a} and {b} start courting. 40%: {b} says no; {a} -10 happiness for 5 days and -5 Trust in you. Romantic +2."),
        "encourage": ("Encourage them to ask", "{a} +6 Trust in you and asks {b}, with the usual odds and the usual cost of a no."),
        "move_on": ("Advise moving on", "{a}'s Romance for {b} goes to 0; -5 happiness for 3 days. Romantic -2."),
    }),
    # 15 ------------------------------------------------------------------------------------------------------------
    "inheritance_dispute": ({
        "window_days": 2,
        "third_role": "heir1",
        "needs": ["a", "b"],
        "choices": [
            {"id": "all_to_spouse",
             "effects": [stat("loyalty", **{"from": ["a"], "to": "leader", "add": 10}),
                         stat("affinity", **{"from": ["heirs"], "to": ["a"], "add": -6})]},
            {"id": "split", "default": True, "implicit_downside": True,
             "effects": [stat("trust", **{"from": ["a", "heirs"], "to": "leader", "add": 3}),
                         rep("just", 2)]},
            {"id": "warehouse", "implicit_upside": True,
             "effects": [stat("loyalty", **{"from": ["a", "heirs"], "to": "leader", "add": -10}),
                         rep("strict", 2)]},
        ]}, {
        "title": "An inheritance dispute",
        "text": "{x} has died. {a}, the widowed spouse, and {x}'s grown children, {b} first among them, cannot agree who gets what.",
        "all_to_spouse": ("Everything to the spouse", "{a} +10 Loyalty. The grown children -6 Affinity toward {a}."),
        "split": ("Split it evenly", "Everyone +3 Trust in you. Just +2."),
        "warehouse": ("Everything to the colony", "The family -10 Loyalty. Strict +2. (Items stay where MineColonies put them; this is a ruling, not a transfer.)"),
    }),
    # Leader's Household (spec 6) -----------------------------------------------------------------------------------
    "household_arrival": ({
        "window_days": 2,
        "personal": True,
        "third_role": "child",
        "needs": ["a", "player", "child"],
        "choices": [
            {"id": "name_it", "implicit_downside": True,
             "effects": [{"type": "name_child", "target": "child"},
                         stat("romance", **{"from": ["a"], "to": "leader", "add": 5})]},
            {"id": "spouse_names", "default": True, "implicit_downside": True,
             "effects": [happy(["a"], 8, 3, "naming")]},
            {"id": "celebration",
             "requires": [{"type": "items", "item": "minecraft:cake", "count": 1}],
             "effects": [{"type": "consume", "item": "minecraft:cake", "count": 1},
                         happy(["colony"], 3, 2, "celebration"),
                         {"type": "work_speed", "targets": ["colony"], "percent": -10, "days": 1},
                         rep("generous", 1)]},
        ]}, {
        "title": "A new arrival at home",
        "text": "Your household has grown: {x} has joined your family, and {a} is beaming.",
        "name_it": ("Name the child yourself", "{a} +5 Romance. You get a command to type the new name."),
        "spouse_names": ("Let {a} choose", "{a} +8 happiness for 3 days. The name stays as it is."),
        "celebration": ("Hold a celebration", "Colony +3 happiness for 2 days. Uses 1 cake; everyone works slower for a day. Generous +1."),
    }),
}

# Reputation points (ours) added to the Phase 2 and 3 events, so every leader event can shape the profile.
# event -> {choice id: [(profile, points)]}
EXTRA_REPUTATION = {
    "wedding_blessing": {"grand_feast": [("generous", 2)], "refuse": [("strict", 1)]},
    "housing_petition": {"build": [("generous", 1)], "move_out": [("strict", 1)]},
    "marital_dispute": {"mediate": [("just", 2)], "leave_day": [("merciful", 1)]},
    "grief": {"funeral": [("merciful", 2)], "leave": [("merciful", 1)], "keep_working": [("strict", 2)]},
    "new_arrival": {"celebration": [("generous", 1)]},
    "neglect": {"plan_date": [("romantic", 2)], "loved_gift": [("romantic", 1)]},
    "jealousy": {"reassure": [("romantic", 1)]},
}
THIRD_ROLES = {"new_arrival": "child", "grief": "confidant"}

MOODS = {
    "heartbroken": ("Heartbroken", "Someone they wanted chose another."),
    "contest_lost": ("Lost the contest", "Came second in a contest for someone's heart."),
    "fight_seen": ("Saw a fight", "Two neighbours came to blows in front of everyone."),
    "rival_lost": ("Lost to the leader", "The one they loved chose the colony's leader."),
    "feud": ("Feuding", "Cannot stand a coworker."),
    "adopted": ("Adopted", "A new family, a new home."),
    "adoption_denied": ("Adoption denied", "Hoped to give a child a home."),
    "engagement_ended": ("Engagement ended", "The wedding is off."),
    "admirer_refused": ("Turned down", "Finally said it, and the answer was no."),
    "moved_on": ("Letting go", "Trying to move on from someone."),
}

PROFILES = {
    "just": ("Just", "Fair rulings. Practical and Stubborn citizens gain Loyalty to you faster."),
    "merciful": ("Merciful", "Kindness and second chances. Gentle and Warm citizens gain Loyalty to you faster."),
    "strict": ("Strict", "Firm rules, firmly kept. Loyal and Proud citizens gain Loyalty to you faster."),
    "generous": ("Generous", "Feasts, gifts and help. Ambitious, Adventurous and Cheerful citizens gain Loyalty to you faster."),
    "romantic": ("Romantic-minded", "Love comes first. Romantic and Jealous citizens gain Loyalty to you faster."),
}

UI = {
    # life messages
    "colonyrelations.life.ran_off": "%1$s and %2$s have run off together to marry without a blessing!",
    "colonyrelations.life.reassigned_work": "%1$s has been moved out of their job.",
    "colonyrelations.life.reassigned_home": "%1$s has moved to another home.",
    "colonyrelations.life.fight": "%1$s and %2$s came to blows in front of everyone.",
    "colonyrelations.life.adopted": "%1$s has been adopted by %2$s and %3$s.",
    "colonyrelations.life.no_family": "No other family has room for %1$s right now.",
    "colonyrelations.life.leader_child": "%1$s and the colony's leader welcome a child into their household: %2$s.",
    "colonyrelations.event.need_bed": "a free bed in %1$s's home",
    "colonyrelations.event.need_owner": "only the colony's owner can do this",
    "memory.colonyrelations.adopted": "Adopted",
    "memory.colonyrelations.fought": "Came to blows",
    "reason.colonyrelations.adopted": "Adopted",
    "reason.colonyrelations.household": "Family",

    # reputation
    "colonyrelations.reputation.title": "Your reputation",
    "colonyrelations.reputation.none": "Your choices have not given you a reputation yet.",
    "colonyrelations.reputation.line": "%1$s: %2$s",
    "colonyrelations.reputation.bar": "%1$s %2$s %3$s",
    "colonyrelations.reputation.top": "Known as %1$s. Citizens who value that gain Loyalty to you 20%% faster.",

    # Social tab (Town Hall)
    "colonyrelations.social.title": "Social",
    "colonyrelations.social.tab": "Social",
    "colonyrelations.social.couples": "Couples",
    "colonyrelations.social.couples_none": "No couples yet.",
    "colonyrelations.social.couple": "%1$s & %2$s · %3$s",
    "colonyrelations.social.couple_romance": "Romance %1$s %2$s / %3$s",
    "colonyrelations.social.home_together": "They share a home",
    "colonyrelations.social.home_apart": "They live apart",
    "colonyrelations.social.events": "Waiting for your decision",
    "colonyrelations.social.events_none": "Nothing is waiting.",
    "colonyrelations.social.resolve": "Resolve",
    "colonyrelations.social.event_line": "%1$s (%2$s left)",
    "colonyrelations.social.happiness": "Happiness from relationships",
    "colonyrelations.social.happiness_line": "%1$s: %2$s citizens, %3$s in all",
    "colonyrelations.social.happiness_none": "No relationship effects right now.",
    "colonyrelations.social.upcoming": "Coming up",
    "colonyrelations.social.upcoming_none": "Nothing planned.",
    "colonyrelations.social.upcoming_wedding": "Wedding of %1$s and %2$s in %3$s days",
    "colonyrelations.social.upcoming_event": "%1$s in %2$s days",
    "colonyrelations.social.upcoming_grief": "%1$s stops grieving in %2$s days",
    "colonyrelations.social.household_title": "Your household",
    "colonyrelations.social.household": "%1$s (level %2$s) at %3$s",
    "colonyrelations.social.surname": "Your children's surname: %1$s",
    "colonyrelations.social.household_none": "No household chosen. Stand in one of your Residences and use /colonyrelations household set.",
    "colonyrelations.social.adoptable": "Children who need a home",
    "colonyrelations.social.adoptable_none": "Every child has a home.",
    "colonyrelations.social.adopt": "Adopt",
    "colonyrelations.social.family_tree": "Family tree",
    "colonyrelations.social.not_owner": "Only the colony's owner sees the household here.",

    # family tree
    "colonyrelations.family.title": "Family tree of %1$s",
    "colonyrelations.family.parents": "Parents",
    "colonyrelations.family.siblings": "Brothers and sisters",
    "colonyrelations.family.spouse": "Spouse",
    "colonyrelations.family.children": "Children",
    "colonyrelations.family.none": "nobody known",
    "colonyrelations.family.child": "Child",
    "colonyrelations.family.adult": "No job",
    "colonyrelations.family.died": "died on day %1$s",
    "colonyrelations.family.left": "left on day %1$s",
    "colonyrelations.family.unknown": "not in the colony",
    "colonyrelations.family.adopted": "adopted",
    "colonyrelations.family.player": "the colony's leader",
    "colonyrelations.family.open": "Family tree",
    "colonyrelations.family.open.desc": "Three generations around this citizen.",
    "colonyrelations.family.back": "Back to %1$s",

    # household and adoption commands
    "colonyrelations.household.set": "%1$s is now your household. Your spouse will move in when there is room.",
    "colonyrelations.household.not_residence": "Stand inside one of this colony's Residences first.",
    "colonyrelations.household.not_owner": "Only the colony's owner can choose a household.",
    "colonyrelations.household.surname": "Your household's children will be called %1$s.",
    "colonyrelations.household.adopted": "%1$s is now part of your household.",
    "colonyrelations.household.not_adoptable": "%1$s cannot be adopted (not a child, or already has a family).",
    "colonyrelations.household.no_home": "Choose a household first: stand in a Residence and use /colonyrelations household set.",
    "colonyrelations.household.full": "Your household has no free bed.",
    "colonyrelations.household.status": "Household: %1$s. Surname: %2$s. Children: %3$s.",
    "colonyrelations.household.surname_none": "(MineColonies' own)",
    "colonyrelations.command.fired_need": "%1$s needs these roles: %2$s.",
}
for _profile, (_name, _desc) in PROFILES.items():
    UI["colonyrelations.reputation." + _profile] = _name
    UI["colonyrelations.reputation." + _profile + ".desc"] = _desc


def apply_extras(events):
    """Adds the Phase 4 reputation points and third roles to the earlier events (in place)."""
    for name, extra in EXTRA_REPUTATION.items():
        definition = events[name][0]
        for choice in definition["choices"]:
            for profile, points in extra.get(choice["id"], []):
                choice["effects"].append(rep(profile, points))
    for name, role in THIRD_ROLES.items():
        events[name][0]["third_role"] = role
