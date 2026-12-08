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
import government as G  # noqa: E402
import factions as F  # noqa: E402
import policies as P  # noqa: E402
import leader_lines as LL  # noqa: E402
import war as W  # noqa: E402
import reforms as R  # noqa: E402
import gov_events as GE  # noqa: E402
import captives as CA  # noqa: E402
import sultanate as SU  # noqa: E402
import institutions as IN  # noqa: E402
import territory as TE  # noqa: E402
import power as PW  # noqa: E402
import outposts as OP  # noqa: E402
import economy as EC  # noqa: E402
import religion as RE  # noqa: E402
import capitals as CP  # noqa: E402
import ledger as LG  # noqa: E402
import overhaul as OV  # noqa: E402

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
    "colonynations.command.status.provision": "AI town tools and planting since start: %1$s tool(s) handed out, %2$s tool request(s) and %3$s planting request(s) filled, %4$s farm field(s) registered, %5$s seeded, %6$s sapling(s), %8$s sick citizen(s) given their cure; laying out fields: %7$s",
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


# Phase 4: trade (docs/13-phase-4.md).
STATIC_LANG.update({
    "colonynations.resource.food": "Food", "colonynations.resource.wood": "Wood", "colonynations.resource.stone": "Stone",
    "colonynations.resource.ore": "Ore", "colonynations.resource.goods": "Goods", "colonynations.resource.luxury": "Luxury",
    "colonynations.modifier.trade": "Trade partner",
    "colonynations.modifier.broken_contract": "Broke a trade contract",
    "colonynations.trade.kind.buy": "Delivery to us",
    "colonynations.trade.kind.sell": "Delivery to them",
    "colonynations.trade.count_item": "%1$s %2$s",
    "colonynations.trade.contract_name": "%1$s %2$s with %3$s",
    "colonynations.trade.refusal.none": "Possible",
    "colonynations.trade.refusal.hostile": "They will not trade with an enemy.",
    "colonynations.trade.refusal.embargo": "They will not trade: an embargo stands, or their ports are closed to factions without a trade agreement.",
    "colonynations.trade.refusal.no_stock": "They do not have that much to spare.",
    "colonynations.trade.refusal.no_room": "Their stores have no room for it.",
    "colonynations.trade.refusal.no_purse": "Their purse cannot pay that much now.",
    "colonynations.trade.refusal.worthless": "Worth less than one coin to them.",
    "colonynations.trade.refusal.unknown_good": "They do not trade in that.",
    "colonynations.trade.refusal.no_agreement": "Contracts need a Trade Agreement.",
    "colonynations.trade.refusal.too_many": "You already have the most contracts they will keep with you.",
    "colonynations.trade.disabled": "Trade is switched off in the config.",
    "colonynations.trade.unknown": "That offer is no longer there.",
    "colonynations.trade.no_warehouse": "Your colony needs a warehouse: caravans unload there and contracts are paid from it.",
    "colonynations.trade.cannot_pay": "You need %1$s %2$s in your inventory or your warehouse.",
    "colonynations.trade.cannot_pay_here": "You need %1$s %2$s in your inventory.",
    "colonynations.trade.not_in_warehouse": "Your warehouse has %3$s, not %1$s %2$s.",
    "colonynations.trade.not_carried": "You do not carry %1$s %2$s.",
    "colonynations.trade.bought": "Bought %1$s %2$s for %3$s %4$s. A caravan from %5$s reaches your warehouse in %6$s days (risk %7$s%%).",
    "colonynations.trade.sold": "Sold %1$s %2$s for %3$s %4$s. Their caravan took the goods from your warehouse to %5$s.",
    "colonynations.trade.bought_here": "You bought %1$s %2$s for %3$s %4$s.",
    "colonynations.trade.sold_here": "You sold %1$s %2$s for %3$s %4$s.",
    "colonynations.trade.contract_buy": "Contract signed: %3$s delivers %1$s %2$s to your warehouse every %6$s days, %7$s times, for %4$s %5$s each, paid from your warehouse. First delivery tomorrow.",
    "colonynations.trade.contract_sell": "Contract signed: you deliver %1$s %2$s from your warehouse to %3$s every %6$s days, %7$s times, for %4$s %5$s each, paid into your warehouse. First delivery tomorrow.",
    "colonynations.trade.contract_cancelled": "You cancelled the contract (%1$s %2$s with %3$s): trust %4$s, opinion %5$s.",
    "colonynations.trade.contract_gone": "That contract has already ended.",
    "colonynations.trade.contract_lapsed": "The Trade Agreement ended, and with it the contract for %1$s %2$s with %3$s.",
    "colonynations.trade.contract_completed": "Contract fulfilled: %1$s. They count it as a kept agreement.",
    "colonynations.trade.contract_broken": "Contract broken: %1$s. Two deliveries missed in a row (trust %2$s).",
    "colonynations.trade.delivery_buy": "Contract (%1$s): paid %2$s %3$s from your warehouse; their caravan arrives in %4$s days.",
    "colonynations.trade.delivery_sell": "Contract (%1$s): the goods left your warehouse and %2$s %3$s were paid into it.",
    "colonynations.trade.missed_buy": "Contract (%1$s): your warehouse did not hold the %2$s %3$s to pay. One more miss breaks the contract.",
    "colonynations.trade.missed_sell": "Contract (%1$s): your warehouse did not hold the goods. One more miss breaks the contract.",
    "colonynations.trade.town_short": "Contract (%1$s): the town could not deliver or pay this time. Nobody is blamed.",
    "colonynations.trade.town_ended": "Contract (%1$s): the town fell short twice and ended it. Nobody is blamed.",
    "colonynations.trade.caravan_arrived": "A caravan from %3$s unloaded %2$s in %1$s's warehouse.",
    "colonynations.trade.caravan_lost": "The caravan bringing %1$s from %2$s never arrived.",
    "colonynations.trade.caravan_waiting": "A caravan waits at %1$s: the warehouse is full (%2$s still on board). It tries again daily and leaves the rest at the Town Hall after %3$s days.",
    "colonynations.trade.caravan_no_warehouse": "A caravan waits at %1$s: there is no warehouse (%2$s on board). It leaves the load at the Town Hall after %3$s days.",
    "colonynations.trade.caravan_unloaded": "The waiting caravan left its load on the ground at %1$s's Town Hall.",
    "colonynations.trade.caravan_no_colony": "A caravan found no colony to deliver %1$s to and turned back.",
    "colonynations.ledger.trade_bought": "Bought %1$s %2$s from %3$s for %4$s (caravan: %5$s days).",
    "colonynations.ledger.trade_sold": "Sold %1$s %2$s to %3$s for %4$s.",
    "colonynations.ledger.caravan_arrived": "A caravan from %2$s delivered %1$s.",
    "colonynations.ledger.caravan_delivered": "A caravan delivered %1$s to %2$s.",
    "colonynations.ledger.caravan_lost": "A caravan with %1$s (%2$s) was lost on the road.",
    "colonynations.ledger.caravan_unloaded": "A caravan from %2$s could not unload %1$s and left it at the Town Hall.",
    "colonynations.ledger.caravan_no_colony": "A caravan from %2$s found no colony for %1$s.",
    "colonynations.ledger.contract_signed": "Contract: %1$s, %2$s %3$s with %4$s for %5$s every %6$s days, %7$s times.",
    "colonynations.ledger.contract_done": "Contract for %1$s %2$s with %3$s fulfilled (%4$s deliveries).",
    "colonynations.ledger.contract_missed": "A delivery of %1$s %2$s with %3$s was missed.",
    "colonynations.ledger.contract_broken": "The contract for %1$s %2$s with %3$s was broken.",
    "colonynations.ledger.contract_short": "%1$s could not make a delivery of %2$s %3$s.",
    "colonynations.ledger.contract_ended": "%1$s ended the contract for %2$s %3$s.",
    "colonynations.ledger.contract_lapsed": "The contract for %1$s %2$s with %3$s ended with the Trade Agreement.",
    "colonynations.gui.trade_header": "Trade",
    "colonynations.gui.trade_closed": "No trade: %1$s",
    "colonynations.gui.trade_no_towns": "None of their towns has a market now.",
    "colonynations.gui.trade_town": "%1$s (%2$s): caravan %3$s days, risk %4$s%%",
    "colonynations.gui.trade_contracts_open": "Your Trade Agreement allows contracts (open a market).",
    "colonynations.gui.trade_contracts_need": "Contracts need a Trade Agreement.",
    "colonynations.gui.market": "Market",
    "colonynations.gui.market_title": "Market of %1$s",
    "colonynations.gui.market_terms": "Prices at %1$s standing: x%2$s",
    "colonynations.gui.market_terms_agreement": "Prices at %1$s standing with your Trade Agreement: x%2$s",
    "colonynations.gui.market_route": "Caravans take %1$s days; risk of loss %2$s%%. Goods travel at the buyer's risk.",
    "colonynations.gui.market_purse": "Their purse: %1$s %2$s",
    "colonynations.gui.market_money": "You carry %1$s, your warehouse holds %2$s %3$s.",
    "colonynations.gui.market_no_warehouse": "Your colony has no warehouse: caravans cannot deliver or collect.",
    "colonynations.gui.market_lots": "Lot size: %1$s (switch)",
    "colonynations.gui.market_buy_header": "Buy (paid now, delivered to your warehouse)",
    "colonynations.gui.market_buy_line": "%1$s %2$s for %3$s %4$s (%5$s lots for sale)",
    "colonynations.gui.market_nothing": "Nothing to spare right now.",
    "colonynations.gui.market_sell_header": "Sell from your warehouse (paid now)",
    "colonynations.gui.market_sell_line": "%1$s %2$s for %3$s %4$s (you have %5$s)",
    "colonynations.gui.market_sell_refused": "%1$s %2$s: %3$s",
    "colonynations.gui.market_sell_nothing": "Your warehouse holds nothing they buy, in this lot size.",
    "colonynations.gui.market_contracts": "Contracts with this town",
    "colonynations.gui.market_back": "Back to the market of %1$s",
    "colonynations.gui.contracts_title": "Contracts with %1$s",
    "colonynations.gui.contracts_terms": "%1$s deliveries, one every %2$s days, at today's price. %3$s missed deliveries in a row break it: trust %4$s, opinion %5$s.",
    "colonynations.gui.contracts_count": "Contracts with this nation: %1$s of %2$s",
    "colonynations.gui.contracts_buy_header": "%1$s delivers to you",
    "colonynations.gui.contracts_buy_line": "%1$s %2$s for %3$s %4$s every %5$s days",
    "colonynations.gui.contracts_sell_header": "You deliver to %1$s",
    "colonynations.gui.contracts_sell_line": "%1$s %2$s for %3$s %4$s every %5$s days",
    "colonynations.gui.contracts_sell_nothing": "They want nothing in this lot size now.",
    "colonynations.gui.sign": "Sign",
    "colonynations.gui.buy": "Buy",
    "colonynations.gui.sell": "Sell",
    "colonynations.gui.back": "Back",
    "colonynations.gui.back_nation": "Back to %1$s",
    "colonynations.gui.board_all": "Trade board",
    "colonynations.gui.board_open": "Trade board: caravans and contracts",
    "colonynations.gui.board_title": "Trade board",
    "colonynations.gui.board_caravans": "Caravans on the road",
    "colonynations.gui.board_incoming": "%1$s from %2$s: arrives in %3$s days (risk %4$s%%)",
    "colonynations.gui.board_outgoing": "%1$s to %2$s: arrives in %3$s days (risk %4$s%%)",
    "colonynations.gui.board_waiting": "%1$s from %2$s: waiting at your full warehouse (%3$s days left)",
    "colonynations.gui.board_no_caravans": "No caravans on the road.",
    "colonynations.gui.board_contracts": "Contracts",
    "colonynations.gui.board_contract_buy": "%3$s delivers %1$s %2$s for %4$s %5$s: %6$s of %7$s done, next in %8$s days",
    "colonynations.gui.board_contract_sell": "You deliver %1$s %2$s to %3$s for %4$s %5$s: %6$s of %7$s done, next in %8$s days",
    "colonynations.gui.board_no_contracts": "No contracts.",
    "colonynations.gui.cancel": "Cancel",
    "colonynations.gui.cancel_title": "Cancel a contract",
    "colonynations.gui.confirm_cancel": "Cancel the contract (%1$s)? Ending it early counts as breaking it: trust %2$s and opinion %3$s for %4$s days.",
    "colonynations.gui.cancel_question": "Cancel it",
    "colonynations.gui.cancel_it": "Cancel",
    "colonynations.gui.keep_contract": "Keep it",
    "colonynations.talk.option.trade": "[Trade]",
    "colonynations.talk.hover.trade": "Buy and sell at this town's market, with what you carry.",
    "colonynations.talk.trade.header": "Market of %1$s. They think of you as %2$s. Their purse: %3$s %4$s.",
    "colonynations.talk.trade.good": "%1$s %2$s:",
    "colonynations.talk.trade.buy_for": "buy for %1$s",
    "colonynations.talk.trade.sell_for": "sell for %1$s",
    "colonynations.talk.trade.hover_buy": "Buy %1$s %2$s for %3$s %4$s",
    "colonynations.talk.trade.hover_sell": "Sell %1$s %2$s for %3$s %4$s",
    "colonynations.talk.trade.nothing": "They have nothing to spare, and you carry nothing they buy.",
    "colonynations.talk.trade.note": "Prices are per lot. Goods you carry are sold from your inventory.",
    "colonynations.command.trade.market": "%1$s (%2$s), %3$s people, purse %4$s of %5$s",
    "colonynations.command.trade.resource": "%1$s: stock %2$s, keeps %3$s, sells %4$s lots, room %5$s, need %6$s, surplus %7$s",
    "colonynations.command.trade.good": "%1$s %2$s: %3$s each, buy %4$s, sell %5$s (%6$s / %7$s)",
    "colonynations.command.trade.caravan": "%1$s %2$s: %3$s, %4$s <-> colony %5$s, arrives in %6$s days, risk %7$s%%, lost %8$s, waiting since %9$s",
    "colonynations.command.trade.contract": "%1$s %2$s: %3$s %4$s with %5$s for %6$s, %7$s of %8$s, next in %9$s days, misses %10$s, shortfalls %11$s",
    "colonynations.command.trade.none": "No caravans or contracts.",
    "colonynations.command.trade.stock_set": "%1$s: %2$s stock set to %3$s.",
    "colonynations.command.trade.purse_set": "%1$s: purse set to %2$s.",
})


# Phase 5: joint projects (docs/14-phase-5.md).
STATIC_LANG.update({
    "colonynations.modifier.reneged_project": "Reneged on a joint project",
    "colonynations.modifier.left_project": "Left a joint project",
    "colonynations.modifier.neglected_project": "Neglected a joint project's upkeep",
    "colonynations.modifier.prestige": "Prestige of your joint projects",
    "colonynations.reason.cannot_afford": "They cannot afford their share right now.",
    "colonynations.reason.too_many_projects": "Two joint projects with them are already under way.",
    "colonynations.reason.project_exists": "You already have one of these with them.",
    "colonynations.ledger.project_counter": "%1$s offered to build a %2$s if you pay %3$s%%",
    "colonynations.ledger.project_declined": "You declined the %1$s with %2$s",
    "colonynations.ledger.project_refused": "%1$s refused the %2$s: %3$s",
    "colonynations.ledger.project_agreed": "Agreed: %1$s with %2$s, you pay %3$s%%, funding due in %4$s days",
    "colonynations.ledger.project_offer_expired": "The offer for a %1$s with %2$s expired",
    "colonynations.ledger.project_delivered": "Delivered %1$s to the %2$s",
    "colonynations.ledger.project_funded": "%1$s with %2$s fully funded; building takes %3$s days",
    "colonynations.ledger.project_reneged": "You reneged on the %1$s with %2$s",
    "colonynations.ledger.project_reneged_ai": "%1$s reneged on the %2$s",
    "colonynations.ledger.project_complete": "%1$s with %2$s finished",
    "colonynations.ledger.project_left": "You left the %1$s with %2$s",
    "colonynations.ledger.project_upkeep_missed_player": "You missed a week's upkeep of the %1$s with %2$s",
    "colonynations.ledger.project_upkeep_missed_ai": "%2$s missed a week's upkeep of the %1$s",
    "colonynations.ledger.project_upkeep_missed_both": "Nobody paid a week's upkeep of the %1$s with %2$s",
    "colonynations.ledger.project_abandoned": "The %1$s with %2$s was abandoned",
    "colonynations.project.stage.proposed": "proposed",
    "colonynations.project.stage.negotiating": "their offer: you pay %1$s%% (%2$s days left)",
    "colonynations.project.stage.funding": "funding, your share %1$s%% (%2$s days left)",
    "colonynations.project.stage.building": "building, %1$s%% done",
    "colonynations.project.stage.complete": "finished, condition %1$s%%",
    "colonynations.project.stage.decaying": "wearing down, condition %1$s%%, benefits paused",
    "colonynations.project.stage.abandoned": "abandoned",
    "colonynations.project.benefit.caravan_speed": "caravans and envoys between you travel %1$s times as fast",
    "colonynations.project.benefit.caravan_risk": "caravan risk between you %1$s%% lower",
    "colonynations.project.benefit.route_water": "routes between you %1$s%% shorter",
    "colonynations.project.benefit.price_multiplier": "a market fair every %1$s days for %2$s days: buy %3$s%% cheaper, sell %4$s%% dearer",
    "colonynations.project.benefit.research_speed": "research in your colonies %1$s%% faster",
    "colonynations.project.benefit.opinion": "their opinion of you +%1$s",
    "colonynations.project.benefit.morale": "their town's morale +%1$s",
    "colonynations.project.benefit.defense": "their town's defense +%1$s",
    "colonynations.project.benefit.prestige": "prestige +%1$s with every nation you know",
    "colonynations.project.benefit.famine_reserve": "a shared store of up to %1$s food",
    "colonynations.project.benefit.raid_warning": "a warning on the day raiders will come to your colony",
    "colonynations.project.disabled": "Joint projects are turned off in the config.",
    "colonynations.project.not_found": "That project is not available.",
    "colonynations.project.not_funding": "This project is not collecting funds.",
    "colonynations.project.no_town": "%1$s has no town to build with.",
    "colonynations.project.accepted": "%1$s agreed to build a %2$s with you. You pay %3$s%%. Funding is due in %4$s days: send your share from the Town Hall's Nations page.",
    "colonynations.project.countered": "%1$s will build a %2$s if you pay %3$s%%. The offer stands for %4$s days (Nations page, Joint projects).",
    "colonynations.project.refused": "%1$s refused the %2$s: %3$s",
    "colonynations.project.accepted_offer": "Agreed: the %1$s with %2$s. Funding is due in %3$s days.",
    "colonynations.project.declined": "You declined the %1$s with %2$s.",
    "colonynations.project.left": "You left the %1$s with %2$s. What was built stays with them.",
    "colonynations.project.reneged": "You did not fund your share of the %1$s with %2$s. They see it as a broken agreement (trust %3$s, opinion %4$s).",
    "colonynations.project.reneged_ai": "%1$s did not fund its share of the %2$s. The project is off; your goods are coming back.",
    "colonynations.project.nothing_owed": "You owe no more %1$s for this project (deliveries on the road included).",
    "colonynations.project.no_goods": "Your warehouse has no %1$s goods to send.",
    "colonynations.project.sent": "Sent %1$s to the %2$s site (%3$s %4$s), arriving in %5$s days (risk %6$s%%).",
    "colonynations.project.delivery_lost": "Your delivery of %1$s to the project near %2$s was lost on the road.",
    "colonynations.project.returned": "The project is over, so your delivery (%1$s) went back to your warehouse.",
    "colonynations.project.delivered": "Your %1$s reached the %2$s site. Your share is %3$s%% funded.",
    "colonynations.project.funded": "The %1$s with %2$s is fully funded. Building takes %3$s days.",
    "colonynations.project.complete": "The %1$s with %2$s is finished!",
    "colonynations.project.offer_expired": "%1$s's offer for a %2$s has expired.",
    "colonynations.project.upkeep_paid": "Upkeep of the %1$s: %2$s left your warehouse.",
    "colonynations.project.upkeep_missed_player": "Your warehouse could not pay the %1$s's upkeep (%2$s). It is wearing down (condition %3$s%%) and its benefits are paused.",
    "colonynations.project.upkeep_missed_ai": "%1$s did not pay its part of the %2$s's upkeep. It is wearing down (condition %3$s%%) and its benefits are paused.",
    "colonynations.project.upkeep_missed_both": "Nobody paid the %1$s's upkeep. Condition %2$s%%, benefits paused.",
    "colonynations.project.abandoned": "The %1$s with %2$s fell into ruin and is abandoned.",
    "colonynations.project.raid_warning": "Watchtowers report raiders heading for %1$s tonight!",
    "colonynations.project.granary_empty": "The granary has too little food for that.",
    "colonynations.project.drawn": "%1$s %2$s are on their way from the granary (%3$s days).",
    "colonynations.gui.envoy.project": "a joint %1$s (you pay %2$s%%)",
    "colonynations.gui.projects_header": "Joint projects",
    "colonynations.gui.projects_none": "No joint projects with them.",
    "colonynations.gui.project_line": "%1$s: %2$s",
    "colonynations.gui.project_plan": "Plan a joint project with them",
    "colonynations.gui.projects_title": "Joint project with %1$s",
    "colonynations.gui.project_intro": "Pick how much of the cost you pay. The more you pay, the more readily they agree.",
    "colonynations.gui.project_share": "You pay %1$s%%, they pay %2$s%%",
    "colonynations.gui.project_pick": "Pick",
    "colonynations.gui.project_envoy_busy": "Your envoy is on the road (back in %1$s days). Proposals wait until then.",
    "colonynations.gui.project_units": "%1$s %2$s",
    "colonynations.gui.project_cost": "You pay %1$s; they pay %2$s, within %3$s days. Built in %4$s days. Upkeep for you: %5$s a week.",
    "colonynations.gui.project_no_upkeep": "none",
    "colonynations.gui.project_benefits": "Gives: %1$s",
    "colonynations.gui.project_blocked": "Not possible now: %1$s",
    "colonynations.gui.project_hint_full": "%1$s: score %2$s = terms %3$s + relation %4$s + needs %5$s - risk %6$s - burden %7$s - threshold %8$s",
    "colonynations.gui.project_hint_counter": "%1$s: likely to refuse, but they would build it if you pay %2$s%%",
    "colonynations.gui.project_back": "Back to %1$s",
    "colonynations.gui.project_title": "%1$s with %2$s",
    "colonynations.gui.project_stage": "Stage: %1$s",
    "colonynations.gui.project_split": "You pay %1$s%%, %2$s pays %3$s%%",
    "colonynations.gui.project_site": "Site: %1$s, %2$s (with %3$s)",
    "colonynations.gui.project_offer": "%1$s offers to build it if you pay %2$s%%. The offer stands %3$s more days.",
    "colonynations.gui.project_accept_line": "Accept their offer",
    "colonynations.gui.project_accept": "Accept",
    "colonynations.gui.project_decline_line": "Decline their offer",
    "colonynations.gui.project_decline": "Decline",
    "colonynations.gui.project_deadline": "Funding due in %1$s days. Your share %2$s%% paid, theirs %3$s%%.",
    "colonynations.gui.project_resource": "%1$s: you %2$s of %3$s (%4$s on the road); they %5$s of %6$s",
    "colonynations.gui.project_have": "Your warehouse holds %1$s %2$s by value (what you still owe is about %3$s).",
    "colonynations.gui.project_send_all": "Send %1$s %2$s (all you owe, or all you have)",
    "colonynations.gui.project_send_some": "Send %1$s %2$s",
    "colonynations.gui.project_building": "Building: %1$s%% done, finished in %2$s days.",
    "colonynations.gui.project_condition": "Condition %1$s%%. Next upkeep in %2$s days.",
    "colonynations.gui.project_upkeep": "Your upkeep each week: %1$s, taken from your warehouse.",
    "colonynations.gui.project_paused": "Its benefits are paused until a week's upkeep is paid.",
    "colonynations.gui.project_granary": "Granary: %1$s of %2$s food",
    "colonynations.gui.project_draw": "Take %1$s %2$s (%3$s food)",
    "colonynations.gui.project_take": "Take",
    "colonynations.gui.project_leave_line": "Leave this project",
    "colonynations.gui.project_leave": "Leave",
    "colonynations.gui.project_leave_title": "Leave a joint project?",
    "colonynations.gui.project_leave_offer": "Leaving declines their offer for the %1$s. It costs nothing.",
    "colonynations.gui.project_leave_funding": "Leaving the %1$s now breaks your agreement with %2$s: trust %3$s, opinion %4$s fading over %5$s days. They keep what you delivered.",
    "colonynations.gui.project_leave_built": "Leaving the %1$s hands it to %2$s: opinion %3$s fading over %4$s days, and you lose its benefits.",
    "colonynations.gui.project_leave_question": "Leave the project",
    "colonynations.gui.project_stay_question": "Stay in the project",
    "colonynations.gui.projects_board_all": "Joint projects",
    "colonynations.gui.projects_board_title": "Your joint projects",
    "colonynations.gui.projects_board_none": "You have no joint projects. Plan one from a nation's page.",
    "colonynations.gui.project_board_line": "%1$s with %2$s: %3$s",
    "colonynations.gui.market_fair_today": "Market fair today: you buy %1$s%% cheaper and sell %2$s%% dearer.",
    "colonynations.gui.market_fair_next": "Next market fair in %1$s days.",
    "colonynations.gui.board_fund": "%1$s to the project site near %2$s: arrives in %3$s days (risk %4$s%%)",
    "colonynations.command.projects.line": "%1$s %2$s (%3$s): %4$s and %5$s, %6$s%% / rest; funded %7$s%% / %8$s%%, condition %9$s%%, site %10$s %11$s",
    "colonynations.command.projects.none": "No joint projects.",
    "colonynations.command.projects.funded": "%1$s: the player's share counts as delivered.",
    "colonynations.command.projects.finished": "%1$s: building finishes at the next new day (use /colonynations advance 1).",
})



# Phase 6: events, AI-to-AI diplomacy, leader changes (docs/15-phase-6.md).
STATIC_LANG.update({
    # Event cards, answers and the Town Hall's events pages.
    "colonynations.event.card_title": "%1$s (%2$s)",
    "colonynations.event.card_days": "Answer within %1$s days. If you do not, they take it as: %2$s",
    "colonynations.event.card_hint": "Click a choice to answer; hover to see what it does. The Town Hall's Nations tab lists open events.",
    "colonynations.event.answered": "%1$s: you chose \"%2$s\".",
    "colonynations.event.defaulted": "%1$s: you did not answer %2$s in time, so they took it as \"%3$s\".",
    "colonynations.event.cancelled": "%1$s no longer applies and was dropped.",
    "colonynations.event.not_open": "That event is closed.",
    "colonynations.event.short": "Not enough %1$s: needs %2$s, you have %3$s.",
    "colonynations.event.line.opinion": "%1$s's opinion of you %2$s (fades over %3$s days)",
    "colonynations.event.line.trust": "%1$s's trust in you %2$s",
    "colonynations.event.line.give": "You give %1$s %2$s (you have %3$s)",
    "colonynations.event.line.receive": "They send %1$s %2$s, arriving in about %3$s days",
    "colonynations.event.line.receive_failed": "They meant to send %1$s %2$s, but no caravan could reach your colony",
    "colonynations.event.line.morale_us": "Your colony's happiness %1$s for %2$s days",
    "colonynations.event.line.morale_them": "Morale in %1$s %2$s",
    "colonynations.event.line.population_us": "Up to %1$s newcomers join your colony (free beds: %2$s)",
    "colonynations.event.line.population_us_done": "%1$s of %2$s newcomers joined your colony",
    "colonynations.event.line.population_them": "Population of %1$s %2$s",
    "colonynations.event.line.insight": "You learn more about %1$s",
    "colonynations.event.line.review_kept": "%1$s keeps its treaties with you",
    "colonynations.event.line.review_ends": "%1$s with %2$s ends: the new ruler will not keep it at your standing",
    "colonynations.event.line.treaty_gone": "The treaty this was about has already ended",
    "colonynations.event.line.treaty_renew": "%1$s is renewed for %2$s more days",
    "colonynations.event.line.treaty_renew_likely": "They would likely renew %1$s for %2$s more days",
    "colonynations.event.line.treaty_renew_refused": "They would not renew %1$s: %2$s",
    "colonynations.event.line.treaty_renew_unlikely": "They would likely not renew %1$s: %2$s",
    "colonynations.event.line.project_extra": "The %1$s costs %2$s%% more; you pay your share: %3$s",
    "colonynations.event.line.project_extra_all": "The %1$s costs %2$s%% more; you pay all of it: %3$s",
    "colonynations.event.line.project_delay": "Building the %1$s takes %2$s days longer",
    "colonynations.event.line.project_cancel": "The %1$s is called off",
    "colonynations.event.line.embargo": "You place an embargo on %1$s for at least %2$s days",
    "colonynations.event.line.research": "Research in your colony gains %1$s progress",
    "colonynations.event.line.reputation": "Your reputation %1$s with %2$s other nations",
    "colonynations.gui.events_all": "Diplomatic events (%1$s open)",
    "colonynations.gui.events_title": "Diplomatic events",
    "colonynations.gui.events_open": "Waiting for your answer",
    "colonynations.gui.event_line": "%1$s from %2$s (%3$s days left)",
    "colonynations.gui.events_none": "None.",
    "colonynations.gui.events_closed": "Recent events",
    "colonynations.gui.event_closed_line": "Day %1$s: %2$s with %3$s, %4$s",
    "colonynations.gui.event_cancelled": "dropped",
    "colonynations.gui.event_defaulted": "no answer: %1$s",
    "colonynations.gui.event_from": "From %1$s, day %2$s",
    "colonynations.gui.event_outcome": "Outcome: %1$s",
    "colonynations.gui.events_back": "Back to the events",
    "colonynations.gui.event_days": "%1$s days left. Without an answer: %2$s",
    "colonynations.gui.event_choose": "Choose",
    "colonynations.gui.event_cannot": "%1$s (not enough %2$s: needs %3$s, you have %4$s)",
    "colonynations.gui.leader_since": "Ruling since day %1$s",
    "colonynations.gui.dealings_header": "Their dealings with nations you know",
    "colonynations.gui.dealing_line": "%1$s: %2$s",
    "colonynations.gui.embargo_word": "embargo",
    # Ledger.
    "colonynations.ledger.event": "%1$s from %2$s",
    "colonynations.ledger.event_answered": "%1$s: you chose \"%2$s\" (%3$s)",
    "colonynations.ledger.event_default": "%1$s: no answer, taken as \"%2$s\" (%3$s)",
    "colonynations.ledger.embargo_player": "You placed an embargo on %1$s for %2$s days",
    "colonynations.ledger.project_cancelled": "The %1$s with %2$s was called off",
    "colonynations.ledger.ai_embargo": "%1$s placed an embargo on %2$s",
    "colonynations.ledger.ai_embargo_lifted": "%1$s lifted its embargo on %2$s",
    "colonynations.ledger.incident": "%1$s and %2$s: %3$s (%4$s)",
    "colonynations.ledger.leader_changed": "%1$s: %2$s was succeeded by %3$s",
    "colonynations.ledger.news.signed": "News: %1$s and %2$s signed %3$s",
    "colonynations.ledger.news.broken": "News: %1$s broke %3$s with %2$s",
    "colonynations.ledger.news.withdrawn": "News: %1$s withdrew from %3$s with %2$s",
    "colonynations.ledger.news.expired": "News: %3$s between %1$s and %2$s ended",
    "colonynations.ledger.news.embargo": "News: %1$s placed an embargo on %2$s",
    "colonynations.ledger.news.embargo_lifted": "News: %1$s lifted its embargo on %2$s",
    "colonynations.ledger.news.leader": "News: %1$s has a new ruler, %3$s (after %2$s)",
    # Chat news for players who know both nations.
    "colonynations.news.signed": "News from abroad: %1$s and %2$s signed %3$s.",
    "colonynations.news.broken": "News from abroad: %1$s broke %3$s with %2$s.",
    "colonynations.news.withdrawn": "News from abroad: %1$s withdrew from %3$s with %2$s.",
    "colonynations.news.expired": "News from abroad: %3$s between %1$s and %2$s has ended.",
    "colonynations.news.embargo": "News from abroad: %1$s placed an embargo on %2$s.",
    "colonynations.news.embargo_lifted": "News from abroad: %1$s lifted its embargo on %2$s.",
    "colonynations.news.leader": "News from abroad: %2$s no longer rules %1$s. The new ruler is %3$s.",
    # Incidents between AI nations (ledger text and opinion reasons).
    "colonynations.incident.border_skirmish": "a border skirmish",
    "colonynations.incident.insult": "an insult at court",
    "colonynations.incident.trade_quarrel": "a trade quarrel",
    "colonynations.incident.raid_blamed": "blame for a raid",
    "colonynations.incident.royal_visit": "a royal visit",
    "colonynations.incident.trade_fair": "a trade fair",
    "colonynations.incident.cultural_exchange": "a cultural exchange",
    "colonynations.incident.shared_harvest": "a shared harvest",
    "colonynations.modifier.incident.border_skirmish": "Border skirmish",
    "colonynations.modifier.incident.insult": "Insult at court",
    "colonynations.modifier.incident.trade_quarrel": "Trade quarrel",
    "colonynations.modifier.incident.raid_blamed": "Blamed for a raid",
    "colonynations.modifier.incident.royal_visit": "Royal visit",
    "colonynations.modifier.incident.trade_fair": "Trade fair",
    "colonynations.modifier.incident.cultural_exchange": "Cultural exchange",
    "colonynations.modifier.incident.shared_harvest": "Shared harvest",
    "colonynations.modifier.reputation": "Your conduct in a diplomatic event",
    # Commands.
    "colonynations.command.events.none": "No events.",
    "colonynations.command.events.line": "%1$s %2$s: %3$s and %4$s, %5$s, from day %6$s, %7$s, choice %8$s",
    "colonynations.command.events.busy": "An event with %1$s is already open.",
    "colonynations.command.events.not_met": "You have not met %1$s yet (use /colonynations diplomacy meet).",
    "colonynations.command.events.cannot": "%1$s cannot happen with %2$s: it needs a joint project being built, a treaty, or another nation you know.",
    "colonynations.command.events.fired": "Started %1$s: %2$s with %3$s.",
    "colonynations.command.ai.summary": "AI-to-AI: %1$s treaties, %2$s embargoes (decision multiplier %3$s, %4$s)",
    "colonynations.command.ai.treaty": "%1$s %2$s: %3$s and %4$s, %5$s days left",
    "colonynations.command.ai.embargo": "Embargo: %1$s and %2$s",
    "colonynations.command.ai.decided": "AI nations decided: %1$s changes.",
    "colonynations.command.ai.news": "%1$s: %2$s, %3$s, %4$s (%5$s)",
    "colonynations.command.leader": "%1$s: %2$s was succeeded by %3$s; %4$s treaties between AI nations ended.",
    "colonynations.command.perf": "Colony Nations: %1$s ticks, mean %2$s us, worst %3$s ms, %4$s over 5 ms; %5$s new days, mean %6$s ms, worst %7$s ms, last %8$s ms.",
    "colonynations.command.perf_reset": "Counters reset.",
})

# Factions module 02 (docs/factions): membership commands and history.
STATIC_LANG.update({
    "colonynations.faction.off": "Factions are turned off on this server.",
    "colonynations.faction.multiplayer_only": "Invitations, joining and leaving are for worlds with several players (config factions.multiplayer).",
    "colonynations.faction.none": "You are not in a faction. Found a colony to found one, or accept an invitation.",
    "colonynations.faction.invited": "%1$s invited you: /colonynations faction accept %2$s",
    "colonynations.faction.info": "%1$s: you are its %2$s. Capital %3$s, %4$s settlement(s), %5$s member(s).",
    "colonynations.faction.member": "  %1$s, %2$s%3$s",
    "colonynations.faction.member.leaving": " (leaving)",
    "colonynations.faction.rank.sovereign": "Sovereign",
    "colonynations.faction.rank.lord": "Lord",
    "colonynations.faction.rank.member": "Member",
    "colonynations.faction.invitation": "%1$s invites you to join %2$s. Your colonies would come with you. Accept: /colonynations faction accept %3$s",
    "colonynations.faction.invite.sent": "Invitation sent to %1$s to join %2$s.",
    "colonynations.faction.joined": "You joined %1$s. Its members now have a rank in your colonies, and you in theirs.",
    "colonynations.faction.leaving": "You will leave in %1$s day(s), taking the colonies you own. The faction loses some Stability. Changed your mind: /colonynations faction stay",
    "colonynations.faction.staying": "You stay in your faction.",
    "colonynations.faction.outcome.ok": "Done.",
    "colonynations.faction.outcome.not_a_member": "You are not in a faction.",
    "colonynations.faction.outcome.not_allowed": "Only the Sovereign or a Lord can invite.",
    "colonynations.faction.outcome.already_member": "That player is already in this faction.",
    "colonynations.faction.outcome.no_invite": "You have no invitation from that faction.",
    "colonynations.faction.outcome.invite_expired": "That invitation has expired.",
    "colonynations.faction.outcome.in_other_faction": "Leave your faction first: it has other members.",
    "colonynations.faction.outcome.sovereign_must_stay": "The Sovereign cannot leave a faction that has other members.",
    "colonynations.faction.outcome.sole_member": "You are its only member; there is nobody to leave.",
    "colonynations.faction.outcome.already_leaving": "You are already leaving.",
    "colonynations.faction.outcome.not_leaving": "You were not leaving.",
    "colonynations.faction.history.founded": "%1$s was founded",
    "colonynations.faction.history.ended": "%1$s came to an end",
    "colonynations.faction.history.joined": "A new member joined",
    "colonynations.faction.history.left": "A member left",
    "colonynations.faction.history.gained": "%1$s joined the faction",
    "colonynations.faction.history.lost": "%1$s left the faction",
    "colonynations.faction.history.capital": "The capital moved to %1$s",
})

# Factions module 02 Phase 2 (docs/factions/design.md section 11): the Faction panel and its key.
STATIC_LANG.update({
    "key.categories.colonynations": "Colony Nations",
    "key.colonynations.panel": "Realm Ledger",
    "colonynations.panel.title": "Factions",
    "colonynations.panel.pin": "Pin",
    "colonynations.panel.off": "The Faction panel is turned off on this server.",
    "colonynations.panel.count": "%1$s faction(s) met",
    "colonynations.panel.none_met": "You have not met another faction yet. Visit one of their settlements or talk to their people.",
    "colonynations.panel.unknown_faction": "Unknown faction",
    "colonynations.panel.not_met": "You have not met this faction.",
    "colonynations.panel.unknown": "not known",
    "colonynations.panel.none": "none",
    "colonynations.panel.about": "about %1$s",
    "colonynations.panel.sort.name": "Sort: name",
    "colonynations.panel.sort.power": "Sort: military",
    "colonynations.panel.sort.relation": "Sort: opinion",
    "colonynations.panel.sort.distance": "Sort: distance",
    "colonynations.panel.tab.overview": "Overview",
    "colonynations.panel.tab.settlements": "Settlements",
    "colonynations.panel.tab.statistics": "Statistics",
    "colonynations.panel.tab.relations": "Relations",
    "colonynations.panel.tab.diplomacy": "Diplomacy",
    "colonynations.panel.tab.members": "Members",
    "colonynations.panel.pinned": "%1$s is pinned to the top of the list.",
    "colonynations.panel.unpinned": "%1$s is no longer pinned.",
    # Cards
    "colonynations.panel.leader_unknown": "Leader not known",
    "colonynations.panel.leader_title": "%1$s %2$s of %3$s",
    "colonynations.panel.leader_plain": "%1$s of %2$s",
    "colonynations.panel.sovereign": "Sovereign %1$s of %2$s",
    "colonynations.panel.identity": "%1$s; culture: %2$s",
    "colonynations.panel.heard_of": "Heard of, not met",
    "colonynations.panel.own_card": "Your faction: %1$s member(s), %2$s settlement(s). Military %3$s",
    "colonynations.panel.relation": "%1$s, opinion %2$s. Treaties: %3$s. Military %4$s",
    "colonynations.panel.relation_unknown": "Relation not known. Military %1$s",
    "colonynations.panel.strength_exact": "%1$s (%2$s)",
    "colonynations.panel.strength_estimate": "%1$s (estimate)",
    # Overview
    "colonynations.panel.heard_only": "You have only heard of this faction. Visit one of its settlements or talk to its people to learn more.",
    "colonynations.panel.capital_near": "Its capital lies %1$s.",
    "colonynations.panel.leader_header": "Leader",
    "colonynations.panel.government": "Government: %1$s",
    "colonynations.panel.culture": "Culture: %1$s",
    "colonynations.panel.religion": "State religion: %1$s",
    "colonynations.panel.capital": "Capital: %1$s. Founded on day %2$s.",
    "colonynations.panel.bop_header": "Balance of Power",
    "colonynations.panel.bop_military": "Military: %1$s",
    "colonynations.panel.bop_diplomacy": "Diplomacy: not measured yet (Balance of Power comes with a later module)",
    "colonynations.panel.bop_economy": "Economy: not measured yet (Balance of Power comes with a later module)",
    "colonynations.panel.history_header": "History",
    "colonynations.panel.history_line": "Day %1$s: %2$s",
    # Settlements
    "colonynations.panel.settlement_row": "%1$s, %2$s. %3$s, population %4$s, defence %5$s, %6$s",
    "colonynations.panel.kind.capital": "capital",
    "colonynations.panel.kind.settlement": "settlement",
    "colonynations.panel.location": "at x %1$s, z %2$s",
    "colonynations.panel.location_approx": "near x %1$s, z %2$s",
    "colonynations.panel.buildings": "%1$s buildings, town hall level %2$s",
    "colonynations.panel.map": "Map",
    "colonynations.panel.settlements_note": "Locations are exact once you have visited a settlement, otherwise rounded to 250 blocks.",
    "colonynations.panel.map_chat": "%1$s: x %2$s, z %3$s (%4$s). Click to copy.",
    "colonynations.panel.map_chat_approx": "%1$s: near x %2$s, z %3$s (%4$s), rounded to 250 blocks. Click to copy.",
    "colonynations.panel.map_sent": "The location of %1$s is in your chat.",
    "colonynations.panel.map_gone": "That settlement is no longer part of this faction.",
    # Statistics
    "colonynations.panel.stat_population": "Population: %1$s",
    "colonynations.panel.stat_settlements": "Settlements: %1$s (outposts: %2$s)",
    "colonynations.panel.stat_territory": "Territory: not measured yet (borders come with a later module)",
    "colonynations.panel.stat_treasury": "Treasury: not measured yet (the emerald economy comes with a later module)",
    "colonynations.panel.stat_trade": "Trade with your faction so far: %1$s",
    "colonynations.panel.stat_military": "Military: %1$s",
    # Relations
    "colonynations.panel.your_standing": "Their view of you: %1$s, opinion %2$s, trust %3$s",
    "colonynations.panel.treaties": "Treaties: %1$s",
    "colonynations.panel.no_own_faction": "You have no faction yet. Found a colony to start one.",
    "colonynations.panel.wars": "Wars: %1$s",
    "colonynations.panel.our_relations": "Our relations",
    "colonynations.panel.their_relations": "Their relations, as far as you know",
    "colonynations.panel.relation_row": "%1$s: %2$s, %3$s treaty(ies)",
    "colonynations.panel.no_relations": "No relations known.",
    # Diplomacy
    "colonynations.panel.diplomacy_person": "Diplomacy also happens in the world.",
    "colonynations.panel.diplomacy_in_person": "Talk to their people in %1$s; finishing their tasks earns their trust.",
    "colonynations.panel.diplomacy_envoy": "Send an envoy with a proposal, a gift or a trade offer from the Nations page of your town hall.",
    "colonynations.panel.diplomacy_conversation": "What you learn about them grows with every meeting, treaty and finished task.",
    "colonynations.panel.diplomacy_players": "Factions of other players: talk to them in chat; invitations use /colonynations faction invite.",
    # Members
    "colonynations.panel.invited": "%1$s, invited on day %2$s",
    "colonynations.panel.members_help": "Invite: /colonynations faction invite <player>. Leave: /colonynations faction leave.",
})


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
        # Government v2 (spec 01): the culture's government weights come from government.py.
        body["governments"] = G.CULTURE_GOVERNMENTS[cid]
        body["traitWeights"] = G.CULTURE_TRAITS.get(cid, {})
        write_json(os.path.join(data, "cultures", cid + ".json"), body)
        lang[f"colonynations.culture.{cid}"] = c["name"]
        lang[f"colonynations.culture.{cid}.desc"] = c["desc"]
    for cid, n in C.NAMES.items():
        write_json(os.path.join(data, "name_lists", cid + ".json"), n)
    for key, text in C.NATION_FORMS.items():
        lang[f"colonynations.nationform.{key}"] = text.replace("%s", "%1$s")
    lang["colonynations.nationform.realm"] = "Realm of %1$s"
    G.write(data, lang, write_json)
    F.write(data, lang, write_json)
    P.write(data, lang, write_json)
    LL.write(data, lang, write_json, G.GOVERNMENTS)
    W.write(data, lang, write_json)
    R.write(data, lang, write_json)
    GE.write(data, lang, write_json)
    CA.write(data, lang, write_json)
    SU.write(data, lang, write_json)
    IN.write(data, lang, write_json)
    TE.write(data, lang, write_json)
    PW.write(data, lang, write_json)
    OP.write(data, lang, write_json)
    EC.write(data, lang, write_json)
    RE.write(data, lang, write_json)
    CP.write(data, lang, write_json)
    LG.write(data, lang, write_json)
    OV.write(data, lang, write_json)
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
    print(f"cultures={len(C.CULTURES)} governments={len(G.GOVERNMENTS)} gov_traits={len(G.GOV_TRAITS)} "
          f"leader_traits={len(G.LEADER_TRAITS)} climates={len(G.CLIMATES)} personalities={len(C.PERSONALITIES)} "
          f"treaties={len(C.TREATIES)} events={len(E.EVENTS)} projects={len(C.PROJECTS)} goods={len(C.TRADE_GOODS)} "
          f"buildings={len(C.BUILDINGS)} encounters={len(X.ENCOUNTERS)} lang_keys={len(lang)}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
