"""Dialogue lines for Colony Relations (Phase 1 starter library). Edit lines here, then run gen_content.py.

Placeholders: {player} {citizen} {job} {item} {time_of_day} {weather} {building} {spouse} {spouse_term} {memory}
Pools are keyed (context, part, filters). Filters: jobs=[...], tiers=[...], moods=[...].
All lines are original, suitable for a general audience.
"""

FRIENDLY = ["friend", "close_friend", "confidant"]
NEUTRAL = ["stranger", "acquaintance"]
NEGATIVE = ["disliked", "rival", "enemy"]

POOLS = [
    # ---------------------------------------------------------------- greeting (first chats)
    ("greeting", "opener", {}, ["Oh, hello.", "Hi there.", "Good {time_of_day}.", "Well, hello.", "Ah, a visitor."]),
    ("greeting", "opener", {"moods": ["low"]}, ["Oh. It's you.", "Mm. Hello.", "Yes?", "Can I help you?"]),
    ("greeting", "body", {}, [
        "I'm {citizen}. I work as a {job} around here.",
        "I don't think we've properly met. {citizen}, {job}.",
        "You're {player}, aren't you? Everyone talks about you.",
        "I've seen you walking about. Nice to finally say hello.",
        "Name's {citizen}. If you need a {job}, you know where to find me.",
        "Not many people stop to chat. I appreciate it.",
        "So you're the one who keeps this place running.",
        "Strange weather for introductions, but here we are.",
    ]),
    ("greeting", "body", {"moods": ["low"]}, [
        "I'm not much company today, I'm afraid.",
        "Sorry, my head's somewhere else right now.",
    ]),
    ("greeting", "closer", {}, ["Pleasure to meet you.", "Come by anytime.", "See you around.", "Take care, {player}."]),

    # ---------------------------------------------------------------- small talk
    ("small_talk", "opener", {}, ["Hey, {player}!", "Oh, good timing.", "There you are.", "Back again?", "Hello hello."]),
    ("small_talk", "opener", {"moods": ["low"]}, ["You again.", "Hm.", "If you must.", "Make it quick, please."]),
    ("small_talk", "opener", {"tiers": FRIENDLY}, ["{player}! I was hoping you'd stop by.", "My favourite visitor.", "Ah, a friendly face."]),
    ("small_talk", "body", {}, [
        "Did you notice the {weather} this {time_of_day}? Odd, isn't it?",
        "The colony's growing so fast I keep getting lost on my own street.",
        "I counted the chickens again. Still one short. I suspect a conspiracy.",
        "Someone left a bucket in the middle of the path. Again.",
        "I had the strangest dream about a talking pumpkin last night.",
        "Do you ever just stop and listen to the colony at work? It hums.",
        "I tried whistling at the birds. They were not impressed.",
        "The bread at supper was better than usual. Don't tell the cook I said 'usual'.",
        "I've been meaning to plant flowers by my door. One day.",
        "You look like you've been busy. Don't forget to eat something.",
    ]),
    ("small_talk", "body", {"tiers": FRIENDLY}, [
        "I always feel a bit better after we talk.",
        "Honestly, you're one of the few people here I can just be myself with.",
        "I saved a seat for you at supper, just in case.",
        "If you ever need a hand with anything, just ask. I mean it.",
    ]),
    ("small_talk", "body", {"tiers": NEGATIVE}, [
        "I suppose you want something.",
        "We don't have much to talk about, do we?",
        "Fine. Talk, then.",
    ]),
    ("small_talk", "body", {"moods": ["low"]}, [
        "It's been a long day and it isn't over yet.",
        "Things have been hard lately. I'll manage.",
    ]),
    ("small_talk", "closer", {}, ["Anyway.", "Well, back to it.", "Good talk.", "Mind how you go.", "Don't be a stranger."]),

    # job-flavoured small talk
    ("small_talk", "body", {"jobs": ["builders"]}, [
        "Every wall in this colony has a bit of me in it. Mostly my thumbs.",
        "If the scaffolding wobbles, that's character.",
        "Show me a blueprint and I'll show you a finished hut by Friday. Roughly.",
    ]),
    ("small_talk", "body", {"jobs": ["growers"]}, [
        "The soil smells right this {time_of_day}. Good for planting.",
        "I talk to the crops. They grow better. Don't laugh.",
        "A good harvest is just patience with dirt on its hands.",
    ]),
    ("small_talk", "body", {"jobs": ["herders"]}, [
        "The animals know my footsteps now. They come running. Well, waddling.",
        "One of the sheep keeps escaping. I respect her ambition.",
        "Counting animals is easy. Getting them to stand still is the hard part.",
    ]),
    ("small_talk", "body", {"jobs": ["kitchen"]}, [
        "Something smells wonderful in the kitchen, and for once it's not burning.",
        "Everyone has opinions about soup. Everyone.",
        "Taste this later and tell me honestly. Then tell me it's perfect.",
    ]),
    ("small_talk", "body", {"jobs": ["sea"]}, [
        "The water was calm this morning. The fish were not cooperative.",
        "Patience is most of fishing. The rest is a good hat.",
        "I caught a boot once. Proudest day of my life, oddly.",
    ]),
    ("small_talk", "body", {"jobs": ["diggers"]}, [
        "It's nice to see the sky. You forget what colours look like down there.",
        "Every stone has a sound when you strike it. You learn to listen.",
        "Found a vein so shiny I nearly took it home as a pet.",
    ]),
    ("small_talk", "body", {"jobs": ["woods"]}, [
        "I plant two saplings for every tree I take. Fair's fair.",
        "There's nothing like the smell of fresh-cut timber.",
        "A good plank is a thing of beauty. I'll fight anyone on this.",
    ]),
    ("small_talk", "body", {"jobs": ["forge"]}, [
        "The forge is warm, the hammer's honest, and nobody interrupts me. Usually.",
        "Metal tells you when it's ready. You just have to pay attention.",
        "My ears are still ringing from this morning. Worth it.",
    ]),
    ("small_talk", "body", {"jobs": ["artisans"]}, [
        "I made something lovely today. Then I made it again, lovelier.",
        "Details matter. Nobody notices them until they're missing.",
        "If you ever need something fixed, fashioned or fancied up, I'm your citizen.",
    ]),
    ("small_talk", "body", {"jobs": ["guards"]}, [
        "Quiet watch so far. I like it quiet.",
        "I keep an eye on the treeline. Old habit, good habit.",
        "Sleep well tonight. I'll be awake so you don't have to be.",
    ]),
    ("small_talk", "body", {"jobs": ["scholars"]}, [
        "I read something fascinating today. I'll spare you the footnotes.",
        "Every answer opens three more questions. It's wonderful and exhausting.",
        "Knowledge is a lantern. I just keep refilling the oil.",
    ]),
    ("small_talk", "body", {"jobs": ["care"]}, [
        "Everyone's healthy today. That's the best kind of boring.",
        "Drink water, {player}. I say it because I care.",
        "Some days the work is heavy. Talking helps carry it.",
    ]),
    ("small_talk", "body", {"jobs": ["logistics"]}, [
        "I've walked this colony so many times I could do it blindfolded. Please don't make me.",
        "Every chest in the warehouse has a story. Most of them are about cobblestone.",
        "Deliveries are like a dance. Very heavy dance.",
    ]),

    # ---------------------------------------------------------------- work
    ("work", "opener", {}, ["Work? Sure.", "Ah, you want the report.", "Let me think.", "Since you asked."]),
    ("work", "opener", {"moods": ["low"]}, ["Work. Right.", "If you insist.", "Honestly?"]),
    ("work", "body", {}, [
        "Being a {job} keeps me busy, but I like being useful.",
        "It's going. Some days faster than others.",
        "I'd do better with a bit more help, if I'm honest.",
        "I'm learning something new every day.",
        "Nothing I can't handle. Mostly.",
    ]),
    ("work", "body", {"jobs": ["builders"]}, ["Give me materials and I'll give you walls.", "The hard part is waiting for deliveries, not the building."]),
    ("work", "body", {"jobs": ["growers"]}, ["The fields are coming along. Seeds in, rain willing.", "More space would mean more food. Just saying."]),
    ("work", "body", {"jobs": ["herders"]}, ["The herd's healthy. A bigger pen wouldn't hurt.", "Feed's the bottleneck. Always the feed."]),
    ("work", "body", {"jobs": ["kitchen"]}, ["Keeping everyone fed is a full-time battle.", "Ingredients come in, meals go out, nobody says thanks. Except you, now."]),
    ("work", "body", {"jobs": ["sea"]}, ["The catch is steady. The fish might disagree.", "A better rod would help. Or a more gullible fish."]),
    ("work", "body", {"jobs": ["diggers"]}, ["The tunnels are deep and the torches are many.", "Good ore down there. Hard won, though."]),
    ("work", "body", {"jobs": ["woods"]}, ["Trees fall, logs pile up, saplings go back in. A good rhythm.", "My axe could use some love, if anyone's offering."]),
    ("work", "body", {"jobs": ["forge"]}, ["The fires are hot and the orders keep coming.", "Give me good fuel and I'll give you good work."]),
    ("work", "body", {"jobs": ["artisans"]}, ["My bench is full of half-finished ideas. The good kind of full.", "Quality takes time. I'm taking it."]),
    ("work", "body", {"jobs": ["guards"]}, ["Patrols are steady. Nothing gets past without me knowing.", "Better gear makes for braver nights."]),
    ("work", "body", {"jobs": ["scholars"]}, ["Research is slow but steady.", "More books, more answers. That's the theory."]),
    ("work", "body", {"jobs": ["care"]}, ["Patients come, patients go home. That's the goal.", "Supplies matter more than people think."]),
    ("work", "body", {"jobs": ["logistics"]}, ["Everything gets where it's going. Eventually.", "If the warehouse were bigger, I'd walk less. I'd still walk a lot."]),
    ("work", "closer", {}, ["Thanks for asking.", "Not everyone asks.", "Anyway, that's the {job} life."]),

    # ---------------------------------------------------------------- compliment reply
    ("compliment_reply", "opener", {}, ["Oh!", "Ha!", "Well now.", "Really?"]),
    ("compliment_reply", "body", {}, [
        "That's kind of you to say.",
        "You'll make me blush, {player}.",
        "I'll pretend I didn't hear that so my head doesn't get too big.",
        "Thank you. I needed that today.",
        "That's the nicest thing anyone's said to me this week.",
        "Flattery will get you... well, a smile, at least.",
    ]),
    ("compliment_reply", "body", {"tiers": NEUTRAL}, [
        "We barely know each other, but thank you.",
        "That's... unexpected. Thank you, I think.",
    ]),
    ("compliment_reply", "body", {"tiers": FRIENDLY}, [
        "Coming from you, that means a lot.",
        "You always know what to say.",
    ]),
    ("compliment_reply", "body", {"tiers": NEGATIVE}, [
        "Hm. I'm not sure I believe you.",
        "Nice words are cheap.",
    ]),
    ("compliment_reply", "closer", {}, ["Thanks, {player}.", "You're not so bad yourself."]),

    # ---------------------------------------------------------------- gifts
    ("gift_loved", "opener", {}, ["Oh my!", "No way!", "For me?", "Oh, {player}!"]),
    ("gift_loved", "body", {}, [
        "{item}! How did you know?",
        "I love it. I really, truly love it.",
        "This is exactly what I wanted. I'm keeping it forever.",
        "You've made my whole week.",
        "I'll treasure this {item}. Thank you.",
    ]),
    ("gift_loved", "closer", {}, ["You're wonderful.", "I won't forget this."]),
    ("gift_liked", "opener", {}, ["Oh, thank you.", "How nice.", "A gift?"]),
    ("gift_liked", "body", {}, [
        "{item}. That's thoughtful of you.",
        "I can definitely use this.",
        "That's very kind. Thank you, {player}.",
        "I'll put this {item} to good use.",
    ]),
    ("gift_liked", "closer", {}, ["Much appreciated.", "That was sweet of you."]),
    ("gift_disliked", "opener", {}, ["Oh.", "Um.", "Ah."]),
    ("gift_disliked", "body", {}, [
        "{item}? I... thank you, I suppose.",
        "That's not really my thing, but I see you tried.",
        "I'll find somewhere to put this. Somewhere.",
        "I'm not sure what to do with a {item}, honestly.",
    ]),
    ("gift_disliked", "closer", {}, ["It's the thought that counts. Right?"]),
]
