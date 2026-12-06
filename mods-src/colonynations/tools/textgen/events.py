"""Diplomatic events (spec B5). Each choice has benefits AND costs. Effect types are listed in EFFECT_TYPES and
checked by tools/validate_data.py. "us" = the player's nation, "them" = the event's nation, "third" = a third nation.
%1$s in text = the other nation's name, %2$s = a third nation's name (when the event has one).
give/receive amounts are items of the resource's reference good by value (16 = one resource unit; currency = coins).
A default choice never gives (checked by tools/validate_data.py), so an unanswered event can always be applied.
"""

EFFECT_TYPES = {
    "opinion": "amount, days, reason (lang key); optional with: them|third",
    "trust": "amount; optional with: them|third",
    "give": "resource, amount: the player's colony pays (from its warehouse; currency from the player's inventory first)",
    "receive": "resource, amount: the player's colony receives (a caravan from their town, no risk)",
    "morale": "target us|them, amount, days",
    "population": "target us|them, amount",
    "insight": "amount (reveals more of the nation in the UI)",
    "treaty_review": "the nation re-evaluates its treaties with the player now",
    "treaty_renew": "renews the event's treaty; check: true = only if the nation would renew it, bonus added to its utility",
    "project_extra": "fraction of the event's joint project cost, side share|all: extra materials the player pays now",
    "project_delay": "days the building of the event's joint project is pushed back",
    "project_cancel": "the event's joint project is abandoned (no trust penalty)",
    "embargo": "with: them|third, days",
    "research_progress": "amount (progress points on the colony's research in progress)",
    "reputation": "amount: change in standing with every nation that knows both parties",
}

def ch(id, text, *effects):
    return dict(id=id, text=text, effects=list(effects))

def op(amount, days, reason, with_=None):
    e = {"type": "opinion", "amount": amount, "days": days, "reason": reason}
    if with_:
        e["with"] = with_
    return e

EVENTS = {
    "aid_request": dict(
        trigger="aid_request", weight=1.0, responseDays=3, default="decline",
        title="A Plea for Aid", text="Messengers from %1$s report hunger and ruin after a hard season. They ask for food and timber.",
        choices=[
            ch("send_generous", "Send a full wagon of food and timber.",
               {"type": "give", "resource": "food", "amount": 64}, {"type": "give", "resource": "wood", "amount": 32},
               op(25, 40, "colonynations.modifier.aid_given"), {"type": "trust", "amount": 8}),
            ch("send_some", "Send what we can spare.",
               {"type": "give", "resource": "food", "amount": 24}, op(10, 30, "colonynations.modifier.aid_given"), {"type": "trust", "amount": 3}),
            ch("sell", "Offer supplies at a fair price instead.",
               {"type": "receive", "resource": "currency", "amount": 8}, {"type": "give", "resource": "food", "amount": 32},
               op(2, 20, "colonynations.modifier.aid_sold")),
            ch("decline", "We cannot help them this time.", op(-10, 30, "colonynations.modifier.refused_aid")),
        ]),
    "border_dispute": dict(
        trigger="border_dispute", weight=0.8, responseDays=4, default="stall",
        title="A Line in the Grass", text="Surveyors from %1$s claim the land between our settlements is theirs by right.",
        choices=[
            ch("cede", "Let them have the strip of land.", op(15, 60, "colonynations.modifier.border_ceded"), {"type": "morale", "target": "us", "amount": -5, "days": 10}),
            ch("split", "Propose to split it down the middle.", op(5, 40, "colonynations.modifier.border_compromise"), {"type": "trust", "amount": 4}),
            ch("hold", "Hold our claim firmly.", op(-15, 60, "colonynations.modifier.border_dispute"), {"type": "morale", "target": "us", "amount": 5, "days": 10}),
            ch("stall", "Ask for time to consider.", op(-5, 20, "colonynations.modifier.border_stalled")),
        ]),
    "refugees": dict(
        trigger="refugees", weight=0.7, responseDays=3, default="turn_away",
        title="Refugees at the Gate", text="Families fleeing the decline of %1$s ask to settle in our colony.",
        choices=[
            ch("welcome", "Welcome them all.", {"type": "population", "target": "us", "amount": 3}, {"type": "give", "resource": "food", "amount": 32},
               op(10, 40, "colonynations.modifier.took_refugees"), {"type": "morale", "target": "us", "amount": -3, "days": 7}),
            ch("some", "Take in the skilled workers only.", {"type": "population", "target": "us", "amount": 1}, op(-5, 30, "colonynations.modifier.picked_refugees")),
            ch("send_back", "Feed them and help them home.", {"type": "give", "resource": "food", "amount": 24}, op(8, 30, "colonynations.modifier.aid_given"),
               {"type": "population", "target": "them", "amount": 2}),
            ch("turn_away", "Turn them away.", op(-8, 30, "colonynations.modifier.refused_refugees"), {"type": "reputation", "amount": -3}),
        ]),
    "caravan_attacked": dict(
        trigger="caravan_attacked", weight=0.9, responseDays=3, default="accept_loss",
        title="Ambush on the Road", text="A caravan on the road to %1$s was attacked. Both sides lost goods.",
        choices=[
            ch("patrol", "Fund joint patrols on the route.", {"type": "give", "resource": "currency", "amount": 6}, op(8, 30, "colonynations.modifier.joint_patrol"), {"type": "trust", "amount": 3}),
            ch("compensate", "Compensate their merchants.", {"type": "give", "resource": "currency", "amount": 10}, op(12, 40, "colonynations.modifier.compensated")),
            ch("blame", "Demand they pay for our losses.", {"type": "receive", "resource": "currency", "amount": 5}, op(-12, 30, "colonynations.modifier.blamed")),
            ch("accept_loss", "Write off the loss.", op(0, 1, "colonynations.modifier.none")),
        ]),
    "envoy_insulted": dict(
        trigger="envoy_insulted", weight=0.6, responseDays=3, default="ignore",
        title="Our Envoy Insulted", text="Our envoy returned from %1$s humiliated: kept waiting for days, then dismissed.",
        choices=[
            ch("protest", "Lodge a formal protest.", op(-5, 20, "colonynations.modifier.protest"), {"type": "morale", "target": "us", "amount": 3, "days": 7}),
            ch("demand_apology", "Demand an apology and a gift.", {"type": "receive", "resource": "luxury", "amount": 6}, op(-10, 30, "colonynations.modifier.demanded_apology")),
            ch("ignore", "Let it pass.", {"type": "morale", "target": "us", "amount": -3, "days": 7}),
            ch("send_gift", "Send a gift to smooth things over.", {"type": "give", "resource": "luxury", "amount": 4}, op(10, 30, "colonynations.modifier.gift")),
        ]),
    "festival_invitation": dict(
        trigger="festival", weight=1.0, responseDays=4, default="decline",
        title="An Invitation to Celebrate", text="%1$s invites us to a great festival, a royal wedding by the sound of it.",
        choices=[
            ch("attend_gift", "Attend with a fine gift.", {"type": "give", "resource": "luxury", "amount": 8}, op(18, 45, "colonynations.modifier.festival_honored"), {"type": "insight", "amount": 1}),
            ch("attend", "Attend in person.", op(8, 30, "colonynations.modifier.festival_attended"), {"type": "insight", "amount": 1}),
            ch("send_envoy", "Send an envoy with regrets.", op(3, 20, "colonynations.modifier.festival_envoy")),
            ch("decline", "Decline the invitation.", op(-6, 20, "colonynations.modifier.festival_snubbed")),
        ]),
    "project_overrun": dict(
        trigger="project_overrun", weight=0.8, responseDays=4, default="pause",
        title="The Project Runs Over", text="Builders on our joint project with %1$s need more materials than planned.",
        choices=[
            ch("pay_share", "Pay our share of the extra cost.", {"type": "project_extra", "fraction": 0.2, "side": "share"}, {"type": "trust", "amount": 4}),
            ch("pay_all", "Cover the whole overrun ourselves.", {"type": "project_extra", "fraction": 0.2, "side": "all"},
               op(12, 40, "colonynations.modifier.paid_overrun"), {"type": "trust", "amount": 6}),
            ch("pause", "Pause the work until next season.", {"type": "project_delay", "days": 10}, op(-4, 20, "colonynations.modifier.project_paused")),
            ch("cancel", "Cancel the project.", {"type": "project_cancel"}, op(-12, 40, "colonynations.modifier.project_cancelled")),
        ]),
    "take_sides": dict(
        trigger="third_party_dispute", weight=0.7, responseDays=4, default="neutral",
        title="Choose a Side", text="%1$s asks us to stand with them in their quarrel with %2$s.",
        choices=[
            ch("side_them", "Stand with %1$s.", op(15, 60, "colonynations.modifier.took_their_side"), op(-20, 60, "colonynations.modifier.sided_against", "third")),
            ch("side_third", "Stand with %2$s.", op(-20, 60, "colonynations.modifier.sided_against"), op(15, 60, "colonynations.modifier.took_their_side", "third")),
            ch("mediate", "Offer to mediate.", op(5, 30, "colonynations.modifier.mediated"), op(5, 30, "colonynations.modifier.mediated", "third"), {"type": "give", "resource": "currency", "amount": 4}),
            ch("neutral", "Stay out of it.", op(-5, 30, "colonynations.modifier.stayed_out"), op(-5, 30, "colonynations.modifier.stayed_out", "third")),
        ]),
    "smuggling": dict(
        trigger="smuggling", weight=0.6, responseDays=3, default="quiet",
        title="Contraband in the Crates", text="Our wardens found smuggled goods in a caravan from %1$s, under the cover of our Trade Agreement.",
        choices=[
            ch("seize", "Seize the goods and fine the merchants.", {"type": "receive", "resource": "goods", "amount": 16}, op(-10, 30, "colonynations.modifier.seized_goods")),
            ch("report", "Report it to their leaders and let them punish it.", {"type": "trust", "amount": 5}, op(4, 20, "colonynations.modifier.reported_smuggling")),
            ch("quiet", "Look the other way.", {"type": "trust", "amount": -3}, {"type": "reputation", "amount": -2}),
            ch("embargo", "Suspend trade for a while.", {"type": "embargo", "with": "them", "days": 10}, op(-15, 40, "colonynations.modifier.embargoed")),
        ]),
    "scholar_exchange": dict(
        trigger="scholar_exchange", weight=0.8, responseDays=4, default="decline",
        title="Scholars Abroad", text="The scholars of %1$s offer to exchange students with our university.",
        choices=[
            ch("accept", "Accept the exchange.", {"type": "research_progress", "amount": 50}, op(8, 40, "colonynations.modifier.scholar_exchange"), {"type": "insight", "amount": 1}),
            ch("accept_pay", "Accept and fund their stay.", {"type": "give", "resource": "currency", "amount": 6}, {"type": "research_progress", "amount": 80}, op(12, 40, "colonynations.modifier.scholar_exchange")),
            ch("one_way", "Ask to send our students only.", {"type": "research_progress", "amount": 30}, op(-4, 20, "colonynations.modifier.one_sided")),
            ch("decline", "Politely decline.", op(-3, 20, "colonynations.modifier.declined_scholars")),
        ]),
    "treaty_renewal": dict(
        trigger="treaty_renewal", weight=1.0, responseDays=5, default="let_lapse",
        title="Renewal Terms", text="Our treaty with %1$s is ending. They will renew it, but want better terms.",
        choices=[
            ch("accept_terms", "Accept their new terms.", {"type": "give", "resource": "currency", "amount": 6}, {"type": "treaty_renew"},
               op(6, 30, "colonynations.modifier.renewed"), {"type": "trust", "amount": 3}),
            ch("counter", "Counter with a smaller concession.", {"type": "give", "resource": "currency", "amount": 3},
               {"type": "treaty_renew", "check": True, "bonus": 4}, op(2, 20, "colonynations.modifier.renewed")),
            ch("renew_as_is", "Insist on the old terms.", {"type": "treaty_renew", "check": True, "bonus": 0}, op(-4, 20, "colonynations.modifier.hard_bargain")),
            ch("let_lapse", "Let the treaty lapse.", op(-6, 30, "colonynations.modifier.treaty_lapsed")),
        ]),
    "leader_change": dict(
        trigger="leader_change", weight=0.5, responseDays=4, default="wait",
        title="A New Ruler", text="%1$s has a new leader. Their old promises will be reviewed.",
        choices=[
            ch("congratulate", "Send congratulations and a gift.", {"type": "give", "resource": "luxury", "amount": 4}, op(10, 40, "colonynations.modifier.congratulated"), {"type": "insight", "amount": 1}),
            ch("envoy", "Send an envoy to reaffirm our treaties.", {"type": "treaty_review"}, {"type": "trust", "amount": 2}),
            ch("wait", "Wait and see.", {"type": "treaty_review"}),
            ch("pressure", "Press them for concessions while they are unsure.", {"type": "receive", "resource": "currency", "amount": 6}, op(-12, 40, "colonynations.modifier.pressured"), {"type": "trust", "amount": -4}),
        ]),
    "plague_rumor": dict(
        trigger="plague", weight=0.4, responseDays=3, default="close_gates",
        title="Sickness on the Wind", text="Travellers say a sickness spreads in %1$s.",
        choices=[
            ch("send_healers", "Send healers and medicine.", {"type": "give", "resource": "goods", "amount": 12}, op(15, 40, "colonynations.modifier.sent_healers"), {"type": "morale", "target": "us", "amount": -2, "days": 7}),
            ch("close_gates", "Close the road for a while.", {"type": "embargo", "with": "them", "days": 5}, op(-6, 20, "colonynations.modifier.closed_road")),
            ch("trade_on", "Keep trading as usual.", {"type": "morale", "target": "us", "amount": -4, "days": 7}, op(4, 20, "colonynations.modifier.kept_trading")),
        ]),
    "gift_received": dict(
        trigger="gift", weight=0.6, responseDays=3, default="accept",
        title="A Gift Arrives", text="A caravan from %1$s arrives with gifts and a request for closer ties.",
        choices=[
            ch("accept", "Accept the gift graciously.", {"type": "receive", "resource": "luxury", "amount": 6}, op(6, 30, "colonynations.modifier.gift_accepted")),
            ch("return_gift", "Return the favour with a gift of our own.", {"type": "receive", "resource": "luxury", "amount": 6}, {"type": "give", "resource": "goods", "amount": 8}, op(14, 40, "colonynations.modifier.gift_exchange")),
            ch("refuse", "Refuse it: we owe them nothing.", op(-10, 30, "colonynations.modifier.gift_refused")),
        ]),
}
