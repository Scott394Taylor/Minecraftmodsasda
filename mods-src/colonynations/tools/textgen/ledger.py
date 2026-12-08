"""Realm Ledger (Factions spec 09) texts: the book shell of Phase 1 (docs/ledger/design.md sections 4 and 5).

Called by gen_content.py. Chapter descriptions stay short: in the contents they share a three-line row with the
chapter's title. Each "Until then" line names the screen that shows the chapter's information today (design section 4
table); a chapter's own pages replace it in the phase its cover names.
"""

# Chapter id -> (title, one-line description). Ids and order: ledger/book/Chapter.java.
CHAPTERS = {
    "today": ("Today", "What needs you now: decisions, alerts, trackers."),
    "realm": ("Realm", "Your faction at a glance: leader, power, standing."),
    "settlements": ("Settlements", "Your towns, capital and outposts."),
    "government": ("Government", "Council, policies, reforms and institutions."),
    "diplomacy": ("Diplomacy", "Factions you know, treaties and proposals."),
    "war": ("War", "Wars, war goals, sieges and captives."),
    "territory": ("Territory", "Borders, contested land and the map."),
    "economy": ("Economy", "Treasury, markets, prices and trade."),
    "faith": ("Faith", "State religion, temples, customs and devotion."),
    "logistics": ("Logistics", "Deliveries and dispatch across your colonies."),
    "people": ("People", "Citizens, families and relationships."),
    "chronicle": ("Chronicle", "What happened in your realm, day by day."),
    "codex": ("Codex", "The history behind each game rule, with sources."),
    "index": ("Index", "Every page from A to Z."),
    "settings": ("Settings", "How the book looks and behaves."),
}

LANG = {
    "item.colonynations.realm_ledger": "Realm Ledger",
    "colonynations.ledger.title": "Realm Ledger",
    "colonynations.ledger.contents": "Contents",
    "colonynations.ledger.crumb": "%1$s › %2$s",
    "colonynations.ledger.off": "The Realm Ledger is switched off in this world.",
    "colonynations.ledger.given": "You received the Realm Ledger. Open it with the %1$s key or by using the book.",
    "colonynations.ledger.today.welcome": "Welcome to the Realm Ledger. Pick a chapter from the contents, or click a ribbon on the book's right edge.",
    "colonynations.ledger.today.soon": "This page will gather what needs you now (decisions, alerts, trackers) in later Ledger phases.",
    "colonynations.ledger.page.missing": "This page does not exist yet: %1$s",
    "colonynations.ledger.cover.phase": "Its pages arrive in Ledger phase %1$s.",
    "colonynations.ledger.cover.panel": "Until then, the Faction panel shows this.",
    "colonynations.ledger.cover.map": "Until then, the territory map shows this.",
    "colonynations.ledger.cover.government_tab": "Until then, see the Government bookmark in a Town Hall.",
    "colonynations.ledger.cover.religion_tab": "Until then, see the Religion bookmark in a Town Hall.",
    "colonynations.ledger.cover.logistics": "Meanwhile, see the Dispatch tab in a Warehouse (Colony Freight).",
    "colonynations.ledger.cover.people": "Meanwhile, see Colony Relations' Journal.",
    "colonynations.ledger.cover.chronicle": "Until then, see the Nations bookmark in a Town Hall and the news in chat.",
    "colonynations.ledger.button.open": "Open",
    "colonynations.ledger.button.change": "Change",
    "colonynations.ledger.settings.layout": "Layout: %1$s",
    "colonynations.ledger.settings.layout.auto": "two pages when they fit, else one",
    "colonynations.ledger.settings.layout.spread": "always two pages",
    "colonynations.ledger.settings.layout.single": "always one page",
    "colonynations.ledger.settings.animations": "Page-turn animation: %1$s",
    "colonynations.ledger.settings.pause": "Game paused while the book is open: %1$s (a world setting, ledger.pauseWhileOpen).",
    "colonynations.ledger.settings.keys": "Open and close the book with the %1$s key. Left and Right turn chapters, Backspace or Alt+Left goes back, Alt+Right forward, Home opens the contents.",
    "colonynations.ledger.page.loading": "Opening the page...",
    "colonynations.ledger.page.paused_wait": "Opening the page... (if it does not appear, the world is paused: close the book and open it again)",
    "colonynations.ledger.page.paused": "The world is paused while the book is open, so this page shows the moment you opened it.",
    "colonynations.ledger.page.unavailable": "The Realm Ledger is switched off in this world.",
    "colonynations.ledger.page.failed": "This page could not be built. The server log has the details.",
    "colonynations.ledger.page.trimmed": "Lines left out because the page is full: %1$s",
    "colonynations.ledger.today.day": "Day %1$s",
    "colonynations.ledger.today.faction": "%1$s: %2$s settlements, %3$s members",
    "colonynations.ledger.today.peace": "At peace.",
    "colonynations.ledger.today.wars": "Wars your faction is fighting: %1$s",
    "colonynations.ledger.today.known": "Factions you know: %1$s",
    "colonynations.ledger.today.later": "Decisions, alerts and trackers join this page in later Ledger phases.",
    "colonynations.ledger.realm.no_faction": "You belong to no faction yet. Found a colony to start one.",
    "colonynations.ledger.townhall.no_colony": "These pages speak through a Town Hall: they need a colony of your faction where you are an Officer or the owner.",
    "colonynations.ledger.war.row": "War with %1$s (%2$s), day %3$s, score %4$s",
    "colonynations.ledger.war.room": "Declare war, offer peace or answer an ultimatum on the other faction's Talks page in Diplomacy (the War Room).",
    # Phase 3b (design section 13): Economy cover, Territory cover, Logistics and People before their mods connect.
    "colonynations.ledger.economy.treasury": "Treasury",
    "colonynations.ledger.economy.markets": "Markets",
    "colonynations.ledger.economy.faction": "Your faction's economy",
    "colonynations.ledger.economy.trade": "Trade board: markets and contracts",
    "colonynations.ledger.economy.projects": "Joint projects",
    "colonynations.ledger.territory.map": "The schematic territory map (key %1$s)",
    "colonynations.ledger.territory.xaero": "Faction borders are also drawn on Xaero's World Map and Minimap; open them with their own keys.",
    "colonynations.ledger.territory.off": "The Territory module is switched off on this server.",
    "colonynations.ledger.territory.own": "Land of %1$s",
    "colonynations.ledger.territory.dimension": "%1$s: %2$s chunks",
    "colonynations.ledger.territory.none": "No land on the map yet.",
    "colonynations.ledger.territory.neighbours": "Neighbours (%1$s)",
    "colonynations.ledger.territory.neighbour": "%1$s: shared border %2$s chunk edges; they contest %3$s of your chunks, you contest %4$s of theirs; %5$s crossings a day; proximity %6$s",
    "colonynations.ledger.territory.unmet": "Borders with %1$s faction(s) you have not met.",
    "colonynations.ledger.territory.alone": "No faction borders yours.",
    "colonynations.ledger.connect.waiting": "%1$s is installed, but this version of it does not send pages to the Ledger yet; that needs a new release of %1$s.",
    "colonynations.ledger.connect.missing": "%1$s is not installed.",
    "colonynations.ledger.mod.colonyfreight": "Colony Freight",
    "colonynations.ledger.mod.colonyrelations": "Colony Relations",
    "colonynations.ledger.mod.colonyminds": "Colony Minds",
    # Phase 3c part 1 (design section 14): Town Hall bookmarks open their page in the book; settlement pages (spec 10).
    "colonynations.ledger.townhall.open_in_book": "Open this page in the Realm Ledger",
    "colonynations.ledger.townhall.book_button": "Book",
    "colonynations.ledger.settlements.open": "This settlement's page",
    # Phase 3c part 2: the Buildings page and the hut button (D-L2, D-L33).
    "colonynations.ledger.huts.title": "Buildings",
    "colonynations.ledger.huts.title_of": "Buildings of %1$s",
    "colonynations.ledger.huts.intro": "Each building has a button: Open shows its own window when you stand within %1$s blocks of it, Locate outlines it from farther away.",
    "colonynations.ledger.huts.colony": "%1$s: %2$s buildings",
    "colonynations.ledger.huts.none": "None of your faction's colonies lets you use its huts.",
    "colonynations.ledger.huts.no_access": "You cannot use this colony's huts.",
    "colonynations.ledger.huts.count": "%1$s buildings",
    "colonynations.ledger.huts.more": "... and %1$s more",
    "colonynations.ledger.huts.row": "%1$s, level %2$s, at %3$s %4$s %5$s",
    "colonynations.ledger.huts.button": "Hut",
    "colonynations.ledger.huts.open": "Open",
    "colonynations.ledger.huts.locate": "Locate",
    "colonynations.ledger.huts.open_list": "Buildings of your colonies",
    "colonynations.ledger.huts.open_colony": "Buildings of %1$s",
    "colonynations.ledger.huts.located": "The building is %1$s blocks %2$s, at %3$s %4$s %5$s; it is outlined for a minute.",
    "colonynations.ledger.huts.located_here": "The building is right here, at %1$s %2$s %3$s; it is outlined for a minute.",
    "colonynations.ledger.huts.elsewhere": "The building is at %1$s %2$s %3$s in %4$s.",
    "colonynations.ledger.direction.n": "north",
    "colonynations.ledger.direction.ne": "north-east",
    "colonynations.ledger.direction.e": "east",
    "colonynations.ledger.direction.se": "south-east",
    "colonynations.ledger.direction.s": "south",
    "colonynations.ledger.direction.sw": "south-west",
    "colonynations.ledger.direction.w": "west",
    "colonynations.ledger.direction.nw": "north-west",
    "colonynations.ledger.on": "on",
    "colonynations.ledger.off_word": "off",
}


def write(data, lang, write_json):
    """Writes the Ledger's lang keys (no data files)."""
    for cid, (title, desc) in CHAPTERS.items():
        lang[f"colonynations.ledger.chapter.{cid}"] = title
        lang[f"colonynations.ledger.chapter.{cid}.desc"] = desc
        # Phase 3c: one key per chapter, unbound by default (spec 09 section 7, faction/KeybindRegistry).
        lang[f"key.colonynations.ledger.{cid}"] = f"Realm Ledger: {title}"
    lang.update(LANG)
